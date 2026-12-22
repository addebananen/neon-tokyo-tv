package com.lumera.app.dojo

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Bass Dojo's sounds: the reward bells (they climb a pentatonic scale as the combo grows), stars,
 * the level and belt fanfares, and the piano and bass that play the questions (recorded samples,
 * every third semitone, the notes between played from the nearest one retuned). The sounds go to
 * the same speakers as the bass; all of them are mastered far under the bass mode's ceiling.
 */
internal object DojoSound {
    enum class Fx(val file: String, val volume: Float) {
        Hit0("dojo_hit0", 0.75f), Hit1("dojo_hit1", 0.75f), Hit2("dojo_hit2", 0.75f), Hit3("dojo_hit3", 0.75f),
        Hit4("dojo_hit4", 0.75f), Hit5("dojo_hit5", 0.75f), Perfect("dojo_perfect", 0.7f), Miss("dojo_miss", 0.7f),
        Star0("dojo_star0", 0.8f), Star1("dojo_star1", 0.85f), Star2("dojo_star2", 0.9f),
        Complete("dojo_complete", 0.8f), BeltUp("dojo_beltup", 0.9f), Tuned("dojo_tuned", 0.7f),
        Tick("dojo_tick", 0.6f), Go("dojo_go", 0.7f),
    }

    private val BASS = intArrayOf(28, 31, 34, 37, 40, 43, 46, 49, 52, 55)
    private val PIANO = intArrayOf(33, 36, 39, 42, 45, 48, 51, 54, 57, 60, 63, 66, 69, 72, 75, 78, 81, 84)
    private val NAMES = arrayOf("C", "Cs", "D", "Ds", "E", "F", "Fs", "G", "Gs", "A", "As", "B")

    private var pool: SoundPool? = null
    private val fx = HashMap<Fx, Int>()
    private val bass = HashMap<Int, Int>()
    private val piano = HashMap<Int, Int>()
    private val ready = java.util.Collections.synchronizedSet(HashSet<Int>())
    private val main = Handler(Looper.getMainLooper())
    private const val TOKEN = "dojo-play"

    fun init(context: Context) {
        if (pool != null) return
        val p = SoundPool.Builder()
            .setMaxStreams(24)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .build()
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready.add(id) }
        val assets = context.assets
        fun load(path: String): Int? = runCatching { assets.openFd(path).use { p.load(it, 1) } }
            .onFailure { Log.w("DojoSound", "no $path") }.getOrNull()
        for (f in Fx.values()) load("dojo/fx/${f.file}.ogg")?.let { fx[f] = it }
        for (m in BASS) load("dojo/inst/bass-${NAMES[m % 12]}${m / 12 - 1}.mp3")?.let { bass[m] = it }
        for (m in PIANO) load("dojo/inst/piano-${NAMES[m % 12]}${m / 12 - 1}.mp3")?.let { piano[m] = it }
        pool = p
    }

    fun release() {
        main.removeCallbacksAndMessages(TOKEN)
        pool?.release()
        pool = null
        fx.clear(); bass.clear(); piano.clear(); ready.clear()
    }

    fun play(f: Fx, gain: Float = 1f, rate: Float = 1f) {
        val p = pool ?: return
        val id = fx[f] ?: return
        if (id !in ready) return
        val v = f.volume * gain * room()
        p.play(id, v, v, 1, 0, rate)
    }

    /** The bell for a hit, a step higher with every few notes in a row. */
    fun hit(combo: Int, perfect: Boolean) {
        val step = (combo / 3).coerceIn(0, 5)
        play(Fx.values()[Fx.Hit0.ordinal + step])
        if (perfect) play(Fx.Perfect, 0.8f)
    }

    /** One note of the piano or the bass ("keys" or "bass"), [vel] 0..1. */
    fun note(inst: String, midi: Int, vel: Float) {
        val p = pool ?: return
        val set = if (inst == "bass") BASS else PIANO
        val ids = if (inst == "bass") bass else piano
        val near = set.minByOrNull { kotlin.math.abs(it - midi) } ?: return
        val id = ids[near] ?: return
        if (id !in ready) return
        // (SoundPool plays from half to double speed: a semitone or two either way is clean)
        val rate = 2f.pow((midi - near) / 12f).coerceIn(0.5f, 2f)
        val v = (if (inst == "bass") 0.95f else 0.55f) * vel.coerceIn(0f, 1f) * room()
        p.play(id, v, v, 2, 0, rate)
    }

    /**
     * The Dojo's own sounds go round the engine's limiter (Android mixes them), so they follow
     * its ceiling: full at -6 dB, half at -12 dB and on headphones, never over full.
     */
    private fun room(): Float = 10f.pow((com.lumera.app.jam.Jam.ceilingNow + 6f) / 20f).coerceIn(0.1f, 1f)

    /** Plays a question's sounds at [bpm] (beats in [Theory.Play.t]); [done] after the last. */
    fun perform(plays: List<Theory.Play>, bpm: Float, done: (() -> Unit)? = null) {
        stop()
        val beat = 60_000f / bpm
        val start = SystemClock.uptimeMillis() + 60
        for (e in plays) {
            val at = start + (e.t * beat).roundToInt()
            for (n in e.notes) main.postAtTime({ note(e.inst, n, e.vel) }, TOKEN, at)
        }
        val end = plays.maxOfOrNull { it.t + it.dur } ?: 0f
        if (done != null) main.postAtTime({ done() }, TOKEN, start + (end * beat).roundToInt())
    }

    fun stop() = main.removeCallbacksAndMessages(TOKEN)

    /** How long [plays] take at [bpm], ms. */
    fun length(plays: List<Theory.Play>, bpm: Float): Long = ((plays.maxOfOrNull { it.t + it.dur } ?: 0f) * 60_000f / bpm).toLong()
}
