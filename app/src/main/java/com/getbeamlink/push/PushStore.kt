package com.getbeamlink.push

import android.content.Context
import org.json.JSONObject
import java.util.Base64

/**
 * This phone's push identity, in app-private storage (backups are off):
 * the relay handle for the current FCM token and one sealing key per Mac.
 */
class PushStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** The handle the relay issued for [token], if it is still the current one. */
    fun handleFor(token: String): String? =
        prefs.getString(KEY_HANDLE, null)?.takeIf { prefs.getString(KEY_HANDLE_TOKEN, null) == token }

    fun saveHandle(token: String, handle: String) {
        prefs.edit().putString(KEY_HANDLE_TOKEN, token).putString(KEY_HANDLE, handle).apply()
    }

    /** FCM rotated the token: the next connection asks the relay for a new handle. */
    fun forgetHandle() {
        prefs.edit().remove(KEY_HANDLE_TOKEN).remove(KEY_HANDLE).apply()
    }

    /** The key for this Mac, made on first use and kept across reconnects. */
    @Synchronized
    fun keyFor(macFingerprint: String): ByteArray {
        val keys = keyMap()
        val id = macFingerprint.lowercase()
        keys.optString(id).takeIf { it.isNotEmpty() }?.let { return Base64.getDecoder().decode(it) }
        val key = PushCrypto.newKey()
        keys.put(id, Base64.getEncoder().encodeToString(key))
        prefs.edit().putString(KEY_MAC_KEYS, keys.toString()).apply()
        return key
    }

    /** Every Mac's key, by the fingerprint it was made for (lowercase). */
    fun keysByMac(): Map<String, ByteArray> {
        val keys = keyMap()
        return keys.keys().asSequence()
            .mapNotNull { mac -> runCatching { mac to Base64.getDecoder().decode(keys.getString(mac)) }.getOrNull() }
            .toMap()
    }

    /** The Mac was removed from this phone: what it seals can no longer be opened here. */
    @Synchronized
    fun forgetKey(macFingerprint: String) {
        val keys = keyMap()
        if (keys.remove(macFingerprint.lowercase()) == null) return
        prefs.edit().putString(KEY_MAC_KEYS, keys.toString()).apply()
    }

    /** When this session was last cleared (the Mac's clock, epoch ms); null when it is not remembered. */
    fun clearedAt(macFingerprint: String, terminalId: String): Long? =
        clearMap().optLong(clearId(macFingerprint, terminalId)).takeIf { it > 0 }

    /** Remembers the newest clear per session, for the [MAX_CLEARS] most recently cleared ones. */
    @Synchronized
    fun saveCleared(macFingerprint: String, terminalId: String, at: Long) {
        val clears = clearMap()
        val id = clearId(macFingerprint, terminalId)
        if (clears.optLong(id) >= at) return
        clears.put(id, at)
        while (clears.length() > MAX_CLEARS) {
            val oldest = clears.keys().asSequence().minByOrNull { clears.optLong(it) } ?: break
            clears.remove(oldest)
        }
        prefs.edit().putString(KEY_CLEARS, clears.toString()).apply()
    }

    private fun clearId(macFingerprint: String, terminalId: String): String =
        "${PushPayload.fingerprintId(macFingerprint)}:$terminalId"

    private fun keyMap(): JSONObject = jsonMap(KEY_MAC_KEYS)

    private fun clearMap(): JSONObject = jsonMap(KEY_CLEARS)

    private fun jsonMap(name: String): JSONObject =
        runCatching { JSONObject(prefs.getString(name, null) ?: "{}") }.getOrElse { JSONObject() }

    private companion object {
        const val KEY_CLEARS = "session_clears"
        const val MAX_CLEARS = 64
        const val PREFS_NAME = "beamlink_push"
        const val KEY_HANDLE = "relay_handle"
        const val KEY_HANDLE_TOKEN = "relay_handle_token"
        const val KEY_MAC_KEYS = "mac_keys"
    }
}
