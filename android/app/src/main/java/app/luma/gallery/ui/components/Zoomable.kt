package app.luma.gallery.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import app.luma.gallery.data.ViewerZoom
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Zoom con pellizco, arrastre con zoom, giro con dos dedos (al soltar se acomoda a 90°) y doble toque.
 * Con un dedo y sin zoom no consume nada: así el visor sigue pasando de foto con el deslizar. Solo mira; no edita.
 * [imgW]/[imgH] son el tamaño real de la foto (0 si no se sabe) para que girada 90° siga cabiendo.
 * [onTap] avisa de un toque simple (el visor lo usa para mostrar u ocultar sus botones).
 */
@Composable fun ZoomableBox(imgW: Int, imgH: Int, modifier: Modifier = Modifier, onTap: () -> Unit = {},
    content: @Composable () -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    val scope = rememberCoroutineScope()
    val tapped by rememberUpdatedState(onTap)
    val jobs = remember { arrayOfNulls<Job>(1) }

    val (dw, dh) = ViewerZoom.fitSize(imgW.toFloat(), imgH.toFloat(), box.width.toFloat(), box.height.toFloat())
    fun total(rot: Float, z: Float) = ViewerZoom.fit(dw, dh, box.width.toFloat(), box.height.toFloat(), rot) * z
    fun clamp(x: Float, y: Float, rot: Float, z: Float): Offset {
        val (mx, my) = ViewerZoom.maxPan(dw, dh, box.width.toFloat(), box.height.toFloat(), rot, total(rot, z))
        return Offset(x.coerceIn(-mx, mx), y.coerceIn(-my, my))
    }
    fun animateTo(z: Float, rot: Float, x: Float, y: Float) {
        val (z0, r0, x0, y0) = listOf(zoom, rotation, ox, oy)
        val end = clamp(x, y, rot, z)
        jobs[0]?.cancel()
        jobs[0] = scope.launch {
            animate(0f, 1f, animationSpec = tween(220)) { t, _ ->
                zoom = z0 + (z - z0) * t; rotation = r0 + (rot - r0) * t
                ox = x0 + (end.x - x0) * t; oy = y0 + (end.y - y0) * t
            }
        }
    }

    Box(modifier.onSizeChanged { box = it }
        .pointerInput(box) {
            detectTapGestures(onTap = { tapped() }, onDoubleTap = { tap ->
                val z = ViewerZoom.doubleTap(zoom)
                if (z == 1f) animateTo(1f, ViewerZoom.snapRotation(rotation), 0f, 0f)
                else {
                    // El punto tocado se queda bajo el dedo.
                    val c = tap - Offset(box.width / 2f, box.height / 2f)
                    val k = z / zoom
                    animateTo(z, rotation, c.x + (ox - c.x) * k, c.y + (oy - c.y) * k)
                }
            })
        }
        .pointerInput(box) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val multi = event.changes.count { it.pressed } >= 2
                    if (multi || zoom > 1.01f) {
                        jobs[0]?.cancel()
                        val dz = event.calculateZoom(); val dr = event.calculateRotation(); val pan = event.calculatePan()
                        val c = event.calculateCentroid(useCurrent = false)
                        if (c != Offset.Unspecified && (dz != 1f || dr != 0f || pan != Offset.Zero)) {
                            val newZoom = ViewerZoom.clampZoom(zoom * dz)
                            val k = newZoom / zoom
                            val rel = c - Offset(box.width / 2f, box.height / 2f)
                            // Mantiene bajo los dedos el punto que se está pellizcando, con el giro incluido.
                            val rad = Math.toRadians(dr.toDouble())
                            val cs = cos(rad).toFloat(); val sn = sin(rad).toFloat()
                            val vx = rel.x - ox; val vy = rel.y - oy
                            val nx = rel.x + pan.x - k * (vx * cs - vy * sn)
                            val ny = rel.y + pan.y - k * (vx * sn + vy * cs)
                            zoom = newZoom
                            rotation += dr
                            val o = clamp(nx, ny, rotation, zoom)
                            ox = o.x; oy = o.y
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } while (event.changes.any { it.pressed && !it.changedToUp() })
                val snapped = ViewerZoom.snapRotation(rotation)
                if (zoom > 1.01f || snapped != rotation || ox != 0f || oy != 0f)
                    animateTo(if (zoom < 1.05f) 1f else zoom, snapped, if (zoom < 1.05f) 0f else ox, if (zoom < 1.05f) 0f else oy)
            }
        }
        .graphicsLayer {
            val s = total(rotation, zoom)
            scaleX = s; scaleY = s; rotationZ = rotation; translationX = ox; translationY = oy
        }) { content() }
}

