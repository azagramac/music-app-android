package dev.azagra.music.library

import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.kyant.taglib.AudioPropertiesReadStyle
import com.kyant.taglib.TagLib
import dev.azagra.music.data.MusicDatabase
import dev.azagra.music.data.SongOverride
import dev.azagra.music.tools.ArtworkContentProvider
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID
import kotlin.coroutines.resume

sealed class MetadataWriteResult {
    data object Success : MetadataWriteResult()
    data class NeedsWritePermission(val intentSender: IntentSender) : MetadataWriteResult()
    data object UnsupportedFormat : MetadataWriteResult()
    data class Failure(val reason: String) : MetadataWriteResult()
}

class MetadataManager(private val context: Context) {
    private val database = MusicDatabase.getDatabase(context)
    private val coversDir = File(context.filesDir, "covers")
    private val safetyBackupDir = File(context.cacheDir, "taglib_safety_backup")

    /**
     * Writes updated metadata and optional embedded front cover directly into the audio file
     * using native TagLib (`io.github.kyant0:taglib`).
     *
     * Audio stream bits, codec, sample rate, and bit depth are never re-encoded. A temporary
     * byte-for-byte safety backup is created before writing and automatically restored if any
     * write or post-write audio verification step fails.
     */
    suspend fun updateSongMetadata(
        song: Song,
        title: String,
        artist: String,
        album: String,
        genre: String?,
        coverUri: Uri?,
    ): MetadataWriteResult = withContext(Dispatchers.IO) {
        val mimeType = runCatching { context.contentResolver.getType(song.uri) }.getOrNull()
        if (!EditableAudioFormats.canEditSong(song, mimeType)) {
            return@withContext MetadataWriteResult.UnsupportedFormat
        }

        val preparedCover = if (coverUri != null) {
            prepareCoverImage(coverUri)
                ?: return@withContext MetadataWriteResult.Failure("Could not read selected cover image")
        } else {
            null
        }

        val pfd = when (val opened = openReadWriteDescriptor(song)) {
            is OpenWriteResult.Opened -> opened.pfd
            is OpenWriteResult.NeedsPermission -> return@withContext MetadataWriteResult.NeedsWritePermission(opened.intentSender)
            is OpenWriteResult.Failed -> return@withContext MetadataWriteResult.Failure(opened.reason)
        }

        val writeError: String? = pfd.use { descriptor ->
            writeSafelyWithTagLib(
                pfd = descriptor,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
                coverBytes = preparedCover?.first,
                coverMimeType = preparedCover?.second,
            )
        }

        if (writeError != null) {
            return@withContext MetadataWriteResult.Failure(writeError)
        }

        // Keep the audio file as the single source of truth: remove any legacy metadata/cover override
        clearLegacyMetadataOverride(song.id)

        // Notify MediaStore & rescan the modified file
        rescanModifiedFile(song)

        // Evict stale artwork cache entries for this song only
        if (preparedCover != null) {
            AudioThumbnailFetcher.markArtworkUpdated(song.uri)
            if (song.path.isNotBlank()) {
                AudioThumbnailFetcher.markArtworkUpdated(Uri.fromFile(File(song.path)))
            }
            evictCoilCacheForSong(song)
            ArtworkContentProvider.invalidateSong(context, song.id)
        }

        MetadataWriteResult.Success
    }

    suspend fun updateFavoriteStatus(songId: Long, isFavorite: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            val existing = database.songOverrideDao().getOverrideForSong(songId)
            val override = existing?.copy(isFavorite = isFavorite)
                ?: SongOverride(songId = songId, isFavorite = isFavorite)

            database.songOverrideDao().insertOverride(override)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error updating favorite status", e)
            false
        }
    }

    suspend fun clearMetadataOverride(songId: Long): Boolean = withContext(Dispatchers.IO) {
        clearLegacyMetadataOverride(songId)
    }

    private suspend fun clearLegacyMetadataOverride(songId: Long): Boolean {
        return try {
            val existing = database.songOverrideDao().getOverrideForSong(songId)
            File(coversDir, "cover_$songId.jpg").takeIf { it.exists() }?.delete()
            if (existing != null) {
                if (existing.isFavorite) {
                    database.songOverrideDao().insertOverride(
                        SongOverride(songId = songId, isFavorite = true)
                    )
                } else {
                    database.songOverrideDao().deleteOverride(existing)
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing legacy metadata override", e)
            false
        }
    }

    private fun writeSafelyWithTagLib(
        pfd: ParcelFileDescriptor,
        title: String,
        artist: String,
        album: String,
        genre: String?,
        coverBytes: ByteArray?,
        coverMimeType: String?,
    ): String? {
        val backupFile = createSafetyBackup(pfd)
            ?: return "Could not create temporary safety backup"

        return try {
            val beforeProps = runCatching {
                TagLib.getAudioProperties(pfd.dup().detachFd(), AudioPropertiesReadStyle.Fast)
            }.getOrNull()

            val existingMeta = runCatching {
                TagLib.getMetadata(pfd.dup().detachFd(), readPictures = coverBytes != null)
            }.getOrNull()

            val mergedProps = TagMetadataMerger.mergeProperties(
                existing = existingMeta?.propertyMap,
                title = title,
                artist = artist,
                album = album,
                genre = genre,
            )

            val savedTags = TagLib.savePropertyMap(pfd.dup().detachFd(), mergedProps)
            if (!savedTags) {
                restoreSafetyBackup(backupFile, pfd)
                return "TagLib could not save metadata tags"
            }

            if (coverBytes != null && coverMimeType != null) {
                val updatedPictures = TagMetadataMerger.replaceFrontCover(
                    existingPictures = existingMeta?.pictures?.toList().orEmpty(),
                    newCoverData = coverBytes,
                    mimeType = coverMimeType,
                )
                val savedPictures = TagLib.savePictures(pfd.dup().detachFd(), updatedPictures)
                if (!savedPictures) {
                    restoreSafetyBackup(backupFile, pfd)
                    return "TagLib could not save embedded cover art"
                }
            }

            val afterProps = runCatching {
                TagLib.getAudioProperties(pfd.dup().detachFd(), AudioPropertiesReadStyle.Fast)
            }.getOrNull()

            if (!TagMetadataMerger.isAudioIntact(beforeProps, afterProps)) {
                restoreSafetyBackup(backupFile, pfd)
                return "Audio integrity check failed after writing metadata"
            }

            null
        } catch (t: Throwable) {
            Log.e(TAG, "TagLib write failed, restoring safety backup", t)
            restoreSafetyBackup(backupFile, pfd)
            t.message ?: t::class.java.simpleName
        } finally {
            runCatching { backupFile.delete() }
        }
    }

    private fun createSafetyBackup(pfd: ParcelFileDescriptor): File? {
        return try {
            if (!safetyBackupDir.exists()) safetyBackupDir.mkdirs()
            val backup = File(safetyBackupDir, "${System.currentTimeMillis()}-${UUID.randomUUID()}.tmp")
            pfd.dup().use { dup ->
                FileInputStream(dup.fileDescriptor).use { input ->
                    input.channel.position(0L)
                    FileOutputStream(backup).use { output ->
                        input.copyTo(output, BUFFER_SIZE)
                    }
                }
            }
            if (backup.exists() && backup.length() > 0L) backup else {
                backup.delete()
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed creating safety backup", e)
            null
        }
    }

    private fun restoreSafetyBackup(backup: File, pfd: ParcelFileDescriptor): Boolean {
        return try {
            pfd.dup().use { dup ->
                FileOutputStream(dup.fileDescriptor).use { output ->
                    output.channel.position(0L)
                    output.channel.truncate(0L)
                    FileInputStream(backup).use { input ->
                        input.copyTo(output, BUFFER_SIZE)
                    }
                    output.fd.sync()
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed restoring safety backup", e)
            false
        }
    }

    private sealed class OpenWriteResult {
        data class Opened(val pfd: ParcelFileDescriptor) : OpenWriteResult()
        data class NeedsPermission(val intentSender: IntentSender) : OpenWriteResult()
        data class Failed(val reason: String) : OpenWriteResult()
    }

    private fun openReadWriteDescriptor(song: Song): OpenWriteResult {
        // 1. Try SAF tree first if the user granted persistent write access to their music folder
        openViaSafTree(song)?.let { return OpenWriteResult.Opened(it) }

        // 2. Try direct MediaStore/content URI read-write descriptor
        try {
            val pfd = context.contentResolver.openFileDescriptor(song.uri, "rw")
            if (pfd != null) {
                return OpenWriteResult.Opened(pfd)
            }
        } catch (_: SecurityException) {
            // Fall through to MediaStore.createWriteRequest
        } catch (_: FileNotFoundException) {
            // MediaStore may report permission denial as FileNotFoundException; fall through
        } catch (e: Exception) {
            return OpenWriteResult.Failed(e.message ?: "Could not open file for writing")
        }

        // 3. Request user write consent via MediaStore.createWriteRequest (Android 11+)
        if (song.uri.scheme == "content" && song.uri.authority == "media") {
            return try {
                val pendingIntent = MediaStore.createWriteRequest(
                    context.contentResolver,
                    listOf(song.uri),
                )
                OpenWriteResult.NeedsPermission(pendingIntent.intentSender)
            } catch (e: Exception) {
                OpenWriteResult.Failed(e.message ?: "Could not request write permission")
            }
        }

        return OpenWriteResult.Failed("Write access denied for this audio file")
    }

    private fun openViaSafTree(song: Song): ParcelFileDescriptor? {
        if (song.path.isBlank()) return null
        val folderUriStr = SettingsManager.getInstance(context).musicFolderUri ?: return null
        if (!folderUriStr.startsWith("content://")) return null

        return try {
            val rootDir = MusicFolderScope.resolveActiveRootFile(folderUriStr)
            val rootPath = MusicFolderScope.normalizeDirectoryPath(rootDir.absolutePath)
            val filePath = MusicFolderScope.normalizeDirectoryPath(song.path)
            if (!MusicFolderScope.isPathAllowed(filePath, rootPath)) return null

            val relative = filePath.removePrefix(rootPath).trimStart('/')
            if (relative.isBlank()) return null

            var current: DocumentFile? = DocumentFile.fromTreeUri(context, folderUriStr.toUri())
            if (current == null || !current.canWrite()) return null

            val segments = relative.split('/').filter { it.isNotBlank() }
            for (segment in segments) {
                current = current?.findFile(segment) ?: return null
            }
            val target = current ?: return null
            if (!target.isFile || !target.canWrite()) return null
            context.contentResolver.openFileDescriptor(target.uri, "rw")
        } catch (_: Exception) {
            null
        }
    }

    private fun prepareCoverImage(imageUri: Uri): Pair<ByteArray, String>? {
        return try {
            val rawBytes = context.contentResolver.openInputStream(imageUri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(BUFFER_SIZE)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_COVER_BYTES) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: return null

            if (rawBytes.isEmpty()) return null

            val detectedMime = TagMetadataMerger.detectImageMimeType(rawBytes)
            if (detectedMime == "image/jpeg" || detectedMime == "image/png") {
                return rawBytes to detectedMime
            }

            // Convert WebP/HEIF/etc. into standard JPEG so every music player and car head unit displays it
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
            try {
                val jpegOut = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, jpegOut)) return null
                jpegOut.toByteArray() to "image/jpeg"
            } finally {
                bitmap.recycle()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error preparing cover image", e)
            null
        }
    }

    private suspend fun rescanModifiedFile(song: Song) {
        runCatching { context.contentResolver.notifyChange(song.uri, null) }
        val path = song.path.takeIf { it.isNotBlank() && File(it).exists() } ?: return
        withTimeoutOrNull(RESCAN_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                MediaScannerConnection.scanFile(context, arrayOf(path), null) { _, _ ->
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
        }
    }

    private fun evictCoilCacheForSong(song: Song) {
        runCatching {
            val imageLoader = SingletonImageLoader.get(context)
            val keys = buildList {
                add(song.uri.toString())
                song.albumArtUri?.toString()?.let { add(it) }
                song.coverUrl?.takeIf { it.isNotBlank() }?.let { add(it) }
            }.distinct()

            imageLoader.memoryCache?.let { mem ->
                val toRemove = mem.keys.filter { memKey ->
                    keys.any { k -> memKey.key == k || memKey.key.contains(k) }
                }
                toRemove.forEach { mem.remove(it) }
                keys.forEach { mem.remove(MemoryCache.Key(it)) }
            }

            imageLoader.diskCache?.let { disk ->
                keys.forEach { disk.remove(it) }
            }
        }
    }

    private companion object {
        const val TAG = "MetadataManager"
        const val BUFFER_SIZE = 64 * 1024
        const val MAX_COVER_BYTES = 15 * 1024 * 1024
        const val RESCAN_TIMEOUT_MS = 5_000L
    }
}
