/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.content.IntentSender
import androidx.core.content.getSystemService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.auralis.AppGraph
import app.auralis.BuildConfig
import app.auralis.bluetooth.PairedAccessory
import app.auralis.bluetooth.compat.Compatibility
import app.auralis.bluetooth.compat.PhoneInfo
import app.auralis.data.AppSettings
import app.auralis.device.diagnostics.LogEntry
import app.auralis.device.session.SessionStatistics
import app.auralis.engine.Practice
import app.auralis.graph
import app.auralis.protocol.setting.Setting
import app.auralis.ui.diagnostics.Report
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the app opens with. */
enum class Start { LOADING, SETUP, MAIN }

/** Joins the engine, the settings and what Android allows into one state for the screens. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val graph: AppGraph = application.graph
    private val engine = graph.engine

    private val facts = MutableStateFlow(readFacts(workedOnBuild = null))
    private val _paired = MutableStateFlow(graph.bluetooth.pairedAccessories())

    /** Accessories to choose from. */
    val paired: StateFlow<List<PairedAccessory>> = _paired.asStateFlow()

    val ui: StateFlow<UiState> = combine(engine.state, engine.settings, facts, graph.accessories.workedOnBuild) { accessory, settings, facts, workedOnBuild ->
        UiState(accessory, settings, facts.copy(outlook = Compatibility.outlook(facts.info, workedOnBuild)))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UiState(engine.state.value, engine.settings.value, facts.value))

    /** Read from storage directly, because the engine starts out with defaults. */
    val start: StateFlow<Start> = graph.settings.settings
        .map { if (it.hasFinishedSetup) Start.MAIN else Start.SETUP }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Start.LOADING)

    val practice: StateFlow<Practice?> = engine.practice
    val statistics: StateFlow<SessionStatistics?> = engine.statistics
    val log: StateFlow<List<LogEntry>> = graph.log.entries

    private fun readFacts(workedOnBuild: String?): PhoneFacts {
        val info = PhoneInfo.current
        val address = engine.state.value.chosen?.address
        return PhoneFacts(
            info = info,
            outlook = Compatibility.outlook(info, workedOnBuild),
            rivals = Compatibility.installedRivals(getApplication()),
            isPermitted = graph.bluetooth.isPermitted,
            canScan = graph.bluetooth.canScan,
            canAnswerCalls = graph.calls.isPermitted,
            canNotify = getApplication<Application>().getSystemService<NotificationManager>()?.areNotificationsEnabled() == true,
            supportsCompanion = graph.companion.isSupported,
            isCompanion = address != null && graph.companion.isLinked(address),
        )
    }

    init {
        // Being the companion app is a matter of the chosen accessory.
        viewModelScope.launch {
            engine.state.map { it.chosen?.address }.distinctUntilChanged().collect { facts.value = readFacts(workedOnBuild = null) }
        }
    }

    /** Android does not announce granted permissions or new pairings to apps, so look after every return. */
    fun refresh() {
        graph.presenceMonitor.refresh()
        graph.calls.follow()
        facts.value = readFacts(workedOnBuild = null)
        _paired.value = graph.bluetooth.pairedAccessories()
    }

    fun setWatching(isWatching: Boolean) = if (isWatching) engine.watch() else engine.unwatch()

    // What the screens ask for

    fun <T : Any> request(setting: Setting<T>, value: T) = engine.request(setting, value)
    fun change(transform: (AppSettings) -> AppSettings) = engine.updateSettings(transform)
    fun connect() = engine.connect()
    fun disconnect() = engine.disconnect()
    fun retryLink() = engine.retryLink()
    fun pauseLink() = engine.pauseLink()
    fun rename(name: String) = engine.rename(name)
    fun startPractice() = engine.startPractice()
    fun stopPractice() = engine.stopPractice()

    fun choose(accessory: PairedAccessory) = engine.choose(accessory.address, accessory.name)

    fun forget() = engine.forget()

    fun clearLog() = graph.log.clear()

    fun report(): String = Report.compose(ui.value, statistics.value, log.value, "${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE})")

    /** @param onConfirm launches Android's confirmation */
    fun registerAsCompanion(onConfirm: (IntentSender) -> Unit, onFailure: () -> Unit) {
        val address = engine.state.value.chosen?.address ?: return
        graph.companion.request(address, onConfirm, onLinked = ::onCompanionLinked, onFailure = onFailure)
    }

    fun onCompanionLinked() {
        engine.state.value.chosen?.address?.let(graph.companion::observePresence)
        refresh()
    }

    /** Before Android 13 success is only told through the result of the confirmation screen. */
    fun onCompanionResult(resultCode: Int) {
        if (resultCode == Activity.RESULT_OK) onCompanionLinked() else refresh()
    }
}
