package com.getbeamlink

import android.os.Handler
import android.os.Looper
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.transport.MsQuicClient
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One owner for every Host→Android file download, regardless of whether the
 * request came from the screen-control explorer or a terminal-rooted explorer.
 */
class SharedFileDownloadCoordinator {
    data class Completion(
        val transferId: UUID,
        val success: Boolean,
        val cancelled: Boolean,
        val received: Long,
        val total: Long,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    /** The exact client that owns each transfer; reconnects must not cancel it on a replacement link. */
    private val clients = ConcurrentHashMap<UUID, MsQuicClient>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<UUID>()

    /*
     * 변경 전 정책 - 화면 연결 탐색기는 MainActivity 내부에서, terminal Files는
     * TerminalRepository/TerminalToolsSheet에서 각각 UUID·SAF·callback·cancel을
     * 조립했다. 두 흐름의 ID와 cancel 순서가 달라 terminal cancel이 실제 transfer를
     * 찾지 못했다.
     * 변경 후 정책 - 이 coordinator가 하나의 transferId로 OutputStream 등록,
     * FILE_DOWNLOAD_REQUEST, progress/EOF callback, Host cancel을 모두 소유한다.
     * terminal은 terminalId를 path authorization scope로만 전달한다.
     * 변경 이유 - 같은 0x02 file stream의 lifecycle은 explorer 종류와 무관하게 하나여야
     * 하며, UI row ID와 wire request ID가 갈라질 여지를 없애기 위해서다.
     * 영향 범위 - Host→Android download만. upload, text write, directory listing 및
     * FILE_DOWNLOAD_REQUEST의 wire format은 그대로이며 terminalId는 optional이다.
     */
    fun start(
        client: MsQuicClient,
        path: String,
        totalBytes: Long,
        outputStream: OutputStream,
        terminalId: String? = null,
        onStarted: (UUID) -> Unit,
        onProgress: (transferId: UUID, received: Long, total: Long) -> Unit,
        onFinished: (Completion) -> Unit,
    ): UUID {
        val transferId = UUID.randomUUID()
        clients[transferId] = client
        // Register UI ownership before the request can cause a host chunk to
        // arrive. Both current callers execute this on Android's main thread.
        onStarted(transferId)
        client.startFileDownload(
            transferId = transferId,
            outputStream = outputStream,
            totalBytes = totalBytes,
            callbacks = MsQuicClient.DownloadCallbacks(
                onProgress = { received, total ->
                    mainHandler.post { onProgress(transferId, received, total) }
                },
                onFinished = { success, received, total ->
                    val cancelled = cancelledIds.remove(transferId)
                    clients.remove(transferId)
                    mainHandler.post {
                        onFinished(
                            Completion(
                                transferId = transferId,
                                success = success,
                                cancelled = cancelled,
                                received = received,
                                total = total,
                            ),
                        )
                    }
                },
            ),
        )
        val sent = client.trySendControlMessage(
            ControlMessage(
                type = ControlMessageType.FILE_DOWNLOAD_REQUEST,
                requestId = transferId,
                filePath = path,
                terminalId = terminalId,
            ),
        )
        if (!sent) {
            client.cancelDownload(transferId)
            throw IllegalStateException("download request could not be sent")
        }
        return transferId
    }

    /** Requests Host cancellation using the same ID that owns the SAF stream and UI row. */
    fun cancel(transferId: UUID): Boolean {
        val client = clients[transferId] ?: return false
        cancelledIds.add(transferId)
        client.cancelDownloadOnHost(transferId)
        return true
    }

    /**
     * Connection teardown has no usable control stream, so only close local SAF destinations. Downloads of
     * [otherMacs] go on: their connections did not end.
     */
    fun cancelAllLocally(otherMacs: Set<MsQuicClient> = emptySet()) {
        clients.entries.toList().forEach { (transferId, client) ->
            if (client in otherMacs) return@forEach
            cancelledIds.add(transferId)
            client.cancelDownload(transferId)
        }
    }
}
