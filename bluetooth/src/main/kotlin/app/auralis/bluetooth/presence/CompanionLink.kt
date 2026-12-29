/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.presence

import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.ObservingDevicePresenceRequest
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.getSystemService
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory

/**
 * Registers Auralis as companion app of the accessory.
 *
 * It is optional. With it, Android starts the app when the accessory connects, lets it keep running
 * in the background, and allows renaming the accessory in the system.
 */
class CompanionLink(private val context: Context, private val journal: Journal) {
    private val manager: CompanionDeviceManager? =
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) context.getSystemService()
        else null

    val isSupported: Boolean get() = manager != null

    fun isLinked(address: String): Boolean = linkedAddresses().any { it.equals(address, ignoreCase = true) }

    private fun linkedAddresses(): List<String> {
        val companions = manager ?: return emptyList()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            companions.myAssociations.mapNotNull { it.deviceMacAddress?.toString() }
        } else {
            @Suppress("DEPRECATION")
            companions.associations
        }
    }

    /**
     * Android shows its own confirmation, which [onConfirmationReady] has to launch. The accessory
     * must be paired already; then no search is involved.
     */
    fun request(address: String, onConfirmationReady: (IntentSender) -> Unit, onLinked: () -> Unit, onFailure: () -> Unit) {
        val companions = manager ?: return onFailure()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address).build())
            .setSingleDevice(true)
            .build()
        val callback = object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = onConfirmationReady(intentSender)

            @Deprecated("Replaced by onAssociationPending in Android 13")
            override fun onDeviceFound(intentSender: IntentSender) = onConfirmationReady(intentSender)

            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                journal.record(JournalCategory.STATE, "Registered as companion app")
                onLinked()
            }

            override fun onFailure(error: CharSequence?) {
                journal.record(JournalCategory.ERROR, "Companion registration failed: $error")
                onFailure()
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                companions.associate(request, context.mainExecutor, callback)
            } else {
                companions.associate(request, callback, null)
            }
        } catch (e: IllegalStateException) {
            // Some vendors ship the feature flag without the service behind it.
            journal.record(JournalCategory.ERROR, "Companion registration is not available: ${e.message}")
            onFailure()
        }
    }

    /** Asks Android to start our companion service whenever the accessory connects. */
    fun observePresence(address: String) {
        val companions = manager ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !isLinked(address)) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                val association = companions.myAssociations.firstOrNull { it.deviceMacAddress?.toString().equals(address, ignoreCase = true) }
                    ?: return
                companions.startObservingDevicePresence(ObservingDevicePresenceRequest.Builder().setAssociationId(association.id).build())
            } else {
                @Suppress("DEPRECATION")
                companions.startObservingDevicePresence(address)
            }
        } catch (e: RuntimeException) {
            journal.record(JournalCategory.COMPATIBILITY, "Presence cannot be observed: ${e.javaClass.simpleName}")
        }
    }

    /** Shows [name] in Android's Bluetooth settings too. Requires being linked since Android 12. */
    fun rename(device: BluetoothDevice, name: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            device.setAlias(name) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            false
        }
    } catch (_: SecurityException) {
        false
    }
}
