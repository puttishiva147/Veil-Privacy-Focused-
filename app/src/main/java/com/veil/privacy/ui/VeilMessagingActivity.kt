package com.veil.privacy.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.veil.privacy.messaging.VeilConversationKeyStore
import com.veil.privacy.messaging.VeilMessageCrypto
import com.veil.privacy.storage.VeilPrefs

/**
 * Explicit share-sheet based encrypted messaging bridge.
 * Android does not permit third-party apps to rewrite another app's composer or silently read its chats.
 */
class VeilMessagingActivity : AppCompatActivity() {
    private lateinit var keyField: EditText
    private lateinit var messageField: EditText
    private lateinit var payloadField: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VeilPrefs.isSessionUnlocked) {
            showLockedState()
            return
        }
        buildScreen()
        handleIncomingShare(intent)
        refreshKeyField()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShare(intent)
    }

    private fun showLockedState() {
        val view = TextView(this).apply {
            text = "Unlock VEIL first, then share the encrypted message into VEIL again."
            textSize = 18f
            setPadding(32, 48, 32, 32)
        }
        setContentView(view)
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFF0B0B0F.toInt())
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun heading(text: String, size: Float = 20f) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = size
                setTextColor(0xFFF4F4F5.toInt())
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 18, 0, 8)
            })
        }
        fun body(text: String) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = 13f
                setTextColor(0xFFB8B8C0.toInt())
                setPadding(0, 0, 0, 10)
            })
        }
        fun button(text: String, action: () -> Unit) {
            content.addView(Button(this).apply {
                this.text = text
                setOnClickListener { runCatching(action).onFailure { showStatus(it.message ?: "Operation failed") } }
            }, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        fun field(hint: String, multiline: Boolean = false): EditText {
            return EditText(this).apply {
                this.hint = hint
                textSize = 15f
                setTextColor(0xFFF4F4F5.toInt())
                setHintTextColor(0xFF777780.toInt())
                setPadding(14, 12, 14, 12)
                setBackgroundColor(0xFF18181F.toInt())
                if (multiline) {
                    minLines = 3
                    maxLines = 7
                    gravity = android.view.Gravity.TOP
                }
                content.addView(this, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }

        heading("VEIL Private Messaging", 24f)
        body("Encrypt a message before sharing it to WhatsApp or another app. The recipient shares the VEIL1 payload back into VEIL to decode it.")
        heading("1. Pair devices")
        body("Create a key on one device and import the same pairing code on the other. Exchange the code in person or through a separately verified, trusted channel — never in the chat you are trying to protect.")
        keyField = field("Pairing code (Base64)")
        button("Generate new conversation key") {
            keyField.setText(VeilConversationKeyStore.createOrReplace(this))
            showStatus("New key saved securely on this device. Import this same code on the recipient's VEIL.")
        }
        button("Import pairing code") {
            VeilConversationKeyStore.importPairingCode(this, keyField.text.toString())
            refreshKeyField()
            showStatus("Pairing key imported and stored in Android Keystore-protected storage.")
        }
        button("Copy pairing code") {
            val code = VeilConversationKeyStore.getPairingCode(this)
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("VEIL pairing code", code))
            showStatus("Pairing code copied. Share it only through a separately verified channel.")
        }

        heading("2. Write and encrypt")
        messageField = field("Type your normal message…", true)
        button("Encrypt and share") {
            val message = messageField.text.toString()
            require(message.isNotBlank()) { "Type a message first" }
            val payload = VeilConversationKeyStore.encrypt(this, message)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, payload)
            }
            startActivity(Intent.createChooser(share, "Send encrypted VEIL message"))
            showStatus("Encrypted payload prepared. Confirm the recipient and send it.")
        }

        heading("3. Decode a received VEIL message")
        body("Use Android Share → VEIL from the messaging app, or paste the complete VEIL1 payload below.")
        payloadField = field("Paste VEIL1 encrypted payload…", true)
        button("Decode message") {
            val payload = payloadField.text.toString().trim()
            require(VeilMessageCrypto.isVeilPayload(payload)) { "This is not a VEIL1 encrypted message" }
            val decoded = VeilConversationKeyStore.decrypt(this, payload)
                ?: error("This is not a VEIL message")
            messageField.setText(decoded)
            showStatus("Message authenticated and decrypted successfully.")
        }

        status = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFFB8B8C0.toInt())
            setPadding(0, 16, 0, 16)
        }
        content.addView(status)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun refreshKeyField() {
        if (VeilConversationKeyStore.hasKey(this)) {
            keyField.setText(VeilConversationKeyStore.getPairingCode(this))
        }
    }

    private fun handleIncomingShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        if (shared.isNotBlank()) payloadField.setText(shared)
    }

    private fun showStatus(message: String) {
        if (::status.isInitialized) status.text = message
    }
}
