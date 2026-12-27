package com.lumera.app.jam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JamPickTest {
    private val scarlett = JamPick.In("USB-Audio - Scarlett 2i2 4th Gen", out = true)
    private val adapter = JamPick.In("USB-Audio - USB Audio Device", out = true, keys = true)
    private val rocksmith = JamPick.In("USB-Audio - Rocksmith USB Guitar Adapter", out = false)
    private val dualSense = JamPick.In("USB-Audio - DualSense Wireless Controller", out = true, pad = true, keys = true)
    private val webcam = JamPick.In("USB-Audio - HD Pro Webcam C920", out = false, camera = true)
    private val voiceDongle = JamPick.In("USB-Audio - 2.4G Receiver", out = false, keys = true)
    private val mic = JamPick.In("USB-Audio - PCM2902 Audio Codec", out = false)

    private fun of(vararg d: JamPick.In) = JamPick.of(d.map { it.name to it })?.second

    @Test fun `a game pad, a camera and a voice remote are never the bass`() {
        assertNull(of(dualSense))
        assertNull(of(webcam))
        assertNull(of(voiceDongle))
        assertNull(of())
    }

    @Test fun `the sound card is found behind them`() {
        assertEquals(scarlett, of(dualSense, webcam, voiceDongle, scarlett))
        assertEquals(adapter, of(webcam, adapter))
    }

    @Test fun `a plain microphone is offered, never live by itself, and after a real card`() {
        assertEquals(mic, of(mic))
        assertFalse(JamPick.sure(mic))
        assertEquals(scarlett, of(mic, scarlett))
    }

    @Test fun `a guitar cable with no way out plays by itself`() {
        assertTrue(JamPick.sure(rocksmith))
        assertTrue(JamPick.sure(scarlett))
        assertTrue(JamPick.sure(adapter))
    }
}
