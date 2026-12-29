/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.audio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.Notice
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.SwitchRow
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.device.model.Feature
import app.auralis.device.session.target
import app.auralis.engine.AccessoryState
import app.auralis.protocol.setting.Equalizer
import app.auralis.protocol.setting.MicrophoneMode
import app.auralis.protocol.setting.Setting
import app.auralis.ui.Actions
import app.auralis.ui.Route
import app.auralis.ui.UiState
import app.auralis.ui.common.AccessoryChoice
import app.auralis.ui.common.AccessorySlider
import app.auralis.ui.common.AccessorySwitch
import app.auralis.ui.common.ChoiceBlock
import app.auralis.ui.common.ConfirmationHaptics
import app.auralis.ui.common.LabelledSlider
import app.auralis.ui.common.NeedsConnection
import app.auralis.ui.common.Screen
import app.auralis.ui.common.note

@Composable
fun AudioScreen(ui: UiState, actions: Actions) {
    val state = ui.accessory
    val features = state.features
    Screen(stringResource(R.string.title_audio)) {
        NeedsConnection(state, actions)
        if (Feature.EAR_DETECTION in features) EarPanel(ui, actions)
        if (Feature.EQUALIZER in features) EqualizerPanel(state, actions)
        SoundPanel(state, actions)
        Notice(
            title = stringResource(R.string.unavailable_title),
            text = stringResource(R.string.unavailable_text),
            icon = AuralisIcons.Info,
        ) {
            AuralisButton(stringResource(R.string.unavailable_action), { actions.open(Route.DIAGNOSTICS) }, kind = ButtonKind.SECONDARY)
        }
    }
}

@Composable
private fun EarPanel(ui: UiState, actions: Actions) {
    val state = ui.accessory
    val rules = ui.settings.earPlayback
    // Unknown counts as on: that is how AirPods leave the factory.
    val canSense = !state.isReady || state.settings[Setting.EarDetection].target != false
    Panel(title = stringResource(R.string.ear_title)) {
        if (state.isReady) {
            AccessorySwitch(Setting.EarDetection, stringResource(R.string.ear_sensor), state, actions, description = stringResource(R.string.ear_sensor_text))
            RowDivider()
        }
        SwitchRow(
            title = stringResource(R.string.ear_pause),
            description = if (state.isReady) null else stringResource(R.string.ear_from_broadcast),
            isOn = rules.pauseOnRemoval,
            onChange = { isOn -> actions.change { it.copy(earPlayback = it.earPlayback.copy(pauseOnRemoval = isOn)) } },
            isEnabled = canSense,
        )
        RowDivider()
        SwitchRow(
            title = stringResource(R.string.ear_resume),
            description = stringResource(R.string.ear_resume_text),
            isOn = rules.resumeOnReturn,
            onChange = { isOn -> actions.change { it.copy(earPlayback = it.earPlayback.copy(resumeOnReturn = isOn)) } },
            isEnabled = canSense && rules.pauseOnRemoval,
        )
        if (Feature.SLEEP_DETECTION in state.features) {
            RowDivider()
            AccessorySwitch(Setting.SleepDetection, stringResource(R.string.sleep), state, actions, description = stringResource(R.string.sleep_text))
        }
    }
}

@Composable
private fun SoundPanel(state: AccessoryState, actions: Actions) {
    val rows = buildList<@Composable () -> Unit> {
        if (Feature.PERSONALIZED_VOLUME in state.features) add {
            AccessorySwitch(Setting.PersonalizedVolume, stringResource(R.string.personalized_volume), state, actions, description = stringResource(R.string.personalized_volume_text))
        }
        if (Feature.TONE_VOLUME in state.features) add {
            AccessorySlider(
                Setting.ToneVolume,
                stringResource(R.string.tone_volume),
                state,
                actions,
                label = stringResource(R.string.tone_volume),
                description = stringResource(R.string.tone_volume_text),
                range = Setting.TONE_VOLUME_RANGE,
            )
        }
        if (Feature.MICROPHONE_SELECTION in state.features) add {
            AccessoryChoice(
                Setting.Microphone,
                stringResource(R.string.microphone),
                listOf(
                    Choice(MicrophoneMode.AUTOMATIC, stringResource(R.string.microphone_auto)),
                    Choice(MicrophoneMode.ALWAYS_LEFT, stringResource(R.string.microphone_left)),
                    Choice(MicrophoneMode.ALWAYS_RIGHT, stringResource(R.string.microphone_right)),
                ),
                state,
                actions,
                description = stringResource(R.string.microphone_text),
            )
        }
    }
    if (rows.isEmpty()) return
    Panel(title = stringResource(R.string.sound_title)) {
        rows.forEachIndexed { index, row ->
            if (index > 0) RowDivider()
            row()
        }
    }
}

@Composable
private fun EqualizerPanel(state: AccessoryState, actions: Actions) {
    val current = state.settings[Setting.Eq]
    ConfirmationHaptics(current)
    val reported = current.target ?: Equalizer.NEUTRAL
    var draft by remember(reported) { mutableStateOf(reported) }
    Panel(title = stringResource(R.string.equalizer), text = stringResource(R.string.equalizer_text)) {
        SwitchRow(
            title = stringResource(R.string.equalizer_switch),
            isOn = reported.enabled,
            onChange = { actions.request(Setting.Eq, reported.copy(enabled = it)) },
            note = current.note(Setting.Eq, state.isReady),
            isEnabled = state.isReady,
        )
        AnimatedVisibility(reported.enabled) {
            Column(Modifier.padding(bottom = 6.dp)) {
                Band(R.string.equalizer_low, draft.low, { draft = draft.copy(low = it) }) { actions.request(Setting.Eq, draft) }
                Band(R.string.equalizer_mid, draft.mid, { draft = draft.copy(mid = it) }) { actions.request(Setting.Eq, draft) }
                Band(R.string.equalizer_high, draft.high, { draft = draft.copy(high = it) }) { actions.request(Setting.Eq, draft) }
            }
        }
    }
}

@Composable
private fun Band(title: Int, value: Int, onChange: (Int) -> Unit, onFinish: () -> Unit) {
    val label = stringResource(title)
    val spoken = if (value == 50) stringResource(R.string.equalizer_neutral) else "%+d".format(value - 50)
    ChoiceBlock(label, description = null, value = spoken) { LabelledSlider(value, onChange, onFinish, label, 0..100, 5, spoken) }
}
