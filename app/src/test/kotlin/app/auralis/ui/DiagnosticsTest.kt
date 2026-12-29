/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import app.auralis.TestApplication
import app.auralis.background.BatteryAlerts
import app.auralis.bluetooth.compat.Outlook
import app.auralis.bluetooth.compat.PhoneInfo
import app.auralis.bluetooth.compat.Rival
import app.auralis.data.AppSettings
import app.auralis.device.battery.BatteryLevel
import app.auralis.device.battery.BatterySource
import app.auralis.device.battery.BatteryStatus
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.session.LinkFailure
import app.auralis.engine.AccessoryState
import app.auralis.R
import app.auralis.ui.diagnostics.Report
import app.auralis.ui.diagnostics.Troubleshooter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiagnosticsTest {
    private val phone = PhoneInfo(37, "17", "Maker", "Model", "BUILD1", "2026-12-05")

    private fun ui(accessory: AccessoryState, facts: PhoneFacts = PhoneFacts(phone, Outlook.EXPECTED)) = UiState(accessory, AppSettings(), facts)

    @Test
    fun `a report has the facts but nothing that identifies the user`() {
        val app = TestApplication.current
        app.connectAccessory()
        app.graph.engine.rename("Private name")
        app.advance(500)
        val report = Report.compose(ui(app.graph.engine.state.value), app.graph.engine.statistics.value, app.graph.log.entries.value, "1.0.0")
        for (expected in listOf("Maker Model", "Android: 17 (API 37)", "AirPods 4 (ANC)", "A3055", "Listening mode: Confirmed", "HEAD_GESTURES")) {
            assertTrue("report should contain '$expected'", report.contains(expected))
        }
        for (secret in listOf(TestApplication.ADDRESS, "Test AirPods", "Private name", "SIMULATED0", "SIMLEFT", "SIMRIGHT", "11 11 11", "44 44 44")) {
            assertFalse("report must not contain '$secret'", report.contains(secret))
        }
    }

    @Test
    fun `advice fits the situation`() {
        val blocked = AccessoryState(link = LinkState.Blocked(LinkFailure.STACK_REJECTED))
        val old = PhoneFacts(phone.copy(sdk = 35, manufacturer = "Xiaomi"), Outlook.UNLIKELY, rivals = listOf(Rival.CAPOD))
        assertEquals(
            listOf(R.string.help_rival, R.string.help_vendor, R.string.help_xiaomi, R.string.help_update, R.string.help_root),
            Troubleshooter.advise(ui(blocked, old)).map { it.text },
        )
        assertFalse("no root advice where it should work anyway", Troubleshooter.advise(ui(blocked)).any { it.text == R.string.help_root })
        assertTrue(Troubleshooter.advise(ui(AccessoryState(link = LinkState.Ready))).isEmpty())
        for (presence in Presence.entries) {
            assertTrue(Troubleshooter.advise(ui(AccessoryState(link = LinkState.Idle(presence)))).isNotEmpty())
        }
        for (failure in LinkFailure.entries) {
            assertTrue("$failure", Troubleshooter.advise(ui(AccessoryState(link = LinkState.Blocked(failure)))).isNotEmpty())
        }
    }

    @Test
    fun `the battery warning comes once per threshold and starts over after charging`() {
        val warnings = mutableListOf<Int>()
        val alerts = BatteryAlerts(warn = warnings::add, clear = {})
        fun level(percent: Int, isCharging: Boolean = false, isCurrent: Boolean = true) =
            alerts.onBattery(BatteryStatus(left = BatteryLevel(percent, isCharging, BatterySource.ACCESSORY, 0, isCurrent), right = null), isEnabled = true)
        level(50)
        level(20)
        level(19)
        level(21)
        level(20)
        assertEquals(listOf(20), warnings)
        level(10)
        level(9)
        assertEquals(listOf(20, 10), warnings)
        level(8, isCharging = true)
        level(60)
        level(5, isCurrent = false)
        assertEquals("history does not warn", listOf(20, 10), warnings)
        level(18)
        assertEquals(listOf(20, 10, 18), warnings)
    }
}
