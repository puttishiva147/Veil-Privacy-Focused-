package com.veil.privacy

import com.veil.privacy.model.ParsedNotificationInfo
import com.veil.privacy.model.ProtectionRule
import com.veil.privacy.notification.NotificationPolicy
import com.veil.privacy.privacy.RuleMatchingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPolicyTest {

    private fun rule(identity: String, message: String, mode: String = ProtectionRule.MODE_CUSTOM_DECOY) =
        ProtectionRule(contactName = "Ravi", decoyIdentity = identity, decoyMessage = message, disguiseMode = mode)

    private fun parsed(hasMessageTime: Boolean) = ParsedNotificationInfo(
        sender = "Ravi", message = "hi", isCall = false, packageName = "com.whatsapp",
        notificationKey = "k", timestamp = 50_000L, hasMessageTime = hasMessageTime
    )

    @Test
    fun typedDecoyIsShownAsTyped() {
        assertFalse(NotificationPolicy.usesGeneratedDecoy(rule("Mom", "Dinner tonight?")))
    }

    @Test
    fun placeholderDynamicAndBlankRulesRotate() {
        assertTrue(NotificationPolicy.usesGeneratedDecoy(rule("Work", "New message")))
        assertTrue(NotificationPolicy.usesGeneratedDecoy(rule("Dynamic", "anything")))
        assertTrue(NotificationPolicy.usesGeneratedDecoy(rule("", "")))
        assertTrue(NotificationPolicy.usesGeneratedDecoy(rule("x", "y", ProtectionRule.MODE_RANDOM_ROTATION)))
    }

    @Test
    fun duplicateWindowDependsOnMessageTime() {
        assertEquals(50_000L, NotificationPolicy.duplicateWindowStart(parsed(true)))
        assertEquals(40_000L, NotificationPolicy.duplicateWindowStart(parsed(false)))
    }

    @Test
    fun nameFragmentDoesNotMatchAnotherPerson() {
        val engine = RuleMatchingEngine()
        val rules = listOf(rule("Mom", "Hi"))
        assertNull(engine.findRuleMatchingIdentity("Pravin", rules))
        assertNull(engine.findRuleMatchingIdentity("Ravindra", rules))
        assertNotNull(engine.findRuleMatchingIdentity("Ravi Kumar", rules))
    }
}
