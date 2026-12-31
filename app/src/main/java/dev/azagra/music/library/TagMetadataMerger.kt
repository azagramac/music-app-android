package dev.azagra.music.library

import com.kyant.taglib.AudioProperties
import com.kyant.taglib.Picture

/**
 * Pure, JVM-testable helpers for merging audio tag maps, replacing embedded front covers,
 * detecting image MIME types, and verifying audio stream integrity after a TagLib write.
 */
object TagMetadataMerger {

    const val KEY_TITLE = "TITLE"
    const val KEY_ARTIST = "ARTIST"
    const val KEY_ALBUM = "ALBUM"
    const val KEY_GENRE = "GENRE"
    const val FRONT_COVER_TYPE = "Front Cover"

    /**
     * Merges updated core metadata fields into the file's existing [PropertyMap],
     * preserving all other tags (ReplayGain, track/disc numbers, lyrics, album artist, etc.).
     */
    fun mergeProperties(
        existing: Map<String, Array<String>>?,
        title: String,
        artist: String,
        album: String,
        genre: String?,
    ): HashMap<String, Array<String>> {
        val merged = HashMap<String, Array<String>>()
        val managedKeys = setOf(KEY_TITLE, KEY_ARTIST, KEY_ALBUM, KEY_GENRE)

        existing?.forEach { (key, values) ->
            if (key.uppercase() !in managedKeys) {
                merged[key] = values.copyOf()
            }
        }

        val cleanTitle = title.trim()
        val cleanArtist = artist.trim()
        val cleanAlbum = album.trim()
        val cleanGenre = genre?.trim().orEmpty()

        if (cleanTitle.isNotEmpty()) merged[KEY_TITLE] = arrayOf(cleanTitle)
        if (cleanArtist.isNotEmpty()) merged[KEY_ARTIST] = arrayOf(cleanArtist)
        if (cleanAlbum.isNotEmpty()) merged[KEY_ALBUM] = arrayOf(cleanAlbum)
        if (cleanGenre.isNotEmpty()) merged[KEY_GENRE] = arrayOf(cleanGenre)

        return merged
    }

    /**
     * Replaces the front cover while preserving any secondary embedded pictures (e.g. Back Cover).
     */
    fun replaceFrontCover(
        existingPictures: List<Picture>,
        newCoverData: ByteArray,
        mimeType: String,
    ): Array<Picture> {
        val newFront = Picture(
            data = newCoverData,
            description = "",
            pictureType = FRONT_COVER_TYPE,
            mimeType = mimeType,
        )

        val remaining = existingPictures.filterNot { pic ->
            pic.pictureType.equals(FRONT_COVER_TYPE, ignoreCase = true) ||
                (existingPictures.size == 1 && pic.pictureType.isBlank())
        }

        return (listOf(newFront) + remaining).toTypedArray()
    }

    /**
     * Detects image MIME type strictly from file header magic bytes.
     */
    fun detectImageMimeType(bytes: ByteArray): String? {
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return "image/jpeg"
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return null
    }

    /**
     * Verifies that audio stream properties (duration, sample rate, channel count) remain intact
     * after TagLib writes metadata/artwork.
     */
    fun isAudioIntact(before: AudioProperties?, after: AudioProperties?): Boolean {
        if (after == null) return false
        if (before != null) {
            if (before.length > 0 && after.length <= 0) return false
            if (before.sampleRate > 0 && after.sampleRate != before.sampleRate) return false
            if (before.channels > 0 && after.channels != before.channels) return false
        }
        return true
    }
}
