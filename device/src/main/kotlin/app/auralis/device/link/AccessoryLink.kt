/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.link

import app.auralis.device.Clock
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.device.session.AacpSession
import app.auralis.device.session.AacpTransport
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.SessionEvent
import app.auralis.device.session.SessionPhase
import app.auralis.device.session.SessionState
import app.auralis.device.session.TransportException
import app.auralis.protocol.setting.Setting
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the accessory is from the point of view of Android's own Bluetooth settings. */
enum class Presence {
    /** The app may not use Bluetooth yet. */
    NOT_PERMITTED,
    BLUETOOTH_OFF,

    /** The user has not picked an accessory. */
    NOT_CHOSEN,

    /** Paired, but not connected to this phone. */
    AWAY,

    /** Connected to this phone, so a control channel can be opened. */
    HERE,
}

sealed interface LinkState {
    /** Nothing to connect to; [presence] says why. Never [Presence.HERE]. */
    data class Idle(val presence: Presence) : LinkState

    /** The user closed the control channel. Audio is not affected. */
    data object Paused : LinkState

    data class Connecting(val attempt: Int) : LinkState

    /** The accessory talks to us. */
    data object Ready : LinkState

    data class Retrying(val failure: LinkFailure, val attempt: Int, val nextAttemptAt: Long) : LinkState

    /** Every attempt failed and none ever worked on this phone, so trying on would waste battery. */
    data class Blocked(val failure: LinkFailure) : LinkState
}

/**
 * @property settleMillis head start for the audio profiles, which connect at the same moment
 * @property delaysMillis pauses between attempts; the last one repeats
 * @property attemptsBeforeBlocking only applies to phones on which no session ever opened
 */
data class RetryPolicy(
    val settleMillis: Long = 700,
    val delaysMillis: List<Long> = listOf(1_500, 3_000, 3_000, 5_000, 10_000, 30_000, 60_000),
    val attemptsBeforeBlocking: Int = 5,
) {
    init {
        require(delaysMillis.isNotEmpty() && attemptsBeforeBlocking > 0)
    }

    fun delayAfter(failures: Int): Long = delaysMillis[(failures - 1).coerceIn(delaysMillis.indices)]
}

/**
 * Keeps a session open for as long as the accessory is around and the user wants it.
 *
 * @param hasWorkedBefore whether a session ever opened on this phone. The answer separates "this
 *  phone cannot do it" from a passing problem.
 */
class AccessoryLink(
    private val transports: () -> AacpTransport,
    private val presence: Flow<Presence>,
    private val clock: Clock,
    private val journal: Journal = Journal.None,
    private val policy: RetryPolicy = RetryPolicy(),
    private val tuning: AacpSession.Tuning = AacpSession.Tuning(),
    private val hasWorkedBefore: () -> Boolean = { false },
) {
    private val _link = MutableStateFlow<LinkState>(LinkState.Idle(Presence.NOT_CHOSEN))
    val link: StateFlow<LinkState> = _link.asStateFlow()

    private val _session = MutableStateFlow<SessionState?>(null)

    /** State of the open session, null while there is none. */
    val session: StateFlow<SessionState?> = _session.asStateFlow()

    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    private val isPaused = MutableStateFlow(false)
    private val restarts = MutableStateFlow(0)

    @Volatile
    private var active: AacpSession? = null

    /** Runs until cancelled. */
    suspend fun run() {
        val arrivals = presence.distinctUntilChanged().onEach {
            journal.record(JournalCategory.STATE, "Accessory presence: ${it.name.lowercase()}")
            // Pausing is meant for this encounter, not forever.
            if (it != Presence.HERE) isPaused.value = false
        }
        combine(arrivals, isPaused, restarts) { where, paused, restart -> Triple(where, paused, restart) }
            .distinctUntilChanged()
            .collectLatest { (where, paused, _) ->
                when {
                    where != Presence.HERE -> _link.value = LinkState.Idle(where)
                    paused -> _link.value = LinkState.Paused
                    else -> stayConnected()
                }
            }
    }

    private suspend fun stayConnected() {
        var failures = 0
        var hasWorked = false
        _link.value = LinkState.Connecting(attempt = 1)
        delay(policy.settleMillis)
        while (true) {
            _link.value = LinkState.Connecting(attempt = failures + 1)
            val (failure, wasReady) = connectOnce()
            if (wasReady) {
                hasWorked = true
                failures = 0
            }
            failures += 1
            journal.record(JournalCategory.LINK, "Control channel ended: ${failure.name.lowercase()} (attempt $failures)")
            if (failures >= policy.attemptsBeforeBlocking && !hasWorked && !hasWorkedBefore()) {
                _link.value = LinkState.Blocked(failure)
                return
            }
            val pause = policy.delayAfter(failures)
            _link.value = LinkState.Retrying(failure, failures, clock.now() + pause)
            delay(pause)
        }
    }

    /** Runs one session to its end. Second value: whether the accessory ever talked to us. */
    private suspend fun connectOnce(): Pair<LinkFailure, Boolean> {
        val session = AacpSession(transports(), journal, tuning)
        var wasReady = false
        active = session
        try {
            val failure = coroutineScope {
                val mirrorEvents = launch(start = CoroutineStart.UNDISPATCHED) { session.events.collect(_events::emit) }
                val mirrorState = launch(start = CoroutineStart.UNDISPATCHED) {
                    session.state.collect { state ->
                        if (state.phase == SessionPhase.READY) {
                            _session.value = state
                            if (!wasReady) _link.value = LinkState.Ready
                            wasReady = true
                        }
                    }
                }
                try {
                    session.run() ?: LinkFailure.DROPPED
                } catch (e: TransportException) {
                    journal.record(JournalCategory.SOCKET, "Opening failed: ${e.message}")
                    e.failure
                } finally {
                    mirrorEvents.cancel()
                    mirrorState.cancel()
                }
            }
            return failure to wasReady
        } finally {
            active = null
            _session.value = null
        }
    }

    // User intent

    /** False when there is no session to send the request to. */
    fun <T : Any> request(setting: Setting<T>, value: T): Boolean = withReadySession { it.request(setting, value) }

    fun rename(name: String): Boolean = withReadySession { it.rename(name) }

    fun setMotionStreaming(enabled: Boolean): Boolean = withReadySession { it.setMotionStreaming(enabled) }

    fun <T : Any> remember(setting: Setting<T>, value: T): Boolean = withReadySession { it.remember(setting, value) }

    private inline fun withReadySession(block: (AacpSession) -> Unit): Boolean {
        val session = active?.takeIf { _link.value == LinkState.Ready } ?: return false
        block(session)
        return true
    }

    /** Closes the control channel and leaves it closed until [resume] or until the accessory returns. */
    fun pause() {
        isPaused.value = true
    }

    /** Connects right away, skipping any waiting time. */
    fun resume() {
        val wasPaused = isPaused.value
        isPaused.value = false
        val isIdling = _link.value.let { it is LinkState.Retrying || it is LinkState.Blocked }
        if (!wasPaused && isIdling) restarts.update { it + 1 }
    }
}
