package dev.azagra.music.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class CredentialSecurityTest {

    @Test
    fun aesGcmRoundTripWithPbkdf2Sha256VerifiesCorrectPassword() {
        val salt = CredentialCrypto.generateSalt()
        val password = "CorrectHorseBattery99!".toCharArray()
        val kek = CredentialCrypto.deriveKeyFromPassword(password, salt, iterations = 10_000)

        val dek = CredentialCrypto.generateDek()
        val wrappedDek = CredentialCrypto.encryptBytes(dek, kek, "dek_password".toByteArray())
        assertTrue(CredentialCrypto.isEncryptedPayload(wrappedDek))

        val unwrappedDek = CredentialCrypto.decryptBytes(wrappedDek, kek, "dek_password".toByteArray())
        assertArrayEquals(dek, unwrappedDek)

        val dekKey = CredentialCrypto.secretKeyFromRawBytes(unwrappedDek)
        val encryptedSecret = CredentialCrypto.encryptString("super-secret-token", dekKey, "listenbrainz_token")
        assertNotEquals("super-secret-token", encryptedSecret)
        assertEquals(
            "super-secret-token",
            CredentialCrypto.decryptString(encryptedSecret, dekKey, "listenbrainz_token"),
        )
    }

    @Test(expected = GeneralSecurityException::class)
    fun wrongPasswordFailsAuthenticationTagVerification() {
        val salt = CredentialCrypto.generateSalt()
        val rightKey = CredentialCrypto.deriveKeyFromPassword("RightPass123".toCharArray(), salt, iterations = 10_000)
        val wrongKey = CredentialCrypto.deriveKeyFromPassword("WrongPass123".toCharArray(), salt, iterations = 10_000)

        val dek = CredentialCrypto.generateDek()
        val wrapped = CredentialCrypto.encryptBytes(dek, rightKey, "dek_password".toByteArray())
        CredentialCrypto.decryptBytes(wrapped, wrongKey, "dek_password".toByteArray())
    }

    @Test(expected = GeneralSecurityException::class)
    fun wrongAssociatedDataFailsDecryption() {
        val dekKey = CredentialCrypto.secretKeyFromRawBytes(CredentialCrypto.generateDek())
        val encrypted = CredentialCrypto.encryptString("my-secret", dekKey, "field_a")
        CredentialCrypto.decryptString(encrypted, dekKey, "field_b")
    }

    @Test
    fun cleartextPolicyAllowsHttpsAndPrivateLanButBlocksPublicHttp() {
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("https://music.example.com/rest/ping.view"))
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("http://192.168.1.50:8096"))
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("http://10.0.0.12:4533"))
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("http://172.16.4.2:8096"))
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("http://100.80.12.5:8096"))
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("http://nas.local:8096"))
        assertTrue(NetworkSecurityHelper.isCleartextAllowedForUrl("http://localhost:4533"))

        assertFalse(NetworkSecurityHelper.isCleartextAllowedForUrl("http://music.example.com:8096"))
        assertFalse(NetworkSecurityHelper.isCleartextAllowedForUrl("http://8.8.8.8:8096"))
        assertTrue(NetworkSecurityHelper.isPublicHttpUrl("http://music.example.com:8096"))
        assertFalse(NetworkSecurityHelper.isPublicHttpUrl("http://192.168.1.50:8096"))
    }
}
