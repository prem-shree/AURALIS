/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.message

import app.auralis.protocol.u8

/** Physical part a battery value belongs to. [SINGLE] is used by one-piece headphones. */
enum class BatterySlot(internal val code: Int) {
    SINGLE(0x01), RIGHT(0x02), LEFT(0x04), CASE(0x08);

    internal companion object {
        fun of(code: Int): BatterySlot? = entries.firstOrNull { it.code == code }
    }
}

enum class ChargeState(internal val code: Int) {
    /** Sent transiently, for example while a bud is being lifted out of the case. */
    UNKNOWN(0x00),
    CHARGING(0x01),
    DISCHARGING(0x02),

    /** The part is out of reach. AirPods send level 0 with it, which is *not* a battery reading. */
    DISCONNECTED(0x04),

    /** Held below 100 % on purpose by the optimised charging logic. */
    CHARGING_OPTIMISED(0x05);

    val isCharging: Boolean get() = this == CHARGING || this == CHARGING_OPTIMISED

    internal companion object {
        fun of(code: Int): ChargeState = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

/**
 * @property percent 0..100, or null when the accessory did not provide a usable level. Never
 *  replaced by a guess: callers must treat null as "unknown".
 */
data class BatteryReading(val slot: BatterySlot, val percent: Int?, val charge: ChargeState)

/** Payload of [app.auralis.protocol.Opcode.BATTERY]: `count (slot 01 level charge 01)*`. */
object BatteryReport {
    private const val ENTRY_SIZE = 5

    /** Null when the payload holds no complete entry. Unknown slots are skipped. */
    fun parse(payload: ByteArray): List<BatteryReading>? {
        if (payload.isEmpty()) return null
        val readings = mutableListOf<BatteryReading>()
        var offset = 1
        repeat(payload.u8(0)) {
            if (offset + ENTRY_SIZE > payload.size) return@repeat
            val slot = BatterySlot.of(payload.u8(offset))
            val level = payload.u8(offset + 2)
            val charge = ChargeState.of(payload.u8(offset + 3))
            offset += ENTRY_SIZE
            if (slot != null) {
                // 127 and 255 are placeholders some firmware sends around case open/close.
                val usable = level <= 100 && charge != ChargeState.DISCONNECTED
                readings += BatteryReading(slot, level.takeIf { usable }, charge)
            }
        }
        return readings.takeIf { it.isNotEmpty() }
    }
}
