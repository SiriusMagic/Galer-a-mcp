package app.luma.gallery.data

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Reglas puras del zoom y el giro del visor (solo mirar: la foto nunca se toca). Sin Android, con pruebas. */
object ViewerZoom {
    const val MAX = 6f
    /** Zoom del doble toque. */
    const val DOUBLE_TAP = 2.5f

    fun clampZoom(zoom: Float) = zoom.coerceIn(1f, MAX)

    /** Doble toque: si ya hay zoom vuelve a 1; si no, se acerca. */
    fun doubleTap(zoom: Float) = if (zoom > 1.05f) 1f else DOUBLE_TAP

    /** Al soltar los dedos el giro se acomoda al múltiplo de 90° más cercano. */
    fun snapRotation(degrees: Float) = (degrees / 90f).roundToInt() * 90f

    /** Tamaño de la foto ajustada (contentScale Fit) dentro de la caja. Si no se sabe su tamaño, ocupa la caja. */
    fun fitSize(imgW: Float, imgH: Float, boxW: Float, boxH: Float): Pair<Float, Float> {
        if (imgW <= 0f || imgH <= 0f) return boxW to boxH
        val s = min(boxW / imgW, boxH / imgH)
        return imgW * s to imgH * s
    }

    /** Caja que ocupa un rectángulo [w]×[h] girado [degrees]. */
    fun rotatedBounds(w: Float, h: Float, degrees: Float): Pair<Float, Float> {
        val r = Math.toRadians(degrees.toDouble())
        val c = abs(cos(r)).toFloat()
        val s = abs(sin(r)).toFloat()
        return (w * c + h * s) to (w * s + h * c)
    }

    /** Factor (≤ 1) para que la foto girada siga cabiendo entera en pantalla (una horizontal girada 90° es más alta). */
    fun fit(dispW: Float, dispH: Float, boxW: Float, boxH: Float, degrees: Float): Float {
        val (bw, bh) = rotatedBounds(dispW, dispH, degrees)
        if (bw <= 0f || bh <= 0f) return 1f
        return min(1f, min(boxW / bw, boxH / bh))
    }

    /** Hasta dónde se puede arrastrar en cada eje con la escala total [scale]; 0 si cabe entera. */
    fun maxPan(dispW: Float, dispH: Float, boxW: Float, boxH: Float, degrees: Float, scale: Float): Pair<Float, Float> {
        val (bw, bh) = rotatedBounds(dispW, dispH, degrees)
        return max(0f, (bw * scale - boxW) / 2f) to max(0f, (bh * scale - boxH) / 2f)
    }
}
