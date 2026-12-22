package app.luma.gallery.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.luma.gallery.R
import app.luma.gallery.edit.Bokeh
import app.luma.gallery.edit.EditRules
import app.luma.gallery.edit.MosaicStyle
import app.luma.gallery.edit.TextTemplate

private val sliderColors @Composable get() =
    SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = EditColors.Active, inactiveTrackColor = EditColors.Button)

/** «Enderezar»: a ruler from -45° to +45°; the photo grows so no corner is empty. */
@Composable fun StraightenRuler(degrees: Float, onChange: (Float) -> Unit) = Column {
    Text(stringResource(R.string.edit_straighten, "%+.1f°".format(degrees)), Modifier.fillMaxWidth(), color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
    Slider(degrees, { onChange((it * 2).toInt() / 2f) }, Modifier.padding(horizontal = 24.dp),
        valueRange = -EditRules.MAX_STRAIGHTEN..EditRules.MAX_STRAIGHTEN, colors = sliderColors)
}

/** How strong a filter is, 0–100. */
@Composable fun StrengthSlider(value: Float, onChange: (Float) -> Unit) = Column {
    Text(stringResource(R.string.edit_strength, (value * 100).toInt()), Modifier.fillMaxWidth(), color = Color.White, fontSize = 13.sp, textAlign = TextAlign.Center)
    Slider(value, onChange, Modifier.padding(horizontal = 24.dp), colors = sliderColors)
}

/** «Texto»: bold, italic and shadow, then Luma's own templates. */
@Composable fun TextStyleRow(state: EditorState) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val s = state.textStyle
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Toggle(stringResource(R.string.text_bold), s.bold, weight = FontWeight.Bold) { state.styleText(bold = !s.bold) }
        Toggle(stringResource(R.string.text_italic), s.italic, italic = true) { state.styleText(italic = !s.italic) }
        Toggle(stringResource(R.string.text_shadow), s.shadow) { state.styleText(shadow = !s.shadow) }
    }
    Chips(TextTemplate.entries, s.template, { stringResource(templateName(it)) }) { state.styleText(template = it) }
}

/** «Mosaico»: squares, big squares, blur or a pattern; the eraser takes painted parts away. */
@Composable fun MosaicStyles(state: EditorState) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Toggle(stringResource(R.string.brush_eraser), state.erasing) { state.erasing = !state.erasing }
    MosaicStyle.entries.forEach { m -> Toggle(stringResource(mosaicName(m)), !state.erasing && state.mosaicStyle == m) { state.erasing = false; state.mosaicStyle = m } }
}

/** «Desenfoque»: tap to focus, or paint the subject in or out; the aperture ruler from f/1 to f/16. */
@Composable fun BlurPanel(state: EditorState) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Hint(if (state.faces.isEmpty()) R.string.blur_hint else R.string.blur_hint_faces)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BlurMode.entries.forEach { m ->
            Toggle(stringResource(when (m) { BlurMode.FOCUS -> R.string.blur_focus; BlurMode.PAINT -> R.string.blur_paint; BlurMode.UNPAINT -> R.string.blur_unpaint }),
                state.blurMode == m) { state.blurMode = m }
        }
    }
    Chips(Bokeh.F_STOPS, Bokeh.F_STOPS.minBy { kotlin.math.abs(it - state.fNumber) }, { "f/" + (if (it < 10f) "%.1f".format(it) else "%.0f".format(it)) }) { state.setF(it) }
}

@Composable fun Toggle(label: String, on: Boolean, weight: FontWeight? = null, italic: Boolean = false, onClick: () -> Unit) =
    Text(label, Modifier.clip(CircleShape).background(if (on) Color.White else EditColors.Button).clickable(onClick = onClick)
        .semantics { selected = on }.padding(horizontal = 14.dp, vertical = 8.dp),
        color = if (on) Color.Black else Color.White, fontSize = 13.sp, fontWeight = weight, fontStyle = if (italic) FontStyle.Italic else null)

private fun templateName(t: TextTemplate) = when (t) {
    TextTemplate.PLAIN -> R.string.text_plain; TextTemplate.BOX -> R.string.text_box; TextTemplate.OUTLINE -> R.string.text_outline
    TextTemplate.GLOW -> R.string.text_glow; TextTemplate.BANNER -> R.string.text_banner; TextTemplate.TYPE -> R.string.text_type
}

private fun mosaicName(m: MosaicStyle) = when (m) {
    MosaicStyle.PIXEL -> R.string.mosaic_pixel; MosaicStyle.COARSE -> R.string.mosaic_coarse; MosaicStyle.BLUR -> R.string.mosaic_blur
    MosaicStyle.STRIPES -> R.string.mosaic_stripes; MosaicStyle.DOTS -> R.string.mosaic_dots; MosaicStyle.CHECKS -> R.string.mosaic_checks
}
