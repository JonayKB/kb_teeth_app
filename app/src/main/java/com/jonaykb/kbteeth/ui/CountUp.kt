package com.jonaykb.kbteeth.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Si la pestaña que contiene esto es la que se ve. Las vecinas ya están compuestas en el pager,
 * así que sin esto las animaciones de entrada terminarían antes de llegar a verlas.
 */
val LocalPageVisible = compositionLocalOf { true }

/**
 * Número que sube desde 0 cuando la pantalla se hace visible y que, si cambia estando a la vista
 * (un lavado nuevo), pasa del valor anterior al nuevo.
 */
@Composable
fun countUp(value: Int): Int {
    val visible = LocalPageVisible.current
    val anim = remember { Animatable(0f) }
    LaunchedEffect(visible, value) {
        if (!visible) {
            anim.snapTo(0f)
            return@LaunchedEffect
        }
        // Los números grandes tardan algo más, sin pasar de un segundo y poco.
        val ms = (450 + 18 * abs(value - anim.value)).toInt().coerceAtMost(1_200)
        anim.animateTo(value.toFloat(), tween(ms, easing = FastOutSlowInEasing))
    }
    return anim.value.roundToInt()
}
