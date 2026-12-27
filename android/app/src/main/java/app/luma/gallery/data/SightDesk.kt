package app.luma.gallery.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PowerManager
import androidx.core.content.edit
import app.luma.gallery.LumaApplication
import app.luma.gallery.MediaAccess
import app.luma.gallery.index.Phrase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the search screen says about the add-on. [left] of [total] photos are not read yet. */
data class SightState(val installed: Boolean = false, val on: Boolean = false, val left: Int = 0, val total: Int = 0,
    val running: Boolean = false, val hot: Boolean = false, val silent: Boolean = false, val hidden: Boolean = false)

/** «Buscar por lo que se ve», for the screens, Arka and the work done while charging. */
class SightDesk(private val app: Context) {
    private val prefs = app.getSharedPreferences("sight", Context.MODE_PRIVATE)
    private val store = SightStore(app)
    private val link = SightLink(app)
    private val scan = SightScan(store, link, { SightScan.pixels(app.contentResolver, it) }) {
        (app.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_MODERATE
    }
    private val asked = object : LinkedHashMap<String, ByteArray>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?) = size > 20
    }

    /** The person asked for the photos to be read; until then nothing is. */
    var on: Boolean
        get() = prefs.getBoolean("on", false)
        set(v) { prefs.edit { putBoolean("on", v) }; if (v) SightJob.plan(app) else SightJob.stop(app) }
    /** «No, gracias» on the card that tells about the add-on. */
    var hidden: Boolean
        get() = prefs.getBoolean("hidden", false)
        set(v) = prefs.edit { putBoolean("hidden", v) }

    suspend fun state(media: List<Media>): SightState = withContext(Dispatchers.IO) {
        val installed = SightLink.installed(app)
        SightState(installed, on, if (installed) scan.left(media).size else media.size, media.size, hidden = hidden)
    }

    /** Reads what is missing (only if [on]) and always forgets what left the gallery. */
    suspend fun read(media: List<Media>, progress: suspend (Int, Boolean) -> Unit = { _, _ -> }): SightScan.End {
        if (media.isEmpty()) return SightScan.End.DONE
        withContext(Dispatchers.IO) { store.keepOnly(media) }
        if (!on || !SightLink.installed(app)) return SightScan.End.DONE
        return withContext(Dispatchers.Default) { scan.run(media, progress) }.also { if (scan.left(media).isNotEmpty()) SightJob.plan(app) }
    }

    /** How many of [media] can be found by what is in them. */
    fun ready(media: List<Media>): Int = store.marks().let { marks -> media.count { m -> marks[m.key]?.takeIf { it.of(m) }?.look != null } }

    /** The photos that fit the dates and types of [query], closest first to what it describes. null: the add-on did not answer. */
    suspend fun search(query: String, media: List<Media>, favorites: Set<String>): List<Pair<Media, Float>>? = withContext(Dispatchers.Default) {
        val q = Phrase.parse(query)
        if (q.look.isEmpty()) return@withContext emptyList()
        val phrase = synchronized(asked) { asked[q.look] } ?: run {
            if (link.version() != store.model) return@withContext null
            link.text(q.look)?.takeIf { it.size == Sight.LOOK }?.also { synchronized(asked) { asked[q.look] = it } } ?: return@withContext null
        }
        Sight.rank(phrase, media.filter { Phrase.fits(q, it, favorites) }, store.marks())
    }

    companion object {
        /** The only one: the screens, Arka and the work done while charging share it. */
        fun of(context: Context): SightDesk = (context.applicationContext as LumaApplication).sight
    }
}

/** Goes on reading photos while the phone charges, with Luma closed. Android gives it a few minutes each time. */
class SightJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        if (!MediaAccess.granted(this)) return false
        scope.launch {
            val desk = SightDesk.of(this@SightJob)
            val end = runCatching { desk.read(MediaStoreSource(this@SightJob).load()) }.getOrNull()
            jobFinished(params, end != SightScan.End.DONE)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { scope.coroutineContext[kotlinx.coroutines.Job]?.children?.forEach { it.cancel() }; return true }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val ID = 7801
        fun plan(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            if (jobs.getPendingJob(ID) == null) jobs.schedule(JobInfo.Builder(ID, ComponentName(context, SightJob::class.java)).setRequiresCharging(true)
                .setBackoffCriteria(5 * 60_000L, JobInfo.BACKOFF_POLICY_LINEAR).build())
        }
        fun stop(context: Context) { context.getSystemService(JobScheduler::class.java)?.cancel(ID) }
    }
}
