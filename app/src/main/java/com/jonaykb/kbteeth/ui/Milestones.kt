package com.jonaykb.kbteeth.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Store
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Hitos de racha: cada uno se celebra una vez, la primera vez que se alcanza. */
object Milestones {
    val steps = listOf(3, 7, 14, 30, 60, 100, 200, 365)

    fun title(days: Int) = when (days) {
        365 -> "Un año entero"
        else -> "$days días seguidos"
    }

    fun text(days: Int) = when (days) {
        3 -> "Tres días sin fallar. Así empieza un hábito."
        7 -> "Una semana completa. Tus encías ya lo notan."
        14 -> "Dos semanas. Esto ya es rutina."
        30 -> "Un mes entero sin saltarte ninguno."
        60 -> "Dos meses. Pocos llegan hasta aquí."
        100 -> "Cien días. Eres constancia pura."
        200 -> "Doscientos días seguidos. Impresionante."
        else -> "Un año lavándote los dientes sin fallar un solo día."
    }

    /** Hito nuevo que se alcanza con esta racha (y lo marca como celebrado), o null. */
    fun claim(store: Store, streak: Int): Int? {
        val m = steps.lastOrNull { streak >= it } ?: return null
        if (m <= store.milestoneShown) return null
        store.milestoneShown = m
        return m
    }

    fun next(streak: Int) = steps.firstOrNull { it > streak }
}

/** Pantalla de celebración de un hito, con confeti. */
@Composable
internal fun MilestoneView(days: Int, onDismiss: () -> Unit) {
    val p = Kb.colors
    val burst = remember { Animatable(0f) }
    val pop = remember { Animatable(0.3f) }
    val spin = remember { Animatable(0f) }
    LaunchedEffect(days) {
        launch { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
        launch { spin.animateTo(1f, tween(1400, easing = FastOutSlowInEasing)) }
        burst.animateTo(1f, tween(2200, easing = LinearEasing))
    }
    val colors = listOf(p.accent, p.noon, p.night, p.warn)
    val pieces = remember {
        val r = Random(days)
        List(48) {
            Confetti(
                angle = r.nextFloat() * 2f * PI.toFloat(),
                speed = 0.35f + r.nextFloat() * 0.65f,
                spin = (r.nextFloat() - 0.5f) * 900f,
                color = it % 4,
                long = r.nextBoolean(),
            )
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = burst.value
            if (t >= 1f) return@Canvas
            val c = Offset(size.width / 2f, size.height * 0.36f)
            val reach = size.minDimension * 0.75f
            pieces.forEach { k ->
                // Sale disparado y luego cae: posición = velocidad * t + gravedad * t².
                val d = reach * k.speed * (1f - (1f - t) * (1f - t))
                val pos = Offset(c.x + cos(k.angle) * d, c.y + sin(k.angle) * d + size.height * 0.35f * t * t)
                val w = if (k.long) 7.dp.toPx() else 5.dp.toPx()
                val h = if (k.long) 14.dp.toPx() else 5.dp.toPx()
                rotate(k.spin * t, pos) {
                    drawRect(colors[k.color].copy(alpha = 1f - t * t), pos - Offset(w / 2, h / 2), Size(w, h))
                }
            }
        }
        Column(
            Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(190.dp * pop.value), contentAlignment = Alignment.Center) {
                Medal(p.accent, p.accent.copy(alpha = 0.16f), rotation = 40f * spin.value, Modifier.fillMaxSize())
                Text("$days", style = MaterialTheme.typography.displayLarge, color = p.onAccent)
            }
            Spacer(Modifier.height(8.dp))
            Eyebrow("Logro desbloqueado", color = p.accent)
            Text(Milestones.title(days), style = MaterialTheme.typography.headlineLarge, color = p.ink, textAlign = TextAlign.Center)
            Text(Milestones.text(days), style = MaterialTheme.typography.titleMedium, color = p.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Milestones.next(days)?.let {
                Text("Siguiente: ${Milestones.title(it).lowercase()}", style = MaterialTheme.typography.bodyMedium, color = p.muted)
            }
            Text("Toca para cerrar", style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(9_000); onDismiss() }
}

private class Confetti(val angle: Float, val speed: Float, val spin: Float, val color: Int, val long: Boolean)

/** Medalla de borde ondulado: un círculo con 16 lóbulos y un aro interior. */
@Composable
private fun Medal(fill: Color, halo: Color, rotation: Float, modifier: Modifier) {
    Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2f
        drawCircle(halo, r)
        val lobes = 16
        val outer = r * 0.86f
        val inner = r * 0.78f
        val path = Path()
        val steps = lobes * 12
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * 2f * PI.toFloat() + rotation * PI.toFloat() / 180f
            val rr = inner + (outer - inner) * (0.5f + 0.5f * cos(a * lobes))
            val pt = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        path.close()
        drawPath(path, fill)
        drawCircle(Color.White.copy(alpha = 0.35f), r * 0.62f, style = Stroke(r * 0.03f))
    }
}

/** Fila de medallas en Historial: conseguidas en color, pendientes en gris. */
@Composable
internal fun MilestonesPanel(streak: Int, best: Int) {
    val p = Kb.colors
    Panel {
        Eyebrow("Logros")
        Milestones.steps.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { m ->
                    val got = best >= m
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth(0.82f).aspectRatio(1f).clip(CircleShape)
                                .background(if (got) p.accent else p.surfaceAlt),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("$m", style = MaterialTheme.typography.titleLarge, color = if (got) p.onAccent else p.muted)
                        }
                        Text("días", style = MaterialTheme.typography.labelSmall, color = p.muted, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        val next = Milestones.next(streak)
        Text(
            if (next == null) "Los tienes todos. Sigue así."
            else "Siguiente: $next días seguidos. Te ${if (next - streak == 1) "falta 1 día" else "faltan ${next - streak} días"}.",
            style = MaterialTheme.typography.bodyMedium, color = p.ink,
        )
    }
}
