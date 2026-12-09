package dev.azagra.music.library

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dev.azagra.music.tools.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Immutable snapshot of an in-memory item collection with O(1) ID index and monotonic version.
 */
data class LibrarySnapshot<T>(
    val songs: List<T> = emptyList(),
    val songsById: Map<Long, T> = emptyMap(),
    val version: Long = 0L,
    val loaded: Boolean = false,
)

/**
 * Thread-safe in-memory store with single-load semantics, O(1) lookup, monotonic version
 * counter, and debounced disk persistence (>= 2 s by default).
 *
 * Pure and JVM-testable via injectable [idOf], [scope], and [debounceMs].
 */
class InMemorySongStore<T>(
    private val idOf: (T) -> Long,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
) {
    private val lock = Any()
    private val _snapshot = MutableStateFlow(LibrarySnapshot<T>())
    val snapshot: StateFlow<LibrarySnapshot<T>> = _snapshot.asStateFlow()

    @Volatile private var pendingWriter: ((List<T>) -> Unit)? = null
    @Volatile private var flushJob: Job? = null

    fun currentSnapshot(): LibrarySnapshot<T> = _snapshot.value

    fun getOrLoad(loader: () -> List<T>): List<T> {
        val cur = _snapshot.value
        if (cur.loaded) return cur.songs
        synchronized(lock) {
            val recheck = _snapshot.value
            if (recheck.loaded) return recheck.songs
            val loadedSongs = runCatching(loader).getOrDefault(emptyList())
            setSnapshotLocked(loadedSongs, bumpVersion = true)
            return loadedSongs
        }
    }

    fun getById(songId: Long): T? = _snapshot.value.songsById[songId]

    fun replaceAll(songs: List<T>, writer: ((List<T>) -> Unit)? = null) {
        val copy = songs.toList()
        synchronized(lock) {
            flushJob?.cancel()
            flushJob = null
            pendingWriter = null
            setSnapshotLocked(copy, bumpVersion = true)
        }
        if (writer != null) {
            scope.launch {
                runCatching { writer(copy) }
            }
        }
    }

    /**
     * Patches [updatedSong] immediately in memory (bumping version) and schedules a debounced
     * disk flush so rapid edits coalesce into a single write.
     */
    fun patchSong(updatedSong: T, loader: () -> List<T>, writer: (List<T>) -> Unit) {
        synchronized(lock) {
            if (!_snapshot.value.loaded) {
                val initial = runCatching(loader).getOrDefault(emptyList())
                setSnapshotLocked(initial, bumpVersion = false)
            }
            val mutable = _snapshot.value.songs.toMutableList()
            val targetId = idOf(updatedSong)
            val idx = mutable.indexOfFirst { idOf(it) == targetId }
            if (idx >= 0) {
                mutable[idx] = updatedSong
            } else {
                mutable.add(updatedSong)
            }
            setSnapshotLocked(mutable, bumpVersion = true)
            pendingWriter = writer
            flushJob?.cancel()
            flushJob = scope.launch {
                if (debounceMs > 0L) delay(debounceMs)
                flushPendingLockedWrite()
            }
        }
    }

    /**
     * Immediately flushes any pending debounced write synchronously.
     */
    fun flushNow() {
        flushPendingLockedWrite()
    }

    private fun flushPendingLockedWrite() {
        val (songsToWrite, writer) = synchronized(lock) {
            val w = pendingWriter ?: return
            pendingWriter = null
            flushJob?.cancel()
            flushJob = null
            _snapshot.value.songs to w
        }
        runCatching { writer(songsToWrite) }
    }

    private fun setSnapshotLocked(songs: List<T>, bumpVersion: Boolean) {
        val map = HashMap<Long, T>(songs.size * 2)
        for (s in songs) {
            map[idOf(s)] = s
        }
        val nextVer = if (bumpVersion) _snapshot.value.version + 1L else _snapshot.value.version
        _snapshot.value = LibrarySnapshot(
            songs = songs,
            songsById = map,
            version = nextVer,
            loaded = true,
        )
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 2_000L
    }
}

/**
 * Application-wide singleton RAM cache for local (`songs_cache.json`) and remote
 * (`remote_songs_<id>.json`) song libraries.
 *
 * Eliminates repeated disk reads and Gson deserializations across `MusicProvider`,
 * `RemoteLibraryRepository`, `AndroidAutoBrowseDelegate`, and `ArtworkContentProvider`.
 */
object LibraryCache {
    private const val TAG = "LibraryCache"
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(Uri::class.java, UriTypeAdapter())
        .disableHtmlEscaping()
        .create()
    private val songListType = object : TypeToken<List<Song>>() {}.type

    private val globalVersionCounter = AtomicLong(0L)
    private val localStore = InMemorySongStore<Song>(idOf = { it.id }, scope = ioScope)
    private val remoteStores = ConcurrentHashMap<String, InMemorySongStore<Song>>()

    val localLibraryFlow: StateFlow<LibrarySnapshot<Song>> = localStore.snapshot

    fun globalVersion(): Long = globalVersionCounter.get()

    fun getLocalSongs(context: Context): List<Song> {
        val file = localCacheFile(context)
        val wasLoaded = localStore.currentSnapshot().loaded
        val songs = localStore.getOrLoad { readSongsJson(file) }
        if (!wasLoaded) globalVersionCounter.incrementAndGet()
        return songs
    }

    fun preloadLocalAsync(context: Context) {
        val appContext = context.applicationContext
        ioScope.launch { getLocalSongs(appContext) }
    }

    fun setLocalSongs(context: Context, songs: List<Song>) {
        val file = localCacheFile(context)
        localStore.replaceAll(songs) { toWrite -> writeSongsJson(file, toWrite) }
        globalVersionCounter.incrementAndGet()
    }

    fun updateLocalSong(context: Context, updatedSong: Song) {
        val file = localCacheFile(context)
        localStore.patchSong(
            updatedSong = updatedSong,
            loader = { readSongsJson(file) },
            writer = { toWrite -> writeSongsJson(file, toWrite) },
        )
        globalVersionCounter.incrementAndGet()
    }

    fun getRemoteSongs(context: Context, providerId: String): List<Song> {
        val store = remoteStores.computeIfAbsent(providerId) {
            InMemorySongStore(idOf = { it.id }, scope = ioScope)
        }
        val file = remoteCacheFile(context, providerId)
        val wasLoaded = store.currentSnapshot().loaded
        val songs = store.getOrLoad { readSongsJson(file) }
        if (!wasLoaded) globalVersionCounter.incrementAndGet()
        return songs
    }

    fun setRemoteSongs(context: Context, providerId: String, songs: List<Song>) {
        val store = remoteStores.computeIfAbsent(providerId) {
            InMemorySongStore(idOf = { it.id }, scope = ioScope)
        }
        val file = remoteCacheFile(context, providerId)
        store.replaceAll(songs) { toWrite -> writeSongsJson(file, toWrite) }
        globalVersionCounter.incrementAndGet()
    }

    /**
     * O(1) lookup by song ID across local and cached remote stores without touching disk after initial load.
     */
    fun findSongById(context: Context, songId: Long, remoteProviderIds: List<String> = emptyList()): Song? {
        if (!localStore.currentSnapshot().loaded) {
            getLocalSongs(context)
        }
        localStore.getById(songId)?.let { return it }

        for ((_, store) in remoteStores) {
            store.getById(songId)?.let { return it }
        }
        for (providerId in remoteProviderIds) {
            if (!remoteStores.containsKey(providerId)) {
                getRemoteSongs(context, providerId)
                remoteStores[providerId]?.getById(songId)?.let { return it }
            }
        }
        return null
    }

    fun flushAllPendingWrites() {
        localStore.flushNow()
        remoteStores.values.forEach { it.flushNow() }
    }

    private fun localCacheFile(context: Context): File =
        File(context.applicationContext.filesDir, "songs_cache.json")

    private fun remoteCacheFile(context: Context, providerId: String): File =
        File(context.applicationContext.filesDir, "remote_songs_${providerId}.json")

    private fun readSongsJson(file: File): List<Song> {
        if (!file.exists()) return emptyList()
        return runCatching {
            gson.fromJson<List<Song>>(file.readText(), songListType) ?: emptyList()
        }.onFailure {
            Log.w(TAG, "Failed reading ${file.name}: ${it.message}")
        }.getOrDefault(emptyList())
    }

    private fun writeSongsJson(file: File, songs: List<Song>) {
        runCatching {
            file.writeText(gson.toJson(songs))
        }.onFailure {
            Log.w(TAG, "Failed writing ${file.name}: ${it.message}")
        }
    }
}
