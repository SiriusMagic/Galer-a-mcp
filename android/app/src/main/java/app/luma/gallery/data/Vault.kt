package app.luma.gallery.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.UUID

/** One hidden photo or video: a private file of Luma that no other app (nor the phone's gallery) can see. */
data class Hidden(val id: String, val name: String, val mime: String, val album: String, val hiddenAt: Long, val file: File,
    /** False only for what was hidden before Luma 1.4 and is not encrypted yet ([Vault.upgrade]). */
    val sealed: Boolean = true) {
    val isVideo get() = mime.startsWith("video")
}

/**
 * «Ocultar» / Bóveda. Everything in it is encrypted: the file, its thumbnail, its name and its album (`motor/src/boveda.rs`).
 * - **Hiding** needs only the public key, so it works with the vault closed.
 * - **Opening** needs the seed. It is on the phone closed by [KeyBox] (the phone's lock opens it), and on paper as the rescue code.
 *   While the vault is open the seed is in memory; [lock] wipes it.
 *
 * Files in `files/vault`: `publica` and `llave` (the closed seed); for each item `<id>.age`, `<id>.mini` and, last of all, `<id>.ficha`
 * (name, type, album, date): without its ficha an item does not exist.
 */
class Vault(private val context: Context, private val writer: MediaWriter? = null, private val box: KeyBox = PhoneKeyBox(),
    private val now: () -> Long = System::currentTimeMillis) {
    private val dir = File(context.filesDir, "vault").apply { mkdirs() }
    private val oldIndex = File(dir, "index.json")
    private val publicFile = File(dir, "publica")
    private val keyFile = File(dir, "llave")
    private val busy = Mutex()
    @Volatile private var seed: ByteArray? = null
    /** A vault that does not exist yet: its seed, and that seed closed by the phone. */
    private var fresh: Pair<ByteArray, ByteArray>? = null

    enum class Door { OPEN, NEW, ASK_AGAIN, NEEDS_CODE }

    /** Whether something can be hidden: the vault exists, and its rescue code was written down. */
    val ready get() = publicFile.length() == PUBLIC && keyFile.exists()
    val isOpen get() = seed != null

    /** Right after the phone's lock was confirmed. */
    suspend fun unlock(): Door = withContext(Dispatchers.IO) {
        if (!publicFile.exists() && !keyFile.exists() && cards().isEmpty()) return@withContext Door.NEW
        when (val o = if (keyFile.exists()) box.open(keyFile.readBytes()) else Opened.Lost) {
            is Opened.Seed -> if (mine(o.seed)) { seed = o.seed; Door.OPEN } else Door.NEEDS_CODE
            Opened.AskAgain -> Door.ASK_AGAIN
            Opened.Lost -> Door.NEEDS_CODE
        }
    }

    /** Whether [s] is this vault's seed; it writes the public key again if it was lost. */
    private fun mine(s: ByteArray): Boolean {
        val public = Motor.publica(s) ?: return false
        if (publicFile.length() == PUBLIC) return publicFile.readBytes().contentEquals(public)
        return cards().let { all -> all.isEmpty() || all.any { Motor.abreBytes(it.readBytes(), s) != null } }.also { if (it) save(publicFile, public) }
    }

    /**
     * A new vault, right after the phone's lock: its rescue code, or null when the phone could not keep the key. Nothing is saved until
     * [start]; asking again before that gives the same code.
     */
    suspend fun newCode(): String? = withContext(Dispatchers.IO) {
        val new = fresh ?: ByteArray(16).also { SecureRandom().nextBytes(it) }.let { s -> closed(s)?.let { s to it } }?.also { fresh = it }
        new?.let { Motor.codigo(it.first) }?.decodeToString()
    }

    /** The code is written down: the vault starts to exist, open. False when the phone could not keep the key. */
    suspend fun start(): Boolean = withContext(Dispatchers.IO) {
        val (s, closed) = fresh ?: return@withContext false
        if (publicFile.exists() || cards().isNotEmpty()) return@withContext false
        save(keyFile, closed)
        save(publicFile, requireNotNull(Motor.publica(s)))
        seed = s; fresh = null
        true
    }

    /** With the rescue code [written], when the phone lost its key. Right after the phone's lock: a new key is made. Null: wrong code. */
    suspend fun rescue(written: String): Boolean? = withContext(Dispatchers.IO) {
        val s = Motor.semilla(written.encodeToByteArray())?.takeIf(::mine) ?: return@withContext null
        val closed = closed(s) ?: return@withContext false
        save(keyFile, closed); seed = s
        true
    }

    /** The rescue code, to write it down again (only with the vault open). */
    fun code(): String? = seed?.let(Motor::codigo)?.decodeToString()

    /** Out of memory. What is being restored or encrypted right now has its own copy and finishes. */
    fun lock() { seed?.fill(0); seed = null }

    /** [s] closed by the phone, and checked: it opens and is the same. */
    private fun closed(s: ByteArray): ByteArray? = box.close(s)?.takeIf { c -> (box.open(c) as? Opened.Seed)?.seed.contentEquals(s) }

    /** What is hidden, newest last; empty while it is locked. */
    suspend fun list(): List<Hidden> = withContext(Dispatchers.IO) { (old() + withSeed { s -> cards().mapNotNull { read(it, s) } }.orEmpty()).sortedBy { it.hiddenAt } }

    private fun cards(): List<File> = dir.listFiles { f -> f.name.endsWith(CARD) }?.toList().orEmpty()
    private fun read(card: File, s: ByteArray): Hidden? = runCatching {
        val id = card.name.removeSuffix(CARD)
        val o = JSONObject(requireNotNull(Motor.abreBytes(card.readBytes(), s)).decodeToString())
        Hidden(id, o.getString("name"), o.getString("mime"), o.getString("album"), o.getLong("at"), File(dir, id + FILE)).takeIf { it.file.exists() }
    }.getOrNull()

    /** Hidden before Luma 1.4, without encryption. */
    private fun old(): List<Hidden> = if (seed == null) emptyList() else runCatching {
        val array = JSONArray(oldIndex.readText())
        (0 until array.length()).map { array.getJSONObject(it) }.map {
            Hidden(it.getString("id"), it.getString("name"), it.getString("mime"), it.getString("album"), it.getLong("at"), File(dir, it.getString("id")), sealed = false)
        }.filter { it.file.exists() }
    }.getOrDefault(emptyList())

    /**
     * Encrypts [items] in. Returns those that are safely in, read again and equal: only their originals may be deleted (the screen does it,
     * with Android's confirmation).
     */
    suspend fun hide(items: List<Pair<Media, String>>, picture: (Media) -> Bitmap?, open: (Uri) -> ParcelFileDescriptor?): List<Pair<Media, Hidden>> =
        withContext(Dispatchers.IO) { busy.withLock {
            if (!ready) return@withLock emptyList()
            items.mapNotNull { (item, mime) ->
                runCatching { requireNotNull(open(item.uri)).use { seal(it, item.name, mime, item.folder, now()) { picture(item) } } }.getOrNull()?.let { item to it }
            }
        } }

    private fun seal(from: ParcelFileDescriptor, name: String, mime: String, album: String, at: Long, picture: () -> Bitmap?): Hidden? {
        val id = UUID.randomUUID().toString()
        val public = publicFile.readBytes()
        val file = File(dir, id + FILE)
        try {
            val n = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE).use { Motor.sella(from.fd, it.fd, public) }
            check(n > 0) { "not sealed" }
            runCatching { picture() }.getOrNull()?.let { small ->
                val jpeg = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
                Motor.sellaBytes(jpeg, public)?.let { save(File(dir, id + MINI), it) }
            }
            val card = JSONObject().put("name", name).put("mime", mime).put("album", album).put("at", at).toString()
            save(File(dir, id + CARD), requireNotNull(Motor.sellaBytes(card.encodeToByteArray(), public)))
            return Hidden(id, name, mime, album, at, file)
        } catch (_: Exception) { remove(id); return null }
    }

    /** Encrypts what was hidden before Luma 1.4, one at a time, and clears what a cut left half done. Returns how many are left without encryption. */
    suspend fun upgrade(): Int = withContext(Dispatchers.IO) { busy.withLock {
        if (!ready || !isOpen) return@withLock 0
        val whole = cards().mapTo(HashSet()) { it.name.removeSuffix(CARD) }
        dir.listFiles { f -> (f.name.endsWith(FILE) || f.name.endsWith(MINI)) && f.name.substringBeforeLast('.') !in whole }?.forEach { it.delete() }
        old().count { e ->
            val done = runCatching { ParcelFileDescriptor.open(e.file, ParcelFileDescriptor.MODE_READ_ONLY).use { seal(it, e.name, e.mime, e.album, e.hiddenAt) { small(e) } } }.getOrNull()
            if (done != null) forgetOld(setOf(e.id))
            done == null
        }
    } }

    private fun small(e: Hidden): Bitmap = Size(SMALL, SMALL).let { if (e.isVideo) ThumbnailUtils.createVideoThumbnail(e.file, it, null) else ThumbnailUtils.createImageThumbnail(e.file, it, null) }

    /** The small picture of [e], or null. */
    suspend fun picture(e: Hidden): Bitmap? = withContext(Dispatchers.IO) { runCatching {
        if (!e.sealed) small(e) else withSeed { s -> Motor.abreBytes(File(dir, e.id + MINI).readBytes(), s) }?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }.getOrNull() }

    /** Back to the phone's photos, in its album; then the hidden one is erased. */
    suspend fun restore(entries: List<Hidden>): Int = withContext(Dispatchers.IO) {
        val w = requireNotNull(writer)
        val done = withSeed { s -> entries.filter { e -> runCatching { w.insert(e.name, e.mime, w.folderFor(e.album, e.isVideo)) { target -> open(e, target, s) } }.isSuccess } }.orEmpty()
        erase(done); done.size
    }

    private fun open(e: Hidden, target: Uri, s: ByteArray) {
        if (!e.sealed) { context.contentResolver.openOutputStream(target).use { out -> e.file.inputStream().use { it.copyTo(requireNotNull(out)) } }; return }
        ParcelFileDescriptor.open(e.file, ParcelFileDescriptor.MODE_READ_ONLY).use { from ->
            requireNotNull(context.contentResolver.openFileDescriptor(target, "rw")).use { to -> check(Motor.abre(from.fd, to.fd, s) >= 0) { "not opened" } }
        }
    }

    /** Gone for good (also used when the user cancels deleting the originals after hiding). */
    suspend fun erase(entries: List<Hidden>) = withContext(Dispatchers.IO) { busy.withLock {
        entries.filter { it.sealed }.forEach { remove(it.id) }
        forgetOld(entries.filterNot { it.sealed }.mapTo(HashSet()) { it.id })
    } }

    private fun remove(id: String) { listOf(CARD, MINI, FILE).forEach { File(dir, id + it).delete() } }

    private fun forgetOld(ids: Set<String>) {
        if (ids.isEmpty() || !oldIndex.exists()) return
        val array = JSONArray(oldIndex.readText())
        val rest = (0 until array.length()).map { array.getJSONObject(it) }.filterNot { it.getString("id") in ids }
        ids.forEach { File(dir, File(it).name).delete() }
        if (rest.isEmpty()) oldIndex.delete() else save(oldIndex, JSONArray(rest).toString().encodeToByteArray())
    }

    /** Runs [work] with its own copy of the seed (wiped after), so [lock] does not cut it. */
    private inline fun <T> withSeed(work: (ByteArray) -> T): T? {
        val s = seed?.copyOf() ?: return null
        return try { work(s) } finally { s.fill(0) }
    }

    /** All or nothing, and on the disk before going on. */
    private fun save(file: File, bytes: ByteArray) {
        val tmp = File(dir, file.name + ".tmp")
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        check(tmp.renameTo(file)) { "not saved" }
    }

    companion object {
        const val SMALL = 320
        private const val PUBLIC = 32L
        private const val FILE = ".age"; private const val MINI = ".mini"; private const val CARD = ".ficha"
    }
}
