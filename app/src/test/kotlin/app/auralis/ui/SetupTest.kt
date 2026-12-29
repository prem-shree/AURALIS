/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.auralis.background.WakeReceiver
import app.auralis.bluetooth.PairedAccessory
import app.auralis.bluetooth.compat.Outlook
import app.auralis.bluetooth.compat.PhoneInfo
import app.auralis.data.AppSettings
import app.auralis.data.ChosenAccessory
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.engine.AccessoryState
import app.auralis.ui.setup.SetupScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@RunWith(RobolectricTestRunner::class)
class SetupTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val phone = PhoneFacts(PhoneInfo(30, "11", "Maker", "Model", "B", "2021-01-01"), Outlook.UNLIKELY)

    @Test
    fun `location being switched off does not hold up the setup`() {
        val buds = PairedAccessory("00:11:22:33:44:55", "My buds", isConnected = true)
        var accessory by mutableStateOf(AccessoryState(link = LinkState.Idle(Presence.NOT_CHOSEN)))
        var isFinished = false
        compose.setContent {
            AuralisTheme(isDark = true) {
                SetupScreen(
                    ui = UiState(accessory, AppSettings(), phone.copy(isPermitted = true, canScan = false)),
                    paired = listOf(buds),
                    wasPermissionDenied = false,
                    onAsk = {},
                    onChoose = { accessory = AccessoryState(chosen = ChosenAccessory(it.address, it.name)) },
                    onFinish = { isFinished = true },
                )
            }
        }
        compose.onNodeWithText("Get started").performClick()
        compose.onNodeWithText("Choose your AirPods").assertExists()
        compose.onNodeWithText("Continue").assertIsNotEnabled()
        compose.onNodeWithText("My buds").performClick()
        compose.onNodeWithText("Continue").assertIsEnabled().performClick()
        compose.onNodeWithText("Android 11 normally cannot open the control channel", substring = true).assertExists()
        compose.onNodeWithText("Skip").performClick()
        assertEquals(true, isFinished)
    }

    @Test
    fun `the Bluetooth process can reach the wake-up receiver`() {
        val context = compose.activity
        val receiver = context.packageManager.getReceiverInfo(ComponentName(context, WakeReceiver::class.java), 0)
        assertTrue(receiver.exported)
    }
}
