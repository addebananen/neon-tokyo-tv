package com.lumera.app.assist

import android.app.AlarmManager
import android.content.Context
import android.os.Handler
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.overlay.OverlayWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * The island's clock and its window. Nothing stands over a film but for a moment: a timer shows
 * as it is set, as a key is pressed, and its last minute; the calendar's next thing once, as it
 * nears. On Home they stay. With nothing to show there is no window and no ticking, only one
 * look at the time the next thing falls on.
 */
internal class IslandKeeper(private val service: Context, private val handler: Handler, private val scope: CoroutineScope) {
    private var window: OverlayWindow? = null
    private var watch: Job? = null
    @Volatile private var keyAt = 0L
    private val told = HashMap<String, Long>()
    private var whose: String? = null
    @Volatile private var knew: List<Event> = emptyList()
    /** What the processor is woken for now, 0 for nothing. */
    private var rungAt = 0L
    private val alarms = service.getSystemService(AlarmManager::class.java)
    private val tick = Runnable { look() }
    private val rings = AlarmManager.OnAlarmListener { rungAt = 0L; look() }

    fun start() {
        Assist.attach(service)
        PcLink.start(service)
        AssistTimers.onChange = { soon() }
        // (read every quarter of an hour: the ears only hear of it when something new stands there)
        Calendars.onChange = { soon(); val e = Calendars.events; if (e != knew) { knew = e; Assist.learnSoon() } }
        watch = scope.launch { snapshotFlow { Assist.face }.collect { look() } }
        handler.postDelayed(tick, 6_000L)
    }

    fun stop() {
        AssistTimers.onChange = null
        Calendars.onChange = null
        handler.removeCallbacks(tick)
        runCatching { alarms?.cancel(rings) }
        rungAt = 0L
        watch?.cancel()
        window?.close()
        window = null
        Assist.detach()
        PcLink.stop()
    }

    fun soon() { handler.removeCallbacks(tick); handler.post(tick) }

    /** Another screen came forward. */
    fun moved() = soon()

    private fun look() {
        handler.removeCallbacks(tick)
        val now = System.currentTimeMillis()
        AssistTimers.due(service, now).forEach { t ->
            // (a box that was off as it fell: kept among the notices, no bell hours late)
            if (now - t.at < LATE_MS) Assist.due(t) else com.lumera.app.os.OsNotices.add(service, Glyph.Bell, Assist.told(t), null)
        }
        val profile = HomeProfiles.get(service).active()
        if (profile.id != whose) { whose = profile.id; told.clear(); Calendars.refresh(service, profile.id, force = true, now = now) } else Calendars.refresh(service, profile.id, now = now)
        Island.accent = profile.style.look.accent
        (Assist.guest ?: AssistPrefs.voice(service, profile.id)).let { if (it != Island.voice) Island.voice = it }
        val home = NeonOverlayService.screenInFront?.endsWith("NeonHomeActivity") == true
        val drops = ArrayList<Drop>()
        for (t in AssistTimers.timers) {
            val left = t.left(now)
            if (!(home || now - t.from < SEEN_MS || left < LAST_MS || now - keyAt < KEY_MS)) continue
            drops += Drop("t${t.id}", AssistWords.left(left), t.label?.let { AssistWords.up(it) }, t.share(now), left < LAST_MS)
        }
        val ahead = AssistPrefs.ahead(service, profile.id)
        val at0 = ZonedDateTime.now()
        val next = if (ahead > 0) Calendars.next(at0) else null
        // (two that begin together are both told of)
        for (next in if (ahead > 0) Calendars.near(at0, ahead * 60_000L).ifEmpty { listOfNotNull(next) } else emptyList()) {
            val at = next.from.toInstant().toEpochMilli()
            val left = at - now
            if (left <= ahead * 60_000L) {
                val k = "${next.title}@$at"
                val since = told.getOrPut(k) {
                    Log.i("NeonAssist", "the calendar's next thing in ${left / 60_000} min")
                    com.lumera.app.os.OsNotices.add(service, Glyph.Calendar, next.title, AssistWords.clock(next.from))
                    now
                }
                if (home || now - since < CALM_MS || left < LAST_MS || now - keyAt < KEY_MS) {
                    val mins = ((left + 59_999) / 60_000).toInt()
                    drops += Drop(k, if (mins <= 1) (if (java.util.Locale.getDefault().language == "sv") "nu" else "now") else "$mins min", next.title, left.toFloat() / (ahead * 60_000L), left < 3 * LAST_MS, day = true, date = next.from.dayOfMonth)
                }
            }
        }
        if (drops.isNotEmpty() || Island.drops.isEmpty() || window == null) Island.drops = drops
        show(drops.isNotEmpty() || Assist.open)
        // the next look: each second while something shows that counts, else when something falls due
        val dues = ArrayList<Long>()
        AssistTimers.all.firstOrNull()?.let { dues += it.at - now }
        AssistTimers.timers.firstOrNull()?.let { dues += it.at - LAST_MS - now }
        Calendars.againAt.takeIf { it > 0 }?.let { dues += it - now }
        next?.let { dues += it.from.toInstant().toEpochMilli() - ahead * 60_000L - now; dues += it.from.toInstant().toEpochMilli() - LAST_MS - now }
        val soonest = dues.filter { it > 0 }.minOrNull()
        val wait = when {
            drops.any { !it.day } -> 1_000L - now % 1_000L + 12L
            drops.isNotEmpty() -> 5_000L
            else -> (soonest ?: 15 * 60_000L).coerceIn(250L, 15 * 60_000L)
        }
        handler.postDelayed(tick, wait)
        // (a sleeping box is woken for it: a handler's clock sleeps with the processor)
        val at = AssistTimers.all.firstOrNull()?.at ?: 0L
        // (set once, not anew at each second it counts)
        if (at != rungAt) runCatching {
            alarms?.cancel(rings)
            if (at > 0L) alarms?.setExact(AlarmManager.RTC_WAKEUP, at, "neon-island", rings, handler)
            rungAt = at
        }
    }

    private fun show(on: Boolean) {
        val w = window
        if (on) {
            if (w?.isShowing == true) return
            w?.close()
            val n = OverlayWindow(service, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL, exitMs = 560L, align = Alignment.TopCenter) { shown -> AssistIslandUi(shown) }
            window = n
            if (!n.show()) window = null
        } else w?.hide { if (window === w) { window = null; Island.drops = emptyList() } }
    }

    private var eaten = 0

    /** From the keys' own thread: true when the press was the assistant's. */
    fun key(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        val code = e.keyCode
        if (down) Assist.lastKey = android.os.SystemClock.elapsedRealtime()
        if (down && e.repeatCount == 0 && AssistTimers.any) { val was = keyAt; keyAt = System.currentTimeMillis(); if (keyAt - was > KEY_MS / 2) soon() }
        Learning.take?.let { take ->
            // (the button is being shown to the box: whichever is pressed, but not the ones one steers by)
            if (code in STEERS) return false
            if (down && e.repeatCount == 0) handler.post { take(code) }
            return true
        }
        if (Assist.isKey(service, code)) {
            if (down && e.repeatCount == 0) handler.post { Assist.press() } else if (!down) handler.post { Assist.release() }
            return true
        }
        if (!down && eaten == code) { eaten = 0; return true }
        if (!down || !Assist.up) return false
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BUTTON_A
        val back = code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_BUTTON_B
        if (Assist.rings && (ok || back) || (Assist.listens || Assist.speaks) && back) {
            eaten = code
            handler.post { if (!Assist.stopRinging()) Assist.close() }
            return true
        }
        // (an answer one has read already goes with the same Back that does what Back does)
        if (back && e.repeatCount == 0) handler.post { Assist.close() }
        return false
    }

    companion object {
        private const val SEEN_MS = 6_000L
        private const val CALM_MS = 10_000L
        private const val LAST_MS = 60_000L
        private const val KEY_MS = 4_000L
        private const val LATE_MS = 10 * 60_000L
        private val STEERS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_ESCAPE)
    }
}

/** Settings waits for the remote's talk button to be pressed once. */
internal object Learning { @Volatile var take: ((Int) -> Unit)? = null }
