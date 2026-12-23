package app.luma.gallery.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.luma.gallery.R
import app.luma.gallery.data.Media
import app.luma.gallery.mcp.Confirm
import app.luma.gallery.mcp.GalleryData
import app.luma.gallery.mcp.PendingAsks
import app.luma.gallery.mcp.Plan
import app.luma.gallery.mcp.ToolFailure
import java.io.File

/** A question on the screen: what the AI asked and what it would do, both as they were read when it opened. */
class Asked(val confirm: Confirm, val plan: Plan)

/** The AI's questions in the app: open one, and do exactly what was on the screen, once, or nothing. */
class AskDesk(private val state: GalleryState) {
    /** Where the questions wait, and the gallery they are about, read again each time (the activity gives them). */
    var pending: PendingAsks? = null
    var data: GalleryData? = null
    /** Does a [Plan] the person confirmed; what to tell them (null: it tells them itself). */
    var act: suspend (Plan) -> Int? = { R.string.ask_failed }
    /** Runs what a tap starts (the activity's own scope: the dialog's ends with it). */
    var launch: (suspend () -> Unit) -> Unit = {}
    /** The original Luma kept of a photo, to see it before it goes back. */
    var original: (Media) -> File? = { null }
    var shown by mutableStateOf<Asked?>(null); private set
    /** What to tell the person (a text of the app), until it is shown. */
    var notice by mutableStateOf<Int?>(null)
    /** A question got its answer: its notification goes. */
    var onDecided: (String) -> Unit = {}
    private var waiting: String? = null

    /** Opens the question [id]; one that isn't there never closes the one being read, nor what is being made. */
    suspend fun review(id: String) {
        val asks = pending ?: return
        if (shown != null) return
        val c = asks.get(id)
        if (c != null && state.working) { waiting = id; notice = R.string.ask_editing; return }
        val plan = c?.let { now(it) }
        if (shown != null) return                                                                  // another one opened meanwhile
        if (c == null || plan == null || plan.empty) { asks.take(id); onDecided(id); notice = R.string.ask_gone; return }
        shown = Asked(c, plan)
    }

    /** The editor (or what was being made) closed: the question that came meanwhile. */
    suspend fun resume() { if (!state.working) waiting?.let { waiting = null; review(it) } }

    private suspend fun now(c: Confirm): Plan? = try { data?.let { Plan.of(c.tool, c.args, it) } } catch (_: ToolFailure) { null }

    /** Not now: it stays in its notification. */
    fun close() { shown = null }

    /** The person's answer to [shown]; true when it was done (or Android is asking about it). */
    suspend fun decide(yes: Boolean): Boolean {
        val seen = shown ?: return false
        shown = null; onDecided(seen.confirm.id)
        val c = pending?.take(seen.confirm.id)
        if (!yes) return false
        if (c == null || !c.same(seen.confirm)) { notice = R.string.ask_gone; return false }
        if (now(c) != seen.plan) { notice = R.string.ask_changed; return false }
        notice = act(seen.plan)
        return notice != R.string.ask_failed
    }
}
