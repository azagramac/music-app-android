package dev.azagra.music.providers

import android.net.Uri
import androidx.core.net.toUri
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import dev.azagra.music.audio.AudioQualityTier
import dev.azagra.music.audio.HiResCriterion
import dev.azagra.music.tools.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.security.MessageDigest

class SubsonicClient(
    private val config: RemoteProviderConfig,
    private val useRawLossless: Boolean = true,
    private val hiResCriterion: HiResCriterion = HiResCriterion.STRICT,
) {
    private val httpClient get() = SharedHttpClient.client

    private val baseHttpUrl: HttpUrl?
        get() = ProvidersManager.normalizeUrl(config.url).toHttpUrlOrNull()

    private fun buildEndpointUrl(
        endpoint: String,
        extraParams: Map<String, String> = emptyMap(),
    ): HttpUrl? {
        val base = baseHttpUrl ?: return null
        val builder = base.newBuilder()
            .addPathSegment("rest")
            .addPathSegment(endpoint)
            .addQueryParameter("u", config.username)
            .addQueryParameter("v", SUBSONIC_API_VERSION)
            .addQueryParameter("c", CLIENT_NAME)
            .addQueryParameter("f", "json")

        if (config.useLegacyAuth) {
            builder.addQueryParameter("p", config.password)
        } else {
            val salt = generateSalt()
            builder.addQueryParameter("t", md5SaltedToken(config.password, salt))
            builder.addQueryParameter("s", salt)
        }
        extraParams.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build()
    }

    private fun getJson(endpoint: String, extraParams: Map<String, String> = emptyMap()): Result<JsonElement> {
        val url = buildEndpointUrl(endpoint, extraParams)
            ?: return Result.failure(IllegalArgumentException("Invalid server URL: ${config.url}"))

        return runCatching {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body.string()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${response.message}")
                }
                val root = JsonParser.parseString(bodyStr).asJsonObject
                val subsonic = root.getAsJsonObject("subsonic-response")
                    ?: error("Unexpected Subsonic response")
                val status = subsonic.get("status")?.asString
                if (status != "ok") {
                    val err = subsonic.getAsJsonObject("error")
                    val msg = err?.get("message")?.asString ?: "Subsonic error"
                    error(msg)
                }
                subsonic
            }
        }
    }

    suspend fun testConnection(): Result<String> = withContext(Dispatchers.IO) {
        getJson("ping.view").map { element ->
            val obj = element.asJsonObject
            val type = obj.get("type")?.asString ?: "Subsonic"
            val serverVersion = obj.get("serverVersion")?.asString ?: obj.get("version")?.asString ?: ""
            "$type $serverVersion".trim()
        }
    }

    suspend fun getScanStatusSignature(): String? = withContext(Dispatchers.IO) {
        val res = getJson("getScanStatus.view").getOrNull()?.asJsonObject ?: return@withContext null
        val status = res.getAsJsonObject("scanStatus") ?: return@withContext null
        val scanning = status.get("scanning")?.asBoolean ?: false
        if (scanning) return@withContext null
        val count = status.get("count")?.asLong ?: return@withContext null
        val lastScan = status.get("lastScan")?.asString.orEmpty()
        "$count:$lastScan"
    }

    suspend fun fetchAllSongs(): Result<List<Song>> = withContext(Dispatchers.IO) {
        val collected = LinkedHashMap<String, Song>()

        // Fast path: paginated search3.view (OpenSubsonic / Navidrome / modern Subsonic)
        var songOffset = 0
        val pageSize = 500
        while (true) {
            val res = getJson(
                "search3.view",
                mapOf(
                    "query" to "",
                    "artistCount" to "0",
                    "albumCount" to "0",
                    "songCount" to pageSize.toString(),
                    "songOffset" to songOffset.toString(),
                ),
            )
            val songArray = res.getOrNull()?.asJsonObject
                ?.getAsJsonObject("searchResult3")
                ?.getAsJsonArray("song")
            if (songArray == null || songArray.size() == 0) break

            for (el in songArray) {
                val obj = el.asJsonObject
                val idStr = obj.get("id")?.asString ?: continue
                collected[idStr] = mapSong(obj, fallbackAlbum = "")
            }
            if (songArray.size() < pageSize) break
            songOffset += pageSize
        }

        // Fallback for older Subsonic servers: paginated album list + bounded concurrent getAlbum
        if (collected.isEmpty()) {
            val albumIds = mutableListOf<String>()
            var offset = 0
            while (true) {
                val res = getJson(
                    "getAlbumList2.view",
                    mapOf("type" to "alphabeticalByName", "size" to pageSize.toString(), "offset" to offset.toString()),
                )
                res.exceptionOrNull()?.let { err ->
                    return@withContext Result.failure(err)
                }
                val albumArray = res.getOrThrow().asJsonObject
                    .getAsJsonObject("albumList2")
                    ?.getAsJsonArray("album")
                if (albumArray == null || albumArray.size() == 0) break

                for (el in albumArray) {
                    val id = el.asJsonObject.get("id")?.asString
                    if (!id.isNullOrBlank()) albumIds.add(id)
                }
                if (albumArray.size() < pageSize) break
                offset += pageSize
            }

            val semaphore = Semaphore(MAX_CONCURRENT_ALBUM_FETCHES)
            val albumBatches = coroutineScope {
                albumIds.map { albumId ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val albumRes = getJson("getAlbum.view", mapOf("id" to albumId))
                            val albumObj = albumRes.getOrNull()?.asJsonObject?.getAsJsonObject("album")
                                ?: return@withPermit emptyList<Pair<String, Song>>()
                            val albumTitle = albumObj.get("name")?.asString ?: albumObj.get("title")?.asString ?: ""
                            val songArray = albumObj.getAsJsonArray("song")
                                ?: return@withPermit emptyList<Pair<String, Song>>()
                            buildList {
                                for (songEl in songArray) {
                                    val songObj = songEl.asJsonObject
                                    val idStr = songObj.get("id")?.asString ?: continue
                                    add(idStr to mapSong(songObj, fallbackAlbum = albumTitle))
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
            for (batch in albumBatches) {
                for ((idStr, song) in batch) {
                    collected[idStr] = song
                }
            }
        }

        if (collected.isEmpty()) {
            val randomRes = getJson("getRandomSongs.view", mapOf("size" to "500"))
            val songArray = randomRes.getOrNull()?.asJsonObject
                ?.getAsJsonObject("randomSongs")
                ?.getAsJsonArray("song")
            songArray?.forEach { el ->
                val obj = el.asJsonObject
                val idStr = obj.get("id")?.asString ?: return@forEach
                collected[idStr] = mapSong(obj, fallbackAlbum = "")
            }
        }

        Result.success(collected.values.sortedBy { it.title.lowercase() })
    }

    private fun mapSong(obj: com.google.gson.JsonObject, fallbackAlbum: String): Song {
        val remoteId = obj.get("id")?.asString ?: ""
        val title = obj.get("title")?.asString ?: "Track $remoteId"
        val artist = obj.get("artist")?.asString ?: obj.get("displayArtist")?.asString ?: "Unknown Artist"
        val album = obj.get("album")?.asString ?: fallbackAlbum.ifBlank { "Unknown Album" }
        val durationSec = obj.get("duration")?.asLong ?: 0L
        val durationMs = durationSec * 1000L
        val track = obj.get("track")?.asInt ?: 0
        val disc = obj.get("discNumber")?.asInt ?: 0
        val genre = obj.get("genre")?.asString
        val albumArtist = obj.get("albumArtist")?.asString?.takeIf { it.isNotBlank() }
            ?: obj.get("displayAlbumArtist")?.asString?.takeIf { it.isNotBlank() }
        val bitrateKbps = obj.get("bitRate")?.asInt
        val bitrateBps = bitrateKbps?.takeIf { it > 0 }?.let { it * 1000 }
        val samplingRate = obj.get("samplingRate")?.asInt?.takeIf { it > 0 }
        val bitDepth = obj.get("bitDepth")?.asInt?.takeIf { it > 0 }
        val suffix = obj.get("suffix")?.asString?.uppercase()
            ?: obj.get("contentType")?.asString?.substringAfter("/")?.uppercase()
            ?: "STREAM"
        val coverArtId = obj.get("coverArt")?.asString ?: obj.get("albumId")?.asString
        val coverUrl = coverArtId?.let {
            buildEndpointUrl("getCoverArt.view", mapOf("id" to it, "size" to "600"))?.toString()
        }
        val streamParams = buildMap {
            put("id", remoteId)
            if (useRawLossless) {
                put("format", "raw")
            }
        }
        val streamUri = buildEndpointUrl("stream.view", streamParams)?.toString()?.toUri()
            ?: Uri.EMPTY
        val isStarred = obj.has("starred") && !obj.get("starred").isJsonNull

        val formatLabel = when (suffix) {
            "M4A", "MP4" -> if ((bitrateKbps ?: 0) > 400 || (bitDepth ?: 0) >= 16) "ALAC" else "AAC"
            "DSF", "DFF" -> "DSD"
            "AIF" -> "AIFF"
            else -> suffix
        }
        val qualityTier = AudioQualityTier.classify(
            format = formatLabel,
            sampleRate = samplingRate,
            bitDepth = bitDepth,
            bitrate = bitrateBps,
            isLossless = null,
            extension = suffix,
            criterion = hiResCriterion,
        )
        val isHiRes = qualityTier == AudioQualityTier.HI_RES
        val isHiFi = qualityTier.isLosslessTier

        return Song(
            id = ProvidersManager.stableRemoteSongId(config.id, remoteId),
            albumId = absHash(obj.get("albumId")?.asString ?: album),
            title = title,
            artist = artist,
            album = album,
            duration = durationMs,
            uri = streamUri,
            path = "",
            dateAdded = System.currentTimeMillis(),
            albumArtUri = coverUrl?.toUri(),
            genre = genre,
            folderName = config.name,
            isHiFi = isHiFi,
            coverUrl = coverUrl,
            isFavorite = isStarred,
            lyrics = null,
            format = formatLabel,
            bitrate = bitrateBps,
            trackNumber = track,
            isHiRes = isHiRes,
            sampleRate = samplingRate,
            bitDepth = bitDepth,
            discNumber = disc,
            storageVolume = null,
            providerId = config.id,
            albumArtist = albumArtist,
            remoteId = remoteId,
        )
    }

    suspend fun scrobble(remoteSongId: String, submission: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        getJson(
            "scrobble.view",
            mapOf(
                "id" to remoteSongId,
                "submission" to submission.toString(),
                "time" to System.currentTimeMillis().toString(),
            ),
        ).map { Unit }
    }

    suspend fun setStarred(remoteSongId: String, starred: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        getJson(
            if (starred) "star.view" else "unstar.view",
            mapOf("id" to remoteSongId),
        ).map { Unit }
    }

    private fun absHash(value: String): Long =
        kotlin.math.abs(value.hashCode().toLong()).let { if (it == 0L) 1L else it }

    companion object {
        const val SUBSONIC_API_VERSION = "1.16.1"
        private const val CLIENT_NAME = "Music"
        private const val MAX_CONCURRENT_ALBUM_FETCHES = 6
        private val SALT_CHARS = ('A'..'Z') + ('a'..'z') + ('0'..'9')

        fun generateSalt(length: Int = 16): String =
            (1..length).map { SALT_CHARS.random() }.joinToString("")

        fun md5SaltedToken(password: String, salt: String): String {
            val digest = MessageDigest.getInstance("MD5")
                .digest((password + salt).toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
