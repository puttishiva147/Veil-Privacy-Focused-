package com.veil.privacy.notification

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe registry that stores active Android notification reply tokens (PendingIntent + RemoteInput)
 * exposed by WhatsApp notifications.
 *
 * This allows VEIL's Protected Chats UI to transmit user replies legitimately through
 * Android's official Notification RemoteInput inline-reply mechanism.
 *
 * As required by Android security architecture:
 * - A reply can only be dispatched when WhatsApp currently exposes an active notification action.
 * - If the notification has been cancelled or cleared by the OS, this registry immediately flags the
 *   action as unavailable so VEIL does not pretend the message can be sent.
 */
object NotificationReplyRegistry {

    data class LiveReplyAction(
        val notificationKey: String,
        val contactName: String,
        val sourcePackage: String = com.veil.privacy.model.SupportedApp.PKG_WHATSAPP,
        val actionIntent: PendingIntent,
        val remoteInput: RemoteInput,
        val resultKey: String,
        val capturedAt: Long = System.currentTimeMillis()
    )

    data class LiveCallAction(
        val notificationKey: String,
        val contactName: String,
        val sourcePackage: String = com.veil.privacy.model.SupportedApp.PKG_WHATSAPP,
        val answerIntent: PendingIntent?,
        val declineIntent: PendingIntent?,
        val capturedAt: Long = System.currentTimeMillis()
    )

    // Keyed by normalized contact name (lowercase trimmed)
    private val liveActionsByContact = ConcurrentHashMap<String, LiveReplyAction>()
    private val liveCallsByContact = ConcurrentHashMap<String, LiveCallAction>()
    // Keyed by notificationKey to allow swift removal when notification is cleared
    private val keyToContactMap = ConcurrentHashMap<String, String>()

    /**
     * Inspects a status notification's actions to locate an inline-reply action with RemoteInput.
     */
    fun findReplyAction(notification: Notification?): Pair<Notification.Action, RemoteInput>? {
        if (notification == null) return null
        val actions = notification.actions ?: return null

        // Prefer the app's explicit Reply action. Do not accidentally capture an
        // unrelated RemoteInput (for example, a quick reaction or a data-only input).
        val candidates = actions
            .filter { it.actionIntent != null && !it.actionIntent.isCanceled }
            .flatMap { action ->
                (action.remoteInputs ?: emptyArray()).map { remoteInput -> action to remoteInput }
            }
            .filter { (_, remoteInput) ->
                remoteInput.resultKey.isNotBlank() && remoteInput.allowFreeFormInput
            }

        return candidates.firstOrNull { (action, _) ->
            action.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY ||
                action.title?.toString()?.contains("reply", ignoreCase = true) == true
        } ?: candidates.firstOrNull()
    }

    /**
     * Inspects a status notification's actions to locate call Answer / Decline PendingIntents.
     */
    fun findCallActions(notification: Notification?): Pair<PendingIntent?, PendingIntent?>? {
        if (notification == null) return null
        val actions = notification.actions ?: return null
        var answerIntent: PendingIntent? = null
        var declineIntent: PendingIntent? = null

        for (action in actions) {
            val title = action.title?.toString()?.lowercase() ?: ""
            if (title.contains("answer") || title.contains("accept") || title.contains("call back")) {
                answerIntent = action.actionIntent
            } else if (title.contains("decline") || title.contains("reject") || title.contains("dismiss")) {
                declineIntent = action.actionIntent
            }
        }

        if (answerIntent != null || declineIntent != null) {
            return Pair(answerIntent, declineIntent)
        }
        return null
    }

    /**
     * Registers an intercepted live notification call action for a protected contact.
     */
    fun registerCall(
        contactName: String,
        notificationKey: String,
        answerIntent: PendingIntent?,
        declineIntent: PendingIntent?,
        sourcePackage: String = com.veil.privacy.model.SupportedApp.PKG_WHATSAPP
    ) {
        val normalizedName = normalize(contactName)
        val liveCall = LiveCallAction(
            notificationKey = notificationKey,
            contactName = contactName,
            sourcePackage = sourcePackage,
            answerIntent = answerIntent,
            declineIntent = declineIntent
        )
        liveCallsByContact[normalizedName] = liveCall
        keyToContactMap[notificationKey] = normalizedName

    }

    fun getLiveCallAction(contactName: String): LiveCallAction? {
        val normalized = normalize(contactName)
        val call = liveCallsByContact[normalized] ?: return null
        // Call actions expire after 5 minutes
        if (System.currentTimeMillis() - call.capturedAt > 5 * 60 * 1000L) {
            liveCallsByContact.remove(normalized)
            return null
        }
        return call
    }

    /**
     * Registers an intercepted live notification reply action for a protected contact.
     */
    fun register(
        contactName: String,
        notificationKey: String,
        action: Notification.Action,
        remoteInput: RemoteInput,
        sourcePackage: String = com.veil.privacy.model.SupportedApp.PKG_WHATSAPP
    ) {
        val normalizedName = normalize(contactName)
        val liveAction = LiveReplyAction(
            notificationKey = notificationKey,
            contactName = contactName,
            sourcePackage = sourcePackage,
            actionIntent = action.actionIntent,
            remoteInput = remoteInput,
            resultKey = remoteInput.resultKey
        )
        liveActionsByContact[normalizedName] = liveAction
        keyToContactMap[notificationKey] = normalizedName

    }

    /**
     * Checks if a live notification reply action is currently available for this contact.
     */
    fun isReplyActionLive(contactName: String): Boolean {
        val normalized = normalize(contactName)
        val action = liveActionsByContact[normalized] ?: return false
        // Actions older than 2 hours are discarded to avoid stale PendingIntents
        if (System.currentTimeMillis() - action.capturedAt > 2 * 3600 * 1000L) {
            liveActionsByContact.remove(normalized)
            keyToContactMap.remove(action.notificationKey)
            return false
        }
        return true
    }

    /**
     * Gets the live action details if available.
     */
    fun getLiveReplyAction(contactName: String): LiveReplyAction? {
        val normalized = normalize(contactName)
        return if (isReplyActionLive(normalized)) liveActionsByContact[normalized] else null
    }

    /**
     * Dispatches an inline reply using Android's standard RemoteInput bundle through WhatsApp's PendingIntent.
     *
     * @return true if the reply was successfully handed over to the Android OS for delivery, false if token is expired/missing.
     */
    fun sendReply(context: Context, contactName: String, replyText: String): Boolean {
        val text = replyText.trim()
        if (text.isBlank()) return false
        val action = getLiveReplyAction(contactName) ?: return false
        if (action.actionIntent.isCanceled || !action.remoteInput.allowFreeFormInput ||
            action.resultKey.isBlank()
        ) return false

        return try {
            val fillInIntent = Intent()
            val results = Bundle().apply {
                putCharSequence(action.resultKey, text)
            }
            RemoteInput.addResultsToIntent(
                arrayOf(action.remoteInput),
                fillInIntent,
                results
            )
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                RemoteInput.setResultsSource(
                    fillInIntent,
                    RemoteInput.SOURCE_FREE_FORM_INPUT
                )
            }

            // This is the same source-app RemoteInput PendingIntent captured from
            // its notification. VEIL does not send through a separate messaging API.
            action.actionIntent.send(context, 0, fillInIntent)
            true
        } catch (_: PendingIntent.CanceledException) {
            liveActionsByContact.remove(normalize(contactName), action)
            keyToContactMap.remove(action.notificationKey)
            false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Removes cached action when Android cancels or removes the underlying notification.
     */
    fun removeByKey(notificationKey: String) {
        keyToContactMap.remove(notificationKey)
        // A single notification can be registered under both its parsed sender and a configured
        // rule name. Remove every matching entry, but preserve newer tokens for the same contact.
        liveActionsByContact.entries.removeIf { it.value.notificationKey == notificationKey }
        liveCallsByContact.entries.removeIf { it.value.notificationKey == notificationKey }

    }

    /**
     * Clears call controls when a call notification ends. Reply tokens are kept separately because
     * VEIL may itself dismiss the original message notification after extracting its RemoteInput.
     */
    fun removeCallByKey(notificationKey: String) {
        liveCallsByContact.entries.removeIf { it.value.notificationKey == notificationKey }
        keyToContactMap.remove(notificationKey)

    }

    fun clearAll() {
        liveActionsByContact.clear()
        liveCallsByContact.clear()
        keyToContactMap.clear()
    }

    private fun normalize(name: String): String = name.lowercase().trim()
}
