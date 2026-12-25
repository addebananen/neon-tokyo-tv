package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Episodes told by their titles, and the next one after each (gap critic, 25 Dec). Made-up names. */
class YtSeriesTest {
    private fun v(id: String, title: String, channel: String = "UCharbour") =
        YtVideo(id, title, "", "Harbour TV", channel, null, 600_000, null, 0, false, false, false, YtVideo.Kind.Video, null, -1, null)

    private fun kin(a: String, b: String) = YtSeries.kin(YtSeries.of(a)!!, YtSeries.of(b)!!)

    @Test
    fun titlesThatCountAreEpisodes() {
        assertEquals(20_005, YtSeries.of("Harbour Days S02E05 The Ferry")!!.order)
        assertEquals(20_005, YtSeries.of("Harbour Days Season 2 Episode 5")!!.order)
        assertEquals(20_005, YtSeries.of("Harbour Days Season 2 | Episode 5: The Ferry")!!.order)
        assertEquals(5, YtSeries.of("Harbour Days Ep. 5 - The Ferry")!!.number)
        assertEquals(12, YtSeries.of("The Ferry: Harbour Days #12")!!.number)
        assertEquals(3, YtSeries.of("Building a boat (3/8)")!!.number)
        assertEquals(2, YtSeries.of("Building a boat, part2")!!.number)
        assertNull(YtSeries.of("Ten ferries of 1984"))
        assertNull(YtSeries.of("Mira Vale - Paper Lanterns (Official Video)"))
        assertNull(YtSeries.of("A part of the harbour"))
    }

    @Test
    fun episodesOfOneShowAreKin() {
        assertTrue(kin("Harbour Days Ep. 5 - The Ferry", "Harbour Days Ep. 6 - The Lighthouse"))
        assertTrue(kin("The Ferry | Harbour Days Episode 5", "The Lighthouse | Harbour Days Ep 6"))
        assertTrue(kin("The Ferry | Harbour Days | Episode 5", "The Lighthouse | Harbour Days | Episode 6"))
        assertTrue(kin("Episode 5: The Ferry | Harbour Days", "Episode 6: The Lighthouse | Harbour Days"))
        assertTrue(kin("The Ferry: Harbour Days #5", "The Lighthouse: Harbour Days #6"))
        assertFalse(kin("Harbour Days Ep. 5", "Kitchen Days Ep. 6"))
        assertFalse(kin("Harbour Days Part 5", "Harbour Days Episode 6"))
        assertFalse(kin("Episode 5: The Ferry", "Episode 6: The Lighthouse"))
    }

    @Test
    fun theNextEpisodeComesNextWhateverWayTheRowRuns() {
        val five = v("5", "Harbour Days Ep. 5 - The Ferry")
        val row = listOf(v("8", "Harbour Days Ep. 8 - Fog"), v("x", "A word about our channel"), v("7", "Harbour Days Ep. 7 - Nets"), v("6", "Harbour Days Ep. 6 - The Lighthouse"), five, v("4", "Harbour Days Ep. 4 - Rope"))
        assertEquals(listOf("6", "7", "8"), YtSeries.after(five, row).map { it.id })
        assertEquals(emptyList<String>(), YtSeries.after(v("8", "Harbour Days Ep. 8 - Fog"), row).map { it.id })
        // Another channel's episode six is not this one's
        assertEquals(emptyList<String>(), YtSeries.after(five, listOf(v("o", "Harbour Days Ep. 6", channel = "UCother"))).map { it.id })
        // Far ahead is no next
        assertEquals(emptyList<String>(), YtSeries.after(five, listOf(v("20", "Harbour Days Ep. 20"))).map { it.id })
        // One season ends and the next begins
        assertEquals(listOf("s3"), YtSeries.after(v("s2", "Harbour Days S02E10"), listOf(v("s1", "Harbour Days S01E11"), v("s3", "Harbour Days S03E01"))).map { it.id })
        // In a playlist the numbers alone tell
        assertEquals(listOf("b"), YtSeries.after(v("a", "Lesson 1 - Knots"), listOf(v("b", "Lesson 2 - Sails")), oneList = true).map { it.id })
    }

    @Test
    fun theChannelIsAskedForTheNextOne() {
        assertEquals("Harbour Days episode 6", YtSeries.query("Harbour Days Ep. 5 - The Ferry"))
        assertEquals("Harbour Days S2 E6", YtSeries.query("Harbour Days S02E05 The Ferry"))
        assertEquals("Harbour Days 13", YtSeries.query("The Ferry: Harbour Days #12"))
        assertNull(YtSeries.query("A day at the harbour"))
        // a season's last: the first of the season after
        assertEquals("Harbour Days S3 E1", YtSeries.seasonQuery("Harbour Days S02E05 The Ferry"))
        assertNull(YtSeries.seasonQuery("Harbour Days Ep. 5 - The Ferry"))
        assertNotNull(YtSeries.query("Episode 5: The Ferry | Harbour Days"))
        assertEquals("Next part", YtSeries.nextWord("Building a boat, part 3"))
        assertEquals("Next episode", YtSeries.nextWord("Harbour Days #13"))
    }

    @Test
    fun aNumberAloneIsNoHashtag() {
        assertEquals("The Ferry: Harbour Days #2", osTitle("The Ferry: Harbour Days #2"))
        assertEquals("The Ferry: Harbour Days #2", osTitle("The Ferry: Harbour Days #2 #harbour #ferry2go"))
        assertEquals("Fog over the pier", osTitle("Fog over the pier #4k #2morrow"))
    }

    @Test
    fun theFirstOfTheShowIsFoundFromAnyOfIt() {
        assertTrue(YtSeries.hasFirst("Harbour Days Ep. 5 - The Ferry"))
        assertTrue(YtSeries.hasFirst("Harbour Days S02E01"))
        assertFalse(YtSeries.hasFirst("Harbour Days Ep. 1 - Rope"))
        assertFalse(YtSeries.hasFirst("A day at the harbour"))
        assertEquals("Harbour Days episode 1", YtSeries.firstQuery("Harbour Days Ep. 5 - The Ferry"))
        assertEquals("Harbour Days S1 E1", YtSeries.firstQuery("Harbour Days S02E05 The Ferry"))
        assertEquals("Harbour Days 1", YtSeries.firstQuery("The Ferry: Harbour Days #12"))
        assertNull(YtSeries.firstQuery("Harbour Days Ep. 1 - Rope"))
        val five = v("5", "Harbour Days Ep. 5 - The Ferry")
        val row = listOf(v("6", "Harbour Days Ep. 6 - The Lighthouse"), v("2", "Harbour Days Ep. 2 - Tide"), v("o", "Kitchen Days Ep. 1"), v("1", "Harbour Days Ep. 1 - Rope"), five)
        assertEquals("1", YtSeries.first(five, row)?.id)
        // The second is not the first, and another channel's first is not this one's
        assertNull(YtSeries.first(five, row.filter { it.id != "1" }))
        assertNull(YtSeries.first(five, listOf(v("1", "Harbour Days Ep. 1 - Rope", channel = "UCother"))))
        assertEquals("Start from the first episode", YtSeries.firstWord("Harbour Days Ep. 5"))
        assertEquals("Start from the first part", YtSeries.firstWord("Building a boat, part 3"))
    }

    /** The numbers a channel's search left out are asked for one by one; when most are missing they were no run. */
    @Test
    fun theNumbersLeftOutAreKnown() {
        fun e(vararg n: Int) = n.map { YtSeries.of("Harbour Days S1 E$it")!! }
        assertEquals(listOf(1 to 3, 1 to 5), YtSeries.gaps(e(1, 2, 4, 6)))
        assertTrue(YtSeries.gaps(e(1, 2, 3)).isEmpty())
        assertTrue(YtSeries.gaps(e(1, 9, 20)).isEmpty())
    }

    @Test
    fun aNameKeepsItsOwnBrackets() {
        assertEquals("Kept Lights (Part of the Bay)", YtSeries.name(listOf("Kept Lights (Part of the Bay) - Episode 4")))
        assertEquals("New episode", YtSeries.newWord("Harbour Days Ep. 5"))
    }
}
