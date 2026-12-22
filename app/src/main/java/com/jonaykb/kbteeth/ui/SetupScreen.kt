package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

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

private enum class Step(private val titleRes: Int, private val subtitleRes: Int) {
    WELCOME(R.string.step_welcome, R.string.step_welcome_subtitle),
    GOAL(R.string.step_goal, R.string.step_goal_subtitle),
    MODE(R.string.step_mode, R.string.step_mode_subtitle),
    TIMES(R.string.step_times, 0),
    NAGS(R.string.step_nags, R.string.step_nags_subtitle),
    EXTRAS(R.string.step_extras, R.string.step_extras_subtitle),
    METHOD(R.string.step_method, R.string.step_method_subtitle),
    PERMISSIONS(R.string.step_permissions, R.string.step_permissions_subtitle),
    TAG(R.string.step_tag, 0),
    ;

    val title: String get() = if (titleRes == 0) "" else str(titleRes)
    val subtitle: String get() = if (subtitleRes == 0) "" else str(subtitleRes)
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
                Eyebrow(if (s == Step.WELCOME) "KB Teeth" else str(R.string.step_of, i, steps.size - 1))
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
                            str(R.string.timer_setting),
                            str(R.string.setup_timer_text),
                            store.timerEnabled,
                        ) { store.timerEnabled = it; onChanged() }
                        Hairline()
                        ToggleRow(str(R.string.setup_sound), str(R.string.sound_setting_text), store.feedbackSound) {
                            store.feedbackSound = it
                            onChanged()
                        }
                        Hairline()
                        HabitsEditor(store, onChanged, showChangedButton = false)
                        Hairline()
                        Eyebrow(str(R.string.setup_theme))
                        Segmented(listOf(str(R.string.theme_system), str(R.string.theme_light), str(R.string.theme_dark)), store.themeMode, onThemeChange)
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
            if (index > 0) GhostButton(str(R.string.setup_back), { if (write.writing) onCancelWrite(); index-- })
            Spacer(Modifier.weight(1f))
            val last = index == steps.lastIndex
            KbButton(
                when {
                    step == Step.WELCOME -> str(R.string.setup_start)
                    last && !store.methodReady() -> str(R.string.rinse_later)
                    last -> str(R.string.setup_finish)
                    else -> str(R.string.setup_next)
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
    com.jonaykb.kbteeth.data.Method.NFC -> str(R.string.setup_tag_nfc)
    com.jonaykb.kbteeth.data.Method.QR -> str(R.string.setup_tag_qr)
    com.jonaykb.kbteeth.data.Method.BUTTON -> str(R.string.setup_tag_button)
}

private fun timesSubtitle(mode: Mode) = when (mode) {
    Mode.FIXED -> str(R.string.setup_times_fixed)
    Mode.ALARM -> str(R.string.setup_times_alarm)
    Mode.DYNAMIC -> str(R.string.setup_times_dynamic)
}

@Composable
private fun Welcome() {
    val p = Kb.colors
    Panel {
        Feature(Glyphs.Tag, p.accent, str(R.string.feature_bathroom), str(R.string.feature_bathroom_text))
        Hairline()
        Feature(Glyphs.Bell, p.warn, str(R.string.feature_nag), str(R.string.feature_nag_text))
        Hairline()
        Feature(Glyphs.Dial, p.night, str(R.string.feature_schedule), str(R.string.feature_schedule_text))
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
