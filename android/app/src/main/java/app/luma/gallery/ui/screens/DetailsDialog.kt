package app.luma.gallery.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.luma.gallery.R
import app.luma.gallery.data.ExifFacts
import app.luma.gallery.data.ExifText
import app.luma.gallery.data.FlashState
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import java.text.DateFormat
import java.util.Date

/** Detalles: the file's data and, for photos, what the camera wrote (EXIF), read when the dialog opens. */
@Composable fun DetailsDialog(item: Media, exif: suspend (Media) -> ExifFacts? = { null }, onClose: () -> Unit) {
    val context = LocalContext.current
    var facts by remember(item.key) { mutableStateOf<ExifFacts?>(null) }
    LaunchedEffect(item.key) { if (!item.isVideo) facts = exif(item) }
    val hemis = listOf(stringResource(R.string.hemi_n), stringResource(R.string.hemi_s), stringResource(R.string.hemi_e), stringResource(R.string.hemi_w))
    val rows = buildList {
        add(R.string.detail_name to item.name)
        add(R.string.detail_date to DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.takenAt)))
        add(R.string.detail_album to item.folder)
        if (item.size > 0) add(R.string.detail_size to Formatter.formatShortFileSize(context, item.size))
        if (item.width > 0) add(R.string.detail_resolution to "${item.width} × ${item.height}")
        if (item.isVideo) add(R.string.detail_duration to Library.duration(item.durationMs))
        facts?.let { e ->
            e.camera?.let { add(R.string.detail_camera to it) }
            e.aperture?.let { add(R.string.detail_aperture to ExifText.aperture(it)) }
            e.exposure?.let { add(R.string.detail_exposure to ExifText.exposure(it)) }
            e.iso?.let { add(R.string.detail_iso to it.toString()) }
            e.focal?.let { add(R.string.detail_focal to ExifText.focal(it, e.focal35)) }
            e.flash?.let { add(R.string.detail_flash to stringResource(flashName(ExifText.flash(it)))) }
            e.whiteBalance?.let { add(R.string.detail_wb to stringResource(if (it == 0) R.string.wb_auto else R.string.wb_manual)) }
            e.program?.let { add(R.string.detail_mode to stringResource(when (it) { 1 -> R.string.program_manual; 3 -> R.string.program_aperture; 4 -> R.string.program_shutter; else -> R.string.program_auto })) }
            if (e.hasLocation) add(R.string.detail_location to ExifText.coordinates(e.latitude!!, e.longitude!!, hemis))
        }
    }
    AlertDialog(onClose, confirmButton = { TextButton(onClose) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.details)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                rows.forEach { (label, value) ->
                    Text(stringResource(label), Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold)
                    Text(value, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f))
                }
            }
        })
}

private fun flashName(f: FlashState) = when (f) {
    FlashState.FIRED -> R.string.flash_fired; FlashState.FIRED_AUTO -> R.string.flash_fired_auto; FlashState.OFF -> R.string.flash_off
    FlashState.AUTO_NOT_FIRED -> R.string.flash_auto; FlashState.NOT_FIRED -> R.string.flash_not
}
