/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

import app.auralis.protocol.message.PressKind
import app.auralis.protocol.setting.CallControls
import app.auralis.protocol.setting.Equalizer
import app.auralis.protocol.setting.HoldAction
import app.auralis.protocol.setting.HoldAssignment
import app.auralis.protocol.setting.HoldDuration
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.MicrophoneMode
import app.auralis.protocol.setting.PressSpeed
import app.auralis.protocol.setting.Setting
import app.auralis.protocol.setting.SettingReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SettingTest {

    private fun decode(hex: String): SettingReport<*>? = Setting.decode(message(hex))

    @Test
    fun `listening modes use the codes AirPods echo back`() {
        val expected = mapOf(
            ListeningMode.OFF to "04 00 04 00 09 00 0D 01 00 00 00",
            ListeningMode.NOISE_CANCELLATION to "04 00 04 00 09 00 0D 02 00 00 00",
            ListeningMode.TRANSPARENCY to "04 00 04 00 09 00 0D 03 00 00 00",
            ListeningMode.ADAPTIVE to "04 00 04 00 09 00 0D 04 00 00 00",
        )
        for ((mode, frame) in expected) {
            assertEquals(frame, Setting.Mode.encode(mode).toHex())
            assertEquals(SettingReport(Setting.Mode, mode), decode(frame))
        }
        assertNull(decode("04 00 04 00 09 00 0D 05 00 00 00"))
    }

    @Test
    fun `settings pushed by a real accessory on connect`() {
        assertEquals(SettingReport(Setting.HoldDurationSetting, HoldDuration.DEFAULT), decode("04 00 04 00 09 00 18 00 00 00 00"))
        assertEquals(SettingReport(Setting.PressSpeedSetting, PressSpeed.DEFAULT), decode("04 00 04 00 09 00 17 00 00 00 00"))
        assertEquals(SettingReport(Setting.ToneVolume, 80), decode("04 00 04 00 09 00 1F 50 50 00 00"))
        assertEquals(SettingReport(Setting.Calls, CallControls.PRESS_ONCE_TO_MUTE), decode("04 00 04 00 09 00 24 00 03 00 00"))
        assertEquals(SettingReport(Setting.ConversationAwareness, true), decode("04 00 04 00 09 00 28 01 00 00 00"))
        assertEquals(SettingReport(Setting.PersonalizedVolume, false), decode("04 00 04 00 09 00 26 02 00 00 00"))
        assertEquals(SettingReport(Setting.AdaptiveStrength, 50), decode("04 00 04 00 09 00 2E 32 00 00 00"))
        assertEquals(SettingReport(Setting.NoiseCancellationWithOneBud, false), decode("04 00 04 00 09 00 1B 02 00 00 00"))
        assertEquals(SettingReport(Setting.ChargeLimit, true), decode("04 00 04 00 09 00 3B 01 00 00 00"))
    }

    @Test
    fun `a value that is not a boolean is not coerced into one`() {
        assertNull(decode("04 00 04 00 09 00 28 00 00 00 00"))
        assertNull(decode("04 00 04 00 09 00 28 03 00 00 00"))
    }

    @Test
    fun `call controls are written in the form firmware accepts`() {
        assertEquals("04 00 04 00 09 00 24 20 03 00 00", Setting.Calls.encode(CallControls.PRESS_ONCE_TO_MUTE).toHex())
        assertEquals("04 00 04 00 09 00 24 20 02 00 00", Setting.Calls.encode(CallControls.PRESS_ONCE_TO_HANG_UP).toHex())
        assertNull("0x21 is a documentation artefact", decode("04 00 04 00 09 00 24 21 23 02 00"))
    }

    @Test
    fun `press and hold lists the right bud first`() {
        val value = HoldAssignment(left = HoldAction.VOICE_ASSISTANT, right = HoldAction.LISTENING_MODE)
        assertEquals("04 00 04 00 09 00 16 01 05 00 00", Setting.PressAndHold.encode(value).toHex())
        assertEquals(SettingReport(Setting.PressAndHold, value), decode("04 00 04 00 09 00 16 01 05 00 00"))
    }

    @Test
    fun `mode cycle is a bit mask that differs from the mode codes`() {
        val modes = setOf(ListeningMode.OFF, ListeningMode.TRANSPARENCY, ListeningMode.ADAPTIVE)
        assertEquals("04 00 04 00 09 00 1A 0D 00 00 00", Setting.ModeCycle.encode(modes).toHex())
        assertEquals(SettingReport(Setting.ModeCycle, modes), decode("04 00 04 00 09 00 1A 0D 00 00 00"))
    }

    @Test
    fun `raw gestures claim presses by bit`() {
        assertEquals("04 00 04 00 09 00 39 09 00 00 00", Setting.RawGestures.encode(setOf(PressKind.SINGLE, PressKind.HOLD)).toHex())
        assertEquals("04 00 04 00 09 00 39 00 00 00 00", Setting.RawGestures.encode(emptySet()).toHex())
    }

    @Test
    fun `slider values are clamped before they are sent`() {
        assertEquals("04 00 04 00 09 00 2E 64 00 00 00", Setting.AdaptiveStrength.encode(140).toHex())
        assertEquals("04 00 04 00 09 00 2E 00 00 00 00", Setting.AdaptiveStrength.encode(-3).toHex())
        assertEquals("04 00 04 00 09 00 1F 0F 50 00 00", Setting.ToneVolume.encode(0).toHex())
    }

    @Test
    fun `equalizer uses its own opcode and an inverted state byte`() {
        val eq = Equalizer(enabled = true, low = 65, mid = 50, high = 70)
        assertEquals("04 00 04 00 63 00 05 00 01 02 41 32 46", Setting.Eq.encode(eq).toHex())
        assertEquals(SettingReport(Setting.Eq, eq), decode("04 00 04 00 63 00 05 00 01 02 41 32 46"))
        assertEquals(SettingReport(Setting.Eq, Equalizer.NEUTRAL), decode("04 00 04 00 63 00 05 00 01 01 32 32 32"))
        assertNull(decode("04 00 04 00 63 00 05 00 01 02 FF 32 46"))
        assertThrows(IllegalArgumentException::class.java) { Equalizer(true, 101, 0, 0) }
    }

    @Test
    fun `every setting round trips through its own wire format`() {
        fun <T : Any> check(setting: Setting<T>, vararg values: T) = values.forEach {
            assertEquals(SettingReport(setting, it), decode(setting.encode(it).toHex()))
        }
        check(Setting.Mode, *ListeningMode.entries.toTypedArray())
        check(Setting.Microphone, *MicrophoneMode.entries.toTypedArray())
        check(Setting.PressSpeedSetting, *PressSpeed.entries.toTypedArray())
        check(Setting.HoldDurationSetting, *HoldDuration.entries.toTypedArray())
        check(Setting.Calls, *CallControls.entries.toTypedArray())
        check(Setting.AdaptiveStrength, 0, 37, 100)
        check(Setting.ToneVolume, 15, 100)
        check(Setting.ModeCycle, emptySet(), ListeningMode.entries.toSet())
        check(Setting.RawGestures, emptySet(), PressKind.entries.toSet())
        listOf(
            Setting.ConversationAwareness, Setting.PersonalizedVolume, Setting.NoiseCancellationWithOneBud,
            Setting.EarDetection, Setting.SleepDetection, Setting.ChargeLimit, Setting.AllowOffMode,
        ).forEach { check(it, true, false) }
    }

    @Test
    fun `no two settings answer to the same frame`() {
        val controls = Setting.all.filterIsInstance<Setting.Control<*>>().map { it.control }
        assertEquals(controls.size, controls.toSet().size)
    }

    @Test
    fun `controls we do not model are ignored`() {
        assertNull(decode("04 00 04 00 09 00 7F 01 00 00 00"))
        assertNull(decode("04 00 04 00 09 00"))
        assertNull(decode(Captures.Pro3.STREAM_STATE))
    }
}
