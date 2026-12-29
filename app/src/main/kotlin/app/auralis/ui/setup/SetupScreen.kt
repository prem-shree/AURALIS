/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.setup

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.bluetooth.PairedAccessory
import app.auralis.bluetooth.compat.Outlook
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.Field
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.Hardware
import app.auralis.designsystem.component.HardwareImage
import app.auralis.designsystem.component.Notice
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RadioRow
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.ui.SystemRequest
import app.auralis.ui.UiState

enum class SetupStep { WELCOME, PERMISSION, CHOOSE, FINISH }

/** From the first start to the first connection. Android asks its own questions in between. */
@Composable
fun SetupScreen(
    ui: UiState,
    paired: List<PairedAccessory>,
    wasPermissionDenied: Boolean,
    onAsk: (SystemRequest) -> Unit,
    onChoose: (PairedAccessory) -> Unit,
    onFinish: () -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(SetupStep.WELCOME) }
    BackHandler(step != SetupStep.WELCOME) { step = SetupStep.entries[step.ordinal - 1] }
    val isPermitted = (ui.accessory.link as? LinkState.Idle)?.presence != Presence.NOT_PERMITTED && ui.phone.canScan
    AnimatedContent(
        targetState = step,
        transitionSpec = {
            val direction = if (targetState > initialState) 1 else -1
            (fadeIn() + slideInHorizontally { it / 8 * direction }) togetherWith fadeOut()
        },
        label = "setup",
        modifier = Modifier.testTag("setup"),
    ) { shown ->
        when (shown) {
            SetupStep.WELCOME -> Welcome { step = if (isPermitted) SetupStep.CHOOSE else SetupStep.PERMISSION }

            SetupStep.PERMISSION -> Page(
                title = stringResource(R.string.setup_permission_title),
                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    stringResource(R.string.setup_permission_text)
                } else {
                    stringResource(R.string.setup_permission_text_old, ui.phone.info.release)
                },
                buttons = {
                    if (isPermitted) {
                        AuralisButton(stringResource(R.string.action_continue), { step = SetupStep.CHOOSE })
                    } else {
                        AuralisButton(stringResource(R.string.action_allow), { onAsk(SystemRequest.BLUETOOTH_PERMISSION) })
                        if (wasPermissionDenied) {
                            AuralisButton(stringResource(R.string.action_app_settings), { onAsk(SystemRequest.APP_SETTINGS) }, kind = ButtonKind.SECONDARY)
                        }
                    }
                },
            ) {
                if (wasPermissionDenied && !isPermitted) {
                    Notice(stringResource(R.string.permission_title), stringResource(R.string.setup_permission_denied), icon = AuralisIcons.Info)
                }
            }

            SetupStep.CHOOSE -> Page(
                title = stringResource(R.string.setup_choose_title),
                text = if (paired.isEmpty()) "" else stringResource(R.string.setup_choose_text),
                buttons = {
                    AuralisButton(stringResource(R.string.action_continue), { step = SetupStep.FINISH }, isEnabled = ui.accessory.chosen != null)
                },
            ) {
                AccessoryList(ui, paired, onAsk, onChoose)
            }

            SetupStep.FINISH -> Page(
                title = stringResource(R.string.setup_companion_title),
                text = stringResource(if (ui.phone.supportsCompanion) R.string.companion_text else R.string.companion_unsupported),
                buttons = {
                    if (ui.phone.supportsCompanion && !ui.phone.isCompanion) {
                        AuralisButton(stringResource(R.string.companion_register), { onAsk(SystemRequest.COMPANION) })
                        AuralisButton(stringResource(R.string.action_skip), onFinish, kind = ButtonKind.SECONDARY)
                    } else {
                        AuralisButton(stringResource(R.string.setup_finish), onFinish)
                    }
                },
            ) {
                if (ui.phone.isCompanion) Notice(stringResource(R.string.companion_title), stringResource(R.string.companion_active), icon = AuralisIcons.Check)
                // Better to hear it now than to wonder later.
                val outlook = ui.phone.outlook
                if (outlook == Outlook.UNCERTAIN || outlook == Outlook.UNLIKELY) {
                    Notice(
                        title = stringResource(R.string.diag_phone),
                        text = if (outlook == Outlook.UNLIKELY) stringResource(R.string.outlook_unlikely, ui.phone.info.release) else stringResource(R.string.outlook_uncertain),
                        icon = AuralisIcons.Info,
                    )
                }
            }
        }
    }
}

@Composable
private fun Welcome(onStart: () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(stringResource(R.string.wordmark), style = AuralisTheme.type.wordmark, color = AuralisTheme.colors.content, modifier = Modifier.padding(top = 20.dp))
        Field(FieldPattern.Adaptive, Modifier.fillMaxWidth().height(380.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (bud in listOf(Hardware.LEFT_BUD, Hardware.RIGHT_BUD)) {
                    HardwareImage(bud, description = null, modifier = Modifier.height(210.dp).aspectRatio(bud.aspectRatio))
                }
            }
        }
        Column(Modifier.widthIn(max = 460.dp).padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.setup_welcome_title),
                style = AuralisTheme.type.headline,
                color = AuralisTheme.colors.content,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.setup_welcome_text),
                style = AuralisTheme.type.body,
                color = AuralisTheme.colors.contentMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, bottom = 28.dp),
            )
            AuralisButton(stringResource(R.string.setup_start), onStart, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Page(title: String, text: String, buttons: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 20.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 56.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(title, style = AuralisTheme.type.headline, color = AuralisTheme.colors.content, modifier = Modifier.semantics { heading() })
                    if (text.isNotEmpty()) Text(text, style = AuralisTheme.type.body, color = AuralisTheme.colors.contentMuted)
                }
                content()
            }
            Row(Modifier.heightIn(min = 88.dp).padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons() }
        }
    }
}

/** Also shown later, when the user switches to other AirPods. */
@Composable
fun AccessoryList(ui: UiState, paired: List<PairedAccessory>, onAsk: (SystemRequest) -> Unit, onChoose: (PairedAccessory) -> Unit) {
    val isOff = (ui.accessory.link as? LinkState.Idle)?.presence == Presence.BLUETOOTH_OFF
    when {
        isOff -> Notice(stringResource(R.string.status_off), stringResource(R.string.setup_choose_off), icon = AuralisIcons.Bluetooth) {
            AuralisButton(stringResource(R.string.action_turn_on), { onAsk(SystemRequest.TURN_ON_BLUETOOTH) })
        }

        paired.isEmpty() -> Notice(stringResource(R.string.setup_choose_none_title), stringResource(R.string.setup_choose_none_text), icon = AuralisIcons.Case) {
            AuralisButton(stringResource(R.string.action_bluetooth_settings), { onAsk(SystemRequest.BLUETOOTH_SETTINGS) })
        }

        else -> Panel(Modifier.selectableGroup()) {
            paired.forEachIndexed { index, accessory ->
                if (index > 0) RowDivider()
                RadioRow(
                    title = accessory.name,
                    description = stringResource(if (accessory.isConnected) R.string.setup_choose_connected else R.string.setup_choose_paired),
                    icon = AuralisIcons.Case,
                    isSelected = accessory.address == ui.accessory.chosen?.address,
                    onSelect = { onChoose(accessory) },
                )
            }
        }
    }
}
