package app.luma.gallery.data

/** How one picture gives way to the next. KEN_BURNS also zooms slowly while it is on screen. */
enum class Transition { FADE, SLIDE, KEN_BURNS }

/** «Presentación»: the photos (videos are skipped), seconds each and the transition. */
data class SlideshowPlan(val items: List<Media>, val seconds: Int = 3, val transition: Transition = Transition.KEN_BURNS, val loop: Boolean = true)

/** Where the show is at a given moment: the picture, the next one and how far the change between them has gone. */
data class SlideFrame(val index: Int, val next: Int?, val progress: Float, val change: Float)

/** Pure rules of the presentation (tested). */
object Slideshow {
    const val MIN_SECONDS = 2
    const val MAX_SECONDS = 10
    /** The last part of each slide spent changing to the next one. */
    const val CHANGE_MS = 700L

    fun plan(media: List<Media>, seconds: Int = 3, transition: Transition = Transition.KEN_BURNS): SlideshowPlan =
        SlideshowPlan(media.filterNot { it.isVideo }, seconds.coerceIn(MIN_SECONDS, MAX_SECONDS), transition)

    fun totalMs(plan: SlideshowPlan) = plan.items.size * plan.seconds * 1000L

    /** The frame at [elapsedMs]; null when a show that does not loop has ended (or there is nothing to show). */
    fun at(plan: SlideshowPlan, elapsedMs: Long): SlideFrame? {
        val n = plan.items.size
        if (n == 0) return null
        val slide = plan.seconds * 1000L
        if (!plan.loop && elapsedMs >= slide * n) return null
        val t = Math.floorMod(elapsedMs, slide * n)
        val index = (t / slide).toInt()
        val inside = t - index * slide
        val next = if (index + 1 < n) index + 1 else if (plan.loop && n > 1) 0 else null
        val change = if (next == null) 0f else ((inside - (slide - CHANGE_MS)).toFloat() / CHANGE_MS).coerceIn(0f, 1f)
        return SlideFrame(index, next, inside.toFloat() / slide, change)
    }

    /** Ken Burns: scale from 1 to 1.12 and a small drift whose direction changes from photo to photo. */
    fun kenBurns(index: Int, progress: Float): Triple<Float, Float, Float> {
        val scale = 1f + 0.12f * progress
        val dir = listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)[index % 4]
        return Triple(scale, dir.first * 0.04f * progress, dir.second * 0.04f * progress)
    }
}
