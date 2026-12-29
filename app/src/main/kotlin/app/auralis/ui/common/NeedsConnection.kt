/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.auralis.R
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.Notice
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.engine.AccessoryState
import app.auralis.ui.Actions
import app.auralis.ui.Route

/** Explains why the controls below cannot be used right now. */
@Composable
fun NeedsConnection(state: AccessoryState, actions: Actions) {
    if (state.isReady) return
    Notice(
        title = stringResource(state.linkSummary.text),
        text = stringResource(R.string.needs_connection),
        icon = AuralisIcons.Info,
    ) {
        AuralisButton(stringResource(R.string.action_details), { actions.open(Route.DIAGNOSTICS) }, kind = ButtonKind.SECONDARY)
    }
}
