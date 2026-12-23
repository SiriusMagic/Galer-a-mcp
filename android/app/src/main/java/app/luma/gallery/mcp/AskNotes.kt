package app.luma.gallery.mcp

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.luma.gallery.MainActivity
import app.luma.gallery.R
import java.io.File

/**
 * What an AI asks waits in the app's private folder ([PendingAsks]) and the phone shows a notification that only opens it
 * in Luma, where the person reads it whole and decides. It has no button that acts and says neither which photo nor
 * which album, so an app that reads or presses notifications gets nowhere. Without notifications Luma cannot ask, and the
 * tool answers CANNOT_ASK.
 */
object AskNotes {
    const val CHANNEL = "arka_requests"

    fun pending(context: Context) = PendingAsks(File(context.applicationContext.filesDir, "asks.json"))

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Saves [c] and posts the question; false (nothing saved) when Luma cannot show notifications. */
    fun post(context: Context, c: Confirm): Boolean {
        val app = context.applicationContext
        if (!allowed(app)) return false
        val asks = pending(app)
        if (!asks.add(c)) throw ToolFailure("TOO_MANY", "Too many requests: ${PendingAsks.PENDING} may wait at once and ${PendingAsks.RECENT} be made every ten minutes. Ask the person to answer the ones on the phone.")
        app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, app.getString(R.string.channel_arka), NotificationManager.IMPORTANCE_HIGH))
        val review = PendingIntent.getActivity(app, c.id.hashCode(), Intent(app, MainActivity::class.java).putExtra(MainActivity.EXTRA_ASK, c.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val hint = app.getString(R.string.ask_hint)
        val n = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(com.zirakusa.familia.R.drawable.familia_ic_hub).setContentTitle(app.getString(title(c)))
            .setContentText(hint).setStyle(NotificationCompat.BigTextStyle().bigText(hint)).setOnlyAlertOnce(true).setAutoCancel(false)
            .setTimeoutAfter(PendingAsks.TTL_MS).setContentIntent(review).build()
        return try { NotificationManagerCompat.from(app).notify(TAG, c.id.hashCode(), n); true } catch (_: SecurityException) { asks.take(c.id); false }
    }

    /** «Arka quiere mover fotos»: what, never which. */
    fun title(c: Confirm): Int = when (c.tool) {
        "gallery_favorite" -> R.string.ask_favorite
        "gallery_album_cover" -> R.string.ask_cover
        "gallery_album_set_visible", "gallery_album_reorder" -> R.string.ask_albums
        "gallery_memory_remove" -> R.string.ask_memory
        "gallery_copy" -> R.string.ask_copy
        "gallery_move" -> R.string.ask_move
        "gallery_album_rename" -> R.string.ask_rename
        "gallery_album_merge" -> R.string.ask_merge
        "gallery_album_delete" -> R.string.ask_ungroup
        else -> R.string.ask_restore
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(TAG, id.hashCode())

    private const val TAG = "ask"
}
