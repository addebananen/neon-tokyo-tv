package com.lumera.app.os

import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS: how the box rests. Its own screensaver is the system's (the theme picker's
 * Screensaver tab chooses what it plays; until now nothing on the SK3 made the system run it), and
 * three timers, as tvOS's General page has them:
 *
 * - Home goes quiet (the rows and the glass fade away over the film and a large clock): Neon's own.
 * - The screensaver starts: Android's screen time-out, which starts the dream on a TV.
 * - The box goes to sleep: Android's sleep time-out (and its "attentive" one where the firmware has it).
 *
 * The OS app is a privileged system app with WRITE_SECURE_SETTINGS, so it writes these itself;
 * where it can't (the plain app outside the module), each setter says so and changes nothing.
 */
object OsRest {
    private const val PREFS = "neon_os_rest"
    private const val TAG = "OsRest"

    /** Home goes quiet after this many seconds without a key (0 = never). */
    val quietChoices = listOf(60, 90, 180, 300, 0)

    /** The screensaver starts after this many minutes (0 = never). */
    val saverChoices = listOf(2, 5, 10, 15, 30, 60, 0)

    /** The box goes to sleep after this many minutes of rest (0 = never). */
    val sleepChoices = listOf(30, 60, 120, 240, 480, 0)

    const val QUIET_DEFAULT = 90

    /** Read again by whatever shows a timer, after each change. */
    var tick by mutableIntStateOf(0)
        private set

    /** How long Home waits with no key before it goes quiet, in ms (Long.MAX_VALUE = never). */
    @Volatile
    var quietMs: Long = QUIET_DEFAULT * 1000L
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val s = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("quiet_s", QUIET_DEFAULT)
        quietMs = if (s <= 0) Long.MAX_VALUE else s * 1000L
    }

    fun quietSeconds(context: Context): Int {
        load(context)
        return if (quietMs == Long.MAX_VALUE) 0 else (quietMs / 1000L).toInt()
    }

    fun setQuiet(context: Context, seconds: Int) {
        load(context)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("quiet_s", seconds).apply()
        quietMs = if (seconds <= 0) Long.MAX_VALUE else seconds * 1000L
        tick++
        Log.i(TAG, "home quiet after ${name(seconds, seconds = true)}")
    }

    /** Minutes before the screensaver starts, 0 when it never does. */
    fun saverMinutes(context: Context): Int = runCatching {
        val cr = context.contentResolver
        if (Settings.Secure.getInt(cr, "screensaver_enabled", 1) == 0) return@runCatching 0
        val ms = Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT, 15 * 60_000L)
        if (ms <= 0 || ms >= Int.MAX_VALUE) 0 else ((ms + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
    }.getOrDefault(15)

    fun setSaver(context: Context, minutes: Int): Boolean {
        val cr = context.contentResolver
        val ok = runCatching {
            if (minutes <= 0) {
                // Never: no screensaver, and the screen kept on until the box sleeps
                Settings.Secure.putInt(cr, "screensaver_enabled", 0)
                Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, Int.MAX_VALUE)
            } else {
                Settings.Secure.putInt(cr, "screensaver_enabled", 1)
                Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, minutes * 60_000)
            }
            true
        }.getOrElse { Log.w(TAG, "screensaver time not written: ${it.message}"); false }
        tick++
        Log.i(TAG, "screensaver after ${name(minutes)}${if (ok) "" else " (not allowed)"}")
        return ok
    }

    /** Minutes of rest before the box goes to sleep, 0 when it never does. */
    fun sleepMinutes(context: Context): Int = runCatching {
        val ms = Settings.Secure.getLong(context.contentResolver, "sleep_timeout", -1L)
        if (ms <= 0) 0 else ((ms + 30_000L) / 60_000L).toInt().coerceAtLeast(1)
    }.getOrDefault(0)

    fun setSleep(context: Context, minutes: Int): Boolean {
        val cr = context.contentResolver
        val ms = if (minutes <= 0) -1 else minutes * 60_000
        val ok = runCatching {
            Settings.Secure.putInt(cr, "sleep_timeout", ms)
            // The firmware's own "turn off when inactive" timer, where it keeps one, follows (it
            // sends a box asleep even under a film left playing, which is what this is for)
            val attentive = Settings.Secure.getString(cr, "attentive_timeout")
            if (attentive != null && (attentive.toLongOrNull() ?: 0L) != 0L) {
                Settings.Secure.putInt(cr, "attentive_timeout", if (minutes <= 0) -1 else maxOf(ms, 60 * 60_000))
            }
            true
        }.getOrElse { Log.w(TAG, "sleep time not written: ${it.message}"); false }
        tick++
        Log.i(TAG, "sleep after ${name(minutes)}${if (ok) "" else " (not allowed)"}")
        return ok
    }

    /**
     * Neon's screensaver is the one the system runs, from Home's first start on the box (OS only).
     * Once: a change the owner makes in Android's own page afterwards is left alone, unless it
     * points at another app that has since gone.
     */
    fun ensure(context: Context) {
        // (the box's alone: on a TV the owner chose its screensaver in the TV setup, and an update
        // of the app never takes it over)
        if (!NeonOs.box) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val ours = com.lumera.app.dream.NeonDreamService.component(app.packageName)
        val cr = app.contentResolver
        val now = runCatching { Settings.Secure.getString(cr, "screensaver_components") }.getOrNull()
        val taken = prefs.getBoolean("dream_taken", false)
        val elsewhere = now != null && now.isNotBlank() && !now.contains(app.packageName) && taken &&
            runCatching { app.packageManager.getPackageInfo(now.substringBefore('/'), 0) }.isSuccess
        if (now?.contains(ours) == true || elsewhere) return
        runCatching {
            Settings.Secure.putString(cr, "screensaver_components", ours)
            Settings.Secure.putString(cr, "screensaver_default_component", ours)
            Settings.Secure.putInt(cr, "screensaver_activate_on_sleep", 1)
            if (!taken) {
                Settings.Secure.putInt(cr, "screensaver_enabled", 1)
                // A box out of the box rests after 15 minutes and sleeps after 4 hours, unless set already
                val off = Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT, -1L)
                if (off <= 0 || off < 60_000L) Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, 15 * 60_000)
            }
            prefs.edit().putBoolean("dream_taken", true).apply()
            Log.i(TAG, "screensaver is Neon's (was ${now ?: "none"})")
        }.onFailure { Log.w(TAG, "screensaver not set: ${it.message}") }
    }

    /** The box's own words for a time: "90 seconds", "5 minutes", "1 hour", "Never". */
    fun name(value: Int, seconds: Boolean = false): String = when {
        value <= 0 -> "Never"
        seconds && value % 60 == 30 && value > 30 -> "${value / 60}\u00BD minutes"
        seconds && value % 60 != 0 -> "$value seconds"
        seconds -> name(value / 60)
        value < 60 -> if (value == 1) "1 minute" else "$value minutes"
        value % 60 == 0 -> (value / 60).let { if (it == 1) "1 hour" else "$it hours" }
        else -> "${value / 60} h ${value % 60} min"
    }

    /** True when the box may write the system's settings (the OS app as a privileged system app). */
    fun canWrite(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED
}
