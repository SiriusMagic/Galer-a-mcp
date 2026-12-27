package app.luma.gallery

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

/** One image loader for the whole app, able to draw a frame of each video (grid, albums, viewer). */
class LumaApplication : Application(), ImageLoaderFactory {
    /** «Buscar por lo que se ve»: made the first time it is needed. */
    val sight by lazy { app.luma.gallery.data.SightDesk(this) }
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .crossfade(true).build()
}
