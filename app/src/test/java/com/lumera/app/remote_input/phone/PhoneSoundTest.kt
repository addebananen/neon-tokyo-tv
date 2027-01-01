package com.lumera.app.remote_input.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PhoneSoundTest {
    private fun pcm(vararg s: Int): ByteBuffer = ByteBuffer.allocate(s.size * 2).order(ByteOrder.nativeOrder()).apply { s.forEach { putShort(it.toShort()) }; flip() }

    @Test fun twoChannelsAt48GoThroughAsTheyAre() {
        assertEquals(listOf<Short>(1, 2, 3, 4), PhoneSound.Mix().of(pcm(1, 2, 3, 4), 2, 48_000).toList())
    }

    @Test fun oneChannelIsHeardInBothEars() {
        assertEquals(listOf<Short>(5, 5, -6, -6), PhoneSound.Mix().of(pcm(5, -6), 1, 48_000).toList())
    }

    @Test fun theMiddleOfSixIsInBothAndNothingWraps() {
        val mid = PhoneSound.Mix().of(pcm(0, 0, 10_000, 0, 0, 0), 6, 48_000)
        assertEquals(mid[0], mid[1]); assertTrue(mid[0] in 3_800..3_950)
        val full = PhoneSound.Mix().of(pcm(32_767, -32_768, 32_767, 0, 32_767, -32_768), 6, 48_000)
        assertEquals(32_767, full[0].toInt()); assertTrue(full[1] < 0)
    }

    @Test fun aToneAt44100KeepsItsLengthAndItsPitchOverThePieces() {
        val mix = PhoneSound.Mix()
        val got = ArrayList<Short>()
        var at = 0
        for (size in listOf(1_024, 441, 7, 1, 2_048, 40_579)) {
            val b = ByteBuffer.allocate(size * 4).order(ByteOrder.nativeOrder())
            repeat(size) { val v = (10_000 * sin(2 * PI * 440 * at / 44_100)).toInt().toShort(); b.putShort(v); b.putShort(v); at++ }
            b.flip()
            got += mix.of(b, 2, 44_100).toList()
        }
        assertEquals(44_100, at)
        assertTrue("${got.size}", abs(got.size / 2 - 48_000) <= 2)
        val left = got.filterIndexed { i, _ -> i % 2 == 0 }
        assertEquals(440, left.zipWithNext().count { (a, b) -> a < 0 && b >= 0 }, 1)
        // (no step anywhere, also where two pieces meet)
        assertTrue(left.zipWithNext().drop(4).all { (a, b) -> abs(a - b) < 620 })
    }

    private fun assertEquals(want: Int, got: Int, by: Int) = assertTrue("$got", abs(want - got) <= by)

    @Test fun theFrameSaysWhatItIs() {
        val h = ByteArray(PhoneSound.Adts.SIZE)
        PhoneSound.Adts.header(h, 505)
        val u = h.map { it.toInt() and 0xff }
        assertEquals(0xFF, u[0]); assertEquals(0xF1, u[1])
        assertEquals("low complexity", 1, u[2] shr 6); assertEquals("48 kHz", 3, (u[2] shr 2) and 15)
        assertEquals("two channels", 2, ((u[2] and 1) shl 2) or (u[3] shr 6))
        assertEquals("its whole length", 512, ((u[3] and 3) shl 11) or (u[4] shl 3) or (u[5] shr 5))
    }
}
