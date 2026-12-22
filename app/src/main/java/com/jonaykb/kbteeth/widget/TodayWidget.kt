package com.jonaykb.kbteeth.widget

import com.jonaykb.kbteeth.str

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
import com.jonaykb.kbteeth.reminders.BrushChange
import com.jonaykb.kbteeth.update.Updater
import com.jonaykb.kbteeth.ui.DarkPalette
import com.jonaykb.kbteeth.ui.LightPalette
import com.jonaykb.kbteeth.ui.Palette
import com.jonaykb.kbteeth.ui.Stats
import com.jonaykb.kbteeth.ui.formatTime
import com.jonaykb.kbteeth.ui.slotOf
import com.jonaykb.kbteeth.ui.colorOf
import com.jonaykb.kbteeth.ui.shortWhen
import com.jonaykb.kbteeth.ui.today
import java.time.LocalDate

/** Tamaños de widget disponibles en el selector de widgets. */
enum class WidgetSize { SMALL, MEDIUM, LARGE, BAR, TOWER }

/**
 * Widgets de pantalla de inicio con el diseño de la app (sigue el tema elegido):
 * - Pequeño (2×2): anillo con un tramo por momento del día, "1/2" y el estado.
 * - Mediano (4×1): anillo, estado, horas, próximo aviso y racha.
 * - Grande (4×2): lo del mediano más la última semana.
 * - Barra (4×1): anillo, estado, próximo aviso y racha en una fila.
 * - Columna (1×4): anillo, hora de mañana y de noche, próximo aviso y racha.
 */
abstract class KbWidget(private val widgetSize: WidgetSize) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val v = views(context, widgetSize)
        ids.forEach { manager.updateAppWidget(it, v) }
    }
}

class SmallWidget : KbWidget(WidgetSize.SMALL)

/** Mediano. Mantiene el nombre original para no romper los widgets ya puestos. */
class TodayWidget : KbWidget(WidgetSize.MEDIUM) {
    companion object {
        /** Actualiza todos los widgets de la app, de cualquier tamaño. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            listOf(
                SmallWidget::class.java to WidgetSize.SMALL,
                TodayWidget::class.java to WidgetSize.MEDIUM,
                LargeWidget::class.java to WidgetSize.LARGE,
                BarWidget::class.java to WidgetSize.BAR,
                TowerWidget::class.java to WidgetSize.TOWER,
            ).forEach { (cls, size) ->
                val ids = manager.getAppWidgetIds(ComponentName(context, cls))
                if (ids.isNotEmpty()) {
                    val v = views(context, size)
                    ids.forEach { manager.updateAppWidget(it, v) }
                }
            }
        }
    }
}

class LargeWidget : KbWidget(WidgetSize.LARGE)

class BarWidget : KbWidget(WidgetSize.BAR)

class TowerWidget : KbWidget(WidgetSize.TOWER)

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

fun views(context: Context, size: WidgetSize): RemoteViews {
    val store = Store(context)
    val p = palette(context, store)
    val goal = store.dailyGoal
    val active = store.activeKinds()
    val stats = Stats.of(store)
    val todays = stats.byDay[today()].orEmpty()
    val done = active.associateWith { k -> todays.firstOrNull { slotOf(it, goal) == k } }
    val next = active.map { store.load(it).at }.filter { it != 0L }.minOrNull()
    val streak = stats.streak()
    val layout = when (size) {
        WidgetSize.SMALL -> R.layout.widget_small
        WidgetSize.MEDIUM -> R.layout.widget_today
        WidgetSize.LARGE -> R.layout.widget_large
        WidgetSize.BAR -> R.layout.widget_bar
        WidgetSize.TOWER -> R.layout.widget_tower
    }
    val missing = active.filter { done[it] == null }
    val status = when {
        todays.size >= goal || missing.isEmpty() -> str(R.string.score_day)
        missing.size == 1 -> when (missing[0]) { Kind.MORNING -> str(R.string.widget_missing_morning); Kind.MIDDAY -> str(R.string.widget_missing_midday); Kind.NIGHT -> str(R.string.widget_missing_night) }
        missing.size == 2 && goal == 2 -> str(R.string.widget_missing_both)
        else -> str(R.string.widget_missing_n, missing.size)
    }

    // Avisos que pasan por delante del próximo recordatorio: cepillo gastado y versión nueva.
    val notice: Pair<String, Int>? = when {
        BrushChange.isDue(store) -> str(R.string.home_brush_due) to p.noon.toArgb()
        Updater.pending(store) -> str(R.string.widget_new_version, store.updateName) to p.accent.toArgb()
        else -> null
    }

    return RemoteViews(context.packageName, layout).apply {
        setInt(
            R.id.widget_root, "setBackgroundResource",
            if (p.isDark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light,
        )
        setImageViewBitmap(
            R.id.widget_ring,
            ring(context, p, todays.size, goal, active.map { p.colorOf(it) to (done[it] != null) }, when (size) { WidgetSize.SMALL -> 96; WidgetSize.BAR -> 48; WidgetSize.TOWER -> 64; else -> 76 }),
        )
        if (size == WidgetSize.TOWER) {
            fun slot(id: Int, labelId: Int, text: String?, color: Int) {
                setTextViewText(id, text ?: "—")
                setTextColor(id, if (text != null) color else p.muted.toArgb())
                setTextColor(labelId, p.muted.toArgb())
            }
            listOf(
                Triple(Kind.MORNING, R.id.widget_morning, R.id.widget_morning_label),
                Triple(Kind.MIDDAY, R.id.widget_midday, R.id.widget_midday_label),
                Triple(Kind.NIGHT, R.id.widget_night, R.id.widget_night_label),
            ).forEach { (k, id, labelId) ->
                val visible = if (k in active) android.view.View.VISIBLE else android.view.View.GONE
                setViewVisibility(id, visible)
                setViewVisibility(labelId, visible)
                slot(id, labelId, done[k]?.let { formatTime(it) }, p.colorOf(k).toArgb())
            }
            if (notice != null) {
                val brush = BrushChange.isDue(store)
                setTextViewText(R.id.widget_alert_label, if (brush) str(R.string.widget_brush) else str(R.string.widget_version))
                setTextViewText(R.id.widget_alert, if (brush) str(R.string.widget_change) else str(R.string.widget_new))
                setTextColor(R.id.widget_alert, notice.second)
                setTextColor(R.id.widget_alert_label, p.muted.toArgb())
            } else {
                setTextViewText(R.id.widget_alert_label, str(R.string.widget_notice))
                slot(R.id.widget_alert, R.id.widget_alert_label, next?.let { formatTime(it) }, p.ink.toArgb())
            }
            setTextViewText(R.id.widget_streak, "$streak")
            setTextColor(R.id.widget_streak, p.ink.toArgb())
            setTextColor(R.id.widget_streak_label, p.muted.toArgb())
        } else {
            setTextViewText(R.id.widget_status, status)
            setTextColor(R.id.widget_status, p.ink.toArgb())
            setTextViewText(R.id.widget_next, notice?.first ?: next?.let { str(R.string.widget_next_short, shortWhen(it)) } ?: str(R.string.widget_none))
            setTextColor(R.id.widget_next, notice?.second ?: p.accent.toArgb())
        }
        if (size == WidgetSize.BAR) {
            setTextViewText(R.id.widget_streak, "$streak")
            setTextColor(R.id.widget_streak, p.ink.toArgb())
            setTextColor(R.id.widget_streak_label, p.muted.toArgb())
        }

        if (size == WidgetSize.MEDIUM || size == WidgetSize.LARGE) {
            setTextViewText(R.id.widget_eyebrow, str(R.string.widget_today))
            setTextColor(R.id.widget_eyebrow, p.muted.toArgb())
            setTextViewText(
                R.id.widget_slots,
                active.joinToString(if (active.size > 2) "  ·  " else "   ·   ") { k ->
                    val label = if (active.size > 2) k.label.take(3) + "." else k.label
                    "$label ${done[k]?.let { formatTime(it) } ?: "—"}"
                },
            )
            setTextColor(R.id.widget_slots, p.muted.toArgb())
            setTextViewText(R.id.widget_next, notice?.first ?: next?.let { str(R.string.widget_next, shortWhen(it)) } ?: str(R.string.widget_none))
            setTextViewText(R.id.widget_streak, "$streak")
            setTextColor(R.id.widget_streak, p.bg.toArgb())
            setTextColor(R.id.widget_streak_label, p.bg.toArgb())
            setInt(
                R.id.widget_streak_box, "setBackgroundResource",
                if (p.isDark) R.drawable.widget_pill_dark else R.drawable.widget_pill_light,
            )
        }
        if (size == WidgetSize.LARGE) {
            setImageViewBitmap(R.id.widget_week, week(context, p, stats))
            setTextViewText(R.id.widget_week_label, str(R.string.widget_week, stats.completeLast(7)))
            setTextColor(R.id.widget_week_label, p.muted.toArgb())
        }

        setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
    }
}

private fun displayFont(context: Context): Typeface =
    Typeface.create(ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.DEFAULT, Typeface.BOLD)

/** Anillo con un tramo por momento del día (en sentido horario desde arriba); en el centro, "1/2". */
private fun ring(context: Context, p: Palette, count: Int, goal: Int, parts: List<Pair<androidx.compose.ui.graphics.Color, Boolean>>, dp: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    val size = (dp * density).toInt()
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
    val sweep = 360f / parts.size
    val gap = if (parts.size > 1) 12f else 0f
    parts.forEachIndexed { i, (color, filled) ->
        if (!filled) return@forEachIndexed
        paint.color = color.toArgb()
        c.drawArc(rect, -90f + i * sweep + gap / 2f, sweep - gap, false, paint)
    }
    val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayFont(context)
        textSize = size * 0.4f
        color = p.ink.toArgb()
    }
    val small = Paint(big).apply {
        textSize = size * 0.2f
        color = p.muted.toArgb()
    }
    val n = count.coerceAtMost(9).toString()
    val total = big.measureText(n) + small.measureText("/$goal")
    val x = (size - total) / 2f
    val y = size / 2f - (big.descent() + big.ascent()) / 2f
    c.drawText(n, x, y, big)
    c.drawText("/$goal", x + big.measureText(n), y, small)
    return bmp
}

/** Última semana como en el calendario de la app: letra del día y casilla según los lavados. */
private fun week(context: Context, p: Palette, stats: Stats): Bitmap {
    val density = context.resources.displayMetrics.density
    val w = (300 * density).toInt()
    val h = (58 * density).toInt()
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val gap = 6 * density
    val pad = 2 * density
    val cell = (w - pad * 2 - gap * 6) / 7f
    val box = minOf(cell, h - 18 * density)
    val letters = str(R.string.weekday_initials).split(',')
    val today = today()
    val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10 * density
        color = p.muted.toArgb()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(ResourcesCompat.getFont(context, R.font.manrope) ?: Typeface.DEFAULT, Typeface.BOLD)
    }
    val num = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12 * density
        textAlign = Paint.Align.CENTER
        typeface = displayFont(context)
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
        color = p.ink.toArgb()
    }
    for (i in 0 until 7) {
        val day: LocalDate = today.minusDays((6 - i).toLong())
        val cx = pad + i * (cell + gap) + cell / 2f
        c.drawText(letters[day.dayOfWeek.value - 1], cx, 11 * density, label)
        val n = stats.count(day)
        fill.color = when {
            n >= stats.goal -> p.accent.toArgb()
            n >= 1 -> p.accent.copy(alpha = 0.35f).toArgb()
            else -> p.surfaceAlt.toArgb()
        }
        val top = 16 * density
        val r = RectF(cx - box / 2f, top, cx + box / 2f, top + box)
        c.drawRoundRect(r, 9 * density, 9 * density, fill)
        if (day == today) c.drawRoundRect(r, 9 * density, 9 * density, outline)
        num.color = if (n >= stats.goal) p.onAccent.toArgb() else p.ink.copy(alpha = 0.75f).toArgb()
        c.drawText(day.dayOfMonth.toString(), cx, r.centerY() - (num.descent() + num.ascent()) / 2f, num)
    }
    return bmp
}
