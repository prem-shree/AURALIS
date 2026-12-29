/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.ui

import app.auralis.bluetooth.compat.Outlook
import app.auralis.bluetooth.compat.PhoneInfo
import app.auralis.bluetooth.compat.Rival
import app.auralis.data.AppSettings
import app.auralis.engine.AccessoryState
import app.auralis.protocol.setting.Setting

/** Everything the sections can ask for. Keeps them free of Android and easy to test. */
interface Actions {
    fun <T : Any> request(setting: Setting<T>, value: T)
    fun change(transform: (AppSettings) -> AppSettings)

    fun connect()
    fun disconnect()
    fun retryLink()
    fun pauseLink()

    fun rename(name: String)
    fun forget()

    /** Opens the connection popup with the current state. */
    fun showPopup()

    fun startPractice()
    fun stopPractice()

    /** Things only Android itself can do; each opens a system screen or dialogue. */
    fun ask(request: SystemRequest)

    fun open(destination: Route)
}

enum class SystemRequest {
    BLUETOOTH_PERMISSION,
    PHONE_PERMISSION,
    NOTIFICATION_PERMISSION,
    TURN_ON_BLUETOOTH,
    BLUETOOTH_SETTINGS,
    APP_SETTINGS,
    COMPANION,
}

enum class Route { HOME, NOISE, CONTROLS, AUDIO, DEVICE, DIAGNOSTICS, PRACTICE, LICENSES, CHOOSE }

/** What the app is allowed to do and what kind of phone it runs on. Read again on every return. */
data class PhoneFacts(
    val info: PhoneInfo,
    val outlook: Outlook,
    val rivals: List<Rival> = emptyList(),
    /** Bluetooth access was granted. */
    val isPermitted: Boolean = true,
    /** Granted, and nothing else is in the way of scanning. */
    val canScan: Boolean = true,
    val canAnswerCalls: Boolean = false,
    val canNotify: Boolean = true,
    val supportsCompanion: Boolean = true,
    val isCompanion: Boolean = false,
) {
    /** Android 17 lets companion apps end the connection. */
    val canDisconnect: Boolean get() = info.sdk >= 37 && isCompanion

    val canBecomeCompanion: Boolean get() = supportsCompanion && !isCompanion
}

data class UiState(val accessory: AccessoryState, val settings: AppSettings, val phone: PhoneFacts)
