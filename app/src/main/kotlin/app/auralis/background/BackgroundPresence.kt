/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import app.auralis.AppGraph
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.engine.AccessoryState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps everything outside the app's own screens in step with the accessory: the service that
 * protects the process while the AirPods are connected, the widget, the tile and the low battery
 * warning.
 */
class BackgroundPresence(private val context: Context, private val graph: AppGraph) {
    private val alerts = BatteryAlerts(context)

    fun start() {
        AppNotifications.createChannels(context)
        graph.scope.launch {
            graph.engine.state.map { it.isConnected }.distinctUntilChanged().collect { if (it) startService() }
        }
        graph.scope.launch {
            graph.engine.state.map(::Glance).distinctUntilChanged().collect { glance ->
                BatteryWidget.update(context, glance)
                ModeTile.requestUpdate(context)
            }
        }
        graph.scope.launch {
            graph.engine.state.map { it.battery to it.isConnected }.distinctUntilChanged().collect { (battery, isConnected) ->
                alerts.onBattery(battery, isEnabled = graph.engine.settings.value.warnsAboutLowBattery && isConnected)
            }
        }
    }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, LinkService::class.java))
        } catch (e: IllegalStateException) {
            // Android decides who may start in the background. The link still works for as long as
            // the process survives, and opening the app starts the service.
            val isRestriction = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException
            graph.log.record(JournalCategory.COMPATIBILITY, if (isRestriction) "Android did not allow a background start" else "Service not started: ${e.message}")
        }
    }
}

/** The little that fits on a tile, a widget or a notification. */
data class Glance(
    val name: String?,
    val isConnected: Boolean,
    val isReady: Boolean,
    val left: Int?,
    val right: Int?,
    val case: Int?,
    val single: Int?,
    val mode: app.auralis.protocol.setting.ListeningMode?,
    val isModeSettled: Boolean,
) {
    constructor(state: AccessoryState) : this(
        name = state.name,
        isConnected = state.isConnected,
        isReady = state.isReady,
        // History belongs on the screen that can say how old it is.
        left = state.battery.left?.takeIf { it.isCurrent }?.percent,
        right = state.battery.right?.takeIf { it.isCurrent }?.percent,
        case = state.battery.case?.takeIf { it.isCurrent }?.percent,
        single = state.battery.single?.takeIf { it.isCurrent }?.percent,
        mode = state.mode.wanted,
        isModeSettled = state.mode.isSettled,
    )
}
