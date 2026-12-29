/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import app.auralis.TestApplication
import app.auralis.data.AppSettings
import app.auralis.data.ThemeChoice
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Renders the sections to files. Only runs on demand: `./gradlew :app:testDebugUnitTest -Pscreenshots`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val app = TestApplication.current

    @Before
    fun onlyOnDemand() = assumeTrue(System.getProperty("auralis.screenshots") == "true")

    private fun shoot(name: String) {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
        compose.mainClock.autoAdvance = true
    }

    private fun open(section: String) = compose.onNode(hasText(section) and hasClickAction()).performClick()

    private fun sections(theme: ThemeChoice, suffix: String) {
        app.connectAccessory(AppSettings(theme = theme))
        for (section in listOf("Home", "Noise", "Controls", "Audio", "Device")) {
            open(section)
            shoot("${section.lowercase()}-$suffix")
        }
    }

    @Test
    fun dark() = sections(ThemeChoice.DARK, "dark")

    @Test
    fun light() = sections(ThemeChoice.LIGHT, "light")
}
