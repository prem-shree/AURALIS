/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.presence

import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.device.link.Presence
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update

/** Follows whether the chosen accessory is connected to this phone. */
class PresenceMonitor(private val context: Context, private val bluetooth: BluetoothAccess) {
    private val refreshes = MutableStateFlow(0)

    /** Call after something changed that Android does not announce, such as a granted permission. */
    fun refresh() = refreshes.update { it + 1 }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun presence(address: Flow<String?>): Flow<Presence> =
        combine(address.distinctUntilChanged(), refreshes) { chosen, _ -> chosen }
            .flatMapLatest { chosen -> follow(chosen) }
            .distinctUntilChanged()

    private fun follow(address: String?): Flow<Presence> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(evaluate(address))
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            // Backup for phones that deliver link broadcasts late or not at all.
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
        }
        // These broadcasts come from the Bluetooth process, so the receiver has to be exported.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        trySend(evaluate(address))
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate()

    /** Asks the system instead of trusting the content of a broadcast. */
    private fun evaluate(address: String?): Presence {
        if (!bluetooth.canConnect) return Presence.NOT_PERMITTED
        if (!bluetooth.isEnabled) return Presence.BLUETOOTH_OFF
        val device = address?.let(bluetooth::device) ?: return Presence.NOT_CHOSEN
        return if (bluetooth.isConnected(device)) Presence.HERE else Presence.AWAY
    }
}
