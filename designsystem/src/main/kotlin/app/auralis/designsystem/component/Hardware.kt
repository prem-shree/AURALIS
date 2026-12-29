/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import app.auralis.designsystem.R

/** Renders of the hardware, modelled for this project. See tools/artwork. */
enum class Hardware(@DrawableRes val image: Int, val aspectRatio: Float) {
    LEFT_BUD(R.drawable.bud_left, 0.75f),
    RIGHT_BUD(R.drawable.bud_right, 0.75f),
    CASE_CLOSED(R.drawable.case_closed, 12 / 11f),
    CASE_OPEN(R.drawable.case_open, 11 / 12f),
}

/** @param description null when the state is told in words nearby */
@Composable
fun HardwareImage(hardware: Hardware, description: String?, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(hardware.image),
        contentDescription = description,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}
