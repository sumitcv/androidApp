package com.onelock.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class CryptoManagerTest {
    private val key = CryptoManager.randomBytes(32)
    private val plain = "secret-value".toByteArray()
    private val aad = "entry-1".toByteArray()

    @Test fun sealThenOpenReturnsOriginal() {
        assertArrayEquals(plain, CryptoManager.open(key, CryptoManager.seal(key, plain, aad), aad))
    }

    @Test fun everySealUsesAFreshIV() {
        val first = CryptoManager.seal(key, plain, aad)
        val second = CryptoManager.seal(key, plain, aad)
        assertFalse(first.contentEquals(second))
    }

    @Test fun wrongKeyIsRejected() {
        val blob = CryptoManager.seal(key, plain, aad)
        assertThrows(GeneralSecurityException::class.java) { CryptoManager.open(CryptoManager.randomBytes(32), blob, aad) }
    }

    @Test fun recordMovedToAnotherIdIsRejected() {
        val blob = CryptoManager.seal(key, plain, aad)
        assertThrows(GeneralSecurityException::class.java) { CryptoManager.open(key, blob, "entry-2".toByteArray()) }
    }

    @Test fun tamperedCiphertextIsRejected() {
        val blob = CryptoManager.seal(key, plain, aad)
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { CryptoManager.open(key, blob, aad) }
    }

    @Test fun tooShortBlobIsRejected() {
        assertThrows(GeneralSecurityException::class.java) { CryptoManager.open(key, ByteArray(10), aad) }
    }

    @Test fun verifierAcceptsOnlyTheRightKey() {
        val verifier = CryptoManager.makeVerifier(key)
        assertTrue(CryptoManager.verify(key, verifier))
        assertFalse(CryptoManager.verify(CryptoManager.randomBytes(32), verifier))
    }

    @Test fun keyDerivationDependsOnPasswordAndSalt() {
        val salt = CryptoManager.newSalt()
        val a = CryptoManager.deriveKey("correct horse".toCharArray(), salt, CryptoManager.MIN_ITERATIONS)
        val b = CryptoManager.deriveKey("correct horse".toCharArray(), salt, CryptoManager.MIN_ITERATIONS)
        val otherSalt = CryptoManager.deriveKey("correct horse".toCharArray(), CryptoManager.newSalt(), CryptoManager.MIN_ITERATIONS)
        val otherPassword = CryptoManager.deriveKey("correct horsf".toCharArray(), salt, CryptoManager.MIN_ITERATIONS)
        assertArrayEquals(a, b)
        assertEquals32(a)
        assertNotEquals(a.toList(), otherSalt.toList())
        assertNotEquals(a.toList(), otherPassword.toList())
    }

    private fun assertEquals32(keyBytes: ByteArray) = assertTrue("key must be 256 bits", keyBytes.size == 32)
}
