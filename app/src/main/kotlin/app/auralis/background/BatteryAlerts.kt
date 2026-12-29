/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.content.Context
import app.auralis.device.battery.BatteryStatus

/** Warns once at 20 % and once more at 10 %, and starts over after charging. */
class BatteryAlerts(
    private val warn: (percent: Int) -> Unit,
    private val clear: () -> Unit,
) {
    constructor(context: Context) : this(
        warn = { AppNotifications.warnAboutBattery(context, it) },
        clear = { AppNotifications.clearBatteryWarning(context) },
    )

    private var warnedAt: Int? = null

    fun onBattery(battery: BatteryStatus, isEnabled: Boolean) {
        val lowest = listOfNotNull(battery.left, battery.right, battery.single)
            .filter { it.isCurrent && !it.isCharging }
            .minOfOrNull { it.percent } ?: return
        if (lowest > RECOVERED) {
            if (warnedAt != null) clear()
            warnedAt = null
            return
        }
        val threshold = THRESHOLDS.lastOrNull { lowest <= it } ?: return
        if (warnedAt.let { it != null && it <= threshold }) return
        warnedAt = threshold
        if (isEnabled) warn(lowest)
    }

    private companion object {
        val THRESHOLDS = listOf(20, 10)

        /** Above the first threshold, so that a level swinging around 20 % does not warn repeatedly. */
        const val RECOVERED = 30
    }
}
