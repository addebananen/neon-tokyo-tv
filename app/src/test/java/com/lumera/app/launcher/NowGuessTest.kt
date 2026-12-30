package com.lumera.app.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NowGuessTest {
    private val song = Track(
        "Midnight Expressway", "Neon Tokyo FM", "app.music", playing = true, duration = 200_000L, position = 60_000L, positionAt = 1_000L,
        extras = listOf(TrackExtra("LIKE", "Like"), TrackExtra("RADIO", "Start radio")),
        queue = listOf(QueueEntry(7, "Neon Rain", "Erika"), QueueEntry(8, "Last Train"))
    )

    @Test
    fun `a pause stands still at once and lasts until the app has paused`() {
        val g = NowGuess.play(song, playing = false, now = 11_000L)
        val shown = g.show(song)
        assertFalse(shown.playing)
        assertEquals(70_000L, shown.positionNow(99_000L))
        assertFalse(g.over(song))
        assertTrue(g.over(song.copy(playing = false)))
    }

    @Test
    fun `the next song shows from the queue until another title plays`() {
        val g = NowGuess.skip(song, null, 11_000L)!!
        val shown = g.show(song)
        assertEquals("Neon Rain", shown.title)
        assertEquals("Erika", shown.artist)
        assertEquals("Last Train", shown.upNext)
        assertEquals(0L, shown.positionNow(11_000L))
        assertFalse(g.over(song.copy(playing = false)))
        assertTrue(g.over(song.copy(title = "Neon Rain")))
        assertEquals("Last Train", NowGuess.skip(song, 8L, 0L)!!.show(song).title)
        assertNull(NowGuess.skip(song.copy(queue = emptyList()), null, 0L))
    }

    @Test
    fun `two quick presses build on each other while the app is still at the first`() {
        val one = NowGuess.skip(song, null, 11_000L)!!.after(null, song)
        val two = NowGuess.skip(one.show(song), null, 11_200L)!!.after(one, song)
        assertFalse(two.over(song))
        assertEquals("Last Train", two.show(song).title)
        // the app is at the first of the two: still on its way
        assertFalse(two.over(song.copy(title = "Neon Rain")))
        assertTrue(two.over(song.copy(title = "Last Train")))
        // paused and played again before the app had paused
        val pause = NowGuess.play(song, false, 11_000L).after(null, song)
        val play = NowGuess.play(pause.show(song), true, 11_100L).after(pause, song)
        assertFalse(play.over(song))
        assertTrue(play.show(song).playing)
        assertFalse(play.over(song.copy(playing = false)))
        assertTrue(play.show(song.copy(playing = false)).playing)
        assertTrue(play.over(song))
    }

    @Test
    fun `a step on the time line holds until the app tells of a place near it`() {
        val g = NowGuess.seek(song, 80_000L, 11_000L)
        assertEquals(80_000L, g.show(song).positionNow(11_000L))
        assertFalse(g.over(song))
        assertTrue(g.over(song.copy(position = 80_200L, positionAt = 11_300L)))
    }

    @Test
    fun `a like turns at once and a button that is no switch doesn't`() {
        val g = NowGuess.turn(song, "LIKE")!!
        assertTrue(g.show(song).extras[0].on)
        assertFalse(g.over(song))
        assertTrue(g.over(song.copy(extras = listOf(TrackExtra("LIKE", "Unlike", on = true)))))
        assertNull(NowGuess.turn(song, "RADIO"))
    }

    @Test
    fun `an app's button says by its name that it is on`() {
        assertTrue(TrackExtra.says("Unlike"))
        assertTrue(TrackExtra.says("Remove from library"))
        assertFalse(TrackExtra.says("Like"))
        assertFalse(TrackExtra.says("Dislike"))
        assertFalse(TrackExtra.says("Shuffle"))
    }
}
