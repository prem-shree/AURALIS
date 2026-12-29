/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.core.content.getSystemService
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import app.auralis.background.CaseScanReceiver
import app.auralis.bluetooth.BluetoothAccess
import app.auralis.bluetooth.presence.AudioConnector
import app.auralis.bluetooth.presence.CompanionLink
import app.auralis.bluetooth.presence.PresenceMonitor
import app.auralis.bluetooth.scan.CaseScan
import app.auralis.bluetooth.scan.ProximityScanner
import app.auralis.data.AccessoryStore
import app.auralis.data.KeystoreSealer
import app.auralis.data.Sealer
import app.auralis.data.SettingsStore
import app.auralis.device.Clock
import app.auralis.device.diagnostics.EventLog
import app.auralis.engine.AccessoryEngine
import app.auralis.engine.BluetoothSurroundings
import app.auralis.engine.PhoneControls
import app.auralis.engine.Surroundings
import app.auralis.popup.ScreenState
import app.auralis.system.PhoneAssistant
import app.auralis.system.PhoneCalls
import app.auralis.system.PhoneMedia
import app.auralis.system.PhoneVolume
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Wires the app together. The object graph is small and lives as long as the process, so a few
 * constructor calls do the job of a dependency injection framework.
 *
 * @param surroundings replaced in tests; null means the phone's Bluetooth
 */
class AppGraph(
    context: Context,
    dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    storage: CoroutineDispatcher = Dispatchers.IO,
    surroundings: Surroundings? = null,
    sealer: Sealer = KeystoreSealer(),
    val clock: Clock = Clock.System,
) {
    private val context = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + dispatcher)

    val log = EventLog(clock)
    val screens = ScreenState()

    val bluetooth = BluetoothAccess(this.context)
    val presenceMonitor = PresenceMonitor(this.context, bluetooth)
    val companion = CompanionLink(this.context, log)

    private val storageScope = CoroutineScope(SupervisorJob() + storage)
    val settings = SettingsStore(openStore("settings"))
    val accessories = AccessoryStore(openStore("accessory"), sealer)

    private fun openStore(name: String) = PreferenceDataStoreFactory.create(scope = storageScope) { context.preferencesDataStoreFile(name) }

    private val audio = checkNotNull(this.context.getSystemService<AudioManager>())
    val calls = PhoneCalls(this.context, audio, log)

    val engine = AccessoryEngine(
        scope = scope,
        surroundings = surroundings ?: BluetoothSurroundings(
            bluetooth = bluetooth,
            monitor = presenceMonitor,
            scanner = ProximityScanner(bluetooth, clock, log),
            connector = AudioConnector(this.context, bluetooth, log),
            companion = companion,
            caseScan = CaseScan(bluetooth, log),
            onCaseHit = CaseScanReceiver.pendingIntent(this.context),
            journal = log,
        ),
        accessories = accessories,
        preferences = settings,
        phone = PhoneControls(
            media = PhoneMedia(audio),
            volume = PhoneVolume(audio, log),
            calls = calls,
            assistant = PhoneAssistant(this.context, log),
        ),
        clock = clock,
        journal = log,
        build = Build.DISPLAY.orEmpty(),
    )
}
