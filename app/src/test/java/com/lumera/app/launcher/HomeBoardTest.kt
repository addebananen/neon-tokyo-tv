package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class HomeBoardTest {
    private fun small(id: String) = BoardItem(id, BoardKind.City, BoardSize.Small)
    private fun wide(id: String) = BoardItem(id, BoardKind.Tonight, BoardSize.Wide)
    private fun large(id: String) = BoardItem(id, BoardKind.Photo, BoardSize.Large)
    private fun List<BoardPlace>.of(id: String) = first { it.id == id }

    @Test
    fun widgetsTakeTheFirstPlaceTheyFitIn() {
        val p = BoardRules.lay(listOf(large("a"), wide("b"), small("c"), small("d"), wide("e")))!!
        assertEquals(0 to 0, p.of("a").let { it.col to it.row })
        assertEquals(2 to 0, p.of("b").let { it.col to it.row })
        assertEquals(2 to 1, p.of("c").let { it.col to it.row })
        assertEquals(3 to 1, p.of("d").let { it.col to it.row })
        assertEquals(0 to 2, p.of("e").let { it.col to it.row })
        assertTrue(p.all { a -> p.none { b -> a.id != b.id && (b.col until b.right).any { c -> (b.row until b.foot).any { r -> a.covers(c, r) } } } })
    }

    @Test
    fun aFullBoardTakesNoMore() {
        val full = listOf(large("a"), large("b"), wide("c"), wide("d"))
        assertNotNull(BoardRules.lay(full))
        assertNull(BoardRules.lay(full + small("e")))
        assertNull(BoardRules.free(full))
        assertEquals(2, BoardRules.free(listOf(wide("a")))!!.col)
    }

    @Test
    fun aStepMovesItThatWayAndTheOthersAside() {
        val items = listOf(wide("a"), small("b"), small("c"))
        val right = BoardRules.moved(items, "a", 1, 0)
        assertTrue(BoardRules.lay(right)!!.of("a").col > 0)
        assertEquals(0, BoardRules.lay(right)!!.of("a").row)
        assertSame(items, BoardRules.moved(items, "a", -1, 0))
        assertSame(items, BoardRules.moved(items, "a", 0, -1))
        // back again the same way
        assertEquals(0, BoardRules.lay(BoardRules.moved(right, "a", -1, 0))!!.of("a").col)
    }

    @Test
    fun aSizeThatDoesNotFitIsSteppedOver() {
        val items = listOf(large("a"), large("b"), wide("c"), small("d"))
        // no room for d two wide beside c? there is one place left: wide fits, large doesn't
        assertEquals(BoardSize.Wide, BoardRules.resized(items, "d", 1).first { it.id == "d" }.size)
        val full = listOf(large("a"), large("b"), wide("c"), wide("d"))
        assertSame(full, BoardRules.resized(full, "d", 1))
        assertEquals(BoardSize.Small, BoardRules.resized(full, "d", -1).first { it.id == "d" }.size)
    }

    @Test
    fun arrowsReachEveryWidget() {
        val p = BoardRules.lay(listOf(large("a"), wide("b"), small("c"), small("d"), wide("e")))!!
        assertEquals("b", BoardRules.next(p, "a", 1, 0))
        assertEquals("c", BoardRules.next(p, "b", 0, 1))
        assertEquals("a", BoardRules.next(p, "c", -1, 0))
        assertEquals("d", BoardRules.next(p, "c", 1, 0))
        assertEquals("e", BoardRules.next(p, "a", 0, 1))
        assertNull(BoardRules.next(p, "a", 0, -1))
        assertNull(BoardRules.next(p, "b", 0, -1))
        assertNull(BoardRules.next(p, "d", 1, 0))
        // down a wide one's right half and up again comes back to where it was
        assertEquals("b", BoardRules.next(p, "d", 0, -1, wasCol = 3))
        assertEquals("d", BoardRules.next(p, "b", 0, 1, wasCol = 3))
    }

    @Test
    fun aBoardIsKeptAsItWas() {
        val setup = BoardSetup(listOf(large("a"), BoardItem("c1", BoardKind.Countdown, BoardSize.Small, mapOf("name" to "S\u00e4len", "day" to "20800"))), inSight = true)
        assertEquals(setup, HomeBoard.read(HomeBoard.write(setup)))
        // a widget of a later version is left out, the rest stays
        val text = """{"sight":false,"items":[{"id":"x","kind":"Teleport","size":"Small"},{"id":"y","kind":"City","size":"Huge"}]}"""
        assertEquals(listOf(BoardItem("y", BoardKind.City, BoardSize.Small)), HomeBoard.read(text).items)
    }

    @Test
    fun aNewBoardIsQuietAndOldCardsComeAlong() {
        val new = HomeBoard.starting(null, emptySet())
        assertFalse(new.inSight)
        assertEquals(listOf(BoardKind.Tonight, BoardKind.City), new.items.map { it.kind })
        val had = HomeBoard.starting(setOf(TodayCard.Weather, TodayCard.Hockey), setOf("dojo"))
        assertTrue(had.inSight)
        assertTrue(BoardRules.fits(had.items))
        assertEquals("dojo", had.items.first { it.kind == BoardKind.Extra }.opts["key"])
    }

    @Test
    fun theGalleryOffersWhatIsNotThere() {
        val items = listOf(BoardItem("tonight1", BoardKind.Tonight), BoardItem("city1", BoardKind.City, opts = mapOf("city" to "tokyo")))
        val offers = galleryOf(items, listOf("dojo" to "Bass Dojo"))
        assertTrue(offers.none { it.kind == BoardKind.Tonight })
        assertEquals("paris", offers.first { it.kind == BoardKind.City }.opts["city"])
        assertEquals("city2", offers.first { it.kind == BoardKind.City }.id)
        assertEquals("extra-dojo", offers.last().id)
        val nearly = listOf(large("a"), large("b"), wide("c"), small("d"))
        assertEquals(BoardSize.Small, roomFor(nearly, BoardItem("n", BoardKind.Photo), BoardSize.Large))
        assertNull(roomFor(nearly + small("e"), BoardItem("n", BoardKind.Photo), BoardSize.Large))
    }

    private fun <T> inSweden(block: () -> T): T {
        val was = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Stockholm"))
        try { return block() } finally { TimeZone.setDefault(was) }
    }
    private fun at(s: String) = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).parse(s)!!.time

    @Test
    fun countdownsCountWallDays() = inSweden {
        val now = at("2026-12-31 23:50")
        val day = Countdown.dayOf(2027, 3, 29)
        val c = Countdown.of(mapOf("day" to "$day", "name" to "P\u00e5sk"), now)
        assertEquals(88, c.days)
        assertEquals("12", c.count(1).first)
        // the feast days come by themselves
        assertEquals("New Year" to Countdown.dayOf(2027, 1, 1), Countdown.feast(dayOf(now)))
        assertEquals("Midsummer" to Countdown.dayOf(2027, 6, 25), Countdown.feast(Countdown.dayOf(2027, 5, 1)))
        // every year rolls on to the next, a leap day to its month's last
        assertEquals(Countdown.dayOf(2027, 5, 2), Countdown.of(mapOf("day" to "${Countdown.dayOf(1994, 5, 2)}", "yearly" to "1"), now).day)
        assertEquals(1, Countdown.of(mapOf("day" to "${dayOf(now) + 1}"), now).days)
    }

    @Test
    fun dialsTurnRoundAndRound() {
        val today = Countdown.dayOf(2026, 12, 31)
        val o = mapOf("day" to "${Countdown.dayOf(2027, 1, 31)}")
        assertEquals(Triple(2027, 2, 28), Countdown.parts(dayTurned(o, "Month", 1, today, emptyList())["day"]!!.toLong()))
        assertEquals(Triple(2027, 1, 1), Countdown.parts(dayTurned(o, "Day", 1, today, emptyList())["day"]!!.toLong()))
        assertEquals("p1", dayTurned(o, "Picture", 1, today, listOf("p1", "p2"))["photo"])
        assertNull(dayTurned(o + ("photo" to "p2"), "Picture", 1, today, listOf("p1", "p2"))["photo"])
    }

    @Test
    fun theEveningEndsWhenItSays() = inSweden {
        val now = at("2026-12-31 22:10")
        val e = Evening(now, listOf(EveningPick("A", null, 142, true, 0f, null), EveningPick("B", null, 50, false, 0f, null)))
        assertEquals("00:32", e.endWords(e.picks[0]))
        assertEquals("about 23:00", e.endWords(e.picks[1]))
        assertTrue(e.share(e.midnight!!) in 0.4f..0.8f)
    }

    @Test
    fun citiesHaveTheirOwnHourAndLight() = inSweden {
        val c = CityNow.of(BoardCity.Tokyo, at("2026-12-31 20:14"))
        assertEquals("04:14", c.clock)
        assertEquals("8 hours ahead", c.gapWords)
        assertEquals("tomorrow", c.dayWords)
        assertEquals("Night", c.light)
        assertTrue(CityNow.of(BoardCity.Sydney, at("2026-12-31 02:30")).sun > 60)
    }

    @Test
    fun eachPictureHasItsTurn() {
        val ids = (1..7).map { "p$it" }
        assertEquals(ids.toSet(), (0L..6L).map { photoOf(ids, "photo1", it) }.toSet())
        assertNull(photoOf(emptyList(), "photo1", 3))
        assertNotNull(photoOf(ids, "photo2", -4))
    }

    @Test
    fun aNoteIsWrittenInSentences() {
        var s = ""
        "pizza in the fridge. home at nine".forEach { c -> s = if (c == ' ') spaced(s, 90) else written(s, c, 90) }
        assertEquals("Pizza in the fridge. Home at nine", s)
    }

    @Test
    fun `with nothing begun the evening still says how late it would get`() {
        val now = 1_800_000_000_000L
        val any = Evening.of(emptyList(), now).orAny()
        assertEquals(listOf("A film", "An episode"), any.picks.map { it.title })
        assertTrue(any.endWords(any.picks[0]).startsWith("about "))
        // (tonight's match is the evening's own, and stays first)
        assertTrue(Evening.of(emptyList(), now, (now + 3_600_000L) to "LHF - SAIK").orAny().picks.isEmpty())
    }

    @Test
    fun `a look in on another city comes, stays and goes home by itself`() {
        val tide = com.lumera.app.launcher.glass.DeepBlueTide
        val to = 1_000L + com.lumera.app.launcher.glass.DeepBlueTide.VISIT_MS
        assertEquals(0f, tide.visitShare(1_000L, 1_000L, to), 0.001f)
        assertEquals(1f, tide.visitShare(3_000L, 1_000L, to), 0.001f)
        assertTrue(tide.visitShare(to - 450L, 1_000L, to) in 0.3f..0.7f)
        assertEquals(0f, tide.visitShare(to, 1_000L, to), 0.001f)
        assertEquals(0f, tide.visitShare(50L, 0L, 0L), 0.001f)
        BoardCity.entries.forEach { c -> assertTrue(CityNow.of(c, 1_800_000_000_000L).look in tide.LOOK_NAMES) }
    }
}
