/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * How sound from outside behaves, as parameters of one drawing. Because every pattern shares the
 * same parameters, switching modes morphs one into the other.
 *
 * @property calm radius of the empty zone around the listener, relative to the whole field
 * @property swell how much the edge of that zone breathes
 * @property waves strength of the waves that travel inwards
 * @property speed waves per second; 0 stands still
 * @property level brightness between the waves
 */
@Immutable
data class FieldPattern(val calm: Float, val swell: Float, val waves: Float, val speed: Float, val level: Float) {
    companion object {
        /** No connection: a faint grid. */
        val Idle = FieldPattern(calm = 0f, swell = 0f, waves = 0f, speed = 0f, level = 0.24f)

        /** Sound is neither blocked nor carried. */
        val Off = FieldPattern(calm = 0.12f, swell = 0f, waves = 0f, speed = 0f, level = 0.5f)

        /** Waves arrive and die at the edge of a wide calm. */
        val Cancellation = FieldPattern(calm = 0.6f, swell = 0f, waves = 1f, speed = 0.22f, level = 0.3f)

        /** Waves run right through to the listener. */
        val Transparency = FieldPattern(calm = 0f, swell = 0f, waves = 1f, speed = 0.36f, level = 0.3f)

        /** The calm grows and shrinks with the surroundings. */
        val Adaptive = FieldPattern(calm = 0.38f, swell = 1f, waves = 0.9f, speed = 0.28f, level = 0.3f)
    }
}

/** Concentric dots around whatever [content] shows. Purely decorative; state is repeated in words. */
@Composable
fun Field(
    pattern: FieldPattern,
    modifier: Modifier = Modifier,
    dotColor: Color = AuralisTheme.colors.contentFaint,
    waveColor: Color = AuralisTheme.colors.accent,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val isStill = LocalReducedMotion.current
    val morph = tween<Float>(durationMillis = if (isStill) 0 else 900)
    val calm by animateFloatAsState(pattern.calm, morph, label = "calm")
    val swell by animateFloatAsState(pattern.swell, morph, label = "swell")
    val waves by animateFloatAsState(pattern.waves, morph, label = "waves")
    val speed by animateFloatAsState(pattern.speed, morph, label = "speed")
    val level by animateFloatAsState(pattern.level, morph, label = "level")
    val phase = rememberPhase(isRunning = !isStill && (pattern.speed > 0f || speed > 0f)) { speed }
    val plotter = remember { FieldPlotter() }

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            plotter.layout(size.width, size.height, density)
            plotter.palette(dotColor, waveColor)
            drawIntoCanvas { canvas ->
                plotter.plot(canvas.nativeCanvas, phase.value, FieldPattern(calm, swell, waves, 0f, level))
            }
        }
        content()
    }
}

/** Advances with [speed] while the screen is visible, at 30 frames per second to spare the battery. */
@Composable
private fun rememberPhase(isRunning: Boolean, speed: () -> Float): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (isRunning) {
        LaunchedEffect(lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var last = withInfiniteAnimationFrameNanos { it }
                while (true) {
                    val now = withInfiniteAnimationFrameNanos { it }
                    val elapsed = (now - last) / 1e9f
                    if (elapsed >= 0.031f) {
                        phase.floatValue += min(elapsed, 0.1f) * speed()
                        last = now
                    }
                }
            }
        }
    }
    return phase
}

/** Draws several hundred dots per frame without allocating. */
private class FieldPlotter {
    private var width = 0f
    private var height = 0f
    private var x = FloatArray(0)
    private var y = FloatArray(0)
    private var radius = FloatArray(0)
    private var sway = FloatArray(0)
    private var fade = FloatArray(0)
    private var count = 0

    private val batches = Array(STEPS) { FloatArray(0) }
    private val batchSizes = IntArray(STEPS)
    private val paints = Array(STEPS) { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    private var colours: Pair<Color, Color>? = null

    fun layout(width: Float, height: Float, density: Float) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        val spacing = 13.dp.value * density
        val extent = hypot(width, height) / 2
        // Between half the width and half the height, so that wide fields keep their rings visible.
        val reach = (width + height) / 4
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val radii = ArrayList<Float>()
        val angles = ArrayList<Float>()
        var ring = 0
        while (ring * spacing <= extent) {
            val r = ring * spacing
            val dots = max(1, (2 * PI * ring).roundToInt())
            for (i in 0 until dots) {
                // Shifting every other ring keeps the dots from lining up into spokes.
                val angle = (2 * PI * (i + (ring % 2) * 0.5) / dots).toFloat()
                val px = width / 2 + r * sin(angle)
                val py = height / 2 - r * sin(angle + (PI / 2).toFloat())
                if (px < 0 || px > width || py < 0 || py > height) continue
                xs += px
                ys += py
                radii += min(r / reach, 1f)
                angles += angle
            }
            ring++
        }
        count = xs.size
        x = xs.toFloatArray()
        y = ys.toFloatArray()
        radius = radii.toFloatArray()
        sway = angles.toFloatArray()
        // Dissolves towards the edges, so the field has no visible border.
        fade = FloatArray(count) { i ->
            val edge = min(min(x[i], width - x[i]) / (width * 0.16f), min(y[i], height - y[i]) / (height * 0.2f))
            edge.coerceIn(0f, 1f)
        }
        for (i in batches.indices) batches[i] = FloatArray(count * 2)
        paints.forEachIndexed { step, paint -> paint.strokeWidth = density * (1.1f + 3.3f * (step + 1) / STEPS) }
    }

    fun palette(dot: Color, wave: Color) {
        if (colours == dot to wave) return
        colours = dot to wave
        paints.forEachIndexed { step, paint ->
            val strength = (step + 1f) / STEPS
            val tint = lerp(dot, wave, ((strength - 0.3f) / 0.45f).coerceIn(0f, 1f))
            paint.color = tint.copy(alpha = tint.alpha * (0.4f + 0.6f * strength)).toArgb()
        }
    }

    fun plot(canvas: android.graphics.Canvas, phase: Float, pattern: FieldPattern) {
        batchSizes.fill(0)
        val turn = (2 * PI).toFloat()
        for (i in 0 until count) {
            val r = radius[i]
            val angle = sway[i]
            val breath = pattern.swell * (0.13f * sin(2 * angle + phase * 3.1f) + 0.07f * sin(3 * angle - phase * 2.3f))
            val calm = pattern.calm + breath
            val gate = if (calm <= 0.001f) 1f else ((r - calm + 0.1f) / 0.2f).coerceIn(0f, 1f)
            if (gate == 0f) continue
            val crest = (0.5f + 0.5f * sin(turn * (r * 2.1f + phase))).pow(4)
            val strength = (pattern.level + pattern.waves * crest) * gate * fade[i]
            val step = (strength * STEPS).toInt() - 1
            if (step < 0) continue
            val batch = min(step, STEPS - 1)
            val at = batchSizes[batch]
            batches[batch][at] = x[i]
            batches[batch][at + 1] = y[i]
            batchSizes[batch] = at + 2
        }
        for (step in 0 until STEPS) {
            if (batchSizes[step] > 0) canvas.drawPoints(batches[step], 0, batchSizes[step], paints[step])
        }
    }

    private companion object {
        /** Distinct dot sizes and tints. More would not be visible. */
        const val STEPS = 14
    }
}
