package com.lumera.app.album

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar
import java.util.Random
import kotlin.math.abs

/** The album: no picture drawn larger than it is or out of its shape, the screen filled, the order it goes in. */
class AlbumTest {
    private fun photo(id: Int, w: Int, h: Int, taken: Long = 0L, sharp: Float = 0f) = Photo("p$id", File("p$id.jpg"), w, h, taken, id.toLong(), sharp = sharp)
    private val shapes = listOf(4032 to 3024, 3024 to 4032, 4032 to 2268, 3000 to 2000, 2000 to 3000, 1920 to 1080, 1080 to 1920, 3024 to 3024, 1600 to 1200)

    @Test
    fun `a collage fills the screen with every picture whole and none enlarged`() {
        val rnd = Random(4)
        val photos = List(40) { i -> shapes[rnd.nextInt(shapes.size)].let { photo(i, it.first, it.second) } }
        var found = 0
        repeat(12) { t ->
            val (layout, chosen) = AlbumCollage.find(photos.shuffled(Random(t.toLong())), 5, 9, 3840f, 2160f, 14f, clock = true, rnd = Random(t + 1L)) ?: return@repeat
            found++
            var area = 0f
            chosen.forEachIndexed { i, p ->
                val r = layout.rects[i]
                val w = r[2] - r[0]
                val h = r[3] - r[1]
                assertTrue("${p.w} wide drawn $w", w <= p.w * 1.005f)
                assertTrue("its own shape", abs(w / h - p.aspect) / p.aspect < 0.02f)
                assertTrue("on the screen", r[0] > -1f && r[1] > -1f && r[2] < 3841f && r[3] < 2161f)
                area += (w + 14f) * (h + 14f)
            }
            val c = layout.clock!!
            area += (c[2] - c[0] + 14f) * (c[3] - c[1] + 14f)
            assertEquals("no hole anywhere", 1f, area / (3854f * 2174f), 0.01f)
        }
        assertTrue("found $found of 12", found >= 10)
    }

    @Test
    fun `a picture too small for its place is refused`() {
        val tree = AlbumCollage.Cut.Split(true, listOf(AlbumCollage.Cut.Leaf(0), AlbumCollage.Cut.Leaf(1)))
        assertNotNull(AlbumCollage.solve(tree, floatArrayOf(0.888f, 0.888f), intArrayOf(3000, 3000), 3840f, 2160f, 0f))
        assertNull(AlbumCollage.solve(tree, floatArrayOf(0.888f, 0.888f), intArrayOf(3000, 1000), 3840f, 2160f, 0f))
    }

    @Test
    fun `every picture is dealt before any comes again`() {
        val photos = List(30) { photo(it, 4000, 3000) }
        val deck = AlbumDeck(photos, AlbumOrder.Time, 0L, Random(1))
        assertEquals(30, List(30) { deck.take().also { p -> deck.leave(p) } }.toSet().size)
    }

    @Test
    fun `one on the screen is passed over`() {
        val deck = AlbumDeck(List(3) { photo(it, 4000, 3000) }, AlbumOrder.Time, 0L, Random(1))
        val a = deck.take()
        val b = deck.take()
        val c = deck.take()
        assertEquals(3, setOf(a, b, c).size)
        deck.leave(b)
        assertEquals(b, deck.ahead(1).first())
    }

    @Test
    fun `a burst is its sharpest picture, and a moment stays together`() {
        val t = 1_700_000_000_000L
        val burst = listOf(photo(1, 4000, 3000, t, 1f), photo(2, 4000, 3000, t + 900, 5f), photo(3, 4000, 3000, t + 1_800, 2f))
        val later = listOf(photo(4, 4000, 3000, t + 60_000, 1f), photo(5, 4000, 3000, t + 90_000_000, 1f))
        val order = AlbumDeck.arrange(burst + later, AlbumOrder.Moments, t, Random(2)).map { it.id }
        assertEquals(setOf("p2", "p4", "p5"), order.toSet())
        assertEquals(1, abs(order.indexOf("p2") - order.indexOf("p4")))
    }

    @Test
    fun `pictures only saved at the same moment are no burst`() {
        val t = 1_700_000_000_000L
        val saved = List(4) { i -> photo(i, 4000, 3000).let { Photo(it.id, it.file, it.w, it.h, t + i * 300L, it.added, shot = false) } }
        assertEquals(4, AlbumDeck.many(saved))
        assertEquals(1, AlbumDeck.many(saved.map { Photo(it.id, it.file, it.w, it.h, it.taken, it.added) }))
    }

    @Test
    fun `these days in earlier years come first`() {
        val now = Calendar.getInstance().apply { set(2026, 11, 31, 20, 0) }.timeInMillis
        val then = Calendar.getInstance().apply { set(2024, 0, 2, 12, 0) }.timeInMillis
        assertEquals(3, AlbumDeck.yearsAgo(then, now))
        val order = AlbumDeck.arrange(listOf(photo(1, 4000, 3000, now - 9_000_000_000L), photo(2, 4000, 3000, then)), AlbumOrder.Moments, now, Random(3))
        assertEquals("p2", order.first().id)
    }

    @Test
    fun `on this day goes year by year, and the turn of the year is one week`() {
        val now = day(2026, 11, 30)
        val photos = listOf(photo(1, 4000, 3000, day(2024, 0, 1)), photo(2, 4000, 3000, day(2023, 11, 29)), photo(3, 4000, 3000, day(2020, 11, 30)), photo(4, 4000, 3000, day(2022, 5, 1)), photo(5, 4000, 3000, 0))
        val years = AlbumDeck.thisDay(photos, now)
        assertEquals(listOf(6, 3), years.map { it.ago })
        assertEquals(listOf("p2", "p1"), years.last().photos.map { it.id })
        assertTrue(years.all { it.week })
        // With nothing from these days, every year by what it has nearest them
        val else_ = AlbumDeck.thisDay(listOf(photo(1, 4000, 3000, day(2022, 5, 1)), photo(2, 4000, 3000, day(2022, 9, 1)), photo(3, 4000, 3000, day(2024, 2, 1))), now)
        assertEquals(listOf("p2", "p3"), else_.map { it.photos.single().id })
        assertFalse(else_.any { it.week })
    }

    @Test
    fun `what is to be seen in a picture is kept from behind Home's tiles`() {
        val busy = FloatArray(100).also { it[6 * 10 + 5] = 1f }
        val low = Photo("low", File("low.jpg"), 3840, 4800, 0L, 0L, busy = busy)
        val at = AlbumWallpaper.placed(low)
        val y = ((2160 - 4800 * at.k) * at.y + 4800 * at.k * 0.65f) / 2160
        assertTrue("stands at $y", y in 0.05f..0.55f)
        assertTrue(at.k <= 1f)
    }

    @Test
    fun `behind Home only one with the pixels fills the screen`() {
        assertTrue(AlbumWallpaper.fills(photo(1, 4032, 3024)))
        assertFalse(AlbumWallpaper.fills(photo(2, 1920, 1080)))
        assertFalse(AlbumWallpaper.fills(photo(3, 3024, 4032)))
    }

    @Test
    fun `a view with too few pictures shows them whole instead`() {
        assertEquals(AlbumView.Full, AlbumView.Rivers.of(4))
        assertEquals(AlbumView.Rivers, AlbumView.Rivers.of(30))
        assertTrue(AlbumView.round.all { it.of(1) == AlbumView.Full })
    }

    // ---- The shelf ----

    private fun day(year: Int, month: Int, day: Int) = Calendar.getInstance().apply { clear(); set(year, month, day, 12, 0) }.timeInMillis

    @Test
    fun `the shelf stands in two rows by month, the newest first`() {
        val rnd = Random(2)
        val photos = List(40) { i -> shapes[rnd.nextInt(shapes.size)].let { photo(i, it.first, it.second, day(2026, 5 - i / 10, 1 + rnd.nextInt(27))) } }.shuffled(Random(3))
        val shelf = AlbumShelf(photos)
        assertEquals(2, shelf.rows)
        assertEquals(listOf("June 2026", "May 2026", "April 2026", "March 2026"), shelf.groups.map { it.title })
        assertEquals(photos.toSet(), shelf.order.toSet())
        assertEquals(photos.sortedByDescending { it.taken }.map { it.taken }, shelf.order.map { it.taken })
        // nothing over anything else, and every one in its own shape
        for (r in 0..1) shelf.spots.filter { it.row == r }.sortedBy { it.x }.zipWithNext().forEach { (a, b) -> assertTrue(a.x + a.wide + AlbumShelf.GAP <= b.x + 0.01f) }
        shelf.spots.forEach { assertEquals(it.photo.aspect, it.wide / shelf.high, 0.02f) }
        shelf.groups.zipWithNext().forEach { (a, b) -> assertTrue(a.x + a.wide < b.x) }
    }

    @Test
    fun `every picture on the shelf can be reached, and the way back is there`() {
        val rnd = Random(7)
        val shelf = AlbumShelf(List(33) { i -> shapes[rnd.nextInt(shapes.size)].let { photo(i, it.first, it.second, if (i % 9 == 0) 0L else day(2020 + i % 5, i % 12, 3)) } })
        val seen = HashSet<Int>()
        for (row in 0..1) {
            var at = 0
            repeat(40) { at = shelf.side(at, 1, row); seen += at }
            repeat(40) { at = shelf.side(at, -1, row) }
            assertEquals("back at Add from phone", 0, at)
        }
        assertEquals((1..33).toSet(), seen)
        for (i in 1..33) {
            val s = shelf.spots[i - 1]
            val to = shelf.other(i, if (s.row == 0) 1 else -1)!!
            assertTrue("straight over or under", abs(shelf.spots[to - 1].mid - s.mid) < 200f)
            assertNull(shelf.other(i, if (s.row == 0) -1 else 1))
        }
    }

    @Test
    fun `a small album stands in one row, an empty one is only Add from phone`() {
        val one = AlbumShelf(List(5) { photo(it, 4000, 3000) })
        assertEquals(1, one.rows)
        assertEquals("", one.groups.single().title)
        assertEquals(0, AlbumShelf(emptyList()).side(0, 1, 0))
        assertNull(AlbumShelf(emptyList()).other(0, 1))
        assertEquals(5, one.side(0, 9, 1))
    }

    // ---- Where one stands behind Home ----

    @Test
    fun `a picture moved about on Home is never enlarged and never leaves a hole it did not have`() {
        val rnd = Random(5)
        for ((w, h) in shapes + (400 to 300) + (12000 to 2500)) {
            val p = photo(1, w, h)
            val sizes = AlbumWallpaper.sizes(p)
            assertTrue(sizes.isNotEmpty() && sizes.all { it <= 1f } && sizes.zipWithNext().all { (a, b) -> b > a })
            var at = AlbumWallpaper.placed(p)
            repeat(200) {
                at = if (rnd.nextInt(6) == 0) AlbumWallpaper.sized(p, at) else AlbumWallpaper.moved(p, at, (rnd.nextInt(3) - 1) * 160f, (rnd.nextInt(3) - 1) * 160f)
                assertTrue(at.k <= 1f && at.x in 0f..1f && at.y in 0f..1f)
                val (left, top) = AlbumWallpaper.corner(p, at)
                if (p.w * at.k >= 3840f) assertTrue(left <= 0.5f && left + p.w * at.k >= 3839f) else assertTrue(left >= -0.5f && left + p.w * at.k <= 3841f)
                if (p.h * at.k >= 2160f) assertTrue(top <= 0.5f && top + p.h * at.k >= 2159f) else assertTrue(top >= -0.5f && top + p.h * at.k <= 2161f)
            }
        }
    }

    @Test
    fun `an arrow moves the picture the way it points, by as much`() {
        val p = photo(1, 6000, 4000)
        val at = AlbumWallpaper.Place(0.5f, 0.5f, 0.8f)
        val to = AlbumWallpaper.moved(p, at, 160f, 0f)
        assertEquals(160f, AlbumWallpaper.corner(p, to).first - AlbumWallpaper.corner(p, at).first, 1.5f)
        val small = photo(2, 2000, 1500)
        val s = AlbumWallpaper.placed(small)
        assertEquals("no further than the corner it stands in", s, AlbumWallpaper.moved(small, s, 160f, 0f))
        assertEquals(-160f, AlbumWallpaper.corner(small, AlbumWallpaper.moved(small, s, -160f, 0f)).first - AlbumWallpaper.corner(small, s).first, 1.5f)
    }

    @Test
    fun `a thread is true of all its pictures, and says nothing of nearly the whole album`() {
        val rnd = Random(3)
        val summer = List(12) { photo(it, 4000, 3000, day(2024, 5 + it % 3, 2 + it)) }
        val others = List(30) { photo(100 + it, 4000, 3000, day(2020 + rnd.nextInt(4), listOf(0, 3, 9)[rnd.nextInt(3)], 1 + rnd.nextInt(27))) }
        val all = AlbumThreads.of(summer + others)
        val found = all.first { it.title == "Summer 2024" }
        assertEquals(summer.toSet(), found.photos.toSet())
        assertTrue(all.all { it.photos.size in AlbumThreads.LEAST..(42 * 7 / 10) })
        // (one picture leads on: the next thread has it too, and none is told twice in a row)
        val next = AlbumThreads.next(all, AlbumView.Gallery, summer[0], listOf(found.key), rnd)
        assertTrue(next == null || (summer[0] in next && next.key != found.key))
        assertTrue(AlbumThreads.of(emptyList()).isEmpty())
        // December belongs to the winter of the year after
        assertTrue(AlbumThreads.of(List(6) { photo(it, 9, 9, day(2023, 11, 3 + it)) } + List(4) { photo(20 + it, 9, 9, day(2024, 1, 3 + it)) } + others).any { it.title == "Winter 2023\u201324" && it.photos.size == 10 })
    }

    @Test
    fun `a view on a thread shows all of it before anything else`() {
        val all = List(40) { photo(it, 4000, 3000, day(2024, if (it < 9) 6 else it % 5, 1 + it % 27)) }
        val thread = AlbumThreads.of(all).first { it.title == "July 2024" }
        val deck = AlbumDeck(all, AlbumOrder.Moments, 0L, Random(2))
        val dealt = HashSet<String>()
        repeat(9) { val p = deck.ahead(2, thread, dealt, 1).first(); assertTrue(p in thread); assertTrue(dealt.add(p.id)); deck.take(p); deck.leave(p) }
        assertFalse(deck.ahead(2, thread, dealt, 1).first() in thread && deck.ahead(2, thread, dealt, 1).first().id !in dealt)
        assertEquals(12, deck.ahead(12, thread, dealt, 3).distinct().size)
    }

    @Test
    fun `two upright ones fill Home side by side, each with its own pixels`() {
        val t = day(2025, 6, 1)
        val a = photo(1, 3024, 4032, t)
        val same = photo(2, 3024, 4032, t + 3_600_000L)
        val later = photo(3, 2160, 3840, t + 40 * 86_400_000L)
        val mates = AlbumWallpaper.mates(a, listOf(later, a, same, photo(4, 1080, 1920, t), photo(5, 4032, 3024, t)))
        assertEquals(listOf(same, later), mates)
        for (m in mates) {
            val at = AlbumWallpaper.paired(a, m)
            val there = AlbumWallpaper.beside(m)
            assertTrue(at.k <= 1f && there.k <= 1f && at.beside == m)
            val (x, y) = AlbumWallpaper.corner(a, at)
            assertTrue(x <= 1921f && x + a.w * at.k >= 3839f && y <= 0f && y + a.h * at.k >= 2159f)
            val (u, v) = AlbumWallpaper.corner(m, there)
            assertTrue(u <= 1f && u + m.w * there.k >= 1919f && v <= 0f && v + m.h * there.k >= 2159f)
        }
        // Round all the sizes and back to where it began
        var at = AlbumWallpaper.placed(a)
        val seen = ArrayList<AlbumWallpaper.Place>()
        repeat(AlbumWallpaper.sizes(a).size) { at = AlbumWallpaper.sized(a, at); seen.add(at) }
        assertTrue("a size is no second picture", seen.none { it.beside != null })
        assertNull(AlbumWallpaper.sized(a, AlbumWallpaper.paired(a, same)).beside)
    }

    @Test
    fun `a picture alone under its year stands as high as both rows, and is reached from either`() {
        val shelf = AlbumShelf(listOf(photo(99, 4000, 3000, day(2026, 5, 1))) + List(20) { photo(it, 4000, 3000, day(2024, 1 + it % 9, 1 + it)) })
        assertEquals(2, shelf.rows)
        val alone = shelf.placeOf("p99")
        assertTrue(shelf.spots[alone - 1].tall && shelf.spots.count { it.tall } == 1)
        for (row in 0..1) assertEquals(alone, shelf.side(0, 1, row))
        // (and on from it along the row one came by)
        for (row in 0..1) assertEquals(row, shelf.spots[shelf.side(alone, 1, row) - 1].row)
        assertNull(shelf.other(alone, 1))
    }

    @Test
    fun `a colour has a name only where there is some of it`() {
        assertEquals(3, Photo.lightOf(0xFF2060D0.toInt()))
        assertEquals(1, Photo.lightOf(0xFFE0A030.toInt()))
        assertEquals(2, Photo.lightOf(0xFF30A040.toInt()))
        assertEquals(0, Photo.lightOf(0xFFD02020.toInt()))
        assertEquals(-1, Photo.lightOf(0xFF808488.toInt()))
        assertEquals(-1, Photo.lightOf(0xFF050A14.toInt()))
    }

    private fun people(id: Int, w: Int, h: Int, vararg faces: Float) = Photo("p$id", File("p$id.jpg"), w, h, 1_000_000_000L * id, 0L, faces = faces, finder = AlbumFaces.FINDER)

    @Test
    fun `nobody's head is cut where two stand side by side, or lies behind Home's tiles`() {
        val high = people(1, 2688, 4032, 0.42f, 0.28f, 0.055f, 0.68f, 0.21f, 0.04f)
        // (somebody at the very foot can't be both on the screen and above the tiles)
        val low = people(2, 2688, 4032, 0.5f, 0.97f, 0.05f)
        val wide = people(3, 3000, 3600, 0.12f, 0.3f, 0.04f, 0.5f, 0.25f, 0.04f)
        val all = listOf(high, low, wide)
        assertEquals(listOf("p3"), AlbumWallpaper.mates(high, all).map { it.id })
        assertTrue(AlbumWallpaper.mates(low, all).isEmpty())
        for ((right, left) in listOf(high to wide, wide to high)) {
            val at = AlbumWallpaper.paired(right, left)
            for ((p, place, sideways) in listOf(Triple(right, at, 0.5f..1f), Triple(left, AlbumWallpaper.beside(left), 0f..0.5f))) {
                val (left, top) = AlbumWallpaper.corner(p, place)
                val wide = p.w * place.k
                for (i in 0 until p.faces!!.size / 3) {
                    val x = (left + p.faces!![i * 3] * wide) / AlbumWallpaper.W
                    val y = (top + p.faces!![i * 3 + 1] * p.h * place.k) / AlbumWallpaper.H
                    assertTrue("${p.id} at $x", x in sideways)
                    assertTrue("${p.id} at $y down", y > 0f && y < AlbumWallpaper.homeTabs + AlbumWallpaper.TILES)
                }
                assertTrue("no hole beside it", if (sideways.start > 0f) left < AlbumWallpaper.W * 0.5f && left + wide > AlbumWallpaper.W - 1f else left + wide > AlbumWallpaper.W * 0.5f && left < 1f)
            }
        }
        // (up and down keeps it in its half)
        val at = AlbumWallpaper.paired(wide, high)
        assertEquals(at.x, AlbumWallpaper.moved(wide, at, 0f, 40f).x, 0f)
    }

    @Test
    fun `years are counted one way, and over the turn of the year by the calendar`() {
        fun day(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, m, d, 12, 0) }.timeInMillis
        assertEquals("Two years ago this week", AlbumDeck.memory(day(2024, Calendar.JUNE, 4), day(2026, Calendar.JUNE, 5)))
        assertEquals("The last days of 2024", AlbumDeck.memory(day(2024, Calendar.DECEMBER, 31), day(2027, Calendar.JANUARY, 1)))
        assertEquals("The first days of 2024", AlbumDeck.memory(day(2024, Calendar.JANUARY, 2), day(2026, Calendar.DECEMBER, 31)))
        assertNull(AlbumDeck.memory(day(2024, Calendar.MARCH, 2), day(2026, Calendar.JUNE, 5)))
        assertTrue(AlbumDeck.isMemory("The last days of 2024"))
    }

    @Test
    fun `the face finder's file holds what the net asks for, and sees no one in an empty picture`() {
        assertNull(AlbumFaces.find(IntArray(160 * 96) { 0xFF335577.toInt() }, 160, 96))
    }

    @Test
    fun `somebody always hidden in a picture of the whole screen gets it a little smaller`() {
        val low = people(7, 4032, 2688, 0.55f, 0.5f, 0.05f, 0.4f, 0.18f, 0.05f)
        val at = AlbumWallpaper.placed(low)
        assertTrue("${at.k}", AlbumWallpaper.clear(low, at) && at.k <= 1f)
        assertTrue("no size is lost", AlbumWallpaper.sizes(low).any { low.w * it >= AlbumWallpaper.W - 1f && low.h * it >= AlbumWallpaper.H - 1f })
    }

    @Test
    fun `this week is the same week after a leap year, on Home and in the album`() {
        fun day(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { clear(); set(y, m, d, 12, 0) }.timeInMillis
        val now = day(2026, Calendar.DECEMBER, 30)
        for (d in 24..31) {
            val p = photo(d, 4032, 3024, day(2024, Calendar.DECEMBER, d))
            assertEquals("$d", AlbumDeck.memory(p.taken, now) != null, AlbumDeck.thisDay(listOf(p), now).any { it.week })
        }
    }

    @Test
    fun `what stands on the screen is not dealt again by a new pack`() {
        val photos = List(12) { photo(it, 4032, 3024) }
        val old = AlbumDeck(photos, AlbumOrder.Time, 0L)
        val on = List(4) { old.take() }
        val next = AlbumDeck(photos, AlbumOrder.Time, 0L).standing(old)
        assertTrue(next.ahead(8).none { it in on })
    }

    @Test
    fun `a face low in a square picture comes up over the tiles`() {
        val cat = people(8, 3024, 3024, 0.54f, 0.68f, 0.036f)
        assertTrue(AlbumWallpaper.clear(cat, AlbumWallpaper.placed(cat)))
    }

    @Test
    fun `a cat and somebody with their back turned have heads too`() {
        val cat = AlbumFolk.Body(AlbumFolk.CAT, 0.7f, 0.3f, 0.2f, 0.5f, 0.9f)
        val back = AlbumFolk.Body(0, 0.8f, 0.6f, 0.2f, 0.75f, 0.9f)
        val seen = AlbumFolk.Body(0, 0.8f, 0.05f, 0.2f, 0.2f, 0.9f)
        // (a face in the third of them: that one is known already)
        val heads = AlbumFolk.heads(listOf(cat, back, seen), floatArrayOf(0.12f, 0.28f, 0.03f), 1.5f)!!
        assertEquals(8, heads.size)
        assertEquals(AlbumFolk.CAT, heads[3].toInt())
        assertEquals(0.4f, heads[0], 0.01f)
        assertTrue(heads[1] > 0.2f && heads[1] < 0.5f)
        assertEquals(0, heads[7].toInt())
        assertNull(AlbumFolk.heads(listOf(seen), floatArrayOf(0.12f, 0.28f, 0.03f), 1.5f))
    }

    @Test
    fun `the net is whole, and finds nobody in a grey picture`() {
        assertEquals(0, AlbumFolk().find(IntArray(96 * 64) { 0xFF808080.toInt() }, 96, 64).size)
    }

    @Test
    fun `a face in a film is nobody one knows`() {
        val year = 365L * 24 * 3_600_000L
        val now = 1_798_668_000_000L
        fun kept(id: Int, from: String?) = people(id, 1920, 1080, 0.4f, 0.4f, 0.05f, 0.6f, 0.4f, 0.05f).let { Photo(it.id, it.file, it.w, it.h, now - year - id * 60_000L, 0L, faces = it.faces, finder = it.finder, from = from) }
        val own = List(8) { kept(it, null) }
        val film = List(8) { kept(20 + it, "Heat") }
        val threads = AlbumThreads.of(own + film)
        assertTrue(threads.any { it.photos.size == 8 && it.photos.all { p -> p in own } })
        assertTrue(threads.none { it.key != "screen" && it.photos.any { p -> p in film } })
        assertEquals(film.toSet(), threads.first { it.key == "screen" }.photos.toSet())
        assertEquals(own.toSet(), AlbumDeck.thisDay(own + film, now).flatMap { it.photos }.toSet())
    }

    @Test
    fun `what is in the mix is what was chosen`() {
        assertEquals(8, AlbumView.round.count { it in AlbumMix.All })
        assertTrue(AlbumView.Mosaic in AlbumMix.Collages && AlbumView.Full !in AlbumMix.Collages)
        assertTrue(AlbumView.Lanterns in AlbumMix.Quiet && AlbumView.Rivers !in AlbumMix.Quiet)
    }

    @Test
    fun `a cat's own face is the cat's, unless somebody has it in their arms`() {
        val cat = AlbumFolk.Body(AlbumFolk.CAT, 0.7f, 0.3f, 0.2f, 0.5f, 0.9f)
        val face = floatArrayOf(0.4f, 0.3f, 0.05f)
        assertNull(AlbumFolk.people(listOf(cat), face))
        assertEquals(3, AlbumFolk.people(listOf(cat, AlbumFolk.Body(0, 0.8f, 0.2f, 0.1f, 0.6f, 1f)), face)!!.size)
        assertEquals(1, AlbumFolk.heads(listOf(cat), AlbumFolk.people(listOf(cat), face), 1.5f)!!.size / 4)
    }

    @Test
    fun `a head is found where it is, not in the middle of the box`() {
        // (somebody dark against a pale sky: the head at the right, an arm held up at the left)
        val w = 200; val h = 100
        val px = IntArray(w * h) { i -> val x = i % w; val y = i / w
            val head = (x - 120) * (x - 120) + (y - 28) * (y - 28) < 64
            val body = x in 90..130 && y in 36..95 || x in 82..84 && y in 20..40
            if (head || body) 0xFF101010.toInt() else 0xFFD0D8E0.toInt() }
        val body = AlbumFolk.Body(0, 0.8f, 0.4f, 0.2f, 0.66f, 0.96f)
        val heads = AlbumFolk.heads(listOf(body), null, 2f, AlbumFolk.Look(px, w, h))!!
        assertTrue("at ${heads[0]}", heads[0] in 0.55f..0.64f)
        assertTrue("at ${heads[1]}", heads[1] in 0.2f..0.4f)
    }
}
