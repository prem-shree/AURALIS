/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import app.auralis.designsystem.theme.settle
import kotlin.math.ceil

/** The listening modes as 5 x 5 dot patterns, in the same language as [Field]. */
enum class ModeGlyph(rows: String) {
    /** Even and quiet. */
    OFF("22222 22222 22222 22222 22222"),

    /** Everything comes through, strongest at the listener. */
    TRANSPARENCY("35553 57775 57975 57775 35553"),

    /** Part open, part calm. */
    ADAPTIVE("00248 00368 02588 03688 24888"),

    /** Sound stays outside. */
    CANCELLATION("88888 80008 80008 80008 88888");

    internal val sizes: FloatArray = rows.filterNot { it == ' ' }.map { (it - '0') / 9f }.toFloatArray()
}

@Composable
fun ModeGlyph(glyph: ModeGlyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    Canvas(modifier.size(size)) {
        val pitch = this.size.width / SIDE
        glyph.sizes.forEachIndexed { index, weight ->
            if (weight == 0f) return@forEachIndexed
            val centre = Offset((index % SIDE + 0.5f) * pitch, (index / SIDE + 0.5f) * pitch)
            drawCircle(tint, radius = pitch * 0.46f * weight, center = centre)
        }
    }
}

private const val SIDE = 5

/**
 * Level as a matrix of dots, filling column by column.
 *
 * @param fraction 0..1, or null when the level is unknown; then all dots stay hollow
 */
@Composable
fun DotGauge(
    fraction: Float?,
    modifier: Modifier = Modifier,
    fill: Color = AuralisTheme.colors.content,
    isCharging: Boolean = false,
    columns: Int = 10,
    rows: Int = 3,
) {
    val empty = AuralisTheme.colors.hairline
    val shown by animateFloatAsState(fraction ?: 0f, settle(), label = "level")
    val pulse = if (isCharging && !LocalReducedMotion.current) {
        rememberInfiniteTransition(label = "charging")
            .animateFloat(0.35f, 1f, infiniteRepeatable(tween(1_100), RepeatMode.Reverse), label = "charging").value
    } else {
        1f
    }
    Canvas(modifier.fillMaxWidth().aspectRatio(columns / rows.toFloat())) {
        val pitch = size.width / columns
        val total = columns * rows
        // Anything above zero lights a dot. An empty gauge would claim that the battery is dead.
        val filled = if (fraction == null) 0 else ceil(shown * total).toInt().coerceIn(if (fraction > 0f) 1 else 0, total)
        repeat(total) { index ->
            val column = index / rows
            val row = rows - 1 - index % rows
            val centre = Offset((column + 0.5f) * pitch, (row + 0.5f) * pitch)
            val isLit = index < filled
            val isTip = index == filled - 1
            drawCircle(
                color = if (isLit) fill else empty,
                radius = pitch * if (isLit) 0.36f else 0.2f,
                center = centre,
                alpha = if (isTip) pulse else 1f,
            )
        }
    }
}
