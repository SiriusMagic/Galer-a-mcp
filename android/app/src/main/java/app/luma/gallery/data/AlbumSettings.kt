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

    /** «Conservar todas» in «Duplicadas y parecidas» ([Twin.id]). */
    var keptTwins: Set<String>
        get() = prefs.getStringSet("twins.kept", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit { putStringSet("twins.kept", value) }

    /** Ajustes › «Widget Foto destacada»: off hides it from the widget list and empties the ones placed. */
    var widget: Boolean
        get() = prefs.getBoolean("widget.on", true)
        set(value) = prefs.edit { putBoolean("widget.on", value) }

    /**
     * «Cómo guardar» after editing: a new copy until the person chooses otherwise in Ajustes (null: ask each time).
     * The original is only ever replaced after Android's confirmation.
     */
    var saveMode: SaveMode?
        get() = SaveMode.read(prefs.getString("save.mode", null))
        set(value) = prefs.edit { putString("save.mode", value?.name ?: SaveMode.ASK) }

    /**
     * Once, on the first start of 1.1: who updated from 1.0 without choosing (1.0 then asked each time) keeps
     * «Preguntar»; a new install starts with «Copia nueva». [updated] says the app was installed before this version.
     */
    fun migrateSaveMode(updated: Boolean) {
        if (prefs.getBoolean("save.migrated", false)) return
        val next = SaveMode.migrate(prefs.getString("save.mode", null), updated)
        prefs.edit { putBoolean("save.migrated", true); if (next != null) putString("save.mode", next) }
    }

    private fun JSONArray?.strings(): List<String> = this?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()

    private companion object { const val KEY = "prefs.v1" }
}

/** After editing: a new copy next to the original, or the original replaced (Android asks first; JPEG only). */
enum class SaveMode { COPY, REPLACE;
    companion object {
        const val ASK = "ASK"
        /** What was stored: nothing yet is a new copy; «ASK» asks each time. */
        /** What to store on the first start of 1.1 (null: leave it): nothing stored after an update meant «ask». */
        fun migrate(stored: String?, updated: Boolean): String? = if (stored == null && updated) ASK else null
        fun read(stored: String?): SaveMode? = when (stored) { null -> COPY; ASK -> null; else -> entries.firstOrNull { it.name == stored } ?: COPY }
    }
}
