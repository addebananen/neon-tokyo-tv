package com.lumera.app.jam

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.lumera.app.os.NeonOs
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The song's chord now: its root (0 = C), quality (0 major, 1 minor, 2 augmented, 3 flat five), and its name as the key spells it. */
internal data class SongChord(val root: Int, val q: Int, val name: String, val rootName: String = name) {
    /** The chord's notes, root first (pitch classes). */
    val tones: IntArray get() = when (q) {
        1 -> intArrayOf(root, (root + 3) % 12, (root + 7) % 12)
        2 -> intArrayOf(root, (root + 4) % 12, (root + 8) % 12)
        3 -> intArrayOf(root, (root + 4) % 12, (root + 6) % 12)
        else -> intArrayOf(root, (root + 4) % 12, (root + 7) % 12)
    }
}

internal data class SongKey(val root: Int, val minor: Boolean, val name: String)

/**
 * The chord and the key of the music playing (YouTube, in the OS), as the music app shows them
 * while you jam to Spotify: its chord view, ported (the engine's chords.rs). It listens only
 * while the bass or guitar plays and its switch (the panel's Chords) is on: YouTube's player
 * hands its samples over on the way to the speakers ([sink]), a look every 220 ms says the
 * chord. Shown in the panel's song line, over whatever is on screen ([JamSongHud]), on the
 * Control Center's tile and Home's card.
 */
@OptIn(UnstableApi::class)
internal object JamSong {
    private const val TAG = "JamSong"
    private const val LOOK_MS = 220L
    private val main = Handler(Looper.getMainLooper())

    /** The switch: the chords shown or not (kept). */
    var enabled by mutableStateOf(true)
        private set
    var chord by mutableStateOf<SongChord?>(null)
        private set
    var key by mutableStateOf<SongKey?>(null)
        private set
    /** The last chord heard, kept through a quiet bar (the corner card fades on it). */
    var held by mutableStateOf<SongChord?>(null)
        private set
    /** The chords before this one, oldest first (at most three). */
    var recent by mutableStateOf<List<String>>(emptyList())
        private set
    /** Since when the chord held now (or last) has been heard. */
    private var heldSince = 0L
    /** When the chord last changed (the views animate from it). */
    var changedAt by mutableLongStateOf(0L)
        private set
    /** The CI's demo song is what it hears. */
    var demo by mutableStateOf(false)
        private set

    /** Whether YouTube's samples are wanted now (read on the player's thread). */
    @Volatile var listening = false
        private set
    @Volatile private var handle = 0L
    private var app: Context? = null
    private var looking = false
    private var lastLogged: String? = null

    fun init(context: Context, handle: Long) {
        app = context.applicationContext
        this.handle = handle
        enabled = prefs()?.getBoolean("song_chords", true) ?: true
    }

    private fun prefs() = app?.getSharedPreferences("neon_os_jam", Context.MODE_PRIVATE)

    /** The panel's switch. */
    fun setChords(on: Boolean) {
        if (enabled == on) return
        enabled = on
        prefs()?.edit()?.putBoolean("song_chords", on)?.apply()
        Log.i(TAG, "chords ${if (on) "on" else "off"}")
        update()
        JamWidgets.publish()
    }

    /** For the CI's pictures: the demo song in (on) or out. */
    fun demoSong(on: Boolean) {
        demo = on
        if (handle != 0L) JamNative.nativeSongDemo(handle, on)
        update()
    }

    /**
     * Listens or not, as the mode and the switch say (from the main thread, on every change of
     * the mode: [JamWidgets.publish]).
     */
    fun update() {
        val want = NeonOs.active && enabled && handle != 0L && (Jam.live || demo)
        if (want == listening) return
        listening = want
        if (want) {
            if (!looking) { looking = true; main.postDelayed(look, LOOK_MS) }
        } else {
            looking = false
            main.removeCallbacks(look)
            if (handle != 0L) Jam.onEngine { JamNative.nativeSongReset(handle) }
            clear()
        }
    }

    private fun clear() {
        val had = chord != null || key != null
        chord = null
        key = null
        held = null
        recent = emptyList()
        if (had) JamWidgets.publish()
        JamSongHud.update()
    }

    private val lookOut = FloatArray(8)

    private val look: Runnable = object : Runnable {
        override fun run() {
            if (!looking) return
            // (the ear looks by itself as the music comes in: this only reads its latest, cheap
            // enough for the main thread, and never late however busy the screen is)
            val out = FloatArray(8)
            runCatching { JamNative.nativeSongLook(handle, out) }.onSuccess { took(out) }
            main.postDelayed(this, LOOK_MS)
        }
    }

    private fun took(out: FloatArray) {
        if (!listening) return
        out.copyInto(lookOut)
        val kr = out[2].toInt()
        val k = if (kr in 0..11) SongKey(kr, out[3] > 0.5f, keyName(kr, out[3] > 0.5f)) else null
        val r = out[0].toInt()
        val alive = out[6] > 0.5f
        val c = if (r in 0..11 && alive) SongChord(r, out[1].toInt(), chordName(r, out[1].toInt(), k), noteName(r, k)) else null
        if (k != key) key = k
        if (c != chord) {
            // (the chords just before, newest last: "F · C · Am" under the chord; one heard for a
            // moment only, a passing note or the ear between two chords, is not kept there, nor the
            // chord now)
            val was = held
            val now = android.os.SystemClock.uptimeMillis()
            if (c != null && was != null && was.name != c.name) {
                val long = now - heldSince >= 600L
                when {
                    long && recent.lastOrNull() != was.name -> recent = (recent + was.name).takeLast(3)
                    // (back to the chord before a moment's flicker: it is the chord now again)
                    !long && recent.lastOrNull() == c.name -> recent = recent.dropLast(1)
                }
                heldSince = now
            } else if (c != null && was == null) heldSince = now
            chord = c
            if (c != null) held = c
            changedAt = android.os.SystemClock.uptimeMillis()
            JamWidgets.publish()
            val said = c?.name ?: "none"
            if (said != lastLogged) {
                lastLogged = said
                Log.i(TAG, "chord $said${k?.let { " in ${it.name}" } ?: ""}")
            }
        }
        JamSongHud.update()
    }

    // ---------------------------------------------------------------- names, as a chord sheet spells them

    private val SHARPS = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
    private val FLATS = arrayOf("C", "D♭", "D", "E♭", "E", "F", "G♭", "G", "A♭", "A", "B♭", "B")
    /** Without a key: the names a bass player reads most. */
    private val PLAIN = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")

    /** The key's spelling: flats in F, B♭, E♭, A♭, D♭ major (and their minors), sharps else. */
    private fun names(k: SongKey?): Array<String> {
        k ?: return PLAIN
        val major = if (k.minor) (k.root + 3) % 12 else k.root
        return if (major in setOf(5, 10, 3, 8, 1)) FLATS else if (major == 6) FLATS else SHARPS
    }

    fun noteName(pc: Int, k: SongKey?): String = names(k)[((pc % 12) + 12) % 12]

    private fun keyName(root: Int, minor: Boolean): String {
        val k = SongKey(root, minor, "")
        return "${noteName(root, k)} ${if (minor) "minor" else "major"}"
    }

    private fun chordName(root: Int, q: Int, k: SongKey?): String =
        noteName(root, k) + when (q) { 1 -> "m"; 2 -> "+"; 3 -> "(♭5)"; else -> "" }

    // ---------------------------------------------------------------- YouTube's samples

    /**
     * YouTube's player hands its samples here on their way to the speakers (its playback
     * thread): passed on to the engine's ear only while the chords are wanted.
     */
    val sink: TeeAudioProcessor.AudioBufferSink = object : TeeAudioProcessor.AudioBufferSink {
        private var rate = 48_000
        private var channels = 2
        private var encoding = C.ENCODING_PCM_16BIT
        private var shorts = ShortArray(0)
        private var floats = FloatArray(0)

        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            rate = sampleRateHz
            channels = channelCount
            this.encoding = encoding
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            if (!listening || demo) return
            val h = handle
            if (h == 0L || rate <= 0 || channels <= 0) return
            val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            runCatching {
                when (encoding) {
                    C.ENCODING_PCM_16BIT -> {
                        val n = b.remaining() / 2
                        if (shorts.size < n) shorts = ShortArray(n)
                        b.asShortBuffer().get(shorts, 0, n)
                        JamNative.nativeSongFeedShort(h, shorts, n, channels, rate)
                    }
                    C.ENCODING_PCM_FLOAT -> {
                        val n = b.remaining() / 4
                        if (floats.size < n) floats = FloatArray(n)
                        b.asFloatBuffer().get(floats, 0, n)
                        JamNative.nativeSongFeedFloat(h, floats, n, channels, rate)
                    }
                    else -> {}
                }
            }.onFailure { Log.w(TAG, "samples", it) }
        }
    }
}
