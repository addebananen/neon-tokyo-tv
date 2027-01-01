package com.lumera.app.remote_input.phone

import com.lumera.app.launcher.PhoneSeats
import com.lumera.app.launcher.SeatColours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** A guest's phone: how long its key is good, and a colour that is nobody else's. */
class PhoneGuestsTest {
    private fun at(day: Int, hour: Int, minute: Int = 0) = Calendar.getInstance().apply { clear(); set(2026, Calendar.JUNE, day, hour, minute) }.timeInMillis
    private fun guest(since: Long, seen: Long = since, name: String = "Emma", seat: Int = 2) = PhoneGuests.Guest("id1", "g.key", "emmasphone", name, seat, since, seen)

    @Test
    fun goodUntilTheMorning() {
        val came = at(10, 21)
        assertTrue(PhoneGuests.alive(guest(came, at(11, 4)), at(11, 4, 59)))
        assertFalse(PhoneGuests.alive(guest(came, at(11, 4)), at(11, 5, 1)))
        // (past midnight is the same evening)
        assertTrue(PhoneGuests.alive(guest(at(11, 1)), at(11, 3)))
        assertFalse(PhoneGuests.alive(guest(at(11, 1), at(11, 4)), at(11, 5, 1)))
    }

    @Test
    fun goneAfterThreeHoursAway() {
        val came = at(10, 18)
        assertTrue(PhoneGuests.alive(guest(came, at(10, 19)), at(10, 21, 59)))
        assertFalse(PhoneGuests.alive(guest(came, at(10, 19)), at(10, 22, 1)))
    }

    @Test
    fun aColourOfItsOwn() {
        val house = listOf(PhoneSeats.Kept("adrian01", 500), null, PhoneSeats.Kept("emma0001", 100), null, null, null)
        assertEquals(1, PhoneGuests.seat(house, emptyList()))
        assertEquals(3, PhoneGuests.seat(house, listOf(1)))
        // (every colour is a phone's of the house: the one not here for longest, never another guest's)
        val full = SeatColours.indices.map { PhoneSeats.Kept("phone00$it", 1_000L - it) }
        assertEquals(5, PhoneGuests.seat(full, emptyList()))
        assertEquals(4, PhoneGuests.seat(full, listOf(5)))
        assertTrue(PhoneGuests.seat(full, SeatColours.indices.toList()) in SeatColours.indices)
    }

    @Test
    fun keptThroughARestart() {
        val two = listOf(guest(10, 20, "Emma | Lo"), guest(30, 40, "", 4))
        val back = PhoneGuests.read(PhoneGuests.write(two))
        assertEquals(listOf("Emma | Lo", ""), back.map { it.name })
        assertEquals(listOf(2, 4), back.map { it.seat })
        assertEquals(listOf(20L, 40L), back.map { it.seen })
        assertTrue(PhoneGuests.read("nonsense\na|b|c|99|1|2|x").isEmpty())
        assertTrue(PhoneGuests.read(null).isEmpty())
    }
}
