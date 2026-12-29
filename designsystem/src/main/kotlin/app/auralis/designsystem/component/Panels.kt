/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import app.auralis.designsystem.theme.Space
import app.auralis.designsystem.theme.settle

/**
 * Card with a hairline and a barely visible sheen from above.
 *
 * @param text explains the section as a whole; belongs under the title, not into a row
 */
@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, text: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = AuralisTheme.colors
    val sheen = lerp(colors.surface, if (colors.isDark) colors.surfaceRaised else colors.background, 0.5f)
    Column(modifier.fillMaxWidth()) {
        if (title != null) SectionTitle(title, explanation = text)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(AuralisTheme.panelShape)
                .background(Brush.verticalGradient(if (colors.isDark) listOf(sheen, colors.surface) else listOf(colors.surface, colors.surface)))
                .border(1.dp, colors.hairline, AuralisTheme.panelShape),
            content = content,
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, explanation: String? = null) {
    Column(
        modifier.padding(start = Space.inset, end = Space.inset, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(Space.line),
    ) {
        Text(text, style = AuralisTheme.type.section, color = AuralisTheme.colors.content, modifier = Modifier.semantics { heading() })
        if (explanation != null) Text(explanation, style = AuralisTheme.type.label, color = AuralisTheme.colors.contentMuted)
    }
}

/** Between the rows of a [Panel]. */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(horizontal = Space.inset).height(1.dp).background(AuralisTheme.colors.hairline))
}

enum class Tone { NEUTRAL, ACTIVE, PROBLEM }

@Composable
internal fun Tone.color(): Color = when (this) {
    Tone.NEUTRAL -> AuralisTheme.colors.contentMuted
    Tone.ACTIVE -> AuralisTheme.colors.accentText
    Tone.PROBLEM -> AuralisTheme.colors.danger
}

/**
 * Short state with a dot. The words carry the meaning, the dot only the mood: it breathes while
 * something is under way, and new words push the old ones out.
 */
@Composable
fun StatusLine(text: String, tone: Tone, modifier: Modifier = Modifier, isWorking: Boolean = false) {
    val colors = AuralisTheme.colors
    val dot by animateColorAsState(if (tone == Tone.NEUTRAL) colors.contentFaint else tone.color(), settle(), label = "dot")
    val tint by animateColorAsState(tone.color(), settle(), label = "status")
    val breath = if (isWorking && !LocalReducedMotion.current) {
        rememberInfiniteTransition(label = "breath").animateFloat(0.35f, 1f, infiniteRepeatable(tween(650), RepeatMode.Reverse), label = "breath").value
    } else {
        1f
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(8.dp)) { drawCircle(dot, alpha = breath) }
        AnimatedContent(
            text,
            transitionSpec = { (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 }) },
            label = "status",
        ) { Text(it, style = AuralisTheme.type.label, color = tint) }
    }
}

/** Something the user should know or do. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Notice(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tone: Tone = Tone.NEUTRAL,
    actions: (@Composable () -> Unit)? = null,
) {
    val colors = AuralisTheme.colors
    val container = when (tone) {
        Tone.NEUTRAL -> colors.surface
        Tone.ACTIVE -> colors.accentSoft
        Tone.PROBLEM -> colors.dangerSoft
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(AuralisTheme.panelShape)
            .background(container)
            .border(1.dp, if (tone == Tone.NEUTRAL) colors.hairline else tone.color().copy(alpha = 0.28f), AuralisTheme.panelShape)
            .padding(Space.inset),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.group)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = tone.color(), modifier = Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = AuralisTheme.type.bodyStrong, color = colors.content, modifier = Modifier.semantics { heading() })
                Text(text, style = AuralisTheme.type.label, color = colors.contentMuted)
            }
        }
        // Two buttons do not always fit next to each other.
        if (actions != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.gap), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
        }
    }
}
