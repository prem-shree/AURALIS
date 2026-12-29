/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.protocol.message.ConversationPhase.ENDED
import app.auralis.protocol.message.ConversationPhase.RESUMED
import app.auralis.protocol.message.ConversationPhase.STARTED
import app.auralis.protocol.message.ConversationPhase.WINDING_DOWN
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationVolumeTest {
    private val volume = FakeVolume(start = 20)
    private val media = FakeMedia(isPlaying = true)
    private val lower = ConversationRules(ConversationReaction.LOWER_VOLUME, volumePercent = 35)
    private val pause = ConversationRules(ConversationReaction.PAUSE)

    @Test
    fun `talking lowers the volume gradually and the end restores it`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        assertEquals(7, volume.level)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(1_000)
        assertEquals(20, volume.level)
        val steps = (listOf(20) + volume.history).zipWithNext { a, b -> abs(a - b) }
        assertTrue("one step at a time", steps.all { it == 1 })
    }

    @Test
    fun `long silence on the wire means that the wearer is still talking`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(60_000)
        assertEquals(7, volume.level)
    }

    @Test
    fun `a lost end is made up for`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(10_000)
        controller.onPhase(WINDING_DOWN, lower)
        advanceTimeBy(ConversationVolume.LOST_END_MILLIS + 1_000)
        assertEquals(20, volume.level)
    }

    @Test
    fun `resuming during the wind-down keeps the volume low`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(10_000)
        controller.onPhase(WINDING_DOWN, lower)
        advanceTimeBy(1_000)
        controller.onPhase(RESUMED, lower)
        advanceTimeBy(30_000)
        assertEquals(7, volume.level)
    }

    @Test
    fun `without any further report the volume comes back eventually`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(ConversationVolume.FORGOTTEN_END_MILLIS + 1_000)
        assertEquals(20, volume.level)
    }

    @Test
    fun `a manual change while talking stands`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        volume.adjustManually(12)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(1_000)
        assertEquals(12, volume.level)
        // And is the new normal.
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        assertEquals(4, volume.level)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(1_000)
        assertEquals(12, volume.level)
    }

    @Test
    fun `talking again while the volume rises returns to the original level afterwards`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(200)
        assertTrue(volume.level in 8..19)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        assertEquals("not 35 % of a level in between", 7, volume.level)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(1_000)
        assertEquals(20, volume.level)
    }

    @Test
    fun `losing the link restores the volume at once`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        controller.reset()
        assertEquals(20, volume.level)
        advanceTimeBy(200_000)
        assertEquals(20, volume.level)
    }

    @Test
    fun `it can pause instead, and resumes only what it paused`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, pause)
        controller.onPhase(ENDED, pause)
        assertEquals(listOf("pause", "play"), media.commands)

        media.isPlaying = false
        controller.onPhase(STARTED, pause)
        controller.onPhase(ENDED, pause)
        assertEquals(listOf("pause", "play"), media.commands)
        assertEquals(20, volume.level)
    }

    @Test
    fun `very quiet playback is left alone`() = runTest {
        volume.adjustManually(1)
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(STARTED, lower)
        advanceTimeBy(1_000)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(1_000)
        assertEquals(1, volume.level)
        assertTrue(volume.history.isEmpty())
    }

    @Test
    fun `an end without a start does nothing`() = runTest {
        val controller = ConversationVolume(backgroundScope, volume, media)
        controller.onPhase(WINDING_DOWN, lower)
        controller.onPhase(ENDED, lower)
        advanceTimeBy(10_000)
        assertTrue(volume.history.isEmpty())
    }
}
