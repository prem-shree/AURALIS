/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/** Card with a hairline and a barely visible sheen from above. */
@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = AuralisTheme.colors
    val sheen = lerp(colors.surface, if (colors.isDark) colors.surfaceRaised else colors.background, 0.5f)
    Column(modifier.fillMaxWidth()) {
        if (title != null) SectionTitle(title)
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
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = AuralisTheme.type.label,
        color = AuralisTheme.colors.contentMuted,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp).semantics { heading() },
    )
}

/** Between the rows of a [Panel]. */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(AuralisTheme.colors.hairline))
}

enum class Tone { NEUTRAL, ACTIVE, PROBLEM }

@Composable
internal fun Tone.color(): Color = when (this) {
    Tone.NEUTRAL -> AuralisTheme.colors.contentMuted
    Tone.ACTIVE -> AuralisTheme.colors.accentText
    Tone.PROBLEM -> AuralisTheme.colors.danger
}

/** Short state with a dot. The words carry the meaning, the dot only the mood. */
@Composable
fun StatusLine(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(if (tone == Tone.NEUTRAL) AuralisTheme.colors.contentFaint else tone.color(), CircleShape))
        Text(text, style = AuralisTheme.type.label, color = tone.color())
    }
}

/** Something the user should know or do. */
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
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = tone.color(), modifier = Modifier.size(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = AuralisTheme.type.bodyStrong, color = colors.content, modifier = Modifier.semantics { heading() })
                Text(text, style = AuralisTheme.type.body, color = colors.contentMuted)
            }
        }
        if (actions != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { actions() }
        }
    }
}
