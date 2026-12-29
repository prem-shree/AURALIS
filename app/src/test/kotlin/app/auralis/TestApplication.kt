/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis

import androidx.test.core.app.ApplicationProvider
import app.auralis.bluetooth.scan.Broadcast
import app.auralis.bluetooth.scan.ScanPace
import app.auralis.data.AppSettings
import app.auralis.data.Sealer
import app.auralis.device.Clock
import app.auralis.device.link.Presence
import app.auralis.device.session.AacpTransport
import app.auralis.device.testing.SimulatedAirPods
import app.auralis.engine.CaseWait
import app.auralis.engine.Surroundings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler

/**
 * The real application with two replacements: the radio is a [SimulatedSurroundings], and time only
 * passes when a test calls [advance]. Results say nothing about real AirPods.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TestApplication : AuralisApplication() {
    val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    val surroundings = SimulatedSurroundings(CoroutineScope(SupervisorJob() + dispatcher))

    override fun createGraph() = AppGraph(
        context = this,
        dispatcher = dispatcher,
        storage = dispatcher,
        surroundings = surroundings,
        sealer = PlainSealer,
        clock = Clock { START_OF_TIME + scheduler.currentTime },
    )

    fun advance(millis: Long = 0) {
        scheduler.advanceTimeBy(millis)
        scheduler.runCurrent()
    }

    /** Setup done, accessory chosen and connected. */
    fun connectAccessory(settings: AppSettings = AppSettings(), configure: SimulatedAirPods.() -> Unit = {}): SimulatedAirPods {
        surroundings.configure = configure
        graph.engine.updateSettings { settings.copy(hasFinishedSetup = true) }
        graph.engine.choose(ADDRESS, "Test AirPods")
        surroundings.presence.value = Presence.HERE
        advance(3_000)
        return surroundings.accessory
    }

    companion object {
        const val ADDRESS = "00:11:22:33:44:55"

        /** 29 December 2026, noon UTC. */
        const val START_OF_TIME = 1_798_545_600_000L

        val current: TestApplication get() = ApplicationProvider.getApplicationContext()
    }
}

class SimulatedSurroundings(private val scope: CoroutineScope) : Surroundings {
    val presence = MutableStateFlow(Presence.AWAY)
    val broadcasts = MutableSharedFlow<Broadcast>(extraBufferCapacity = 64)
    var configure: SimulatedAirPods.() -> Unit = {}
    lateinit var accessory: SimulatedAirPods

    var acceptsConnect = true
    var answersConnect = true
    val scans = mutableListOf<ScanPace>()
    var activeScans = 0
    var systemName: String? = null

    /** Every change of what Android was asked to wait for; null means nothing. */
    val caseWaits = mutableListOf<CaseWait?>()

    override fun presence(address: Flow<String?>): Flow<Presence> = combine(address, presence) { chosen, presence ->
        if (chosen == null && (presence == Presence.AWAY || presence == Presence.HERE)) Presence.NOT_CHOSEN else presence
    }

    override fun broadcasts(pace: ScanPace): Flow<Broadcast> = broadcasts.onStart {
        scans += pace
        activeScans += 1
    }.onCompletion { activeScans -= 1 }

    override fun transport(address: String): AacpTransport = SimulatedAirPods(scope).apply(configure).also { accessory = it }

    override suspend fun connect(address: String): Boolean {
        delay(800)
        if (acceptsConnect && answersConnect) presence.value = Presence.HERE
        return acceptsConnect
    }

    override suspend fun disconnect(address: String): Boolean {
        presence.value = Presence.AWAY
        return true
    }

    override fun waitForCase(wait: CaseWait?) {
        caseWaits += wait
    }

    override fun renameInSystem(address: String, name: String) {
        systemName = name
    }
}

/** Robolectric has no Android keystore. */
object PlainSealer : Sealer {
    override fun seal(plain: ByteArray): String = plain.joinToString(",")
    override fun open(sealed: String): ByteArray = sealed.split(',').map(String::toByte).toByteArray()
}
