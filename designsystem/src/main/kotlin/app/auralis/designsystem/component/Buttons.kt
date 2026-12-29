/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion

enum class ButtonKind { PRIMARY, SECONDARY, DANGER }

@Composable
fun AuralisButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    icon: ImageVector? = null,
    isEnabled: Boolean = true,
    isBusy: Boolean = false,
) {
    val colors = AuralisTheme.colors
    val (container, content) = when (kind) {
        ButtonKind.PRIMARY -> colors.accent to colors.onAccent
        ButtonKind.SECONDARY -> colors.surfaceRaised to colors.content
        ButtonKind.DANGER -> colors.dangerSoft to colors.danger
    }
    Button(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        enabled = isEnabled && !isBusy,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = if (isBusy) container else colors.surfaceRaised,
            disabledContentColor = if (isBusy) content else colors.contentFaint,
        ),
        border = if (kind == ButtonKind.SECONDARY) BorderStroke(1.dp, colors.hairline) else null,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (isBusy) {
            WorkingDots(color = content)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = AuralisTheme.type.bodyStrong)
    }
}

@Composable
fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = AuralisTheme.colors.content) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(contentColor = tint),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}

/** Three dots that light up in turn: something was sent and the answer is outstanding. */
@Composable
fun WorkingDots(modifier: Modifier = Modifier, color: Color = AuralisTheme.colors.accentText) {
    val position = if (LocalReducedMotion.current) {
        1f
    } else {
        val cycle by rememberInfiniteTransition(label = "working").animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(keyframes { durationMillis = 900 }, RepeatMode.Restart),
            label = "working",
        )
        cycle
    }
    Canvas(modifier.width(20.dp).height(6.dp)) {
        repeat(3) { index ->
            val isLit = position.toInt() == index
            drawCircle(color, radius = size.height / if (isLit) 2f else 3.4f, center = Offset(size.width * (index + 0.5f) / 3, size.height / 2), alpha = if (isLit) 1f else 0.5f)
        }
    }
}
