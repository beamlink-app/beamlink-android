package com.getbeamlink.push

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import com.getbeamlink.R
import com.getbeamlink.terminal.AgentStatus
import com.getbeamlink.terminal.SessionViewing
import com.getbeamlink.terminal.TerminalNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class PushReceiverTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private lateinit var key: ByteArray

    @Before
    fun setUp() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        key = PushStore(context).keyFor("AA:BB")
    }

    private fun push(json: String): Map<String, String> {
        val (ciphertext, nonce) = PushCrypto.seal(key, json)
        return mapOf("v" to "1", "c" to ciphertext, "n" to nonce)
    }

    private fun alert(status: String) =
        push("""{"v":1,"mac":"AA:BB","terminalId":"w5","agent":"claude","name":"api","status":"$status"}""")

    @Test
    fun theMacsTestAlertSaysAlertsReachThisPhone() {
        assertTrue(PushReceiver.show(context, push("""{"v":1,"kind":"test","mac":"AA:BB"}""")))
        val shown = shadowOf(manager).getNotification(TerminalNotifications.TEST_TAG, TerminalNotifications.NOTIFICATION_ID)
        assertNotNull(shown)
        assertEquals("BeamLink", shown.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals(TerminalNotifications.CHANNEL_DONE, shown.channelId)
    }

    @Test
    fun aProgramsNotificationShowsItsOwnTitleAndBody() {
        assertTrue(
            PushReceiver.show(context, push("""{"v":1,"kind":"custom","mac":"AA:BB","title":"build failed","body":"cargo test"}"""))
        )
        val shown = shadowOf(manager).getNotification(
            TerminalNotifications.customTag("build failed", "AA:BB"),
            TerminalNotifications.NOTIFICATION_ID,
        )
        assertNotNull(shown)
        assertEquals("build failed", shown.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("cargo test", shown.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals(TerminalNotifications.CHANNEL_DONE, shown.channelId)

        // The same title again replaces it; a title-less one is not shown.
        assertTrue(PushReceiver.show(context, push("""{"v":1,"kind":"custom","mac":"AA:BB","title":"build failed"}""")))
        assertFalse(PushReceiver.show(context, push("""{"v":1,"kind":"custom","mac":"AA:BB","title":""}""")))
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun aMacsKeyOpensOnlyAlertsThatNameThatMac() {
        // Paired Mac AA:BB claims to be CC:DD (a tap would connect there): not shown.
        assertFalse(
            PushReceiver.show(context, push("""{"v":1,"mac":"CC:DD","terminalId":"w5","name":"api","status":"blocked"}"""))
        )
        assertFalse(PushReceiver.show(context, push("""{"v":1,"kind":"custom","mac":"CC:DD","title":"hi"}""")))
        assertFalse(PushReceiver.show(context, push("""{"v":1,"kind":"test"}""")))
        assertEquals(0, shadowOf(manager).allNotifications.size)

        // The same Mac written with another case or without separators is still that Mac.
        assertTrue(
            PushReceiver.show(context, push("""{"v":1,"mac":"aabb","terminalId":"w5","name":"api","status":"blocked"}"""))
        )
    }

    @Test
    fun aMacRemovedFromThePhoneNoLongerReachesIt() {
        val sealed = alert("blocked")
        PushStore(context).forgetKey("aa:bb")
        assertFalse(PushReceiver.show(context, sealed))
        assertEquals(0, shadowOf(manager).allNotifications.size)
        // Pairing again makes a new key; the old one stays gone.
        assertFalse(PushStore(context).keyFor("AA:BB").contentEquals(key))
    }

    @Test
    fun anAlertTheAppAlreadyShowedIsNotShownAgain() {
        // The app was connected and showed it itself.
        TerminalNotifications(context).apply { ensureChannels() }
            .show("w5", "claude", "api", AgentStatus.BLOCKED, "AA:BB")
        assertFalse(PushReceiver.show(context, alert("blocked")))
        assertEquals(1, shadowOf(manager).allNotifications.size)

        // A different state for that session is news: it replaces the old one.
        assertTrue(PushReceiver.show(context, alert("done")))
        val shown = shadowOf(manager).getNotification(TerminalNotifications.tag("w5", "AA:BB"), TerminalNotifications.NOTIFICATION_ID)
        assertEquals(context.getString(R.string.agent_alert_finished), shown.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun anAlertPostedInAnotherLanguageIsStillTheSameAlert() {
        RuntimeEnvironment.setQualifiers("+ko")
        assertTrue(PushReceiver.show(context, alert("blocked")))
        val tag = TerminalNotifications.tag("w5", "AA:BB")
        fun shownText() = shadowOf(manager).getNotification(tag, TerminalNotifications.NOTIFICATION_ID)
            .extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        assertEquals("입력 필요", shownText())

        RuntimeEnvironment.setQualifiers("+en")
        assertFalse(PushReceiver.show(context, alert("blocked")))
        assertTrue(PushReceiver.show(context, alert("done")))
        assertEquals("Finished", shownText())
    }

    private fun alertAt(at: Long, terminalId: String = "w5") =
        push("""{"v":1,"mac":"AA:BB","terminalId":"$terminalId","name":"api","status":"blocked","at":$at}""")

    private fun clear(at: Long, mac: String = "AA:BB") =
        push("""{"v":1,"kind":"clear","mac":"$mac","terminalId":"w5","at":$at}""")

    private fun shownTags() = manager.activeNotifications.map { it.tag }.toSet()

    @Test
    fun aClearTakesDownOnlyThatSessionsAlert() {
        TerminalNotifications(context).show("w5", "claude", "api", AgentStatus.BLOCKED, "CC:DD")
        assertTrue(PushReceiver.show(context, alertAt(100)))
        assertTrue(PushReceiver.show(context, alertAt(100, "w6")))

        assertFalse(PushReceiver.show(context, clear(200, mac = "aabb")))
        assertEquals(setOf("agent:CC:DD:w5", "agent:AA:BB:w6"), shownTags())
    }

    @Test
    fun aClearNamingAnotherMacIsRefused() {
        TerminalNotifications(context).show("w5", "claude", "api", AgentStatus.BLOCKED, "CC:DD")
        assertFalse(PushReceiver.show(context, clear(200, mac = "CC:DD")))
        assertEquals(setOf("agent:CC:DD:w5"), shownTags())
        assertNull(PushStore(context).clearedAt("CC:DD", "w5"))
    }

    @Test
    fun anAlertOlderThanTheLastClearIsDropped() {
        assertFalse(PushReceiver.show(context, clear(200)))
        assertFalse(PushReceiver.show(context, alertAt(199)))
        // A late older clear does not move the time back.
        assertFalse(PushReceiver.show(context, clear(150)))
        assertFalse(PushReceiver.show(context, alertAt(199)))
        assertEquals(emptySet<String>(), shownTags())

        // Another session, a newer alert, and one without a time still show.
        assertTrue(PushReceiver.show(context, alertAt(199, "w6")))
        assertTrue(PushReceiver.show(context, alertAt(201)))
        assertTrue(PushReceiver.show(context, alert("done")))
    }

    @Test
    fun aLateClearLeavesANewerAlertUp() {
        assertTrue(PushReceiver.show(context, alertAt(300)))
        assertFalse(PushReceiver.show(context, clear(200)))
        assertEquals(setOf("agent:AA:BB:w5"), shownTags())
        assertFalse(PushReceiver.show(context, clear(301)))
        assertEquals(emptySet<String>(), shownTags())
    }

    @Test
    fun onlyTheMostRecentClearsAreKept() {
        val store = PushStore(context)
        (1L..65L).forEach { store.saveCleared("AA:BB", "w$it", it) }
        assertNull(PushStore(context).clearedAt("AA:BB", "w1"))
        assertEquals(2L, PushStore(context).clearedAt("aabb", "w2"))
        assertEquals(65L, PushStore(context).clearedAt("AA:BB", "w65"))
    }

    @Test
    fun aMessageOfAnUnknownKindIsIgnored() {
        assertTrue(PushReceiver.show(context, alert("blocked")))
        assertFalse(
            PushReceiver.show(
                context,
                push("""{"v":1,"kind":"later","mac":"AA:BB","terminalId":"w5","name":"api","status":"done"}"""),
            )
        )
        val shown = shadowOf(manager).getNotification(TerminalNotifications.tag("w5", "AA:BB"), TerminalNotifications.NOTIFICATION_ID)
        assertEquals(context.getString(R.string.agent_status_blocked), shown.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
    }

    @Test
    fun theSessionInViewGetsNoAlert() {
        SessionViewing.enter(context, "w5", "aabb")
        try {
            assertFalse(PushReceiver.show(context, alert("blocked")))
            assertTrue(PushReceiver.show(context, alertAt(100, "w6")))
        } finally {
            SessionViewing.leave("w5", "AA:BB")
        }
        // Out of view (the app went to the background): shown as before.
        assertTrue(PushReceiver.show(context, alert("blocked")))
    }
}
