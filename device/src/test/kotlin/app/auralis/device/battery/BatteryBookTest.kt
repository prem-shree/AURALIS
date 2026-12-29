/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.battery

import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryBookTest {
    private var now = 1_000_000L
    private val book = BatteryBook { now }

    private fun reading(slot: BatterySlot, percent: Int?, charge: ChargeState = ChargeState.DISCHARGING) =
        BatteryReading(slot, percent, charge)

    @Test
    fun `nothing is known until something was reported`() {
        assertTrue(book.status.value.isEmpty)
        assertNull(book.status.value.lowestBud)
    }

    @Test
    fun `an unreachable case keeps its last level as history`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84), reading(BatterySlot.CASE, 62, ChargeState.CHARGING)))
        val seenAt = now
        now += 60_000
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 83), reading(BatterySlot.CASE, null, ChargeState.DISCONNECTED)))

        val case = book.status.value.case!!
        assertEquals(62, case.percent)
        assertEquals(seenAt, case.measuredAt)
        assertFalse(case.isCurrent)
        assertFalse("we cannot know whether it still charges", case.isCharging)
        assertTrue(book.status.value.left!!.isCurrent)
    }

    @Test
    fun `a part that was never reported stays unknown`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84), reading(BatterySlot.CASE, null, ChargeState.DISCONNECTED)))
        assertNull(book.status.value.case)
        assertNull(book.status.value.right)
    }

    @Test
    fun `placeholder levels do not disturb a known one`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84)))
        book.onAccessory(listOf(reading(BatterySlot.LEFT, null, ChargeState.UNKNOWN)))
        assertEquals(84, book.status.value.left!!.percent)
        assertTrue(book.status.value.left!!.isCurrent)
    }

    @Test
    fun `broadcasts never override what the control channel reports`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84)))
        now += 60 * 60_000
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 80), reading(BatterySlot.CASE, 60)), isExact = false)
        assertEquals(84, book.status.value.left!!.percent)
        assertEquals("but they fill the gap", 60, book.status.value.case!!.percent)
        assertEquals(BatterySource.BROADCAST_ROUNDED, book.status.value.case!!.source)
    }

    @Test
    fun `a rounded broadcast does not coarsen a recent exact level`() {
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 84)), isExact = true)
        now += 5_000
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 80)), isExact = false)
        assertEquals(84, book.status.value.left!!.percent)

        now += BatteryBook.PRECISE_FOR_MILLIS
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 70)), isExact = false)
        assertEquals(70, book.status.value.left!!.percent)
    }

    @Test
    fun `a rounded broadcast that contradicts an exact level replaces it at once`() {
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 34)), isExact = true)
        now += 5_000
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 80, ChargeState.CHARGING)), isExact = false)
        assertEquals(80, book.status.value.left!!.percent)
        assertTrue(book.status.value.left!!.isCharging)
    }

    @Test
    fun `after the link is lost broadcasts take over`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84)))
        book.onLinkLost()
        assertFalse(book.status.value.left!!.isCurrent)
        now += 11 * 60_000
        book.onBroadcast(listOf(reading(BatterySlot.LEFT, 90)), isExact = false)
        assertEquals(90, book.status.value.left!!.percent)
        assertTrue(book.status.value.left!!.isCurrent)
    }

    @Test
    fun `broadcast levels age, control channel levels do not`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84)))
        book.onBroadcast(listOf(reading(BatterySlot.CASE, 60)), isExact = true)
        now += BatteryBook.BROADCAST_LIFETIME_MILLIS + 1
        book.expireBroadcasts()
        assertTrue(book.status.value.left!!.isCurrent)
        assertFalse(book.status.value.case!!.isCurrent)
        assertEquals(60, book.status.value.case!!.percent)
    }

    @Test
    fun `restored levels are history and give way to anything newer`() {
        val saved = BatteryStatus(left = BatteryLevel(50, true, BatterySource.ACCESSORY, measuredAt = 1))
        book.restore(saved)
        assertFalse(book.status.value.left!!.isCurrent)
        assertFalse(book.status.value.left!!.isCharging)
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84)))
        book.restore(saved)
        assertEquals(84, book.status.value.left!!.percent)
    }

    @Test
    fun `the lowest bud ignores the case and prefers current levels`() {
        book.onAccessory(listOf(reading(BatterySlot.LEFT, 84), reading(BatterySlot.RIGHT, 20), reading(BatterySlot.CASE, 5)))
        assertEquals(20, book.status.value.lowestBud!!.percent)
        book.onAccessory(listOf(reading(BatterySlot.RIGHT, null, ChargeState.DISCONNECTED)))
        assertEquals(84, book.status.value.lowestBud!!.percent)
    }
}
