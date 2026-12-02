package dev.azagra.music.providers
import androidx.core.content.edit

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.azagra.music.security.CredentialVault
import dev.azagra.music.tools.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.abs

class ProvidersManager private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val settingsManager = SettingsManager.getInstance(appContext)
    private val vault = CredentialVault.getInstance(appContext)
    private val gson = Gson()

    private val _providers = MutableStateFlow(loadProviders())
    val providers: StateFlow<List<RemoteProviderConfig>> = _providers.asStateFlow()

    private val _activeProviderKey = MutableStateFlow(settingsManager.activeProviderKey)
    val activeProviderKey: StateFlow<String> = _activeProviderKey.asStateFlow()

    private val _changeVersion = MutableStateFlow(0L)
    val changeVersion: StateFlow<Long> = _changeVersion.asStateFlow()

    private fun readRawProviders(): List<RemoteProviderConfig> {
        val json = prefs.getString(KEY_PROVIDERS_JSON, null) ?: return emptyList()
        return runCatching {
            val type = object : TypeToken<List<RemoteProviderConfig>>() {}.type
            gson.fromJson<List<RemoteProviderConfig>>(json, type) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    private fun loadProviders(): List<RemoteProviderConfig> {
        val raw = readRawProviders()
        if (!vault.isEncryptionEnabled) return raw
        if (vault.isLocked) {
            return raw.map { it.copy(password = "", cachedToken = null) }
        }
        return raw.map { cfg ->
            cfg.copy(
                password = vault.decryptSecret(passwordFieldKey(cfg.id), cfg.password),
                cachedToken = cfg.cachedToken?.let { tok ->
                    vault.decryptSecret(tokenFieldKey(cfg.id), tok).ifEmpty { null }
                },
            )
        }
    }

    private fun writeProvidersToPrefs(list: List<RemoteProviderConfig>, encrypt: Boolean) {
        val toStore = if (!encrypt) {
            list
        } else if (vault.isLocked) {
            val existingById = readRawProviders().associateBy { it.id }
            list.map { cfg ->
                val rawExisting = existingById[cfg.id]
                cfg.copy(
                    password = rawExisting?.password ?: cfg.password,
                    cachedToken = rawExisting?.cachedToken ?: cfg.cachedToken,
                )
            }
        } else {
            list.map { cfg ->
                cfg.copy(
                    password = vault.encryptSecret(passwordFieldKey(cfg.id), cfg.password),
                    cachedToken = cfg.cachedToken?.takeIf { it.isNotEmpty() }?.let { tok ->
                        vault.encryptSecret(tokenFieldKey(cfg.id), tok)
                    },
                )
            }
        }
        prefs.edit { putString(KEY_PROVIDERS_JSON, gson.toJson(toStore)) }
    }

    private fun persistProviders(list: List<RemoteProviderConfig>) {
        writeProvidersToPrefs(list, encrypt = vault.isEncryptionEnabled)
        _providers.value = list
        notifyChanged()
    }

    fun reloadFromVault() {
        _providers.value = loadProviders()
        notifyChanged()
    }

    fun migrateCredentialsToEncrypted() {
        val current = _providers.value
        writeProvidersToPrefs(current, encrypt = true)
    }

    fun migrateCredentialsToPlain() {
        val current = loadProviders()
        writeProvidersToPrefs(current, encrypt = false)
        _providers.value = current
        notifyChanged()
    }

    private fun passwordFieldKey(providerId: String): String = "provider_${providerId}_password"

    private fun tokenFieldKey(providerId: String): String = "provider_${providerId}_token"

    fun notifyChanged() {
        _changeVersion.value = _changeVersion.value + 1L
    }

    fun addProvider(config: RemoteProviderConfig) {
        val normalized = config.copy(url = normalizeUrl(config.url))
        val updated = _providers.value + normalized
        persistProviders(updated)
    }

    fun updateProvider(config: RemoteProviderConfig) {
        val normalized = config.copy(url = normalizeUrl(config.url))
        val updated = _providers.value.map { if (it.id == normalized.id) normalized else it }
        persistProviders(updated)
    }

    fun updateCachedToken(providerId: String, token: String?) {
        val current = _providers.value
        val existing = current.find { it.id == providerId } ?: return
        if (existing.cachedToken == token) return
        val updated = current.map { if (it.id == providerId) it.copy(cachedToken = token) else it }
        writeProvidersToPrefs(updated, encrypt = vault.isEncryptionEnabled)
        _providers.value = updated
    }

    fun deleteProvider(providerId: String) {
        val updated = _providers.value.filterNot { it.id == providerId }
        if (_activeProviderKey.value == "remote:$providerId") {
            setActiveProvider("local:all")
        }
        runCatching {
            File(appContext.filesDir, "remote_songs_${providerId}.json").delete()
        }
        persistProviders(updated)
    }

    fun setActiveProvider(key: String) {
        val sanitized = key.ifBlank { "local:all" }
        settingsManager.activeProviderKey = sanitized
        _activeProviderKey.value = sanitized
        notifyChanged()
    }

    fun getActiveRemoteProvider(): RemoteProviderConfig? {
        val key = _activeProviderKey.value
        if (!key.startsWith(REMOTE_PREFIX)) return null
        val id = key.removePrefix(REMOTE_PREFIX)
        return _providers.value.find { it.id == id }
    }

    fun getActiveLocalVolume(): String? {
        val key = _activeProviderKey.value
        if (!key.startsWith(LOCAL_PREFIX)) return null
        val volume = key.removePrefix(LOCAL_PREFIX)
        return if (volume == "all" || volume.isBlank()) null else volume
    }

    companion object {
        private const val PREFS_NAME = "music_providers"
        private const val KEY_PROVIDERS_JSON = "providers_json"
        const val LOCAL_ALL_KEY = "local:all"
        const val LOCAL_PREFIX = "local:"
        const val REMOTE_PREFIX = "remote:"

        @Volatile
        private var INSTANCE: ProvidersManager? = null

        fun getInstance(context: Context): ProvidersManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ProvidersManager(context.applicationContext).also { INSTANCE = it }
            }
        }

        fun normalizeUrl(raw: String): String {
            var trimmed = raw.trim().trimEnd('/')
            if (trimmed.isNotEmpty() && !trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
                trimmed = "https://$trimmed"
            }
            return trimmed
        }

        /**
         * Produces a deterministic negative non-zero 64-bit ID so remote tracks never collide
         * with positive Android MediaStore track IDs.
         */
        fun stableRemoteSongId(providerId: String, remoteItemId: String): Long {
            val input = "$providerId:$remoteItemId"
            var hash = -0x340d631b7bdddcdbL
            for (ch in input) {
                hash = hash xor ch.code.toLong()
                hash *= 0x100000001b3L
            }
            val positive = abs(hash).let { if (it == 0L || it == Long.MIN_VALUE) 1L else it }
            return -positive
        }
    }
}
