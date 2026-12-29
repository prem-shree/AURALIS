/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import app.auralis.TestApplication
import app.auralis.data.AppSettings
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.DotSlider
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.Haptics
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.link.Presence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

private const val NOTHING = -1

/** What the views of [activity] were asked to perform last. Reading it starts afresh. */
private fun felt(activity: ComponentActivity): Int {
    fun all(view: View): List<View> = listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()
    val shadows = all(activity.window.decorView).map { shadowOf(it) }
    val last = shadows.map { it.lastHapticFeedbackPerformed() }.filter { it != NOTHING }
    shadows.forEach { ReflectionHelpers.setField(it, "hapticFeedbackPerformed", NOTHING) }
    // Robolectric's clock stands still, and effects keep a distance to each other.
    ShadowSystemClock.advanceBy(Duration.ofMillis(200))
    return last.singleOrNull() ?: NOTHING
}

@RunWith(RobolectricTestRunner::class)
class HapticsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val app = TestApplication.current
    private val settings get() = app.graph.engine.settings.value

    private fun advance(millis: Long = 0) {
        app.advance(millis)
        compose.waitForIdle()
    }

    private fun inDock(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag("dock")))
    private fun switch(text: String) = compose.onNode(hasText(text) and isToggleable())

    @Test
    fun `touches are felt through Android's own effects`() {
        app.connectAccessory()
        compose.waitForIdle()
        felt(compose.activity)
        inDock("Audio").performClick()
        assertEquals(HapticFeedbackConstants.SEGMENT_TICK, felt(compose.activity))
        switch("Pause when a bud is taken out").performClick()
        advance()
        assertEquals(HapticFeedbackConstants.TOGGLE_OFF, felt(compose.activity))
        switch("Pause when a bud is taken out").performClick()
        advance()
        assertEquals(HapticFeedbackConstants.TOGGLE_ON, felt(compose.activity))
        compose.onNodeWithTag("pager").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals("another section came into view", HapticFeedbackConstants.SEGMENT_TICK, felt(compose.activity))
    }

    @Test
    fun `a change is felt again when the accessory confirms it`() {
        app.connectAccessory()
        val mode = compose.onNode(hasText("Transparency") and hasClickAction() and hasAnyAncestor(hasTestTag("modes")))
        mode.performScrollTo().performClick()
        advance(100)
        assertEquals(HapticFeedbackConstants.SEGMENT_TICK, felt(compose.activity))
        advance(1_500)
        assertEquals(HapticFeedbackConstants.CONFIRM, felt(compose.activity))
    }

    @Test
    fun `a connection is felt when it succeeds and when it fails`() {
        app.connectAccessory()
        app.surroundings.presence.value = Presence.AWAY
        advance(60_000)
        felt(compose.activity)
        app.surroundings.presence.value = Presence.HERE
        advance(100)
        assertEquals(HapticFeedbackConstants.CONFIRM, felt(compose.activity))
        app.surroundings.presence.value = Presence.AWAY
        app.surroundings.answersConnect = false
        advance(1_000)
        app.graph.engine.connect()
        advance(20_000)
        assertEquals(HapticFeedbackConstants.REJECT, felt(compose.activity))
    }

    @Test
    fun `switched off means none at all`() {
        app.connectAccessory(AppSettings(hasHaptics = false))
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Connection details: Connected").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        for (tab in listOf("Noise", "Controls", "Audio", "Device", "Home")) inDock(tab).performClick()
        compose.onNodeWithTag("pager").performTouchInput { swipeLeft() }
        val slider = compose.onNodeWithContentDescription("Adaptive balance")
        slider.performScrollTo().performTouchInput { swipe(center, Offset(width * 0.9f, centerY)) }
        advance(2_000)
        switch("Notice when I talk").performScrollTo().performClick()
        advance(2_000)
        app.surroundings.presence.value = Presence.AWAY
        advance(60_000)
        app.surroundings.presence.value = Presence.HERE
        advance(3_000)
        assertEquals(NOTHING, felt(compose.activity))
    }

    @Test
    fun `the setting takes effect at once, in both directions`() {
        app.connectAccessory()
        inDock("Device").performClick()
        val setting = switch("Haptic feedback")
        // Scrolling to the setting itself would leave it behind the bar.
        compose.onNodeWithText("Version").performScrollTo()
        felt(compose.activity)
        setting.performClick()
        advance()
        assertFalse(settings.hasHaptics)
        assertEquals("switching off is silent already", NOTHING, felt(compose.activity))
        inDock("Audio").performClick()
        inDock("Device").performClick()
        assertEquals(NOTHING, felt(compose.activity))
        compose.onNodeWithText("Version").performScrollTo()
        setting.performClick()
        advance()
        assertTrue(settings.hasHaptics)
        assertEquals("switching on gives a taste", HapticFeedbackConstants.TOGGLE_ON, felt(compose.activity))
    }
}

/** Single components, with a recorder in place of the phone. */
@RunWith(RobolectricTestRunner::class)
class HapticComponentsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var now = 0L
    private val played = mutableListOf<Haptic>()
    private val recorder = Haptics(isEnabled = true, now = { now }) { played += it }

    @Test
    fun `a sweep over a slider is a handful of ticks`() {
        var value by mutableIntStateOf(50)
        compose.setContent {
            AuralisTheme(isDark = true) {
                CompositionLocalProvider(LocalHaptics provides recorder) { DotSlider(value, { value = it }, {}, label = "Level", step = 1) }
            }
        }
        val slider = compose.onNodeWithContentDescription("Level")
        slider.performTouchInput { down(center) }
        // From the middle to the end in half a second, in steps of one.
        repeat(55) {
            now += 10
            slider.performTouchInput { moveBy(Offset(width / 100f, 0f), delayMillis = 10) }
        }
        slider.performTouchInput { up() }
        assertTrue("reached $value", value >= 95)
        assertTrue("felt ${played.size}", played.size in 4..8)
        assertTrue(played.all { it == Haptic.STEP || it == Haptic.SELECT })
    }

    @Test
    fun `effects never run into each other, but good news always gets through`() {
        repeat(20) {
            recorder.play(Haptic.STEP)
            now += 20
        }
        assertEquals(5, played.size)
        recorder.play(Haptic.CONFIRM)
        assertEquals(Haptic.CONFIRM, played.last())
    }

    @Test
    fun `disabled haptics never reach the phone`() {
        val silent = Haptics(isEnabled = false, now = { now }) { played += it }
        Haptic.entries.forEach(silent::play)
        silent.toggle(true)
        assertTrue(played.isEmpty())
    }

    @Test
    fun `a button is felt once per tap`() {
        compose.setContent {
            AuralisTheme(isDark = true) { CompositionLocalProvider(LocalHaptics provides recorder) { AuralisButton("Tap", {}) } }
        }
        compose.onNode(hasText("Tap")).performClick()
        assertEquals(listOf(Haptic.TAP), played)
    }
}
