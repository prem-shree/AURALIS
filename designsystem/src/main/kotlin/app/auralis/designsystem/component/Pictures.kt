/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalResources

/**
 * Decoded pictures, kept for as long as the window. Sections come and go with every swipe, and
 * decoding the same pictures again each time would cost frames.
 */
internal class Pictures {
    private val decoded = mutableMapOf<Int, ImageBitmap>()

    fun get(resources: Resources, @DrawableRes id: Int): ImageBitmap = decoded.getOrPut(id) { decode(resources, id) }
}

internal val LocalPictures = staticCompositionLocalOf { Pictures() }

@Composable
internal fun picture(@DrawableRes id: Int): ImageBitmap = LocalPictures.current.get(LocalResources.current, id)

/** The pictures are the same for every density. */
internal fun decode(resources: Resources, @DrawableRes id: Int): ImageBitmap =
    BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false }).also { it.prepareToDraw() }.asImageBitmap()
