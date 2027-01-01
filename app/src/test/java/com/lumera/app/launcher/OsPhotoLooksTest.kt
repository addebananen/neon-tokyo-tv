package com.lumera.app.launcher

import com.lumera.app.album.Photo
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsPhotoLooksTest {
    private fun flat(vararg c: Long) = IntArray(400) { c[it % c.size].toInt() }

    @Test fun `a photo's light is the colour one would say it has`() {
        assertEquals("warm", OsPhotoLooks.light(flat(0xFFE08A3A, 0xFFB9602A, 0xFF4A3524)))
        assertEquals("blue", OsPhotoLooks.light(flat(0xFF2A6FC0, 0xFF3C8AD8, 0xFF183A66)))
        assertEquals("green", OsPhotoLooks.light(flat(0xFF3F7A35, 0xFF5E9A48, 0xFF2A4A22)))
        assertEquals("violet", OsPhotoLooks.light(flat(0xFF5A35C0, 0xFF7A4AE0)))
        assertEquals("pink", OsPhotoLooks.light(flat(0xFFF2B6CB, 0xFFE89AB6)))
        assertEquals("magenta", OsPhotoLooks.light(flat(0xFFE0209A, 0xFF8A1060, 0xFFD02040, 0xFF20102A)))
        assertEquals("red", OsPhotoLooks.light(flat(0xFFD0202A, 0xFF8A1018, 0xFF2A1A1A)))
        assertEquals("ice", OsPhotoLooks.light(flat(0xFFE8EEF4, 0xFFD8E2EC, 0xFFF4F6F8)))
        assertEquals("silver", OsPhotoLooks.light(flat(0xFF3A3A3C, 0xFF6A6A6B, 0xFF202021)))
        // a grey street with an evening sun on a third of it
        assertEquals("warm", OsPhotoLooks.light(flat(0xFF5A5A5C, 0xFF6A6A6C, 0xFFE09040)))
    }

    private fun photo(id: String, added: Long, w: Int = 4000, h: Int = 2400) = Photo(id, File("$id.jpg"), w, h, added = added)

    @Test fun `the one on Home first, then one of each light, the newest first`() {
        val all = listOf(photo("a", 1), photo("b", 2), photo("c", 3), photo("d", 4), photo("e", 5, 1200, 1600))
        val lights = mapOf("a" to "green", "b" to "blue", "c" to "blue", "d" to "warm", "e" to "pink")
        fun chosen(worn: String?, made: List<String>) = OsPhotoLooks.choose(all, worn, made) { lights.getValue(it.id) }.map { it.id }
        assertEquals(listOf("d", "c", "a"), chosen(null, emptyList()))
        assertEquals(listOf("b", "d", "a"), chosen("b", emptyList()))
        // those made stay, so nothing moves about from one look at the picker to the next
        assertEquals(listOf("d", "c", "a"), chosen(null, listOf("d", "c", "a")))
        assertTrue(OsPhotoLooks.choose(emptyList(), null, emptyList()) { "blue" }.isEmpty())
    }

    @Test fun `with two that fill the screen a wide smaller one makes the third, an upright one never`() {
        val all = listOf(photo("a", 1), photo("b", 2), photo("small", 3, 1920, 1080), photo("tall", 4, 2688, 4032))
        assertEquals(listOf("b", "a", "small"), OsPhotoLooks.choose(all, null, emptyList()) { "blue" }.map { it.id })
        assertEquals(listOf("tall"), OsPhotoLooks.choose(all.takeLast(1), null, emptyList()) { "blue" }.map { it.id })
    }

    @Test fun `it is named by its month and colour, or by its colour alone`() {
        val july = java.util.GregorianCalendar(2026, java.util.Calendar.JULY, 14, 20, 0).timeInMillis
        assertEquals("July Gold", OsPhotoLooks.nameOf(july, "warm", emptyList(), Random(1)))
        assertEquals("July Amber", OsPhotoLooks.nameOf(july, "warm", listOf("July Gold"), Random(1)))
        assertEquals("July Gold 2", OsPhotoLooks.nameOf(july, "warm", listOf("July Gold", "July Amber", "July Honey"), Random(1)))
        assertTrue(OsPhotoLooks.nameOf(0L, "ice", emptyList(), Random(1)).endsWith(" Days"))
    }

    @Test fun `the look round a photo is whole, and the same each time it is read`() {
        for (light in listOf("blue", "ice", "warm", "violet", "pink", "magenta", "red", "green", "silver")) for (n in 0..20) {
            val a = OsLookMix.round(light, "A", "/x.jpg", "id", true, Random(n))
            val b = OsLookMix.round(light, "A", "/x.jpg", "id", true, Random(n))
            assertEquals(a.tint, b.tint); assertEquals(a.wake, b.wake); assertEquals(a.film, b.film)
            assertEquals("photo:id", a.key)
            HomeGlass.valueOf(a.glass); assertNotEquals(IconTint.Own, IconTint.valueOf(a.tint))
            assertEquals(a.glass == "Liquid", a.motion != null)
            assertTrue(OsLookMix.deal(listOf(a.theme), emptyList(), 5, 1).theme == a.theme)
        }
    }

    @Test fun `a photo is as taken by day, golden at sunset and lowest late at night`() {
        // (a summer's day in Sweden, and midwinter's)
        val noon = PhotoEvening.at(13.0, 4.0, 21.5)
        assertTrue(noon.none)
        val set = PhotoEvening.at(21.4, 4.0, 21.5)
        assertTrue(set.gold > 0.9f && set.night < 0.1f)
        assertEquals(1f, PhotoEvening.at(2.0, 4.0, 21.5).night, 0.01f)
        val tea = PhotoEvening.at(17.5, 8.8, 14.9)
        assertEquals(0.5f, tea.night, 0.02f); assertEquals(0f, tea.gold, 0.01f)
        // (never a jump from one minute to the next, midnight too)
        var last = PhotoEvening.at(0.0, 8.8, 14.9)
        for (m in 1..1440) PhotoEvening.at((m % 1440) / 60.0, 8.8, 14.9).let {
            assertTrue("at $m", kotlin.math.abs(it.night - last.night) < 0.03f && kotlin.math.abs(it.gold - last.gold) < 0.05f); last = it
        }
    }

    @Test fun `the day waited for is the nearest one, said as one says it`() {
        fun day(name: String, days: Int) = Countdown(name, Countdown.dayOf(2026, 6, 24) , days, 0.5f, false, 0L)
        assertNull(OwnDays.nearest(listOf(day("Greece", 120), day("Past", -2)), 99))
        val c = OwnDays.nearest(listOf(day("Greece", 12), day("Mum", 3)), 99)!!
        assertEquals("3 days to Mum", OwnDays.says(c)); assertEquals("3", OwnDays.figure(c))
        assertEquals("Mum is tomorrow", OwnDays.says(day("Mum", 1)))
        assertEquals("Mum is today", OwnDays.says(day("Mum", 0))); assertEquals("24", OwnDays.figure(day("Mum", 0)))
    }
}
