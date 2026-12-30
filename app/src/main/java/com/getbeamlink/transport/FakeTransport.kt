package com.getbeamlink.transport

import com.getbeamlink.protocol.ControlMessage
import com.getbeamlink.protocol.VideoDatagram

class FakeTransport : BaseTransport() {
    val sentControlMessages: List<ControlMessage>
        get() = sentControlBuffer.toList()

    val sentVideoDatagrams: List<VideoDatagram>
        get() = sentVideoBuffer.toList()

    private val sentControlBuffer = mutableListOf<ControlMessage>()
    private val sentVideoBuffer = mutableListOf<VideoDatagram>()

    override fun connect(endpoint: ManualEndpoint) {
        this.endpoint = endpoint
        transition(TransportState.CONNECTING)
        transition(TransportState.CONNECTED)
    }

    override fun sendControlMessage(message: ControlMessage) {
        check(state == TransportState.CONNECTED) { "transport is not connected" }
        sentControlBuffer += message
    }

    override fun sendVideoDatagram(datagram: VideoDatagram) {
        check(state == TransportState.CONNECTED) { "transport is not connected" }
        sentVideoBuffer += datagram
    }

    fun receiveControlMessage(message: ControlMessage) {
        check(state == TransportState.CONNECTED) { "transport is not connected" }
        onControlMessage?.invoke(message)
    }

    fun receiveVideoDatagram(datagram: VideoDatagram) {
        check(state == TransportState.CONNECTED) { "transport is not connected" }
        onVideoDatagram?.invoke(datagram)
    }

    override fun disconnect() {
        endpoint = null
        transition(TransportState.DISCONNECTED)
    }
}
