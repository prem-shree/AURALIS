/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.data

import app.auralis.device.automation.ConversationRules
import app.auralis.device.automation.EarPlaybackRules
import app.auralis.device.automation.GestureSensitivity
import app.auralis.device.automation.ModeCycle
import app.auralis.device.automation.PressAssignments
import app.auralis.protocol.setting.ListeningMode

enum class ThemeChoice { SYSTEM, LIGHT, DARK }

/**
 * Everything that is decided on the phone. What the AirPods store themselves is not here, with one
 * exception: [modeCycle], because they accept it but never tell what it is set to.
 */
data class AppSettings(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val usesWallpaperColors: Boolean = false,

    val earPlayback: EarPlaybackRules = EarPlaybackRules(),
    val conversation: ConversationRules = ConversationRules(),

    val answersCallsByGesture: Boolean = false,
    val gestureSensitivity: GestureSensitivity = GestureSensitivity.NORMAL,

    val presses: PressAssignments = PressAssignments(),
    /** True once a press was customised; from then on every connection states the current claim. */
    val hasCustomisedPresses: Boolean = false,
    /** Null until it was set from this phone. */
    val modeCycle: Set<ListeningMode>? = null,

    val warnsAboutLowBattery: Boolean = true,
    val hasHaptics: Boolean = true,

    /** Connection popup when the case is opened. */
    val showsPopup: Boolean = true,
    /** Also when the accessory connects without a word about the lid. */
    val showsPopupOnConnection: Boolean = true,
    val hasFinishedSetup: Boolean = false,
) {
    /** Cycle to use for presses and for the quick settings tile. */
    val effectiveModeCycle: Set<ListeningMode> get() = modeCycle ?: ModeCycle.default
}
