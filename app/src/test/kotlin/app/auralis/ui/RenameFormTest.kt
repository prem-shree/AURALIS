/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.ui.device.RenameForm
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Without the dialogue around it: text fields in dialogues never become idle under Robolectric. */
@RunWith(RobolectricTestRunner::class)
class RenameFormTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `only a new name of acceptable length can be saved`() {
        val saved = mutableListOf<String>()
        compose.setContent { AuralisTheme(isDark = true) { RenameForm("Old", saved::add, onClose = {}) } }
        fun type(text: String) = compose.onNodeWithTag("name").performTextReplacement(text)

        compose.onNodeWithText("Save").assertIsNotEnabled()
        type("   ")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        // 40 characters, but two bytes each on the wire.
        type("ö".repeat(40))
        compose.onNodeWithText("Too long for your AirPods", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Save").assertIsNotEnabled()
        type(" Studio ")
        compose.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(listOf("Studio"), saved)
    }
}
