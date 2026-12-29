/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.theme.LocalReducedMotion

/** Gives way a little under the finger. */
@Composable
internal fun Modifier.givesWay(source: InteractionSource, depth: Float = 0.965f): Modifier {
    val isPressed by source.collectIsPressedAsState()
    val target = if (isPressed && !LocalReducedMotion.current) depth else 1f
    val scale by animateFloatAsState(target, spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/*
 * The three kinds of touch, each with the matching feedback for eye and fingertip. [shape] is what
 * gives way and what the ripple stays inside of; null is for rows that fill a card.
 */

@Composable
fun Modifier.tappable(shape: Shape? = null, isEnabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHaptics.current
    return surface(shape, source).clickable(source, ripple(), isEnabled, role = role) {
        haptics.play(Haptic.TAP)
        onClick()
    }
}

@Composable
fun Modifier.switchable(isOn: Boolean, shape: Shape? = null, isEnabled: Boolean = true, role: Role = Role.Switch, onChange: (Boolean) -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHaptics.current
    return surface(shape, source).toggleable(isOn, source, ripple(), isEnabled, role) {
        haptics.toggle(it)
        onChange(it)
    }
}

@Composable
fun Modifier.pickable(isPicked: Boolean, shape: Shape? = null, isEnabled: Boolean = true, role: Role = Role.RadioButton, onPick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHaptics.current
    return surface(shape, source).selectable(isPicked, source, ripple(), isEnabled, role) {
        haptics.play(Haptic.SELECT)
        onPick()
    }
}

@Composable
private fun Modifier.surface(shape: Shape?, source: InteractionSource): Modifier =
    if (shape == null) this else givesWay(source).clip(shape)
