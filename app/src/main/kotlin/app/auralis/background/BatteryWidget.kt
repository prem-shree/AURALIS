/*
 * Auralis - companion app for AirPods on Android
 * SPDX-License-Identifier: GPL-3.0-only
 */
package app.auralis.background

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import app.auralis.R
import app.auralis.graph
import app.auralis.protocol.setting.ListeningMode

/** Home screen widget: levels and listening mode. */
class BatteryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, render(context, Glance(context.graph.engine.state.value)))
    }

    companion object {
        fun update(context: Context, glance: Glance) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, BatteryWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, render(context, glance))
        }

        private val modeButtons = listOf(
            R.id.mode_transparency to ListeningMode.TRANSPARENCY,
            R.id.mode_adaptive to ListeningMode.ADAPTIVE,
            R.id.mode_cancellation to ListeningMode.NOISE_CANCELLATION,
        )

        fun render(context: Context, glance: Glance): RemoteViews = RemoteViews(context.packageName, R.layout.widget_battery).apply {
            fun level(percent: Int?) = percent?.let { context.getString(R.string.percent, it) } ?: context.getString(R.string.unknown_level)
            setTextViewText(R.id.name, glance.name ?: context.getString(R.string.app_name))
            setTextViewText(
                R.id.status,
                when {
                    !glance.isConnected -> context.getString(R.string.tile_not_connected)
                    !glance.isReady || glance.mode == null -> context.getString(R.string.status_connected)
                    glance.isModeSettled -> context.getString(glance.mode.label)
                    else -> context.getString(R.string.tile_changing)
                },
            )
            setTextViewText(R.id.level_left, level(glance.left ?: glance.single))
            setTextViewText(R.id.level_right, level(glance.right))
            setTextViewText(R.id.level_case, level(glance.case))
            setViewVisibility(R.id.modes, if (glance.isReady) View.VISIBLE else View.GONE)
            for ((view, mode) in modeButtons) {
                val isCurrent = glance.mode == mode && glance.isModeSettled
                setInt(view, "setBackgroundResource", if (isCurrent) R.drawable.widget_button_active else R.drawable.widget_button)
                setTextColor(view, context.getColor(if (isCurrent) R.color.widget_on_accent else R.color.widget_content))
                setOnClickPendingIntent(view, ModeReceiver.intent(context, mode))
            }
            setOnClickPendingIntent(android.R.id.background, AppNotifications.openApp(context))
        }
    }
}
