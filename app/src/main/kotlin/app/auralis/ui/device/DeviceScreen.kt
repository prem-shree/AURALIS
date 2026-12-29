/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.device

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.auralis.BuildConfig
import app.auralis.R
import app.auralis.data.ThemeChoice
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.ChoiceBar
import app.auralis.designsystem.component.Hardware
import app.auralis.designsystem.component.HardwareImage
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.StatusLine
import app.auralis.designsystem.component.SwitchRow
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.engine.AccessoryState
import app.auralis.protocol.Commands
import app.auralis.protocol.proximity.LidState
import app.auralis.ui.Actions
import app.auralis.ui.Route
import app.auralis.ui.SystemRequest
import app.auralis.ui.UiState
import app.auralis.ui.common.ChoiceBlock
import app.auralis.ui.common.Screen
import app.auralis.ui.common.linkSummary

@Composable
fun DeviceScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Screen(stringResource(R.string.title_device)) {
        if (state.chosen != null) {
            Portrait(state)
            IdentityPanel(state, actions)
        }
        ConnectionPanel(ui, actions)
        NotificationPanel(ui, actions)
        AppearancePanel(ui, actions)
        if (state.chosen != null) AccessoryPanel(actions)
        AboutPanel(actions)
    }
}

@Composable
private fun Portrait(state: AccessoryState) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HardwareImage(if (state.lid == LidState.OPEN) Hardware.CASE_OPEN else Hardware.CASE_CLOSED, description = null, modifier = Modifier.height(150.dp))
        val summary = state.linkSummary
        StatusLine(stringResource(summary.text), summary.tone)
    }
}

@Composable
private fun IdentityPanel(state: AccessoryState, actions: Actions) {
    val information = state.session?.information
    var isRenaming by rememberSaveable { mutableStateOf(false) }
    val unknown = stringResource(R.string.device_unknown)
    Panel {
        ValueRow(
            stringResource(R.string.device_name),
            state.name ?: unknown,
            description = if (state.isReady) null else stringResource(R.string.needs_connection),
            isEnabled = state.isReady,
            onClick = { isRenaming = true },
        )
        RowDivider()
        ValueRow(stringResource(R.string.device_model), state.model?.displayName ?: unknown)
        RowDivider()
        ValueRow(stringResource(R.string.device_model_number), information?.modelNumber ?: state.chosen?.modelNumber ?: unknown)
        RowDivider()
        ValueRow(stringResource(R.string.device_firmware), value = null, description = (state.firmware ?: unknown) + "\n" + stringResource(R.string.device_firmware_text))
        information?.pendingFirmware?.let {
            RowDivider()
            ValueRow(stringResource(R.string.device_firmware_pending), it)
        }
        if (information != null) {
            SerialRow(R.string.device_serial, information.serialNumber)
            SerialRow(R.string.device_serial_left, information.leftSerialNumber)
            SerialRow(R.string.device_serial_right, information.rightSerialNumber)
        }
    }
    if (isRenaming) {
        RenameDialog(
            current = state.name.orEmpty(),
            onRename = {
                actions.rename(it)
                isRenaming = false
            },
            onClose = { isRenaming = false },
        )
    }
}

/** Serial numbers identify the owner's hardware, so they do not show up in a casual screenshot. */
@Composable
private fun SerialRow(label: Int, serial: String?) {
    if (serial == null) return
    var isShown by rememberSaveable { mutableStateOf(false) }
    RowDivider()
    ValueRow(stringResource(label), if (isShown) serial else stringResource(R.string.device_serial_hidden), onClick = { isShown = !isShown })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RenameDialog(current: String, onRename: (String) -> Unit, onClose: () -> Unit) {
    BasicAlertDialog(onDismissRequest = onClose) {
        Panel { RenameForm(current, onRename, onClose) }
    }
}

@Composable
internal fun RenameForm(current: String, onRename: (String) -> Unit, onClose: () -> Unit) {
    val colors = AuralisTheme.colors
    var draft by rememberSaveable { mutableStateOf(current) }
    val name = draft.trim()
    val isTooLong = name.encodeToByteArray().size > Commands.MAX_NAME_BYTES
    val canSave = name.isNotEmpty() && !isTooLong && name != current
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.rename_title), style = AuralisTheme.type.title, color = colors.content)
        Text(stringResource(R.string.rename_text), style = AuralisTheme.type.body, color = colors.contentMuted)
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            singleLine = true,
            isError = isTooLong,
            supportingText = if (isTooLong) ({ Text(stringResource(R.string.rename_too_long)) }) else null,
            textStyle = AuralisTheme.type.body,
            shape = AuralisTheme.insetShape,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = colors.accent, cursorColor = colors.accentText),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canSave) onRename(name) }),
            modifier = Modifier.fillMaxWidth().testTag("name"),
        )
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AuralisButton(stringResource(R.string.action_cancel), onClose, kind = ButtonKind.SECONDARY)
            AuralisButton(stringResource(R.string.action_save), { onRename(name) }, isEnabled = canSave)
        }
    }
}

@Composable
private fun ConnectionPanel(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Panel(title = stringResource(R.string.connection_title)) {
        val summary = state.linkSummary
        ValueRow(stringResource(R.string.diag_link), value = null, description = stringResource(summary.text), onClick = { actions.open(Route.DIAGNOSTICS) })
        if (state.isReady || state.link == LinkState.Paused) {
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.link_pause),
                description = stringResource(R.string.link_pause_text),
                isOn = state.link == LinkState.Paused,
                onChange = { if (it) actions.pauseLink() else actions.retryLink() },
            )
        }
        if (state.chosen != null) {
            RowDivider()
            CompanionRow(ui, actions)
        }
        val canConnect = (state.link as? LinkState.Idle)?.presence == Presence.AWAY
        if (state.isConnected || canConnect) {
            Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 18.dp)) {
                when {
                    !state.isConnected -> AuralisButton(stringResource(R.string.action_connect), actions::connect)
                    ui.phone.canDisconnect -> AuralisButton(stringResource(R.string.action_disconnect), actions::disconnect, kind = ButtonKind.SECONDARY)
                    // Apps cannot end the connection here, so lead to where the user can.
                    else -> AuralisButton(stringResource(R.string.action_bluetooth_settings), { actions.ask(SystemRequest.BLUETOOTH_SETTINGS) }, kind = ButtonKind.SECONDARY)
                }
            }
        }
    }
}

@Composable
private fun CompanionRow(ui: UiState, actions: Actions) {
    val phone = ui.phone
    ValueRow(
        title = stringResource(R.string.companion_title),
        value = if (!phone.isCompanion && phone.supportsCompanion) stringResource(R.string.companion_register) else null,
        description = stringResource(
            when {
                !phone.supportsCompanion -> R.string.companion_unsupported
                phone.isCompanion -> R.string.companion_active
                else -> R.string.companion_text
            },
        ),
        icon = AuralisIcons.Link,
        onClick = if (phone.isCompanion || !phone.supportsCompanion) null else ({ actions.ask(SystemRequest.COMPANION) }),
    )
}

@Composable
private fun NotificationPanel(ui: UiState, actions: Actions) {
    Panel(title = stringResource(R.string.notifications_title)) {
        SwitchRow(
            title = stringResource(R.string.low_battery_alert),
            description = stringResource(R.string.low_battery_alert_text),
            isOn = ui.settings.warnsAboutLowBattery && ui.phone.canNotify,
            onChange = { isOn -> actions.change { it.copy(warnsAboutLowBattery = isOn) } },
            isEnabled = ui.phone.canNotify,
        )
        if (!ui.phone.canNotify) {
            RowDivider()
            ValueRow(
                title = stringResource(R.string.action_allow),
                value = null,
                description = stringResource(R.string.notifications_off),
                onClick = { actions.ask(SystemRequest.NOTIFICATION_PERMISSION) },
            )
        }
    }
}

@Composable
private fun AppearancePanel(ui: UiState, actions: Actions) {
    Panel(title = stringResource(R.string.appearance_title)) {
        ChoiceBlock(stringResource(R.string.theme), description = null) {
            ChoiceBar(
                choices = listOf(
                    Choice(ThemeChoice.SYSTEM, stringResource(R.string.theme_system)),
                    Choice(ThemeChoice.LIGHT, stringResource(R.string.theme_light)),
                    Choice(ThemeChoice.DARK, stringResource(R.string.theme_dark)),
                ),
                selected = ui.settings.theme,
                onSelect = { theme -> actions.change { it.copy(theme = theme) } },
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RowDivider()
            SwitchRow(
                title = stringResource(R.string.wallpaper_colors),
                description = stringResource(R.string.wallpaper_colors_text),
                isOn = ui.settings.usesWallpaperColors,
                onChange = { isOn -> actions.change { it.copy(usesWallpaperColors = isOn) } },
            )
        }
    }
}

@Composable
private fun AccessoryPanel(actions: Actions) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    Panel {
        ValueRow(stringResource(R.string.switch_accessory), value = null, icon = AuralisIcons.Case, onClick = { actions.open(Route.CHOOSE) })
        RowDivider()
        ValueRow(stringResource(R.string.forget), value = null, icon = AuralisIcons.Delete, onClick = { isAsking = true })
    }
    if (isAsking) {
        AlertDialog(
            onDismissRequest = { isAsking = false },
            containerColor = AuralisTheme.colors.surface,
            title = { Text(stringResource(R.string.forget), style = AuralisTheme.type.title) },
            text = { Text(stringResource(R.string.forget_text), style = AuralisTheme.type.body, color = AuralisTheme.colors.contentMuted) },
            confirmButton = {
                AuralisButton(
                    stringResource(R.string.forget),
                    {
                        isAsking = false
                        actions.forget()
                    },
                    kind = ButtonKind.DANGER,
                )
            },
            dismissButton = { AuralisButton(stringResource(R.string.action_cancel), { isAsking = false }, kind = ButtonKind.SECONDARY) },
        )
    }
}

@Composable
private fun AboutPanel(actions: Actions) {
    Panel(title = stringResource(R.string.about_title)) {
        ValueRow(stringResource(R.string.about_version), BuildConfig.VERSION_NAME)
        RowDivider()
        ValueRow(stringResource(R.string.about_licenses), value = null, onClick = { actions.open(Route.LICENSES) })
        RowDivider()
        Text(
            stringResource(R.string.about_disclaimer),
            style = AuralisTheme.type.label,
            color = AuralisTheme.colors.contentMuted,
            modifier = Modifier.padding(20.dp),
        )
    }
}
