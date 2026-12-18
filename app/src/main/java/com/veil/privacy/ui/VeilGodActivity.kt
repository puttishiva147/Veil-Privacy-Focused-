package com.veil.privacy.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.veil.privacy.R
import com.veil.privacy.security.VeilLocalCipher
import com.veil.privacy.storage.VeilPrefs
import com.veil.privacy.databinding.ActivityVeilGodBinding
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local VEIL help and navigation conversation.
 * This first version routes supported commands to real VEIL screens; it does not
 * pretend to be a cloud AI or change Android-protected settings without user approval.
 */
class VeilGodActivity : AppCompatActivity() {
    companion object { private const val HISTORY_KEY = "veil_god_conversation_history" }
    private lateinit var binding: ActivityVeilGodBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityVeilGodBinding.inflate(layoutInflater)
        setContentView(binding.root)
        com.veil.privacy.util.InsetsUtils.applySystemBarInsets(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnSend.setOnClickListener { sendMessage() }
        binding.etMessage.setOnEditorActionListener { _, _, _ -> sendMessage(); true }
        restoreHistory()
        if (binding.layoutConversation.childCount == 0) addMessage("VEIL God", "Hi. Ask me where a setting is, search protected contacts, or say what you want to manage. Try “open settings” or “protected numbers”.", false)
    }

    private fun sendMessage() {
        val query = binding.etMessage.text?.toString()?.trim().orEmpty()
        if (query.isBlank()) return
        binding.etMessage.setText("")
        addMessage("You", query, true)
        val q = query.lowercase()
        when {
            listOf("setting", "configuration", "preferences").any(q::contains) -> {
                addMessage("VEIL God", "I can take you to VEIL Settings. Android permission pages may still require your confirmation.", false)
                addAction("Open VEIL Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
            }
            listOf("group", "groups", "organize numbers", "multiple numbers").any(q::contains) -> {
                addMessage("VEIL God", "You can create a protected group, select several protected numbers, and manage its members. Groups organize contacts locally; they do not create a shared WhatsApp or cross-device chat.", false)
                addAction("Open Protected Groups") { startActivity(Intent(this, ProtectedGroupsActivity::class.java)) }
            }
            listOf("protected number", "protected contact", "search number", "contact list", "phone number").any(q::contains) -> {
                addMessage("VEIL God", "Open your protected list. Use the search field to find a contact by name or phone number, or add another number.", false)
                addAction("Open Protected Numbers") { startActivity(Intent(this, ProtectedContactsActivity::class.java)) }
            }
            listOf("notification privacy", "notification protection", "hide notification").any(q::contains) -> showNotificationPrivacyControls()
            listOf("secure message", "secure messaging", "encryption", "pair").any(q::contains) -> {
                addMessage("VEIL God", "Secure Messaging is still being integrated. Encryption alone is not enough: both VEIL users must pair safely before messages can be exchanged. This chat won't pretend pairing is ready.", false)
                addAction("Review Security Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
            }
            listOf("help", "what can you do", "commands").any(q::contains) -> {
                addMessage("VEIL God", "I can guide you to Settings, Protected Numbers, Notification Privacy and Secure Messaging information. Ask in your own words.", false)
                addAction("Open Protected Numbers") { startActivity(Intent(this, ProtectedContactsActivity::class.java)) }
                addAction("Open Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
            }
            else -> addMessage("VEIL God", "I don't have a matching in-app action for that yet. Try asking for Settings, Notification Privacy, Secure Messaging, or Protected Numbers.", false)
        }
    }

    private fun showNotificationPrivacyControls() {
        val prefs = VeilPrefs.getInstance(this)
        addMessage("VEIL God", "Notification Privacy is currently ${if (prefs.isNotificationPrivacyEnabled) "ON" else "OFF"}. Choose an action below. Android notification access permission remains controlled by Android Settings.", false)
        addAction("Turn Notification Privacy ON") {
            prefs.isNotificationPrivacyEnabled = true
            addMessage("VEIL God", "Notification Privacy is ON. VEIL will process supported notifications when the master protection switch and required Android access are also enabled.", false)
        }
        addAction("Turn Notification Privacy OFF") {
            prefs.isNotificationPrivacyEnabled = false
            addMessage("VEIL God", "Notification Privacy is OFF. Incoming notifications will pass through without VEIL notification privacy processing.", false)
        }
        addAction("Open Android notification access") {
            com.veil.privacy.util.NotificationUtils.openNotificationListenerSettings(this)
        }
    }

    private fun addMessage(sender: String, message: String, fromUser: Boolean) {
        val prefs = getSharedPreferences("veil_god_chat", MODE_PRIVATE)
        val stored = prefs.getString(HISTORY_KEY, null)
        val previous = stored?.let { VeilLocalCipher.decrypt(it) ?: it.takeIf { value -> value.trimStart().startsWith("[") } }
        val history = runCatching { JSONArray(previous ?: "[]") }.getOrElse { JSONArray() }
        history.put(JSONObject().put("sender", sender).put("message", message).put("fromUser", fromUser))
        prefs.edit().putString(HISTORY_KEY, VeilLocalCipher.encrypt(history.toString())).apply()
        renderMessage(sender, message, fromUser)
    }

    private fun restoreHistory() {
        val stored = getSharedPreferences("veil_god_chat", MODE_PRIVATE).getString(HISTORY_KEY, null)
        val plain = stored?.let { VeilLocalCipher.decrypt(it) ?: it.takeIf { value -> value.trimStart().startsWith("[") } }
        val history = runCatching { JSONArray(plain ?: "[]") }.getOrElse { JSONArray() }
        if (plain != null && stored != null && !stored.trimStart().startsWith("[")) {
            getSharedPreferences("veil_god_chat", MODE_PRIVATE).edit().putString(HISTORY_KEY, VeilLocalCipher.encrypt(history.toString())).apply()
        }
        for (index in 0 until history.length()) {
            val item = history.optJSONObject(index) ?: continue
            renderMessage(item.optString("sender"), item.optString("message"), item.optBoolean("fromUser"))
        }
    }

    private fun renderMessage(sender: String, message: String, fromUser: Boolean) {
        val card = TextView(this).apply {
            text = "$sender\n$message"
            textSize = 14f
            setTextColor(getColor(R.color.veil_text_high))
            setPadding(14, 11, 14, 11)
            setBackgroundResource(R.drawable.bg_circle_icon)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                getColor(if (fromUser) R.color.veil_surface_card else R.color.veil_surface)
            )
        }
        val params = LinearLayout.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.84f).toInt(),
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = if (fromUser) Gravity.END else Gravity.START
            bottomMargin = 10
        }
        binding.layoutConversation.addView(card, params)
        binding.scrollConversation.post { binding.scrollConversation.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addAction(label: String, action: () -> Unit) {
        val button = com.google.android.material.button.MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            setOnClickListener { action() }
        }
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 12 }
        binding.layoutConversation.addView(button, params)
        binding.scrollConversation.post { binding.scrollConversation.fullScroll(View.FOCUS_DOWN) }
    }
}