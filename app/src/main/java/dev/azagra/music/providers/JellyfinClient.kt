package dev.azagra.music.providers

import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import com.google.gson.Gson
import com.google.gson.JsonParser
import dev.azagra.music.audio.AudioCodecInspector
import dev.azagra.music.security.CleartextGuardInterceptor
import dev.azagra.music.tools.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class JellyfinClient(
    private var config: RemoteProviderConfig,
    private val onTokenUpdated: (String) -> Unit = {},
) {
    private val httpClient = OkHttpClient.Builder()
        .addInterceptor(CleartextGuardInterceptor())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    private val baseHttpUrl: HttpUrl?
        get() = ProvidersManager.normalizeUrl(config.url).toHttpUrlOrNull()

    private fun authHeader(token: String? = null): String {
        val device = Build.MODEL.ifBlank { "Android" }.replace("\"", "")
        return buildString {
            append("MediaBrowser Client=\"Music\", ")
            append("Device=\"$device\", ")
            append("DeviceId=\"${config.deviceId}\", ")
            append("Version=\"${dev.azagra.music.BuildConfig.VERSION_NAME}\"")
            if (!token.isNullOrBlank()) {
                append(", Token=\"$token\"")
            }
        }
    }

    private fun authenticate(): Result<String> {
        val base = baseHttpUrl
            ?: return Result.failure(IllegalArgumentException("Invalid server URL: ${config.url}"))
        val url = base.newBuilder()
            .addPathSegment("Users")
            .addPathSegment("AuthenticateByName")
            .build()
        val payload = gson.toJson(mapOf("Username" to config.username, "Pw" to config.password))
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", authHeader(null))
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                val json = JsonParser.parseString(bodyStr).asJsonObject
                val token = json.get("AccessToken")?.asString
                    ?: error("AccessToken missing in Jellyfin auth response")
                config = config.copy(cachedToken = token)
                onTokenUpdated(token)
                token
            }
        }
    }

    private fun ensureToken(): Result<String> {
        val existing = config.cachedToken
        if (!existing.isNullOrBlank()) return Result.success(existing)
        return authenticate()
    }

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        val tokenRes = authenticate()
        if (tokenRes.isFailure) return@withContext Result.failure(tokenRes.exceptionOrNull()!!)
        val token = tokenRes.getOrThrow()
        val base = baseHttpUrl ?: return@withContext Result.failure(IllegalStateException("Invalid URL"))
        runCatching {
            val url = base.newBuilder().addPathSegments("System/Info").build()
            val req = Request.Builder().url(url).header("Authorization", authHeader(token)).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val obj = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                val name = obj.get("ServerName")?.asString ?: "Jellyfin"
                val version = obj.get("Version")?.asString ?: ""
                "$name $version".trim()
            }
        }
    }

    suspend fun fetchAllSongs(): Result<List<Song>> = withContext(Dispatchers.IO) {
        var token = ensureToken().getOrElse { return@withContext Result.failure(it) }
        val base = baseHttpUrl ?: return@withContext Result.failure(IllegalStateException("Invalid URL"))

        val songs = mutableListOf<Song>()
        var startIndex = 0
        val limit = 500
        var retriedAuth = false

        while (true) {
            val url = base.newBuilder()
                .addPathSegment("Items")
                .addQueryParameter("IncludeItemTypes", "Audio")
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("Fields", "MediaSources,Genres,Path,DateCreated,AudioInfo")
                .addQueryParameter("Limit", limit.toString())
                .addQueryParameter("StartIndex", startIndex.toString())
                .build()

            val request = Request.Builder()
                .url(url)
                .header("Authorization", authHeader(token))
                .get()
                .build()

            val response = runCatching { httpClient.newCall(request).execute() }
                .getOrElse { return@withContext Result.failure(it) }

            response.use { resp ->
                if (resp.code == 401 && !retriedAuth) {
                    retriedAuth = true
                    token = authenticate().getOrElse { return@withContext Result.failure(it) }
                    return@use
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}: ${resp.message}"))
                }
                val root = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                val items = root.getAsJsonArray("Items") ?: return@withContext Result.success(songs)
                if (items.size() == 0) {
                    return@withContext Result.success(songs.sortedBy { it.title.lowercase() })
                }
                for (el in items) {
                    val item = el.asJsonObject
                    songs.add(mapSong(base, token, item))
                }
                if (items.size() < limit) {
                    return@withContext Result.success(songs.sortedBy { it.title.lowercase() })
                }
                startIndex += limit
            }
        }
        @Suppress("UNREACHABLE_CODE")
        Result.success(songs.sortedBy { it.title.lowercase() })
    }

    private fun mapSong(base: HttpUrl, token: String, obj: com.google.gson.JsonObject): Song {
        val remoteId = obj.get("Id")?.asString ?: ""
        val title = obj.get("Name")?.asString ?: "Track $remoteId"
        val artistsArr = obj.getAsJsonArray("Artists")
        val artist = artistsArr?.firstOrNull()?.asString
            ?: obj.get("AlbumArtist")?.asString
            ?: "Unknown Artist"
        val album = obj.get("Album")?.asString ?: "Unknown Album"
        val albumGuid = obj.get("AlbumId")?.asString ?: remoteId
        val runTimeTicks = obj.get("RunTimeTicks")?.asLong ?: 0L
        val durationMs = if (runTimeTicks > 0L) runTimeTicks / 10_000L else 0L
        val track = obj.get("IndexNumber")?.asInt ?: 0
        val disc = obj.get("ParentIndexNumber")?.asInt ?: 0
        val genres = obj.getAsJsonArray("Genres")
        val genre = genres?.firstOrNull()?.asString
        val userData = obj.getAsJsonObject("UserData")
        val isFav = userData?.get("IsFavorite")?.asBoolean == true

        val mediaSource = obj.getAsJsonArray("MediaSources")?.firstOrNull()?.asJsonObject
        val container = mediaSource?.get("Container")?.asString?.uppercase()
        val sourceBitrate = mediaSource?.get("Bitrate")?.asInt?.takeIf { it > 0 }
        val audioStream = mediaSource?.getAsJsonArray("MediaStreams")
            ?.firstOrNull { it.asJsonObject.get("Type")?.asString == "Audio" }
            ?.asJsonObject
        val codec = audioStream?.get("Codec")?.asString?.uppercase()
        val sampleRate = audioStream?.get("SampleRate")?.asInt?.takeIf { it > 0 }
        val bitDepth = audioStream?.get("BitDepth")?.asInt?.takeIf { it > 0 }

        val formatLabel = when {
            codec == "ALAC" -> "ALAC"
            codec == "FLAC" -> "FLAC"
            codec == "OPUS" -> "OPUS"
            codec == "VORBIS" -> "OGG"
            codec == "MP3" -> "MP3"
            codec == "AAC" -> "AAC"
            !container.isNullOrBlank() -> container.uppercase()
            else -> codec ?: "STREAM"
        }

        val isHiFi = formatLabel in AudioCodecInspector.LOSSLESS_FORMATS || (sourceBitrate ?: 0) > 320_000
        val isHiRes = ((sampleRate ?: 0) >= 48000 && (bitDepth ?: 0) >= 24) ||
            (sampleRate ?: 0) >= 88200 ||
            formatLabel in listOf("DSD", "DSF", "DFF")

        val streamUrl = base.newBuilder()
            .addPathSegments("Audio/$remoteId/stream")
            .addQueryParameter("static", "true")
            .addQueryParameter("api_key", token)
            .build()
            .toString()

        val coverUrl = base.newBuilder()
            .addPathSegments("Items/$albumGuid/Images/Primary")
            .addQueryParameter("maxWidth", "600")
            .addQueryParameter("api_key", token)
            .build()
            .toString()

        return Song(
            id = ProvidersManager.stableRemoteSongId(config.id, remoteId),
            albumId = abs(albumGuid.hashCode().toLong()).let { if (it == 0L) 1L else it },
            title = title,
            artist = artist,
            album = album,
            duration = durationMs,
            uri = streamUrl.toUri(),
            path = "",
            dateAdded = System.currentTimeMillis(),
            albumArtUri = coverUrl.toUri(),
            genre = genre,
            folderName = config.name,
            isHiFi = isHiFi,
            coverUrl = coverUrl,
            isFavorite = isFav,
            lyrics = null,
            format = formatLabel,
            bitrate = sourceBitrate,
            trackNumber = track,
            isHiRes = isHiRes,
            sampleRate = sampleRate,
            bitDepth = bitDepth,
            discNumber = disc,
            storageVolume = null,
            providerId = config.id,
        )
    }
}
