package com.getbeamlink.terminal

import android.content.Context
import com.getbeamlink.mainLinkHolds
import com.getbeamlink.push.PushRegistration
import com.getbeamlink.storage.DeviceStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay

/**
 * Process-scoped terminal workspace state. The repository outlives
 * MsQuicClient instances so parsed screens survive reconnects — matching the
 * host-side contract that Android disconnects never kill PTYs (guide §37).
 */
object TerminalHub {
    /** The Mac in use: the main connection, which also carries the Mac's screen. */
    val repository: TerminalRepository by lazy { TerminalRepository(notifications = notifications) }

    /** The other registered Macs. Null until [init]. */
    var links: MacLinks? = null
        private set

    private var notifications: TerminalNotifications? = null

    /** Long enough for a closing main connection to be gone on the Mac as well. */
    private const val RELEASE_SETTLE_MS = 1_500L
    private const val RELEASE_POLL_MS = 200L

    fun init(context: Context) {
        if (notifications == null) {
            notifications = TerminalNotifications(context.applicationContext)
            val app = context.applicationContext
            announce(app, repository)
            links = MacLinks(
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
                devices = { DeviceStorage(app).getDevices() },
                newRepository = {
                    TerminalRepository(notifications = notifications).also { fresh ->
                        announce(app, fresh)
                        leaving?.takeIf { known -> known.hostFingerprint.equals(it, ignoreCase = true) }?.let(fresh::seed)
                    }
                },
                awaitReleased = { mac ->
                    while (mainLinkHolds(mac)) delay(RELEASE_POLL_MS)
                    delay(RELEASE_SETTLE_MS)
                },
                dialer = MacLinkDialer(app),
            )
        }
        // Every time: a language change recreates the activity, and the channel names follow it.
        notifications?.ensureChannels()
    }

    /** What the main connection knew of the Mac it is leaving, for the extra link that takes that Mac over. */
    private var leaving: TerminalRepository.HubState? = null

    /**
     * The main connection is about to dial [fingerprint]: its extra link steps aside, and both Macs keep showing
     * the sessions known so far while the connections change places.
     */
    fun claimMain(fingerprint: String) {
        val taken = links?.links?.value?.get(fingerprint.uppercase())?.repository?.state?.value
        leaving = repository.state.value
        repository.prepareFor(fingerprint)
        taken?.let(repository::seed)
        links?.claimPrimary(fingerprint)
        leaving = null
    }

    /** Each Mac connection hands that Mac this phone's push handle and key, and reads back that
     *  Mac's web access addresses for the device list. */
    private fun announce(app: Context, repository: TerminalRepository) {
        repository.onAttached = { mac ->
            PushRegistration.register(app, repository, mac)
            MacWebUrls.refresh(app, repository, mac)
        }
    }

    /** Every Mac's, the one in use first. */
    fun repositories(): List<TerminalRepository> =
        listOf(repository) + links?.links?.value?.values.orEmpty().map { it.repository }
}
