/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import app.auralis.designsystem.component.CaseScene
import app.auralis.designsystem.component.Field
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.GlyphSelector
import app.auralis.designsystem.component.Hardware
import app.auralis.designsystem.component.HardwareImage
import app.auralis.designsystem.component.NoteLine
import app.auralis.designsystem.component.Notice
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.SectionTitle
import app.auralis.designsystem.component.StatusLine
import app.auralis.designsystem.component.Tone
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.component.switchable
import app.auralis.designsystem.component.tappable
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.Space
import app.auralis.designsystem.theme.settle
import app.auralis.device.automation.ConversationReaction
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
import app.auralis.ui.common.BatteryColumns
import app.auralis.ui.common.ConfirmationHaptics
import app.auralis.ui.common.Screen
import app.auralis.ui.common.explanation
import app.auralis.ui.common.linkSummary
import app.auralis.ui.common.modeOptions
import app.auralis.ui.common.note
import app.auralis.ui.common.pattern
import app.auralis.ui.common.spokenPlacement
import app.auralis.ui.common.spot

@Composable
fun HomeScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Screen(title = null) {
        Column(Modifier.fillMaxWidth()) {
            TopBar(state, actions)
            Hero(state)
        }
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
        Panel(title = stringResource(R.string.battery), modifier = Modifier.testTag("battery")) {
            BatteryColumns(state.battery, Modifier.padding(Space.inset))
        }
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
private fun StatusButton(state: AccessoryState, onClick: () -> Unit) {
    val colors = AuralisTheme.colors
    val summary = state.linkSummary
    val description = stringResource(R.string.open_diagnostics, stringResource(summary.text))
    val tint by animateColorAsState(
        when (summary.tone) {
            Tone.ACTIVE -> colors.accentText
            Tone.PROBLEM -> colors.danger
            Tone.NEUTRAL -> colors.contentMuted
        },
        settle(),
        label = "status",
    )
    Box(
        Modifier
            .size(Space.touch)
            .tappable(CircleShape, onClick = onClick)
            .background(colors.surface)
            .border(1.dp, colors.hairline, CircleShape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(AuralisIcons.Pulse, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun Hero(state: AccessoryState) {
    val mode = state.mode.target
    val summary = state.linkSummary
    val pattern = when {
        summary.isWorking -> FieldPattern.Transparency
        state.isReady && mode != null -> mode.pattern
        else -> FieldPattern.Idle
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Field(pattern, Modifier.fillMaxWidth().height(292.dp)) {
            Crossfade(state.wear?.isWorn == true, animationSpec = settle(), label = "hardware") { isWorn ->
                if (isWorn) BudsImage(state) else CaseImage(state)
            }
        }
        Text(
            state.name ?: stringResource(R.string.your_airpods),
            style = AuralisTheme.type.headline,
            color = AuralisTheme.colors.content,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        StatusLine(stringResource(summary.text), summary.tone, Modifier.padding(top = 8.dp), summary.isWorking)
    }
}

/** Nobody is listening: the case, with the buds where they were last reported. */
@Composable
private fun CaseImage(state: AccessoryState) {
    val wear = state.wear
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
        CaseScene(
            isOpen = state.lid == LidState.OPEN,
            left = wear?.left.spot,
            right = wear?.right.spot,
            description = wear?.let { spokenPlacement(it) },
            modifier = Modifier.height(256.dp),
            presence = if (state.isConnected || state.isNearby) 1f else 0.5f,
        )
    }
}

@Composable
private fun BudsImage(state: AccessoryState) {
    val wear = state.wear
    val description = wear?.let { spokenPlacement(it) }.orEmpty()
    Row(
        Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BudImage(Hardware.LEFT_BUD, wear?.left)
        BudImage(Hardware.RIGHT_BUD, wear?.right)
    }
}

/** A worn bud floats at full strength, one that is out sinks and fades. */
@Composable
private fun BudImage(hardware: Hardware, placement: Placement?) {
    val isWorn = placement == null || placement == Placement.IN_EAR
    val sink by animateDpAsState(if (isWorn) 0.dp else 14.dp, settle(), label = "sink")
    val strength by animateFloatAsState(if (isWorn) 1f else 0.4f, settle(), label = "strength")
    HardwareImage(
        hardware,
        description = null,
        modifier = Modifier.height(196.dp).aspectRatio(hardware.aspectRatio).offset { IntOffset(0, sink.roundToPx()) },
        presence = strength,
    )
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
            ModeCaption(mode, Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 2.dp))
        }
    }
}

/** Explains the mode, or what became of the request to change it. */
@Composable
fun ModeCaption(mode: SettingState<ListeningMode>?, modifier: Modifier = Modifier) {
    val note = mode.note(Setting.Mode, isReady = true)
    Column(modifier.animateContentSize()) {
        val explained = mode?.value
        if (note == null && explained != null) {
            Text(stringResource(explained.explanation), style = AuralisTheme.type.label, color = AuralisTheme.colors.contentMuted)
        }
        NoteLine(note)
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
        Column(verticalArrangement = Arrangement.spacedBy(Space.gap)) {
            tiles.chunked(2).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.gap)) {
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
    val state = status ?: stringResource(if (isOn) R.string.quick_on else R.string.quick_off)
    val container by animateColorAsState(if (isOn) colors.accentSoft else colors.surface, settle(), label = "container")
    val outline by animateColorAsState(if (isOn) colors.accent.copy(alpha = 0.55f) else colors.hairline, settle(), label = "outline")
    val tint by animateColorAsState(if (isOn) colors.accentText else colors.contentMuted, settle(), label = "tint")
    Column(
        modifier
            .switchable(isOn, AuralisTheme.panelShape, onChange = onChange)
            .background(container)
            .border(1.dp, outline, AuralisTheme.panelShape)
            .semantics { stateDescription = state }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(Space.group),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
            Text(state, style = AuralisTheme.type.label, color = tint, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        Text(title, style = AuralisTheme.type.bodyStrong, color = colors.content)
    }
}

// Device

@Composable
private fun AboutDevice(state: AccessoryState, actions: Actions) {
    val unknown = stringResource(R.string.device_unknown)
    Panel(title = stringResource(R.string.section_device)) {
        ValueRow(
            title = state.model?.displayName ?: unknown,
            value = null,
            description = stringResource(R.string.home_firmware, state.firmware ?: unknown),
            onClick = { actions.open(Route.DEVICE) },
        )
    }
}
