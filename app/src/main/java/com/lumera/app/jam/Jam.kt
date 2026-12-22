package com.lumera.app.jam

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToInt

/** One mode (a sound of the music app, or the OS's own Octave). */
internal data class JamMode(val index: Int, val key: String, val name: String, val what: String)

/** The meters as the panel draws them (dB, or 0-1 where said). */
internal data class JamMeters(
    val inPeakDb: Float = -120f,
    val outPeakDb: Float = -120f,
    val outRmsDb: Float = -120f,
    val limitDb: Float = 0f,
    val compDb: Float = 0f,
    val gate: Boolean = true,
    val duckDb: Float = 0f,
    val cpu: Float = 0f,
)

/** The tuner's note: its name, octave and how far off (cents); null when no clear note. */
internal data class JamNote(val name: String, val octave: Int, val cents: Float, val midi: Float, val hz: Float)

/** What the panel says needs doing (a one-line note under the header), or null. */
internal enum class JamProblem(val title: String, val detail: String) {
    NoCard("No sound card", "Plug the sound card or iRig adapter into USB"),
    Permission("Allow the cable input", "Press OK to let the bass mode hear the sound card"),
    Failed("The sound card didn’t start", "Unplug it, plug it back in and press OK"),
    Unplugged("Sound card unplugged", "Plug it back in to keep playing"),
    Bluetooth("Bluetooth is too slow to play along", "Pick the sound card or the TV in Output"),
    Clipping("Input too loud", "Turn the gain knob on the sound card down a little"),
    Feedback("Feedback caught", "Turned down a moment: step back from the speakers"),
}

/**
 * The bass and guitar mode, as the whole OS sees it: the engine, where its sound goes, the mode
 * playing, and what the panel, the Control Center tile, the Today card and the practice app read.
 * Everything here runs on the main thread; the engine works on its own audio thread.
 */
internal object Jam {
    private const val TAG = "NeonJam"
    private const val PREFS = "neon_os_jam"

    private val main = Handler(Looper.getMainLooper())
    private var handle = 0L
    private var app: Context? = null

    // ---- what everything draws from
    var live by mutableStateOf(false)
        private set
    var simulated by mutableStateOf(false)
        private set
    var guitar by mutableStateOf(false)
        private set
    /** The mode playing, an index into [modes]. */
    var mode by mutableStateOf(1)
        private set
    /** The instrument's level, dB (-40 to +6). */
    var levelDb by mutableStateOf(0f)
        private set
    /** YouTube's music under the instrument while it plays, 0-1. */
    var music by mutableStateOf(0.7f)
        private set
    /** The loudest any sample may ever be, dB (-24 to -1). */
    var ceilingDb by mutableStateOf(-6f)
        private set
    /** 0 headphones, 1 TV and small speakers, 2 hi-fi or a bass amp. */
    var speakers by mutableStateOf(1)
        private set
    var meters by mutableStateOf(JamMeters())
        private set
    var note by mutableStateOf<JamNote?>(null)
        private set
    var route by mutableStateOf<JamRoute?>(null)
        private set
    /** The delay from string to speaker, ms, once the card has said. */
    var latencyMs by mutableStateOf<Float?>(null)
        private set
    var problem by mutableStateOf<JamProblem?>(null)
        internal set
    /** A sound card or adapter is plugged in (the Today card offers to play). */
    var cardIn by mutableStateOf(false)
        private set
    /** Bumps with every setting change, for the panel's pedals and tone to redraw. */
    var version by mutableStateOf(0)
        private set
    /** The output the player picked (null: the sound card's own). */
    var outPick by mutableStateOf<OutKind?>(null)
        private set
    /**
     * Which of the card's inputs the instrument is on, kept per instrument: -1 by itself (on a card
     * with two, like a Scarlett 2i2, the bass on input 1 and the guitar on input 2), 0 both, 1, 2.
     */
    var inputPick by mutableStateOf(-1)
        private set
    /** How many inputs the card has: 2 on a Scarlett 2i2, 1 on an iRig through a headset adapter. */
    var inputs by mutableStateOf(1)
        private set

    private val params = FloatArray(JamP.COUNT)

    val modes: List<JamMode> get() = if (guitar) guitarModes else bassModes
    val bassModes: List<JamMode> by lazy { load(false) }
    val guitarModes: List<JamMode> by lazy { load(true) }
    val current: JamMode? get() = modes.getOrNull(mode)

    private fun load(g: Boolean): List<JamMode> {
        if (!JamNative.available) return emptyList()
        return (0 until JamNative.nativePresetCount(g)).mapNotNull { i ->
            val p = JamNative.nativePresetInfo(g, i)?.split('\t') ?: return@mapNotNull null
            if (p.size < 3) null else JamMode(i, p[0], p[1], p[2])
        }
    }

    /** Ready the engine (OS only), its settings from last time, and the watch on sound cards. */
    fun init(context: Context) {
        if (app != null || !com.lumera.app.os.NeonOs.active || !JamNative.available) return
        val c = context.applicationContext
        app = c
        handle = JamNative.nativeCreate()
        val sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        guitar = sp.getBoolean("guitar", false)
        mode = sp.getInt(if (guitar) "mode_g" else "mode_b", if (guitar) 0 else 1)
        levelDb = sp.getFloat("level", 0f)
        music = sp.getFloat("music", 0.7f)
        ceilingDb = sp.getFloat("ceiling", -6f)
        speakers = sp.getInt("speakers", 1)
        outPick = sp.getString("out", null)?.let { n -> OutKind.values().firstOrNull { it.name == n } }
        inputPick = sp.getInt(if (guitar) "in_g" else "in_b", -1)
        applyMode()
        pushGlobals()
        cardIn = JamDevices.input(c) != null
        var first = true
        JamDevices.watch(c) { added ->
            // (the callback first lists what is already there: not a plug)
            if (first) { first = false; return@watch }
            onDevices(added)
        }
        main.postDelayed({ first = false }, 1_500L)
        JamDebug.register(c)
        JamWidgets.publish()
    }

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- start and stop

    /**
     * Plays: asks for the cable input once if needed (a small dialog over what is on screen),
     * then the sound card through the engine. [why] goes to the log.
     */
    fun start(context: Context, why: String) {
        init(context)
        val c = app ?: return
        if (live) return
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            problem = JamProblem.Permission
            JamAllowActivity.ask(c)
            return
        }
        val r = JamDevices.route(c, outPick)
        route = r
        if (r.input == null) {
            problem = JamProblem.NoCard
            return
        }
        Log.i(TAG, "start ($why): ${r.inName} -> ${r.outName}")
        JamService.start(c)
    }

    /** Called by [JamService] once it is in the foreground: opens the card. */
    internal fun engineUp(): Boolean {
        val c = app ?: return false
        val r = route ?: JamDevices.route(c, outPick).also { route = it }
        val code = JamNative.nativeStart(handle, r.input?.id ?: 0, r.output?.id ?: 0, 48_000, true)
        if (code != 0) {
            Log.w(TAG, "the card didn't start: ${JamNative.nativeLastError(handle)}")
            problem = JamProblem.Failed
            return false
        }
        live = true
        simulated = false
        // (what the card opened with: its inputs decide which one each instrument listens to)
        val info = IntArray(12)
        JamNative.nativeDeviceInfo(handle, info)
        inputs = info[1].coerceAtLeast(1)
        applyInput()
        Log.i(TAG, "inputs $inputs, listening to ${inputName(inputNow())}")
        problem = if (r.outKind.tooSlow) JamProblem.Bluetooth else null
        announce()
        musicBus(true)
        poll()
        JamWidgets.publish()
        return true
    }

    /**
     * Plays with no card: the engine on its own clock, the test source as the instrument (1 the
     * bass riff, 2 the guitar riff, 3 notes asked for). For the CI's pictures and the demo.
     */
    fun startSim(context: Context, source: Int) {
        init(context)
        if (app == null) return
        if (live) JamNative.nativeStop(handle)
        set(JamP.TEST_SOURCE, source.toFloat())
        JamNative.nativeStartSim(handle, 48_000)
        route = JamRoute(null, null, "Demo bass", "TV", OutKind.Tv)
        live = true
        simulated = true
        problem = null
        latencyMs = 9.8f
        announce()
        musicBus(true)
        poll()
        JamWidgets.publish()
        Log.i(TAG, "simulated, source $source")
    }

    /** Stops playing (the panel's Stop, an unplug); YouTube gets its sound back. */
    fun stop(why: String) {
        if (!live) return
        Log.i(TAG, "stop ($why)")
        JamNative.nativeStop(handle)
        if (simulated) set(JamP.TEST_SOURCE, 0f)
        live = false
        simulated = false
        meters = JamMeters()
        note = null
        latencyMs = null
        musicBus(false)
        app?.let { JamService.stop(it) }
        JamWidgets.publish()
    }

    private fun onDevices(added: Boolean) {
        val c = app ?: return
        val had = cardIn
        cardIn = JamDevices.input(c) != null
        if (added && cardIn && !had) {
            Log.i(TAG, "a sound card came")
            if (prefs()?.getBoolean("auto", true) != false && !live) start(c, "plugged in")
            else JamWidgets.banner("Sound card connected", "Open Bass in Control Center to play")
        }
        if (!added && !cardIn && live && !simulated) {
            stop("unplugged")
            problem = JamProblem.Unplugged
            JamWidgets.banner(JamProblem.Unplugged.title, "Bass stopped · YouTube plays as before")
        }
        JamWidgets.publish()
    }

    // ---------------------------------------------------------------- modes and settings

    fun pickInstrument(g: Boolean) {
        if (g == guitar) return
        guitar = g
        prefs()?.edit()?.putBoolean("guitar", g)?.apply()
        mode = prefs()?.getInt(if (g) "mode_g" else "mode_b", if (g) 0 else 1) ?: 0
        inputPick = prefs()?.getInt(if (g) "in_g" else "in_b", -1) ?: -1
        applyMode()
        applyInput()
        announce()
        JamWidgets.publish()
    }

    /** The input listened to now: 0 both, 1, 2 (see [inputPick]). */
    fun inputNow(): Int = when {
        inputPick >= 0 -> inputPick
        inputs >= 2 -> if (guitar) 2 else 1
        else -> 0
    }

    fun inputName(i: Int) = when (i) { 1 -> "input 1"; 2 -> "input 2"; else -> "both inputs" }

    /** The panel's Input choice for this instrument (-1 by itself). */
    fun pickInput(i: Int) {
        inputPick = i
        prefs()?.edit()?.putInt(if (guitar) "in_g" else "in_b", i)?.apply()
        applyInput()
    }

    private fun applyInput() {
        set(JamP.IN_CHANNEL, inputNow().toFloat())
        version++
    }

    fun pickMode(i: Int) {
        if (i !in modes.indices) return
        mode = i
        prefs()?.edit()?.putInt(if (guitar) "mode_g" else "mode_b", i)?.apply()
        applyMode()
        announce()
        JamWidgets.publish()
    }

    /** The mode's own board, then what the player changed on it last time. */
    private fun applyMode() {
        if (handle == 0L) return
        JamNative.nativeApplyPreset(handle, guitar, mode)
        val tw = tweaks()
        for ((i, v) in tw) JamNative.nativeSetParam(handle, i, v)
        JamNative.nativeGetAll(handle, params)
        version++
    }

    private fun tweakKey() = "tw_${if (guitar) "g" else "b"}_${current?.key ?: mode}"

    private fun tweaks(): Map<Int, Float> = prefs()?.getString(tweakKey(), null)?.split(';')?.mapNotNull {
        val kv = it.split('=')
        val i = kv.getOrNull(0)?.toIntOrNull()
        val v = kv.getOrNull(1)?.toFloatOrNull()
        if (i == null || v == null) null else i to v
    }?.toMap().orEmpty()

    /** The current mode differs from how it comes (the panel offers Reset). */
    val changed: Boolean get() { version; return tweaks().isNotEmpty() }

    /** A pedal or tone change on the current mode, kept for it. */
    fun tweak(i: Int, v: Float) {
        if (handle == 0L) return
        JamNative.nativeSetParam(handle, i, v)
        JamNative.nativeGetAll(handle, params)
        val tw = tweaks().toMutableMap()
        tw[i] = params[i]
        prefs()?.edit()?.putString(tweakKey(), tw.entries.joinToString(";") { "${it.key}=${it.value}" })?.apply()
        version++
    }

    fun resetMode() {
        prefs()?.edit()?.remove(tweakKey())?.apply()
        applyMode()
    }

    fun param(i: Int): Float { version; return params.getOrElse(i) { 0f } }
    fun on(i: Int): Boolean = param(i) > 0.5f

    fun setLevel(db: Float) {
        levelDb = db.coerceIn(-40f, 6f)
        prefs()?.edit()?.putFloat("level", levelDb)?.apply()
        set(JamP.LEVEL_DB, levelDb)
    }

    fun changeMusic(v: Float) {
        music = v.coerceIn(0f, 1f)
        prefs()?.edit()?.putFloat("music", music)?.apply()
        if (live) musicBus(true)
    }

    fun setCeiling(db: Float) {
        ceilingDb = db.coerceIn(-24f, -1f)
        prefs()?.edit()?.putFloat("ceiling", ceilingDb)?.apply()
        set(JamP.CEILING_DB, ceilingDb)
    }

    fun changeSpeakers(s: Int) {
        speakers = s.coerceIn(0, 2)
        prefs()?.edit()?.putInt("speakers", speakers)?.apply()
        set(JamP.SPEAKERS, speakers.toFloat())
    }

    fun pickOutput(context: Context, k: OutKind) {
        outPick = k
        prefs()?.edit()?.putString("out", k.name)?.apply()
        // (a new output means a new stream: the sound dips and comes back on the new one)
        if (live && !simulated) {
            JamNative.nativeStop(handle)
            route = JamDevices.route(context, k)
            if (!engineUp()) stop("output change failed")
        } else route = JamDevices.route(context, k)
    }

    /** Settings any engine run keeps (they live in the engine across streams too). */
    private fun pushGlobals() {
        set(JamP.LEVEL_DB, levelDb)
        set(JamP.CEILING_DB, ceilingDb)
        set(JamP.SPEAKERS, speakers.toFloat())
    }

    /** One engine setting, as it is (no tweak kept): the practice app's metronome, monitor, test notes. */
    fun set(i: Int, v: Float) {
        if (handle == 0L) return
        JamNative.nativeSetParam(handle, i, v)
        params[i] = v
    }

    // ---------------------------------------------------------------- what the practice app reads

    fun frame(): Long = if (handle == 0L) 0L else JamNative.nativeFrame(handle)
    fun sampleRate(): Float = if (handle == 0L) 48_000f else JamNative.nativeSampleRate(handle)
    fun roundTripFrames(): Int = if (handle == 0L) 0 else JamNative.nativeRoundTrip(handle)
    fun grid(out: DoubleArray) { if (handle != 0L) JamNative.nativeGrid(handle, out) }
    fun restartClick() { if (handle != 0L) JamNative.nativeRestartClick(handle) }
    fun onsets(cursor: LongArray, frames: LongArray, dbs: FloatArray): Int = if (handle == 0L) 0 else JamNative.nativeOnsets(handle, cursor, frames, dbs)
    fun testNote(midi: Float, atFrame: Long): Boolean = handle != 0L && JamNative.nativeTestNote(handle, midi, atFrame)
    fun curve(freqs: FloatArray, out: FloatArray) { if (handle != 0L) JamNative.nativeCurve(handle, freqs, out) }

    private val tunerOut = FloatArray(4)

    /** The tuner now (also fills [note]); between the instrument's lowest and highest. */
    fun tune(): JamNote? {
        if (handle == 0L || !live) return null
        val lo = if (guitar) 70f else 28f
        val hi = if (guitar) 1400f else 450f
        JamNative.nativeTuner(handle, lo, hi, tunerOut)
        val hz = tunerOut[0]
        val clarity = tunerOut[2]
        val n = if (hz > 0f && clarity >= 0.88f) noteOf(tunerOut[1], hz) else null
        note = n
        reads++
        return n
    }

    /** How many times the tuner has been read (the practice app counts new readings by it). */
    @Volatile var reads = 0L
        private set

    // ---------------------------------------------------------------- the readings, while playing

    private val m = FloatArray(JamP.M_COUNT)
    private val counters = LongArray(JamP.C_COUNT)
    private val measure = FloatArray(4)
    private var seenHowl = -1L
    private var seenClip = -1L
    private var lastMeasure = 0L
    private var polling = false
    /** The panel or the practice app is watching: the meters run at 30 a second, otherwise 8. */
    @Volatile var watching = 0

    private fun poll() {
        if (polling) return
        polling = true
        main.post(object : Runnable {
            override fun run() {
                if (!live) { polling = false; return }
                read()
                main.postDelayed(this, if (watching > 0) 33L else 125L)
            }
        })
    }

    private fun read() {
        JamNative.nativeMeters(handle, m)
        fun db(v: Float) = if (v <= 1e-6f) -120f else 20f * kotlin.math.log10(v)
        meters = JamMeters(db(m[JamP.M_IN_PEAK]), db(m[JamP.M_OUT_PEAK]), m[JamP.M_OUT_RMS_DB], -m[JamP.M_LIMIT_DB], -m[JamP.M_COMP_DB], m[JamP.M_GATE] > 0.5f, m[JamP.M_DUCK_DB], m[JamP.M_CPU])
        if (watching > 0) tune()
        val st = JamNative.nativeState(handle)
        if (st and JamP.S_DISCONNECTED != 0 || st and JamP.S_ERROR != 0) {
            // (a stream lost: once more on the same card, or stop if it is gone)
            val c = app
            stop("stream lost")
            if (c != null && JamDevices.input(c) != null) main.postDelayed({ start(c, "after a lost stream") }, 400L)
            else problem = JamProblem.Unplugged
            return
        }
        JamNative.nativeCounters(handle, counters)
        val howl = counters[JamP.C_HOWL]
        if (seenHowl >= 0 && howl > seenHowl) {
            problem = JamProblem.Feedback
            JamWidgets.banner(JamProblem.Feedback.title, "Turned down for a moment")
            main.postDelayed({ if (problem == JamProblem.Feedback) problem = null }, 6_000L)
        }
        seenHowl = howl
        val clip = counters[JamP.C_IN_CLIP]
        if (seenClip >= 0 && clip > seenClip + 40 && problem == null) {
            problem = JamProblem.Clipping
            main.postDelayed({ if (problem == JamProblem.Clipping) problem = null }, 8_000L)
        }
        seenClip = clip
        val now = SystemClock.uptimeMillis()
        if (!simulated && now - lastMeasure > 1_000L) {
            lastMeasure = now
            JamNative.nativeMeasure(handle, measure)
            if (measure[0] >= 0f && measure[1] >= 0f) {
                // string to speaker: the card's way in and out, the engine's 1 ms look-ahead
                latencyMs = measure[0] + measure[1] + 1f
            }
        }
    }

    // ---------------------------------------------------------------- YouTube and the OS around it

    /** YouTube's music a little under the instrument, on the same speakers, while it plays. */
    private fun musicBus(on: Boolean) {
        runCatching {
            if (on) {
                com.lumera.app.youtube.YtPlayback.setMusicLevel(music)
                val out = route?.takeIf { it.outKind == OutKind.Card }?.output
                com.lumera.app.youtube.YtPlayback.setAudioOutput(out)
            } else {
                com.lumera.app.youtube.YtPlayback.setMusicLevel(1f)
                com.lumera.app.youtube.YtPlayback.setAudioOutput(null)
            }
        }.onFailure { Log.w(TAG, "YouTube's level", it) }
    }

    private fun announce() {
        if (!live) return
        val name = current?.name ?: return
        JamWidgets.flash("${if (guitar) "Guitar" else "Bass"} · $name", mode)
    }

    private val NAMES = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")

    fun noteOf(midi: Float, hz: Float): JamNote {
        val r = midi.roundToInt()
        return JamNote(NAMES[((r % 12) + 12) % 12], r / 12 - 1, ((midi - r) * 100f).let { if (abs(it) < 0.05f) 0f else it }, midi, hz)
    }
}
