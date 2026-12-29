/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.designsystem.component.DotGauge
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.settle
import app.auralis.device.battery.BatteryLevel
import app.auralis.device.battery.BatteryStatus
import app.auralis.device.session.WearState
import app.auralis.protocol.message.Placement
import kotlinx.coroutines.delay

/**
 * Left, right and case side by side. A level nobody has reported stays a dash.
 *
 * @param wear shown below the levels when given
 * @param isLiveOnly leaves out levels from earlier; for places that speak about this very moment
 * @param isRevealed the gauges fill one after the other once this turns true
 */
@Composable
fun BatteryColumns(
    battery: BatteryStatus,
    modifier: Modifier = Modifier,
    wear: WearState? = null,
    isLiveOnly: Boolean = false,
    isRevealed: Boolean = true,
) {
    val clock = LocalClock.current
    // Ages in minutes, so twice a minute is plenty.
    val now by produceState(clock.now(), battery) {
        while (true) {
            value = clock.now()
            delay(30_000)
        }
    }
    fun BatteryLevel?.shown() = this?.takeIf { it.isCurrent || !isLiveOnly }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        if (battery.single != null) {
            LevelColumn(stringResource(R.string.single_label), battery.single.shown(), null, now, isRevealed, 0, Modifier.weight(1f))
        } else {
            LevelColumn(stringResource(R.string.left), battery.left.shown(), wear?.left, now, isRevealed, 0, Modifier.weight(1f))
            LevelColumn(stringResource(R.string.right), battery.right.shown(), wear?.right, now, isRevealed, 1, Modifier.weight(1f))
            LevelColumn(stringResource(R.string.case_label), battery.case.shown(), null, now, isRevealed, 2, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LevelColumn(label: String, level: BatteryLevel?, placement: Placement?, now: Long, isRevealed: Boolean, order: Int, modifier: Modifier) {
    val colors = AuralisTheme.colors
    val state = when {
        level == null -> stringResource(R.string.battery_unknown)
        placement != null && level.isCurrent && !level.isCharging -> stringResource(placement.label)
        else -> level.freshness(now)
    }
    val spoken = if (level == null) stringResource(R.string.battery_spoken_unknown, label) else stringResource(R.string.battery_spoken, label, level.percent, state)
    val isLow = level != null && level.percent <= LOW && !level.isCharging

    var hasArrived by remember { mutableStateOf(isRevealed) }
    LaunchedEffect(isRevealed) {
        if (isRevealed && !hasArrived) delay(order * 90L)
        hasArrived = isRevealed
    }
    val strength by animateFloatAsState(if (!hasArrived) 0f else if (level?.isCurrent == false) 0.55f else 1f, settle(), label = "strength")

    Column(modifier.clearAndSetSemantics { contentDescription = spoken }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.heightIn(min = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = AuralisTheme.type.label, color = colors.contentMuted)
            if (level?.isCharging == true) Icon(AuralisIcons.Bolt, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(15.dp))
            if (isLow) Icon(AuralisIcons.Warning, contentDescription = null, tint = colors.danger, modifier = Modifier.size(15.dp))
        }
        Row(Modifier.alpha(strength), verticalAlignment = Alignment.Bottom) {
            Text(
                level?.percent?.toString() ?: stringResource(R.string.unknown_level),
                style = AuralisTheme.type.numeral,
                color = if (level == null) colors.contentFaint else colors.content,
                maxLines = 1,
            )
            if (level != null) Text("%", style = AuralisTheme.type.label, color = colors.contentMuted, modifier = Modifier.padding(start = 3.dp, bottom = 5.dp))
        }
        DotGauge(
            fraction = if (hasArrived) level?.percent?.div(100f) else null,
            fill = if (isLow) colors.danger else if (level?.isCharging == true) colors.accent else colors.content,
            isCharging = level?.isCharging == true,
            modifier = Modifier.alpha(if (level?.isCurrent == false) 0.55f else 1f),
        )
        Text(state, style = AuralisTheme.type.caption, color = colors.contentMuted)
    }
}

private const val LOW = 20
