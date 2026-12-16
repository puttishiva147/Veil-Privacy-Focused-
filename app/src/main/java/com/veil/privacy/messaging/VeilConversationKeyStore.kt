package com.veil.privacy.messaging

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the active conversation key encrypted by an Android Keystore AES key.
 * The Keystore key is non-exportable; only the encrypted conversation key is stored in preferences.
 */
object VeilConversationKeyStore {
    private const val STORE = "veil_messaging_secure"
    private const val KEY_ALIAS = "veil_messaging_master_v1"
    private const val PREF_CIPHER = "active_key_ciphertext"
    private const val PREF_IV = "active_key_iv"

    @Synchronized
    private fun masterKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    @Synchronized
    fun hasKey(context: Context): Boolean {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        return prefs.contains(PREF_CIPHER) && prefs.contains(PREF_IV)
    }

    @Synchronized
    fun createOrReplace(context: Context): String {
        val key = VeilMessageCrypto.generateConversationKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val encrypted = cipher.doFinal(key)
        val saved = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putString(PREF_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit()
        check(saved) { "Could not save the VEIL conversation key" }
        return VeilMessageCrypto.encodePairingKey(key)
    }

    @Synchronized
    fun getPairingCode(context: Context): String {
        val prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val encrypted = prefs.getString(PREF_CIPHER, null) ?: error("Create or import a conversation key first")
        val iv = prefs.getString(PREF_IV, null) ?: error("Conversation key data is incomplete")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            masterKey(),
            GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
        )
        val key = cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP))
        return VeilMessageCrypto.encodePairingKey(key)
    }

    @Synchronized
    fun importPairingCode(context: Context, code: String) {
        val key = VeilMessageCrypto.decodePairingKey(code.trim())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val encrypted = cipher.doFinal(key)
        val saved = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit()
            .putString(PREF_CIPHER, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(PREF_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit()
        check(saved) { "Could not save the imported VEIL conversation key" }
    }

    fun encrypt(context: Context, message: String): String {
        val key = VeilMessageCrypto.decodePairingKey(getPairingCode(context))
        return VeilMessageCrypto.encrypt(message, key)
    }

    fun decrypt(context: Context, payload: String): String? {
        val key = VeilMessageCrypto.decodePairingKey(getPairingCode(context))
        return VeilMessageCrypto.decrypt(payload.trim(), key)
    }
}
