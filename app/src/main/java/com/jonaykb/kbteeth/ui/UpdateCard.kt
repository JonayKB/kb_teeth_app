package com.jonaykb.kbteeth.ui

import com.jonaykb.kbteeth.R
import com.jonaykb.kbteeth.str

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jonaykb.kbteeth.update.Release
import com.jonaykb.kbteeth.update.UpdateState
import com.jonaykb.kbteeth.update.Updater

/** Hay algo que enseñar en Hoy: una versión nueva o una descarga en marcha. */
fun UpdateState.worthShowing() = this is UpdateState.Available || this is UpdateState.Downloading ||
    this is UpdateState.Installing || (this is UpdateState.Failed && release != null)

private val UpdateState.release: Release?
    get() = when (this) {
        is UpdateState.Available -> release
        is UpdateState.Downloading -> release
        is UpdateState.Installing -> release
        is UpdateState.Failed -> release
        else -> null
    }

/** Tarjeta de la versión nueva, en Hoy. */
@Composable
fun UpdateBanner(state: UpdateState) {
    val p = Kb.colors
    val r = state.release ?: return
    Panel(color = p.accent.copy(alpha = 0.12f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GlyphBadge(Glyphs.Download, p.accent)
            Column(Modifier.weight(1f)) {
                Text(str(R.string.update_new), style = MaterialTheme.typography.titleMedium, color = p.ink)
                Text(
                    str(R.string.update_build, r.versionName, r.build),
                    style = MaterialTheme.typography.bodySmall, color = p.muted,
                )
            }
        }
        if (r.notes.isNotBlank()) {
            Text(r.notes, style = MaterialTheme.typography.bodyMedium, color = p.ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        UpdateAction(state, r)
    }
}

/** Sección de Ajustes: versión instalada y botón para buscar a mano. */
@Composable
fun UpdateSection(state: UpdateState) {
    val p = Kb.colors
    val context = LocalContext.current
    Panel {
        SectionTitle(Glyphs.Download, str(R.string.update_title))
        val local = if (Updater.installedBuild == 0) str(R.string.update_local) else str(R.string.update_build_n, Updater.installedBuild)
        Text(str(R.string.update_have, Updater.installedName, local), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        when (state) {
            is UpdateState.Idle -> KbButton(str(R.string.update_check), { Updater.check(context) }, Modifier.fillMaxWidth())
            is UpdateState.Checking -> KbButton(str(R.string.update_checking), {}, Modifier.fillMaxWidth(), enabled = false)
            is UpdateState.UpToDate -> {
                Text(str(R.string.update_latest), style = MaterialTheme.typography.bodyMedium, color = p.accent)
                GhostButton(str(R.string.update_check_again), { Updater.check(context) }, Modifier.fillMaxWidth())
            }
            is UpdateState.Failed -> if (state.release == null) {
                Text(state.message, style = MaterialTheme.typography.bodySmall, color = p.warn)
                GhostButton(str(R.string.update_retry), { Updater.check(context) }, Modifier.fillMaxWidth())
            } else UpdateAction(state, state.release)
            else -> {
                val r = state.release ?: return@Panel
                Text(str(R.string.update_available, r.versionName, r.build), style = MaterialTheme.typography.titleMedium, color = p.ink)
                UpdateAction(state, r)
            }
        }
    }
}

@Composable
private fun UpdateAction(state: UpdateState, r: Release) {
    val p = Kb.colors
    val context = LocalContext.current
    when (state) {
        is UpdateState.Downloading -> {
            val shown by animateFloatAsState(state.progress, label = "download")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.18f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(CircleShape).background(p.accent))
                }
                Text(str(R.string.update_downloading, (state.progress * 100).toInt()), style = MaterialTheme.typography.labelMedium, color = p.muted)
            }
        }
        is UpdateState.Installing ->
            Text(str(R.string.update_installing), style = MaterialTheme.typography.bodySmall, color = p.muted)
        else -> {
            if (state is UpdateState.Failed) Text(state.message, style = MaterialTheme.typography.bodySmall, color = p.warn)
            KbButton(
                if (state is UpdateState.Failed) str(R.string.update_retry) else str(R.string.update_install),
                { Updater.install(context, r) },
                Modifier.fillMaxWidth(),
                color = p.accent, contentColor = p.onAccent, glyph = Glyphs.Download,
            )
        }
    }
}
