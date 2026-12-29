/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.device.diagnostics

enum class JournalCategory(val label: String) {
    SCAN("Scan"),
    LINK("Link"),
    SOCKET("Socket"),
    RECEIVED("Received"),
    SENT("Sent"),
    STATE("State"),
    COMMAND("Command"),
    COMPATIBILITY("Compatibility"),
    AUTOMATION("Automation"),
    ERROR("Error"),
}

/**
 * Where components report what they do.
 *
 * Privacy rule for every caller: no Bluetooth addresses, serial numbers, keys, device names or raw
 * payloads that could contain them. Filtering happens here, at the source, so nothing sensitive
 * exists in the log that an export would have to remove again.
 */
fun interface Journal {
    fun record(category: JournalCategory, message: String)

    companion object {
        val None = Journal { _, _ -> }
    }
}
