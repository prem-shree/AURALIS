/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

import app.auralis.device.diagnostics.FrameDescription
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.protocol.AacpPacket
import app.auralis.protocol.Commands
import app.auralis.protocol.Opcode
import app.auralis.protocol.message.AudioSourceKind
import app.auralis.protocol.message.BatteryReport
import app.auralis.protocol.message.BudRole
import app.auralis.protocol.message.CapabilityReport
import app.auralis.protocol.message.ConnectedHosts
import app.auralis.protocol.message.ConversationPhase
import app.auralis.protocol.message.DeviceInformation
import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.sensor.MotionStream
import app.auralis.protocol.setting.Setting
import app.auralis.protocol.setting.SettingReport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One conversation with the accessory, from opening the channel to losing it.
 *
 * All mutable state is confined to the coroutine that processes [actions], so inbound frames, user
 * requests and timers never interleave. A session is used once; reconnecting creates a new one.
 *
 * ### How a setting is verified
 * A request is written, then the accessory's own report is awaited. A matching report confirms it.
 * If a contradicting report or no report at all arrives before the deadline, the request is
 * repeated once. After that it ends as [SettingState.Refused] or [SettingState.Unconfirmed].
 */
class AacpSession(
    private val transport: AacpTransport,
    private val journal: Journal = Journal.None,
    private val tuning: Tuning = Tuning(),
) {
    data class Tuning(
        /** Pause between the frames that open a session; some firmware drops back-to-back frames. */
        val negotiationGapMillis: Long = 80,
        /** After this long without an answer the opening frames are repeated once. */
        val negotiationRetryMillis: Long = 2_500,
        /** After this long without an answer the session is given up. */
        val negotiationTimeoutMillis: Long = 9_000,
        /** H2 models were measured to answer a mode change after 0.8 to 1.1 s. */
        val confirmationTimeoutMillis: Long = 2_000,
    )

    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state.asStateFlow()

    // Motion samples arrive at 25 Hz; a stalled collector must not hold up the reader.
    private val _events = MutableSharedFlow<SessionEvent>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    private sealed interface Action {
        class Inbound(val frame: ByteArray) : Action
        class Request<T : Any>(val setting: Setting<T>, val value: T) : Action
        class Deadline(val setting: Setting<*>, val token: Any) : Action
        class Send(val frame: ByteArray, val after: () -> Unit) : Action
        class StreamMotion(val enabled: Boolean) : Action
        class Finish(val failure: LinkFailure?) : Action
    }

    private val started = AtomicBoolean(false)
    private val actions = Channel<Action>(Channel.UNLIMITED)
    private val wear = WearTracker()
    private val attempts = mutableMapOf<Setting<*>, Attempt<*>>()
    private val waiting = linkedMapOf<Setting<*>, Any>()
    private var motionSequence = 0

    /** @property contradiction what the accessory reported instead of [requested] */
    private class Attempt<T : Any>(
        val setting: Setting<T>,
        val requested: T,
        val before: T?,
        val number: Int,
        val deadline: Job?,
        val token: Any,
        var contradiction: T? = null,
    )

    /**
     * Runs the session to its end and tells why it ended; null means [close] was called.
     *
     * @throws TransportException when the channel cannot be opened
     */
    suspend fun run(): LinkFailure? = try {
        check(started.compareAndSet(false, true)) { "A session can only be used once" }
        transport.open()
        coroutineScope {
            _state.update { it.copy(phase = SessionPhase.NEGOTIATING) }
            val reader = launch { readFrames() }
            val negotiator = launch { negotiate() }
            val outcome = processActions(this)
            reader.cancel()
            negotiator.cancel()
            attempts.values.forEach { it.deadline?.cancel() }
            transport.close()
            outcome
        }
    } finally {
        transport.close()
        _state.update { it.copy(phase = SessionPhase.CLOSED) }
    }

    /** Asks the accessory to adopt [value]. Progress shows up in [SessionState.settings]. */
    fun <T : Any> request(setting: Setting<T>, value: T) {
        actions.trySend(Action.Request(setting, value))
    }

    /** The new name takes effect immediately but is only reported back by the next connection. */
    fun rename(name: String) {
        actions.trySend(
            Action.Send(Commands.rename(name)) {
                _state.update { it.copy(information = it.information?.copy(name = name)) }
            },
        )
    }

    fun setMotionStreaming(enabled: Boolean) {
        actions.trySend(Action.StreamMotion(enabled))
    }

    fun close() {
        actions.trySend(Action.Finish(failure = null))
    }

    private suspend fun readFrames() {
        val failure = try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val frame = transport.receive() ?: break
                actions.send(Action.Inbound(frame))
            }
            LinkFailure.DROPPED
        } catch (e: TransportException) {
            journal.record(JournalCategory.SOCKET, "Reading stopped: ${e.message}")
            e.failure
        }
        actions.trySend(Action.Finish(failure))
    }

    private suspend fun negotiate() {
        suspend fun sendOpeningFrames(includeConnect: Boolean) {
            val frames = buildList {
                if (includeConnect) add(Commands.connect())
                add(Commands.sourceFeatures())
                add(Commands.subscribe())
                add(Commands.unrestrictedRegion())
                add(Commands.requestProximityKeys())
            }
            for (frame in frames) {
                actions.send(Action.Send(frame) {})
                delay(tuning.negotiationGapMillis)
            }
        }
        sendOpeningFrames(includeConnect = true)
        delay(tuning.negotiationRetryMillis)
        if (state.value.phase == SessionPhase.NEGOTIATING) {
            // An accessory that already accepted the session must not be asked to open it again.
            journal.record(JournalCategory.LINK, "No status yet, repeating the opening frames")
            sendOpeningFrames(includeConnect = state.value.statistics.framesReceived == 0)
        }
        delay(tuning.negotiationTimeoutMillis - tuning.negotiationRetryMillis)
        if (state.value.phase == SessionPhase.NEGOTIATING) {
            journal.record(JournalCategory.ERROR, "The accessory did not answer, giving up")
            actions.send(Action.Finish(LinkFailure.NO_ANSWER))
        }
    }

    private suspend fun processActions(scope: CoroutineScope): LinkFailure? {
        for (action in actions) {
            try {
                when (action) {
                    is Action.Inbound -> onFrame(scope, action.frame)
                    is Action.Request<*> -> onRequest(scope, action)
                    is Action.Deadline -> onDeadline(scope, action)
                    is Action.Send -> {
                        write(action.frame)
                        action.after()
                    }

                    is Action.StreamMotion -> onStreamMotion(action.enabled)
                    is Action.Finish -> return action.failure
                }
            } catch (e: TransportException) {
                journal.record(JournalCategory.SOCKET, "Writing failed: ${e.message}")
                return e.failure
            }
        }
        return null
    }

    private suspend fun write(frame: ByteArray) {
        transport.send(frame)
        _state.update { it.copy(statistics = it.statistics.copy(framesSent = it.statistics.framesSent + 1)) }
        journal.record(JournalCategory.SENT, FrameDescription.of(frame))
    }

    // Inbound

    private suspend fun onFrame(scope: CoroutineScope, frame: ByteArray) {
        _state.update { it.copy(statistics = it.statistics.copy(framesReceived = it.statistics.framesReceived + 1)) }
        val packet = AacpPacket.parse(frame)
        val isMotion = packet is AacpPacket.Message && packet.opcode == Opcode.SENSOR_BUS.code
        if (!isMotion) journal.record(JournalCategory.RECEIVED, FrameDescription.of(frame))
        when (packet) {
            is AacpPacket.ConnectResponse -> if (!packet.accepted) actions.send(Action.Finish(LinkFailure.REFUSED))
            is AacpPacket.Disconnect -> actions.send(Action.Finish(LinkFailure.DROPPED))
            is AacpPacket.Message -> {
                val understood = onMessage(scope, packet)
                if (!understood) {
                    _state.update { it.copy(statistics = it.statistics.copy(framesNotUnderstood = it.statistics.framesNotUnderstood + 1)) }
                }
            }

            is AacpPacket.Unrecognised, null -> Unit
        }
    }

    /** False when a frame of a type we handle could not be decoded. */
    private suspend fun onMessage(scope: CoroutineScope, message: AacpPacket.Message): Boolean {
        val payload = message.payload
        val understood = when (message.opcode) {
            Opcode.INFORMATION.code -> DeviceInformation.parse(payload)?.let { info -> _state.update { it.copy(information = info) } }
            Opcode.CAPABILITIES.code -> CapabilityReport.parse(payload)?.let { report -> _state.update { it.copy(capabilities = report) } }
            Opcode.BATTERY.code -> BatteryReport.parse(payload)?.let { readings -> _state.update { it.copy(battery = readings) } }
            Opcode.EAR_DETECTION.code -> EarFrame.parse(payload)?.let { onWear(scope) { wear.onFrame(it) } }
            Opcode.BUD_ROLE.code -> BudRole.parse(payload)?.let { onWear(scope) { wear.onRole(it) } }
            Opcode.CONVERSATION.code -> ConversationPhase.parse(payload)?.let { _events.tryEmit(SessionEvent.Conversation(it)) }
            Opcode.STEM_PRESS.code -> StemPress.parse(payload)?.let { _events.tryEmit(SessionEvent.Pressed(it)) }
            Opcode.KEYS.code -> ProximityKeys.parse(payload)?.let { _events.tryEmit(SessionEvent.KeysReceived(it)) }
            Opcode.AUDIO_SOURCE.code -> AudioSourceKind.parse(payload)?.let { kind -> _state.update { it.copy(audioSource = kind) } }
            Opcode.CONNECTED_DEVICES.code -> ConnectedHosts.parseCount(payload)?.let { count -> _state.update { it.copy(connectedHosts = count) } }
            Opcode.SLEEP.code -> _events.tryEmit(SessionEvent.FellAsleep)
            Opcode.SENSOR_BUS.code -> onSensorMessage(payload)
            Opcode.CONTROL.code, Opcode.EQUALIZER.code -> {
                // Unmodelled controls are normal; they are logged and otherwise ignored.
                Setting.decode(message)?.let { onReport(it) }
                Unit
            }

            else -> Unit
        } != null
        // Keys are answered even when the subscription got lost, so they do not count as status.
        if (understood && message.opcode != Opcode.KEYS.code) becomeReady(scope)
        return understood
    }

    private fun onSensorMessage(payload: ByteArray) {
        val service = state.value.motionServiceId ?: MotionStream.DEFAULT_SERVICE_ID
        val sample = MotionStream.parse(payload, service)
        if (sample != null) {
            _events.tryEmit(SessionEvent.Motion(sample))
            return
        }
        MotionStream.findService(payload)?.let { id ->
            if (id != state.value.motionServiceId) {
                journal.record(JournalCategory.STATE, "Head motion is sensor service $id")
                _state.update { it.copy(motionServiceId = id) }
            }
        }
    }

    /** The first status message shows that the accessory accepted the subscription. */
    private suspend fun becomeReady(scope: CoroutineScope) {
        if (state.value.phase != SessionPhase.NEGOTIATING) return
        _state.update { it.copy(phase = SessionPhase.READY) }
        journal.record(JournalCategory.LINK, "Control channel ready")
        sendWaiting(scope)
    }

    private suspend fun onWear(scope: CoroutineScope, change: () -> Unit) {
        val wasWorn = state.value.wear?.isWorn
        change()
        val now = wear.state
        _state.update { it.copy(wear = now) }
        if (now?.isWorn == true && wasWorn != true) sendWaiting(scope)
    }

    private fun <T : Any> onReport(report: SettingReport<T>) {
        val (setting, value) = report

        @Suppress("UNCHECKED_CAST") // attempts are only ever stored under their own setting
        val attempt = attempts[setting] as Attempt<T>?

        @Suppress("UNCHECKED_CAST") // holdBack() is the only writer and pairs setting and value
        val heldBack = waiting[setting] as T?
        when {
            heldBack != null && heldBack != value -> settle(setting, SettingState.Waiting(heldBack, value))

            attempt == null -> {
                waiting.remove(setting)
                settle(setting, SettingState.Confirmed(value))
            }

            attempt.requested == value -> {
                attempt.deadline?.cancel()
                attempts.remove(setting)
                settle(setting, SettingState.Confirmed(value))
                journal.record(JournalCategory.COMMAND, "$setting confirmed by the accessory")
            }

            // A slider that is still being dragged is answered with its earlier positions; a mode
            // change sometimes with the old mode first. Judgement waits for the deadline.
            else -> attempt.contradiction = value
        }
    }

    // Outbound

    private suspend fun onStreamMotion(enabled: Boolean) {
        val service = state.value.motionServiceId ?: MotionStream.DEFAULT_SERVICE_ID
        motionSequence += 1
        write(if (enabled) MotionStream.start(service, motionSequence) else MotionStream.stop(service, motionSequence))
    }

    private suspend fun <T : Any> onRequest(scope: CoroutineScope, request: Action.Request<T>) {
        val (setting, value) = request.setting to request.value
        attempts.remove(setting)?.deadline?.cancel()
        waiting.remove(setting)
        if (state.value.phase != SessionPhase.READY || mustWaitForWear(setting)) {
            holdBack(setting, value)
        } else {
            transmit(scope, setting, value, number = 1)
        }
    }

    /**
     * Without a bud in the ear there is no noise control to switch. Settings that are never
     * reported wait too, because nobody would notice that the accessory had ignored them.
     */
    private fun mustWaitForWear(setting: Setting<*>): Boolean =
        (setting == Setting.Mode || !setting.isReported) && state.value.wear?.isWorn == false

    private fun <T : Any> holdBack(setting: Setting<T>, value: T) {
        waiting[setting] = value
        settle(setting, SettingState.Waiting(value, known(setting)))
    }

    @Suppress("UNCHECKED_CAST") // holdBack() is the only writer and pairs setting and value
    private suspend fun sendWaiting(scope: CoroutineScope) {
        val ready = waiting.filterKeys { !mustWaitForWear(it) }
        ready.keys.forEach(waiting::remove)
        for ((setting, value) in ready) transmit(scope, setting as Setting<Any>, value, number = 1)
    }

    private suspend fun <T : Any> transmit(scope: CoroutineScope, setting: Setting<T>, value: T, number: Int, before: T? = known(setting)) {
        if (!setting.isReported) {
            write(setting.encode(value))
            settle(setting, SettingState.Unconfirmed(value))
            return
        }
        val token = Any()
        val deadline = scope.launch {
            delay(tuning.confirmationTimeoutMillis)
            actions.send(Action.Deadline(setting, token))
        }
        attempts[setting] = Attempt(setting, value, before, number, deadline, token)
        settle(setting, SettingState.Pending(value, before))
        write(setting.encode(value))
    }

    private suspend fun onDeadline(scope: CoroutineScope, action: Action.Deadline) {
        val attempt = attempts[action.setting] ?: return
        if (attempt.token !== action.token) return
        attempts.remove(action.setting)
        conclude(scope, attempt)
    }

    private suspend fun <T : Any> conclude(scope: CoroutineScope, attempt: Attempt<T>) {
        val setting = attempt.setting
        val reported = attempt.contradiction
        val isNonsense = setting == Setting.Mode && reported != null && attempt.before != null && reported != attempt.before
        when {
            // Some firmware answers a mode change with a mode that is neither the old nor the
            // requested one although it did switch. Repeating the request would change nothing.
            isNonsense -> settle(setting, SettingState.Unconfirmed(attempt.requested))

            attempt.number == 1 -> {
                journal.record(JournalCategory.COMMAND, "$setting not confirmed, trying once more")
                transmit(scope, setting, attempt.requested, number = 2, before = attempt.before)
            }

            reported != null -> {
                journal.record(JournalCategory.COMMAND, "$setting refused by the accessory")
                settle(setting, SettingState.Refused(attempt.requested, reported))
            }

            // Many settings are only accepted while a bud is worn, so silence is not final yet.
            state.value.wear?.isWorn == false -> holdBack(setting, attempt.requested)

            else -> {
                journal.record(JournalCategory.COMMAND, "$setting sent, but the accessory did not answer")
                settle(setting, SettingState.Unconfirmed(attempt.requested))
            }
        }
    }

    private fun <T : Any> known(setting: Setting<T>): T? = state.value.settings[setting]?.value

    private fun <T : Any> settle(setting: Setting<T>, next: SettingState<T>) {
        _state.update { it.copy(settings = it.settings.plus(setting, next)) }
    }

    /** Fills in values from an earlier connection. Anything the accessory reports replaces them. */
    fun <T : Any> remember(setting: Setting<T>, value: T) {
        _state.update { current ->
            if (current.settings[setting] != null) current
            else current.copy(settings = current.settings.plus(setting, SettingState.Remembered(value)))
        }
    }
}
