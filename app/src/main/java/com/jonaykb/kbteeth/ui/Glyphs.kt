package com.jonaykb.kbteeth.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Gráficos vectoriales dibujados para la app (trazo de 1.8 sobre una rejilla de 24). */
object Glyphs {
    private fun glyph(name: String, vararg paths: String, filled: Set<Int> = emptySet()): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEachIndexed { i, d ->
            if (i in filled) {
                b.addPath(addPathNodes(d), fill = SolidColor(Color.Black))
            } else {
                b.addPath(
                    addPathNodes(d),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }
        return b.build()
    }

    val Sun by lazy {
        glyph(
            "sun",
            "M16,12 A4,4 0 1,1 8,12 A4,4 0 1,1 16,12 Z",
            "M12,2.5v2.2 M12,19.3v2.2 M2.5,12h2.2 M19.3,12h2.2 M5.3,5.3l1.6,1.6 M17.1,17.1l1.6,1.6 M5.3,18.7l1.6,-1.6 M17.1,6.9l1.6,-1.6",
        )
    }
    val Plate by lazy {
        glyph(
            "plate",
            "M20.5,13 A6.5,6.5 0 1,1 7.5,13 A6.5,6.5 0 1,1 20.5,13 Z M17,13 A3,3 0 1,1 11,13 A3,3 0 1,1 17,13 Z",
            "M2.5,4v4 M4.5,4v4 M2.5,8a1,1 0 0,0 2,0 M3.5,9v11",
        )
    }
    fun of(kind: com.jonaykb.kbteeth.data.Kind) = when (kind) {
        com.jonaykb.kbteeth.data.Kind.MORNING -> Sun
        com.jonaykb.kbteeth.data.Kind.MIDDAY -> Plate
        com.jonaykb.kbteeth.data.Kind.NIGHT -> Moon
    }
    val Moon by lazy { glyph("moon", "M20,14.5 A8,8 0 1,1 9.5,4 A6.5,6.5 0 0,0 20,14.5 Z") }
    val Alarm by lazy {
        glyph("alarm", "M19,13 A7,7 0 1,1 5,13 A7,7 0 1,1 19,13 Z", "M12,9.5V13l2.5,1.8 M4,5.8l3,-2.6 M20,5.8l-3,-2.6")
    }
    val Bed by lazy {
        glyph("bed", "M3,18.5V6.5 M3,14.5h18v4 M21,14.5v-1.5a3.5,3.5 0 0,0 -3.5,-3.5H11v5", "M8.5,11.8 A1.8,1.8 0 1,1 4.9,11.8 A1.8,1.8 0 1,1 8.5,11.8 Z")
    }
    val Tag by lazy {
        glyph(
            "tag",
            "M9,7.5 A6,6 0 0,1 9,16.5 M12.5,5 A9.5,9.5 0 0,1 12.5,19 M16,3 A12,12 0 0,1 16,21",
            "M7,12 A1.6,1.6 0 1,1 3.8,12 A1.6,1.6 0 1,1 7,12 Z",
            filled = setOf(1),
        )
    }
    /** Código QR: tres marcas de esquina y algunos módulos. */
    val Qr by lazy {
        glyph(
            "qr",
            "M4,4h6v6h-6z M14,4h6v6h-6z M4,14h6v6h-6z",
            "M6,6h2v2h-2z M16,6h2v2h-2z M6,16h2v2h-2z M13.5,13.5h3v3h-3z M17,17h3v3h-3z M17.5,13.5h2.5v2h-2.5z M13.5,18h2v2h-2z",
            filled = setOf(1),
        )
    }
    val Check by lazy { glyph("check", "M5,12.5l4.5,4.5L19,7.5") }
    val Cross by lazy { glyph("cross", "M6.5,6.5l11,11 M17.5,6.5l-11,11") }
    val Dial by lazy { glyph("dial", "M21,12 A9,9 0 1,1 3,12 A9,9 0 1,1 21,12 Z", "M12,7v5l3,2") }
    val Calendar by lazy { glyph("calendar", "M4.5,6.5h15v13h-15z M4.5,10.5h15 M8.5,4v4 M15.5,4v4") }
    val Sliders by lazy {
        glyph("sliders", "M4,7h9 M17,7h3 M4,17h3 M11,17h9", "M15,5v4 M9,15v4")
    }
    val Bell by lazy { glyph("bell", "M6,16.5V11a6,6 0 0,1 12,0v5.5l1.5,1.5h-15z M10,20.5a2,2 0 0,0 4,0") }
    val Battery by lazy { glyph("battery", "M3.5,8h15v8h-15z M21,10.5v3", "M6,10.5h6v3h-6z", filled = setOf(1)) }
    val Contrast by lazy {
        glyph(
            "contrast",
            "M21,12 A9,9 0 1,1 3,12 A9,9 0 1,1 21,12 Z",
            "M12,3 A9,9 0 0,1 12,21 Z",
            filled = setOf(1),
        )
    }
    val Warn by lazy { glyph("warn", "M12,4.5 L21,19.5 H3 Z M12,10v4.2 M12,17v0.1") }
    val Hourglass by lazy { glyph("hourglass", "M7,3.5h10 M7,20.5h10 M8,3.5c0,5 8,5 8,8.5s-8,3.5 -8,8.5 M16,3.5c0,5 -8,5 -8,8.5s8,3.5 8,8.5") }
    val Timer by lazy { glyph("timer", "M19,13.5 A7,7 0 1,1 5,13.5 A7,7 0 1,1 19,13.5 Z M12,13.5V10 M10,3h4 M12,3v3.5") }
    val Flame by lazy {
        glyph("flame", "M12,21c-3.9,0 -6.5,-2.6 -6.5,-6.2c0,-3.6 3,-5.3 3.6,-9.3c2,1.2 3.4,3.4 3.4,5.5c0.9,-0.6 1.6,-1.7 1.8,-3c2,1.6 4.2,4 4.2,6.8c0,3.6 -2.6,6.2 -6.5,6.2z")
    }
    /** Dos personas, para Amigos. */
    val People by lazy {
        glyph(
            "people",
            "M12.5,8 A3.5,3.5 0 1,1 5.5,8 A3.5,3.5 0 1,1 12.5,8 Z M2.5,19.5c0,-3.3 2.9,-5.5 6.5,-5.5s6.5,2.2 6.5,5.5",
            "M15.5,4.9 A3.2,3.2 0 0,1 15.5,11.1 M17.5,14.4c2.3,0.7 4,2.5 4,5.1",
        )
    }
    val Trophy by lazy {
        glyph(
            "trophy",
            "M7,4h10v5a5,5 0 0,1 -10,0z M7,6H4.5v1.5a3,3 0 0,0 3,3 M17,6h2.5v1.5a3,3 0 0,1 -3,3 M12,14v3.5 M8.5,20.5h7 M9.5,17.5h5v3h-5z",
        )
    }
    /** Gota, para el enjuague bucal. */
    val Drop by lazy { glyph("drop", "M12,3.5c3,4 6,7.4 6,10.8a6,6 0 0,1 -12,0c0,-3.4 3,-6.8 6,-10.8z M9.2,14.5a2.8,2.8 0 0,0 2.3,2.6") }
    val Pause by lazy { glyph("pause", "M9,6v12 M15,6v12") }
    val Play by lazy { glyph("play", "M8,5.5v13l10.5,-6.5z") }
    val Minus by lazy { glyph("minus", "M6,12h12") }
    val Plus by lazy { glyph("plus", "M12,6v12 M6,12h12") }
    val Archive by lazy { glyph("archive", "M4,5.5h16v4h-16z M5.5,9.5v9h13v-9 M10,13h4") }
    val Download by lazy { glyph("download", "M12,4v11 M7.5,10.5l4.5,4.5l4.5,-4.5 M5,19.5h14") }
    val Arrow by lazy { glyph("arrow", "M5,12h13 M13,7l5,5l-5,5") }
    val Tooth by lazy {
        glyph(
            "tooth",
            "M7,6.5 C7,4 9.5,3.2 11,4 C11.6,4.3 12.4,4.3 13,4 C14.5,3.2 17,4 17,6.5 C17,9.5 15.8,11 15.5,13.5 C15.2,16 15,20.5 13.8,20.5 C12.8,20.5 12.7,16.2 12,15 C11.3,16.2 11.2,20.5 10.2,20.5 C9,20.5 8.8,16 8.5,13.5 C8.2,11 7,9.5 7,6.5 Z",
        )
    }
}
