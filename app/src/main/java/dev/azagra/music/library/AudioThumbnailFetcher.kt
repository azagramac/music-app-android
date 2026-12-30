package dev.azagra.music.library

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri as AndroidUri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.net.toUri
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.size.pxOrElse
import com.kyant.taglib.TagLib
import java.util.concurrent.ConcurrentHashMap

class AudioThumbnailFetcher(
    private val uri: AndroidUri,
    private val options: Options,
    private val context: Context
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        val preferDirectEmbedded = isArtworkRecentlyUpdated(uri)

        // 0. If this file's embedded artwork was recently updated, read directly from the file
        // via TagLib first so stale system .thumbnails from ContentResolver.loadThumbnail() never win.
        if (preferDirectEmbedded) {
            fetchViaTagLib()?.let { return it }
        }

        // 1. Try modern ContentResolver.loadThumbnail (fast, system-cached, per-song correct)
        if (!preferDirectEmbedded && uri.scheme == "content") {
            val thumbnail = runCatching {
                val width = options.size.width.pxOrElse { 1024 }
                val height = options.size.height.pxOrElse { 1024 }
                context.contentResolver.loadThumbnail(uri, android.util.Size(width, height), null)
            }.getOrNull()

            if (thumbnail != null) {
                return ImageFetchResult(
                    image = thumbnail.asImage(),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        }

        // 2. Fallback to embedded picture via MediaMetadataRetriever (works for content:// and file://)
        val retriever = MediaMetadataRetriever()
        try {
            if (uri.scheme == "file") {
                val path = uri.path
                if (path != null && java.io.File(path).exists()) {
                    retriever.setDataSource(path)
                } else {
                    retriever.setDataSource(context, uri)
                }
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.embeddedPicture?.let { picture ->
                val bitmap = BitmapFactory.decodeByteArray(picture, 0, picture.size)
                if (bitmap != null) {
                    return ImageFetchResult(
                        image = bitmap.asImage(),
                        isSampled = false,
                        dataSource = DataSource.DISK
                    )
                }
            }
        } catch (_: Exception) {
            // ignore
        } finally {
            runCatching { retriever.release() }
        }

        // 3. Fallback to Jaudiotagger (works for WAV with ID3 chunks, DSF, FLAC, etc. where MediaMetadataRetriever fails)
        try {
            var filePath: String? = if (uri.scheme == "file") uri.path else null
            if (filePath == null && uri.scheme == "content") {
                context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                        if (idx != -1) filePath = cursor.getString(idx)
                    }
                }
            }
            if (!filePath.isNullOrBlank()) {
                val file = java.io.File(filePath)
                if (file.exists() && file.canRead()) {
                    val audioFile = org.jaudiotagger.audio.AudioFileIO.read(file)
                    val artwork = audioFile.tag?.firstArtwork?.binaryData
                    if (artwork != null && artwork.isNotEmpty()) {
                        val bitmap = runCatching {
                            BitmapFactory.decodeByteArray(artwork, 0, artwork.size)
                        }.getOrNull()
                        if (bitmap != null) {
                            return ImageFetchResult(
                                image = bitmap.asImage(),
                                isSampled = false,
                                dataSource = DataSource.DISK
                            )
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // ignore
        }

        // Fallback returns null if no embedded thumbnail or picture exists
        return null
    }

    private fun fetchViaTagLib(): FetchResult? {
        return try {
            val pfd = if (uri.scheme == "file") {
                val path = uri.path ?: return null
                val file = java.io.File(path)
                if (!file.exists() || !file.canRead()) return null
                android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            } ?: return null

            pfd.use { descriptor ->
                val frontCover = TagLib.getFrontCover(descriptor.dup().detachFd()) ?: return null
                if (frontCover.data.isEmpty()) return null
                val bitmap = BitmapFactory.decodeByteArray(frontCover.data, 0, frontCover.data.size)
                    ?: return null
                ImageFetchResult(
                    image = bitmap.asImage(),
                    isSampled = false,
                    dataSource = DataSource.DISK,
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        private val recentlyUpdatedUris = ConcurrentHashMap<String, Long>()
        private val artworkVersions = mutableStateMapOf<String, Long>()
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        fun markArtworkUpdated(uri: AndroidUri) {
            val key = uri.toString()
            val version = System.currentTimeMillis()
            recentlyUpdatedUris[key] = version
            if (Looper.myLooper() == Looper.getMainLooper()) {
                artworkVersions[key] = version
            } else {
                mainHandler.post { artworkVersions[key] = version }
            }
        }

        fun isArtworkRecentlyUpdated(uri: AndroidUri): Boolean =
            recentlyUpdatedUris.containsKey(uri.toString())

        /**
         * Compose-observable artwork revision for a specific URI/ImageRequest.
         * Reading this inside a song cover composable subscribes ONLY that song's key,
         * triggering zero recompositions for untouched rows in lists.
         */
        fun artworkVersionFor(model: Any?): Long {
            val key = when (model) {
                is ImageRequest -> model.data.toString()
                else -> model?.toString()
            } ?: return 0L
            return artworkVersions[key] ?: 0L
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val scheme = data.scheme
            if (scheme == "content" || scheme == "file") {
                val raw = data.toString()
                val androidUri = runCatching { raw.toUri() }.getOrNull() ?: return null
                val str = raw.lowercase()
                val isAudio = str.contains("audio") ||
                        str.endsWith(".mp3") ||
                        str.endsWith(".flac") ||
                        str.endsWith(".wav") ||
                        str.endsWith(".ogg") ||
                        str.endsWith(".m4a") ||
                        str.endsWith(".opus") ||
                        str.endsWith(".aac") ||
                        runCatching { context.contentResolver.getType(androidUri)?.startsWith("audio/") == true }.getOrDefault(false)
                if (isAudio) {
                    return AudioThumbnailFetcher(androidUri, options, context)
                }
            }
            return null
        }
    }
}
