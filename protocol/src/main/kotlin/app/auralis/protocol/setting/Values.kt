/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.setting

import app.auralis.protocol.message.Side

/** [cycleBit] is the mode's position in the press-and-hold cycle mask. */
enum class ListeningMode(internal val code: Int, internal val cycleBit: Int) {
    OFF(0x01, 0x01),
    NOISE_CANCELLATION(0x02, 0x02),
    TRANSPARENCY(0x03, 0x04),
    ADAPTIVE(0x04, 0x08);

    internal companion object {
        fun of(code: Int): ListeningMode? = entries.firstOrNull { it.code == code }
    }
}

/** How quickly a second or third press has to follow the first. */
enum class PressSpeed(internal val code: Int) { DEFAULT(0x00), SLOWER(0x01), SLOWEST(0x02) }

/** How long the stem has to be held. Labels follow Apple's settings: larger codes are *shorter*. */
enum class HoldDuration(internal val code: Int) { DEFAULT(0x00), SHORTER(0x01), SHORTEST(0x02) }

enum class MicrophoneMode(internal val code: Int) { AUTOMATIC(0x00), ALWAYS_RIGHT(0x01), ALWAYS_LEFT(0x02) }

/** Muting and hanging up always use the two different presses, so one value describes both. */
enum class CallControls(internal val code: Int) {
    PRESS_ONCE_TO_MUTE(0x03),
    PRESS_ONCE_TO_HANG_UP(0x02),
}

/** What the accessory does by itself on press-and-hold. */
enum class HoldAction(internal val code: Int) {
    LISTENING_MODE(0x01),
    VOICE_ASSISTANT(0x05);

    internal companion object {
        fun of(code: Int): HoldAction? = entries.firstOrNull { it.code == code }
    }
}

data class HoldAssignment(val left: HoldAction, val right: HoldAction) {
    operator fun get(side: Side): HoldAction = if (side == Side.LEFT) left else right
}

/** Three-band equalizer. Bands are 0..100 with 50 neutral; [enabled] false means Apple's own tuning. */
data class Equalizer(val enabled: Boolean, val low: Int, val mid: Int, val high: Int) {
    init {
        require(low in 0..100 && mid in 0..100 && high in 0..100) { "Bands must be within 0..100" }
    }

    companion object {
        val NEUTRAL = Equalizer(enabled = false, low = 50, mid = 50, high = 50)
    }
}
