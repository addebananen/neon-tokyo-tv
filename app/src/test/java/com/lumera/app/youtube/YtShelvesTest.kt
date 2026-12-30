package com.lumera.app.youtube

import com.lumera.app.youtube.YtShelves.Opened
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which shelves a signed-out Home stands on: those watched from the most, and the others in turn. */
class YtShelvesTest {
    private val all = listOf("a", "b", "c", "d", "e", "f", "g", "h").map { "ask $it" to it }
    private val none: (String) -> Pair<String, String>? = { null }

    @Test fun withNothingWatchedTheyComeInTurn() {
        assertEquals(listOf("a", "b", "c", "d"), YtShelves.pick(all, emptyList(), 4, 0, none).map { it.second })
        assertEquals(listOf("e", "f", "g", "h"), YtShelves.pick(all, emptyList(), 4, 1, none).map { it.second })
    }

    @Test fun theTwoLikedMostStandFirstAndNoneTwice() {
        for (evening in 0..9) {
            val names = YtShelves.pick(all, listOf("g", "b", "a"), 4, evening, none).map { it.second }
            assertEquals(listOf("g", "b"), names.take(2))
            assertEquals(4, names.toSet().size)
        }
        // (one that isn't among those asked about is passed by)
        assertEquals("b", YtShelves.pick(all, listOf("z", "b"), 4, 0, none).first().second)
    }

    @Test fun oneLikedIsAskedForMoreClosely() {
        assertEquals("ask ocean" to "a \u00B7 The ocean", YtShelves.pick(all, listOf("a"), 4, 1) { "The ocean" to "ask ocean" }.first())
        assertEquals("ask a" to "a", YtShelves.pick(all, listOf("a"), 4, 4) { "The ocean" to "ask ocean" }.first())
    }

    @Test fun whatWasLeftAtOnceSaysNothing() {
        val opened = listOf(Opened("a", "1", 5), Opened("a", "2", 5), Opened("b", "3", 4, 3), Opened("c", "4", 5, 2), Opened("c", "5", 6, 2), Opened("d", "6", 6, 2))
        assertEquals(listOf("c", "b"), YtShelves.liked(opened))
        assertTrue(YtShelves.liked(emptyList()).isEmpty())
    }

    @Test fun aCloserShelfIsKnownAsTheOneItIs() {
        assertEquals("Nature", YtShelves.shelf("Nature \u00B7 The ocean"))
        assertEquals("Mira Vale \u00B7 Live", YtShelves.shelf("Mira Vale \u00B7 Live"))
    }
}
