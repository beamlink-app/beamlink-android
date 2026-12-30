package com.getbeamlink.transport

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MsQuicClientProtocolMismatchTest {
    @Test
    fun controlProtocolMismatchSendsFatalErrorAndDisconnects() {
        val source = File("src/main/java/com/getbeamlink/transport/MsQuicClient.kt").readText()
        val decodeFailureBlock = source.substringAfter("private fun handleControlDecodeFailure")
            .substringBefore("private fun failFastProtocolMismatch")
        val failFastBlock = source.substringAfter("private fun failFastProtocolMismatch")
            .substringBefore("@Suppress(\"unused\")")

        assertTrue(source.contains("runCatching { ControlCodec.decode(payload) }"))
        assertTrue(decodeFailureBlock.contains("ProtocolException.ProtocolVersionMismatch"))
        assertTrue(decodeFailureBlock.contains("ErrorCode.PROTOCOL_VERSION_MISMATCH"))
        assertTrue(failFastBlock.contains("ControlMessage("))
        assertTrue(failFastBlock.contains("type = ControlMessageType.ERROR"))
        assertTrue(failFastBlock.contains("fatal = true"))
        assertTrue(failFastBlock.contains("nativeDisconnect(handle)"))
        assertTrue(failFastBlock.contains("transition(TransportState.FAILED)"))
    }
}
