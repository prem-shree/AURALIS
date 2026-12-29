/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.data

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.auralis.device.automation.ConversationReaction
import app.auralis.device.automation.ConversationRules
import app.auralis.device.automation.EarPlaybackRules
import app.auralis.device.automation.GestureSensitivity
import app.auralis.device.automation.PressAction
import app.auralis.device.automation.PressAssignments
import app.auralis.protocol.message.PressKind
import app.auralis.protocol.message.Side
import app.auralis.protocol.setting.ListeningMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Persists [AppSettings]. Unknown or damaged entries fall back to their default one by one. */
class SettingsStore(private val store: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.edit { preferences -> write(preferences, transform(read(preferences))) }
    }

    private fun read(from: Preferences): AppSettings {
        val default = AppSettings()
        return AppSettings(
            theme = from.choice(THEME, default.theme),
            usesWallpaperColors = from[WALLPAPER_COLORS] ?: default.usesWallpaperColors,
            earPlayback = EarPlaybackRules(
                pauseOnRemoval = from[EAR_PAUSE] ?: default.earPlayback.pauseOnRemoval,
                resumeOnReturn = from[EAR_RESUME] ?: default.earPlayback.resumeOnReturn,
            ),
            conversation = ConversationRules(
                reaction = from.choice(CONVERSATION_REACTION, default.conversation.reaction),
                volumePercent = (from[CONVERSATION_VOLUME] ?: default.conversation.volumePercent).coerceIn(0, 100),
            ),
            answersCallsByGesture = from[GESTURES] ?: default.answersCallsByGesture,
            gestureSensitivity = from.choice(GESTURE_SENSITIVITY, default.gestureSensitivity),
            presses = from[PRESSES].orEmpty().fold(PressAssignments(), ::addPress),
            hasCustomisedPresses = from[PRESSES_USED] ?: default.hasCustomisedPresses,
            modeCycle = from[MODE_CYCLE]?.mapNotNullTo(linkedSetOf()) { name -> ListeningMode.entries.find { it.name == name } }
                ?.takeIf { it.isNotEmpty() },
            warnsAboutLowBattery = from[LOW_BATTERY] ?: default.warnsAboutLowBattery,
            hasHaptics = from[HAPTICS] ?: default.hasHaptics,
            showsPopup = from[POPUP] ?: default.showsPopup,
            showsPopupOnConnection = from[POPUP_ON_CONNECTION] ?: default.showsPopupOnConnection,
            hasFinishedSetup = from[SETUP_DONE] ?: default.hasFinishedSetup,
        )
    }

    private fun write(to: MutablePreferences, settings: AppSettings) {
        to[THEME] = settings.theme.name
        to[WALLPAPER_COLORS] = settings.usesWallpaperColors
        to[EAR_PAUSE] = settings.earPlayback.pauseOnRemoval
        to[EAR_RESUME] = settings.earPlayback.resumeOnReturn
        to[CONVERSATION_REACTION] = settings.conversation.reaction.name
        to[CONVERSATION_VOLUME] = settings.conversation.volumePercent
        to[GESTURES] = settings.answersCallsByGesture
        to[GESTURE_SENSITIVITY] = settings.gestureSensitivity.name
        to[PRESSES] = settings.presses.customised.mapTo(mutableSetOf()) { (press, action) -> "${press.kind}/${press.side}/$action" }
        to[PRESSES_USED] = settings.hasCustomisedPresses || settings.presses.customised.isNotEmpty()
        settings.modeCycle?.let { cycle -> to[MODE_CYCLE] = cycle.mapTo(mutableSetOf()) { it.name } } ?: to.remove(MODE_CYCLE)
        to[LOW_BATTERY] = settings.warnsAboutLowBattery
        to[HAPTICS] = settings.hasHaptics
        to[POPUP] = settings.showsPopup
        to[POPUP_ON_CONNECTION] = settings.showsPopupOnConnection
        to[SETUP_DONE] = settings.hasFinishedSetup
    }

    private fun addPress(presses: PressAssignments, entry: String): PressAssignments {
        val parts = entry.split('/')
        val kind = PressKind.entries.find { it.name == parts.getOrNull(0) }
        val side = Side.entries.find { it.name == parts.getOrNull(1) }
        val action = PressAction.entries.find { it.name == parts.getOrNull(2) }
        return if (kind == null || side == null || action == null) presses else presses.with(kind, side, action)
    }

    private inline fun <reified T : Enum<T>> Preferences.choice(key: Preferences.Key<String>, default: T): T =
        this[key]?.let { name -> enumValues<T>().find { it.name == name } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val WALLPAPER_COLORS = booleanPreferencesKey("wallpaper_colors")
        val EAR_PAUSE = booleanPreferencesKey("ear_pause")
        val EAR_RESUME = booleanPreferencesKey("ear_resume")
        val CONVERSATION_REACTION = stringPreferencesKey("conversation_reaction")
        val CONVERSATION_VOLUME = intPreferencesKey("conversation_volume")
        val GESTURES = booleanPreferencesKey("gestures")
        val GESTURE_SENSITIVITY = stringPreferencesKey("gesture_sensitivity")
        val PRESSES = stringSetPreferencesKey("presses")
        val PRESSES_USED = booleanPreferencesKey("presses_used")
        val MODE_CYCLE = stringSetPreferencesKey("mode_cycle")
        val LOW_BATTERY = booleanPreferencesKey("low_battery")
        val HAPTICS = booleanPreferencesKey("haptics")
        val POPUP = booleanPreferencesKey("popup")
        val POPUP_ON_CONNECTION = booleanPreferencesKey("popup_on_connection")
        val SETUP_DONE = booleanPreferencesKey("setup_done")
    }
}
