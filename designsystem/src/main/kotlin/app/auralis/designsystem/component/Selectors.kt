/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import app.auralis.designsystem.theme.settle
import kotlin.math.exp
import kotlin.math.roundToInt

@Immutable
data class GlyphOption<T>(val value: T, val glyph: ModeGlyph, val label: String)

/**
 * Picks a listening mode.
 *
 * The frame sits on the mode the user asked for. It is drawn as a running dashed line until the
 * accessory has confirmed the change, so a tap alone never looks like success.
 *
 * @param isSettled false while [selected] is only a wish
 */
@Composable
fun <T> GlyphSelector(
    options: List<GlyphOption<T>>,
    selected: T?,
    isSettled: Boolean,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
) {
    val colors = AuralisTheme.colors
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        // "Transparency" needs its room, and more of it with large text.
        val fitsOneRow = maxWidth / options.size >= 82.dp * LocalDensity.current.fontScale
        val columns = if (fitsOneRow) options.size else 2
        val gap = 8.dp
        val cellWidth = (maxWidth - gap * (columns - 1)) / columns
        val cellHeight = (if (fitsOneRow) 96 else 88).dp * maxOf(1f, LocalDensity.current.fontScale * 0.8f)
        val index = options.indexOfFirst { it.value == selected }

        if (index >= 0) {
            val x by animateDpAsState((cellWidth + gap) * (index % columns), settle(), label = "x")
            val y by animateDpAsState((cellHeight + gap) * (index / columns), settle(), label = "y")
            SelectionFrame(isSettled, Modifier.offset { IntOffset(x.roundToPx(), y.roundToPx()) }.width(cellWidth).height(cellHeight))
        }
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            options.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { option ->
                        val isSelected = option.value == selected
                        val tint by animateColorAsState(if (isSelected) colors.accentText else colors.contentMuted, settle(), label = "tint")
                        Column(
                            Modifier
                                .width(cellWidth)
                                .height(cellHeight)
                                .pickable(isSelected, AuralisTheme.controlShape, isEnabled) { onSelect(option.value) }
                                .background(if (isSelected) Color.Transparent else colors.surfaceRaised.copy(alpha = 0.55f))
                                .alpha(if (isEnabled) 1f else 0.45f)
                                .padding(horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            ModeGlyph(option.glyph, tint)
                            Text(
                                option.label,
                                style = AuralisTheme.type.caption.copy(letterSpacing = 0.sp),
                                color = if (isSelected) colors.content else colors.contentMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionFrame(isSettled: Boolean, modifier: Modifier) {
    val colors = AuralisTheme.colors
    val shift = if (!isSettled && !LocalReducedMotion.current) {
        rememberInfiniteTransition(label = "pending").animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Restart), label = "pending").value
    } else {
        0f
    }
    Box(
        modifier
            .clip(AuralisTheme.controlShape)
            .background(colors.accentSoft)
            .drawBehind {
                val width = 2.dp.toPx()
                val dash = 6.dp.toPx()
                val outline = Stroke(
                    width = width,
                    pathEffect = if (isSettled) null else PathEffect.dashPathEffect(floatArrayOf(dash, dash), -shift * dash * 2),
                )
                drawRoundRect(
                    color = colors.accent,
                    topLeft = Offset(width / 2, width / 2),
                    size = Size(size.width - width, size.height - width),
                    cornerRadius = CornerRadius(17.dp.toPx()),
                    style = outline,
                )
            },
    )
}

@Immutable
data class Choice<T>(val value: T, val label: String)

/** Two to four short alternatives side by side; stacked when the text does not fit. */
@Composable
fun <T> ChoiceBar(
    choices: List<Choice<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
) {
    val colors = AuralisTheme.colors
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .clip(AuralisTheme.controlShape)
            .background(colors.surfaceRaised)
            .padding(4.dp)
            .selectableGroup(),
    ) {
        val gap = 2.dp
        val cellWidth = (maxWidth - gap * (choices.size - 1)) / choices.size
        val longest = choices.maxOf { it.label.length }
        val isStacked = cellWidth < (longest * 7.2f * LocalDensity.current.fontScale + 18).dp
        val index = choices.indexOfFirst { it.value == selected }

        @Composable
        fun Cell(choice: Choice<T>, cellModifier: Modifier) {
            val isSelected = choice.value == selected
            val tint by animateColorAsState(if (isSelected) colors.content else colors.contentMuted, settle(), label = "tint")
            Box(
                cellModifier
                    .heightIn(min = 44.dp)
                    .then(if (isSelected && isStacked) Modifier.thumb(isEnabled) else Modifier)
                    .pickable(isSelected, AuralisTheme.insetShape, isEnabled) { onSelect(choice.value) }
                    .alpha(if (isEnabled) 1f else 0.45f)
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(choice.label, style = AuralisTheme.type.label, color = tint, textAlign = TextAlign.Center)
            }
        }

        if (isStacked) {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) { choices.forEach { Cell(it, Modifier.fillMaxWidth()) } }
        } else {
            if (index >= 0) {
                val x by animateDpAsState((cellWidth + gap) * index, settle(), label = "thumb")
                Box(Modifier.matchParentSize()) {
                    Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(cellWidth).fillMaxHeight().thumb(isEnabled))
                }
            }
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                choices.forEach { Cell(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

/** Marks what is selected, the same way everywhere. */
@Composable
private fun Modifier.thumb(isEnabled: Boolean): Modifier {
    val colors = AuralisTheme.colors
    return alpha(if (isEnabled) 1f else 0.45f)
        .clip(AuralisTheme.insetShape)
        .background(colors.accentSoft)
        .border(1.5.dp, colors.accent, AuralisTheme.insetShape)
}

/**
 * Slider with a track of dots. The dots swell around the finger.
 *
 * @param onFinish called once with the final position; use it for anything that is sent out
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DotSlider(
    value: Int,
    onChange: (Int) -> Unit,
    onFinish: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    range: IntRange = 0..100,
    step: Int = 1,
    valueText: (Int) -> String = { "$it %" },
    isEnabled: Boolean = true,
) {
    val colors = AuralisTheme.colors
    val haptics = LocalHaptics.current
    val span = range.last - range.first
    val state = remember(range, step) {
        SliderState(
            value = value.toFloat(),
            steps = if (step == 1) 0 else (span / step - 1).coerceAtLeast(0),
            trackRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
    state.value = value.toFloat()
    val source = remember { MutableInteractionSource() }
    val isPressed by source.collectIsPressedAsState()
    val isDragged by source.collectIsDraggedAsState()
    val grip by animateFloatAsState(if (isPressed || isDragged) 1f else 0f, settle(), label = "grip")
    // Ten marks along the way, whatever the range, so that a sweep is a few ticks and not a buzz.
    fun mark(at: Int) = (at - range.first) * 10 / span.coerceAtLeast(1)
    Slider(
        state = state,
        onValueChange = {
            val next = (range.first + ((it - range.first) / step).roundToInt() * step).coerceIn(range)
            if (next != value) {
                when {
                    next == range.first || next == range.last -> haptics.play(Haptic.SELECT)
                    mark(next) != mark(value) -> haptics.play(Haptic.STEP)
                }
                onChange(next)
            }
        },
        onValueChangeFinished = onFinish,
        enabled = isEnabled,
        interactionSource = source,
        modifier = modifier.reachOut(THUMB_WIDTH / 2 - DOT_RADIUS).semantics {
            contentDescription = label
            stateDescription = valueText(value)
        },
        thumb = {
            Box(
                Modifier
                    .graphicsLayer {
                        // Scaled instead of resized: the track must not move.
                        scaleX = 1f + 0.18f * grip
                        scaleY = 1f + 0.12f * grip
                    }
                    .width(THUMB_WIDTH)
                    .height(36.dp)
                    .background(if (isEnabled) colors.accent else colors.contentFaint, CircleShape),
            )
        },
        track = {
            val fraction = it.coercedValueAsFraction
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                val dots = 27
                repeat(dots) { index ->
                    val at = index / (dots - 1f)
                    val isLit = at <= fraction
                    val distance = (at - fraction) * 11f
                    val swell = grip * 1.7f * exp(-distance * distance)
                    drawCircle(
                        color = if (isLit && isEnabled) colors.accent else colors.contentFaint,
                        radius = ((if (isLit) DOT_RADIUS else 1.6.dp) + swell.dp).toPx(),
                        center = Offset(size.width * at, size.height / 2),
                    )
                }
            }
        },
    )
}

private val THUMB_WIDTH = 20.dp
private val DOT_RADIUS = 2.7.dp

/** Extends over both sides, so that the first and the last dot stand on the edges of the text. */
private fun Modifier.reachOut(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val placeable = measurable.measure(constraints.offset(horizontal = extra * 2))
    layout(placeable.width - extra * 2, placeable.height) { placeable.place(-extra, 0) }
}
