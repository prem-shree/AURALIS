/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.link

import app.auralis.device.Clock
import app.auralis.device.diagnostics.EventLog
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.SettingState
import app.auralis.device.session.TransportException
import app.auralis.device.testing.SimulatedAirPods
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Connection lifecycle against [SimulatedAirPods]; no real hardware involved. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccessoryLinkTest {

    private inner class Fixture(scope: TestScope, var hasWorkedBefore: Boolean, val configure: SimulatedAirPods.() -> Unit) {
        val presence = MutableStateFlow(Presence.AWAY)
        val opened = mutableListOf<SimulatedAirPods>()
        val clock = Clock { scope.currentTime }
        val log = EventLog(clock)
        val link = AccessoryLink(
            transports = { SimulatedAirPods(scope.backgroundScope).apply(configure).also(opened::add) },
            presence = presence,
            clock = clock,
            journal = log,
            hasWorkedBefore = { hasWorkedBefore },
        )
        val state get() = link.link.value

        init {
            scope.backgroundScope.launch { link.run() }
        }
    }

    private fun TestScope.fixture(hasWorkedBefore: Boolean = false, configure: SimulatedAirPods.() -> Unit = {}) =
        Fixture(this, hasWorkedBefore, configure).also { runCurrent() }

    @Test
    fun `it connects when the accessory arrives and lets go when it leaves`() = runTest {
        val f = fixture()
        assertEquals(LinkState.Idle(Presence.AWAY), f.state)
        assertTrue("nothing is opened for an absent accessory", f.opened.isEmpty())

        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        assertEquals(LinkState.Ready, f.state)
        assertNotNull(f.link.session.value?.information)

        f.presence.value = Presence.AWAY
        runCurrent()
        assertEquals(LinkState.Idle(Presence.AWAY), f.state)
        assertNull(f.link.session.value)
        assertFalse(f.opened.single().isOpen)
    }

    @Test
    fun `a dropped connection comes back quickly`() = runTest {
        val f = fixture()
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        f.opened.last().drop()
        runCurrent()
        assertEquals(LinkFailure.DROPPED, (f.state as LinkState.Retrying).failure)
        advanceTimeBy(3_000)
        assertEquals(LinkState.Ready, f.state)
        assertEquals(2, f.opened.size)
    }

    @Test
    fun `a phone that never managed to connect stops trying and says why`() = runTest {
        val f = fixture { opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1") }
        f.presence.value = Presence.HERE
        advanceTimeBy(60_000)
        assertEquals(LinkState.Blocked(LinkFailure.STACK_REJECTED), f.state)
        assertEquals(RetryPolicy().attemptsBeforeBlocking, f.opened.size)
        advanceTimeBy(3_600_000)
        assertEquals("and stays quiet", RetryPolicy().attemptsBeforeBlocking, f.opened.size)
    }

    @Test
    fun `a phone on which it worked before keeps trying with growing pauses`() = runTest {
        val f = fixture(hasWorkedBefore = true) { opensWith = TransportException(LinkFailure.TIMED_OUT, "timeout") }
        f.presence.value = Presence.HERE
        advanceTimeBy(600_000)
        val retrying = f.state as LinkState.Retrying
        assertTrue(retrying.attempt > RetryPolicy().attemptsBeforeBlocking)
        assertTrue(retrying.nextAttemptAt - currentTime <= 60_000)
        assertTrue("about once a minute", f.opened.size in 14..20)
    }

    @Test
    fun `trying again after a block starts over`() = runTest {
        val f = fixture { opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1") }
        f.presence.value = Presence.HERE
        advanceTimeBy(60_000)
        assertTrue(f.state is LinkState.Blocked)
        f.link.resume()
        runCurrent()
        assertEquals(LinkState.Connecting(1), f.state)
    }

    @Test
    fun `a new arrival also starts over after a block`() = runTest {
        val f = fixture { opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1") }
        f.presence.value = Presence.HERE
        advanceTimeBy(60_000)
        f.presence.value = Presence.AWAY
        runCurrent()
        f.presence.value = Presence.HERE
        runCurrent()
        assertEquals(LinkState.Connecting(1), f.state)
    }

    @Test
    fun `pausing closes the channel until resumed`() = runTest {
        val f = fixture()
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        f.link.pause()
        advanceTimeBy(60_000)
        assertEquals(LinkState.Paused, f.state)
        assertFalse(f.opened.single().isOpen)
        f.link.resume()
        advanceTimeBy(3_000)
        assertEquals(LinkState.Ready, f.state)
    }

    @Test
    fun `a pause ends when the accessory leaves`() = runTest {
        val f = fixture()
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        f.link.pause()
        runCurrent()
        f.presence.value = Presence.AWAY
        runCurrent()
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        assertEquals(LinkState.Ready, f.state)
    }

    @Test
    fun `resuming an open link does not disturb it`() = runTest {
        val f = fixture()
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        f.link.resume()
        advanceTimeBy(3_000)
        assertEquals(1, f.opened.size)
        assertEquals(LinkState.Ready, f.state)
    }

    @Test
    fun `requests need an open session`() = runTest {
        val f = fixture()
        assertFalse(f.link.request(Setting.Mode, ListeningMode.ADAPTIVE))
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        assertTrue(f.link.request(Setting.Mode, ListeningMode.ADAPTIVE))
        advanceTimeBy(1_500)
        assertEquals(SettingState.Confirmed(ListeningMode.ADAPTIVE), f.link.session.value!!.settings[Setting.Mode])
    }

    @Test
    fun `the log of a whole session contains nothing personal`() = runTest {
        val f = fixture()
        f.presence.value = Presence.HERE
        advanceTimeBy(3_000)
        f.link.rename("Private name")
        f.opened.last().drop()
        advanceTimeBy(5_000)
        val text = f.log.entries.value.joinToString("\n") { it.message }
        assertTrue(text.isNotEmpty())
        for (secret in listOf("Test AirPods", "Private name", "SIMULATED0", "SIMLEFT", "11 11 11 11", "44 44 44 44")) {
            assertFalse("log must not contain '$secret'", text.contains(secret))
        }
    }
}
