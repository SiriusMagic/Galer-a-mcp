package app.luma.gallery.ui

import androidx.compose.runtime.Composable
import app.luma.gallery.ui.tools.CollageScreen
import app.luma.gallery.ui.tools.PdfScreen
import app.luma.gallery.ui.tools.ScanScreen
import app.luma.gallery.ui.tools.SlideshowScreen
import app.luma.gallery.ui.tools.VideoToolsScreen

/** The full-screen tools over everything: Presentación, Collage, Escanear documento, PDF and Recortar vídeo o GIF. */
@Composable fun Overlays(state: GalleryState, actions: GalleryActions) {
    state.slideshow?.let { SlideshowScreen(it) { state.slideshow = null } }
    state.collage?.let { CollageScreen(it, actions.collage) { state.collage = null } }
    state.scanning?.let { ScanScreen(it, actions.preview, actions.scan) { state.scanning = null } }
    state.pdfPages?.let { PdfScreen(it, actions.pdf) { state.pdfPages = null } }
    state.trimming?.let { item -> VideoToolsScreen(item, actions.trim, actions.gif, { actions.edit(item) }) { state.trimming = null } }
}
