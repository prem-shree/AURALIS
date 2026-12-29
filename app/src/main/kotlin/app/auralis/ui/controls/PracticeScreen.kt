/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.controls

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.ChoiceBar
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.automation.GestureSensitivity
import app.auralis.device.automation.HeadGesture
import app.auralis.engine.Practice
import app.auralis.protocol.sensor.MotionSample
import app.auralis.ui.Actions
import app.auralis.ui.UiState
import app.auralis.ui.common.ChoiceBlock
import app.auralis.ui.common.NeedsConnection
import app.auralis.ui.common.Screen

/** Shows what the motion sensor sees, to find the right sensitivity without waiting for a call. */
@Composable
fun PracticeScreen(ui: UiState, practice: Practice?, actions: Actions, onBack: () -> Unit) {
    DisposableEffect(Unit) {
        actions.startPractice()
        onDispose(actions::stopPractice)
    }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(practice?.count) {
        if ((practice?.count ?: 0) > 0) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    val samples = practice?.samples.orEmpty()
    Screen(stringResource(R.string.practice_title), onBack = onBack) {
        NeedsConnection(ui.accessory, actions)
        Panel {
            Verdict(practice, isWorn = ui.accessory.wear?.isWorn != false, hasData = samples.isNotEmpty())
            RowDivider()
            Trace(stringResource(R.string.practice_nod_axis), samples, ui.settings.gestureSensitivity.peakRate, practice?.recognised == HeadGesture.NOD, MotionSample::nodRate)
            RowDivider()
            Trace(stringResource(R.string.practice_shake_axis), samples, ui.settings.gestureSensitivity.peakRate, practice?.recognised == HeadGesture.SHAKE, MotionSample::shakeRate)
        }
        Panel {
            ChoiceBlock(stringResource(R.string.gestures_sensitivity), description = null) {
                ChoiceBar(
                    choices = listOf(
                        Choice(GestureSensitivity.LOW, stringResource(R.string.sensitivity_low)),
                        Choice(GestureSensitivity.NORMAL, stringResource(R.string.sensitivity_normal)),
                        Choice(GestureSensitivity.HIGH, stringResource(R.string.sensitivity_high)),
                    ),
                    selected = ui.settings.gestureSensitivity,
                    onSelect = { sensitivity -> actions.change { it.copy(gestureSensitivity = sensitivity) } },
                )
            }
        }
    }
}

@Composable
private fun Verdict(practice: Practice?, isWorn: Boolean, hasData: Boolean) {
    val colors = AuralisTheme.colors
    val gesture = practice?.recognised
    AnimatedContent(gesture to (practice?.count ?: 0), label = "verdict") { (shown, _) ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 96.dp).padding(20.dp).semantics { liveRegion = LiveRegionMode.Assertive },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                if (shown == HeadGesture.SHAKE) AuralisIcons.Shake else AuralisIcons.Nod,
                contentDescription = null,
                tint = if (shown == null) colors.contentFaint else colors.accentText,
                modifier = Modifier.size(36.dp),
            )
            Text(
                stringResource(
                    when {
                        shown == HeadGesture.NOD -> R.string.practice_nod
                        shown == HeadGesture.SHAKE -> R.string.practice_shake
                        !isWorn -> R.string.practice_not_worn
                        !hasData -> R.string.practice_waiting
                        else -> R.string.practice_hint
                    },
                ),
                style = if (shown == null) AuralisTheme.type.body else AuralisTheme.type.title,
                color = if (shown == null) colors.contentMuted else colors.content,
            )
        }
    }
}

/** Speed around one axis over the last four seconds, with the threshold a swing has to pass. */
@Composable
private fun Trace(label: String, samples: List<MotionSample>, threshold: Float, isHighlighted: Boolean, rate: (MotionSample) -> Float) {
    val colors = AuralisTheme.colors
    val description = stringResource(R.string.practice_chart, label)
    val tint: Color = if (isHighlighted) colors.accent else colors.contentMuted
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, style = AuralisTheme.type.label, color = colors.contentMuted)
        Canvas(Modifier.fillMaxWidth().height(84.dp).semantics { contentDescription = description }) {
            val middle = size.height / 2
            val scale = middle / RANGE
            for (level in listOf(-threshold, threshold)) {
                var x = 0f
                while (x < size.width) {
                    drawCircle(colors.contentFaint, radius = 1.dp.toPx(), center = Offset(x, middle - level * scale))
                    x += 7.dp.toPx()
                }
            }
            val pitch = size.width / CAPACITY
            samples.forEachIndexed { index, sample ->
                val value = rate(sample).coerceIn(-RANGE, RANGE)
                val x = size.width - (samples.size - index - 0.5f) * pitch
                val isStrong = value >= threshold || value <= -threshold
                drawCircle(tint, radius = (if (isStrong) 2.4f else 1.5f).dp.toPx(), center = Offset(x, middle - value * scale))
            }
        }
    }
}

/** In rad/s. A determined nod reaches about 3. */
private const val RANGE = 3.2f
private const val CAPACITY = 100
