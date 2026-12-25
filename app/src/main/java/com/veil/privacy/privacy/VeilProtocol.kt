package com.veil.privacy.privacy

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import java.nio.ByteBuffer

/** VEIL2 wire format: base64(nonce || AES-256-GCM(messageId(16) || sentAt(8) || utf8 text)). */
object VeilProtocol {
    const val PREFIX = "VEIL2:"

    data class Opened(val messageId: String, val sentAt: Long, val text: String)

    /** Separate key per direction, so a sender's own payload cannot be reflected back. */
    fun directionKey(pairing: ByteArray, sender: Char): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(pairing, "HmacSHA256"))
        return mac.doFinal("VEIL2 sender $sender".toByteArray(Charsets.UTF_8))
    }

    fun seal(key: ByteArray, text: String, now: Long = System.currentTimeMillis()): String {
        val random = SecureRandom()
        val id = ByteArray(16).also { random.nextBytes(it) }
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val utf8 = text.toByteArray(Charsets.UTF_8)
        val body = ByteBuffer.allocate(24 + utf8.size).put(id).putLong(now).put(utf8).array()
        return PREFIX + Base64.getEncoder().encodeToString(nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(body))
    }

    fun open(key: ByteArray, payload: String): Opened? {
        if (!payload.startsWith(PREFIX)) return null
        return try {
            val packed = Base64.getDecoder().decode(payload.removePrefix(PREFIX).trim())
            if (packed.size < 12 + 24 + 16) return null
            val nonce = packed.copyOfRange(0, 12)
            val body = ByteBuffer.wrap(cipher(Cipher.DECRYPT_MODE, key, nonce).doFinal(packed, 12, packed.size - 12))
            val id = ByteArray(16).also { body.get(it) }
            val sentAt = body.getLong()
            val text = ByteArray(body.remaining()).also { body.get(it) }
            Opened(id.joinToString("") { "%02x".format(it) }, sentAt, String(text, Charsets.UTF_8))
        } catch (_: Exception) { null }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(PREFIX.toByteArray(Charsets.UTF_8))
        }
}
