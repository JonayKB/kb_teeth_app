package com.jonaykb.kbteeth.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.cos
import kotlin.math.sin

/** Un punto sobre la esfera: un lavado (relleno) o un aviso pendiente (hueco). */
data class DialMark(val time: Long, val color: Color, val filled: Boolean)

private fun angleOf(millis: Long) = minuteOfDay(millis) / 1440f * 360f - 90f

/**
 * Esfera de 24 horas: las 00:00 arriba, el arco de sueño (de la hora de dormir a la alarma),
 * los lavados de hoy, los próximos avisos y la hora actual.
 */
@Composable
fun DayDial(
    now: Long,
    sleepFrom: Long,
    sleepTo: Long,
    marks: List<DialMark>,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = Kb.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = p.muted)
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }

    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.07f
            val r = size.minDimension / 2f - stroke
            val c = center
            fun point(angle: Float, radius: Float) = Offset(
                c.x + radius * cos(Math.toRadians(angle.toDouble())).toFloat(),
                c.y + radius * sin(Math.toRadians(angle.toDouble())).toFloat(),
            )
            val arcTopLeft = Offset(c.x - r, c.y - r)
            val arcSize = Size(2 * r, 2 * r)

            drawCircle(p.surfaceAlt, r, c, style = Stroke(stroke))

            val sleepSweep = ((sleepTo - sleepFrom) / 60_000f / 1440f * 360f).coerceIn(0f, 359f)
            drawArc(
                p.night.copy(alpha = if (p.isDark) 0.45f else 0.28f),
                angleOf(sleepFrom), sleepSweep * grow.value, false,
                arcTopLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )

            val tickOuter = r - stroke / 2f - 10f
            for (h in 0 until 24) {
                val a = h * 15f - 90f
                val len = if (h % 6 == 0) 22f else 9f
                drawLine(
                    p.muted.copy(alpha = if (h % 6 == 0) 0.7f else 0.35f),
                    point(a, tickOuter), point(a, tickOuter - len),
                    strokeWidth = if (h % 6 == 0) 4f else 3f, cap = StrokeCap.Round,
                )
            }
            listOf(0 to "00", 6 to "06", 12 to "12", 18 to "18").forEach { (h, label) ->
                val layout = measurer.measure(label, labelStyle)
                val pos = point(h * 15f - 90f, tickOuter - 50f)
                drawText(layout, topLeft = Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f))
            }

            val dot = stroke * 0.42f * grow.value
            marks.forEach { m ->
                val pos = point(angleOf(m.time), r)
                if (m.filled) {
                    drawCircle(m.color, dot, pos)
                } else {
                    drawCircle(p.surface, dot, pos)
                    drawCircle(m.color, dot, pos, style = Stroke(stroke * 0.16f))
                }
            }

            val nowPos = point(angleOf(now), r)
            drawCircle(p.ink, stroke * 0.26f, nowPos)
            drawCircle(p.surface, stroke * 0.11f, nowPos)
        }
        content()
    }
}
