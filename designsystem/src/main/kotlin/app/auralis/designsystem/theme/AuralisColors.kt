/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.theme

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Cool ink neutrals and a single warm accent, the colour of a tungsten filament.
 *
 * State is never expressed by hue alone. The accent marks what is active; everything else is told
 * by pattern, position and words.
 *
 * @property accent fill colour; text on it uses [onAccent]
 * @property accentText the accent as text or icon on [background] and [surface]
 */
@Immutable
data class AuralisColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val hairline: Color,
    val content: Color,
    val contentMuted: Color,
    val contentFaint: Color,
    val accent: Color,
    val onAccent: Color,
    val accentText: Color,
    val accentSoft: Color,
    val danger: Color,
    val dangerSoft: Color,
) {
    companion object {
        val Dark = AuralisColors(
            isDark = true,
            background = Color(0xFF0B0C0E),
            surface = Color(0xFF131518),
            surfaceRaised = Color(0xFF1D2024),
            hairline = Color(0xFF292D32),
            content = Color(0xFFF2F3F0),
            contentMuted = Color(0xFFA2A8AD),
            contentFaint = Color(0xFF737A80),
            accent = Color(0xFFFFB454),
            onAccent = Color(0xFF1C1102),
            accentText = Color(0xFFFFBE6B),
            accentSoft = Color(0xFF2B2114),
            danger = Color(0xFFFF8A7A),
            dangerSoft = Color(0xFF2E1916),
        )

        val Light = AuralisColors(
            isDark = false,
            background = Color(0xFFF1F3F4),
            surface = Color(0xFFFFFFFF),
            surfaceRaised = Color(0xFFECEFF1),
            hairline = Color(0xFFDCE0E3),
            content = Color(0xFF111315),
            contentMuted = Color(0xFF555C63),
            contentFaint = Color(0xFF7B838A),
            accent = Color(0xFFFFA938),
            onAccent = Color(0xFF1C1102),
            accentText = Color(0xFF8A4B00),
            accentSoft = Color(0xFFFFF0DA),
            danger = Color(0xFFB3261E),
            dangerSoft = Color(0xFFFCE9E7),
        )

        /** Follows the wallpaper. Offered as an option because it gives up the brand colour. */
        @RequiresApi(Build.VERSION_CODES.S)
        fun fromWallpaper(context: Context, isDark: Boolean): AuralisColors {
            val scheme = if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            return (if (isDark) Dark else Light).copy(
                background = if (isDark) scheme.surfaceContainerLowest else scheme.surfaceContainer,
                surface = if (isDark) scheme.surfaceContainer else scheme.surfaceContainerLowest,
                surfaceRaised = scheme.surfaceContainerHighest,
                hairline = scheme.outlineVariant,
                content = scheme.onSurface,
                contentMuted = scheme.onSurfaceVariant,
                contentFaint = scheme.outline,
                accent = scheme.primary,
                onAccent = scheme.onPrimary,
                accentText = scheme.primary,
                accentSoft = scheme.secondaryContainer,
                danger = scheme.error,
                dangerSoft = scheme.errorContainer,
            )
        }
    }
}

/** Material components draw from the same tokens. */
internal fun AuralisColors.toMaterial(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accentText,
        onPrimary = if (isDark) onAccent else Color.White,
        primaryContainer = accentSoft,
        onPrimaryContainer = accentText,
        secondary = contentMuted,
        onSecondary = background,
        secondaryContainer = surfaceRaised,
        onSecondaryContainer = content,
        background = background,
        onBackground = content,
        surface = surface,
        onSurface = content,
        surfaceVariant = surfaceRaised,
        onSurfaceVariant = contentMuted,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceRaised,
        outline = contentFaint,
        outlineVariant = hairline,
        error = danger,
        errorContainer = dangerSoft,
        onErrorContainer = danger,
        inverseSurface = content,
        inverseOnSurface = background,
        inversePrimary = accent,
    )
}
