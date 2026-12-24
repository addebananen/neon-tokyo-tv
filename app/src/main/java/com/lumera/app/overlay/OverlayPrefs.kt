package com.lumera.app.overlay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings

/** The overlays' choices in Settings. */
object OverlayPrefs {
    private const val ACCESSIBILITY_DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
    private const val PREFS = "neon_overlay"
    private const val GESTURES = "gestures"
    private const val HUD_SECONDS = "hud_seconds"
    private const val HUD_ON_CONSOLE = "hud_on_console"
    private const val CONTROL_CENTER = "control_center"
    private const val NUMBER_KEYS = "number_keys"
    private const val SERVICE_WANTED = "service_wanted"

    /** How long the gaming HUD stays; 0 keeps it until it is put away. */
    val HUD_CHOICES = listOf(4, 6, 10, 0)

    // Neon Tokyo OS: through the app's own context, whose prefs folder is looked up once: each new
    // connection of the overlay service is a new context that checked the folder on disk again,
    // on the main thread (108 StrictMode reads in one CI health pass)
    private fun prefs(context: Context) =
        (if (com.lumera.app.os.NeonOs.active) context.applicationContext else context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun gestures(context: Context): Boolean = prefs(context).getBoolean(GESTURES, true)
    fun setGestures(context: Context, on: Boolean) = prefs(context).edit().putBoolean(GESTURES, on).apply()

    fun hudSeconds(context: Context): Int = prefs(context).getInt(HUD_SECONDS, 6)
    fun setHudSeconds(context: Context, seconds: Int) = prefs(context).edit().putInt(HUD_SECONDS, seconds).apply()

    fun hudOnConsole(context: Context): Boolean = prefs(context).getBoolean(HUD_ON_CONSOLE, false)
    fun setHudOnConsole(context: Context, on: Boolean) = prefs(context).edit().putBoolean(HUD_ON_CONSOLE, on).apply()

    /** Holding Home opens the Control Center. */
    fun controlCenter(context: Context): Boolean = prefs(context).getBoolean(CONTROL_CENTER, true)
    fun setControlCenter(context: Context, on: Boolean) = prefs(context).edit().putBoolean(CONTROL_CENTER, on).apply()

    /** The remote's number keys as shortcuts over any app: 1 sound, 2 equalizer and so on. */
    fun numberKeys(context: Context): Boolean = prefs(context).getBoolean(NUMBER_KEYS, true)
    fun setNumberKeys(context: Context, on: Boolean) = prefs(context).edit().putBoolean(NUMBER_KEYS, on).apply()

    /** True while the overlay service runs: the TV turned it on under Accessibility. */
    fun serviceOn(context: Context): Boolean {
        val me = ComponentName(context, NeonOverlayService::class.java).flattenToString()
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { it.equals(me, ignoreCase = true) }
    }

    /** WRITE_SECURE_SETTINGS was granted over ADB, so Neon Tokyo can switch the service itself. */
    fun canSwitch(context: Context): Boolean =
        context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /**
     * Once the owner granted WRITE_SECURE_SETTINGS, the service is kept on: the TV can drop it (an
     * update, a crash, a reset of Accessibility) and it comes straight back the next time Neon Home
     * or the TV starts, unless it was turned off in Neon Tokyo's own settings. Cheap enough for the
     * main thread: two settings reads, one write at most.
     */
    fun keepOn(context: Context): Boolean {
        if (!canSwitch(context) || serviceOn(context)) return false
        if (!prefs(context).getBoolean(SERVICE_WANTED, true)) return false
        return switchService(context, true)
    }

    /** Turns the service on or off, keeping every other accessibility service as it is. */
    fun switchService(context: Context, on: Boolean): Boolean = runCatching {
        prefs(context).edit().putBoolean(SERVICE_WANTED, on).apply()
        val resolver = context.contentResolver
        val me = ComponentName(context, NeonOverlayService::class.java).flattenToString()
        val list = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').filter { it.isNotBlank() && !it.equals(me, ignoreCase = true) }
        val next = if (on) list + me else list
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next.joinToString(":"))
        if (on) Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }.isSuccess

    /**
     * The TV's Accessibility page, where the service is switched on by hand: the service's own
     * page where the TV has one (Android 12 and later), else the list it sits in. The SDK hides
     * the action's name, so it is spelled out.
     */
    fun openAccessibility(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val own = Intent(ACCESSIBILITY_DETAILS)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(context, NeonOverlayService::class.java).flattenToString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (own.resolveActivity(context.packageManager) != null && runCatching { context.startActivity(own) }.isSuccess) return true
        }
        return runCatching {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }
}

/**
 * The console Neon Home just switched the TV to, so the overlays can say which one shows.
 * The TV's own input app shows it; [tvApp] is that app, to know when the console is in front.
 */
object ConsoleSession {
    data class Started(
        val name: String,
        val color: Long,
        val inputId: String,
        val inputLabel: String,
        val tvApp: String?,
        val at: Long
    )

    @Volatile
    var last: Started? = null
        private set

    fun started(context: Context, name: String, color: Long, inputId: String, inputLabel: String, open: Intent) {
        val tvApp = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.resolveActivity(open, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()
        last = Started(name, color, inputId, inputLabel, tvApp, SystemClock.uptimeMillis())
        NeonOverlayService.consoleStarted()
    }
}
