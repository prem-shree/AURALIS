/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import androidx.core.content.getSystemService
import app.auralis.bluetooth.transport.ClassicSockets
import app.auralis.bluetooth.transport.HiddenApi

/** An AirPods-like accessory that is paired with this phone. */
data class PairedAccessory(val address: String, val name: String, val isConnected: Boolean) {
    /** Address and name are personal data; keep them out of logs. */
    override fun toString(): String = "PairedAccessory(isConnected=$isConnected)"
}

/** Adapter, permissions and paired devices in one place. */
class BluetoothAccess(private val context: Context) {
    val adapter: BluetoothAdapter? = context.getSystemService<BluetoothManager>()?.adapter

    val isEnabled: Boolean get() = adapter?.isEnabled == true

    /** What Android wants the user to grant before anything works. */
    val connectPermissions: List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            emptyList()
        }

    /** Before Android 12 scanning needs location, although Auralis never looks at a location. */
    val scanPermissions: List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) connectPermissions
        else listOf(Manifest.permission.ACCESS_FINE_LOCATION)

    val canConnect: Boolean get() = connectPermissions.all(::isGranted)

    /** Everything the user has to agree to. */
    val isPermitted: Boolean get() = canConnect && scanPermissions.all(::isGranted)

    /** Before Android 12 the location switch has to be on as well. */
    val canScan: Boolean
        get() = isPermitted &&
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || context.getSystemService<LocationManager>()?.isLocationEnabled == true)

    private fun isGranted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Null for an address that Android considers malformed. */
    fun device(address: String): BluetoothDevice? =
        if (BluetoothAdapter.checkBluetoothAddress(address)) adapter?.getRemoteDevice(address) else null

    /** Paired accessories that offer the control service, connected ones first. */
    @SuppressLint("MissingPermission") // guarded by canConnect
    fun pairedAccessories(): List<PairedAccessory> {
        if (!canConnect || !isEnabled) return emptyList()
        return adapter?.bondedDevices.orEmpty()
            .filter(::looksLikeAirPods)
            .map { PairedAccessory(it.address, nameOf(it), isConnected(it)) }
            .sortedWith(compareByDescending<PairedAccessory> { it.isConnected }.thenBy { it.name })
    }

    /** The name given on this phone, if there is one. Android 10 does not tell apps about it. */
    @SuppressLint("MissingPermission")
    private fun nameOf(device: BluetoothDevice): String {
        val alias = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) device.alias else null
        return alias ?: device.name ?: "AirPods"
    }

    @SuppressLint("MissingPermission")
    private fun looksLikeAirPods(device: BluetoothDevice): Boolean {
        val services = device.uuids
        // Android may not have cached the services of a device it paired long ago.
        if (services.isNullOrEmpty()) return device.name?.contains("AirPods", ignoreCase = true) == true
        return services.any { it.uuid == ClassicSockets.CONTROL_SERVICE }
    }

    /** Whether any link to [device] exists. Android offers this only as a hidden method. */
    @SuppressLint("DiscouragedPrivateApi")
    fun isConnected(device: BluetoothDevice): Boolean {
        HiddenApi.isUnlocked
        return try {
            BluetoothDevice::class.java.getMethod("isConnected").invoke(device) == true
        } catch (_: ReflectiveOperationException) {
            false
        }
    }
}
