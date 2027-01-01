package com.lumera.app.dojo

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Bass Dojo's sounds: the reward bells (they climb a pentatonic scale as the combo grows), stars,
 * the level and belt fanfares, and the piano and bass that play the questions (recorded samples,
 * every third semitone, the notes between played from the nearest one retuned), mixed by
 * [DojoMixer] on the bass's own output and under its ceiling.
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

    private val fx = java.util.concurrent.ConcurrentHashMap<Fx, DojoMixer.Clip>()
    private val bass = java.util.concurrent.ConcurrentHashMap<Int, DojoMixer.Clip>()
    private val piano = java.util.concurrent.ConcurrentHashMap<Int, DojoMixer.Clip>()
    private val main = Handler(Looper.getMainLooper())
    private const val TOKEN = "dojo-play"
    /** Every sound is decoded: a question can be heard. */
    @Volatile var loaded = false
        private set
    @Volatile private var loader: Thread? = null

    /** Decodes the sounds once (on their own thread: a second or two) and starts the mixer. */
    fun init(context: Context) {
        val assets = context.applicationContext.assets
        main.removeCallbacks(forgetting)
        if (!loaded && loader == null) {
            loader = Thread({
                fun load(path: String): DojoMixer.Clip? = runCatching { assets.openFd(path).use { DojoMixer.decode(it) } }
                    .onFailure { Log.w("DojoSound", "no $path") }.getOrNull()
                for (f in Fx.values()) load("dojo/fx/${f.file}.ogg")?.let { fx[f] = it }
                for (m in BASS) load("dojo/inst/bass-${NAMES[m % 12]}${m / 12 - 1}.mp3")?.let { bass[m] = it }
                for (m in PIANO) load("dojo/inst/piano-${NAMES[m % 12]}${m / 12 - 1}.mp3")?.let { piano[m] = it }
                loaded = true
                loader = null
                Log.i("DojoSound", "${fx.size + bass.size + piano.size} sounds ready")
            }, "dojo-sounds").apply { start() }
        }
        route()
        DojoMixer.start()
    }

    /** The sounds follow the bass: its output, its ceiling. */
    fun route() {
        DojoMixer.device = com.lumera.app.jam.Jam.route?.output
        DojoMixer.ceiling = 10f.pow(com.lumera.app.jam.Jam.ceilingNow / 20f)
    }

    /** The mixer stops (the Dojo left); the decoded sounds stay a while, for coming straight back. */
    fun release() {
        main.removeCallbacksAndMessages(TOKEN)
        DojoMixer.stop()
        main.removeCallbacks(forgetting)
        main.postDelayed(forgetting, 3 * 60_000L)
    }

    private val forgetting = Runnable { forget() }

    /** The decoded sounds go (44 clips, some 20 MB in a process that lives as long as the box is on). */
    fun forget() {
        main.removeCallbacks(forgetting)
        // (still decoding: asked again once it is through)
        if (loader != null) { main.postDelayed(forgetting, 5_000L); return }
        if (!loaded) return
        loaded = false
        fx.clear()
        bass.clear()
        piano.clear()
        Log.i("DojoSound", "sounds let go")
    }

    fun play(f: Fx, gain: Float = 1f, rate: Float = 1f) {
        val c = fx[f] ?: return
        route()
        DojoMixer.play(c, f.volume * gain * room(), rate)
    }

    /** The bell for a hit, a step higher with every few notes in a row. */
    fun hit(combo: Int, perfect: Boolean) {
        val step = (combo / 3).coerceIn(0, 5)
        play(Fx.values()[Fx.Hit0.ordinal + step])
        if (perfect) play(Fx.Perfect, 0.8f)
    }

    /** One note of the piano or the bass ("keys" or "bass") as the Dojo writes it, [vel] 0..1. */
    fun note(inst: String, written: Int, vel: Float) {
        // (a bass tuned down hears its questions as low as it plays them)
        val midi = Theory.sounding(written)
        val set = if (inst == "bass") BASS else PIANO
        val clips = if (inst == "bass") bass else piano
        val near = set.minByOrNull { kotlin.math.abs(it - midi) } ?: return
        val c = clips[near] ?: return
        // (a semitone or two either way of the recorded note, retuned, is clean)
        val rate = 2f.pow((midi - near) / 12f).coerceIn(0.5f, 2f)
        route()
        DojoMixer.play(c, (if (inst == "bass") 0.95f else 0.55f) * vel.coerceIn(0f, 1f) * room(), rate)
    }

    /**
     * The Dojo's sounds go round the engine (Android mixes them in), so they follow its ceiling:
     * their level with it, and the mixer's own limiter holds the peaks under it.
     */
    private fun room(): Float = 10f.pow((com.lumera.app.jam.Jam.ceilingNow + 2f) / 20f).coerceIn(0.1f, 1f)

    /** Plays a question's sounds at [bpm] (beats in [Theory.Play.t]); [done] after the last. */
    fun perform(plays: List<Theory.Play>, bpm: Float, done: (() -> Unit)? = null) {
        // (what was queued goes; what rings, a bell for the last answer, rings on)
        main.removeCallbacksAndMessages(TOKEN)
        val beat = 60_000f / bpm
        val start = SystemClock.uptimeMillis() + 60
        for (e in plays) {
            val at = start + (e.t * beat).roundToInt()
            for (n in e.notes) main.postAtTime({ note(e.inst, n, e.vel) }, TOKEN, at)
        }
        val end = plays.maxOfOrNull { it.t + it.dur } ?: 0f
        if (done != null) main.postAtTime({ done() }, TOKEN, start + (end * beat).roundToInt())
    }

    fun stop() {
        main.removeCallbacksAndMessages(TOKEN)
        DojoMixer.silence()
    }

    /** The bass's own open strings, one after the other: a new set is on. */
    fun strum() {
        for (i in 0 until Neck.count) main.postAtTime({ note("bass", Theory.openOf(Neck.low + i), 0.55f) }, TOKEN, SystemClock.uptimeMillis() + 90L * i)
    }

    /** How long [plays] take at [bpm], ms. */
    fun length(plays: List<Theory.Play>, bpm: Float): Long = ((plays.maxOfOrNull { it.t + it.dur } ?: 0f) * 60_000f / bpm).toLong()
}
