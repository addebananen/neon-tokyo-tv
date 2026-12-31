package com.lumera.app.youtube.ui

import com.lumera.app.youtube.YtVideo
import com.lumera.app.youtube.ui.RestLook.Companion.step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The look the music's screen has at rest: the way round them, and which covers hang on the wall. */
class RestLookTest {
    private fun song(n: Int, art: String = "https://lh3.googleusercontent.com/c$n=w544-h544") =
        YtVideo("s$n".padEnd(11, '0'), "Paper Lanterns $n", "Mira Vale", "Mira Vale", null, art, 240_000L, null, 0, false, false, false, YtVideo.Kind.Music, null, 0, null)
    private fun still(n: Int) = song(n, "https://i.ytimg.com/vi/s$n/hqdefault.jpg")

    @Test
    fun theLooksGoRound() {
        assertEquals(RestLook.Record, RestLook.Sleeve.step(1))
        assertEquals(RestLook.Artist, RestLook.Sleeve.step(-1))
        assertEquals(RestLook.Sleeve, RestLook.Artist.step(1))
        assertEquals(RestLook.Sleeve, RestLook.of("one from a newer version"))
        RestLook.entries.forEach { assertEquals(it, RestLook.of(it.key)) }
    }

    @Test
    fun theWallHangsEachCoverOnceTheLikedAndTheHeardInTurns() {
        val w = wallOf(listOf(song(1), song(2)), listOf(song(11), song(1), song(12)), listOf(song(2), song(30))) { null }
        assertEquals(listOf(1, 11, 2, 12, 30).map { song(it).thumb }, w)
    }

    @Test
    fun oneCoverAtTwoSizesHangsOnce() {
        val w = wallOf(listOf(song(1), song(2)), listOf(song(3, "https://lh3.googleusercontent.com/c1=w120-h120-l90-rj")), emptyList()) { null }
        assertEquals(2, w.size)
    }

    @Test
    fun aVideosStillHangsOnlyWhereThereAreFew() {
        assertTrue(wallOf(listOf(song(1), still(2)), emptyList(), emptyList()) { null }.any { "ytimg" in it })
        val many = wallOf((1..30).map { song(it) } + (31..60).map { still(it) }, emptyList(), emptyList()) { null }
        assertEquals(30, many.size)
        assertFalse(many.any { "ytimg" in it })
        // (its own sleeve, where that has been found)
        assertEquals(listOf("https://a/b.jpg"), wallOf(listOf(still(2)), emptyList(), emptyList()) { "https://a/b.jpg" })
        assertEquals(90, wallOf((1..200).map { song(it) }, emptyList(), emptyList()) { null }.size)
    }

    @Test
    fun aRecordIsTurnedOverBetweenTheTwoSongsNearestItsMiddle() {
        // ten minutes in all: the fourth song begins at 5:20, the third at 3:20
        val songs = listOf(100_000L, 100_000L, 120_000L, 90_000L, 100_000L, 90_000L)
        assertEquals(listOf(false, false, false, true, true, true), (1..6).map { DiscSide.of(songs, it)!!.b })
        assertEquals(0f, DiscSide.of(songs, 4)!!.from, 0.001f)
        assertEquals(1f, DiscSide.of(songs, 3)!!.to, 0.001f)
        assertEquals(1f, DiscSide.of(songs, 6)!!.to, 0.001f)
        // (lengths not known: by the songs alone; two or three songs have one side)
        assertEquals(listOf(false, false, true, true), (1..4).map { DiscSide.of(listOf(0L, 0L, 0L, 0L), it)!!.b })
        assertFalse(DiscSide.of(listOf(1L, 1L, 1L), 3)!!.b)
        assertEquals(null, DiscSide.of(songs, 0))
    }

    @Test
    fun theArmGoesInOverTheRecordAsItPlays() {
        val way = (0..10).map { armAngle(it / 10f) }
        assertEquals(way.sorted(), way)
        assertEquals(95f, way.first(), 1.5f)
        assertEquals(119.5f, way.last(), 1.5f)
    }
}
