/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import android.app.NotificationManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import app.auralis.TestApplication
import app.auralis.background.AppNotifications
import app.auralis.background.Glance
import app.auralis.device.encounter.Encounter
import app.auralis.device.encounter.EncounterCause
import app.auralis.moveLid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The real window, showing what the real engine knows. */
@RunWith(RobolectricTestRunner::class)
class CasePopupActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = TestApplication.current
    private val screens get() = app.graph.screens

    @Before
    fun setUp() {
        app.graph.engine.updateSettings { it.copy(hasFinishedSetup = true) }
        app.graph.engine.choose(TestApplication.ADDRESS, "Test AirPods")
        app.advance(60_000)
    }

    private fun launch(cause: EncounterCause): ActivityScenario<CasePopupActivity> =
        ActivityScenario.launch(CasePopupActivity.intent(app, Encounter(7, cause, isVerified = true, at = 0)))

    private fun advance(millis: Long) {
        app.advance(millis)
        compose.waitForIdle()
    }

    @Test
    fun `it follows the engine from the opened case to the connection`() {
        launch(EncounterCause.CONNECTED).use {
            assertEquals(7L, screens.lastShown)
            assertTrue(screens.isPopupVisible)
            compose.onNodeWithText("Noticed by its connection").assertIsDisplayed()
            compose.onNodeWithText("Battery information is not available yet.").assertIsDisplayed()

            advance(100)
            app.moveLid(isOpen = true)
            compose.onNodeWithText("A case of this model opened nearby").assertIsDisplayed()
            compose.onNodeWithContentDescription("Left: 90 percent, In case").assertIsDisplayed()
            compose.onNodeWithContentDescription("Case: 60 percent, Rounded to 10 %").assertIsDisplayed()

            compose.onNode(hasText("Connect") and hasClickAction()).performClick()
            advance(100)
            compose.onAllNodesWithText("Connecting").onFirst().assertIsDisplayed()
            advance(4_000)
            compose.onNodeWithText("Connected").assertIsDisplayed()
            compose.onNode(hasText("Open Auralis") and hasClickAction()).assertIsDisplayed()
        }
    }

    @Test
    fun `it replaces the notification that stood in for it`() {
        val encounter = Encounter(7, EncounterCause.LID_OPENED, isVerified = true, at = 0)
        val notifications = shadowOf(app.getSystemService<NotificationManager>())
        AppNotifications.announceCase(app, Glance(app.graph.engine.state.value), encounter)
        assertEquals(1, notifications.allNotifications.count { it.channelId == "case" })
        launch(EncounterCause.LID_OPENED).use {
            assertEquals(0, notifications.allNotifications.count { it.channelId == "case" })
        }
    }

    @Test
    fun `it does not linger behind other apps, and neither does its scan`() {
        val scenario = launch(EncounterCause.LID_OPENED)
        advance(1_000)
        assertEquals("live while somebody is looking", 1, app.surroundings.activeScans)
        scenario.moveToState(Lifecycle.State.CREATED)
        assertFalse(screens.isPopupVisible)
        scenario.onActivity { assertTrue(it.isFinishing) }
        scenario.close()
        advance(4_000)
        assertEquals("long enough to notice the lid being shut", 1, app.surroundings.activeScans)
        advance(5_000)
        assertEquals("over before Android freezes the app", 0, app.surroundings.activeScans)
    }

    @Test
    fun `shutting the case closes it`() {
        launch(EncounterCause.LID_OPENED).use {
            advance(100)
            app.moveLid(isOpen = true)
            advance(2_000)
            it.onActivity { activity -> assertFalse(activity.isFinishing) }
            app.moveLid(isOpen = false)
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(2_500)
            compose.waitForIdle()
            it.onActivity { activity -> assertTrue(activity.isFinishing) }
        }
    }
}
