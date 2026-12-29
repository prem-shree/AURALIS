/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.auralis.R
import app.auralis.bluetooth.PairedAccessory
import app.auralis.designsystem.component.Destination
import app.auralis.designsystem.component.Dock
import app.auralis.designsystem.component.Rail
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import app.auralis.device.diagnostics.LogEntry
import app.auralis.device.session.SessionStatistics
import app.auralis.engine.Practice
import app.auralis.ui.about.LicensesScreen
import app.auralis.ui.audio.AudioScreen
import app.auralis.ui.common.LocalContentInsets
import app.auralis.ui.common.Screen
import app.auralis.ui.controls.ControlsScreen
import app.auralis.ui.controls.PracticeScreen
import app.auralis.ui.device.DeviceScreen
import app.auralis.ui.diagnostics.DiagnosticsScreen
import app.auralis.ui.diagnostics.ReportAction
import app.auralis.ui.home.HomeScreen
import app.auralis.ui.noise.NoiseScreen
import app.auralis.ui.setup.AccessoryList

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
 * The app after setup. On phones five sections share a floating bar and the sixth, diagnostics,
 * sits behind the status button; wide screens list all six at the side.
 */
@Composable
fun MainContent(
    ui: UiState,
    live: LiveData,
    paired: List<PairedAccessory>,
    actionsFor: (NavHostController) -> Actions,
    onChoose: (PairedAccessory) -> Unit,
    onReport: (ReportAction) -> Unit,
    onClearLog: () -> Unit,
    navigation: NavHostController = rememberNavController(),
) {
    val entry by navigation.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.let { name -> Route.entries.find { it.name == name } }
    val actions = actionsFor(navigation)
    val system = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize().background(AuralisTheme.colors.background)) {
        val isWide = maxWidth >= 720.dp
        val shownSection = when (route) {
            Route.PRACTICE -> Route.CONTROLS
            Route.LICENSES, Route.CHOOSE -> Route.DEVICE
            else -> route
        }
        val insets = PaddingValues(
            start = if (isWide) 0.dp else system.calculateStartPadding(direction),
            end = system.calculateEndPadding(direction),
            top = system.calculateTopPadding() + 8.dp,
            bottom = system.calculateBottomPadding() + if (isWide) 24.dp else 116.dp,
        )
        Row {
            if (isWide) {
                Rail(
                    sections(), shownSection, navigation::openSection,
                    Modifier.padding(top = system.calculateTopPadding(), start = system.calculateStartPadding(direction), bottom = system.calculateBottomPadding()).testTag("rail"),
                )
            }
            CompositionLocalProvider(LocalContentInsets provides insets) {
                Sections(ui, live, paired, actions, onChoose, onReport, onClearLog, navigation, isWide)
            }
        }
        if (!isWide) {
            val background = AuralisTheme.colors.background
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    // Content fades out below the bar instead of being cut off by it.
                    .background(Brush.verticalGradient(0f to background.copy(alpha = 0f), 0.6f to background))
                    .padding(start = 14.dp, end = 14.dp, top = 28.dp, bottom = system.calculateBottomPadding() + 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Dock(sections().dropLast(1), shownSection, navigation::openSection, Modifier.widthIn(max = 520.dp).testTag("dock"))
            }
        }
    }
}

@Composable
private fun Sections(
    ui: UiState,
    live: LiveData,
    paired: List<PairedAccessory>,
    actions: Actions,
    onChoose: (PairedAccessory) -> Unit,
    onReport: (ReportAction) -> Unit,
    onClearLog: () -> Unit,
    navigation: NavHostController,
    isWide: Boolean,
) {
    val duration = if (LocalReducedMotion.current) 0 else 240
    val goBack: () -> Unit = { navigation.popBackStack() }
    NavHost(
        navigation,
        startDestination = Route.HOME.name,
        enterTransition = { fadeIn(tween(duration)) + scaleIn(tween(duration), initialScale = 0.985f) },
        exitTransition = { fadeOut(tween(duration / 2)) },
        popEnterTransition = { fadeIn(tween(duration)) },
        popExitTransition = { fadeOut(tween(duration / 2)) },
    ) {
        composable(Route.HOME.name) { HomeScreen(ui, actions) }
        composable(Route.NOISE.name) { NoiseScreen(ui, actions) }
        composable(Route.CONTROLS.name) { ControlsScreen(ui, actions) }
        composable(Route.AUDIO.name) { AudioScreen(ui, actions) }
        composable(Route.DEVICE.name) { DeviceScreen(ui, actions) }
        composable(Route.DIAGNOSTICS.name) {
            DiagnosticsScreen(ui, live.statistics(), live.log(), actions, onReport, onClearLog, onBack = if (isWide) null else goBack)
        }
        composable(Route.PRACTICE.name) { PracticeScreen(ui, live.practice(), actions, goBack) }
        composable(Route.LICENSES.name) { LicensesScreen(goBack) }
        composable(Route.CHOOSE.name) {
            Screen(stringResource(R.string.setup_choose_title), onBack = goBack) {
                AccessoryList(ui, paired, actions::ask) {
                    onChoose(it)
                    goBack()
                }
            }
        }
    }
}

/** Sections replace each other; the way back always leads to Home and then out. */
private fun NavHostController.openSection(section: Route) = navigate(section.name) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
