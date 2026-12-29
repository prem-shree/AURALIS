/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.designsystem.haptic

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat

/**
 * Everything the app says through the fingertips, from faint to firm.
 *
 * The phone's maker decides how each one feels, and Android's own vibration settings apply. Older
 * versions fall back to the closest effect they know.
 *
 * @property pauseMillis minimum distance to the previous one, so that effects never blur into a buzz
 */
enum class Haptic(internal val constant: Int, internal val pauseMillis: Long) {
    /** A slider passes a mark. */
    STEP(HapticFeedbackConstantsCompat.SEGMENT_FREQUENT_TICK, 70),

    /** One of several alternatives was picked, or another section came into view. */
    SELECT(HapticFeedbackConstantsCompat.SEGMENT_TICK, 40),

    /** A button was pressed. */
    TAP(HapticFeedbackConstantsCompat.CONTEXT_CLICK, 40),
    TOGGLE_ON(HapticFeedbackConstantsCompat.TOGGLE_ON, 40),
    TOGGLE_OFF(HapticFeedbackConstantsCompat.TOGGLE_OFF, 40),

    /** Something succeeded that took a moment: a connection, or a change the AirPods confirmed. */
    CONFIRM(HapticFeedbackConstantsCompat.CONFIRM, 0),

    /** It did not work out. */
    REJECT(HapticFeedbackConstantsCompat.REJECT, 0),
}

/** The only way to a vibration in this app. When [isEnabled] is false there are none. */
@Stable
class Haptics(
    val isEnabled: Boolean,
    private val now: () -> Long = SystemClock::uptimeMillis,
    private val perform: (Haptic) -> Unit,
) {
    private var lastAt: Long? = null

    fun play(haptic: Haptic) {
        if (!isEnabled) return
        val at = now()
        lastAt?.let { if (at - it < haptic.pauseMillis) return }
        lastAt = at
        perform(haptic)
    }

    fun toggle(isOn: Boolean) = play(if (isOn) Haptic.TOGGLE_ON else Haptic.TOGGLE_OFF)
}

val LocalHaptics = staticCompositionLocalOf { Haptics(isEnabled = false) {} }

/** Libraries bring their own feedback, for example when text is selected. It obeys the same switch. */
private object NoFeedback : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

@Composable
internal fun ProvideHaptics(isEnabled: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    val haptics = remember(view, isEnabled) {
        // Through the view, so that Android's touch feedback setting is respected.
        Haptics(isEnabled) { ViewCompat.performHapticFeedback(view, it.constant) }
    }
    CompositionLocalProvider(LocalHaptics provides haptics) { InheritHaptics(content) }
}

/** Dialogues and sheets are windows of their own and start out with the platform's feedback. */
@Composable
internal fun InheritHaptics(content: @Composable () -> Unit) {
    val feedback = if (LocalHaptics.current.isEnabled) LocalHapticFeedback.current else NoFeedback
    CompositionLocalProvider(LocalHapticFeedback provides feedback, content = content)
}
