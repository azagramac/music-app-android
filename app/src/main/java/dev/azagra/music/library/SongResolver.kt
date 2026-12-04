package dev.azagra.music.library

import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import android.content.ContentUris
import dev.azagra.music.core.runSafeUnit
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import dev.azagra.music.R
import dev.azagra.music.audio.AudioCodecInspector
import dev.azagra.music.audio.AudioQualityTier
import java.io.File
import kotlin.math.abs

object SongResolver {
    private const val TAG = "SongResolver"

    fun resolveSongFromUri(context: Context, uri: Uri): Song? {
        // 1. Check if it's already a MediaStore URI with ID
        val parsedId = runCatching {
            if (uri.authority == "media" || uri.toString().contains("audio/media")) {
                ContentUris.parseId(uri)
            } else null
        }.getOrNull()

        val provider = MusicProvider(context)
        val cachedSongs = runCatching { provider.getCachedSongs() }.getOrDefault(emptyList())

        if (parsedId != null && parsedId > 0) {
            val cached = cachedSongs.find { it.id == parsedId }
            if (cached != null) return cached
        }

        // 2. Check if cached by matching URI or file path
        val uriStr = uri.toString()
        val pathStr = uri.path
        val cachedMatch = cachedSongs.find { 
            it.uri == uri || (pathStr != null && it.path.isNotBlank() && it.path == pathStr) 
        }
        if (cachedMatch != null) return cachedMatch

        // 3. Fallback: Parse directly via MediaMetadataRetriever and ContentResolver
        return parseFromMetadata(context, uri, parsedId)
    }

    private fun parseFromMetadata(context: Context, uri: Uri, existingId: Long?): Song? {
        val scheme = uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https" || scheme == "rtsp") {
            return buildRemoteStreamSong(context, uri, existingId)
        }

        val retriever = MediaMetadataRetriever()
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var duration = 0L
        var genre: String? = null
        var bitrate: Int? = null
        var rawTrackNumber = 0
        var discTagStr: String? = null
        var mimeType: String? = null

        try {
            if (scheme == "file") {
                val path = uri.path
                if (path != null && File(path).exists()) {
                    retriever.setDataSource(path)
                } else {
                    retriever.setDataSource(context, uri)
                }
            } else {
                retriever.setDataSource(context, uri)
            }

            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()
            rawTrackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.substringBefore("/")?.trim()?.toIntOrNull() ?: 0
            discTagStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
            mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting metadata with retriever for $uri", e)
        } finally {
            runCatching { retriever.release() }
        }

        // Determine file name and extension
        var fileName: String? = null
        if (scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1) fileName = cursor.getString(nameIndex)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed resolving display name from content resolver", e)
            }
        }
        if (fileName.isNullOrBlank()) {
            fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "audio_track"
        }

        val nameWithoutExt = fileName.substringBeforeLast(".")
        val extension = fileName.substringAfterLast(".", "").lowercase()

        var resolvedPath: String = if (scheme == "file") uri.path ?: "" else ""
        if (resolvedPath.isEmpty() && scheme == "content") {
            runSafeUnit("SongResolver", "queryContentPath") {
                context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                        if (idx != -1) {
                            val path = cursor.getString(idx)
                            if (!path.isNullOrBlank()) resolvedPath = path
                        }
                    }
                }
            }
        }

        val resolvedFile = resolvedPath.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() && it.canRead() }
        val inspectedCodec = if (resolvedFile != null && (extension == "m4a" || extension in AudioCodecInspector.LOSSLESS_EXTENSIONS)) {
            AudioCodecInspector.inspectAudioFile(resolvedFile, extension)
        } else null
        var sampleRate: Int? = inspectedCodec?.sampleRate
        var bitDepth: Int? = inspectedCodec?.bitDepth

        // Jaudiotagger fallback for formats where MediaMetadataRetriever fails or metadata is incomplete
        if (resolvedFile != null && (title.isNullOrBlank() || artist.isNullOrBlank() || album.isNullOrBlank() || extension == "wav" || extension == "aif" || extension == "aiff" || extension == "m4a")) {
            try {
                val audioFile = org.jaudiotagger.audio.AudioFileIO.read(resolvedFile)
                val tag = audioFile.tag
                if (tag != null) {
                    val tTitle = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.TITLE) }.getOrNull()?.trim()
                    val tArtist = runCatching {
                        val a = tag.getFirst(org.jaudiotagger.tag.FieldKey.ARTIST)?.trim()
                        if (!a.isNullOrBlank()) a else tag.getFirst(org.jaudiotagger.tag.FieldKey.ALBUM_ARTIST)?.trim()
                    }.getOrNull()
                    val tAlbum = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.ALBUM) }.getOrNull()?.trim()
                    val tGenre = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.GENRE) }.getOrNull()?.trim()
                    val tTrack = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.TRACK) }.getOrNull()?.trim()
                    val tDisc = runCatching { tag.getFirst(org.jaudiotagger.tag.FieldKey.DISC_NO) }.getOrNull()?.trim()

                    if (!tTitle.isNullOrBlank()) title = tTitle
                    if (!tArtist.isNullOrBlank() && (artist.isNullOrBlank() || artist.equals("<unknown>", ignoreCase = true) || extension == "wav" || extension == "aif" || extension == "aiff")) artist = tArtist
                    if (!tAlbum.isNullOrBlank() && (album.isNullOrBlank() || album.equals("<unknown>", ignoreCase = true) || extension == "wav" || extension == "aif" || extension == "aiff")) album = tAlbum
                    if (!tGenre.isNullOrBlank() && genre.isNullOrBlank()) genre = tGenre
                    if (!tTrack.isNullOrBlank() && rawTrackNumber == 0) {
                        rawTrackNumber = tTrack.substringBefore("/").toIntOrNull() ?: rawTrackNumber
                    }
                    if (!tDisc.isNullOrBlank()) {
                        discTagStr = tDisc
                    }
                }
                val header = audioFile.audioHeader
                if (duration == 0L) duration = header.trackLength * 1000L
                if (bitrate == null) bitrate = (header.bitRateAsNumber * 1000).toInt()
                if (sampleRate == null) sampleRate = header.sampleRateAsNumber.takeIf { it > 0 }
                if (bitDepth == null) bitDepth = header.bitsPerSample.takeIf { it > 0 }
            } catch (_: Throwable) {
                // ignore
            }
        }

        val finalTitle = if (!title.isNullOrBlank()) CharsetUtils.sanitizeText(title) else nameWithoutExt
        val finalArtist = if (!artist.isNullOrBlank()) CharsetUtils.sanitizeText(artist) else context.getString(R.string.unknown_artist)
        val finalAlbum = if (!album.isNullOrBlank()) CharsetUtils.sanitizeText(album) else context.getString(R.string.unknown_album)

        val filePath = resolvedPath
        val folderName = if (filePath.isNotBlank()) {
            filePath.substringBeforeLast("/").substringAfterLast("/").ifEmpty { "Downloads" }
        } else {
            "Downloads"
        }

        val format = when (extension) {
            "mp3" -> "MP3"
            "flac" -> "FLAC"
            "wav" -> "WAV"
            "aac" -> "AAC"
            "m4a" -> inspectedCodec?.formatLabel ?: if ((bitrate ?: 0) > 400_000) "ALAC" else "AAC"
            "ogg" -> "OGG"
            "opus" -> "OPUS"
            "wma" -> "WMA"
            "alac" -> "ALAC"
            "dsf", "dff" -> "DSD"
            "aif", "aiff" -> "AIFF"
            "ape" -> "APE"
            "wv" -> "WV"
            "mid", "midi" -> "MIDI"
            else -> when {
                mimeType?.contains("flac", ignoreCase = true) == true -> "FLAC"
                mimeType?.contains("alac", ignoreCase = true) == true -> "ALAC"
                mimeType?.contains("aiff", ignoreCase = true) == true -> "AIFF"
                mimeType?.contains("midi", ignoreCase = true) == true -> "MIDI"
                mimeType?.contains("ogg", ignoreCase = true) == true -> "OGG"
                mimeType?.contains("mp4", ignoreCase = true) == true || mimeType?.contains("m4a", ignoreCase = true) == true -> "AAC"
                mimeType?.contains("wav", ignoreCase = true) == true -> "WAV"
                else -> extension.uppercase().ifEmpty { "AUDIO" }
            }
        }

        val qualityTier = AudioQualityTier.classify(
            format = format,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            bitrate = bitrate,
            isLossless = null,
            extension = extension,
            settings = SettingsManager.getInstance(context),
        )
        val isHiRes = qualityTier == AudioQualityTier.HI_RES
        val isHiFi = qualityTier.isLosslessTier

        val discAndTrack = AudioCodecInspector.parseDiscAndTrack(
            rawTrack = rawTrackNumber,
            mediaStoreDisc = null,
            tagDisc = discTagStr,
        )

        // Stable non-zero synthetic ID for external files
        val id = existingId ?: -abs(uri.toString().hashCode().toLong().let { if (it == 0L) 1L else it })

        return Song(
            id = id,
            albumId = -1L,
            title = finalTitle,
            artist = finalArtist,
            album = finalAlbum,
            duration = duration,
            uri = uri,
            path = filePath,
            dateAdded = System.currentTimeMillis(),
            albumArtUri = uri,
            genre = genre,
            folderName = folderName,
            isHiFi = isHiFi,
            coverUrl = null,
            isFavorite = false,
            lyrics = null,
            format = format,
            bitrate = bitrate,
            trackNumber = discAndTrack.trackNumber,
            isHiRes = isHiRes,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            discNumber = discAndTrack.discNumber,
        )
    }

    private fun buildRemoteStreamSong(context: Context, uri: Uri, existingId: Long?): Song {
        val rawSegment = uri.lastPathSegment?.substringAfterLast("/")?.takeIf { it.isNotBlank() }
        val ext = rawSegment?.substringAfterLast('.', "")?.lowercase() ?: ""
        val format = when {
            ext == "m3u8" -> "HLS"
            ext == "ism" || ext == "isml" || uri.toString().contains("/manifest", ignoreCase = true) -> "SmoothStreaming"
            uri.scheme.equals("rtsp", ignoreCase = true) -> "RTSP"
            ext == "mid" || ext == "midi" -> "MIDI"
            ext.isNotBlank() && ext.length <= 6 -> ext.uppercase()
            else -> "STREAM"
        }
        val title = rawSegment?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: uri.host
            ?: "Audio Stream"
        val host = uri.host ?: context.getString(R.string.unknown_artist)
        val id = existingId ?: -abs(uri.toString().hashCode().toLong().let { if (it == 0L) 1L else it })
        val qualityTier = AudioQualityTier.classify(
            format = format,
            sampleRate = null,
            bitDepth = null,
            bitrate = null,
            isLossless = null,
            extension = ext,
            settings = SettingsManager.getInstance(context),
        )
        return Song(
            id = id,
            albumId = -1L,
            title = title,
            artist = host,
            album = format,
            duration = 0L,
            uri = uri,
            path = "",
            dateAdded = System.currentTimeMillis(),
            albumArtUri = null,
            genre = null,
            folderName = "Stream",
            isHiFi = qualityTier.isLosslessTier,
            coverUrl = null,
            isFavorite = false,
            lyrics = null,
            format = format,
            bitrate = null,
            trackNumber = 0,
            isHiRes = qualityTier == AudioQualityTier.HI_RES,
        )
    }

    fun resolveSiblingSongs(context: Context, currentSong: Song, cachedSongs: List<Song> = emptyList()): List<Song> {
        val scheme = currentSong.uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https" || scheme == "rtsp") {
            return listOf(currentSong)
        }
        if (currentSong.path.isNotBlank()) {
            val file = File(currentSong.path)
            val parent = file.parentFile
            if (parent != null && parent.isDirectory && parent.canRead()) {
                val audioExtensions = AudioCodecInspector.SUPPORTED_AUDIO_EXTENSIONS
                val files = parent.listFiles { f ->
                    f.isFile && f.extension.lowercase() in audioExtensions
                }?.sortedBy { it.name } ?: emptyList()

                if (files.size > 1) {
                    val unknownArtist = context.getString(R.string.unknown_artist)
                    val unknownAlbum = context.getString(R.string.unknown_album)
                    return files.map { f ->
                        if (f.absolutePath == file.absolutePath) {
                            currentSong
                        } else {
                            val cached = cachedSongs.find { it.path == f.absolutePath }
                            cached ?: Song(
                                id = -abs(f.absolutePath.hashCode().toLong().let { if (it == 0L) 1L else it }),
                                albumId = -1L,
                                title = f.nameWithoutExtension,
                                artist = unknownArtist,
                                album = unknownAlbum,
                                duration = 0L,
                                uri = Uri.fromFile(f),
                                path = f.absolutePath,
                                albumArtUri = Uri.fromFile(f),
                                folderName = parent.name,
                                format = f.extension.uppercase()
                            )
                        }
                    }
                }
            }
        }
        return listOf(currentSong)
    }

    data class ResolvedPlayback(
        val song: Song,
        val queue: List<Song>,
        val playlistName: String,
        val playlistId: Long
    )

    fun resolvePlaybackQueue(context: Context, currentSong: Song): ResolvedPlayback {
        val provider = MusicProvider(context)
        val cachedSongs = runCatching { provider.getCachedSongs() }.getOrDefault(emptyList())

        val unknownArtist = context.getString(R.string.unknown_artist)
        val inLibrarySong = cachedSongs.find {
            it.id == currentSong.id ||
            it.uri == currentSong.uri ||
            (currentSong.path.isNotBlank() && it.path == currentSong.path) ||
            (currentSong.title.isNotBlank() && !currentSong.title.equals(unknownArtist, ignoreCase = true) &&
             currentSong.artist.isNotBlank() && !currentSong.artist.equals(unknownArtist, ignoreCase = true) &&
             it.title.equals(currentSong.title, ignoreCase = true) && it.artist.equals(currentSong.artist, ignoreCase = true))
        }

        if (inLibrarySong != null && cachedSongs.isNotEmpty()) {
            return ResolvedPlayback(
                song = inLibrarySong,
                queue = cachedSongs,
                playlistName = "ALL",
                playlistId = -100L
            )
        }

        val siblings = resolveSiblingSongs(context, currentSong, cachedSongs)
        return ResolvedPlayback(
            song = currentSong,
            queue = siblings,
            playlistName = currentSong.folderName.ifBlank { "External" },
            playlistId = currentSong.folderName.hashCode().toLong()
        )
    }
}
