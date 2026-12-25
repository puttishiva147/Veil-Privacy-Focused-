package com.veil.privacy.privacy

import android.content.Context
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * VEIL transport encryption. Both participants must import the same 32-byte pairing key.
 * The shared key is wrapped by an AndroidKeyStore AES key before app-private persistence.
 */
object VeilMessageCrypto {
    private const val PREFS = "veil_message_crypto"
    private const val PREFIX = "VEIL1:"
    private const val MAX_SEEN = 5000
    private const val MASTER_ALIAS = "veil_message_wrapping_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val NONCE_BYTES = 12

    fun hasKey(context: Context, contactName: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(storageKey(contactName))

    fun generatePairingKey(context: Context, contactName: String): String {
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        storeKey(context, contactName, raw)
        setRole(context, contactName, 'A')
        return Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    fun importPairingKey(context: Context, contactName: String, encoded: String): Boolean {
        return try {
            val raw = Base64.decode(encoded.trim(), Base64.DEFAULT)
            if (raw.size != 32) return false
            storeKey(context, contactName, raw)
            setRole(context, contactName, 'B')
            raw.fill(0)
            true
        } catch (_: Exception) { false }
    }

    fun isEncryptedPayload(value: String): Boolean = value.startsWith(PREFIX) || value.startsWith(VeilProtocol.PREFIX)

    sealed class Incoming {
        data class Ok(val text: String) : Incoming()
        object Replay : Incoming()
        object Rejected : Incoming()
    }

    @Synchronized
    fun receive(context: Context, contactName: String, payload: String): Incoming {
        val role = role(context, contactName)
        // Keys paired before 4.5.9 have no role and stay on VEIL1. New pairings accept VEIL2 only.
        if (role == null) {
            if (!payload.startsWith(PREFIX)) return Incoming.Rejected
            return decrypt(context, contactName, payload)?.let { Incoming.Ok(it) } ?: Incoming.Rejected
        }
        return try {
            val key = loadKey(context, contactName) ?: return Incoming.Rejected
            val peer = if (role == 'A') 'B' else 'A'
            val opened = VeilProtocol.open(VeilProtocol.directionKey(key.encoded, peer), payload)
                ?: return Incoming.Rejected
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val seenKey = "seen_" + storageKey(contactName)
            val seen = prefs.getString(seenKey, "").orEmpty().split(",").filter { it.isNotEmpty() }
            if (opened.messageId in seen) return Incoming.Replay
            prefs.edit().putString(seenKey, (seen + opened.messageId).takeLast(MAX_SEEN).joinToString(",")).commit()
            Incoming.Ok(opened.text)
        } catch (_: Exception) { Incoming.Rejected }
    }

    private fun role(context: Context, contactName: String): Char? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("role_" + storageKey(contactName), null)?.firstOrNull()

    private fun setRole(context: Context, contactName: String, role: Char) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("role_" + storageKey(contactName), role.toString()).apply()
    }

    fun encrypt(context: Context, contactName: String, plaintext: String): String {
        val key = loadKey(context, contactName) ?: throw IllegalStateException("Pair this contact before sending encrypted messages")
        role(context, contactName)?.let {
            return VeilProtocol.seal(VeilProtocol.directionKey(key.encoded, it), plaintext)
        }
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(PREFIX.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(nonce + encrypted, Base64.NO_WRAP)
    }

    fun decrypt(context: Context, contactName: String, payload: String): String? {
        if (!isEncryptedPayload(payload)) return payload
        return try {
            val key = loadKey(context, contactName) ?: return null
            val packed = Base64.decode(payload.removePrefix(PREFIX), Base64.DEFAULT)
            if (packed.size <= NONCE_BYTES + 16) return null
            val nonce = packed.copyOfRange(0, NONCE_BYTES)
            val encrypted = packed.copyOfRange(NONCE_BYTES, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(PREFIX.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }

    private fun storageKey(contactName: String) =
        "contact_" + contactName.trim().replace(Regex("\\s+"), " ").lowercase()

    private fun wrappingKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(MASTER_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance("AES", "AndroidKeyStore")
        generator.init(android.security.keystore.KeyGenParameterSpec.Builder(
            MASTER_ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }

    private fun storeKey(context: Context, contactName: String, raw: ByteArray) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey())
        val wrapped = cipher.iv + cipher.doFinal(raw)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(storageKey(contactName), Base64.encodeToString(wrapped, Base64.NO_WRAP)).apply()
    }

    private fun loadKey(context: Context, contactName: String): SecretKey? {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(storageKey(contactName), null) ?: return null
        val packed = Base64.decode(encoded, Base64.DEFAULT)
        if (packed.size <= NONCE_BYTES + 16) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(),
            GCMParameterSpec(TAG_BITS, packed.copyOfRange(0, NONCE_BYTES)))
        return SecretKeySpec(cipher.doFinal(packed.copyOfRange(NONCE_BYTES, packed.size)), "AES")
    }
}
