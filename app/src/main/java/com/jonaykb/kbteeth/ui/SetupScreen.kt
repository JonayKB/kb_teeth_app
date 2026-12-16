package com.jonaykb.kbteeth.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.data.Mode
import com.jonaykb.kbteeth.data.Store

/** Versión del asistente. Subirla hace que se vuelva a mostrar a quien ya lo completó. */
const val SETUP_VERSION = 1

private enum class Step(val title: String, val subtitle: String) {
    WELCOME("Vamos a prepararlo", "Un par de minutos y te dejo los avisos a tu medida. Todo se puede cambiar luego en Ajustes."),
    GOAL("¿Cuántas veces al día?", "Cuenta un lavado por cada momento del día."),
    MODE("¿Cuándo te aviso?", "Elige cómo calculo la hora de cada aviso."),
    TIMES("Tus horarios", ""),
    NAGS("Si no me haces caso", "Cada aviso se repite hasta que registres el lavado."),
    EXTRAS("Al lavarte", "Lo que pasa al registrar un lavado, la racha y el cepillo."),
    METHOD("¿Cómo lo registras?", "Para que cuente, demuestra que estás en el baño. Se puede cambiar luego en Ajustes."),
    PERMISSIONS("Permisos", "Sin estos permisos los avisos pueden llegar tarde o no llegar."),
    TAG("Prepáralo", ""),
}

/** Asistente que se muestra la primera vez que se abre la app. */
@Composable
fun SetupScreen(
    version: Int,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
    onThemeChange: (Int) -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    @Suppress("UNUSED_EXPRESSION") version
    val store = Store(context)
    val p = Kb.colors
    var index by rememberSaveable { mutableIntStateOf(0) }
    val steps = Step.entries
    val step = steps[index]

    Column(
        Modifier.fillMaxSize().skyBackground(p).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            steps.indices.forEach { i ->
                Box(
                    Modifier.weight(1f).height(4.dp).clip(CircleShape)
                        .background(if (i <= index) p.ink else p.surfaceAlt)
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        AnimatedContent(
            targetState = index,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(280)) { it / 5 * dir } + fadeIn(tween(280))) togetherWith
                    (slideOutHorizontally(tween(200)) { -it / 5 * dir } + fadeOut(tween(200)))
            },
            modifier = Modifier.weight(1f),
            label = "setup",
        ) { i ->
            val s = steps[i]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Eyebrow(if (s == Step.WELCOME) "KB Teeth" else "Paso $i de ${steps.size - 1}")
                Text(s.title, style = MaterialTheme.typography.headlineLarge, color = p.ink)
                val subtitle = when (s) {
                    Step.TIMES -> timesSubtitle(store.mode)
                    Step.TAG -> tagSubtitle(store.method)
                    else -> s.subtitle
                }
                Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = p.muted)
                Spacer(Modifier.height(4.dp))
                when (s) {
                    Step.WELCOME -> Welcome()
                    Step.GOAL -> GoalChoices(store, onChanged)
                    Step.MODE -> ModeChoices(store, onChanged)
                    Step.TIMES -> Panel { TimesEditor(store, onChanged) }
                    Step.NAGS -> Panel { NagsEditor(store, onChanged) }
                    Step.EXTRAS -> Panel {
                        ToggleRow(
                            "Temporizador de 2 minutos",
                            "Te guía zona por zona y el lavado cuenta al terminarlo",
                            store.timerEnabled,
                        ) { store.timerEnabled = it; onChanged() }
                        Hairline()
                        ToggleRow("Sonido", "Además de la vibración", store.feedbackSound) {
                            store.feedbackSound = it
                            onChanged()
                        }
                        Hairline()
                        HabitsEditor(store, onChanged, showChangedButton = false)
                        Hairline()
                        Eyebrow("Tema")
                        Segmented(listOf("Sistema", "Claro", "Oscuro"), store.themeMode, onThemeChange)
                    }
                    Step.METHOD -> MethodChoices(store, onCancelWrite, onChanged)
                    Step.PERMISSIONS -> PermissionsSection(store, onChanged, showTitle = false)
                    Step.TAG -> MethodSetup(store, write, onStartWrite, onCancelWrite, onChanged)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (index > 0) GhostButton("Atrás", { if (write.writing) onCancelWrite(); index-- })
            Spacer(Modifier.weight(1f))
            val last = index == steps.lastIndex
            KbButton(
                when {
                    step == Step.WELCOME -> "Empezar"
                    last && !store.methodReady() -> "Más tarde"
                    last -> "Terminar"
                    else -> "Siguiente"
                },
                {
                    if (write.writing) onCancelWrite()
                    if (last) onFinish() else index++
                },
                color = if (last && store.methodReady()) p.accent else p.ink,
                contentColor = if (last && store.methodReady()) p.onAccent else p.bg,
                glyph = if (last) Glyphs.Check else Glyphs.Arrow,
            )
        }
    }
}

private fun tagSubtitle(method: com.jonaykb.kbteeth.data.Method) = when (method) {
    com.jonaykb.kbteeth.data.Method.NFC -> "Escribe la etiqueta del baño. Solo cuentan los lavados registrados con ella."
    com.jonaykb.kbteeth.data.Method.QR -> "Guarda o imprime tu código y pégalo junto al lavabo. Solo vale este."
    com.jonaykb.kbteeth.data.Method.BUTTON -> "Con el botón no hay nada que preparar."
}

private fun timesSubtitle(mode: Mode) = when (mode) {
    Mode.FIXED -> "A qué hora te aviso cada día."
    Mode.ALARM -> "Los avisos salen de tu alarma. Ajusta los márgenes."
    Mode.DYNAMIC -> "Es el punto de partida. Si fallas un aviso, lo iré moviendo yo."
}

@Composable
private fun Welcome() {
    val p = Kb.colors
    Panel {
        Feature(Glyphs.Tag, p.accent, "Solo cuenta en el baño", "Registras el lavado con una etiqueta NFC o un código QR junto al lavabo.")
        Hairline()
        Feature(Glyphs.Bell, p.warn, "Insisto hasta que lo hagas", "Si no te lavas, repito el aviso cada pocos minutos.")
        Hairline()
        Feature(Glyphs.Dial, p.night, "A tu horario", "Horas fijas, según tu alarma o aprendiendo cuándo sueles poder.")
    }
}

@Composable
private fun Feature(glyph: ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, text: String) {
    val p = Kb.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlyphBadge(glyph, tint, size = 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = p.ink)
            Text(text, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
    }
}
