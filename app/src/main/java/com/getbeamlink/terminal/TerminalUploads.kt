package com.getbeamlink.terminal

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.mutableStateMapOf
import com.getbeamlink.DownloadProgress
import com.getbeamlink.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

/*
 * 터미널 입력창에 파일 넣기
 *
 * 변경 전 정책 - 폰의 파일을 터미널 프로그램에 주려면 파일 탐색기에서 하나씩 프로젝트 폴더에 올리고, 경로를 직접
 *   입력해야 했다.
 * 변경 후 정책 - 터미널 메뉴의 업로드에서 여러 파일을 고르면 차례로 Mac 에 보내고, 하나가 끝날 때마다 그 경로를 그
 *   터미널에 붙여 넣는다(Enter 는 누르지 않는다). 파일은 프로젝트 밖의 보관 폴더에 둔다. 다른 탭이나 목록으로 가도
 *   계속하고, 끊기면 다시 붙을 때까지 기다린다. 하나가 실패하면 알리고 다음 파일로 간다.
 * 변경 이유 - 에이전트에게 사진과 파일을 바로 건넨다.
 * 영향 범위 - 터미널 메뉴의 업로드. 파일 탐색기의 업로드는 그대로다. 폴더 없는 업로드를 모르는 Mac 앱이면 업데이트를
 *   안내한다.
 */
/** Files on their way into terminals. Lives as long as the workspace, not as one terminal's screen. Main thread only. */
class TerminalUploads(
    private val context: Context,
    private val scope: CoroutineScope,
    /** The repository that talks to a Mac now: a reconnect may bring another one. */
    private val repositoryOf: (mac: String) -> TerminalRepository?,
) {
    private class Batch {
        val waiting = ArrayDeque<Uri>()
        var total = 0
        var job: Job? = null
    }

    /** Why a file did not go, in words for the user. */
    private class Refused(message: String, val stopsAll: Boolean = false) : Exception(message)

    private val batches = HashMap<String, Batch>()
    private val sending = mutableStateMapOf<String, DownloadProgress>()

    /** The file being sent to this terminal. */
    fun current(mac: String, terminalId: String): DownloadProgress? = sending[key(mac, terminalId)]

    /** More files for a terminal that is still receiving some go after those. */
    fun start(mac: String, terminalId: String, files: List<Uri>) {
        if (files.isEmpty()) return
        val key = key(mac, terminalId)
        val batch = batches.getOrPut(key) { Batch() }
        batch.waiting += files
        batch.total += files.size
        if (batch.job != null) return
        batch.job = scope.launch {
            try {
                var place = 0
                while (true) {
                    val file = batch.waiting.removeFirstOrNull() ?: break
                    place += 1
                    val name = withContext(Dispatchers.IO) { uploadName(context, file) }
                    try {
                        send(key, mac, terminalId, file, name) { if (batch.total > 1) "$name ($place/${batch.total})" else name }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        val reason = error.message ?: context.getString(R.string.tool_upload_failed)
                        Toast.makeText(context, "${context.getString(R.string.upload_failed_named, name)}\n$reason", Toast.LENGTH_LONG).show()
                        if ((error as? Refused)?.stopsAll == true) batch.waiting.clear()
                    }
                }
            } finally {
                batches.remove(key)
                sending.remove(key)
            }
        }
    }

    /** Gives up the file being sent and those after it. What already arrived stays. */
    fun cancel(mac: String, terminalId: String) {
        batches[key(mac, terminalId)]?.job?.cancel()
    }

    private suspend fun send(key: String, mac: String, terminalId: String, file: Uri, name: String, label: () -> String) {
        // Its size must be known before the first byte goes, and not every provider tells it.
        val copy = withContext(Dispatchers.IO) { copyOf(file) }
        try {
            val total = copy.length()
            val row = DownloadProgress(UUID.randomUUID(), label(), 0L, total, isUpload = true)
            sending[key] = row
            val repository = connected(mac)
            val path = try {
                transfer(repository, terminalId, copy, name) { sent ->
                    sending[key] = (sending[key] ?: row).copy(name = label()).withProgress(sent, total, System.currentTimeMillis())
                }
            } catch (error: TerminalRepository.TerminalCommandException) {
                if (error.code == "INVALID_REQUEST") throw Refused(context.getString(R.string.upload_update_mac), stopsAll = true)
                throw error
            }
            repository.paste(terminalId, shellQuote(path) + " ", trailingEnter = false)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { copy.delete() }
        }
    }

    private suspend fun transfer(
        repository: TerminalRepository,
        terminalId: String,
        file: File,
        name: String,
        onSent: (Long) -> Unit,
    ): String {
        val id = repository.terminalUploadBegin(terminalId, directory = null, name, file.length())
        try {
            file.inputStream().use { input ->
                val buffer = ByteArray(CHUNK_BYTES)
                var sent = 0L
                while (true) {
                    val count = withContext(Dispatchers.IO) { input.read(buffer) }
                    if (count <= 0) break
                    repository.terminalUploadChunk(terminalId, id, buffer.copyOf(count))
                    sent += count
                    onSent(sent)
                }
            }
            return repository.terminalUploadFinish(terminalId, id)
        } catch (error: Exception) {
            withContext(NonCancellable) { repository.terminalUploadAbort(terminalId, id) }
            throw error
        }
    }

    /** The file picker sent the app to the background, which drops the connection: it is on its way back. */
    private suspend fun connected(mac: String): TerminalRepository = withTimeoutOrNull(CONNECT_WAIT_MS) {
        while (true) {
            repositoryOf(mac)?.takeIf { it.state.value.attached }?.let { return@withTimeoutOrNull it }
            delay(200)
        }
        @Suppress("UNREACHABLE_CODE")
        null
    } ?: throw Refused(context.getString(R.string.upload_not_connected), stopsAll = true)

    private fun copyOf(file: Uri): File {
        val copy = File.createTempFile("upload", null, context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(file)
                ?: throw Refused(context.getString(R.string.tool_upload_open_failed))
            input.use { from ->
                copy.outputStream().use { to ->
                    val buffer = ByteArray(CHUNK_BYTES)
                    var size = 0L
                    while (true) {
                        val count = from.read(buffer)
                        if (count < 0) break
                        size += count
                        if (size > MAX_BYTES) throw Refused(context.getString(R.string.upload_too_large, (MAX_BYTES / 1024 / 1024).toInt()))
                        to.write(buffer, 0, count)
                    }
                }
            }
            return copy
        } catch (error: Exception) {
            copy.delete()
            throw if (error is Refused) error else Refused(context.getString(R.string.tool_upload_open_failed))
        }
    }

    private companion object {
        /** What the Mac takes per request and per file. */
        const val CHUNK_BYTES = 96 * 1024
        const val MAX_BYTES = 64L * 1024 * 1024
        const val CONNECT_WAIT_MS = 30_000L

        fun key(mac: String, terminalId: String) = "$mac|$terminalId"
    }
}

/** The picked file's own name, without what cannot be in a file name on the Mac. */
internal fun uploadName(context: Context, file: Uri): String {
    val shown = runCatching {
        context.contentResolver.query(file, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
    return cleanName(shown ?: file.lastPathSegment.orEmpty())
}

internal fun cleanName(name: String): String {
    val clean = name.map { if (it == '/' || it == '\\' || it.isISOControl()) '_' else it }.joinToString("").trim()
    return clean.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: "file"
}

/** As the Mac app writes a dropped file: as it is when that is safe in a shell, in single quotes otherwise. */
internal fun shellQuote(path: String): String {
    val safe = path.isNotEmpty() && path.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "/._-+@%:,=" }
    return if (safe) path else "'" + path.replace("'", "'\\''") + "'"
}
