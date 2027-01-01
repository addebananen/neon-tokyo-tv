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
        listOf("Hades II", "Mario Kart 8 Deluxe", "Forza Horizon 5").map { Thing(it, it) }, listOf("YouTube", "Spotify", "Steam Link").map { Thing(it, it) }, listOf("Alva", "Noel")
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

    @Test fun whatOneThoughtOfIt() {
        fun v(t: String) = (ask(t).ask as? Ask.Opinion)?.verdict
        assertEquals(Verdict.Love, v("jag älskade interstellar")); assertEquals(Verdict.NotForMe, v("filmen var inte bra")); assertEquals(Verdict.NotForMe, v("that movie was boring"))
        assertEquals(mapOf("Horror" to -1), Verdicts.kinds("den var för läskig")); assertEquals(mapOf("Comedy" to 1), Verdicts.kinds("den var så rolig"))
        assertEquals(1f, AssistTaste.lean(emptyMap(), listOf("Horror")), 0f)
        assertEquals(0.7f, AssistTaste.lean(mapOf("Horror" to -0.3f), listOf("Horror", "Drama")), 0.001f)
        assertEquals(0.5f, AssistTaste.lean(mapOf("Horror" to -0.9f), listOf("Horror")), 0.001f)
    }

    @Test fun theMissingHalfIsFilledIn() {
        fun f(first: Ask, t: String) = AssistDo.filled(first, ask(t), now).ask
        assertEquals(600_000L, (f(Ask.Timer(0, "ägg"), "tio minuter") as Ask.Timer).ms)
        assertEquals("ägg", (f(Ask.Timer(0, "ägg"), "tio minuter") as Ask.Timer).label)
        assertEquals(at(20, 0), (f(Ask.Remind("tvätten", null), "klockan åtta") as Ask.Remind).at)
        assertEquals(at(20, 0), (f(Ask.Remind("tvätten", null), "åtta") as Ask.Remind).at)
        assertEquals(at(18, 50), (f(Ask.Remind("tvätten", null), "om en halvtimme") as Ask.Remind).at)
        // (something else altogether)
        assertTrue(f(Ask.Remind("tvätten", null), "släck ljuset") is Ask.Lights)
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
