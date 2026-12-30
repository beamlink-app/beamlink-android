package com.getbeamlink

import android.content.ClipboardManager
import android.content.Context
import android.content.ClipDescription
import android.content.ClipData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidClipboardSyncTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun remoteClipboardValueWritesAndroidPrimaryClipAndFallbackText() {
        val result = syncAndroidClipboardText(context, "mac copied text")
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        assertTrue("Mac clipboard fetch must report a system clipboard write attempt", result.systemWriteAttempted)
        assertTrue("Mac clipboard fetch must verify Android primary clip contains the Mac text", result.primaryClipVerified)
        assertEquals(AndroidClipboardReadBackStatus.MATCHED, result.readBackStatus)
        assertEquals("mac copied text", clipboard.primaryClip?.getItemAt(0)?.coerceToText(context).toString())
        assertEquals("mac copied text", result.fallbackText)
    }

    @Test
    fun remoteClipboardValuePreservesEmptyTextAsARealClipboardValue() {
        val result = syncAndroidClipboardText(context, "")
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        assertTrue("Empty Mac clipboard text must still replace the Android primary clip", result.systemWriteAttempted)
        assertTrue(result.primaryClipVerified)
        assertEquals(AndroidClipboardReadBackStatus.MATCHED, result.readBackStatus)
        assertEquals("", clipboard.primaryClip?.getItemAt(0)?.coerceToText(context).toString())
        assertEquals("", result.fallbackText)
    }

    @Test
    fun remoteClipboardValueWritesVisibleAndroidPrimaryClip() {
        syncAndroidClipboardText(context, "visible remote text")
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        assertEquals("visible remote text", clipboard.primaryClip?.getItemAt(0)?.coerceToText(context).toString())
        assertTrue(
            "Mac clipboard text must remain visible in Android clipboard surfaces; sensitive clips are hidden by Android 13+ clipboard UI and keyboard history",
            clipboard.primaryClipDescription?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) != true,
        )
    }

    @Test
    fun pastePrefersCurrentAndroidClipboardOverStaleRemoteFallback() {
        syncAndroidClipboardText(context, "fresh android text")

        assertEquals("fresh android text", clipboardTextForRemotePaste(context))
    }

    @Test
    fun pasteDoesNotUseStaleRemoteFallbackWhenAndroidClipboardIsEmpty() {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("BeamLink", ""))

        assertEquals(null, clipboardTextForRemotePaste(context))
    }

    @Test
    fun readableMismatchedClipboardTextDoesNotVerifyTheRemoteWrite() {
        assertTrue(androidClipboardWriteVerified(readBackText = null, expectedText = "mac text"))
        assertTrue(!androidClipboardWriteVerified(readBackText = "other text", expectedText = "mac text"))
        assertEquals(AndroidClipboardReadBackStatus.RESTRICTED, androidClipboardReadBackStatus(null, "mac text"))
        assertEquals(AndroidClipboardReadBackStatus.MISMATCHED, androidClipboardReadBackStatus("other text", "mac text"))
    }
}
