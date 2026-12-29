/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.diagnostics

import app.auralis.device.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** @property repeats how many identical events directly followed this one */
data class LogEntry(
    val id: Long,
    val at: Long,
    val category: JournalCategory,
    val message: String,
    val repeats: Int = 0,
)

/**
 * In-memory ring buffer behind the diagnostics screen. It is never written to storage; the only way
 * out of the app is an export the user starts.
 */
class EventLog(private val clock: Clock, private val capacity: Int = 1_500) : Journal {
    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())

    /** Oldest first. */
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    override fun record(category: JournalCategory, message: String) {
        val clean = Redaction.scrub(message)
        val now = clock.now()
        _entries.update { current ->
            val last = current.lastOrNull()
            if (last != null && last.category == category && last.message == clean) {
                current.dropLast(1) + last.copy(at = now, repeats = last.repeats + 1)
            } else {
                val next = LogEntry(id = (last?.id ?: 0) + 1, at = now, category = category, message = clean)
                (if (current.size >= capacity) current.drop(current.size - capacity + 1) else current) + next
            }
        }
    }

    fun clear() = _entries.update { emptyList() }
}

/** Second line of defence in case a message is built from something we did not write ourselves. */
object Redaction {
    private val address = Regex("(?i)\\b(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}\\b")
    private val longHex = Regex("(?i)\\b(?:[0-9a-f]{2} ?){16,}\\b")

    fun scrub(text: String): String = text
        .replace(address, "[address]")
        .replace(longHex, "[bytes]")
}
