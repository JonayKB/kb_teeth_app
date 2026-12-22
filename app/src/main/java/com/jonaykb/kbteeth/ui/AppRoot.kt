package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Permisos que se dan en una pantalla de ajustes del sistema: antes se explica por qué. */
enum class PermissionPrompt(private val titleRes: Int, private val textRes: Int) {
    NOTIFICATIONS(R.string.prompt_notifications, R.string.prompt_notifications_text),
    EXACT_ALARMS(R.string.prompt_exact_alarms, R.string.prompt_exact_alarms_text),
    NFC(R.string.prompt_nfc, R.string.prompt_nfc_text),
    ;

    val title: String get() = if (titleRes == 0) "" else str(titleRes)
    val text: String get() = if (textRes == 0) "" else str(textRes)
}

private enum class Tab(private val labelRes: Int, val glyph: () -> ImageVector) {
    HOME(R.string.tab_home, { Glyphs.Dial }),
    HISTORY(R.string.tab_history, { Glyphs.Calendar }),
    SOCIAL(R.string.tab_social, { Glyphs.People }),
    SETTINGS(R.string.settings_title, { Glyphs.Sliders }),
    ;

    val label: String get() = if (labelRes == 0) "" else str(labelRes)
}

/** Estado de la escritura de la etiqueta NFC. */
data class WriteState(val writing: Boolean, val message: String?, val ok: Boolean)

@Composable
fun AppRoot(
    version: Int,
    overlay: Overlay?,
    onDismissOverlay: () -> Unit,
    onTimerDone: () -> Unit,
    onTimerCancel: () -> Unit,
    onTimerPause: (Boolean) -> Unit,
    onZoneChange: (Boolean) -> Unit,
    onStartRinse: () -> Unit,
    onRinseDone: () -> Unit,
    write: WriteState,
    onStartWrite: () -> Unit,
    onCancelWrite: () -> Unit,
    onChanged: () -> Unit,
    onScanQr: () -> Unit,
    onBrushNow: () -> Unit,
    onThemeChange: (Int) -> Unit,
    prompt: PermissionPrompt?,
    onPromptAccept: () -> Unit,
    onPromptDismiss: () -> Unit,
    setup: Boolean,
    onFinishSetup: () -> Unit,
    onRestartSetup: () -> Unit,
    openSocial: Int,
) {
    val p = Kb.colors
    val pager = rememberPagerState { Tab.entries.size }
    val scope = rememberCoroutineScope()
    val goTo: (Tab) -> Unit = { t -> scope.launch { pager.animateScrollToPage(t.ordinal, animationSpec = TabSpring) } }
    androidx.compose.runtime.LaunchedEffect(openSocial) { if (openSocial > 0) goTo(Tab.SOCIAL) }

    if (prompt != null) {
        AlertDialog(
            onDismissRequest = onPromptDismiss,
            containerColor = p.surface,
            title = { Text(prompt.title, style = MaterialTheme.typography.headlineSmall, color = p.ink) },
            text = { Text(prompt.text, style = MaterialTheme.typography.bodyLarge, color = p.muted) },
            confirmButton = { TextButton(onClick = onPromptAccept) { Text(str(R.string.open_settings), color = p.accent) } },
            dismissButton = { TextButton(onClick = onPromptDismiss) { Text(str(R.string.common_not_now), color = p.muted) } },
        )
    }

    Box(Modifier.fillMaxSize().skyBackground(p)) {
        // El contenido ocupa toda la pantalla y la barra flota encima, sin fondo detrás.
        if (setup) {
            SetupScreen(version, write, onStartWrite, onCancelWrite, onChanged, onThemeChange, onFinishSetup)
        } else Box(Modifier.fillMaxSize().statusBarsPadding()) {
            // Deslizar a los lados cambia de pestaña; la página que se va se atenúa y encoge un poco.
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val d = abs(pager.getOffsetDistanceInPages(page)).coerceIn(0f, 1f)
                        alpha = 1f - 0.45f * d
                        scaleX = 1f - 0.06f * d
                        scaleY = scaleX
                    },
                ) {
                    CompositionLocalProvider(LocalPageVisible provides (pager.currentPage == page)) {
                        when (Tab.entries[page]) {
                            Tab.HOME -> HomeScreen(
                                version, onOpenSettings = { goTo(Tab.SETTINGS) }, onChanged = onChanged,
                                onScanQr = onScanQr, onBrushNow = onBrushNow,
                            )
                            Tab.HISTORY -> HistoryScreen(version)
                            Tab.SOCIAL -> SocialScreen(version)
                            Tab.SETTINGS -> SettingsScreen(version, write, onStartWrite, onCancelWrite, onChanged, onThemeChange, onRestartSetup)
                        }
                    }
                }
            }
            Box(Modifier.align(Alignment.BottomCenter)) { BottomBar(pager, goTo) }
        }
        OverlayHost(
            overlay, onDismissOverlay, onTimerDone, onTimerCancel, onTimerPause, onZoneChange, onStartRinse, onRinseDone,
        )
    }
}

/** Cuánto más ancha es la pestaña elegida que las demás (1 = el doble). */
private const val WIDE = 1.4f

private val TabSpring = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

/**
 * Barra flotante. La píldora oscura sigue la posición del pager en cada fotograma, así que
 * acompaña al dedo al deslizar y se desplaza con muelle al tocar otra pestaña.
 */
@Composable
private fun BottomBar(pager: PagerState, onSelect: (Tab) -> Unit) {
    val p = Kb.colors
    val density = LocalDensity.current
    val gap = 6.dp
    var rowWidth by remember { mutableIntStateOf(0) }
    var rowHeight by remember { mutableIntStateOf(0) }
    val count = Tab.entries.size
    val position = pager.currentPage + pager.currentPageOffsetFraction
    val target = pager.targetPage
    // La pestaña elegida es más ancha (para que quepa su nombre) y el resto se reparte lo que queda.
    // Los pesos siguen al pager, así que la anchura también acompaña al dedo.
    fun near(i: Int) = 1f - abs(position - i).coerceIn(0f, 1f)
    val weights = List(count) { 1f + WIDE * near(it) }
    val gapPx = with(density) { gap.toPx() }
    val free = if (rowWidth == 0) 0f else rowWidth - gapPx * (count - 1)
    val slots = weights.map { free * it / weights.sum() }
    val first = position.toInt().coerceIn(0, count - 1)
    val frac = position - first
    val pillX = (0 until first).sumOf { (slots[it] + gapPx).toDouble() }.toFloat() + frac * (slots[first] + gapPx)
    val pillW = if (first + 1 < count) slots[first] + (slots[first + 1] - slots[first]) * frac else slots[first]

    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp)
            .shadow(18.dp, RoundedCornerShape(32.dp), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(32.dp)).background(p.surface).padding(6.dp),
    ) {
        if (free > 0f) {
            Box(
                Modifier
                    .offset { IntOffset(pillX.toInt(), 0) }
                    .size(with(density) { pillW.toDp() }, with(density) { rowHeight.toDp() })
                    .clip(CircleShape).background(p.ink),
            )
        }
        Row(Modifier.fillMaxWidth().onSizeChanged { rowWidth = it.width; rowHeight = it.height }, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Tab.entries.forEach { t ->
                // 0 = bajo la píldora, 1 = lejos: el color se mezcla según lo cerca que esté.
                val near = 1f - abs(position - t.ordinal).coerceIn(0f, 1f)
                val fg = lerp(p.muted, p.bg, near)
                Row(
                    Modifier.weight(weights[t.ordinal]).clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(t) }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        t.glyph(), null, tint = fg,
                        modifier = Modifier.size(20.dp).graphicsLayer { val k = 1f + 0.08f * near; scaleX = k; scaleY = k },
                    )
                    AnimatedVisibility(
                        visible = t.ordinal == target,
                        enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                        exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start),
                    ) {
                        Text(
                            t.label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium, color = fg,
                            maxLines = 1, softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** Hueco al final de cada pantalla para que la barra flotante no tape el último contenido. */
@Composable
fun BottomBarSpace() {
    androidx.compose.foundation.layout.Spacer(Modifier.navigationBarsPadding().padding(bottom = 96.dp))
}
