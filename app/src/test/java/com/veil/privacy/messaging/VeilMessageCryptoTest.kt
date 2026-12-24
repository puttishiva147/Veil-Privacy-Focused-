package com.veil.privacy.messaging

import org.junit.Assert.*
import org.junit.Test

class VeilMessageCryptoTest {
    @Test fun roundTripsPlaintext() {
        val key = VeilMessageCrypto.generateConversationKey()
        val plaintext = "Hello, how are you? नमस्ते"
        val payload = VeilMessageCrypto.encrypt(plaintext, key)
        assertTrue(payload.startsWith("VEIL1."))
        assertEquals(plaintext, VeilMessageCrypto.decrypt(payload, key))
    }

    @Test fun freshNonceProducesDifferentPayloads() {
        val key = VeilMessageCrypto.generateConversationKey()
        assertNotEquals(
            VeilMessageCrypto.encrypt("same message", key),
            VeilMessageCrypto.encrypt("same message", key)
        )
    }

    @Test fun nonVeilTextIsIgnored() {
        assertNull(VeilMessageCrypto.decrypt("ordinary WhatsApp message", ByteArray(32)))
    }

    @Test fun wrongKeyCannotDecrypt() {
        val payload = VeilMessageCrypto.encrypt("secret", VeilMessageCrypto.generateConversationKey())
        try {
            VeilMessageCrypto.decrypt(payload, VeilMessageCrypto.generateConversationKey())
            fail("Expected authentication failure")
        } catch (_: SecurityException) {
            // Expected: AES-GCM rejects the wrong key.
        }
    }

    @Test fun pairingKeyRoundTrips() {
        val key = VeilMessageCrypto.generateConversationKey()
        assertArrayEquals(key, VeilMessageCrypto.decodePairingKey(VeilMessageCrypto.encodePairingKey(key)))
    }
}
