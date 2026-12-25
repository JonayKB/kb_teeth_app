package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.time.LocalDate

/** "Comodín disponible" o qué día se gastó el de esta semana. */
fun jokerStatus(stats: Stats): String {
    val used = stats.jokersUsed().firstOrNull()
    return if (used == null || stats.jokerAvailable()) str(R.string.joker_available)
    else str(R.string.joker_used, dayLabel(used))
}

@Composable
fun JokerDialog(stats: Stats, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) { JokerInfo(stats, onDismiss) }
}

/** El comodín de un vistazo: la carta (llena si queda), la semana en curso y tres reglas cortas. */
@Composable
fun JokerInfo(stats: Stats, onDismiss: () -> Unit) {
    val p = Kb.colors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(p.surface).verticalScroll(rememberScrollState()),
    ) {
        JokerCards(ready = stats.jokerAvailable())
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(
                jokerStatus(stats), Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleLarge, color = p.ink, textAlign = TextAlign.Center,
            )
            JokerWeek(stats, today())
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Rule(Glyphs.Flame, p.warn, str(R.string.joker_rule_auto))
                Rule(Glyphs.Calendar, p.accent, str(R.string.joker_rule_week))
                Rule(Glyphs.Cross, p.muted, str(R.string.joker_rule_single))
            }
            KbButton(str(R.string.common_got_it), onDismiss, Modifier.fillMaxWidth(), color = p.accent, contentColor = p.onAccent)
        }
    }
}

/** Dos cartas que se abren al entrar. La de delante está llena si queda comodín y solo con borde si ya se gastó. */
@Composable
private fun JokerCards(ready: Boolean) {
    val p = Kb.colors
    val open = remember { Animatable(0f) }
    LaunchedEffect(Unit) { open.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 160f)) }
    val shape = RoundedCornerShape(16.dp)
    val ink = if (ready) p.surface else p.warn
    Box(
        Modifier.fillMaxWidth().height(160.dp).background(p.warn.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.graphicsLayer {
                rotationZ = 14f * open.value
                translationX = 26.dp.toPx() * open.value
            }.size(76.dp, 106.dp).clip(shape).background(p.warn.copy(alpha = 0.28f)),
        )
        Box(
            Modifier.graphicsLayer {
                rotationZ = -8f * open.value
                translationX = -10.dp.toPx() * open.value
            }.size(76.dp, 106.dp).clip(shape).background(if (ready) p.warn else p.surface).border(2.dp, p.warn, shape),
        ) {
            Icon(Glyphs.Flame, null, Modifier.align(Alignment.Center).size(40.dp), tint = ink)
            Icon(Glyphs.Flame, null, Modifier.align(Alignment.TopStart).padding(8.dp).size(13.dp), tint = ink)
            Icon(Glyphs.Flame, null, Modifier.align(Alignment.BottomEnd).padding(8.dp).size(13.dp).rotate(180f), tint = ink)
        }
    }
}

/** La semana en curso, de lunes a domingo, con los mismos colores que el calendario del Historial. */
@Composable
private fun JokerWeek(stats: Stats, today: LocalDate) {
    val p = Kb.colors
    val monday = Stats.weekOf(today)
    val jokers = stats.jokersUsed(today)
    val shape = RoundedCornerShape(10.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        str(R.string.weekday_initials).split(',').forEachIndexed { i, initial ->
            val day = monday.plusDays(i.toLong())
            val complete = stats.complete(day)
            val joker = day in jokers
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(initial, style = MaterialTheme.typography.labelSmall, color = if (day == today) p.ink else p.muted)
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(shape)
                        .background(
                            when {
                                complete -> p.accent
                                joker -> p.warn.copy(alpha = 0.14f)
                                day.isAfter(today) -> p.surfaceAlt.copy(alpha = 0.45f)
                                stats.count(day) > 0 -> p.accent.copy(alpha = 0.35f)
                                else -> p.surfaceAlt
                            },
                        )
                        .border(
                            2.dp,
                            when {
                                day == today -> p.ink
                                joker -> p.warn
                                else -> Color.Transparent
                            },
                            shape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (complete) Icon(Glyphs.Check, null, Modifier.size(18.dp), tint = p.onAccent)
                    else if (joker) Icon(Glyphs.Flame, null, Modifier.size(20.dp), tint = p.warn)
                }
            }
        }
    }
}

@Composable
private fun Rule(glyph: ImageVector, tint: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlyphBadge(glyph, tint, size = 34.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Kb.colors.ink)
    }
}
