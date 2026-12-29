/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.encounter

import app.auralis.device.Clock
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.protocol.proximity.LidState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What made us notice the accessory. Only the first is a statement about the case. */
enum class EncounterCause {
    /** A bud inside the case broadcast that the lid is open. */
    LID_OPENED,

    /**
     * The accessory connected to this phone without any word about the lid. That suggests an opened
     * case, but it is an inference and must not be presented as anything else.
     */
    CONNECTED,
}

/** @property isVerified false when the broadcast was matched by model and distance only */
data class Encounter(val id: Long, val cause: EncounterCause, val isVerified: Boolean, val at: Long)

/**
 * Turns lid broadcasts and connections into occasions worth a popup: one per time the case is
 * opened, however often that is reported.
 *
 * An opening is offered with every report until [settle] is called, so that a phone that was locked
 * at first can still show it. It ends when the buds report a closed lid, or when they have been
 * silent for a while. The second rule is needed because AirPods stop broadcasting soon after the
 * lid is shut, and a background scan only listens for open lids in the first place.
 */
class CaseWatcher(private val clock: Clock, private val journal: Journal = Journal.None) {
    private val startedAt = clock.now()
    private var ids = 0L

    private val _opening = MutableStateFlow<Encounter?>(null)

    /** Present while the lid is open, as far as anybody can tell. */
    val opening: StateFlow<Encounter?> = _opening.asStateFlow()
    private var isSettled = false

    /** When an open lid was last reported. Worth keeping across a restart, see [resume]. */
    var lastOpenAt: Long? = null
        private set

    /** The last occasion that was dealt with. */
    private var settled: Encounter? = null
    private var settledAt = 0L

    private var isConnected: Boolean? = null
    private var isExpected = false

    /** Null when it was before our time. */
    private var arrivedAt: Long? = null
    private var leftAt: Long? = null
    private var wasClosedSinceArrival = false

    /** @return the current opening, while nobody has dealt with it and it is close enough */
    fun onLid(lid: LidState, isVerified: Boolean, rssi: Int): Encounter? {
        when (lid) {
            LidState.UNKNOWN -> return null
            LidState.CLOSED -> {
                onClosed()
                return null
            }

            LidState.OPEN -> Unit
        }
        val now = clock.now()
        val last = lastOpenAt
        lastOpenAt = now
        val ongoing = _opening.value?.takeIf { last != null && now - last <= SILENCE_MILLIS }
        val opening = when {
            ongoing == null -> begin(isVerified, now)
            isVerified && !ongoing.isVerified -> ongoing.copy(isVerified = true)
            else -> ongoing
        }
        _opening.value = opening
        // Without proof, only a case right next to the phone may be taken for the user's own.
        val isClose = rssi >= if (opening.isVerified) SAME_ROOM_RSSI else NEXT_TO_PHONE_RSSI
        return opening.takeIf { !isSettled && isClose }
    }

    private fun begin(isVerified: Boolean, now: Long): Encounter {
        val isReturn = isConnected == true && !wasClosedSinceArrival && arrivedAt.let { it == null || now - it > ARRIVAL_MILLIS }
        val isKnown = settled?.cause == EncounterCause.CONNECTED && now - settledAt < SAME_OCCASION_MILLIS
        isSettled = isReturn || isKnown
        val proof = if (isVerified) "verified by key" else "matched by model and distance"
        journal.record(
            JournalCategory.STATE,
            if (isReturn) "Buds are being put back into the open case ($proof)" else "Case opened, as reported by a bud inside ($proof)",
        )
        return Encounter(++ids, EncounterCause.LID_OPENED, isVerified, now)
    }

    private fun onClosed() {
        wasClosedSinceArrival = true
        // Two buds may disagree for a moment. Only a closed lid that nobody contradicts counts.
        val isUncontradicted = lastOpenAt.let { it == null || clock.now() - it >= CONTRADICTION_MILLIS }
        if (_opening.value != null && isUncontradicted) end("Case closed")
    }

    /**
     * Android started the app because the accessory is just connecting. The first thing the app finds
     * out then is that its audio is not ready yet, so this has to outlast a "not connected".
     */
    fun onWoken() {
        isExpected = true
    }

    /** @return an encounter when the accessory arrives and no opening accounts for it */
    fun onConnection(connected: Boolean): Encounter? {
        val now = clock.now()
        val was = isConnected
        isConnected = connected
        if (!connected) {
            if (was == true) leftAt = now
            return null
        }
        if (was == true) return null
        // Otherwise it was connected all along, and we only just looked.
        val isArrival = isExpected || now - startedAt >= STARTING_MILLIS
        isExpected = false
        arrivedAt = if (isArrival) now else null
        wasClosedSinceArrival = false

        val isDropout = leftAt.let { it != null && now - it < DROPOUT_MILLIS }
        val isKnown = _opening.value != null && isSettled || settled != null && now - settledAt < SAME_OCCASION_MILLIS
        if (!isArrival || isDropout || isKnown) return null
        journal.record(JournalCategory.STATE, "Accessory connected without a lid report")
        return Encounter(++ids, EncounterCause.CONNECTED, isVerified = true, now)
    }

    /** The encounter was shown, or deliberately not. It will not be offered again. */
    fun settle(encounter: Encounter) {
        settled = encounter
        settledAt = clock.now()
        if (encounter.id == _opening.value?.id) isSettled = true
    }

    /** Call now and then: silence is how many openings end. */
    fun expire() {
        val last = lastOpenAt ?: return
        if (_opening.value != null && clock.now() - last > SILENCE_MILLIS) end("Case no longer reports an open lid")
    }

    /**
     * The process was restarted. If the lid was open moments ago, the next report belongs to an
     * opening that has been dealt with already.
     */
    fun resume(lastOpenAt: Long) {
        if (_opening.value != null || clock.now() - lastOpenAt !in 0..SILENCE_MILLIS) return
        this.lastOpenAt = lastOpenAt
        _opening.value = Encounter(++ids, EncounterCause.LID_OPENED, isVerified = true, lastOpenAt)
        isSettled = true
    }

    /** Another accessory was chosen. */
    fun reset() {
        _opening.value = null
        lastOpenAt = null
        settled = null
        leftAt = null
    }

    private fun end(reason: String) {
        _opening.value = null
        lastOpenAt = null
        journal.record(JournalCategory.STATE, reason)
    }

    companion object {
        const val CONTRADICTION_MILLIS = 600L

        /** A low-power scan listens for half a second every five to ten, so some patience is needed. */
        const val SILENCE_MILLIS = 30_000L

        /** Roughly within reach. Received strength varies too much for anything finer. */
        const val NEXT_TO_PHONE_RSSI = -60
        const val SAME_ROOM_RSSI = -78

        const val STARTING_MILLIS = 10_000L
        const val DROPOUT_MILLIS = 45_000L

        /** After this long a connection is in use, and a bud in the open case is on its way back. */
        const val ARRIVAL_MILLIS = 20_000L

        /** Opening the case and the connection around it are one occasion. */
        const val SAME_OCCASION_MILLIS = 90_000L
    }
}
