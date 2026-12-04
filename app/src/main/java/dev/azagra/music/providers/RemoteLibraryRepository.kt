package dev.azagra.music.providers
import androidx.core.content.edit

import android.content.Context
import android.net.Uri
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dev.azagra.music.audio.HiResCriterion
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import dev.azagra.music.library.UriTypeAdapter
import java.io.File

object RemoteLibraryRepository {
    private val gson = GsonBuilder()
        .registerTypeAdapter(Uri::class.java, UriTypeAdapter())
        .disableHtmlEscaping()
        .create()

    suspend fun testConnection(context: Context, config: RemoteProviderConfig): Result<String> {
        val manager = ProvidersManager.getInstance(context)
        return when (config.type) {
            ProviderType.SUBSONIC -> SubsonicClient(config).testConnection()
            ProviderType.JELLYFIN -> JellyfinClient(config) { token ->
                manager.updateCachedToken(config.id, token)
            }.testConnection()
            ProviderType.AMPACHE -> AmpacheClient(config).testConnection()
        }
    }

    suspend fun syncRemoteSongs(context: Context, config: RemoteProviderConfig): Result<List<Song>> {
        val manager = ProvidersManager.getInstance(context)
        val settingsManager = SettingsManager.getInstance(context)
        val rawLossless = settingsManager.isRemoteRawLosslessEnabled
        val hiResCriterion = HiResCriterion.fromId(settingsManager.hiResCriterion)
        val syncPrefs = context.applicationContext.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE)
        val sigKey = "scan_sig_${config.id}_raw_${rawLossless}_hires_${hiResCriterion.id}"

        val result = when (config.type) {
            ProviderType.SUBSONIC -> {
                val client = SubsonicClient(
                    config = config,
                    useRawLossless = rawLossless,
                    hiResCriterion = hiResCriterion,
                )
                val cached = getCachedRemoteSongs(context, config.id)
                val remoteSig = client.getScanStatusSignature()
                val savedSig = syncPrefs.getString(sigKey, null)
                if (remoteSig != null && remoteSig == savedSig && cached.isNotEmpty()) {
                    Result.success(cached)
                } else {
                    client.fetchAllSongs().also { res ->
                        if (res.isSuccess && remoteSig != null) {
                            syncPrefs.edit { putString(sigKey, remoteSig) }
                        }
                    }
                }
            }
            ProviderType.JELLYFIN -> JellyfinClient(
                config = config,
                hiResCriterion = hiResCriterion,
            ) { token ->
                manager.updateCachedToken(config.id, token)
            }.fetchAllSongs()
            ProviderType.AMPACHE -> AmpacheClient(
                config = config,
                hiResCriterion = hiResCriterion,
            ).fetchAllSongs()
        }
        result.getOrNull()?.let { songs ->
            saveCachedRemoteSongs(context, config.id, songs)
        }
        return result
    }

    private const val SYNC_PREFS_NAME = "music_remote_sync"

    fun getCachedRemoteSongs(context: Context, providerId: String): List<Song> {
        val cacheFile = File(context.filesDir, "remote_songs_${providerId}.json")
        if (!cacheFile.exists()) return emptyList()
        return runCatching {
            val type = object : TypeToken<List<Song>>() {}.type
            gson.fromJson<List<Song>>(cacheFile.readText(), type) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun saveCachedRemoteSongs(context: Context, providerId: String, songs: List<Song>) {
        runCatching {
            val cacheFile = File(context.filesDir, "remote_songs_${providerId}.json")
            cacheFile.writeText(gson.toJson(songs))
        }
    }
}
