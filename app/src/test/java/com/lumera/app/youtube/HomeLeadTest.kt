package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Home leads with, and the evening "Play something" deals (gap critic, 25 Dec). */
class HomeLeadTest {
    private fun id(s: String) = s.padEnd(11, '0')
    private fun v(id: String, pct: Int = 0, min: Int = 12, sub: String = "20K views \u2022 3 days ago", live: Boolean = false, channel: String = "Ola Berg", title: String = "A walk by the harbour $id") =
        YtVideo(id(id), title, sub, channel, "UC$channel", null, min * 60_000L, null, pct, live, false, false, YtVideo.Kind.Video, null, -1, null)
    private fun row(title: String, vararg items: YtVideo) = YtRow(title, items.toList(), null, 0)
    private val now = 1_000_000_000_000L
    private fun lead(rows: List<YtRow>, x: HomeExtras = HomeExtras(), at: Map<String, Long> = emptyMap(), seen: Set<String> = emptySet(), next: Set<String> = emptySet()) =
        HomeLead.pick(rows, x, now, { at[it] ?: 0L }, { it in seen }, { it.id in next })

    @Test
    fun whatOneIsInTheMiddleOfLeads() {
        val rows = listOf(row("Recommended", v("a"), v("b")))
        val half = v("r", 50, min = 28)
        val l = lead(rows, HomeExtras(resume = row("Continue watching", half)))!!
        assertEquals(HomeLead.Kind.Resume, l.kind)
        assertEquals("Ola Berg  \u00B7  14 min left", l.facts)
        // left a week ago: no longer what the evening begins with
        assertEquals(HomeLead.Kind.Pick, lead(rows, HomeExtras(resume = row("Continue watching", half)), at = mapOf(half.id to now - 8L * 24 * 3_600_000))!!.kind)
        // (looked at for half a minute: not what one is in the middle of)
        assertEquals(HomeLead.Kind.Pick, lead(rows, HomeExtras(resume = row("Continue watching", v("t", 4))))!!.kind)
        assertEquals(HomeLead.Kind.Resume, lead(rows, HomeExtras(resume = row("Continue watching", v("t", 4, min = 150))))!!.kind)
        val ep = v("e", title = "Harbour Days Ep. 6")
        val on = lead(rows, HomeExtras(resume = row("Continue watching", ep.copy(subtitle = "Next episode"), half)), next = setOf(ep.id))!!
        assertEquals(HomeLead.Kind.Next, on.kind)
        assertEquals("Ola Berg  \u00B7  12 min", on.facts)
    }

    @Test
    fun aChannelIsNamedOnceWithoutItsHandle() {
        // (the marks YouTube sets round a handle, unseen on the screen)
        val line = "Ola Berg \u2022 \u2068@olaberg\u2069"
        assertEquals("Ola Berg", bylineName(line))
        assertEquals("Ola Berg", bylineName("Ola Berg \u2022 Ola Berg \u2022 12K views"))
        assertEquals("Paper Lanterns | Harbour Days", bylineName("Paper Lanterns | Harbour Days"))
        // (what the card is marked with is no one's name)
        assertEquals("Ola Berg", bylineName("CC \u2022 Ola Berg \u2022 12K views"))
        assertEquals("Ola Berg", bylineName("4K \u2022 Ola Berg"))
        assertEquals("", bylineName("CC"))
        val half = v("r", 50, min = 28, channel = line)
        assertEquals("Ola Berg  \u00B7  14 min left", lead(listOf(row("Recommended", v("a"))), HomeExtras(resume = row("Continue watching", half)))!!.facts)
    }

    @Test
    fun whatIsNearlyOverDoesNotHideTheEpisodeAfterIt() {
        val rows = listOf(row("Recommended", v("a")))
        val over = v("r", 97); val ep = v("e", title = "Harbour Days Ep. 6")
        assertEquals(ep.id, lead(rows, HomeExtras(resume = row("Continue watching", over, ep)), next = setOf(ep.id))!!.video.id)
        assertEquals(id("h"), lead(rows, HomeExtras(resume = row("Continue watching", over, v("h", 40))))!!.video.id)
    }

    @Test
    fun anEveningGoesOnWhereItWasLeft() {
        val run = listOf("a", "b", "c", "d")
        // the third half seen: that one; seen to its end: the one after it
        assertEquals(2, YtEvening.place(run, { it in setOf("a", "b", "c") }, { it in setOf("a", "b") }))
        assertEquals(3, YtEvening.place(run, { it in setOf("a", "b", "c") }, { it in setOf("a", "b", "c") }))
        assertNull(YtEvening.place(run, { true }, { true }))
        // (one further on picked first, then the evening gone on with: from the one last watched, past those seen)
        assertEquals(1, YtEvening.place(run, { it in setOf("b", "d") }, { it == "d" }, { if (it == "b") 9L else 5L }))
        assertEquals(2, YtEvening.place(run, { it in setOf("b", "d") }, { it in setOf("b", "d") }, { if (it == "b") 9L else 5L }))
        assertNull(YtEvening.place(run, { false }, { false }))
    }

    @Test
    fun thenOnesChannelsLiveThenTheirNewest() {
        val rows = listOf(row("Recommended", v("a")))
        val live = v("l", live = true); val new = v("n", sub = "4K views \u2022 3 hours ago"); val old = v("o")
        assertEquals(live.id, lead(rows, HomeExtras(subs = row("Latest", old, new, live)))!!.video.id)
        assertEquals(new.id, lead(rows, HomeExtras(subs = row("Latest", old, new)))!!.video.id)
        assertEquals(id("a"), lead(rows, HomeExtras(subs = row("Latest", old, new)), seen = setOf(new.id))!!.video.id)
        assertNull(lead(listOf(row("Recommended", v("a", 100)))))
        // what it says of it reads as the cards' own line does
        assertEquals("Ola Berg  \u00B7  20K views  \u00B7  3d ago  \u00B7  12 min", lead(rows)!!.facts)
        assertEquals("Picked for you", lead(rows)!!.why)
        assertEquals("Nature", lead(listOf(row("Nature", v("a"))), HomeExtras(becauseFirst = true))!!.why)
        assertEquals("Ola Berg  \u00B7  1.8M views", HomeLead.line(v("m", sub = "1.8M views \u2022 Ola Berg")))
    }

    @Test
    fun theLeadIsNotSaidTwiceAndItsRowStaysTheSameRow() {
        val rows = listOf(row("Recommended", v("a"), v("b")), row("Mixes", v("a"), v("c")), row("One", v("d")))
        val l = lead(rows)!!
        assertEquals(id("a"), l.video.id)
        val out = HomeLead.rest(rows, l)
        assertEquals(HomeRows.keys(rows), out.map { it.first })
        assertEquals(listOf(listOf(id("b")), listOf(id("c")), listOf(id("d"))), out.map { p -> p.second.items.map { it.id } })
        // the only card of its row: the row goes, the others keep their keys
        val one = HomeLead.rest(rows, l.copy(video = v("d")))
        assertEquals(HomeRows.keys(rows).take(2), one.map { it.first })
    }

    @Test
    fun whatLeadsStaysUnderTheThumb() {
        val rows = listOf(row("Recommended", v("a"), v("b")))
        val a = lead(rows)!!
        val b = a.copy(video = v("b"))
        assertEquals(b, HomeLead.keep(a, now, b, rows, touched = false, now = now) { 0L })
        assertEquals(a, HomeLead.keep(a, now, b, rows, touched = true, now = now + 5_000) { 0L })
        // watched since, or gone from the page: the new one
        assertEquals(b, HomeLead.keep(a, now, b, rows, touched = true, now = now + 5_000) { now + 1 })
        assertEquals(b, HomeLead.keep(a, now, b, listOf(row("Recommended", v("b"))), touched = true, now = now + 5_000) { 0L })
    }

    @Test
    fun somethingIsUnseenNotLiveAndNotOneChannelInARow() {
        val rows = listOf(row("Recommended", v("a", channel = "X"), v("b", channel = "X"), v("c", channel = "Y"), v("short", min = 1), v("long", min = 180)), row("Shorts", v("s", min = 0)))
        val x = HomeExtras(subs = row("Latest", v("new", channel = "Z"), v("live", live = true)))
        val out = HomeLead.something(rows, x, { it == id("c") }, { it }).map { it.id }
        assertEquals(listOf(id("new"), id("a"), id("b")), out)
        assertTrue(HomeLead.something(rows, x, { true }).isEmpty())
        // (no songs from a row of them, whatever the card itself says; what goes with the last one watched is in it)
        val y = HomeExtras(because = listOf(row("Because you watched Harbour Days", v("w", channel = "W"))))
        val more = HomeLead.something(rows + row("Music videos", v("m", channel = "M")), y, { false }, { it }).map { it.id }
        assertTrue(id("w") in more && id("m") !in more)
        assertEquals("Because you watched Harbour Days", HomeLead.because(v("w"), rows, y))
        assertEquals("From a channel you follow", HomeLead.because(v("new"), rows, x))
        val two = HomeLead.something(rows, x, { false }, { it }).map { it.channel }
        assertFalse(two[1] == two[2])
    }

    @Test
    fun theMusicTabLeadsWithTheWayBackThenYourMix() {
        val go = v("x").copy(id = YtSession.CARD, title = "Continue: Harbour Days", subtitle = "The radio goes on after it")
        val mix = v("y").copy(id = MusicListens.MIX_ID, title = "Your mix")
        val again = row("Listen again", go, v("a"))
        val picks = row("Quick picks", mix, v("b", channel = "Mira Vale"), v("c", channel = "Ola Berg"))
        val back = HomeLead.music(listOf(again, picks))!!
        assertEquals(HomeLead.Kind.Session, back.kind)
        assertEquals("Harbour Days", back.video.title)
        // (left longer ago than this evening: the mix, with the way back beside it)
        val later = HomeLead.music(listOf(again, picks), lately = false)!!
        assertEquals(HomeLead.Kind.Mix, later.kind)
        assertEquals(YtSession.CARD, later.also?.id)
        assertEquals(HomeLead.Kind.Session, HomeLead.music(listOf(again), lately = false)!!.kind)
        val yours = HomeLead.music(listOf(row("Listen again", v("a")), picks))!!
        assertNull(yours.also)
        assertEquals("Mira Vale, Ola Berg and more like them", yours.facts)
        assertNull(HomeLead.music(listOf(row("A mood\u2019s songs", v("a")))))
        assertEquals(listOf(id("a")), HomeLead.rest(listOf(again), back).single().second.items.map { it.id })
    }

    @Test
    fun withNoNetworkTheSongsOnThisTvLead() {
        val songs = row(YtAhead.ROW, v("a", min = 4), v("b", min = 5))
        val l = HomeLead.onDisk(songs, null) { true }
        assertEquals(HomeLead.Kind.Disk, l.kind)
        assertEquals("2 songs are on this TV", l.video.title)
        assertEquals("They play without the internet  \u00B7  about 9 min", l.facts)
        // (nothing of the row is left out for it)
        assertEquals(2, HomeLead.rest(listOf(songs), l).single().second.items.size)
        // (a mix that would need the network gives way)
        assertEquals(HomeLead.Kind.Disk, HomeLead.onDisk(songs, HomeLead.Lead(HomeLead.Kind.Mix, v("m"), "", "", null)) { true }.kind)
    }

    @Test
    fun aCountSaysWhatItCounts() {
        assertEquals("Ola Berg  \u00B7  22M views  \u00B7  2y ago", HomeLead.line(v("m", sub = "22M \u2022 2 years ago")))
        // (a year is no count)
        assertEquals("Ola Berg  \u00B7  1984", HomeLead.line(v("m", sub = "1984")))
    }

    @Test
    fun whatIsLeftReadsAsTime() {
        assertEquals("14 min left", HomeLead.left(v("r", 50, min = 28)))
        assertEquals("1 h 30 min left", HomeLead.left(v("r", 50, min = 180)))
        assertEquals("Almost done", HomeLead.left(v("r", 99, min = 10)))
    }

    @Test
    fun theNextEpisodeStandsWhereItsTimePutsIt() {
        val film = v("film"); val old = v("old"); val phone = v("phone"); val ep = v("ep")
        val at = mapOf(film.id to now, old.id to now - 30L * 24 * 3_600_000)
        fun ids(l: List<YtVideo>) = l.map { it.id }
        // last night's film before a series left ten days ago, and that before what is a month old
        assertEquals(ids(listOf(film, ep, old)), ids(HomeRows.byTime(listOf(film, old), listOf(ep to now - 10L * 24 * 3_600_000)) { at[it] ?: 0L }))
        assertEquals(ids(listOf(ep, film, old)), ids(HomeRows.byTime(listOf(film, old), listOf(ep to now + 1)) { at[it] ?: 0L }))
        // one watched on a phone has no time here and keeps its place; with none known the episode leads
        assertEquals(ids(listOf(phone, ep, old)), ids(HomeRows.byTime(listOf(phone, old), listOf(ep to now)) { at[it] ?: 0L }))
        assertEquals(ids(listOf(ep, phone)), ids(HomeRows.byTime(listOf(phone), listOf(ep to now)) { 0L }))
        assertEquals(ids(listOf(film, ep)), ids(HomeRows.byTime(listOf(film), listOf(ep to now - 5)) { at[it] ?: 0L }))
    }

    @Test
    fun aPickLeftAloneYesterdayStepsBackTonight() {
        val rows = listOf(row("Recommended", v("a"), v("b")))
        fun led(vararg ids: String) = HomeLead.pick(rows, HomeExtras(), now, { 0L }, { false }, { false }, { x -> ids.any { id(it) == x } })!!.video.id
        assertEquals(id("a"), led())
        assertEquals(id("b"), led("a"))
        // (with nothing else to lead with, the same again)
        assertEquals(id("a"), led("a", "b"))
    }

    @Test
    fun oldNewsIsNotNew() {
        val subs = row("From your channels", v("n", sub = "2 hours ago"), v("l", live = true))
        val rows = listOf(row("Recommended", v("a")))
        fun kind(age: Long) = lead(rows, HomeExtras(subs = subs, subsAt = now - age))!!.kind
        assertEquals(HomeLead.Kind.Live, kind(60_000L))
        assertEquals(HomeLead.Kind.New, kind(3 * 3_600_000L))
        assertEquals(HomeLead.Kind.Pick, kind(20 * 3_600_000L))
    }

    @Test
    fun theDealIsSaidInOneLine() {
        assertEquals("15 videos, about 3 h", HomeLead.dealt((1..15).map { v("n$it") }))
        assertEquals("2 videos, about 24 min", HomeLead.dealt(listOf(v("a"), v("b"))))
        assertEquals("1 video, about 12 min", HomeLead.dealt(listOf(v("a"))))
        assertEquals("Play 15 in a row  \u00B7  about 3 h", HomeLead.runs((1..15).map { v("n$it") }))
    }

    @Test
    fun theEveningSaysWhereItIs() {
        assertEquals("Play something  \u00B7  2 of 3", HomeLead.place(listOf("a", "b", "c"), "b"))
        assertNull(HomeLead.place(listOf("a", "b"), "z"))
        assertNull(HomeLead.place(listOf("a"), "a"))
        assertNull(HomeLead.place(listOf("a", "b"), null))
    }

    @Test
    fun whatIsOnAirLeadsWhenThatWasAskedFor() {
        val rows = listOf(row("News", v("a"), v("n", live = true)), row("Sports", v("s", live = true)))
        assertEquals(id("n"), HomeLead.onAir(rows)!!.video.id)
        assertEquals("Live now", HomeLead.onAir(rows)!!.why)
        assertNull(HomeLead.onAir(listOf(row("News", v("a")))))
    }

    @Test
    fun aCardsFactsAreSaidWhole() {
        assertEquals("Ola Berg  \u00B7  20K views  \u00B7  3d ago  \u00B7  12 min", HomeLead.facts(v("a")))
        assertEquals("Ola Berg  \u00B7  20K views  \u00B7  3d ago  \u00B7  6 min left", HomeLead.facts(v("a", 50)))
    }

    @Test
    fun longerThanAnHourOnlyWhenAskedFor() {
        val rows = listOf(row("Nature", v("a", min = 90), v("b", min = 30)))
        assertEquals(listOf(id("b")), HomeLead.something(rows, HomeExtras(), { false }, { it }).map { it.id })
        assertEquals(listOf(id("a"), id("b")), HomeLead.something(rows, HomeExtras(), { false }, { it }, longest = Long.MAX_VALUE).map { it.id })
    }
}
