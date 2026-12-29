/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme

/** What became of the last change, in words. [isWorking] while the answer is outstanding. */
@Immutable
data class RowNote(val text: String, val tone: Tone = Tone.NEUTRAL, val isWorking: Boolean = false)

private const val DISABLED = 0.45f

@Composable
private fun RowFrame(
    title: String,
    description: String?,
    icon: ImageVector?,
    note: RowNote?,
    isEnabled: Boolean,
    modifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    val colors = AuralisTheme.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = colors.contentMuted, modifier = Modifier.size(24.dp).alpha(if (isEnabled) 1f else DISABLED))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Column(Modifier.alpha(if (isEnabled) 1f else DISABLED), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = AuralisTheme.type.bodyStrong, color = colors.content)
                if (description != null) Text(description, style = AuralisTheme.type.label, color = colors.contentMuted)
            }
            NoteLine(note)
        }
        trailing()
    }
}

/** Announced by screen readers when it changes, because the change happens without a touch. */
@Composable
fun NoteLine(note: RowNote?, modifier: Modifier = Modifier) {
    // Keeps the last text while it fades out.
    var shown by remember { mutableStateOf(note) }
    if (note != null) shown = note
    AnimatedVisibility(note != null, modifier, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        shown?.let {
            Row(
                Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (it.isWorking) WorkingDots()
                Text(it.text, style = AuralisTheme.type.caption, color = it.tone.color())
            }
        }
    }
}

/** Shows a value. Clickable when [onClick] is given. */
@Composable
fun ValueRow(
    title: String,
    value: String?,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    note: RowNote? = null,
    isEnabled: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val click = if (onClick == null) Modifier else Modifier.clickable(enabled = isEnabled, role = Role.Button, onClick = onClick)
    RowFrame(title, description, icon, note, isEnabled, modifier.then(click)) {
        if (value != null) {
            Text(value, style = AuralisTheme.type.body, color = AuralisTheme.colors.contentMuted, modifier = Modifier.alpha(if (isEnabled) 1f else DISABLED))
        }
        if (onClick != null) {
            Icon(AuralisIcons.Forward, contentDescription = null, tint = AuralisTheme.colors.contentFaint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun SwitchRow(
    title: String,
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    note: RowNote? = null,
    isEnabled: Boolean = true,
) {
    val colors = AuralisTheme.colors
    val haptics = LocalHapticFeedback.current
    RowFrame(
        title, description, icon, note, isEnabled,
        modifier.toggleable(value = isOn, enabled = isEnabled, role = Role.Switch) {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(it)
        },
    ) {
        Switch(
            checked = isOn,
            onCheckedChange = null,
            enabled = isEnabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                checkedBorderColor = colors.accent,
                uncheckedThumbColor = colors.contentMuted,
                uncheckedTrackColor = colors.surfaceRaised,
                uncheckedBorderColor = colors.contentFaint,
            ),
        )
    }
}

/** One of several alternatives that need a sentence each. */
@Composable
fun RadioRow(
    title: String,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    isEnabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    RowFrame(
        title, description, icon, null, isEnabled,
        modifier.selectable(selected = isSelected, enabled = isEnabled, role = Role.RadioButton) {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            onSelect()
        },
    ) {
        RadioButton(
            selected = isSelected,
            onClick = null,
            enabled = isEnabled,
            colors = RadioButtonDefaults.colors(selectedColor = AuralisTheme.colors.accentText, unselectedColor = AuralisTheme.colors.contentFaint),
        )
    }
}
