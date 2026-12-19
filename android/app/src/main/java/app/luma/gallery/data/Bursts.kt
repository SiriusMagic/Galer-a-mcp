package app.luma.gallery.data

/** Photos shot in one go: the same folder, one right after another. */
data class Burst(val id: String, val items: List<Media>) {
    /** The middle shot represents the burst (the first and last are often blurred by the press of the button). */
    val cover: Media get() = items[items.size / 2]
}

/**
 * «Ráfagas» (pure, tested). A burst is either the files the camera names «…BURST…» with the same stem, or at least
 * [MIN_CHAIN] photos in the same folder, each taken at most [GAP_MS] after the one before.
 */
object Bursts {
    const val GAP_MS = 1_000L
    const val MIN_CHAIN = 3

    fun find(media: List<Media>, ignored: Set<String> = emptySet()): List<Burst> {
        val photos = media.filterNot { it.isVideo }
        val named = photos.mapNotNull { m -> stem(m.name)?.let { m.folder + "/" + it to m } }.groupBy({ it.first }, { it.second })
            .values.filter { it.size >= 2 }.map { it.sortedBy(Media::takenAt) }
        val taken = named.flatten().mapTo(HashSet()) { it.key }
        val chains = photos.filterNot { it.key in taken }.groupBy { it.folder }.values.flatMap { folder ->
            val sorted = folder.sortedBy { it.takenAt }
            val out = ArrayList<List<Media>>()
            var run = ArrayList<Media>()
            sorted.forEach { m ->
                if (run.isNotEmpty() && m.takenAt - run.last().takenAt > GAP_MS) { if (run.size >= MIN_CHAIN) out += run; run = ArrayList() }
                run += m
            }
            if (run.size >= MIN_CHAIN) out += run
            out
        }
        return (named + chains).map { Burst("b" + it.first().key, it) }.filterNot { it.id in ignored }
            .sortedByDescending { it.items.first().takenAt }
    }

    /** «IMG_20240101_101010_BURST003.jpg» → «IMG_20240101_101010_»; null when the name says nothing of a burst. */
    fun stem(name: String): String? {
        val i = name.indexOf("BURST", ignoreCase = true).takeIf { it >= 0 } ?: return null
        // Cameras put the shot number either right after BURST or before it; the timestamp part is what they share.
        val before = name.substring(0, i)
        val after = name.substring(i + 5).substringBeforeLast('.').replace(Regex("^\\d{1,4}(?!\\d)"), "")
        return before.replace(Regex("(?<!\\d)\\d{1,5}(?!\\d)"), "") + "|" + after.replace(Regex("_?COVER", RegexOption.IGNORE_CASE), "")
    }

    /**
     * «Conservar solo estas»: what goes to the trash. [keep] must name at least one shot of the burst; anything else
     * is refused (null) so a burst is never emptied by mistake.
     */
    fun toRemove(burst: Burst, keep: Set<String>): List<Media>? {
        val kept = burst.items.filter { it.key in keep }
        if (kept.isEmpty() || keep.any { k -> burst.items.none { it.key == k } }) return null
        return burst.items.filterNot { it.key in keep }
    }
}
