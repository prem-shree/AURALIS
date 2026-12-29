/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.protocol

import app.auralis.protocol.message.BatteryReading
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import app.auralis.protocol.message.EarFrame
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.Side
import app.auralis.protocol.proximity.CaseAdvert
import app.auralis.protocol.proximity.HostActivity
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.proximity.ProximityAdvert
import app.auralis.protocol.proximity.ResolvableAddress
import app.auralis.protocol.proximity.encryptBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityTest {

    private fun advert(hex: String) = ProximityAdvert.parse(hexToBytes(hex))!!

    @Test
    fun `AirPods 4 ANC, both worn`() {
        val advert = advert(Captures.Advert.AIRPODS_4_ANC_WORN)
        assertEquals(0x201B, advert.modelId)
        assertEquals(Side.RIGHT, advert.primarySide)
        assertEquals(HostActivity.IDLE, advert.activity)
        assertEquals(EarFrame(Placement.IN_EAR, Placement.IN_EAR), advert.wear)
        assertEquals(LidState.UNKNOWN, advert.lid)
        assertEquals(
            listOf(
                BatteryReading(BatterySlot.RIGHT, 100, ChargeState.DISCHARGING),
                BatteryReading(BatterySlot.LEFT, 90, ChargeState.DISCHARGING),
                BatteryReading(BatterySlot.CASE, null, ChargeState.DISCONNECTED),
            ),
            advert.roundedBatteries,
        )
    }

    @Test
    fun `AirPods 4 without ANC are a different product`() {
        val advert = advert(Captures.Advert.AIRPODS_4_WORN)
        assertEquals(0x2019, advert.modelId)
        assertEquals(Side.LEFT, advert.primarySide)
        assertEquals(listOf(30, 30, null), advert.roundedBatteries.map { it.percent })
    }

    @Test
    fun `one bud charging in the case, the other worn`() {
        val advert = advert(Captures.Advert.PRO_3_ONE_IN_CASE)
        assertEquals(Side.RIGHT, advert.primarySide)
        assertEquals(EarFrame(primary = Placement.IN_CASE, secondary = Placement.IN_EAR), advert.wear)
        assertEquals(ChargeState.CHARGING, advert.roundedBatteries[0].charge)
        assertEquals(ChargeState.DISCHARGING, advert.roundedBatteries[1].charge)
        assertEquals(BatteryReading(BatterySlot.CASE, 80, ChargeState.DISCHARGING), advert.roundedBatteries[2])
        assertEquals(HostActivity.MUSIC, advert.activity)
        assertEquals(LidState.OPEN, advert.lid)
    }

    @Test
    fun `messages of the same type with another sub-type are not a status`() {
        assertNull(ProximityAdvert.parse(hexToBytes(Captures.Advert.AIRPODS_4_NOT_A_STATUS)))
    }

    @Test
    fun `a status is found behind other Apple messages`() {
        val nearbyInfo = "10 05 01 18 44 00 00"
        assertEquals(0x201B, advert("$nearbyInfo ${Captures.Advert.AIRPODS_4_ANC_WORN}").modelId)
    }

    @Test
    fun `foreign, short and broken data is ignored`() {
        assertNull(ProximityAdvert.parse(ByteArray(0)))
        assertNull(ProximityAdvert.parse(hexToBytes("10 05 01 18 44 00 00")))
        assertNull(ProximityAdvert.parse(hexToBytes("07 19 01 1B 20")))
    }

    // The published captures come without their keys, so encryption is tested with our own block.

    private val key = ByteArray(16) { (it * 7 + 3).toByte() }

    private fun withEncrypted(hex: String, plain: ByteArray): ByteArray {
        val data = hexToBytes(hex)
        return data.copyOf(data.size - 16) + encryptBlock(plain, key)!!
    }

    private fun plain(vararg start: Int) = ByteArray(16).also { block -> start.forEachIndexed { i, v -> block[i] = v.toByte() } }

    @Test
    fun `the right key reveals exact levels`() {
        val data = withEncrypted(Captures.Advert.AIRPODS_4_ANC_WORN, plain(0, 97, 88, 0xFF))
        assertEquals(
            listOf(
                BatteryReading(BatterySlot.RIGHT, 97, ChargeState.DISCHARGING),
                BatteryReading(BatterySlot.LEFT, 88, ChargeState.DISCHARGING),
                BatteryReading(BatterySlot.CASE, null, ChargeState.DISCONNECTED),
            ),
            ProximityAdvert.parse(data)!!.exactBatteries(key),
        )
    }

    @Test
    fun `exact levels that contradict the public ones mean a foreign key`() {
        val data = withEncrypted(Captures.Advert.AIRPODS_4_ANC_WORN, plain(0, 20, 88, 0xFF))
        assertNull(ProximityAdvert.parse(data)!!.exactBatteries(key))
        assertNull("keys must be 16 bytes", ProximityAdvert.parse(data)!!.exactBatteries(ByteArray(5)))
    }

    @Test
    fun `the case reports its own battery to key holders only`() {
        val block = plain(0, 0x20, 0, 0x80 or 64, 0xFF, 0xFF)
        val data = hexToBytes("07 19 06") + encryptBlock(block, key)!! + ByteArray(8)
        val advert = CaseAdvert.parse(data)!!
        assertEquals(
            BatteryReading(BatterySlot.CASE, 64, ChargeState.CHARGING),
            advert.batteries(key)!!.first { it.slot == BatterySlot.CASE },
        )
        assertNull(advert.batteries(ByteArray(16)))
        assertNull(CaseAdvert.parse(hexToBytes(Captures.Advert.AIRPODS_4_ANC_WORN)))
    }

    @Test
    fun `address resolution matches the Bluetooth Core Specification sample data`() {
        // Vol 3, Part H, Appendix D.7: IRK ec0234a357c8ad05341010a60a397d9b, prand 708194, hash 0dfbaa.
        val identityKey = hexToBytes("ec0234a357c8ad05341010a60a397d9b").reversedArray()
        assertTrue(ResolvableAddress.matches("70:81:94:0D:FB:AA", identityKey))
        assertFalse(ResolvableAddress.matches("70:81:94:0D:FB:AB", identityKey))
        assertFalse(ResolvableAddress.matches("70:81:94:0D:FB:AA", ByteArray(16)))
    }

    @Test
    fun `addresses that cannot be resolvable are rejected early`() {
        assertFalse(ResolvableAddress.matches("F0:81:94:0D:FB:AA", ByteArray(16)))
        assertFalse(ResolvableAddress.matches("not an address", ByteArray(16)))
        assertFalse(ResolvableAddress.matches("70:81:94:0D:FB", ByteArray(16)))
        assertFalse(ResolvableAddress.matches("70:81:94:0D:FB:AA", ByteArray(3)))
    }
}
