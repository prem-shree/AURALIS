/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import app.auralis.bluetooth.scan.CaseScan
import app.auralis.graph
import kotlinx.coroutines.launch

/** Android delivers here what its scan for opened cases has found, starting the app if necessary. */
class CaseScanReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val graph = context.graph
        val broadcasts = CaseScan.read(intent, graph.clock, graph.log)
        if (broadcasts.isEmpty()) return
        // Android delivers the next match only after this one is finished, so nothing may linger here.
        val pending = goAsync()
        graph.scope.launch {
            try {
                graph.engine.onBackgroundBroadcasts(broadcasts)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Mutable, because Android adds the results to it. It can only reach this receiver. */
        fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, CaseScanReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
        )
    }
}
