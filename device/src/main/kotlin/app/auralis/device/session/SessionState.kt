/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

import app.auralis.device.model.AirPodsModel
import app.auralis.protocol.message.AudioSourceKind
import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.CapabilityReport
import app.auralis.protocol.message.ConversationPhase
import app.auralis.protocol.message.DeviceInformation
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.sensor.MotionSample
import app.auralis.protocol.setting.Setting

enum class SessionPhase { OPENING, NEGOTIATING, READY, CLOSED }

/** Typed view on the settings of a session. */
class Settings(private val states: Map<Setting<*>, SettingState<*>> = emptyMap()) {

    @Suppress("UNCHECKED_CAST") // plus() is the only way in and ties key and value types together.
    operator fun <T : Any> get(setting: Setting<T>): SettingState<T>? = states[setting] as SettingState<T>?

    fun <T : Any> plus(setting: Setting<T>, state: SettingState<T>): Settings = Settings(states + (setting to state))

    /** Settings the accessory has reported in this session. */
    val reported: Set<Setting<*>> get() = states.filterValues { it is SettingState.Confirmed || it is SettingState.Refused }.keys

    val isEmpty: Boolean get() = states.isEmpty()

    override fun equals(other: Any?): Boolean = other is Settings && states == other.states
    override fun hashCode(): Int = states.hashCode()
    override fun toString(): String = states.toString()
}

data class SessionState(
    val phase: SessionPhase = SessionPhase.OPENING,
    val information: DeviceInformation? = null,
    val capabilities: CapabilityReport? = null,
    /** Latest battery frame, exactly as reported. History and fallbacks live in BatteryBook. */
    val battery: List<BatteryReading> = emptyList(),
    val wear: WearState? = null,
    val settings: Settings = Settings(),
    val audioSource: AudioSourceKind? = null,
    val connectedHosts: Int? = null,
    val motionServiceId: Int? = null,
    val statistics: SessionStatistics = SessionStatistics(),
) {
    val model: AirPodsModel? get() = information?.modelNumber?.let(AirPodsModel::ofModelNumber)
}

data class SessionStatistics(
    val framesReceived: Int = 0,
    val framesSent: Int = 0,
    /** Frames of known type whose content did not parse. A rising number hints at new firmware. */
    val framesNotUnderstood: Int = 0,
)

/** Things that happen, as opposed to state that is. */
sealed interface SessionEvent {
    data class Pressed(val press: StemPress) : SessionEvent
    data class Conversation(val phase: ConversationPhase) : SessionEvent
    data class Motion(val sample: MotionSample) : SessionEvent
    data class KeysReceived(val keys: ProximityKeys) : SessionEvent
    data object FellAsleep : SessionEvent
}
