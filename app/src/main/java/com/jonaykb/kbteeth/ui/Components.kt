package com.jonaykb.kbteeth.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = Kb.colors.surface,
    padding: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Kb.colors.muted) {
    Text(text.uppercase(), modifier, style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
fun GlyphBadge(glyph: ImageVector, tint: Color, size: Dp = 44.dp, background: Color = tint.copy(alpha = 0.14f)) {
    Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(glyph, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun KbButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Kb.colors.ink,
    contentColor: Color = Kb.colors.bg,
    glyph: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(if (enabled) color else color.copy(alpha = 0.25f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        glyph?.let { Icon(it, null, tint = contentColor, modifier = Modifier.size(18.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = contentColor)
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Kb.colors.ink) {
    Box(
        modifier
            .clip(CircleShape)
            .border(1.5.dp, color.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Selector de varias opciones en una píldora. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = Kb.colors
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(p.surfaceAlt).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, label ->
            val bg by animateColorAsState(if (i == selected) p.ink else Color.Transparent, label = "seg")
            val fg by animateColorAsState(if (i == selected) p.bg else p.muted, label = "segText")
            Box(
                Modifier.weight(1f).clip(CircleShape).background(bg).clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = fg)
            }
        }
    }
}

@Composable
private fun RoundGlyphButton(glyph: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val p = Kb.colors
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(p.surfaceAlt).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(glyph, null, tint = if (enabled) p.ink else p.muted.copy(alpha = 0.4f), modifier = Modifier.size(16.dp))
    }
}

/** Un número que se cambia con − y +, sin teclado. */
@Composable
fun Stepper(
    label: String,
    value: Int,
    display: (Int) -> String,
    step: Int,
    min: Int,
    max: Int,
    detail: String? = null,
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = Kb.colors.ink)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Kb.colors.muted) }
        }
        RoundGlyphButton(Glyphs.Minus, value > min) { onChange((value - step).coerceAtLeast(min)) }
        Text(
            display(value),
            Modifier.width(72.dp),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            color = Kb.colors.ink,
        )
        RoundGlyphButton(Glyphs.Plus, value < max) { onChange((value + step).coerceAtMost(max)) }
    }
}

@Composable
fun ToggleRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val p = Kb.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = p.ink)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.onAccent, checkedTrackColor = p.accent,
                uncheckedThumbColor = p.muted, uncheckedTrackColor = p.surfaceAlt, uncheckedBorderColor = p.line,
            ),
        )
    }
}

@Composable
fun Hairline() {
    Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).height(1.dp).background(Kb.colors.line))
}

/** Etiqueta pequeña con fondo, para datos sueltos. */
@Composable
fun Chip(text: String, color: Color = Kb.colors.ink, background: Color = Kb.colors.surfaceAlt) {
    Box(Modifier.clip(CircleShape).background(background).padding(horizontal = 12.dp, vertical = 7.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}
