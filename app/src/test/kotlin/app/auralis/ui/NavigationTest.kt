/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import app.auralis.TestApplication
import app.auralis.device.session.target
import app.auralis.protocol.setting.Setting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Who gets a horizontal drag: the pages, or something on them? */
@RunWith(RobolectricTestRunner::class)
class NavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val app = TestApplication.current
    private val state get() = app.graph.engine.state.value
    private val tabs = listOf("Home", "Noise", "Controls", "Audio", "Device")

    @Before
    fun connect() {
        app.connectAccessory()
        compose.waitForIdle()
    }

    private fun inDock(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag("dock")))

    private fun open(tab: String) {
        inDock(tab).performClick()
        compose.waitForIdle()
    }

    private fun assertOn(tab: String) {
        compose.waitForIdle()
        for (other in tabs) if (other == tab) inDock(other).assertIsSelected() else inDock(other).assertIsNotSelected()
        screen().assertIsDisplayed()
    }

    /** The pager may have prepared a neighbour, which is composed but has no place yet. */
    private fun screen() = compose.onAllNodesWithTag("screen").filterToOne(SemanticsMatcher("is placed") { it.layoutInfo.isPlaced })

    private fun touch(gesture: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithTag("pager").performTouchInput(gesture)
        compose.waitForIdle()
    }

    private val scrolled: Float
        get() = screen().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test
    fun `swiping walks through the sections, and the bar follows`() {
        assertOn("Home")
        for (next in tabs.drop(1)) {
            touch { swipeLeft() }
            assertOn(next)
        }
        touch { swipeLeft() }
        assertOn("Device")
        for (previous in tabs.reversed().drop(1)) {
            touch { swipeRight() }
            assertOn(previous)
        }
        touch { swipeRight() }
        assertOn("Home")
    }

    @Test
    fun `tapping and swiping lead to the same place`() {
        open("Audio")
        assertOn("Audio")
        compose.onNodeWithText("Audio and accessibility").assertIsDisplayed()
        touch { swipeRight() }
        assertOn("Controls")
        compose.onNodeWithText("Controls and gestures").assertIsDisplayed()
        open("Home")
        assertOn("Home")
    }

    @Test
    fun `every deliberate swipe turns exactly one page, fast or slow, wherever it starts`() {
        for (duration in listOf(60L, 150L, 300L, 700L)) for (height in listOf(0.12f, 0.35f, 0.55f, 0.75f)) {
            for (index in 0..3) {
                touch { swipe(Offset(width * 0.85f, this.height * height), Offset(width * 0.25f, this.height * height), duration) }
                assertOn(tabs[index + 1])
            }
            for (index in 4 downTo 1) {
                touch { swipe(Offset(width * 0.15f, this.height * height), Offset(width * 0.75f, this.height * height), duration) }
                assertOn(tabs[index - 1])
            }
        }
    }

    @Test
    fun `a hesitant drag springs back`() {
        touch { swipe(Offset(width * 0.6f, height * 0.3f), Offset(width * 0.44f, height * 0.3f), durationMillis = 900) }
        assertOn("Home")
    }

    @Test
    fun `scrolling never turns the page, not even at an angle`() {
        open("Controls")
        touch { swipeUp() }
        assertOn("Controls")
        assertTrue(scrolled > 0)
        touch { swipe(Offset(width * 0.7f, height * 0.7f), Offset(width * 0.35f, height * 0.15f), durationMillis = 250) }
        assertOn("Controls")
    }

    @Test
    fun `a slider keeps its drags`() {
        open("Noise")
        val before = state.settings[Setting.AdaptiveStrength].target!!
        val isSlider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        compose.onNode(hasContentDescription("Adaptive balance") and isSlider).performScrollTo().performTouchInput {
            swipe(center, Offset(width * 0.1f, centerY), durationMillis = 300)
        }
        app.advance(1_500)
        assertOn("Noise")
        val after = state.settings[Setting.AdaptiveStrength].target!!
        assertTrue("$before became $after", after <= 15 && after < before)
        // Fast, to the edge and beyond.
        compose.onNode(hasContentDescription("Adaptive balance") and isSlider).performTouchInput {
            swipe(Offset(width * 0.1f, centerY), Offset(width * 1.3f, centerY), durationMillis = 80)
        }
        app.advance(1_500)
        assertOn("Noise")
        assertEquals(100, state.settings[Setting.AdaptiveStrength].target)
    }

    @Test
    fun `a finger that just misses the slider does not turn the page either`() {
        open("Noise")
        compose.onNodeWithText("More cancellation").performScrollTo().performTouchInput {
            swipe(center, Offset(center.x - 700f, center.y), durationMillis = 200)
        }
        assertOn("Noise")
    }

    @Test
    fun `a swipe that starts on a switch or a button turns the page and presses nothing`() {
        open("Audio")
        val switch = compose.onNode(hasText("Pause when a bud is taken out") and isToggleable())
        switch.assertIsOn().performTouchInput { swipe(center, Offset(center.x - 800f, center.y), durationMillis = 200) }
        assertOn("Device")
        assertTrue(app.graph.engine.settings.value.earPlayback.pauseOnRemoval)
        open("Audio")
        switch.performClick()
        app.advance()
        assertFalse("but a tap still works", app.graph.engine.settings.value.earPlayback.pauseOnRemoval)
        assertOn("Audio")
    }

    @Test
    fun `sections remember where they were scrolled to`() {
        open("Controls")
        touch { swipeUp() }
        val before = scrolled
        assertTrue(before > 0)
        open("Device")
        assertEquals(0f, scrolled)
        open("Controls")
        assertEquals(before, scrolled)
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        assertOn("Controls")
        assertEquals("also when the activity is recreated", before, scrolled)
    }

    @Test
    fun `a second tap leads back to the top`() {
        open("Controls")
        touch { swipeUp() }
        open("Controls")
        assertOn("Controls")
        assertEquals(0f, scrolled)
    }

    @Test
    fun `details lie on top of the sections, and the bar leads out of them`() {
        compose.onNodeWithContentDescription("Connection details: Connected").performClick()
        compose.onNodeWithTag("diagnostics").assertIsDisplayed()
        compose.onNodeWithTag("dock").assertIsDisplayed()
        open("Audio")
        assertOn("Audio")
        compose.onNodeWithText("Audio and accessibility").assertIsDisplayed()
    }

    @Test
    fun `back leads home and then out`() {
        open("Audio")
        back()
        assertOn("Home")
        assertFalse(compose.activity.isFinishing)
        back()
        assertTrue(compose.activity.isFinishing)
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-xhdpi")
    fun `wide screens list the sections at the side and can be swiped as well`() {
        val inRail = { text: String -> compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag("rail"))) }
        inRail("Home").assertIsSelected()
        touch { swipeLeft() }
        inRail("Noise").assertIsSelected()
        inRail("Diagnostics").performClick()
        inRail("Diagnostics").assertIsSelected()
        compose.onNodeWithTag("diagnostics").assertIsDisplayed()
        inRail("Controls").performClick()
        compose.onNodeWithText("Controls and gestures").assertIsDisplayed()
    }
}
