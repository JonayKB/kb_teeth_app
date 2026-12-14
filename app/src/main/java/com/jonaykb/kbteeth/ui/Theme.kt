package com.jonaykb.kbteeth.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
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

@Composable
fun KbTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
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
