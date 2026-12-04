package dev.azagra.music.audio

import java.io.File
import kotlin.math.log10

/**
 * Parsed ReplayGain / EBU R128 loudness metadata extracted from audio file tags.
 */
data class ReplayGainTags(
    val trackLoudnessLufs: Double?,
    val trackTruePeakDbtp: Double?,
    val albumLoudnessLufs: Double?,
    val albumTruePeakDbtp: Double?,
    val source: String, // "TAG_RG" or "TAG_R128"
)

/**
 * Reads `REPLAYGAIN_TRACK_GAIN/PEAK`, `REPLAYGAIN_ALBUM_GAIN/PEAK`, and Opus `R128_TRACK_GAIN` /
 * `R128_ALBUM_GAIN` tags from audio files or raw tag maps.
 */
object ReplayGainTagReader {
    /** Standard ReplayGain 2.0 reference loudness (-18 LUFS). */
    const val REPLAYGAIN_REFERENCE_LUFS = -18.0

    /** RFC 7845 Opus R128 reference loudness (-23 LUFS). */
    const val R128_REFERENCE_LUFS = -23.0

    private val GAIN_REGEX = Regex("""([+-]?\d+(?:[.,]\d+)?)""")

    /**
     * Pure parser for a raw map of tag keys to string values (case-insensitive).
     * Prefers ReplayGain 2.0 tags when present, and supports Opus R128 Q7.8 integer gain tags.
     */
    fun parseTags(rawTags: Map<String, String>): ReplayGainTags? {
        if (rawTags.isEmpty()) return null
        val normalized = HashMap<String, String>(rawTags.size)
        for ((k, v) in rawTags) {
            val cleanKey = normalizeKey(k)
            if (cleanKey.isNotEmpty() && v.isNotBlank()) {
                normalized[cleanKey] = v.trim()
            }
        }

        // 1. Standard ReplayGain tags (Vorbis, FLAC, ID3v2 TXXX, APEv2, MP4 iTunes)
        val rgTrackGain = normalized["REPLAYGAIN_TRACK_GAIN"]?.let(::parseGainDb)
        val rgTrackPeak = normalized["REPLAYGAIN_TRACK_PEAK"]?.let(::parsePeakDbtp)
        val rgAlbumGain = normalized["REPLAYGAIN_ALBUM_GAIN"]?.let(::parseGainDb)
        val rgAlbumPeak = normalized["REPLAYGAIN_ALBUM_PEAK"]?.let(::parsePeakDbtp)

        if (rgTrackGain != null || rgAlbumGain != null) {
            return ReplayGainTags(
                trackLoudnessLufs = rgTrackGain?.let { REPLAYGAIN_REFERENCE_LUFS - it },
                trackTruePeakDbtp = rgTrackPeak,
                albumLoudnessLufs = rgAlbumGain?.let { REPLAYGAIN_REFERENCE_LUFS - it },
                albumTruePeakDbtp = rgAlbumPeak,
                source = "TAG_RG",
            )
        }

        // 2. Opus RFC 7845 R128 tags (Q7.8 signed integer in 1/256 dB, relative to -23 LUFS)
        val r128TrackGain = normalized["R128_TRACK_GAIN"]?.let(::parseR128GainDb)
        val r128AlbumGain = normalized["R128_ALBUM_GAIN"]?.let(::parseR128GainDb)

        if (r128TrackGain != null || r128AlbumGain != null) {
            return ReplayGainTags(
                trackLoudnessLufs = r128TrackGain?.let { R128_REFERENCE_LUFS - it },
                trackTruePeakDbtp = null,
                albumLoudnessLufs = r128AlbumGain?.let { R128_REFERENCE_LUFS - it },
                albumTruePeakDbtp = null,
                source = "TAG_R128",
            )
        }

        return null
    }

    /**
     * Parses a ReplayGain dB string such as `"-6.42 dB"`, `"+1.5dB"`, `"-3,20 dB"`, or `"-6.42"`.
     */
    fun parseGainDb(raw: String): Double? {
        val match = GAIN_REGEX.find(raw.trim()) ?: return null
        val parsed = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed < -60.0 || parsed > 60.0) return null
        return parsed
    }

    /**
     * Parses an Opus `R128_*_GAIN` Q7.8 integer string (e.g. `"-512"` -> `-2.0 dB`).
     */
    fun parseR128GainDb(raw: String): Double? {
        val trimmed = raw.trim()
        val q78 = trimmed.toIntOrNull() ?: return null
        val db = q78 / 256.0
        if (!db.isFinite() || db < -60.0 || db > 60.0) return null
        return db
    }

    /**
     * Parses a ReplayGain linear peak (e.g. `"0.988553"`) or dB peak (e.g. `"-0.10 dB"`)
     * into dBTP.
     */
    fun parsePeakDbtp(raw: String): Double? {
        val trimmed = raw.trim()
        val match = GAIN_REGEX.find(trimmed) ?: return null
        val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        if (trimmed.contains("db", ignoreCase = true)) {
            return value.coerceIn(-120.0, 24.0)
        }
        if (value <= 0.0) return null
        return (20.0 * log10(value)).coerceIn(-120.0, 24.0)
    }

    /**
     * Reads ReplayGain / R128 tags from an audio [File] using JAudioTagger.
     * Returns `null` when tags are absent or the container is unsupported.
     */
    fun readFromFile(file: File): ReplayGainTags? {
        if (!file.exists() || !file.canRead()) return null
        return runCatching {
            val audioFile = org.jaudiotagger.audio.AudioFileIO.read(file)
            val tag = audioFile.tag ?: return null
            val rawMap = LinkedHashMap<String, String>()
            val fields = tag.fields
            while (fields.hasNext()) {
                val field = fields.next()
                val id = field.id ?: continue
                if (id.equals("TXXX", ignoreCase = true)) {
                    // ID3v2 TXXX stores description + text in body
                    val body = runCatching {
                        val method = field::class.java.getMethod("getBody")
                        method.invoke(field)
                    }.getOrNull()
                    if (body != null) {
                        val desc = runCatching {
                            body::class.java.getMethod("getDescription").invoke(body) as? String
                        }.getOrNull()
                        val text = runCatching {
                            body::class.java.getMethod("getText").invoke(body) as? String
                        }.getOrNull()
                        if (!desc.isNullOrBlank() && !text.isNullOrBlank()) {
                            rawMap[desc] = text
                        }
                    }
                } else {
                    val text = runCatching { field.toString() }.getOrNull()
                    if (!text.isNullOrBlank()) {
                        rawMap[id] = text
                    }
                }
            }
            parseTags(rawMap)
        }.getOrNull()
    }

    private fun normalizeKey(key: String): String {
        val upper = key.trim().uppercase()
        return when {
            upper.contains("REPLAYGAIN_TRACK_GAIN") -> "REPLAYGAIN_TRACK_GAIN"
            upper.contains("REPLAYGAIN_TRACK_PEAK") -> "REPLAYGAIN_TRACK_PEAK"
            upper.contains("REPLAYGAIN_ALBUM_GAIN") -> "REPLAYGAIN_ALBUM_GAIN"
            upper.contains("REPLAYGAIN_ALBUM_PEAK") -> "REPLAYGAIN_ALBUM_PEAK"
            upper.contains("R128_TRACK_GAIN") -> "R128_TRACK_GAIN"
            upper.contains("R128_ALBUM_GAIN") -> "R128_ALBUM_GAIN"
            else -> upper
        }
    }
}
