/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol.setting

import app.auralis.protocol.AacpPacket
import app.auralis.protocol.ControlId
import app.auralis.protocol.Opcode
import app.auralis.protocol.byteArrayOfInts
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.u8

/** A value the accessory reported for [setting]. */
data class SettingReport<T : Any>(val setting: Setting<T>, val value: T)

/**
 * One accessory setting and its wire format in both directions.
 *
 * There is no way to *ask* for a setting: the accessory pushes most of them when a connection
 * opens and again when they change. [isReported] marks the few that are write-only in practice, so
 * callers know that waiting for a confirmation is pointless.
 */
sealed class Setting<T : Any>(val label: String, val isReported: Boolean = true) {

    /** Complete frame that asks the accessory to adopt [value]. */
    abstract fun encode(value: T): ByteArray

    /** Null when [message] is not about this setting or carries a value we do not understand. */
    internal abstract fun decode(message: AacpPacket.Message): T?

    // Final, because a data object would otherwise replace it with its own name.
    final override fun toString(): String = label

    /** Settings that travel in a [Opcode.CONTROL] message: `id value1 value2 value3 value4`. */
    sealed class Control<T : Any>(
        val control: ControlId,
        isReported: Boolean = true,
        private val write: (T) -> IntArray,
        private val read: (value1: Int, value2: Int) -> T?,
    ) : Setting<T>(control.label, isReported) {

        final override fun encode(value: T): ByteArray {
            val payload = ByteArray(5)
            payload[0] = control.code.toByte()
            write(value).forEachIndexed { index, byte -> payload[index + 1] = byte.toByte() }
            return AacpPacket.encodeMessage(Opcode.CONTROL.code, payload)
        }

        final override fun decode(message: AacpPacket.Message): T? {
            val payload = message.payload
            if (message.opcode != Opcode.CONTROL.code || payload.size < 2 || payload.u8(0) != control.code) return null
            return read(payload.u8(1), if (payload.size > 2) payload.u8(2) else 0)
        }
    }

    /** Apple's boolean: 1 is on, 2 is off. Anything else is not a boolean and is ignored. */
    sealed class Toggle(control: ControlId, isReported: Boolean = true) : Control<Boolean>(
        control = control,
        isReported = isReported,
        write = { intArrayOf(if (it) 0x01 else 0x02) },
        read = { value, _ ->
            when (value) {
                0x01 -> true
                0x02 -> false
                else -> null
            }
        },
    )

    data object Mode : Control<ListeningMode>(
        ControlId.LISTENING_MODE,
        write = { intArrayOf(it.code) },
        read = { value, _ -> ListeningMode.of(value) },
    )

    /**
     * Balance of Adaptive Audio: 0 lets the most ambient sound in, 100 cancels the most.
     *
     * The direction comes from LibrePods' captures of Apple's own packets, where "more noise" is 0
     * and "less noise" is 100. CAPod documents the opposite, derived from LibrePods' slider rather
     * than from a capture. See docs/PROTOCOL.md.
     */
    data object AdaptiveStrength : Control<Int>(
        ControlId.ADAPTIVE_STRENGTH,
        write = { intArrayOf(it.coerceIn(0, 100)) },
        read = { value, _ -> value.takeIf { it <= 100 } },
    )

    data object ConversationAwareness : Toggle(ControlId.CONVERSATION_AWARENESS)
    data object PersonalizedVolume : Toggle(ControlId.PERSONALIZED_VOLUME)
    data object NoiseCancellationWithOneBud : Toggle(ControlId.ONE_BUD_ANC)
    data object EarDetection : Toggle(ControlId.EAR_DETECTION)
    data object SleepDetection : Toggle(ControlId.SLEEP_DETECTION)
    data object ChargeLimit : Toggle(ControlId.CHARGE_LIMIT)

    /** Never reported back by any captured model. */
    data object AllowOffMode : Toggle(ControlId.ALLOW_OFF, isReported = false)

    data object PressSpeedSetting : Control<PressSpeed>(
        ControlId.DOUBLE_CLICK_INTERVAL,
        write = { intArrayOf(it.code) },
        read = { value, _ -> PressSpeed.entries.firstOrNull { it.code == value } },
    )

    data object HoldDurationSetting : Control<HoldDuration>(
        ControlId.CLICK_HOLD_INTERVAL,
        write = { intArrayOf(it.code) },
        read = { value, _ -> HoldDuration.entries.firstOrNull { it.code == value } },
    )

    data object Microphone : Control<MicrophoneMode>(
        ControlId.MICROPHONE_MODE,
        write = { intArrayOf(it.code) },
        read = { value, _ -> MicrophoneMode.entries.firstOrNull { it.code == value } },
    )

    /** Loudness of the accessory's own chimes, in percent. */
    data object ToneVolume : Control<Int>(
        ControlId.CHIME_VOLUME,
        write = { intArrayOf(it.coerceIn(TONE_VOLUME_RANGE), TONE_VOLUME_SECOND_BYTE) },
        read = { value, _ -> value.takeIf { it <= 100 } },
    )

    /**
     * Written with sub-type 0x20. Firmware reports either 0x00 or 0x20 but silently ignores writes
     * using the 0x21 form found in older documentation.
     */
    data object Calls : Control<CallControls>(
        ControlId.CALL_CONTROLS,
        write = { intArrayOf(0x20, it.code) },
        read = { subType, value ->
            if (subType != 0x00 && subType != 0x20) null else CallControls.entries.firstOrNull { it.code == value }
        },
    )

    /** Right bud first, then left. */
    data object PressAndHold : Control<HoldAssignment>(
        ControlId.CLICK_HOLD_MODE,
        write = { intArrayOf(it.right.code, it.left.code) },
        read = { right, left ->
            val rightAction = HoldAction.of(right)
            val leftAction = HoldAction.of(left)
            if (rightAction == null || leftAction == null) null else HoldAssignment(leftAction, rightAction)
        },
    )

    /** Modes the accessory steps through on press-and-hold. Never reported back. */
    data object ModeCycle : Control<Set<ListeningMode>>(
        ControlId.LISTENING_MODE_CYCLE,
        isReported = false,
        write = { modes -> intArrayOf(modes.fold(0) { mask, mode -> mask or mode.cycleBit }) },
        read = { mask, _ -> ListeningMode.entries.filterTo(linkedSetOf()) { mask and it.cycleBit != 0 } },
    )

    /** Presses the host wants to handle itself; the accessory stops acting on them. */
    data object RawGestures : Control<Set<PressKind>>(
        ControlId.RAW_GESTURES,
        isReported = false,
        write = { kinds -> intArrayOf(kinds.fold(0) { mask, kind -> mask or kind.claimBit }) },
        read = { mask, _ -> PressKind.entries.filterTo(linkedSetOf()) { mask and it.claimBit != 0 } },
    )

    /** Only exists on firmware that reports it; older firmware ignores the write. */
    data object Eq : Setting<Equalizer>("Equalizer") {
        override fun encode(value: Equalizer): ByteArray = AacpPacket.encodeMessage(
            Opcode.EQUALIZER.code,
            // Length, sub-type, then a state byte that is *inverted* relative to Apple's booleans.
            byteArrayOfInts(0x05, 0x00, 0x01, if (value.enabled) 0x02 else 0x01, value.low, value.mid, value.high),
        )

        override fun decode(message: AacpPacket.Message): Equalizer? {
            val payload = message.payload
            if (message.opcode != Opcode.EQUALIZER.code || payload.size < 7) return null
            val enabled = when (payload.u8(3)) {
                0x01 -> false
                0x02 -> true
                else -> return null
            }
            val bands = (4..6).map(payload::u8)
            if (bands.any { it > 100 }) return null
            return Equalizer(enabled, bands[0], bands[1], bands[2])
        }
    }

    companion object {
        /** Below roughly 15 % the chimes become inaudible; Apple's slider stops there too. */
        val TONE_VOLUME_RANGE = 15..100

        /** Constant second byte seen in every capture. */
        private const val TONE_VOLUME_SECOND_BYTE = 0x50

        /** Lazy because the entries are nested objects that need this class to be initialised. */
        val all: List<Setting<*>> by lazy {
            listOf(
                Mode, AdaptiveStrength, ConversationAwareness, PersonalizedVolume, NoiseCancellationWithOneBud,
                EarDetection, SleepDetection, ChargeLimit, AllowOffMode, PressSpeedSetting, HoldDurationSetting,
                Microphone, ToneVolume, Calls, PressAndHold, ModeCycle, RawGestures, Eq,
            )
        }

        fun decode(message: AacpPacket.Message): SettingReport<*>? = all.firstNotNullOfOrNull { it.report(message) }

        private fun <T : Any> Setting<T>.report(message: AacpPacket.Message): SettingReport<T>? =
            decode(message)?.let { SettingReport(this, it) }
    }
}
