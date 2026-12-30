package com.getbeamlink.push

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-end sealing of agent alerts. Each paired Mac gets its own 32-byte key
 * from this phone; the Mac seals with AES-256-GCM (ciphertext ‖ 16-byte tag,
 * 12-byte nonce, [AAD]) and the relay and FCM only ever carry the result.
 * The phone does not learn which Mac sent it until a key opens it.
 */
object PushCrypto {
    const val KEY_BYTES = 32
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private val AAD = "beamlink.push.v1".toByteArray()
    private val random = SecureRandom()

    fun newKey(): ByteArray = ByteArray(KEY_BYTES).also(random::nextBytes)

    /** Base64 (standard) ciphertext and nonce, as the Mac sends them. */
    fun seal(key: ByteArray, plaintext: String): Pair<String, String> {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(AAD)
        val sealed = cipher.doFinal(plaintext.toByteArray())
        return Base64.getEncoder().encodeToString(sealed) to Base64.getEncoder().encodeToString(nonce)
    }

    /** Opens with whichever key sealed it; null when none did or the data was altered. */
    fun open(keys: Collection<ByteArray>, ciphertext: String, nonce: String): String? =
        open(keys.withIndex().associate { (index, key) -> index.toString() to key }, ciphertext, nonce)?.second

    /** Like [open], also naming the Mac whose key it was: (fingerprint, plaintext). */
    fun open(keysByMac: Map<String, ByteArray>, ciphertext: String, nonce: String): Pair<String, String>? {
        val sealed = decode(ciphertext) ?: return null
        val iv = decode(nonce)?.takeIf { it.size == NONCE_BYTES } ?: return null
        for ((mac, key) in keysByMac) {
            if (key.size != KEY_BYTES) continue
            val opened = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
                cipher.updateAAD(AAD)
                String(cipher.doFinal(sealed))
            }.getOrNull()
            if (opened != null) return mac to opened
        }
        return null
    }

    private fun decode(text: String): ByteArray? =
        runCatching { Base64.getDecoder().decode(text) }.getOrNull()
            ?: runCatching { Base64.getUrlDecoder().decode(text) }.getOrNull()
}
