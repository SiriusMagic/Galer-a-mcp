package app.luma.gallery.data

import android.content.Context
import java.io.File

/**
 * «Restaurar original»: before Luma writes an edit over a photo (after Android's confirmation), it keeps the photo's
 * original bytes in its own private folder (never shared, removed with the app). Restoring writes them back, again
 * only after Android's confirmation. Only the first original is kept, so restoring always brings back the photo as
 * it was before Luma's first replace.
 */
class Originals(context: Context) {
    private val dir = File(context.filesDir, "originals")

    fun has(key: String) = file(key).isFile

    /** The keys of the photos whose original is kept. */
    fun keys(): Set<String> = dir.listFiles()?.filter { it.name.endsWith(OriginalRules.SUFFIX) }
        ?.map { it.name.removeSuffix(OriginalRules.SUFFIX) }?.toSet().orEmpty()

    /** Keeps [bytes] as [key]'s original unless one is already kept; drops the oldest past the limits. */
    fun keep(key: String, bytes: ByteArray) {
        if (has(key)) return
        dir.mkdirs()
        file(key).writeBytes(bytes)
        val kept = dir.listFiles()?.map { OriginalRules.Kept(it.name.removeSuffix(OriginalRules.SUFFIX), it.length(), it.lastModified()) }.orEmpty()
        OriginalRules.toDrop(kept, keep = key).forEach { forget(it) }
    }

    fun read(key: String): ByteArray? = file(key).takeIf { it.isFile }?.readBytes()

    /** The kept file, to look at it before it goes back. */
    fun kept(key: String): File? = file(key).takeIf { it.isFile }

    fun forget(key: String) { file(key).delete() }

    private fun file(key: String) = File(dir, OriginalRules.fileName(key))
}

/** The rules of [Originals] (pure, tested). */
object OriginalRules {
    const val SUFFIX = ".orig"
    const val MAX_COUNT = 40
    const val MAX_BYTES = 300L * 1024 * 1024

    /**
     * Writing over a photo: when [replace], [keep] the original first and only then [write]; if keeping fails, nothing
     * is written (the exception goes up). A copy ([replace] false) just writes.
     */
    inline fun keepFirst(replace: Boolean, keep: () -> Unit, write: () -> Unit) {
        if (replace) keep()
        write()
    }

    data class Kept(val key: String, val bytes: Long, val at: Long)

    /** A file name for [key] that cannot leave the folder. */
    fun fileName(key: String) = key.filter { it.isLetterOrDigit() || it == '_' }.ifEmpty { "_" } + SUFFIX

    /** Which originals to forget, oldest first, so at most [maxCount] and [maxBytes] stay; [keep] is never dropped. */
    fun toDrop(kept: List<Kept>, maxCount: Int = MAX_COUNT, maxBytes: Long = MAX_BYTES, keep: String? = null): List<String> {
        val newestFirst = kept.sortedByDescending { it.at }
        var bytes = 0L; var count = 0
        val drop = ArrayList<String>()
        newestFirst.sortedByDescending { it.key == keep }.forEach { k ->
            if (k.key != keep && (count + 1 > maxCount || bytes + k.bytes > maxBytes)) drop += k.key
            else { count++; bytes += k.bytes }
        }
        return drop
    }
}
