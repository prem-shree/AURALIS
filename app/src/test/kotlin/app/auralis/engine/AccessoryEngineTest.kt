/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.engine

import android.app.KeyguardManager
import androidx.core.content.getSystemService
import app.auralis.SimulatedCase
import app.auralis.TestApplication
import app.auralis.bluetooth.scan.Broadcast
import app.auralis.bluetooth.scan.ScanPace
import app.auralis.data.AppSettings
import app.auralis.data.ThemeChoice
import app.auralis.device.automation.PressAction
import app.auralis.device.automation.PressAssignments
import app.auralis.device.battery.BatterySource
import app.auralis.device.encounter.Encounter
import app.auralis.device.encounter.EncounterCause
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.model.AirPodsModel
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.SettingState
import app.auralis.device.session.TransportException
import app.auralis.device.testing.SimulatedAirPods
import app.auralis.moveLid
import app.auralis.protocol.AacpPacket
import app.auralis.protocol.ControlId
import app.auralis.protocol.Opcode
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The whole engine with storage and automations, against a simulated accessory. */
@RunWith(RobolectricTestRunner::class)
class AccessoryEngineTest {
    private val app = TestApplication.current
    private val engine = app.graph.engine
    private val state get() = engine.state.value

    private fun SimulatedAirPods.writes(control: ControlId) = received
        .mapNotNull { AacpPacket.parse(it) as? AacpPacket.Message }
        .filter { it.opcode == Opcode.CONTROL.code && it.payload[0].toInt() == control.code }
        .map { it.payload[1].toInt() }

    private fun <T> stored(read: suspend () -> T): T {
        var result: Result<T>? = null
        app.graph.scope.launch { result = runCatching { read() } }
        app.advance()
        return result!!.getOrThrow()
    }

    @Test
    fun `without a chosen accessory nothing is opened`() {
        app.surroundings.presence.value = Presence.HERE
        app.advance(10_000)
        assertEquals(LinkState.Idle(Presence.NOT_CHOSEN), state.link)
    }

    @Test
    fun `from connecting to a confirmed mode change`() {
        app.connectAccessory()
        assertTrue(state.isReady)
        assertEquals(AirPodsModel.AIRPODS_4_ANC, state.model)
        assertEquals(84, state.battery.left!!.percent)
        engine.request(Setting.Mode, ListeningMode.TRANSPARENCY)
        app.advance(100)
        assertTrue(state.mode is SettingState.Pending)
        app.advance(1_000)
        assertEquals(SettingState.Confirmed(ListeningMode.TRANSPARENCY), state.mode)
    }

    @Test
    fun `what was learned survives the connection`() {
        val airPods = app.connectAccessory()
        app.advance(6_000)
        app.surroundings.presence.value = Presence.AWAY
        app.advance()
        assertNull(state.session)
        assertEquals(airPods.firmware, state.firmware)
        assertEquals(84, state.battery.left!!.percent)
        assertFalse("but it is history now", state.battery.left!!.isCurrent)
        assertEquals(84, stored { app.graph.accessories.lastBattery.first() }.left!!.percent)
        assertNotNull(stored { app.graph.accessories.keys.first() }?.identityKey)
        assertNotNull(stored { app.graph.accessories.workedOnBuild.first() })
    }

    @Test
    fun `forgetting leaves nothing behind`() {
        app.connectAccessory()
        app.advance(6_000)
        engine.forget()
        app.advance()
        assertNull(stored { app.graph.accessories.chosen.first() })
        assertNull(stored { app.graph.accessories.keys.first() })
        assertTrue(stored { app.graph.accessories.lastBattery.first() }.isEmpty)
        assertTrue(state.battery.isEmpty)
    }

    @Test
    fun `the cycle set from this phone is remembered, because the accessory never tells`() {
        val airPods = app.connectAccessory()
        engine.request(Setting.ModeCycle, setOf(ListeningMode.OFF, ListeningMode.ADAPTIVE))
        app.advance(100)
        assertEquals(listOf(0x09), airPods.writes(ControlId.LISTENING_MODE_CYCLE))
        app.surroundings.presence.value = Presence.AWAY
        app.advance()
        app.surroundings.presence.value = Presence.HERE
        app.advance(3_000)
        assertEquals(SettingState.Remembered(setOf(ListeningMode.OFF, ListeningMode.ADAPTIVE)), state.settings[Setting.ModeCycle])
        engine.nextMode()
        app.advance(1_000)
        assertEquals("cancellation is outside the cycle, so it wraps", ListeningMode.OFF, state.mode?.value)
    }

    @Test
    fun `presses are claimed only once customised, and imitated on the other stem`() {
        val plain = app.connectAccessory()
        assertTrue(plain.writes(ControlId.RAW_GESTURES).isEmpty())

        val presses = PressAssignments().with(PressKind.HOLD, Side.LEFT, PressAction.NOTHING)
        engine.updateSettings { it.copy(presses = presses, hasCustomisedPresses = true) }
        app.advance(100)
        assertEquals(listOf(0x08), plain.writes(ControlId.RAW_GESTURES))

        plain.press(PressKind.HOLD, Side.LEFT)
        app.advance(1_500)
        assertEquals(ListeningMode.NOISE_CANCELLATION, state.mode?.value)
        plain.press(PressKind.HOLD, Side.RIGHT)
        app.advance(1_500)
        assertEquals("the right stem still cycles", ListeningMode.TRANSPARENCY, state.mode?.value)

        engine.updateSettings { it.copy(presses = PressAssignments()) }
        app.advance(100)
        assertEquals("and the claim is given back", listOf(0x08, 0x00), plain.writes(ControlId.RAW_GESTURES))
    }

    @Test
    fun `renaming reaches the accessory, the system and storage`() {
        val airPods = app.connectAccessory()
        engine.rename("Zoë’s buds")
        app.advance(100)
        assertEquals("Zoë’s buds", airPods.name)
        assertEquals("Zoë’s buds", app.surroundings.systemName)
        assertEquals("Zoë’s buds", state.name)
        assertEquals("Zoë’s buds", stored { app.graph.accessories.chosen.first() }!!.name)
    }

    // Phones without a control channel

    private val advert = byteArrayOf(0x07, 25, 0x01, 0x1B, 0x20, 0x2B, 0x78, 0x06, 0, 0, 0x05) + ByteArray(16)

    private fun broadcast() {
        app.surroundings.broadcasts.tryEmit(Broadcast("5A:00:00:00:00:01", -45, advert, at = 0))
        app.advance()
    }

    private fun connectBlocked() {
        app.connectAccessory { opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1") }
        app.advance(60_000)
    }

    @Test
    fun `where the channel is blocked, broadcasts still give battery and wearing`() {
        connectBlocked()
        assertEquals(LinkState.Blocked(LinkFailure.STACK_REJECTED), state.link)
        assertEquals("scanning continues in the background", 1, app.surroundings.activeScans)
        broadcast()
        assertEquals(80, state.battery.left!!.percent)
        assertEquals(BatterySource.BROADCAST_ROUNDED, state.battery.left!!.source)
        assertEquals(2, state.wear?.budsInEar)
        app.advance(120_000)
        assertFalse(state.isNearby)
        assertNull("old news about wearing is dropped", state.wear)
    }

    @Test
    fun `requests without a channel change nothing`() {
        connectBlocked()
        engine.request(Setting.Mode, ListeningMode.ADAPTIVE)
        engine.nextMode()
        engine.rename("Name")
        app.advance(1_000)
        assertNull(state.mode)
        assertNull(app.surroundings.systemName)
    }

    @Test
    fun `scanning stops when nobody needs it`() {
        app.connectAccessory()
        app.advance(6_000)
        assertEquals("the channel delivers everything", 0, app.surroundings.activeScans)
        engine.watch()
        app.advance(100)
        assertEquals(ScanPace.WATCHED, app.surroundings.scans.last())
        engine.unwatch()
        app.advance(1_000)
        engine.watch()
        app.advance(1_000)
        assertEquals("a quick return does not restart the scan", 1, app.surroundings.scans.size)
        engine.unwatch()
        app.advance(6_000)
        assertEquals(0, app.surroundings.activeScans)
    }

    // The case

    private val encounters = mutableListOf<Encounter>()

    /**
     * Chosen, set up and out of reach, with somebody looking at the screen, so that scanning is on.
     * The phone counts as locked, which keeps the popup from dealing with the encounters.
     */
    private fun awaitCase(modelNumber: String? = null) {
        shadowOf(app.getSystemService<KeyguardManager>()).setKeyguardLocked(true)
        app.graph.scope.launch { engine.encounters.toList(encounters) }
        engine.updateSettings { it.copy(hasFinishedSetup = true) }
        engine.choose(TestApplication.ADDRESS, "Test AirPods")
        if (modelNumber != null) stored { app.graph.accessories.learn("Test AirPods", modelNumber, null) }
        engine.watch()
        app.advance(60_000)
    }

    @Test
    fun `an opened case is offered until it is settled, and again after it was closed`() {
        awaitCase()
        app.moveLid(isOpen = true)
        app.advance(500)
        app.moveLid(isOpen = true)
        assertEquals(EncounterCause.LID_OPENED, encounters.first().cause)
        assertEquals("the same one twice", 1, encounters.map { it.id }.toSet().size)
        assertEquals(2, encounters.size)
        assertEquals(LidState.OPEN, state.lid)
        assertNotNull(engine.opening.value)

        engine.settle(encounters.first())
        repeat(5) {
            app.advance(2_000)
            app.moveLid(isOpen = true)
        }
        assertEquals(2, encounters.size)

        app.advance(1_000)
        app.moveLid(isOpen = false)
        assertEquals(LidState.CLOSED, state.lid)
        assertNull(engine.opening.value)
        app.advance(1_000)
        app.moveLid(isOpen = true)
        assertEquals("a new one", 2, encounters.map { it.id }.toSet().size)
    }

    @Test
    fun `levels in the popup are those of the broadcast`() {
        awaitCase()
        app.moveLid(isOpen = true)
        assertEquals(listOf(90, 80, 60), with(state.battery) { listOf(left, right, case).map { it!!.percent } })
        assertEquals(Placement.IN_CASE, state.wear?.left)
    }

    @Test
    fun `a case of another model is somebody else's`() {
        awaitCase(modelNumber = "A3055")
        app.moveLid(isOpen = true, modelId = AirPodsModel.AIRPODS_PRO_2.broadcastId)
        assertTrue(encounters.isEmpty())
        app.moveLid(isOpen = true)
        assertEquals(1, encounters.size)
        assertFalse("without keys it stays a guess", encounters.single().isVerified)
    }

    @Test
    fun `headphones have no lid that could be opened`() {
        awaitCase()
        app.moveLid(isOpen = true, modelId = AirPodsModel.AIRPODS_MAX_USB_C.broadcastId)
        assertTrue(encounters.isEmpty())
        stored { app.graph.accessories.learn("Test AirPods", "A3184", null) }
        app.advance(4_000)
        assertNull("and nothing to wait for", app.surroundings.caseWaits.last())
    }

    @Test
    fun `once the keys are known, only the user's own case counts`() {
        app.connectAccessory()
        app.advance(6_000)
        app.surroundings.presence.value = Presence.AWAY
        app.advance(60_000)
        awaitCase()
        app.moveLid(isOpen = true)
        assertTrue("same model, right next to the phone, but not signed", encounters.isEmpty())
        app.surroundings.broadcasts.tryEmit(SimulatedCase.broadcast(isOpen = true, address = SimulatedCase.signedAddress(ByteArray(16) { 0x11 })))
        app.advance()
        assertTrue(encounters.single().isVerified)
    }

    @Test
    fun `putting the buds back does not count as opening the case`() {
        app.graph.scope.launch { engine.encounters.toList(encounters) }
        app.connectAccessory { silenceKeys() }
        app.advance(600_000)
        encounters.clear()
        engine.watch()
        app.advance(6_000)
        app.moveLid(isOpen = true)
        assertEquals(LidState.OPEN, state.lid)
        assertTrue(encounters.isEmpty())
    }

    @Test
    fun `an arrival nobody saw coming is an encounter without a claim about the case`() {
        awaitCase()
        app.surroundings.presence.value = Presence.HERE
        app.advance(3_000)
        assertEquals(listOf(EncounterCause.CONNECTED), encounters.map { it.cause })
        assertNull(engine.opening.value)
    }

    private fun connectRightAfterTheStart(startedBy: String) {
        app.graph.scope.launch { engine.encounters.toList(encounters) }
        shadowOf(app.getSystemService<KeyguardManager>()).setKeyguardLocked(true)
        engine.updateSettings { it.copy(hasFinishedSetup = true) }
        engine.choose(TestApplication.ADDRESS, "Test AirPods")
        app.advance(100)
        engine.onDeviceConnected(startedBy)
        app.advance(500)
        app.surroundings.presence.value = Presence.HERE
        app.advance(3_000)
    }

    @Test
    fun `a connection that started the app is an arrival`() {
        connectRightAfterTheStart(startedBy = TestApplication.ADDRESS.lowercase())
        assertEquals(listOf(EncounterCause.CONNECTED), encounters.map { it.cause })
    }

    @Test
    fun `an accessory that was connected before the app started is none`() {
        connectRightAfterTheStart(startedBy = "66:77:88:99:AA:BB")
        assertTrue("a watch connected, not the AirPods", encounters.isEmpty())
    }

    @Test
    fun `Android waits for the case exactly while the accessory is away and the popup is wanted`() {
        val waits = app.surroundings.caseWaits
        awaitCase()
        assertEquals("any model, as long as nothing is known", CaseWait(modelId = null), waits.last())
        app.surroundings.presence.value = Presence.HERE
        app.advance(4_000)
        assertNull("connected", waits.last())
        app.surroundings.presence.value = Presence.AWAY
        app.advance(4_000)
        assertEquals("the channel told the model", CaseWait(AirPodsModel.AIRPODS_4_ANC.broadcastId), waits.last())
        engine.updateSettings { it.copy(showsPopup = false) }
        app.advance(4_000)
        assertNull("switched off", waits.last())
        engine.updateSettings { it.copy(showsPopup = true) }
        app.surroundings.presence.value = Presence.BLUETOOTH_OFF
        app.advance(4_000)
        assertNull("no Bluetooth", waits.last())
    }

    @Test
    fun `flickering presence does not restart the background scan`() {
        awaitCase()
        val before = app.surroundings.caseWaits.size
        repeat(6) {
            app.surroundings.presence.value = if (it % 2 == 0) Presence.HERE else Presence.AWAY
            app.advance(300)
        }
        app.advance(5_000)
        assertTrue(app.surroundings.caseWaits.size - before <= 1)
    }

    @Test
    fun `a hit of the background scan arrives like any other broadcast`() {
        app.graph.scope.launch { engine.encounters.toList(encounters) }
        engine.updateSettings { it.copy(hasFinishedSetup = true) }
        engine.choose(TestApplication.ADDRESS, "Test AirPods")
        app.advance(10_000)
        assertEquals("nobody is looking", 0, app.surroundings.activeScans)
        stored { engine.onBackgroundBroadcasts(List(3) { SimulatedCase.broadcast(isOpen = true) }) }
        assertEquals(1, encounters.map { it.id }.toSet().size)
        assertNotNull("remembered in case the process ends", stored { app.graph.accessories.lidOpenAt.first() })
        app.advance(60_000)
        assertNull(stored { app.graph.accessories.lidOpenAt.first() })
    }

    @Test
    fun `where the channel never opens, the model to wait for is learned from broadcasts`() {
        connectBlocked()
        repeat(20) {
            broadcast()
            app.advance(5_000)
        }
        val chosen = stored { app.graph.accessories.chosen.first() }!!
        assertEquals(AirPodsModel.AIRPODS_4_ANC, chosen.caseModel)
        assertNull("but it is not taken for certain", chosen.model)
        app.surroundings.presence.value = Presence.AWAY
        app.advance(4_000)
        assertEquals(CaseWait(AirPodsModel.AIRPODS_4_ANC.broadcastId), app.surroundings.caseWaits.last())
    }

    // Connecting audio

    @Test
    fun `connecting on request reports its progress and success`() {
        app.connectAccessory()
        engine.disconnect()
        app.advance(100)
        assertFalse(state.isConnected)
        engine.connect()
        app.advance(100)
        assertEquals(ConnectAttempt.ASKING, state.connecting)
        app.advance(4_000)
        assertTrue(state.isReady)
        assertEquals(ConnectAttempt.NONE, state.connecting)
    }

    @Test
    fun `an accessory that does not answer is reported, not assumed connected`() {
        app.connectAccessory()
        engine.disconnect()
        app.advance(100)
        app.surroundings.answersConnect = false
        engine.connect()
        app.advance(20_000)
        assertEquals(ConnectAttempt.NOT_REACHED, state.connecting)
        app.surroundings.acceptsConnect = false
        engine.connect()
        app.advance(20_000)
        assertEquals(ConnectAttempt.NOT_ALLOWED, state.connecting)
    }

    // Motion

    @Test
    fun `practising runs the sensor exactly as long as the screen is open`() {
        val airPods = app.connectAccessory()
        engine.startPractice()
        app.advance(100)
        assertTrue(airPods.isStreamingMotion)
        assertNotNull(engine.practice.value)
        engine.stopPractice()
        app.advance(100)
        assertFalse(airPods.isStreamingMotion)
        assertNull(engine.practice.value)
    }

    @Test
    fun `charging and a closed case are followed`() {
        val airPods = app.connectAccessory()
        airPods.place(Placement.IN_CASE, Placement.IN_CASE)
        airPods.setBattery(
            Triple(BatterySlot.LEFT, 85, ChargeState.CHARGING),
            Triple(BatterySlot.RIGHT, 80, ChargeState.CHARGING),
            Triple(BatterySlot.CASE, 0, ChargeState.DISCONNECTED),
        )
        app.advance()
        assertTrue(state.battery.left!!.isCharging)
        assertEquals("never zero because it is out of reach", 62, state.battery.case!!.percent)
        assertFalse(state.battery.case!!.isCurrent)
    }

    @Test
    fun `settings survive a restart of the store`() {
        val wanted = AppSettings(
            theme = ThemeChoice.DARK,
            presses = PressAssignments().with(PressKind.DOUBLE, Side.RIGHT, PressAction.VOLUME_DOWN),
            hasCustomisedPresses = true,
            modeCycle = setOf(ListeningMode.OFF, ListeningMode.TRANSPARENCY),
            hasHaptics = false,
            showsPopup = false,
            showsPopupOnConnection = false,
            hasFinishedSetup = true,
        )
        engine.updateSettings { wanted }
        app.advance()
        assertEquals(wanted, stored { app.graph.settings.settings.first() })
    }
}
