/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.scan

import app.auralis.device.model.AirPodsModel
import app.auralis.protocol.hexToBytes
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ProximityKeys
import app.auralis.protocol.proximity.LidState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class BroadcastMatcherTest {
    private val matcher = BroadcastMatcher()
    private var now = 0L

    private val airPods4 = 0x201B
    private val encryptionKey = ByteArray(16) { (it * 7).toByte() }

    // Sample from the Bluetooth Core Specification: this key resolves this address.
    private val identityKey = hexToBytes("9B 7D 39 0A A6 10 10 34 05 AD C8 57 A3 34 02 EC")
    private val ourAddress = "70:81:94:0D:FB:AA"
    private val keys = ProximityKeys(identityKey, encryptionKey)

    private fun encrypt(block: ByteArray): ByteArray =
        Cipher.getInstance("AES/ECB/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(encryptionKey, "AES"))
            doFinal(block)
        }

    /** Builds a status broadcast the way the buds do; both buds are in the ears. */
    private fun advert(model: Int = airPods4, left: Int = 84, right: Int = 79, case: Int = 62, activity: Int = 0x05): ByteArray {
        val exact = ByteArray(16).also {
            it[1] = left.toByte()
            it[2] = right.toByte()
            it[3] = case.toByte()
        }
        return byteArrayOf(
            0x07, 25, 0x01, model.toByte(), (model shr 8).toByte(),
            0x2B, // left is primary, both in ear
            ((right / 10 shl 4) or left / 10).toByte(), (case / 10).toByte(),
            0x00, 0x00, activity.toByte(),
        ) + encrypt(exact)
    }

    private fun receive(data: ByteArray, address: String = "5A:00:00:00:00:01", rssi: Int = -45, fingerprint: Fingerprint = Fingerprint()) =
        matcher.match(Broadcast(address, rssi, data, now), fingerprint).also { now += 500 }

    private fun Sighting.level(slot: BatterySlot) = batteries.single { it.slot == slot }.percent

    @Test
    fun `with keys the origin is certain and levels are exact`() {
        val sighting = receive(advert(), address = ourAddress, rssi = -95, fingerprint = Fingerprint(keys))!!
        assertTrue(sighting.isVerified)
        assertTrue(sighting.isExact)
        assertEquals(84, sighting.level(BatterySlot.LEFT))
        assertEquals(79, sighting.level(BatterySlot.RIGHT))
        assertEquals(62, sighting.level(BatterySlot.CASE))
        assertEquals(2, sighting.wear?.budsInEar)
    }

    @Test
    fun `with keys nobody else gets through, however close`() {
        assertNull(receive(advert(), address = "70:81:94:0D:FB:AB", rssi = -20, fingerprint = Fingerprint(keys)))
    }

    @Test
    fun `an identity key alone still proves the origin`() {
        val sighting = receive(advert(), address = ourAddress, fingerprint = Fingerprint(ProximityKeys(identityKey, null)))!!
        assertTrue(sighting.isVerified)
        assertFalse(sighting.isExact)
        assertEquals(80, sighting.level(BatterySlot.LEFT))
    }

    @Test
    fun `the case reports for itself once keys are known`() {
        val block = ByteArray(16).also {
            it[1] = 0x20
            it[3] = 62
            it[4] = (0x80 or 90).toByte()
            it[5] = 0xFF.toByte()
        }
        val data = byteArrayOf(0x07, 17, 0x06) + encrypt(block)
        val sighting = receive(data, address = ourAddress, fingerprint = Fingerprint(keys))!!
        assertEquals(62, sighting.level(BatterySlot.CASE))
        assertEquals(90, sighting.level(BatterySlot.LEFT))
        assertNull(sighting.level(BatterySlot.RIGHT))
        assertEquals(LidState.UNKNOWN, sighting.lid)
        assertNull("without keys it is unreadable", receive(data, fingerprint = Fingerprint()))
    }

    @Test
    fun `without keys the result is marked as a guess`() {
        val sighting = receive(advert(), fingerprint = Fingerprint(model = AirPodsModel.AIRPODS_4_ANC))!!
        assertFalse(sighting.isVerified)
        assertFalse(sighting.isExact)
        assertEquals(80, sighting.level(BatterySlot.LEFT))
        assertEquals(60, sighting.level(BatterySlot.CASE))
    }

    @Test
    fun `other models, unknown products and distant senders are ignored`() {
        val ours = Fingerprint(model = AirPodsModel.AIRPODS_4_ANC)
        assertNull(receive(advert(model = 0x2014), fingerprint = ours))
        assertNull(receive(advert(model = 0x7777)))
        assertNull(receive(advert(), rssi = -85, fingerprint = ours))
        assertNull(receive(byteArrayOf(0x10, 0x01, 0x00)))
    }

    @Test
    fun `an unconnected pair cannot be ours while ours is connected`() {
        assertNull(receive(advert(activity = 0x00), fingerprint = Fingerprint(isConnectedHere = true)))
        assertNotNull(receive(advert(activity = 0x00), fingerprint = Fingerprint(isConnectedHere = false)))
    }

    @Test
    fun `two similar pairs close by give no answer rather than a wrong one`() {
        assertNotNull(receive(advert(), address = "5A:00:00:00:00:01", rssi = -50))
        assertNull(receive(advert(left = 30, right = 30), address = "5A:00:00:00:00:02", rssi = -48))
        assertNull(receive(advert(), address = "5A:00:00:00:00:01", rssi = -50))
    }

    @Test
    fun `a clearly closer pair wins`() {
        receive(advert(left = 30), address = "5A:00:00:00:00:02", rssi = -70)
        assertNotNull(receive(advert(), address = "5A:00:00:00:00:01", rssi = -45))
        assertNull(receive(advert(left = 30), address = "5A:00:00:00:00:02", rssi = -70))
    }

    @Test
    fun `two buds of one pair do not count as two pairs`() {
        assertNotNull(receive(advert(), address = "5A:00:00:00:00:01", rssi = -50))
        assertNotNull(receive(advert(), address = "5A:00:00:00:00:02", rssi = -48))
    }

    @Test
    fun `a new address takes over after the old one fell silent`() {
        assertNotNull(receive(advert(), address = "5A:00:00:00:00:01", rssi = -40))
        now += BroadcastMatcher.CANDIDATE_LIFETIME_MILLIS + 1
        assertNotNull(receive(advert(left = 80, right = 70), address = "6B:00:00:00:00:02", rssi = -60))
    }
}
