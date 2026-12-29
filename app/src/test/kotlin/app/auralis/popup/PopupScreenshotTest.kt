/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.encounter.EncounterCause
import app.auralis.engine.AccessoryState
import app.auralis.popup.PopupSamples.away
import app.auralis.popup.PopupSamples.connected
import app.auralis.popup.PopupSamples.connecting
import app.auralis.popup.PopupSamples.nothingKnown
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The popup in its states, and its entrance frame by frame. On demand only, see ScreenshotTest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PopupScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun onlyOnDemand() = assumeTrue(System.getProperty("auralis.screenshots") == "true")

    private fun show(state: AccessoryState, isDark: Boolean = true, isOpen: Boolean = true, cause: EncounterCause? = EncounterCause.LID_OPENED, isVerified: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            AuralisTheme(isDark) {
                val sky = if (isDark) listOf(Color(0xFF31465C), Color(0xFF8A6A5C)) else listOf(Color(0xFFBFD8EA), Color(0xFFF2D9C4))
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(sky))) {
                    CasePopup(state, isOpen, cause, isVerified, onConnect = {}, onBluetoothSettings = {}, onOpenApp = {}, onGone = {})
                }
            }
        }
    }

    /** The frames of the lid are decoded in the background, in real time. */
    private fun letDecodersFinish() = repeat(6) {
        compose.mainClock.advanceTimeByFrame()
        Thread.sleep(100)
    }

    private fun shoot(name: String, after: Long = 3_000) {
        letDecodersFinish()
        compose.mainClock.advanceTimeBy(after)
        compose.onRoot().captureRoboImage("build/screenshots/popup-$name.png")
    }

    @Test
    fun opened() {
        show(away)
        shoot("opened")
    }

    @Test
    fun openedLight() {
        show(away, isDark = false)
        shoot("opened-light")
    }

    @Test
    fun connecting() {
        show(connecting)
        shoot("connecting")
    }

    @Test
    fun oneBudOut() {
        show(connected)
        shoot("one-bud-out")
    }

    @Test
    fun byConnection() {
        show(connected, isOpen = false, cause = EncounterCause.CONNECTED)
        shoot("by-connection")
    }

    @Test
    fun noBattery() {
        show(nothingKnown, isDark = false, isVerified = false)
        shoot("no-battery")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-xhdpi")
    fun landscape() {
        show(away)
        shoot("landscape")
    }

    @Test
    @Config(qualifiers = "w360dp-h700dp-xhdpi", fontScale = 1.6f)
    fun largeText() {
        show(away)
        shoot("large-text")
    }

    @Test
    fun entrance() {
        show(away)
        for (step in 1..12) shoot("entrance-%02d".format(step), after = 16)
    }
}
