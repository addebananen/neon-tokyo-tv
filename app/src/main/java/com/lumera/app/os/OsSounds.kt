package com.lumera.app.os

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Process
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Neon Tokyo OS: one calm set of interface sounds for the whole system (Adrian, 2026-12-17:
 * "lugnt satisfying ljud", a sound for every kind of press). Cut from free CC0 packs by
 * tools/sounds/make_ui_sounds.py into app/src/os/assets/sounds/ui_*.wav: a felt tick as the
 * focus moves, a small water drop on OK, the drop lower on Back, a low swell as a panel opens
 * and falls as it closes, soft switch clicks, muted keys, and a low bump at the end of a row.
 *
 * Faint by design (his rule: OS sounds never loud), and off with the same switch as Home's
 * sounds. Only in the OS: the Google TV app never loads it.
 */
object OsSounds {
    enum class Kind(val file: String, val volume: Float) {
        Move("ui_move", 0.55f),
        Select("ui_select", 0.6f),
        Back("ui_back", 0.6f),
        Open("ui_open", 0.6f),
        Close("ui_close", 0.55f),
        On("ui_on", 0.6f),
        Off("ui_off", 0.6f),
        Key("ui_key", 0.6f),
        Delete("ui_delete", 0.6f),
        Edge("ui_edge", 0.5f),
        /** A guest at the door: two low round notes (tools/sounds/make_door_sound.py). */
        Door("ui_door", 0.6f),
    }

    /**
     * The sets the theme picker's Sound tab offers: the same sounds played a little lower and slower
     * (Warm), a little higher (Light), at half the level (Whisper), or not at all. The set itself
     * stays the approved one; only how it is played changes. Wood alone has sounds of its own (a
     * marimba played gently, made by tools/sounds/make_wood_sounds.py at the same loudness), in
     * the assets folder [set].
     */
    enum class Voice(val key: String, val title: String, val rate: Float, val gain: Float, val set: String? = null) {
        Soft("soft", "Soft", 1f, 1f),
        Wood("wood", "Wood", 1f, 1f, set = "wood"),
        Warm("warm", "Warm", 0.84f, 1f),
        Light("light", "Light", 1.12f, 0.85f),
        Whisper("whisper", "Whisper", 1f, 0.5f),
        Off("off", "Off", 1f, 0f);

        companion object {
            fun of(key: String?): Voice = values().firstOrNull { it.key == key } ?: Soft
        }
    }

    /** The voice the box plays its sounds in (box-wide, like the clock face). */
    @Volatile var voice: Voice = Voice.Soft
        private set
    /** The one the Sound tab's card in focus is trying, heard on every press until the picker closes. */
    @Volatile var trying: Voice? = null

    fun choose(context: Context, v: Voice) {
        voice = v
        context.applicationContext.getSharedPreferences("neon_os_sounds", Context.MODE_PRIVATE).edit().putString("voice", v.key).apply()
    }

    /** A short taste of [v]: the drop of OK, as the card that offers it settles in focus. */
    fun taste(v: Voice) {
        val was = trying
        trying = v
        play(Kind.Select)
        trying = was
    }

    // (made on OsWarm's thread as the process starts, or by whoever asks first: [pool] is set last
    // and volatile, so whoever sees it sees every id; the maps are not changed after)
    @Volatile private var pool: SoundPool? = null
    private val started = java.util.concurrent.atomic.AtomicBoolean(false)
    private val ids = HashMap<Kind, Int>()
    /** A voice's own sounds, by its assets folder (Wood). */
    private val setIds = HashMap<String, HashMap<Kind, Int>>()
    private val ready = HashSet<Int>()
    @Volatile private var app: Context? = null
    private var lastMove = 0L
    private var lastEdge = 0L
    /** When something played its own sound for this press, so the general one stays quiet. */
    @Volatile private var claimedAt = 0L

    // (played on a thread of its own: SoundPool.play can wait on the audio server, and on the
    // main thread every D-pad move paid that; run 454's journal: main 8.3 s in SoundPool._play,
    // the speed critic, round 9)
    private val player: Handler by lazy {
        Handler(OsLane("neon-sounds", Process.THREAD_PRIORITY_AUDIO).apply { start() }.looper)
    }

    /**
     * Loads the sounds once per process; cheap to call from every activity and service, and never
     * waits: a caller while another thread loads them goes on at once (the sounds play once they
     * are in). OsWarm loads them off the main thread as the process starts.
     */
    fun init(context: Context) {
        if (!NeonOs.active || pool != null || !started.compareAndSet(false, true)) return
        val c = context.applicationContext
        app = c
        voice = Voice.of(c.getSharedPreferences("neon_os_sounds", Context.MODE_PRIVATE).getString("voice", null))
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(ready) { ready += id } }
        for (k in Kind.values()) {
            runCatching { c.assets.openFd("sounds/${k.file}.wav").use { fd -> ids[k] = p.load(fd, 1) } }
        }
        for (set in Voice.values().mapNotNull { it.set }.distinct()) {
            val own = HashMap<Kind, Int>()
            for (k in Kind.values()) runCatching { c.assets.openFd("sounds/$set/${k.file}.wav").use { fd -> own[k] = p.load(fd, 1) } }
            setIds[set] = own
        }
        pool = p
    }

    fun play(kind: Kind, claim: Boolean = false) {
        val p = pool ?: return
        val c = app ?: return
        if (!com.lumera.app.launcher.HomeSounds.enabled(c)) return
        val now = SystemClock.uptimeMillis()
        if (claim) claimedAt = now
        when (kind) {
            // A held arrow patters softly instead of rattling
            Kind.Move -> { if (now - lastMove < 70) return; lastMove = now }
            // Pushing on at the end of a row bumps once, not on every repeat
            Kind.Edge -> { if (now - lastEdge < 400) return; lastEdge = now }
            else -> Unit
        }
        val v = trying ?: voice
        if (v.gain <= 0f) return
        val id = v.set?.let { setIds[it]?.get(kind) } ?: ids[kind] ?: return
        if (synchronized(ready) { id !in ready }) return
        val gain = kind.volume * v.gain
        val rate = v.rate
        player.post { runCatching { p.play(id, gain, gain, 1, 0, rate) } }
    }

    /**
     * The general sounds of an activity's keys, around its own handling: [handle] is the
     * activity's dispatch. Arrows tick when the focus moved and bump when nothing took them; OK
     * drops when released unless what was pressed made its own sound; Back drops lower.
     */
    fun around(event: KeyEvent, handle: (KeyEvent) -> Boolean): Boolean {
        if (pool == null) return handle(event)
        val before = claimedAt
        val handled = handle(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT ->
                if (event.action == KeyEvent.ACTION_DOWN) play(if (handled) Kind.Move else Kind.Edge)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (event.action == KeyEvent.ACTION_UP && handled && claimedAt == before) play(Kind.Select)
            KeyEvent.KEYCODE_BACK ->
                if (event.action == KeyEvent.ACTION_UP) play(Kind.Back)
        }
        return handled
    }
}
