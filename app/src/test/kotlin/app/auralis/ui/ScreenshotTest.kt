/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import app.auralis.TestApplication
import app.auralis.data.AppSettings
import app.auralis.data.ThemeChoice
import app.auralis.device.link.Presence
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.TransportException
import app.auralis.device.testing.SimulatedAirPods
import app.auralis.protocol.message.BatterySlot
import app.auralis.protocol.message.ChargeState
import app.auralis.protocol.message.Placement
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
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
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1_500)
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
        compose.mainClock.autoAdvance = true
    }

    /** Without a touch, whose ripple would be caught in the picture. */
    private fun open(section: String) = compose.onNode(hasText(section) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)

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

    private val isDark = AppSettings(theme = ThemeChoice.DARK)

    /** Whole sections in one picture, to judge rhythm and alignment. */
    @Test
    @Config(qualifiers = "w411dp-h2600dp-xhdpi")
    fun tall() {
        app.connectAccessory(isDark)
        for (section in listOf("Home", "Noise", "Controls", "Audio", "Device")) {
            open(section)
            shoot("tall-${section.lowercase()}")
        }
    }

    /** Halfway between two sections, with the finger still down. */
    @Test
    fun swiping() {
        app.connectAccessory(isDark)
        compose.onNodeWithTag("pager").performTouchInput {
            down(Offset(width * 0.85f, height * 0.4f))
            repeat(10) { moveBy(Offset(-width * 0.055f, 0f)) }
        }
        shoot("swiping")
    }

    @Test
    fun setup() {
        app.advance()
        shoot("setup")
    }

    @Test
    fun states() {
        val airPods = app.connectAccessory(isDark)
        compose.onNodeWithTag("modes").performScrollTo()
        compose.onNode(hasText("Transparency") and hasClickAction()).performClick()
        app.advance(200)
        shoot("pending")
        app.advance(2_000)
        airPods.setBattery(
            Triple(BatterySlot.LEFT, 12, ChargeState.DISCHARGING),
            Triple(BatterySlot.RIGHT, 91, ChargeState.CHARGING),
            Triple(BatterySlot.CASE, 34, ChargeState.DISCHARGING),
        )
        airPods.place(Placement.IN_EAR, Placement.IN_CASE)
        app.advance(200)
        compose.onNodeWithText("auralis").performScrollTo()
        shoot("one-bud")
        app.surroundings.presence.value = Presence.AWAY
        app.advance(3_600_000)
        shoot("away")
    }

    @Test
    fun practice() {
        val airPods = app.connectAccessory(isDark)
        open("Controls")
        compose.onNodeWithText("Press speed").performScrollTo()
        compose.onNodeWithText("Try it out").performClick()
        compose.waitForIdle()
        app.advance(200)
        val nod = SimulatedAirPods.swing(cycles = 3, peak = 2.4f)
        nod.forEachIndexed { index, rate -> airPods.pushMotion(index * 40L, nodRate = rate, shakeRate = rate * 0.15f) }
        app.advance(100)
        shoot("practice")
    }

    @Test
    fun blocked() {
        app.connectAccessory(isDark) { opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1") }
        app.advance(60_000)
        compose.waitForIdle()
        app.advance(1_000)
        shoot("blocked")
        compose.onNodeWithText("Details").performScrollTo().performClick()
        shoot("diagnostics")
    }

    @Test
    @Config(qualifiers = "w360dp-h760dp-xhdpi", fontScale = 1.6f)
    fun largeText() {
        app.connectAccessory(isDark)
        compose.onNodeWithTag("modes").performScrollTo()
        shoot("large-text")
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-xhdpi")
    fun wide() {
        app.connectAccessory(isDark)
        shoot("wide")
    }
}
