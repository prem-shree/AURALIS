/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import app.auralis.R
import app.auralis.bluetooth.PairedAccessory
import app.auralis.designsystem.component.Destination
import app.auralis.designsystem.component.Dock
import app.auralis.designsystem.component.Rail
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import app.auralis.device.diagnostics.LogEntry
import app.auralis.device.link.LinkState
import app.auralis.device.session.SessionStatistics
import app.auralis.engine.ConnectAttempt
import app.auralis.engine.Practice
import app.auralis.ui.about.LicensesScreen
import app.auralis.ui.audio.AudioScreen
import app.auralis.ui.common.LocalContentInsets
import app.auralis.ui.common.LocalReturnToTop
import app.auralis.ui.common.Screen
import app.auralis.ui.controls.ControlsScreen
import app.auralis.ui.controls.PracticeScreen
import app.auralis.ui.device.DeviceScreen
import app.auralis.ui.diagnostics.DiagnosticsScreen
import app.auralis.ui.diagnostics.ReportAction
import app.auralis.ui.home.HomeScreen
import app.auralis.ui.noise.NoiseScreen
import app.auralis.ui.setup.AccessoryList
import kotlin.math.absoluteValue

@Composable
private fun sections(): List<Destination<Route>> = listOf(
    Destination(Route.HOME, AuralisIcons.Home, stringResource(R.string.section_home)),
    Destination(Route.NOISE, AuralisIcons.Noise, stringResource(R.string.section_noise)),
    Destination(Route.CONTROLS, AuralisIcons.Controls, stringResource(R.string.section_controls)),
    Destination(Route.AUDIO, AuralisIcons.Audio, stringResource(R.string.section_audio)),
    Destination(Route.DEVICE, AuralisIcons.Case, stringResource(R.string.section_device)),
    Destination(Route.DIAGNOSTICS, AuralisIcons.Pulse, stringResource(R.string.section_diagnostics)),
)

/** Fast-changing data is passed as functions, so only the screen that shows it is redrawn. */
class LiveData(
    val practice: @Composable () -> Practice?,
    val statistics: @Composable () -> SessionStatistics?,
    val log: @Composable () -> List<LogEntry>,
)

/**
 * The app after setup. On phones five sections lie next to each other above a fixed bar, and the
 * sixth, diagnostics, sits behind the status button; wide screens list all six at the side.
 */
@Composable
fun MainContent(
    ui: UiState,
    live: LiveData,
    paired: List<PairedAccessory>,
    actionsFor: (Navigator) -> Actions,
    onChoose: (PairedAccessory) -> Unit,
    onReport: (ReportAction) -> Unit,
    onClearLog: () -> Unit,
    navigator: Navigator = rememberNavigator(),
) {
    val actions = remember(navigator) { actionsFor(navigator) }
    val system = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    OutcomeHaptics(ui)
    BoxWithConstraints(Modifier.fillMaxSize().background(AuralisTheme.colors.background)) {
        val isWide = maxWidth >= 720.dp
        val insets = PaddingValues(
            start = if (isWide) 0.dp else system.calculateStartPadding(direction),
            end = system.calculateEndPadding(direction),
            top = system.calculateTopPadding() + 8.dp,
            bottom = system.calculateBottomPadding() + if (isWide) 24.dp else 112.dp,
        )
        Row {
            if (isWide) {
                Rail(
                    sections(),
                    selected = if (navigator.currentDetail() == Route.DIAGNOSTICS) Route.DIAGNOSTICS else navigator.tab,
                    onSelect = navigator::open,
                    modifier = Modifier
                        .padding(top = system.calculateTopPadding(), start = system.calculateStartPadding(direction), bottom = system.calculateBottomPadding())
                        .testTag("rail"),
                )
            }
            CompositionLocalProvider(LocalContentInsets provides insets) {
                Destinations(ui, live, paired, actions, onChoose, onReport, onClearLog, navigator, isWide)
            }
        }
        if (!isWide) {
            val background = AuralisTheme.colors.background
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    // Content fades out below the bar instead of being cut off by it.
                    .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.55f to background))
                    .padding(start = 14.dp, end = 14.dp, top = 28.dp, bottom = system.calculateBottomPadding() + 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Dock(
                    destinations = sections().take(TABS.size),
                    selected = navigator.tab,
                    position = { navigator.position },
                    onSelect = navigator::open,
                    modifier = Modifier.widthIn(max = 520.dp).testTag("dock"),
                )
            }
        }
    }
}

@Composable
private fun Destinations(
    ui: UiState,
    live: LiveData,
    paired: List<PairedAccessory>,
    actions: Actions,
    onChoose: (PairedAccessory) -> Unit,
    onReport: (ReportAction) -> Unit,
    onClearLog: () -> Unit,
    navigator: Navigator,
    isWide: Boolean,
) {
    val duration = if (LocalReducedMotion.current) 0 else 260
    // Details come in from the side they are stacked on, and leave the same way.
    NavHost(
        navigator.details,
        startDestination = TABS_DESTINATION,
        enterTransition = { fadeIn(tween(duration)) + slideInHorizontally(tween(duration)) { it / 12 } },
        exitTransition = { fadeOut(tween(duration / 2)) },
        popEnterTransition = { fadeIn(tween(duration)) },
        popExitTransition = { fadeOut(tween(duration / 2)) + slideOutHorizontally(tween(duration)) { it / 12 } },
    ) {
        composable(TABS_DESTINATION) { Tabs(ui, actions, navigator) }
        composable(Route.DIAGNOSTICS.name) {
            DiagnosticsScreen(ui, live.statistics(), live.log(), actions, onReport, onClearLog, onBack = if (isWide) null else navigator::back)
        }
        composable(Route.PRACTICE.name) { PracticeScreen(ui, live.practice(), actions, navigator::back) }
        composable(Route.LICENSES.name) { LicensesScreen(navigator::back) }
        composable(Route.CHOOSE.name) {
            Screen(stringResource(R.string.setup_choose_title), onBack = navigator::back) {
                AccessoryList(ui, paired, actions::ask) {
                    onChoose(it)
                    navigator.back()
                }
            }
        }
    }
}

/** The sections side by side. Each keeps its scroll position while another one is in view. */
@Composable
private fun Tabs(ui: UiState, actions: Actions, navigator: Navigator) {
    val pager = navigator.pager
    // One step back from any section leads home, the next one out.
    BackHandler(navigator.tab != Route.HOME) { navigator.open(Route.HOME) }
    val usual = LocalViewConfiguration.current
    val isStill = LocalReducedMotion.current
    CompositionLocalProvider(LocalViewConfiguration provides remember(usual) { DeliberateGestures(usual) }) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().testTag("pager"),
            key = { TABS[it].name },
            flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.35f),
        ) { page ->
            val tab = TABS[page]
            // The pager prepares the next page while the finger is still moving, and may keep it.
            // Nothing on it should run before it can be seen.
            val isInView by remember(pager, page) { derivedStateOf { pager.getOffsetDistanceInPages(page).absoluteValue < 1f } }
            CompositionLocalProvider(
                LocalLifecycleOwner provides rememberLifecycleOwner(if (isInView) Lifecycle.State.RESUMED else Lifecycle.State.CREATED),
                LocalViewConfiguration provides usual,
                LocalReturnToTop provides remember(navigator, tab) { navigator.returnsToTop(tab) },
            ) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        if (isStill) return@graphicsLayer
                        val distance = pager.getOffsetDistanceInPages(page).absoluteValue.coerceIn(0f, 1f)
                        alpha = 1f - 0.55f * distance
                        scaleX = 1f - 0.035f * distance
                        scaleY = 1f - 0.035f * distance
                    },
                ) {
                    when (tab) {
                        Route.NOISE -> NoiseScreen(ui, actions)
                        Route.CONTROLS -> ControlsScreen(ui, actions)
                        Route.AUDIO -> AudioScreen(ui, actions)
                        Route.DEVICE -> DeviceScreen(ui, actions)
                        else -> HomeScreen(ui, actions)
                    }
                }
            }
        }
    }
}

/**
 * For what succeeds or fails some time after the touch: connections, reconnections, and the
 * registration as companion app. Felt only while it can also be seen.
 */
@Composable
private fun OutcomeHaptics(ui: UiState) {
    val state = ui.accessory
    val haptics = LocalHaptics.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var wasConnected by remember { mutableStateOf(state.isConnected) }
    var wasLost by remember { mutableStateOf(false) }
    fun play(haptic: Haptic) {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) haptics.play(haptic)
    }
    LaunchedEffect(state.isConnected) {
        if (state.isConnected && !wasConnected) play(Haptic.CONFIRM)
        wasConnected = state.isConnected
    }
    LaunchedEffect(state.link) {
        if (state.isReady && wasLost) play(Haptic.CONFIRM)
        if (state.isReady || !state.isConnected) wasLost = false
        if (state.link is LinkState.Retrying && state.canOpenChannel) wasLost = true
    }
    var wasCompanion by remember { mutableStateOf(ui.phone.isCompanion) }
    LaunchedEffect(ui.phone.isCompanion) {
        if (ui.phone.isCompanion && !wasCompanion) play(Haptic.CONFIRM)
        wasCompanion = ui.phone.isCompanion
    }
    LaunchedEffect(state.connecting) {
        if (state.connecting == ConnectAttempt.NOT_REACHED || state.connecting == ConnectAttempt.NOT_ALLOWED) play(Haptic.REJECT)
    }
}
