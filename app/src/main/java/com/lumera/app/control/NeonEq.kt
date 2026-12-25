package com.lumera.app.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import kotlin.math.ln
import kotlin.math.roundToInt

/** One sound of the equalizer: ten bands in dB, from 31 Hz to 16 kHz, and a night limiter. */
data class EqPreset(
    val id: String,
    val title: String,
    val detail: String,
    val group: EqGroup,
    val gains: FloatArray,
    val night: Boolean = false
) {
    val flat: Boolean get() = gains.all { it == 0f } && !night
}

enum class EqGroup(val title: String) { Off(""), Music("MUSIC"), Film("FILM & TV"), Speakers("SPEAKERS"), Surround("5.1 SURROUND") }

/** Where the sound goes now: each has its own preset, so the TV's speakers and the stereo never share one. */
enum class EqOutput(val title: String) {
    Tv("TV Speakers"), Bluetooth("Bluetooth"), Receiver("HDMI / ARC receiver"), Line("Line out / stereo"), Usb("USB audio")
}

/** The presets and the rules for them, apart from Android so the tests can read them. */
object EqRules {
    val BANDS = intArrayOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

    private fun g(vararg db: Number) = FloatArray(10) { db[it].toFloat() }

    val PRESETS: List<EqPreset> = listOf(
        EqPreset("off", "Off", "The sound as it comes", EqGroup.Off, g(0, 0, 0, 0, 0, 0, 0, 0, 0, 0)),
        // Music
        EqPreset("bass", "Bass Boost", "Deep, round low end", EqGroup.Music, g(6, 5.5, 4.5, 2.5, 0.5, 0, 0, 0, 0.5, 1)),
        EqPreset("synthwave", "Synthwave", "Warm bass, shining synths", EqGroup.Music, g(4.5, 4, 2, 0, -1, -0.5, 1, 2.5, 3.5, 4)),
        EqPreset("pop", "Pop", "Clear vocals, tight punch", EqGroup.Music, g(-1, 1, 3, 3.5, 2, 0, -0.5, 0.5, 1.5, 2)),
        EqPreset("rock", "Rock", "Kick, guitars and air", EqGroup.Music, g(4, 3, 1.5, -0.5, -1.5, -0.5, 1.5, 3, 3.5, 3.5)),
        EqPreset("hiphop", "Hip-Hop", "808s up front", EqGroup.Music, g(5.5, 5, 2.5, 1, -0.5, -0.5, 0.5, 1, 1.5, 2)),
        EqPreset("electronic", "Electronic", "Sub bass and sparkle", EqGroup.Music, g(5, 4, 1, 0, -1.5, 1, 0.5, 1.5, 4, 4.5)),
        EqPreset("jazz", "Jazz", "Warm and open", EqGroup.Music, g(3, 2, 1, 1.5, -1, -1, 0, 1, 2, 2.5)),
        EqPreset("classical", "Classical", "Wide, natural, gentle", EqGroup.Music, g(3, 2, 1, 0, 0, 0, -1, -0.5, 1.5, 2.5)),
        EqPreset("acoustic", "Acoustic", "Strings and voices close", EqGroup.Music, g(2, 2, 1.5, 0.5, 1, 1, 2, 2.5, 2, 1)),
        EqPreset("vocal", "Vocal", "The singer steps forward", EqGroup.Music, g(-2, -1.5, -1, 1, 3, 3.5, 3, 1.5, 0, -1)),
        // Film & TV
        EqPreset("cinema", "Cinema", "Big low end, clear speech", EqGroup.Film, g(4.5, 3.5, 2, 0, -0.5, 0.5, 1.5, 2, 1.5, 1)),
        EqPreset("dialogue", "Dialogue", "Voices clear over the music", EqGroup.Film, g(-3, -2.5, -1.5, 0, 2, 3.5, 4, 2.5, 0.5, -0.5)),
        EqPreset("night", "Night", "Quiet loud bits, keeps speech", EqGroup.Film, g(-4, -3, -1.5, 0, 1, 2, 2.5, 1.5, 0, -1), night = true),
        EqPreset("loudness", "Loudness", "Full sound at low volume", EqGroup.Film, g(5, 4, 2, 0, -1, -1, 0, 1, 3, 4)),
        // Speakers
        EqPreset("tvspeakers", "TV Speakers+", "Less boom, more clarity on small speakers", EqGroup.Speakers, g(-6, -3, 0.5, 1.5, 1, 1.5, 2.5, 2.5, 1.5, 1)),
        EqPreset("hifi", "Hi-Fi Stereo", "A gentle smile for good speakers", EqGroup.Speakers, g(2.5, 2, 1, 0, -0.5, -0.5, 0, 0.5, 1.5, 2)),
        EqPreset("bookshelf", "Bookshelf", "Fills in small speakers' low end", EqGroup.Speakers, g(1, 4, 3.5, 1.5, 0, 0, 0, 0.5, 1, 1)),
        EqPreset("headphones", "Headphones", "Balanced, never tiring", EqGroup.Speakers, g(2, 1.5, 0.5, 0, 0, -0.5, -1, -0.5, 0.5, 1)),
        // 5.1, for a receiver taking PCM: every channel gets the same curve
        EqPreset("s_cinema", "Surround Cinema", "For a 5.1 receiver: weight and clear centre", EqGroup.Surround, g(3.5, 3, 1.5, 0, 0, 1, 2, 1.5, 1, 0.5)),
        EqPreset("s_music", "Surround Music", "For a 5.1 receiver: wide and warm", EqGroup.Surround, g(2.5, 2, 1, 0, -0.5, 0, 0.5, 1, 2, 2.5)),
        EqPreset("s_night", "Surround Night", "For a 5.1 receiver: soft peaks, clear voices", EqGroup.Surround, g(-3, -2, -1, 0, 1, 2.5, 3, 1.5, 0, -1), night = true)
    )

    private val LINE_TYPES = setOf(AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE)

    fun preset(id: String?): EqPreset = PRESETS.firstOrNull { it.id == id } ?: PRESETS.first()

    /** What each output starts on before anyone picks: the TV's own speakers gain most from help. */
    fun defaultFor(output: EqOutput): String = "off"

    /**
     * Headroom so a boost never clips. With a limiter behind it (the whole-mix path) only a little
     * comes off, so a preset never sounds quieter than Off; without one most of the boost comes off.
     */
    fun headroom(p: EqPreset, limited: Boolean = false): Float =
        -(p.gains.maxOrNull() ?: 0f).coerceAtLeast(0f) * (if (limited) 0.35f else 0.8f)

    /** The gain of [p] at [hz], read off the ten bands on a log scale, for an equalizer with other bands. */
    fun gainAt(p: EqPreset, hz: Float): Float {
        if (hz <= BANDS.first()) return p.gains.first()
        if (hz >= BANDS.last()) return p.gains.last()
        val i = BANDS.indexOfLast { it <= hz }
        val a = ln(BANDS[i].toFloat()); val b = ln(BANDS[i + 1].toFloat())
        val t = ((ln(hz) - a) / (b - a)).coerceIn(0f, 1f)
        return p.gains[i] + (p.gains[i + 1] - p.gains[i]) * t
    }

    /** Which output wins when several are on: what you plugged in last beats the TV's own speakers. */
    fun output(types: Collection<Int>): EqOutput = when {
        types.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == 26 /* BLE headset */ || it == 27 /* BLE speaker */ } -> EqOutput.Bluetooth
        types.any { it == AudioDeviceInfo.TYPE_USB_DEVICE || it == AudioDeviceInfo.TYPE_USB_HEADSET } -> EqOutput.Usb
        types.any { it == AudioDeviceInfo.TYPE_HDMI_ARC || it == 29 /* eARC */ } -> EqOutput.Receiver
        types.any { it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == AudioDeviceInfo.TYPE_WIRED_HEADSET } -> EqOutput.Line
        // Optical and line outs are listed all the time: they only count when nothing else plays
        types.isNotEmpty() && types.all { it in LINE_TYPES } -> EqOutput.Line
        else -> EqOutput.Tv
    }
}

/**
 * The TV-wide equalizer, no root needed. Android lets an app put an effect on the TV's whole mix
 * (session 0), and on every player that announces its session (Spotify, ExoPlayer apps and our
 * own players do). Each output keeps its own preset, and the right one comes back by itself when
 * the sound moves from the TV's speakers to the stereo or a Bluetooth speaker.
 *
 * Sound sent as Dolby/DTS bitstream to a receiver never passes through Android's mixer, so no
 * app can shape it: there the receiver's own modes do the job.
 */
object NeonEq {
    private const val TAG = "NeonEq"
    private const val PREFS = "neon_eq"
    private val main = Handler(Looper.getMainLooper())

    private var context: Context? = null
    private val effects = HashMap<Int, AudioEffect>()
    /** Players that announced their sound: shaped one by one only while the whole mix can't be. */
    private val players = LinkedHashSet<Int>()
    private val own = ArrayDeque<Int>()
    private var output = EqOutput.Tv
    private var current: EqPreset = EqRules.PRESETS.first()

    /** Whether the TV took the whole-mix effect: null until tried, false when it refused it. */
    @Volatile
    var global: Boolean? = null
        private set

    /** Called whenever the output or the preset changes, for the panel. */
    var onChange: (() -> Unit)? = null

    val outputNow: EqOutput get() = output
    val presetNow: EqPreset get() = current

    /** The preset in use for the output playing now, also before the overlay service has started (OS Settings). */
    fun presetIn(c: Context): EqPreset = if (context != null) current else EqRules.preset(saved(c, output))

    private val sessions = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
            if (id <= 0) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> announced(id)
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> { players.remove(id); detach(id) }
            }
        }
    }

    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) = outputChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) = outputChanged()
    }

    /** From the always-on overlay service: listens for players and outputs, and puts the saved sound back. */
    fun start(c: Context) {
        if (context != null) return
        val app = c.applicationContext
        context = app
        ContextCompat.registerReceiver(
            app, sessions,
            IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            },
            ContextCompat.RECEIVER_EXPORTED
        )
        app.getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(devices, main)
        output = readOutput(app)
        current = EqRules.preset(saved(app, output))
        if (!current.flat) attach(0)
    }

    fun stop() {
        val c = context ?: return
        runCatching { c.unregisterReceiver(sessions) }
        c.getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(devices)
        effects.values.forEach { runCatching { it.release() } }
        effects.clear()
        context = null
    }

    /** Picks [id] for the output in use now, and the TV sounds that way at once. */
    fun pick(c: Context, id: String) {
        if (context == null) start(c)
        val app = c.applicationContext
        output = readOutput(app)
        current = EqRules.preset(id)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(output.name, current.id).apply()
        applyAll()
        onChange?.invoke()
    }

    /** One of our own players: it gets the sound too, the same way an announcing app does. */
    fun ownPlayer(c: Context, sessionId: Int) {
        if (sessionId <= 0) return
        main.post {
            if (context == null) start(c)
            // Old players of ours are long gone: their effects go, so a night of films never piles them up
            own.remove(sessionId)
            own.addLast(sessionId)
            while (own.size > OWN_KEPT) own.removeFirst().let { players.remove(it); detach(it) }
            announced(sessionId)
        }
    }

    private fun saved(c: Context, o: EqOutput): String =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(o.name, null) ?: EqRules.defaultFor(o)

    /**
     * The one output films and music actually play on now. A TV lists its optical and line outputs
     * all the time, and often routes media to the speakers and optical at once, so the plain list
     * says little: the same pick as the picture diagnostics, which leaves the always-there lines out.
     */
    private fun routed(c: Context): AudioDeviceInfo? =
        c.getSystemService(AudioManager::class.java)?.let { am ->
            runCatching { com.lumera.app.overlay.SignalProbe.mediaDevice(am) }.getOrNull()
        }

    private fun readOutput(c: Context): EqOutput = EqRules.output(listOfNotNull(routed(c)?.type))

    /** How many channels the output takes (2 for speakers, 6 or 8 for a surround receiver). */
    private fun channels(c: Context): Int =
        routed(c)?.channelCounts?.maxOrNull()?.coerceIn(2, 8) ?: 2

    /** Reads the output again: the panel calls it as it opens, routing can change with no device coming or going. */
    fun refresh() {
        main.post { outputChanged() }
    }

    private fun outputChanged() {
        val c = context ?: return
        val now = readOutput(c)
        if (now == output) {
            // (the panel opens: an effect the audio service has dropped since is made again)
            if (!current.flat) applyAll()
            return
        }
        output = now
        current = EqRules.preset(saved(c, now))
        Log.i(TAG, "Sound now on ${now.title}: ${current.title}")
        // The whole-mix effect was made for the last output's channels: made again for this one's
        // (and asked for again where the last output refused it: once was for good before)
        detach(0)
        global = null
        applyAll()
        onChange?.invoke()
    }

    private fun applyAll() {
        if (current.flat) {
            effects.values.forEach { runCatching { it.enabled = false } }
            return
        }
        if (!effects.containsKey(0) && global != false) attach(0)
        if (global != true) players.forEach { if (!effects.containsKey(it)) attach(it) }
        effects.entries.toList().forEach { (session, e) ->
            // (dead since the audio service started again: made anew, once: the speed critic, round 15)
            if (effects[session] === e && !shape(e, current)) {
                detach(session)
                if (session == 0) global = null
                attach(session)
            }
        }
        if (global == false) players.forEach { if (!effects.containsKey(it)) attach(it) }
    }

    /** A player said it is playing: shaped on its own only when the whole mix isn't, never both (that would double every boost). */
    private fun announced(session: Int) {
        players += session
        if (global != true) attach(session)
    }

    private fun attach(session: Int) {
        if (effects.containsKey(session)) {
            effects[session]?.let { shape(it, current) }
            return
        }
        val e = make(session)
        if (session == 0) {
            global = e != null
            // The whole mix is shaped now: the players' own effects go, or each boost would count twice
            if (e != null) players.forEach { detach(it) }
        }
        if (e == null) return
        effects[session] = e
        shape(e, current)
    }

    private fun detach(session: Int) {
        effects.remove(session)?.let { runCatching { it.release() } }
    }

    /** DynamicsProcessing first (ten bands and a limiter), the plain Equalizer when the TV has only that. */
    private fun make(session: Int): AudioEffect? {
        if (Build.VERSION.SDK_INT >= 28) {
            runCatching {
                // As many channels as the output has, so a 5.1 receiver's centre and surrounds are shaped too
                val n = context?.let { channels(it) } ?: 2
                val config = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, n,
                    true, EqRules.BANDS.size, false, 0, false, 0, true
                ).setPreferredFrameDuration(10f).build()
                return DynamicsProcessing(PRIORITY, session, config)
            }.onFailure { Log.w(TAG, "DynamicsProcessing refused on session $session: ${it.message}") }
        }
        return runCatching { Equalizer(PRIORITY, session) }
            .onFailure { Log.w(TAG, "Equalizer refused on session $session: ${it.message}") }
            .getOrNull()
    }

    /** Whether [e] took [p]. */
    private fun shape(e: AudioEffect, p: EqPreset): Boolean =
        runCatching {
            if (p.flat) {
                e.enabled = false
                return true
            }
            when (e) {
                is DynamicsProcessing -> {
                    val eq = DynamicsProcessing.Eq(true, true, EqRules.BANDS.size)
                    EqRules.BANDS.forEachIndexed { i, hz ->
                        val top = if (i + 1 < EqRules.BANDS.size) (hz * 1.41f) else 20_000f
                        eq.setBand(i, DynamicsProcessing.EqBand(true, top, p.gains[i]))
                    }
                    e.setPreEqAllChannelsTo(eq)
                    // Night: a firm limiter keeps explosions near speech; otherwise a soft one only catches clipping
                    val limiter = if (p.night) DynamicsProcessing.Limiter(true, true, 0, 2f, 120f, 8f, -18f, 6f)
                    else DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f)
                    e.setLimiterAllChannelsTo(limiter)
                    e.setInputGainAllChannelsTo(EqRules.headroom(p, limited = true))
                }
                is Equalizer -> {
                    val (lo, hi) = e.bandLevelRange.let { it[0].toInt() to it[1].toInt() }
                    for (b in 0 until e.numberOfBands) {
                        val hz = e.getCenterFreq(b.toShort()) / 1000f
                        // No input gain on this one: the headroom comes off every band instead
                        val mb = ((EqRules.gainAt(p, hz) + EqRules.headroom(p)) * 100f).roundToInt().coerceIn(lo, hi)
                        e.setBandLevel(b.toShort(), mb.toShort())
                    }
                }
            }
            e.enabled = true
        }.onFailure { Log.w(TAG, "Could not shape the sound: ${it.message}") }.isSuccess

    /** True when some sound is shaped now: the whole mix, or at least one player. */
    fun working(): Boolean = effects.values.any { runCatching { it.enabled }.getOrDefault(false) }

    private const val PRIORITY = Int.MAX_VALUE
    private const val OWN_KEPT = 3
}
