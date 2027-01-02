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
    fun aNewBoardIsInSightAndOldCardsComeAlong() {
        val new = HomeBoard.starting(null, emptySet())
        assertTrue(new.inSight)
        // (its first row is full)
        assertEquals(listOf(BoardKind.Tonight, BoardKind.City, BoardKind.Countdown), new.items.map { it.kind })
        assertTrue(BoardRules.lay(new.items)!!.all { it.row == 0 })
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
    fun anEveningWithNothingBegunTakesFromTheWatchlist() = inSweden {
        val now = at("2026-12-31 20:00")
        fun film(id: String, left: Long = 0L, progress: Float = 0f) = com.lumera.app.domain.ContinueEntry(id, "movie", id, null, null, null, progress, false, null, null, 0L, left)
        val saved = listOf(film("s1"), film("s2"), film("s3"), film("s4"))
        assertEquals(listOf("s1", "s2", "s3"), Evening.of(emptyList(), now, null, saved).orAny().picks.map { it.title })
        assertTrue(Evening.of(emptyList(), now, null, saved).picks.all { it.saved })
        // (what is begun comes first, and is played; the rest is opened)
        val mixed = Evening.of(listOf(film("a", 40 * 60_000L, 0.5f)), now, null, saved).picks
        assertEquals(listOf("a" to false, "s1" to true, "s2" to true), mixed.map { it.title to it.saved })
        assertEquals(4, Evening.of((1..5).map { film("a$it", 60_000L, 0.5f) }, now, null, saved).picks.size)
    }

    @Test
    fun theMoonMovesAndTheFilmsStay() = inSweden {
        val e = Evening(at("2026-12-31 20:00"), listOf(EveningPick("A", null, 90, true, 0f, null)))
        val first = EveningPlan(e, at("2026-12-31 23:30"))
        val earlier = EveningPlan(e, at("2026-12-31 22:30"), first.span)
        assertEquals(first.span, earlier.span)
        assertEquals(first.share(e.end(e.picks[0])), earlier.share(e.end(e.picks[0])), 0.0001f)
        // (past the line's end it goes further out)
        assertTrue(EveningPlan(e, at("2027-01-01 02:00"), first.span).span > first.span)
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

    @Test
    fun `in the morning the day's light stands first, until the board is one's own`() {
        assertEquals(listOf(BoardKind.Sky, BoardKind.Tonight, BoardKind.City, BoardKind.Countdown), HomeBoard.starting(null, emptySet(), morning = true).items.map { it.kind })
        assertEquals(listOf(BoardKind.Tonight, BoardKind.City, BoardKind.Countdown), HomeBoard.starting(null, emptySet()).items.map { it.kind })
        inSweden {
            assertTrue(HomeBoard.morning(at("2026-12-31 07:30")))
            assertFalse(HomeBoard.morning(at("2026-12-31 11:00")))
            assertFalse(HomeBoard.morning(at("2026-12-31 02:00")))
        }
    }

    @Test
    fun `pictures hang as whole prints, as many as fill the wall`() {
        assertEquals(3, printsIn(listOf(1.5f, 1.5f, 1.5f, 1.5f), 4.9f))
        assertEquals(1, printsIn(listOf(1.78f), 4.9f))
        assertTrue(printsIn(List(12) { 0.56f }, 4.9f) <= MOST_PRINTS)
        val ids = (1..9).map { "p$it" }
        val now = photosOf(ids, "photo1", 4L, 4)
        assertEquals(4, now.toSet().size)
        // (each day one new comes in first and the others move along)
        assertEquals(now.take(3), photosOf(ids, "photo1", 5L, 4).drop(1))
        assertEquals(2, photosOf(ids.take(2), "photo1", 0L, 4).size)
    }

    @Test
    fun `the bedtime is turned by quarters and is tonight's`() = inSweden {
        assertEquals(23 * 60 + 45, Bedtime.turned(Bedtime.FIRST, 1))
        assertEquals(15, Bedtime.turned(23 * 60 + 45, 2))
        assertEquals(23 * 60 + 45, Bedtime.turned(15, -2))
        assertEquals(4 * 60, Bedtime.turned(4 * 60, 1))
        assertEquals(at("2027-01-01 00:15"), Bedtime.next(15, at("2026-12-31 22:10")))
        assertNull(Bedtime.next(Bedtime.FIRST, at("2026-12-31 08:00")))
        assertEquals("49 min before bed", Bedtime.words(at("2026-12-31 22:41"), at("2026-12-31 23:30")))
        assertEquals("1 h 10 min past bedtime", Bedtime.words(at("2027-01-01 00:40"), at("2026-12-31 23:30")))
        assertEquals("right at bedtime", Bedtime.words(at("2026-12-31 23:27"), at("2026-12-31 23:30")))
    }

    @Test
    fun `what there is time for stands in order and never on each other`() = inSweden {
        val now = at("2026-12-31 20:00")
        val long = EveningPick("Long", null, 150, true, 0f, null)
        val short = EveningPick("Short", null, 45, true, 0f, null)
        val e = Evening(now, listOf(long, short))
        assertEquals(4, e.before(short, at("2026-12-31 23:00")))
        assertEquals(0, e.before(long, at("2026-12-31 22:00")))
        val plan = EveningPlan(e, at("2026-12-31 22:00"))
        assertEquals(listOf("Short", null, "Long"), plan.stops.map { it.pick?.title })
        assertEquals("2 h 30 min, done 30 min past bedtime", plan.words(long))
        assertTrue(plan.stops.all { plan.share(it.at) in 0f..1f })
        val wide = listOf(100f, 100f, 60f)
        val x = EveningPlan.spread(listOf(10f, 20f, 395f), wide, 10f, 400f)
        assertTrue(x[0] - 50f >= 0f && x[2] + 30f <= 400f)
        assertTrue(x[1] - x[0] >= 110f && x[2] - x[1] >= 90f)
    }

    @Test
    fun `a note says from whom, for whom and when it was read`() {
        val sara = HomeProfile("1", "Sara", HomeStyle.DeepBlue); val adam = HomeProfile("2", "Adam", HomeStyle.DeepBlue)
        val now = 1_800_000_000_000L
        val n = BoardNote("Hi", sara, now - 3_600_000L, adam)
        assertTrue(n.under(now, mine = true).startsWith("From Sara"))
        assertTrue(n.under(now, mine = false).startsWith("For Adam"))
        assertTrue(n.copy(read = now - 60_000L).under(now, mine = false).startsWith("Adam read it"))
        assertTrue(n.copy(to = null).under(now, mine = false).startsWith("Sara"))
    }

    @Test
    fun `a note can be for one person only where there are more than one`() {
        val note = BoardItem("note1", BoardKind.Note)
        assertFalse(BoardTool.For in toolsOf(note, listOf(note), false, 0))
        assertTrue(BoardTool.For in toolsOf(note, listOf(note), false, 0, people = 2))
        val city = small("city1")
        assertTrue(BoardTool.Who in toolsOf(city, listOf(city), false, 0))
        assertEquals(listOf(BoardTool.Add, BoardTool.Anew, BoardTool.Sight), toolsOf(null, listOf(city), false, 0))
    }

    @Test
    fun `the sea takes a film's dark, middle and light, once enough of it was seen`() {
        val tide = com.lumera.app.launcher.glass.DeepBlueTide
        fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        assertNull(tide.filmTones(IntArray(120) { if (it < 8) rgb(200, 90, 30) else 0 }))
        val tones = tide.filmTones(IntArray(120) { i -> when (i % 3) { 0 -> rgb(40, 24, 18); 1 -> rgb(200, 110, 46); else -> rgb(242, 196, 106) } })!!
        assertTrue(tones[0][0] < tones[1][0] && tones[1][0] < tones[2][0])
        // (a desert is orange: to the red and the yellow in all three)
        assertTrue(tones.all { it[1] > 0 && it[2] > 0 })
    }

    @Test
    fun `the last evening of a wait is told in hours and minutes`() = inSweden {
        fun said(now: String, turn: Int = 0) = Countdown.of(emptyMap(), at(now)).count(turn)
        assertEquals("1" to "day to", said("2026-12-31 11:30"))
        assertEquals("5:47" to "hours to", said("2026-12-31 18:13"))
        assertEquals("47" to "min to", said("2026-12-31 23:13"))
        assertEquals("1" to "day to", said("2026-12-31 18:13", turn = 2))
        assertEquals("Today" to "", said("2027-01-01 00:01"))
    }

    @Test
    fun `three answers make a board whose first row is full and that never overflows`() {
        val today = Countdown.dayOf(2026, 12, 31)
        val days = BoardStart.days(today)
        assertEquals("New Year", days.first().title)
        assertTrue(days.last().own)
        for (e in StartEvenings.entries) for (c in BoardCity.entries.toList<BoardCity?>() + null) for (d in days + null) for (photos in listOf(true, false)) for (people in 1..3) {
            val made = BoardStart.of(e, c, d, photos, people)
            val places = BoardRules.lay(made)!!
            assertTrue("$e $c ${d?.title}", (0..3).all { col -> places.any { it.covers(col, 0) } })
            assertEquals(made.size, made.map { it.id }.toSet().size)
            // (weather and hockey are only ever put up by whoever wants them)
            assertTrue(made.none { it.kind == BoardKind.Weather || it.kind == BoardKind.Hockey })
            assertEquals(c != null, made.any { it.kind == BoardKind.City })
            assertEquals(d != null, made.any { it.kind == BoardKind.Countdown })
            if (photos) assertTrue(made.any { it.kind == BoardKind.Photo })
        }
        // (a feast by name is the day it says)
        days.filter { !it.own && it.opts.isNotEmpty() }.forEach { assertEquals(it.title, Countdown.of(it.opts, today * 86_400_000L).name) }
    }

    @Test
    fun `an hour is good when both are up`() = inSweden {
        val plan = TwoDays(at("2026-12-31 18:10"), BoardCity.Sydney)
        // 04:10 there: the first good hour is eight here, six in the evening there
        assertFalse(plan.good(plan.now))
        assertEquals("08:00", boardClock(plan.at(plan.best)))
        assertEquals(1, plan.stretches.size)
        assertEquals("Mum sleeps", plan.words(plan.now, "Mum"))
        assertEquals("A good time for both of you", plan.words(plan.at(plan.best), "Mum"))
        assertTrue(plan.days(plan.at(plan.best)).startsWith("Tomorrow morning here"))
        assertEquals("18:30", boardClock(plan.at(1)))
        // now, when now will do
        assertEquals(0, TwoDays(at("2026-12-31 18:10"), BoardCity.London).best)
    }

    @Test
    fun `a call is kept as it was asked for`() {
        val call = HomeCalls.made("3", "city1", BoardCity.Sydney, "Mum", 1_800_000_000_000L)
        assertEquals("Time to call Mum", call.title)
        assertEquals(call, HomeCalls.read(call.key, HomeCalls.write(call)))
        assertNull(HomeCalls.read("x", "nonsense"))
    }

    @Test
    fun `OK on an hour asks once, then every week, then not at all`() = inSweden {
        val hour = at("2027-03-21 18:30")
        val made = { HomeCalls.made("3", "city1", BoardCity.Tokyo, "Mum", hour) }
        val once = HomeCalls.turn(null, hour, made)!!
        assertFalse(once.every)
        val weekly = HomeCalls.turn(once, hour, made)!!
        assertTrue(weekly.every)
        // another day's same hour is the weekly call's hour too, and there it can be taken away
        assertTrue(HomeCalls.stands(weekly, at("2027-03-24 18:30")))
        assertFalse(HomeCalls.stands(once, at("2027-03-24 18:30")))
        assertNull(HomeCalls.turn(weekly, at("2027-03-24 18:30"), made))
        // the clocks change on the 28th here and not in Tokyo: it stays half past six at home
        val next = HomeCalls.after(weekly, hour + 60_000L)
        assertEquals(at("2027-03-28 18:30"), next.at)
        assertEquals("02:30 in Tokyo", weekly.words)
        assertEquals("01:30 in Tokyo", next.words)
        assertEquals("Sun 18:30", HomeCalls.short(next, hour + 60_000L))
        // a box that slept a month says it once and waits for the next one to come
        assertTrue(HomeCalls.after(weekly, at("2027-04-20 12:00")).at == at("2027-04-25 18:30"))
    }

    @Test
    fun `a board of one's own is put in the order of the week and loses nothing`() {
        val own = listOf(
            BoardItem("note1", BoardKind.Note), BoardItem("city1", BoardKind.City, BoardSize.Small, mapOf("city" to "sydney", "who" to "Mum")),
            BoardItem("music1", BoardKind.Music), BoardItem("day1", BoardKind.Countdown, BoardSize.Small, mapOf("name" to "Japan"))
        )
        val made = listOf(BoardItem("tonight1", BoardKind.Tonight), BoardItem("week1", BoardKind.Week, BoardSize.Small), BoardItem("day1", BoardKind.Countdown), BoardItem("music1", BoardKind.Music))
        val out = WeekRules.ordered(own, made)
        assertTrue(out.containsAll(own))
        // one more, the one the evenings mostly go to, and it stands first
        assertEquals(own.size + 1, out.size)
        assertEquals(BoardKind.Tonight, out.first().kind)
        assertTrue(out.indexOfFirst { it.kind == BoardKind.Music } < out.indexOfFirst { it.kind == BoardKind.Note })
        assertEquals(own.toSet(), WeekRules.ordered(own, emptyList()).toSet())
    }

    @Test
    fun `a new countdown offers a day nobody waits for yet`() {
        val today = Countdown.dayOf(2027, 1, 1)
        val first = nextDay(emptyList(), today)
        assertEquals("Walpurgis Night", first["name"])
        assertEquals("Midsummer", nextDay(listOf(BoardItem("a", BoardKind.Countdown, opts = first)), today)["name"])
    }

    @Test
    fun `an app put on a tile changes places with the one that had it`() {
        assertEquals(listOf("b", "a", "c"), placed(listOf("a", "b", "c"), "b", 0))
        assertEquals(listOf("a", "x", "c"), placed(listOf("a", "b", "c"), "x", 1))
        assertEquals(listOf("a"), placed(listOf("a"), "x", 4))
    }

    @Test
    fun `a city on the same clock is one day, not two`() = inSweden {
        val plan = TwoDays(at("2026-12-31 18:10"), BoardCity.entries.first { it.timeZone.id == "Europe/Paris" })
        assertTrue(plan.same)
        assertEquals("You would both be asleep", plan.words(at("2027-01-01 02:00"), "Anna"))
        assertFalse(TwoDays(at("2026-12-31 18:10"), BoardCity.Tokyo).same)
    }

    @Test
    fun `an answer says what it answers`() {
        val sara = HomeProfile("1", "Sara", HomeStyle.DeepBlue)
        val now = 1_800_000_000_000L
        assertTrue(BoardNote("On my way", sara, now, sara, re = "Dinner at six").under(now, mine = true).startsWith("Sara, to \u201CDinner at six\u201D"))
    }

    @Test
    fun `an evening past midnight is still that evening, hour by hour`() = inSweden {
        val zone = TimeZone.getTimeZone("Europe/Stockholm")
        // (Thursday 31 December 2026, 22:40 to 01:10)
        val from = java.util.GregorianCalendar(zone).apply { clear(); set(2026, 11, 31, 22, 40) }.timeInMillis
        val bits = WeekRules.add(emptyList(), from, from + 150 * 60_000L, WeekKind.Films, zone)
        assertEquals(listOf(22 to 1200, 23 to 3600, 0 to 3600, 1 to 600), bits.map { it.hour to it.seconds })
        assertEquals(1, bits.map { it.day }.distinct().size)
        // the same again in the same hours is added up, never over the hour
        val twice = WeekRules.add(bits, from, from + 20 * 60_000L, WeekKind.Films, zone)
        assertEquals(4, twice.size)
        assertEquals(2400, twice.first().seconds)
        assertEquals(bits, WeekRules.read(WeekRules.write(bits)))
        assertEquals(emptyList<WeekBit>(), WeekRules.read("1,2;x,1,Films,3;4,55,Music,10"))
        // what is older than two weeks goes
        assertEquals(1, WeekRules.add(bits, from + 20 * 86_400_000L, from + 20 * 86_400_000L + 600_000L, WeekKind.Music, zone).size)
    }

    @Test
    fun `a window is lit for every half hour, in the order it went`() {
        fun day(vararg b: Triple<Int, WeekKind, Int>) = WeekRules.week(b.map { (h, k, min) -> WeekBit(100, h, k, min * 60) }, 100).last()
        assertEquals(0, day(Triple(20, WeekKind.Films, 10)).windows.size)
        assertEquals(1, day(Triple(20, WeekKind.Films, 16)).windows.size)
        val evening = day(Triple(0, WeekKind.Films, 30), Triple(18, WeekKind.Music, 60), Triple(21, WeekKind.Films, 60))
        assertEquals(listOf(WeekKind.Music, WeekKind.Music, WeekKind.Films, WeekKind.Films, WeekKind.Films), evening.windows)
        assertEquals(WeekDay.MOST, day(*Array(20) { Triple((it + 5) % 24, WeekKind.Games, 60) }).windows.size)
        assertEquals("1 h 30 min", WeekRules.long(5400))
        assertEquals("45 min", WeekRules.long(2700))
        assertEquals("2 h", WeekRules.long(7190))
    }

    @Test
    fun `a board is made from a week only when it says something, and it always fits`() {
        val week = BoardSamples.week(200)
        assertTrue(WeekRules.known(week))
        assertFalse(WeekRules.known(week.filter { it.day >= 199 }))
        for (people in 1..3) for (photos in listOf(true, false)) for (lights in listOf(true, false)) for (city in listOf(null, BoardCity.Sydney)) {
            val made = WeekRules.board(week, photos, people, lights, city = city)
            assertTrue(BoardRules.fits(made))
            assertEquals(BoardKind.Tonight, made.first().kind)
            assertTrue(made.any { it.kind == BoardKind.Week })
            assertEquals(made.size, made.map { it.id }.distinct().size)
            assertEquals(photos, made.any { it.kind == BoardKind.Photo })
        }
        // somebody who mostly listens has the music first
        val music = (0L..5L).map { WeekBit(200 - it, 18, WeekKind.Music, 3600) }
        assertEquals(BoardKind.Music, WeekRules.board(music, photos = false, people = 1, lights = false).first().kind)
    }

    @Test
    fun `a weekly call is turned to another day at the same hour`() = inSweden {
        val now = at("2027-03-20 12:00")
        val sunday = HomeCalls.made("3", "city1", BoardCity.Tokyo, "Mum", at("2027-03-21 18:30")).copy(every = true)
        assertEquals(at("2027-03-22 18:30"), HomeCalls.day(sunday, 1, now).at)
        // a day back is today's while that hour is still to come, and next week's once it has been
        assertEquals(at("2027-03-20 18:30"), HomeCalls.day(sunday, -1, now).at)
        assertEquals(at("2027-03-27 18:30"), HomeCalls.day(sunday, -1, at("2027-03-20 19:00")).at)
        // all the way round is the day it was, never more than a week off
        var c = sunday
        repeat(7) { c = HomeCalls.day(c, 1, now); assertTrue(c.at > now && c.at <= now + 7 * 86_400_000L) }
        assertEquals(sunday.at, c.at)
    }

    @Test
    fun `a day knows its hours by name`() {
        var names = WeekRules.addName(emptyList(), 10, WeekKind.Films, "Slow Horses", 300)
        names = WeekRules.addName(names, 10, WeekKind.Films, "slow  horses", 600)
        names = WeekRules.addName(names, 10, WeekKind.Films, "Dune | Part\nTwo", 400)
        names = WeekRules.addName(names, 10, WeekKind.Music, "Anri", 100)
        assertEquals(names, WeekRules.readNames(WeekRules.writeNames(names)))
        assertEquals(listOf("Slow Horses" to 900, "Dune Part Two" to 400), WeekRules.named(names, 10, WeekKind.Films, 4).map { it.name to it.seconds })
        // its page walks them light by light, the longest light first, and only those with a light
        val day = WeekDay(10, listOf(WeekBit(10, 19, WeekKind.Clips, 600), WeekBit(10, 20, WeekKind.Films, 3600)))
        val both = WeekRules.addName(names, 10, WeekKind.Clips, "Abroad in Japan", 600)
        assertEquals(listOf("Slow Horses", "Dune Part Two", "Abroad in Japan"), WeekRules.held(both, day).map { it.name })
        // a song half heard is not what the day went to
        assertTrue(WeekRules.named(names, 10, WeekKind.Music, 4).isEmpty())
        assertTrue(WeekRules.addName(names, 10, WeekKind.Films, "  ", 300) == names)
        // kept for two weeks, and a dozen of a kind each day with the one on now always among them
        assertEquals(1, WeekRules.addName(names, 40, WeekKind.Films, "Frieren", 300).size)
        var many = emptyList<WeekName>()
        for (i in 1..20) many = WeekRules.addName(many, 10, WeekKind.Clips, "channel $i", if (i < 20) 900 else 60)
        assertEquals(12, many.size)
        assertTrue(many.any { it.name == "channel 20" })
        assertTrue(WeekRules.readNames("nonsense\n3|Films|x|y\n|||").isEmpty())
    }

    @Test
    fun `the tide is high with all the time left and on the floor at the end`() {
        val m = 60_000L
        assertTrue(SleepTide.level(45 * m, 45 * m) > SleepTide.level(20 * m, 45 * m))
        assertEquals(0f, SleepTide.level(0, 45 * m), 0.001f)
        assertEquals(0f, SleepTide.level(-5, 45 * m), 0.001f)
        assertEquals(45, SleepTide.minutes(45 * m, 0))
        assertEquals(45, SleepTide.minutes(45 * m, 1))
        assertEquals(44, SleepTide.minutes(45 * m, m))
        assertEquals(1, SleepTide.minutes(45 * m, 45 * m))
    }

    @Test
    fun `a widget waits while another is over its place`() {
        assertTrue(BoardSpots.apart(0f, 100f, 50f, 100f) < 0f)
        assertTrue(BoardSpots.apart(0f, 100f, 112f, 100f) > 0f)
        // (by a hair is beside, not over)
        assertTrue(BoardSpots.apart(0f, 100f, 97f, 100f) > 0f)
    }

    @Test
    fun `the water stands where the sound is, and nowhere when the sound is the TV's`() {
        assertTrue(WaterRules.height(1f) > 0.2f)
        assertTrue(WaterRules.height(0f) < 0.98f)
        assertTrue(WaterRules.height(0.7f) < WaterRules.height(0.3f))
        assertEquals(0.4f, WaterRules.after(5, 6, 15, up = true, muted = false, press = 1)!!.level, 0.001f)
        assertNull(WaterRules.after(6, 6, 15, up = true, muted = false, press = 2))
        assertNotNull(WaterRules.after(15, 15, 15, up = true, muted = false, press = 3))
        assertTrue(WaterRules.after(1, 0, 15, up = false, muted = false, press = 4)!!.muted)
    }

    // ---- the sky's day and the season's line (h20) ----

    @Test
    fun theHandWalksTheDayByHalfHoursAndStopsAtNow() {
        val utc = TimeZone.getTimeZone("UTC")
        val h = 3_600_000L
        val now = 20_000L * 24 * h + 13 * h + 17 * 60_000L
        val walk = SkyWalk(now, utc)
        val on = walk.step(now, 1)
        assertEquals(now + 13 * 60_000L, on)
        // (back over now: it is a place of its own)
        assertEquals(now, walk.step(on, -1))
        assertEquals(now - 17 * 60_000L, walk.step(now, -1))
        assertEquals(now, walk.step(now - 17 * 60_000L, 1))
        assertEquals("Now", walk.day(now))
        assertEquals("Tomorrow", walk.day(now + 24 * h))
        // no further than two days on, one back
        var t = now
        repeat(200) { t = walk.step(t, 1) }
        assertEquals(now + 48 * h, t)
    }

    @Test
    fun theSunStandsHighestAtNoonAndAtTheGroundAsItRisesAndSets() {
        assertEquals(0f, SkyWalk.high(8f, 8f, 16f), 0.001f)
        assertEquals(0f, SkyWalk.high(16f, 8f, 16f), 0.001f)
        assertTrue(SkyWalk.high(12f, 8f, 16f) > 0.4f)
        assertTrue(SkyWalk.high(0f, 8f, 16f) < -1f)
        assertEquals("35 min", SkyWalk.span(35))
        assertEquals("2 h", SkyWalk.span(120))
        assertEquals("2 h 5 min", SkyWalk.span(125))
    }

    private fun game(id: String, start: Long, home: Int? = null, away: Int? = null, at: String = "LHF", ot: Boolean = false) = HockeyGame(
        id, start, if (home != null) "post-game" else "pre-game", HockeyTeam(at, at, at, null), HockeyTeam(if (at == "LHF") "FHC" else "LHF", "F", "F", null), home, away, ot, false, null, null
    )

    @Test
    fun theSeasonSaysWhatIsWaitedForAndHowItWent() {
        val h = 3_600_000L
        val now = 1_000_000L * h
        val won = game("a", now - 72 * h, 3, 2, ot = true)
        val lost = game("b", now - 48 * h, 4, 1, at = "FHC")
        val soon = game("c", now + 2 * h)
        val far = game("d", now + 100 * h)
        // (one whose hour went by with no word of it is not on the line)
        val line = SeasonRules.line(listOf(far, soon, lost, won, game("x", now - 20 * h)), now)
        assertEquals(listOf("a", "b", "c", "d"), line.map { it.id })
        assertEquals("Won in overtime", SeasonRules.words(won, "LHF", now))
        assertEquals("Lost", SeasonRules.words(lost, "LHF", now))
        assertEquals("In 2 h", SeasonRules.words(soon, "LHF", now))
        assertEquals("In 4 days", SeasonRules.words(far, "LHF", now))
        assertEquals(SeasonRules.Act.Highlights, SeasonRules.act(won, now))
        assertEquals(SeasonRules.Act.Watch, SeasonRules.act(soon, now))
        assertEquals(SeasonRules.Act.Remind, SeasonRules.act(far, now))
        val wins = (1..3).map { game("w$it", now - it * 24 * h, 5, 1) }
        assertEquals("Won the last 3", SeasonRules.form(wins + lost.copy(start = now - 200 * h), "LHF"))
        assertEquals("2 of the last 3 won", SeasonRules.form(listOf(wins[0], lost.copy(start = now - 30 * h), wins[2]), "LHF"))
    }

    @Test
    fun aWeeklyCallSaysThatItComesEveryWeek() {
        val c = HomeCalls.Call("p|city", 1_767_430_800_000L, "t", "w")
        assertFalse(HomeCalls.said(c, c.at - 60_000L).startsWith("every"))
        assertTrue(HomeCalls.said(c.copy(every = true), c.at - 60_000L).startsWith("every "))
        assertEquals(Glyph.Hockey, HomeCalls.glyph(c.copy(key = SeasonRules.keyOf("p", "7"))))
        assertEquals(Glyph.Phone, HomeCalls.glyph(c))
    }

    @Test
    fun `a game asked for stands at its own hour in what comes, a weekly call says so`() {
        val zone = java.time.ZoneId.of("Europe/Stockholm")
        val now = java.time.ZonedDateTime.of(2027, 1, 2, 12, 0, 0, 0, zone)
        val start = now.plusHours(2).plusMinutes(15).toInstant().toEpochMilli()
        val game = HomeCalls.Call("p|hockey:1", start - SeasonRules.AHEAD_MS, "LHF vs BIF", "w", ahead = SeasonRules.AHEAD_MS)
        val call = HomeCalls.Call("p|city", now.plusDays(2).toInstant().toEpochMilli(), "Time to call Mum", "w", every = true)
        val comes = Agenda.of(emptyList(), emptyList(), now, listOf(call, game))
        assertEquals(listOf("14:15" to "LHF vs BIF", "12:00" to "Time to call Mum, every Mon"), comes.map { it.at.toLocalTime().toString() to it.title })
        // (the ten minutes between the box's word and the puck's drop it is still to come)
        assertEquals(1, Agenda.of(emptyList(), emptyList(), now.plusHours(2).plusMinutes(10), listOf(game)).size)
        assertEquals(game, HomeCalls.read(game.key, HomeCalls.write(game)))
    }

    @Test
    fun `the moon is lit from the left after it was full`() {
        // (full on 24 December 2026, new on 7 January 2027)
        fun on(y: Int, m: Int, d: Int) = java.time.LocalDate.of(y, m, d).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        assertTrue(com.lumera.app.launcher.glass.DeepBlueTide.moonWanes(on(2027, 1, 2)))
        assertFalse(com.lumera.app.launcher.glass.DeepBlueTide.moonWanes(on(2027, 1, 14)))
    }
}
