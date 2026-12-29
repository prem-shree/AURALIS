/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.background.label
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.ChoiceBar
import app.auralis.designsystem.component.ModeGlyph
import app.auralis.designsystem.component.NoteLine
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RadioRow
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.RowNote
import app.auralis.designsystem.component.SwitchRow
import app.auralis.designsystem.component.Tone
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.automation.GestureSensitivity
import app.auralis.device.automation.ModeCycle
import app.auralis.device.automation.PressAction
import app.auralis.device.automation.PressAssignments
import app.auralis.device.model.Feature
import app.auralis.device.session.target
import app.auralis.engine.AccessoryState
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import app.auralis.protocol.message.StemPress
import app.auralis.protocol.setting.CallControls
import app.auralis.protocol.setting.HoldAction
import app.auralis.protocol.setting.HoldAssignment
import app.auralis.protocol.setting.HoldDuration
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.PressSpeed
import app.auralis.protocol.setting.Setting
import app.auralis.ui.Actions
import app.auralis.ui.Route
import app.auralis.ui.SystemRequest
import app.auralis.ui.UiState
import app.auralis.ui.common.AccessoryChoice
import app.auralis.ui.common.ChoiceBlock
import app.auralis.ui.common.ConfirmationHaptics
import app.auralis.ui.common.NeedsConnection
import app.auralis.ui.common.Screen
import app.auralis.ui.common.glyph
import app.auralis.ui.common.icon
import app.auralis.ui.common.label
import app.auralis.ui.common.modeOptions
import app.auralis.ui.common.note
import app.auralis.ui.common.standard
import kotlinx.coroutines.launch

@Composable
fun ControlsScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    var editing by rememberSaveable { mutableStateOf<Pair<PressKind, Side>?>(null) }
    Screen(stringResource(R.string.title_controls)) {
        NeedsConnection(state, actions)
        if (Feature.PRESS_AND_HOLD in state.features) HoldPanel(ui, actions)
        if (Feature.CUSTOM_PRESSES in state.features) PressPanel(ui.settings.presses, state.settings[Setting.PressAndHold].target) { kind, side -> editing = kind to side }
        if (Feature.CALL_CONTROLS in state.features) CallPanel(state, actions)
        if (Feature.HEAD_GESTURES in state.features) GesturePanel(ui, actions)
        TimingPanel(state, actions)
    }
    editing?.let { (kind, side) ->
        PressSheet(
            kind = kind,
            side = side,
            selected = ui.settings.presses[kind, side],
            onSelect = { action ->
                actions.change { it.copy(presses = it.presses.with(kind, side, action), hasCustomisedPresses = true) }
            },
            onClose = { editing = null },
        )
    }
}

// What the AirPods do by themselves

@Composable
private fun HoldPanel(ui: UiState, actions: Actions) {
    val state = ui.accessory
    val current = state.settings[Setting.PressAndHold]
    ConfirmationHaptics(current)
    val assignment = current.target
    val choices = listOf(
        Choice(HoldAction.LISTENING_MODE, stringResource(R.string.hold_mode)),
        Choice(HoldAction.VOICE_ASSISTANT, stringResource(R.string.hold_assistant)),
    )
    Panel(title = stringResource(R.string.hold_title)) {
        Text(
            stringResource(R.string.hold_text),
            style = AuralisTheme.type.label,
            color = AuralisTheme.colors.contentMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp),
        )
        for (side in Side.entries) {
            val isOverridden = ui.settings.presses.claimed.contains(PressKind.HOLD)
            ChoiceBlock(
                stringResource(if (side == Side.LEFT) R.string.left else R.string.right),
                description = if (isOverridden) stringResource(R.string.hold_overridden) else null,
            ) {
                ChoiceBar(
                    choices = choices,
                    selected = assignment?.get(side),
                    onSelect = { action ->
                        // Both sides travel in one message, so the other one has to be repeated.
                        val other = assignment?.get(side.other) ?: HoldAction.LISTENING_MODE
                        actions.request(
                            Setting.PressAndHold,
                            if (side == Side.LEFT) HoldAssignment(left = action, right = other) else HoldAssignment(left = other, right = action),
                        )
                    },
                    isEnabled = state.isReady,
                )
            }
        }
        NoteLine(current.note(Setting.PressAndHold, state.isReady), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp))
        if (Feature.MODE_CYCLE in state.features) {
            RowDivider()
            CycleBlock(ui, actions)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CycleBlock(ui: UiState, actions: Actions) {
    val state = ui.accessory
    val current = state.settings[Setting.ModeCycle]
    val cycle = current.target ?: ui.settings.effectiveModeCycle
    ChoiceBlock(
        stringResource(R.string.cycle_title),
        stringResource(R.string.cycle_text),
        current.note(Setting.ModeCycle, state.isReady),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.modeOptions().forEach { option ->
                val isIn = option.value in cycle
                CycleChip(option.value, option.label, isIn, isEnabled = state.isReady && !(isIn && cycle.size <= ModeCycle.MINIMUM)) {
                    actions.request(Setting.ModeCycle, if (it) cycle + option.value else cycle - option.value)
                }
            }
        }
    }
}

@Composable
private fun CycleChip(mode: ListeningMode, label: String, isIn: Boolean, isEnabled: Boolean, onChange: (Boolean) -> Unit) {
    val colors = AuralisTheme.colors
    val haptics = LocalHapticFeedback.current
    val container by animateColorAsState(if (isIn) colors.accentSoft else colors.surfaceRaised, label = "container")
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(AuralisTheme.controlShape)
            .background(container)
            .border(1.5.dp, if (isIn) colors.accent else colors.surfaceRaised, AuralisTheme.controlShape)
            .toggleable(isIn, enabled = isEnabled, role = Role.Checkbox) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onChange(it)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ModeGlyph(mode.glyph, if (isIn) colors.accentText else colors.contentMuted, size = 20.dp)
        Text(label, style = AuralisTheme.type.label, color = if (isIn) colors.content else colors.contentMuted)
    }
}

// What this phone does instead

@Composable
private fun PressPanel(presses: PressAssignments, hold: HoldAssignment?, onEdit: (PressKind, Side) -> Unit) {
    Panel(title = stringResource(R.string.presses_title)) {
        Text(
            stringResource(R.string.presses_text),
            style = AuralisTheme.type.label,
            color = AuralisTheme.colors.contentMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 4.dp),
        )
        PressKind.entries.forEachIndexed { index, kind ->
            if (index > 0) RowDivider()
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(kind.label), style = AuralisTheme.type.bodyStrong, color = AuralisTheme.colors.content)
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (side in Side.entries) {
                        PressCell(kind, side, presses, hold, Modifier.weight(1f).fillMaxHeight()) { onEdit(kind, side) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PressCell(kind: PressKind, side: Side, presses: PressAssignments, hold: HoldAssignment?, modifier: Modifier, onClick: () -> Unit) {
    val colors = AuralisTheme.colors
    val action = presses[kind, side]
    val isOwn = action != PressAction.STANDARD
    // Unchanged presses show what they do, not just that they are unchanged.
    val effect = if (isOwn) action else presses.resolve(StemPress(kind, side), hold)
    val sideName = stringResource(if (side == Side.LEFT) R.string.left else R.string.right)
    val description = "${stringResource(R.string.press_on_side, stringResource(kind.label), sideName)}: ${stringResource(effect.label)}"
    Row(
        modifier
            .heightIn(min = 60.dp)
            .clip(AuralisTheme.controlShape)
            .background(if (isOwn) colors.accentSoft else colors.surfaceRaised)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(effect.icon, contentDescription = null, tint = if (isOwn) colors.accentText else colors.contentMuted, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(sideName, style = AuralisTheme.type.caption, color = colors.contentMuted)
            Text(stringResource(effect.label), style = AuralisTheme.type.label, color = colors.content)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PressSheet(kind: PressKind, side: Side, selected: PressAction, onSelect: (PressAction) -> Unit, onClose: () -> Unit) {
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = AuralisTheme.colors.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().selectableGroup().testTag("press sheet")) {
            Text(
                stringResource(R.string.press_on_side, stringResource(kind.label), stringResource(if (side == Side.LEFT) R.string.left else R.string.right)),
                style = AuralisTheme.type.title,
                color = AuralisTheme.colors.content,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
            )
            PressAction.entries.forEach { action ->
                RadioRow(
                    title = stringResource(action.label),
                    description = if (action == PressAction.STANDARD) stringResource(kind.standard) else null,
                    icon = action.icon,
                    isSelected = action == selected,
                    onSelect = {
                        onSelect(action)
                        scope.launch { sheet.hide() }.invokeOnCompletion { onClose() }
                    },
                )
            }
        }
    }
}

// Calls, gestures, timing

@Composable
private fun CallPanel(state: AccessoryState, actions: Actions) {
    Panel {
        val current = state.settings[Setting.Calls].target
        AccessoryChoice(
            Setting.Calls,
            stringResource(R.string.calls_title),
            listOf(
                Choice(CallControls.PRESS_ONCE_TO_MUTE, stringResource(R.string.calls_once_mutes)),
                Choice(CallControls.PRESS_ONCE_TO_HANG_UP, stringResource(R.string.calls_once_hangs_up)),
            ),
            state,
            actions,
            description = when (current) {
                CallControls.PRESS_ONCE_TO_MUTE -> stringResource(R.string.calls_text_mute)
                CallControls.PRESS_ONCE_TO_HANG_UP -> stringResource(R.string.calls_text_hang_up)
                null -> null
            },
        )
    }
}

@Composable
private fun GesturePanel(ui: UiState, actions: Actions) {
    val wantsGestures = ui.settings.answersCallsByGesture
    val isPermitted = ui.phone.canAnswerCalls
    Panel(title = stringResource(R.string.gestures_title)) {
        SwitchRow(
            title = stringResource(R.string.gestures_calls),
            description = stringResource(R.string.gestures_calls_text),
            icon = AuralisIcons.Nod,
            isOn = wantsGestures && isPermitted,
            onChange = { wanted ->
                if (wanted && !isPermitted) actions.ask(SystemRequest.PHONE_PERMISSION) else actions.change { it.copy(answersCallsByGesture = wanted) }
            },
            note = if (isPermitted) null else RowNote(stringResource(R.string.gestures_permission), Tone.NEUTRAL),
        )
        RowDivider()
        ChoiceBlock(stringResource(R.string.gestures_sensitivity), description = null) {
            ChoiceBar(
                choices = listOf(
                    Choice(GestureSensitivity.LOW, stringResource(R.string.sensitivity_low)),
                    Choice(GestureSensitivity.NORMAL, stringResource(R.string.sensitivity_normal)),
                    Choice(GestureSensitivity.HIGH, stringResource(R.string.sensitivity_high)),
                ),
                selected = ui.settings.gestureSensitivity,
                onSelect = { sensitivity -> actions.change { it.copy(gestureSensitivity = sensitivity) } },
            )
        }
        RowDivider()
        ValueRow(
            title = stringResource(R.string.gestures_try),
            description = stringResource(R.string.gestures_try_text),
            value = null,
            isEnabled = ui.accessory.isReady,
            onClick = { actions.open(Route.PRACTICE) },
        )
    }
}

@Composable
private fun TimingPanel(state: AccessoryState, actions: Actions) {
    val hasSpeed = Feature.PRESS_SPEED in state.features
    val hasHold = Feature.HOLD_DURATION in state.features
    if (!hasSpeed && !hasHold) return
    Panel(title = stringResource(R.string.timing_title)) {
        if (hasSpeed) {
            AccessoryChoice(
                Setting.PressSpeedSetting,
                stringResource(R.string.press_speed),
                listOf(
                    Choice(PressSpeed.DEFAULT, stringResource(R.string.timing_default)),
                    Choice(PressSpeed.SLOWER, stringResource(R.string.timing_slower)),
                    Choice(PressSpeed.SLOWEST, stringResource(R.string.timing_slowest)),
                ),
                state,
                actions,
                description = stringResource(R.string.press_speed_text),
            )
        }
        if (hasSpeed && hasHold) RowDivider()
        if (hasHold) {
            AccessoryChoice(
                Setting.HoldDurationSetting,
                stringResource(R.string.hold_duration),
                listOf(
                    Choice(HoldDuration.DEFAULT, stringResource(R.string.timing_default)),
                    Choice(HoldDuration.SHORTER, stringResource(R.string.timing_shorter)),
                    Choice(HoldDuration.SHORTEST, stringResource(R.string.timing_shortest)),
                ),
                state,
                actions,
                description = stringResource(R.string.hold_duration_text),
            )
        }
    }
}
