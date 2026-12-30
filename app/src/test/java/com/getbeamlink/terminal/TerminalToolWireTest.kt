package com.getbeamlink.terminal

import com.getbeamlink.protocol.FileOperation
import org.junit.Assert.assertEquals
import org.junit.Test

/** JVM unit tests cannot instantiate Android's org.json stubs (they throw
 * "not mocked"), so parsing is covered at the Host bridge boundary; this pins
 * the Android-side operation names that must match the Swift wire enum. */
class TerminalToolWireTest {
    @Test
    fun createAndWriteFileOperationsStayAddressable() {
        assertEquals(FileOperation.CREATE_FILE, FileOperation.fromWireValue("CREATE_FILE"))
        assertEquals(FileOperation.WRITE_FILE, FileOperation.fromWireValue("WRITE_FILE"))
    }
}
