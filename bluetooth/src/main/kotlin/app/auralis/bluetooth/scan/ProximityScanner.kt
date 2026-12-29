/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.scan

import android.annotation.SuppressLint
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.device.Clock
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.protocol.proximity.CaseAdvert
import app.auralis.protocol.proximity.ProximityAdvert
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.IOException

enum class ScanPace(internal val mode: Int) {
    /** Somebody is looking at the screen. */
    WATCHED(ScanSettings.SCAN_MODE_BALANCED),

    /** Only the case level is of interest, and it changes slowly. */
    BACKGROUND(ScanSettings.SCAN_MODE_LOW_POWER),
}

class ScanException(message: String) : IOException(message)

/** Receives the status broadcasts of all AirPods nearby. */
class ProximityScanner(
    private val bluetooth: BluetoothAccess,
    private val clock: Clock,
    private val journal: Journal,
) {
    /**
     * Scans while collected. Ends at once when scanning is impossible, and fails with
     * [ScanException] when Android stops the scan.
     */
    @SuppressLint("MissingPermission") // guarded by canScan
    fun broadcasts(pace: ScanPace): Flow<Broadcast> = callbackFlow {
        val scanner = bluetooth.adapter?.bluetoothLeScanner
        if (scanner == null || !bluetooth.canScan) {
            journal.record(JournalCategory.SCAN, "Scanning is not possible at the moment")
            close()
            return@callbackFlow
        }
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = forward(result)

            override fun onBatchScanResults(results: List<ScanResult>) = results.forEach(::forward)

            override fun onScanFailed(errorCode: Int) {
                close(ScanException("Android refused the scan with code $errorCode"))
            }

            private fun forward(result: ScanResult) {
                val data = result.scanRecord?.getManufacturerSpecificData(ProximityAdvert.COMPANY_ID) ?: return
                trySend(Broadcast(result.device.address, result.rssi, data, clock.now()))
            }
        }
        val settings = ScanSettings.Builder().setScanMode(pace.mode).build()
        try {
            scanner.startScan(filters, settings, callback)
        } catch (e: RuntimeException) {
            // Bluetooth was switched off or the permission withdrawn a moment ago.
            close(ScanException("The scan could not start: ${e.javaClass.simpleName}"))
            return@callbackFlow
        }
        journal.record(JournalCategory.SCAN, "Scan started (${pace.name.lowercase()})")
        awaitClose {
            try {
                scanner.stopScan(callback)
            } catch (_: RuntimeException) {
                // Turning Bluetooth off ends the scan by itself.
            }
            journal.record(JournalCategory.SCAN, "Scan stopped")
        }
    }

    private companion object {
        /** Matched in hardware on most phones, so other devices nearby do not wake the app. */
        val filters: List<ScanFilter> = listOf(ProximityAdvert.BUDS_STATUS, CaseAdvert.CASE_STATUS).map { subType ->
            ScanFilter.Builder()
                .setManufacturerData(
                    ProximityAdvert.COMPANY_ID,
                    byteArrayOf(ProximityAdvert.MESSAGE_TYPE.toByte(), 0, subType.toByte()),
                    // The length in between varies.
                    byteArrayOf(-1, 0, -1),
                )
                .build()
        }
    }
}
