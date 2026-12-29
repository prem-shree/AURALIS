/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.Space
import app.auralis.designsystem.theme.settle
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class Destination<T>(val value: T, val icon: ImageVector, val label: String)

private val DOCK_SHAPE = RoundedCornerShape(32.dp)
private val PILL_SHAPE = RoundedCornerShape(26.dp)
private val DOCK_PADDING = 6.dp
private val CELL_HEIGHT = 60.dp

/**
 * Floating bar for phones. The highlight sits at [position], measured in items, so it travels with
 * the finger while the sections are swiped. It is read while drawing; nothing is recomposed.
 */
@Composable
fun <T> Dock(destinations: List<Destination<T>>, selected: T?, position: () -> Float, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = AuralisTheme.colors
    // Five labels share the width of the screen, so they cannot grow without limit. The section
    // titles do, and screen readers read the labels in full.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .shadow(if (colors.isDark) 0.dp else 16.dp, DOCK_SHAPE, ambientColor = Color(0x24000000), spotColor = Color(0x24000000))
                .clip(DOCK_SHAPE)
                .background(colors.surface)
                .border(1.dp, colors.hairline, DOCK_SHAPE)
                .padding(DOCK_PADDING)
                .selectableGroup(),
        ) {
            val cell = maxWidth / destinations.size
            Box(
                Modifier
                    .offset { IntOffset((cell.toPx() * position()).roundToInt(), 0) }
                    .width(cell)
                    .height(CELL_HEIGHT)
                    .background(colors.accentSoft, PILL_SHAPE),
            )
            Row {
                destinations.forEachIndexed { index, destination ->
                    DockCell(
                        destination = destination,
                        isSelected = destination.value == selected,
                        closeness = { (1f - abs(position() - index)).coerceIn(0f, 1f) },
                        onSelect = { onSelect(destination.value) },
                        modifier = Modifier.width(cell),
                    )
                }
            }
        }
    }
}

/** @param closeness 1 when this is the section in view, 0 from one section away */
@Composable
private fun <T> DockCell(destination: Destination<T>, isSelected: Boolean, closeness: () -> Float, onSelect: () -> Unit, modifier: Modifier) {
    val colors = AuralisTheme.colors
    Column(
        modifier.height(CELL_HEIGHT).pickable(isSelected, PILL_SHAPE, role = Role.Tab, onPick = onSelect).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(24.dp)) {
            Icon(destination.icon, contentDescription = null, tint = colors.contentMuted, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - closeness() })
            Icon(destination.icon, contentDescription = null, tint = colors.accentText, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = closeness() })
        }
        BasicText(
            destination.label,
            style = AuralisTheme.type.dock,
            color = { lerp(colors.contentMuted, colors.content, closeness()) },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The same for wide screens. */
@Composable
fun <T> Rail(destinations: List<Destination<T>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = AuralisTheme.colors
    Column(
        modifier.fillMaxHeight().width(220.dp).verticalScroll(rememberScrollState()).padding(12.dp).selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        destinations.forEach { destination ->
            val isSelected = destination.value == selected
            val container by animateColorAsState(if (isSelected) colors.accentSoft else Color.Transparent, settle(), label = "container")
            Row(
                Modifier
                    .fillMaxWidth()
                    .pickable(isSelected, AuralisTheme.controlShape, role = Role.Tab) { onSelect(destination.value) }
                    .background(container)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.group),
            ) {
                Icon(destination.icon, contentDescription = null, tint = if (isSelected) colors.accentText else colors.contentMuted, modifier = Modifier.size(22.dp))
                Text(destination.label, style = AuralisTheme.type.bodyStrong, color = if (isSelected) colors.content else colors.contentMuted)
            }
        }
    }
}
