/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.auralis.designsystem.R

@OptIn(ExperimentalTextApi::class)
private fun geist(weight: Int) = Font(
    resId = R.font.geist,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Text face. Quiet and wide enough to stay readable at small sizes. */
private val Geist = FontFamily(geist(400), geist(500), geist(600))

/** Dot-matrix face for numbers and the wordmark. Illegible below about 20 sp, so never for text. */
@OptIn(ExperimentalTextApi::class)
private val Doto = FontFamily(
    Font(
        resId = R.font.doto,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(FontVariation.weight(900), FontVariation.Setting("ROND", 100f)),
    ),
)

@Immutable
data class AuralisType(
    val wordmark: TextStyle,
    val numeralLarge: TextStyle,
    val numeral: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    val section: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val dock: TextStyle,
) {
    companion object {
        private fun text(size: Int, line: Int, weight: Int, spacing: Double = 0.0) = TextStyle(
            fontFamily = Geist,
            fontWeight = FontWeight(weight),
            fontSize = size.sp,
            lineHeight = line.sp,
            letterSpacing = spacing.sp,
        )

        private fun dots(size: Int, line: Int) = TextStyle(
            fontFamily = Doto,
            fontWeight = FontWeight.Black,
            fontSize = size.sp,
            lineHeight = line.sp,
            letterSpacing = (-0.5).sp,
        )

        val Default = AuralisType(
            wordmark = dots(26, 30),
            numeralLarge = dots(60, 62),
            numeral = dots(36, 40),
            headline = text(28, 34, 600, -0.6),
            title = text(20, 26, 600, -0.3),
            section = text(16, 22, 600, -0.1),
            body = text(15, 22, 400),
            bodyStrong = text(15, 22, 500),
            label = text(13, 18, 500),
            caption = text(12, 17, 400, 0.1),
            dock = text(11, 14, 500, 0.1),
        )
    }
}

internal fun AuralisType.toMaterial() = Typography(
    headlineMedium = headline,
    headlineSmall = headline,
    titleLarge = headline,
    titleMedium = title,
    titleSmall = bodyStrong,
    bodyLarge = body,
    bodyMedium = body,
    bodySmall = caption,
    labelLarge = bodyStrong,
    labelMedium = label,
    labelSmall = caption,
)
