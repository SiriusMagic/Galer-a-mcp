package app.luma.gallery.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Photos (or videos) that are the same file byte by byte ([same]), or photos that look alike. [items]: the one worth
 * keeping first.
 */
data class Twin(val id: String, val items: List<Media>, val same: Boolean) {
    val best: Media get() = items.first()
    /** What is freed keeping only [best]. */
    val extra: Long get() = items.drop(1).sumOf { it.size }
    fun asBurst() = Burst(id, items)
}

/** What is known of one file. It is worth nothing once the file's size or date change ([of]). */
class TwinMark(val size: Long, val modified: Long, val print: ByteArray? = null, val head: ByteArray? = null, val full: ByteArray? = null) {
    fun of(m: Media) = size == m.size && modified == m.modified
    fun with(print: ByteArray? = this.print, head: ByteArray? = this.head, full: ByteArray? = this.full) = TwinMark(size, modified, print, head, full)
}

/** «Duplicadas y parecidas» (rules, tested). It only says which ones; the person chooses and Android confirms. */
object Twins {
    /** Android refuses very long lists in one question: «Dejar una de cada» asks for this many at a time. */
    const val AT_ONCE = 500

    /** Favourite first, then the camera's own, the biggest picture, the biggest file, and the oldest. */
    fun ranking(favorites: Set<String>): Comparator<Media> = compareByDescending<Media> { it.key in favorites }.thenByDescending { Library.isCamera(it) }
        .thenByDescending { it.width.toLong() * it.height }.thenByDescending { it.size }.thenBy { it.takenAt }.thenBy { it.id }

    /** It changes when a photo joins or leaves the group, so «Conservar todas» is forgotten only for a new one. */
    fun id(items: List<Media>, same: Boolean) = (if (same) "e" else "s") + UUID.nameUUIDFromBytes(items.map { it.key }.sorted().joinToString(",").toByteArray())

    /**
     * Exact copies first (what frees most first), then the look-alikes, newest first. A copy counts once among the look-alikes,
     * and a group that is just one burst is left to «Ráfagas».
     */
    fun find(media: List<Media>, marks: Map<String, TwinMark>, favorites: Set<String> = emptySet(), kept: Set<String> = emptySet(),
        alike: (List<ByteArray>, LongArray, BooleanArray) -> IntArray? = Motor::alike): List<Twin> {
        val rank = ranking(favorites)
        val known = media.distinctBy { it.key }.mapNotNull { m -> marks[m.key]?.takeIf { it.of(m) }?.let { m to it } }
        val same = known.filter { it.second.full != null }.groupBy { it.first.size to it.second.full!!.toList() }.values.filter { it.size > 1 }
            .map { g -> g.map { it.first }.sortedWith(rank).let { Twin(id(it, true), it, true) } }
        val copies = same.flatMapTo(HashSet()) { t -> t.items.drop(1).map { it.key } }
        val photos = known.filter { (m, k) -> !m.isVideo && k.print?.size == Motor.PRINT && m.key !in copies }
        val groups = if (photos.size < 2) null else alike(photos.map { it.second.print!! }, LongArray(photos.size) { photos[it].first.takenAt },
            BooleanArray(photos.size) { Library.isScreenshot(photos[it].first) })
        val bursts = Bursts.find(media).map { b -> b.items.mapTo(HashSet()) { it.key } }
        val similar = groups?.withIndex()?.filter { it.value >= 0 }?.groupBy({ it.value }, { photos[it.index].first })?.values.orEmpty()
            .filter { g -> g.size > 1 && bursts.none { b -> g.all { it.key in b } } }
            .map { g -> g.sortedWith(rank).let { Twin(id(it, false), it, false) } }
        return (same.sortedByDescending { it.extra } + similar.sortedByDescending { t -> t.items.maxOf { it.takenAt } }).filterNot { it.id in kept }
    }

    /** «Dejar una de cada»: every copy but the best of each exact group; never a look-alike. */
    fun leftovers(twins: List<Twin>, max: Int = AT_ONCE): List<Media> = twins.filter { it.same }.flatMap { it.items.drop(1) }.take(max)

    /** Files whose size another one shares: only those can be exact copies. */
    fun candidates(media: List<Media>): List<Media> = media.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }.flatten()
}

/**
 * What was found of each photo, in a private file, so each is read once. No picture is kept, and what is no longer in the gallery
 * (deleted, or moved to the vault) is forgotten on the next search. Nothing leaves the phone.
 */
class TwinIndex(context: Context) {
    private val file = File(context.filesDir, "twins.bin")

    @Synchronized fun read(): Map<String, TwinMark> = runCatching {
        if (!file.exists()) return emptyMap()
        DataInputStream(file.inputStream().buffered()).use { s ->
            if (s.readInt() != VERSION) return emptyMap()
            fun part(size: Int) = if (s.readBoolean()) ByteArray(size).also(s::readFully) else null
            (0 until s.readInt()).associate { s.readUTF() to TwinMark(s.readLong(), s.readLong(), part(Motor.PRINT), part(Motor.HASH), part(Motor.HASH)) }
        }
    }.getOrDefault(emptyMap())

    @Synchronized fun write(marks: Map<String, TwinMark>) = runCatching {
        val next = File(file.path + ".new")
        DataOutputStream(next.outputStream().buffered()).use { s ->
            fun part(b: ByteArray?) { s.writeBoolean(b != null); b?.let(s::write) }
            s.writeInt(VERSION); s.writeInt(marks.size)
            marks.forEach { (key, m) -> s.writeUTF(key); s.writeLong(m.size); s.writeLong(m.modified); part(m.print); part(m.head); part(m.full) }
        }
        check(next.renameTo(file))
    }

    private companion object { const val VERSION = 1 }
}

/** Reads what is not in the index yet: Android's own thumbnail of each photo, and the content of files of the same size. */
class TwinScan(private val index: TwinIndex, private val look: (Media) -> ByteArray?, private val hash: (Media, Long) -> Pair<ByteArray, Long>?,
    private val workers: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(4)) {

    /** What is known of [media] afterwards. Stopping it (leaving the screen) keeps what was read so far. */
    suspend fun run(media: List<Media>, progress: suspend (Int, Int) -> Unit = { _, _ -> }): Map<String, TwinMark> {
        val before = withContext(Dispatchers.IO) { index.read() }
        val marks = HashMap<String, TwinMark>()
        media.forEach { m -> marks[m.key] = before[m.key]?.takeIf { it.of(m) } ?: TwinMark(m.size, m.modified) }
        val prints = media.filter { !it.isVideo && marks.getValue(it.key).print == null }
        val same = Twins.candidates(media)
        val heads = same.filter { marks.getValue(it.key).head == null }
        val total = prints.size + heads.size
        var done = 0
        suspend fun each(items: List<Media>, read: (Media) -> TwinMark?) = items.chunked(CHUNK).forEachIndexed { i, some ->
            coroutineScope { some.map { m -> async(workers) { ensureActive(); m.key to read(m) } }.awaitAll() }.forEach { (k, v) -> if (v != null) marks[k] = v }
            done += some.size; progress(minOf(done, total), total)
            if (i % 25 == 24) withContext(Dispatchers.IO) { index.write(marks) }
        }
        try {
            progress(0, total)
            each(prints) { m -> look(m)?.let { marks.getValue(m.key).with(print = it) } }
            // The first bytes tell almost all apart; only when they match is the whole file read.
            each(heads) { m -> hash(m, HEAD)?.let { (h, n) -> marks.getValue(m.key).with(head = h, full = h.takeIf { n < HEAD }) } }
            val whole = same.groupBy { it.size to marks.getValue(it.key).head?.toList() }.filter { it.key.second != null && it.value.size > 1 }.values.flatten()
                .filter { marks.getValue(it.key).full == null }
            each(whole) { m -> hash(m, Long.MAX_VALUE)?.let { (h, _) -> marks.getValue(m.key).with(full = h) } }
        } finally { withContext(NonCancellable + Dispatchers.IO) { index.write(marks) } }
        return marks
    }

    companion object {
        const val HEAD = 128L * 1024

        /** The real one: thumbnails and files from Android. */
        fun of(resolver: ContentResolver, index: TwinIndex) = TwinScan(index, { thumbnailPrint(resolver, it) }, { m, limit ->
            runCatching { resolver.openFileDescriptor(m.uri, "r")?.use { Motor.hash(it.fd, limit) } }.getOrNull()
        })
        private const val CHUNK = 16
        private const val SIDE = 256

        private fun thumbnailPrint(resolver: ContentResolver, m: Media): ByteArray? = runCatching {
            val b = resolver.loadThumbnail(m.uri, Size(SIDE, SIDE), null)
            try { print(b) } finally { b.recycle() }
        }.getOrNull()

        fun print(b: Bitmap): ByteArray? {
            val px = IntArray(b.width * b.height)
            b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            return Motor.print(px, b.width, b.height)
        }
    }
}
