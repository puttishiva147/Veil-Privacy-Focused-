package com.veil.privacy

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.veil.privacy.model.ProtectionRule
import com.veil.privacy.notification.VeilNotificationListener
import com.veil.privacy.storage.VeilDatabase
import com.veil.privacy.storage.VeilPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Drives the real NotificationListenerService on a device. The shell app stands in for a
 * messaging app because it can post notifications from another package.
 */
@RunWith(AndroidJUnit4::class)
class NotificationPipelineTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val shellPackage = "com.android.shell"

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText() }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 20_000
        while (!condition()) {
            assertTrue("Timed out waiting for: $what", System.currentTimeMillis() < deadline)
            Thread.sleep(250)
        }
    }

    private fun post(tag: String, title: String, text: String) {
        shell("cmd notification post -t $title $tag $text")
    }

    private fun isShowing(tag: String) =
        shell("cmd notification list").lineSequence().any { it.contains("|$shellPackage|") && it.contains("|$tag|") }

    private fun storedMessages() =
        VeilDatabase.getInstance(context).protectedEventDao().getAllSync().map { it.realMessage }.sorted()

    private fun veilTitles(): List<String> =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .mapNotNull { it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() }

    @Test
    fun everyMessageFromAProtectedContactIsHidden() {
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val prefs = VeilPrefs.getInstance(context)
        prefs.isVeilEnabled = true
        prefs.isProtectAnyApp = true
        val database = VeilDatabase.getInstance(context)
        database.protectedEventDao().deleteAll()
        database.protectionRuleDao().insert(
            ProtectionRule(
                contactName = "Rahul",
                decoyIdentity = "Mom",
                decoyMessage = "Dinner",
                disguiseMode = ProtectionRule.MODE_CUSTOM_DECOY,
                appPackage = shellPackage
            )
        )
        shell("cmd notification allow_listener ${context.packageName}/${VeilNotificationListener::class.java.name}")
        waitFor("listener connection") { VeilNotificationListener.isConnected }

        post("chat", "Rahul", "secret-one")
        waitFor("first original hidden") { storedMessages().size == 1 && !isShowing("chat") }
        waitFor("decoy shown with the typed name") { veilTitles().contains("Mom") }

        // Same chat, same notification key, new content.
        post("chat", "Rahul", "secret-two")
        waitFor("second original hidden") { storedMessages().size == 2 && !isShowing("chat") }

        // The app reposting the same content must be hidden without being stored twice.
        post("chat", "Rahul", "secret-two")
        Thread.sleep(2_000)
        waitFor("repost hidden") { !isShowing("chat") }
        assertEquals(listOf("secret-one", "secret-two"), storedMessages())

        post("other", "Stranger", "hello")
        Thread.sleep(2_000)
        assertTrue("Unprotected notifications must be left alone", isShowing("other"))
    }
}
