/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import app.auralis.data.ChosenAccessory
import app.auralis.device.battery.BatteryLevel
import app.auralis.device.battery.BatterySource
import app.auralis.device.battery.BatteryStatus
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.session.WearState
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt
import app.auralis.protocol.message.Placement
import app.auralis.protocol.proximity.LidState

/** States as the engine produces them, written down by hand. For tests only. */
object PopupSamples {
    private val chosen = ChosenAccessory("00:11:22:33:44:55", "Test AirPods", "A3055", null)

    private fun level(percent: Int, isCharging: Boolean = false, source: BatterySource = BatterySource.BROADCAST_ROUNDED) =
        BatteryLevel(percent, isCharging, source, measuredAt = 0)

    val away = AccessoryState(
        chosen = chosen,
        link = LinkState.Idle(Presence.AWAY),
        battery = BatteryStatus(left = level(90, isCharging = true), right = level(80, isCharging = true), case = level(60)),
        wear = WearState(Placement.IN_CASE, Placement.IN_CASE, budsInEar = 0),
        lid = LidState.OPEN,
        isNearby = true,
    )
    val connecting = away.copy(connecting = ConnectAttempt.ASKING)
    val connected = away.copy(
        link = LinkState.Ready,
        battery = away.battery.copy(left = level(84, source = BatterySource.ACCESSORY)),
        wear = WearState(Placement.OUT_OF_EAR, Placement.IN_CASE, budsInEar = 0),
        canOpenChannel = true,
    )
    val lost = connected.copy(link = LinkState.Idle(Presence.AWAY))
    val nothingKnown = AccessoryState(chosen = chosen, link = LinkState.Idle(Presence.AWAY), lid = LidState.OPEN, isNearby = true)
}
