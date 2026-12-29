/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.platform.ViewConfiguration
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.theme.LocalReducedMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The sections next to each other, in the order in which they are swiped. */
val TABS = listOf(Route.HOME, Route.NOISE, Route.CONTROLS, Route.AUDIO, Route.DEVICE)

/** Where [TABS] live among the destinations. Everything else opens on top of it. */
const val TABS_DESTINATION = "TABS"

/**
 * Where the user is: one of the [TABS], possibly covered by a detail screen.
 *
 * The pager is the only truth about the current tab. The bar and the pages both follow it, so they
 * cannot disagree, whether a tab was tapped or swiped to.
 */
@Stable
class Navigator(
    val pager: PagerState,
    val details: NavHostController,
    private val scope: CoroutineScope,
    private val isStill: Boolean,
) {
    private val reselections = MutableSharedFlow<Route>(extraBufferCapacity = 1)

    val tab: Route get() = TABS[pager.currentPage]

    /** Position in the bar, with fractions while the finger is on its way. */
    val position: Float get() = pager.currentPage + pager.currentPageOffsetFraction

    fun returnsToTop(tab: Route): Flow<Unit> = reselections.filter { it == tab }.map {}

    fun open(route: Route) {
        val page = TABS.indexOf(route)
        if (page < 0) {
            details.navigate(route.name) { launchSingleTop = true }
            return
        }
        val isCovered = details.currentDestination?.route != TABS_DESTINATION
        if (isCovered) details.popBackStack(TABS_DESTINATION, inclusive = false)
        if (!isCovered && page == pager.currentPage && !pager.isScrollInProgress) {
            reselections.tryEmit(route)
            return
        }
        scope.launch { if (isCovered || isStill) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
    }

    fun back() {
        details.popBackStack()
    }
}

@Composable
fun rememberNavigator(): Navigator {
    val pager = rememberPagerState { TABS.size }
    val details = rememberNavController()
    val scope = rememberCoroutineScope()
    val isStill = LocalReducedMotion.current
    SwipeHaptics(pager)
    return remember(pager, details, scope, isStill) { Navigator(pager, details, scope, isStill) }
}

/** The detail screen on top, or null while a tab is in view. */
@Composable
fun Navigator.currentDetail(): Route? {
    val entry by details.currentBackStackEntryAsState()
    return entry?.destination?.route?.let { name -> Route.entries.find { it.name == name } }
}

/** A tick when a swipe reaches the next section. Taps on the bar have their own. */
@Composable
private fun SwipeHaptics(pager: PagerState) {
    val haptics = LocalHaptics.current
    var isSwiping by remember { mutableStateOf(false) }
    LaunchedEffect(pager) {
        pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) isSwiping = true }
    }
    LaunchedEffect(pager, haptics) {
        launch { snapshotFlow { pager.currentPage }.drop(1).collect { if (isSwiping) haptics.play(Haptic.SELECT) } }
        snapshotFlow { pager.isScrollInProgress }.collect { if (!it) isSwiping = false }
    }
}

/**
 * Asks for almost twice the usual distance before a drag counts. The pages use it, while everything
 * on them keeps the normal one. So scrolling, sliders and switches always win, and only a swipe
 * that is clearly meant sideways turns the page.
 */
class DeliberateGestures(private val usual: ViewConfiguration) : ViewConfiguration by usual {
    override val touchSlop: Float get() = usual.touchSlop * 1.9f
}
