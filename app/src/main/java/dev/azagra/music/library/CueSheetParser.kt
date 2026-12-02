package dev.azagra.music.library

import dev.azagra.music.tools.Song
import android.net.Uri
import java.io.File
import java.nio.charset.Charset
import kotlin.math.abs
import kotlin.math.roundToLong

data class ParsedCueTrack(
    val trackNumber: Int,
    val title: String,
    val performer: String?,
    val fileName: String,
    val startMs: Long,
)

data class ParsedCueSheet(
    val albumTitle: String,
    val albumPerformer: String?,
    val genre: String?,
    val discNumber: Int,
    val tracks: List<ParsedCueTrack>,
)

/**
 * Lightweight CUE sheet parser supporting multi-track CD images (FLAC/WAV/APE/WV + .cue)
 * and multi-disc album metadata.
 */
object CueSheetParser {

    fun parseIndexTimestampMs(timestamp: String): Long? {
        val parts = timestamp.trim().split(":")
        if (parts.size != 3) return null
        val minutes = parts[0].toLongOrNull() ?: return null
        val seconds = parts[1].toLongOrNull() ?: return null
        val frames = parts[2].toLongOrNull() ?: return null
        if (minutes < 0 || seconds < 0 || frames < 0) return null
        val frameMs = (frames * 1000.0 / 75.0).roundToLong()
        return minutes * 60_000L + seconds * 1_000L + frameMs
    }

    fun parseCueContent(cueText: String, fallbackAlbumTitle: String = ""): ParsedCueSheet {
        var albumTitle = fallbackAlbumTitle
        var albumPerformer: String? = null
        var genre: String? = null
        var discNumber = 0
        var currentFile = ""

        var inTrack = false
        var currentTrackNum = 0
        var currentTrackTitle: String? = null
        var currentTrackPerformer: String? = null
        var currentTrackIndex01: Long? = null
        val tracks = mutableListOf<ParsedCueTrack>()

        fun flushCurrentTrack() {
            val startMs = currentTrackIndex01
            if (inTrack && currentTrackNum > 0 && startMs != null) {
                tracks.add(
                    ParsedCueTrack(
                        trackNumber = currentTrackNum,
                        title = currentTrackTitle?.takeIf { it.isNotBlank() } ?: "Track $currentTrackNum",
                        performer = currentTrackPerformer,
                        fileName = currentFile,
                        startMs = startMs,
                    )
                )
            }
            currentTrackNum = 0
            currentTrackTitle = null
            currentTrackPerformer = null
            currentTrackIndex01 = null
        }

        cueText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim().trimStart('\uFEFF')
            if (line.isEmpty()) return@forEach
            val upper = line.uppercase()
            when {
                upper.startsWith("REM GENRE ") -> {
                    genre = unquote(line.substring(10))
                }
                upper.startsWith("REM DISCNUMBER ") -> {
                    discNumber = line.substring(15).trim().toIntOrNull()?.coerceAtLeast(0) ?: discNumber
                }
                upper.startsWith("FILE ") -> {
                    flushCurrentTrack()
                    inTrack = false
                    currentFile = extractFileName(line.substring(5))
                }
                upper.startsWith("TRACK ") -> {
                    flushCurrentTrack()
                    inTrack = true
                    val tokens = line.split(Regex("\\s+"))
                    currentTrackNum = tokens.getOrNull(1)?.toIntOrNull() ?: 0
                }
                upper.startsWith("TITLE ") -> {
                    val value = unquote(line.substring(6))
                    if (inTrack) currentTrackTitle = value else albumTitle = value
                }
                upper.startsWith("PERFORMER ") -> {
                    val value = unquote(line.substring(10))
                    if (inTrack) currentTrackPerformer = value else albumPerformer = value
                }
                upper.startsWith("INDEX 01 ") || upper.startsWith("INDEX 1 ") -> {
                    val ts = line.substringAfter("01 ", line.substringAfter("1 ", "")).trim()
                    currentTrackIndex01 = parseIndexTimestampMs(ts)
                }
            }
        }
        flushCurrentTrack()

        return ParsedCueSheet(
            albumTitle = albumTitle,
            albumPerformer = albumPerformer,
            genre = genre,
            discNumber = discNumber,
            tracks = tracks,
        )
    }

    /**
     * Expands monolithic audio files accompanied by sibling `.cue` sheets into individual clipped [Song] tracks.
     */
    fun expandCueSheetsForSongs(songs: List<Song>): List<Song> {
        if (songs.isEmpty()) return songs
        val byParentDir = songs.filter { it.path.isNotBlank() }.groupBy { File(it.path).parentFile?.absolutePath }
        val replacedIds = mutableSetOf<Long>()
        val expandedTracks = mutableListOf<Song>()

        for ((dirPath, dirSongs) in byParentDir) {
            if (dirPath.isNullOrBlank()) continue
            val dir = File(dirPath)
            if (!dir.isDirectory || !dir.canRead()) continue
            val cueFiles = dir.listFiles { f -> f.isFile && f.extension.equals("cue", ignoreCase = true) }
                ?: continue

            for (cueFile in cueFiles) {
                val cueContent = readCueTextSafe(cueFile) ?: continue
                val parsed = parseCueContent(cueContent, fallbackAlbumTitle = cueFile.nameWithoutExtension)
                if (parsed.tracks.size < 2) continue

                val tracksByFile = parsed.tracks.groupBy { it.fileName }
                for ((refFileName, fileTracks) in tracksByFile) {
                    if (fileTracks.size < 2) continue
                    val targetSong = findMatchingAudioSong(dirSongs, refFileName, cueFile.nameWithoutExtension)
                        ?: continue
                    if (targetSong.duration <= 0L) continue

                    replacedIds.add(targetSong.id)
                    val sortedTracks = fileTracks.sortedBy { it.startMs }
                    for (i in sortedTracks.indices) {
                        val tr = sortedTracks[i]
                        val nextStart = sortedTracks.getOrNull(i + 1)?.startMs
                        val endMs = (nextStart ?: targetSong.duration).coerceAtMost(targetSong.duration)
                        val startMs = tr.startMs.coerceIn(0L, targetSong.duration)
                        val trackDur = (endMs - startMs).coerceAtLeast(1000L)
                        val trackArtist = tr.performer?.takeIf { it.isNotBlank() }
                            ?: parsed.albumPerformer?.takeIf { it.isNotBlank() }
                            ?: targetSong.artist
                        val albumArtist = parsed.albumPerformer?.takeIf { it.isNotBlank() } ?: targetSong.albumArtist
                        val cueKey = "${cueFile.absolutePath}#${targetSong.id}#${tr.trackNumber}"
                        val syntheticId = -2_000_000_000L - abs(cueKey.hashCode().toLong())

                        expandedTracks.add(
                            targetSong.copy(
                                id = syntheticId,
                                title = tr.title,
                                artist = trackArtist,
                                album = parsed.albumTitle.ifBlank { targetSong.album },
                                duration = trackDur,
                                genre = parsed.genre?.takeIf { it.isNotBlank() } ?: targetSong.genre,
                                trackNumber = tr.trackNumber,
                                discNumber = if (parsed.discNumber > 0) parsed.discNumber else targetSong.discNumber,
                                albumArtist = albumArtist,
                                cueStartMs = startMs,
                                cueEndMs = if (nextStart != null) endMs else null,
                                cueSheetPath = cueFile.absolutePath,
                            )
                        )
                    }
                }
            }
        }

        if (replacedIds.isEmpty()) return songs
        return songs.filterNot { it.id in replacedIds } + expandedTracks
    }

    private fun findMatchingAudioSong(dirSongs: List<Song>, cueRefFile: String, cueBaseName: String): Song? {
        if (cueRefFile.isNotBlank()) {
            val exact = dirSongs.firstOrNull { File(it.path).name.equals(cueRefFile, ignoreCase = true) }
            if (exact != null) return exact
            val refStem = cueRefFile.substringBeforeLast('.')
            val byRefStem = dirSongs.firstOrNull { File(it.path).nameWithoutExtension.equals(refStem, ignoreCase = true) }
            if (byRefStem != null) return byRefStem
        }
        return dirSongs.firstOrNull { File(it.path).nameWithoutExtension.equals(cueBaseName, ignoreCase = true) }
            ?: if (dirSongs.size == 1) dirSongs.first() else null
    }

    private fun readCueTextSafe(file: File): String? = runCatching {
        val bytes = file.readBytes()
        val utf8 = bytes.toString(Charsets.UTF_8)
        if (utf8.contains('\uFFFD')) {
            bytes.toString(Charset.forName("windows-1252"))
        } else {
            utf8
        }
    }.getOrNull()

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed.substring(1, trimmed.length - 1).trim()
        } else {
            trimmed
        }
    }

    private fun extractFileName(afterFileKeyword: String): String {
        val trimmed = afterFileKeyword.trim()
        return if (trimmed.startsWith("\"")) {
            val closingIdx = trimmed.indexOf('"', startIndex = 1)
            if (closingIdx > 1) File(trimmed.substring(1, closingIdx)).name else ""
        } else {
            val raw = trimmed.substringBeforeLast(' ').trim()
            File(raw).name
        }
    }
}
