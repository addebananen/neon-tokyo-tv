package com.lumera.app.jam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** The record's bass taken out of it, and whose turn it is. */
class TheirBassTest {
    private val sr = 48_000

    /** [secs] of a sound through it, the bass out from [from] to [to]; one channel back. */
    private fun through(secs: Double, from: Double = 0.0, to: Double = 1e9, sound: (Double) -> Double): DoubleArray {
        val b = BassOut(sr, 2)
        val x = DoubleArray(2)
        return DoubleArray((secs * sr).toInt()) { i -> val t = i.toDouble() / sr; x[0] = sound(t); x[1] = x[0]; b.run(x, t >= from && t < to); x[0] }
    }
    private fun rms(a: DoubleArray, from: Double, to: Double): Double { var s = 0.0; val i0 = (from * sr).toInt(); val i1 = (to * sr).toInt(); for (i in i0 until i1) s += a[i] * a[i]; return sqrt(s / (i1 - i0)) }
    private fun db(a: Double, b: Double) = 20 * log10(a / b)
    private fun tone(hz: Double, a: Double = 0.3) = { t: Double -> a * sin(2 * PI * hz * t) }

    @Test fun aHeldBassNoteGoes() {
        for (hz in listOf(41.2, 55.0, 82.4, 110.0)) {
            val d = db(rms(through(2.0, sound = tone(hz)), 1.0, 2.0), 0.3 / sqrt(2.0))
            assertTrue("$hz Hz is $d dB", d < -17)
        }
    }

    @Test fun theVoiceOverItStays() {
        for (hz in listOf(440.0, 1_000.0, 5_000.0)) {
            val d = db(rms(through(2.0, sound = tone(hz)), 1.0, 2.0), 0.3 / sqrt(2.0))
            // (the whole record 2 dB back)
            assertTrue("$hz Hz is $d dB", abs(d + 2) < 0.7)
        }
    }

    /** A kick every half second: its click, then 60 Hz gone in a tenth of a second. */
    private fun kick(t: Double): Double { val s = t % 0.5; return 0.7 * exp(-s / 0.045) * sin(2 * PI * 60 * s) + 0.25 * exp(-s / 0.002) * sin(2 * PI * 3_500 * s) }

    /** A line of plucked notes, [every] seconds: each up in 8 ms, dying away, with a string's overtones. */
    private fun plucked(every: Double, rest: Double = 0.0): (Double) -> Double {
        val line = listOf(55.0, 55.0, 65.4, 82.4, 73.4, 55.0, 98.0, 49.0)
        return { t -> val n = (t / every).toInt(); val s = t - n * every; val f = line[n % line.size]
            val env = minOf(s / 0.008, 1.0) * exp(-s / 0.35) * if (s > every - rest) 0.0 else 1.0
            var v = 0.0; for (k in 1..12) v += sin(2 * PI * f * k * s) / k * exp(-s * k * 1.5); 0.22 * env * v }
    }
    /** What is left of it under 150 Hz. */
    private fun low(a: DoubleArray): DoubleArray { var b = a; repeat(4) { var y = 0.0; val k = 1 - exp(-2 * PI * 150 / sr); b = DoubleArray(b.size) { i -> y += (b[i] - y) * k; y } }; return b }

    @Test fun theKickStaysWhileTheBassGoes() {
        val f = { t: Double -> kick(t) + tone(55.0, 0.16)(t) }
        val whole = through(3.0, from = 1e9, sound = f)
        val out = through(3.0, sound = f)
        val stroke = db(rms(low(out), 2.5, 2.56), rms(low(whole), 2.5, 2.56))
        val between = db(rms(low(out), 2.75, 2.98), rms(low(whole), 2.75, 2.98))
        println("kick over a held A: the stroke $stroke dB, between $between dB")
        assertTrue("the stroke: $stroke", stroke > -9)
        assertTrue("between them: $between", between < -12)
    }

    @Test fun aPluckedLineGoesToo() {
        for ((name, f) in listOf("quarters" to plucked(0.5), "eighths" to plucked(0.25), "short eighths" to plucked(0.25, 0.10))) {
            val d = db(rms(low(through(4.0, sound = f)), 1.0, 4.0), rms(low(through(4.0, from = 1e9, sound = f)), 1.0, 4.0))
            // (and with a hat on every note: a click, and no kick)
            val hat = { t: Double -> val s = t % 0.25; f(t) + 0.08 * exp(-s / 0.012) * sin(2 * PI * 7_000 * s) * sin(2 * PI * 1_130 * s) }
            val h = db(rms(low(through(4.0, sound = hat)), 1.0, 4.0), rms(low(through(4.0, from = 1e9, sound = hat)), 1.0, 4.0))
            println("$name: $d dB, with a hat on each: $h dB")
            assertTrue("$name: $d dB", d < -12)
            assertTrue("$name with a hat: $h dB", h < -9)
        }
    }

    @Test fun aRecordPressedToTheTopIsNotCutFlat() {
        val f = { t: Double -> (1.6 * (tone(55.0, 0.6)(t) + tone(311.0, 0.5)(t) + kick(t))).coerceIn(-0.98, 0.98) }
        for (v in through(2.0, sound = f)) assertTrue("$v", abs(v) < 1.0)
    }

    @Test fun leftInItIsTheSameSound() {
        val f = { t: Double -> tone(55.0)(t) + tone(700.0, 0.2)(t) }
        val a = through(1.0, from = 1e9, sound = f)
        for (i in a.indices) assertEquals(f(i.toDouble() / sr), a[i], 0.0)
        // and again once it has come back
        val b = through(3.0, 0.5, 1.5, f)
        for (i in (2.2 * sr).toInt() until b.size) assertEquals(f(i.toDouble() / sr), b[i], 0.0)
    }

    @Test fun itGoesAndComesWithoutAClick() {
        val f = { t: Double -> tone(55.0)(t) + tone(700.0, 0.1)(t) }
        val b = through(3.0, 0.7, 1.7, f)
        // (the steepest the sound itself is, and a little)
        val most = 2 * PI * (55 * 0.3 + 700 * 0.1) / sr * 1.5
        for (i in 1 until b.size) assertTrue("at ${i.toDouble() / sr}", abs(b[i] - b[i - 1]) < most)
    }

    /** C, Am, F, G, two seconds each. */
    private fun song(until: Double, step: (SongRound.Here?, Double) -> Unit) {
        val r = SongRound(); val roots = listOf(0 to 0, 9 to 1, 5 to 0, 7 to 0)
        var t = 0.0; var n = 0
        while (t < until) { if (t >= n * 2.0 + 0.2) { roots[n % 4].let { r.heard(it.first, it.second, n * 2.0) }; n++ }; step(r.at(t), t); t += 0.05 }
    }

    @Test fun theTurnsGoOverWhereTheRoundBegins() {
        val turns = Turns(); val flips = ArrayList<Pair<Double, Boolean>>(); var was = false
        song(60.0) { h, t -> turns.step(h, 0, t); val y = turns.yours(t); if (y != was) { was = y; flips.add(t to y) } }
        assertTrue("they go over: $flips", flips.size >= 4)
        for ((i, f) in flips.withIndex()) {
            assertEquals(i % 2 == 0, f.second)
            assertEquals("on a C: $flips", 0.0, ((f.first + 0.1) % 8.0) - 0.1, 0.12)
            if (i > 0) assertTrue(f.first - flips[i - 1].first > Turns.LEAST - 0.1)
        }
    }

    @Test fun itIsForetoldBeforeItComes() {
        val turns = Turns(); var soonest = 0.0
        song(40.0) { h, t -> turns.step(h, 0, t); turns.next(t)?.let { soonest = maxOf(soonest, it.at - t) } }
        assertTrue("$soonest", soonest > 1.2)
    }

    @Test fun aLostRoundGivesTheBassBack() {
        val turns = Turns()
        song(25.0) { h, t -> turns.step(h, 0, t) }
        assertTrue(turns.yours(20.0) || turns.yours(25.0))
        turns.step(null, 0, 26.0)
        assertFalse(turns.yours(26.0))
    }
}
