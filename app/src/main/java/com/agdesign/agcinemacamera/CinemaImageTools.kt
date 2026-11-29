package com.agdesign.agcinemacamera

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class Lut3D private constructor(
    private val size: Int,
    private val values: Array<FloatArray>,
    private val domainMin: FloatArray,
    private val domainMax: FloatArray
) {
    fun apply(r: Float, g: Float, b: Float): Int {
        fun coord(v: Float, c: Int): Float =
            (((v - domainMin[c]) / (domainMax[c] - domainMin[c]).coerceAtLeast(0.00001f)) * (size - 1)).coerceIn(0f, (size - 1).toFloat())
        val cr = coord(r, 0); val cg = coord(g, 1); val cb = coord(b, 2)
        val r0 = floor(cr).toInt(); val g0 = floor(cg).toInt(); val b0 = floor(cb).toInt()
        val r1 = min(r0 + 1, size - 1); val g1 = min(g0 + 1, size - 1); val b1 = min(b0 + 1, size - 1)
        val fr = cr - r0; val fg = cg - g0; val fb = cb - b0
        fun at(ri: Int, gi: Int, bi: Int) = values[ri + gi * size + bi * size * size]
        val out = FloatArray(3)
        for (c in 0..2) {
            val c00 = at(r0,g0,b0)[c] * (1-fr) + at(r1,g0,b0)[c] * fr
            val c10 = at(r0,g1,b0)[c] * (1-fr) + at(r1,g1,b0)[c] * fr
            val c01 = at(r0,g0,b1)[c] * (1-fr) + at(r1,g0,b1)[c] * fr
            val c11 = at(r0,g1,b1)[c] * (1-fr) + at(r1,g1,b1)[c] * fr
            val low = c00 * (1-fg) + c10 * fg
            val high = c01 * (1-fg) + c11 * fg
            out[c] = (low * (1-fb) + high * fb).coerceIn(0f, 1f)
        }
        return (0xFF shl 24) or ((out[0]*255).toInt() shl 16) or ((out[1]*255).toInt() shl 8) or (out[2]*255).toInt()
    }

    companion object {
        fun parse(input: InputStream): Lut3D {
            var size = 0
            val minimum = floatArrayOf(0f,0f,0f)
            val maximum = floatArrayOf(1f,1f,1f)
            val rows = mutableListOf<FloatArray>()
            input.bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.substringBefore("#").trim()
                    if (line.isEmpty()) return@forEach
                    val parts = line.split(Regex("\\s+"))
                    when (parts[0].uppercase()) {
                        "TITLE" -> Unit
                        "LUT_3D_SIZE" -> size = parts.getOrNull(1)?.toIntOrNull() ?: 0
                        "DOMAIN_MIN" -> for (i in 0..2) minimum[i] = parts.getOrNull(i+1)?.toFloatOrNull() ?: 0f
                        "DOMAIN_MAX" -> for (i in 0..2) maximum[i] = parts.getOrNull(i+1)?.toFloatOrNull() ?: 1f
                        else -> if (parts.size >= 3) {
                            val triplet = parts.take(3).mapNotNull { it.toFloatOrNull() }
                            if (triplet.size == 3) rows.add(triplet.toFloatArray())
                        }
                    }
                }
            }
            require(size in 2..64) { "Tamanho 3D LUT não suportado." }
            require(rows.size == size * size * size) { "Quantidade de amostras .CUBE inválida." }
            require((0..2).all { maximum[it] > minimum[it] }) { "Domínio .CUBE inválido." }
            return Lut3D(size, rows.toTypedArray(), minimum, maximum)
        }
    }
}

object CinemaFrameProcessor {
    fun render(image: ImageProxy, lut: Lut3D?, assistMode: Int): Bitmap {
        val width = image.width
        val height = image.height
        val outWidth = min(480, width).coerceAtLeast(1)
        val outHeight = (height.toFloat() * outWidth / width).toInt().coerceAtLeast(1)
        val yp = image.planes[0]; val up = image.planes[1]; val vp = image.planes[2]
        val yb = yp.buffer; val ub = up.buffer; val vb = vp.buffer
        val pixels = IntArray(outWidth * outHeight)
        val lumas = FloatArray(outWidth * outHeight)
        for (oy in 0 until outHeight) {
            val sy = oy * height / outHeight
            for (ox in 0 until outWidth) {
                val sx = ox * width / outWidth
                val yi = sy * yp.rowStride + sx * yp.pixelStride
                val ui = (sy / 2) * up.rowStride + (sx / 2) * up.pixelStride
                val vi = (sy / 2) * vp.rowStride + (sx / 2) * vp.pixelStride
                val yy = ((yb.get(yi).toInt() and 255) - 16).coerceAtLeast(0) * 1.164f
                val u = (ub.get(ui).toInt() and 255) - 128
                val v = (vb.get(vi).toInt() and 255) - 128
                val r = ((yy + 1.596f * v) / 255f).coerceIn(0f,1f)
                val g = ((yy - 0.392f * u - 0.813f * v) / 255f).coerceIn(0f,1f)
                val b = ((yy + 2.017f * u) / 255f).coerceIn(0f,1f)
                val luma = (0.2126f*r + 0.7152f*g + 0.0722f*b).coerceIn(0f,1f)
                val index = oy * outWidth + ox
                lumas[index] = luma
                pixels[index] = lut?.apply(r,g,b) ?: ((0xFF shl 24) or ((r*255).toInt() shl 16) or ((g*255).toInt() shl 8) or (b*255).toInt())
            }
        }
        if (assistMode != 0) {
            for (y in 0 until outHeight) for (x in 0 until outWidth) {
                val i = y * outWidth + x
                val l = lumas[i]
                when (assistMode) {
                    1 -> if ((l > 0.88f || l < 0.035f) && ((x + y) % 10 < 4)) pixels[i] = 0xFFFF3B30.toInt()
                    2 -> {
                        val left = lumas[y*outWidth + max(0,x-1)]
                        val right = lumas[y*outWidth + min(outWidth-1,x+1)]
                        val up = lumas[max(0,y-1)*outWidth+x]
                        val down = lumas[min(outHeight-1,y+1)*outWidth+x]
                        if (abs(right-left) + abs(down-up) > 0.20f) pixels[i] = 0xFF00FF66.toInt()
                    }
                    3 -> pixels[i] = when {
                        l < 0.08f -> 0xFF382C8C.toInt()
                        l < 0.22f -> 0xFF2468C4.toInt()
                        l < 0.42f -> 0xFF24B8C8.toInt()
                        l < 0.68f -> 0xFF36B65A.toInt()
                        l < 0.84f -> 0xFFE8D43B.toInt()
                        l < 0.94f -> 0xFFFF922E.toInt()
                        else -> 0xFFE53935.toInt()
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, outWidth, outHeight, Bitmap.Config.ARGB_8888)
    }
}