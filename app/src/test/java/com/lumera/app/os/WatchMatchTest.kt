package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchMatchTest {
    private fun t(id: String) = WatchMatch.Title(id, "movie", "Film $id")
    private fun room(vararg ids: String) = WatchMatch().apply { setDeck(ids.map { t(it) }) }

    @Test
    fun `two phones liking the same film is a match`() {
        val r = room("a", "b", "c")
        r.join("p1", "Adrian", 0)
        r.join("p2", "Sara", 0)
        assertNull(r.vote("p1", "a", false, 1))
        assertNull(r.vote("p1", "b", true, 1))
        assertNull(r.vote("p2", "a", true, 2))
        assertEquals("b", r.vote("p2", "b", true, 2)?.id)
        assertEquals("b", r.match?.id)
    }

    @Test
    fun `one phone alone never matches`() {
        val r = room("a")
        r.join("p1", "Adrian", 0)
        assertNull(r.vote("p1", "a", true, 1))
        assertNull(r.match)
    }

    @Test
    fun `a phone that joins later has to like it too`() {
        val r = room("a", "b")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.join("p3", "C", 0)
        r.vote("p1", "a", true, 1)
        assertNull(r.vote("p2", "a", true, 1))
        assertEquals("a", r.vote("p3", "a", true, 1)?.id)
    }

    @Test
    fun `a phone gone quiet stops holding the room up`() {
        val r = room("a")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.join("p3", "C", 0)
        val later = WatchMatch.AWAY_MS + 10
        r.seen("p1", later)
        r.vote("p1", "a", true, later)
        assertEquals("a", r.vote("p2", "a", true, later)?.id)
        assertTrue(r.players(later).first { it.id == "p3" }.away)
    }

    @Test
    fun `the earliest film in the pile wins when one swipe makes two matches`() {
        val r = room("a", "b")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.join("p3", "C", 0)
        r.vote("p1", "a", true, 1); r.vote("p1", "b", true, 1)
        r.vote("p2", "a", true, 1); r.vote("p2", "b", true, 1)
        r.leave("p3", 2)
        assertEquals("a", r.match?.id)
    }

    @Test
    fun `swiping on past a match finds the next one`() {
        val r = room("a", "b")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.vote("p1", "a", true, 1); r.vote("p1", "b", true, 1)
        r.vote("p2", "a", true, 1); r.vote("p2", "b", true, 1)
        assertEquals("a", r.match?.id)
        r.keepGoing(2)
        assertEquals("b", r.match?.id)
    }

    @Test
    fun `names are cleaned and kept apart`() {
        val r = room("a")
        assertEquals("Sara", r.join("p1", "  Sara ", 0).name)
        assertEquals("sara 2", r.join("p2", "sara", 0).name)
        assertEquals("Phone 3", r.join("p3", "", 0).name)
        // (a reloaded page keeps its seat and name)
        assertEquals("Sara", r.join("p1", "Other", 1).name)
        assertEquals(WatchMatch.NAME_MOST, r.join("p4", "x".repeat(40), 0).name.length)
    }

    @Test
    fun `what is left follows the pile and skips what was swiped`() {
        val r = room("a", "b", "c")
        r.join("p1", "A", 0)
        r.vote("p1", "b", false, 1)
        assertEquals(listOf("a", "c"), r.left("p1").map { it.id })
    }

    @Test
    fun `closest never tells one phone's yes`() {
        val r = room("a", "b")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.join("p3", "C", 0)
        r.vote("p1", "a", true, 1)
        assertTrue(r.closest(1).isEmpty())
        r.vote("p2", "b", true, 1)
        r.vote("p3", "b", true, 1)
        assertEquals(listOf("b" to 2), r.closest(1).map { it.first.id to it.second })
    }

    @Test
    fun `a new pile starts the votes again`() {
        val r = room("a")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.vote("p1", "a", true, 1); r.vote("p2", "a", true, 1)
        val v = r.version
        r.setDeck(listOf(t("x"), t("a")))
        assertNull(r.match)
        assertNotEquals(v, r.version)
        assertEquals(2, r.left("p1").size)
        assertEquals(1, r.addToDeck(listOf(t("a"), t("y"))))
    }

    @Test
    fun `mixing keeps the order loose and the same for one seed`() {
        val titles = (0 until 100).map { t("$it") }
        // (a long pile sorts whatever the draw: it threw now and then, and the room had no films)
        val many = (0 until 400).map { titles[it % titles.size].copy(id = "tt$it") }
        for (seed in 0L until 300L) assertEquals(many.size, WatchMatch.mix(many, seed).toSet().size)
        val one = WatchMatch.mix(titles, 7)
        assertEquals(one, WatchMatch.mix(titles, 7))
        assertNotEquals(one, WatchMatch.mix(titles, 8))
        assertEquals(100, one.toSet().size)
        // (nothing moves further than the window)
        one.forEachIndexed { i, title -> assertTrue(kotlin.math.abs(title.id.toInt() - i) <= 12) }
    }

    @Test
    fun `the profile's list is woven in and what it finished is left out`() {
        val pile = listOf(t("a"), t("b"), t("c"), t("d"), t("e"))
        val p = WatchMatch.personal(pile, wanted = listOf(t("x"), t("c"), t("y")), seen = setOf("b", "y"))
        assertEquals(listOf("a", "x", "d", "e", "c"), p.map { it.id })
        assertTrue(p.first { it.id == "x" }.mine)
        assertTrue(p.first { it.id == "c" }.mine)
        assertTrue(!p.first { it.id == "a" }.mine)
    }

    @Test
    fun `both takes films and series in turn`() {
        val w = WatchMatch.weave(listOf(t("f1"), t("f2"), t("f3")), listOf(t("s1")))
        assertEquals(listOf("f1", "s1", "f2", "f3"), w.map { it.id })
    }

    @Test
    fun `a mood says what the pile is and keeps only its own titles`() {
        assertEquals("", WatchMatch.pileWords("movie", null))
        assertEquals("comedies", WatchMatch.pileWords("series", "Comedy"))
        assertEquals("horror films", WatchMatch.pileWords("movie", "Horror"))
        assertEquals("sci-fi series", WatchMatch.pileWords("series", "Sci-Fi"))
        assertEquals("animated films and series", WatchMatch.pileWords("both", "Animation"))
        assertEquals("Any mood", WatchMatch.moodLabel(null))
        val funny = t("a").copy(genres = listOf("Drama", "comedy"))
        assertTrue(WatchMatch.fits(funny, "Comedy"))
        assertTrue(!WatchMatch.fits(funny, "Horror"))
        assertTrue(WatchMatch.fits(t("b"), null))
        assertEquals(null, WatchMatch.MOODS.first())
    }

    @Test
    fun `just me makes the one phone's first yes the match until someone else comes`() {
        val r = room("a", "b", "c")
        r.join("p1", "Adrian", 0)
        r.vote("p1", "a", false, 1)
        r.vote("p1", "b", true, 2)
        assertNull(r.match)
        r.goSolo(3)
        assertEquals("b", r.match?.id)
        r.keepGoing(4)
        r.join("p2", "Sara", 5)
        assertNull(r.vote("p1", "c", true, 6))
        assertEquals("c", r.vote("p2", "c", true, 7)?.id)
    }

    @Test
    fun `a phone gone quiet stops holding the match back`() {
        val r = room("a", "b")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.join("p3", "C", 0)
        r.vote("p1", "a", true, 1)
        assertNull(r.vote("p2", "a", true, 1))
        // C never swipes again: once it has been away two minutes, the next look at the room makes it
        assertNull(r.match)
        assertTrue(r.seen("p1", WatchMatch.AWAY_MS + 1))
        assertEquals("a", r.match?.id)
    }

    @Test
    fun `the TV's own look at the room makes the match too`() {
        val r = room("a")
        r.join("p1", "A", 0)
        r.join("p2", "B", 0)
        r.join("p3", "C", 0)
        r.vote("p1", "a", true, 1)
        r.vote("p2", "a", true, 1)
        assertEquals(2, r.inRoom(WatchMatch.AWAY_MS + 1))
        assertEquals("a", r.match?.id)
    }

    @Test
    fun `undo puts the last swipe back on top and a match stays made`() {
        val r = room("a", "b", "c")
        r.join("p1", "Adrian", 0)
        r.join("p2", "Sara", 0)
        r.vote("p1", "a", true, 1)
        r.vote("p1", "b", false, 1)
        assertEquals("b", r.undo("p1", 2)?.id)
        assertEquals(listOf("b", "c"), r.left("p1").map { it.id })
        // (the slipped no is now a yes, and with Sara's it is the match)
        r.vote("p1", "b", true, 3)
        assertEquals("b", r.vote("p2", "b", true, 3)?.id)
        assertNull(r.undo("p2", 4))
        assertEquals("b", r.match?.id)
        assertNull(r.undo("nobody", 4))
    }

    @Test
    fun `the film app's Home rows take every other card, a title in both once with its service`() {
        fun t(id: String, from: String = "") = WatchMatch.Title(id, "movie", id, from = from)
        val top = listOf(t("tt1"), t("tt2"), t("tt3"), t("tt4"))
        val home = listOf(t("tt9", "Netflix"), t("tt3", "Disney+"), t("tt9", "Netflix"))
        val pile = WatchMatch.fromHome(top, home)
        assertEquals(listOf("tt1", "tt9", "tt2", "tt3", "tt4"), pile.map { it.id })
        assertEquals("Disney+", pile.first { it.id == "tt3" }.from)
        assertEquals(top, WatchMatch.fromHome(top, emptyList()))
    }

    @Test
    fun `Home rows that come late are woven in behind the cards phones may hold`() {
        fun t(id: String, from: String = "") = WatchMatch.Title(id, "movie", id, from = from)
        val room = WatchMatch()
        room.setDeck(listOf(t("tt1"), t("tt2"), t("tt3"), t("tt4"), t("tt5")))
        val v = room.version
        val added = room.weaveIn(listOf(t("tt2", "On Netflix"), t("tt8", "On Netflix"), t("tt9", "On Max")), keep = 2)
        assertEquals(listOf("tt1", "tt2", "tt3", "tt8", "tt4", "tt9", "tt5"), room.deck.map { it.id })
        assertEquals("", room.deck[1].from) // (held cards keep theirs)
        assertEquals(2, added)
        assertTrue(room.version > v)
        assertEquals(0, room.weaveIn(emptyList()))
    }

    @Test
    fun `what the profile started comes second, then one in every four`() {
        fun t(id: String) = WatchMatch.Title(id, "movie", id)
        val pile = (1..8).map { t("tt$it") }
        val out = WatchMatch.withGoing(pile, listOf(t("tt50"), t("tt3"), t("tt51")))
        assertEquals(listOf("tt1", "tt50", "tt2", "tt4", "tt5", "tt3", "tt6", "tt7", "tt8", "tt51"), out.map { it.id })
        assertEquals(pile, WatchMatch.withGoing(pile, emptyList()))
    }
}
