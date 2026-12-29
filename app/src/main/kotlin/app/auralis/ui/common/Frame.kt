/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.designsystem.component.Choice
import app.auralis.designsystem.component.ChoiceBar
import app.auralis.designsystem.component.DotSlider
import app.auralis.designsystem.component.IconAction
import app.auralis.designsystem.component.NoteLine
import app.auralis.designsystem.component.RowNote
import app.auralis.designsystem.component.SwitchRow
import app.auralis.designsystem.haptic.Haptic
import app.auralis.designsystem.haptic.LocalHaptics
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.designsystem.theme.Space
import app.auralis.device.Clock
import app.auralis.device.session.SettingState
import app.auralis.device.session.target
import app.auralis.engine.AccessoryState
import app.auralis.protocol.setting.Setting
import app.auralis.ui.Actions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Time to compare readings with. The same clock that stamped them. */
val LocalClock = staticCompositionLocalOf { Clock.System }

/** Space the floating bar and the system bars take from the content. */
val LocalContentInsets = compositionLocalOf { PaddingValues() }

/** Fires when the user taps the section that is already open, to get back to its top. */
val LocalReturnToTop = staticCompositionLocalOf<Flow<Unit>> { emptyFlow() }

/** Content never gets wider than this, on any screen. */
val CONTENT_WIDTH = 640.dp

/** One section: a scrolling column that never gets uncomfortably wide. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Screen(
    title: String?,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val insets = LocalContentInsets.current
    val scroll = rememberScrollState()
    val returnToTop = LocalReturnToTop.current
    LaunchedEffect(returnToTop) { returnToTop.collect { scroll.animateScrollTo(0) } }
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberVisibleArea(insets)) {
        Column(
            modifier.fillMaxSize().verticalScroll(scroll).padding(insets).testTag("screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = CONTENT_WIDTH).fillMaxWidth().padding(horizontal = Space.page),
                verticalArrangement = Arrangement.spacedBy(Space.section),
            ) {
                if (title != null) ScreenTitle(title, onBack)
                content()
            }
        }
    }
}

/** Keeps whatever receives focus clear of the floating bar, which covers part of the content. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberVisibleArea(insets: PaddingValues): BringIntoViewSpec {
    val density = LocalDensity.current
    val top = with(density) { insets.calculateTopPadding().toPx() }
    val bottom = with(density) { insets.calculateBottomPadding().toPx() }
    return remember(top, bottom) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val missingAbove = offset - top
                val missingBelow = offset + size - (containerSize - bottom)
                return when {
                    missingAbove < 0f -> missingAbove
                    missingBelow > 0f -> minOf(missingBelow, missingAbove)
                    else -> 0f
                }
            }
        }
    }
}

/** The same place and size on every screen, whether or not there is a way back. */
@Composable
fun ScreenTitle(title: String, onBack: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth()) {
        // The arrow's own padding is larger than the page margin it should line up with.
        if (onBack != null) IconAction(AuralisIcons.Back, stringResource(R.string.back), onBack, Modifier.padding(bottom = 4.dp))
        Text(
            title,
            style = AuralisTheme.type.headline,
            color = AuralisTheme.colors.content,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = if (onBack == null) 18.dp else 0.dp).semantics { heading() },
        )
    }
}

/** A switch the accessory stores. */
@Composable
fun AccessorySwitch(setting: Setting<Boolean>, title: String, state: AccessoryState, actions: Actions, description: String? = null, isEnabled: Boolean = true) {
    val current = state.settings[setting]
    ConfirmationHaptics(current)
    SwitchRow(
        title = title,
        description = description,
        isOn = current.target == true,
        onChange = { actions.request(setting, it) },
        note = current.note(setting, state.isReady),
        isEnabled = isEnabled && state.isReady,
    )
}

/** Alternatives the accessory stores. */
@Composable
fun <T : Any> AccessoryChoice(
    setting: Setting<T>,
    title: String?,
    choices: List<Choice<T>>,
    state: AccessoryState,
    actions: Actions,
    description: String? = null,
) {
    val current = state.settings[setting]
    ConfirmationHaptics(current)
    ChoiceBlock(title, description, current.note(setting, state.isReady)) {
        ChoiceBar(choices, current.target, { actions.request(setting, it) }, isEnabled = state.isReady)
    }
}

/**
 * Title and explanation above a control that needs the full width.
 *
 * @param value shown opposite the title, for controls that do not show it themselves
 */
@Composable
fun ChoiceBlock(title: String?, description: String?, note: RowNote? = null, value: String? = null, control: @Composable () -> Unit) {
    val colors = AuralisTheme.colors
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.inset, vertical = 16.dp)) {
        if (title != null || description != null) {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(Space.line)) {
                if (title != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(title, style = AuralisTheme.type.bodyStrong, color = colors.content, modifier = Modifier.weight(1f))
                        if (value != null) Text(value, style = AuralisTheme.type.bodyStrong, color = colors.contentMuted)
                    }
                }
                if (description != null) Text(description, style = AuralisTheme.type.label, color = colors.contentMuted)
            }
        }
        control()
        NoteLine(note, Modifier.padding(top = 6.dp))
    }
}

/** A level the accessory stores. Follows the finger, but sends only where it comes to rest. */
@Composable
fun AccessorySlider(
    setting: Setting<Int>,
    title: String?,
    state: AccessoryState,
    actions: Actions,
    label: String,
    description: String? = null,
    range: IntRange = 0..100,
    step: Int = 5,
    valueText: @Composable (Int) -> String = { stringResource(R.string.percent, it) },
    ends: Pair<String, String>? = null,
) {
    val current = state.settings[setting]
    ConfirmationHaptics(current)
    val reported = current.target
    var draft by remember(reported) { mutableIntStateOf(reported ?: range.first) }
    val spoken = valueText(draft)
    ChoiceBlock(title, description, current.note(setting, state.isReady), value = if (reported == null) null else spoken) {
        LabelledSlider(draft, { draft = it }, { actions.request(setting, draft) }, label, range, step, spoken, ends, state.isReady && reported != null)
    }
}

@Composable
fun LabelledSlider(
    value: Int,
    onChange: (Int) -> Unit,
    onFinish: () -> Unit,
    label: String,
    range: IntRange,
    step: Int,
    spoken: String,
    ends: Pair<String, String>? = null,
    isEnabled: Boolean = true,
) {
    Column(Modifier.keepsSwipes()) {
        DotSlider(value, onChange, onFinish, label, range = range, step = step, valueText = { spoken }, isEnabled = isEnabled)
        if (ends != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(ends.first, style = AuralisTheme.type.caption, color = AuralisTheme.colors.contentMuted)
                Text(ends.second, style = AuralisTheme.type.caption, color = AuralisTheme.colors.contentMuted)
            }
        }
    }
}

/**
 * Horizontal drags that start here never change the section. For the surroundings of sliders, where
 * a finger that just missed the handle must not turn the page.
 */
private fun Modifier.keepsSwipes(): Modifier = pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume() } }

/** The accessory answers up to a second after the tap; the hand should notice without looking. */
@Composable
fun ConfirmationHaptics(state: SettingState<*>?) {
    val haptics = LocalHaptics.current
    var wasPending by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        if (wasPending) {
            when (state) {
                is SettingState.Confirmed -> haptics.play(Haptic.CONFIRM)
                is SettingState.Refused -> haptics.play(Haptic.REJECT)
                else -> Unit
            }
        }
        wasPending = state is SettingState.Pending
    }
}
