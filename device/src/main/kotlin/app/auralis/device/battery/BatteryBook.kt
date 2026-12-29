/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.battery

import app.auralis.device.Clock
import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs

/** How a level reached us, most trustworthy first. */
enum class BatterySource {
    /** Sent to us over the control channel. */
    ACCESSORY,

    /** Decrypted from a broadcast, 1 % resolution. */
    BROADCAST_EXACT,

    /** The public part of a broadcast, 10 % resolution. */
    BROADCAST_ROUNDED,
}

/**
 * @property measuredAt when the accessory last stated this level
 * @property isCurrent false once the part has gone out of reach; [percent] is then history
 */
data class BatteryLevel(
    val percent: Int,
    val isCharging: Boolean,
    val source: BatterySource,
    val measuredAt: Long,
    val isCurrent: Boolean = true,
)

/** A missing entry means that no level is known. It is never filled with an estimate. */
data class BatteryStatus(
    val left: BatteryLevel? = null,
    val right: BatteryLevel? = null,
    val case: BatteryLevel? = null,
    /** One-piece headphones. */
    val single: BatteryLevel? = null,
) {
    operator fun get(slot: BatterySlot): BatteryLevel? = when (slot) {
        BatterySlot.LEFT -> left
        BatterySlot.RIGHT -> right
        BatterySlot.CASE -> case
        BatterySlot.SINGLE -> single
    }

    val isEmpty: Boolean get() = left == null && right == null && case == null && single == null

    /** At least one level is a fact and not a memory. */
    val hasCurrent: Boolean get() = listOf(left, right, case, single).any { it?.isCurrent == true }

    /** The bud that runs out first, for places with room for a single number. */
    val lowestBud: BatteryLevel?
        get() = listOfNotNull(left, right, single).let { all ->
            (all.filter { it.isCurrent }.ifEmpty { all }).minByOrNull { it.percent }
        }

    internal fun with(slot: BatterySlot, level: BatteryLevel?): BatteryStatus = when (slot) {
        BatterySlot.LEFT -> copy(left = level)
        BatterySlot.RIGHT -> copy(right = level)
        BatterySlot.CASE -> copy(case = level)
        BatterySlot.SINGLE -> copy(single = level)
    }
}

/**
 * Merges battery levels from the control channel and from broadcasts.
 *
 * The control channel wins while it reports a part. Broadcasts fill the gaps: mostly the case,
 * which the buds cannot see once its lid is shut, and everything on phones where the control
 * channel does not work.
 */
class BatteryBook(private val clock: Clock) {
    private val _status = MutableStateFlow(BatteryStatus())
    val status: StateFlow<BatteryStatus> = _status.asStateFlow()

    fun onAccessory(readings: List<BatteryReading>) {
        val now = clock.now()
        _status.update { status ->
            readings.fold(status) { current, reading ->
                val percent = reading.percent
                val known = current[reading.slot]
                when {
                    percent != null -> current.with(
                        reading.slot,
                        BatteryLevel(percent, reading.charge.isCharging, BatterySource.ACCESSORY, now),
                    )

                    // Out of reach for the buds. A broadcast may still know better.
                    reading.charge == ChargeState.DISCONNECTED && known?.source == BatterySource.ACCESSORY ->
                        current.with(reading.slot, known.asHistory())

                    else -> current
                }
            }
        }
    }

    fun onBroadcast(readings: List<BatteryReading>, isExact: Boolean) {
        val now = clock.now()
        val source = if (isExact) BatterySource.BROADCAST_EXACT else BatterySource.BROADCAST_ROUNDED
        _status.update { status ->
            readings.fold(status) { current, reading ->
                val percent = reading.percent ?: return@fold current
                val next = BatteryLevel(percent, reading.charge.isCharging, source, now)
                if (improves(next, current[reading.slot], now)) current.with(reading.slot, next) else current
            }
        }
    }

    private fun improves(next: BatteryLevel, known: BatteryLevel?, now: Long): Boolean = when {
        known == null -> true
        known.isCurrent && known.source == BatterySource.ACCESSORY -> false
        next.source <= known.source -> true
        // Do not trade 84 % for 80 % just because the coarse value is a few seconds newer.
        else -> now - known.measuredAt > PRECISE_FOR_MILLIS || abs(next.percent - known.percent) > 10
    }

    /** The control channel closed: its levels become history until something newer turns up. */
    fun onLinkLost() = _status.update { status ->
        BatterySlot.entries.fold(status) { current, slot ->
            val known = current[slot]
            if (known?.source == BatterySource.ACCESSORY) current.with(slot, known.asHistory()) else current
        }
    }

    /** Broadcast levels turn into history when the accessory has not been heard for a while. */
    fun expireBroadcasts() {
        val now = clock.now()
        _status.update { status ->
            BatterySlot.entries.fold(status) { current, slot ->
                val known = current[slot]
                val isStale = known != null && known.isCurrent && known.source != BatterySource.ACCESSORY &&
                    now - known.measuredAt > BROADCAST_LIFETIME_MILLIS
                if (isStale) current.with(slot, known.asHistory()) else current
            }
        }
    }

    /** Brings back levels from an earlier run of the app, clearly marked as history. */
    fun restore(status: BatteryStatus) = _status.update { current ->
        if (!current.isEmpty) current
        else BatterySlot.entries.fold(status) { all, slot -> all.with(slot, all[slot]?.asHistory()) }
    }

    /** Another accessory was chosen. */
    fun clear() = _status.update { BatteryStatus() }

    private fun BatteryLevel.asHistory() = copy(isCurrent = false, isCharging = false)

    companion object {
        /** How long an exact level is preferred over a newer rounded one. */
        const val PRECISE_FOR_MILLIS = 10 * 60_000L

        /** Buds in use advertise several times per second, so five silent minutes mean they are gone. */
        const val BROADCAST_LIFETIME_MILLIS = 5 * 60_000L
    }
}
