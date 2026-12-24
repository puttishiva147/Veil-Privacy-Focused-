package com.veil.privacy.messaging

import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * VEIL's versioned end-to-end message payload codec.
 *
 * This class only encrypts/decrypts message bytes. It does not send messages,
 * exchange keys, or intercept other apps. Sender and receiver must already
 * possess the same 32-byte secret through a separately authenticated pairing flow.
 */
object VeilMessageCrypto {
    private const val PREFIX = "VEIL1"
    private const val KEY_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val MAX_PLAINTEXT_BYTES = 64 * 1024
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    private val aad = PREFIX.toByteArray(StandardCharsets.UTF_8)

    /** Generate a fresh 256-bit conversation key. Exchange it only via authenticated pairing. */
    fun generateConversationKey(): ByteArray = ByteArray(KEY_BYTES).also(random::nextBytes)

    /** Encode a key for QR/manual pairing transport. Protect the pairing channel and verify identity. */
    fun encodePairingKey(key: ByteArray): String {
        require(key.size == KEY_BYTES) { "VEIL conversation key must be 32 bytes" }
        return encoder.encodeToString(key)
    }

    fun decodePairingKey(encoded: String): ByteArray {
        val key = try { decoder.decode(encoded) } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid VEIL pairing key")
        }
        require(key.size == KEY_BYTES) { "Invalid VEIL pairing key length" }
        return key
    }

    /**
     * Encrypt plaintext into VEIL1.<base64url-nonce>.<base64url-ciphertext-and-tag>.
     * A new random nonce is generated for every message.
     */
    fun encrypt(plaintext: String, conversationKey: ByteArray): String {
        require(conversationKey.size == KEY_BYTES) { "VEIL conversation key must be 32 bytes" }
        val plainBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        require(plainBytes.size <= MAX_PLAINTEXT_BYTES) { "Message is too large" }

        val nonce = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(conversationKey, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(plainBytes)
        return "$PREFIX.${encoder.encodeToString(nonce)}.${encoder.encodeToString(encrypted)}"
    }

    /** Returns null for non-VEIL text; throws for malformed/tampered VEIL payloads. */
    fun decrypt(payload: String, conversationKey: ByteArray): String? {
        if (!payload.startsWith("$PREFIX.")) return null
        require(conversationKey.size == KEY_BYTES) { "VEIL conversation key must be 32 bytes" }
        val parts = payload.split('.')
        require(parts.size == 3 && parts[0] == PREFIX) { "Malformed VEIL payload" }

        val nonce = try { decoder.decode(parts[1]) } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Malformed VEIL nonce")
        }
        val encrypted = try { decoder.decode(parts[2]) } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Malformed VEIL ciphertext")
        }
        require(nonce.size == IV_BYTES) { "Invalid VEIL nonce length" }
        require(encrypted.size >= TAG_BITS / 8) { "Truncated VEIL ciphertext" }
        require(encrypted.size <= MAX_PLAINTEXT_BYTES + TAG_BITS / 8) { "VEIL payload is too large" }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(conversationKey, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return try {
            String(cipher.doFinal(encrypted), StandardCharsets.UTF_8)
        } catch (_: AEADBadTagException) {
            throw SecurityException("VEIL message authentication failed")
        }
    }

    fun isVeilPayload(text: String): Boolean = text.startsWith("$PREFIX.")
}
