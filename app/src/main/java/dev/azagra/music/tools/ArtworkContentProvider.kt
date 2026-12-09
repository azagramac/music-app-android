package dev.azagra.music.tools
import androidx.core.graphics.scale
import androidx.core.net.toUri

import dev.azagra.music.library.LibraryCache
import dev.azagra.music.library.MusicProvider
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Size
import dev.azagra.music.providers.ProvidersManager
import dev.azagra.music.providers.RemoteLibraryRepository
import dev.azagra.music.providers.SharedHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Read-only exported ContentProvider serving cached 384x384 JPEG album artwork for
 * external media browsers such as Android Auto (`com.google.android.projection.gearhead`).
 */
class ArtworkContentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? =
        if (parseSongIdFromPath(uri.path) != null) "image/jpeg" else null

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!mode.contains("r") || mode.contains("w")) {
            throw SecurityException("Read-only artwork provider")
        }
        val ctx = context?.applicationContext
            ?: throw FileNotFoundException("Provider context unavailable")
        if (!isAllowedCaller(ctx.packageName, Process.myUid(), Binder.getCallingUid(), callingPackage)) {
            throw SecurityException("Unauthorized artwork access from ${callingPackage ?: "uid:${Binder.getCallingUid()}"}")
        }
        val songId = parseSongIdFromPath(uri.path)
            ?: throw FileNotFoundException("Invalid artwork URI: $uri")

        val cacheDir = cacheDirectory(ctx)
        val cacheFile = File(cacheDir, "song_${songId}.jpg")

        if (cacheFile.exists() && cacheFile.length() > 0L) {
            return ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        val now = System.currentTimeMillis()
        val missingAt = missingArtTimestamps[songId]
        if (missingAt != null && (now - missingAt) < MISSING_TTL_MS) {
            throw FileNotFoundException("No artwork cached for song $songId")
        }

        val lock = lockForSong(songId)
        synchronized(lock) {
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                return ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            val song = resolveSong(ctx, songId)
                ?: run {
                    missingArtTimestamps[songId] = System.currentTimeMillis()
                    throw FileNotFoundException("Song not found for artwork: $songId")
                }

            val rawBitmap = extractArtworkBitmap(ctx, song)
                ?: run {
                    missingArtTimestamps[songId] = System.currentTimeMillis()
                    throw FileNotFoundException("No embedded or folder artwork for song: $songId")
                }

            var scaledBitmap: Bitmap? = null
            try {
                scaledBitmap = scaleDownIfNeeded(rawBitmap, TARGET_SIZE_PX)
                writeJpegAtomically(scaledBitmap, cacheFile)
                missingArtTimestamps.remove(songId)
                maybePruneCache(cacheDir)
            } finally {
                if (scaledBitmap != null && scaledBitmap !== rawBitmap && !scaledBitmap.isRecycled) {
                    scaledBitmap.recycle()
                }
                if (!rawBitmap.isRecycled) {
                    rawBitmap.recycle()
                }
            }

            if (!cacheFile.exists() || cacheFile.length() == 0L) {
                throw FileNotFoundException("Failed to cache artwork for song: $songId")
            }
            return ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }
    }

    private fun resolveSong(ctx: Context, songId: Long): Song? {
        songIndex[songId]?.let { return it }

        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val cachedMissUntil = negativeCache[songId]
        if (cachedMissUntil != null) {
            if (nowElapsed < cachedMissUntil && negativeCacheLibraryVersion == LibraryCache.globalVersion()) {
                return null
            }
            negativeCache.remove(songId)
        }

        val current = runCatching { PlaybackManager.getInstance(ctx).currentSong }.getOrNull()
        if (current != null) {
            registerSong(current)
            if (current.id == songId) return current
        }

        val providerIds = runCatching { ProvidersManager.getInstance(ctx).providers.value.map { it.id } }
            .getOrDefault(emptyList())
        val found = LibraryCache.findSongById(ctx, songId, providerIds)
        if (found != null) {
            registerSong(found)
            return found
        }

        negativeCacheLibraryVersion = LibraryCache.globalVersion()
        negativeCache[songId] = nowElapsed + NEGATIVE_CACHE_TTL_MS
        return null
    }

    private fun extractArtworkBitmap(ctx: Context, song: Song): Bitmap? {
        // 1. Explicit cover URL or file/content override
        song.coverUrl?.takeIf { it.isNotBlank() }?.let { coverUrl ->
            loadBitmapFromCoverUrl(ctx, coverUrl)?.let { return it }
        }

        // 2. System MediaStore thumbnail
        if (song.uri.scheme == "content") {
            val thumb = runCatching {
                ctx.contentResolver.loadThumbnail(song.uri, Size(TARGET_SIZE_PX, TARGET_SIZE_PX), null)
            }.getOrNull()
            if (thumb != null) return thumb
        }

        // 3. Embedded picture via MediaMetadataRetriever
        val retriever = MediaMetadataRetriever()
        try {
            val hasFile = song.path.isNotBlank() && File(song.path).exists()
            if (hasFile) {
                retriever.setDataSource(song.path)
            } else {
                retriever.setDataSource(ctx, song.uri)
            }
            retriever.embeddedPicture?.let { picture ->
                decodeSampledBitmap(picture, TARGET_SIZE_PX)?.let { return it }
            }
        } catch (_: Throwable) {
            // Fall through to JAudioTagger
        } finally {
            runCatching { retriever.release() }
        }

        // 4. JAudioTagger embedded picture fallback (FLAC/DSF/WAV ID3 chunks, etc.)
        if (song.path.isNotBlank()) {
            val file = File(song.path)
            if (file.exists() && file.canRead()) {
                val tagArt = runCatching {
                    val audioFile = org.jaudiotagger.audio.AudioFileIO.read(file)
                    audioFile.tag?.firstArtwork?.binaryData
                }.getOrNull()
                if (tagArt != null && tagArt.isNotEmpty()) {
                    decodeSampledBitmap(tagArt, TARGET_SIZE_PX)?.let { return it }
                }

                // 5. Sibling folder artwork (cover.jpg, folder.jpg, etc.)
                findSiblingCoverFile(file)?.let { coverFile ->
                    runCatching { coverFile.readBytes() }.getOrNull()?.let { bytes ->
                        decodeSampledBitmap(bytes, TARGET_SIZE_PX)?.let { return it }
                    }
                }
            }
        }

        return null
    }

    private fun loadBitmapFromCoverUrl(ctx: Context, coverUrl: String): Bitmap? {
        val lower = coverUrl.lowercase()
        val bytes: ByteArray? = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> fetchHttpBytes(coverUrl)
            lower.startsWith("content://") -> runCatching {
                ctx.contentResolver.openInputStream(coverUrl.toUri())?.use { it.readBytes() }
            }.getOrNull()
            else -> {
                val path = if (lower.startsWith("file://")) coverUrl.toUri().path else coverUrl
                val file = path?.let(::File)
                if (file != null && file.exists() && file.isFile && file.canRead()) {
                    runCatching { file.readBytes() }.getOrNull()
                } else {
                    null
                }
            }
        }
        return if (bytes != null && bytes.isNotEmpty()) {
            decodeSampledBitmap(bytes, TARGET_SIZE_PX)
        } else {
            null
        }
    }

    private fun fetchHttpBytes(urlStr: String): ByteArray? {
        return try {
            val req = Request.Builder().url(urlStr).get().build()
            SharedHttpClient.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val out = ByteArrayOutputStream()
                resp.body.byteStream().use { input ->
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_REMOTE_IMAGE_BYTES) return null
                        out.write(buf, 0, read)
                    }
                }
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun findSiblingCoverFile(audioFile: File): File? {
        val parent = audioFile.parentFile ?: return null
        if (!parent.exists() || !parent.isDirectory) return null
        val files = parent.listFiles() ?: return null
        val byLowerName = HashMap<String, File>(files.size)
        for (f in files) {
            if (f.isFile && f.length() > 0L) {
                byLowerName[f.name.lowercase()] = f
            }
        }
        for (candidate in SIBLING_COVER_NAMES) {
            byLowerName[candidate]?.let { return it }
        }
        return null
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqMaxDim: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var inSampleSize = 1
        while ((rawW / inSampleSize) > reqMaxDim * 2 || (rawH / inSampleSize) > reqMaxDim * 2) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        }.getOrNull()
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = w.toFloat() / h.toFloat()
        val targetW = if (ratio >= 1f) maxDim else (maxDim * ratio).toInt().coerceAtLeast(1)
        val targetH = if (ratio >= 1f) (maxDim / ratio).toInt().coerceAtLeast(1) else maxDim
        return runCatching { bitmap.scale(targetW, targetH) }
            .getOrDefault(bitmap)
    }

    private fun writeJpegAtomically(bitmap: Bitmap, targetFile: File) {
        targetFile.parentFile?.mkdirs()
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            FileOutputStream(tempFile).use { fos ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)) {
                    throw IllegalStateException("Bitmap JPEG compress failed")
                }
                fos.fd.sync()
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { tempFile.delete() }
            throw t
        }
    }

    private fun maybePruneCache(cacheDir: File) {
        if (writeCounter.incrementAndGet() % PRUNE_INTERVAL != 0) return
        runCatching {
            val files = cacheDir.listFiles { file ->
                file.isFile && !file.name.endsWith(".tmp")
            } ?: return
            var totalBytes = files.sumOf { it.length() }
            if (files.size <= MAX_CACHE_FILES && totalBytes <= MAX_CACHE_BYTES) return

            val sortedOldestFirst = files.sortedBy { it.lastModified() }
            var remainingCount = files.size
            for (file in sortedOldestFirst) {
                if (remainingCount <= MAX_CACHE_FILES && totalBytes <= MAX_CACHE_BYTES) break
                val len = file.length()
                if (file.delete()) {
                    totalBytes -= len
                    remainingCount--
                }
            }
        }
    }

    companion object {
        const val AUTHORITY = "dev.azagra.music.artwork"
        private const val CACHE_DIR_NAME = "aa_art_cache"
        private const val TARGET_SIZE_PX = 384
        private const val JPEG_QUALITY = 85
        private const val MAX_REMOTE_IMAGE_BYTES = 4 * 1024 * 1024
        private const val MISSING_TTL_MS = 5 * 60 * 1000L
        private const val MAX_CACHE_FILES = 400
        private const val MAX_CACHE_BYTES = 25L * 1024L * 1024L
        private const val PRUNE_INTERVAL = 50

        private val SONG_PATH_REGEX = Regex("^/song/(-?\\d+)$")
        private val SIBLING_COVER_NAMES = listOf(
            "cover.jpg",
            "cover.jpeg",
            "cover.png",
            "folder.jpg",
            "folder.jpeg",
            "folder.png",
            "front.jpg",
            "front.png",
            "album.jpg",
            "album.png",
        )

        private val songIndex = ConcurrentHashMap<Long, Song>()
        private val missingArtTimestamps = ConcurrentHashMap<Long, Long>()
        private val stripedLocks = Array(64) { Any() }
        private val writeCounter = AtomicInteger(0)

        private fun lockForSong(songId: Long): Any =
            stripedLocks[(songId.hashCode() and Int.MAX_VALUE) % stripedLocks.size]

        private fun cacheDirectory(context: Context): File =
            File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }

        fun buildSongArtworkUriString(songId: Long): String =
            "content://$AUTHORITY/song/$songId"

        fun parseSongIdFromPath(path: String?): Long? {
            if (path.isNullOrBlank()) return null
            val match = SONG_PATH_REGEX.matchEntire(path) ?: return null
            return match.groupValues[1].toLongOrNull()
        }

        fun uriForSong(songId: Long): Uri =
            buildSongArtworkUriString(songId).toUri()

        private const val NEGATIVE_CACHE_TTL_MS = 30_000L
        private val negativeCache = java.util.concurrent.ConcurrentHashMap<Long, Long>()
        @Volatile private var negativeCacheLibraryVersion: Long = -1L

        fun clearNegativeCache() {
            negativeCache.clear()
        }

        fun registerSong(song: Song) {
            songIndex[song.id] = song
            negativeCache.remove(song.id)
        }

        fun registerSongs(songs: Collection<Song>) {
            for (song in songs) {
                songIndex[song.id] = song
                negativeCache.remove(song.id)
            }
        }

        fun invalidateSong(context: Context, songId: Long) {
            missingArtTimestamps.remove(songId)
            val cacheFile = File(cacheDirectory(context), "song_${songId}.jpg")
            runCatching { cacheFile.delete() }
        }

        internal fun isAllowedCaller(
            ownPackage: String,
            ownUid: Int,
            callingUid: Int,
            callingPackage: String?,
        ): Boolean {
            if (callingUid == ownUid || callingUid == Process.SYSTEM_UID) return true
            val pkg = callingPackage?.trim().orEmpty()
            if (pkg.isEmpty()) return false
            if (pkg == ownPackage) return true
            if (MusicService.isAndroidAutoPackage(pkg)) return true
            return pkg in ALLOWED_CALLER_PACKAGES
        }

        private val ALLOWED_CALLER_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.bluetooth",
            "com.google.android.googlequicksearchbox",
            "com.google.android.wearable.app",
        )
    }
}
