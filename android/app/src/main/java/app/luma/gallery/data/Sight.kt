package app.luma.gallery.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import androidx.core.graphics.scale
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.lang.ref.SoftReference
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** What the add-on «Búsqueda de Galería» does with a picture or a phrase. null: it did not answer. */
interface SightModel {
    /** It changes with the model: what another one said is not comparable. */
    suspend fun version(): Int?
    suspend fun photo(pixels: IntArray): ByteArray?
    suspend fun text(phrase: String): ByteArray?
}

/** What a photo looks like, in 768 numbers ([look] null: Android could not show it). Worth nothing once the file changes ([of]). */
class SightMark(val size: Long, val modified: Long, val look: ByteArray?) {
    fun of(m: Media) = size == m.size && modified == m.modified
}

/** «Buscar por lo que se ve» (rules, tested). */
object Sight {
    /** Numbers of a look, and side of the picture the model sees. */
    const val LOOK = 768
    const val SIDE = 256
    /** The most photos shown, and how close they must be: to the phrase, and compared with the best one. */
    const val MOST = 60
    const val LEAST = .055f
    const val NEAR_BEST = .7f

    /** The photos closest to the phrase, best first. There is always a «closest», so it is an order, not a yes or no. */
    fun rank(phrase: ByteArray, media: List<Media>, marks: Map<String, SightMark>, near: (ByteArray, ByteArray) -> FloatArray? = Motor::near): List<Pair<Media, Float>> {
        val known = media.mapNotNull { m -> marks[m.key]?.takeIf { it.of(m) }?.look?.let { m to it } }
        val scores = known.chunked(CHUNK).flatMap { some ->
            val all = ByteArray(some.size * LOOK)
            some.forEachIndexed { i, (_, v) -> v.copyInto(all, i * LOOK) }
            (near(phrase, all) ?: return emptyList()).asList()
        }
        val least = maxOf(LEAST, (scores.maxOrNull() ?: return emptyList()) * NEAR_BEST)
        return known.indices.filter { scores[it] >= least }.sortedByDescending { scores[it] }.take(MOST).map { known[it].first to scores[it] }
    }

    private const val CHUNK = 2000
}

/**
 * The looks, in a private file that only grows while photos are read, and is written again when some are forgotten. No picture is
 * kept. A file cut short keeps what was whole.
 */
class SightStore(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "sight.bin"))

    private class Loaded(val model: Int, val marks: ConcurrentHashMap<String, SightMark>, val good: Long)
    private var kept = SoftReference<Loaded>(null)

    /** The model that made them (0: none yet). */
    val model: Int get() = load().model
    fun marks(): Map<String, SightMark> = load().marks

    @Synchronized private fun load(): Loaded {
        kept.get()?.let { return it }
        val marks = ConcurrentHashMap<String, SightMark>()
        var model = 0; var good = 0L
        if (file.exists()) runCatching {
            DataInputStream(file.inputStream().buffered(1 shl 16)).use { s ->
                if (s.readInt() != VERSION) return@runCatching
                model = s.readInt(); good = 8
                while (true) {
                    val key = s.readUTF(); val size = s.readLong(); val modified = s.readLong()
                    val look = if (s.readBoolean()) ByteArray(Sight.LOOK).also(s::readFully) else null
                    marks[key] = SightMark(size, modified, look)
                    good += 2 + key.toByteArray().size + 17 + (look?.size ?: 0)
                }
            }
        }
        return Loaded(model, marks, good).also { kept = SoftReference(it) }
    }

    private fun DataOutputStream.put(key: String, m: SightMark) {
        writeUTF(key); writeLong(m.size); writeLong(m.modified); writeBoolean(m.look != null); m.look?.let(::write)
    }

    @Synchronized private fun rewrite(model: Int, marks: Map<String, SightMark>) {
        val next = File(file.path + ".new")
        DataOutputStream(next.outputStream().buffered(1 shl 16)).use { s -> s.writeInt(VERSION); s.writeInt(model); marks.forEach { (k, m) -> s.put(k, m) } }
        check(next.renameTo(file))
        kept = SoftReference(Loaded(model, ConcurrentHashMap(marks), file.length()))
    }

    /** Everything from another model is dropped. */
    @Synchronized fun startWith(model: Int) { if (load().model != model || !file.exists()) rewrite(model, emptyMap()) }

    /** What is no longer in the gallery (deleted, or moved to the vault) is forgotten, also in the file. */
    @Synchronized fun keepOnly(media: List<Media>) {
        val here = media.mapTo(HashSet()) { it.key }
        val now = load()
        if (now.marks.keys.any { it !in here }) rewrite(now.model, now.marks.filterKeys { it in here })
    }

    @Synchronized fun add(some: Map<String, SightMark>) {
        if (some.isEmpty()) return
        val now = load()
        // What was left half written the last time goes first.
        if (file.length() > now.good) RandomAccessFile(file, "rw").use { it.setLength(now.good) }
        DataOutputStream(FileOutputStream(file, true).buffered(1 shl 16)).use { s -> some.forEach { (k, m) -> s.put(k, m) } }
        now.marks.putAll(some)
        kept = SoftReference(Loaded(now.model, now.marks, file.length()))
    }

    private companion object { const val VERSION = 1 }
}

/** Shows the add-on the photos it has not seen, newest first. Leaving it halfway keeps what was done. */
class SightScan(private val store: SightStore, private val model: SightModel, private val look: (Media) -> IntArray?, private val hot: () -> Boolean = { false }) {
    enum class End { DONE, NO_ANSWER, BUSY }

    fun left(media: List<Media>): List<Media> = store.marks().let { marks -> media.filterNot { m -> marks[m.key]?.of(m) == true } }

    /** [progress]: how many are left, and whether it is waiting for the phone to cool down. */
    suspend fun run(media: List<Media>, progress: suspend (Int, Boolean) -> Unit = { _, _ -> }): End {
        if (!one.tryLock()) return End.BUSY
        try {
            store.startWith(model.version() ?: return End.NO_ANSWER)
            val todo = left(media)
            var left = todo.size
            val fresh = HashMap<String, SightMark>()
            var end = End.DONE
            try {
                progress(left, false)
                // The next pictures are read while the model looks at this one.
                todo.asFlow().map { it to look(it) }.buffer(2).flowOn(Dispatchers.IO).collect { (m, px) ->
                    while (hot()) { progress(left, true); delay(COOL_MS) }
                    val seen = if (px == null) null else model.photo(px)?.takeIf { it.size == Sight.LOOK } ?: throw Silent()
                    fresh[m.key] = SightMark(m.size, m.modified, seen)
                    if (fresh.size >= SAVE) { store.add(fresh); fresh.clear() }
                    progress(--left, false)
                }
            } catch (_: Silent) { end = End.NO_ANSWER } finally { withContext(NonCancellable + Dispatchers.IO) { store.add(fresh) } }
            return end
        } finally { one.unlock() }
    }

    private class Silent : Exception()

    companion object {
        /** One at a time in the whole app: the screen and the work done while charging share the file. */
        private val one = Mutex()
        private const val SAVE = 16
        private const val COOL_MS = 15_000L

        /** Android's thumbnail, stretched to the square the model sees. */
        fun pixels(resolver: ContentResolver, m: Media): IntArray? = runCatching { pixels(resolver.loadThumbnail(m.uri, Size(512, 512), null)) }.getOrNull()

        fun pixels(b: Bitmap): IntArray {
            val soft = if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false).also { b.recycle() } else b
            val s = soft.scale(Sight.SIDE, Sight.SIDE)
            return IntArray(Sight.SIDE * Sight.SIDE).also { s.getPixels(it, 0, Sight.SIDE, 0, 0, Sight.SIDE, Sight.SIDE); if (s !== soft) s.recycle(); soft.recycle() }
        }
    }
}
