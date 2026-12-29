/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AacpPacketTest {

    @Test
    fun `connect response from a real accessory is accepted`() {
        val packet = AacpPacket.parse(hexToBytes(Captures.Pro3.CONNECT_RESPONSE)) as AacpPacket.ConnectResponse
        assertTrue(packet.accepted)
        assertEquals(1, packet.versionMajor)
        assertEquals(3, packet.versionMinor)
        assertEquals(0UL, packet.features)
    }

    @Test
    fun `connect response with a status is a refusal`() {
        val packet = AacpPacket.parse(hexToBytes("01 00 04 00 05 00 01 00 03 00 00 00 00 00 00 00 00 80"))
        assertFalse((packet as AacpPacket.ConnectResponse).accepted)
        assertEquals(0x8000000000000000UL, packet.features)
    }

    @Test
    fun `message splits into opcode and payload`() {
        val packet = message("04 00 04 00 09 00 0D 02 00 00 00")
        assertEquals(Opcode.CONTROL.code, packet.opcode)
        assertArrayEquals(hexToBytes("0D 02 00 00 00"), packet.payload)
    }

    @Test
    fun `message without payload is valid`() {
        assertEquals(0, message("04 00 04 00 22 00").payload.size)
    }

    @Test
    fun `frames that are too short for their type are kept as unrecognised`() {
        assertNull(AacpPacket.parse(ByteArray(3)))
        assertEquals(AacpPacket.Unrecognised(4, 5), AacpPacket.parse(hexToBytes("04 00 04 00 09")))
        assertEquals(AacpPacket.Unrecognised(1, 6), AacpPacket.parse(hexToBytes("01 00 04 00 00 00")))
    }

    @Test
    fun `encoded message parses back to itself`() {
        val frame = AacpPacket.encodeMessage(0x1234, byteArrayOf(1, 2, 3))
        assertEquals(AacpPacket.Message(0x1234, byteArrayOf(1, 2, 3)), AacpPacket.parse(frame))
    }

    @Test
    fun `session frames match the published byte sequences`() {
        assertEquals("00 00 04 00 01 00 02 00 00 00 00 00 00 00 00 00", Commands.connect().toHex())
        assertEquals("04 00 04 00 4D 00 D7 00 00 00 00 00 00 00", Commands.sourceFeatures().toHex())
        assertEquals("04 00 04 00 0F 00 FF FF FF FF", Commands.subscribe().toHex())
        assertEquals("04 00 04 00 29 00 00 FF FF FF FF FF FF FF", Commands.unrestrictedRegion().toHex())
        assertEquals("04 00 04 00 30 00 05 00", Commands.requestProximityKeys().toHex())
    }

    @Test
    fun `rename counts bytes rather than characters`() {
        assertEquals("04 00 04 00 1A 00 01 03 00 41 42 43", Commands.rename("ABC").toHex())
        // Four characters, five bytes. A character count would make the accessory cut the name short.
        assertEquals("04 00 04 00 1A 00 01 05 00 4A 6F C3 AB 6C", Commands.rename("Joël").toHex())
    }

    @Test
    fun `rename rejects names the accessory cannot store`() {
        assertThrows(IllegalArgumentException::class.java) { Commands.rename("") }
        assertThrows(IllegalArgumentException::class.java) { Commands.rename("x".repeat(65)) }
    }

    @Test
    fun `opcodes that carry personal data are flagged, unknown ones included`() {
        val private = listOf(0x0C, 0x0E, 0x10, 0x11, 0x1A, 0x1D, 0x2E, 0x31)
        private.forEach { assertTrue("0x%02X must be private".format(it), Opcode.isPrivate(it)) }
        assertTrue(Opcode.isPrivate(0x7777))
        assertFalse(Opcode.isPrivate(Opcode.BATTERY.code))
    }

    @Test
    fun `opcode and control codes are unique`() {
        assertEquals(Opcode.entries.size, Opcode.entries.distinctBy { it.code }.size)
        assertEquals(ControlId.entries.size, ControlId.entries.distinctBy { it.code }.size)
    }

    @Test
    fun `hex helpers round trip and reject garbage`() {
        assertEquals("00 7F 80 FF", hexToBytes("007f 80ff").toHex())
        assertThrows(IllegalArgumentException::class.java) { hexToBytes("ABC") }
        assertThrows(NumberFormatException::class.java) { hexToBytes("ZZ") }
    }
}
