package com.lumera.app.tvtune

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.app.PendingIntent
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.lumera.app.data.update.UpdateInstallReceiver
import com.lumera.app.dream.NeonDreamService
import com.lumera.app.launcher.NeonHomeSwitch
import com.lumera.app.siri.ShizukuBridge
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * "Optimize TV": the TV setup script's steps (tv-setup/neon-tv.ps1), run on the TV itself with no
 * computer. The shell part goes through Shizuku, the owner-installed helper the Siri Remote
 * self-start already uses: the owner starts it once on the TV with Wireless debugging, allows Neon,
 * and Neon asks it to run the same `pm` / `settings` / `cmd` lines the script sends over ADB.
 *
 * Every step can be turned off again. What a step changed is kept here (the TV's own values from
 * before, the packages it turned off), so turning it off, or Undo all, puts the TV back. Nothing
 * is uninstalled: packages are only disabled for the user, which a factory reset also undoes.
 *
 * Everything that talks to Shizuku blocks: call it off the main thread.
 */
object TvTune {
    private const val TAG = "NeonTvTune"
    private const val PREFS = "tv_tune"
    private const val ORIG_HOME = "orig_home"
    private const val ORIG = "orig."
    private const val DISABLED = "disabled"

    const val SHIZUKU = "moe.shizuku.privileged.api"
    /** The Shizuku build with Android TV support: a remote-friendly pairing screen and start on boot. */
    const val SHIZUKU_TV_RELEASES = "https://api.github.com/repos/thedjchi/Shizuku/releases/latest"

    /** Never turned off, whatever a list says: inputs, remote, Wi-Fi, updates, Play, voice, casting. */
    val PROTECTED = setOf(
        "com.tcl.tv", "com.tcl.tvinput", "com.tcl.suspension", "com.tcl.ttvs",
        "com.tcl.providers.config", "com.tcl.initsetup", "com.tcl.tcl_bt_rcu_service", "com.tcl.autopair",
        "com.google.android.tv.remote.service", "com.google.android.gms", "com.google.android.gsf",
        "com.android.vending", "com.android.location.fused", "com.google.android.katniss",
        "com.google.android.apps.mediashell", "com.spocky.projengmenu", "com.neontokyo.tv", SHIZUKU
    )

    /** Bloat nothing depends on, the same list as the setup script. Each only if this TV has it. */
    val BLOAT = listOf(
        "com.tcl.guard" to "TCL Safety Guard",
        "com.tcl.browser" to "TCL browser",
        "com.tcl.waterfall.overseas" to "TCL Channel (ads)",
        "com.tcl.tv.tclhome_passive" to "TCL Home smart home",
        "com.tcl.dashboard" to "TCL dashboard",
        "com.google.android.feedback" to "Google feedback",
        "com.google.android.play.games" to "Play Games"
    )

    /** The Google TV home screen and its shop, where the ads live. Off only once Neon Home is Home. */
    val STOCK_HOME = listOf("com.google.android.apps.tv.launcherx", "com.google.android.videos")
    private const val SETUP_HOME = "com.google.android.tungsten.setupwraith"

    private const val FAST = "0.5"
    private val SCALES = listOf("window_animation_scale", "transition_animation_scale")

    enum class Engine {
        /** Shizuku is not on the TV. */
        Missing,
        /** Installed but not started (or stopped by a restart without start on boot). */
        Stopped,
        /** Running, Neon not allowed yet. */
        NotAllowed,
        Ready
    }

    fun engine(ctx: Context): Engine = when {
        ShizukuBridge.granted() -> Engine.Ready
        ShizukuBridge.available() -> Engine.NotAllowed
        installed(ctx, SHIZUKU) -> Engine.Stopped
        else -> Engine.Missing
    }

    /** What the TV looks like now, for the page. Null fields: can't tell without Shizuku. */
    data class State(
        val bloatFound: Int = 0,
        val bloatOff: Int = 0,
        val neonHome: Boolean = false,
        val fastMenus: Boolean = false,
        val neonDream: Boolean = false
    ) {
        val debloated get() = bloatFound > 0 && bloatOff >= bloatFound
    }

    fun read(ctx: Context): State {
        val cr = ctx.contentResolver
        val scales = SCALES.map { Settings.Global.getString(cr, it) }
        val fast = scales.all { it?.toFloatOrNull() == 0.5f }
        val home = isNeonHome(ctx)
        val dream = (runCatching { Settings.Secure.getString(cr, "screensaver_components") }.getOrNull()
            ?: sh("settings get secure screensaver_components")).orEmpty().contains(dreamComponent(ctx))
        val all = packages("") ?: return State(neonHome = home, fastMenus = fast, neonDream = dream)
        val off = packages("-d").orEmpty()
        val found = BLOAT.map { it.first }.filter { it in all }
        return State(found.size, found.count { it in off }, home, fast, dream)
    }

    // --- the steps ---------------------------------------------------------------------------

    /** Turns the bloat off (on = true) or back on. Returns a line for the page. */
    fun debloat(ctx: Context, on: Boolean): String {
        val all = packages("") ?: return NO_ENGINE
        val off = packages("-d").orEmpty()
        val present = BLOAT.filter { it.first in all }
        if (present.isEmpty()) return "None of the known bloat is on this TV"
        var changed = 0
        for ((pkg, _) in present) {
            if (on && pkg !in off && disable(ctx, pkg)) changed++
            if (!on && pkg in off && enable(ctx, pkg)) changed++
        }
        return if (on) "Turned off $changed of ${present.size} bloat apps" else "Turned $changed bloat apps back on"
    }

    /**
     * Neon Home on the Home button, with the Google TV home screen (and its ads) turned off; or
     * the TV's own home screen back.
     */
    fun neonHome(ctx: Context, on: Boolean): String {
        if (!ShizukuBridge.granted()) return NO_ENGINE
        val neon = homeComponent(ctx)
        val prefs = prefs(ctx)
        if (on) {
            val now = resolveHome()
            if (prefs.getString(ORIG_HOME, null) == null && now != null && !now.startsWith(ctx.packageName)) {
                prefs.edit().putString(ORIG_HOME, now).apply()
            }
            NeonHomeSwitch.setEnabled(ctx, true)
            for (p in STOCK_HOME) if (installed(ctx, p)) disable(ctx, p)
            sh("cmd package set-home-activity $neon")
            if (resolveHome()?.startsWith(ctx.packageName) != true) {
                // the Google TV setup screen grabs Home once the home screen is off
                disable(ctx, SETUP_HOME)
                sh("cmd package set-home-activity $neon")
            }
            return if (isNeonHome(ctx)) "Neon Home is the home screen. The Google TV home screen and its ads are off"
            else "The TV kept its own home screen: ${resolveHome() ?: "unknown"}"
        }
        for (p in STOCK_HOME + SETUP_HOME) if (isDisabled(p)) enable(ctx, p)
        val back = prefs.getString(ORIG_HOME, null)?.takeIf { !it.startsWith(ctx.packageName) } ?: stockHome(ctx)
        if (back != null) sh("cmd package set-home-activity $back")
        NeonHomeSwitch.setEnabled(ctx, false)
        prefs.edit().remove(ORIG_HOME).apply()
        return "The TV's own home screen is back" + (back?.let { " ($it)" } ?: "")
    }

    /** Menus and app switches at half the animation time; the animations inside apps stay as they are. */
    fun fastMenus(ctx: Context, on: Boolean): String {
        if (!ShizukuBridge.granted()) return NO_ENGINE
        for (k in SCALES) {
            if (on) {
                remember(ctx, "global", k)
                sh("settings put global $k $FAST")
            } else {
                restore(ctx, "global", k, default = "1.0")
            }
        }
        return if (on) "Menus and app switches now take half the time" else "Menu animations are back to the TV's own speed"
    }

    /** The Neon Tokyo night screensaver (Google TV only lists its own Ambient mode, so it is set here). */
    fun neonDream(ctx: Context, on: Boolean): String {
        if (!ShizukuBridge.granted()) return NO_ENGINE
        if (on) {
            remember(ctx, "secure", "screensaver_components")
            remember(ctx, "secure", "screensaver_enabled")
            sh("settings put secure screensaver_components ${dreamComponent(ctx)}")
            sh("settings put secure screensaver_enabled 1")
            return "Screensaver: Neon Tokyo night. It starts after the TV's usual idle time"
        }
        restore(ctx, "secure", "screensaver_components", default = null)
        restore(ctx, "secure", "screensaver_enabled", default = null)
        return "The TV's own screensaver is back"
    }

    /** Frees space the apps keep as cache: they fill it again as they need it. */
    fun trimCaches(): String {
        if (!ShizukuBridge.granted()) return NO_ENGINE
        val before = freeMb()
        sh("pm trim-caches 999G")
        val after = freeMb()
        return if (before != null && after != null && after > before) "Cleared ${after - before} MB of app caches"
        else "App caches cleared"
    }

    /**
     * Compiles the installed apps ahead of time, the way the TV does at night when it is idle and
     * plugged in, which a TV that is switched off at the wall rarely gets to. Apps that run from
     * compiled code start quicker and stutter less while scrolling. Takes a few minutes.
     */
    fun compileApps(): String {
        if (!ShizukuBridge.granted()) return NO_ENGINE
        val start = System.currentTimeMillis()
        val out = sh("cmd package bg-dexopt-job").orEmpty()
        val secs = (System.currentTimeMillis() - start) / 1000
        Log.i(TAG, "bg-dexopt-job after $secs s: ${out.take(300)}")
        return if (out.contains("Failure", ignoreCase = true)) "The TV would not compile now: ${out.trim().take(80)}"
        else "Apps compiled in ${secs / 60} min ${secs % 60} s"
    }

    /** All of the above, in the script's order. */
    fun optimizeAll(ctx: Context, progress: (String) -> Unit): List<String> {
        val done = mutableListOf<String>()
        progress("Turning off bloat…"); done += debloat(ctx, true)
        progress("Making Neon Home the home screen…"); done += neonHome(ctx, true)
        progress("Speeding up the menus…"); done += fastMenus(ctx, true)
        progress("Setting the screensaver…"); done += neonDream(ctx, true)
        progress("Clearing app caches…"); done += trimCaches()
        progress("Compiling apps, a few minutes…"); done += compileApps()
        return done
    }

    /** Everything back the way the TV had it. Neon Tokyo and Shizuku stay installed. */
    fun undoAll(ctx: Context): List<String> {
        if (!ShizukuBridge.granted()) return listOf(NO_ENGINE)
        val done = mutableListOf<String>()
        done += neonDream(ctx, false)
        done += fastMenus(ctx, false)
        done += neonHome(ctx, false)
        done += debloat(ctx, false)
        // anything else this page turned off
        val left = prefs(ctx).getStringSet(DISABLED, emptySet()).orEmpty()
        for (p in left) enable(ctx, p)
        return done
    }

    // --- permissions that need the shell where the TV has no settings page --------------------

    fun allowInstalls(ctx: Context) = sh("appops set ${ctx.packageName} REQUEST_INSTALL_PACKAGES allow") != null
    fun allowListener(ctx: Context, component: ComponentName) = sh("cmd notification allow_listener ${component.flattenToString()}") != null
    fun allowDnd(ctx: Context) = sh("cmd notification allow_dnd ${ctx.packageName}") != null

    // --- Shizuku itself -----------------------------------------------------------------------

    fun openShizuku(ctx: Context): Boolean {
        val pm = ctx.packageManager
        val launch = pm.getLeanbackLaunchIntentForPackage(SHIZUKU) ?: pm.getLaunchIntentForPackage(SHIZUKU) ?: return false
        return runCatching { ctx.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /**
     * Downloads the Android TV build of Shizuku from its GitHub releases and hands it to the TV's
     * installer, which asks the owner to confirm. Returns null when the installer is up, else why not.
     */
    fun installShizuku(ctx: Context, progress: (String) -> Unit): String? = runCatching {
        progress("Finding the latest Shizuku for TV…")
        val release = JSONObject(get(SHIZUKU_TV_RELEASES).bufferedReader().use { it.readText() })
        val assets = release.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .filter { it.getString("name").endsWith(".apk") }
            .sortedBy { if (it.getString("name").contains("debug", ignoreCase = true)) 1 else 0 }
            .firstOrNull() ?: return@runCatching "That release has no app file"
        val url = apk.getString("browser_download_url")
        if (!url.startsWith("https://github.com/")) return@runCatching "Unexpected download address"
        progress("Downloading Shizuku ${release.optString("tag_name")}…")
        val file = File(ctx.cacheDir, "shizuku.apk")
        get(url).use { input -> file.outputStream().use { input.copyTo(it) } }
        progress("Opening the TV's installer…")
        val installer = ctx.packageManager.packageInstaller
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite("shizuku.apk", 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val done = PendingIntent.getBroadcast(
                ctx, id,
                Intent(ctx, UpdateInstallReceiver::class.java).putExtra(UpdateInstallReceiver.EXTRA_LABEL, "Shizuku"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(done.intentSender)
        }
        null
    }.getOrElse { Log.w(TAG, "Shizuku install failed", it); it.message ?: it.toString() }

    private fun get(url: String) = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 15_000
        readTimeout = 60_000
        instanceFollowRedirects = true
        setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
        setRequestProperty("User-Agent", "NeonTokyo-TV")
        if (responseCode !in 200..299) { val said = responseCode; disconnect(); throw IllegalStateException("GitHub answered $said") }
        inputStream
    }

    // --- helpers --------------------------------------------------------------------------------

    const val NO_ENGINE = "Start Shizuku and allow Neon first"

    val isEmulator get() = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun sh(cmd: String): String? = ShizukuBridge.run(cmd)

    fun homeComponent(ctx: Context) = "${ctx.packageName}/${ctx.packageName}.NeonHome"
    fun dreamComponent(ctx: Context) = "${ctx.packageName}/${NeonDreamService::class.java.name}"

    fun isNeonHome(ctx: Context): Boolean = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == ctx.packageName
    }.getOrDefault(false)

    private fun resolveHome(): String? =
        sh("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
            ?.lines()?.map { it.trim() }?.lastOrNull { Regex("""^\S+/\S+$""").matches(it) }

    /** The Google TV home screen's activity, for when nothing was saved from before. */
    private fun stockHome(ctx: Context): String? =
        sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME")
            ?.lines()?.map { it.trim() }?.filter { Regex("""^\S+/\S+$""").matches(it) && !it.startsWith(ctx.packageName) }
            ?.sortedBy { if (it.startsWith(STOCK_HOME[0])) 0 else 1 }
            ?.firstOrNull()

    private fun packages(flag: String): Set<String>? =
        sh("pm list packages $flag".trim())?.lines()?.mapNotNull { l -> l.trim().removePrefix("package:").takeIf { it.isNotEmpty() && it != l.trim() } }?.toSet()

    private fun isDisabled(pkg: String) = sh("pm list packages -d $pkg")?.lines()?.any { it.trim() == "package:$pkg" } == true

    private fun installed(ctx: Context, pkg: String) =
        runCatching { ctx.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false) ||
            (ShizukuBridge.granted() && sh("pm path $pkg")?.contains("package:") == true)

    private fun disable(ctx: Context, pkg: String): Boolean {
        if (pkg in PROTECTED) return false
        val out = sh("pm disable-user --user 0 $pkg").orEmpty()
        val ok = out.contains("disabled")
        if (ok) {
            val set = prefs(ctx).getStringSet(DISABLED, emptySet()).orEmpty() + pkg
            prefs(ctx).edit().putStringSet(DISABLED, set).apply()
        }
        Log.i(TAG, "disable $pkg: ${out.trim()}")
        return ok
    }

    private fun enable(ctx: Context, pkg: String): Boolean {
        val out = sh("pm enable $pkg").orEmpty()
        val set = prefs(ctx).getStringSet(DISABLED, emptySet()).orEmpty() - pkg
        prefs(ctx).edit().putStringSet(DISABLED, set).apply()
        Log.i(TAG, "enable $pkg: ${out.trim()}")
        return out.contains("enabled")
    }

    /** Keeps the TV's own value of a setting, the first time a step changes it. */
    private fun remember(ctx: Context, ns: String, key: String) {
        val k = "$ORIG$ns.$key"
        if (prefs(ctx).contains(k)) return
        val v = sh("settings get $ns $key")?.trim() ?: return
        prefs(ctx).edit().putString(k, v).apply()
    }

    private fun restore(ctx: Context, ns: String, key: String, default: String?) {
        val k = "$ORIG$ns.$key"
        val v = prefs(ctx).getString(k, null)?.takeIf { it.isNotEmpty() && it != "null" }
            ?: if (prefs(ctx).contains(k)) null else default
        if (v != null) sh("settings put $ns $key $v") else sh("settings delete $ns $key")
        prefs(ctx).edit().remove(k).apply()
    }

    private fun freeMb(): Long? =
        sh("df /data")?.lines()?.drop(1)?.firstOrNull()?.trim()?.split(Regex("\\s+"))?.getOrNull(3)?.toLongOrNull()?.div(1024)
}
