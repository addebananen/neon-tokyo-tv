package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

/** Where one song goes over into another: over each other, the silence between them cut, or let through as it is. */
class SongJoinTest {
    private val rate = 8_000
    private val format = SongJoin.Format(rate, 1, true)

    /** A TV that takes half a second ahead of what it has played. */
    private inner class Tv : SongJoin.Out {
        val heard = ArrayList<Short>()
        val said = ArrayList<String>()
        val turns = ArrayList<Pair<Int, Long>>()
        val configs = ArrayList<Any>()
        var played = 0
        private var due = false
        var most = rate / 2
        override fun sound(pcm: ByteBuffer, timeUs: Long): Boolean {
            if (due) { turns += heard.size to timeUs; due = false }
            while (pcm.remaining() >= 2) { if (heard.size - played >= most) return false; heard += pcm.order(ByteOrder.nativeOrder()).short }
            return true
        }
        override fun config(what: Any) { configs += what }
        override fun turn() { due = true }
        override fun aheadUs() = (heard.size - played) * 1_000_000L / rate
        override fun say(text: String) { said += text }
        fun loud(from: Double, to: Double) = heard.subList((from * rate).toInt(), (to * rate).toInt()).maxOf { abs(it.toInt()) }
    }

    private fun tone(seconds: Double, level: Int, step: Double = 0.3) = ShortArray((seconds * rate).toInt()) { (sin(it * step) * level).toInt().toShort() }
    private fun still(seconds: Double) = ShortArray((seconds * rate).toInt())

    /** [a] then [b] played as the player does, twenty times as fast as they are heard; [late]: seconds [b] is behind. */
    private fun play(join: SongJoin, tv: Tv, a: ShortArray, b: ShortArray, late: Double = 0.0, next: SongJoin.Format? = null) {
        var i = 0
        val piece = rate / 50
        val all = a + b
        var wait = (late * 100).toInt()
        var pcm: ByteBuffer? = null
        var rounds = 0
        while (rounds++ < 200_000) {
            tv.played = minOf(tv.heard.size, tv.played + rate / 100)
            join.pump()
            repeat(20) {
                if (i == a.size && pcm == null && wait > 0) return@repeat
                if (pcm == null && i < all.size) {
                    if (i == a.size) { join.turn(); next?.let { join.config("next", it) } }
                    val n = minOf(piece, (if (i < a.size) a.size else all.size) - i)
                    pcm = ByteBuffer.allocate(n * 2).order(ByteOrder.nativeOrder()).also { p -> repeat(n) { k -> p.putShort(all[i + k]) }; p.flip() }
                }
                val p = pcm ?: return@repeat
                val at = (if (i < a.size) i else i - a.size + 1_000_000) * 1_000_000L / rate
                val taken = if (join.empty && !join.gathers) tv.sound(p, at) else join.take(p, at)
                if (taken) { i += minOf(piece, (if (i < a.size) a.size else all.size) - i); pcm = null }
            }
            if (i == a.size && wait > 0) wait--
            if (i >= all.size && pcm == null) { join.end(); if (join.empty) return }
        }
        throw AssertionError("never done: $i of ${all.size}, ${tv.said}")
    }

    private fun joined(fadeMs: Long, a: ShortArray, b: ShortArray, late: Double = 0.0, next: SongJoin.Format? = null): Tv {
        val tv = Tv()
        val join = SongJoin(tv)
        join.format = format
        join.want = SongJoin.Want(fadeMs)
        play(join, tv, a, b, late, next)
        return tv
    }

    @Test fun twoSongsAreHeardAtOnce() {
        val tv = joined(3_000, tone(15.0, 9_000), tone(20.0, 9_000, 0.37))
        // (three seconds shorter than the two, no hole and nothing louder than both)
        assertEquals(32.0, tv.heard.size / rate.toDouble(), 0.01)
        assertTrue(tv.loud(13.0, 14.0) in 9_100..18_000)
        for (s in 1..30) assertTrue("second $s", tv.loud(s.toDouble(), s + 0.5) > 6_000)
        // the next one's time begins where it is first heard
        assertEquals(12.0, tv.turns.single().first / rate.toDouble(), 0.01)
        assertEquals(1_000_000 * 1_000_000L / rate, tv.turns.single().second)
        assertTrue(tv.said.single().startsWith("join: 3.0 s over each other"))
    }

    @Test fun theSilenceBetweenThemIsCut() {
        val tv = joined(0, tone(12.0, 9_000) + still(4.0), still(2.0) + tone(15.0, 9_000))
        assertEquals(12.0 + 0.7 + 15.0, tv.heard.size / rate.toDouble(), 0.03)
        assertTrue(tv.loud(12.05, 12.6) < 100)
        // (and the time of the next is moved past what was cut of it)
        assertEquals((1_000_000 + 1.9 * rate).toLong() * 1_000_000L / rate, tv.turns.single().second)
        // laid over each other the silence is gone with it
        assertEquals(12.0 + 15.0 - 3.0, joined(3_000, tone(12.0, 9_000) + still(4.0), still(2.0) + tone(15.0, 9_000)).heard.size / rate.toDouble(), 0.03)
    }

    @Test fun aSongThatEndsOnTheNoteStillGetsItsBreath() {
        // (all the silence is the next one's: seven tenths of it are left, not one)
        val tv = joined(0, tone(12.0, 9_000), still(3.0) + tone(15.0, 9_000))
        assertEquals(12.0 + 0.7 + 15.0, tv.heard.size / rate.toDouble(), 0.03)
        assertTrue(tv.loud(12.05, 12.6) < 100)
    }

    @Test fun aShortBreathIsLeftAsItIs() {
        val a = tone(12.0, 9_000) + still(0.3)
        val b = still(0.2) + tone(15.0, 9_000)
        val tv = joined(0, a, b)
        assertEquals((a + b).toList(), tv.heard.toList())
    }

    @Test fun oneThatComesLateIsStillJoined() {
        // (its network took nine seconds: what is left of the song before is what they share)
        val tv = joined(6_000, tone(12.0, 9_000), tone(20.0, 9_000, 0.37), late = 9.0)
        assertTrue(tv.said.toString(), tv.said.single().contains("over each other"))
        assertTrue(tv.heard.size / rate.toDouble() in 28.0..31.6)
        // and one far too late follows on, nothing lost
        val gone = joined(6_000, tone(12.0, 9_000), tone(20.0, 9_000, 0.37), late = 14.0)
        assertEquals(32.0, gone.heard.size / rate.toDouble(), 0.01)
    }

    @Test fun anotherKindOfSoundGoesDownAndUp() {
        val tv = joined(4_000, tone(12.0, 9_000), tone(20.0, 9_000), next = SongJoin.Format(4_000, 1, true))
        assertEquals(listOf<Any>("next"), tv.configs)
        assertEquals(32.0, tv.heard.size / rate.toDouble(), 0.01)
        assertTrue(tv.loud(11.8, 11.98) < 2_000)
        // and one that can't be worked on goes through untouched
        val plain = joined(4_000, tone(12.0, 9_000), tone(20.0, 9_000), next = SongJoin.Format(rate, 1, false))
        assertEquals((tone(12.0, 9_000) + tone(20.0, 9_000)).toList(), plain.heard.toList())
    }

    /** [seconds] of a tone that goes down evenly to nothing (sixty decibels) over its last [out]. */
    private fun fading(seconds: Double, out: Double, level: Int) = tone(seconds, level).also { a ->
        val n = (out * rate).toInt()
        for (i in 0 until n) a[a.size - n + i] = (a[a.size - n + i] * Math.pow(10.0, -3.0 * i / n)).toInt().toShort()
    }

    @Test fun oneThatFadesByItselfIsNotFadedOnceMore() {
        val a = fading(16.0, 8.0, 12_000)
        val b = tone(20.0, 9_000, 0.37)
        val tv = joined(3_000, a, b)
        assertTrue(tv.said.toString(), tv.said.single().startsWith("join: it fades by itself"))
        // the next comes in as it was made, at once at its own level, and the first is as it was until then
        val turn = tv.turns.single().first
        assertTrue("turn at ${turn / rate.toDouble()}", turn / rate.toDouble() in 9.5..11.0)
        assertEquals(a.toList().subList(0, turn), tv.heard.subList(0, turn).toList())
        assertTrue(tv.heard.subList(turn, turn + rate / 10).maxOf { abs(it.toInt()) } >= 8_900)
        assertEquals(turn + b.size, tv.heard.size)
        // six seconds of it at the most, however long it takes to go
        val slow = joined(3_000, fading(30.0, 24.0, 12_000), b)
        assertTrue(slow.said.toString(), slow.said.single().contains("the next over its last 6.0 s"))
    }

    @Test fun withTheFadeOffOnlyWhatIsNextToNothingIsPassedOver() {
        val a = fading(16.0, 12.0, 12_000)
        val tv = joined(0, a, tone(15.0, 9_000))
        val turn = tv.turns.single().first
        // (what is under the next song's first note is less than a fiftieth of the song's own level)
        assertTrue(tv.said.toString(), tv.said.single().startsWith("join: it fades by itself"))
        assertTrue(a.toList().subList(turn, a.size).maxOf { abs(it.toInt()) } < 12_000 / 50)
        // and a song that ends on a chord that rings for a second is heard to its end
        val rings = joined(0, fading(12.0, 1.0, 12_000), tone(15.0, 9_000))
        assertEquals(rings.said.toString(), 12.0 + 15.0, rings.heard.size / rate.toDouble(), 0.01)
    }

    @Test fun withNothingAskedForItAllGoesStraightThrough() {
        val tv = Tv()
        val join = SongJoin(tv)
        join.format = format
        val a = tone(5.0, 9_000)
        play(join, tv, a, a)
        assertEquals((a + a).toList(), tv.heard.toList())
        assertFalse(join.gathers)
        // a flush in the middle leaves nothing behind
        join.want = SongJoin.Want(3_000)
        join.take(ByteBuffer.allocate(320), 0L)
        join.clear()
        assertTrue(join.empty)
    }
}
