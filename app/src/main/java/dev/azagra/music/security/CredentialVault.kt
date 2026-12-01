package dev.azagra.music.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Optional credential encryption vault backed by AES-256-GCM + PBKDF2-HMAC-SHA256
 * with optional Android Keystore biometric unlock (`BiometricPrompt.CryptoObject`).
 *
 * When disabled (the default), secrets pass through in plain text.
 * When enabled, all server passwords/tokens and scrobbling secrets are encrypted
 * with a random 256-bit DEK wrapped by the user's Master Password and optionally
 * wrapped by an authentication-bound Android Keystore key.
 */
class CredentialVault private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var activeDekBytes: ByteArray? = null

    private val _isEncryptionEnabledFlow = MutableStateFlow(prefs.getBoolean(KEY_ENCRYPTION_ENABLED, false))
    val isEncryptionEnabledFlow: StateFlow<Boolean> = _isEncryptionEnabledFlow.asStateFlow()

    private val _isBiometricEnabledFlow = MutableStateFlow(prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false))
    val isBiometricEnabledFlow: StateFlow<Boolean> = _isBiometricEnabledFlow.asStateFlow()

    private val _isLockedFlow = MutableStateFlow(prefs.getBoolean(KEY_ENCRYPTION_ENABLED, false))
    val isLockedFlow: StateFlow<Boolean> = _isLockedFlow.asStateFlow()

    private val _isSensitiveVerifiedFlow = MutableStateFlow(false)
    val isSensitiveVerifiedFlow: StateFlow<Boolean> = _isSensitiveVerifiedFlow.asStateFlow()

    val isEncryptionEnabled: Boolean
        get() = _isEncryptionEnabledFlow.value

    val isBiometricEnabled: Boolean
        get() = _isBiometricEnabledFlow.value

    val isLocked: Boolean
        get() = isEncryptionEnabled && activeDekBytes == null

    val isSensitiveVerified: Boolean
        get() = _isSensitiveVerifiedFlow.value

    val needsSensitiveAuth: Boolean
        get() = isEncryptionEnabled && !_isSensitiveVerifiedFlow.value

    init {
        if (isEncryptionEnabled) {
            tryAutoUnlockFromKeystore()
        }
    }

    fun canUseBiometric(context: Context = appContext): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    @Synchronized
    fun enableEncryption(password: CharArray) {
        val salt = CredentialCrypto.generateSalt()
        val dek = CredentialCrypto.generateDek()
        val kek = CredentialCrypto.deriveKeyFromPassword(password, salt)
        val wrappedDek = CredentialCrypto.encryptBytes(dek, kek, AAD_DEK_PASSWORD)

        prefs.edit()
            .putBoolean(KEY_ENCRYPTION_ENABLED, true)
            .putString(KEY_SALT, CredentialCrypto.encodeBase64(salt))
            .putString(KEY_WRAPPED_DEK_PASSWORD, wrappedDek)
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .remove(KEY_WRAPPED_DEK_BIOMETRIC)
            .commit()

        activeDekBytes?.fill(0)
        activeDekBytes = dek
        persistKeystoreAutoWrap(dek)
        _isEncryptionEnabledFlow.value = true
        _isBiometricEnabledFlow.value = false
        _isLockedFlow.value = false
        _isSensitiveVerifiedFlow.value = true
    }

    @Synchronized
    fun verifyPassword(password: CharArray): Boolean {
        if (!isEncryptionEnabled) return true
        val saltB64 = prefs.getString(KEY_SALT, null) ?: return false
        val wrapped = prefs.getString(KEY_WRAPPED_DEK_PASSWORD, null) ?: return false
        return runCatching {
            val salt = CredentialCrypto.decodeBase64(saltB64)
            val kek = CredentialCrypto.deriveKeyFromPassword(password, salt)
            val unwrapped = CredentialCrypto.decryptBytes(wrapped, kek, AAD_DEK_PASSWORD)
            unwrapped.fill(0)
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun unlockWithPassword(password: CharArray): Boolean {
        if (!isEncryptionEnabled) {
            _isLockedFlow.value = false
            return true
        }
        val saltB64 = prefs.getString(KEY_SALT, null) ?: return false
        val wrapped = prefs.getString(KEY_WRAPPED_DEK_PASSWORD, null) ?: return false
        return runCatching {
            val salt = CredentialCrypto.decodeBase64(saltB64)
            val kek = CredentialCrypto.deriveKeyFromPassword(password, salt)
            val dek = CredentialCrypto.decryptBytes(wrapped, kek, AAD_DEK_PASSWORD)
            activeDekBytes?.fill(0)
            activeDekBytes = dek
            ensureKeystoreAutoWrap(dek)
            _isLockedFlow.value = false
            _isSensitiveVerifiedFlow.value = true
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun prepareBiometricEnrollCipher(): Cipher? {
        if (!isEncryptionEnabled || activeDekBytes == null || !canUseBiometric()) return null
        return runCatching {
            deleteBiometricKeystoreKey()
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val builder = KeyGenParameterSpec.Builder(
                BIOMETRIC_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(CredentialCrypto.AES_KEY_SIZE_BITS)
                .setUserAuthenticationRequired(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                builder.setInvalidatedByBiometricEnrollment(true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }

            keyGenerator.init(builder.build())
            val secretKey = keyGenerator.generateKey()
            Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, secretKey)
            }
        }.getOrNull()
    }

    @Synchronized
    fun completeBiometricEnroll(cipher: Cipher): Boolean {
        val dek = activeDekBytes ?: return false
        return runCatching {
            val wrapped = CredentialCrypto.encryptBytesWithCipher(dek, cipher, AAD_DEK_BIOMETRIC)
            prefs.edit()
                .putString(KEY_WRAPPED_DEK_BIOMETRIC, wrapped)
                .putBoolean(KEY_BIOMETRIC_ENABLED, true)
                .commit()
            _isBiometricEnabledFlow.value = true
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun prepareBiometricUnlockCipher(): Cipher? {
        if (!isEncryptionEnabled || !isBiometricEnabled) return null
        val wrapped = prefs.getString(KEY_WRAPPED_DEK_BIOMETRIC, null) ?: return null
        return try {
            val iv = CredentialCrypto.extractIv(wrapped)
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val secretKey = keyStore.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey ?: return null
            Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(CredentialCrypto.GCM_TAG_LENGTH_BITS, iv))
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            disableBiometric()
            null
        } catch (_: Throwable) {
            null
        }
    }

    @Synchronized
    fun unlockWithBiometricCipher(cipher: Cipher): Boolean {
        if (!isEncryptionEnabled || !isBiometricEnabled) return false
        val wrapped = prefs.getString(KEY_WRAPPED_DEK_BIOMETRIC, null) ?: return false
        return runCatching {
            val dek = CredentialCrypto.decryptBytesWithCipher(wrapped, cipher, AAD_DEK_BIOMETRIC)
            activeDekBytes?.fill(0)
            activeDekBytes = dek
            ensureKeystoreAutoWrap(dek)
            _isLockedFlow.value = false
            _isSensitiveVerifiedFlow.value = true
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun disableBiometric() {
        deleteBiometricKeystoreKey()
        prefs.edit()
            .putBoolean(KEY_BIOMETRIC_ENABLED, false)
            .remove(KEY_WRAPPED_DEK_BIOMETRIC)
            .commit()
        _isBiometricEnabledFlow.value = false
    }

    /**
     * Disables encryption and wipes vault metadata/keys.
     * Callers must migrate secrets back to plain text before invoking this method.
     */
    @Synchronized
    fun disableEncryption() {
        deleteBiometricKeystoreKey()
        deleteAutoKeystoreKey()
        activeDekBytes?.fill(0)
        activeDekBytes = null
        prefs.edit().clear().commit()
        _isEncryptionEnabledFlow.value = false
        _isBiometricEnabledFlow.value = false
        _isLockedFlow.value = false
        _isSensitiveVerifiedFlow.value = false
    }

    @Synchronized
    fun lock() {
        activeDekBytes?.fill(0)
        activeDekBytes = null
        _isLockedFlow.value = isEncryptionEnabled
        _isSensitiveVerifiedFlow.value = false
    }

    fun encryptSecret(fieldName: String, plaintext: String): String {
        if (plaintext.isEmpty() || !isEncryptionEnabled) return plaintext
        val dek = activeDekBytes ?: throw IllegalStateException("Credential vault is locked")
        val key = CredentialCrypto.secretKeyFromRawBytes(dek)
        return CredentialCrypto.encryptString(plaintext, key, fieldName)
    }

    fun decryptSecret(fieldName: String, stored: String): String {
        if (stored.isEmpty()) return ""
        if (!CredentialCrypto.isEncryptedPayload(stored)) return stored
        val dek = activeDekBytes ?: return ""
        return runCatching {
            val key = CredentialCrypto.secretKeyFromRawBytes(dek)
            CredentialCrypto.decryptString(stored, key, fieldName)
        }.getOrDefault("")
    }

    @Synchronized
    private fun tryAutoUnlockFromKeystore(): Boolean {
        val wrapped = prefs.getString(KEY_WRAPPED_DEK_KEYSTORE, null) ?: return false
        return runCatching {
            val iv = CredentialCrypto.extractIv(wrapped)
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val secretKey = keyStore.getKey(AUTO_KEY_ALIAS, null) as? SecretKey ?: return false
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(CredentialCrypto.GCM_TAG_LENGTH_BITS, iv))
            }
            val dek = CredentialCrypto.decryptBytesWithCipher(wrapped, cipher, AAD_DEK_KEYSTORE)
            activeDekBytes?.fill(0)
            activeDekBytes = dek
            _isLockedFlow.value = false
            true
        }.getOrDefault(false)
    }

    private fun ensureKeystoreAutoWrap(dek: ByteArray) {
        if (prefs.getString(KEY_WRAPPED_DEK_KEYSTORE, null) == null) {
            persistKeystoreAutoWrap(dek)
        }
    }

    private fun persistKeystoreAutoWrap(dek: ByteArray) {
        runCatching {
            deleteAutoKeystoreKey()
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                AUTO_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(CredentialCrypto.AES_KEY_SIZE_BITS)
                .setUserAuthenticationRequired(false)
                .build()
            keyGenerator.init(spec)
            val secretKey = keyGenerator.generateKey()
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                init(Cipher.ENCRYPT_MODE, secretKey)
            }
            val wrapped = CredentialCrypto.encryptBytesWithCipher(dek, cipher, AAD_DEK_KEYSTORE)
            prefs.edit().putString(KEY_WRAPPED_DEK_KEYSTORE, wrapped).commit()
        }
    }

    private fun deleteAutoKeystoreKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(AUTO_KEY_ALIAS)) {
                keyStore.deleteEntry(AUTO_KEY_ALIAS)
            }
        }
    }

    private fun deleteBiometricKeystoreKey() {
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(BIOMETRIC_KEY_ALIAS)) {
                keyStore.deleteEntry(BIOMETRIC_KEY_ALIAS)
            }
        }
    }

    companion object {
        const val PREFS_NAME = "music_vault"
        private const val KEY_ENCRYPTION_ENABLED = "encryption_enabled"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_SALT = "pbkdf2_salt"
        private const val KEY_WRAPPED_DEK_PASSWORD = "wrapped_dek_password"
        private const val KEY_WRAPPED_DEK_BIOMETRIC = "wrapped_dek_biometric"
        private const val KEY_WRAPPED_DEK_KEYSTORE = "wrapped_dek_keystore"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val BIOMETRIC_KEY_ALIAS = "music_vault_biometric_key"
        private const val AUTO_KEY_ALIAS = "music_vault_auto_key"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private val AAD_DEK_PASSWORD = "dek_password".toByteArray(Charsets.UTF_8)
        private val AAD_DEK_BIOMETRIC = "dek_biometric".toByteArray(Charsets.UTF_8)
        private val AAD_DEK_KEYSTORE = "dek_keystore".toByteArray(Charsets.UTF_8)

        @Volatile
        private var INSTANCE: CredentialVault? = null

        fun getInstance(context: Context): CredentialVault {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: CredentialVault(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
