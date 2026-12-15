package com.jonaykb.kbteeth.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.jonaykb.kbteeth.R

/** Paleta propia: papel cálido + tinta en claro, grafito en oscuro, y un verde menta de acento. */
@Immutable
data class Palette(
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val night: Color,
    /** Mediodía (después de comer). */
    val noon: Color,
    val warn: Color,
    val isDark: Boolean,
    /** Color de arriba del degradado del fondo; cambia con la hora (ver [atTime]). */
    val sky: Color = bg,
)

val LightPalette = Palette(
    bg = Color(0xFFF2EFE7),
    surface = Color(0xFFFBFAF6),
    surfaceAlt = Color(0xFFE6E1D5),
    ink = Color(0xFF15171C),
    muted = Color(0xFF6F6D67),
    line = Color(0xFFD9D3C5),
    accent = Color(0xFF0F9E7B),
    onAccent = Color(0xFFFFFFFF),
    night = Color(0xFF3341B5),
    noon = Color(0xFFB7790A),
    warn = Color(0xFFD24E2A),
    isDark = false,
)

val DarkPalette = Palette(
    bg = Color(0xFF0D0F12),
    surface = Color(0xFF16191E),
    surfaceAlt = Color(0xFF22262D),
    ink = Color(0xFFEDEBE5),
    muted = Color(0xFF8E9198),
    line = Color(0xFF2B3037),
    accent = Color(0xFF5BE0B3),
    onAccent = Color(0xFF05261B),
    night = Color(0xFF9AA5FF),
    noon = Color(0xFFF2C46B),
    warn = Color(0xFFFF7E5E),
    isDark = true,
)

/** Fondo y cielo en un minuto del día; entre dos puntos se mezclan. */
private class SkyKey(val minute: Int, bg: Long, sky: Long) {
    val bg = Color(bg)
    val sky = Color(sky)
}

private val LightSky = listOf(
    SkyKey(0, 0xFFE0DEE6, 0xFFB7BEE0),           // noche, azulado
    SkyKey(5 * 60 + 30, 0xFFE2DFE5, 0xFFC2C5E3), // antes del amanecer
    SkyKey(7 * 60 + 30, 0xFFF3EDE2, 0xFFF8D5B4), // amanecer, cálido
    SkyKey(12 * 60, 0xFFF2EFE7, 0xFFCFEADB),     // mediodía, fresco con algo de menta
    SkyKey(17 * 60 + 30, 0xFFF2EEE5, 0xFFEEE0CB),
    SkyKey(20 * 60, 0xFFEDE2D4, 0xFFF3BD99),     // atardecer, ámbar
    SkyKey(22 * 60, 0xFFE3E0E6, 0xFFBEC3E2),     // anochece
)

private val DarkSky = listOf(
    SkyKey(0, 0xFF06070A, 0xFF111A36),
    SkyKey(5 * 60 + 30, 0xFF08090D, 0xFF1B2040),
    SkyKey(7 * 60 + 30, 0xFF111316, 0xFF3D2B21),
    SkyKey(12 * 60, 0xFF16191D, 0xFF1B3B31),
    SkyKey(17 * 60 + 30, 0xFF14171B, 0xFF2B2B36),
    SkyKey(20 * 60, 0xFF120F12, 0xFF46242A),
    SkyKey(22 * 60, 0xFF0A0B0F, 0xFF161C3A),
)

/** La paleta con el fondo del momento del día ([minute] desde las 00:00). */
fun Palette.atTime(minute: Int): Palette {
    val keys = if (isDark) DarkSky else LightSky
    val m = minute.mod(24 * 60)
    val i = keys.indexOfLast { it.minute <= m }
    val a = keys[i]
    val b = keys.getOrElse(i + 1) { keys[0] }
    val span = (if (b.minute > a.minute) b.minute else b.minute + 24 * 60) - a.minute
    val t = (m - a.minute).toFloat() / span
    // Suavizado para que el cambio no se note a saltos entre tramos.
    val e = t * t * (3 - 2 * t)
    return copy(bg = lerp(a.bg, b.bg, e), sky = lerp(a.sky, b.sky, e))
}

/** Fondo de pantalla: el cielo arriba que se funde con el fondo hacia la mitad. */
fun Modifier.skyBackground(p: Palette) =
    background(Brush.verticalGradient(0f to p.sky, 0.7f to p.bg))

/** Color de cada momento del día. */
fun Palette.colorOf(kind: com.jonaykb.kbteeth.data.Kind): Color = when (kind) {
    com.jonaykb.kbteeth.data.Kind.MORNING -> accent
    com.jonaykb.kbteeth.data.Kind.MIDDAY -> noon
    com.jonaykb.kbteeth.data.Kind.NIGHT -> night
}

val LocalPalette = staticCompositionLocalOf { LightPalette }

object Kb {
    val colors: Palette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: Int) =
    Font(res, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Space Grotesk para números y títulos. */
val Display = FontFamily(
    variable(R.font.space_grotesk, 400),
    variable(R.font.space_grotesk, 500),
    variable(R.font.space_grotesk, 600),
    variable(R.font.space_grotesk, 700),
)

/** Manrope para el texto. */
val Body = FontFamily(
    variable(R.font.manrope, 400),
    variable(R.font.manrope, 500),
    variable(R.font.manrope, 600),
    variable(R.font.manrope, 700),
    variable(R.font.manrope, 800),
)

private val KbTypography = Typography(
    displayLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 76.sp, lineHeight = 76.sp, letterSpacing = (-3).sp),
    displayMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 52.sp, lineHeight = 54.sp, letterSpacing = (-1.6).sp),
    displaySmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 42.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.9).sp),
    headlineSmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp),
)

/**
 * @param minute minuto del día para teñir el fondo según la hora, o null para el fondo fijo.
 */
@Composable
fun KbTheme(dark: Boolean, minute: Int? = null, content: @Composable () -> Unit) {
    val base = (if (dark) DarkPalette else LightPalette).let { if (minute != null) it.atTime(minute) else it }
    val bg by animateColorAsState(base.bg, tween(1_200), label = "bg")
    val sky by animateColorAsState(base.sky, tween(1_200), label = "sky")
    val p = base.copy(bg = bg, sky = sky)
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = p.onAccent, secondary = p.night,
            background = p.bg, onBackground = p.ink, surface = p.surface, onSurface = p.ink,
            surfaceVariant = p.surfaceAlt, onSurfaceVariant = p.muted, outline = p.line, error = p.warn,
            surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceAlt, surfaceContainerHighest = p.surfaceAlt,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = p.onAccent, secondary = p.night,
            background = p.bg, onBackground = p.ink, surface = p.surface, onSurface = p.ink,
            surfaceVariant = p.surfaceAlt, onSurfaceVariant = p.muted, outline = p.line, error = p.warn,
            surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceAlt, surfaceContainerHighest = p.surfaceAlt,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = KbTypography, content = content)
    }
}
