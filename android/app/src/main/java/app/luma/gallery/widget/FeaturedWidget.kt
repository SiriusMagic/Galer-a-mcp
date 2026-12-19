package app.luma.gallery.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.Size
import android.view.View
import android.widget.RemoteViews
import app.luma.gallery.MainActivity
import app.luma.gallery.MediaAccess
import app.luma.gallery.R
import app.luma.gallery.data.Favorites
import app.luma.gallery.data.Featured
import app.luma.gallery.data.MediaStoreSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * «Foto destacada»: a home-screen widget with one of your photos each day ([Featured]: «un día como hoy», else a
 * favorite, else any). Read on the phone, nothing leaves it; a tap opens Luma. Android refreshes it every few hours.
 */
class FeaturedWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val views = RemoteViews(context.packageName, R.layout.widget_featured)
                val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                views.setOnClickPendingIntent(R.id.widget_root, open)
                val photo = if (MediaAccess.granted(context)) Featured.pick(MediaStoreSource(context).load(), Favorites(context).read()) else null
                val bitmap = photo?.let { runCatching { context.contentResolver.loadThumbnail(it.uri, Size(512, 512), null) }.getOrNull() }
                if (bitmap != null) {
                    views.setImageViewBitmap(R.id.widget_photo, bitmap)
                    views.setViewVisibility(R.id.widget_empty, View.GONE)
                } else views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                ids.forEach { manager.updateAppWidget(it, views) }
            } finally { pending.finish() }
        }
    }
}
