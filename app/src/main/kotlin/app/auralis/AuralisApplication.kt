/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import app.auralis.background.BackgroundPresence
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.popup.PopupPresenter

open class AuralisApplication : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = createGraph()
        recordCrashes()
        graph.calls.follow()
        graph.engine.start()
        BackgroundPresence(this, graph).start()
        PopupPresenter(this, graph).start()
    }

    /** Overridden by tests. */
    protected open fun createGraph(): AppGraph = AppGraph(this)

    /** The log lives in memory, so a crash is noted for the next start before the process ends. */
    private fun recordCrashes() {
        val crashes = getSharedPreferences("crash", MODE_PRIVATE)
        crashes.getString("last", null)?.let { trace ->
            graph.log.record(JournalCategory.ERROR, "The app crashed last time: $trace")
            crashes.edit { remove("last") }
        }
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Written at once: there will be no later.
            crashes.edit(commit = true) { putString("last", error.stackTraceToString().take(CRASH_LENGTH)) }
            next?.uncaughtException(thread, error)
        }
    }

    private companion object {
        const val CRASH_LENGTH = 2_000
    }
}

val Context.graph: AppGraph get() = (applicationContext as AuralisApplication).graph
