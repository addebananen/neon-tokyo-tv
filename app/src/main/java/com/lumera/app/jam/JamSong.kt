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
    /** How many numbers a look is (the engine's nativeSongLook). */
    private const val LOOKED = 16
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
    /** The chord to come, while the song goes round in the same two to four (else null: never a guess from nothing). */
    var next by mutableStateOf<SongChord?>(null)
        private set
    /** Every change heard, oldest first (the last sixteen), for [next]. */
    private val heard = ArrayDeque<SongChord>()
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
        TheirBass.init(context)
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
        val want = NeonOs.box && enabled && handle != 0L && (Jam.live || demo)
        if (want == listening) { TheirBass.update(); return }
        listening = want
        if (want) {
            if (!looking) { looking = true; main.postDelayed(look, LOOK_MS) }
        } else {
            looking = false
            main.removeCallbacks(look)
            // (the switch alone off, the bass still live: the song's key is kept for when the chords
            // come back; run 426 said A minor after an off and on in the A minor bar)
            val keep = !enabled && (Jam.live || demo)
            if (handle != 0L) Jam.onEngine { JamNative.nativeSongReset(handle, keep) }
            clear(keepKey = keep)
        }
        TheirBass.update()
    }

    private fun clear(keepKey: Boolean = false) {
        val had = chord != null || key != null
        chord = null
        if (!keepKey) key = null
        held = null
        recent = emptyList()
        next = null
        heard.clear()
        loop = null
        keepRound()
        JamSongs.plays(null, "", "", "")
        song = null
        round.clear()
        clock.clear()
        TheirBass.clear()
        if (had) JamWidgets.publish()
        JamSongHud.update()
    }

    /**
     * One more chord heard. The one to come is known once the last changes have gone round the same
     * two to four chords twice over; the first change that breaks the round takes it away.
     */
    private fun heard(c: SongChord) {
        val l = heard.lastOrNull()
        if (l == null || l.root != c.root || l.q != c.q) {
            heard.addLast(c)
            while (heard.size > 16) heard.removeFirst()
        }
        val was = next
        val sure = nextOf(heard)
        val round = loop
        if (sure != null) {
            // (the round, from the chord to come to the one now)
            val n = (2..4).first { k -> heard[heard.size - k].let { it.root == sure.root && it.q == sure.q } }
            loop = heard.takeLast(n)
            astray = 0
            next = sure
        } else if (round != null) {
            // one missed or misheard in a round it knows: its place is found again, so the line
            // doesn't come and go; three astray, or a chord from outside twice, and it is another part
            val at = round.indices.filter { round[it].root == c.root && round[it].q == c.q }
            if (was != null && was.root == c.root && was.q == c.q) astray = (astray - 1).coerceAtLeast(0) else astray++
            if (astray > 3) { loop = null; next = null }
            else if (at.size == 1) next = round[(at[0] + 1) % round.size]
            else next = null
        } else next = null
    }

    /** The two to four chords the song goes round in, once known. */
    private var loop: List<SongChord>? = null
    /** Changes since that did not follow the round. */
    private var astray = 0

    internal fun nextOf(h: List<SongChord>): SongChord? {
        fun same(a: SongChord, b: SongChord) = a.root == b.root && a.q == b.q
        for (n in 2..4) {
            // (two chords over and over: three rounds of them, a passing pair is no loop yet)
            val need = if (n == 2) 6 else 2 * n
            if (h.size < need) continue
            val last = h.size - 1
            if ((0 until need - n).all { same(h[last - it], h[last - it - n]) }) return h[h.size - n]
        }
        return null
    }

    /** The round the song goes in and its clock ([RootsUnder] plays by them). */
    private val round = SongRound()
    private val clock = SongClock()
    /**
     * How far ahead of the speakers the ear hears: YouTube's samples are caught on their way into the
     * sound buffer, which holds about this much (Media3's own default); the demo song has no speaker.
     */
    private val ahead get() = if (demo) 0.0 else 0.35

    /** How far the song has come as it is heard in the room, in its own seconds. */
    fun songAt(up: Long): Double = clock.now(up / 1000.0) - ahead

    /** The chord the room hears now and the one to come (null: nothing heard, or a quiet bar). */
    fun here(up: Long): SongRound.Here? = posed ?: if (held == null) null else round.at(songAt(up))

    /** The chord now and those the round has to come in the next ten seconds ([RootsScore]). */
    fun ahead(up: Long): List<SongRound.Ahead> = posedAhead ?: if (held == null) emptyList() else songAt(up).let { round.ahead(it, it + 10.0) }
    var posedAhead: List<SongRound.Ahead>? = null

    /** For pictures: where the song stands. */
    var posed: SongRound.Here? = null

    /** The song whose chords these are (its YouTube id), and what its round was the last time it was played. */
    var song by mutableStateOf<String?>(null)
        private set

    private fun songOf(id: String?) {
        if (id == song) return
        keepRound()
        song = id
        JamSongs.plays(id?.takeIf { it != "demo" }, "", "", "")
        // (the last song's round says nothing of this one)
        round.clear(); clock.clear(); TheirBass.clear(); heard.clear(); loop = null; astray = 0; next = null
        val c = app ?: return
        if (id != null && id != "demo") Jam.onEngine {
            val k = rounds(c).getString(id, null)?.split(',')?.mapNotNull { v -> v.split(':').takeIf { it.size == 3 }?.let { Triple(it[0].toIntOrNull() ?: return@mapNotNull null, it[1].toIntOrNull() ?: 0, it[2].toDoubleOrNull() ?: return@mapNotNull null) } }
            if (k != null) main.post { if (song == id) { round.remember(SongRound.Kept(k.map { it.first to it.second }, k.map { it.third })); Log.i(TAG, "knows this song's round: ${k.size} chords") } }
        }
    }

    /** A jump in the song: its round is the same, but where in it the song stands has to be heard anew. */
    fun jumped() {
        if (!listening || demo) return
        val k = round.kept()
        round.clear(); round.remember(k); heard.clear(); loop = null; astray = 0; next = null
        TheirBass.clear()
    }

    /** What a song goes round in is kept with it (the box's own): played again, its roots are known from the second chord. */
    private fun keepRound() {
        val id = song?.takeIf { it != "demo" } ?: return
        val k = round.kept() ?: return
        val c = app ?: return
        JamSongs.chords(k.chords, key?.root ?: -1)
        val line = k.chords.indices.joinToString(",") { "${k.chords[it].first}:${k.chords[it].second}:${"%.2f".format(java.util.Locale.ROOT, k.secs[it])}" }
        Jam.onEngine {
            val sp = rounds(c)
            val ed = sp.edit().putString(id, line)
            if (sp.all.size > 600) sp.all.keys.take(100).forEach { ed.remove(it) }
            ed.apply()
        }
    }

    private fun rounds(c: Context) = c.getSharedPreferences("neon_os_rounds", Context.MODE_PRIVATE)

    private val lookOut = FloatArray(LOOKED)

    private val look: Runnable = object : Runnable {
        override fun run() {
            if (!looking) return
            // (the ear looks by itself as the music comes in: this only reads its latest, cheap
            // enough for the main thread, and never late however busy the screen is)
            val out = FloatArray(LOOKED)
            runCatching { JamNative.nativeSongLook(handle, out) }.onSuccess { took(out) }
            main.postDelayed(this, LOOK_MS)
        }
    }

    private fun took(out: FloatArray) {
        if (!listening) return
        out.copyInto(lookOut)
        val playing = com.lumera.app.youtube.YtPlayback.state.value
        songOf(if (demo) "demo" else playing.video?.id)
        if (!demo) playing.video?.let { v ->
            JamSongs.named(playing.title.ifBlank { v.title }, playing.channel.ifBlank { v.channel }, com.lumera.app.youtube.CoverArt.known(v) ?: v.thumb.orEmpty())
        }
        clock.read(android.os.SystemClock.uptimeMillis() / 1000.0, out[15].toDouble())
        val kr = out[2].toInt()
        val k = if (kr in 0..11) SongKey(kr, out[3] > 0.5f, keyName(kr, out[3] > 0.5f)) else null
        val r = out[0].toInt()
        val alive = out[6] > 0.5f
        val c = if (r in 0..11 && alive) SongChord(r, out[1].toInt(), chordName(r, out[1].toInt(), k), noteName(r, k)) else null
        if (k != key) key = k
        // the chords just before, oldest first ("F · C · Am" under the chord): the ear keeps them
        // as it hears every look itself, so a busy screen that reads it seldom misses none
        val n = out[7].toInt().coerceIn(0, 3)
        val before = (0 until n).map { i -> chordName(out[8 + 2 * i].toInt(), out[9 + 2 * i].toInt(), k) }
        if (before != recent) { recent = before; JamWidgets.publish() }
        if (c != chord) {
            chord = c
            if (c != null) {
                held = c
                heard(c)
                round.heard(c.root, c.q, out[14].toDouble())
                round.kept()?.let { JamSongs.chords(it.chords, key?.root ?: -1) }
            }
            changedAt = android.os.SystemClock.uptimeMillis()
            JamWidgets.publish()
            val said = c?.name ?: "none"
            if (said != lastLogged) {
                lastLogged = said
                Log.i(TAG, "chord $said${k?.let { " in ${it.name}" } ?: ""}")
            }
        }
        val fed = clock.now(android.os.SystemClock.uptimeMillis() / 1000.0)
        TheirBass.look(if (held == null) null else round.at(fed), key?.root ?: -1, fed, out[15].toDouble())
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

    fun nameOf(root: Int, q: Int, k: SongKey?): String = chordName(root, q, k)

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
