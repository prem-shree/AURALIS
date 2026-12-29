/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.engine

import app.auralis.data.ChosenAccessory
import app.auralis.device.automation.CallState
import app.auralis.device.automation.HeadGesture
import app.auralis.device.battery.BatteryStatus
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.model.AirPodsModel
import app.auralis.device.model.FeatureResolver
import app.auralis.device.model.FeatureSet
import app.auralis.device.session.SessionState
import app.auralis.device.session.SettingState
import app.auralis.device.session.Settings
import app.auralis.device.session.WearState
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.sensor.MotionSample
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting

/** Everything the screens, the notification, the tile and the widget show about the accessory. */
data class AccessoryState(
    val chosen: ChosenAccessory? = null,
    val link: LinkState = LinkState.Idle(Presence.NOT_CHOSEN),
    /** Present only while the control channel is open. Its statistics are published separately. */
    val session: SessionState? = null,
    val battery: BatteryStatus = BatteryStatus(),
    /** From the control channel, or from broadcasts while that is closed. */
    val wear: WearState? = null,
    val lid: LidState = LidState.UNKNOWN,
    /** Broadcasts are coming in, so the accessory is near even if it is not connected. */
    val isNearby: Boolean = false,
    val features: FeatureSet = FeatureResolver.resolve(model = null),
    val isTalking: Boolean = false,
    val call: CallState = CallState.NONE,
    val connecting: ConnectAttempt = ConnectAttempt.NONE,
    /** The control channel has worked on this phone before, so losing it is worth mentioning. */
    val canOpenChannel: Boolean = false,
) {
    /** The control channel is open: settings can be read and changed. */
    val isReady: Boolean get() = link == LinkState.Ready

    /** Audio works, whether or not the control channel does. */
    val isConnected: Boolean get() = link !is LinkState.Idle

    val settings: Settings get() = session?.settings ?: Settings()
    val mode: SettingState<ListeningMode>? get() = settings[Setting.Mode]

    val model: AirPodsModel? get() = session?.model ?: chosen?.model
    val firmware: String? get() = session?.information?.firmware ?: chosen?.firmware

    val name: String?
        get() = session?.information?.name?.takeIf(String::isNotBlank) ?: chosen?.name?.takeIf(String::isNotBlank)
}

/** Progress of a connection the user asked for. */
enum class ConnectAttempt {
    NONE,
    ASKING,

    /** Android tried, but the accessory did not show up. */
    NOT_REACHED,

    /** Android does not let apps connect audio devices; the user has to do it in the settings. */
    NOT_ALLOWED,
}

/** Live view of the motion sensor, for trying out head gestures. */
data class Practice(
    /** Newest last. */
    val samples: List<MotionSample> = emptyList(),
    val recognised: HeadGesture? = null,
    /** Grows with every gesture, so that the same one twice is noticed. */
    val count: Int = 0,
)
