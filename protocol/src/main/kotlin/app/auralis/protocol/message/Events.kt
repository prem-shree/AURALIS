/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.message

import app.auralis.protocol.u8

/**
 * Conversation Awareness progress ([app.auralis.protocol.Opcode.CONVERSATION]).
 *
 * The meaning of the status byte was established by CAPod from labelled captures on two H2 models
 * (GPL-3.0). AirPods send *nothing* while the wearer keeps talking, so silence on the wire must
 * not be read as the end of a conversation.
 */
enum class ConversationPhase {
    /** The wearer started talking. */
    STARTED,

    /** Talking continued after a short pause. Never a terminal state. */
    RESUMED,

    /** A pause or wind-down. An [ENDED] normally follows, but is sometimes dropped. */
    WINDING_DOWN,

    ENDED;

    companion object {
        fun of(status: Int): ConversationPhase = when (status) {
            1, 2 -> STARTED
            5 -> RESUMED
            6, 8, 9 -> ENDED
            else -> WINDING_DOWN
        }

        /** Accepts the one-byte form and the `02 00 01 status` form; anything else is malformed. */
        fun parse(payload: ByteArray): ConversationPhase? = when {
            payload.size == 1 -> of(payload.u8(0))
            payload.size == 4 && payload.u8(0) == 0x02 && payload.u8(1) == 0x00 && payload.u8(2) == 0x01 ->
                of(payload.u8(3))

            else -> null
        }
    }
}

/** How the stem was pressed. [claimBit] is its position in the raw-gesture mask. */
enum class PressKind(internal val code: Int, internal val claimBit: Int) {
    SINGLE(0x05, 0x01), DOUBLE(0x06, 0x02), TRIPLE(0x07, 0x04), HOLD(0x08, 0x08),
}

/**
 * A press the accessory forwarded instead of handling itself
 * ([app.auralis.protocol.Opcode.STEM_PRESS]). Only sent for kinds claimed through
 * [app.auralis.protocol.setting.Setting.RawGestures].
 */
data class StemPress(val kind: PressKind, val side: Side) {
    companion object {
        fun parse(payload: ByteArray): StemPress? {
            if (payload.size < 2) return null
            val kind = PressKind.entries.firstOrNull { it.code == payload.u8(0) } ?: return null
            val side = when (payload.u8(1)) {
                0x01 -> Side.LEFT
                0x02 -> Side.RIGHT
                else -> return null
            }
            return StemPress(kind, side)
        }
    }
}

/** What the accessory is currently playing. The address of the playing host is deliberately dropped. */
enum class AudioSourceKind {
    NONE, CALL, MEDIA;

    companion object {
        fun parse(payload: ByteArray): AudioSourceKind? {
            if (payload.size < 7) return null
            return when (payload.u8(6)) {
                0x01 -> CALL
                0x02 -> MEDIA
                else -> NONE
            }
        }
    }
}

/** Number of hosts connected to the accessory. Their addresses are deliberately dropped. */
object ConnectedHosts {
    fun parseCount(payload: ByteArray): Int? = if (payload.size < 3) null else payload.u8(2)
}
