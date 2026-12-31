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
}
