package com.getbeamlink.transport

import com.getbeamlink.protocol.BeamLinkProtocol
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MsQuicNativeProtocolVersionTest {
    @Test
    fun nativeDatagramPrefilterUsesCurrentProtocol() {
        val source = File("src/main/cpp/msquic_jni.cpp").readText()

        assertTrue(source.contains("constexpr uint16_t kProtocolVersion = ${BeamLinkProtocol.PROTOCOL_VERSION};"))
        assertFalse(source.contains("constexpr uint16_t kProtocolVersion = 1;"))
        assertTrue(source.contains("protocol_version_mismatch"))
        assertTrue(source.contains("DecodeVideoDatagramHeader"))
        assertTrue(source.contains("DecodeAudioDatagramHeader"))
    }
}
