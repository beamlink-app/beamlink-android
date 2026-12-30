package com.getbeamlink.transport

import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.VideoDatagram

data class ManualEndpoint(
    val host: String,
    val port: Int,
    val certificateFingerprint: String,
    val connectionType: String? = null,
) {
    init {
        require(host.isNotBlank()) { "host must be entered manually" }
        require(port in 1..65535) { "port must be in 1..65535" }
        require(certificateFingerprint.isNotBlank()) { "certificate fingerprint must be entered manually" }
    }
}

enum class TransportState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED,
}

data class TransportFailure(
    val code: String,
    val message: String,
    val cause: Throwable? = null,
)

interface TransportInterface {
    val state: TransportState
    val endpoint: ManualEndpoint?

    fun setControlMessageHandler(handler: ((ControlMessage) -> Unit)?)
    fun setVideoDatagramHandler(handler: ((VideoDatagram) -> Unit)?)
    fun setStateHandler(handler: ((TransportState) -> Unit)?)

    fun connect(endpoint: ManualEndpoint)
    fun sendControlMessage(message: ControlMessage)
    fun sendVideoDatagram(datagram: VideoDatagram)
    fun disconnect()

    /** FRAME_ACK flow control is on: the host announced it in VIDEO_CONFIG. */
    val frameAckEnabled: Boolean get() = false

    /** Tells the host every video frame up to [frameId] has left the receive path.
     * Does nothing unless [frameAckEnabled]: an older host cannot decode FRAME_ACK. */
    fun acknowledgeVideoFrame(sessionId: java.util.UUID?, frameId: Long) {}
}

abstract class BaseTransport : TransportInterface {
    final override var state: TransportState = TransportState.DISCONNECTED
        protected set

    final override var endpoint: ManualEndpoint? = null
        protected set

    protected var onControlMessage: ((ControlMessage) -> Unit)? = null
    protected var onVideoDatagram: ((VideoDatagram) -> Unit)? = null
    private var onStateChange: ((TransportState) -> Unit)? = null

    final override fun setControlMessageHandler(handler: ((ControlMessage) -> Unit)?) {
        onControlMessage = handler
    }

    final override fun setVideoDatagramHandler(handler: ((VideoDatagram) -> Unit)?) {
        onVideoDatagram = handler
    }

    final override fun setStateHandler(handler: ((TransportState) -> Unit)?) {
        onStateChange = handler
    }

    protected fun transition(nextState: TransportState) {
        state = nextState
        onStateChange?.invoke(nextState)
    }
}
