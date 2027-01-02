package com.lumera.app.assist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** What is said to the box and what it makes of it. Every name and appointment here is made up. */
class AssistTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private val now = ZonedDateTime.of(2027, 1, 1, 18, 20, 0, 0, zone)
    private val lib = Library(
        listOf("Interstellar", "The Dark Knight", "Blade Runner", "Blade Runner 2049", "Her", "Dune", "Dune: Part Two", "The Bear").map { Title(it, "movie", it) },
        listOf("Hades II", "Mario Kart 8 Deluxe", "Forza Horizon 4", "Forza Horizon 5", "Grand Theft Auto V", "Red Dead Redemption 2", "Counter-Strike 2").map { Thing(it, it) }, listOf("YouTube", "Spotify", "Steam Link").map { Thing(it, it) }, listOf("Alva", "Noel")
    )
    private fun ask(t: String) = Understand.of(listOf(t to 0f), lib, now)
    private fun at(h: Int, m: Int, d: Int = 1) = ZonedDateTime.of(2027, 1, d, h, m, 0, 0, zone)

    @Test fun timersInBothLanguagesAndMixed() {
        for ((t, ms) in listOf(
            "stoppa på ett alarm tio minuter för ägg" to 600_000L, "sätt en timer på 10 minuter" to 600_000L, "set a timer for ten minutes" to 600_000L,
            "sätt en timer for five minutes" to 300_000L, "ställ timern på en och en halv timme" to 5_400_000L, "timer en kvart" to 900_000L, "nittio sekunder" to 90_000L
        )) assertEquals(t, ms, (ask(t).ask as? Ask.Timer)?.ms)
        assertEquals("äggen", (ask("tio minuter för äggen").ask as Ask.Timer).label)
        assertTrue(ask("stoppa timern").ask is Ask.TimerStop)
        assertEquals(Ask.TimerLeft, ask("hur lång tid är det kvar på timern").ask)
        assertEquals(Ask.TimerMore(120_000L), ask("lägg till två minuter").ask)
    }

    @Test fun hoursOfTheDay() {
        assertEquals(at(7, 30, 2), (ask("väck mig halv åtta").ask as Ask.Alarm).at)
        assertEquals(at(6, 45, 2), (ask("wake me up at a quarter to seven").ask as Ask.Alarm).at)
        val r = ask("påminn mig om att ringa hem klockan åtta").ask as Ask.Remind
        assertEquals("ringa hem", r.what); assertEquals(at(20, 0), r.at)
        assertNull((ask("påminn mig om tvätten").ask as Ask.Remind).at)
    }

    @Test fun aTitleHoweverItIsSaid() {
        assertEquals("Interstellar", ask("jag vill se interstellar").film?.name)
        assertEquals("Interstellar", ask("put on inter stellar").film?.name)
        assertEquals("The Dark Knight", ask("kan du sätta på dark night").film?.name)
        assertEquals("Blade Runner 2049", ask("spela blade runner twenty forty nine").film?.name)
        assertEquals("Blade Runner", ask("i want to watch blade runner").film?.name)
        assertEquals("Hades II", ask("starta hades två").game?.name)
        assertEquals("YouTube", ask("öppna youtube").app?.name)
        // (something that is not there is never turned into something that is)
        assertNull(ask("jag vill se paddington").film)
    }

    @Test fun lampsAndWhatPlays() {
        assertEquals(false, (ask("släck i köket").ask as Ask.Lights).on)
        assertEquals(Ask.Mood.Cozy, (ask("gör det mysigt").ask as Ask.Lights).mood)
        assertEquals(0.3f, (ask("sänk ljuset till trettio procent").ask as Ask.Lights).level)
        assertEquals(Ask.Seek(-30_000L), ask("spola tillbaka trettio sekunder").ask)
        assertEquals(Ask.Media(Ask.Press.Pause), ask("pausa").ask)
        assertEquals(Ask.Sleep(30), ask("stäng av tv:n om en halvtimme").ask)
        assertEquals(Ask.Computer(false), ask("stäng av datorn").ask)
        assertEquals(Ask.Computer(false), ask("sätt datorn i viloläge").ask)
        assertEquals(Ask.Computer(true), ask("väck datorn").ask)
        assertEquals(Ask.Computer(true), ask("wake up the pc").ask)
        assertEquals(Ask.WhatSaid, ask("vad sa han").ask)
        assertTrue(ask("flurk blarg snork").ask is Ask.Unknown)
    }

    @Test fun aKindWordIsNotACommand() {
        fun k(t: String) = (ask(t).ask as? Ask.Chat)?.about
        mapOf(
            "Tack!" to Ask.Chats.Thanks, "tack så mycket" to Ask.Chats.Thanks, "tack så jättemycket" to Ask.Chats.Thanks, "Thank you" to Ask.Chats.Thanks, "Hej!" to Ask.Chats.Hello, "hej på dig" to Ask.Chats.Hello,
            "Hur mår du?" to Ask.Chats.HowAreYou, "Du är så gullig" to Ask.Chats.Sweet, "vad söt du är" to Ask.Chats.Sweet, "you're the best" to Ask.Chats.Sweet, "Jag älskar dig" to Ask.Chats.Love,
            "Vem är du?" to Ask.Chats.Who, "dansa" to Ask.Chats.Dance, "Berätta ett skämt" to Ask.Chats.Joke, "ett skämt till" to Ask.Chats.Joke, "tell me a joke" to Ask.Chats.Joke, "Hej då" to Ask.Chats.Bye, "vi ses imorgon" to Ask.Chats.Bye,
            "Gott nytt år!" to Ask.Chats.Party, "jag fyller år idag" to Ask.Chats.Party, "jag är så trött" to Ask.Chats.Tired, "du är dum" to Ask.Chats.Bad
        ).forEach { (t, c) -> assertEquals(t, c, k(t)) }
        fun named(t: String) = (Sentence.read(t, now, "Bluey").ask as? Ask.Chat)?.about
        assertEquals(Ask.Chats.Hello, named("Hej Bluey")); assertEquals(Ask.Chats.Sweet, named("Bluey, du är bäst")); assertEquals(Ask.Chats.Thanks, named("tack Bluey!"))
        // (and what is asked for after a hello is still asked for)
        listOf("hej, pausa", "tack, stäng av", "dansa med mig på youtube", "bra film", "jag älskade den", "god natt", "den var bra", "Hej, vad är klockan?").forEach { assertEquals(it, null, k(it)) }
    }
    @Test fun whatOneThoughtOfIt() {
        fun v(t: String) = (ask(t).ask as? Ask.Opinion)?.verdict
        assertEquals(Verdict.Love, v("jag älskade interstellar")); assertEquals(Verdict.NotForMe, v("filmen var inte bra")); assertEquals(Verdict.NotForMe, v("that movie was boring"))
        assertEquals(Verdict.NotForMe, v("interstellar var skitdålig")); assertEquals(Verdict.NotForMe, v("den sög")); assertEquals(Verdict.NotForMe, v("inget vidare")); assertEquals(Verdict.Like, v("seg i början men sen blev den bra"))
        assertEquals(mapOf("Horror" to -1), Verdicts.kinds("den var för läskig")); assertEquals(mapOf("Comedy" to 1), Verdicts.kinds("den var så rolig"))
        assertEquals(1f, AssistTaste.lean(emptyMap(), listOf("Horror")), 0f)
        assertEquals(0.7f, AssistTaste.lean(mapOf("Horror" to -0.3f), listOf("Horror", "Drama")), 0.001f)
        assertEquals(0.5f, AssistTaste.lean(mapOf("Horror" to -0.9f), listOf("Horror")), 0.001f)
    }

    /** What the first critic found it did wrong: each of these once did something nobody had asked for. */
    @Test fun peopleDoNotSpeakInSentences() {
        fun ms(t: String) = (ask(t).ask as? Ask.Timer)?.ms
        // (halves, and hours that are none)
        assertEquals(210_000L, ms("timer på tre och en halv minut")); assertEquals(9_000_000L, ms("timer på två och en halv timme")); assertEquals(1_800_000L, ms("timer på en halvtimma")); assertEquals(300_000L, ms("timer på fem"))
        // (put right on the way)
        assertEquals(600_000L, ms("timer på fem, nej vänta, tio minuter")); assertEquals(900_000L, ms("tio minuter, nej femton")); assertEquals(600_000L, ms("set a timer for five, no ten minutes"))
        assertEquals(at(8, 0, 2), (ask("väck mig klockan sju, nej åtta").ask as Ask.Alarm).at)
        assertEquals("Interstellar", ask("jag vill se dune, nej, interstellar").film?.name)
        assertEquals("Interstellar", ask("jag vill, eh, jag vill se interstellar").film?.name)
        assertEquals(Ask.Never, ask("sätt en timer på tio minuter, nej glöm det").ask)
        // (a no is a no, and what is not named is not taken away)
        assertEquals(Ask.Never, ask("nej").ask); assertEquals(Ask.Never, ask("nej tack").ask)
        assertEquals(Ask.Media(Ask.Press.Pause), ask("stoppa filmen").ask)
        assertEquals(Ask.Runs.Timer, (ask("stoppa timern").ask as Ask.TimerStop).kind)
        assertEquals(Ask.Runs.Alarm, (ask("väck mig inte imorgon").ask as Ask.TimerStop).kind)
        assertEquals("tvätten", (ask("ta bort påminnelsen om tvätten").ask as Ask.TimerStop).label)
        assertEquals(Ask.TimerMore(300_000L), ask("förläng timern med fem minuter").ask); assertEquals(Ask.Snooze(600_000L), ask("snooza i tio minuter").ask)
    }

    @Test fun twoWishesInOneBreath() {
        val a = ask("släck lampan och sätt på interstellar")
        assertEquals(false, (a.ask as Ask.Lights).on); assertEquals("Interstellar", a.then?.film?.name)
        val b = ask("släck i köket och tänd i vardagsrummet")
        assertTrue((b.ask as Ask.Lights).where!!.contains("kök")); assertEquals(true, (b.then!!.ask as Ask.Lights).on)
        // (one sentence with an "och" in it is one)
        assertNull(ask("påminn mig om att handla och släcka ljuset klockan åtta").then); assertNull(ask("spela bonnie and clyde").then)
        assertTrue((ask("släck överallt utom i hallen").ask as Ask.Lights).but!!.contains("hall"))
        assertEquals(Ask.Colour.Red, (ask("lamporna på rött").ask as Ask.Lights).colour)
        assertEquals(-0.3f, (ask("gör det mörkare").ask as Ask.Lights).step); assertEquals(0.1f, (ask("gör det mörkt").ask as Ask.Lights).level); assertEquals(0.3f, (ask("det är mörkt här").ask as Ask.Lights).step)
    }

    @Test fun whatComesAgain() {
        val a = ask("väck mig varje vardag klockan sju").ask as Ask.Alarm
        assertEquals((1..5).toSet(), a.days); assertEquals(at(7, 0, 4), a.at)
        val r = ask("påminn mig varje måndag om soporna").ask as Ask.Remind
        assertEquals(setOf(1), r.days); assertEquals("soporna", r.what); assertEquals(at(9, 0, 4), r.at)
        assertEquals(at(14, 30, 2), (ask("påminn mig om mötet halv tre").ask as Ask.Remind).at)
        assertEquals("på vardagar", AssistWords.days((1..5).toSet(), true)); assertEquals("every Monday and Friday", AssistWords.days(setOf(5, 1), false))
        val l = listOf(AssistTimers.One(3, AssistTimers.Kind.Alarm, null, 2_000, 1_000, true, setOf(1, 2), lit = true))
        assertEquals(l, AssistTimers.read(AssistTimers.write(l)))
    }

    @Test fun daysAndWeeks() {
        assertEquals(Ask.Agenda(LocalDate.of(2027, 1, 2)), ask("vad har jag imorrn").ask); assertEquals(Ask.Agenda(LocalDate.of(2027, 1, 2), 2), ask("vad händer i helgen").ask); assertEquals(Ask.Agenda(LocalDate.of(2027, 1, 4), 7), ask("vad har jag nästa vecka").ask)
        assertEquals(Ask.Sleep(280), ask("stäng av tvn klockan elva").ask); assertEquals(Ask.SleepAtEnd, ask("stäng av tvn när filmen är slut").ask); assertEquals(Ask.Standby, ask("stäng av tvn").ask)
    }

    @Test fun whatIsToBeDoneLater() {
        assertEquals(Ask.Later(at(18, 30), "pausa"), ask("pausa om tio minuter").ask)
        assertEquals(Ask.Later(null, "tänd lampan"), ask("tänd lampan när filmen är slut").ask)
        assertTrue((ask("påminn mig när filmen är slut").ask as Ask.Remind).atEnd)
        val two = ask("sätt två timrar, en på fem minuter och en på tio")
        assertEquals(300_000L, (two.ask as Ask.Timer).ms); assertEquals(600_000L, (two.then!!.ask as Ask.Timer).ms)
        val named = ask("sätt timer för pizzan tolv minuter och pastan åtta minuter")
        assertEquals("pizzan", (named.ask as Ask.Timer).label); assertEquals("pastan", (named.then!!.ask as Ask.Timer).label)
        assertEquals(setOf(101), (ask("påminn mig den första varje månad om hyran").ask as Ask.Remind).days)
        assertTrue((ask("ändra timern till tio minuter").ask as Ask.Timer).instead)
        assertEquals("sorry to bother you", (ask("i want to watch sorry to bother you").ask as Ask.Play).name)
    }

    @Test fun namesAsPeopleHaveThem() {
        assertEquals("Forza Horizon 5", ask("starta forza").game?.name); assertEquals("Grand Theft Auto V", ask("gta").game?.name); assertEquals("Grand Theft Auto V", ask("starta gta fem").game?.name)
        assertEquals("Red Dead Redemption 2", ask("spela red dead").game?.name); assertEquals("Counter-Strike 2", ask("cs").game?.name)
        assertTrue(ask("jag vill se en rolig film").ask is Ask.Suggest); assertTrue(ask("en film under två timmar").ask is Ask.Suggest); assertEquals(Ask.Find("tom hanks"), ask("något med tom hanks").ask)
        assertEquals(Ask.SeekTo(3_600_000L), ask("spola fram till en timme").ask); assertEquals(Ask.Volume(to = 30), ask("volym trettio").ask); assertEquals(Ask.Volume(to = 20), ask("höj till tjugo").ask)
        assertEquals("YouTube", (ask("stäng youtube").ask as Ask.Close).name); assertEquals(Ask.Subtitles(true, "sv"), ask("sätt på svenska undertexter").ask); assertEquals("Dune", ask("spara dune till senare").film?.name)
    }

    @Test fun theMissingHalfIsFilledIn() {
        fun f(first: Ask, t: String) = AssistDo.filled(first, ask(t), now).ask
        assertEquals(600_000L, (f(Ask.Timer(0, "ägg"), "tio minuter") as Ask.Timer).ms)
        assertEquals(600_000L, (f(Ask.Timer(0, "ägg"), "tio") as Ask.Timer).ms)
        assertEquals(at(7, 30, 2), (f(ask("väck mig imorgon").ask, "halv åtta") as Ask.Alarm).at)
        assertEquals("ägg", (f(Ask.Timer(0, "ägg"), "tio minuter") as Ask.Timer).label)
        assertEquals(at(20, 0), (f(Ask.Remind("tvätten", null), "klockan åtta") as Ask.Remind).at)
        assertEquals(at(20, 0), (f(Ask.Remind("tvätten", null), "åtta") as Ask.Remind).at)
        assertEquals(at(18, 50), (f(Ask.Remind("tvätten", null), "om en halvtimme") as Ask.Remind).at)
        // (something else altogether)
        assertTrue(f(Ask.Remind("tvätten", null), "släck ljuset") is Ask.Lights)
    }

    @Test fun notMeantForTheBox() {
        for (t in listOf("stäng inte av filmen", "släck inte", "don't turn it off")) assertTrue(t, ask(t).ask is Ask.Never)
        for (t in listOf("vad ska vi äta ikväll", "han sa att han kommer sen", "när kom interstellar", "jag älskar dig", "det där var ju barbie")) assertFalse(t, ask(t).let { it.ask is Ask.Play || it.ask is Ask.Lights || it.ask is Ask.Standby || it.ask is Ask.Timer || it.ask is Ask.Opinion })
        assertEquals(Ask.WhatSaid, ask("vad sa han").ask); assertEquals(Ask.Media(Ask.Press.Play), ask("fortsätt spela").ask)
    }

    /** What is said after something else is about that. */
    private fun then(vararg t: String): Follow.Next? { var last = ask(t[0]); var n: Follow.Next? = null; for (x in t.drop(1)) { n = Follow.of(last, ask(x), now, ::ask); last = n?.m ?: ask(x) }; return n }

    @Test fun aTalkGoesOn() {
        assertTrue(Sentence.room("i hallen").let { r -> (then("släck i köket", "och i hallen då")!!.m.ask as Ask.Lights).let { it.where == r && it.on == false } })
        then("tio minuter för pastan", "nej jag menade tolv")!!.let { n -> assertEquals(720_000L, (n.m.ask as Ask.Timer).ms); assertEquals("pastan", (n.m.ask as Ask.Timer).label); assertTrue(n.instead) }
        then("väck mig klockan sju", "nej halv åtta")!!.let { assertEquals(at(7, 30, 2), (it.m.ask as Ask.Alarm).at); assertTrue(it.instead) }
        assertEquals(LocalDate.of(2027, 1, 2), (then("hur blir vädret idag", "och imorgon")!!.m.ask as Ask.Weather).day)
        assertEquals("Dune", then("spela interstellar", "nej dune")!!.m.film?.name)
        // (whole by itself: what it says)
        assertNull(then("släck i köket", "vad är klockan"))
        // offered a film
        val offer = Ask.Suggest("", setOf("tt1"))
        fun said(t: String) = AssistDo.filled(offer, ask(t), now, ::ask).ask
        assertEquals(Ask.Yes, said("ja")); assertEquals(offer, said("nej en annan")); assertEquals(Ask.Never, said("nej tack")); assertTrue(said("jag vill se dune") is Ask.Play)
    }

    @Test fun whichTimer() {
        assertEquals("pasta", (ask("stoppa timern för pasta").ask as Ask.TimerStop).label)
        assertEquals("#2", (AssistDo.filled(Ask.TimerStop(null, false), ask("den andra"), now, ::ask).ask as Ask.TimerStop).label)
        assertEquals(LocalDate.of(2027, 1, 2), (ask("väck mig inte imorgon").ask as Ask.TimerStop).day)
        assertEquals(150_000L, (ask("timer på två och en halv minut").ask as Ask.Timer).ms)
        ask("tio minuter för pastan och fem för såsen").let { assertEquals(600_000L, (it.ask as Ask.Timer).ms); assertEquals(300_000L, (it.then!!.ask as Ask.Timer).ms) }
        // every other day, and one day left out
        val t = AssistTimers.One(1, AssistTimers.Kind.Alarm, null, at(7, 0, 2).toInstant().toEpochMilli(), 0, true, (1..7).toSet(), out = setOf(LocalDate.of(2027, 1, 3).toEpochDay()), atEnd = false)
        assertEquals(listOf(t), AssistTimers.read(AssistTimers.write(listOf(t))))
    }

    @Test fun farAway() {
        assertEquals(ZoneId.of("Asia/Tokyo"), Places.zone("tokyo")); assertTrue(ask("vad är klockan i tokyo").ask is Ask.ClockIn)
        assertEquals(LocalDate.of(2027, 6, 25), Feasts.of("midsommar", LocalDate.of(2027, 1, 1))); assertEquals(LocalDate.of(2027, 3, 27), Feasts.of("påsk", LocalDate.of(2027, 1, 1)))
        assertEquals("paris", (ask("hur blir vädret i paris imorgon").ask as Ask.Weather).place)
    }

    @Test fun howItIsSaid() {
        assertEquals("tio minuter", AssistWords.length(600_000, true)); assertEquals("10:00", AssistWords.left(600_000))
        assertEquals("Ren".length, 3)
        assertEquals("halv åtta", AssistWords.clockSaid(at(7, 30), true)); assertEquals("imorgon", AssistWords.day(LocalDate.of(2027, 1, 2), now.toLocalDate(), true))
        assertTrue(AssistWords.done("ägg", true).startsWith("Äggen"))
    }

    @Test fun aCalendarAsOutlookGivesIt() {
        val ics = """BEGIN:VCALENDAR
BEGIN:VEVENT
UID:a
SUMMARY:Planeringsm
 öte\, rum 4
DTSTART;TZID=W. Europe Standard Time:20270104T090000
DTEND;TZID=W. Europe Standard Time:20270104T093000
RRULE:FREQ=WEEKLY;BYDAY=MO,WE;COUNT=5
EXDATE;TZID=W. Europe Standard Time:20270106T090000
END:VEVENT
BEGIN:VEVENT
UID:a
RECURRENCE-ID;TZID=W. Europe Standard Time:20270111T090000
SUMMARY:Planeringsmöte, flyttat
DTSTART;TZID=W. Europe Standard Time:20270111T140000
DTEND;TZID=W. Europe Standard Time:20270111T143000
END:VEVENT
BEGIN:VEVENT
UID:b
SUMMARY:Semester
DTSTART;VALUE=DATE:20270108
DTEND;VALUE=DATE:20270110
END:VEVENT
BEGIN:VEVENT
UID:c
SUMMARY:Tandläkare
DTSTART:20270105T083000Z
DTEND:20270105T090000Z
END:VEVENT
END:VCALENDAR""".replace("\n", "\r\n")
        val l = Ics.read(ics, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 15), zone).sortedBy { it.from.toEpochSecond() }
        assertEquals(listOf("Planeringsmöte, rum 4", "Tandläkare", "Semester", "Planeringsmöte, flyttat", "Planeringsmöte, rum 4"), l.map { it.title })
        assertEquals(at(9, 0, 4).toInstant(), l[0].from.toInstant()); assertEquals(at(9, 30, 5).toInstant(), l[1].from.toInstant()); assertEquals(at(14, 0, 11).toInstant(), l[3].from.toInstant())
        assertTrue(l[2].day)
        assertTrue(Ics.read("no calendar at all", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 15), zone).isEmpty())
    }

    @Test fun aZoneTheBoxHasNoNameFor() {
        fun zone(id: String, body: String, at: String) = "BEGIN:VCALENDAR\r\nBEGIN:VTIMEZONE\r\nTZID:$id\r\n$body\r\nEND:VTIMEZONE\r\nBEGIN:VEVENT\r\nUID:z\r\nSUMMARY:Samtal\r\nDTSTART;TZID=$id:$at\r\nEND:VEVENT\r\nEND:VCALENDAR"
        fun hour(t: String) = Ics.read(t, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 8, 1), this.zone).single().from.hour
        assertEquals(9, hour(zone("Far East Office", "BEGIN:STANDARD\r\nDTSTART:16010101T000000\r\nTZOFFSETFROM:+0800\r\nTZOFFSETTO:+0800\r\nEND:STANDARD", "20270105T160000")))
        val east = "BEGIN:STANDARD\r\nDTSTART:16010101T020000\r\nTZOFFSETFROM:-0400\r\nTZOFFSETTO:-0500\r\nRRULE:FREQ=YEARLY;BYDAY=1SU;BYMONTH=11\r\nEND:STANDARD\r\nBEGIN:DAYLIGHT\r\nDTSTART:16010101T020000\r\nTZOFFSETFROM:-0500\r\nTZOFFSETTO:-0400\r\nRRULE:FREQ=YEARLY;BYDAY=2SU;BYMONTH=3\r\nEND:DAYLIGHT"
        // (the winter's hour and the summer's: both six from here)
        assertEquals(16, hour(zone("Customized Time Zone", east, "20270105T100000"))); assertEquals(16, hour(zone("Customized Time Zone", east, "20270706T100000")))
    }

    @Test fun whatIsACalendarsOwnLink() {
        assertEquals("https://outlook.office365.com/owa/calendar/abc/calendar.ics", Calendars.clean("https://outlook.office365.com/owa/calendar/abc/calendar.html"))
        assertEquals("https://p01-caldav.icloud.com/published/2/abc", Calendars.clean(" webcal://p01-caldav.icloud.com/published/2/abc "))
        assertTrue(Calendars.looksLike("webcal://example.com/a")); assertTrue(Calendars.looksLike("https://example.com/my.ics")); assertTrue(Calendars.looksLike("https://calendar.google.com/calendar/ical/x/private-y/basic.ics"))
        assertFalse(Calendars.looksLike("https://youtu.be/aaaaaaaaaaa")); assertFalse(Calendars.looksLike("interstellar"))
    }

    @Test fun timersOutliveARestart() {
        val l = listOf(AssistTimers.One(3, AssistTimers.Kind.Timer, "ägg", 2_000, 1_000, true), AssistTimers.One(4, AssistTimers.Kind.Alarm, null, 9_000, 1_000, false))
        assertEquals(l, AssistTimers.read(AssistTimers.write(l))); assertEquals(emptyList<AssistTimers.One>(), AssistTimers.read("{broken"))
        assertEquals(0.5f, l[0].share(1_500), 0f); assertEquals(0f, l[0].share(5_000), 0f)
    }

    @Test fun oneSpeaksAndStops() {
        val e = Ending(); val r = java.util.Random(4)
        fun tenth(loud: Float) = FloatArray(1600) { (r.nextGaussian() * loud).toFloat() }
        repeat(6) { e.step(tenth(0.003f), 0, 1600) }; assertFalse(e.began)
        repeat(12) { e.step(tenth(0.12f), 0, 1600) }; assertTrue(e.began); assertFalse(e.over)
        repeat(4) { e.step(tenth(0.003f), 0, 1600) }; assertFalse(e.over)
        repeat(4) { e.step(tenth(0.003f), 0, 1600) }; assertTrue(e.over)
        val none = Ending(); repeat(50) { none.step(tenth(0.003f), 0, 1600) }; assertTrue(none.over); assertFalse(none.began)
    }

    @Test fun theModelsOwnTongue() {
        val lm = SpeechLm(listOf("sätt på interstellar", "sätt en timer på tio minuter", "set a timer for ten minutes"))
        assertTrue(lm.score("sätt p", 'å') > lm.score("sätt p", 'o'))
    }
}
