package com.jonaykb.kbteeth.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Lo que se muestra a pantalla completa al acercar la etiqueta. */
sealed interface Overlay {
    data class Success(val time: Long, val today: Int, val morning: Boolean, val streak: Int) : Overlay
    data class Cooldown(val last: Long, val until: Long) : Overlay
    data class Invalid(val title: String, val message: String) : Overlay
    data class Timer(val startedAt: Long) : Overlay
}

const val BRUSH_DURATION_MS = 120_000L
private val ZONES = listOf("Arriba · derecha", "Arriba · izquierda", "Abajo · izquierda", "Abajo · derecha")

@Composable
fun OverlayHost(
    overlay: Overlay?,
    onDismiss: () -> Unit,
    onTimerDone: () -> Unit,
    onTimerCancel: () -> Unit,
    onZoneChange: () -> Unit,
) {
    AnimatedContent(
        targetState = overlay,
        transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(180)) },
        label = "overlay",
    ) { current ->
        if (current == null) return@AnimatedContent
        val p = Kb.colors
        Box(
            Modifier.fillMaxSize().background(p.bg)
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    if (current !is Overlay.Timer) onDismiss()
                },
            contentAlignment = Alignment.Center,
        ) {
            when (current) {
                is Overlay.Success -> SuccessView(current, onDismiss)
                is Overlay.Cooldown -> MessageView(
                    Glyphs.Hourglass, p.warn, "Ya está registrado",
                    "Tu último lavado fue a las ${formatTime(current.last)}. " +
                        "La etiqueta vuelve a contar a partir de ${fromLabel(current.until)}.",
                    onDismiss,
                )
                is Overlay.Invalid -> MessageView(Glyphs.Cross, p.warn, current.title, current.message, onDismiss)
                is Overlay.Timer -> TimerView(current.startedAt, onTimerDone, onTimerCancel, onZoneChange)
            }
        }
    }
}

@Composable
private fun SuccessView(s: Overlay.Success, onDismiss: () -> Unit) {
    val p = Kb.colors
    val ring = remember { Animatable(0f) }
    val check = remember { Animatable(0f) }
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(s) {
        launch { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
        ring.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        check.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        delay(4_500)
        onDismiss()
    }
    Column(
        Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Canvas(Modifier.size(180.dp * pop.value)) {
            val stroke = size.minDimension * 0.07f
            drawCircle(p.accent.copy(alpha = 0.14f), size.minDimension / 2f)
            drawArc(
                p.accent, -90f, 360f * ring.value, false,
                Offset(stroke, stroke), Size(size.width - 2 * stroke, size.height - 2 * stroke),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
            val path = Path().apply {
                moveTo(size.width * 0.30f, size.height * 0.52f)
                lineTo(size.width * 0.45f, size.height * 0.66f)
                lineTo(size.width * 0.71f, size.height * 0.38f)
            }
            val measure = PathMeasure().apply { setPath(path, false) }
            val partial = Path()
            measure.getSegment(0f, measure.length * check.value, partial, true)
            drawPath(partial, p.accent, style = Stroke(stroke * 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Spacer(Modifier.height(8.dp))
        Eyebrow(if (s.morning) "Lavado de mañana" else "Lavado de noche", color = p.accent)
        Text(formatTime(s.time), style = MaterialTheme.typography.displayLarge, color = p.ink)
        Text(
            when {
                s.today >= 2 -> "Día completo. Buen trabajo."
                s.morning -> "Uno hecho. Esta noche, el otro."
                else -> "Hecho. Ya puedes ir a dormir."
            },
            style = MaterialTheme.typography.titleLarge,
            color = p.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("${s.today.coerceAtMost(2)} de 2 hoy")
            if (s.streak > 0) Chip("Racha: ${s.streak} días", color = p.bg, background = p.ink)
        }
        Spacer(Modifier.height(18.dp))
        Text("Toca para cerrar", style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}

@Composable
private fun MessageView(glyph: ImageVector, tint: Color, title: String, message: String, onDismiss: () -> Unit) {
    val p = Kb.colors
    val shake = remember { Animatable(0f) }
    LaunchedEffect(title) {
        listOf(14f, -12f, 9f, -6f, 3f, 0f).forEach { shake.animateTo(it, tween(55)) }
    }
    Column(
        Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.offset(x = shake.value.dp)) {
            GlyphBadge(glyph, tint, size = 120.dp)
        }
        Spacer(Modifier.height(6.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge, color = p.ink, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        KbButton("Entendido", onDismiss)
    }
}

@Composable
private fun TimerView(startedAt: Long, onDone: () -> Unit, onCancel: () -> Unit, onZoneChange: () -> Unit) {
    val p = Kb.colors
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        var lastZone = -1
        while (true) {
            now = System.currentTimeMillis()
            val elapsed = now - startedAt
            if (elapsed >= BRUSH_DURATION_MS) { onDone(); break }
            val zone = (elapsed / (BRUSH_DURATION_MS / 4)).toInt()
            if (lastZone != -1 && zone != lastZone) onZoneChange()
            lastZone = zone
            delay(100)
        }
    }
    val elapsed = (now - startedAt).coerceIn(0, BRUSH_DURATION_MS)
    val remaining = ((BRUSH_DURATION_MS - elapsed + 999) / 1000).toInt()
    val zone = (elapsed / (BRUSH_DURATION_MS / 4)).toInt().coerceAtMost(3)

    Column(
        Modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Eyebrow("Cepillando")
        Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.06f
                val tl = Offset(stroke, stroke)
                val sz = Size(size.width - 2 * stroke, size.height - 2 * stroke)
                drawArc(p.surfaceAlt, 0f, 360f, false, tl, sz, style = Stroke(stroke))
                drawArc(
                    p.accent, -90f, 360f * elapsed / BRUSH_DURATION_MS, false, tl, sz,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%d:%02d".format(remaining / 60, remaining % 60), style = MaterialTheme.typography.displayLarge, color = p.ink)
                MouthMap(zone)
            }
        }
        Text(ZONES[zone], style = MaterialTheme.typography.headlineSmall, color = p.ink)
        Text(
            "30 segundos por zona. Si cancelas, no cuenta.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        GhostButton("Cancelar", onCancel)
    }
}

/** Boca vista de frente dividida en 4 zonas; la actual resaltada. */
@Composable
private fun MouthMap(active: Int) {
    val p = Kb.colors
    Canvas(Modifier.size(width = 96.dp, height = 56.dp).padding(top = 8.dp)) {
        val gap = 6f
        val w = (size.width - gap) / 2f
        val h = (size.height - gap) / 2f
        // Orden de las zonas: arriba-derecha (de la persona = izquierda en pantalla), arriba-izq, abajo-izq, abajo-der.
        val cells = listOf(Offset(0f, 0f), Offset(w + gap, 0f), Offset(w + gap, h + gap), Offset(0f, h + gap))
        cells.forEachIndexed { i, o ->
            drawRoundRect(
                if (i == active) p.accent else if (i < active) p.accent.copy(alpha = 0.3f) else p.surfaceAlt,
                topLeft = o, size = Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
            )
        }
    }
}

@Composable
fun SmallGlyph(glyph: ImageVector, tint: Color) = Icon(glyph, null, tint = tint, modifier = Modifier.size(18.dp))
