package com.getbeamlink.terminal

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MacWebUrlsTest {
    @Test
    fun `an older mac without the key leaves the saved addresses alone`() {
        assertNull(MacWebUrls.parse(JSONObject().put("capabilities", JSONArray(listOf("workspace", "app")))))
    }

    @Test
    fun `an empty list means web access is off`() {
        assertEquals(emptyList<String>(), MacWebUrls.parse(JSONObject().put("webUrls", JSONArray())))
    }

    @Test
    fun `only http and https addresses without spaces are kept, at most eight`() {
        val reply = JSONObject().put(
            "webUrls",
            JSONArray()
                .put("http://100.64.0.10:8485")
                .put("ftp://mac.local")
                .put("http://a b")
                .put(7)
                .put("https://mac.local:8485"),
        )
        assertEquals(
            listOf("http://100.64.0.10:8485", "https://mac.local:8485"),
            MacWebUrls.parse(reply),
        )

        val many = JSONArray().apply { repeat(12) { put("http://10.0.0.$it:8485") } }
        assertEquals(8, MacWebUrls.parse(JSONObject().put("webUrls", many))?.size)
    }
}
