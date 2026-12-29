/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.message

import app.auralis.protocol.u8

enum class Side {
    LEFT, RIGHT;

    val other: Side get() = if (this == LEFT) RIGHT else LEFT
}

enum class Placement {
    IN_EAR, OUT_OF_EAR, IN_CASE, DISCONNECTED;

    internal companion object {
        fun of(code: Int): Placement = when (code) {
            0x00 -> IN_EAR
            0x01 -> OUT_OF_EAR
            0x02 -> IN_CASE
            else -> DISCONNECTED
        }
    }
}

/**
 * Payload of [app.auralis.protocol.Opcode.EAR_DETECTION].
 *
 * AirPods report placement per *role*, not per side. Which side is primary is announced separately
 * by [BudRole] and changes whenever the microphone moves to the other bud.
 */
data class EarFrame(val primary: Placement, val secondary: Placement) {

    /** True when [other] shows the same two placements with the roles exchanged. */
    fun isMirrorOf(other: EarFrame): Boolean =
        primary != secondary && primary == other.secondary && secondary == other.primary

    companion object {
        fun parse(payload: ByteArray): EarFrame? {
            if (payload.size < 2) return null
            return EarFrame(Placement.of(payload.u8(0)), Placement.of(payload.u8(1)))
        }
    }
}

/** Payload of [app.auralis.protocol.Opcode.BUD_ROLE]: which side currently acts as primary. */
object BudRole {
    fun parse(payload: ByteArray): Side? {
        if (payload.size < 2 || payload.u8(1) != 0x00) return null
        return when (payload.u8(0)) {
            0x01 -> Side.LEFT
            0x02 -> Side.RIGHT
            else -> null
        }
    }
}
