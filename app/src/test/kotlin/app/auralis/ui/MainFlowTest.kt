/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import app.auralis.TestApplication
import app.auralis.data.AppSettings
import app.auralis.data.ThemeChoice
import app.auralis.device.automation.PressAction
import app.auralis.device.link.Presence
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.TransportException
import app.auralis.popup.CasePopupActivity
import app.auralis.protocol.ControlId
import app.auralis.protocol.message.ConversationPhase
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Taps on the real activity, answered by a simulated accessory. */
@RunWith(RobolectricTestRunner::class)
class MainFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val app = TestApplication.current
    private val engine = app.graph.engine

    private fun advance(millis: Long = 0) {
        app.advance(millis)
        compose.waitForIdle()
    }

    private fun inDock(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag("dock")))
    private fun switch(text: String) = compose.onNode(hasText(text) and isToggleable())
    private fun mode(text: String) = compose.onNode(hasText(text) and hasClickAction() and hasAnyAncestor(hasTestTag("modes")))

    // Start

    @Test
    fun `the first start leads through setup`() {
        advance()
        compose.onNodeWithText("Get started").assertIsDisplayed().performClick()
        compose.onNodeWithText("Allow Bluetooth access").assertIsDisplayed()
        compose.onNodeWithText("Allow").assertIsEnabled()
    }

    // Dashboard

    @Test
    fun `the dashboard shows what the accessory reported`() {
        app.connectAccessory()
        compose.onNodeWithText("Test AirPods").assertIsDisplayed()
        compose.onNodeWithContentDescription("Left: 84 percent, Live").assertExists()
        compose.onNodeWithContentDescription("Right: 79 percent, Live").assertExists()
        compose.onNodeWithContentDescription("Case: 62 percent, Live").assertExists()
        mode("Cancellation").assertIsSelected()
    }

    @Test
    fun `without a reading no number appears`() {
        engine.updateSettings { it.copy(hasFinishedSetup = true) }
        engine.choose(TestApplication.ADDRESS, "Test AirPods")
        advance(1_000)
        compose.onNodeWithContentDescription("Left: no reading yet").assertExists()
        compose.onAllNodesWithText("%", substring = true).assertCountEquals(0)
    }

    @Test
    fun `old levels say how old they are`() {
        app.connectAccessory()
        app.surroundings.presence.value = Presence.AWAY
        advance(1_000)
        compose.onNodeWithContentDescription("Left: 84 percent, Just now").assertExists()
        compose.onNodeWithText("Not connected").assertExists()
        compose.onNodeWithText("Connect").assertIsEnabled()
        compose.onNodeWithTag("modes").assertDoesNotExist()
    }

    // Verified changes

    @Test
    fun `a mode change is announced as pending and then confirmed`() {
        app.connectAccessory()
        mode("Transparency").performScrollTo().performClick()
        advance(200)
        compose.onNodeWithText("Waiting for your AirPods to confirm").assertExists()
        advance(1_000)
        compose.onNodeWithText("Waiting for your AirPods to confirm").assertDoesNotExist()
        compose.onNodeWithText("Lets the world in as if you wore nothing.").assertExists()
        mode("Transparency").assertIsSelected()
    }

    @Test
    fun `a refused change falls back to what the accessory kept`() {
        app.connectAccessory { refusedControls += ControlId.LISTENING_MODE }
        mode("Off").performScrollTo().performClick()
        advance(6_000)
        compose.onNodeWithText("Your AirPods did not accept the change").assertExists()
        mode("Off").assertIsNotSelected()
        mode("Cancellation").assertIsSelected()
    }

    @Test
    fun `a change made on the stem appears by itself`() {
        val airPods = app.connectAccessory()
        airPods.changeModeOnStem(4)
        advance()
        mode("Adaptive").assertIsSelected()
    }

    @Test
    fun `a mode chosen while no bud is worn waits visibly`() {
        val airPods = app.connectAccessory()
        airPods.place(Placement.OUT_OF_EAR, Placement.OUT_OF_EAR)
        advance()
        mode("Adaptive").performScrollTo().performClick()
        advance(5_000)
        compose.onNodeWithText("Will be sent when you put a bud in").assertExists()
        airPods.place(Placement.IN_EAR, Placement.IN_EAR)
        advance(1_500)
        compose.onNodeWithText("Will be sent when you put a bud in").assertDoesNotExist()
        mode("Adaptive").assertIsSelected()
    }

    @Test
    fun `an accessory switch only stays on when it was not refused`() {
        app.connectAccessory { refusedControls += ControlId.CONVERSATION_AWARENESS }
        inDock("Noise").performClick()
        val row = { compose.onNode(hasText("Notice when I talk") and isToggleable()) }
        row().performScrollTo().assertIsOff().performClick()
        advance(100)
        row().assertIsOn()
        advance(6_000)
        row().assertIsOff()
        compose.onNodeWithText("Your AirPods did not accept the change", substring = true, useUnmergedTree = true).assertExists()
    }

    // Navigation

    @Test
    fun `every section opens`() {
        app.connectAccessory()
        for ((tab, title) in listOf("Noise" to "Noise control", "Controls" to "Controls and gestures", "Audio" to "Audio and accessibility", "Device" to "Device settings")) {
            inDock(tab).performClick()
            inDock(tab).assertIsSelected()
            compose.onNodeWithText(title).assertIsDisplayed()
        }
        inDock("Home").performClick()
        compose.onNode(hasContentDescription("Connection details: Connected")).performClick()
        compose.onNodeWithText("Diagnostics").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("auralis").assertIsDisplayed()
    }

    // Settings

    @Test
    fun `the theme can be switched`() {
        app.connectAccessory()
        inDock("Device").performClick()
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        advance()
        assertEquals(ThemeChoice.DARK, engine.settings.value.theme)
        compose.onNodeWithText("Dark").assertIsSelected()
    }

    @Test
    fun `the popup is configured and tried out in the device section`() {
        app.connectAccessory()
        inDock("Device").performClick()
        // Scrolls a little further, so that the bar does not cover what is tapped next.
        compose.onNodeWithText("Wallpaper colours").performScrollTo()
        switch("Also when your AirPods connect").assertIsOn().performClick()
        advance()
        assertFalse(engine.settings.value.showsPopupOnConnection)
        assertTrue(engine.settings.value.showsPopup)
        compose.onNodeWithText("Show it now").performClick()
        assertEquals(CasePopupActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
        switch("Show when the case is opened").assertIsOn().performClick()
        advance()
        assertFalse(engine.settings.value.showsPopup)
        compose.onNodeWithText("Also when your AirPods connect").assertDoesNotExist()
    }

    @Test
    fun `serial numbers appear only on request`() {
        val airPods = app.connectAccessory()
        val serial = engine.state.value.session?.information?.leftSerialNumber ?: error("the simulation should have one")
        inDock("Device").performClick()
        compose.onNodeWithText(serial).assertDoesNotExist()
        compose.onNodeWithText("Serial numbers").performScrollTo().performClick()
        compose.onNodeWithText(serial).assertExists()
        compose.onNodeWithText("Serial numbers").performClick()
        compose.onNodeWithText(serial).assertDoesNotExist()
        assertTrue(airPods.isOpen)
    }

    @Test
    fun `a press can be given another action`() {
        app.connectAccessory()
        inDock("Controls").performClick()
        compose.onNodeWithContentDescription("Press twice, Left: Next track").performScrollTo().performClick()
        compose.onNode(hasText("Volume up") and hasAnyAncestor(hasTestTag("press sheet"))).performScrollTo().performClick()
        advance(200)
        compose.onNodeWithContentDescription("Press twice, Left: Volume up").assertExists()
        assertEquals(setOf(PressKind.DOUBLE), engine.settings.value.presses.claimed)
        assertEquals(PressAction.STANDARD, engine.settings.value.presses[PressKind.DOUBLE, Side.RIGHT])
    }

    @Test
    fun `the cycle never gets shorter than two modes`() {
        app.connectAccessory()
        inDock("Controls").performClick()
        val chip = { text: String -> compose.onNode(hasText(text) and isToggleable()) }
        chip("Transparency").performScrollTo().performClick()
        advance(100)
        chip("Transparency").assertIsOff().assertIsEnabled()
        chip("Adaptive").assertIsOn().assertIsNotEnabled()
        chip("Cancellation").assertIsNotEnabled()
    }

    @Test
    fun `controls the accessory does not have are missing`() {
        app.connectAccessory { capabilities = listOf(0x21 to 0, 0x18 to 1) }
        inDock("Audio").performClick()
        compose.onNodeWithText("Pause when falling asleep").assertDoesNotExist()
        compose.onNodeWithText("Equalizer").assertDoesNotExist()
        app.surroundings.accessory.pushEqualizer(enabled = true, low = 60, mid = 50, high = 40)
        advance()
        switch("Use the equalizer").assertIsOn()
        compose.onNodeWithText("Bass").assertExists()
    }

    @Test
    fun `talking is shown while it lasts`() {
        val airPods = app.connectAccessory()
        airPods.conversation(ConversationPhase.STARTED)
        advance()
        compose.onNodeWithText("You are talking. Volume is lowered.").assertExists()
        airPods.conversation(ConversationPhase.ENDED)
        advance(1_000)
        compose.onNodeWithText("You are talking. Volume is lowered.").assertDoesNotExist()
    }

    // Trouble

    @Test
    fun `a blocked channel is explained and offers a way on`() {
        app.connectAccessory { opensWith = TransportException(LinkFailure.STACK_REJECTED, "read ret: -1") }
        advance(60_000)
        compose.onNodeWithText("This phone does not open the control channel").assertExists()
        compose.onNodeWithTag("modes").assertDoesNotExist()
        compose.onNodeWithText("Details").performScrollTo().performClick()
        compose.onNodeWithTag("diagnostics").performScrollToNode(hasText("STACK_REJECTED"))
        compose.onNodeWithTag("diagnostics").performScrollToNode(hasText("Install system updates.", substring = true))
    }

    @Test
    fun `trying again after a block connects once the cause is gone`() {
        app.connectAccessory { opensWith = TransportException(LinkFailure.NO_ANSWER, "silence") }
        advance(60_000)
        app.surroundings.configure = {}
        compose.onNodeWithText("Try again").performScrollTo().performClick()
        advance(3_000)
        mode("Cancellation").assertIsSelected()
    }

    @Test
    fun `missing permission and switched off Bluetooth are named`() {
        app.connectAccessory()
        app.surroundings.presence.value = Presence.BLUETOOTH_OFF
        advance()
        compose.onNodeWithText("Bluetooth is off").assertExists()
        compose.onNodeWithText("Turn on").assertIsEnabled()
        app.surroundings.presence.value = Presence.NOT_PERMITTED
        advance()
        compose.onAllNodesWithText("Bluetooth access needed").onFirst().assertExists()
        compose.onNodeWithText("Allow").assertIsEnabled()
    }

    @Test
    fun `without a connection accessory settings are disabled and say why`() {
        app.connectAccessory()
        app.surroundings.presence.value = Presence.AWAY
        advance()
        inDock("Controls").performClick()
        compose.onNodeWithText("Available once your AirPods are connected.").assertExists()
        compose.onAllNodesWithText("Assistant").onFirst().assertIsNotEnabled()
    }

    @Test
    fun `an unanswered connection request says so`() {
        app.connectAccessory()
        app.surroundings.presence.value = Presence.AWAY
        app.surroundings.answersConnect = false
        advance()
        compose.onNodeWithText("Connect").performScrollTo().performClick()
        advance(100)
        compose.onAllNodesWithText("Connecting").onFirst().assertExists()
        advance(20_000)
        compose.onNodeWithText("Your AirPods did not answer").assertExists()
    }

    // Accessibility

    @Test
    fun `everything that can be tapped has a name`() {
        app.connectAccessory(AppSettings())
        val isNameless = SemanticsMatcher("is clickable without a name") { node ->
            val config = node.config
            val isClickable = hasClickAction().matches(node)
            val name = config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text } +
                config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString("") +
                (config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty())
            isClickable && name.isBlank()
        }
        for (tab in listOf("Home", "Noise", "Controls", "Audio", "Device")) {
            inDock(tab).performClick()
            compose.waitForIdle()
            assertTrue("$tab has nameless controls", compose.onAllNodes(isNameless).fetchSemanticsNodes().isEmpty())
        }
    }
}
