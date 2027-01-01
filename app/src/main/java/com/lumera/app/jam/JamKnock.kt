package com.lumera.app.jam

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt

/** A knock: three to five notes in their own time. Only numbers, no Android. */
internal class Knock(val notes: List<Note>) {
    /** A note as it is written (a bass tuned down plays the same knock), and when, seconds from the first. */
    class Note(val midi: Int, val at: Float)

    private val long get() = notes.last().at

    /** Whether [got] is this knock: the same notes (an octave off is the ear's), in the same time, played slower or quicker. */
    fun fits(got: List<Note>): Boolean {
        if (got.size != notes.size || got.size < LEAST) return false
        if (notes.indices.any { Math.floorMod(notes[it].midi - got[it].midi, 12) != 0 }) return false
        val g = got.last().at - got.first().at
        if (long <= 0f || g / long !in 0.6f..1.7f) return false
        return notes.indices.all { abs(notes[it].at / long - (got[it].at - got.first().at) / g) < 0.11f }
    }

    /** Whether what has been played so far can still become it. */
    fun begins(got: List<Note>): Boolean = got.size <= notes.size && got.indices.all { Math.floorMod(notes[it].midi - got[it].midi, 12) == 0 }

    fun line() = notes.joinToString(",") { "${it.midi}:${(it.at * 1000).roundToInt()}" }

    companion object {
        const val LEAST = 3
        const val MOST = 5
        fun of(line: String?): Knock? = line?.split(',')?.mapNotNull { p -> p.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { Note(it[0], it[1] / 1000f) } }
            ?.takeIf { it.size in LEAST..MOST && it.last().at > 0f }?.let { Knock(it) }
    }
}

/** What the knock opens. */
internal enum class KnockFor(val id: String, val label: String, val does: String) {
    Off("off", "Off", ""),
    Dojo("dojo", "Opens Bass Dojo", "opens Bass Dojo"),
    Pause("pause", "Pauses the music", "pauses the music, and plays it again"),
}

/**
 * The player's own knock: a few notes of their own on the bass, out of silence and into silence, and
 * the TV does what it was told they mean, from anywhere in the OS, with both hands still on the bass.
 * Taught on the bass's own page in Bass Dojo. Main thread only.
 */
internal object JamKnock {
    private const val TAG = "JamKnock"
    /** Silence before it, and after it (a riff goes on: it is no knock). */
    private const val BEFORE_S = 1.1f
    private const val AFTER_S = 0.55f
    /** Two notes of it are never further apart. */
    private const val APART_S = 1.6f

    var does by mutableStateOf(KnockFor.Off)
        private set
    var knock by mutableStateOf<Knock?>(null)
        private set
    /** It is being taught: what has been played of it so far. */
    var learning by mutableStateOf<List<Knock.Note>?>(null)
        private set
    /** When it was last known by what was played (uptime), for the light over it on its page. */
    var knownAt by mutableLongStateOf(0L)
        private set

    private var kept: SharedPreferences? = null

    fun init(sp: SharedPreferences) {
        kept = sp
        knock = Knock.of(sp.getString("knock", null))
        does = KnockFor.values().firstOrNull { it.id == sp.getString("knock_for", null) }?.takeIf { knock != null } ?: KnockFor.Off
    }

    fun pick(k: KnockFor) {
        does = k
        // (off and on again is how it is taught anew)
        if (k == KnockFor.Off) { knock = null; learning = null } else if (knock == null) learn()
        save()
    }

    private fun learn() { learning = emptyList(); forget() }
    /** The page is left in the middle of teaching it: nothing was taught. */
    fun leave() { if (learning != null) { learning = null; if (knock == null) { does = KnockFor.Off; save() } } }

    private fun save() { kept?.edit()?.putString("knock", knock?.line())?.putString("knock_for", does.id)?.apply() }

    // ---------------------------------------------------------------- listening

    private class Pluck(val frame: Long) { var midi = -1; var asked = false; var tries = 0; var dead = false }
    private val cursor = LongArray(1)
    private val frames = LongArray(32)
    private val dbs = FloatArray(32)
    private val got = ArrayList<Pluck>()
    private var lastFrame = -1L
    /** What is being played now can't be it: wait for silence. */
    private var not = true
    private var hears = false

    /** Another stream, another count. */
    fun fresh() { hears = false }

    private fun forget() { got.clear(); not = true }

    /** What the ear has for it, as the engine is read (eight times a second, thirty with a page open). */
    fun read() {
        val teaching = learning != null
        if (!teaching && (does == KnockFor.Off || knock == null)) { hears = false; return }
        val now = Jam.frame()
        val rate = Jam.sampleRate()
        // (another stream, or listening only from now on: what was played before is not it)
        if (!hears) { hears = true; cursor[0] = 0L; forget(); lastFrame = now; while (Jam.onsets(cursor, frames, dbs) > 0) Unit }
        val n = Jam.onsets(cursor, frames, dbs)
        for (i in 0 until n) {
            val f = frames[i]
            val quiet = (f - lastFrame) / rate
            // (one pluck heard twice)
            if (quiet < 0.09f && got.isNotEmpty()) continue
            lastFrame = f
            if (quiet > BEFORE_S && (got.isEmpty() || quiet > APART_S || not)) { got.clear(); not = false; if (teaching) learning = emptyList() }
            if (not) continue
            got.add(Pluck(f))
            if (got.size > Knock.MOST) forget()
        }
        if (not || got.isEmpty()) return
        for (p in got) if (p.midi < 0 && !p.asked && !p.dead) name(p)
        if (got.any { it.dead }) { forget(); if (teaching) learning = emptyList(); return }
        if (got.any { it.midi < 0 }) return
        val notes = got.map { Knock.Note(it.midi, (it.frame - got[0].frame) / rate) }
        if (teaching) { if (learning?.size != notes.size) learning = notes }
        else if (knock?.begins(notes) != true) { forget(); return }
        if ((now - lastFrame) / rate < AFTER_S) return
        if (teaching) {
            // (two notes are an accident: it asks on)
            if (notes.size < Knock.LEAST) { forget(); if ((now - lastFrame) / rate > APART_S) learning = emptyList() else not = false; return }
            knock = Knock(notes); learning = null
            knownAt = SystemClock.uptimeMillis()
            save(); forget()
            com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Select)
            Log.i(TAG, "taught: ${knock?.line()}")
        } else if (notes.size == knock?.notes?.size) {
            val known = knock?.fits(notes) == true
            forget()
            if (known) knocked()
        }
    }

    private val lo get() = MyAxe.lowHz(Jam.guitar)

    private fun name(p: Pluck) {
        p.asked = true
        val low = lo; val high = if (Jam.guitar) 1400f else 450f
        val down = MyAxe.down(Jam.guitar)
        Jam.onEngine {
            val out = FloatArray(4)
            val r = Jam.pluckNote(p.frame, low, high, out)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                p.asked = false
                if (r == 1) p.midi = out[2].roundToInt() + down else if (r < 0 || ++p.tries > 12) p.dead = true
            }
        }
    }

    private fun knocked() {
        knownAt = SystemClock.uptimeMillis()
        // (in the Dojo already, its own strings choose there; its page shows that it was known)
        if (JamWidgets.ownFlash && does == KnockFor.Dojo) { Log.i(TAG, "known, in the Dojo"); return }
        Log.i(TAG, "known: ${does.id}")
        when (does) {
            KnockFor.Dojo -> {
                val c = Jam.context ?: return
                JamWidgets.banner("Your knock", "Bass Dojo opens", notice = false, holdMs = 2_200L)
                runCatching { c.startActivity(Intent(c, com.lumera.app.dojo.DojoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Log.w(TAG, "dojo", it) }
            }
            KnockFor.Pause -> {
                val c = Jam.context ?: return
                val audio = c.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager ?: return
                val yt = com.lumera.app.youtube.YtPlayback
                // (whatever has the music: YouTube here, or another app's, which doesn't say how it stands)
                val here = yt.state.value.video != null
                JamWidgets.banner("Your knock", if (!here) "Pause or play" else if (yt.isPlaying()) "Music paused" else "Music plays on", notice = false, holdMs = 2_200L)
                if (here) yt.togglePause(byHand = true)
                else for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) audio.dispatchMediaKeyEvent(KeyEvent(a, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            }
            KnockFor.Off -> {}
        }
    }

    /** For pictures: a knock it knows, or one being taught ([so]: what has been played of it). */
    fun debug(k: KnockFor, line: String?, so: List<Knock.Note>? = null) { does = k; knock = Knock.of(line); learning = so; forget(); if (kept != null && so == null) save() }
}
