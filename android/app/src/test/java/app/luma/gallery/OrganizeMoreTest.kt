package app.luma.gallery

import android.net.Uri
import app.luma.gallery.data.AlbumKind
import app.luma.gallery.data.AlbumPrefs
import app.luma.gallery.data.AlbumRules
import app.luma.gallery.data.AlbumSort
import app.luma.gallery.data.Bursts
import app.luma.gallery.data.Featured
import app.luma.gallery.data.Library
import app.luma.gallery.data.Media
import app.luma.gallery.data.Memories
import app.luma.gallery.data.Memory
import app.luma.gallery.data.NameProblem
import app.luma.gallery.data.Places
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset

/** Luma 1.0's album rules: bursts, system albums, order and «Otros», covers, years, places, trash days, memories, widget. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrganizeMoreTest {
    private val utc = ZoneOffset.UTC
    private fun at(day: LocalDate, ms: Long = 0) = day.atStartOfDay(utc).toInstant().toEpochMilli() + ms
    private fun m(id: Long, name: String, folder: String, taken: Long, video: Boolean = false, w: Int = 100, expires: Long = 0) =
        Media(id, Uri.parse("content://media/$id"), name, folder, taken / 1000, video, width = w, height = w, takenAt = taken, expiresAt = expires)
    private val day = LocalDate.of(2025, 6, 14)

    @Test fun burstsByNameAndByTime() {
        val named = (0..3).map { m(it.toLong(), "IMG_20250614_101010_BURST00${it + 1}.jpg", "Camera", at(day, it * 5000L)) }
        val pixel = (0..1).map { m(10L + it, "0000${it}IMG_0000${it}_BURST20250614101010123${if (it == 0) "_COVER" else ""}.jpg", "Camera", at(day, -3_600_000L + 60_000L * it)) }
        val chain = (0..2).map { m(20L + it, "IMG_$it.jpg", "Camera", at(day.minusDays(1), it * 400L)) }
        val apart = listOf(m(30, "a.jpg", "Camera", at(day.minusDays(2))), m(31, "b.jpg", "Camera", at(day.minusDays(2), 5000)))
        val found = Bursts.find(named + pixel + chain + apart)
        assertEquals(listOf(4, 2, 3), found.map { it.items.size })
        assertEquals(named[2], found[0].cover)
        assertEquals(found.drop(1), Bursts.find(named + pixel + chain + apart, ignored = setOf(found[0].id)))
        // «Conservar solo estas»
        assertEquals(named.drop(1), Bursts.toRemove(found[0], setOf(named[0].key)))
        assertNull(Bursts.toRemove(found[0], emptySet()))
        assertNull(Bursts.toRemove(found[0], setOf(named[0].key, "i999")))
    }

    @Test fun systemAlbumsAreBuiltInAndFilter() {
        val rec = m(1, "r.mp4", "ScreenRecorder", at(day), video = true)
        val dl = m(2, "d.jpg", "Download", at(day))
        val bt = m(3, "b.jpg", "bluetooth", at(day))
        val col = m(4, "c.jpg", "Collages", at(day))
        val scan = m(5, "s.jpg", "Escaneos", at(day))
        val trip = m(6, "t.jpg", "Viajes", at(day))
        val cut = m(7, "x.png", "Recortes", at(day))
        val (pinned, more) = Library.albums(listOf(rec, dl, bt, col, scan, trip, cut), emptySet())
        assertEquals(listOf(AlbumKind.ALL, AlbumKind.VIDEOS, AlbumKind.RECORDINGS, AlbumKind.DOWNLOADS, AlbumKind.BLUETOOTH, AlbumKind.COLLAGES, AlbumKind.SCANS, AlbumKind.CUTOUTS),
            pinned.map { it.kind })
        assertEquals(listOf("Viajes"), more.map { it.name })
        assertEquals(listOf(dl), Library.filter(listOf(rec, dl, trip), emptySet(), Library.builtIn(AlbumKind.DOWNLOADS)))
    }

    @Test fun orderOthersCoversAndNames() {
        val a = m(1, "a.jpg", "Alfa", at(day)); val b1 = m(2, "b.jpg", "Beta", at(day.minusDays(9))); val b2 = m(3, "b2.jpg", "Beta", at(day.minusDays(8)))
        val (pinned, more) = Library.albums(listOf(a, b1, b2), emptySet())
        fun names(p: AlbumPrefs) = AlbumRules.arrange(pinned, more, listOf(a, b1, b2), p).second.map { it.id }
        assertEquals(listOf("Beta", "Alfa"), names(AlbumPrefs()))
        assertEquals(listOf("Alfa", "Beta"), names(AlbumPrefs(AlbumSort.NAME)))
        assertEquals(listOf("Alfa", "Beta"), names(AlbumPrefs(AlbumSort.NEWEST)))
        assertEquals(listOf("Beta", "Alfa"), names(AlbumPrefs(AlbumSort.OLDEST)))
        assertEquals(listOf("Alfa", "Beta"), names(AlbumPrefs(AlbumSort.CUSTOM, AlbumRules.move(listOf("Beta", "Alfa"), "Alfa", -1))))
        val hidden = AlbumRules.setOthers(AlbumPrefs(), "Beta", true)
        val (_, main, others) = AlbumRules.arrange(pinned, more, listOf(a, b1, b2), hidden.copy(covers = mapOf("Beta" to b1.key)))
        assertEquals(listOf("Alfa"), main.map { it.id }); assertEquals(b1, others.single().cover)
        assertEquals(NameProblem.EMPTY, AlbumRules.check("  ", listOf("Alfa")))
        assertEquals(NameProblem.DUPLICATE, AlbumRules.check("alfa", listOf("Alfa")))
        assertNull(AlbumRules.check("Alfa", listOf("Alfa"), current = "Alfa"))
        assertEquals(NameProblem.TOO_LONG, AlbumRules.check("x".repeat(41), emptyList()))
        assertEquals(NameProblem.BAD_CHARACTERS, AlbumRules.check("a/b", emptyList()))
        assertEquals(listOf(b1, b2), AlbumRules.mergePlan(listOf(a, b1, b2), listOf("Beta"), "Alfa"))
    }

    @Test fun yearCoversPreferChoiceThenFavoriteThenBiggest() {
        val small = m(1, "s.jpg", "C", at(LocalDate.of(2024, 3, 1)), w = 10)
        val big = m(2, "b.jpg", "C", at(LocalDate.of(2024, 4, 1)), w = 4000)
        val fav = m(3, "f.jpg", "C", at(LocalDate.of(2024, 5, 1)), w = 20)
        val clip = m(4, "v.mp4", "C", at(LocalDate.of(2025, 1, 1)), video = true)
        val years = AlbumRules.years(listOf(small, big, fav, clip), setOf(fav.key), zone = utc)
        assertEquals(listOf(2025, 2024), years.map { it.year }); assertEquals(listOf(1, 3), years.map { it.count })
        assertEquals(fav, years[1].cover)
        assertEquals(big, AlbumRules.years(listOf(small, big, fav), emptySet(), zone = utc)[0].cover)
        assertEquals(small, AlbumRules.years(listOf(small, big, fav), setOf(fav.key), mapOf("year:2024" to small.key), utc)[0].cover)
    }

    @Test fun placesFromGpsWithoutNames() {
        val a = m(1, "a.jpg", "C", at(day)); val b = m(2, "b.jpg", "C", at(day.minusDays(1))); val c = m(3, "c.jpg", "C", at(day)); val d = m(4, "d.jpg", "C", at(day))
        val gps = mapOf(a.key to (-0.181 to -78.467), b.key to (-0.15 to -78.43), c.key to (40.41 to -3.70), d.key to (0.0 to 0.0))
        val places = Places.group(listOf(a, b, c, d), gps)
        assertEquals(listOf(2, 1), places.map { it.items.size })
        assertEquals(a, places[0].cover)
        assertEquals(-0.15, places[0].latitude, 0.001); assertEquals(-78.45, places[0].longitude, 0.001)
        assertEquals("0.15° S, 78.45° W", app.luma.gallery.data.ExifText.coordinates(places[0].latitude, places[0].longitude, digits = 2))
    }

    @Test fun trashDaysLeftRoundUp() {
        val now = 1_000_000_000_000L
        assertEquals(30, Library.daysLeft(m(1, "a", "C", 0, expires = now / 1000 + 30 * 86_400), now))
        assertEquals(1, Library.daysLeft(m(1, "a", "C", 0, expires = now / 1000 + 60), now))
        assertEquals(0, Library.daysLeft(m(1, "a", "C", 0, expires = now / 1000 - 60), now))
        assertEquals(0, Library.daysLeft(m(1, "a", "C", 0), now))
    }

    @Test fun seasonsAndWeekendsAreMemories() {
        val today = LocalDate.of(2025, 11, 20)
        val summer = (0 until 12).map { m(it.toLong(), "s$it.jpg", "C", at(LocalDate.of(2025, 7, 1).plusDays(it.toLong()))) }
        val weekend = (0 until 5).map { m(100L + it, "w$it.jpg", "C", at(LocalDate.of(2025, 11, 8), it * 1000L)) } // a Saturday
        val built = Memories.build(summer + weekend, today, utc)
        assertTrue(built.any { it.kind == Memory.Kind.SEASON && it.year == 2025 && it.month == 6 && it.items.size == 12 })
        assertTrue(built.any { it.kind == Memory.Kind.WEEKEND && it.day == 8 && it.items.size == 5 })
        assertEquals(LocalDate.of(2024, 12, 1), Memories.seasonStart(LocalDate.of(2025, 2, 10)))
    }

    @Test fun featuredIsStableForTheDayAndPrefersThisDay() {
        val old = m(1, "o.jpg", "C", at(LocalDate.of(2020, 6, 14)))
        val fav = m(2, "f.jpg", "C", at(LocalDate.of(2025, 1, 2)))
        val other = m(3, "x.jpg", "C", at(LocalDate.of(2025, 1, 3)))
        assertEquals(old, Featured.pick(listOf(old, fav, other), setOf(fav.key), day, utc))
        assertEquals(fav, Featured.pick(listOf(fav, other), setOf(fav.key), day, utc))
        assertEquals(Featured.pick(listOf(fav, other), emptySet(), day, utc), Featured.pick(listOf(other, fav), emptySet(), day, utc))
        assertNull(Featured.pick(emptyList(), emptySet(), day, utc))
    }

    @Test fun slideshowTimesTheChangesAndLoops() {
        val photos = (1..3).map { m(it.toLong(), "$it.jpg", "C", at(day, it * 1000L)) } + m(9, "v.mp4", "C", at(day), video = true)
        val plan = app.luma.gallery.data.Slideshow.plan(photos, seconds = 99)
        assertEquals(3, plan.items.size); assertEquals(10, plan.seconds)
        val s = app.luma.gallery.data.Slideshow
        val one = app.luma.gallery.data.SlideshowPlan(plan.items, 3)
        assertEquals(app.luma.gallery.data.SlideFrame(0, 1, 0f, 0f), s.at(one, 0))
        assertEquals(1f, s.at(one, 2999)!!.change, 0.01f)
        assertEquals(0, s.at(one, 9000)!!.index)                 // loops
        assertNull(s.at(one.copy(loop = false), 9000))
        assertNull(s.at(one.copy(loop = false), 6500)!!.next)     // the last one does not change into anything
        assertEquals(1.12f, s.kenBurns(0, 1f).first, 0.001f)
    }
}
