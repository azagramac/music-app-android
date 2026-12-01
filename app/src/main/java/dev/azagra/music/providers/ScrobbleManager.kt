package dev.azagra.music.providers

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.azagra.music.security.CleartextGuardInterceptor
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.TimeUnit

/**
 * Handles ListenBrainz, Last.fm, Subsonic/Navidrome `scrobble.view` / `star.view`,
 * and standard Android Scrobble Intent broadcasts (Simple Last.fm Scrobbler / Pano Scrobbler).
 */
object ScrobbleManager {
    private const val TAG = "ScrobbleManager"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(CleartextGuardInterceptor())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun shouldScrobble(playedMs: Long, durationMs: Long): Boolean {
        if (durationMs < 30_000L) return false
        return playedMs >= durationMs / 2L || playedMs >= 240_000L
    }

    fun computeLastFmApiSignature(params: Map<String, String>, apiSecret: String): String {
        val sorted = TreeMap<String, String>(params)
        sorted.remove("format")
        sorted.remove("callback")
        val sb = StringBuilder()
        sorted.forEach { (k, v) -> sb.append(k).append(v) }
        sb.append(apiSecret)
        val digest = MessageDigest.getInstance("MD5")
            .digest(sb.toString().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildListenBrainzPayloadJson(
        song: Song,
        listenType: String,
        listenedAtSec: Long? = null,
    ): String = buildListenBrainzPayloadJson(
        artist = song.artist,
        title = song.title,
        album = song.album,
        durationMs = song.duration,
        trackNumber = song.trackNumber,
        listenType = listenType,
        listenedAtSec = listenedAtSec,
    )

    fun buildListenBrainzPayloadJson(
        artist: String,
        title: String,
        album: String,
        durationMs: Long,
        trackNumber: Int,
        listenType: String,
        listenedAtSec: Long? = null,
    ): String {
        val additionalInfo = JsonObject().apply {
            addProperty("media_player", "Music")
            if (durationMs > 0L) addProperty("duration_ms", durationMs)
            if (trackNumber > 0) addProperty("tracknumber", trackNumber)
        }
        val meta = JsonObject().apply {
            addProperty("artist_name", artist)
            addProperty("track_name", title)
            if (album.isNotBlank()) addProperty("release_name", album)
            add("additional_info", additionalInfo)
        }
        val listenObj = JsonObject().apply {
            if (listenType == "single" && listenedAtSec != null) {
                addProperty("listened_at", listenedAtSec)
            }
            add("track_metadata", meta)
        }
        val payload = JsonArray().apply { add(listenObj) }
        return JsonObject().apply {
            addProperty("listen_type", listenType)
            add("payload", payload)
        }.toString()
    }

    fun onTrackStarted(context: Context, song: Song) {
        val appContext = context.applicationContext
        val settings = SettingsManager.getInstance(appContext)
        if (settings.isScrobbleBroadcastEnabled) {
            sendScrobbleBroadcast(appContext, song, state = 0)
        }

        scope.launch {
            if (settings.isSubsonicSyncEnabled && song.providerId != null && !song.remoteId.isNullOrBlank()) {
                findSubsonicConfig(appContext, song.providerId)?.let { cfg ->
                    SubsonicClient(cfg).scrobble(song.remoteId, submission = false)
                }
            }
            val lbToken = settings.listenBrainzToken.trim()
            if (lbToken.isNotBlank()) {
                postListenBrainz(lbToken, buildListenBrainzPayloadJson(song, "playing_now"))
            }
            val lfmKey = settings.lastFmApiKey.trim()
            val lfmSecret = settings.lastFmApiSecret.trim()
            val lfmSession = settings.lastFmSessionKey.trim()
            if (lfmKey.isNotBlank() && lfmSecret.isNotBlank() && lfmSession.isNotBlank()) {
                postLastFmMethod(
                    apiKey = lfmKey,
                    apiSecret = lfmSecret,
                    params = mapOf(
                        "method" to "track.updateNowPlaying",
                        "api_key" to lfmKey,
                        "sk" to lfmSession,
                        "artist" to song.artist,
                        "track" to song.title,
                        "album" to song.album,
                    )
                )
            }
        }
    }

    fun onTrackScrobbled(context: Context, song: Song, startedAtSec: Long) {
        val appContext = context.applicationContext
        val settings = SettingsManager.getInstance(appContext)
        if (settings.isScrobbleBroadcastEnabled) {
            sendScrobbleBroadcast(appContext, song, state = 3)
        }

        scope.launch {
            if (settings.isSubsonicSyncEnabled && song.providerId != null && !song.remoteId.isNullOrBlank()) {
                findSubsonicConfig(appContext, song.providerId)?.let { cfg ->
                    SubsonicClient(cfg).scrobble(song.remoteId, submission = true)
                }
            }
            val lbToken = settings.listenBrainzToken.trim()
            if (lbToken.isNotBlank()) {
                postListenBrainz(lbToken, buildListenBrainzPayloadJson(song, "single", startedAtSec))
            }
            val lfmKey = settings.lastFmApiKey.trim()
            val lfmSecret = settings.lastFmApiSecret.trim()
            val lfmSession = settings.lastFmSessionKey.trim()
            if (lfmKey.isNotBlank() && lfmSecret.isNotBlank() && lfmSession.isNotBlank()) {
                postLastFmMethod(
                    apiKey = lfmKey,
                    apiSecret = lfmSecret,
                    params = mapOf(
                        "method" to "track.scrobble",
                        "api_key" to lfmKey,
                        "sk" to lfmSession,
                        "artist" to song.artist,
                        "track" to song.title,
                        "album" to song.album,
                        "timestamp" to startedAtSec.toString(),
                    )
                )
            }
        }
    }

    fun syncFavoriteToRemoteServer(context: Context, song: Song, isFavorite: Boolean) {
        val appContext = context.applicationContext
        val settings = SettingsManager.getInstance(appContext)
        if (!settings.isSubsonicSyncEnabled) return
        val providerId = song.providerId ?: return
        val remoteId = song.remoteId?.takeIf { it.isNotBlank() } ?: return
        scope.launch {
            findSubsonicConfig(appContext, providerId)?.let { cfg ->
                SubsonicClient(cfg).setStarred(remoteId, isFavorite)
            }
        }
    }

    suspend fun authenticateLastFm(
        apiKey: String,
        apiSecret: String,
        username: String,
        password: String,
    ): Result<String> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        runCatching {
            val rawParams = mapOf(
                "method" to "auth.getMobileSession",
                "api_key" to apiKey.trim(),
                "username" to username.trim(),
                "password" to password,
            )
            val sig = computeLastFmApiSignature(rawParams, apiSecret.trim())
            val form = FormBody.Builder().apply {
                rawParams.forEach { (k, v) -> add(k, v) }
                add("api_sig", sig)
                add("format", "json")
            }.build()
            val req = Request.Builder()
                .url("https://ws.audioscrobbler.com/2.0/")
                .post(form)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Last.fm HTTP ${resp.code}")
                val obj = JsonParser.parseString(body).asJsonObject
                if (obj.has("error")) {
                    error(obj.get("message")?.asString ?: "Last.fm auth failed")
                }
                obj.getAsJsonObject("session")?.get("key")?.asString
                    ?: error("Missing session key")
            }
        }
    }

    private fun findSubsonicConfig(context: Context, providerId: String): RemoteProviderConfig? {
        return ProvidersManager.getInstance(context)
            .providers
            .value
            .firstOrNull { it.id == providerId && it.type == ProviderType.SUBSONIC }
    }

    private fun postListenBrainz(token: String, jsonBody: String) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.listenbrainz.org/1/submit-listens")
                .addHeader("Authorization", "Token $token")
                .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().close()
        }.onFailure {
            Log.d(TAG, "ListenBrainz submit failed: ${it.message}")
        }
    }

    private fun postLastFmMethod(apiKey: String, apiSecret: String, params: Map<String, String>) {
        runCatching {
            val sig = computeLastFmApiSignature(params, apiSecret)
            val form = FormBody.Builder().apply {
                params.forEach { (k, v) -> add(k, v) }
                add("api_sig", sig)
                add("format", "json")
            }.build()
            val req = Request.Builder()
                .url("https://ws.audioscrobbler.com/2.0/")
                .post(form)
                .build()
            httpClient.newCall(req).execute().close()
        }.onFailure {
            Log.d(TAG, "Last.fm submit failed: ${it.message}")
        }
    }

    private fun sendScrobbleBroadcast(context: Context, song: Song, state: Int) {
        runCatching {
            val intent = Intent("com.adam.aslfms.notify.playstatechanged").apply {
                putExtra("app-name", "Music")
                putExtra("app-package", context.packageName)
                putExtra("state", state)
                putExtra("artist", song.artist)
                putExtra("track", song.title)
                putExtra("album", song.album)
                putExtra("duration", (song.duration / 1000L).toInt())
                putExtra("source", "P")
            }
            context.sendBroadcast(intent)
        }
    }
}
