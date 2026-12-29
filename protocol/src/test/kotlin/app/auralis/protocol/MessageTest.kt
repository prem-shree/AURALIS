/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

import app.auralis.protocol.message.AudioSourceKind
import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.BatteryReport
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.BudRole
import app.auralis.protocol.message.Capability
import app.auralis.protocol.message.CapabilityReport
import app.auralis.protocol.message.ChargeState
import app.auralis.protocol.message.ConnectedHosts
import app.auralis.protocol.message.ConversationPhase
import app.auralis.protocol.message.DeviceInformation
import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.message.Side
import app.auralis.protocol.message.StemPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageTest {

    // Battery

    @Test
    fun `battery - buds charging in the case`() {
        assertEquals(
            listOf(
                BatteryReading(BatterySlot.LEFT, 80, ChargeState.CHARGING_OPTIMISED),
                BatteryReading(BatterySlot.RIGHT, 79, ChargeState.CHARGING_OPTIMISED),
                BatteryReading(BatterySlot.CASE, 48, ChargeState.CHARGING),
            ),
            BatteryReport.parse(message(Captures.Pro3.BATTERY_IN_CASE).payload),
        )
    }

    @Test
    fun `battery - a case that is out of reach has no level instead of zero percent`() {
        val case = BatteryReport.parse(message(Captures.Pro3.BATTERY_OUT_OF_CASE).payload)!!.single { it.slot == BatterySlot.CASE }
        assertNull(case.percent)
        assertEquals(ChargeState.DISCONNECTED, case.charge)
    }

    @Test
    fun `battery - placeholder levels are dropped`() {
        val readings = BatteryReport.parse(hexToBytes("02 04 01 7F 02 01 02 01 FF 02 01"))!!
        assertTrue(readings.all { it.percent == null })
    }

    @Test
    fun `battery - a genuine zero is kept`() {
        assertEquals(0, BatteryReport.parse(hexToBytes("01 04 01 00 02 01"))!!.single().percent)
    }

    @Test
    fun `battery - truncated and unknown entries do not hide the valid ones`() {
        val readings = BatteryReport.parse(hexToBytes("03 04 01 64 02 01 40 01 10 02 01 08 01"))!!
        assertEquals(listOf(BatterySlot.LEFT), readings.map { it.slot })
    }

    @Test
    fun `battery - nothing usable is null`() {
        assertNull(BatteryReport.parse(ByteArray(0)))
        assertNull(BatteryReport.parse(hexToBytes("00")))
        assertNull(BatteryReport.parse(hexToBytes("03 04 01")))
    }

    // Wear state

    @Test
    fun `ear frame reports roles`() {
        assertEquals(EarFrame(Placement.IN_EAR, Placement.IN_CASE), EarFrame.parse(hexToBytes("00 02")))
        assertEquals(EarFrame(Placement.OUT_OF_EAR, Placement.DISCONNECTED), EarFrame.parse(hexToBytes("01 03")))
        assertNull(EarFrame.parse(hexToBytes("00")))
    }

    @Test
    fun `a mirrored ear frame is a role swap, a symmetric one is not`() {
        val before = EarFrame(Placement.IN_EAR, Placement.OUT_OF_EAR)
        assertTrue(EarFrame(Placement.OUT_OF_EAR, Placement.IN_EAR).isMirrorOf(before))
        assertFalse(before.isMirrorOf(before))
        val both = EarFrame(Placement.IN_EAR, Placement.IN_EAR)
        assertFalse(both.isMirrorOf(both))
    }

    @Test
    fun `bud role names the primary side`() {
        assertEquals(Side.LEFT, BudRole.parse(hexToBytes("01 00 01 01")))
        assertEquals(Side.RIGHT, BudRole.parse(hexToBytes("02 00 01 00")))
        assertNull(BudRole.parse(hexToBytes("03 00 01 00")))
        assertNull(BudRole.parse(hexToBytes("01 05 01 00")))
    }

    // Identity

    @Test
    fun `device information from Pro 3`() {
        val info = DeviceInformation.parse(message(Captures.Pro3.INFORMATION).payload)!!
        assertEquals("AirPods Pro 3", info.name)
        assertEquals("A3064", info.modelNumber)
        assertEquals("Apple Inc.", info.manufacturer)
        assertEquals("FYL97303T9", info.serialNumber)
        assertEquals("81.2675000075000000.6503", info.firmware)
        assertNull("identical pending firmware means no update is waiting", info.pendingFirmware)
        assertEquals("1.0.0", info.hardwareRevision)
        assertEquals("GMPHNZ16P5Z0000UHZ", info.leftSerialNumber)
        assertEquals("GMVHNX15UED0000UHY", info.rightSerialNumber)
        assertEquals("8454624", info.build)
    }

    @Test
    fun `device information from the LibrePods documentation`() {
        val info = DeviceInformation.parse(message(Captures.Docs.INFORMATION_PRO_2).payload)!!
        assertEquals("AirPods Pro", info.name)
        assertEquals("A3048", info.modelNumber)
        assertEquals("6357536", info.build)
    }

    @Test
    fun `device information keeps names that start outside ASCII`() {
        val text = "Élodie’s AirPods\u0000A3055\u0000Apple Inc.\u0000SERIAL\u00007A1\u00007A2\u0000".encodeToByteArray()
        val header = byteArrayOf(0x02, (text.size + 2).toByte(), 0x00, 0x04, 0x00)
        val info = DeviceInformation.parse(header + text)!!
        assertEquals("Élodie’s AirPods", info.name)
        assertEquals("A3055", info.modelNumber)
        assertEquals("7A2", info.pendingFirmware)
    }

    @Test
    fun `device information without a model number is rejected`() {
        assertNull(DeviceInformation.parse("no such field\u0000here\u0000".encodeToByteArray()))
        assertNull(DeviceInformation.parse(ByteArray(0)))
    }

    @Test
    fun `personal data does not leak through toString`() {
        val info = DeviceInformation.parse(message(Captures.Pro3.INFORMATION).payload)!!.toString()
        listOf("AirPods Pro 3", "FYL97303T9", "GMPHNZ16P5Z0000UHZ").forEach { assertFalse(it in info) }
        val keys = ProximityKeys.parse(message(Captures.Pro3.KEYS).payload)!!.toString()
        assertFalse(keys.contains("7C", ignoreCase = true))
    }

    @Test
    fun `both keys are extracted by type`() {
        val keys = ProximityKeys.parse(message(Captures.Pro3.KEYS).payload)!!
        assertEquals("7C 64 9F C2 6C C1 07 2F 07 A2 BD 34 3A FA 8B A1", keys.identityKey!!.toHex())
        assertEquals("A3 52 94 92 78 52 5F F0 95 E3 A6 C7 10 32 29 8B", keys.encryptionKey!!.toHex())
    }

    @Test
    fun `truncated or odd-sized keys are ignored`() {
        assertNull(ProximityKeys.parse(hexToBytes("01 01 00 10 00 7C 64")))
        assertNull(ProximityKeys.parse(hexToBytes("01 01 00 02 00 7C 64")))
    }

    // Capabilities

    @Test
    fun `capabilities - one and four byte values`() {
        val report = CapabilityReport.parse(hexToBytes("04 12 01 30 02 00 00 00 21 00 37 01"))!!
        assertTrue(report.isComplete)
        assertEquals(true, report.supports(Capability.CASE_SOUND))
        assertEquals(true, report.supports(Capability.HEARING_PROTECTION))
        assertEquals(false, report.supports(Capability.SLEEP_DETECTION))
        assertEquals(true, report.supports(Capability.EQUALIZER))
        assertEquals("absent from a complete report", false, report.supports(Capability.HEART_RATE))
    }

    @Test
    fun `capabilities - an unknown id stops the parse without inventing answers`() {
        val report = CapabilityReport.parse(hexToBytes("03 21 01 77 05 37 01"))!!
        assertFalse(report.isComplete)
        assertEquals(true, report.supports(Capability.SLEEP_DETECTION))
        assertNull(report.supports(Capability.EQUALIZER))
    }

    @Test
    fun `capabilities - truncated value`() {
        assertFalse(CapabilityReport.parse(hexToBytes("01 30 01 00"))!!.isComplete)
        assertNull(CapabilityReport.parse(ByteArray(0)))
    }

    // Events

    @Test
    fun `conversation phases follow the captured status codes`() {
        fun phase(status: Int) = ConversationPhase.parse(byteArrayOf(2, 0, 1, status.toByte()))
        assertEquals(listOf(ConversationPhase.STARTED, ConversationPhase.STARTED), listOf(phase(1), phase(2)))
        assertEquals(ConversationPhase.RESUMED, phase(5))
        listOf(6, 8, 9).forEach { assertEquals(ConversationPhase.ENDED, phase(it)) }
        listOf(3, 4, 7, 0x0B, 0x42).forEach { assertEquals(ConversationPhase.WINDING_DOWN, phase(it)) }
    }

    @Test
    fun `conversation - malformed shapes are not mistaken for speech`() {
        assertNotNull(ConversationPhase.parse(byteArrayOf(1)))
        assertNull(ConversationPhase.parse(byteArrayOf(2, 0, 1)))
        assertNull(ConversationPhase.parse(byteArrayOf(9, 9, 9, 1)))
        assertNull(ConversationPhase.parse(ByteArray(0)))
    }

    @Test
    fun `stem press`() {
        assertEquals(StemPress(PressKind.SINGLE, Side.LEFT), StemPress.parse(byteArrayOf(5, 1)))
        assertEquals(StemPress(PressKind.HOLD, Side.RIGHT), StemPress.parse(byteArrayOf(8, 2)))
        assertNull(StemPress.parse(byteArrayOf(9, 1)))
        assertNull(StemPress.parse(byteArrayOf(5, 3)))
    }

    @Test
    fun `audio source and host count carry no addresses`() {
        assertEquals(AudioSourceKind.MEDIA, AudioSourceKind.parse(hexToBytes("11 22 33 44 55 66 02")))
        assertEquals(AudioSourceKind.NONE, AudioSourceKind.parse(hexToBytes("11 22 33 44 55 66 00")))
        assertNull(AudioSourceKind.parse(hexToBytes("11 22")))
        assertEquals(2, ConnectedHosts.parseCount(hexToBytes("00 00 02 11 22")))
        assertNull(ConnectedHosts.parseCount(hexToBytes("00")))
    }
}
