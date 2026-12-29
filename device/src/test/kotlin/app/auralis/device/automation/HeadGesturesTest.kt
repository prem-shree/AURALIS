/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.automation

import app.auralis.device.testing.SimulatedAirPods.Companion.swing
import app.auralis.protocol.sensor.MotionSample
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic motion. Thresholds still need confirmation with real heads. */
@OptIn(ExperimentalCoroutinesApi::class)
class HeadGesturesTest {
    private var clock = 0L

    private fun samples(nod: List<Float> = emptyList(), shake: List<Float> = emptyList()): List<MotionSample> =
        List(maxOf(nod.size, shake.size)) {
            clock += 40
            MotionSample(clock, nod.getOrElse(it) { 0f }, shake.getOrElse(it) { 0f }, pitch = 0f, yaw = 0f)
        }

    private fun detect(samples: List<MotionSample>, sensitivity: GestureSensitivity = GestureSensitivity.NORMAL): HeadGesture? {
        val detector = HeadGestureDetector(sensitivity)
        return samples.firstNotNullOfOrNull(detector::onSample)
    }

    @Test
    fun `nodding and shaking are told apart`() {
        assertEquals(HeadGesture.NOD, detect(samples(nod = swing(cycles = 3))))
        assertEquals(HeadGesture.SHAKE, detect(samples(shake = swing(cycles = 3))))
    }

    @Test
    fun `a gesture survives some motion around the other axis and sensor noise`() {
        val noisy = swing(cycles = 3).mapIndexed { i, rate -> rate + if (i % 2 == 0) 0.06f else -0.06f }
        assertEquals(HeadGesture.NOD, detect(samples(nod = noisy, shake = swing(cycles = 3, peak = 0.8f))))
    }

    @Test
    fun `ordinary movement is not a gesture`() {
        assertNull("one look down and up", detect(samples(nod = swing(cycles = 1))))
        assertNull("too gentle", detect(samples(nod = swing(cycles = 5, peak = 0.5f))))
        assertNull("too slow", detect(samples(shake = swing(cycles = 5, cycleMillis = 1_600))))
        assertNull("diagonal", detect(samples(nod = swing(cycles = 5), shake = swing(cycles = 5))))
        assertNull("tremor", detect(samples(nod = List(60) { if (it % 2 == 0) 2f else -2f })))
    }

    @Test
    fun `turning the head one way in bursts is not a shake`() {
        val burst = swing(cycles = 1).map { it.coerceAtLeast(0f) }
        assertNull(detect(samples(shake = List(6) { burst }.flatten())))
    }

    @Test
    fun `swings that are far apart do not add up`() {
        val pause = List(30) { 0f }
        assertNull(detect(samples(nod = swing(cycles = 1) + pause + swing(cycles = 1) + pause + swing(cycles = 1))))
    }

    @Test
    fun `sensitivity changes what counts`() {
        val gentle = swing(cycles = 3, peak = 0.75f)
        assertEquals(HeadGesture.NOD, detect(samples(nod = gentle), GestureSensitivity.HIGH))
        assertNull(detect(samples(nod = gentle), GestureSensitivity.NORMAL))
        assertNull(detect(samples(nod = swing(cycles = 3, peak = 1.1f)), GestureSensitivity.LOW))
    }

    // Calls

    private val calls = FakeCalls()
    private val streaming = mutableListOf<Boolean>()

    private fun CallGestures.ringing(isEnabled: Boolean = true, isWorn: Boolean = true) =
        update(isEnabled, isWorn, CallState.RINGING, GestureSensitivity.NORMAL)

    @Test
    fun `a nod accepts the ringing call and stops the sensor`() = runTest {
        val gestures = CallGestures(backgroundScope, calls, { streaming.add(it) })
        gestures.ringing()
        samples(nod = swing(cycles = 3)).forEach(gestures::onMotion)
        assertEquals(listOf("accept"), calls.answers)
        assertEquals(listOf(true, false), streaming)
        gestures.ringing()
        assertFalse("one answer per call", gestures.isListening)
    }

    @Test
    fun `a shake rejects it`() = runTest {
        val gestures = CallGestures(backgroundScope, calls, { streaming.add(it) })
        gestures.ringing()
        samples(shake = swing(cycles = 3)).forEach(gestures::onMotion)
        assertEquals(listOf("reject"), calls.answers)
    }

    @Test
    fun `it only listens while a call rings, the buds are worn and the feature is on`() = runTest {
        val gestures = CallGestures(backgroundScope, calls, { streaming.add(it) })
        gestures.ringing(isEnabled = false)
        gestures.ringing(isWorn = false)
        assertTrue(streaming.isEmpty())
        gestures.ringing()
        gestures.update(true, true, CallState.ACTIVE, GestureSensitivity.NORMAL)
        assertEquals(listOf(true, false), streaming)
        samples(nod = swing(cycles = 3)).forEach(gestures::onMotion)
        assertTrue(calls.answers.isEmpty())
    }

    @Test
    fun `the sensor does not run forever`() = runTest {
        val gestures = CallGestures(backgroundScope, calls, { streaming.add(it) })
        gestures.ringing()
        advanceTimeBy(CallGestures.MAX_LISTENING_MILLIS + 1)
        assertEquals(listOf(true, false), streaming)
        gestures.ringing()
        assertFalse(gestures.isListening)
        gestures.update(true, true, CallState.NONE, GestureSensitivity.NORMAL)
        gestures.ringing()
        assertTrue("the next call starts afresh", gestures.isListening)
    }

    @Test
    fun `without a session it does not pretend to listen`() = runTest {
        val gestures = CallGestures(backgroundScope, calls, { false })
        gestures.ringing()
        assertFalse(gestures.isListening)
    }
}
