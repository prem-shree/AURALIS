/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.auralis.R
import app.auralis.bluetooth.compat.Outlook
import app.auralis.designsystem.component.AuralisButton
import app.auralis.designsystem.component.ButtonKind
import app.auralis.designsystem.component.IconAction
import app.auralis.designsystem.component.Panel
import app.auralis.designsystem.component.RowDivider
import app.auralis.designsystem.component.SectionTitle
import app.auralis.designsystem.component.Tone
import app.auralis.designsystem.component.StatusLine
import app.auralis.designsystem.component.ValueRow
import app.auralis.designsystem.icon.AuralisIcons
import app.auralis.designsystem.theme.AuralisTheme
import app.auralis.device.diagnostics.JournalCategory
import app.auralis.device.diagnostics.LogEntry
import app.auralis.device.link.LinkState
import app.auralis.device.model.Feasibility
import app.auralis.device.model.FeatureStatus
import app.auralis.device.model.Support
import app.auralis.device.session.SessionStatistics
import app.auralis.ui.Actions
import app.auralis.ui.UiState
import app.auralis.ui.common.LocalContentInsets
import app.auralis.ui.common.label
import app.auralis.ui.common.linkSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ReportAction { COPY, SAVE, SHARE }

@Composable
fun DiagnosticsScreen(
    ui: UiState,
    statistics: SessionStatistics?,
    log: List<LogEntry>,
    actions: Actions,
    onReport: (ReportAction) -> Unit,
    onClearLog: () -> Unit,
    onBack: (() -> Unit)?,
) {
    var category by rememberSaveable { mutableStateOf<JournalCategory?>(null) }
    val shown = remember(log, category) { log.filter { category == null || it.category == category }.asReversed() }
    val insets = LocalContentInsets.current
    val direction = LocalLayoutDirection.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("diagnostics"),
        contentPadding = PaddingValues(
            start = insets.calculateLeftPadding(direction) + 16.dp,
            end = insets.calculateRightPadding(direction) + 16.dp,
            top = insets.calculateTopPadding(),
            bottom = insets.calculateBottomPadding(),
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        block { Heading(onBack) }
        block { ConnectionPanel(ui, statistics, actions) }
        block { AdvicePanel(ui) }
        block { PhonePanel(ui) }
        block { CapabilityPanel(ui.accessory.features.all) }
        block { LogHeader(category, { category = it }, onReport, onClearLog) }
        if (shown.isEmpty()) {
            block { Text(stringResource(R.string.log_empty), style = AuralisTheme.type.body, color = AuralisTheme.colors.contentMuted, modifier = Modifier.padding(horizontal = 4.dp)) }
        }
        items(shown, key = LogEntry::id) { LogLine(it, Modifier.widthIn(max = MAX_WIDTH)) }
    }
}

private val MAX_WIDTH = 640.dp

private fun LazyListScope.block(content: @Composable () -> Unit) = item {
    Column(Modifier.widthIn(max = MAX_WIDTH).fillMaxWidth().padding(bottom = 26.dp)) { content() }
}

@Composable
private fun Heading(onBack: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconAction(AuralisIcons.Back, stringResource(R.string.back), onBack)
    }
    Text(
        stringResource(R.string.section_diagnostics),
        style = AuralisTheme.type.headline,
        color = AuralisTheme.colors.content,
        modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
    )
}

@Composable
private fun ConnectionPanel(ui: UiState, statistics: SessionStatistics?, actions: Actions) {
    val state = ui.accessory
    val summary = state.linkSummary
    Panel(title = stringResource(R.string.diag_connection)) {
        ValueRow(stringResource(R.string.diag_audio), stringResource(if (state.isConnected) R.string.diag_audio_yes else R.string.diag_audio_no))
        RowDivider()
        ValueRow(stringResource(R.string.diag_link), value = null, description = stringResource(summary.text))
        failureOf(state.link)?.let { StatusLine(it, Tone.PROBLEM, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 14.dp)) }
        if (statistics != null) {
            RowDivider()
            ValueRow(
                stringResource(R.string.diag_frames),
                value = null,
                description = stringResource(R.string.diag_frames_value, statistics.framesReceived, statistics.framesSent, statistics.framesNotUnderstood),
            )
        }
        RowDivider()
        ValueRow(stringResource(R.string.diag_broadcast), stringResource(if (state.isNearby) R.string.diag_broadcast_yes else R.string.diag_broadcast_no))
        if (state.link is LinkState.Blocked || state.link is LinkState.Retrying) {
            AuralisButton(
                stringResource(R.string.action_retry),
                actions::retryLink,
                kind = ButtonKind.SECONDARY,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp, top = 4.dp),
            )
        }
    }
}

/** The technical reason, for people who search for it. */
private fun failureOf(link: LinkState): String? = when (link) {
    is LinkState.Blocked -> link.failure.name
    is LinkState.Retrying -> "${link.failure.name} (${link.attempt})"
    else -> null
}

@Composable
private fun AdvicePanel(ui: UiState) {
    val advice = Troubleshooter.advise(ui)
    Panel(title = stringResource(R.string.help_title)) {
        if (advice.isEmpty()) ValueRow(stringResource(R.string.help_none), value = null, icon = AuralisIcons.Check)
        advice.forEachIndexed { index, item ->
            if (index > 0) RowDivider()
            Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("${index + 1}", style = AuralisTheme.type.bodyStrong, color = AuralisTheme.colors.accentText)
                Text(
                    if (item.argument == null) stringResource(item.text) else stringResource(item.text, item.argument),
                    style = AuralisTheme.type.body,
                    color = AuralisTheme.colors.content,
                )
            }
        }
    }
}

@Composable
private fun PhonePanel(ui: UiState) {
    val phone = ui.phone
    Panel(title = stringResource(R.string.diag_phone)) {
        ValueRow(
            "${phone.info.manufacturer.replaceFirstChar(Char::uppercase)} ${phone.info.model}",
            value = null,
            description = stringResource(R.string.diag_android, phone.info.release, phone.info.sdk),
            icon = AuralisIcons.Info,
        )
        Text(
            when (phone.outlook) {
                Outlook.PROVEN -> stringResource(R.string.outlook_proven)
                Outlook.EXPECTED -> stringResource(R.string.outlook_expected)
                Outlook.UNCERTAIN -> stringResource(R.string.outlook_uncertain)
                Outlook.UNLIKELY -> stringResource(R.string.outlook_unlikely, phone.info.release)
            },
            style = AuralisTheme.type.body,
            color = AuralisTheme.colors.contentMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        )
        RowDivider()
        ValueRow(stringResource(R.string.diag_build), value = null, description = phone.info.build)
        RowDivider()
        ValueRow(stringResource(R.string.diag_patch), phone.info.securityPatch)
        RowDivider()
        ValueRow(stringResource(R.string.diag_rivals), phone.rivals.joinToString { it.displayName }.ifEmpty { stringResource(R.string.diag_rivals_none) })
    }
}

@Composable
private fun CapabilityPanel(features: List<FeatureStatus>) {
    val colors = AuralisTheme.colors
    Panel(title = stringResource(R.string.capabilities_title)) {
        Text(
            stringResource(R.string.capabilities_text),
            style = AuralisTheme.type.label,
            color = colors.contentMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp),
        )
        val (present, absent) = features.partition { it.support != Support.ABSENT }
        val groups = Feasibility.entries.map { stringResource(it.label) to present.filter { status -> status.feasibility == it } } +
            (stringResource(Support.ABSENT.label) to absent)
        groups.filter { it.second.isNotEmpty() }.forEach { (title, members) ->
            Text(
                title,
                style = AuralisTheme.type.label,
                color = colors.accentText,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
            )
            members.forEach { status ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp)) {
                    Text(stringResource(status.feature.label), style = AuralisTheme.type.body, color = colors.content)
                    if (status.support != Support.ABSENT) {
                        Text(stringResource(status.support.label), style = AuralisTheme.type.caption, color = colors.contentMuted)
                    }
                }
            }
        }
        Column(Modifier.padding(bottom = 12.dp)) {}
    }
}

// Log

@Composable
private fun LogHeader(selected: JournalCategory?, onSelect: (JournalCategory?) -> Unit, onReport: (ReportAction) -> Unit, onClear: () -> Unit) {
    SectionTitle(stringResource(R.string.log_title))
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.log_text), style = AuralisTheme.type.body, color = AuralisTheme.colors.contentMuted, modifier = Modifier.padding(horizontal = 4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AuralisButton(stringResource(R.string.log_share), { onReport(ReportAction.SHARE) }, icon = AuralisIcons.Share)
            AuralisButton(stringResource(R.string.log_copy), { onReport(ReportAction.COPY) }, kind = ButtonKind.SECONDARY, icon = AuralisIcons.Copy)
            AuralisButton(stringResource(R.string.log_save), { onReport(ReportAction.SAVE) }, kind = ButtonKind.SECONDARY)
            AuralisButton(stringResource(R.string.log_clear), onClear, kind = ButtonKind.SECONDARY, icon = AuralisIcons.Delete)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(stringResource(R.string.log_all), selected == null) { onSelect(null) }
            JournalCategory.entries.forEach { FilterChip(it.label, selected == it) { onSelect(it) } }
        }
    }
}

@Composable
private fun FilterChip(text: String, isSelected: Boolean, onClick: () -> Unit) {
    val colors = AuralisTheme.colors
    Text(
        text,
        style = AuralisTheme.type.label,
        color = if (isSelected) colors.content else colors.contentMuted,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isSelected) colors.accentSoft else colors.surface)
            .border(1.dp, if (isSelected) colors.accent else colors.hairline, CircleShape)
            .selectable(isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
    )
}

private val clockFormat = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

@Composable
private fun LogLine(entry: LogEntry, modifier: Modifier) {
    val colors = AuralisTheme.colors
    val time = remember(entry.at) { clockFormat.format(Instant.ofEpochMilli(entry.at).atZone(ZoneId.systemDefault())) }
    val isProblem = entry.category == JournalCategory.ERROR || entry.category == JournalCategory.COMPATIBILITY
    Column(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(time, style = AuralisTheme.type.caption.copy(fontFamily = FontFamily.Monospace), color = colors.contentMuted)
            Text(entry.category.label, style = AuralisTheme.type.caption, color = if (isProblem) colors.danger else colors.accentText)
            if (entry.repeats > 0) Text(stringResource(R.string.log_repeats, entry.repeats + 1), style = AuralisTheme.type.caption, color = colors.contentMuted)
        }
        SelectionContainer {
            Text(entry.message, style = AuralisTheme.type.caption.copy(fontFamily = FontFamily.Monospace), color = colors.content)
        }
    }
}
