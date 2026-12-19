package app.luma.gallery

import android.content.Intent
import app.luma.gallery.data.Media

/** «Compartir»: the intent for other apps (tested); only the picked items, readable for the app chosen. */
object Sharing {
    fun intent(items: List<Media>): Intent? {
        if (items.isEmpty()) return null
        val intent = if (items.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, items[0].uri)
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(items.map { it.uri }))
        intent.type = when { items.all { it.isVideo } -> "video/*"; items.none { it.isVideo } -> "image/*"; else -> "*/*" }
        return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
