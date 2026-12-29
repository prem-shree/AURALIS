/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.engine

import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.bluetooth.presence.AudioConnector
import app.auralis.bluetooth.presence.CompanionLink
import app.auralis.bluetooth.presence.PresenceMonitor
import app.auralis.bluetooth.scan.Broadcast
import app.auralis.bluetooth.scan.CaseScan
import app.auralis.bluetooth.scan.ProximityScanner
import app.auralis.bluetooth.scan.ScanPace
import app.auralis.bluetooth.transport.ClassicSockets
import app.auralis.bluetooth.transport.L2capTransport
import app.auralis.device.diagnostics.Journal
import app.auralis.device.link.Presence
import app.auralis.device.session.AacpTransport
import kotlinx.coroutines.flow.Flow

/** @property modelId product to wait for, or null while the model is not known yet */
data class CaseWait(val modelId: Int?)

/** The radio side of the world, as the engine sees it. Tests put a simulated accessory here. */
interface Surroundings {
    fun presence(address: Flow<String?>): Flow<Presence>
    fun broadcasts(pace: ScanPace): Flow<Broadcast>
    fun transport(address: String): AacpTransport

    /** False when Android did not accept the request. */
    suspend fun connect(address: String): Boolean
    suspend fun disconnect(address: String): Boolean

    /** Has Android wake the app when a matching case is opened. Null ends it. */
    fun waitForCase(wait: CaseWait?)

    /** Changes the name in Android's own Bluetooth list, where allowed. */
    fun renameInSystem(address: String, name: String)
}

/** The real thing. */
class BluetoothSurroundings(
    private val bluetooth: BluetoothAccess,
    private val monitor: PresenceMonitor,
    private val scanner: ProximityScanner,
    private val connector: AudioConnector,
    private val companion: CompanionLink,
    private val caseScan: CaseScan,
    private val onCaseHit: PendingIntent,
    private val journal: Journal,
) : Surroundings {
    override fun presence(address: Flow<String?>): Flow<Presence> = monitor.presence(address)

    override fun broadcasts(pace: ScanPace): Flow<Broadcast> = scanner.broadcasts(pace)

    override fun transport(address: String): AacpTransport = L2capTransport(journal) {
        val adapter = bluetooth.adapter
        val device: BluetoothDevice? = bluetooth.device(address)
        if (adapter == null || device == null) emptyList() else ClassicSockets.variants(device, adapter)
    }

    override suspend fun connect(address: String): Boolean = connector.connect(address)
    override suspend fun disconnect(address: String): Boolean = connector.disconnect(address)

    override fun waitForCase(wait: CaseWait?) {
        if (wait == null) caseScan.disarm(onCaseHit) else caseScan.arm(wait.modelId, onCaseHit)
    }

    override fun renameInSystem(address: String, name: String) {
        bluetooth.device(address)?.let { companion.rename(it, name) }
    }
}
