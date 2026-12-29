/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.model

import app.auralis.protocol.message.CapabilityReport
import app.auralis.protocol.setting.Setting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureResolverTest {
    private val airPods4 = FeatureResolver.resolve(AirPodsModel.AIRPODS_4_ANC)

    @Test
    fun `models are identified by number and by broadcast`() {
        for (number in listOf("A3055", "A3056", "A3057")) {
            assertEquals(AirPodsModel.AIRPODS_4_ANC, AirPodsModel.ofModelNumber(number))
        }
        assertEquals(AirPodsModel.AIRPODS_4_ANC, AirPodsModel.ofBroadcastId(0x201B))
        assertEquals(AirPodsModel.AIRPODS_4, AirPodsModel.ofBroadcastId(0x2019))
        assertNull(AirPodsModel.ofModelNumber("A9999"))
    }

    @Test
    fun `identifiers are unique`() {
        val numbers = AirPodsModel.entries.flatMap { it.modelNumbers }
        assertEquals(numbers.size, numbers.toSet().size)
        assertEquals(AirPodsModel.entries.size, AirPodsModel.entries.map { it.broadcastId }.toSet().size)
    }

    @Test
    fun `AirPods 4 with ANC get their documented controls`() {
        for (feature in listOf(
            Feature.LISTENING_MODES, Feature.ADAPTIVE_AUDIO, Feature.OFF_MODE, Feature.CONVERSATION_AWARENESS,
            Feature.HEAD_GESTURES, Feature.CALL_CONTROLS, Feature.PRESS_AND_HOLD, Feature.ONE_BUD_NOISE_CANCELLATION,
        )) assertTrue("$feature", feature in airPods4)
    }

    @Test
    fun `controls the model does not have are not offered`() {
        for (feature in listOf(Feature.VOLUME_SWIPE, Feature.HEART_RATE, Feature.LOUD_SOUND_REDUCTION, Feature.HEARING_AID, Feature.CHARGE_LIMIT)) {
            assertEquals("$feature", Support.ABSENT, airPods4[feature].support)
            assertFalse("$feature", feature in airPods4)
        }
    }

    @Test
    fun `features out of reach are explained but not offered`() {
        assertEquals(Support.DOCUMENTED, airPods4[Feature.CASE_SOUNDS].support)
        assertEquals(Feasibility.NEEDS_XPOSED, airPods4[Feature.CASE_SOUNDS].feasibility)
        assertFalse(Feature.CASE_SOUNDS in airPods4)
        assertFalse(Feature.FIND_MY in airPods4)
    }

    @Test
    fun `firmware features appear once the accessory proves them`() {
        assertEquals(Support.NEEDS_FIRMWARE, airPods4[Feature.EQUALIZER].support)
        val updated = FeatureResolver.resolve(AirPodsModel.AIRPODS_4_ANC, reported = setOf(Setting.Eq, Setting.SleepDetection))
        assertTrue(Feature.EQUALIZER in updated)
        assertTrue(Feature.SLEEP_DETECTION in updated)
    }

    @Test
    fun `the capability list can add and rule out features`() {
        val with = CapabilityReport(mapOf(0x21 to 1L), isComplete = true)
        val without = CapabilityReport(mapOf(0x21 to 0L), isComplete = true)
        assertTrue(Feature.SLEEP_DETECTION in FeatureResolver.resolve(AirPodsModel.AIRPODS_4_ANC, with))
        assertEquals(Support.ABSENT, FeatureResolver.resolve(AirPodsModel.AIRPODS_4_ANC, without)[Feature.SLEEP_DETECTION].support)
    }

    @Test
    fun `an unknown model shows only what it reports`() {
        val unknown = FeatureResolver.resolve(model = null)
        assertFalse(Feature.LISTENING_MODES in unknown)
        assertTrue(Feature.BATTERY in unknown)
        val talking = FeatureResolver.resolve(model = null, reported = setOf(Setting.Mode))
        assertTrue(Feature.LISTENING_MODES in talking)
        assertTrue(Feature.OFF_MODE in talking)
        assertFalse(Feature.HEAD_GESTURES in talking)
    }

    @Test
    fun `every feature has a status`() {
        assertEquals(Feature.entries.size, airPods4.all.size)
    }
}
