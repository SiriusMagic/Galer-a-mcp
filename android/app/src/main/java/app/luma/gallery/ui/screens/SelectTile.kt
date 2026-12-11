package app.luma.gallery.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

/** Medidas del check de selección: círculo de 24 dp con 4 dp de aire hasta la foto que lo abraza. */
internal object SelectionHug {
    val Badge = 24.dp
    val Gap = 4.dp
    /** Radio del hueco: la mitad del check más el aire. */
    val Radius = Badge / 2 + Gap
    /** Centro del check medido desde la esquina superior derecha (en x y en y). */
    val Center = Radius * sqrt(2f)
}

/**
 * Foto cuya esquina superior derecha se curva hacia dentro alrededor del check. [progress] (0..1) abre el hueco y
 * redondea las esquinas a la vez ([cornerRadius] × progress), así la cuadrícula sigue de borde a borde sin selección.
 * Si la miniatura es demasiado pequeña para el hueco, queda solo con las esquinas redondas.
 */
internal class TopEndHugShape(private val hugRadius: Dp, private val cornerRadius: Dp, private val progress: Float = 1f) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = progress.coerceIn(0f, 1f)
        val w = size.width
        val h = size.height
        val cr = with(density) { cornerRadius.toPx() } * p
        val r = with(density) { hugRadius.toPx() } * p
        val c = r * sqrt(2f)
        val d = 2f * c
        if (r < 0.5f || d + cr > minOf(w, h)) return Outline.Rounded(RoundRect(0f, 0f, w, h, CornerRadius(cr, cr)))
        val k = r * 0.70710678f
        // El hueco se dibuja como en la esquina superior izquierda y se refleja: x → w − x.
        fun x(v: Float) = w - v
        fun mirrored(rect: Rect) = Rect(w - rect.right, rect.top, w - rect.left, rect.bottom)
        val path = Path().apply {
            moveTo(x(0f), d)
            cubicTo(x(0f), d - r * 0.45f, x(c - k - r * 0.33f), c + k + r * 0.33f, x(c - k), c + k)
            arcTo(mirrored(Rect(c - r, c - r, c + r, c + r)), 180f - 135f, 180f, false)
            cubicTo(x(c + k + r * 0.33f), c - k - r * 0.33f, x(d - r * 0.45f), 0f, x(d), 0f)
            corner(this, cr, Rect(0f, 0f, 2 * cr, 2 * cr), 0f, 0f, 270f) // arriba a la izquierda
            lineTo(0f, h - cr)
            corner(this, cr, Rect(0f, h - 2 * cr, 2 * cr, h), 0f, h, 180f) // abajo a la izquierda
            lineTo(w - cr, h)
            corner(this, cr, Rect(w - 2 * cr, h - 2 * cr, w, h), w, h, 90f) // abajo a la derecha
            close()
        }
        return Outline.Generic(path)
    }

    /** Esquina redonda (giro de −90° desde [start]) o en punta si el radio es casi cero. */
    private fun corner(path: Path, cr: Float, oval: Rect, px: Float, py: Float, start: Float) {
        if (cr < 0.5f) {
            path.lineTo(px, py)
        } else {
            val (sx, sy) = when (start) {
                270f -> oval.center.x to oval.top
                180f -> oval.left to oval.center.y
                else -> oval.center.x to oval.bottom
            }
            path.lineTo(sx, sy)
            path.arcTo(oval, start, -90f, false)
        }
    }
}

/**
 * Miniatura seleccionable de la cuadrícula. Al marcarla, su esquina superior derecha abraza el check y el borde del
 * acento sigue esa curva (con una animación corta). Mientras se selecciona ([selecting]), las que no están marcadas
 * muestran el círculo vacío en el mismo sitio.
 */
@Composable internal fun SelectableTile(selecting: Boolean, picked: Boolean, modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.secondaryContainer, content: @Composable BoxScope.() -> Unit) {
    val progress by animateFloatAsState(if (picked) 1f else 0f, label = "hug")
    val shape = TopEndHugShape(SelectionHug.Radius, 12.dp, progress)
    val accent = MaterialTheme.colorScheme.primary
    Box(modifier) {
        Box(Modifier.matchParentSize().clip(shape).background(background)
            .border(if (picked) 2.dp else 0.dp, if (picked) accent else Color.Transparent, shape), content = content)
        if (selecting) SelectionCheck(picked, Modifier.align(Alignment.TopEnd)
            .offset(-(SelectionHug.Center - SelectionHug.Badge / 2), SelectionHug.Center - SelectionHug.Badge / 2))
    }
}

/** El círculo: relleno del acento con check al marcar; oscuro con borde blanco si no. */
@Composable internal fun SelectionCheck(picked: Boolean, modifier: Modifier = Modifier) {
    val fill by animateColorAsState(if (picked) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = .42f), label = "fill")
    val edge by animateColorAsState(if (picked) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = .85f), label = "edge")
    Box(modifier.size(SelectionHug.Badge).clip(CircleShape).background(fill).border(1.8.dp, edge, CircleShape),
        contentAlignment = Alignment.Center) {
        if (picked) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
    }
}
