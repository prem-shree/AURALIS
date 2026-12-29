/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

import app.auralis.device.model.AirPodsModel
import app.auralis.device.testing.SimulatedAirPods
import app.auralis.protocol.AacpPacket
import app.auralis.protocol.ControlId
import app.auralis.protocol.Opcode
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.setting.Equalizer
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import app.auralis.protocol.toHex
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Everything here runs against [SimulatedAirPods]. It validates our logic, not real hardware. */
@OptIn(ExperimentalCoroutinesApi::class)
class AacpSessionTest {

    private class Fixture(val airPods: SimulatedAirPods, val session: AacpSession, val outcome: Deferred<LinkFailure?>) {
        val state get() = session.state.value
        fun <T : Any> setting(setting: Setting<T>) = state.settings[setting]
        fun writesOf(control: ControlId) = airPods.received
            .mapNotNull { AacpPacket.parse(it) as? AacpPacket.Message }
            .filter { it.opcode == Opcode.CONTROL.code && it.payload[0].toInt() == control.code }
    }

    private fun TestScope.open(settle: Boolean = true, configure: SimulatedAirPods.() -> Unit = {}): Fixture {
        val airPods = SimulatedAirPods(backgroundScope).apply(configure)
        val session = AacpSession(airPods)
        val outcome = backgroundScope.async { session.run() }
        if (settle) advanceTimeBy(1_500)
        return Fixture(airPods, session, outcome)
    }

    // Opening

    @Test
    fun `opening a session collects what the accessory pushes`() = runTest {
        val f = open()
        assertEquals(SessionPhase.READY, f.state.phase)
        assertEquals(AirPodsModel.AIRPODS_4_ANC, f.state.model)
        assertEquals(84, f.state.battery.single { it.slot == BatterySlot.LEFT }.percent)
        assertEquals(WearState(Placement.IN_EAR, Placement.IN_EAR, 2), f.state.wear)
        assertEquals(SettingState.Confirmed(ListeningMode.NOISE_CANCELLATION), f.setting(Setting.Mode))
        assertEquals(SettingState.Confirmed(false), f.setting(Setting.ConversationAwareness))
        assertTrue(f.state.capabilities!!.isComplete)
        assertEquals(0, f.state.statistics.framesNotUnderstood)
    }

    @Test
    fun `the connect frame goes first and is sent once when answered`() = runTest {
        val f = open()
        advanceTimeBy(20_000)
        val connects = f.airPods.received.filter { it[0] == 0.toByte() }
        assertEquals(1, connects.size)
        assertEquals(f.airPods.received.first(), connects.single())
    }

    @Test
    fun `an accessory that needs a second subscription still becomes ready`() = runTest {
        val f = open(settle = false) { pushesStatus = false }
        advanceTimeBy(2_000)
        assertEquals(SessionPhase.NEGOTIATING, f.state.phase)
        f.airPods.received.clear()
        f.airPods.pushesStatus = true
        advanceTimeBy(2_000)
        assertEquals(SessionPhase.READY, f.state.phase)
        assertTrue("an accepted session is not opened twice", f.airPods.received.none { it[0] == 0.toByte() })
    }

    @Test
    fun `silence ends the session instead of waiting forever`() = runTest {
        val f = open(settle = false) {
            answersConnect = false
            pushesStatus = false
        }
        // Keys are answered by the simulator, so silence it completely.
        f.airPods.silenceKeys()
        assertEquals(LinkFailure.NO_ANSWER, f.outcome.await())
        assertFalse(f.airPods.isOpen)
        assertEquals(SessionPhase.CLOSED, f.state.phase)
    }

    @Test
    fun `a refused session is reported as such`() = runTest {
        val f = open(settle = false) {
            answersConnect = false
            pushesStatus = false
        }
        advanceTimeBy(50)
        f.airPods.push(byteArrayOf(1, 0, 4, 0, 5, 0, 1, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0))
        assertEquals(LinkFailure.REFUSED, f.outcome.await())
    }

    @Test
    fun `a channel that cannot be opened surfaces the reason`() = runTest {
        val airPods = SimulatedAirPods(backgroundScope).apply {
            opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1")
        }
        val session = AacpSession(airPods)
        val error = runCatching { session.run() }.exceptionOrNull() as TransportException
        assertEquals(LinkFailure.STACK_REJECTED, error.failure)
        assertEquals(SessionPhase.CLOSED, session.state.value.phase)
    }

    @Test
    fun `losing the accessory ends the session, closing it does so without a failure`() = runTest {
        val dropped = open()
        dropped.airPods.drop()
        assertEquals(LinkFailure.DROPPED, dropped.outcome.await())

        val closed = open()
        closed.session.close()
        assertNull(closed.outcome.await())
        assertFalse(closed.airPods.isOpen)
    }

    @Test
    fun `cancelling the session closes the channel`() = runTest {
        val f = open()
        f.outcome.cancel()
        runCurrent()
        assertFalse(f.airPods.isOpen)
    }

    // Verified settings

    @Test
    fun `a mode change is pending until the accessory confirms it`() = runTest {
        val f = open()
        f.session.request(Setting.Mode, ListeningMode.TRANSPARENCY)
        advanceTimeBy(100)
        assertEquals(SettingState.Pending(ListeningMode.TRANSPARENCY, ListeningMode.NOISE_CANCELLATION), f.setting(Setting.Mode))
        assertEquals("still the old value", ListeningMode.NOISE_CANCELLATION, f.setting(Setting.Mode)?.value)
        assertEquals("but the target is known", ListeningMode.TRANSPARENCY, f.setting(Setting.Mode).target)
        advanceTimeBy(900)
        assertEquals(SettingState.Confirmed(ListeningMode.TRANSPARENCY), f.setting(Setting.Mode))
        advanceTimeBy(10_000)
        assertEquals("no needless repetition", 1, f.writesOf(ControlId.LISTENING_MODE).size)
    }

    @Test
    fun `a refusal is retried once and then reported with the value the accessory kept`() = runTest {
        val f = open { refusedControls += ControlId.LISTENING_MODE }
        f.session.request(Setting.Mode, ListeningMode.OFF)
        advanceTimeBy(10_000)
        assertEquals(SettingState.Refused(ListeningMode.OFF, ListeningMode.NOISE_CANCELLATION), f.setting(Setting.Mode))
        assertEquals(2, f.writesOf(ControlId.LISTENING_MODE).size)
    }

    @Test
    fun `no answer is not presented as success`() = runTest {
        val f = open { silentControls += ControlId.PERSONALIZED_VOLUME }
        f.session.request(Setting.PersonalizedVolume, true)
        advanceTimeBy(10_000)
        assertEquals(SettingState.Unconfirmed(true), f.setting(Setting.PersonalizedVolume))
        assertEquals(2, f.writesOf(ControlId.PERSONALIZED_VOLUME).size)
    }

    @Test
    fun `settings that are never reported are not waited for`() = runTest {
        val f = open()
        val cycle = setOf(ListeningMode.TRANSPARENCY, ListeningMode.NOISE_CANCELLATION)
        f.session.request(Setting.ModeCycle, cycle)
        advanceTimeBy(10)
        assertEquals(SettingState.Unconfirmed(cycle), f.setting(Setting.ModeCycle))
        advanceTimeBy(10_000)
        assertEquals(1, f.writesOf(ControlId.LISTENING_MODE_CYCLE).size)
    }

    @Test
    fun `settings that are never reported wait for a listening accessory`() = runTest {
        val f = open()
        f.airPods.place(Placement.IN_CASE, Placement.IN_CASE)
        runCurrent()
        f.session.request(Setting.ModeCycle, setOf(ListeningMode.OFF, ListeningMode.ADAPTIVE))
        advanceTimeBy(5_000)
        assertEquals(0, f.writesOf(ControlId.LISTENING_MODE_CYCLE).size)
        f.airPods.place(Placement.IN_EAR, Placement.IN_CASE)
        advanceTimeBy(100)
        assertEquals(1, f.writesOf(ControlId.LISTENING_MODE_CYCLE).size)
    }

    @Test
    fun `a report naming a third mode is unusable rather than a refusal`() = runTest {
        val f = open { misreportedMode = 1 }
        f.session.request(Setting.Mode, ListeningMode.ADAPTIVE)
        advanceTimeBy(10_000)
        assertEquals(SettingState.Unconfirmed(ListeningMode.ADAPTIVE), f.setting(Setting.Mode))
        assertEquals(1, f.writesOf(ControlId.LISTENING_MODE).size)
    }

    @Test
    fun `dragging a slider ends at the last position`() = runTest {
        val f = open()
        for (level in listOf(55, 60, 65, 70)) {
            f.session.request(Setting.AdaptiveStrength, level)
            advanceTimeBy(150)
        }
        advanceTimeBy(5_000)
        assertEquals(SettingState.Confirmed(70), f.setting(Setting.AdaptiveStrength))
        assertEquals(4, f.writesOf(ControlId.ADAPTIVE_STRENGTH).size)
    }

    @Test
    fun `a late confirmation still counts`() = runTest {
        val f = open { confirmationDelayMillis = 2_600 }
        f.session.request(Setting.Mode, ListeningMode.ADAPTIVE)
        advanceTimeBy(2_700)
        assertEquals(SettingState.Confirmed(ListeningMode.ADAPTIVE), f.setting(Setting.Mode))
    }

    @Test
    fun `changes made on the stem show up immediately`() = runTest {
        val f = open()
        f.airPods.changeModeOnStem(3)
        runCurrent()
        assertEquals(SettingState.Confirmed(ListeningMode.TRANSPARENCY), f.setting(Setting.Mode))
    }

    @Test
    fun `mode changes wait until a bud is worn`() = runTest {
        val f = open()
        f.airPods.place(Placement.OUT_OF_EAR, Placement.IN_CASE)
        runCurrent()
        f.session.request(Setting.Mode, ListeningMode.ADAPTIVE)
        f.session.request(Setting.Mode, ListeningMode.TRANSPARENCY)
        advanceTimeBy(30_000)
        assertEquals(SettingState.Waiting(ListeningMode.TRANSPARENCY, ListeningMode.NOISE_CANCELLATION), f.setting(Setting.Mode))
        assertEquals(0, f.writesOf(ControlId.LISTENING_MODE).size)

        f.airPods.place(Placement.IN_EAR, Placement.IN_CASE)
        advanceTimeBy(1_000)
        assertEquals(SettingState.Confirmed(ListeningMode.TRANSPARENCY), f.setting(Setting.Mode))
        assertEquals("only the latest wish is sent", 1, f.writesOf(ControlId.LISTENING_MODE).size)
    }

    @Test
    fun `an unanswered setting is tried again once a bud is worn`() = runTest {
        val f = open()
        f.airPods.silentControls += ControlId.CONVERSATION_AWARENESS
        f.airPods.place(Placement.OUT_OF_EAR, Placement.OUT_OF_EAR)
        runCurrent()
        f.session.request(Setting.ConversationAwareness, true)
        advanceTimeBy(5_000)
        assertEquals(SettingState.Waiting(true, false), f.setting(Setting.ConversationAwareness))

        f.airPods.silentControls -= ControlId.CONVERSATION_AWARENESS
        f.airPods.place(Placement.IN_EAR, Placement.OUT_OF_EAR)
        advanceTimeBy(1_000)
        assertEquals(SettingState.Confirmed(true), f.setting(Setting.ConversationAwareness))
    }

    @Test
    fun `a report while waiting updates the known value but keeps the wish`() = runTest {
        val f = open()
        f.airPods.place(Placement.OUT_OF_EAR, Placement.OUT_OF_EAR)
        runCurrent()
        f.session.request(Setting.Mode, ListeningMode.ADAPTIVE)
        runCurrent()
        f.airPods.changeModeOnStem(3)
        runCurrent()
        assertEquals(SettingState.Waiting(ListeningMode.ADAPTIVE, ListeningMode.TRANSPARENCY), f.setting(Setting.Mode))
        f.airPods.changeModeOnStem(4)
        runCurrent()
        assertEquals(SettingState.Confirmed(ListeningMode.ADAPTIVE), f.setting(Setting.Mode))
        f.airPods.place(Placement.IN_EAR, Placement.IN_EAR)
        advanceTimeBy(3_000)
        assertEquals("the wish came true by itself", 0, f.writesOf(ControlId.LISTENING_MODE).size)
    }

    @Test
    fun `remembered values never overwrite reported ones`() = runTest {
        val f = open()
        f.session.remember(Setting.Mode, ListeningMode.OFF)
        f.session.remember(Setting.ModeCycle, setOf(ListeningMode.OFF))
        assertEquals(SettingState.Confirmed(ListeningMode.NOISE_CANCELLATION), f.setting(Setting.Mode))
        assertEquals(SettingState.Remembered(setOf(ListeningMode.OFF)), f.setting(Setting.ModeCycle))
    }

    @Test
    fun `an equalizer appears only when the firmware reports one`() = runTest {
        val f = open()
        assertNull(f.setting(Setting.Eq))
        f.airPods.pushEqualizer(enabled = true, low = 60, mid = 50, high = 40)
        runCurrent()
        assertEquals(SettingState.Confirmed(Equalizer(true, 60, 50, 40)), f.setting(Setting.Eq))
    }

    // Everything else

    @Test
    fun `renaming is sent and shown`() = runTest {
        val f = open()
        f.session.rename("Zoë’s buds")
        runCurrent()
        assertEquals("Zoë’s buds", f.airPods.name)
        assertEquals("Zoë’s buds", f.state.information?.name)
    }

    @Test
    fun `stem presses, keys and motion are events`() = runTest {
        val f = open(settle = false)
        val events = mutableListOf<SessionEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { f.session.events.toList(events) }
        advanceTimeBy(1_500)
        assertTrue(events.any { it is SessionEvent.KeysReceived })
        f.airPods.press(PressKind.DOUBLE, Side.RIGHT)
        runCurrent()
        assertEquals(SessionEvent.Pressed(StemPress(PressKind.DOUBLE, Side.RIGHT)), events.last())
    }

    @Test
    fun `head motion can be switched on and off`() = runTest {
        val f = open()
        f.session.setMotionStreaming(true)
        runCurrent()
        assertTrue(f.airPods.isStreamingMotion)
        f.session.setMotionStreaming(false)
        runCurrent()
        assertFalse(f.airPods.isStreamingMotion)
        assertTrue("falls back to the common service id", "08 10 10 02" in f.airPods.received.last().toHex())
    }

    @Test
    fun `frames that do not parse are counted, not fatal`() = runTest {
        val f = open()
        f.airPods.push(AacpPacket.encodeMessage(Opcode.BATTERY.code, byteArrayOf(3, 4)))
        f.airPods.push(AacpPacket.encodeMessage(0x7A, byteArrayOf(1)))
        f.airPods.push(byteArrayOf(9))
        runCurrent()
        assertEquals(1, f.state.statistics.framesNotUnderstood)
        assertEquals(SessionPhase.READY, f.state.phase)
    }

    @Test
    fun `run cannot be reused after it ended`() {
        assertThrows(IllegalStateException::class.java) {
            runTest {
                val f = open()
                f.session.close()
                f.outcome.await()
                f.session.run()
            }
        }
    }
}
