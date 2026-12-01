package dev.azagra.music.settings

import android.content.Context
import android.content.SharedPreferences
import dev.azagra.music.security.CredentialVault

/**
 * Domain store for scrobbling toggles and encrypted ListenBrainz / Last.fm credentials.
 */
class ScrobbleSettingsStore(
    private val appContext: Context,
    private val prefs: SharedPreferences,
) {
    private val credentialVault by lazy { CredentialVault.getInstance(appContext) }

    var isSubsonicSyncEnabled: Boolean
        get() = prefs.getBoolean("subsonic_sync_enabled", true)
        set(value) = prefs.edit().putBoolean("subsonic_sync_enabled", value).apply()

    var isScrobbleBroadcastEnabled: Boolean
        get() = prefs.getBoolean("scrobble_broadcast_enabled", false)
        set(value) = prefs.edit().putBoolean("scrobble_broadcast_enabled", value).apply()

    private fun readSecretPref(prefKey: String, fieldName: String): String {
        val raw = prefs.getString(prefKey, "") ?: ""
        return credentialVault.decryptSecret(fieldName, raw)
    }

    private fun writeSecretPref(prefKey: String, fieldName: String, value: String) {
        val trimmed = value.trim()
        if (credentialVault.isEncryptionEnabled && credentialVault.isLocked) {
            return
        }
        val stored = if (trimmed.isEmpty()) "" else credentialVault.encryptSecret(fieldName, trimmed)
        prefs.edit().putString(prefKey, stored).apply()
    }

    fun migrateScrobbleSecretsToEncrypted() {
        if (credentialVault.isLocked) return
        val lb = readSecretPref("listenbrainz_token", "listenbrainz_token")
        val lfmSecret = readSecretPref("lastfm_api_secret", "lastfm_api_secret")
        val lfmSession = readSecretPref("lastfm_session_key", "lastfm_session_key")
        prefs.edit()
            .putString("listenbrainz_token", if (lb.isEmpty()) "" else credentialVault.encryptSecret("listenbrainz_token", lb))
            .putString("lastfm_api_secret", if (lfmSecret.isEmpty()) "" else credentialVault.encryptSecret("lastfm_api_secret", lfmSecret))
            .putString("lastfm_session_key", if (lfmSession.isEmpty()) "" else credentialVault.encryptSecret("lastfm_session_key", lfmSession))
            .apply()
    }

    fun migrateScrobbleSecretsToPlain() {
        val lb = readSecretPref("listenbrainz_token", "listenbrainz_token")
        val lfmSecret = readSecretPref("lastfm_api_secret", "lastfm_api_secret")
        val lfmSession = readSecretPref("lastfm_session_key", "lastfm_session_key")
        prefs.edit()
            .putString("listenbrainz_token", lb)
            .putString("lastfm_api_secret", lfmSecret)
            .putString("lastfm_session_key", lfmSession)
            .apply()
    }

    var listenBrainzToken: String
        get() = readSecretPref("listenbrainz_token", "listenbrainz_token")
        set(value) = writeSecretPref("listenbrainz_token", "listenbrainz_token", value)

    var lastFmApiKey: String
        get() = prefs.getString("lastfm_api_key", "") ?: ""
        set(value) = prefs.edit().putString("lastfm_api_key", value.trim()).apply()

    var lastFmApiSecret: String
        get() = readSecretPref("lastfm_api_secret", "lastfm_api_secret")
        set(value) = writeSecretPref("lastfm_api_secret", "lastfm_api_secret", value)

    var lastFmSessionKey: String
        get() = readSecretPref("lastfm_session_key", "lastfm_session_key")
        set(value) = writeSecretPref("lastfm_session_key", "lastfm_session_key", value)

    var lastFmUsername: String
        get() = prefs.getString("lastfm_username", "") ?: ""
        set(value) = prefs.edit().putString("lastfm_username", value.trim()).apply()
}
