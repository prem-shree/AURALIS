/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import app.auralis.designsystem.R
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where a bud is shown. [HIDDEN] is for a place nobody has reported. */
enum class BudSpot { IN_CASE, BESIDE, HIDDEN }

/**
 * The case with its buds. The lid swings on its hinge, and a bud that is taken out rises from its
 * well and comes to rest next to the case.
 *
 * All parts are renders of one scene (see tools/artwork), so they can simply be stacked. The buds
 * beside the case reach over the bounds by about a third of the width on either side.
 *
 * @param isAboutToOpen loads what opening needs ahead of time
 */
@Composable
fun CaseScene(
    isOpen: Boolean,
    left: BudSpot,
    right: BudSpot,
    description: String?,
    modifier: Modifier = Modifier,
    presence: Float = 1f,
    isAboutToOpen: Boolean = isOpen,
) {
    val resources = LocalResources.current
    val isStill = LocalReducedMotion.current
    val closed = picture(LID_FRAMES.first())
    var frames by remember { mutableStateOf(listOf(closed)) }
    // Most of the time the case is shut, so the other frames are only decoded when they are needed.
    val needsFrames = isOpen || isAboutToOpen
    LaunchedEffect(needsFrames) {
        if (needsFrames && frames.size == 1) frames = withContext(Dispatchers.Default) { listOf(closed) + LID_FRAMES.drop(1).map { decode(resources, it) } }
    }
    val lid by animateFloatAsState(
        // Slowing down at both ends is part of the frames.
        targetValue = if (isOpen && frames.size > 1) 1f else 0f,
        animationSpec = tween(if (isStill) 0 else 680, easing = LinearEasing),
        label = "lid",
    )
    val front = picture(R.drawable.layer_front)
    val buds = listOf(
        Bud(picture(R.drawable.layer_left), side = -1, spot = left, way = wayOut(left, isStill)),
        Bud(picture(R.drawable.layer_right), side = 1, spot = right, way = wayOut(right, isStill)),
    )
    val background = AuralisTheme.colors.background
    val filter = if (presence >= 1f) null else ColorFilter.colorMatrix(blendInto(background, presence))

    val semantics = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(modifier.aspectRatio(ASPECT_RATIO).then(semantics)) {
        layer(frames[(lid * (frames.size - 1)).roundToInt()], filter = filter)
        // The lid is drawn first, so what it still covers has to be left out. Once it is up, a bud that
        // rises passes in front of it.
        val edge = lidEdge(lid) - size.height * ((lid - LID_IS_UP) / (1f - LID_IS_UP)).coerceIn(0f, 1f)
        for (bud in buds) if (!bud.isInFront) {
            clipRect(left = -size.width, top = edge, right = size.width * 2, bottom = size.height * 2) { bud.draw(this, lid, filter) }
        }
        layer(front, filter = filter)
        for (bud in buds) if (bud.isInFront) bud.draw(this, lid, filter)
    }
}

private const val ASPECT_RATIO = 660 / 720f

/** From here on nothing in the case is covered any more. */
private const val LID_IS_UP = 0.9f

/** Height of the rendered scene in millimetres. */
private const val SCENE_MM = 80f

@Composable
private fun wayOut(spot: BudSpot, isStill: Boolean): Float {
    val way by animateFloatAsState(if (spot == BudSpot.BESIDE) 1f else 0f, tween(if (isStill) 0 else 900, easing = LinearEasing), label = "bud")
    return way
}

/** @param way 0 in its well, [LIFTED] just above the rim, 1 at rest beside the case */
private class Bud(private val image: ImageBitmap, private val side: Int, private val spot: BudSpot, private val way: Float) {
    val isInFront: Boolean get() = way > LIFTED

    fun draw(scope: DrawScope, lid: Float, filter: ColorFilter?) = with(scope) {
        if (spot == BudSpot.HIDDEN) return@with
        val mm = size.height / SCENE_MM
        val up = FastOutSlowInEasing.transform((way / LIFTED).coerceIn(0f, 1f))
        val aside = FastOutSlowInEasing.transform(((way - LIFTED) / (1f - LIFTED)).coerceIn(0f, 1f))
        layer(
            image,
            offset = Offset(side * ASIDE_MM * aside * mm, (LIFT_MM * -up + (LIFT_MM + DOWN_MM) * aside) * mm),
            // Nothing goes through a lid that is shut. There the bud fades on its way.
            alpha = if (isInFront) 1f - (1f - lid) * (1f - aside) else 1f,
            filter = filter,
        )
    }

    private companion object {
        const val LIFTED = 0.42f

        /** Far enough for the tip of the stem to clear the rim. */
        const val LIFT_MM = 20f
        const val ASIDE_MM = 25f

        /** Stands on the same ground as the case. */
        const val DOWN_MM = 12f
    }
}

private fun DrawScope.layer(image: ImageBitmap, offset: Offset = Offset.Zero, alpha: Float = 1f, filter: ColorFilter? = null) {
    withTransform({ translate(offset.x, offset.y) }) {
        drawImage(
            image,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            alpha = alpha,
            colorFilter = filter,
            filterQuality = FilterQuality.Medium,
        )
    }
}

/**
 * Height of the lid's front edge in the picture, from the geometry of the model: the edge circles
 * the hinge at 20 mm, seen from 14 degrees above.
 */
private fun DrawScope.lidEdge(lid: Float): Float {
    val turned = lid * lid * (3 - 2 * lid) * 78 * PI / 180
    val towardsViewer = 9.4 - 20 * cos(turned)
    val height = 7.2 + 20 * sin(turned)
    val elevation = 14 * PI / 180
    val inPicture = towardsViewer * sin(elevation) + height * cos(elevation)
    val middle = 2 * sin(elevation) + 7.5 * cos(elevation)
    return size.height / 2 - ((inPicture - middle) * size.height / SCENE_MM).toFloat()
}

private val LID_FRAMES = intArrayOf(
    R.drawable.lid_00, R.drawable.lid_01, R.drawable.lid_02, R.drawable.lid_03, R.drawable.lid_04, R.drawable.lid_05,
    R.drawable.lid_06, R.drawable.lid_07, R.drawable.lid_08, R.drawable.lid_09, R.drawable.lid_10, R.drawable.lid_11,
    R.drawable.lid_12, R.drawable.lid_13, R.drawable.lid_14, R.drawable.lid_15, R.drawable.lid_16, R.drawable.lid_17,
)
