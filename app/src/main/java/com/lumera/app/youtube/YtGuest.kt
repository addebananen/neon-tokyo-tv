package com.lumera.app.youtube

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: guest mode. Someone else borrows the remote: YouTube is asked as nobody (no
 * account, so no history, likes or searches reach the owner's), and what this TV itself keeps
 * (Continue watching, History, Listen again, likes, lists, follows, searches) goes to a set of its
 * own, empty at the start and thrown away at the end. The owner's own set is not touched, and not
 * shown. It ends from the Account tab, when the box sleeps, after twelve hours, or with a restart
 * of the box (gap critic, 25 Dec: a guest's evening was the owner's history the morning after).
 */
internal object YtGuest {
    private const val PREFS = "yt_guest"
    private const val PRE = "guest_"
    private const val LONGEST_MS = 12L * 3_600_000

    /** The sets a guest has of their own (their names in the app's preferences). */
    private val SETS = listOf("yt_local_resume", "yt_local_lists", "yt_follows", "yt_series", "yt_shows", "yt_session", "yt_music_listens", "yt_reminders", "yt_evening", YtShortsSeen.PREFS, YtLetGo.PREFS, YtDropped.PREFS, YtHabits.PREFS, YtPassed.PREFS, YtShelves.PREFS, YtNewMusic.PREFS, YtLooked.PREFS, YtMarks.PREFS, YtMine.PREFS, YtFrames.PREFS)

    private val _on = MutableStateFlow(false)
    /** A guest has the TV: true once the account and what is kept have both changed over. */
    val on: StateFlow<Boolean> = _on.asStateFlow()

    /** Changing over now: an account that comes or goes meanwhile is this one's doing. */
    @Volatile var turning = false
        private set

    /** Which set is read and written; turned before [on] says so. */
    @Volatile private var guests = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    @Volatile private var app: Context? = null
    private var sleep: BroadcastReceiver? = null

    /** The preferences called [name], the guest's own while one has the TV. */
    fun prefs(context: Context, name: String): SharedPreferences = context.getSharedPreferences(key(name), Context.MODE_PRIVATE)

    /** [name], as the guest's own is called while one has the TV. */
    fun key(name: String): String = if (guests) PRE + name else name

    /** A guest's things are read and written (from the first moment, before [on] says so). */
    fun has(): Boolean = guests

    /** At the app's start, before the account or anything kept is read: a guest from before a restart of the app goes on, one from before the box's own is over. */
    fun wake(context: Context) {
        if (app != null || !com.lumera.app.os.NeonOs.active) return
        val ctx = context.applicationContext
        app = ctx
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean("on", false)) {
            // (an evening that ended before the owner's account was found again: given back now; the box
            // had taken the owner for signed out from then on, critic of the signed-in evening)
            p.getString("who", null)?.let { who ->
                turning = true
                scope.launch { lock.withLock { try {
                    // (forgotten once someone is signed in; else kept, and tried again at the next start)
                    val back = YtEngine.who() != null || YtEngine.asAgain(who) != null
                    Log.i("NeonYouTube", "guest: the owner's account ${if (back) "back" else "not found, tried again at the next start"}")
                    if (back) p.edit().clear().apply()
                } finally { turning = false } } }
            }
            return
        }
        guests = true
        _on.value = true
        val over = p.getInt("boot", 0) != boots(ctx) || System.currentTimeMillis() - p.getLong("at", 0L) !in 0..LONGEST_MS
        Log.i("NeonYouTube", "guest: from before the restart, ${if (over) "over now" else "goes on"}")
        scope.launch { lock.withLock { if (over) turn(ctx, false, "the box restarted") else { YtEngine.asNobody(); listen(ctx); limit(ctx) } } }
    }

    /** Waits for a change-over begun to be done, so the account read next is the right one. */
    suspend fun settled() = lock.withLock { }

    fun start(why: String = "asked for") { val ctx = app ?: return; scope.launch { lock.withLock { if (!_on.value) turn(ctx, true, why) } } }

    fun end(why: String = "asked for") { val ctx = app ?: return; scope.launch { lock.withLock { if (_on.value) turn(ctx, false, why) } } }

    private suspend fun turn(ctx: Context, to: Boolean, why: String) {
        turning = true
        try {
            // (a party is whoever's it was: its room, its guests' songs and what it heard end with the
            // change; function critic round 45 found the owner's party playing on into a guest's evening)
            if (YtParty.info.value != null) { Log.i("NeonYouTube", "guest: the party ends with the change"); YtParty.stop() }
            YtParty.overSeen()
            // (the place in what plays goes to whoever watched it; a guest's own stops with them)
            if (to) YtPlayback.saveForGuest() else YtPlayback.stop()
            val flag = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (to) {
                wipe(ctx)
                YtSettings.get(ctx).forGuest()
                val who = YtEngine.who()
                // (written before the account goes, and on the disk by then: an app closed half way, or a
                // plug pulled, finds who to give it back to)
                withContext(Dispatchers.IO) { flag.edit().putBoolean("on", true).putString("who", who).putLong("at", System.currentTimeMillis()).putInt("boot", boots(ctx)).commit() }
                YtEngine.asNobody()
                guests = true
                turned()
                withContext(Dispatchers.IO) { YtAhead.turned(ctx, true) }
                listen(ctx)
                limit(ctx)
            } else {
                guests = false
                turned()
                withContext(Dispatchers.IO) { YtAhead.turned(ctx, false) }
                // (who it was is forgotten only once they are back: [wake] tries again)
                val who = flag.getString("who", null)
                val back = who == null || YtEngine.asAgain(who) != null
                flag.edit().clear().apply { if (!back) putString("who", who) }.apply()
                if (!back) Log.w("NeonYouTube", "guest: the owner's account was not found, tried again at the next start")
                wipe(ctx)
                sleep?.let { r -> runCatching { ctx.unregisterReceiver(r) } }
                sleep = null
                limit?.cancel()
                limit = null
            }
            _on.value = to
            Log.i("NeonYouTube", "guest: ${if (to) "has the TV" else "gone, what they left thrown away"} ($why)")
        } finally {
            turning = false
        }
    }

    /** Everything kept in memory of the one is let go, for the other's to be read. */
    private fun turned() {
        // (what still waits to be written goes to whoever it was of, before it is read or wiped)
        YtKeep.now()
        LocalResume.turned()
        YtLocalLists.turned()
        YtDropped.turned()
        YtHabits.turned()
        YtPassed.turned()
        YtShelves.turned()
        YtFollows.turned()
        YtSeries.turned()
        YtShortsSeen.turned()
        MusicListens.turned()
        YtTastes.over()
        YtNewMusic.turned()
        YtMarks.turned()
        YtMine.turned()
        YtFrames.turned()
        YtLastFrame.turned()
        YtSession.turned()
        YtEvening.turned()
        YtPlayback.evening(emptyList())
        YtPlayback.settingsTurned()
        YtReminders.turned()
        com.lumera.app.launcher.YtShelf.forget()
    }

    private fun wipe(ctx: Context) {
        SETS.forEach { ctx.getSharedPreferences(PRE + it, Context.MODE_PRIVATE).edit().clear().apply() }
        YtSettings.get(ctx).wipeGuest()
        YtSession.wipe(ctx, PRE)
    }

    /** The box going to sleep ends the guest's evening. */
    private fun listen(ctx: Context) {
        if (sleep != null) return
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { end("the box went to sleep") } }
        ContextCompat.registerReceiver(ctx, r, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_EXPORTED)
        sleep = r
    }

    /** Twelve hours are over on a box that never slept too (function critic round 44). */
    private fun limit(ctx: Context) {
        limit?.cancel()
        val from = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("at", System.currentTimeMillis())
        limit = scope.launch {
            // (by the clock, looked at now and then: a wait of hours stands still while the box dozes)
            while (System.currentTimeMillis() - from in 0..LONGEST_MS) kotlinx.coroutines.delay(5 * 60_000L)
            limit = null
            end("twelve hours are over")
        }
    }
    private var limit: kotlinx.coroutines.Job? = null

    private fun boots(ctx: Context): Int = runCatching { Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, 0) }.getOrDefault(0)
}
