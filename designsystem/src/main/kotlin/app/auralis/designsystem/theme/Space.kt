/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.theme

import androidx.compose.ui.unit.dp

/** Distances. Screens use these instead of numbers of their own. */
object Space {
    /** Between the edge of the screen and the cards. */
    val page = 16.dp

    /** Between the edge of a card and its content. Section titles share this line. */
    val inset = 20.dp

    /** Between sections. */
    val section = 28.dp

    /** Between things that belong together. */
    val group = 14.dp

    /** Between equal neighbours, such as tiles. */
    val gap = 10.dp

    /** Between a title and its explanation. */
    val line = 2.dp

    /** Smallest height of anything that can be tapped. */
    val touch = 48.dp
}
