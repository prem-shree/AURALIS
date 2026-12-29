/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.component.LocalPictures
import app.auralis.designsystem.component.Pictures
import app.auralis.designsystem.haptic.ProvideHaptics

private val LocalColors = staticCompositionLocalOf { AuralisColors.Dark }
private val LocalType = staticCompositionLocalOf { AuralisType.Default }

/** True when the user switched animations off in Android's accessibility settings. */
val LocalReducedMotion = staticCompositionLocalOf { false }

object AuralisTheme {
    val colors: AuralisColors @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: AuralisType @Composable @ReadOnlyComposable get() = LocalType.current

    val panelShape = RoundedCornerShape(26.dp)
    val controlShape = RoundedCornerShape(18.dp)
    val insetShape = RoundedCornerShape(14.dp)
}

/** Firm with a slight overshoot, like a well damped switch. Snaps when motion is reduced. */
@Composable
@ReadOnlyComposable
fun <T> settle(): FiniteAnimationSpec<T> =
    if (LocalReducedMotion.current) snap() else spring(dampingRatio = 0.78f, stiffness = 420f)

@Composable
fun AuralisTheme(
    isDark: Boolean = isSystemInDarkTheme(),
    usesWallpaperColors: Boolean = false,
    hasHaptics: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colors = remember(isDark, usesWallpaperColors, context) {
        when {
            usesWallpaperColors && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> AuralisColors.fromWallpaper(context, isDark)
            isDark -> AuralisColors.Dark
            else -> AuralisColors.Light
        }
    }
    val type = AuralisType.Default
    val isMotionReduced = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    MaterialTheme(
        colorScheme = remember(colors) { colors.toMaterial() },
        typography = remember { type.toMaterial() },
        shapes = Shapes(
            small = AuralisTheme.insetShape,
            medium = AuralisTheme.controlShape,
            large = AuralisTheme.panelShape,
        ),
    ) {
        CompositionLocalProvider(
            LocalColors provides colors,
            LocalType provides type,
            LocalReducedMotion provides isMotionReduced,
            LocalContentColor provides colors.content,
            LocalPictures provides remember { Pictures() },
        ) { ProvideHaptics(hasHaptics, content) }
    }
}
