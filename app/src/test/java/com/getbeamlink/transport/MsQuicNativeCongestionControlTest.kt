package com.getbeamlink.transport

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MsQuicNativeCongestionControlTest {
    @Test
    fun clientConnectionsUseBbr() {
        val source = File("src/main/cpp/msquic_jni.cpp").readText()

        // QUIC_CONGESTION_CONTROL_ALGORITHM_BBR is 1 behind QUIC_API_ENABLE_PREVIEW_FEATURES.
        assertTrue(source.contains("constexpr uint16_t kCongestionControlBbr = 1;"))
        assertTrue(source.contains("settings.IsSet.CongestionControlAlgorithm = TRUE;"))
        assertTrue(source.contains("settings.CongestionControlAlgorithm = kCongestionControlBbr;"))
    }
}
