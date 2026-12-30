package dev.azagra.music.library

import dev.azagra.music.tools.Song

/**
 * Single source of truth for audio formats that support direct in-file metadata & cover writing
 * via TagLib (`io.github.kyant0:taglib`).
 *
 * Explicitly excludes `.wav` (by both extension and MIME type) and non-local/virtual tracks
 * (remote streams and CUE sheet virtual tracks).
 */
object EditableAudioFormats {

    val supportedExtensions: Set<String> = setOf(
        "mp3",
        "mp2",
        "aac",
        "m4a",
        "m4b",
        "m4p",
        "m4r",
        "mp4",
        "flac",
        "ogg",
        "oga",
        "opus",
        "aif",
        "aiff",
        "aifc",
        "wma",
        "asf",
        "ape",
        "wv",
        "dsf",
        "dff",
        "mka",
    )

    val blockedExtensions: Set<String> = setOf(
        "wav",
        "wave",
    )

    val blockedMimeTypes: Set<String> = setOf(
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/vnd.wave",
    )

    fun canEdit(extension: String?, mimeType: String? = null): Boolean {
        val ext = extension?.trim()?.trimStart('.')?.lowercase().orEmpty()
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (ext in blockedExtensions || mime in blockedMimeTypes) return false
        if (ext.isNotEmpty()) return ext in supportedExtensions
        return false
    }

    fun canEditPath(path: String?, mimeType: String? = null): Boolean {
        if (path.isNullOrBlank()) return false
        val ext = path.substringAfterLast('/', path).substringAfterLast('.', "")
        return canEdit(ext, mimeType)
    }

    fun canEditSong(song: Song, mimeType: String? = null): Boolean {
        val scheme = song.uri.scheme?.lowercase()
        val isRemote = song.providerId != null ||
            song.remoteId != null ||
            scheme == "http" || scheme == "https" || scheme == "rtsp"
        if (isRemote || song.cueStartMs != null || song.cueEndMs != null || !song.cueSheetPath.isNullOrBlank()) {
            return false
        }
        if (song.path.isNotBlank()) return canEditPath(song.path, mimeType)
        val formatExt = song.format.lowercase().trim()
        return canEdit(formatExt, mimeType)
    }
}
