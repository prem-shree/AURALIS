/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.diagnostics

import androidx.annotation.StringRes
import app.auralis.R
import app.auralis.bluetooth.compat.Outlook
import app.auralis.device.link.LinkState
import app.auralis.device.link.Presence
import app.auralis.device.session.LinkFailure
import app.auralis.engine.ConnectAttempt
import app.auralis.ui.PhoneFacts
import app.auralis.ui.UiState

/** One thing to try. [argument] fills the placeholder of the text, if it has one. */
data class Advice(@StringRes val text: Int, val argument: String? = null)

/** Picks what is worth trying in the present situation, most promising first. */
object Troubleshooter {
    private val xiaomi = setOf("xiaomi", "redmi", "poco")
    private val vendorsWithOwnSupport = setOf("oneplus", "oppo", "realme") + xiaomi

    fun advise(ui: UiState): List<Advice> = buildList {
        addAll(forLink(ui))
        if (ui.phone.isPermitted && !ui.phone.canScan) add(Advice(R.string.help_location, ui.phone.info.release))
    }

    private fun forLink(ui: UiState): List<Advice> {
        val phone = ui.phone
        return when (val link = ui.accessory.link) {
            is LinkState.Idle -> when (link.presence) {
                Presence.NOT_PERMITTED -> listOf(Advice(R.string.help_permission))
                Presence.BLUETOOTH_OFF -> listOf(Advice(R.string.help_bluetooth))
                Presence.NOT_CHOSEN -> listOf(Advice(R.string.help_pair))
                Presence.AWAY, Presence.HERE -> buildList {
                    add(Advice(R.string.help_away))
                    add(Advice(R.string.help_other_device))
                    if (ui.accessory.connecting == ConnectAttempt.NOT_REACHED) add(Advice(R.string.help_restart_bluetooth))
                }
            }

            is LinkState.Blocked -> forFailure(link.failure, phone)
            is LinkState.Retrying -> forFailure(link.failure, phone)
            LinkState.Ready, LinkState.Paused, is LinkState.Connecting -> emptyList()
        }
    }

    private fun forFailure(failure: LinkFailure, phone: PhoneFacts): List<Advice> = buildList {
        phone.rivals.forEach { add(Advice(R.string.help_rival, it.displayName)) }
        val maker = phone.info.manufacturer.lowercase()
        when (failure) {
            LinkFailure.PERMISSION_MISSING -> add(Advice(R.string.help_permission))
            LinkFailure.BLUETOOTH_OFF -> add(Advice(R.string.help_bluetooth))
            LinkFailure.DROPPED -> add(Advice(R.string.help_reconnect))
            LinkFailure.NO_ANSWER, LinkFailure.TIMED_OUT, LinkFailure.REFUSED -> {
                if (maker in vendorsWithOwnSupport) add(Advice(R.string.help_vendor))
                add(Advice(R.string.help_reconnect))
                add(Advice(R.string.help_restart_bluetooth))
            }

            LinkFailure.STACK_REJECTED, LinkFailure.API_BLOCKED -> {
                if (maker in vendorsWithOwnSupport) add(Advice(R.string.help_vendor))
                if (maker in xiaomi) add(Advice(R.string.help_xiaomi))
                // On a phone that should work, the cause is more likely a passing one.
                if (phone.outlook == Outlook.PROVEN || phone.outlook == Outlook.EXPECTED) {
                    add(Advice(R.string.help_restart_bluetooth))
                    add(Advice(R.string.help_reconnect))
                } else {
                    add(Advice(R.string.help_update))
                    add(Advice(R.string.help_root))
                }
            }
        }
    }
}
