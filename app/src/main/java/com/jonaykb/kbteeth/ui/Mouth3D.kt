package com.jonaykb.kbteeth.ui

import android.graphics.Paint
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Animación 3D de la boca dibujada con un motor 3D mínimo propio:
 * mallas de "squircle" (cubos redondeados) para dientes, encías, lengua y cepillo,
 * cámara en perspectiva, luz difusa + brillo, y orden de pintor por triángulo.
 * Ejes: x = tu derecha (como en el espejo), y = arriba, z = hacia delante (fuera de la boca).
 */

private data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
    infix fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V3) = V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun len() = sqrt(this dot this)
    fun norm(): V3 = len().let { if (it == 0f) this else this * (1f / it) }
}

private val UP = V3(0f, 1f, 0f)

/** Malla triangular: posiciones y normales (xyz), color base por vértice e índices. */
private class Mesh(val pos: FloatArray, val nrm: FloatArray, val col: IntArray, val idx: IntArray)

private class MeshBuilder {
    private val pos = ArrayList<Float>()
    private val nrm = ArrayList<Float>()
    private val col = ArrayList<Int>()
    private val idx = ArrayList<Int>()

    /** Cubo redondeado (superelipsoide) con semiejes [half] en la base (bx, by, bz). */
    fun squircle(c: V3, half: V3, bx: V3, by: V3, bz: V3, color: Int, e: Float = 4f, lat: Int = 6, lon: Int = 10) {
        val base = pos.size / 3
        for (i in 0..lat) {
            val th = -PI / 2 + PI * i / lat
            for (j in 0 until lon) {
                val ps = 2 * PI * j / lon
                val d = V3((cos(th) * cos(ps)).toFloat(), sin(th).toFloat(), (cos(th) * sin(ps)).toFloat())
                val l = (abs(d.x).pow(e) + abs(d.y).pow(e) + abs(d.z).pow(e)).pow(1f / e)
                val v = d * (1f / l)
                val g = V3(
                    sign(v.x) * abs(v.x).pow(e - 1) / half.x,
                    sign(v.y) * abs(v.y).pow(e - 1) / half.y,
                    sign(v.z) * abs(v.z).pow(e - 1) / half.z,
                ).norm()
                val p = c + bx * (v.x * half.x) + by * (v.y * half.y) + bz * (v.z * half.z)
                val n = (bx * g.x + by * g.y + bz * g.z).norm()
                pos += p.x; pos += p.y; pos += p.z
                nrm += n.x; nrm += n.y; nrm += n.z
                col += color
            }
        }
        for (i in 0 until lat) for (j in 0 until lon) {
            val a = base + i * lon + j
            val b = base + i * lon + (j + 1) % lon
            val cc = base + (i + 1) * lon + j
            val d = base + (i + 1) * lon + (j + 1) % lon
            idx += a; idx += b; idx += cc
            idx += b; idx += d; idx += cc
        }
    }

    fun build() = Mesh(pos.toFloatArray(), nrm.toFloatArray(), col.toIntArray(), idx.toIntArray())
}

/** Un diente de la arcada: centro en el plano xz, tangente, normal hacia fuera y medidas. */
private data class Tooth(val c: V3, val t: V3, val n: V3, val w: Float, val d: Float, val h: Float, val side: Int, val k: Int)

private const val GAP = 0.45f

/** Medidas de incisivo central → segundo molar. */
private val WIDTHS = floatArrayOf(0.85f, 0.7f, 0.75f, 0.7f, 0.7f, 1.0f, 0.95f)
private val DEPTHS = floatArrayOf(0.45f, 0.45f, 0.6f, 0.75f, 0.75f, 0.95f, 0.9f)
private val HEIGHTS = floatArrayOf(1.0f, 0.92f, 1.08f, 0.88f, 0.84f, 0.78f, 0.74f)

/** Dientes de media arcada colocados por longitud de arco sobre una parábola z = 2 - 0.28 x². */
private val HALF_ARCH: List<Tooth> = run {
    fun f(x: Float) = 2.0f - 0.28f * x * x
    val samples = ArrayList<Pair<Float, Float>>() // (x, s)
    var s = 0f
    var x = 0f
    samples += 0f to 0f
    while (x < 5f) {
        val nx = x + 0.01f
        s += sqrt(0.01f * 0.01f + (f(nx) - f(x)).let { it * it })
        x = nx
        samples += x to s
    }
    var acc = 0f
    WIDTHS.indices.map { k ->
        val target = acc + WIDTHS[k] / 2f
        acc += WIDTHS[k]
        val px = samples.first { it.second >= target }.first
        val slope = -0.56f * px
        val t = V3(1f, 0f, slope).norm()
        val n = V3(-slope, 0f, 1f).norm()
        Tooth(V3(px, 0f, f(px)), t, n, WIDTHS[k] * 0.92f, DEPTHS[k], HEIGHTS[k], 1, k)
    }
}

/** Arcada completa: lado derecho (x > 0) y su reflejo. */
private val ARCH: List<Tooth> = HALF_ARCH + HALF_ARCH.map {
    it.copy(c = V3(-it.c.x, 0f, it.c.z), t = V3(it.t.x, 0f, -it.t.z), n = V3(-it.n.x, 0f, it.n.z), side = -1)
}

private fun lerpColor(a: Int, b: Int, f: Float): Int {
    val g = f.coerceIn(0f, 1f)
    fun ch(s: Int) = (((a shr s) and 0xFF) + (((b shr s) and 0xFF) - ((a shr s) and 0xFF)) * g).toInt()
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

private const val IVORY = 0xFFF4EFE3.toInt()
private const val PLAQUE = 0xFFDCC27A.toInt()
private const val GUM = 0xFFE2898A.toInt()
private const val TONGUE = 0xFFD9737A.toInt()

/** Malla de una arcada (dientes + encía). Los de la zona activa van de "sucio" a limpio con [clean]. */
private fun archMesh(upper: Boolean, activeSide: Int?, clean: Float): Mesh {
    val mb = MeshBuilder()
    val sgn = if (upper) 1f else -1f
    ARCH.forEach { th ->
        val active = activeSide != null && th.side == activeSide
        val color = if (active) lerpColor(PLAQUE, IVORY, clean) else IVORY
        val crownC = th.c + UP * (sgn * (GAP + th.h / 2f))
        mb.squircle(crownC, V3(th.w / 2f, th.h / 2f, th.d / 2f), th.t, UP, th.n, color, e = 3.2f)
        val gumC = th.c + UP * (sgn * (GAP + th.h + 0.12f))
        mb.squircle(gumC, V3(th.w * 0.62f, 0.3f, th.d * 0.68f), th.t, UP, th.n, GUM, e = 2.6f, lat = 4, lon = 8)
    }
    return mb.build()
}

private fun tongueMesh(): Mesh = MeshBuilder().apply {
    squircle(V3(0f, -GAP - 0.35f, 0.1f), V3(1.25f, 0.4f, 1.9f), V3(1f, 0f, 0f), UP, V3(0f, 0f, 1f), TONGUE, e = 2.2f, lat = 8, lon = 14)
}.build()

/** Cepillo: cerdas en [contact] apuntando en [bristle], mango hacia [handle]. */
private fun brushMesh(contact: V3, bristle: V3, handle: V3, ink: Int, accent: Int): Mesh {
    val b = bristle.norm()
    val hx = (handle - b * (handle dot b)).norm()
    val by = b * -1f
    val bz = hx cross by
    val mb = MeshBuilder()
    val bristleC = contact - b * 0.18f + hx * 0.25f
    mb.squircle(bristleC, V3(0.55f, 0.18f, 0.24f), hx, by, bz, accent, e = 6f, lat = 4, lon = 8)
    val headC = contact - b * 0.46f + hx * 0.25f
    mb.squircle(headC, V3(0.62f, 0.11f, 0.27f), hx, by, bz, ink, e = 4f, lat = 4, lon = 8)
    val handleC = headC + hx * 2.4f + by * 0.12f
    mb.squircle(handleC, V3(1.8f, 0.09f, 0.14f), hx, by, bz, ink, e = 4f, lat = 4, lon = 8)
    return mb.build()
}

/** Interpola posición, tangente y normal entre los centros de los dientes del lado [side]. */
private fun along(side: Int, kf: Float): Triple<V3, V3, V3> {
    val teeth = ARCH.filter { it.side == side }
    val i = kf.toInt().coerceIn(0, teeth.size - 2)
    val f = (kf - i).coerceIn(0f, 1f)
    val a = teeth[i]
    val b = teeth[i + 1]
    fun mix(p: V3, q: V3) = p + (q - p) * f
    return Triple(mix(a.c, b.c), mix(a.t, b.t).norm(), mix(a.n, b.n).norm())
}

/** Dibuja triángulos ordenados de atrás a delante con sombreado por vértice. */
private class Renderer {
    private val paint = Paint().apply { isAntiAlias = true }
    private val path = android.graphics.Path()

    fun draw(scope: DrawScope, meshes: List<Mesh>, eye: V3, target: V3) {
        val f = (target - eye).norm()
        val r = (f cross UP).norm()
        val u = r cross f
        val light = ((eye - target).norm() + V3(0.3f, 0.8f, 0.2f)).norm()
        val half = (light + (eye - target).norm()).norm()
        val w = scope.size.width
        val h = scope.size.height
        val focal = minOf(w, h) * 1.25f

        val total = meshes.sumOf { it.idx.size / 3 }
        val keys = LongArray(total)
        val sx = FloatArray(meshes.sumOf { it.pos.size / 3 })
        val sy = FloatArray(sx.size)
        val sz = FloatArray(sx.size)
        val sc = IntArray(sx.size)
        var vbase = 0
        var t = 0
        val bases = IntArray(meshes.size)
        meshes.forEachIndexed { mi, m ->
            bases[mi] = vbase
            val nv = m.pos.size / 3
            for (v in 0 until nv) {
                val p = V3(m.pos[v * 3], m.pos[v * 3 + 1], m.pos[v * 3 + 2]) - eye
                val z = p dot f
                sz[vbase + v] = z
                sx[vbase + v] = w / 2f + focal * (p dot r) / z
                sy[vbase + v] = h / 2f - focal * (p dot u) / z
                val n = V3(m.nrm[v * 3], m.nrm[v * 3 + 1], m.nrm[v * 3 + 2])
                val diff = maxOf(0f, n dot light)
                val spec = maxOf(0f, n dot half).pow(28) * 0.35f
                val k = 0.42f + 0.62f * diff
                val c = m.col[v]
                fun ch(s: Int) = (((c shr s) and 0xFF) * k + 255 * spec).toInt().coerceIn(0, 255)
                sc[vbase + v] = (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
            }
            for (i in 0 until m.idx.size / 3) {
                val a = vbase + m.idx[i * 3]
                val b = vbase + m.idx[i * 3 + 1]
                val c = vbase + m.idx[i * 3 + 2]
                val depth = (sz[a] + sz[b] + sz[c]) / 3f
                // Clave ordenable: profundidad (más lejos primero) + índice del triángulo.
                val key = (-depth * 1000f).toInt().toLong() + (1L shl 31)
                keys[t] = (key shl 32) or ((mi.toLong() shl 24) or i.toLong())
                t++
            }
            vbase += nv
        }
        java.util.Arrays.sort(keys)

        val useVertices = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val verts = FloatArray(total * 6)
        val cols = IntArray(total * 3)
        var n = 0
        for (key in keys) {
            val mi = ((key shr 24) and 0x7F).toInt()
            val i = (key and 0xFFFFFF).toInt()
            val m = meshes[mi]
            val a = bases[mi] + m.idx[i * 3]
            val b = bases[mi] + m.idx[i * 3 + 1]
            val c = bases[mi] + m.idx[i * 3 + 2]
            if (sz[a] <= 0.1f || sz[b] <= 0.1f || sz[c] <= 0.1f) continue
            val area = (sx[b] - sx[a]) * (sy[c] - sy[a]) - (sx[c] - sx[a]) * (sy[b] - sy[a])
            if (area <= 0f) continue // cara de espaldas
            for ((j, v) in intArrayOf(a, b, c).withIndex()) {
                verts[n * 6 + j * 2] = sx[v]
                verts[n * 6 + j * 2 + 1] = sy[v]
                cols[n * 3 + j] = sc[v]
            }
            n++
        }
        scope.drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            if (useVertices) {
                nc.drawVertices(
                    android.graphics.Canvas.VertexMode.TRIANGLES, n * 6, verts, 0,
                    null, 0, cols, 0, null, 0, 0, paint,
                )
            } else {
                for (k in 0 until n) {
                    path.reset()
                    path.moveTo(verts[k * 6], verts[k * 6 + 1])
                    path.lineTo(verts[k * 6 + 2], verts[k * 6 + 3])
                    path.lineTo(verts[k * 6 + 4], verts[k * 6 + 5])
                    path.close()
                    paint.color = cols[k * 3]
                    nc.drawPath(path, paint)
                }
            }
        }
    }
}

private fun pingPong(t: Float, period: Float): Float {
    val x = (t / period) % 1f
    return if (x < 0.5f) x * 2f else 2f - x * 2f
}

/**
 * Boca en 3D para un paso del cepillado: la cámara gira hacia la zona, los dientes de la zona
 * pasan de amarillentos a limpios según avanza el paso ([progress]) y el cepillo hace el
 * movimiento recomendado.
 */
@Composable
fun Mouth3D(quadrant: Int, surface: Surface, progress: Float, modifier: Modifier = Modifier, animate: Boolean = true) {
    val p = Kb.colors
    val ink = p.ink.toArgb()
    val accent = p.accent.toArgb()
    val side = if (quadrant == 0 || quadrant == 3) 1 else -1
    val renderer = remember { Renderer() }

    // Al pausar se congela el cepillo y al seguir continúa desde donde estaba.
    val time by produceState(0f, animate) {
        if (!animate) return@produceState
        val base = value
        val start = System.nanoTime()
        while (true) androidx.compose.runtime.withFrameNanos { value = base + (it - start) / 1e9f }
    }

    val cleanStep = (progress * 10f).toInt() / 10f // recalcular la malla solo cada 10 %
    val upperMesh = remember(quadrant, surface, cleanStep) {
        archMesh(true, if (quadrant in 0..1) side else null, cleanStep)
    }
    val lowerMesh = remember(quadrant, surface, cleanStep) {
        archMesh(false, if (quadrant in 2..3) side else null, cleanStep)
    }
    val tongue = remember { tongueMesh() }

    // Medio de la zona (del canino al segundo molar) para apuntar la cámara.
    val mid = ARCH.filter { it.side == side && it.k >= 2 }.let { list ->
        list.fold(V3(0f, 0f, 0f)) { acc, t -> acc + t.c } * (1f / list.size)
    }
    val sgn = if (quadrant in 0..1) 1f else -1f
    val outwardYaw = Math.toDegrees(atan2(mid.x.toDouble(), mid.z.toDouble())).toFloat()
    data class Cam(val yaw: Float, val pitch: Float, val dist: Float, val tx: Float, val ty: Float, val tz: Float)
    val cam = when (surface) {
        Surface.OUTER -> Cam(outwardYaw, -14f * sgn, 6.0f, mid.x * 0.9f, sgn * (GAP + 0.3f), mid.z)
        Surface.INNER -> Cam(outwardYaw + 180f * side, -48f * sgn, 6.4f, mid.x * 0.8f, sgn * (GAP + 0.4f), mid.z)
        Surface.CHEWING -> Cam(outwardYaw * 0.6f, -68f * sgn, 5.4f, mid.x, sgn * GAP, mid.z)
        Surface.TONGUE -> Cam(0f, 48f, 6.6f, 0f, -GAP - 0.3f, 0.3f)
    }
    val spec = tween<Float>(900)
    val yaw by animateFloatAsState(cam.yaw, spec, label = "yaw")
    val pitch by animateFloatAsState(cam.pitch, spec, label = "pitch")
    val dist by animateFloatAsState(cam.dist, spec, label = "dist")
    val tx by animateFloatAsState(cam.tx, spec, label = "tx")
    val ty by animateFloatAsState(cam.ty, spec, label = "ty")
    val tz by animateFloatAsState(cam.tz, spec, label = "tz")

    Canvas(modifier) {
        val sway = sin(time * 0.6f) * 5f
        val yr = Math.toRadians((yaw + sway).toDouble())
        val pr = Math.toRadians(pitch.toDouble())
        val target = V3(tx, ty, tz)
        val eye = target + V3(
            (cos(pr) * sin(yr)).toFloat(), sin(pr).toFloat(), (cos(pr) * cos(yr)).toFloat(),
        ) * dist

        val meshes = ArrayList<Mesh>()
        when (surface) {
            Surface.OUTER -> { meshes += upperMesh; meshes += lowerMesh }
            Surface.INNER, Surface.CHEWING -> meshes += if (quadrant in 0..1) upperMesh else lowerMesh
            Surface.TONGUE -> { meshes += lowerMesh; meshes += tongue }
        }

        // Cepillo: barre la zona de delante a atrás y hace el movimiento de cada cara.
        val kf = 1.5f + 4.8f * pingPong(time, 6f)
        val (c, tan, n) = along(side, kf)
        val tooth = ARCH.first { it.side == side && it.k == kf.toInt().coerceIn(0, 6) }
        val gumY = sgn * (GAP + tooth.h)
        val front = tan * (-side.toFloat())
        val w = time * 2 * PI.toFloat() * 1.6f
        val brush = when (surface) {
            Surface.OUTER -> {
                val bristle = (n * -1f + UP * sgn).norm()
                val circle = (tan * cos(w) + UP * sin(w)) * 0.07f
                brushMesh(c + n * (tooth.d / 2f + 0.04f) + UP * (gumY - sgn * 0.18f) + circle, bristle, front + n * 0.6f, ink, accent)
            }
            Surface.INNER -> {
                val bristle = (n + UP * sgn).norm()
                val circle = (tan * cos(w) + UP * sin(w)) * 0.07f
                brushMesh(c - n * (tooth.d / 2f + 0.04f) + UP * (gumY - sgn * 0.18f) + circle, bristle, front - UP * sgn * 0.5f, ink, accent)
            }
            Surface.CHEWING -> {
                val bristle = UP * sgn
                val scrub = tan * (sin(w * 1.4f) * 0.16f)
                brushMesh(c + UP * (sgn * (GAP - 0.02f)) + scrub, bristle, front, ink, accent)
            }
            Surface.TONGUE -> {
                val z = 1.3f - 2.2f * ((time / 1.4f) % 1f)
                brushMesh(V3(0f, -GAP + 0.08f, z), UP * -1f, V3(0f, 0.2f, 1f), ink, accent)
            }
        }
        meshes += brush
        renderer.draw(this, meshes, eye, target)
    }
}
