package app.luma.gallery.edit

import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow

/**
 * The sliders of «Ajustes» that are not a colour matrix, worked on raw pixels (0xAARRGGBB, row by row). Pure, tested.
 * Order: auto, exposure, blacks, highlights and shadows, vibrance, noise, clarity, sharpness, vignette. The colour
 * matrix of [ColorMath.adjust] goes after ([all] does both).
 */
object Tone {
    /** Everything in «Ajustes»: [pixels] then the colour matrix. */
    fun all(pixels: IntArray, w: Int, h: Int, a: Adjust): IntArray = matrix(pixels(pixels, w, h, a), ColorMath.adjust(a))

    /** Only the sliders that need the pixels; the rest of [a] is ignored. */
    fun pixels(src: IntArray, w: Int, h: Int, a: Adjust): IntArray {
        var px = src
        if (a.auto > 0f) {
            val (r, g, b) = Pixels.channelHistograms(px, step = 5)
            px = matrix(px, ColorMath.autoLevels(r, g, b, a.auto))
        }
        if (a.exposure != 0f || a.blacks != 0f) px = curve(px, levels(a.exposure, a.blacks))
        if (a.highlights != 0f || a.shadows != 0f) px = lightAndShade(px, a.highlights, a.shadows)
        if (a.vibrance != 0f) px = vibrance(px, a.vibrance)
        val short = minOf(w, h)
        if (a.denoise > 0f) px = denoise(px, w, h, a.denoise)
        if (a.clarity > 0f) px = unsharp(px, w, h, (short / 60).coerceAtLeast(2), a.clarity * 0.7f)
        if (a.sharpness > 0f) px = unsharp(px, w, h, 1, a.sharpness * 1.6f)
        if (a.vignette > 0f) px = vignette(px, w, h, a.vignette)
        return if (px === src) src.copyOf() else px
    }

    /** sRGB 0..255 → linear 0..1 and back. */
    fun toLinear(v: Int): Float { val c = v / 255f; return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f) }
    fun toSrgb(l: Float): Int {
        val c = l.coerceIn(0f, 1f)
        val s = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.pow(1f / 2.4f) - 0.055f
        return (s * 255f + 0.5f).toInt().coerceIn(0, 255)
    }

    /**
     * One table for every channel: exposure multiplies the light in linear space by 2^(2·[exposure]) (±2 stops);
     * [blacks] > 0 moves the black point up (up to 64: darker shadows), < 0 lifts the blacks (faded).
     */
    fun levels(exposure: Float, blacks: Float): IntArray {
        val gain = 2f.pow(exposure * 2f)
        val bp = blacks * 64f
        return IntArray(256) { v ->
            val e = toSrgb(toLinear(v) * gain).toFloat()
            val out = if (bp >= 0f) (e - bp) / (255f - bp) * 255f else -bp + e * (255f + bp) / 255f
            (out + 0.5f).toInt().coerceIn(0, 255)
        }
    }

    fun curve(px: IntArray, lut: IntArray) = IntArray(px.size) { i ->
        val c = px[i]
        (c and -0x1000000) or (lut[(c shr 16) and 255] shl 16) or (lut[(c shr 8) and 255] shl 8) or lut[c and 255]
    }

    /**
     * «Luces» and «Sombras»: the brightness of each pixel moved by a curve weighted by how bright it is (luces touch
     * the bright end, sombras the dark end), keeping its colour.
     */
    fun lightAndShade(px: IntArray, highlights: Float, shadows: Float): IntArray {
        val target = FloatArray(256) { l ->
            val x = l / 255f
            val shade = (1f - x).pow(2) * x * 4f      // peaks in the shadows, 0 at both ends
            val light = x.pow(2) * (1f - x) * 4f      // peaks in the highlights
            (x + shadows * 0.35f * shade + highlights * 0.35f * light).coerceIn(0f, 1f) * 255f
        }
        return IntArray(px.size) { i ->
            val c = px[i]
            val l = Pixels.luma(c)
            val t = target[l]
            if (l == 0) { val v = t.toInt(); (c and -0x1000000) or (v shl 16) or (v shl 8) or v }
            else {
                val k = t / l
                (c and -0x1000000) or (ch((c shr 16) and 255, k) shl 16) or (ch((c shr 8) and 255, k) shl 8) or ch(c and 255, k)
            }
        }
    }

    /** «Intensidad»: more colour where there is little (greys and soft tones), barely any on already strong colours. */
    fun vibrance(px: IntArray, amount: Float) = IntArray(px.size) { i ->
        val c = px[i]
        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        val max = maxOf(r, g, b); val min = minOf(r, g, b)
        val sat = if (max == 0) 0f else (max - min).toFloat() / max
        val k = 1f + amount * (1f - sat)
        val l = Pixels.luma(c).toFloat()
        (c and -0x1000000) or (mix(l, r, k) shl 16) or (mix(l, g, k) shl 8) or mix(l, b, k)
    }

    /**
     * «Ruido»: each pixel moves towards the blur around it, but only where the two are alike (an edge-preserving
     * blur, in the spirit of a bilateral filter), so grain goes and edges stay.
     */
    fun denoise(px: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val soft = Blur.argb(px, w, h, 2)
        val sigma = 6f + 22f * amount
        return IntArray(px.size) { i ->
            val c = px[i]; val s = soft[i]
            val d = (kotlin.math.abs(((c shr 16) and 255) - ((s shr 16) and 255)) + kotlin.math.abs(((c shr 8) and 255) - ((s shr 8) and 255)) +
                kotlin.math.abs((c and 255) - (s and 255))) / 3f
            val k = amount * exp(-(d / sigma) * (d / sigma))
            (c and -0x1000000) or (lerp((c shr 16) and 255, (s shr 16) and 255, k) shl 16) or
                (lerp((c shr 8) and 255, (s shr 8) and 255, k) shl 8) or lerp(c and 255, s and 255, k)
        }
    }

    /** Unsharp mask: the difference from a blur of radius [r] added back [amount] times (big r = «Definición»). */
    fun unsharp(px: IntArray, w: Int, h: Int, r: Int, amount: Float): IntArray {
        val soft = Blur.argb(px, w, h, r)
        return IntArray(px.size) { i ->
            val c = px[i]; val s = soft[i]
            fun one(shift: Int): Int { val v = (c shr shift) and 255; return (v + amount * (v - ((s shr shift) and 255))).toInt().coerceIn(0, 255) }
            (c and -0x1000000) or (one(16) shl 16) or (one(8) shl 8) or one(0)
        }
    }

    /** «Viñeta»: darker towards the corners, smoothly from about a third of the way out. */
    fun vignette(px: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val out = IntArray(px.size)
        val cx = (w - 1) / 2f; val cy = (h - 1) / 2f
        for (y in 0 until h) for (x in 0 until w) {
            val d = hypot((x - cx) / (cx.coerceAtLeast(1f)), (y - cy) / (cy.coerceAtLeast(1f))) / 1.4142f
            val t = ((d - 0.35f) / 0.65f).coerceIn(0f, 1f)
            val k = 1f - amount * 0.75f * t * t * (3 - 2 * t)
            val i = y * w + x; val c = px[i]
            out[i] = (c and -0x1000000) or (ch((c shr 16) and 255, k) shl 16) or (ch((c shr 8) and 255, k) shl 8) or ch(c and 255, k)
        }
        return out
    }

    /** Every pixel through a 4×5 colour matrix (as [ColorMath.apply], without making a list per pixel). */
    fun matrix(px: IntArray, m: FloatArray): IntArray {
        if (m.contentEquals(ColorMath.IDENTITY)) return px.copyOf()
        return IntArray(px.size) { i ->
            val c = px[i]
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255; val a = (c ushr 24) and 255
            fun row(k: Int) = (m[k * 5] * r + m[k * 5 + 1] * g + m[k * 5 + 2] * b + m[k * 5 + 3] * a + m[k * 5 + 4]).toInt().coerceIn(0, 255)
            (row(3) shl 24) or (row(0) shl 16) or (row(1) shl 8) or row(2)
        }
    }

    private fun ch(v: Int, k: Float) = (v * k + 0.5f).toInt().coerceIn(0, 255)
    private fun mix(l: Float, v: Int, k: Float) = (l + (v - l) * k + 0.5f).toInt().coerceIn(0, 255)
    private fun lerp(a: Int, b: Int, t: Float) = (a + (b - a) * t + 0.5f).toInt().coerceIn(0, 255)
}
