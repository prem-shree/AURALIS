/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.background.isSettled
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.DotGauge
import app.auralis.designsystem.component.Field
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.GlyphSelector
import app.auralis.designsystem.component.Hardware
import app.auralis.designsystem.component.HardwareImage
import app.auralis.designsystem.component.NoteLine
import app.auralis.designsystem.component.Notice
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.SectionTitle
import app.auralis.designsystem.component.StatusLine
import app.auralis.designsystem.component.Tone
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.component.WorkingDots
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.settle
import app.auralis.device.automation.ConversationReaction
import app.auralis.device.battery.BatteryLevel
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.model.Feature
import app.auralis.device.session.LinkFailure
import app.auralis.device.session.SettingState
import app.auralis.device.session.target
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt
import app.auralis.protocol.message.Placement
import app.auralis.protocol.proximity.LidState
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import app.auralis.ui.Actions
import app.auralis.ui.Route
import app.auralis.ui.SystemRequest
import app.auralis.ui.UiState
import app.auralis.ui.common.ConfirmationHaptics
import app.auralis.ui.common.LocalClock
import app.auralis.ui.common.Screen
import app.auralis.ui.common.explanation
import app.auralis.ui.common.freshness
import app.auralis.ui.common.label
import app.auralis.ui.common.linkSummary
import app.auralis.ui.common.modeOptions
import app.auralis.ui.common.note
import app.auralis.ui.common.pattern
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Screen(title = null) {
        TopBar(state, actions)
        Hero(state)
        LinkNotice(state, actions)
        AnimatedVisibility(state.isTalking) {
            Notice(
                title = stringResource(R.string.conversation),
                text = stringResource(
                    when (ui.settings.conversation.reaction) {
                        ConversationReaction.LOWER_VOLUME -> R.string.talking_now
                        ConversationReaction.PAUSE -> R.string.talking_now_paused
                        ConversationReaction.NOTHING -> R.string.talking_now_nothing
                    },
                ),
                icon = AuralisIcons.Talk,
                tone = Tone.ACTIVE,
            )
        }
        BatteryPanel(state)
        if (state.isReady) {
            if (Feature.LISTENING_MODES in state.features) ModePanel(state, actions)
            QuickSettings(ui, actions)
        }
        if (state.chosen != null) AboutDevice(state, actions)
    }
}

@Composable
private fun TopBar(state: AccessoryState, actions: Actions) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.wordmark),
            style = AuralisTheme.type.wordmark,
            color = AuralisTheme.colors.content,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        StatusButton(state) { actions.open(Route.DIAGNOSTICS) }
    }
}

/** Leads to the diagnostics from everywhere the state of the link is in question. */
@Composable
fun StatusButton(state: AccessoryState, onClick: () -> Unit) {
    val colors = AuralisTheme.colors
    val summary = state.linkSummary
    val description = stringResource(R.string.open_diagnostics, stringResource(summary.text))
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(colors.surface)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            AuralisIcons.Pulse,
            contentDescription = null,
            tint = when (summary.tone) {
                Tone.ACTIVE -> colors.accentText
                Tone.PROBLEM -> colors.danger
                Tone.NEUTRAL -> colors.contentMuted
            },
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun Hero(state: AccessoryState) {
    val mode = state.mode.target
    val pattern = if (state.isReady && mode != null) mode.pattern else FieldPattern.Idle
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Field(pattern, Modifier.fillMaxWidth().height(300.dp)) {
            val wear = state.wear
            val isPutAway = wear == null || (wear.left == Placement.IN_CASE && wear.right == Placement.IN_CASE)
            Crossfade(isPutAway, animationSpec = settle(), label = "hardware") { putAway ->
                if (putAway) CaseImage(state) else BudsImage(state)
            }
        }
        Text(
            state.name ?: stringResource(R.string.your_airpods),
            style = AuralisTheme.type.headline,
            color = AuralisTheme.colors.content,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        val summary = state.linkSummary
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatusLine(stringResource(summary.text), summary.tone)
            if (summary.isWorking) WorkingDots()
        }
    }
}

@Composable
private fun CaseImage(state: AccessoryState) {
    val isFaint = !state.isConnected && !state.isNearby
    HardwareImage(
        hardware = if (state.lid == LidState.OPEN) Hardware.CASE_OPEN else Hardware.CASE_CLOSED,
        description = if (state.wear == null) null else stringResource(R.string.wear_in_case),
        modifier = Modifier.height(184.dp),
        presence = if (isFaint) 0.5f else 1f,
    )
}

@Composable
private fun BudsImage(state: AccessoryState) {
    val left = state.wear?.left
    val right = state.wear?.right
    val leftText = left?.let { stringResource(it.label) }.orEmpty()
    val rightText = right?.let { stringResource(it.label) }.orEmpty()
    val description = "${stringResource(R.string.left)} $leftText, ${stringResource(R.string.right)} $rightText"
    Row(
        Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BudImage(Hardware.LEFT_BUD, left)
        BudImage(Hardware.RIGHT_BUD, right)
    }
}

/** A worn bud floats at full strength, one that is out sinks and fades. */
@Composable
private fun BudImage(hardware: Hardware, placement: Placement?) {
    val isWorn = placement == null || placement == Placement.IN_EAR
    val sink by animateDpAsState(if (isWorn) 0.dp else 14.dp, settle(), label = "sink")
    val strength by animateFloatAsState(if (isWorn) 1f else 0.4f, settle(), label = "strength")
    HardwareImage(hardware, description = null, modifier = Modifier.height(196.dp).aspectRatio(hardware.aspectRatio).offset { IntOffset(0, sink.roundToPx()) }, presence = strength)
}

/** The one thing that needs attention, with the button that helps. */
@Composable
private fun LinkNotice(state: AccessoryState, actions: Actions) {
    @Composable
    fun details() = AuralisButton(stringResource(R.string.action_details), { actions.open(Route.DIAGNOSTICS) }, kind = ButtonKind.SECONDARY)

    val link = state.link
    when {
        link is LinkState.Idle -> IdleNotice(link, state, actions)

        link is LinkState.Blocked -> Notice(
            title = stringResource(R.string.blocked_title),
            text = stringResource(if (link.failure == LinkFailure.NO_ANSWER) R.string.blocked_text_timeout else R.string.blocked_text),
            icon = AuralisIcons.Warning,
            tone = Tone.PROBLEM,
        ) {
            AuralisButton(stringResource(R.string.action_retry), actions::retryLink)
            details()
        }

        link is LinkState.Retrying -> Notice(
            title = stringResource(R.string.status_retrying),
            text = stringResource(R.string.retrying_text),
            icon = AuralisIcons.Refresh,
        ) {
            AuralisButton(stringResource(R.string.action_retry), actions::retryLink)
            details()
        }

        link == LinkState.Paused -> Notice(
            title = stringResource(R.string.paused_title),
            text = stringResource(R.string.paused_text),
            icon = AuralisIcons.Link,
        ) {
            AuralisButton(stringResource(R.string.action_resume), actions::retryLink)
        }
    }
}

@Composable
private fun IdleNotice(link: LinkState.Idle, state: AccessoryState, actions: Actions) {
    when (link.presence) {
        Presence.NOT_PERMITTED -> Notice(
            title = stringResource(R.string.permission_title),
            text = stringResource(R.string.permission_text),
            icon = AuralisIcons.Shield,
            tone = Tone.PROBLEM,
        ) {
            AuralisButton(stringResource(R.string.action_allow), { actions.ask(SystemRequest.BLUETOOTH_PERMISSION) })
        }

        Presence.BLUETOOTH_OFF -> CenteredAction(stringResource(R.string.action_turn_on), AuralisIcons.Bluetooth) {
            actions.ask(SystemRequest.TURN_ON_BLUETOOTH)
        }

        Presence.NOT_CHOSEN -> CenteredAction(stringResource(R.string.action_choose), AuralisIcons.Case) {
            actions.open(Route.CHOOSE)
        }

        else -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CenteredAction(
                text = stringResource(if (state.connecting == ConnectAttempt.ASKING) R.string.action_connecting else R.string.action_connect),
                icon = AuralisIcons.Bluetooth,
                isBusy = state.connecting == ConnectAttempt.ASKING,
                onClick = actions::connect,
            )
            when (state.connecting) {
                ConnectAttempt.NOT_REACHED -> Notice(
                    title = stringResource(R.string.connect_not_reached_title),
                    text = stringResource(R.string.connect_not_reached_text),
                    icon = AuralisIcons.Info,
                )

                ConnectAttempt.NOT_ALLOWED -> Notice(
                    title = stringResource(R.string.connect_not_allowed_title),
                    text = stringResource(R.string.connect_not_allowed_text),
                    icon = AuralisIcons.Info,
                ) {
                    AuralisButton(stringResource(R.string.action_bluetooth_settings), { actions.ask(SystemRequest.BLUETOOTH_SETTINGS) })
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun CenteredAction(text: String, icon: ImageVector, isBusy: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        AuralisButton(text, onClick, icon = icon, isBusy = isBusy)
    }
}

// Battery

@Composable
private fun BatteryPanel(state: AccessoryState) {
    // Ages in minutes, so once a minute is enough.
    val clock = LocalClock.current
    val now by produceState(clock.now(), state.battery) {
        while (true) {
            value = clock.now()
            delay(30_000)
        }
    }
    val battery = state.battery
    Panel(title = stringResource(R.string.battery), modifier = Modifier.testTag("battery")) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 20.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            if (battery.single != null) {
                LevelColumn(stringResource(R.string.single_label), battery.single, now, Modifier.weight(1f))
            } else {
                LevelColumn(stringResource(R.string.left), battery.left, now, Modifier.weight(1f))
                LevelColumn(stringResource(R.string.right), battery.right, now, Modifier.weight(1f))
                LevelColumn(stringResource(R.string.case_label), battery.case, now, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LevelColumn(label: String, level: BatteryLevel?, now: Long, modifier: Modifier) {
    val colors = AuralisTheme.colors
    val freshness = level?.freshness(now) ?: stringResource(R.string.battery_unknown)
    val spoken = if (level == null) stringResource(R.string.battery_spoken_unknown, label) else stringResource(R.string.battery_spoken, label, level.percent, freshness)
    val isLow = level != null && level.percent <= 20 && !level.isCharging
    val strength = if (level?.isCurrent == false) 0.55f else 1f
    Column(modifier.fillMaxHeight().clearAndSetSemantics { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = AuralisTheme.type.label, color = colors.contentMuted)
            if (level?.isCharging == true) Icon(AuralisIcons.Bolt, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(15.dp))
            if (isLow) Icon(AuralisIcons.Warning, contentDescription = null, tint = colors.danger, modifier = Modifier.size(15.dp))
        }
        Row(Modifier.alpha(strength), verticalAlignment = Alignment.Bottom) {
            Text(level?.percent?.toString() ?: stringResource(R.string.unknown_level), style = AuralisTheme.type.numeral, color = if (level == null) colors.contentFaint else colors.content, maxLines = 1)
            if (level != null) Text("%", style = AuralisTheme.type.label, color = colors.contentMuted, modifier = Modifier.padding(start = 3.dp, bottom = 5.dp))
        }
        DotGauge(
            fraction = level?.percent?.div(100f),
            fill = if (isLow) colors.danger else if (level?.isCharging == true) colors.accent else colors.content,
            isCharging = level?.isCharging == true,
            modifier = Modifier.alpha(strength),
        )
        Text(freshness, style = AuralisTheme.type.caption, color = colors.contentMuted)
    }
}

// Modes

@Composable
private fun ModePanel(state: AccessoryState, actions: Actions) {
    val mode = state.mode
    ConfirmationHaptics(mode)
    Panel(title = stringResource(R.string.mode_title)) {
        Column(Modifier.padding(12.dp)) {
            GlyphSelector(
                options = state.modeOptions(),
                selected = mode.target,
                isSettled = mode.isSettled,
                onSelect = { actions.request(Setting.Mode, it) },
                modifier = Modifier.testTag("modes"),
            )
            ModeCaption(mode, Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp))
        }
    }
}

/** Explains the mode, or what became of the request to change it. */
@Composable
fun ModeCaption(mode: SettingState<ListeningMode>?, modifier: Modifier = Modifier) {
    val note = mode.note(Setting.Mode, isReady = true)
    Column(modifier.heightIn(min = 40.dp), verticalArrangement = Arrangement.Center) {
        if (note != null) NoteLine(note)
        val explained = mode?.value
        if (note == null && explained != null) {
            Text(stringResource(explained.explanation), style = AuralisTheme.type.label, color = AuralisTheme.colors.contentMuted)
        }
    }
}

// Quick settings

@Composable
private fun QuickSettings(ui: UiState, actions: Actions) {
    val state = ui.accessory
    val tiles = buildList<@Composable (Modifier) -> Unit> {
        if (Feature.CONVERSATION_AWARENESS in state.features) add { AccessoryTile(Setting.ConversationAwareness, R.string.conversation, AuralisIcons.Talk, state, actions, it) }
        if (Feature.EAR_DETECTION in state.features) {
            add { modifier ->
                val rules = ui.settings.earPlayback
                QuickTile(stringResource(R.string.ear_pause), rules.pauseOnRemoval, null, AuralisIcons.Ear, modifier) { isOn ->
                    actions.change { it.copy(earPlayback = it.earPlayback.copy(pauseOnRemoval = isOn)) }
                }
            }
        }
        if (Feature.PERSONALIZED_VOLUME in state.features) add { AccessoryTile(Setting.PersonalizedVolume, R.string.personalized_volume, AuralisIcons.Person, state, actions, it) }
        if (Feature.HEAD_GESTURES in state.features) {
            add { modifier ->
                val isOn = ui.settings.answersCallsByGesture && ui.phone.canAnswerCalls
                QuickTile(stringResource(R.string.gestures_calls), isOn, null, AuralisIcons.Nod, modifier) { wanted ->
                    // The permission dialogue switches the setting on once it is granted.
                    if (wanted && !ui.phone.canAnswerCalls) actions.ask(SystemRequest.PHONE_PERMISSION)
                    else actions.change { it.copy(answersCallsByGesture = wanted) }
                }
            }
        }
    }
    if (tiles.isEmpty()) return
    Column {
        SectionTitle(stringResource(R.string.quick_settings))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tiles.chunked(2).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun AccessoryTile(setting: Setting<Boolean>, title: Int, icon: ImageVector, state: AccessoryState, actions: Actions, modifier: Modifier) {
    val current = state.settings[setting]
    ConfirmationHaptics(current)
    val status = when (current) {
        null -> stringResource(R.string.quick_unknown)
        is SettingState.Pending, is SettingState.Waiting -> stringResource(R.string.quick_changing)
        else -> null
    }
    QuickTile(stringResource(title), current.target == true, status, icon, modifier) { actions.request(setting, it) }
}

@Composable
private fun QuickTile(title: String, isOn: Boolean, status: String?, icon: ImageVector, modifier: Modifier, onChange: (Boolean) -> Unit) {
    val colors = AuralisTheme.colors
    val haptics = LocalHapticFeedback.current
    val state = status ?: stringResource(if (isOn) R.string.quick_on else R.string.quick_off)
    Column(
        modifier
            .clip(AuralisTheme.panelShape)
            .background(if (isOn) colors.accentSoft else colors.surface)
            .border(1.dp, if (isOn) colors.accent.copy(alpha = 0.5f) else colors.hairline, AuralisTheme.panelShape)
            .toggleable(isOn, role = Role.Switch) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onChange(it)
            }
            .semantics { stateDescription = state }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (isOn) colors.accentText else colors.contentMuted, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = AuralisTheme.type.bodyStrong, color = colors.content)
            Text(state, style = AuralisTheme.type.label, color = if (isOn) colors.accentText else colors.contentMuted)
        }
    }
}

// Device

@Composable
private fun AboutDevice(state: AccessoryState, actions: Actions) {
    Panel(title = stringResource(R.string.section_device)) {
        ValueRow(stringResource(R.string.device_model), state.model?.displayName ?: stringResource(R.string.device_unknown))
        RowDivider()
        ValueRow(stringResource(R.string.device_firmware), state.firmware ?: stringResource(R.string.device_unknown), onClick = { actions.open(Route.DEVICE) })
    }
}
