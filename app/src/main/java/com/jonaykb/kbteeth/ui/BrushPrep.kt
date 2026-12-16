package com.jonaykb.kbteeth.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.sin

private fun clamp01(x: Float) = x.coerceIn(0f, 1f)
private fun ease(x: Float): Float = clamp01(x).let { it * it * (3f - 2f * it) }
private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

/**
 * Animación de la preparación: el cepillo sale del vaso y se pone en horizontal, llega el tubo
 * y deja una tira de pasta a lo largo de las cerdas, y se va.
 * @param progress de 0 a 1 a lo largo de [PREP_MS]; lo lleva el temporizador, así que se para al pausar.
 */
@Composable
fun BrushPrep(progress: Float, modifier: Modifier = Modifier) {
    val p = Kb.colors
    val paste = if (p.isDark) Color(0xFFEFF3F5) else Color.White
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val unit = minOf(w / 1.6f, h)
        val t = clamp01(progress)

        // Medidas del cepillo (horizontal, cabezal a la derecha, cerdas hacia arriba).
        val len = unit * 0.9f
        val head = len * 0.26f
        val handle = unit * 0.07f

        // 1. Coger el cepillo: sale del vaso, donde está apoyado inclinado, y gira hasta quedar horizontal.
        val a = ease(t / 0.3f)
        val cup = Offset(w * 0.5f - unit * 0.5f, h * 0.92f)
        val rest = Offset(w * 0.5f, h * 0.68f)
        val lean = -55f
        val leanRad = Math.toRadians(lean.toDouble())
        // En el vaso, el extremo del mango queda justo encima del fondo.
        val inCup = Offset(
            cup.x + (len / 2f) * kotlin.math.cos(leanRad).toFloat(),
            cup.y - unit * 0.04f + (len / 2f) * sin(leanRad).toFloat(),
        )
        val brushCenter = Offset(
            lerp(inCup.x, rest.x, a),
            lerp(inCup.y, rest.y, a) - sin(a * PI).toFloat() * h * 0.1f,
        )
        val angle = lerp(lean, 0f, a)

        // Zona de las cerdas, en coordenadas de pantalla cuando el cepillo ya está horizontal.
        val bristleTop = rest.y - handle * 0.5f - unit * 0.1f
        val headStart = rest.x + len / 2f - head
        val headEnd = rest.x + len / 2f - unit * 0.02f

        // 3. Pasta: crece de un extremo al otro del cabezal mientras pasa el tubo.
        val c = clamp01((t - 0.45f) / 0.35f)
        val pasteX = lerp(headStart, headEnd, c)

        rotate(angle, brushCenter) {
            translate(brushCenter.x - rest.x, brushCenter.y - rest.y) {
                drawBrush(rest, len, head, handle, unit, p.accent, p.ink, p.surfaceAlt)
                if (c > 0f) drawPaste(headStart, pasteX, bristleTop, unit, paste, p.accent, p.muted)
            }
        }

        // El vaso va delante, así el cepillo parece salir de dentro.
        if (a < 1f) drawCup(cup, unit, p.surfaceAlt, p.muted.copy(alpha = 0.5f), alpha = 1f - a)

        // 2. Llega el tubo; 4. y se va cuando la pasta está puesta.
        val b = ease((t - 0.25f) / 0.2f)
        val d = ease((t - 0.82f) / 0.15f)
        if (b > 0f && d < 1f) {
            val nozzle = Offset(pasteX, bristleTop - unit * 0.07f)
            val far = Offset(w + unit * 0.5f, -unit * 0.4f)
            // Al llegar va al principio del cabezal; luego sigue a la punta de la pasta.
            val arriveX = if (c == 0f) lerp(far.x, headStart, b) else nozzle.x
            val pos = Offset(lerp(arriveX, far.x, d), lerp(lerp(far.y, nozzle.y, b), far.y, d))
            val squeeze = if (c in 0.001f..0.999f) 1f - 0.08f * (0.5f + 0.5f * sin(t * 60f)) else 1f
            drawTube(pos, unit, squeeze, p.ink, p.warn, p.bg)
        }
    }
}

/** Cepillo horizontal centrado en [center]: mango, cuello y cabezal con penachos de cerdas. */
private fun DrawScope.drawBrush(
    center: Offset, len: Float, head: Float, handle: Float, unit: Float,
    body: Color, ink: Color, bristle: Color,
) {
    val left = center.x - len / 2f
    val right = center.x + len / 2f
    // Mango
    drawRoundRect(
        body, Offset(left, center.y - handle / 2f), Size(len - head * 0.9f, handle),
        CornerRadius(handle / 2f),
    )
    // Agarre
    drawRoundRect(
        Color.White.copy(alpha = 0.28f), Offset(left + len * 0.08f, center.y - handle * 0.22f),
        Size(len * 0.3f, handle * 0.44f), CornerRadius(handle * 0.22f),
    )
    // Cabezal
    val headH = handle * 0.8f
    drawRoundRect(
        body, Offset(right - head, center.y - headH / 2f), Size(head, headH), CornerRadius(headH / 2f),
    )
    // Penachos de cerdas
    val tufts = 7
    val gap = (head - unit * 0.04f) / tufts
    val tuftH = unit * 0.1f
    for (k in 0 until tufts) {
        val x = right - head + unit * 0.02f + gap * k
        drawRoundRect(
            bristle, Offset(x + gap * 0.12f, center.y - headH / 2f - tuftH), Size(gap * 0.76f, tuftH + headH * 0.3f),
            CornerRadius(gap * 0.3f),
        )
        drawLine(
            ink.copy(alpha = 0.12f), Offset(x + gap * 0.5f, center.y - headH / 2f - tuftH + gap * 0.3f),
            Offset(x + gap * 0.5f, center.y - headH / 2f), strokeWidth = 1.5f,
        )
    }
}

/** Tira de pasta ondulada encima de las cerdas, de [from] a [to], con una raya del color de acento. */
private fun DrawScope.drawPaste(from: Float, to: Float, top: Float, unit: Float, fill: Color, stripe: Color, edge: Color) {
    val r = unit * 0.045f
    val n = ((to - from) / (r * 0.5f)).toInt().coerceAtLeast(1)
    val y0 = top - r * 0.7f
    fun yAt(x: Float) = y0 - sin(((x - from) / (r * 2.6f)).toDouble() * PI).toFloat() * r * 0.35f
    for (k in 0..n) {
        val x = from + (to - from) * k / n
        drawCircle(edge.copy(alpha = 0.25f), r + 1.5f, Offset(x, yAt(x)))
    }
    for (k in 0..n) {
        val x = from + (to - from) * k / n
        drawCircle(fill, r, Offset(x, yAt(x)))
    }
    if (to - from > r) {
        val path = Path()
        for (k in 0..n) {
            val x = from + (to - from) * k / n
            val y = yAt(x) - r * 0.35f
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, stripe, style = Stroke(r * 0.35f, cap = StrokeCap.Round))
    }
}

/** Tubo de pasta inclinado con la boquilla en [nozzle], apuntando hacia abajo a la izquierda. */
private fun DrawScope.drawTube(nozzle: Offset, unit: Float, squeeze: Float, ink: Color, body: Color, label: Color) {
    rotate(35f, nozzle) {
        val tw = unit * 0.2f * squeeze
        val bodyLen = unit * 0.5f
        val neck = unit * 0.06f
        // Boquilla
        drawRoundRect(
            ink.copy(alpha = 0.75f), Offset(nozzle.x - unit * 0.025f, nozzle.y - neck),
            Size(unit * 0.05f, neck), CornerRadius(unit * 0.01f),
        )
        // Hombro y cuerpo: se ensancha hacia el final, que está aplastado.
        val top = nozzle.y - neck
        val path = Path().apply {
            moveTo(nozzle.x - unit * 0.05f, top)
            lineTo(nozzle.x + unit * 0.05f, top)
            lineTo(nozzle.x + tw / 2f, top - unit * 0.07f)
            lineTo(nozzle.x + tw * 0.62f, top - bodyLen)
            lineTo(nozzle.x - tw * 0.62f, top - bodyLen)
            lineTo(nozzle.x - tw / 2f, top - unit * 0.07f)
            close()
        }
        drawPath(path, body)
        // Banda de la etiqueta
        drawRect(
            label.copy(alpha = 0.85f), Offset(nozzle.x - tw * 0.55f, top - bodyLen * 0.62f),
            Size(tw * 1.1f, bodyLen * 0.2f),
        )
        // Pliegue del final
        drawRoundRect(
            body, Offset(nozzle.x - tw * 0.7f, top - bodyLen - unit * 0.045f),
            Size(tw * 1.4f, unit * 0.05f), CornerRadius(unit * 0.01f),
        )
        drawLine(
            ink.copy(alpha = 0.2f), Offset(nozzle.x - tw * 0.6f, top - bodyLen - unit * 0.02f),
            Offset(nozzle.x + tw * 0.6f, top - bodyLen - unit * 0.02f), strokeWidth = 2f,
        )
    }
}

/** Vaso del baño donde descansa el cepillo al principio. */
private fun DrawScope.drawCup(base: Offset, unit: Float, fill: Color, line: Color, alpha: Float) {
    val cw = unit * 0.3f
    val ch = unit * 0.36f
    val path = Path().apply {
        moveTo(base.x - cw / 2f, base.y - ch)
        lineTo(base.x + cw / 2f, base.y - ch)
        lineTo(base.x + cw * 0.4f, base.y)
        lineTo(base.x - cw * 0.4f, base.y)
        close()
    }
    drawPath(path, fill.copy(alpha = fill.alpha * alpha))
    drawPath(path, line.copy(alpha = line.alpha * alpha), style = Stroke(3f))
}
