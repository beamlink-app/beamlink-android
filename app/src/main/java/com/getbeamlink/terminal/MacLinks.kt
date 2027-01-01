package com.getbeamlink.terminal

import android.content.Context
import android.util.Log
import com.getbeamlink.connectionCandidates
import com.getbeamlink.discovery.HostDiscovery
import com.getbeamlink.model.PairedDevice
import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.ControlMessageType
import com.getbeamlink.sendVideoConfiguration
import com.getbeamlink.storage.AppSettings
import com.getbeamlink.storage.AppSettingsStorage
import com.getbeamlink.storage.DeviceStorage
import com.getbeamlink.transport.ManualEndpoint
import com.getbeamlink.transport.MsQuicClient
import com.getbeamlink.transport.TransportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * 등록한 Mac 여러 대에 동시에 연결
 *
 * 변경 전 정책 - 폰은 한 번에 Mac 한 대에만 연결했다. 다른 Mac 의 터미널을 보려면 연결을 바꿔야 했다.
 * 변경 후 정책 - 지금 쓰는 Mac 은 전처럼 주 연결([TerminalHub.repository], 화면 연결도 맡는다)이 맡는다. 등록이 끝난
 *   나머지 Mac 에는 앱이 화면에 있는 동안 터미널 전용 보조 연결을 하나씩 두고, Mac 마다 따로 둔 저장소에 목록과
 *   상태를 채운다. 끊기면 간격을 늘려 가며 다시 걸고, 앱이 화면을 떠나면 잠시 뒤 모두 닫는다.
 *   Mac 은 같은 폰이 다시 인증하면 앞 연결을 닫고 그 역할(화면 송출 포함)을 새 연결에 넘긴다. 그래서 한 Mac 에는
 *   주 연결과 보조 연결 중 하나만 둔다: 주 연결이 맡는 순간 보조 연결은 더 인증하지 못하고, 주 연결이 떠난 Mac 은
 *   그 연결이 다 닫힌 뒤에 보조 연결을 건다.
 * 변경 이유 - 워크스페이스 한 화면에서 여러 Mac 의 터미널을 한 번에 본다.
 * 영향 범위 - 등록한 Mac 이 두 대 이상일 때의 추가 연결. 주 연결의 순서·재연결·화면 연결은 그대로다. 보조 연결은
 *   페어링을 요청하지 않고, 마지막에 쓴 Mac 기록도 바꾸지 않는다.
 */
class MacLinks(
    private val scope: CoroutineScope,
    private val devices: () -> List<PairedDevice>,
    private val newRepository: (macFingerprint: String) -> TerminalRepository,
    /** Returns once the main connection to this Mac, if there was one, is fully closed. */
    private val awaitReleased: suspend (macFingerprint: String) -> Unit,
    private val dialer: Dialer,
    private val hideGraceMs: Long = HIDE_GRACE_MS,
    private val retryFirstMs: Long = RETRY_FIRST_MS,
) {
    enum class Phase {
        /** On the way, also right after a connection dropped. */
        CONNECTING,
        CONNECTED,

        /** The last try failed. Stays so while it keeps trying on its own. */
        UNREACHABLE,

        /** The Mac does not accept this phone. Not tried again until the app comes back or the Mac is registered again. */
        REFUSED,

        /** The app is not on screen. */
        CLOSED,
    }

    enum class End { DROPPED, REFUSED }

    /** One run of a link may authenticate only while this is open. */
    class Permit {
        private var open = true

        /** Runs [action] unless the run was stopped; a stop waits for it. */
        @Synchronized
        fun use(action: () -> Unit): Boolean {
            if (open) action()
            return open
        }

        @Synchronized
        internal fun close() {
            open = false
        }
    }

    fun interface Dialer {
        /** Connects [repository] to [device] and returns when that is over, with everything closed. */
        suspend fun serve(device: PairedDevice, repository: TerminalRepository, permit: Permit, onConnected: () -> Unit): End
    }

    class Link internal constructor(val fingerprint: String, val repository: TerminalRepository) {
        internal val phaseState = MutableStateFlow(Phase.CLOSED)
        val phase: StateFlow<Phase> = phaseState.asStateFlow()
        internal var permit: Permit? = null
        internal var job: Job? = null
        internal var device: PairedDevice? = null
    }

    private val _links = MutableStateFlow<Map<String, Link>>(emptyMap())

    /** By upper-case fingerprint. A Mac stays here with its last list while the app is away. */
    val links: StateFlow<Map<String, Link>> = _links.asStateFlow()

    private val _main = MutableStateFlow<String?>(null)

    /** The Mac of the main connection, also while it is still dialing. Upper case; null before the first one. */
    val main: StateFlow<String?> = _main.asStateFlow()

    private val primary: String? get() = _main.value
    private var visible = false
    private var hiding: Job? = null

    private fun key(fingerprint: String) = fingerprint.uppercase()

    /** The main connection is for this Mac from now on. Call before it dials. */
    @Synchronized
    fun claimPrimary(fingerprint: String) {
        if (primary == key(fingerprint)) return
        _main.value = key(fingerprint)
        sync()
    }

    /** The user asks for this Mac now: a link that could not connect tries again at once. */
    @Synchronized
    fun retry(fingerprint: String) {
        val link = _links.value[key(fingerprint)] ?: return
        val device = link.device ?: return
        if (visible && (link.phase.value == Phase.UNREACHABLE || link.phase.value == Phase.REFUSED)) start(link, device)
    }

    @Synchronized
    fun onAppShown() {
        hiding?.cancel()
        hiding = null
        if (visible) return
        visible = true
        sync()
    }

    /** A short trip (file picker, rotation) keeps the links. */
    @Synchronized
    fun onAppHidden() {
        hiding?.cancel()
        hiding = scope.launch {
            delay(hideGraceMs)
            hide(coroutineContext[Job])
        }
    }

    @Synchronized
    private fun hide(by: Job?) {
        // The app may have come back while this waited for the lock.
        if (hiding !== by) return
        hiding = null
        visible = false
        sync()
    }

    /** Matches the links to the registered Macs. Call when those changed. */
    @Synchronized
    fun sync() {
        val main = primary ?: return
        val wanted = devices()
            .filter { it.authToken != null && key(it.fingerprint) != main }
            .associateBy { key(it.fingerprint) }
        val kept = _links.value.filterKeys { it in wanted }
        (_links.value - kept.keys).values.forEach { gone ->
            stop(gone)
            gone.repository.close()
        }
        _links.value = wanted.mapValues { (mac, device) -> kept[mac] ?: Link(mac, newRepository(device.fingerprint)) }
        _links.value.forEach { (mac, link) ->
            val device = wanted.getValue(mac)
            if (!visible) {
                stop(link)
            } else if (link.job?.isActive != true || !sameWay(link.device, device)) {
                // Registered again or moved: whatever ran with the old record is over.
                if (link.phase.value != Phase.REFUSED || !sameWay(link.device, device)) start(link, device)
            }
        }
    }

    private fun sameWay(before: PairedDevice?, now: PairedDevice) = before != null &&
        before.macAddress == now.macAddress && before.tailscaleHost == now.tailscaleHost &&
        before.port == now.port && before.authToken == now.authToken

    private fun stop(link: Link) {
        link.permit?.close()
        link.permit = null
        link.job?.cancel()
        link.job = null
        link.phaseState.value = Phase.CLOSED
    }

    private fun start(link: Link, device: PairedDevice) {
        stop(link)
        val permit = Permit()
        link.permit = permit
        link.device = device
        link.phaseState.value = Phase.CONNECTING
        // A stopped run may still be finishing: it must not speak for the one after it.
        fun report(phase: Phase) {
            permit.use { link.phaseState.value = phase }
        }
        link.job = scope.launch {
            awaitReleased(link.fingerprint)
            var wait = retryFirstMs
            while (isActive) {
                var connected = false
                val end = dialer.serve(device, link.repository, permit) {
                    wait = retryFirstMs
                    connected = true
                    report(Phase.CONNECTED)
                }
                if (end == End.REFUSED) {
                    report(Phase.REFUSED)
                    return@launch
                }
                report(if (connected) Phase.CONNECTING else Phase.UNREACHABLE)
                delay(wait)
                wait = (wait * 2).coerceAtMost(RETRY_MAX_MS)
            }
        }
    }

    companion object {
        /** Android may block the network of an app that left the screen after 5s: say goodbye before that. */
        const val HIDE_GRACE_MS = 4_000L
        const val RETRY_FIRST_MS = 1_000L
        const val RETRY_MAX_MS = 30_000L
    }
}

/** The real connection of a [MacLinks.Link]: terminal only, for a Mac that already accepted this phone. */
internal class MacLinkDialer(private val context: Context) : MacLinks.Dialer {
    private val storage = DeviceStorage(context)
    private val discovery = HostDiscovery(context)

    override suspend fun serve(
        device: PairedDevice,
        repository: TerminalRepository,
        permit: MacLinks.Permit,
        onConnected: () -> Unit,
    ): MacLinks.End {
        val token = storage.authTokenFor(device.fingerprint) ?: return MacLinks.End.REFUSED
        val addresses = withContext(Dispatchers.IO) {
            listOfNotNull(device.tailscaleHost?.takeIf { it.isNotBlank() }, device.macAddress)
                .flatMap { connectionCandidates(it, null) }
                .map { it.host }
                .distinctBy { it.lowercase() }
        }
        for (address in addresses) {
            serveAt(address, device.port, device, token, repository, permit, onConnected)?.let { return it }
        }
        // The Mac may only have a new address on this network.
        val found = discovery.findByFingerprint(device.fingerprint)
            ?.takeIf { it.host.lowercase() !in addresses.map(String::lowercase) || it.port != device.port }
            ?: return MacLinks.End.DROPPED
        return serveAt(found.host, found.port, device, token, repository, permit, onConnected) ?: MacLinks.End.DROPPED
    }

    /** Null when this address did not lead to the Mac. */
    private suspend fun serveAt(
        host: String,
        port: Int,
        device: PairedDevice,
        token: String,
        repository: TerminalRepository,
        permit: MacLinks.Permit,
        onConnected: () -> Unit,
    ): MacLinks.End? {
        val client = MsQuicClient()
        client.terminalOnly = true
        client.lockScreen = false
        client.sleepDisplay = false
        val settings = AppSettingsStorage(context).getSettings()
        val ended = CompletableDeferred<MacLinks.End>()
        client.setStateHandler { state ->
            if (state == TransportState.DISCONNECTED || state == TransportState.FAILED) ended.complete(MacLinks.End.DROPPED)
        }
        client.setTerminalFrameHandler { frame -> repository.onTerminalFrame(frame) }
        client.setControlMessageHandler { message ->
            when (message.type) {
                ControlMessageType.TERMINAL_RESPONSE, ControlMessageType.TERMINAL_EVENT -> repository.onControlMessage(message)
                // Answering keeps the link alive; without a video start the Mac's screen is left alone.
                ControlMessageType.HELLO -> if (message.sessionId != null) {
                    sendVideoConfiguration(client, settings, message.sessionId, startVideo = false)
                }
                ControlMessageType.VIDEO_CONFIG -> message.wakeMac?.let { storage.setWakeMacs(device.fingerprint, it) }
                ControlMessageType.DISCONNECT -> {
                    val unknown = message.reason == "pairing_required" || message.reason == "device_revoked"
                    if (unknown) storage.clearAuthToken(device.fingerprint)
                    val refused = unknown || message.reason == "device_blocked"
                    ended.complete(if (refused) MacLinks.End.REFUSED else MacLinks.End.DROPPED)
                }
                // The terminal's file tools download over this connection too.
                ControlMessageType.FILE_TRANSFER_ERROR -> message.requestId?.let { client.cancelDownload(it) }
                ControlMessageType.ERROR -> if (message.fatal == true) ended.complete(MacLinks.End.DROPPED)
                else -> Unit
            }
        }
        try {
            val opened = withContext(Dispatchers.IO) {
                runCatching {
                    client.connect(ManualEndpoint(host, port, device.fingerprint))
                    permit.use {
                        client.sendControlMessage(ControlMessage(type = ControlMessageType.DEVICE_AUTH, authToken = token))
                    } && sendVideoConfiguration(client, settings, sessionId = null, startVideo = false)
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    Log.i(TAG, "extra link not opened: ${error.message}")
                }.getOrDefault(false)
            }
            if (!opened) return ended.takeIf { it.isCompleted }?.await()?.takeIf { it == MacLinks.End.REFUSED }
            client.startProtocolHandshakeWatchdog()
            repository.attach(
                sender = { message -> client.sendControlMessage(message) },
                client = client,
                hostFingerprint = device.fingerprint,
            )
            onConnected()
            Log.i(TAG, "extra link connected")
            return coroutineScope {
                val loading = launch { repository.loadUntilSettled() }
                ended.await().also {
                    loading.cancel()
                    Log.i(TAG, "extra link ended: $it")
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                repository.detachIfAttachedTo(client)
                client.cancelAllDownloads()
                // A Mac locks itself and turns its display off when the only phone on it leaves, unless told not to.
                // Nobody was watching this Mac's screen from here, and someone may be sitting at it.
                if (client.trySendControlMessage(leaveScreenAlone(settings))) delay(LEAVE_FLUSH_MS)
                // Quiet: a late DISCONNECT could end the connection that takes this one's place.
                client.disconnect(sendMessage = false)
            }
        }
    }

    /** The video fields say nothing new; the message is not valid without them. */
    private fun leaveScreenAlone(settings: AppSettings) = ControlMessage(
        type = ControlMessageType.VIDEO_CONFIG,
        defaultWidth = settings.videoWidth,
        defaultHeight = settings.videoHeight,
        defaultFps = settings.videoFps,
        targetBitrateBps = settings.videoBitrateBps,
        lockScreen = false,
        sleepDisplay = false,
    )

    private companion object {
        const val TAG = "BeamLinkMacLinks"

        /** Sending only queues the message: closing at once could drop it. */
        const val LEAVE_FLUSH_MS = 150L
    }
}
