package com.veil.privacy.notification

import com.veil.privacy.model.ParsedNotificationInfo
import com.veil.privacy.model.ProtectionRule

/** Pure decisions used by [VeilNotificationListener], kept separate so they can be unit tested. */
object NotificationPolicy {

    private const val DUPLICATE_WINDOW_MS = 10_000L
    const val DEFAULT_IDENTITY = "Work"
    const val DEFAULT_MESSAGE = "New message"

    /** Earliest stored timestamp that still counts as the same message. */
    fun duplicateWindowStart(parsed: ParsedNotificationInfo): Long =
        if (parsed.hasMessageTime) parsed.timestamp else parsed.timestamp - DUPLICATE_WINDOW_MS

    /** The pre-filled decoy that contacts get when the user never typed one. */
    fun isDefaultPlaceholder(rule: ProtectionRule): Boolean =
        rule.decoyIdentity.trim().equals(DEFAULT_IDENTITY, ignoreCase = true) &&
            rule.decoyMessage.trim().equals(DEFAULT_MESSAGE, ignoreCase = true)

    /**
     * Whether the rule asks for a rotating decoy. A name and message the user typed
     * themselves are always shown as typed.
     */
    fun usesGeneratedDecoy(rule: ProtectionRule): Boolean =
        rule.disguiseMode == ProtectionRule.MODE_RANDOM_ROTATION ||
            rule.decoyIdentity.equals("Dynamic", ignoreCase = true) ||
            (rule.decoyIdentity.isBlank() && rule.decoyMessage.isBlank()) ||
            isDefaultPlaceholder(rule)
}
