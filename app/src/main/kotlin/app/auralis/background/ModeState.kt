/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import androidx.annotation.StringRes
import app.auralis.R
import app.auralis.device.session.SettingState
import app.auralis.device.session.target
import app.auralis.protocol.setting.ListeningMode

val SettingState<ListeningMode>?.wanted: ListeningMode? get() = target

/** False while a change is on its way, so nothing claims that it already happened. */
val SettingState<ListeningMode>?.isSettled: Boolean get() = this !is SettingState.Pending && this !is SettingState.Waiting

val ListeningMode.label: Int
    @StringRes get() = when (this) {
        ListeningMode.OFF -> R.string.mode_off
        ListeningMode.NOISE_CANCELLATION -> R.string.mode_cancellation
        ListeningMode.TRANSPARENCY -> R.string.mode_transparency
        ListeningMode.ADAPTIVE -> R.string.mode_adaptive
    }
