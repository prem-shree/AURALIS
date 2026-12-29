/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * Field meanings follow the public Continuity research (FuriousMAC), CAPod and LibrePods.
 */
package app.auralis.protocol.proximity

import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.Side
import app.auralis.protocol.u8
import kotlin.math.abs

/** What the accessory is doing, as told to everybody nearby. */
enum class HostActivity(internal val code: Int) {
    DISCONNECTED(0x00), IDLE(0x04), MUSIC(0x05), CALL(0x06), RINGING(0x07), HANGING_UP(0x09), UNKNOWN(-1);

    internal companion object {
        fun of(code: Int): HostActivity = entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class LidState { OPEN, CLOSED, UNKNOWN }

/**
 * The status AirPods broadcast over Bluetooth LE without any connection.
 *
 * The public part is readable by everyone and rounds battery levels to 10 %. The same values are
 * repeated with 1 % resolution in an encrypted block, see [exactBatteries].
 *
 * Per-bud fields list the broadcasting ("primary") bud first.
 *
 * @property modelId identifies the product, for example 0x201B for AirPods 4 (ANC)
 */
class ProximityAdvert private constructor(
    val modelId: Int,
    val activity: HostActivity,
    status: Int,
    budLevels: Int,
    caseLevel: Int,
    chargeFlags: Int,
    lidByte: Int,
    private val encrypted: ByteArray,
) {
    val primarySide: Side = if (status and 0x20 != 0) Side.LEFT else Side.RIGHT

    /** Battery levels in 10 % steps. Parts that are out of range have a null level. */
    val roundedBatteries: List<BatteryReading> = listOf(
        rounded(primarySide.batterySlot, budLevels and 0x0F, chargeFlags and 0x01 != 0),
        rounded(primarySide.other.batterySlot, budLevels shr 4, chargeFlags and 0x02 != 0),
        rounded(BatterySlot.CASE, caseLevel, chargeFlags and 0x04 != 0),
    )

    val wear: EarFrame

    /**
     * Lid position. Only a bud that sits in the case knows it; a bud outside keeps repeating an old
     * value, which must not be mistaken for the lid being opened.
     */
    val lid: LidState

    init {
        val senderInCase = status and 0x40 != 0
        val oneBudInCase = status and 0x10 != 0
        val bothBudsInCase = status and 0x04 != 0
        // The two in-ear bits swap meaning when the broadcasting bud is in the case.
        val primaryInEar = status and (if (senderInCase) 0x08 else 0x02) != 0
        val secondaryInEar = status and (if (senderInCase) 0x02 else 0x08) != 0
        wear = EarFrame(
            primary = placement(primaryInEar, inCase = senderInCase || bothBudsInCase),
            secondary = placement(secondaryInEar, inCase = bothBudsInCase || (oneBudInCase && !senderInCase)),
        )
        lid = when {
            !senderInCase && !bothBudsInCase -> LidState.UNKNOWN
            lidByte and 0x08 == 0 -> LidState.OPEN
            else -> LidState.CLOSED
        }
    }

    /** Exact levels, or null when [encryptionKey] does not belong to this accessory. */
    fun exactBatteries(encryptionKey: ByteArray): List<BatteryReading>? {
        val plain = decryptBlock(encrypted, encryptionKey) ?: return null
        val readings = listOf(
            exact(primarySide.batterySlot, plain.u8(1)),
            exact(primarySide.other.batterySlot, plain.u8(2)),
            exact(BatterySlot.CASE, plain.u8(3)),
        )
        return readings.takeIf(::agreesWithRoundedLevels)
    }

    /**
     * A wrong key still decrypts to *something*. The public part carries the same levels in 10 %
     * steps, which exposes a mismatch.
     */
    private fun agreesWithRoundedLevels(exact: List<BatteryReading>): Boolean =
        exact.any { it.percent != null } && roundedBatteries.zip(exact).all { (coarse, fine) ->
            val a = coarse.percent
            val b = fine.percent
            a == null || b == null || abs(a - b) <= 10
        }

    companion object {
        /** Bluetooth SIG company identifier the data is filed under. */
        const val COMPANY_ID = 0x004C

        /** First byte of the manufacturer data; usable as a hardware scan filter. */
        const val MESSAGE_TYPE = 0x07

        /** Sub-type of a status sent by the buds. */
        const val BUDS_STATUS = 0x01

        private const val STATUS_LENGTH = 25
        private const val BLOCK_LENGTH = 16

        /**
         * @param data the manufacturer data without the company id
         * @return null for anything but a bud status. Buds also emit messages of the same type with
         *  another sub-type; reading those as a status would produce nonsense levels.
         */
        fun parse(data: ByteArray): ProximityAdvert? {
            val body = findProximityMessage(data) ?: return null
            if (body.size != STATUS_LENGTH || body.u8(0) != BUDS_STATUS) return null
            return ProximityAdvert(
                modelId = (body.u8(2) shl 8) or body.u8(1),
                status = body.u8(3),
                budLevels = body.u8(4),
                caseLevel = body.u8(5) and 0x0F,
                chargeFlags = body.u8(5) shr 4,
                lidByte = body.u8(6),
                activity = HostActivity.of(body.u8(8)),
                encrypted = body.copyOfRange(body.size - BLOCK_LENGTH, body.size),
            )
        }

        private fun rounded(slot: BatterySlot, tenths: Int, charging: Boolean): BatteryReading {
            val percent = if (tenths == 0x0F) null else (tenths * 10).coerceAtMost(100)
            val charge = when {
                percent == null -> ChargeState.DISCONNECTED
                charging -> ChargeState.CHARGING
                else -> ChargeState.DISCHARGING
            }
            return BatteryReading(slot, percent, charge)
        }

        private fun placement(inEar: Boolean, inCase: Boolean): Placement = when {
            inEar -> Placement.IN_EAR
            inCase -> Placement.IN_CASE
            else -> Placement.OUT_OF_EAR
        }
    }
}

/**
 * Broadcast sent by the charging case itself. Everything of interest is encrypted, so it is only
 * useful together with the accessory's key, but it reports the case battery while the buds are out.
 */
class CaseAdvert private constructor(private val encrypted: ByteArray) {

    /** Null when [encryptionKey] does not belong to this case. */
    fun batteries(encryptionKey: ByteArray): List<BatteryReading>? {
        val plain = decryptBlock(encrypted, encryptionKey) ?: return null
        // Constant bytes in every valid block; without them the key was wrong.
        if (plain.u8(1) != 0x20 || plain.u8(15) != 0x00) return null
        val levels = listOf(BatterySlot.CASE to plain.u8(3), BatterySlot.LEFT to plain.u8(4), BatterySlot.RIGHT to plain.u8(5))
        if (levels.any { (_, raw) -> raw != 0xFF && raw and 0x7F > 100 }) return null
        return levels.map { (slot, raw) -> exact(slot, raw) }
    }

    companion object {
        /** Sub-type of a status sent by the case. */
        const val CASE_STATUS = 0x06

        fun parse(data: ByteArray): CaseAdvert? {
            val body = findProximityMessage(data) ?: return null
            if (body.size < 17 || body.u8(0) != CASE_STATUS) return null
            return CaseAdvert(body.copyOfRange(1, 17))
        }
    }
}

private val Side.batterySlot: BatterySlot
    get() = if (this == Side.LEFT) BatterySlot.LEFT else BatterySlot.RIGHT

private fun exact(slot: BatterySlot, raw: Int): BatteryReading {
    val level = raw and 0x7F
    if (raw == 0xFF || level > 100) return BatteryReading(slot, null, ChargeState.DISCONNECTED)
    return BatteryReading(slot, level, if (raw and 0x80 != 0) ChargeState.CHARGING else ChargeState.DISCHARGING)
}

/**
 * Body of the first proximity message in [data]. Apple packs several `type length body` messages
 * into one advertisement; the length lives in the low five bits.
 */
private fun findProximityMessage(data: ByteArray): ByteArray? {
    var offset = 0
    while (offset + 2 <= data.size) {
        val end = offset + 2 + (data.u8(offset + 1) and 0x1F)
        if (end > data.size) return null
        if (data.u8(offset) == ProximityAdvert.MESSAGE_TYPE) return data.copyOfRange(offset + 2, end)
        offset = end
    }
    return null
}
