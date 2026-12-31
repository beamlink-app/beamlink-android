package com.getbeamlink.push

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import com.getbeamlink.MainActivity
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.terminal.TerminalNotifications
import com.getbeamlink.terminal.TerminalRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class PushRegistrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    /** A Mac that records every terminal command and answers ok. */
    private fun macRecording(commands: MutableList<JSONObject>): TerminalRepository {
        val repository = TerminalRepository()
        repository.attach(
            TerminalRepository.CommandSender { message ->
                val body = message.terminalPayload?.let(::JSONObject) ?: return@CommandSender
                commands += body
                repository.onControlMessage(
                    ControlMessage(
                        type = ControlMessageType.TERMINAL_RESPONSE,
                        requestId = message.requestId,
                        terminalPayload = "{\"ok\":true,\"data\":{}}",
                    ),
                )
            },
        )
        return repository
    }

    private fun runOnMain(block: suspend () -> Unit) = runBlocking {
        val job = async(start = CoroutineStart.UNDISPATCHED) { block() }
        val deadline = System.currentTimeMillis() + 5_000
        while (!job.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        job.await()
    }

    @Test
    fun aMacGetsTheRelayHandleAndItsOwnKeyAndTheRelayIsAskedOncePerToken() {
        val commands = Collections.synchronizedList(mutableListOf<JSONObject>())
        val repository = macRecording(commands)
        val store = PushStore(context)
        var relayCalls = 0
        val relay: suspend (String) -> String = { token -> relayCalls += 1; "handle-for-$token" }

        /*
         * 변경 전 정책 - 릴레이 handle을 토큰별로 캐시해 같은 토큰이면 릴레이를
         *   다시 묻지 않았다(테스트명 'asked once per token'). 캐시된 handle이
         *   죽으면 영영 치유되지 않았다.
         * 변경 후 정책 - 매 등록(attach)마다 릴레이에서 새 handle을 받는다
         *   (2026-11-01, 자가 치유). 같은 토큰의 두 번째 등록도 릴레이를 다시
         *   묻고, Mac은 항상 살아 있는 handle을 받는다.
         */
        runOnMain { PushRegistration.registerNow(store, repository, "AA:BB", true, { "token-1" }, relay) }
        runOnMain { PushRegistration.registerNow(store, repository, "CC:DD", true, { "token-1" }, relay) }

        assertEquals(2, relayCalls)
        assertEquals(listOf("push.register", "push.register"), commands.map { it.getString("type") })
        assertEquals("handle-for-token-1", commands[0].getString("handle"))
        assertEquals("handle-for-token-1", commands[1].getString("handle"))
        val keyA = Base64.getDecoder().decode(commands[0].getString("key"))
        val keyB = Base64.getDecoder().decode(commands[1].getString("key"))
        assertEquals(32, keyA.size)
        assertFalse(keyA.contentEquals(keyB))
        // The same Mac keeps its key across reconnects.
        assertArrayEquals(keyA, store.keyFor("aa:bb"))

        // A rotated token gets a fresh handle.
        runOnMain { PushRegistration.registerNow(store, repository, "AA:BB", true, { "token-2" }, relay) }
        assertEquals(3, relayCalls)
        assertEquals("handle-for-token-2", commands.last().getString("handle"))
        repository.detach()
    }

    @Test
    fun whenTheRelayFailsTheCachedHandleStillRegisters() {
        val commands = Collections.synchronizedList(mutableListOf<JSONObject>())
        val repository = macRecording(commands)
        val store = PushStore(context)
        store.saveHandle("token-1", "cached-handle")

        runOnMain {
            PushRegistration.registerNow(store, repository, "AA:BB", true, { "token-1" }, { error("relay down") })
        }
        assertEquals(listOf("push.register"), commands.map { it.getString("type") })
        assertEquals("cached-handle", commands[0].getString("handle"))
        repository.detach()
    }

    @Test
    fun withNotificationsOffTheMacIsToldToStop() {
        val commands = Collections.synchronizedList(mutableListOf<JSONObject>())
        val repository = macRecording(commands)
        runOnMain {
            PushRegistration.registerNow(PushStore(context), repository, "AA:BB", false, { error("no token needed") }, { error("no relay") })
        }
        assertEquals(listOf("push.unregister"), commands.map { it.getString("type") })
        repository.detach()
    }

    @Test
    fun firebaseStartsOnItsOwnOnlyWhileNotificationsAreAllowed() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(
            Regex("""android:name="firebase_messaging_auto_init_enabled"\s+android:value="false"""").containsMatchIn(manifest),
        )

        val repository = macRecording(Collections.synchronizedList(mutableListOf()))
        val autoInit = mutableListOf<Boolean>()
        for (allowed in listOf(true, false)) {
            runOnMain {
                PushRegistration.registerNow(
                    PushStore(context), repository, "AA:BB", allowed, { "token-1" }, { "handle" }, { autoInit += it },
                )
            }
        }
        assertEquals(listOf(true, false), autoInit)
        repository.detach()
    }

    @Test
    fun allowingNotificationsRegistersWithTheMacTheAppIsOnOnly() {
        // Nothing attached, or attached without knowing the Mac: wait for the next connection.
        assertFalse(PushRegistration.registerAttached(context, TerminalRepository()))
        val unnamed = TerminalRepository().apply { attach(TerminalRepository.CommandSender { }) }
        assertFalse(PushRegistration.registerAttached(context, unnamed))
        unnamed.detach()

        val onMac = TerminalRepository().apply { attach(TerminalRepository.CommandSender { }, hostFingerprint = "AA:BB") }
        assertTrue(PushRegistration.registerAttached(context, onMac))
        onMac.detach()
        assertFalse(PushRegistration.registerAttached(context, onMac))
    }

    @Test
    fun aSealedAlertShowsAsTheSameTappableNotification() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val key = PushStore(context).keyFor("AA:BB")
        val (ciphertext, nonce) = PushCrypto.seal(
            key,
            """{"v":1,"mac":"AA:BB","terminalId":"w7","agent":"codex","name":"web","status":"done"}""",
        )

        assertTrue(PushReceiver.show(context, mapOf("v" to "1", "c" to ciphertext, "n" to nonce)))

        val manager = context.getSystemService(NotificationManager::class.java)
        val shown = shadowOf(manager).getNotification(TerminalNotifications.tag("w7", "AA:BB"), TerminalNotifications.NOTIFICATION_ID)
        assertNotNull(shown)
        val tap = shadowOf(shown.contentIntent).savedIntent
        assertEquals("w7", tap.getStringExtra(MainActivity.EXTRA_TERMINAL_ID))
        assertEquals("AA:BB", tap.getStringExtra(MainActivity.EXTRA_MAC_FINGERPRINT))
        assertEquals("Codex · web", shadowOf(shown).contentTitle)

        // Someone else's ciphertext, or junk, shows nothing.
        val (foreign, foreignNonce) = PushCrypto.seal(PushCrypto.newKey(), "{}")
        assertFalse(PushReceiver.show(context, mapOf("c" to foreign, "n" to foreignNonce)))
        assertFalse(PushReceiver.show(context, mapOf("c" to "x")))
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }
}
