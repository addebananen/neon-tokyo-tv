package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shows followed on this TV and what goes with what was watched (gap critic, 25 Dec). Made-up names. */
class YtShowsTest {
    private fun v(id: String, title: String, channel: String = "UCharbour", percent: Int = 100, min: Int = 20, live: Boolean = false) =
        YtVideo(id, title, "", channel.removePrefix("UC"), channel, null, min * 60_000L, null, percent, live, false, false, YtVideo.Kind.Video, null, -1, null)

    private val five = v("five", "Harbour Days Ep. 5 - The Ferry")
    private val six = v("six", "Harbour Days Ep. 6 - The Lighthouse", percent = 40)
    private val seven = v("seven", "Harbour Days Ep. 7 - Rain", percent = 0)

    @Test
    fun twoEpisodesAreOfOneShow() {
        assertTrue(YtSeries.oneShow(five, seven))
        assertFalse(YtSeries.oneShow(five, v("p", "Paper Lanterns Ep. 5 - The Ferry")))
        assertFalse(YtSeries.oneShow(five, v("o", "Harbour Days Ep. 6 - The Lighthouse", channel = "UCother")))
        assertFalse(YtSeries.oneShow(five, v("b", "The boat")))
    }

    @Test
    fun aShowGoesByItsNameAndItsEpisodesByTheirs() {
        assertEquals("Harbour Days", YtSeries.name(listOf(five.title, six.title)))
        assertEquals("Harbour Days", YtSeries.name(listOf("The Ferry: Harbour Days #5")))
        assertEquals("Harbour Days", YtSeries.name(listOf("Harbour Days | Episode 3: The boats by the long sea", "Harbour Days | Episode 4: Rain")))
        assertEquals("5. The Ferry", YtSeries.ownName(five.title, "Harbour Days"))
        assertEquals("5. The Ferry", YtSeries.ownName("The Ferry: Harbour Days #5", "Harbour Days"))
        assertEquals("S2 E5  \u00B7  The Ferry", YtSeries.ownName("Harbour Days | S02E05 | The Ferry", "Harbour Days"))
        assertEquals("Part 3", YtSeries.ownName("The Boats (Part 3)", "The Boats"))
        assertEquals("Episode 5", YtSeries.label(five.title))
        assertEquals("Part 3 of 8", YtSeries.label("Building a boat (3/8)"))
        assertEquals("All parts", YtSeries.allWord("Building a boat (3/8)"))
        assertTrue(YtShows.hasPage(five.title))
        assertFalse(YtShows.hasPage("My week 3 in the woods"))
        assertFalse(YtShows.hasPage("Ten ferries of 1984"))
    }

    @Test
    fun aShowGoesOnWhereItWasLeft() {
        val done = setOf("five")
        val s = YtShows.of(listOf(six, five, v("other", "Ten ferries of 1984")), emptyList()) { it in done }.single()
        assertEquals("Harbour Days", s.name)
        assertEquals("six", s.on!!.id)
        assertTrue(s.begun)
        assertEquals(listOf("five", "six"), s.known.map { it.id })
    }

    @Test
    fun afterAnEpisodeSeenToItsEndTheNextIsOn() {
        val s = YtShows.of(listOf(six, five), listOf(seven)) { true }.single()
        assertEquals("seven", s.on!!.id)
        assertFalse(s.begun)
        // (nothing known after the last one seen: it stays, with nothing to go on with)
        val upToDate = YtShows.of(listOf(six, five), emptyList()) { true }.single()
        assertNull(upToDate.on)
        assertFalse(upToDate.begun)
        assertEquals(YtShows.UP_TO_DATE, YtShows.card(upToDate).subtitle)
        // (one episode alone is no show followed, nor is another channel's of the same name)
        assertTrue(YtShows.of(listOf(six), emptyList()) { false }.isEmpty())
        assertTrue(YtShows.of(listOf(six, v("far", "Harbour Days Ep. 5", "UCother")), emptyList()) { false }.isEmpty())
    }

    @Test
    fun aPageOpensOnTheEpisodeToGoOnWith() {
        val page = listOf(five, six, seven)
        val at = mapOf("five" to 1L, "six" to 2L)
        assertEquals("six", YtShows.onward(page, { at[it] ?: 0L }) { it == "five" }!!.id)
        assertEquals("seven", YtShows.onward(page, { at[it] ?: 0L }) { it in at }!!.id)
        assertNull(YtShows.onward(page, { if (it == "seven") 3L else 0L }) { true })
        assertNull(YtShows.onward(page, { 0L }) { false })
        // (only ticked as seen, none with a time: after the last of them; and never on one seen already)
        assertEquals("seven", YtShows.onward(page, { 0L }) { it == "six" }!!.id)
        assertEquals("seven", YtShows.onward(page, { if (it == "five") 3L else 0L }) { it != "seven" }!!.id)
    }

    @Test
    fun whatWasWatchedForRealSpeaksForMore() {
        val now = 100L * 24 * 3_600_000
        val hist = listOf(v("short", "A clip", "UCa", min = 2), v("tried", "A long talk", "UCb", percent = 5), v("live", "A stream", "UCc", live = true),
            five, six.copy(watchedPercent = 90), v("boat", "Building a boat by hand", "UCboat"), v("old", "Kites", "UCkite"))
        val at = { id: String -> if (id == "old") 1L else now - 1000 }
        assertEquals(listOf("five", "boat"), YtBecause.seeds(hist, at, now, 5).map { it.id })
        assertEquals("Because you watched Harbour Days", YtBecause.title(five))
        assertEquals("Because you watched Building a boat by hand", YtBecause.title(hist[5]))
        // (shouted, and owning what was cut away: just the name, and the same as the plain one)
        assertEquals("Because you watched Mira Vale", YtBecause.title(v("y", "MIRA VALE'S | Evening Show - Full Concert")))
        assertTrue(YtBecause.same(v("y", "MIRA VALE'S | Evening Show"), v("z", "Mira Vale - Live at the Harbour")))
        assertTrue(!YtBecause.same(five, hist[5]))
        assertEquals("Because you watched A very long name for a film about boats", YtBecause.title(v("x", "A very long name for a film about boats and harbours in the north")))
        // (about the same first, four from a channel at most; what is about nothing of it after them)
        val among = listOf(five, v("new", "Sails for beginners", "UCsail")) + (1..8).map { v("same$it", "Ferries $it of many", "UCsame") }
        assertEquals(listOf("same2", "same3", "same4", "same5", "new"), YtBecause.picks(five, among) { it.id == "same1" }.map { it.id })
        // (hardly anything about the same: no row at all)
        assertTrue(YtBecause.picks(five, (1..8).map { v("far$it", "Kites $it", "UCkite$it") } + v("one", "The old ferry", "UCone")) { false }.isEmpty())
    }

    @Test
    fun aShowStandsWhereContinueWatchingHasIt() {
        val show = YtShows.of(listOf(six, five), emptyList()) { it == "five" }.single()
        assertEquals("six", show.on!!.id)
        // (gone back to the one before it)
        val back = YtShows.withGoing(show, listOf(v("other", "The boat"), five.copy(watchedPercent = 12)))
        assertEquals("five", back.on!!.id)
        assertTrue(back.begun)
        val next = YtShows.withGoing(show, listOf(seven))
        assertEquals("seven", next.on!!.id)
        assertFalse(next.begun)
        assertEquals(show, YtShows.withGoing(show, listOf(v("other", "The boat"))))
    }

    @Test
    fun homePutsThemWhereTheyBelong() {
        fun row(t: String, id: String) = YtRow(t, listOf(v(id, id)), null, 0)
        val feed = listOf(row("A", "a"), row("B", "b"), row("C", "c"), row("D", "d"))
        val x = HomeExtras(resume = row("Continue watching", "r"), series = row("Your series", "s"), because = listOf(row("Because you watched X", "x")))
        assertEquals(listOf("Continue watching", "Your series", "A", "B", "C", "Because you watched X", "D"), HomeRows.arrange(feed, x).map { it.title })
        assertEquals(listOf("Continue watching", "Your series", "Because you watched X", "A", "B", "C", "D"), HomeRows.arrange(feed, x.copy(becauseFirst = true)).map { it.title })
    }

    @Test
    fun aShowNamedInASearchIsOneCard() {
        val hits = listOf(v("o", "Ten ferries of 1984", channel = "UCother"), six, five, v("one", "Harbour Days Ep. 1 - The Boat", percent = 0), seven)
        val s = YtShows.among(hits, "harbour days", { 0L }) { false }!!
        assertEquals("Harbour Days", s.name)
        assertEquals("one", s.on!!.id)
        assertEquals(listOf("one", "five", "six", "seven"), s.known.map { it.id })
        // (said with a number, or with its channel's name)
        assertEquals("Harbour Days", YtShows.among(hits, "harbour days episode 6", { 0L }) { false }!!.name)
        // (words that name something else, or only the half of it, get no card)
        assertNull(YtShows.among(hits, "ferry timetable", { 0L }) { false })
        // (one word of its name is some other thing)
        val long = (1..3).map { v("l$it", "Small Boats of the North Ep. $it - Day $it") }
        assertEquals("Small Boats of the North", YtShows.among(long, "small boats north", { 0L }) { false }!!.name)
        assertNull(YtShows.among(long, "north", { 0L }) { false })
        assertNull(YtShows.among(hits.take(3), "harbour days", { 0L }) { false })
        assertNull(YtShows.among(hits, "episode 6", { 0L }) { false })
    }

    @Test fun `a row of what goes with a video keeps the card in focus as the page fills in`() {
        fun v(id: String) = YtVideo.bare(id, "Harbour Days $id")
        val x = HomeExtras(because = listOf(YtRow("Because you watched X", listOf(v("a"), v("b"), v("c"), v("d")), null, 0)))
        val feed = listOf(YtRow("A", listOf(v("a"), v("b"), v("e")), null, 0))
        assertEquals(listOf("A"), HomeRows.arrange(feed, x).map { it.title })
        val held = HomeRows.arrange(feed, x, "b").first { it.title.startsWith("Because") }
        assertEquals(true, held.items.any { it.id == "b" })
    }
}
