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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.haptic.InheritHaptics
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.Space
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuralisDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        InheritHaptics {
            val colors = AuralisTheme.colors
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(AuralisTheme.panelShape)
                    .background(colors.surface)
                    .border(1.dp, colors.hairline, AuralisTheme.panelShape),
            ) { content() }
        }
    }
}

/** What every dialogue looks like inside. Separate from the window, so that it can be tested. */
@Composable
fun DialogContent(title: String, text: String, buttons: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit = {}) {
    val colors = AuralisTheme.colors
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(Space.group)) {
        Text(title, style = AuralisTheme.type.title, color = colors.content, modifier = Modifier.semantics { heading() })
        Text(text, style = AuralisTheme.type.body, color = colors.contentMuted)
        content()
        Row(Modifier.align(Alignment.End).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(Space.gap), content = buttons)
    }
}

/** Slides in from below. [content] receives a function that closes it with its animation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuralisSheet(title: String, onClosed: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onClosed() } }
    val colors = AuralisTheme.colors
    ModalBottomSheet(
        onDismissRequest = onClosed,
        sheetState = sheet,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = colors.surface,
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 10.dp).width(36.dp).height(4.dp).background(colors.contentFaint, CircleShape))
        },
    ) {
        InheritHaptics {
            Column(modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
                Text(
                    title,
                    style = AuralisTheme.type.title,
                    color = colors.content,
                    modifier = Modifier.padding(horizontal = Space.inset, vertical = 10.dp).semantics { heading() },
                )
                content(close)
            }
        }
    }
}
