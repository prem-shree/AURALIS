/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import androidx.core.content.getSystemService
import app.auralis.AppGraph
import app.auralis.background.AppNotifications
import app.auralis.background.Glance
import app.auralis.data.AppSettings
import app.auralis.device.automation.CallState
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.device.encounter.Encounter
import app.auralis.device.encounter.EncounterCause
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** How an encounter reaches the user. */
enum class Presentation {
    POPUP,

    /** Android does not let the app open a window from the background. */
    NOTIFICATION,

    /** Switched off, or nobody could see it. While the case stays open there will be another chance. */
    NOT_NOW,

    /** There is no point in coming back to this one. */
    DROPPED,
}

/** What the decision depends on. */
data class Situation(
    val settings: AppSettings,
    val isScreenOn: Boolean = true,
    val isLocked: Boolean = false,
    val isInCall: Boolean = false,
    val isAppVisible: Boolean = false,
    val isPopupVisible: Boolean = false,
    /** Registered as companion app, which is what entitles the app to react to its device with a window. */
    val isCompanion: Boolean = false,
    val canNotify: Boolean = true,
)

fun present(cause: EncounterCause, situation: Situation): Presentation = with(situation) {
    val isWanted = settings.hasFinishedSetup && settings.showsPopup && when (cause) {
        EncounterCause.LID_OPENED -> true
        // The app itself shows that the accessory has connected.
        EncounterCause.CONNECTED -> settings.showsPopupOnConnection && !isAppVisible
    }
    when {
        !isWanted || !isScreenOn || isLocked -> Presentation.NOT_NOW
        // One popup is enough, and it always shows the current state.
        isPopupVisible || isInCall -> Presentation.DROPPED
        isAppVisible || isCompanion -> Presentation.POPUP
        canNotify -> Presentation.NOTIFICATION
        else -> Presentation.NOT_NOW
    }
}

/** Which of the app's windows the user can see. */
class ScreenState {
    @Volatile
    var isAppVisible = false

    @Volatile
    var isPopupVisible = false

    /** The encounter the popup last opened for. It may have been dismissed again already. */
    @Volatile
    var lastShown: Long? = null
}

/** Shows encounters, at most once each. */
class PopupPresenter(private val context: Context, private val graph: AppGraph) {
    private val power = context.getSystemService<PowerManager>()
    private val keyguard = context.getSystemService<KeyguardManager>()
    private val notifications = context.getSystemService<NotificationManager>()

    fun start() {
        graph.scope.launch { graph.engine.encounters.collect(::onEncounter) }
    }

    /** An encounter is repeated until it is settled, and a few repetitions may already be on their way. */
    private var lastHandled: Long? = null

    private suspend fun onEncounter(encounter: Encounter) {
        if (encounter.id == lastHandled) return
        val situation = situation()
        val presentation = present(encounter.cause, situation)
        if (presentation == Presentation.NOT_NOW) return
        lastHandled = encounter.id
        graph.engine.settle(encounter)
        graph.log.record(JournalCategory.AUTOMATION, "Encounter (${encounter.cause.name.lowercase()}): ${presentation.name.lowercase()}")
        when (presentation) {
            Presentation.POPUP -> {
                context.startActivity(CasePopupActivity.intent(context, encounter))
                // Android blocks such starts silently, so look whether it worked.
                delay(START_MILLIS)
                if (graph.screens.lastShown != encounter.id) {
                    graph.log.record(JournalCategory.COMPATIBILITY, "Android did not open the popup")
                    if (situation.canNotify) notify(encounter)
                }
            }

            Presentation.NOTIFICATION -> notify(encounter)
            Presentation.NOT_NOW, Presentation.DROPPED -> Unit
        }
    }

    private fun situation(): Situation {
        val state = graph.engine.state.value
        return Situation(
            settings = graph.engine.settings.value,
            isScreenOn = power?.isInteractive != false,
            isLocked = keyguard?.isKeyguardLocked == true,
            isInCall = state.call != CallState.NONE,
            isAppVisible = graph.screens.isAppVisible,
            isPopupVisible = graph.screens.isPopupVisible,
            isCompanion = state.chosen?.address?.let(graph.companion::isLinked) == true,
            canNotify = notifications?.areNotificationsEnabled() == true,
        )
    }

    private suspend fun notify(encounter: Encounter) {
        // A notification does not change by itself, so give the levels a moment to arrive.
        withTimeoutOrNull(LEVELS_MILLIS) { graph.engine.state.first { it.battery.hasCurrent } }
        AppNotifications.announceCase(context, Glance(graph.engine.state.value), encounter)
    }

    private companion object {
        const val START_MILLIS = 2_500L
        const val LEVELS_MILLIS = 1_500L
    }
}
