/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.testing

import app.auralis.device.session.AacpTransport
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.TransportException
import app.auralis.protocol.AacpPacket
import app.auralis.protocol.ControlId
import app.auralis.protocol.Opcode
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import app.auralis.protocol.message.ConversationPhase
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * A scripted AirPods 4 (ANC) for tests.
 *
 * SIMULATION. It reproduces behaviour documented by LibrePods and CAPod (what is pushed on
 * connect, how long confirmations take, which controls stay silent) but it is not evidence that
 * real hardware behaves this way. It lives in test fixtures and is never part of an APK.
 */
class SimulatedAirPods(private val scope: CoroutineScope) : AacpTransport {

    // Behaviour a test can change before or during a session.
    var opensWith: TransportException? = null
    var openDelayMillis = 40L
    var answersConnect = true
    var pushesStatus = true
    private var answersKeys = true
    var confirmationDelayMillis = 900L

    /** Controls whose writes are accepted without any report. */
    val silentControls = mutableSetOf(ControlId.LISTENING_MODE_CYCLE, ControlId.ALLOW_OFF, ControlId.RAW_GESTURES)

    /** Controls that keep their value and report it back unchanged. */
    val refusedControls = mutableSetOf<ControlId>()

    /** Reported instead of the requested mode although the mode did change. Seen on AirPods Pro 3. */
    var misreportedMode: Int? = null

    var name = "Test AirPods"
    var firmware = "81.2675000075000000.6814"
    var capabilities: List<Pair<Int, Int>> = listOf(0x12 to 1, 0x18 to 1, 0x21 to 1, 0x26 to 0)

    val controls = linkedMapOf(
        ControlId.LISTENING_MODE to intArrayOf(2, 0),
        ControlId.PERSONALIZED_VOLUME to intArrayOf(2, 0),
        ControlId.CONVERSATION_AWARENESS to intArrayOf(2, 0),
        ControlId.ADAPTIVE_STRENGTH to intArrayOf(50, 0),
        ControlId.ONE_BUD_ANC to intArrayOf(2, 0),
        ControlId.DOUBLE_CLICK_INTERVAL to intArrayOf(0, 0),
        ControlId.CLICK_HOLD_INTERVAL to intArrayOf(0, 0),
        ControlId.CLICK_HOLD_MODE to intArrayOf(1, 1),
        ControlId.CALL_CONTROLS to intArrayOf(0x00, 0x03),
        ControlId.CHIME_VOLUME to intArrayOf(80, 80),
        ControlId.MICROPHONE_MODE to intArrayOf(0, 0),
        ControlId.EAR_DETECTION to intArrayOf(1, 0),
    )

    // Observations for assertions.
    val received = mutableListOf<ByteArray>()
    var isOpen = false
        private set
    var isStreamingMotion = false
        private set

    private var outbound = Channel<ByteArray>(Channel.UNLIMITED)
    private var primary = Side.LEFT
    private var placements = mutableMapOf(Side.LEFT to Placement.IN_EAR, Side.RIGHT to Placement.IN_EAR)

    // Transport

    override suspend fun open() {
        delay(openDelayMillis)
        opensWith?.let { throw it }
        outbound = Channel(Channel.UNLIMITED)
        isOpen = true
    }

    override suspend fun send(frame: ByteArray) {
        if (!isOpen) throw TransportException(LinkFailure.DROPPED, "Simulated channel is closed")
        received += frame
        when (val packet = AacpPacket.parse(frame)) {
            is AacpPacket.Unrecognised -> if (packet.type == 0 && answersConnect) push(connectResponse)
            is AacpPacket.Message -> answer(packet)
            else -> Unit
        }
    }

    override suspend fun receive(): ByteArray? = outbound.receiveCatching().getOrNull()

    override fun close() {
        isOpen = false
        outbound.close()
    }

    // Accessory side

    private fun answer(message: AacpPacket.Message) {
        when (message.opcode) {
            Opcode.NOTIFICATION_FILTER.code -> if (pushesStatus) pushStatus()
            Opcode.KEYS_REQUEST.code -> if (answersKeys) pushMessage(Opcode.KEYS, intArrayOf(2) + key(0x01, 0x11) + key(0x04, 0x44))
            Opcode.CONTROL.code -> onControl(message.payload)
            Opcode.RENAME.code -> name = message.payload.decodeToString(3, message.payload.size)
            Opcode.SENSOR_BUS.code -> isStreamingMotion = message.payload.takeLast(4).any { it != 0.toByte() }
        }
    }

    private fun onControl(payload: ByteArray) {
        val control = ControlId.of(payload[0].toInt() and 0xFF) ?: return
        if (control !in refusedControls) controls[control] = intArrayOf(payload[1].toInt() and 0xFF, payload[2].toInt() and 0xFF)
        if (control in silentControls) return
        val reported = misreportedMode?.takeIf { control == ControlId.LISTENING_MODE }?.let { intArrayOf(it, 0) }
        scope.launch {
            delay(confirmationDelayMillis)
            pushControl(control, reported ?: controls.getValue(control))
        }
    }

    private fun pushStatus() {
        pushMessage(Opcode.INFORMATION, information())
        pushMessage(Opcode.CAPABILITIES, capabilities.fold(intArrayOf(capabilities.size)) { all, (id, value) -> all + id + value })
        pushBattery()
        pushRole()
        pushPlacements()
        controls.filterKeys { it !in silentControls }.forEach { (control, value) -> pushControl(control, value) }
    }

    private var batteries = listOf(
        Triple(BatterySlot.LEFT, 84, ChargeState.DISCHARGING),
        Triple(BatterySlot.RIGHT, 79, ChargeState.DISCHARGING),
        Triple(BatterySlot.CASE, 62, ChargeState.DISCHARGING),
    )

    fun setBattery(vararg readings: Triple<BatterySlot, Int, ChargeState>) {
        batteries = readings.toList()
        pushBattery()
    }

    private fun pushBattery() {
        val slotCode = mapOf(BatterySlot.SINGLE to 1, BatterySlot.RIGHT to 2, BatterySlot.LEFT to 4, BatterySlot.CASE to 8)
        val chargeCode = mapOf(
            ChargeState.UNKNOWN to 0, ChargeState.CHARGING to 1, ChargeState.DISCHARGING to 2,
            ChargeState.DISCONNECTED to 4, ChargeState.CHARGING_OPTIMISED to 5,
        )
        pushMessage(
            Opcode.BATTERY,
            batteries.fold(intArrayOf(batteries.size)) { all, (slot, level, charge) ->
                all + intArrayOf(slotCode.getValue(slot), 1, level, chargeCode.getValue(charge), 1)
            },
        )
    }

    /** Puts the buds somewhere. [announceRoleFirst] controls the order in which a role swap becomes visible. */
    fun place(left: Placement, right: Placement, primary: Side = this.primary, announceRoleFirst: Boolean = true) {
        placements[Side.LEFT] = left
        placements[Side.RIGHT] = right
        val swapped = primary != this.primary
        this.primary = primary
        if (swapped && announceRoleFirst) pushRole()
        pushPlacements()
        if (swapped && !announceRoleFirst) pushRole()
    }

    private fun pushRole() = pushMessage(Opcode.BUD_ROLE, intArrayOf(if (primary == Side.LEFT) 1 else 2, 0, 1, 0))

    private fun pushPlacements() {
        fun code(side: Side) = placements.getValue(side).ordinal
        pushMessage(Opcode.EAR_DETECTION, intArrayOf(code(primary), code(primary.other)))
    }

    /** The wearer changed the mode with the stem. */
    fun changeModeOnStem(code: Int) {
        controls[ControlId.LISTENING_MODE] = intArrayOf(code, 0)
        pushControl(ControlId.LISTENING_MODE, intArrayOf(code, 0))
    }

    fun press(kind: PressKind, side: Side) =
        pushMessage(Opcode.STEM_PRESS, intArrayOf(5 + kind.ordinal, if (side == Side.LEFT) 1 else 2))

    fun conversation(phase: ConversationPhase) {
        val status = when (phase) {
            ConversationPhase.STARTED -> 1
            ConversationPhase.RESUMED -> 5
            ConversationPhase.WINDING_DOWN -> 3
            ConversationPhase.ENDED -> 8
        }
        pushMessage(Opcode.CONVERSATION, intArrayOf(2, 0, 1, status))
    }

    fun pushEqualizer(enabled: Boolean, low: Int, mid: Int, high: Int) =
        pushMessage(Opcode.EQUALIZER, intArrayOf(5, 0, 1, if (enabled) 2 else 1, low, mid, high))

    /** One sensor sample, laid out like the captured ones. */
    fun pushMotion(atMillis: Long, nodRate: Float, shakeRate: Float) {
        val report = ByteBuffer.allocate(49).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(3).putShort(0).putLong(atMillis * 1_000)
            putShort(100).putShort(0).putShort(0)
            // The shake axis is 0.78 x + 0.62 y.
            putShort((shakeRate / 0.78f * 512).toInt().toShort()).putShort(0).putShort((nodRate * 512).toInt().toShort())
        }.array()
        val body = ByteArray(9) + report
        val record = byteArrayOf(0x08, 16, 0x1A, body.size.toByte()) + body
        val envelope = byteArrayOf(0x08, 1, 0x3A, record.size.toByte()) + record
        val message = byteArrayOf(0, 0, 0x10, 0, envelope.size.toByte(), 0) + envelope
        push(AacpPacket.encodeMessage(Opcode.SENSOR_BUS.code, message))
    }

    fun silenceKeys() {
        answersKeys = false
    }

    /** The accessory goes out of range or is put away. */
    fun drop() = outbound.close()

    fun push(frame: ByteArray) {
        outbound.trySend(frame)
    }

    private fun pushControl(control: ControlId, value: IntArray) =
        pushMessage(Opcode.CONTROL, intArrayOf(control.code, value[0], value.getOrElse(1) { 0 }, 0, 0))

    private fun pushMessage(opcode: Opcode, payload: IntArray) =
        push(AacpPacket.encodeMessage(opcode.code, ByteArray(payload.size) { payload[it].toByte() }))

    private fun information(): IntArray {
        val text = listOf(
            name, "A3055", "Apple Inc.", "SIMULATED0", firmware, firmware, "1.0.0",
            "com.apple.accessory.updater.app.71", "SIMLEFT", "SIMRIGHT", "8454624", "",
        ).joinToString("\u0000").encodeToByteArray()
        val length = text.size + 2
        return intArrayOf(2, length and 0xFF, length shr 8, 4, 0) + text.map { it.toInt() and 0xFF }.toIntArray()
    }

    private fun key(type: Int, fill: Int) = intArrayOf(type, 0, 16, 0) + IntArray(16) { fill }

    companion object {
        private val connectResponse = byteArrayOf(1, 0, 4, 0, 0, 0, 1, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0)

        /**
         * Angular velocity of a head moving back and forth, in rad/s, sampled at 25 Hz.
         * Used to exercise gesture recognition; not derived from a recording.
         */
        fun swing(cycles: Int, peak: Float = 2f, cycleMillis: Int = 600): List<Float> {
            val samples = cycles * cycleMillis / 40
            return List(samples) { (sin(2 * PI * it * 40 / cycleMillis) * peak).toFloat() }
        }
    }
}
