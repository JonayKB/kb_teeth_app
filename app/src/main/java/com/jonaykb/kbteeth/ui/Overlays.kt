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

/** Lo que se muestra a pantalla completa al registrar un lavado (etiqueta, QR o botón). */
sealed interface Overlay {
    data class Success(
        val time: Long,
        val today: Int,
        val goal: Int,
        val kind: com.jonaykb.kbteeth.data.Kind,
        val streak: Int,
        /** Toca enjuague justo después: se ofrece empezarlo. */
        val rinse: Boolean = false,
    ) : Overlay
    data class Cooldown(val last: Long, val until: Long) : Overlay
    data class Invalid(val title: String, val message: String) : Overlay
    /** @param pausedAt momento en que se pausó (0 = en marcha). */
    data class Timer(val startedAt: Long, val pausedAt: Long = 0L) : Overlay
    /** Hito de racha alcanzado (se enseña al cerrar el lavado correcto). */
    data class Milestone(val days: Int) : Overlay
    /** Cuenta atrás del enjuague bucal. */
    data class Rinse(val startedAt: Long, val seconds: Int) : Overlay
    data object RinseDone : Overlay
}


@Composable
fun OverlayHost(
    overlay: Overlay?,
    onDismiss: () -> Unit,
    onTimerDone: () -> Unit,
    onTimerCancel: () -> Unit,
    onTimerPause: (Boolean) -> Unit,
    onZoneChange: (Boolean) -> Unit,
    onStartRinse: () -> Unit,
    onRinseDone: () -> Unit,
) {
    AnimatedContent(
        targetState = overlay,
        // Pausar o seguir cambia el Timer pero no debe repetir la transición de entrada.
        contentKey = { it?.let { o -> o::class } },
        transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f)) togetherWith fadeOut(tween(180)) },
        label = "overlay",
    ) { current ->
        if (current == null) return@AnimatedContent
        val p = Kb.colors
        Box(
            Modifier.fillMaxSize().background(p.bg)
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    if (current !is Overlay.Timer && current !is Overlay.Rinse) onDismiss()
                },
            contentAlignment = Alignment.Center,
        ) {
            when (current) {
                is Overlay.Success -> SuccessView(current, onDismiss, onStartRinse)
                is Overlay.Cooldown -> MessageView(
                    Glyphs.Hourglass, p.warn, "Ya está registrado",
                    "Tu último lavado fue a las ${formatTime(current.last)}. " +
                        "Vuelve a contar a partir de ${fromLabel(current.until)}.",
                    onDismiss,
                )
                is Overlay.Invalid -> MessageView(Glyphs.Cross, p.warn, current.title, current.message, onDismiss)
                is Overlay.Timer -> BrushGuideView(
                    current.startedAt, current.pausedAt, onTimerDone, onTimerCancel, onTimerPause, onZoneChange,
                )
                is Overlay.Milestone -> MilestoneView(current.days, onDismiss)
                is Overlay.Rinse -> RinseView(current.startedAt, current.seconds, onRinseDone, onDismiss)
                Overlay.RinseDone -> RinseDoneView(onDismiss)
            }
        }
    }
}

@Composable
private fun SuccessView(s: Overlay.Success, onDismiss: () -> Unit, onStartRinse: () -> Unit) {
    val p = Kb.colors
    val ring = remember { Animatable(0f) }
    val check = remember { Animatable(0f) }
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(s) {
        launch { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
        ring.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        check.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        // Con el enjuague pendiente no se cierra solo: se espera a que lo empieces.
        if (!s.rinse) {
            delay(7_000)
            onDismiss()
        }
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
        Eyebrow("Lavado de ${s.kind.label.lowercase()}", color = p.accent)
        Text(formatTime(s.time), style = MaterialTheme.typography.displayLarge, color = p.ink)
        Text(
            when {
                s.today >= s.goal -> "Día completo. Buen trabajo."
                s.kind == com.jonaykb.kbteeth.data.Kind.MORNING && s.goal >= 3 -> "Uno hecho. El siguiente, después de comer."
                s.kind == com.jonaykb.kbteeth.data.Kind.MORNING -> "Uno hecho. Esta noche, el otro."
                s.kind == com.jonaykb.kbteeth.data.Kind.MIDDAY -> "Hecho. Esta noche, el último."
                else -> "Hecho. Ya puedes ir a dormir."
            },
            style = MaterialTheme.typography.titleLarge,
            color = p.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("${s.today.coerceAtMost(s.goal)} de ${s.goal} hoy")
            if (s.streak > 0) Chip("Racha: ${countUp(s.streak)} días", color = p.bg, background = p.ink)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (s.rinse) "Escupe la pasta sin enjuagarte con agua y sigue con el enjuague bucal."
            else "Escupe la pasta y no te enjuagues con agua: así el flúor sigue actuando.",
            style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        if (s.rinse) {
            KbButton("Empezar enjuague", onStartRinse, color = p.accent, contentColor = p.onAccent, glyph = Glyphs.Drop)
            Text("o toca fuera para saltarlo", style = MaterialTheme.typography.bodySmall, color = p.muted)
        } else {
            Text("Toca para cerrar", style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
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
fun SmallGlyph(glyph: ImageVector, tint: Color) = Icon(glyph, null, tint = tint, modifier = Modifier.size(18.dp))
