package com.getbeamlink

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AndroidClipboardDeviceTest {
    @Test
    fun remoteClipboardValueWritesVisibleAndroidPrimaryClipOnDevice() {
        val text = "BeamLink clipboard QA ${System.nanoTime()}"
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val keyguard = targetContext.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        assumeFalse("Device paste QA requires an unlocked device", keyguard.isKeyguardLocked)
        var originalClip: ClipData? = null

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    originalClip = clipboard.primaryClip
                    val result = syncAndroidClipboardText(activity, text)

                    assertTrue("Device clipboard write must be attempted", result.systemWriteAttempted)
                    assertTrue("Device clipboard set must be treated as successful when Android restricts read-back", result.primaryClipVerified)
                    assertTrue(
                        "Device clipboard read-back must not show a mismatched value",
                        result.readBackStatus != AndroidClipboardReadBackStatus.MISMATCHED,
                    )
                }

                scenario.onActivity { activity ->
                    val pasteTarget = EditText(activity).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        )
                    }
                    activity.setContentView(pasteTarget)
                    pasteTarget.requestFocus()
                    pasteTarget.onTextContextMenuItem(android.R.id.paste)

                    assertEquals(
                        "Device paste must insert the remote Mac clipboard text into a real Android text field",
                        text,
                        pasteTarget.text.toString(),
                    )
                }
            } finally {
                scenario.onActivity { activity ->
                    restoreClipboard(activity, originalClip)
                }
            }
        }
    }

    @Test
    fun restoreClipboardFromInstrumentationArgument() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val restoreText = InstrumentationRegistry.getArguments().getString(RESTORE_CLIPBOARD_TEXT_ARG) ?: return

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("BeamLink", restoreText))
                val readBackText = clipboard.primaryClip
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(activity)
                    ?.toString()
                assertEquals(restoreText, readBackText)
            }
        }
    }

    private fun restoreClipboard(context: Context, clip: ClipData?) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(clip ?: ClipData.newPlainText("BeamLink", ""))
    }

    private companion object {
        const val RESTORE_CLIPBOARD_TEXT_ARG = "beamlink.restore_clipboard_text"
    }
}
