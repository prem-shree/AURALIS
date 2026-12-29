/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.noise

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.background.isSettled
import app.auralis.background.label
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.ChoiceBar
import app.auralis.designsystem.component.Field
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.GlyphSelector
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.automation.ConversationReaction
import app.auralis.device.model.Feature
import app.auralis.device.session.target
import app.auralis.engine.AccessoryState
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting
import app.auralis.ui.Actions
import app.auralis.ui.UiState
import app.auralis.ui.common.AccessorySlider
import app.auralis.ui.common.AccessorySwitch
import app.auralis.ui.common.ChoiceBlock
import app.auralis.ui.common.ConfirmationHaptics
import app.auralis.ui.common.NeedsConnection
import app.auralis.ui.common.Screen
import app.auralis.ui.common.SliderWithValue
import app.auralis.ui.common.modeOptions
import app.auralis.ui.common.pattern
import app.auralis.ui.home.ModeCaption

@Composable
fun NoiseScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    Screen(stringResource(R.string.title_noise)) {
        NeedsConnection(state, actions)
        if (Feature.LISTENING_MODES in state.features) ModeStage(state, actions)
        if (Feature.ADAPTIVE_AUDIO in state.features) AdaptivePanel(state, actions)
        if (Feature.CONVERSATION_AWARENESS in state.features) ConversationPanel(ui, actions)
        if (Feature.ONE_BUD_NOISE_CANCELLATION in state.features) {
            Panel {
                AccessorySwitch(
                    Setting.NoiseCancellationWithOneBud,
                    stringResource(R.string.one_bud),
                    state,
                    actions,
                    description = stringResource(R.string.one_bud_text),
                )
            }
        }
    }
}

/** The mode as a picture, its name, and the choice. */
@Composable
private fun ModeStage(state: AccessoryState, actions: Actions) {
    val mode = state.mode
    ConfirmationHaptics(mode)
    Panel {
        Field(
            pattern = if (state.isReady) mode.target?.pattern ?: FieldPattern.Idle else FieldPattern.Idle,
            modifier = Modifier.fillMaxWidth().height(220.dp),
        )
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Text(
                // The value the accessory reported, not the one that was tapped.
                text = mode?.value?.let { stringResource(it.label) } ?: stringResource(R.string.mode_unknown),
                style = AuralisTheme.type.headline,
                color = AuralisTheme.colors.content,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            ModeCaption(mode)
        }
        GlyphSelector(
            options = state.modeOptions(),
            selected = mode.target,
            isSettled = mode.isSettled,
            onSelect = { actions.request(Setting.Mode, it) },
            isEnabled = state.isReady,
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
        )
    }
}

@Composable
private fun AdaptivePanel(state: AccessoryState, actions: Actions) {
    Panel(title = stringResource(R.string.mode_adaptive)) {
        val isActive = state.mode?.value == ListeningMode.ADAPTIVE
        AccessorySlider(
            setting = Setting.AdaptiveStrength,
            title = stringResource(R.string.adaptive_balance),
            description = stringResource(R.string.adaptive_balance_text) + if (isActive) "" else " " + stringResource(R.string.adaptive_only),
            state = state,
            actions = actions,
            valueText = { level ->
                when {
                    level < 45 -> stringResource(R.string.adaptive_more_sound)
                    level > 55 -> stringResource(R.string.adaptive_less_sound)
                    else -> stringResource(R.string.adaptive_middle)
                }
            },
            ends = stringResource(R.string.adaptive_more_sound) to stringResource(R.string.adaptive_less_sound),
        )
    }
}

@Composable
private fun ConversationPanel(ui: UiState, actions: Actions) {
    val rules = ui.settings.conversation
    val isOn = ui.accessory.settings[Setting.ConversationAwareness].target == true
    Panel(title = stringResource(R.string.conversation)) {
        AccessorySwitch(
            Setting.ConversationAwareness,
            stringResource(R.string.conversation),
            ui.accessory,
            actions,
            description = stringResource(R.string.conversation_text),
        )
        AnimatedVisibility(isOn) {
            Column {
                RowDivider()
                ChoiceBlock(stringResource(R.string.conversation_reaction), description = null) {
                    ChoiceBar(
                        choices = listOf(
                            Choice(ConversationReaction.LOWER_VOLUME, stringResource(R.string.conversation_lower)),
                            Choice(ConversationReaction.PAUSE, stringResource(R.string.conversation_pause)),
                            Choice(ConversationReaction.NOTHING, stringResource(R.string.conversation_nothing)),
                        ),
                        selected = rules.reaction,
                        onSelect = { reaction -> actions.change { it.copy(conversation = it.conversation.copy(reaction = reaction)) } },
                    )
                }
                AnimatedVisibility(rules.reaction == ConversationReaction.LOWER_VOLUME) {
                    var draft by remember(rules.volumePercent) { mutableIntStateOf(rules.volumePercent) }
                    ChoiceBlock(stringResource(R.string.conversation_volume), description = null) {
                        SliderWithValue(
                            value = draft,
                            onChange = { draft = it },
                            onFinish = { actions.change { it.copy(conversation = it.conversation.copy(volumePercent = draft)) } },
                            label = stringResource(R.string.conversation_volume),
                            range = 10..90,
                            step = 5,
                            valueText = { stringResource(R.string.conversation_volume_value, it) },
                        )
                    }
                }
            }
        }
    }
}
