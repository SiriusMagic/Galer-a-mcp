package app.luma.gallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.data.YearCover
import coil.compose.AsyncImage

/**
 * The last pinch of Fotos: one tall card per year with its cover (picked in the viewer with «Usar como portada de…»,
 * else a favorite, else the sharpest photo). Pinching out or tapping a year goes back to the photos.
 */
@Composable fun YearsScreen(years: List<YearCover>, onPinchOut: () -> Unit, onOpen: (Int) -> Unit, header: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().pinchSteps({}, onPinchOut), contentPadding = PaddingValues(bottom = 120.dp)) {
        item { header() }
        items(years, key = { it.year }) { y ->
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer).clickable { onOpen(y.year) }) {
                AsyncImage(y.cover.uri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .6f)))))
                Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) {
                    Text(y.year.toString(), color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.SemiBold)
                    Text(pluralStringResource(R.plurals.photos_count, y.count, y.count), color = Color.White.copy(alpha = .85f))
                }
            }
        }
    }
}
