package com.jonaykb.kbteeth.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Guía de cepillado basada en las recomendaciones de la ADA (American Dental Association),
 * el NHS y la técnica de Bass modificada:
 * - cepillo a 45° hacia la encía, movimientos cortos y suaves;
 * - cara de fuera, de dentro y de masticar de cada zona;
 * - por dentro de los dientes de delante, cepillo vertical;
 * - lengua al final; 2 minutos en total (más unos segundos antes para poner la pasta);
 * - escupir la pasta sin enjuagarse con agua.
 */

enum class Surface(val title: String, val how: String) {
    OUTER(
        "Cara de fuera",
        "Inclina el cepillo 45° hacia la encía y haz pequeños círculos suaves, diente a diente.",
    ),
    INNER(
        "Cara de dentro",
        "Cepillo a 45° hacia la encía y pequeños círculos. En los dientes de delante, ponlo vertical y barre de la encía al borde.",
    ),
    CHEWING(
        "Superficie de masticar",
        "Cepillo plano sobre las muelas. Movimientos cortos de delante a atrás.",
    ),
    TONGUE(
        "Lengua",
        "Barre la lengua de atrás hacia delante para quitar las bacterias.",
    ),
}

/** @param quadrant 0 arriba-derecha, 1 arriba-izquierda, 2 abajo-izquierda, 3 abajo-derecha; -1 lengua. */
data class BrushStep(val quadrant: Int, val surface: Surface, val seconds: Int)

private val QUADRANTS = listOf("Arriba · derecha", "Arriba · izquierda", "Abajo · izquierda", "Abajo · derecha")

/**
 * Primero la cara de fuera de las 4 zonas, luego la de masticar y por último la de dentro;
 * al final, la lengua. 4 × 13 s + 4 × 6 s + 4 × 8 s + 12 s = 120 s.
 */
val BRUSH_STEPS: List<BrushStep> =
    (0..3).map { BrushStep(it, Surface.OUTER, 13) } +
        (0..3).map { BrushStep(it, Surface.CHEWING, 6) } +
        (0..3).map { BrushStep(it, Surface.INNER, 8) } +
        BrushStep(-1, Surface.TONGUE, 12)

const val BRUSH_DURATION_MS = 120_000L

/** Segundos extra al principio para coger el cepillo y ponerle pasta. */
const val PREP_MS = 8_000L

/** Duración total del temporizador: preparación + cepillado. */
const val TIMER_TOTAL_MS = PREP_MS + BRUSH_DURATION_MS

/** Paso actual y segundos que lleva en él. */
private fun stepAt(elapsedMs: Long): Pair<Int, Long> {
    var acc = 0L
    BRUSH_STEPS.forEachIndexed { i, s ->
        val end = acc + s.seconds * 1000L
        if (elapsedMs < end) return i to (elapsedMs - acc)
        acc = end
    }
    return BRUSH_STEPS.lastIndex to BRUSH_STEPS.last().seconds * 1000L
}

/** Paso según el tiempo total: -1 mientras dura la preparación. */
private fun stageAt(elapsedMs: Long): Int = if (elapsedMs < PREP_MS) -1 else stepAt(elapsedMs - PREP_MS).first

/**
 * @param pausedAt momento en que se pausó (0 = en marcha).
 * @param onPause pide pausar (true) o seguir (false).
 * @param onStepChange se llama al pasar de paso; `true` si además cambia la cara (fuera → masticar → dentro → lengua).
 */
@Composable
fun BrushGuideView(
    startedAt: Long,
    pausedAt: Long,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onPause: (Boolean) -> Unit,
    onStepChange: (Boolean) -> Unit,
) {
    val p = Kb.colors
    val paused = pausedAt != 0L
    var now by remember { mutableLongStateOf(if (paused) pausedAt else System.currentTimeMillis()) }
    // Fuera del efecto para que pausar y seguir no cuente como cambio de paso.
    val lastStage = remember { intArrayOf(Int.MIN_VALUE) }
    LaunchedEffect(startedAt, pausedAt) {
        if (paused) { now = pausedAt; return@LaunchedEffect }
        while (true) {
            now = System.currentTimeMillis()
            val elapsed = now - startedAt
            if (elapsed >= TIMER_TOTAL_MS) { onDone(); break }
            val stage = stageAt(elapsed)
            val last = lastStage[0]
            if (last != Int.MIN_VALUE && stage != last) {
                onStepChange(last == -1 || BRUSH_STEPS[stage].surface != BRUSH_STEPS[last].surface)
            }
            lastStage[0] = stage
            // La preparación se anima a cada fotograma; los pasos solo necesitan avanzar la barra.
            if (stage == -1) withFrameMillis { } else delay(100)
        }
    }
    val total = (now - startedAt).coerceIn(0, TIMER_TOTAL_MS)
    val prepping = total < PREP_MS
    val elapsed = (total - PREP_MS).coerceAtLeast(0)
    val (stepIndex, inStep) = stepAt(elapsed)
    val index = if (prepping) -1 else stepIndex
    val step = BRUSH_STEPS[stepIndex]
    val clock = if (prepping) {
        ((PREP_MS - total + 999) / 1000).toInt()
    } else {
        ((BRUSH_DURATION_MS - elapsed + 999) / 1000).toInt()
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Eyebrow(
                    when {
                        paused -> "En pausa"
                        prepping -> "Antes de empezar"
                        else -> "Paso ${index + 1} de ${BRUSH_STEPS.size}"
                    }
                )
                Text(
                    when {
                        prepping -> "Prepara el cepillo"
                        step.quadrant >= 0 -> QUADRANTS[step.quadrant]
                        else -> "Para terminar"
                    },
                    style = MaterialTheme.typography.titleLarge, color = p.ink,
                )
            }
            Text(
                "%d:%02d".format(clock / 60, clock % 60),
                style = MaterialTheme.typography.displaySmall, color = if (paused) p.muted else p.ink,
            )
        }
        StepBar(index, if (prepping) 0f else inStep / (step.seconds * 1000f))

        AnimatedContent(
            targetState = index,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
            label = "step",
        ) { i ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(28.dp)).background(p.surface),
                ) {
                    if (i == -1) {
                        BrushPrep(if (i == index) total / PREP_MS.toFloat() else 1f, Modifier.fillMaxSize())
                    } else {
                        val s = BRUSH_STEPS[i]
                        Mouth3D(
                            s.quadrant, s.surface, if (i == index) inStep / (s.seconds * 1000f) else 1f,
                            Modifier.fillMaxSize(), animate = !paused,
                        )
                        Box(
                            Modifier.align(Alignment.BottomStart).padding(10.dp).size(width = 74.dp, height = 84.dp)
                                .clip(RoundedCornerShape(18.dp)).background(p.bg.copy(alpha = 0.85f)),
                        ) {
                            if (s.surface == Surface.TONGUE) TongueMap() else ArchMap(s.quadrant, s.surface)
                        }
                    }
                    if (paused) {
                        Box(
                            Modifier.fillMaxSize().background(p.surface.copy(alpha = 0.72f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Glyphs.Pause, null, tint = p.ink, modifier = Modifier.size(48.dp))
                        }
                    }
                }
                if (i == -1) {
                    Text("Cepillo y pasta", style = MaterialTheme.typography.headlineSmall, color = p.ink)
                    Text(
                        "Coge el cepillo y ponle pasta del tamaño de un guisante. La guía empieza sola en unos segundos.",
                        style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center,
                    )
                } else {
                    val s = BRUSH_STEPS[i]
                    Text(s.surface.title, style = MaterialTheme.typography.headlineSmall, color = p.ink)
                    Text(
                        s.surface.how,
                        style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (paused) {
                KbButton("Seguir", { onPause(false) }, color = p.accent, contentColor = p.onAccent, glyph = Glyphs.Play)
            } else {
                KbButton("Pausar", { onPause(true) }, glyph = Glyphs.Pause)
            }
            GhostButton("Cancelar (no cuenta)", onCancel)
        }
    }
}

/** Barra segmentada: un segmento por paso, el actual se va llenando. */
@Composable
private fun StepBar(index: Int, fraction: Float) {
    val p = Kb.colors
    Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        BRUSH_STEPS.forEachIndexed { i, s ->
            Box(Modifier.weight(s.seconds.toFloat()).fillMaxSize().clip(RoundedCornerShape(3.dp)).background(p.surfaceAlt)) {
                val f = when {
                    i < index -> 1f
                    i == index -> fraction.coerceIn(0f, 1f)
                    else -> 0f
                }
                if (f > 0f) Box(Modifier.fillMaxSize(f).background(p.accent))
            }
        }
    }
}

@Composable
private fun phase(periodMs: Int): Float {
    val t = rememberInfiniteTransition(label = "phase")
    val v by t.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "p")
    return v
}

/**
 * Las dos arcadas vistas desde arriba, como en el espejo (tu derecha a la derecha).
 * Se resalta la zona y, con un trazo, la cara que toca; un punto recorre la zona.
 */
@Composable
private fun ArchMap(quadrant: Int, surface: Surface) {
    val p = Kb.colors
    val ph = phase(2600)
    Canvas(Modifier.fillMaxSize().padding(8.dp)) {
        val cx = size.width / 2f
        val a = size.width * 0.40f
        val b = size.height * 0.31f
        val teeth = 14
        for (upper in listOf(true, false)) {
            // Arriba: incisivos arriba y muelas hacia el centro. Abajo: al revés. Hueco entre las dos.
            val cy = if (upper) size.height * 0.41f else size.height * 0.59f
            val dir = if (upper) -1f else 1f
            fun at(theta: Double, scale: Float) = Offset(
                cx + a * scale * cos(theta).toFloat(),
                cy + dir * b * scale * sin(theta).toFloat(),
            )
            val active = (upper && quadrant in 0..1) || (!upper && quadrant in 2..3)
            val rightSide = quadrant == 0 || quadrant == 3
            for (i in 0 until teeth) {
                val theta = PI - (i + 0.5) * PI / teeth
                val onRight = cos(theta) > 0
                val hi = active && onRight == rightSide
                val molar = kotlin.math.abs(cos(theta)) > 0.6
                val r = if (molar) size.minDimension * 0.052f else size.minDimension * 0.04f
                val c = at(theta, 1f)
                when {
                    hi && surface == Surface.CHEWING -> drawCircle(p.accent, r, c)
                    hi -> drawCircle(p.accent.copy(alpha = 0.22f), r, c)
                    else -> drawCircle(p.surfaceAlt, r, c)
                }
                drawCircle(if (hi) p.accent else p.muted.copy(alpha = 0.35f), r, c, style = Stroke(2.5f))
            }
            if (active) {
                // Trazo por la cara de fuera o de dentro de la zona, y un punto que la recorre.
                val from = if (rightSide) 0.0 else PI / 2
                val to = if (rightSide) PI / 2 else PI
                val scale = when (surface) {
                    Surface.OUTER -> 1.2f
                    Surface.INNER -> 0.8f
                    else -> 1f
                }
                if (surface != Surface.CHEWING) {
                    val path = Path()
                    val n = 24
                    for (k in 0..n) {
                        val pt = at(from + (to - from) * k / n, scale)
                        if (k == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                    }
                    drawPath(path, p.accent, style = Stroke(5f, cap = StrokeCap.Round))
                }
                val back = if (ph < 0.5f) ph * 2 else 2 - ph * 2
                val dot = at(from + (to - from) * back, scale)
                drawCircle(p.ink, size.minDimension * 0.035f, dot)
            }
        }
    }
}

@Composable
private fun TongueMap() {
    val p = Kb.colors
    Canvas(Modifier.fillMaxSize().padding(14.dp)) {
        drawTongue(p.warn.copy(alpha = 0.35f), p.warn.copy(alpha = 0.6f))
    }
}

private fun DrawScope.drawTongue(fill: Color, line: Color) {
    val w = size.width * 0.62f
    val h = size.height * 0.9f
    val left = (size.width - w) / 2f
    val top = (size.height - h) / 2f
    val path = Path().apply {
        moveTo(left, top)
        lineTo(left + w, top)
        lineTo(left + w, top + h * 0.6f)
        cubicTo(left + w, top + h * 1.05f, left, top + h * 1.05f, left, top + h * 0.6f)
        close()
    }
    drawPath(path, fill)
    drawLine(line, Offset(size.width / 2f, top + h * 0.1f), Offset(size.width / 2f, top + h * 0.7f), strokeWidth = 4f, cap = StrokeCap.Round)
}
