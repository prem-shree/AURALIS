/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import androidx.annotation.StringRes
import app.auralis.R
import app.auralis.designsystem.component.Tone
import app.auralis.device.link.LinkState
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt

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
