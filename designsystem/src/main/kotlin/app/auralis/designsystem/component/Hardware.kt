/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.R

/** Renders of the hardware, modelled for this project. See tools/artwork. */
enum class Hardware(@DrawableRes val image: Int, val aspectRatio: Float) {
    LEFT_BUD(R.drawable.bud_left, 0.75f),
    RIGHT_BUD(R.drawable.bud_right, 0.75f),
    CASE_CLOSED(R.drawable.case_closed, 12 / 11f),
    CASE_OPEN(R.drawable.case_open, 11 / 12f),
}

/**
 * @param description null when the state is told in words nearby
 * @param presence 1 is fully there; lower values sink into the background without becoming see-through
 */
@Composable
fun HardwareImage(hardware: Hardware, description: String?, modifier: Modifier = Modifier, presence: Float = 1f) {
    val background = AuralisTheme.colors.background
    Image(
        painter = painterResource(hardware.image),
        contentDescription = description,
        modifier = modifier,
        contentScale = ContentScale.Fit,
        colorFilter = if (presence >= 1f) null else ColorFilter.colorMatrix(blendInto(background, presence)),
    )
}

private fun blendInto(background: Color, presence: Float): ColorMatrix {
    val rest = (1 - presence) * 255
    return ColorMatrix(
        floatArrayOf(
            presence, 0f, 0f, 0f, background.red * rest,
            0f, presence, 0f, 0f, background.green * rest,
            0f, 0f, presence, 0f, background.blue * rest,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
}
