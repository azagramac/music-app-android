package dev.azagra.music.security

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JVM cryptographic primitives for optional credential encryption:
 * - AES-256-GCM authenticated encryption (12-byte random IV, 128-bit auth tag).
 * - PBKDF2WithHmacSHA256 key derivation (120,000 iterations, 16-byte random salt, 256-bit key).
 */
object CredentialCrypto {
    const val AES_KEY_SIZE_BITS = 256
    const val AES_KEY_SIZE_BYTES = 32
    const val GCM_IV_LENGTH_BYTES = 12
    const val GCM_TAG_LENGTH_BITS = 128
    const val SALT_LENGTH_BYTES = 16
    const val PBKDF2_ITERATIONS = 120_000
    const val PAYLOAD_VERSION = "v1"

    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private val secureRandom = SecureRandom()

    fun generateRandomBytes(length: Int): ByteArray {
        require(length > 0) { "Length must be positive" }
        return ByteArray(length).also { secureRandom.nextBytes(it) }
    }

    fun generateDek(): ByteArray = generateRandomBytes(AES_KEY_SIZE_BYTES)

    fun generateSalt(): ByteArray = generateRandomBytes(SALT_LENGTH_BYTES)

    fun deriveKeyFromPassword(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = PBKDF2_ITERATIONS,
    ): SecretKey {
        require(password.isNotEmpty()) { "Password must not be empty" }
        require(salt.size >= SALT_LENGTH_BYTES) { "Salt must be at least $SALT_LENGTH_BYTES bytes" }
        val spec = PBEKeySpec(password, salt, iterations, AES_KEY_SIZE_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            try {
                SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }

    fun secretKeyFromRawBytes(rawKey: ByteArray): SecretKey {
        require(rawKey.size == AES_KEY_SIZE_BYTES) { "AES-256 key must be $AES_KEY_SIZE_BYTES bytes" }
        return SecretKeySpec(rawKey, "AES")
    }

    fun encryptBytes(
        plaintext: ByteArray,
        key: SecretKey,
        associatedData: ByteArray? = null,
    ): String {
        val iv = generateRandomBytes(GCM_IV_LENGTH_BYTES)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        if (associatedData != null && associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData)
        }
        val ciphertext = cipher.doFinal(plaintext)
        return encodePayload(iv, ciphertext)
    }

    fun encryptBytesWithCipher(
        plaintext: ByteArray,
        cipher: Cipher,
        associatedData: ByteArray? = null,
    ): String {
        if (associatedData != null && associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData)
        }
        val iv = cipher.iv ?: throw GeneralSecurityException("Cipher IV unavailable")
        val ciphertext = cipher.doFinal(plaintext)
        return encodePayload(iv, ciphertext)
    }

    fun decryptBytes(
        encodedPayload: String,
        key: SecretKey,
        associatedData: ByteArray? = null,
    ): ByteArray {
        val (iv, ciphertext) = decodePayload(encodedPayload)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        if (associatedData != null && associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData)
        }
        return cipher.doFinal(ciphertext)
    }

    fun decryptBytesWithCipher(
        encodedPayload: String,
        cipher: Cipher,
        associatedData: ByteArray? = null,
    ): ByteArray {
        val (_, ciphertext) = decodePayload(encodedPayload)
        if (associatedData != null && associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData)
        }
        return cipher.doFinal(ciphertext)
    }

    fun extractIv(encodedPayload: String): ByteArray = decodePayload(encodedPayload).first

    fun encryptString(
        plaintext: String,
        key: SecretKey,
        associatedData: String? = null,
    ): String {
        val aad = associatedData?.toByteArray(Charsets.UTF_8)
        return encryptBytes(plaintext.toByteArray(Charsets.UTF_8), key, aad)
    }

    fun decryptString(
        encodedPayload: String,
        key: SecretKey,
        associatedData: String? = null,
    ): String {
        val aad = associatedData?.toByteArray(Charsets.UTF_8)
        return String(decryptBytes(encodedPayload, key, aad), Charsets.UTF_8)
    }

    fun isEncryptedPayload(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        val parts = value.split(":")
        return parts.size == 3 && parts[0] == PAYLOAD_VERSION && parts[1].isNotEmpty() && parts[2].isNotEmpty()
    }

    private const val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private val BASE64_DECODE_TABLE = IntArray(128) { -1 }.apply {
        for (i in BASE64_ALPHABET.indices) {
            this[BASE64_ALPHABET[i].code] = i
        }
    }

    /**
     * Pure Kotlin RFC 4648 Base64 encoder (compatible with Android API 24+ and pure JVM tests).
     */
    fun encodeBase64(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2

            out.append(BASE64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    /**
     * Pure Kotlin RFC 4648 Base64 decoder (compatible with Android API 24+ and pure JVM tests).
     */
    fun decodeBase64(encoded: String): ByteArray {
        val clean = encoded.trim()
        if (clean.isEmpty()) return ByteArray(0)
        if (clean.length % 4 != 0) throw IllegalArgumentException("Invalid Base64 length")
        val padding = when {
            clean.endsWith("==") -> 2
            clean.endsWith("=") -> 1
            else -> 0
        }
        val out = ByteArray((clean.length / 4) * 3 - padding)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeBase64Char(clean[i])
            val c1 = decodeBase64Char(clean[i + 1])
            val c2Char = clean[i + 2]
            val c3Char = clean[i + 3]
            val c2 = if (c2Char == '=') 0 else decodeBase64Char(c2Char)
            val c3 = if (c3Char == '=') 0 else decodeBase64Char(c3Char)
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3

            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (c2Char != '=' && outIdx < out.size) {
                out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (c3Char != '=' && outIdx < out.size) {
                out[outIdx++] = (triple and 0xFF).toByte()
            }
            i += 4
        }
        return out
    }

    private fun decodeBase64Char(ch: Char): Int {
        val code = ch.code
        if (code !in 0..127) throw IllegalArgumentException("Invalid Base64 character: $ch")
        val value = BASE64_DECODE_TABLE[code]
        if (value == -1) throw IllegalArgumentException("Invalid Base64 character: $ch")
        return value
    }

    private fun encodePayload(iv: ByteArray, ciphertext: ByteArray): String {
        val ivB64 = encodeBase64(iv)
        val ctB64 = encodeBase64(ciphertext)
        return "$PAYLOAD_VERSION:$ivB64:$ctB64"
    }

    private fun decodePayload(encodedPayload: String): Pair<ByteArray, ByteArray> {
        val parts = encodedPayload.split(":")
        if (parts.size != 3 || parts[0] != PAYLOAD_VERSION) {
            throw GeneralSecurityException("Unsupported encrypted payload format")
        }
        val iv = try {
            decodeBase64(parts[1])
        } catch (e: IllegalArgumentException) {
            throw GeneralSecurityException("Invalid IV encoding", e)
        }
        val ciphertext = try {
            decodeBase64(parts[2])
        } catch (e: IllegalArgumentException) {
            throw GeneralSecurityException("Invalid ciphertext encoding", e)
        }
        if (iv.size != GCM_IV_LENGTH_BYTES) {
            throw GeneralSecurityException("Unexpected GCM IV length: ${iv.size}")
        }
        return iv to ciphertext
    }
}
