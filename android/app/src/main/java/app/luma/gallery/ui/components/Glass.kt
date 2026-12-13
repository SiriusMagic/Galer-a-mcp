package app.luma.gallery.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** Estilo «vidrio líquido»: tinte translúcido, brillo que cae desde arriba y un borde que atrapa la luz. Solo dibujo. */
fun Modifier.liquidGlass(shape: Shape): Modifier = this
    .clip(shape)
    .background(Color.Black.copy(alpha = .30f))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .30f), Color.White.copy(alpha = .08f), Color.White.copy(alpha = .16f))))
    .border(1.2.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .75f), Color.White.copy(alpha = .08f), Color.White.copy(alpha = .35f))), shape)

