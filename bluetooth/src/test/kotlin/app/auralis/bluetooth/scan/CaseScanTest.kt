/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.scan

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.device.diagnostics.Journal
import app.auralis.device.model.AirPodsModel
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.proximity.ProximityAdvert
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
class CaseScanTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val adapter: BluetoothAdapter = application.getSystemService<BluetoothManager>()!!.adapter
    private val scan = CaseScan(BluetoothAccess(application), Journal.None)
    private val onHit = PendingIntent.getBroadcast(application, 0, Intent("hit").setPackage(application.packageName), PendingIntent.FLAG_MUTABLE)
    private val active get() = shadowOf(adapter.bluetoothLeScanner).activeScans

    @Before
    fun setUp() {
        shadowOf(application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        shadowOf(adapter).setEnabled(true)
    }

    private fun advert(status: Int, lid: Int, model: Int = AirPodsModel.AIRPODS_4_ANC.broadcastId) =
        byteArrayOf(0x07, 25, 0x01, model.toByte(), (model shr 8).toByte(), status.toByte(), 0x98.toByte(), 0x36, lid.toByte(), 0, 0) + ByteArray(16)

    /** Packs manufacturer data the way it arrives over the air, and has Android itself unpack it. */
    private fun result(data: ByteArray, company: Int = ProximityAdvert.COMPANY_ID, ageMillis: Long = 0): ScanResult {
        val raw = byteArrayOf((data.size + 3).toByte(), 0xFF.toByte(), company.toByte(), (company shr 8).toByte()) + data
        val record: ScanRecord = ReflectionHelpers.callStaticMethod(ScanRecord::class.java, "parseFromBytes", ClassParameter.from(ByteArray::class.java, raw))
        val heardAt = SystemClock.elapsedRealtimeNanos() - ageMillis * 1_000_000
        return ScanResult(adapter.getRemoteDevice("5A:00:00:00:00:01"), 0, 0, 0, 0, 0, -48, 0, record, heardAt)
    }

    private fun matches(result: ScanResult, modelId: Int? = AirPodsModel.AIRPODS_4_ANC.broadcastId) = CaseScan.filters(modelId).any { it.matches(result) }

    @Test
    fun `Android's filter and our parser agree on what an open lid is`() {
        for (status in 0..0xFF) for (lid in listOf(0x00, 0x08, 0x31, 0x39, 0xF7, 0xFF)) {
            val data = advert(status, lid)
            val isOpen = ProximityAdvert.parse(data)!!.lid == LidState.OPEN
            assertEquals("status %02x, lid %02x".format(status, lid), isOpen, matches(result(data)))
        }
    }

    @Test
    fun `other models, companies and messages do not wake the app`() {
        val open = advert(status = 0x64, lid = 0x31)
        assertTrue(matches(result(open)))
        val other = advert(status = 0x64, lid = 0x31, model = AirPodsModel.AIRPODS_PRO_3.broadcastId)
        assertFalse(matches(result(other)))
        assertTrue("unless the model is not known yet", matches(result(other), modelId = null))
        assertFalse(matches(result(open, company = 0x0075)))
        assertFalse("another kind of message", matches(result(open.copyOf().also { it[0] = 0x10 })))
        assertFalse("pairing mode", matches(result(open.copyOf().also { it[2] = 0x07 })))
    }

    @Test
    fun `arming again replaces the scan, disarming ends it`() {
        assertTrue(scan.arm(null, onHit))
        assertTrue(scan.arm(AirPodsModel.AIRPODS_4_ANC.broadcastId, onHit))
        assertEquals(1, active.size)
        assertEquals(CaseScan.filters(AirPodsModel.AIRPODS_4_ANC.broadcastId), active.single().scanFilters())
        scan.disarm(onHit)
        assertTrue(active.isEmpty())
    }

    @Test
    fun `without permission or Bluetooth nothing is armed`() {
        shadowOf(application).denyPermissions(Manifest.permission.BLUETOOTH_SCAN)
        assertFalse(scan.arm(null, onHit))
        shadowOf(application).grantPermissions(Manifest.permission.BLUETOOTH_SCAN)
        shadowOf(adapter).setEnabled(false)
        assertFalse(scan.arm(null, onHit))
        scan.disarm(onHit)
    }

    @Test
    @Config(sdk = [30])
    fun `Android 11 would need the location at all times, so there it stays off`() {
        shadowOf(application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        assertFalse(scan.arm(null, onHit))
    }

    @Test
    fun `old news is dropped, and recent news dated back`() {
        // Seen on an emulator: matches queued up for minutes while the app was busy with earlier ones.
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        val open = advert(status = 0x64, lid = 0x31)
        fun hit(ageMillis: Long) = Intent().putParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, arrayListOf(result(open, ageMillis = ageMillis)))
        assertTrue(CaseScan.read(hit(ageMillis = 200_000), { 1_000_000 }, Journal.None).isEmpty())
        assertEquals(998_500, CaseScan.read(hit(ageMillis = 1_500), { 1_000_000 }, Journal.None).single().at)
    }

    @Test
    fun `what Android delivers is unpacked, errors are not`() {
        val open = advert(status = 0x64, lid = 0x31)
        val hit = Intent().putParcelableArrayListExtra(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, arrayListOf(result(open), result(open, company = 0x0075)))
        val broadcast = CaseScan.read(hit, { 42 }, Journal.None).single()
        assertEquals("5A:00:00:00:00:01", broadcast.address)
        assertEquals(-48, broadcast.rssi)
        assertEquals(42, broadcast.at)
        assertArrayEquals(open, broadcast.data)
        assertTrue(CaseScan.read(Intent().putExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 2), { 42 }, Journal.None).isEmpty())
        assertTrue(CaseScan.read(Intent(), { 42 }, Journal.None).isEmpty())
    }
}
