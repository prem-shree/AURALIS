/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.companion.DevicePresenceEvent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.IntentCompat
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.graph
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting

/**
 * Exists to have the process started: after a reboot, after an update, and when a Bluetooth device
 * connects. The application object does the rest.
 */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.graph.log.record(JournalCategory.STATE, "Woken by ${intent.action?.substringAfterLast('.')}")
        if (intent.action == BluetoothDevice.ACTION_ACL_CONNECTED) {
            IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                ?.let { context.graph.engine.onDeviceConnected(it.address) }
        }
        context.graph.presenceMonitor.refresh()
    }
}

/** Buttons in the notification and on the widget. */
class ModeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val mode = ListeningMode.entries.find { it.name == intent.getStringExtra(EXTRA_MODE) } ?: return
        context.graph.engine.request(Setting.Mode, mode)
    }

    companion object {
        private const val EXTRA_MODE = "mode"

        fun intent(context: Context, mode: ListeningMode): PendingIntent = PendingIntent.getBroadcast(
            context,
            mode.ordinal,
            Intent(context, ModeReceiver::class.java).putExtra(EXTRA_MODE, mode.name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

/** Bound by Android while the registered accessory is connected, which wakes the app in time. */
@RequiresApi(Build.VERSION_CODES.S)
class CompanionService : CompanionDeviceService() {
    override fun onDevicePresenceEvent(event: DevicePresenceEvent) = refresh()

    @Deprecated("Replaced by onDevicePresenceEvent in Android 16")
    override fun onDeviceAppeared(associationInfo: AssociationInfo) = refresh()

    @Deprecated("Replaced by onDevicePresenceEvent in Android 16")
    override fun onDeviceDisappeared(associationInfo: AssociationInfo) = refresh()

    @Deprecated("Used by Android 12 only")
    override fun onDeviceAppeared(address: String) = refresh()

    @Deprecated("Used by Android 12 only")
    override fun onDeviceDisappeared(address: String) = refresh()

    private fun refresh() = graph.presenceMonitor.refresh()
}
