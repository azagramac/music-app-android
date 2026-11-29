package dev.azagra.music.providers

import android.content.Context
import android.net.Uri
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import dev.azagra.music.tools.SettingsManager
import dev.azagra.music.tools.Song
import dev.azagra.music.tools.UriTypeAdapter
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
        val rawLossless = SettingsManager.getInstance(context).isRemoteRawLosslessEnabled
        val result = when (config.type) {
            ProviderType.SUBSONIC -> SubsonicClient(config, useRawLossless = rawLossless).fetchAllSongs()
            ProviderType.JELLYFIN -> JellyfinClient(config) { token ->
                manager.updateCachedToken(config.id, token)
            }.fetchAllSongs()
            ProviderType.AMPACHE -> AmpacheClient(config).fetchAllSongs()
        }
        result.getOrNull()?.let { songs ->
            saveCachedRemoteSongs(context, config.id, songs)
        }
        return result
    }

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
