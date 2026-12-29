/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.presence

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.bluetooth.transport.ClassicSockets
import app.auralis.device.link.Presence
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PresenceMonitorTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val adapter: BluetoothAdapter = application.getSystemService<BluetoothManager>()!!.adapter
    private val access = BluetoothAccess(application)
    private val monitor = PresenceMonitor(application, access)
    private val address = "00:11:22:33:44:55"
    private val device: BluetoothDevice = adapter.getRemoteDevice(address)
    private val chosen = MutableStateFlow<String?>(null)
    private val seen = mutableListOf<Presence>()

    @Before
    fun setUp() {
        shadowOf(application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        shadowOf(adapter).setEnabled(true)
    }

    private fun TestScope.observe() {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { monitor.presence(chosen).toList(seen) }
    }

    private fun setLinked(linked: Boolean) {
        shadowOf(device).setConnected(linked)
        broadcast(if (linked) BluetoothDevice.ACTION_ACL_CONNECTED else BluetoothDevice.ACTION_ACL_DISCONNECTED)
    }

    private fun broadcast(action: String) {
        application.sendBroadcast(Intent(action).putExtra(BluetoothDevice.EXTRA_DEVICE, device))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `it follows the accessory`() = runTest {
        observe()
        chosen.value = address
        setLinked(true)
        setLinked(false)
        assertEquals(listOf(Presence.NOT_CHOSEN, Presence.AWAY, Presence.HERE, Presence.AWAY), seen)
    }

    @Test
    fun `an accessory that is connected already is noticed at once`() = runTest {
        shadowOf(device).setConnected(true)
        chosen.value = address
        observe()
        assertEquals(listOf(Presence.HERE), seen)
    }

    @Test
    fun `turning Bluetooth off outranks everything`() = runTest {
        chosen.value = address
        shadowOf(device).setConnected(true)
        observe()
        shadowOf(adapter).setEnabled(false)
        broadcast(BluetoothAdapter.ACTION_STATE_CHANGED)
        assertEquals(listOf(Presence.HERE, Presence.BLUETOOTH_OFF), seen)
    }

    @Test
    fun `a granted permission is picked up on refresh`() = runTest {
        shadowOf(application).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        chosen.value = address
        observe()
        assertEquals(listOf(Presence.NOT_PERMITTED), seen)
        shadowOf(application).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        monitor.refresh()
        assertEquals(listOf(Presence.NOT_PERMITTED, Presence.AWAY), seen)
    }

    @Test
    fun `only accessories with the control service are offered`() {
        val speaker = adapter.getRemoteDevice("00:11:22:33:44:66")
        shadowOf(device).setName("My buds")
        shadowOf(device).setUuids(arrayOf(ParcelUuid(ClassicSockets.CONTROL_SERVICE)))
        shadowOf(speaker).setName("Speaker")
        shadowOf(speaker).setUuids(arrayOf(ParcelUuid.fromString("0000110B-0000-1000-8000-00805F9B34FB")))
        shadowOf(adapter).setBondedDevices(setOf(device, speaker))
        assertEquals(listOf("My buds"), access.pairedAccessories().map { it.name })
        assertFalse("personal data stays out of logs", access.pairedAccessories().toString().contains("My buds"))
    }

    @Test
    fun `an accessory without cached services is recognised by name`() {
        shadowOf(device).setName("Kim's AirPods")
        shadowOf(adapter).setBondedDevices(setOf(device))
        assertEquals(1, access.pairedAccessories().size)
    }

    @Test
    fun `without permission nothing is listed`() {
        shadowOf(device).setName("Kim's AirPods")
        shadowOf(adapter).setBondedDevices(setOf(device))
        shadowOf(application).denyPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        assertTrue(access.pairedAccessories().isEmpty())
    }
}
