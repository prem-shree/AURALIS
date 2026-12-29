/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.encounter.EncounterCause
import app.auralis.device.link.LinkState
import app.auralis.device.session.LinkFailure
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt
import app.auralis.popup.PopupSamples.away
import app.auralis.popup.PopupSamples.connected
import app.auralis.popup.PopupSamples.connecting
import app.auralis.popup.PopupSamples.lost
import app.auralis.popup.PopupSamples.nothingKnown
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The popup by itself, fed with states written by hand. */
@RunWith(RobolectricTestRunner::class)
class CasePopupTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(away)
    private var isOpen by mutableStateOf(true)
    private var cause by mutableStateOf<EncounterCause?>(EncounterCause.LID_OPENED)
    private var isVerified by mutableStateOf(true)
    private var gone = 0
    private val pressed = mutableListOf<String>()

    private fun show(initial: AccessoryState = away) {
        state = initial
        compose.setContent {
            AuralisTheme(isDark = true) {
                CasePopup(
                    state = state,
                    isCaseOpen = isOpen,
                    cause = cause,
                    isVerified = isVerified,
                    onConnect = { pressed += "connect" },
                    onBluetoothSettings = { pressed += "settings" },
                    onOpenApp = { pressed += "app" },
                    onGone = { gone += 1 },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun pass(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    private fun button(text: String) = compose.onNode(hasText(text) and hasClickAction())

    // Content

    @Test
    fun `levels, charging and places come from the state`() {
        show(connected)
        compose.onNodeWithText("Test AirPods").assertIsDisplayed()
        compose.onNodeWithContentDescription("Left: 84 percent, Out").assertIsDisplayed()
        compose.onNodeWithContentDescription("Right: 80 percent, Charging").assertIsDisplayed()
        compose.onNodeWithContentDescription("Case: 60 percent, Rounded to 10 %").assertIsDisplayed()
        compose.onNodeWithContentDescription("Charging case, open. Left Out, Right In case").assertIsDisplayed()
    }

    @Test
    fun `what nobody reported stays empty`() {
        show(nothingKnown)
        compose.onNodeWithContentDescription("Left: no reading yet").assertIsDisplayed()
        compose.onNodeWithText("Battery information is not available yet.").assertIsDisplayed()
        compose.onAllNodesWithText("%", substring = true).assertCountEquals(0)
    }

    @Test
    fun `old levels are not passed off as current ones`() {
        val old = away.battery.run { copy(left = left!!.copy(isCurrent = false), right = null, case = null) }
        show(away.copy(battery = old))
        compose.onNodeWithContentDescription("Left: no reading yet").assertIsDisplayed()
        compose.onNodeWithText("Battery information is not available yet.").assertIsDisplayed()
    }

    @Test
    fun `an opened case is only claimed when a bud reported it`() {
        show()
        compose.onNodeWithText("Case opened").assertIsDisplayed()
        isVerified = false
        compose.onNodeWithText("A case of this model opened nearby").assertIsDisplayed()
        cause = EncounterCause.CONNECTED
        compose.onNodeWithText("Noticed by its connection").assertIsDisplayed()
        cause = null
        compose.onNodeWithText("Current state").assertIsDisplayed()
        compose.onAllNodesWithText("opened", substring = true).assertCountEquals(0)
    }

    @Test
    fun `every state of the connection has its words`() {
        show()
        fun shows(text: String, next: AccessoryState) {
            state = next
            pass(1_000)
            compose.onAllNodesWithText(text).onFirst().assertIsDisplayed()
        }
        shows("Not connected", away)
        shows("Connecting", connecting.copy(connecting = ConnectAttempt.ASKING))
        shows("Connected", connected)
        shows("Reconnecting", connected.copy(link = LinkState.Retrying(LinkFailure.NO_ANSWER, attempt = 1, nextAttemptAt = 0)))
        shows("Connected", connected.copy(link = LinkState.Blocked(LinkFailure.STACK_REJECTED), canOpenChannel = false))
        shows("Disconnected", lost)
    }

    @Test
    fun `where the control channel never opens, trying is not called reconnecting`() {
        val state = connected.copy(link = LinkState.Retrying(LinkFailure.STACK_REJECTED, attempt = 2, nextAttemptAt = 0), canOpenChannel = false)
        assertEquals(PopupStatus.CONNECTED, PopupStatus.of(state, wasConnected = true))
    }

    // Buttons

    @Test
    fun `there is one button, for what makes sense now`() {
        show()
        button("Connect").performClick()
        state = connecting
        pass(500)
        compose.onNode(hasText("Connecting") and hasClickAction()).assertIsNotEnabled()
        state = away.copy(connecting = ConnectAttempt.NOT_REACHED)
        pass(500)
        compose.onNodeWithText("Your AirPods did not answer").assertIsDisplayed()
        button("Connect").performClick()
        state = away.copy(connecting = ConnectAttempt.NOT_ALLOWED)
        pass(500)
        button("Bluetooth settings").performClick()
        state = connected
        pass(500)
        button("Open Auralis").performClick()
        assertEquals(listOf("connect", "connect", "settings", "app"), pressed)
    }

    // Leaving

    @Test
    fun `the cross closes it, once`() {
        show()
        val cross = compose.onNodeWithContentDescription("Close")
        cross.performTouchInput {
            click()
            advanceEventTime(60)
            click()
        }
        pass(1_000)
        assertEquals(1, gone)
    }

    @Test
    fun `so does a tap beside it, but not one on it`() {
        show()
        compose.onNodeWithText("Test AirPods").performTouchInput { click() }
        pass(1_000)
        assertEquals(0, gone)
        compose.onNodeWithTag("popup").performTouchInput { click(Offset(centerX, 40f)) }
        pass(1_000)
        assertEquals(1, gone)
    }

    @Test
    fun `and dragging it down, but not a little`() {
        show()
        val card = compose.onNodeWithTag("popup card")
        card.performTouchInput { swipe(Offset(centerX, 200f), Offset(centerX, 330f), durationMillis = 900) }
        pass(1_000)
        assertEquals(0, gone)
        card.performTouchInput { swipe(Offset(centerX, 200f), Offset(centerX, 900f), durationMillis = 300) }
        pass(1_000)
        assertEquals(1, gone)
    }

    @Test
    fun `and the back gesture`() {
        show()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        pass(1_000)
        assertEquals(1, gone)
    }

    @Test
    fun `it leaves when the case is shut`() {
        show()
        isOpen = false
        pass(500)
        assertEquals("the lid is seen to close first", 0, gone)
        pass(1_500)
        assertEquals(1, gone)
    }

    @Test
    fun `it does not stay forever, but waits for whoever is using it`() {
        show()
        pass(12_000)
        button("Connect").performClick()
        pass(12_000)
        assertEquals(0, gone)
        pass(5_000)
        assertEquals(1, gone)
    }
}
