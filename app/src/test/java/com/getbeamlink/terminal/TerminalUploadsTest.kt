package com.getbeamlink.terminal

import android.net.Uri
import android.os.Looper
import com.getbeamlink.R
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TerminalUploadsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val repository = TerminalRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val asked = CopyOnWriteArrayList<JSONObject>()

    /** The Mac's refusal of `upload.begin`, by file name. */
    private val refusals = HashMap<String, String>()

    /** The name whose bytes the Mac never confirms. */
    private var stuck: String? = null

    private val uploads = TerminalUploads(app, scope) { mac -> repository.takeIf { mac == "AA" } }

    private fun attach() = repository.attach(
        TerminalRepository.CommandSender { message ->
            val body = JSONObject(message.terminalPayload!!)
            asked += body
            val name = names().lastOrNull()
            val type = body.optString("type")
            val code = refusals[name].takeIf { type == "terminal.file.upload.begin" }
            if (type == "terminal.file.upload.chunk" && name == stuck) return@CommandSender
            val reply = if (code != null) {
                JSONObject().put("ok", false).put("error", JSONObject().put("code", code).put("message", "no"))
            } else {
                val data = JSONObject().put("uploadID", body.optString("uploadID")).put("path", "/Users/me/.beamlink/uploads/1/$name")
                JSONObject().put("ok", true).put("data", data)
            }
            repository.onControlMessage(
                ControlMessage(type = ControlMessageType.TERMINAL_RESPONSE, requestId = message.requestId, terminalPayload = reply.toString()),
            )
        },
        hostFingerprint = "AA",
    )

    private fun of(type: String) = asked.filter { it.optString("type") == type }
    private fun names() = of("terminal.file.upload.begin").map { it.optString("name") }
    private fun pasted() = of("terminal.paste").map { it.optString("text") }

    private fun file(name: String, bytes: ByteArray = name.toByteArray()): Uri {
        val uri = Uri.Builder().scheme("content").authority("picked").appendPath(name).build()
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { bytes.inputStream() }
        return uri
    }

    private fun until(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!done()) {
            assertTrue("timed out: $what", System.currentTimeMillis() < end)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            Thread.sleep(5)
        }
    }

    private fun finished() = until("the last file") { uploads.current("AA", "w5") == null && asked.isNotEmpty() && cache().isEmpty() }
    private fun cache() = app.cacheDir.listFiles { f -> f.name.startsWith("upload") }.orEmpty().toList()

    @After
    fun tearDown() {
        scope.cancel()
        repository.detach()
    }

    @Test
    fun eachFilesPathIsPastedWhenItHasArrivedWithoutEnter() {
        attach()
        val big = ByteArray(200 * 1024) { it.toByte() }
        uploads.start("AA", "w5", listOf(file("shot.png", big), file("사진 1's.jpg")))
        until("both paths") { pasted().size == 2 }
        finished()
        assertEquals(
            listOf("/Users/me/.beamlink/uploads/1/shot.png ", "'/Users/me/.beamlink/uploads/1/사진 1'\\''s.jpg' "),
            pasted(),
        )
        assertTrue(of("terminal.paste").all { it.optString("terminalId") == "w5" && !it.getBoolean("trailingEnter") })
        val begun = of("terminal.file.upload.begin").first()
        assertTrue("kept outside the project", !begun.has("directory"))
        assertEquals(big.size, begun.getInt("totalBytes"))
        val first = begun.getString("uploadID")
        val sent = of("terminal.file.upload.chunk").filter { it.getString("uploadID") == first }
            .flatMap { Base64.getDecoder().decode(it.getString("contentB64")).toList() }
        assertEquals(big.toList(), sent)
    }

    @Test
    fun aFileThatFailsIsToldAndTheNextOneStillGoes() {
        attach()
        refusals["a.txt"] = "WRITE_FAILED"
        uploads.start("AA", "w5", listOf(file("a.txt"), file("huge.bin", ByteArray(64 * 1024 * 1024 + 1)), file("b.txt")))
        until("the last path") { pasted().size == 1 }
        finished()
        assertEquals(listOf("/Users/me/.beamlink/uploads/1/b.txt "), pasted())
        assertEquals("too large: not even begun", listOf("a.txt", "b.txt"), names())
        assertTrue(ShadowToast.getTextOfLatestToast().contains("huge.bin"))
    }

    @Test
    fun anOlderMacAppIsToldToUpdateOnce() {
        attach()
        refusals["a.txt"] = "INVALID_REQUEST"
        uploads.start("AA", "w5", listOf(file("a.txt"), file("b.txt")))
        until("the message") { ShadowToast.getLatestToast() != null }
        finished()
        assertEquals(listOf("a.txt"), names())
        assertTrue(ShadowToast.getTextOfLatestToast().contains(app.getString(R.string.upload_update_mac)))
    }

    @Test
    fun itWaitsForTheConnectionThePickerDropped() {
        uploads.start("AA", "w5", listOf(file("a.txt")))
        until("the file shown") { uploads.current("AA", "w5") != null }
        assertEquals(emptyList<String>(), names())
        attach()
        until("the path") { pasted().size == 1 }
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun cancellingStopsTheFileAndThoseAfterIt() {
        attach()
        stuck = "a.txt"
        uploads.start("AA", "w5", listOf(file("a.txt"), file("b.txt")))
        until("the bytes") { of("terminal.file.upload.chunk").isNotEmpty() }
        assertEquals("a.txt (1/2)", uploads.current("AA", "w5")?.name)
        uploads.cancel("AA", "w5")
        finished()
        until("the Mac told") { of("terminal.file.upload.abort").size == 1 }
        assertEquals(listOf("a.txt"), names())
        assertEquals(emptyList<String>(), pasted())

        stuck = null
        uploads.start("AA", "w5", listOf(file("c.txt")))
        until("a new one goes") { pasted().size == 1 }
    }

    @Test
    fun namesAreMadeSafeForTheMac() {
        assertEquals(listOf("a_b_c.txt", "file", "file", "x_y"), listOf("a/b\\c.txt", " ", "..", "x\ny").map(::cleanName))
        assertEquals("/a/b-1_2.txt", shellQuote("/a/b-1_2.txt"))
        assertEquals("'/a/\$HOME;.txt'", shellQuote("/a/\$HOME;.txt"))
    }
}
