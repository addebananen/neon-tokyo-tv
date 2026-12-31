package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** The music heard on the box: its lines, the evenings in it, and what is played at this hour (gap critic, 25 Dec). */
class MusicDiaryTest {
    private val zone = TimeZone.getTimeZone("Europe/Stockholm")
    private val min = 60_000L
    private val hour = 60 * min
    private fun at(year: Int, month: Int, day: Int, h: Int, m: Int = 0): Long = Calendar.getInstance(zone).apply { clear(); set(year, month - 1, day, h, m) }.timeInMillis
    private fun song(n: Int, artist: String = "Mira Vale") =
        YtVideo("s$n".padEnd(11, '0'), "Paper Lanterns $n", artist, artist, "UC$artist", "https://i.ytimg.com/vi/s$n/hqdefault.jpg", 4 * min, null, 0, false, false, false, YtVideo.Kind.Music, null, 0, null)
    private fun sitting(from: Long, songs: Int, first: Int = 0) = (0 until songs).map { MusicDiary.Play(song(first + it), from + it * 4 * min, 1) }

    @Test
    fun aLineComesBackAsItWas() {
        val p = MusicDiary.Play(song(1).copy(title = "Paper\tLanterns\n1"), 1_766_000_000_000L, 2)
        val back = MusicDiary.line(MusicDiary.line(p))!!
        assertEquals("Paper Lanterns 1", back.song.title)
        assertEquals(p.copy(song = p.song.copy(title = "Paper Lanterns 1")), back)
        // (cut off by a box that lost its power, or not one of its lines)
        assertNull(MusicDiary.line(MusicDiary.line(p).substringBeforeLast('\t')))
        assertNull(MusicDiary.line(""))
        assertNull(MusicDiary.line("x\t1\ts1\t0\t\t\tMira Vale\tPaper Lanterns"))
        val bare = MusicDiary.line(MusicDiary.line(p.copy(song = song(2).copy(channelId = null, thumb = null))))!!.song
        assertNull(bare.channelId)
        assertTrue(bare.thumb!!.contains(bare.id))
    }

    @Test
    fun aSongsLifeHereIsAWordWhenThereIsOne() {
        val now = at(2026, 12, 26, 21)
        val lately = sitting(now - 3 * hour, 40, first = 100)
        val old = sitting(at(2026, 9, 5, 20), 20) + sitting(at(2025, 3, 5, 20), 10, first = 50)
        val all = (old + lately).sortedBy { it.at }
        assertEquals("Last heard in September", MusicDiary.lifeOf(song(3).id, now, all, zone))
        assertEquals("Last heard in March 2025", MusicDiary.lifeOf(song(52).id, now, all, zone))
        assertEquals("New here", MusicDiary.lifeOf("nothingyet0", now, all, zone))
        assertNull(MusicDiary.lifeOf(song(105).id, now, all, zone))
        // (what plays now, counted already, is still new)
        assertEquals("New here", MusicDiary.lifeOf(song(77).id, now, all + MusicDiary.Play(song(77), now - 2 * min, 1), zone))
        // (a box heard only a few songs on says nothing of any)
        assertNull(MusicDiary.lifeOf("nothingyet0", now, lately, zone))
    }

    @Test
    fun aSongsStoryIsToldFromItsThirdTime() {
        val now = at(2026, 12, 26, 21)
        fun heard(vararg at: Long, weight: Int = 1) = at.map { MusicDiary.Play(song(1), it, weight) }
        val march = at(2026, 3, 5, 20)
        assertNull(MusicDiary.story(song(1).id, now, heard(march, now - 26 * hour), zone))
        assertEquals("Heard 3 times, last yesterday" to "First in March, you put it on", MusicDiary.story(song(1).id, now, heard(march, weight = 2) + heard(march + hour, now - 26 * hour), zone))
        // (what plays now is counted, and the last time is the one before it)
        assertEquals("Heard 3 times, last on Tuesday" to "First in March 2025, it came by itself", MusicDiary.story(song(1).id, now, heard(at(2025, 3, 5, 20), at(2026, 12, 22, 20), now - 2 * min), zone))
        assertEquals("Heard 3 times, last earlier today" to "First this week, it came by itself", MusicDiary.story(song(1).id, now, heard(now - 50 * hour, now - 30 * hour, now - 3 * hour), zone))
        assertEquals("Heard 3 times, last on 1 December", MusicDiary.story(song(1).id, now, heard(march, march + hour, at(2026, 12, 1, 20)), zone)?.first)
    }

    @Test
    fun aRecordsNotesCountItsSongsByIdOrByName() {
        val all = sitting(at(2026, 3, 11, 20), 3) + (1..2).flatMap { sitting(at(2026, 12, 11 + it, 20), 2) }
        // (the second under another id, by the same artist; the same name by another is another song)
        val page = listOf(song(0), song(1).copy(id = "otherupload"), song(2).copy(id = "elsewhere00", channel = "Ola Berg"), song(9))
        val now = at(2026, 12, 26, 21)
        val n = MusicDiary.notesOf(page, now, all, zone)!!
        assertEquals(listOf(3, 3, 0, 0), n.counts.toList())
        assertEquals("March", n.since)
        // (two heard as often: neither stands out)
        assertEquals(-1, n.most)
        assertEquals(1, MusicDiary.notesOf(page, now, all + MusicDiary.Play(song(1), now - hour, 1), zone)!!.most)
        // (no story under three plays, nor of what only a party or a sleeping room heard)
        assertNull(MusicDiary.notesOf(listOf(song(2)), now, all, zone))
        assertNull(MusicDiary.notesOf(page, now, all.map { it.copy(weight = 0) }, zone))
    }

    @Test
    fun anEveningIsASittingWithMusicEnough() {
        val fri = at(2026, 12, 11, 20)
        val sat = at(2026, 12, 12, 19)
        val sun = at(2026, 12, 13, 21)
        val plays = sitting(fri, 9) + sitting(sat, 5) + sitting(sun, 12, first = 20)
        val got = MusicDiary.evenings(plays, sun + 10 * hour)
        assertEquals(listOf(sun, fri), got.map { it.from })
        assertEquals(12, got.first().songs.size)
        // the one going on isn't there yet
        assertEquals(listOf(fri), MusicDiary.evenings(plays, sun + 48 * min).map { it.from })
        // a song heard over and over is one song
        assertTrue(MusicDiary.evenings((0 until 20).map { MusicDiary.Play(song(it % 3), fri + it * 4 * min, 1) }, sat).isEmpty())
        assertTrue(MusicDiary.evenings(emptyList(), sat).isEmpty())
        // (a party's songs, or what played to a sleeping room, are no evening of one's own)
        assertEquals(listOf(fri), MusicDiary.evenings(sitting(fri, 9) + sitting(sun, 12, first = 20).map { it.copy(weight = 0) }, sun + 10 * hour).map { it.from })
        assertEquals(1, MusicDiary.evenings(plays, sun + 10 * hour, max = 1).size)
        // (a year later the evening nearest that day is found again, one a week off is not)
        val year = 365 * 24 * hour
        assertEquals(fri, MusicDiary.yearAgo(plays, fri + year)?.from)
        assertEquals("A year ago tonight", MusicDiary.yearName(fri, fri + year + hour, zone))
        assertEquals("A year ago today", MusicDiary.yearName(fri, fri + year - 4 * hour, zone))
        assertEquals("A year ago this week", MusicDiary.yearName(fri, fri + year + 24 * hour, zone))
        assertEquals(null, MusicDiary.yearAgo(plays, fri + year + 8 * 24 * hour))
    }

    @Test
    fun anEveningHasAName() {
        val now = at(2026, 12, 14, 12)
        assertEquals("Friday evening", MusicDiary.nameOf(at(2026, 12, 11, 20), now, zone))
        assertEquals("Friday night", MusicDiary.nameOf(at(2026, 12, 12, 1), now, zone))
        assertEquals("Sunday morning", MusicDiary.nameOf(at(2026, 12, 13, 9), now, zone))
        assertEquals("Saturday 28 November", MusicDiary.nameOf(at(2026, 11, 28, 20), now, zone))
        assertEquals("Monday 30 November", MusicDiary.nameOf(at(2026, 12, 1, 2), now, zone))
        assertEquals("9 songs \u00B7 36 min", MusicDiary.factsOf(MusicDiary.Evening(1L, sitting(1L, 9).map { it.song })))
        assertEquals("30 songs \u00B7 2 h", MusicDiary.factsOf(MusicDiary.Evening(1L, sitting(1L, 30).map { it.song })))
    }

    @Test
    fun theHourIsTheSameKindOfDay() {
        val tue = at(2026, 12, 15, 7, 30)
        assertTrue(MusicDiary.near(at(2026, 12, 9, 8), tue, zone))
        assertFalse(MusicDiary.near(at(2026, 12, 9, 11), tue, zone))
        assertFalse(MusicDiary.near(at(2026, 12, 12, 8), tue, zone))
        // round midnight
        assertTrue(MusicDiary.near(at(2026, 12, 10, 0, 30), at(2026, 12, 14, 23, 30), zone))
        // Friday evening is the weekend's
        assertTrue(MusicDiary.near(at(2026, 12, 11, 20), at(2026, 12, 19, 21), zone))
    }

    @Test
    fun fewPlaysSayNothingOfAnHour() {
        val now = at(2026, 12, 15, 7, 30)
        fun mornings(n: Int, artist: String, weight: Int) = (0 until n).map { MusicDiary.Play(song(it, artist), at(2026, 12, 8 + it % 3, 7, it % 60), weight) }
        assertTrue(MusicDiary.hours(mornings(20, "Mira Vale", 1), now, zone) { it }.isEmpty())
        val h = MusicDiary.hours(mornings(20, "Mira Vale", 1) + mornings(15, "Ola Berg", 2), now, zone) { it }
        assertEquals(20.0, h.getValue("Mira Vale"), 0.01)
        assertEquals(30.0, h.getValue("Ola Berg"), 0.01)
        assertEquals("For the morning", MusicDiary.hourName(7))
        assertEquals("For the night", MusicDiary.hourName(2))
    }
}
