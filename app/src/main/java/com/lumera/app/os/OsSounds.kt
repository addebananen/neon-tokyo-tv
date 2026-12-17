package com.lumera.app.os

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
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
    }

    private var pool: SoundPool? = null
    private val ids = HashMap<Kind, Int>()
    private val ready = HashSet<Int>()
    private var app: Context? = null
    private var lastMove = 0L
    private var lastEdge = 0L
    /** When something played its own sound for this press, so the general one stays quiet. */
    @Volatile private var claimedAt = 0L

    /** Loads the sounds once per process; cheap to call from every activity and service. */
    @Synchronized
    fun init(context: Context) {
        if (!NeonOs.active || pool != null) return
        val c = context.applicationContext
        app = c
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
        val id = ids[kind] ?: return
        if (synchronized(ready) { id !in ready }) return
        p.play(id, kind.volume, kind.volume, 1, 0, 1f)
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
