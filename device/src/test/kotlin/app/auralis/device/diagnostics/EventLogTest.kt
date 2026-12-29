/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.diagnostics

import app.auralis.protocol.AacpPacket
import app.auralis.protocol.Commands
import app.auralis.protocol.Opcode
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventLogTest {
    private var now = 0L
    private val log = EventLog({ now }, capacity = 5)

    @Test
    fun `old entries make room for new ones`() {
        repeat(8) { log.record(JournalCategory.STATE, "event $it") }
        assertEquals(listOf(3, 4, 5, 6, 7).map { "event $it" }, log.entries.value.map { it.message })
        assertEquals("ids stay unique", 5, log.entries.value.map { it.id }.toSet().size)
    }

    @Test
    fun `repetitions are counted instead of flooding the log`() {
        repeat(100) {
            now += 10
            log.record(JournalCategory.SCAN, "Status broadcast")
        }
        val entry = log.entries.value.single()
        assertEquals(99, entry.repeats)
        assertEquals(1_000, entry.at)
    }

    @Test
    fun `addresses and long byte runs are removed whatever their origin`() {
        log.record(JournalCategory.ERROR, "Failed for 12:34:56:78:9A:BC and 12-34-56-78-9a-bc")
        log.record(JournalCategory.ERROR, "Key " + "AB ".repeat(16))
        val text = log.entries.value.joinToString { it.message }
        assertFalse(text.contains("9A", ignoreCase = true))
        assertFalse(text.contains("AB AB"))
        assertTrue(text.contains("[address]"))
    }

    @Test
    fun `private frames are described without content`() {
        val keys = AacpPacket.encodeMessage(Opcode.KEYS.code, byteArrayOf(1, 1, 0, 16, 0) + ByteArray(16) { 0x5A })
        assertFalse(FrameDescription.of(keys).contains("5A"))
        assertFalse(FrameDescription.of(Commands.rename("Private name")).contains("50 72 69"))
        assertTrue("unknown messages are hidden too", FrameDescription.of(AacpPacket.encodeMessage(0x7A, byteArrayOf(0x5A))).contains("hidden"))
    }

    @Test
    fun `ordinary frames are readable`() {
        assertTrue(FrameDescription.of(Setting.Mode.encode(ListeningMode.ADAPTIVE)).contains("04 00 00 00"))
        assertEquals("Fragment of 1 bytes", FrameDescription.of(byteArrayOf(1)))
    }

    @Test
    fun `clearing empties the log`() {
        log.record(JournalCategory.STATE, "event")
        log.clear()
        assertTrue(log.entries.value.isEmpty())
    }
}
