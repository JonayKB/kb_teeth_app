package com.jonaykb.kbteeth.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.jonaykb.kbteeth.MainActivity
import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.ui.Stats
import com.jonaykb.kbteeth.ui.shortWhen
import com.jonaykb.kbteeth.ui.today

/** Widget de pantalla de inicio: lavados de hoy, racha y próximo aviso. */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(context)
            ids.forEach { manager.updateAppWidget(it, v) }
        }

        private fun views(context: Context): RemoteViews {
            val store = Store(context)
            val stats = Stats(store.brushes())
            val count = stats.count(today())
            val next = Kind.entries.map { store.load(it).at }.filter { it != 0L }.minOrNull()
            val streak = stats.streak()

            return RemoteViews(context.packageName, R.layout.widget_today).apply {
                setTextViewText(R.id.widget_count, count.coerceAtMost(9).toString())
                setTextViewText(
                    R.id.widget_status,
                    when {
                        count >= 2 -> "Día completo"
                        count == 1 -> "Falta 1"
                        else -> "Faltan 2"
                    },
                )
                setTextViewText(R.id.widget_next, next?.let { "Aviso ${shortWhen(it)}" } ?: "Sin avisos")
                setTextViewText(R.id.widget_streak, if (streak > 0) "Racha $streak" else "")
                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, 0, Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }
    }
}
