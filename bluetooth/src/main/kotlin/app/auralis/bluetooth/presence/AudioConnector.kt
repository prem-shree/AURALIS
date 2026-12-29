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
    suspend fun connect(address: String): Boolean = request(address, "connect")

    suspend fun disconnect(address: String): Boolean = request(address, "disconnect")

    @SuppressLint("MissingPermission") // guarded by canConnect
    private suspend fun request(address: String, action: String): Boolean {
        val device = bluetooth.device(address)
        if (!bluetooth.canConnect || !bluetooth.isEnabled || device == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            val status = try {
                if (action == "connect") device.connect() else device.disconnect()
            } catch (_: SecurityException) {
                BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ALLOWED
            }
            journal.record(JournalCategory.LINK, "Asked Android to $action the accessory: status $status")
            if (status == BluetoothStatusCodes.SUCCESS) return true
        }
        return requestThroughMediaProfile(device, action)
    }

    @SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi")
    private suspend fun requestThroughMediaProfile(device: BluetoothDevice, action: String): Boolean {
        HiddenApi.isUnlocked
        val profile = withTimeoutOrNull(PROFILE_TIMEOUT_MILLIS) { mediaProfile() } ?: return false
        return try {
            val accepted = BluetoothA2dp::class.java.getMethod(action, BluetoothDevice::class.java).invoke(profile, device) == true
            journal.record(JournalCategory.LINK, "Asked the media profile to $action: ${if (accepted) "accepted" else "declined"}")
            accepted
        } catch (e: ReflectiveOperationException) {
            val cause = (e as? InvocationTargetException)?.cause ?: e
            journal.record(JournalCategory.COMPATIBILITY, "Android does not let apps $action audio: ${cause.javaClass.simpleName}")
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
