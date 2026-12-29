/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.auralis.R
import app.auralis.graph
import app.auralis.protocol.setting.ListeningMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Quick settings tile that shows the listening mode and steps to the next one. */
class ModeTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var following: Job? = null

    override fun onStartListening() {
        following = scope.launch {
            graph.engine.state.map(::Glance).distinctUntilChanged().collect(::show)
        }
    }

    override fun onStopListening() {
        following?.cancel()
    }

    override fun onClick() = graph.engine.nextMode()

    private fun show(glance: Glance) {
        val tile = qsTile ?: return
        val mode = glance.mode
        tile.state = when {
            !glance.isReady -> Tile.STATE_UNAVAILABLE
            mode == null || mode == ListeningMode.OFF -> Tile.STATE_INACTIVE
            else -> Tile.STATE_ACTIVE
        }
        tile.label = if (glance.isReady && mode != null) getString(mode.label) else getString(R.string.tile_label)
        tile.subtitle = when {
            !glance.isConnected -> getString(R.string.tile_not_connected)
            !glance.isReady -> getString(R.string.tile_no_control)
            !glance.isModeSettled -> getString(R.string.tile_changing)
            else -> glance.name
        }
        tile.updateTile()
    }

    companion object {
        fun requestUpdate(context: Context) = requestListeningState(context, ComponentName(context, ModeTile::class.java))
    }
}
