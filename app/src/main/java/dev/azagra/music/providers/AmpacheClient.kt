package dev.azagra.music.providers

import android.net.Uri
import androidx.core.net.toUri
import com.google.gson.JsonParser
import dev.azagra.music.audio.AudioQualityTier
import dev.azagra.music.audio.HiResCriterion
import dev.azagra.music.tools.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.security.MessageDigest
import kotlin.math.abs

class AmpacheClient(
    private val config: RemoteProviderConfig,
    private val hiResCriterion: HiResCriterion = HiResCriterion.STRICT,
) {
    private val httpClient get() = SharedHttpClient.client

    private val apiBaseUrl: HttpUrl?
        get() = ProvidersManager.normalizeUrl(config.url).toHttpUrlOrNull()
            ?.newBuilder()
            ?.addPathSegment("server")
            ?.addPathSegment("json.server.php")
            ?.build()

    private fun handshake(): Result<String> {
        val base = apiBaseUrl
            ?: return Result.failure(IllegalArgumentException("Invalid server URL: ${config.url}"))
        val timestampSec = System.currentTimeMillis() / 1000L
        val passphrase = calculatePassphrase(config.password, timestampSec)
        val url = base.newBuilder()
            .addQueryParameter("action", "handshake")
            .addQueryParameter("auth", passphrase)
            .addQueryParameter("timestamp", timestampSec.toString())
            .addQueryParameter("user", config.username)
            .addQueryParameter("version", API_VERSION)
            .addQueryParameter("client", "Music")
            .build()

        return runCatching {
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.message}")
                val json = JsonParser.parseString(body).asJsonObject
                if (json.has("error")) {
                    val err = json.get("error")
                    val msg = if (err.isJsonObject) err.asJsonObject.get("errorMessage")?.asString else err.toString()
                    error(msg ?: "Ampache handshake error")
                }
                json.get("auth")?.asString ?: error("Missing auth token in Ampache response")
            }
        }
    }

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        handshake().map { "Ampache $API_VERSION" }
    }

    suspend fun fetchAllSongs(): Result<List<Song>> = withContext(Dispatchers.IO) {
        val token = handshake().getOrElse { return@withContext Result.failure(it) }
        val base = apiBaseUrl ?: return@withContext Result.failure(IllegalStateException("Invalid URL"))
        val songs = mutableListOf<Song>()
        var offset = 0
        val limit = 500

        while (true) {
            val url = base.newBuilder()
                .addQueryParameter("action", "songs")
                .addQueryParameter("auth", token)
                .addQueryParameter("version", API_VERSION)
                .addQueryParameter("client", "Music")
                .addQueryParameter("offset", offset.toString())
                .addQueryParameter("limit", limit.toString())
                .build()

            val req = Request.Builder().url(url).get().build()
            val resp = runCatching { httpClient.newCall(req).execute() }
                .getOrElse { return@withContext Result.failure(it) }

            resp.use { r ->
                if (!r.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${r.code}: ${r.message}"))
                }
                val root = JsonParser.parseString(r.body.string()).asJsonObject
                if (root.has("error")) {
                    val msg = root.getAsJsonObject("error")?.get("errorMessage")?.asString ?: "Ampache error"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val songArr = root.getAsJsonArray("song") ?: return@withContext Result.success(songs.sortedBy { it.title.lowercase() })
                if (songArr.size() == 0) return@withContext Result.success(songs.sortedBy { it.title.lowercase() })

                for (el in songArr) {
                    val obj = el.asJsonObject
                    songs.add(mapSong(base, token, obj))
                }
                if (songArr.size() < limit) {
                    return@withContext Result.success(songs.sortedBy { it.title.lowercase() })
                }
                offset += limit
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Result.success(songs.sortedBy { it.title.lowercase() })
    }

    private fun mapSong(base: HttpUrl, token: String, obj: com.google.gson.JsonObject): Song {
        val remoteId = obj.get("id")?.asString ?: ""
        val title = obj.get("title")?.asString ?: obj.get("name")?.asString ?: "Track $remoteId"
        val artist = runCatching { obj.getAsJsonObject("artist")?.get("name")?.asString }.getOrNull()
            ?: obj.get("artist")?.takeIf { it.isJsonPrimitive }?.asString
            ?: "Unknown Artist"
        val albumObj = runCatching { obj.getAsJsonObject("album") }.getOrNull()
        val album = albumObj?.get("name")?.asString
            ?: obj.get("album")?.takeIf { it.isJsonPrimitive }?.asString
            ?: "Unknown Album"
        val albumIdStr = albumObj?.get("id")?.asString ?: album
        val durationMs = (obj.get("time")?.asLong ?: 0L) * 1000L
        val track = obj.get("track")?.asInt ?: 0
        val disc = obj.get("disk")?.asInt ?: obj.get("disc")?.asInt ?: 0
        val bitrateRaw = obj.get("bitrate")?.asInt
        val bitrateBps = bitrateRaw?.let { if (it in 1..10000) it * 1000 else it }
        val mime = obj.get("mime")?.asString?.lowercase() ?: ""
        val genre = runCatching { obj.getAsJsonArray("genre")?.firstOrNull()?.asJsonObject?.get("name")?.asString }.getOrNull()
        val coverUrl = obj.get("art")?.asString?.takeIf { it.isNotBlank() }
        val streamUrl = obj.get("url")?.asString?.takeIf { it.isNotBlank() }
            ?: base.newBuilder()
                .addQueryParameter("action", "stream")
                .addQueryParameter("type", "song")
                .addQueryParameter("id", remoteId)
                .addQueryParameter("auth", token)
                .build()
                .toString()

        val formatLabel = when {
            mime.contains("flac") -> "FLAC"
            mime.contains("alac") -> "ALAC"
            mime.contains("wav") -> "WAV"
            mime.contains("aiff") -> "AIFF"
            mime.contains("opus") -> "OPUS"
            mime.contains("ogg") || mime.contains("vorbis") -> "OGG"
            mime.contains("mp4") || mime.contains("aac") -> "AAC"
            mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
            else -> mime.substringAfter("/").uppercase().ifBlank { "STREAM" }
        }
        val qualityTier = AudioQualityTier.classify(
            format = formatLabel,
            sampleRate = null,
            bitDepth = null,
            bitrate = bitrateBps,
            isLossless = null,
            extension = null,
            criterion = hiResCriterion,
        )
        val isHiFi = qualityTier.isLosslessTier
        val isHiRes = qualityTier == AudioQualityTier.HI_RES
        val isFlaggedFav = obj.get("flag")?.asInt == 1 || obj.get("flag")?.asBoolean == true

        return Song(
            id = ProvidersManager.stableRemoteSongId(config.id, remoteId),
            albumId = abs(albumIdStr.hashCode().toLong()).let { if (it == 0L) 1L else it },
            title = title,
            artist = artist,
            album = album,
            duration = durationMs,
            uri = streamUrl.toUri(),
            path = "",
            dateAdded = System.currentTimeMillis(),
            albumArtUri = coverUrl?.toUri() ?: Uri.EMPTY,
            genre = genre,
            folderName = config.name,
            isHiFi = isHiFi,
            coverUrl = coverUrl,
            isFavorite = isFlaggedFav,
            lyrics = null,
            format = formatLabel,
            bitrate = bitrateBps,
            trackNumber = track,
            isHiRes = isHiRes,
            sampleRate = null,
            bitDepth = null,
            discNumber = disc,
            storageVolume = null,
            providerId = config.id,
        )
    }

    companion object {
        const val API_VERSION = "6.0.0"

        fun calculatePassphrase(password: String, epochSeconds: Long): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val key = digest.digest(password.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            return MessageDigest.getInstance("SHA-256")
                .digest((epochSeconds.toString() + key).toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }
}
