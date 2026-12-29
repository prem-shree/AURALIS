/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.setting.HoldAction
import app.auralis.protocol.setting.HoldAssignment
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.ListeningMode.ADAPTIVE
import app.auralis.protocol.setting.ListeningMode.NOISE_CANCELLATION
import app.auralis.protocol.setting.ListeningMode.OFF
import app.auralis.protocol.setting.ListeningMode.TRANSPARENCY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PressesTest {

    @Test
    fun `nothing is claimed by default`() {
        assertTrue(PressAssignments().claimed.isEmpty())
        val back = PressAssignments()
            .with(PressKind.DOUBLE, Side.LEFT, PressAction.VOLUME_UP)
            .with(PressKind.DOUBLE, Side.LEFT, PressAction.STANDARD)
        assertTrue(back.claimed.isEmpty())
    }

    @Test
    fun `the untouched stem keeps its usual behaviour`() {
        val presses = PressAssignments().with(PressKind.DOUBLE, Side.LEFT, PressAction.VOLUME_UP)
        assertEquals(setOf(PressKind.DOUBLE), presses.claimed)
        assertEquals(PressAction.VOLUME_UP, presses.resolve(StemPress(PressKind.DOUBLE, Side.LEFT), null))
        assertEquals(PressAction.NEXT_TRACK, presses.resolve(StemPress(PressKind.DOUBLE, Side.RIGHT), null))
    }

    @Test
    fun `an imitated hold follows what the AirPods would have done`() {
        val hold = HoldAssignment(left = HoldAction.VOICE_ASSISTANT, right = HoldAction.LISTENING_MODE)
        val presses = PressAssignments()
        assertEquals(PressAction.ASSISTANT, presses.resolve(StemPress(PressKind.HOLD, Side.LEFT), hold))
        assertEquals(PressAction.NEXT_MODE, presses.resolve(StemPress(PressKind.HOLD, Side.RIGHT), hold))
        assertEquals(PressAction.NEXT_MODE, presses.resolve(StemPress(PressKind.HOLD, Side.LEFT), null))
    }

    @Test
    fun `every press resolves to something`() {
        for (kind in PressKind.entries) for (side in Side.entries) {
            assertNotEquals(PressAction.STANDARD, PressAssignments().resolve(StemPress(kind, side), null))
        }
    }

    @Test
    fun `cycling visits each chosen mode once and wraps`() {
        val seen = generateSequence(TRANSPARENCY) { ModeCycle.next(it, ModeCycle.default) }.take(4).toList()
        assertEquals(listOf(TRANSPARENCY, ADAPTIVE, NOISE_CANCELLATION, TRANSPARENCY), seen)
    }

    @Test
    fun `cycling starts sensibly from a mode outside the cycle`() {
        assertEquals(TRANSPARENCY, ModeCycle.next(OFF, ModeCycle.default))
        assertEquals(NOISE_CANCELLATION, ModeCycle.next(ADAPTIVE, setOf(OFF, NOISE_CANCELLATION)))
        assertEquals(TRANSPARENCY, ModeCycle.next(null, ModeCycle.default))
        assertEquals("an empty cycle means all modes", TRANSPARENCY, ModeCycle.next(OFF, emptySet()))
    }

    @Test
    fun `the presentation order covers all modes`() {
        assertEquals(ListeningMode.entries.toSet(), ModeCycle.order.toSet())
    }
}
