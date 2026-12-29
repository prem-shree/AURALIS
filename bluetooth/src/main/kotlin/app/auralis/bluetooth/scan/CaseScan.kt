/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.scan

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.core.content.IntentCompat
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.device.Clock
import app.auralis.device.diagnostics.Journal
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.protocol.proximity.ProximityAdvert

/**
 * Lets Android wake the app when a case is opened nearby.
 *
 * The scan belongs to the system: it goes on while the app is not running, and needs no service or
 * notification. Its filter matches a single bit pattern, "a bud in a case of this model reports an
 * open lid", which most phones check in the Bluetooth chip. Closed cases, other models and other
 * devices do not wake anything.
 *
 * Each match is delivered by itself, several per second while a case stays open, so the receiver has
 * to be quick. The scan ends with a restart of the phone or of Bluetooth and has to be armed again.
 */
class CaseScan(private val bluetooth: BluetoothAccess, private val journal: Journal) {

    /** @param modelId limits the scan to one product; null accepts every model */
    @SuppressLint("MissingPermission") // guarded by canScan
    fun arm(modelId: Int?, onHit: PendingIntent): Boolean {
        val scanner = bluetooth.adapter?.bluetoothLeScanner
        if (!isSupported || scanner == null || !bluetooth.isEnabled || !bluetooth.canScan) return false
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
        val status = try {
            // One scan per intent. An earlier one may still have another filter.
            scanner.stopScan(onHit)
            scanner.startScan(filters(modelId), settings, onHit)
        } catch (e: RuntimeException) {
            journal.record(JournalCategory.SCAN, "Cannot wait for the case: ${e.javaClass.simpleName}")
            return false
        }
        val isArmed = status == 0
        journal.record(JournalCategory.SCAN, if (isArmed) "Waiting for the case to be opened" else "Cannot wait for the case: code $status")
        return isArmed
    }

    @SuppressLint("MissingPermission")
    fun disarm(onHit: PendingIntent) {
        try {
            bluetooth.adapter?.bluetoothLeScanner?.stopScan(onHit)
        } catch (_: RuntimeException) {
            // Bluetooth is off or the permission is gone, and the scan with it.
        }
    }

    companion object {
        /**
         * Android 10 and 11 hand scan results to background apps only with permission to track the
         * location at all times. That would be out of proportion for this.
         */
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
        val isSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        private const val HEADER = 9
        private const val STATUS = 5
        private const val LID = 8
        private const val SENDER_IN_CASE = 0x40
        private const val BOTH_IN_CASE = 0x04
        private const val LID_CLOSED = 0x08

        /**
         * One filter per way in which [ProximityAdvert.lid] is trustworthy. Bytes: type, length,
         * sub-type, model (2), status, bud levels, case level, lid.
         */
        fun filters(modelId: Int?): List<ScanFilter> = listOf(SENDER_IN_CASE, BOTH_IN_CASE).map { inCase ->
            val data = ByteArray(HEADER)
            val mask = ByteArray(HEADER)
            fun expect(index: Int, value: Int, bits: Int = 0xFF) {
                data[index] = value.toByte()
                mask[index] = bits.toByte()
            }
            expect(0, ProximityAdvert.MESSAGE_TYPE)
            expect(2, ProximityAdvert.BUDS_STATUS)
            if (modelId != null) {
                expect(3, modelId and 0xFF)
                expect(4, modelId shr 8)
            }
            expect(STATUS, inCase, bits = inCase)
            expect(LID, 0, bits = LID_CLOSED)
            ScanFilter.Builder().setManufacturerData(ProximityAdvert.COMPANY_ID, data, mask).build()
        }

        /** Unpacks what Android delivers to the receiver behind the pending intent. */
        fun read(intent: Intent, clock: Clock, journal: Journal): List<Broadcast> {
            val error = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0)
            if (error != 0) {
                journal.record(JournalCategory.SCAN, "Waiting for the case ended with code $error")
                return emptyList()
            }
            val results = IntentCompat.getParcelableArrayListExtra(intent, BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT, ScanResult::class.java)
            return results.orEmpty().mapNotNull { it.toBroadcast(clock) }
        }
    }
}

/**
 * Null when it is not from Apple or old news. Android queues results for an app that is busy or
 * frozen, and a lid that was open minutes ago must not be mistaken for one that is open now.
 */
internal fun ScanResult.toBroadcast(clock: Clock): Broadcast? {
    val data = scanRecord?.getManufacturerSpecificData(ProximityAdvert.COMPANY_ID) ?: return null
    val age = (SystemClock.elapsedRealtimeNanos() - timestampNanos) / 1_000_000
    return if (age > MAXIMUM_AGE_MILLIS) null else Broadcast(device.address, rssi, data, clock.now() - age.coerceAtLeast(0))
}

private const val MAXIMUM_AGE_MILLIS = 4_000L
