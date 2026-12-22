package app.luma.gallery.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.edit.EditRules
import app.luma.gallery.edit.MarkContent
import app.luma.gallery.edit.MarkPlace
import app.luma.gallery.edit.Watermarks

/** «Marca de agua»: date and time, only the date, or your text; where it goes, its size and colour. */
@Composable fun WatermarkPanel(state: EditorState) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val mark = state.watermark
    Pick(MarkContent.entries, mark.content, { stringResource(when (it) { MarkContent.STAMP -> R.string.mark_stamp; MarkContent.DATE -> R.string.mark_date; MarkContent.CUSTOM -> R.string.mark_custom }) }) {
        state.watermark = mark.copy(content = it)
    }
    if (mark.content == MarkContent.CUSTOM) OutlinedTextField(mark.text, { state.watermark = mark.copy(text = it.take(60)) },
        Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text(stringResource(R.string.mark_text_hint)) },
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White))
    if (state.place != null) Row(Modifier.padding(horizontal = 16.dp)) {
        Toggle(stringResource(R.string.mark_with_place), mark.withPlace) { state.watermark = mark.copy(withPlace = !mark.withPlace) }
    }
    Pick(MarkPlace.entries, mark.place, { stringResource(placeName(it)) }) { state.watermark = mark.copy(place = it) }
    SizeSlider(Watermarks.SIZES.indexOf(mark.size).coerceAtLeast(0)) { state.watermark = mark.copy(size = Watermarks.SIZES[it]) }
    ColorRow(EditRules.COLORS.indexOf(mark.color).coerceAtLeast(0)) { state.watermark = mark.copy(color = EditRules.COLORS[it]) }
}

/** «Quitar objetos»: paint over what should go (or draw around it); the eraser takes paint back. */
@Composable fun ErasePanel(state: EditorState) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(stringResource(R.string.edit_erase_hint), Modifier.padding(horizontal = 24.dp), color = EditColors.Muted, fontSize = 14.sp)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Toggle(stringResource(R.string.erase_brush), !state.lassoMode && !state.erasing) { state.lassoMode = false; state.erasing = false }
        Toggle(stringResource(R.string.erase_lasso), state.lassoMode) { state.lassoMode = true; state.erasing = false }
        Toggle(stringResource(R.string.brush_eraser), state.erasing) { state.lassoMode = false; state.erasing = true }
    }
    if (!state.lassoMode) SizeSlider(state.size) { state.size = it }
}

@Composable private fun <T> Pick(items: List<T>, chosen: T, name: @Composable (T) -> String, onPick: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { item ->
            val on = item == chosen
            Text(name(item), Modifier.clip(CircleShape).background(if (on) Color.White else EditColors.Button).clickable { onPick(item) }
                .padding(horizontal = 14.dp, vertical = 8.dp), color = if (on) Color.Black else Color.White, fontSize = 13.sp)
        }
    }
}

private fun placeName(p: MarkPlace) = when (p) {
    MarkPlace.BOTTOM_RIGHT -> R.string.mark_place_br; MarkPlace.BOTTOM_LEFT -> R.string.mark_place_bl; MarkPlace.BOTTOM_CENTER -> R.string.mark_place_bc
    MarkPlace.TOP_RIGHT -> R.string.mark_place_tr; MarkPlace.TOP_LEFT -> R.string.mark_place_tl
}
