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
}
