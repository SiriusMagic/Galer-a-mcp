package app.luma.gallery.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/**
 * [AlbumPrefs], the bursts kept whole («Conservar todas») and how edits are saved, on this phone only (app
 * preferences; backups are off). Shared by the screens and the MCP tools.
 */
class AlbumSettings(context: Context) {
    private val prefs = context.getSharedPreferences("albums", Context.MODE_PRIVATE)

    fun read(): AlbumPrefs = runCatching {
        val o = JSONObject(prefs.getString(KEY, null) ?: return AlbumPrefs())
        AlbumPrefs(
            sort = runCatching { AlbumSort.valueOf(o.optString("sort")) }.getOrDefault(AlbumSort.COUNT),
            order = o.optJSONArray("order").strings(),
            others = o.optJSONArray("others").strings().toSet(),
            covers = o.optJSONObject("covers")?.let { c -> c.keys().asSequence().associateWith { c.getString(it) } }.orEmpty(),
            memoryOut = o.optJSONArray("memoryOut").strings().toSet(),
        )
    }.getOrDefault(AlbumPrefs())

    fun write(p: AlbumPrefs) = prefs.edit {
        putString(KEY, JSONObject().put("sort", p.sort.name).put("order", JSONArray(p.order)).put("others", JSONArray(p.others.toList()))
            .put("covers", JSONObject(p.covers)).put("memoryOut", JSONArray(p.memoryOut.toList())).toString())
    }

    fun update(change: (AlbumPrefs) -> AlbumPrefs): AlbumPrefs = change(read()).also(::write)

    var keptBursts: Set<String>
        get() = prefs.getStringSet("bursts.kept", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit { putStringSet("bursts.kept", value) }

    /** Ajustes › «Widget Foto destacada»: off hides it from the widget list and empties the ones placed. */
    var widget: Boolean
        get() = prefs.getBoolean("widget.on", true)
        set(value) = prefs.edit { putBoolean("widget.on", value) }

    /** «Cómo guardar» after editing (null: ask each time until the person ticks «Recordar»). */
    var saveMode: SaveMode?
        get() = prefs.getString("save.mode", null)?.let { runCatching { SaveMode.valueOf(it) }.getOrNull() }
        set(value) = prefs.edit { if (value == null) remove("save.mode") else putString("save.mode", value.name) }

    private fun JSONArray?.strings(): List<String> = this?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()

    private companion object { const val KEY = "prefs.v1" }
}

/** After editing: a new copy next to the original, or the original replaced (Android asks first; JPEG only). */
enum class SaveMode { COPY, REPLACE }
