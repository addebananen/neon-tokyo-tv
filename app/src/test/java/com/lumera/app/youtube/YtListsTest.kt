package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The account's playlists behind the Library's cards and rows, and where a video begun elsewhere goes on (critic of the signed-in evening, 25 Dec). */
class YtListsTest {
    private fun v(id: String, list: String? = null, seen: Int = 0, kind: YtVideo.Kind = YtVideo.Kind.Video, channel: String? = null, title: String = "t$id") =
        YtVideo(id, title, "", "", channel, null, 0, null, seen, false, false, false, kind, list, -1, null)
    private fun card(title: String, playlist: String? = null, channel: String? = null, id: String = "") = v(id, playlist, 0, YtVideo.Kind.Playlist, channel, title)
    private val a = "PLaaaaaaaaaaaaaaaa"
    private val b = "PLbbbbbbbbbbbbbbbb"

    @Test
    fun aCardsPlaylistHoweverItIsWritten() {
        assertEquals("WL", YtLists.idOf(card("Watch later", channel = "VLWL")))
        assertEquals("LL", YtLists.idOf(card("Liked videos", playlist = "LL")))
        assertEquals(a, YtLists.idOf(card("Harbour Days", channel = "VL$a")))
        assertEquals(a, YtLists.idOf(card("Harbour Days", id = "VL$a")))
        // (a channel is no playlist, and neither is a video in one)
        assertNull(YtLists.idOf(card("Mira Vale", channel = "UCaaaaaaaaaaaaaaaaaaaaaa")))
        assertNull(YtLists.idOf(v("x", list = a)))
    }

    @Test
    fun aRowIsTheListOfItsName() {
        val rows = listOf(YtRow("Watch later", listOf(v("1")), null, 0), YtRow("Harbour Days", listOf(v("2"), v("3")), null, 0), YtRow("Recommended", listOf(v("4")), null, 0))
        val named = YtLists.named(rows, listOf(card("Watch later", channel = "VLWL"), card("Harbour Days", playlist = a)))
        assertEquals(listOf("WL", a, null), named.map { it.list })
    }

    @Test
    fun twoListsOfOneNameAreNeverGuessed() {
        val cards = listOf(card("Mix", playlist = a), card("Mix", playlist = b))
        assertNull(YtLists.named(listOf(YtRow("Mix", listOf(v("1")), null, 0)), cards).single().list)
        // (but its videos can say it themselves)
        assertEquals(b, YtLists.named(listOf(YtRow("Mix", listOf(v("1", list = b), v("2", list = b)), null, 0)), cards).single().list)
    }

    @Test
    fun watchedToTheEndOnly() {
        val row = YtRow("Watch later", listOf(v("1", seen = 100), v("2", seen = 89), v("3", seen = 90), v("4")), null, 0)
        assertEquals(listOf("1", "3"), YtLists.watched(row).map { it.id })
        assertTrue(YtLists.watched(null).isEmpty())
    }

    @Test
    fun aFilmsLastQuarterOfAnHourIsNotItsEnd() {
        assertTrue(YtLists.over(90, 20 * min))
        assertTrue(YtLists.over(92, 0L))
        assertTrue(!YtLists.over(89, 20 * min))
        assertTrue(!YtLists.over(91, 180 * min))
        assertTrue(YtLists.over(95, 180 * min))
        // (left twelve minutes from its end, it goes on there)
        assertEquals(180 * min * 93 / 100, YtResume.pick(180 * min, YtResume.Told(0, 93), null, null, hereNewer = false))
    }

    @Test
    fun whatWasPutInAListHereIsKnownAtOnce() {
        YtLists.turned()
        YtLists.library = { listOf(YtRow("Watch later", listOf(v("1")), null, 0, list = YtLists.LATER)) }
        assertTrue(YtLists.has(YtLists.LATER, "1"))
        assertTrue(!YtLists.has(YtLists.LATER, "2"))
        YtLists.changed(YtChange.Listed(YtLists.LATER, "2", true))
        YtLists.changed(YtChange.Listed(YtLists.LATER, "1", false))
        assertTrue(YtLists.has(YtLists.LATER, "2"))
        assertTrue(!YtLists.has(YtLists.LATER, "1"))
        // (read a moment later YouTube may not have it yet; read well after, the Library is right)
        YtLists.read(System.currentTimeMillis() + 5_000)
        assertTrue(!YtLists.has(YtLists.LATER, "1"))
        YtLists.read(System.currentTimeMillis() + 10 * 60_000)
        assertTrue(YtLists.has(YtLists.LATER, "1"))
        assertTrue(!YtLists.has(YtLists.LATER, "2"))
        YtLists.turned()
        assertTrue(YtLists.has(YtLists.LATER, "1"))
        YtLists.library = { emptyList() }
    }

    @Test
    fun theRestOfAListComesBehindItsFirstPage() {
        val s = YtNowPlaying(video = v("1"), upNext = listOf(v("2"), v("3"), v("r1"), v("5")), queued = 2)
        val now = YtLists.withMore(s, listOf(v("1"), v("3"), v("4"), v("5")), mixed = false, hand = emptySet())
        assertEquals(listOf("2", "3", "4", "5", "r1"), now.upNext.map { it.id })
        assertEquals(4, now.queued)
        assertSame(s, YtLists.withMore(s, listOf(v("2")), mixed = false, hand = emptySet()))
    }

    @Test
    fun mixedInItLeavesTheNextOneAndWhatWasQueuedByHand() {
        val s = YtNowPlaying(video = v("1"), upNext = listOf(v("h1"), v("h2"), v("2"), v("3"), v("r1")), queued = 4)
        val more = (4..40).map { v("$it") }
        val now = YtLists.withMore(s, more, mixed = true, hand = setOf("h1", "h2"))
        assertEquals(listOf("h1", "h2"), now.upNext.take(2).map { it.id })
        assertEquals(41, now.queued)
        assertEquals("r1", now.upNext.last().id)
        assertEquals((listOf("2", "3") + more.map { it.id }).toSet(), now.upNext.drop(2).dropLast(1).map { it.id }.toSet())
        val plain = YtLists.withMore(s.copy(upNext = listOf(v("2"), v("3")), queued = 2), more, mixed = true, hand = emptySet())
        assertEquals("2", plain.upNext.first().id)
    }

    @Test
    fun aListThatDidNotComeKeepsItsPlace() {
        fun r(t: String, list: String? = null) = YtRow(t, listOf(v(t)), null, 0, list = list)
        val old = listOf(r("History", YtLists.HISTORY), r("Watch later", "WL"), r("Harbour Days", a), r("On this TV"))
        val got = HomeRows.filled(old, listOf(r("History", YtLists.HISTORY), r("Harbour Days", a)))
        // (what the TV makes itself is made again on its own, never kept from before)
        assertEquals(listOf("History", "Watch later", "Harbour Days"), got.map { it.title })
    }

    @Test
    fun accountsThatShareAnAddressAreTold() {
        assertNotEquals(YtAccount("Mira Vale", "m@example.com", null).key, YtAccount("Paper Lanterns", "m@example.com", null).key)
    }

    private val min = 60_000L

    @Test
    fun theAccountsPlaceIsKeptWhenItIsTheNewer() {
        val card = YtResume.Told(0, 20)
        // (begun on the phone, 25 minutes in; this TV last left it at 10)
        assertEquals(25 * min, YtResume.pick(60 * min, card, YtResume.Told(25 * 60, 41), 10 * min, hereNewer = false))
        assertEquals(10 * min, YtResume.pick(60 * min, card, YtResume.Told(25 * 60, 41), 10 * min, hereNewer = true))
        // (the same place, said to the second here)
        assertEquals(12 * min + 500, YtResume.pick(60 * min, YtResume.Told(0, 20), null, 12 * min + 500, hereNewer = false))
    }

    @Test
    fun seenToTheEndItBeginsAgain() {
        assertEquals(0L, YtResume.pick(60 * min, YtResume.Told(0, 100), null, null, hereNewer = false))
        assertEquals(0L, YtResume.pick(60 * min, YtResume.Told(0, 0), null, null, hereNewer = false))
        assertEquals(0L, YtResume.pick(60 * min, YtResume.Told(0, 0), null, 60 * min - 5_000, hereNewer = false))
        assertEquals(30 * min, YtResume.pick(60 * min, YtResume.Told(0, 50), null, null, hereNewer = false))
        // (left here in its last minutes: over by the same rule, so from the start)
        assertEquals(0L, YtResume.pick(40 * min, YtResume.Told(0, 0), null, 37 * min, hereNewer = true))
        // (its second said too, in the end titles: begun again all the same)
        assertEquals(0L, YtResume.pick(60 * min, YtResume.Told(3_500, 97), null, null, hereNewer = false))
    }

    @Test
    fun aChangeIsSeenInTheListItWasMadeIn() {
        val later = YtRow("Watch later", listOf(v("1"), v("2")), null, 0, list = YtLists.LATER)
        assertEquals(listOf("2"), YtLists.after(later, YtChange.Listed(YtLists.LATER, "1", on = false))!!.items.map { it.id })
        assertSame(later, YtLists.after(later, YtChange.Listed(a, "1", on = false)))
        assertSame(later, YtLists.after(later, YtChange.Liked(v("1"), on = false)))
        assertEquals(1, YtLists.after(later.copy(list = YtLists.LIKES), YtChange.Liked(v("1"), on = false))!!.items.size)
        assertNull(YtLists.after(later.copy(list = a), YtChange.Dropped(a)))
        assertSame(later, YtLists.after(later, YtChange.Dropped(a)))
        // (a row of playlists' cards: the one that went goes, the one renamed has its new name)
        val cards = YtRow("Playlists", listOf(card("Harbour Days", a), card("Paper Lanterns", b)), null, 0)
        assertEquals(listOf("Paper Lanterns"), YtLists.after(cards, YtChange.Dropped(a))!!.items.map { it.title })
        assertEquals(listOf("Harbour Nights", "Paper Lanterns"), YtLists.after(cards, YtChange.Renamed(a, "Harbour Nights"))!!.items.map { it.title })
        assertEquals("Playlists", YtLists.after(cards, YtChange.Renamed(a, "Harbour Nights"))!!.title)
        assertEquals("Harbour Nights", YtLists.after(later.copy(list = a), YtChange.Renamed(a, "Harbour Nights"))!!.title)
        assertSame(later, YtLists.after(later, YtChange.Renamed(a, "Harbour Nights")))
    }

    @Test
    fun everyChannelFromAToZ() {
        fun ch(id: String, name: String) = v(id, kind = YtVideo.Kind.Channel, channel = id, title = name)
        val all = YtLists.aToZ(listOf(ch("UC1", "paper Lanterns"), ch("UC2", "Ola Berg"), ch("UC3", "Mira Vale"), ch("UC4", " Harbour Days"), ch("UC2", "Ola Berg")))
        assertEquals(listOf("UC4", "UC3", "UC2", "UC1"), all.items.map { it.id })
        // (one let go of leaves the page; a row that isn't it stands as it is)
        assertEquals(listOf("UC4", "UC3", "UC1"), YtLists.after(all, YtChange.Subscribed("UC2", false))!!.items.map { it.id })
        assertSame(all, YtLists.after(all, YtChange.Subscribed("UC2", true)))
        val found = YtRow("Channels", all.items, null, 0)
        assertSame(found, YtLists.after(found, YtChange.Subscribed("UC2", false)))
    }
}
