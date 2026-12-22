package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/*
 * Enjuague bucal: la cantidad del tapón (unos 20 ml), moverlo con fuerza entre los dientes el tiempo
 * que indique la marca (30 o 60 s), escupirlo sin tragar y no comer ni beber en 30 minutos.
 */

private val RINSE_TIPS get() = listOf(
    str(R.string.rinse_tip_fill) to str(R.string.rinse_tip_fill_text),
    str(R.string.rinse_tip_swish) to str(R.string.rinse_tip_swish_text),
    str(R.string.rinse_tip_spit) to str(R.string.rinse_tip_spit_text),
)

/** Cuenta atrás del enjuague: el nivel del líquido baja con el tiempo y se mueve como una ola. */
@Composable
fun RinseView(startedAt: Long, seconds: Int, onDone: () -> Unit, onCancel: () -> Unit) {
    val p = Kb.colors
    val totalMs = seconds * 1000L
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            if (now - startedAt >= totalMs) { onDone(); break }
            delay(100)
        }
    }
    val elapsed = (now - startedAt).coerceIn(0, totalMs)
    val left = ((totalMs - elapsed + 999) / 1000).toInt()
    val progress = elapsed / totalMs.toFloat()
    val tip = (progress * RINSE_TIPS.size).toInt().coerceIn(0, RINSE_TIPS.lastIndex)

    val waves = rememberInfiniteTransition(label = "rinse")
    val phase by waves.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "phase",
    )
    val slosh by waves.animateFloat(
        -1f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "slosh",
    )

    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Eyebrow(str(R.string.rinse_title), color = p.accent)
        Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                val stroke = r * 0.06f
                drawCircle(p.accent.copy(alpha = 0.10f), r)
                // Líquido: empieza casi lleno y se vacía al terminar.
                val level = c.y + r - (2 * r) * (0.82f * (1f - progress) + 0.06f)
                val tilt = r * 0.10f * slosh
                val body = Path().apply {
                    moveTo(c.x - r, size.height)
                    val steps = 40
                    for (i in 0..steps) {
                        val f = i / steps.toFloat()
                        val x = c.x - r + 2 * r * f
                        val y = level + tilt * (f * 2 - 1) +
                            sin((f * 2.4f + phase) * 2 * PI).toFloat() * r * 0.035f
                        lineTo(x, y)
                    }
                    lineTo(c.x + r, size.height)
                    close()
                }
                val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r - stroke)) }
                clipPath(clip) { drawPath(body, p.accent.copy(alpha = 0.55f)) }
                drawArc(
                    p.accent, -90f, 360f * (1f - progress), false,
                    topLeft = Offset(c.x - r + stroke / 2, c.y - r + stroke / 2),
                    size = androidx.compose.ui.geometry.Size(2 * r - stroke, 2 * r - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Text("$left", style = MaterialTheme.typography.displayLarge, color = p.ink)
        }
        AnimatedContent(
            targetState = tip,
            transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(200)) },
            label = "tip",
        ) { i ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(RINSE_TIPS[i].first, style = MaterialTheme.typography.headlineSmall, color = p.ink, textAlign = TextAlign.Center)
                Text(RINSE_TIPS[i].second, style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(8.dp))
        GhostButton(str(R.string.common_cancel), onCancel)
    }
}

/** Enjuague terminado. */
@Composable
fun RinseDoneView(onDismiss: () -> Unit) {
    val p = Kb.colors
    LaunchedEffect(Unit) {
        delay(6_000)
        onDismiss()
    }
    Column(
        Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlyphBadge(Glyphs.Check, p.accent, size = 120.dp)
        Spacer(Modifier.height(6.dp))
        Text(str(R.string.rinse_done), style = MaterialTheme.typography.headlineLarge, color = p.ink, textAlign = TextAlign.Center)
        Text(
            str(R.string.rinse_done_text),
            style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(str(R.string.ms_tap_close), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}
