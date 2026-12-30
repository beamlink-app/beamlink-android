package com.getbeamlink

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

data class AndroidClipboardSyncResult(
    val fallbackText: String,
    val systemWriteAttempted: Boolean,
    val primaryClipVerified: Boolean,
    val readBackStatus: AndroidClipboardReadBackStatus,
)

enum class AndroidClipboardReadBackStatus {
    MATCHED,
    RESTRICTED,
    MISMATCHED,
}

fun syncAndroidClipboardText(context: Context, text: String): AndroidClipboardSyncResult {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return AndroidClipboardSyncResult(
            fallbackText = text,
            systemWriteAttempted = false,
            primaryClipVerified = false,
            readBackStatus = AndroidClipboardReadBackStatus.MISMATCHED,
        )

    val clip = ClipData.newPlainText(context.getString(R.string.clipboard_title), text)
    clipboard.setPrimaryClip(clip)
    val readBackText = readAndroidClipboardText(context)
    val readBackStatus = androidClipboardReadBackStatus(readBackText, text)
    val verified = androidClipboardWriteVerified(readBackText, text)
    return AndroidClipboardSyncResult(
        fallbackText = text,
        systemWriteAttempted = true,
        primaryClipVerified = verified,
        readBackStatus = readBackStatus,
    )
}

fun androidClipboardWriteVerified(readBackText: String?, expectedText: String): Boolean {
    return readBackText == null || readBackText == expectedText
}

fun androidClipboardReadBackStatus(readBackText: String?, expectedText: String): AndroidClipboardReadBackStatus {
    return when (readBackText) {
        null -> AndroidClipboardReadBackStatus.RESTRICTED
        expectedText -> AndroidClipboardReadBackStatus.MATCHED
        else -> AndroidClipboardReadBackStatus.MISMATCHED
    }
}

fun clipboardTextForRemotePaste(context: Context): String? {
    return readAndroidClipboardText(context)?.takeIf { it.isNotEmpty() }
}
