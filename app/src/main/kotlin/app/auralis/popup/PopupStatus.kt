/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import androidx.annotation.StringRes
import app.auralis.R
import app.auralis.designsystem.component.Tone
import app.auralis.device.encounter.EncounterCause
import app.auralis.device.link.LinkState
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt

/** Says how the app came to know. An opened lid is only claimed when a bud reported it. */
@StringRes
fun occasion(cause: EncounterCause?, isVerified: Boolean): Int = when (cause) {
    EncounterCause.LID_OPENED -> if (isVerified) R.string.popup_case_opened else R.string.popup_case_opened_unverified
    EncounterCause.CONNECTED -> R.string.popup_noticed_by_connection
    null -> R.string.popup_on_request
}

/** The connection as somebody sees it who has just opened the case: is the sound here or not? */
enum class PopupStatus(@StringRes val text: Int, val tone: Tone, val isWorking: Boolean = false) {
    CONNECTING(R.string.popup_connecting, Tone.ACTIVE, isWorking = true),
    CONNECTED(R.string.popup_connected, Tone.ACTIVE),
    RECONNECTING(R.string.popup_reconnecting, Tone.ACTIVE, isWorking = true),

    /** It was connected while the popup was open. */
    DISCONNECTED(R.string.popup_disconnected, Tone.NEUTRAL),
    NOT_CONNECTED(R.string.popup_not_connected, Tone.NEUTRAL);

    companion object {
        fun of(state: AccessoryState, wasConnected: Boolean): PopupStatus = when (val link = state.link) {
            is LinkState.Idle -> when {
                state.connecting == ConnectAttempt.ASKING -> CONNECTING
                wasConnected -> DISCONNECTED
                else -> NOT_CONNECTED
            }

            // Where the control channel never opens, struggling for it is no news about the connection.
            is LinkState.Connecting -> when {
                !state.canOpenChannel -> CONNECTED
                link.attempt > 1 -> RECONNECTING
                else -> CONNECTING
            }

            is LinkState.Retrying -> if (state.canOpenChannel) RECONNECTING else CONNECTED
            LinkState.Ready, LinkState.Paused, is LinkState.Blocked -> CONNECTED
        }
    }
}
