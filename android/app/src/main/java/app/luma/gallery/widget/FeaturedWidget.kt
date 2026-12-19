package app.luma.gallery.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Size
import android.view.View
import android.widget.RemoteViews
import app.luma.gallery.MainActivity
import app.luma.gallery.MediaAccess
import app.luma.gallery.R
import app.luma.gallery.data.AlbumSettings
import app.luma.gallery.data.Favorites
import app.luma.gallery.data.Featured
import app.luma.gallery.data.MediaStoreSource
import app.luma.gallery.data.WidgetContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * «Foto destacada»: a home-screen widget with one of your photos each day ([Featured]: «un día como hoy», else a
 * favorite, else any). Read on the phone, nothing leaves it; a tap opens Luma. Android refreshes it every few hours;
 * Ajustes › «Widget Foto destacada» turns it off (it then says so) and on again at once.
 */
class FeaturedWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val on = AlbumSettings(context).widget; val granted = MediaAccess.granted(context)
                val media = if (on && granted) MediaStoreSource(context).load() else emptyList()
                val content = Featured.content(on, granted, { media }, Favorites(context).read())
                val bitmap = (content as? WidgetContent.Photo)?.let { runCatching { context.contentResolver.loadThumbnail(it.item.uri, Size(512, 512), null) }.getOrNull() }
                val views = views(context, content, bitmap)
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally { pending.finish() }
        }
    }

    companion object {
        /** The widget's views for [content]: the photo, or a line that says why there is none. A tap opens Luma. */
        fun views(context: Context, content: WidgetContent, bitmap: Bitmap?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_featured)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            views.setOnClickPendingIntent(R.id.widget_root, open)
            if (content is WidgetContent.Photo && bitmap != null) {
                views.setImageViewBitmap(R.id.widget_photo, bitmap)
                views.setViewVisibility(R.id.widget_empty, View.GONE)
            } else {
                views.setTextViewText(R.id.widget_empty, context.getString(message(content)))
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
            }
            return views
        }

        fun message(content: WidgetContent) = when (content) {
            WidgetContent.Off -> R.string.widget_off
            WidgetContent.NoAccess -> R.string.widget_no_access
            else -> R.string.widget_empty
        }

        /** Ajustes switch: saved, then every placed widget is drawn again. */
        fun setOn(context: Context, on: Boolean) {
            AlbumSettings(context).widget = on
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, FeaturedWidget::class.java))
            if (ids.isNotEmpty()) context.sendBroadcast(Intent(context, FeaturedWidget::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
        }
    }
}
