/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.bluetooth.compat

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CompatibilityTest {
    private fun phone(sdk: Int, build: String = "B1") = PhoneInfo(sdk, "x", "Maker", "Model", build, "2026-12-01")

    @Test
    fun `the outlook follows the Android version`() {
        assertEquals(Outlook.EXPECTED, Compatibility.outlook(phone(37), null))
        assertEquals(Outlook.UNCERTAIN, Compatibility.outlook(phone(36), null))
        assertEquals(Outlook.UNLIKELY, Compatibility.outlook(phone(35), null))
        assertEquals(Outlook.UNLIKELY, Compatibility.outlook(phone(29), null))
    }

    @Test
    fun `experience on this build beats any rule, an update resets it`() {
        assertEquals(Outlook.PROVEN, Compatibility.outlook(phone(35, "B1"), workedOnBuild = "B1"))
        assertEquals(Outlook.UNLIKELY, Compatibility.outlook(phone(35, "B2"), workedOnBuild = "B1"))
    }

    @Test
    fun `apps that compete for the channel are found`() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        assertTrue(Compatibility.installedRivals(application).isEmpty())
        shadowOf(application.packageManager).installPackage(
            PackageInfo().apply {
                packageName = Rival.CAPOD.packageName
                applicationInfo = ApplicationInfo().apply {
                    packageName = Rival.CAPOD.packageName
                    enabled = true
                }
            },
        )
        assertEquals(listOf(Rival.CAPOD), Compatibility.installedRivals(application))
    }
}
