/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.settle

@Immutable
data class Destination<T>(val value: T, val icon: ImageVector, val label: String)

/** Floating bar for phones. */
@Composable
fun <T> Dock(destinations: List<Destination<T>>, selected: T?, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val colors = AuralisTheme.colors
    val shape = RoundedCornerShape(30.dp)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .shadow(if (colors.isDark) 0.dp else 14.dp, shape, ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.hairline, shape)
            .padding(horizontal = 6.dp)
            .selectableGroup(),
    ) {
        val cell = maxWidth / destinations.size
        val index = destinations.indexOfFirst { it.value == selected }
        if (index >= 0) {
            val x by animateDpAsState(cell * index, settle(), label = "marker")
            Marker(Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(cell).align(Alignment.TopStart))
        }
        // Five labels share the width of the screen, so they cannot grow without limit. The section
        // titles do, and screen readers read the labels in full.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
            Row {
                destinations.forEach { DestinationCell(it, it.value == selected, onSelect, Modifier.width(cell)) }
            }
        }
    }
}

/** Three dots above the current section, the only moving part of the bar. */
@Composable
private fun Marker(modifier: Modifier) {
    val accent = AuralisTheme.colors.accent
    Box(modifier.padding(top = 7.dp), contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.size(width = 18.dp, height = 4.dp)) {
            repeat(3) { drawCircle(accent, radius = size.height / 2, center = Offset(size.width * (it + 0.5f) / 3, size.height / 2)) }
        }
    }
}

@Composable
private fun <T> DestinationCell(destination: Destination<T>, isSelected: Boolean, onSelect: (T) -> Unit, modifier: Modifier) {
    val colors = AuralisTheme.colors
    val tint by animateColorAsState(if (isSelected) colors.content else colors.contentMuted, settle(), label = "tint")
    Column(
        modifier
            .heightIn(min = 68.dp)
            .clip(RoundedCornerShape(26.dp))
            .selectable(isSelected, role = Role.Tab) { onSelect(destination.value) }
            .padding(top = 17.dp, bottom = 9.dp, start = 2.dp, end = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(destination.icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
        Text(destination.label, style = AuralisTheme.type.caption, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(AuralisTheme.controlShape)
                    .background(if (isSelected) colors.surfaceRaised else Color.Transparent)
                    .selectable(isSelected, role = Role.Tab) { onSelect(destination.value) }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(destination.icon, contentDescription = null, tint = if (isSelected) colors.accentText else colors.contentMuted, modifier = Modifier.size(22.dp))
                Text(destination.label, style = AuralisTheme.type.bodyStrong, color = if (isSelected) colors.content else colors.contentMuted)
            }
        }
    }
}
