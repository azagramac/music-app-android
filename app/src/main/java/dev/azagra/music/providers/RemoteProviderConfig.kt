package dev.azagra.music.providers

import java.util.UUID

enum class ProviderType(val displayName: String, val defaultPortHint: String) {
    SUBSONIC("Subsonic / OpenSubsonic / Navidrome", "https://music.example.com"),
    JELLYFIN("Jellyfin", "https://jellyfin.example.com"),
    AMPACHE("Ampache", "https://ampache.example.com")
}

data class RemoteProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val type: ProviderType,
    val name: String,
    val url: String,
    val username: String,
    val password: String,
    val useLegacyAuth: Boolean = false,
    val cachedToken: String? = null,
    val deviceId: String = UUID.randomUUID().toString(),
)

data class LocalStorageVolume(
    val volumeName: String,
    val displayName: String,
    val isPrimary: Boolean,
)
