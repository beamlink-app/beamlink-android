package com.getbeamlink.terminal

import android.content.Context
import com.getbeamlink.push.PushRegistration

/**
 * Process-scoped terminal workspace state. The repository outlives
 * MsQuicClient instances so parsed screens survive reconnects — matching the
 * host-side contract that Android disconnects never kill PTYs (guide §37).
 */
object TerminalHub {
    val repository: TerminalRepository by lazy { TerminalRepository(notifications = notifications) }

    private var notifications: TerminalNotifications? = null

    fun init(context: Context) {
        if (notifications == null) {
            notifications = TerminalNotifications(context.applicationContext)
            val app = context.applicationContext
            // Each Mac connection hands that Mac this phone's push handle and key,
            // and reads back that Mac's web access addresses for the device list.
            repository.onAttached = { mac ->
                PushRegistration.register(app, repository, mac)
                MacWebUrls.refresh(app, repository, mac)
            }
        }
        // Every time: a language change recreates the activity, and the channel names follow it.
        notifications?.ensureChannels()
    }
}
