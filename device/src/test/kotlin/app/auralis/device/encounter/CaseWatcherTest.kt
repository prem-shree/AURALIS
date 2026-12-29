/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.encounter

import app.auralis.device.encounter.EncounterCause.CONNECTED
import app.auralis.device.encounter.EncounterCause.LID_OPENED
import app.auralis.device.model.AirPodsModel
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.proximity.LidState.CLOSED
import app.auralis.protocol.proximity.LidState.OPEN
import app.auralis.protocol.proximity.LidState.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaseWatcherTest {
    private var now = 1_000_000L
    private var watcher = CaseWatcher({ now })
    private val isOpen get() = watcher.opening.value != null

    private fun lid(state: LidState, after: Long = 300, isVerified: Boolean = true, rssi: Int = -50): Encounter? {
        now += after
        return watcher.onLid(state, isVerified, rssi)
    }

    @Test
    fun `one opening is one encounter, however long the lid stays open`() {
        val first = lid(OPEN)!!
        assertEquals(LID_OPENED, first.cause)
        assertTrue(isOpen)
        watcher.settle(first)
        repeat(200) { assertNull(lid(OPEN, after = 5_000)) }
    }

    @Test
    fun `it is offered until somebody deals with it`() {
        val first = lid(OPEN)
        assertEquals("the phone was locked, so the same one comes again", first, lid(OPEN, after = 5_000))
        watcher.settle(first!!)
        assertNull(lid(OPEN, after = 5_000))
    }

    @Test
    fun `closing and opening again is a new encounter`() {
        val first = lid(OPEN)!!
        watcher.settle(first)
        lid(CLOSED, after = 2_000)
        assertFalse(isOpen)
        val second = lid(OPEN, after = 400)!!
        assertNotEquals(first.id, second.id)
    }

    @Test
    fun `buds that contradict each other do not reopen the case`() {
        watcher.settle(lid(OPEN)!!)
        repeat(10) {
            lid(CLOSED, after = 150)
            assertTrue(isOpen)
            assertNull(lid(OPEN, after = 150))
        }
    }

    @Test
    fun `without a word about closing, silence ends the opening`() {
        watcher.settle(lid(OPEN)!!)
        now += CaseWatcher.SILENCE_MILLIS + 1
        watcher.expire()
        assertFalse(isOpen)
        assertNotNull(lid(OPEN))
    }

    @Test
    fun `a gap in a slow scan is not an end`() {
        watcher.settle(lid(OPEN)!!)
        now += 20_000
        watcher.expire()
        assertTrue(isOpen)
        assertNull(lid(OPEN))
    }

    @Test
    fun `an unreliable report says nothing`() {
        assertNull(lid(UNKNOWN))
        assertFalse(isOpen)
    }

    @Test
    fun `without proof the case has to be next to the phone, with proof in the same room`() {
        assertNull(lid(OPEN, isVerified = false, rssi = -70))
        val near = lid(OPEN, isVerified = false, rssi = -50)!!
        assertFalse(near.isVerified)
        assertNotNull(lid(OPEN, isVerified = true, rssi = -75))
        assertTrue("the proof came later", watcher.opening.value!!.isVerified)
        assertNull("somebody else opened it two rooms away", lid(OPEN, isVerified = true, rssi = -90))
    }

    @Test
    fun `a restart does not turn an old opening into a new one`() {
        watcher = CaseWatcher({ now })
        watcher.resume(lastOpenAt = now - 6_000)
        assertNull(lid(OPEN))

        watcher = CaseWatcher({ now })
        watcher.resume(lastOpenAt = now - 60_000)
        assertNotNull(lid(OPEN))
    }

    @Test
    fun `forgetting the accessory forgets the opening`() {
        lid(OPEN)
        watcher.reset()
        assertFalse(isOpen)
        assertNull(watcher.lastOpenAt)
    }

    // Connections

    private fun away() {
        watcher.onConnection(false)
        now += 60_000
    }

    @Test
    fun `an arrival without a lid report is marked as such`() {
        away()
        assertEquals(CONNECTED, watcher.onConnection(true)!!.cause)
        assertNull("once", watcher.onConnection(true))
    }

    @Test
    fun `the connection that follows an opening is the same occasion`() {
        away()
        watcher.settle(lid(OPEN)!!)
        lid(CLOSED, after = 3_000)
        now += 5_000
        assertNull(watcher.onConnection(true))
    }

    @Test
    fun `and so is a lid report that follows a connection`() {
        away()
        watcher.settle(watcher.onConnection(true)!!)
        assertNull("the popup is on screen or was just dismissed", lid(OPEN, after = 2_000))
        assertTrue("but the case is known to be open", isOpen)
        lid(CLOSED, after = 5_000)
        assertNotNull("opening it again is another occasion", lid(OPEN, after = 120_000))
    }

    @Test
    fun `a connection nobody was shown does not hide the lid report`() {
        away()
        assertNotNull("the phone is locked, so this one is dropped", watcher.onConnection(true))
        assertNotNull(lid(OPEN, after = 4_000))
    }

    @Test
    fun `an opening too far away does not hide the connection`() {
        away()
        assertNull(lid(OPEN, rssi = -95))
        assertNotNull(watcher.onConnection(true))
    }

    @Test
    fun `putting the buds back into the open case is not an opening`() {
        away()
        watcher.settle(watcher.onConnection(true)!!)
        now += 1_800_000
        assertNull(lid(OPEN))
        assertTrue("the picture may show it, though", isOpen)
        lid(CLOSED, after = 4_000)
        assertNotNull("opened again right away", lid(OPEN, after = 3_000))
    }

    @Test
    fun `also when the app was started in the middle of it`() {
        watcher.onConnection(true)
        assertNull(lid(OPEN, after = 2_000))
    }

    @Test
    fun `a dropout is not an arrival`() {
        away()
        watcher.onConnection(true)
        now += 600_000
        watcher.onConnection(false)
        now += 10_000
        assertNull(watcher.onConnection(true))
        watcher.onConnection(false)
        now += 120_000
        assertNotNull(watcher.onConnection(true))
    }

    @Test
    fun `an accessory that was connected before the app started did not arrive`() {
        watcher.onConnection(false)
        now += 200
        assertNull(watcher.onConnection(true))
    }

    @Test
    fun `unless the connection is what started the app`() {
        // The order on a phone: Android's message, then storage has been read, then the audio profile is ready.
        watcher.onWoken()
        watcher.onConnection(false)
        now += 200
        assertNotNull(watcher.onConnection(true))
    }

    @Test
    fun `also when the message comes a little later`() {
        watcher.onConnection(false)
        watcher.onWoken()
        now += 200
        assertNotNull(watcher.onConnection(true))
    }

    // Model

    @Test
    fun `a model is learned from a minute without contradiction`() {
        val learner = ModelLearner { now }
        fun see(model: AirPodsModel, times: Int): AirPodsModel? {
            var learned: AirPodsModel? = null
            repeat(times) {
                now += 4_000
                learned = learner.onSighting(model)
            }
            return learned
        }
        assertNull(see(AirPodsModel.AIRPODS_4_ANC, times = 14))
        assertNull("somebody walked by", see(AirPodsModel.AIRPODS_PRO_2, times = 1))
        assertNull(see(AirPodsModel.AIRPODS_4_ANC, times = 14))
        assertEquals(AirPodsModel.AIRPODS_4_ANC, see(AirPodsModel.AIRPODS_4_ANC, times = 3))
    }
}
