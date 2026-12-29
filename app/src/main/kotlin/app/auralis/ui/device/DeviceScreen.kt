/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.device

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.auralis.bluetooth.scan.CaseScan
import app.auralis.data.ThemeChoice
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.AuralisDialog
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.CaseScene
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.ChoiceBar
import app.auralis.designsystem.component.DialogContent
import app.auralis.designsystem.component.Field
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.RowNote
import app.auralis.designsystem.component.StatusLine
import app.auralis.designsystem.component.SwitchRow
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.Haptics
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.Space
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt
import app.auralis.protocol.Commands
import app.auralis.protocol.message.DeviceInformation
import app.auralis.protocol.proximity.LidState
import app.auralis.ui.Actions
import app.auralis.ui.Route
import app.auralis.ui.SystemRequest
import app.auralis.ui.UiState
import app.auralis.ui.common.ChoiceBlock
import app.auralis.ui.common.Screen
import app.auralis.ui.common.linkSummary
import app.auralis.ui.common.spokenPlacement
import app.auralis.ui.common.spot

@Composable
fun DeviceScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Screen(stringResource(R.string.title_device)) {
        if (state.chosen != null) {
            Portrait(ui, actions)
            IdentityPanel(state, actions)
        }
        ConnectionPanel(ui, actions)
        PopupPanel(ui, actions)
        NotificationPanel(ui, actions)
        LookAndFeelPanel(ui, actions)
        if (state.chosen != null) AccessoryPanel(actions)
        AboutPanel(actions)
    }
}

/** What it is, how it is connected, and the one button that changes that. */
@Composable
private fun Portrait(ui: UiState, actions: Actions) {
    val state = ui.accessory
    val wear = state.wear
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Field(FieldPattern.Idle, Modifier.fillMaxWidth().height(208.dp)) {
            CaseScene(
                isOpen = state.lid == LidState.OPEN,
                left = wear?.left.spot,
                right = wear?.right.spot,
                description = wear?.let { spokenPlacement(it) },
                modifier = Modifier.height(196.dp),
            )
        }
        val summary = state.linkSummary
        StatusLine(stringResource(summary.text), summary.tone, Modifier.padding(top = 8.dp), summary.isWorking)
        val isAway = (state.link as? LinkState.Idle)?.presence == Presence.AWAY
        if (state.isConnected || isAway) {
            val modifier = Modifier.padding(top = 18.dp)
            when {
                !state.isConnected -> {
                    val isAsking = state.connecting == ConnectAttempt.ASKING
                    AuralisButton(stringResource(if (isAsking) R.string.action_connecting else R.string.action_connect), actions::connect, modifier, isBusy = isAsking)
                }

                ui.phone.canDisconnect -> AuralisButton(stringResource(R.string.action_disconnect), actions::disconnect, modifier, ButtonKind.SECONDARY)
                // Apps cannot end the connection here, so lead to where the user can.
                else -> AuralisButton(stringResource(R.string.action_bluetooth_settings), { actions.ask(SystemRequest.BLUETOOTH_SETTINGS) }, modifier, ButtonKind.SECONDARY)
            }
        }
    }
}

@Composable
private fun IdentityPanel(state: AccessoryState, actions: Actions) {
    val information = state.session?.information
    var isRenaming by rememberSaveable { mutableStateOf(false) }
    val unknown = stringResource(R.string.device_unknown)
    Panel(title = stringResource(R.string.your_airpods)) {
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
        ValueRow(
            stringResource(R.string.device_firmware),
            value = null,
            // Too long for the side of a row.
            description = state.firmware ?: unknown,
            note = RowNote(stringResource(R.string.device_firmware_text)),
        )
        information?.pendingFirmware?.let {
            RowDivider()
            ValueRow(stringResource(R.string.device_firmware_pending), it)
        }
        if (information != null) SerialNumbers(information)
    }
    if (isRenaming) {
        AuralisDialog(onDismiss = { isRenaming = false }) {
            RenameForm(
                current = state.name.orEmpty(),
                onRename = {
                    actions.rename(it)
                    isRenaming = false
                },
                onClose = { isRenaming = false },
            )
        }
    }
}

/** Serial numbers identify the owner's hardware, so they do not show up in a casual screenshot. */
@Composable
private fun SerialNumbers(information: DeviceInformation) {
    val numbers = listOfNotNull(
        information.serialNumber?.let { R.string.device_serial_set to it },
        information.leftSerialNumber?.let { R.string.left to it },
        information.rightSerialNumber?.let { R.string.right to it },
    )
    if (numbers.isEmpty()) return
    var isShown by rememberSaveable { mutableStateOf(false) }
    RowDivider()
    ValueRow(
        stringResource(R.string.device_serials),
        stringResource(if (isShown) R.string.device_serials_hide else R.string.device_serials_show),
        isExpanded = isShown,
        onClick = { isShown = !isShown },
    )
    AnimatedVisibility(isShown) {
        Column(Modifier.padding(start = Space.inset, end = Space.inset, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, number) in numbers) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(label), style = AuralisTheme.type.label, color = AuralisTheme.colors.contentMuted, modifier = Modifier.weight(1f))
                    Text(number, style = AuralisTheme.type.label, color = AuralisTheme.colors.content)
                }
            }
        }
    }
}

@Composable
internal fun RenameForm(current: String, onRename: (String) -> Unit, onClose: () -> Unit) {
    val colors = AuralisTheme.colors
    var draft by rememberSaveable { mutableStateOf(current) }
    val name = draft.trim()
    val isTooLong = name.encodeToByteArray().size > Commands.MAX_NAME_BYTES
    val canSave = name.isNotEmpty() && !isTooLong && name != current
    DialogContent(
        title = stringResource(R.string.rename_title),
        text = stringResource(R.string.rename_text),
        buttons = {
            AuralisButton(stringResource(R.string.action_cancel), onClose, kind = ButtonKind.SECONDARY)
            AuralisButton(stringResource(R.string.action_save), { onRename(name) }, isEnabled = canSave)
        },
    ) {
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
    }
}

@Composable
private fun ConnectionPanel(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Panel(title = stringResource(R.string.connection_title)) {
        ValueRow(
            stringResource(R.string.diag_link),
            value = null,
            description = stringResource(state.linkSummary.text),
            onClick = { actions.open(Route.DIAGNOSTICS) },
        )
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
            CompanionBlock(ui, actions)
        }
    }
}

@Composable
private fun CompanionBlock(ui: UiState, actions: Actions) {
    val phone = ui.phone
    ValueRow(
        title = stringResource(R.string.companion_title),
        value = null,
        description = stringResource(
            when {
                !phone.supportsCompanion -> R.string.companion_unsupported
                phone.isCompanion -> R.string.companion_active
                else -> R.string.companion_text
            },
        ),
    )
    if (phone.canBecomeCompanion) {
        AuralisButton(
            stringResource(R.string.companion_register),
            { actions.ask(SystemRequest.COMPANION) },
            Modifier.padding(start = Space.inset, end = Space.inset, bottom = 18.dp),
            ButtonKind.SECONDARY,
        )
    }
}

/** What the popup reacts to, and what this phone allows. */
@Composable
private fun PopupPanel(ui: UiState, actions: Actions) {
    val settings = ui.settings
    val hasAccessory = ui.accessory.chosen != null
    Panel(title = stringResource(R.string.popup_title)) {
        SwitchRow(
            title = stringResource(R.string.popup_setting),
            description = stringResource(R.string.popup_setting_text) +
                if (CaseScan.isSupported) "" else " " + stringResource(R.string.popup_old_android, ui.phone.info.release),
            isOn = settings.showsPopup,
            onChange = { isOn -> actions.change { it.copy(showsPopup = isOn) } },
        )
        AnimatedVisibility(settings.showsPopup) {
            Column {
                RowDivider()
                SwitchRow(
                    title = stringResource(R.string.popup_setting_connection),
                    description = stringResource(R.string.popup_setting_connection_text),
                    isOn = settings.showsPopupOnConnection,
                    onChange = { isOn -> actions.change { it.copy(showsPopupOnConnection = isOn) } },
                )
                if (hasAccessory && ui.phone.canBecomeCompanion) {
                    RowDivider()
                    ValueRow(
                        title = stringResource(R.string.popup_as_notification),
                        value = null,
                        description = stringResource(R.string.popup_as_notification_text),
                        onClick = { actions.ask(SystemRequest.COMPANION) },
                    )
                }
            }
        }
        if (hasAccessory) {
            RowDivider()
            ValueRow(
                title = stringResource(R.string.popup_show_now),
                value = null,
                description = stringResource(R.string.popup_show_now_text),
                onClick = actions::showPopup,
            )
        }
    }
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
                title = stringResource(R.string.notifications_allow),
                value = null,
                description = stringResource(R.string.notifications_off),
                onClick = { actions.ask(SystemRequest.NOTIFICATION_PERMISSION) },
            )
        }
    }
}

@Composable
private fun LookAndFeelPanel(ui: UiState, actions: Actions) {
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
        RowDivider()
        HapticsSwitch(ui.settings.hasHaptics) { isOn -> actions.change { it.copy(hasHaptics = isOn) } }
    }
}

/** Turning it on can be felt. Turning it off is silent at once, including the switch itself. */
@Composable
private fun HapticsSwitch(isOn: Boolean, onChange: (Boolean) -> Unit) {
    val haptics = LocalHaptics.current
    var wasOn by remember { mutableStateOf(isOn) }
    LaunchedEffect(haptics.isEnabled) {
        if (haptics.isEnabled && !wasOn) haptics.play(Haptic.TOGGLE_ON)
        wasOn = haptics.isEnabled
    }
    CompositionLocalProvider(LocalHaptics provides remember { Haptics(isEnabled = false) {} }) {
        SwitchRow(stringResource(R.string.haptics), isOn, onChange, description = stringResource(R.string.haptics_text))
    }
}

@Composable
private fun AccessoryPanel(actions: Actions) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    Panel(title = stringResource(R.string.accessory_title)) {
        ValueRow(stringResource(R.string.switch_accessory), value = null, onClick = { actions.open(Route.CHOOSE) })
        RowDivider()
        ValueRow(stringResource(R.string.forget), value = null, isDestructive = true, onClick = { isAsking = true })
    }
    if (isAsking) {
        AuralisDialog(onDismiss = { isAsking = false }) {
            DialogContent(
                title = stringResource(R.string.forget),
                text = stringResource(R.string.forget_text),
                buttons = {
                    AuralisButton(stringResource(R.string.action_cancel), { isAsking = false }, kind = ButtonKind.SECONDARY)
                    AuralisButton(
                        stringResource(R.string.action_forget),
                        {
                            isAsking = false
                            actions.forget()
                        },
                        kind = ButtonKind.DANGER,
                    )
                },
            )
        }
    }
}

@Composable
private fun AboutPanel(actions: Actions) {
    Panel(title = stringResource(R.string.about_title), text = stringResource(R.string.about_disclaimer)) {
        ValueRow(stringResource(R.string.about_version), BuildConfig.VERSION_NAME)
        RowDivider()
        ValueRow(stringResource(R.string.about_licenses), value = null, onClick = { actions.open(Route.LICENSES) })
    }
}
