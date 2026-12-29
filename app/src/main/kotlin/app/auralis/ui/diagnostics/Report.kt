/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui.diagnostics

import app.auralis.device.battery.BatteryLevel
import app.auralis.device.diagnostics.LogEntry
import app.auralis.device.diagnostics.Redaction
import app.auralis.device.session.SessionStatistics
import app.auralis.protocol.setting.Setting
import app.auralis.ui.UiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * The text a user may hand to somebody else.
 *
 * It is English on purpose, since its readers are developers. It contains no name, address, serial
 * number or key: those are never logged, and this file only picks fields that hold none of them.
 */
object Report {
    private val time = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    fun compose(ui: UiState, statistics: SessionStatistics?, log: List<LogEntry>, version: String, zone: ZoneId = ZoneId.systemDefault()): String {
        val state = ui.accessory
        val phone = ui.phone
        val text = buildString {
            appendLine("Auralis diagnostic report")
            appendLine()
            appendLine("App: $version")
            appendLine("Phone: ${phone.info.manufacturer} ${phone.info.model}")
            appendLine("Android: ${phone.info.release} (API ${phone.info.sdk}), build ${phone.info.build}, security update ${phone.info.securityPatch}")
            appendLine("Outlook for the control channel: ${phone.outlook.name.lowercase()}")
            appendLine("Other AirPods apps: ${phone.rivals.joinToString { it.displayName }.ifEmpty { "none" }}")
            appendLine("Permissions: scan ${yes(phone.canScan)}, calls ${yes(phone.canAnswerCalls)}, notifications ${yes(phone.canNotify)}, companion ${yes(phone.isCompanion)}")
            appendLine()
            appendLine("Accessory: ${state.model?.displayName ?: "unknown model"} (${state.session?.information?.modelNumber ?: state.chosen?.modelNumber ?: "n/a"})")
            appendLine("Firmware: ${state.firmware ?: "n/a"}, build ${state.session?.information?.build ?: "n/a"}")
            appendLine("Link: ${state.link}")
            appendLine("Broadcasts: ${if (state.isNearby) "receiving" else "none"}")
            statistics?.let { appendLine("Messages: ${it.framesReceived} received, ${it.framesSent} sent, ${it.framesNotUnderstood} not understood") }
            appendLine("Battery: left ${level(state.battery.left)}, right ${level(state.battery.right)}, case ${level(state.battery.case)}")
            appendLine("Worn: ${state.wear?.let { "left ${it.left}, right ${it.right}" } ?: "n/a"}")
            state.session?.capabilities?.let { report ->
                appendLine("Capabilities${if (report.isComplete) "" else " (incomplete)"}: " + report.values.entries.joinToString { (id, value) -> "%02X=%d".format(id, value) })
            }
            appendLine()
            appendLine("Settings")
            Setting.all.forEach { setting -> state.settings[setting]?.let { appendLine("  $setting: $it") } }
            appendLine()
            appendLine("Features")
            state.features.all.forEach { appendLine("  ${it.feature}: ${it.support}, ${it.feasibility}") }
            appendLine()
            appendLine("Log (${log.size} entries, oldest first)")
            log.forEach { entry ->
                val at = time.format(Instant.ofEpochMilli(entry.at).atZone(zone))
                val repeats = if (entry.repeats > 0) " (repeated ${entry.repeats} times)" else ""
                appendLine("$at ${entry.category.label.padEnd(13)} ${entry.message}$repeats")
            }
        }
        return Redaction.scrub(text)
    }

    private fun yes(value: Boolean) = if (value) "yes" else "no"

    private fun level(level: BatteryLevel?): String =
        if (level == null) "n/a" else "${level.percent}%${if (level.isCurrent) "" else " (old)"} via ${level.source.name.lowercase()}"
}
