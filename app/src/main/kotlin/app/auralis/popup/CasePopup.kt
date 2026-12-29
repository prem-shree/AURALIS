/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.popup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.CaseScene
import app.auralis.designsystem.component.Field
import app.auralis.designsystem.component.FieldPattern
import app.auralis.designsystem.component.IconAction
import app.auralis.designsystem.component.StatusLine
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.LocalReducedMotion
import app.auralis.designsystem.theme.Space
import app.auralis.device.encounter.EncounterCause
import app.auralis.device.session.target
import app.auralis.engine.AccessoryState
import app.auralis.engine.ConnectAttempt
import app.auralis.ui.common.BatteryColumns
import app.auralis.ui.common.pattern
import app.auralis.ui.common.spokenPlacement
import app.auralis.ui.common.spot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SHAPE = RoundedCornerShape(36.dp)

/**
 * The connection popup: a card that rises from below, a case that opens, and the levels.
 *
 * Everything on it is live. What nobody has reported is shown as missing, and [cause] tells whether
 * the lid was really seen to open.
 *
 * @param cause null when the user asked for the popup
 * @param onGone the card has left the screen
 */
@Composable
fun CasePopup(
    state: AccessoryState,
    isCaseOpen: Boolean,
    cause: EncounterCause?,
    isVerified: Boolean,
    onConnect: () -> Unit,
    onBluetoothSettings: () -> Unit,
    onOpenApp: () -> Unit,
    onGone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val isStill = LocalReducedMotion.current
    var isLeaving by remember { mutableStateOf(false) }
    // Any touch means that somebody is looking, and starts the countdown afresh.
    var touches by remember { mutableIntStateOf(0) }

    BoxWithConstraints(Modifier.fillMaxSize().testTag("popup")) {
        val below = constraints.maxHeight.toFloat()
        val offset = remember { Animatable(below) }
        val density = LocalDensity.current
        var hasArrived by remember { mutableStateOf(false) }

        fun dismiss() {
            if (isLeaving) return
            isLeaving = true
            scope.launch {
                offset.animateTo(below, tween(if (isStill) 0 else 240, easing = FastOutLinearInEasing))
                onGone()
            }
        }
        LaunchedEffect(Unit) {
            // The case opens while the card is still settling, so that the two read as one movement.
            launch {
                delay(if (isStill) 0 else 260)
                hasArrived = true
            }
            if (isStill) offset.snapTo(0f) else offset.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 260f))
        }
        BackHandler { dismiss() }

        var wasConnected by remember { mutableStateOf(false) }
        LaunchedEffect(state.isConnected) { if (state.isConnected) wasConnected = true }
        val status = PopupStatus.of(state, wasConnected)
        StatusHaptics(status)

        // The case was shut again: the occasion is over.
        var wasOpen by remember { mutableStateOf(isCaseOpen) }
        LaunchedEffect(isCaseOpen) {
            if (isCaseOpen) wasOpen = true
            else if (wasOpen) {
                delay(1_100)
                dismiss()
            }
        }
        val patience = LocalAccessibilityManager.current
            ?.calculateRecommendedTimeoutMillis(PATIENCE_MILLIS, containsIcons = true, containsText = true, containsControls = true) ?: PATIENCE_MILLIS
        LaunchedEffect(status, touches) {
            delay(patience)
            dismiss()
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = (1f - offset.value / below).coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(remember { MutableInteractionSource() }, indication = null) { dismiss() }
                // Screen readers have the close button; the backdrop would only be noise.
                .clearAndSetSemantics {},
        )
        Card(
            state = state,
            status = status,
            isCaseOpen = isCaseOpen,
            hasArrived = hasArrived,
            cause = cause,
            isVerified = isVerified,
            onConnect = {
                touches++
                onConnect()
            },
            onBluetoothSettings = onBluetoothSettings,
            onOpenApp = onOpenApp,
            onClose = ::dismiss,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { translationY = offset.value }
                .draggable(
                    rememberDraggableState { delta ->
                        // Down follows the finger, up gives a little.
                        scope.launch { offset.snapTo((offset.value + if (offset.value + delta < 0) delta / 5 else delta).coerceAtLeast(-below / 20)) }
                    },
                    orientation = Orientation.Vertical,
                    onDragStarted = { touches++ },
                    onDragStopped = { velocity ->
                        val isThrown = velocity > with(density) { FLING.toPx() }
                        if (isThrown || offset.value > with(density) { DISMISS.toPx() }) dismiss()
                        else scope.launch { offset.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 400f)) }
                    },
                ),
        )
    }
}

private const val PATIENCE_MILLIS = 15_000L

/** Per second. */
private val FLING = 700.dp
private val DISMISS = 110.dp

/** Felt once when the sound arrives, and once when it does not. */
@Composable
private fun StatusHaptics(status: PopupStatus) {
    val haptics = LocalHaptics.current
    var previous by remember { mutableStateOf(status) }
    LaunchedEffect(status) {
        if (status != previous) {
            when (status) {
                PopupStatus.CONNECTED -> haptics.play(Haptic.CONFIRM)
                PopupStatus.DISCONNECTED -> haptics.play(Haptic.TOGGLE_OFF)
                PopupStatus.NOT_CONNECTED -> haptics.play(Haptic.REJECT)
                PopupStatus.CONNECTING, PopupStatus.RECONNECTING -> Unit
            }
        }
        previous = status
    }
}

@Composable
private fun Card(
    state: AccessoryState,
    status: PopupStatus,
    isCaseOpen: Boolean,
    hasArrived: Boolean,
    cause: EncounterCause?,
    isVerified: Boolean,
    onConnect: () -> Unit,
    onBluetoothSettings: () -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val colors = AuralisTheme.colors
    val name = state.name ?: stringResource(R.string.your_airpods)
    BoxWithConstraints(modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(10.dp), contentAlignment = Alignment.BottomCenter) {
        // A phone on its side has no height to spare, but room for two columns.
        val isFlat = maxHeight < 480.dp && maxWidth >= 600.dp
        val isTight = maxHeight < 560.dp || LocalDensity.current.fontScale > 1.3f
        val sheen = lerp(colors.surface, if (colors.isDark) colors.surfaceRaised else colors.background, 0.6f)

        @Composable
        fun Details() {
            BatteryColumns(state.battery, wear = state.wear, isLiveOnly = true, isRevealed = hasArrived)
            AnimatedVisibility(!state.battery.hasCurrent) {
                Text(
                    stringResource(R.string.popup_no_battery),
                    style = AuralisTheme.type.label,
                    color = colors.contentMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Space.group),
                )
            }
            Footer(state, status, onConnect, onBluetoothSettings, onOpenApp)
        }
        Box(
            Modifier
                .widthIn(max = if (isFlat) 680.dp else 440.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .clip(SHAPE)
                .background(Brush.verticalGradient(listOf(sheen, colors.surface)))
                .border(1.dp, colors.hairline, SHAPE)
                .semantics { paneTitle = name }
                .testTag("popup card"),
        ) {
            val scroll = if (isTight) Modifier.verticalScroll(rememberScrollState()) else Modifier
            if (isFlat) {
                Row(scroll.padding(start = 12.dp, end = 24.dp, top = 20.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Stage(state, status, isCaseOpen, hasArrived, Modifier.weight(1f).height(190.dp))
                    Column(Modifier.weight(1.1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Heading(name, status, cause, isVerified, Modifier.padding(bottom = 18.dp))
                        Details()
                    }
                }
            } else {
                Column(scroll.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Heading(name, status, cause, isVerified)
                    Stage(state, status, isCaseOpen, hasArrived, Modifier.fillMaxWidth().height(if (isTight) 130.dp else 232.dp))
                    Details()
                }
            }
            IconAction(AuralisIcons.Close, stringResource(R.string.popup_close), onClose, Modifier.align(Alignment.TopEnd).padding(8.dp), tint = colors.contentMuted)
        }
    }
}

@Composable
private fun Heading(name: String, status: PopupStatus, cause: EncounterCause?, isVerified: Boolean, modifier: Modifier = Modifier) {
    val colors = AuralisTheme.colors
    // The sides stay clear of the button that closes the card.
    Column(modifier.padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(occasion(cause, isVerified)), style = AuralisTheme.type.caption, color = colors.contentMuted, textAlign = TextAlign.Center)
        Text(
            name,
            style = AuralisTheme.type.headline,
            color = colors.content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp).semantics { heading() },
        )
        StatusLine(stringResource(status.text), status.tone, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, status.isWorking)
    }
}

/** Says how the app came to know. An opened lid is only claimed when a bud reported it. */
private fun occasion(cause: EncounterCause?, isVerified: Boolean): Int = when {
    cause == EncounterCause.LID_OPENED && isVerified -> R.string.popup_case_opened
    cause == EncounterCause.LID_OPENED -> R.string.popup_case_opened_unverified
    cause == EncounterCause.CONNECTED -> R.string.popup_noticed_by_connection
    else -> R.string.popup_on_request
}

@Composable
private fun Stage(state: AccessoryState, status: PopupStatus, isCaseOpen: Boolean, hasArrived: Boolean, modifier: Modifier) {
    val mode = state.mode.target
    val pattern = when {
        status.isWorking -> FieldPattern.Transparency
        state.isReady && mode != null -> mode.pattern
        else -> FieldPattern.Idle
    }
    val wear = state.wear
    Field(pattern, modifier.padding(vertical = 4.dp)) {
        CaseScene(
            isOpen = isCaseOpen && hasArrived,
            left = wear?.left.spot,
            right = wear?.right.spot,
            description = listOfNotNull(
                stringResource(if (isCaseOpen) R.string.popup_lid_open else R.string.popup_case),
                wear?.let { spokenPlacement(it) },
            ).joinToString(". "),
            modifier = Modifier.fillMaxHeight(0.96f),
            isAboutToOpen = isCaseOpen,
        )
    }
}

/** At most one button, for the one thing that makes sense now. */
@Composable
private fun Footer(state: AccessoryState, status: PopupStatus, onConnect: () -> Unit, onBluetoothSettings: () -> Unit, onOpenApp: () -> Unit) {
    val problem = when (state.connecting) {
        ConnectAttempt.NOT_REACHED -> R.string.connect_not_reached_title
        ConnectAttempt.NOT_ALLOWED -> R.string.connect_not_allowed_text
        else -> null
    }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(problem != null) {
            Text(stringResource(problem ?: R.string.connect_not_reached_title), style = AuralisTheme.type.label, color = AuralisTheme.colors.contentMuted, textAlign = TextAlign.Center)
        }
        when {
            state.connecting == ConnectAttempt.NOT_ALLOWED ->
                AuralisButton(stringResource(R.string.action_bluetooth_settings), onBluetoothSettings, Modifier.fillMaxWidth())

            state.isConnected ->
                AuralisButton(stringResource(R.string.popup_open_app), onOpenApp, Modifier.fillMaxWidth(), ButtonKind.SECONDARY)

            else -> AuralisButton(
                stringResource(if (status == PopupStatus.CONNECTING) R.string.action_connecting else R.string.action_connect),
                onConnect,
                Modifier.fillMaxWidth(),
                icon = AuralisIcons.Bluetooth,
                isBusy = status == PopupStatus.CONNECTING,
            )
        }
    }
}
