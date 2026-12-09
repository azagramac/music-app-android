package dev.azagra.music.providers

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import dev.azagra.music.BuildConfig
import dev.azagra.music.core.PowerPolicy
import dev.azagra.music.security.NetworkSecurityHelper
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.TreeSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Dynamic LRU [CacheEvictor] whose byte ceiling can be updated safely at runtime
 * without tearing down or duplicating [SimpleCache] file locks.
 */
@OptIn(UnstableApi::class)
private class DynamicLruCacheEvictor(initialMaxBytes: Long) : CacheEvictor {
    val maxBytes = AtomicLong(initialMaxBytes.coerceAtLeast(0L))
    private val leastRecentlyUsed = TreeSet<CacheSpan> { a, b ->
        val delta = a.lastTouchTimestamp - b.lastTouchTimestamp
        if (delta == 0L) a.compareTo(b) else if (delta < 0L) -1 else 1
    }
    private var currentSize = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        // No-op; populated via onSpanAdded during index load
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length > 0L) {
            evictCache(cache, length)
        }
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        leastRecentlyUsed.add(span)
        currentSize += span.length
        evictCache(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        leastRecentlyUsed.remove(span)
        currentSize -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    fun trimToLimit(cache: Cache) {
        evictCache(cache, 0L)
    }

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        val limit = maxBytes.get()
        while ((currentSize + requiredSpace > limit || currentSize > limit) && leastRecentlyUsed.isNotEmpty()) {
            val oldest = leastRecentlyUsed.first()
            cache.removeSpan(oldest)
        }
    }
}

/**
 * Offline cache manager for remote audio streams (Subsonic/Navidrome/Jellyfin/Ampache).
 * Caches streamed tracks (including FLAC `format=raw`) on disk for seamless playback in
 * low-signal areas (e.g., tunnels while driving with Android Auto).
 */
@OptIn(UnstableApi::class)
object RemoteAudioCacheManager {
    private const val TAG = "RemoteAudioCache"
    private const val CACHE_DIR_NAME = "remote_audio_cache"

    @Volatile private var simpleCache: SimpleCache? = null
    @Volatile private var databaseProvider: StandaloneDatabaseProvider? = null
    @Volatile private var evictor: DynamicLruCacheEvictor? = null

    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activePrefetches = ConcurrentHashMap<String, Job>()

    @Synchronized
    fun getOrCreateCache(context: Context): SimpleCache {
        simpleCache?.let { return it }
        val appContext = context.applicationContext
        val maxBytes = SettingsManager.getInstance(appContext).remoteAudioCacheSizeMb.toLong() * 1024L * 1024L
        val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
        val db = databaseProvider ?: StandaloneDatabaseProvider(appContext).also { databaseProvider = it }
        val dynEvictor = DynamicLruCacheEvictor(maxBytes).also { evictor = it }
        return SimpleCache(cacheDir, dynEvictor, db).also { simpleCache = it }
    }

    fun reconfigureMaxSize(context: Context, maxMb: Int) {
        val maxBytes = maxMb.coerceAtLeast(0).toLong() * 1024L * 1024L
        evictor?.maxBytes?.set(maxBytes)
        val cache = simpleCache ?: return
        cacheScope.launch {
            runCatching { evictor?.trimToLimit(cache) }
        }
    }

    fun getCacheSizeBytes(context: Context): Long {
        simpleCache?.let { return it.cacheSpace }
        val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun clearCache(context: Context) {
        activePrefetches.values.forEach { it.cancel() }
        activePrefetches.clear()
        val cache = simpleCache
        if (cache != null) {
            cacheScope.launch {
                runCatching {
                    cache.keys.toList().forEach { key -> cache.removeResource(key) }
                }.onFailure { Log.w(TAG, "Error clearing SimpleCache: ${it.message}") }
            }
        } else {
            val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
            runCatching { dir.deleteRecursively() }
        }
    }

    private val cacheKeyFactory = CacheKeyFactory { dataSpec ->
        dataSpec.key?.takeIf { it.isNotBlank() }
            ?: StableAudioCacheKey.buildStableCacheKey(dataSpec.uri.toString())
    }

    private fun buildOkHttpUpstreamFactory(): OkHttpDataSource.Factory =
        OkHttpDataSource.Factory(SharedHttpClient.client)
            .setUserAgent("Music/${BuildConfig.VERSION_NAME} (Android)")

    fun cacheKeyForSong(song: Song): String =
        StableAudioCacheKey.buildStableCacheKey(
            url = song.uri.toString(),
            providerId = song.providerId,
            remoteId = song.remoteId,
        )

    fun buildMediaSourceFactory(context: Context): MediaSource.Factory {
        val appContext = context.applicationContext
        val httpUpstream = buildOkHttpUpstreamFactory()
        val localFactory = DefaultDataSource.Factory(appContext)
        val cache = getOrCreateCache(appContext)
        val remoteCacheFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory(cacheKeyFactory)
            .setUpstreamDataSourceFactory(httpUpstream)
            .setCacheReadDataSourceFactory(DefaultDataSource.Factory(appContext))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val routingFactory = DataSource.Factory {
            RoutingDataSource(
                localFactory = localFactory,
                remoteFactory = remoteCacheFactory,
                isCacheEnabled = { SettingsManager.getInstance(appContext).remoteAudioCacheSizeMb > 0 },
                directHttpFactory = httpUpstream,
            )
        }
        return DefaultMediaSourceFactory(routingFactory)
    }

    fun prefetchSong(context: Context, song: Song) {
        val appContext = context.applicationContext
        val settings = SettingsManager.getInstance(appContext)
        if (settings.remoteAudioCacheSizeMb <= 0) return
        if (!PowerPolicy.state.value.canPrefetchRemoteAudio(settings.allowPrefetchOnMetered)) {
            return
        }
        val scheme = song.uri.scheme?.lowercase() ?: return
        if (scheme != "http" && scheme != "https") return
        val rawUrl = song.uri.toString()
        if (!NetworkSecurityHelper.isCleartextAllowedForUrl(rawUrl)) return

        val stableKey = cacheKeyForSong(song)
        if (activePrefetches[stableKey]?.isActive == true) return

        activePrefetches[stableKey] = cacheScope.launch {
            runCatching {
                val cache = getOrCreateCache(appContext)
                if (cache.getCachedSpans(stableKey).isNotEmpty()) {
                    return@runCatching
                }
                val httpUpstream = buildOkHttpUpstreamFactory()
                val cacheDs = CacheDataSource.Factory()
                    .setCache(cache)
                    .setCacheKeyFactory(cacheKeyFactory)
                    .setUpstreamDataSourceFactory(httpUpstream)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
                val dataSpec = DataSpec.Builder()
                    .setUri(song.uri)
                    .setKey(stableKey)
                    .build()
                val writer = CacheWriter(cacheDs, dataSpec, null, null)
                writer.cache()
            }.onFailure {
                Log.d(TAG, "Prefetch skipped for ${song.title}: ${it.message}")
            }
            activePrefetches.remove(stableKey)
        }
    }

    private class RoutingDataSource(
        private val localFactory: DataSource.Factory,
        private val remoteFactory: DataSource.Factory,
        private val directHttpFactory: DataSource.Factory,
        private val isCacheEnabled: () -> Boolean,
    ) : DataSource {
        private val listeners = mutableListOf<TransferListener>()
        private var delegate: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners.add(transferListener)
            delegate?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme?.lowercase()
            val selected = if (scheme == "http" || scheme == "https") {
                val url = dataSpec.uri.toString()
                if (!NetworkSecurityHelper.isCleartextAllowedForUrl(url)) {
                    throw IOException("Blocked insecure cleartext HTTP stream to public host: ${dataSpec.uri.host}")
                }
                if (isCacheEnabled()) remoteFactory.createDataSource() else directHttpFactory.createDataSource()
            } else {
                localFactory.createDataSource()
            }
            listeners.forEach { selected.addTransferListener(it) }
            delegate = selected
            return selected.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            return delegate?.read(buffer, offset, length) ?: -1
        }

        override fun getUri(): Uri? = delegate?.uri

        override fun getResponseHeaders(): Map<String, List<String>> {
            return delegate?.responseHeaders ?: emptyMap()
        }

        override fun close() {
            runCatching { delegate?.close() }
            delegate = null
        }
    }
}
