/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import app.auralis.R
import app.auralis.device.automation.ModeCycle
import app.auralis.device.encounter.Encounter
import app.auralis.device.encounter.EncounterCause
import app.auralis.popup.CasePopupActivity
import app.auralis.ui.MainActivity

object AppNotifications {
    private const val CHANNEL_LINK = "link"
    private const val CHANNEL_BATTERY = "battery"
    private const val CHANNEL_CASE = "case"
    const val ID_LINK = 1
    private const val ID_BATTERY = 2
    private const val ID_CASE = 3
    private const val CASE_MILLIS = 20_000L

    fun createChannels(context: Context) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_LINK, context.getString(R.string.channel_link), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.channel_link_description)
                    setShowBadge(false)
                },
                NotificationChannel(CHANNEL_BATTERY, context.getString(R.string.channel_battery), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = context.getString(R.string.channel_battery_description)
                },
                NotificationChannel(CHANNEL_CASE, context.getString(R.string.channel_case), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = context.getString(R.string.channel_case_description)
                    setSound(null, null)
                    setShowBadge(false)
                },
            ),
        )
    }

    fun link(context: Context, glance: Glance): Notification {
        val levels = levels(context, glance)
        val mode = glance.mode?.let { context.getString(it.label) }
        val builder = NotificationCompat.Builder(context, CHANNEL_LINK)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(glance.name ?: context.getString(R.string.your_airpods))
            .setContentText(levels.ifEmpty { context.getString(R.string.glance_no_levels) })
            .setSubText(if (glance.isModeSettled) mode else null)
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (glance.isReady) {
            // Three actions fit. The current mode needs no button.
            ModeCycle.order.filter { it != glance.mode }.takeLast(3).forEach { mode ->
                builder.addAction(0, context.getString(mode.label), ModeReceiver.intent(context, mode))
            }
        }
        return builder.build()
    }

    private fun levels(context: Context, glance: Glance): String = listOfNotNull(
        glance.single?.let { context.getString(R.string.glance_single, it) },
        glance.left?.let { context.getString(R.string.glance_left, it) },
        glance.right?.let { context.getString(R.string.glance_right, it) },
        glance.case?.let { context.getString(R.string.glance_case, it) },
    ).joinToString("  ·  ")

    /** Stands in for the popup where Android does not let the app open one. */
    fun announceCase(context: Context, glance: Glance, encounter: Encounter) {
        val isLid = encounter.cause == EncounterCause.LID_OPENED
        val open = PendingIntent.getActivity(
            context,
            ID_CASE,
            CasePopupActivity.intent(context, encounter),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_CASE)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(glance.name ?: context.getString(R.string.your_airpods))
            .setContentText(levels(context, glance).ifEmpty { context.getString(R.string.popup_no_battery) })
            .setSubText(context.getString(if (isLid) R.string.popup_case_opened else R.string.popup_connected))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setTimeoutAfter(CASE_MILLIS)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        context.getSystemService<NotificationManager>()?.notify(ID_CASE, notification)
    }

    /** The popup is open after all, for instance because a slow phone took its time. */
    fun withdrawCase(context: Context) {
        context.getSystemService<NotificationManager>()?.cancel(ID_CASE)
    }

    fun warnAboutBattery(context: Context, percent: Int) {
        val notification = NotificationCompat.Builder(context, CHANNEL_BATTERY)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(context.getString(R.string.low_battery_title))
            .setContentText(context.getString(R.string.low_battery_text, percent))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        // Android drops it silently when the user did not allow notifications.
        context.getSystemService<NotificationManager>()?.notify(ID_BATTERY, notification)
    }

    fun clearBatteryWarning(context: Context) {
        context.getSystemService<NotificationManager>()?.cancel(ID_BATTERY)
    }

    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
