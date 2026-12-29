/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.setting.HoldAction
import app.auralis.protocol.setting.HoldAssignment
import app.auralis.protocol.setting.ListeningMode

enum class PressAction {
    /** Leave it to the AirPods. */
    STANDARD,
    PLAY_PAUSE,
    NEXT_TRACK,
    PREVIOUS_TRACK,
    VOLUME_UP,
    VOLUME_DOWN,
    NEXT_MODE,
    ASSISTANT,
    NOTHING,
}

/** Which stem presses the phone handles instead of the AirPods. */
data class PressAssignments(private val byPress: Map<StemPress, PressAction> = emptyMap()) {

    operator fun get(kind: PressKind, side: Side): PressAction = byPress[StemPress(kind, side)] ?: PressAction.STANDARD

    fun with(kind: PressKind, side: Side, action: PressAction): PressAssignments {
        val press = StemPress(kind, side)
        return PressAssignments(if (action == PressAction.STANDARD) byPress - press else byPress + (press to action))
    }

    val customised: Map<StemPress, PressAction> get() = byPress

    /**
     * Presses that have to be claimed. A claim always covers both stems, so the untouched side has
     * to be imitated; see [resolve].
     */
    val claimed: Set<PressKind> get() = byPress.keys.mapTo(sortedSetOf()) { it.kind }

    /** What to do about a [press] the AirPods forwarded. Never [PressAction.STANDARD]. */
    fun resolve(press: StemPress, hold: HoldAssignment?): PressAction {
        val chosen = this[press.kind, press.side]
        if (chosen != PressAction.STANDARD) return chosen
        return when (press.kind) {
            PressKind.SINGLE -> PressAction.PLAY_PAUSE
            PressKind.DOUBLE -> PressAction.NEXT_TRACK
            PressKind.TRIPLE -> PressAction.PREVIOUS_TRACK
            PressKind.HOLD ->
                if (hold?.get(press.side) == HoldAction.VOICE_ASSISTANT) PressAction.ASSISTANT else PressAction.NEXT_MODE
        }
    }
}

/** Steps through listening modes the way press-and-hold does. */
object ModeCycle {
    /** Order in which the modes are presented and cycled. */
    val order = listOf(
        ListeningMode.OFF,
        ListeningMode.TRANSPARENCY,
        ListeningMode.ADAPTIVE,
        ListeningMode.NOISE_CANCELLATION,
    )

    /** What AirPods 4 (ANC) cycle through out of the box. */
    val default = setOf(ListeningMode.TRANSPARENCY, ListeningMode.ADAPTIVE, ListeningMode.NOISE_CANCELLATION)

    /** Fewer than two modes would turn the press into a dead control. */
    const val MINIMUM = 2

    fun next(current: ListeningMode?, cycle: Set<ListeningMode>): ListeningMode {
        val steps = order.filter { it in cycle }.ifEmpty { order }
        // From a mode outside the cycle, continue with the next one that is part of it.
        val from = order.indexOf(current)
        return steps.firstOrNull { order.indexOf(it) > from } ?: steps.first()
    }
}
