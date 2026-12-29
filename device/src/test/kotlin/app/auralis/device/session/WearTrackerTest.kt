/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.session

import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.Placement.IN_CASE
import app.auralis.protocol.message.Placement.IN_EAR
import app.auralis.protocol.message.Placement.OUT_OF_EAR
import app.auralis.protocol.message.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearTrackerTest {
    private val tracker = WearTracker()

    private fun frame(primary: Placement, secondary: Placement) = tracker.onFrame(EarFrame(primary, secondary))

    @Test
    fun `sides stay unknown until the role is announced`() {
        assertNull(tracker.state)
        frame(IN_EAR, IN_CASE)
        assertEquals(WearState(null, null, 1), tracker.state)
        tracker.onRole(Side.RIGHT)
        assertEquals(WearState(left = IN_CASE, right = IN_EAR, budsInEar = 1), tracker.state)
    }

    @Test
    fun `equal placements need no role`() {
        frame(IN_EAR, IN_EAR)
        assertEquals(WearState(IN_EAR, IN_EAR, 2), tracker.state)
    }

    @Test
    fun `a role swap announced first does not move the buds`() {
        tracker.onRole(Side.LEFT)
        frame(IN_EAR, OUT_OF_EAR)
        val before = tracker.state
        tracker.onRole(Side.RIGHT)
        assertEquals("the old frame still speaks about the old order", before, tracker.state)
        frame(OUT_OF_EAR, IN_EAR)
        assertEquals(before, tracker.state)
    }

    @Test
    fun `a role swap announced late does not move the buds either`() {
        tracker.onRole(Side.LEFT)
        frame(IN_EAR, OUT_OF_EAR)
        val before = tracker.state
        frame(OUT_OF_EAR, IN_EAR)
        assertEquals(before, tracker.state)
        tracker.onRole(Side.RIGHT)
        assertEquals(before, tracker.state)
        frame(OUT_OF_EAR, IN_CASE)
        assertEquals(WearState(left = IN_CASE, right = OUT_OF_EAR, budsInEar = 0), tracker.state)
    }

    @Test
    fun `real changes are followed`() {
        tracker.onRole(Side.LEFT)
        frame(IN_EAR, IN_EAR)
        frame(OUT_OF_EAR, IN_EAR)
        assertEquals(OUT_OF_EAR, tracker.state!!.left)
        frame(IN_CASE, IN_EAR)
        assertEquals(IN_CASE, tracker.state!!.left)
        assertEquals(IN_EAR, tracker.state!!.right)
    }
}
