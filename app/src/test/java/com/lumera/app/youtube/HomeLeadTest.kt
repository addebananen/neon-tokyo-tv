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
    fun aFrameOneKeptHangsOverHomeEvenOverWhatIsBegun() {
        val kept = YtVideo.bare(YtFrames.CARD + "7").copy(title = "A walk by the harbour", channel = "4:02")
        val half = v("r", 50, min = 28)
        val l = lead(listOf(row("Recommended", v("a"))), HomeExtras(resume = row("Continue watching", half), chosen = kept to kept))!!
        assertEquals(kept.id, l.video.id)
        assertEquals("You kept this", l.why)
        assertTrue(l.hand)
    }

    @Test
    fun whatOneLetLeadComesFirstWhileThereIsSomethingNew() {
        val rows = listOf(row("Recommended", v("a"), v("b")))
        val card = YtVideo.bare("UCharbour").copy(title = "Harbour Days", channelId = "UCharbour", kind = YtVideo.Kind.Channel)
        val x = HomeExtras(resume = row("Continue watching", v("r", 50, min = 28)), chosen = card to v("n"))
        val l = lead(rows, x)!!
        assertEquals(id("n"), l.video.id)
        assertEquals("Harbour Days", l.why)
        // (it takes its place at once, and gives it back at once, though a key was pressed since)
        val own = lead(rows, x.copy(chosen = null))!!
        assertEquals(l, HomeLead.keep(own, 1_000, l, rows, touched = true, now = 6_000) { 0L })
        assertEquals(own, HomeLead.keep(l, 1_000, own, rows, touched = true, now = 6_000) { 0L })
        // (begun or seen: Home chooses, and what was begun leads as it always does)
        assertEquals(id("r"), lead(rows, x, seen = setOf(id("n"), id("r")))!!.video.id)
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
    fun whatWasLetLeadStaysWhileItIsReadThoughANewerOneComes() {
        val rows = listOf(row("Recommended", v("a"), v("b")))
        val a = lead(rows)!!.copy(hand = true, why = "New from Mira Vale")
        val b = a.copy(video = v("b"))
        val now = 100L * 60_000
        assertEquals(a, HomeLead.keep(a, now, b, rows, touched = true, now = now + 5_000, onIt = true) { 0L })
        assertEquals(b, HomeLead.keep(a, now, b, rows, touched = true, now = now + 5_000) { 0L })
        assertEquals(b.copy(why = "Other"), HomeLead.keep(a, now, b.copy(why = "Other"), rows, touched = true, now = now + 5_000, onIt = true) { 0L })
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

    @Test
    fun aShortRowIsNotWhatThePageBeginsWith() {
        val feed = "feed" to row("Recommended", v("a"), v("b"), v("c"), v("d"))
        val two = "resume" to row("Continue watching", v("r1", 40), v("r2", 40))
        val show = v("s1", title = "Harbour Days", channel = "Ola Berg")
        val series = "series" to row("Your series", show)
        fun ids(l: List<Pair<String, YtRow>>) = l.map { it.first }
        // (the one show makes the third of them)
        val joined = HomeLead.settled(listOf(two, series, feed), null)
        assertEquals(listOf("resume", "feed"), ids(joined))
        assertEquals(3, joined[0].second.items.size)
        // (the show is what one is in the middle of already: not twice, and two alone wait under what is new)
        val inIt = "resume" to row("Continue watching", v("r1", 40, title = "Harbour Days Ep. 3 - Rain"), v("r2", 40))
        assertEquals(listOf("feed", "resume"), ids(HomeLead.settled(listOf(inIt, series, feed), null)))
        // (never the row one stands in, and nothing to do where it is long enough)
        assertEquals(listOf("resume", "series", "feed"), ids(HomeLead.settled(listOf(two, series, feed), "resume")))
        val three = "resume" to row("Continue watching", v("r1", 40), v("r2", 40), v("r3", 40))
        assertEquals(listOf("resume", "series", "feed"), ids(HomeLead.settled(listOf(three, series, feed), null)))
    }

    @Test
    fun theRowOneStandsInStaysWhereItWasLaid() {
        val feed = "feed" to row("Recommended", v("a"), v("b"), v("c"), v("d"))
        val two = "resume" to row("Continue watching", v("r1", 40), v("r2", 40))
        val series = "series" to row("Your series", v("s1", title = "Harbour Days", channel = "Ola Berg"))
        fun ids(l: List<Pair<String, YtRow>>) = l.map { it.first }
        // (laid under the first shelf: there it is still, whatever the page was fetched with)
        assertEquals(listOf("feed", "resume"), ids(HomeLead.settled(listOf(two, feed), "resume", listOf("feed", "resume"))))
        // (laid with the series in it: they stay in it, once)
        val joined = HomeLead.settled(listOf(two, series, feed), "resume", listOf("resume", "feed"))
        assertEquals(listOf("resume", "feed"), ids(joined))
        assertEquals(listOf("r1", "r2", "s1").map(::id), joined[0].second.items.map { it.id })
        // (laid beside them: so it stays)
        assertEquals(listOf("resume", "series", "feed"), ids(HomeLead.settled(listOf(two, series, feed), "resume", listOf("resume", "series", "feed"))))
    }

    @Test
    fun aNewListenersPageLeadsWithAPlaylist() {
        fun list(i: String) = v(i, title = "Paper Lanterns, all of it").copy(id = "VL$i", kind = YtVideo.Kind.Playlist, thumb = "https://example.org/$i.jpg", durationMs = 0L)
        val rows = listOf(row("Quick picks", v("a"), v("b"), v("c")), row("Long evenings", list("one"), list("two"), list("three")))
        val l = HomeLead.music(rows, shelf = true)!!
        assertEquals(HomeLead.Kind.Shelf, l.kind)
        assertEquals("VLone", l.video.id)
        assertEquals("Long evenings", l.why)
        // (a mood's own page has none, and what was heard here comes before it)
        assertNull(HomeLead.music(rows))
    }

    @Test
    fun aSingerIsNamedOnce() {
        assertEquals("Ola Berg, Mira Vale", HomeLead.facts(v("a", min = 0, sub = "Ola Berg, Mira Vale")))
        assertEquals("Ola  \u00B7  Olavs live", HomeLead.facts(v("a", min = 0, sub = "Olavs live", channel = "Ola")))
    }

    @Test
    fun anotherInsteadOfTheOneThrownAway() {
        val run = listOf("a", "b", "c", "d", "e").map { v(it) }
        val why = mapOf(id("a") to "x", id("b") to "y", id("c") to "x", id("d") to "x", id("e") to "y")
        fun ids(l: List<YtVideo>?) = l?.map { it.id.trimEnd('0') }
        // (one there for the same reason, in the same place)
        assertEquals(listOf("a", "e", "c", "d"), ids(YtModel.Hand.swapped(run, 0, id("b"), why)))
        assertEquals(listOf("d", "b", "c", "e"), ids(YtModel.Hand.swapped(run, 0, id("a"), why)))
        assertNull(YtModel.Hand.swapped(run.take(3), 0, id("a"), why))
        assertNull(YtModel.Hand.swapped(run, 0, id("e"), why))
    }

    @Test fun aLineApartByWideSpacesIsReadAsOneApartByDots() {
        val v = YtVideo.bare("abcdefghijk", "Harbour Days").copy(channel = "Mira Vale", subtitle = "139K\u00A0\u00A0 12 days ago")
        assertEquals("Mira Vale  \u00B7  139K views  \u00B7  12d ago", HomeLead.line(v))
        assertEquals("Mira Vale  \u00B7  4.6M views", HomeLead.line(v.copy(subtitle = "CC \u2022 4.6M views")))
    }
}
