/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.presence

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.bluetooth.transport.HiddenApi
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.reflect.InvocationTargetException
import kotlin.coroutines.resume

/**
 * Connects the accessory to this phone, as a tap in Android's Bluetooth settings would.
 *
 * Android 17 lets the companion app of a device do this officially. Older versions need the hidden
 * method behind the settings page.
 */
class AudioConnector(
    private val context: Context,
    private val bluetooth: BluetoothAccess,
    private val journal: Journal,
) {
    /**
     * True when Android took the request. Whether the accessory answers is another matter and shows
     * in its presence a few seconds later.
     */
    suspend fun connect(address: String): Boolean {
        val device = usableDevice(address) ?: return false
        return askAndroid(device, shouldConnect = true) || connectThroughMediaProfile(device)
    }

    /**
     * Only possible where Android offers it. The older way ends music but leaves calls connected,
     * which is worse than sending the user to the Bluetooth settings.
     */
    fun disconnect(address: String): Boolean {
        val device = usableDevice(address) ?: return false
        return askAndroid(device, shouldConnect = false)
    }

    private fun usableDevice(address: String): BluetoothDevice? =
        if (bluetooth.canConnect && bluetooth.isEnabled) bluetooth.device(address) else null

    /** Requires Android 17 and being registered as companion app. */
    @SuppressLint("MissingPermission") // guarded by canConnect
    private fun askAndroid(device: BluetoothDevice, shouldConnect: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return false
        val status = try {
            if (shouldConnect) device.connect() else device.disconnect()
        } catch (_: SecurityException) {
            BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ALLOWED
        }
        journal.record(JournalCategory.LINK, "Asked Android to ${if (shouldConnect) "connect" else "disconnect"} the accessory: status $status")
        return status == BluetoothStatusCodes.SUCCESS
    }

    @SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi")
    private suspend fun connectThroughMediaProfile(device: BluetoothDevice): Boolean {
        HiddenApi.isUnlocked
        val profile = withTimeoutOrNull(PROFILE_TIMEOUT_MILLIS) { mediaProfile() } ?: return false
        return try {
            val accepted = BluetoothA2dp::class.java.getMethod("connect", BluetoothDevice::class.java).invoke(profile, device) == true
            journal.record(JournalCategory.LINK, "Asked the media profile to connect: ${if (accepted) "accepted" else "declined"}")
            accepted
        } catch (e: ReflectiveOperationException) {
            val cause = (e as? InvocationTargetException)?.cause ?: e
            journal.record(JournalCategory.COMPATIBILITY, "Android does not let apps connect audio: ${cause.javaClass.simpleName}")
            false
        } finally {
            bluetooth.adapter?.closeProfileProxy(BluetoothProfile.A2DP, profile)
        }
    }

    private suspend fun mediaProfile(): BluetoothProfile? = suspendCancellableCoroutine { continuation ->
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (continuation.isActive) continuation.resume(proxy)
                else bluetooth.adapter?.closeProfileProxy(profile, proxy)
            }

            override fun onServiceDisconnected(profile: Int) = Unit
        }
        val isRequested = bluetooth.adapter?.getProfileProxy(context, listener, BluetoothProfile.A2DP) == true
        if (!isRequested) continuation.resume(null)
    }

    private companion object {
        const val PROFILE_TIMEOUT_MILLIS = 3_000L
    }
}
