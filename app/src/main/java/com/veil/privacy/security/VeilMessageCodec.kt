package com.veil.privacy.security

import android.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * VEIL v1 message envelope.
 *
 * Pairing secret must be exchanged out-of-band between the two VEIL devices.
 * The secret is never embedded in the message. AES-256-GCM provides
 * confidentiality and integrity; the random 96-bit nonce is unique per message.
 */
object VeilMessageCodec {
    private const val PREFIX = "VEIL1:"
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BYTES = 32
    private val random = SecureRandom()
    private val aad = "VEIL|MESSAGE|V1".toByteArray(StandardCharsets.UTF_8)

    /** Generate 256 bits of pairing material. Share only through an authenticated pairing flow. */
    fun generatePairingSecret(): String {
        val bytes = ByteArray(KEY_BYTES)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    /** Encrypts UTF-8 text into a transport-safe VEIL envelope. */
    fun encode(plainText: String, pairingSecret: String): String {
        require(plainText.isNotEmpty()) { "Message cannot be empty" }
        val key = deriveKey(decodeSecret(pairingSecret))
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val payload = ByteBuffer.allocate(nonce.size + encrypted.size).put(nonce).put(encrypted).array()
        return PREFIX + Base64.encodeToString(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    /** Returns null for ordinary messages; throws for malformed/tampered VEIL envelopes. */
    fun decodeIfVeil(encoded: String, pairingSecret: String): String? {
        if (!encoded.startsWith(PREFIX)) return null
        val payload = Base64.decode(encoded.removePrefix(PREFIX), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        require(payload.size > NONCE_BYTES + 16) { "Invalid VEIL message envelope" }
        val buffer = ByteBuffer.wrap(payload)
        val nonce = ByteArray(NONCE_BYTES).also(buffer::get)
        val ciphertext = ByteArray(buffer.remaining()).also(buffer::get)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(deriveKey(decodeSecret(pairingSecret)), "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }

    private fun decodeSecret(secret: String): ByteArray {
        val bytes = Base64.decode(secret, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        require(bytes.size == KEY_BYTES) { "Invalid VEIL pairing secret" }
        return bytes
    }

    // HKDF-SHA256 (extract + one-block expand) with a protocol-specific context.
    private fun deriveKey(ikm: ByteArray): ByteArray {
        val extract = Mac.getInstance("HmacSHA256")
        extract.init(SecretKeySpec("VEIL-HKDF-SALT-V1".toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val prk = extract.doFinal(ikm)
        val expand = Mac.getInstance("HmacSHA256")
        expand.init(SecretKeySpec(prk, "HmacSHA256"))
        return expand.doFinal("VEIL-MESSAGE-AES256-GCM-V1".toByteArray(StandardCharsets.UTF_8) + byteArrayOf(1))
            .copyOf(KEY_BYTES)
    }
}
