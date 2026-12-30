package com.getbeamlink.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import com.getbeamlink.security.FingerprintNormalizer
import java.net.Inet4Address
import java.net.InetAddress
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class DiscoveredHost(
    val name: String,
    val host: String,
    val port: Int,
    val fingerprint: String,
)

/**
 * Finds a BeamLink host on the local network over mDNS. The host advertises
 * `_beamlink._udp` with its certificate fingerprint in TXT, so a client whose
 * stored address went stale (DHCP lease change, network switch) can locate the
 * same Mac by identity instead of re-pairing.
 */
class HostDiscovery(context: Context) {
    private val nsdManager = runCatching {
        context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }.getOrNull()

    /** Serializes resolves: NsdManager rejects a listener that is already in use. */
    private val resolveMutex = Mutex()

    /**
     * Returns the current address of the host whose advertised fingerprint
     * matches [fingerprint], or null when discovery times out or finds no
     * match. Never throws — discovery is a fallback path, so a failure must
     * leave the caller's existing error intact.
     */
    suspend fun findByFingerprint(
        fingerprint: String,
        timeoutMs: Long = DISCOVERY_TIMEOUT_MS,
    ): DiscoveredHost? {
        val manager = nsdManager ?: return null
        val target = runCatching { FingerprintNormalizer.normalize(fingerprint) }.getOrNull() ?: return null
        return runCatching {
            withTimeoutOrNull(timeoutMs) { discover(manager, target) }
        }.onFailure { error ->
            Log.w(TAG, "mDNS discovery failed", error)
        }.getOrNull()
    }

    private suspend fun discover(manager: NsdManager, targetFingerprint: String): DiscoveredHost? = coroutineScope {
        val found = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                found.trySend(serviceInfo)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onDiscoveryStopped(serviceType: String) {
                found.close()
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "mDNS discovery could not start: error=$errorCode")
                found.close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        try {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (error: Exception) {
            Log.w(TAG, "mDNS discovery unavailable", error)
            return@coroutineScope null
        }

        try {
            for (service in found) {
                val resolved = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) { resolve(manager, service) } ?: continue
                val host = resolved.toDiscoveredHost() ?: continue
                if (host.fingerprint == targetFingerprint) {
                    Log.i(TAG, "Rediscovered host ${host.name} at ${host.host}:${host.port}")
                    return@coroutineScope host
                }
            }
            null
        } finally {
            runCatching { manager.stopServiceDiscovery(listener) }
        }
    }

    private suspend fun resolve(manager: NsdManager, service: NsdServiceInfo): NsdServiceInfo? =
        resolveMutex.withLock {
            suspendCancellableCoroutine { continuation ->
                val listener = object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                        continuation.resumeIfActive(null)
                    }

                    override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                        continuation.resumeIfActive(serviceInfo)
                    }
                }
                @Suppress("DEPRECATION")
                runCatching { manager.resolveService(service, listener) }
                    .onFailure { continuation.resumeIfActive(null) }
            }
        }

    private fun <T> CancellableContinuation<T?>.resumeIfActive(value: T?) {
        if (isActive) resume(value)
    }

    private fun NsdServiceInfo.toDiscoveredHost(): DiscoveredHost? {
        val addresses: List<InetAddress> = if (Build.VERSION.SDK_INT >= HOST_ADDRESSES_SDK) {
            hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(host)
        }
        return discoveredHostFrom(
            serviceName = serviceName.orEmpty(),
            port = port,
            addresses = addresses,
            attributes = attributes.orEmpty(),
        )
    }

    companion object {
        const val SERVICE_TYPE = "_beamlink._udp"
        const val FINGERPRINT_KEY = "fp"
        const val NAME_KEY = "name"
        private const val TAG = "BeamLinkDiscovery"
        private const val DISCOVERY_TIMEOUT_MS = 5_000L
        private const val RESOLVE_TIMEOUT_MS = 2_000L
        private const val HOST_ADDRESSES_SDK = 34

        /**
         * Builds a [DiscoveredHost] from resolved mDNS fields, or null when the
         * advertisement is not a usable BeamLink host. Kept free of Android
         * types so the matching rules are directly testable.
         */
        internal fun discoveredHostFrom(
            serviceName: String,
            port: Int,
            addresses: List<InetAddress>,
            attributes: Map<String, ByteArray?>,
        ): DiscoveredHost? {
            val fingerprint = attributes[FINGERPRINT_KEY]
                ?.toString(Charsets.UTF_8)
                ?.let { raw -> runCatching { FingerprintNormalizer.normalize(raw) }.getOrNull() }
                ?: return null
            if (port !in 1..65535) return null
            // IPv4 first: the host always listens on IPv4 and only adds IPv6
            // when the stack allows it.
            val address = addresses
                .sortedBy { it !is Inet4Address }
                .firstNotNullOfOrNull { it.hostAddress?.takeIf(String::isNotBlank) }
                ?: return null
            val advertisedName = attributes[NAME_KEY]?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
            return DiscoveredHost(
                name = advertisedName ?: serviceName,
                host = address,
                port = port,
                fingerprint = fingerprint,
            )
        }
    }
}
