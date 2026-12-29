/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.auralis.background.AppNotifications
import app.auralis.data.ThemeChoice
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.encounter.Encounter
import app.auralis.device.encounter.EncounterCause
import app.auralis.graph
import app.auralis.ui.MainActivity
import app.auralis.ui.common.LocalClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Transparent window for the connection popup.
 *
 * An activity rather than an overlay: it needs no permission to draw over other apps, goes back
 * with the back gesture, and screen readers treat it like any other screen. Android allows the
 * start from the background because the app is registered as companion of the accessory.
 */
class CasePopupActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // White icons, whatever the theme: the popup darkens what is behind it.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        suppressTransitions()
        arrive(intent)
        val cause = EncounterCause.entries.find { it.name == intent.getStringExtra(EXTRA_CAUSE) }
        val isVerified = intent.getBooleanExtra(EXTRA_VERIFIED, true)
        setContent {
            val state by graph.engine.state.collectAsStateWithLifecycle()
            val settings by graph.engine.settings.collectAsStateWithLifecycle()
            val opening by graph.engine.opening.collectAsStateWithLifecycle()
            val isDark = when (settings.theme) {
                ThemeChoice.SYSTEM -> isSystemInDarkTheme()
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
            }
            AuralisTheme(isDark, settings.usesWallpaperColors, settings.hasHaptics) {
                CompositionLocalProvider(LocalClock provides graph.clock) {
                    CasePopup(
                        state = state,
                        isCaseOpen = opening != null,
                        // A lid report may come in after the popup has opened for another reason.
                        cause = opening?.cause ?: cause,
                        isVerified = opening?.isVerified ?: isVerified,
                        onConnect = graph.engine::connect,
                        onBluetoothSettings = { leaveFor(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                        onOpenApp = { leaveFor(Intent(this, MainActivity::class.java)) },
                        onGone = ::finish,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        arrive(intent)
    }

    private fun arrive(intent: Intent) {
        graph.screens.lastShown = intent.getLongExtra(EXTRA_ID, NONE)
        AppNotifications.withdrawCase(this)
    }

    override fun onStart() {
        super.onStart()
        graph.screens.isPopupVisible = true
        graph.engine.watch()
    }

    override fun onStop() {
        super.onStop()
        graph.screens.isPopupVisible = false
        // Listens a little longer, to notice when the case is shut right after the popup was dismissed.
        // Not for long, though: Android freezes the app about ten seconds after its last window.
        graph.scope.launch {
            delay(LINGER_MILLIS)
            graph.engine.unwatch()
        }
        // Whoever turns to something else is done with it.
        if (!isChangingConfigurations && !isFinishing) finish()
    }

    private fun leaveFor(intent: Intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    /** The popup brings its own animation. */
    private fun suppressTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_CAUSE = "cause"
        private const val EXTRA_VERIFIED = "verified"
        private const val NONE = -1L
        private const val LINGER_MILLIS = 3_000L

        fun intent(context: Context, encounter: Encounter): Intent = onRequest(context)
            .putExtra(EXTRA_ID, encounter.id)
            .putExtra(EXTRA_CAUSE, encounter.cause.name)
            .putExtra(EXTRA_VERIFIED, encounter.isVerified)

        /** Opened by the user, not by an encounter. */
        fun onRequest(context: Context): Intent = Intent(context, CasePopupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
