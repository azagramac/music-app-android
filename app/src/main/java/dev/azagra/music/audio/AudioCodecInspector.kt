package dev.azagra.music.audio

import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import java.io.File

/**
 * Inspects container/codec details using Android's [MediaExtractor] (such as distinguishing
 * Apple Lossless ALAC from AAC inside `.m4a` containers) and normalizes disc/track numbers.
 */
object AudioCodecInspector {
    val SUPPORTED_AUDIO_EXTENSIONS = setOf(
        "mp3", "flac", "wav", "aac", "m4a", "ogg", "opus",
        "wma", "alac", "dsf", "dff", "aif", "aiff", "ape", "wv", "mid", "midi"
    )

    val LOSSLESS_EXTENSIONS = setOf(
        "flac", "wav", "alac", "dsf", "dff", "aif", "aiff", "ape", "wv"
    )

    val LOSSLESS_FORMATS = setOf(
        "FLAC", "WAV", "ALAC", "DSD", "DSF", "DFF", "AIFF", "APE", "WV", "TRUEHD"
    )

    data class InspectedCodec(
        val formatLabel: String?,
        val isLossless: Boolean?,
        val sampleRate: Int?,
        val bitDepth: Int?,
        val channelCount: Int?,
    )

    data class DiscAndTrack(
        val discNumber: Int,
        val trackNumber: Int,
    )

    fun parseDiscAndTrack(
        rawTrack: Int,
        mediaStoreDisc: Int? = null,
        tagDisc: String? = null,
    ): DiscAndTrack {
        val normalizedTrack = if (rawTrack >= 1000) rawTrack % 1000 else rawTrack.coerceAtLeast(0)
        val encodedDiscFromTrack = if (rawTrack >= 1000) rawTrack / 1000 else 0
        val parsedTagDisc = tagDisc?.substringBefore("/")?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: 0
        val explicitMediaStoreDisc = mediaStoreDisc?.takeIf { it > 0 } ?: 0
        val disc = when {
            explicitMediaStoreDisc > 0 -> explicitMediaStoreDisc
            parsedTagDisc > 0 -> parsedTagDisc
            encodedDiscFromTrack > 0 -> encodedDiscFromTrack
            else -> 0
        }
        return DiscAndTrack(discNumber = disc, trackNumber = normalizedTrack)
    }

    fun inspectAudioFile(file: File, extension: String): InspectedCodec? {
        if (!file.exists() || !file.canRead()) return null
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME)
                if (mime?.startsWith("audio/") == true) {
                    audioFormat = trackFormat
                    break
                }
            }
            val fmt = audioFormat ?: return null
            val mime = fmt.getString(MediaFormat.KEY_MIME)?.lowercase() ?: ""
            val sampleRate = runCatching { fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) }
                .getOrNull()?.takeIf { it > 0 }
            val channelCount = runCatching { fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
                .getOrNull()?.takeIf { it > 0 }

            val pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching { fmt.getInteger(MediaFormat.KEY_PCM_ENCODING) }.getOrNull()
            } else null

            val bitDepthFromPcm = when (pcmEncoding) {
                AudioFormat.ENCODING_PCM_8BIT -> 8
                AudioFormat.ENCODING_PCM_16BIT -> 16
                AudioFormat.ENCODING_PCM_FLOAT -> 32
                else -> when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        pcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> 32
                    else -> null
                }
            }
            val bitDepth = bitDepthFromPcm
                ?: runCatching { fmt.getInteger("bits-per-sample") }.getOrNull()?.takeIf { it > 0 }

            val isAlacMime = mime.contains("alac")
            val isFlacMime = mime.contains("flac")
            val isTrueHdMime = mime.contains("truehd")
            val isRawMime = mime == "audio/raw"

            val (formatLabel, isLossless) = when {
                isAlacMime -> "ALAC" to true
                isFlacMime -> "FLAC" to true
                isTrueHdMime -> "TRUEHD" to true
                extension == "aif" || extension == "aiff" -> "AIFF" to true
                extension == "ape" -> "APE" to true
                extension == "wv" -> "WV" to true
                extension == "mid" || extension == "midi" || mime.contains("midi") -> "MIDI" to false
                isRawMime && (extension == "wav" || extension == "aif" || extension == "aiff") ->
                    (if (extension == "wav") "WAV" else "AIFF") to true
                extension == "m4a" && mime.contains("mp4a") -> "AAC" to false
                else -> null to null
            }

            InspectedCodec(
                formatLabel = formatLabel,
                isLossless = isLossless,
                sampleRate = sampleRate,
                bitDepth = bitDepth,
                channelCount = channelCount,
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }
}
