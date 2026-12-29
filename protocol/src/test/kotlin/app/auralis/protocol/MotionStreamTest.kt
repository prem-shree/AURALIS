/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

import app.auralis.protocol.sensor.MotionStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MotionStreamTest {

    @Test
    fun `the motion service is found in a captured directory`() {
        assertEquals(16, MotionStream.findService(hexToBytes(Captures.Pro2.MOTION_DIRECTORY)))
    }

    @Test
    fun `other sensor messages are not a directory`() {
        assertNull(MotionStream.findService(hexToBytes(Captures.Pro2.MOTION_SAMPLE)))
        assertNull(MotionStream.findService(hexToBytes(Captures.Pro2.MOTION_CONTROL_ECHO)))
    }

    @Test
    fun `captured sample decodes`() {
        val sample = MotionStream.parse(hexToBytes(Captures.Pro2.MOTION_SAMPLE), serviceId = 16)!!
        assertEquals(0x01FDB54D / 1_000L, sample.timestampMillis)
        // The buds were lying still: raw rates -4, 5 and 9 out of 512 per rad/s.
        assertEquals(9 / 512f, sample.nodRate, 1e-6f)
        assertEquals((-4 * 0.78f + 5 * 0.62f) / 512f, sample.shakeRate, 1e-6f)
    }

    @Test
    fun `zero-filled samples after the start are skipped`() {
        assertNull(MotionStream.parse(hexToBytes(Captures.Pro2.MOTION_WARM_UP), serviceId = 16))
    }

    @Test
    fun `samples of another service are ignored`() {
        assertNull(MotionStream.parse(hexToBytes(Captures.Pro2.MOTION_SAMPLE), serviceId = 14))
    }

    @Test
    fun `truncated samples are rejected`() {
        val sample = hexToBytes(Captures.Pro2.MOTION_SAMPLE)
        for (size in 0 until sample.size) assertNull(MotionStream.parse(sample.copyOf(size), serviceId = 16))
        assertNotNull(MotionStream.parse(sample, serviceId = 16))
    }

    @Test
    fun `start and stop match the packets captured from Apple's stack`() {
        assertEquals(
            "04 00 04 00 17 00 00 00 10 00 10 00 08 A1 02 42 0B 08 0E 10 02 1A 05 01 40 9C 00 00",
            MotionStream.start(serviceId = 14, sequence = 289).toHex(),
        )
        assertEquals(
            "04 00 04 00 17 00 00 00 10 00 0F 00 08 02 42 0B 08 10 10 02 1A 05 01 00 00 00 00",
            MotionStream.stop(serviceId = 16, sequence = 2).toHex(),
        )
    }
}
