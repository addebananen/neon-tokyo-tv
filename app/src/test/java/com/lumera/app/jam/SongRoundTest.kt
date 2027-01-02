package com.lumera.app.jam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The roots under the record: where the song is in its round, before the ear has said so. */
class SongRoundTest {
    private val loop = listOf(0 to 0, 9 to 1, 5 to 0, 7 to 0) // C Am F G

    private fun played(chords: Int, secs: Double = 2.0, jitter: (Int) -> Double = { 0.0 }) = SongRound().apply {
        for (i in 0 until chords) { val (r, q) = loop[i % 4]; heard(r, q, i * secs + jitter(i)) }
    }

    @Test fun `no guess before the round has gone twice`() {
        val h = played(7).at(13.0)!!
        assertEquals(5, h.now.root)
        assertNull(h.next)
    }

    @Test fun `the next chord and when it comes`() {
        val h = played(8).at(15.0)!! // G since 14
        assertEquals(7, h.now.root)
        assertEquals(0, h.next!!.root)
        assertEquals(16.0, h.nextAt!!, 0.01)
    }

    @Test fun `the change is made on its beat, not when the ear says it`() {
        val r = played(8)
        assertEquals(0, r.at(16.1)!!.now.root)
        assertEquals(9, r.at(16.1)!!.next!!.root)
        assertEquals(18.0, r.at(16.1)!!.nextAt!!, 0.01)
    }

    @Test fun `a song that stays is not led on`() {
        val h = played(8).at(18.5)!! // (C never came)
        assertEquals(7, h.now.root)
        assertNull(h.nextAt)
    }

    @Test fun `the ear's jitter is taken out`() {
        val off = doubleArrayOf(0.1, -0.15, 0.18, -0.1, -0.12, 0.16, -0.05, 0.14, 0.05, -0.18, 0.1, 0.0)
        val r = played(12, jitter = { off[it] })
        for (t in listOf(23.0, 24.5)) {
            val h = r.at(t)!!
            assertEquals(Math.ceil(t / 2) * 2, h.nextAt!!, 0.16)
        }
    }

    @Test fun `two chords and short ones`() {
        val r = SongRound()
        for (i in 0 until 8) r.heard(if (i % 2 == 0) 2 else 7, 0, i * 0.9)
        for (t in listOf(6.4, 7.3, 8.15)) assertNotNull(r.at(t)!!.next)
        assertEquals(2, r.at(7.3)!!.now.root)
    }

    @Test fun `the root lies where a hand finds it`() {
        val low = intArrayOf(28, 33)
        assertEquals(0 to 3, SongRound.place(7, low))
        assertEquals(1 to 3, SongRound.place(0, low))
        assertEquals(1 to 0, SongRound.place(9, low))
        assertEquals(0 to 0, SongRound.place(4, low))
        assertEquals(0 to 0, SongRound.place(2, intArrayOf(26, 33))) // drop D
    }

    @Test fun `the clock follows the music through a pause`() {
        val c = SongClock()
        for (i in 0..13) c.read(10 + i * 0.22, i * 0.22 - (if (i % 3 == 0) 0.0 else 0.08))
        assertEquals(3.0, c.now(13.0), 0.02)
        for (i in 0..13) c.read(20 + i * 0.22, 3.0 + i * 0.22)
        assertEquals(6.0, c.now(23.0), 0.02)
    }

    @Test fun `a chorus twice as quick is followed within two chords`() {
        val r = played(8, secs = 4.0)
        // (the same four chords, two seconds each from 32 on)
        for (i in 0 until 3) { val (root, q) = loop[i]; r.heard(root, q, 32.0 + i * 2) }
        val h = r.at(37.0)!!
        assertEquals(5, h.now.root)
        assertEquals(38.0, h.nextAt!!, 0.3)
        assertEquals(40.0, r.at(38.5)!!.nextAt!!, 0.4)
    }

    @Test fun `one chord misheard does not blind it`() {
        val r = played(9) // (C at 16)
        r.heard(2, 1, 18.0) // (a Dm where Am is)
        assertEquals(9, r.at(18.5)!!.now.root)
        assertEquals(5, r.at(19.5)!!.next!!.root)
        assertEquals(20.0, r.at(19.5)!!.nextAt!!, 0.1)
        r.heard(5, 0, 20.1)
        assertEquals(7, r.at(21.0)!!.next!!.root)
        assertEquals(22.0, r.at(21.0)!!.nextAt!!, 0.15)
    }

    @Test fun `a held chord is the same turn again`() {
        val r = played(8)
        val turn = r.at(15.0)!!.turn
        assertEquals(turn + 1, r.at(16.5)!!.turn)
        assertEquals(turn, r.at(18.0)!!.turn)
    }

    @Test fun `a change foretold and then heard is one turn`() {
        val r = played(8)
        val turn = r.at(16.5)!!.turn
        r.heard(0, 0, 16.15)
        assertEquals(turn, r.at(16.9)!!.turn)
    }

    @Test fun `what comes is known each at its time`() {
        val r = played(8)
        val h = r.at(15.0)!!
        val a = r.ahead(15.0, 15.0 + 10)
        assertEquals(h.now.root, a[0].step.root); assertEquals(h.turn, a[0].turn)
        assertEquals(h.next!!.root, a[1].step.root); assertEquals(h.nextAt!!, a[1].at, 1e-6)
        for (i in 1 until a.size) { assertEquals(2.0, a[i].at - a[i - 1].at, 0.1); assertEquals(a[i - 1].turn + 1, a[i].turn) }
        assertEquals(a[0].step.root, a[4].step.root)
        // (on the next chord's time the same ones, one further on)
        val b = r.ahead(a[1].at + 0.1, a[1].at + 6)
        assertEquals(a[1].turn, b[0].turn); assertEquals(a[2].at, b[1].at, 1e-6)
    }

    @Test fun `another part takes the round away`() {
        val r = played(8)
        for ((i, root) in listOf(2, 4, 11, 6, 1).withIndex()) r.heard(root, 1, 16.0 + i * 2)
        assertNull(r.at(25.0)!!.next)
        assertEquals(1, r.at(25.0)!!.now.root)
    }

    @Test fun `a song's round is taken up again from its second chord`() {
        val kept = played(10).kept()!!
        val r = SongRound()
        r.remember(kept)
        r.heard(5, 0, 1.0)
        assertNull(r.at(2.0)!!.next)
        r.heard(7, 0, 3.0)
        assertEquals(0, r.at(4.0)!!.next!!.root)
        assertEquals(5.0, r.at(4.0)!!.nextAt!!, 0.1)
    }

    @Test fun `the clock stands still in a pause and goes on from there`() {
        val c = SongClock()
        for (i in 0..13) c.read(10 + i * 0.22, i * 0.22)
        val stood = 13 * 0.22
        for (i in 14..40) { c.read(10 + i * 0.22, stood); assertEquals(stood, c.now(10 + i * 0.22), 0.6) }
        assertEquals(stood, c.now(19.0), 0.01)
        c.read(20.0, stood + 0.2)
        assertEquals(stood + 0.3, c.now(20.1), 0.02)
    }
}
