/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.auralis.R
import app.auralis.background.label
import app.auralis.designsystem.component.BudSpot
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.GlyphOption
import app.auralis.designsystem.component.ModeGlyph
import app.auralis.designsystem.component.RowNote
import app.auralis.designsystem.component.Tone
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.device.automation.ModeCycle
import app.auralis.device.automation.PressAction
import app.auralis.device.battery.BatteryLevel
import app.auralis.device.battery.BatterySource
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.model.Feasibility
import app.auralis.device.model.Feature
import app.auralis.device.model.Support
import app.auralis.device.session.SettingState
import app.auralis.device.session.WearState
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt
import app.auralis.protocol.message.Placement
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.setting.ListeningMode
import app.auralis.protocol.setting.Setting

// Listening modes

val ListeningMode.glyph: ModeGlyph
    get() = when (this) {
        ListeningMode.OFF -> ModeGlyph.OFF
        ListeningMode.TRANSPARENCY -> ModeGlyph.TRANSPARENCY
        ListeningMode.ADAPTIVE -> ModeGlyph.ADAPTIVE
        ListeningMode.NOISE_CANCELLATION -> ModeGlyph.CANCELLATION
    }

val ListeningMode.pattern: FieldPattern
    get() = when (this) {
        ListeningMode.OFF -> FieldPattern.Off
        ListeningMode.TRANSPARENCY -> FieldPattern.Transparency
        ListeningMode.ADAPTIVE -> FieldPattern.Adaptive
        ListeningMode.NOISE_CANCELLATION -> FieldPattern.Cancellation
    }

val ListeningMode.explanation: Int
    @StringRes get() = when (this) {
        ListeningMode.OFF -> R.string.mode_off_text
        ListeningMode.TRANSPARENCY -> R.string.mode_transparency_text
        ListeningMode.ADAPTIVE -> R.string.mode_adaptive_text
        ListeningMode.NOISE_CANCELLATION -> R.string.mode_cancellation_text
    }

/** Modes the connected accessory offers, in the order they are cycled. */
@Composable
fun AccessoryState.modeOptions(): List<GlyphOption<ListeningMode>> = ModeCycle.order
    .filter { it != ListeningMode.ADAPTIVE || Feature.ADAPTIVE_AUDIO in features }
    .filter { it != ListeningMode.OFF || Feature.OFF_MODE in features }
    .map { GlyphOption(it, it.glyph, stringResource(it.label)) }

// Settings

/** Tells honestly how far a change got. Nothing to say means that the accessory has confirmed it. */
@Composable
fun <T : Any> SettingState<T>?.note(setting: Setting<T>, isReady: Boolean): RowNote? = when (this) {
    null -> if (isReady && setting.isReported) RowNote(stringResource(R.string.note_unknown)) else null
    is SettingState.Confirmed -> null
    is SettingState.Pending -> RowNote(stringResource(R.string.note_pending), Tone.ACTIVE, isWorking = true)
    is SettingState.Waiting -> RowNote(stringResource(R.string.note_waiting), Tone.ACTIVE)
    is SettingState.Unconfirmed -> RowNote(stringResource(if (setting.isReported) R.string.note_unconfirmed else R.string.note_never_confirmed))
    is SettingState.Refused -> RowNote(stringResource(R.string.note_refused), Tone.PROBLEM)
    is SettingState.Remembered -> RowNote(stringResource(R.string.note_remembered))
}

// Connection

data class LinkSummary(@StringRes val text: Int, val tone: Tone, val isWorking: Boolean = false)

val AccessoryState.linkSummary: LinkSummary
    get() = when (val link = link) {
        is LinkState.Idle -> when (link.presence) {
            Presence.NOT_PERMITTED -> LinkSummary(R.string.status_not_permitted, Tone.PROBLEM)
            Presence.BLUETOOTH_OFF -> LinkSummary(R.string.status_off, Tone.PROBLEM)
            Presence.NOT_CHOSEN -> LinkSummary(R.string.status_not_chosen, Tone.NEUTRAL)
            Presence.AWAY, Presence.HERE -> when {
                connecting == ConnectAttempt.ASKING -> LinkSummary(R.string.status_asking, Tone.ACTIVE, isWorking = true)
                isNearby -> LinkSummary(R.string.status_nearby, Tone.NEUTRAL)
                else -> LinkSummary(R.string.status_away, Tone.NEUTRAL)
            }
        }

        LinkState.Paused -> LinkSummary(R.string.status_paused, Tone.NEUTRAL)
        is LinkState.Connecting -> LinkSummary(R.string.status_connecting, Tone.ACTIVE, isWorking = true)
        LinkState.Ready -> LinkSummary(R.string.status_ready, Tone.ACTIVE)
        is LinkState.Retrying -> LinkSummary(R.string.status_retrying, Tone.PROBLEM, isWorking = true)
        is LinkState.Blocked -> LinkSummary(R.string.status_blocked, Tone.PROBLEM)
    }

// Battery

@Composable
fun BatteryLevel.freshness(now: Long): String = when {
    !isCurrent -> age(now - measuredAt)
    isCharging -> stringResource(R.string.battery_charging)
    source == BatterySource.ACCESSORY -> stringResource(R.string.battery_live)
    source == BatterySource.BROADCAST_ROUNDED -> stringResource(R.string.battery_rounded)
    else -> stringResource(R.string.battery_nearby)
}

@Composable
private fun age(millis: Long): String {
    val minutes = (millis / 60_000).toInt()
    return when {
        minutes < 1 -> stringResource(R.string.battery_now)
        minutes < 60 -> pluralStringResource(R.plurals.battery_minutes_ago, minutes, minutes)
        minutes < 24 * 60 -> (minutes / 60).let { pluralStringResource(R.plurals.battery_hours_ago, it, it) }
        else -> (minutes / (24 * 60)).let { pluralStringResource(R.plurals.battery_days_ago, it, it) }
    }
}

val Placement.label: Int
    @StringRes get() = when (this) {
        Placement.IN_EAR -> R.string.wear_in_ear
        Placement.OUT_OF_EAR -> R.string.wear_out
        Placement.IN_CASE -> R.string.wear_in_case
        Placement.DISCONNECTED -> R.string.wear_gone
    }

/** Where [CaseScene][app.auralis.designsystem.component.CaseScene] shows a bud. Unknown places stay empty. */
val Placement?.spot: BudSpot
    get() = when (this) {
        Placement.IN_CASE -> BudSpot.IN_CASE
        Placement.IN_EAR, Placement.OUT_OF_EAR -> BudSpot.BESIDE
        Placement.DISCONNECTED, null -> BudSpot.HIDDEN
    }

/** Both buds in one phrase, for screen readers. */
@Composable
fun spokenPlacement(wear: WearState): String {
    val left = wear.left?.let { stringResource(it.label) }.orEmpty()
    val right = wear.right?.let { stringResource(it.label) }.orEmpty()
    return "${stringResource(R.string.left)} $left, ${stringResource(R.string.right)} $right"
}

// Presses

val PressKind.label: Int
    @StringRes get() = when (this) {
        PressKind.SINGLE -> R.string.press_single
        PressKind.DOUBLE -> R.string.press_double
        PressKind.TRIPLE -> R.string.press_triple
        PressKind.HOLD -> R.string.press_hold
    }

/** What the AirPods do when nobody interferes. */
val PressKind.standard: Int
    @StringRes get() = when (this) {
        PressKind.SINGLE -> R.string.default_single
        PressKind.DOUBLE -> R.string.default_double
        PressKind.TRIPLE -> R.string.default_triple
        PressKind.HOLD -> R.string.default_hold
    }

val PressAction.label: Int
    @StringRes get() = when (this) {
        PressAction.STANDARD -> R.string.action_standard
        PressAction.PLAY_PAUSE -> R.string.action_play_pause
        PressAction.NEXT_TRACK -> R.string.action_next
        PressAction.PREVIOUS_TRACK -> R.string.action_previous
        PressAction.VOLUME_UP -> R.string.action_volume_up
        PressAction.VOLUME_DOWN -> R.string.action_volume_down
        PressAction.NEXT_MODE -> R.string.action_next_mode
        PressAction.ASSISTANT -> R.string.action_assistant
        PressAction.NOTHING -> R.string.action_nothing
    }

val PressAction.icon: ImageVector
    get() = when (this) {
        PressAction.STANDARD -> AuralisIcons.Controls
        PressAction.PLAY_PAUSE -> AuralisIcons.PlayPause
        PressAction.NEXT_TRACK -> AuralisIcons.Next
        PressAction.PREVIOUS_TRACK -> AuralisIcons.Previous
        PressAction.VOLUME_UP -> AuralisIcons.VolumeUp
        PressAction.VOLUME_DOWN -> AuralisIcons.VolumeDown
        PressAction.NEXT_MODE -> AuralisIcons.Noise
        PressAction.ASSISTANT -> AuralisIcons.Assistant
        PressAction.NOTHING -> AuralisIcons.Nothing
    }

// Features

val Feasibility.label: Int
    @StringRes get() = when (this) {
        Feasibility.IMPLEMENTED -> R.string.feasibility_implemented
        Feasibility.EXPERIMENTAL -> R.string.feasibility_experimental
        Feasibility.NEEDS_ROOT -> R.string.feasibility_root
        Feasibility.NEEDS_XPOSED -> R.string.feasibility_xposed
        Feasibility.NEEDS_RESEARCH -> R.string.feasibility_research
        Feasibility.NOT_AVAILABLE -> R.string.feasibility_unavailable
    }

val Support.label: Int
    @StringRes get() = when (this) {
        Support.CONFIRMED -> R.string.support_confirmed
        Support.DOCUMENTED -> R.string.support_documented
        Support.NEEDS_FIRMWARE -> R.string.support_firmware
        Support.ABSENT -> R.string.support_absent
    }

val Feature.label: Int
    @StringRes get() = when (this) {
        Feature.BATTERY -> R.string.feature_battery
        Feature.LISTENING_MODES -> R.string.feature_listening_modes
        Feature.ADAPTIVE_AUDIO -> R.string.feature_adaptive_audio
        Feature.OFF_MODE -> R.string.feature_off_mode
        Feature.ONE_BUD_NOISE_CANCELLATION -> R.string.feature_one_bud
        Feature.CONVERSATION_AWARENESS -> R.string.feature_conversation
        Feature.PERSONALIZED_VOLUME -> R.string.feature_personalized_volume
        Feature.EAR_DETECTION -> R.string.feature_ear_detection
        Feature.PRESS_AND_HOLD -> R.string.feature_press_and_hold
        Feature.MODE_CYCLE -> R.string.feature_mode_cycle
        Feature.CUSTOM_PRESSES -> R.string.feature_custom_presses
        Feature.PRESS_SPEED -> R.string.feature_press_speed
        Feature.HOLD_DURATION -> R.string.feature_hold_duration
        Feature.CALL_CONTROLS -> R.string.feature_call_controls
        Feature.HEAD_GESTURES -> R.string.feature_head_gestures
        Feature.MICROPHONE_SELECTION -> R.string.feature_microphone
        Feature.TONE_VOLUME -> R.string.feature_tone_volume
        Feature.EQUALIZER -> R.string.feature_equalizer
        Feature.SLEEP_DETECTION -> R.string.feature_sleep
        Feature.RENAME -> R.string.feature_rename
        Feature.FIRMWARE_INFO -> R.string.feature_firmware_info
        Feature.CHARGE_LIMIT -> R.string.feature_charge_limit
        Feature.VOLUME_SWIPE -> R.string.feature_volume_swipe
        Feature.LOUD_SOUND_REDUCTION -> R.string.feature_loud_sound
        Feature.HEARING_AID -> R.string.feature_hearing_aid
        Feature.HEART_RATE -> R.string.feature_heart_rate
        Feature.CASE_SOUNDS -> R.string.feature_case_sounds
        Feature.TRANSPARENCY_TUNING -> R.string.feature_transparency_tuning
        Feature.MULTI_DEVICE_SWITCHING -> R.string.feature_multi_device
        Feature.STUDIO_MICROPHONE -> R.string.feature_studio_microphone
        Feature.SPATIAL_AUDIO -> R.string.feature_spatial_audio
        Feature.FIND_MY -> R.string.feature_find_my
        Feature.FIRMWARE_UPDATE -> R.string.feature_firmware_update
    }
