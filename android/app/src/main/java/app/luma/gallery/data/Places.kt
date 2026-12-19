package app.luma.gallery.data

import android.content.Context
import java.io.File
import kotlin.math.floor

/** A spot on the map from the photos' own GPS: a square of [Places.CELL]° and what was taken inside it. */
data class Place(val id: String, val latitude: Double, val longitude: Double, val items: List<Media>) {
    val cover: Media get() = items.first()
}

/**
 * «Lugares» without internet: photos grouped by the GPS the camera wrote, in squares of 0.1° (about 11 km). There
 * are no place names: they would need an online service. Pure, tested.
 */
object Places {
    const val CELL = 0.1

    /** [where] maps a [Media.key] to (latitude, longitude). Biggest places first; inside, newest first. */
    fun group(media: List<Media>, where: Map<String, Pair<Double, Double>>, cell: Double = CELL): List<Place> =
        media.mapNotNull { m -> where[m.key]?.takeIf { valid(it) }?.let { cellOf(it, cell) to m } }
            .groupBy({ it.first }, { it.second }).map { (c, items) ->
                Place("place:${c.first}:${c.second}", (c.first + .5) * cell, (c.second + .5) * cell, items.sortedByDescending { it.takenAt })
            }.sortedWith(compareByDescending<Place> { it.items.size }.thenBy { it.id })

    fun cellOf(p: Pair<Double, Double>, cell: Double = CELL) = floor(p.first / cell).toLong() to floor(p.second / cell).toLong()

    /** 0,0 is what phones write when they had no fix. */
    fun valid(p: Pair<Double, Double>) = p.first in -90.0..90.0 && p.second in -180.0..180.0 && !(p.first == 0.0 && p.second == 0.0)
}

/**
 * What [ExifReader] found for each photo («lat,lon», or «-» for none), in a private file so each photo is read once.
 * Nothing leaves the phone.
 */
class PlaceIndex(context: Context) {
    private val file = File(context.filesDir, "places.tsv")

    fun read(): Map<String, Pair<Double, Double>?> = runCatching {
        file.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 2) null else parts[0] to parts[1].split(',').takeIf { it.size == 2 }?.let { (a, b) ->
                a.toDoubleOrNull()?.let { la -> b.toDoubleOrNull()?.let { lo -> la to lo } }
            }
        }.toMap()
    }.getOrDefault(emptyMap())

    fun write(found: Map<String, Pair<Double, Double>?>) = runCatching {
        file.writeText(found.entries.joinToString("\n") { (k, v) -> k + "\t" + (v?.let { "${it.first},${it.second}" } ?: "-") })
    }

    fun clear() { file.delete() }
}
