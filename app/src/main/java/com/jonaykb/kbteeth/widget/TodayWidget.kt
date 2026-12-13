package com.jonaykb.kbteeth.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.jonaykb.kbteeth.MainActivity
import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.data.Kind
import com.jonaykb.kbteeth.data.Store
import com.jonaykb.kbteeth.ui.DarkPalette
import com.jonaykb.kbteeth.ui.LightPalette
import com.jonaykb.kbteeth.ui.Palette
import com.jonaykb.kbteeth.ui.Stats
import com.jonaykb.kbteeth.ui.formatTime
import com.jonaykb.kbteeth.ui.isMorning
import com.jonaykb.kbteeth.ui.shortWhen
import com.jonaykb.kbteeth.ui.today

/**
 * Widget de pantalla de inicio con el mismo diseño que la app: anillo de mañana/noche con el
 * número de lavados en el centro, estado del día, próximo aviso y racha. Sigue el tema elegido.
 */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val v = views(context)
        ids.forEach { manager.updateAppWidget(it, v) }
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(context)
            ids.forEach { manager.updateAppWidget(it, v) }
        }

        private fun palette(context: Context, store: Store): Palette {
            val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (store.themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }
            return if (dark) DarkPalette else LightPalette
        }

        fun views(context: Context): RemoteViews {
            val store = Store(context)
            val p = palette(context, store)
            val stats = Stats(store.brushes())
            val todays = stats.byDay[today()].orEmpty()
            val morning = todays.firstOrNull { isMorning(it) }
            val night = todays.firstOrNull { !isMorning(it) }
            val next = Kind.entries.map { store.load(it).at }.filter { it != 0L }.minOrNull()
            val streak = stats.streak()

            return RemoteViews(context.packageName, R.layout.widget_today).apply {
                setInt(
                    R.id.widget_root, "setBackgroundResource",
                    if (p.isDark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light,
                )
                setImageViewBitmap(R.id.widget_ring, ring(context, p, todays.size, morning != null, night != null))

                setTextViewText(R.id.widget_eyebrow, "LAVADOS DE HOY")
                setTextColor(R.id.widget_eyebrow, p.muted.toArgb())

                setTextViewText(
                    R.id.widget_status,
                    when {
                        todays.size >= 2 -> "Día completo"
                        morning != null -> "Falta la noche"
                        night != null -> "Falta la mañana"
                        else -> "Faltan los dos"
                    },
                )
                setTextColor(R.id.widget_status, p.ink.toArgb())

                setTextViewText(
                    R.id.widget_slots,
                    "Mañana ${morning?.let { formatTime(it) } ?: "—"}   ·   Noche ${night?.let { formatTime(it) } ?: "—"}",
                )
                setTextColor(R.id.widget_slots, p.muted.toArgb())

                setTextViewText(R.id.widget_next, next?.let { "Próximo aviso ${shortWhen(it)}" } ?: "Sin avisos pendientes")
                setTextColor(R.id.widget_next, p.accent.toArgb())

                setTextViewText(R.id.widget_streak, if (streak > 0) "$streak" else "0")
                setTextColor(R.id.widget_streak, p.bg.toArgb())
                setInt(
                    R.id.widget_streak_box, "setBackgroundResource",
                    if (p.isDark) R.drawable.widget_pill_dark else R.drawable.widget_pill_light,
                )
                setTextColor(R.id.widget_streak_label, p.bg.toArgb())

                setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(
                        context, 0, Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
        }

        /** Anillo: mitad derecha = mañana, mitad izquierda = noche; en el centro, "1/2". */
        private fun ring(context: Context, p: Palette, count: Int, morning: Boolean, night: Boolean): Bitmap {
            val density = context.resources.displayMetrics.density
            val size = (76 * density).toInt()
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val stroke = size * 0.11f
            val rect = RectF(stroke / 2 + 1, stroke / 2 + 1, size - stroke / 2 - 1, size - stroke / 2 - 1)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            paint.color = p.surfaceAlt.toArgb()
            c.drawArc(rect, 0f, 360f, false, paint)
            if (morning) {
                paint.color = p.accent.toArgb()
                c.drawArc(rect, -84f, 168f, false, paint)
            }
            if (night) {
                paint.color = p.night.toArgb()
                c.drawArc(rect, 96f, 168f, false, paint)
            }

            val display = ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.DEFAULT_BOLD
            val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(display, Typeface.BOLD)
                textSize = size * 0.4f
                color = p.ink.toArgb()
            }
            val small = Paint(big).apply {
                textSize = size * 0.2f
                color = p.muted.toArgb()
            }
            val n = count.coerceAtMost(9).toString()
            val total = big.measureText(n) + small.measureText("/2")
            val x = (size - total) / 2f
            val y = size / 2f - (big.descent() + big.ascent()) / 2f
            c.drawText(n, x, y, big)
            c.drawText("/2", x + big.measureText(n), y, small)
            return bmp
        }
    }
}
