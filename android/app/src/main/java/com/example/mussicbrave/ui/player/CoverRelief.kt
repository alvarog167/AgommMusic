package com.example.mussicbrave.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.drawable.BitmapDrawable
import android.media.FaceDetector
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.components.isLetterboxed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * El relieve de una portada: qué está delante y qué detrás, calculado en el móvil a partir del propio dibujo.
 * Con él, una malla deforma la imagen: lo de delante se balancea y se acerca, y el fondo ondea por detrás. Los
 * bordes no se mueven, así que la portada se ve siempre entera.
 *
 * [depth]: 0 = fondo, 1 = delante, en cada cruce de la malla. ([fx], [fy]): el centro de lo de delante.
 */
class CoverRelief(val depth: FloatArray, val fx: Float, val fy: Float) {

    /** Los cruces de la malla en el segundo [t], para un cuadrado de lado [side]. */
    fun place(t: Float, side: Float, out: FloatArray) {
        val start = (t / 1.5f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) } // arranca desde la portada quieta
        val camX = sin(t * 1.05f) * 0.050f * start
        val camY = sin(t * 0.73f + 0.6f) * 0.030f * start
        val turn = sin(t * 1.55f) * 0.050f * start
        val grow = (0.5f - 0.5f * cos(t * 1.25f)) * 0.060f * start
        val ground = fy + 0.32f // se balancea apoyado por abajo
        var k = 0
        for (row in 0..MESH) for (col in 0..MESH) {
            val u = col / MESH.toFloat(); val v = row / MESH.toFloat()
            val d = depth[row * (MESH + 1) + col]
            val edge = (minOf(u, v, 1 - u, 1 - v) / 0.16f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            val back = 1 - d
            val dx = camX * (d - 0.4f) + d * (-(v - ground) * turn + (u - fx) * grow) + back * 0.010f * start * sin(v * 9f + t * 1.9f)
            val dy = camY * (d - 0.4f) + d * ((u - fx) * turn + (v - ground) * grow) + back * 0.008f * start * cos(u * 8f + t * 1.6f)
            out[k++] = (u + dx * edge) * side
            out[k++] = (v + dy * edge) * side
        }
    }

    companion object {
        /** Casillas por lado de la malla. */
        const val MESH = 32
        const val POINTS = (MESH + 1) * (MESH + 1) * 2

        /** Lado de la miniatura en la que se busca el relieve. */
        const val SMALL = 64

        /**
         * Delante va lo que no se parece a los bordes, está hacia el centro y tiene detalle; y las caras, con su cuerpo.
         * [px]: la miniatura, en ARGB. [faces]: (x, y, tamaño) de cada cara, de 0 a 1.
         */
        fun of(px: IntArray, faces: List<Triple<Float, Float, Float>> = emptyList()): CoverRelief {
            val n = SMALL
            fun ch(i: Int, s: Int) = (px[i] shr s and 255) / 255f
            // El color de cada lado (el de abajo no: ahí suele estar el personaje)
            val sides = listOf<(Int, Int) -> Int>({ a, b -> b * n + a }, { a, b -> a * n + b }, { a, b -> a * n + n - 1 - b }).map { at ->
                val c = FloatArray(3)
                for (a in 0 until n) for (b in 0 until 5) { val i = at(a, b); c[0] += ch(i, 16); c[1] += ch(i, 8); c[2] += ch(i, 0) }
                c.map { it / (n * 5) }
            }
            var raw = FloatArray(n * n) { i ->
                val x = i % n; val y = i / n; val u = x / (n - 1f); val v = y / (n - 1f)
                val r = ch(i, 16); val g = ch(i, 8); val b = ch(i, 0)
                val odd = sides.minOf { (sr, sg, sb) -> sqrt((r - sr) * (r - sr) + (g - sg) * (g - sg) + (b - sb) * (b - sb)) }
                val right = if (x < n - 1) i + 1 else i; val down = if (y < n - 1) i + n else i
                val detail = abs(g - ch(right, 8)) + abs(g - ch(down, 8))
                val center = exp(-((u - 0.5f) * (u - 0.5f) + (v - 0.55f) * (v - 0.55f)) / 0.11f)
                (odd.coerceAtMost(0.8f) + 0.6f * detail.coerceAtMost(0.5f)) * (0.12f + 0.88f * center) + 0.22f * center
            }
            raw = stretch(blur(raw, n, 3))
            for ((x, y, s) in faces) for (i in raw.indices) {
                val u = (i % n) / (n - 1f); val v = (i / n) / (n - 1f)
                val head = exp(-(hypot(u - x, (v - y) * 0.85f) / (s * 1.3f)).let { it * it })
                val body = if (v > y) exp(-((u - x) / (s * (1.6f + (v - y) * 2f))).let { it * it }) * 0.9f else 0f
                raw[i] = maxOf(raw[i], head, body)
            }
            val soft = blur(blur(raw, n, 3), n, 2)
            val grid = FloatArray((MESH + 1) * (MESH + 1)) { k ->
                val x = (k % (MESH + 1)) * (n - 1) / MESH; val y = (k / (MESH + 1)) * (n - 1) / MESH
                soft[y * n + x]
            }
            var sum = 0.001f; var sx = 0.0005f; var sy = 0.0005f
            for (k in grid.indices) { val w = grid[k] * grid[k]; sum += w; sx += w * (k % (MESH + 1)) / MESH; sy += w * (k / (MESH + 1)) / MESH }
            return CoverRelief(grid, sx / sum, sy / sum)
        }

        /** Estira los valores de 0 a 1, sin contar los extremos. */
        private fun stretch(a: FloatArray): FloatArray {
            val s = a.sortedArray(); val low = s[s.size * 15 / 100]; val high = s[s.size * 93 / 100]
            if (high - low < 0.02f) return FloatArray(a.size) { 0.5f } // liso
            return FloatArray(a.size) { ((a[it] - low) / (high - low)).coerceIn(0f, 1f) }
        }

        private fun blur(a: FloatArray, n: Int, r: Int): FloatArray {
            fun pass(src: FloatArray, step: Int, other: Int) = FloatArray(src.size).also { out ->
                for (line in 0 until n) for (p in 0 until n) {
                    var sum = 0f
                    for (q in p - r..p + r) sum += src[line * other + q.coerceIn(0, n - 1) * step]
                    out[line * other + p * step] = sum / (2 * r + 1)
                }
            }
            return pass(pass(a, 1, n), n, 1)
        }
    }
}

/** Una portada lista para moverse: la imagen, cuadrada, y su relieve. */
class MovingArt(val image: Bitmap, val relief: CoverRelief)

suspend fun movingArt(c: Context, url: String): MovingArt? = withContext(Dispatchers.Default) {
    runCatching {
        val app = c.applicationContext
        suspend fun load(u: String) = ((app.imageLoader.execute(ImageRequest.Builder(app).data(u).allowHardware(false).size(900).build()) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        val big = hiResThumbnail(url)
        val full = load(big) ?: load(url) ?: return@runCatching null
        // El mismo recorte que la portada quieta, para que no se note el cambio
        val side = (minOf(full.width, full.height) / if (isLetterboxed(big)) 1.34f else 1f).toInt()
        val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        val small = Bitmap.createScaledBitmap(square, CoverRelief.SMALL, CoverRelief.SMALL, true)
        val px = IntArray(CoverRelief.SMALL * CoverRelief.SMALL).also { small.getPixels(it, 0, CoverRelief.SMALL, 0, 0, CoverRelief.SMALL, CoverRelief.SMALL) }
        MovingArt(square, CoverRelief.of(px, faces(square)))
    }.getOrNull()
}

/** Las caras, con el detector que trae Android: no hace falta conexión. */
private fun faces(art: Bitmap): List<Triple<Float, Float, Float>> = runCatching {
    val n = 256
    val b = Bitmap.createScaledBitmap(art, n, n, true).copy(Bitmap.Config.RGB_565, false)
    val found = arrayOfNulls<FaceDetector.Face>(4)
    val count = FaceDetector(n, n, found.size).findFaces(b, found)
    found.take(count).filterNotNull().filter { it.confidence() > 0.45f }.map { f ->
        val p = PointF().also(f::getMidPoint)
        Triple(p.x / n, p.y / n, (f.eyesDistance() * 1.4f / n).coerceIn(0.05f, 0.35f))
    }
}.getOrDefault(emptyList())
