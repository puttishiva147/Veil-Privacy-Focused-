package com.veil.privacy.security

import org.junit.Assert.*
import org.junit.Test

class VeilMessageCodecTest {
    @Test fun roundTripsUnicodeAcrossLanguages() {
        val secret = VeilMessageCodec.generatePairingSecret()
        val samples = listOf("Hello", "नमस्ते दुनिया", "मराठी संदेश", "مرحبا", "こんにちは", "🙂🔐")
        samples.forEach { message ->
            val encoded = VeilMessageCodec.encode(message, secret)
            assertTrue(encoded.startsWith("VEIL1:"))
            assertNotEquals(message, encoded)
            assertEquals(message, VeilMessageCodec.decodeIfVeil(encoded, secret))
        }
    }

    @Test fun eachEncryptionUsesFreshNonce() {
        val secret = VeilMessageCodec.generatePairingSecret()
        val first = VeilMessageCodec.encode("same message", secret)
        val second = VeilMessageCodec.encode("same message", secret)
        assertNotEquals(first, second)
    }

    @Test fun ordinaryMessagesAreNotDecoded() {
        assertNull(VeilMessageCodec.decodeIfVeil("hello", VeilMessageCodec.generatePairingSecret()))
    }

    @Test(expected = Exception::class)
    fun wrongSecretCannotDecrypt() {
        val encoded = VeilMessageCodec.encode("private", VeilMessageCodec.generatePairingSecret())
        VeilMessageCodec.decodeIfVeil(encoded, VeilMessageCodec.generatePairingSecret())
    }
}
