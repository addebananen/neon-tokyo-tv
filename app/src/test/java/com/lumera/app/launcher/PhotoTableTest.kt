package com.lumera.app.launcher

import com.lumera.app.album.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random
import kotlin.math.abs

/** Everyone's pictures on the TV's table: each phone its colour, every picture a place, none larger than it is. */
class PhotoTableTest {
    private val shapes = listOf(4032 to 3024, 3024 to 4032, 4032 to 2268, 3000 to 2000, 2000 to 3000, 1920 to 1080, 1080 to 1920, 3024 to 3024, 640 to 480)
    private fun photo(id: Int, w: Int, h: Int) = Photo("p$id", File("p$id.jpg"), w, h)

    @Test
    fun everyPictureHasAPlaceOfItsOwnShape() {
        val rnd = Random(3)
        for (n in 1..PhotoTable.MOST) repeat(4) {
            val photos = List(n) { i -> shapes[rnd.nextInt(shapes.size)].let { (w, h) -> photo(i, w, h) } }
            val places = PhotoTable.places(photos, 3840f, 2160f, 14f)
            assertEquals(n, places.size)
            places.forEachIndexed { i, r ->
                val p = photos[i]
                assertTrue("on the screen: $r", r.left > -1f && r.top > -1f && r.right < 3841f && r.bottom < 2161f)
                assertTrue("${p.w} wide drawn ${r.width}", r.width <= p.w * 1.006f)
                assertTrue("its own shape", abs(r.width / r.height / p.aspect - 1f) < 0.08f)
                for (j in 0 until i) assertTrue("$i on $j", !r.deflate(1f).overlaps(places[j].deflate(1f)))
            }
        }
    }

    @Test
    fun printsLieOnTheTable() {
        for (i in 0 until PhotoTable.MOST) for (seat in 0..5) {
            val s = PhotoTable.spot(i, seat, 3840f, 2160f)
            assertTrue("$i, $seat: ${s.middle}", s.middle.x in 480f..3360f && s.middle.y in 300f..1700f)
        }
    }

    @Test
    fun aPhoneKeepsItsColour() {
        var kept = PhoneSeats.read(null)
        val phones = List(6) { "phone000$it" }
        phones.forEachIndexed { i, who ->
            val seat = PhoneSeats.seat(kept, who)
            assertEquals(i, seat)
            kept = kept.toMutableList().also { it[seat] = PhoneSeats.Kept(who, if (i == 2) 5L else 100L + i) }
        }
        assertEquals(4, PhoneSeats.seat(kept, "phone0004"))
        assertEquals(2, PhoneSeats.seat(kept, "phone0009"))
        val said = kept.joinToString("|") { "${it!!.who},${it.seen}" }
        assertEquals(phones, PhoneSeats.read(said).map { it!!.who })
        assertEquals("#39c4ff", PhoneSeats.css(0))
        assertNotEquals(PhoneSeats.css(0), PhoneSeats.css(1))
    }
}
