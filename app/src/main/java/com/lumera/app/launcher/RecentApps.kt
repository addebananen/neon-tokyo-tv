package com.lumera.app.launcher

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.Settings
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.lumera.app.os.NeonOs
import com.lumera.app.os.RootShell
import com.lumera.app.siri.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** An app in the app switcher, and when it was last in front. */
data class RecentApp(val packageName: String, val at: Long)

/** Where a card of the app switcher sits, [d] cards away from the focus (negative: to the left). */
internal data class CardPose(
    /** Across, in card widths from the focused card's place. */
    val x: Float,
    val scale: Float,
    val alpha: Float,
    /** How much the card is put in shadow, 0 for the focused one. */
    val shade: Float,
    val z: Float
)

/**
 * The rules of the app switcher, kept apart from Android so they can be tested. As on Apple TV,
 * the apps run oldest to newest from left to right, the newest has the focus, and the older ones
 * lie stacked behind it on the left while the next one peeks in from the right.
 */
internal object SwitcherRules {
    /** As many apps as the switcher keeps. */
    const val MAX = 10

    /** The gap between the focused card and the one on its right, in card widths. */
    const val GAP = 0.06f

    /** How far each card of the stack on the left lies out from the one in front of it. */
    const val STACK = 0.14f

    /** Cards further back than this in the stack have faded away. */
    const val DEEP = 4f

    /** [pkg] came to the front: first in the list, once, and the oldest drop off past [MAX]. */
    fun touch(list: List<RecentApp>, pkg: String, at: Long): List<RecentApp> =
        (listOf(RecentApp(pkg, at)) + list.filter { it.packageName != pkg }).take(MAX)

    fun encode(list: List<RecentApp>): String = list.joinToString("\n") { "${it.packageName} ${it.at}" }

    fun decode(text: String?): List<RecentApp> =
        text.orEmpty().lines().mapNotNull { line ->
            val parts = line.trim().split(' ')
            val pkg = parts.getOrNull(0)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            RecentApp(pkg, parts.getOrNull(1)?.toLongOrNull() ?: 0L)
        }.distinctBy { it.packageName }.take(MAX)

    /** The order on screen, left to right: the newest last, where the focus starts. */
    fun onScreen(list: List<RecentApp>): List<RecentApp> = list.reversed()

    /** Where the focus goes once the card at [closed] went, of [size] before it went. */
    fun afterClose(closed: Int, size: Int): Int = when {
        size <= 1 -> 0
        closed > 0 -> closed - 1
        else -> 0
    }

    /**
     * Neon Tokyo OS: the apps that really run, newest first, read from the system as root.
     * [recents] is `dumpsys activity recents` (each task's `realActivity=pkg/...`, newest task
     * first), [ps] the names of the running processes (`pkg` or `pkg:part`). A task whose app no
     * longer runs (ended by the system or by a close) is left out, so the switcher shows exactly
     * what is running. [extras] are the apps inside Neon Tokyo ([youTubeOf]) by their activity's
     * class name: each such task is a card of its own under the app's key.
     */
    fun systemRunning(recents: String, ps: String, youTubeOf: String? = null, extras: Map<String, String> = emptyMap()): List<String> {
        val running = ps.lineSequence().map { it.trim().substringBefore(':') }.filter { it.isNotEmpty() }.toHashSet()
        return Regex("""realActivity=\{?([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]*)""").findAll(recents)
            .map { m ->
                // Neon Tokyo OS: the OS's own YouTube, a task of its own in [youTubeOf], is a card of its own
                val pkg = m.groupValues[1]
                val cls = m.groupValues[2]
                when {
                    pkg != youTubeOf -> pkg
                    cls.endsWith(YOUTUBE_ACTIVITY) -> NEON_YOUTUBE
                    // (the system may write a class inside the package short, as ".x.Y")
                    else -> extras[if (cls.startsWith(".")) pkg + cls else cls] ?: pkg
                }
            }
            .filter { it == NEON_YOUTUBE || it in extras.values || it in running }
            .distinct()
            .take(MAX)
            .toList()
    }

    /**
     * Neon Tokyo OS: the OS's own YouTube (its own task inside Neon Tokyo, opened by the YouTube
     * and YT Music tiles) as the switcher knows it: a card of its own named YouTube.
     */
    const val NEON_YOUTUBE = "neon.youtube"

    /**
     * Neon Tokyo OS: whether what plays ([playing], a media session of [tag], or null) belongs to the
     * card [card]: the OS's own YouTube card for its own YouTube session, Neon Tokyo's card for its
     * other players (films), any other card for its own app's session.
     */
    fun plays(card: String, playing: String, tag: String?, own: String): Boolean {
        val ownYouTube = playing == own && tag?.contains("youtube", ignoreCase = true) == true
        return when (card) {
            NEON_YOUTUBE -> ownYouTube
            own -> playing == own && !ownYouTube
            else -> playing == card
        }
    }

    /**
     * What the card in front says of it: "Playing · <title>" or "Paused · <title>"; in Neon Tokyo
     * OS ([os]) the title alone, the meter's bars or the pause mark before it saying which (h8:
     * "Playing" beside the bars said it twice, and Up next had dropped the word).
     */
    fun nowLine(playing: Boolean, title: String, os: Boolean = false): String =
        if (os) title else (if (playing) "Playing" else "Paused") + " \u00b7 " + title

    /**
     * Where a line too long for its room is cut, [fit] letters being what fits with the "…": back
     * to the last word's end when one is near (h8: "a walk thro…" cut mid-word), less any stray
     * punctuation there ("midnight:…").
     */
    fun cutAt(text: String, fit: Int): String {
        val cut = text.take(fit)
        val space = cut.lastIndexOf(' ')
        val word = if (fit < text.length && text[fit] != ' ' && space >= fit * 0.6) cut.take(space) else cut
        return word.trimEnd().trimEnd(':', ',', ';', '\u00b7', '-', '\u2013', '|').trimEnd()
    }

    /**
     * Neon Tokyo OS: how long a film or a long video has left, at the end of that line ("28 min
     * left", "1 h 12 min left"), as tvOS's app switcher and player say it; nothing for a song or
     * an unknown length.
     */
    fun left(duration: Long, position: Long): String? {
        if (duration < 10L * 60_000L || position < 0) return null
        val min = ((duration - position).coerceAtLeast(0L) + 59_999L) / 60_000L
        if (min <= 0L) return null
        return if (min < 60L) "$min min left" else "${min / 60L} h" + (if (min % 60L > 0L) " ${min % 60L} min" else "") + " left"
    }

    /** The OS's own YouTube's window, as the system names its task. */
    const val YOUTUBE_ACTIVITY = "youtube.YouTubeActivity"

    /** Where [own] (Neon Tokyo itself, which the system list can't tell from Neon Home) goes. */
    fun withOwn(system: List<String>, before: List<RecentApp>, own: String): List<String> {
        val at = before.indexOfFirst { it.packageName == own }
        if (at < 0) return system
        val list = system.filter { it != own }.toMutableList()
        // As many of the apps before it in the old list as are still there come first
        val ahead = before.take(at).count { it.packageName in list }
        list.add(ahead.coerceAtMost(list.size), own)
        return list.take(MAX)
    }

    fun pose(d: Float): CardPose {
        if (d >= 0f) {
            // The focused card and the ones on its right, side by side
            return CardPose(
                x = d * (1f + GAP),
                scale = 1f - 0.04f * d.coerceAtMost(1f),
                alpha = (2f - d).coerceIn(0f, 1f),
                shade = 0.35f * d.coerceAtMost(1f),
                z = -d
            )
        }
        val a = -d
        // The first step back slides a whole stack step; each one further back less
        val out = if (a <= 1f) a else 1f + (a - 1f) * 0.55f
        return CardPose(
            x = -STACK * out,
            scale = 1f - 0.05f * a.coerceAtMost(DEEP),
            alpha = (DEEP - a).coerceIn(0f, 1f),
            shade = (0.3f * a).coerceAtMost(0.5f),
            z = -a
        )
    }

    /**
     * Neon Tokyo OS: how dark a card is laid over at [d] from the front. The cards beside the
     * one in front stay readable; those further back in the stack, which only show a strip by
     * the next card's, go into the night, so their words never jumble with that card's (round
     * 20: Home's "Home" and "Watch &" by the Play Store's "Sign in / apps / more").
     */
    fun osShade(d: Float): Float {
        if (d >= 0f) return 0.32f * d.coerceAtMost(1f)
        val a = -d
        return if (a <= 1f) 0.30f * a else (0.30f + 0.42f * (a - 1f)).coerceAtMost(0.72f)
    }

    /**
     * Neon Tokyo OS: how far, in card widths, a card's icon slides toward the strip of it that is
     * seen with the card at [d]: at the screen's right edge about a quarter of the card, and on the
     * left only a [STACK]'s width beside the card in front (h11: slid as far as on the right, the
     * icon stood across the front card's edge and showed as a sliver).
     */
    fun toStrip(d: Float): Float = if (d < 0f) 0.44f else 0.37f

    /** How much smaller a card's icon stands in that strip at [d]: whole in it on either side. */
    fun stripShrink(d: Float): Float = (if (d < 0f) 0.63f else 0.28f) * kotlin.math.abs(d).coerceAtMost(1f)
}

/**
 * The apps opened lately, for the app switcher: the ones Neon Home started, Neon Tokyo itself,
 * and, while the overlay service runs, any app that came to the front. With the overlay service
 * there is also a picture of each, taken now and then while it is in front, so its card shows
 * where it was left; without, the card shows the app's own banner.
 */
object RecentApps {
    private const val TAG = "RecentApps"

    /** Neon Tokyo OS: the OS's own YouTube, a card of its own in the switcher (named YouTube). */
    const val NEON_YOUTUBE = SwitcherRules.NEON_YOUTUBE
    private const val YOUTUBE_ACTIVITY = SwitcherRules.YOUTUBE_ACTIVITY
    private const val PREFS = "app_switcher"
    private const val KEY = "recent"

    private val _list = MutableStateFlow<List<RecentApp>?>(null)

    /** Each new picture of an app counts this up, so a card that shows one reads it again. */
    private val _shots = MutableStateFlow(0)
    val shots: StateFlow<Int> = _shots.asStateFlow()

    /** The packages that are a home screen, an assistant or a keyboard: never in the switcher. */
    @Volatile private var notApps: Set<String>? = null
    private val launchable = ConcurrentHashMap<String, Boolean>()

    fun list(context: Context): StateFlow<List<RecentApp>?> {
        if (_list.value == null) {
            _list.value = SwitcherRules.decode(prefs(context).getString(KEY, null))
        }
        return _list.asStateFlow()
    }

    /** [pkg] is in front now. Cheap: called for every app that comes to the front. */
    fun seen(context: Context, pkg: String) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val before = list(app).value.orEmpty()
        if (before.firstOrNull()?.packageName == pkg && now - before.first().at < 5_000) return
        val after = SwitcherRules.touch(before, pkg, now)
        _list.value = after
        prefs(app).edit().putString(KEY, SwitcherRules.encode(after)).apply()
    }

    /**
     * Neon Tokyo OS with root: the apps that run right now, newest first, from the system itself,
     * also the ones started outside Neon Home. Null without root (then the remembered list
     * stands). Off the main thread.
     */
    fun systemList(context: Context): List<String>? {
        if (!RootShell.possible) return null
        val out = RootShell.run(
            "dumpsys activity recents | grep -E 'Recent #|realActivity='; echo $SPLIT; ps -A -o NAME"
        ) ?: return null
        val recents = out.substringBefore(SPLIT)
        val ps = out.substringAfter(SPLIT, "")
        val app = context.applicationContext
        val system = SwitcherRules.systemRunning(recents, ps, if (NeonOs.active) app.packageName else null, HomeExtraApps.activities())
            .filter { it == NEON_YOUTUBE || HomeExtraApps.of(it) != null || switchable(app, it) }
        return SwitcherRules.withOwn(system, list(app).value.orEmpty(), app.packageName)
    }

    /** Whether a package that came to the front is an app to show, rather than part of the TV. */
    fun switchable(context: Context, pkg: String): Boolean {
        if (pkg == context.packageName) return false
        if (pkg in notApps(context)) return false
        return launchable.getOrPut(pkg) {
            val pm = context.packageManager
            runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null
        }
    }

    private fun notApps(context: Context): Set<String> {
        notApps?.let { return it }
        val pm = context.packageManager
        val homes = runCatching {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .mapNotNull { it.activityInfo?.packageName }
        }.getOrDefault(emptyList())
        val keyboards = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_INPUT_METHODS)
                .orEmpty().split(':').map { it.substringBefore('/') }
        }.getOrDefault(emptyList())
        return (homes + keyboards + NOT_APPS).filter { it.isNotEmpty() }.toSet().also { notApps = it }
    }

    /**
     * Closes [pkg] for good, as swiping it up on Apple TV does: Android lets any app end another
     * app's process once it is in the background, which it is while the switcher shows; with
     * Shizuku running, the app is also stopped outright, foreground services and all. Neon Tokyo
     * itself is closed by finishing its own window, the home screen's aside.
     */
    fun close(context: Context, pkg: String) {
        val app = context.applicationContext
        _list.update { list -> list.orEmpty().filter { it.packageName != pkg } }
        prefs(app).edit().putString(KEY, SwitcherRules.encode(_list.value.orEmpty())).apply()
        // (Neon Tokyo OS: the picture's file deleted off the main thread, the speed critic, round 9)
        if (com.lumera.app.os.NeonOs.active) thread(name = "switcher-shot-drop", isDaemon = true) { shotFile(app, pkg).delete() }
        else shotFile(app, pkg).delete()
        cache.remove(pkg)
        shotsDropped++
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        // Neon Tokyo OS: an app inside Neon Tokyo (the Dojo) closes as its own window(s) finishing
        HomeExtraApps.of(pkg)?.let { extra ->
            val activity = extra.activity ?: return
            runCatching {
                am.appTasks.filter { it.taskInfo.baseActivity?.className == activity }.forEach { it.finishAndRemoveTask() }
            }.onFailure { Log.w(TAG, "Could not close ${extra.label}", it) }
            return
        }
        if (pkg == app.packageName || pkg == NEON_YOUTUBE) {
            val home = (context as? Activity)?.taskId
            // Neon Tokyo OS: its YouTube is a card of its own, closed on its own
            fun youTube(task: ActivityManager.AppTask) = NeonOs.active &&
                task.taskInfo.baseActivity?.className?.endsWith(YOUTUBE_ACTIVITY) == true
            // (an app inside Neon Tokyo is a card of its own too, and stays when Neon Tokyo closes)
            val inside = HomeExtraApps.activities().keys
            runCatching {
                am.appTasks.filter { it.taskInfo.taskId != home && youTube(it) == (pkg == NEON_YOUTUBE) && it.taskInfo.baseActivity?.className !in inside }
                    .forEach { it.finishAndRemoveTask() }
            }.onFailure { Log.w(TAG, "Could not close Neon Tokyo's window", it) }
            if (pkg == NEON_YOUTUBE) runCatching { com.lumera.app.youtube.YtPlayback.stop() }
            return
        }
        runCatching { am.killBackgroundProcesses(pkg) }.onFailure { Log.w(TAG, "Could not end $pkg", it) }
        thread(name = "switcher-close", isDaemon = true) {
            // Neon Tokyo OS stops it outright as root, foreground services and all; no Shizuku there
            if (RootShell.possible && SAFE_PKG.matches(pkg) && RootShell.run("am force-stop $pkg") != null) {
                Log.i(TAG, "Closed $pkg (stopped as root)")
                return@thread
            }
            if (NeonOs.active) return@thread
            val stopped = runCatching { ShizukuBridge.run("am force-stop $pkg") }.getOrNull()
            Log.i(TAG, "Closed $pkg${if (stopped != null) " (stopped through Shizuku)" else ""}")
        }
    }

    // --- Pictures of the apps

    private const val SPLIT = "@@NEON_PS@@"
    private val SAFE_PKG = Regex("[A-Za-z0-9_.]+")

    // Neon Tokyo OS: room for six of its wider pictures
    private val cache = object : LruCache<String, ImageBitmap>((if (NeonOs.box) 24 else if (NeonOs.active) 12 else 8) * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }.also { com.lumera.app.os.OsMemory.keep(it) }

    /** Counts up each time a picture is let go with its app (one who knew it had one looks again). */
    @Volatile var shotsDropped = 0
        private set

    /** Whether a picture of [pkg] was taken (a quick look at the disk, for the switcher's way in). */
    fun hasShot(context: Context, pkg: String): Boolean = cache.get(pkg) != null || shotFile(context, pkg).exists()

    /** The picture of [pkg] if it is in memory already (for a card's very first frame), else null. */
    fun cachedShot(pkg: String): ImageBitmap? = cache.get(pkg)

    /** The picture last taken of [pkg], small, or null when there is none. */
    suspend fun shot(context: Context, pkg: String): ImageBitmap? {
        cache.get(pkg)?.let { return it }
        return withContext(Dispatchers.IO) {
            val file = shotFile(context, pkg)
            if (!file.exists()) return@withContext null
            runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull()?.let { bitmap ->
                bitmap.prepareToDraw()
                bitmap.asImageBitmap().also { cache.put(pkg, it) }
            }
        }
    }

    /** Keeps [bitmap] as the picture of [pkg]. Off the main thread. */
    internal fun keepShot(context: Context, pkg: String, bitmap: Bitmap) {
        val file = shotFile(context, pkg)
        val part = File(file.parentFile, "${file.name}.part")
        val ok = runCatching {
            file.parentFile?.mkdirs()
            // (false on a full disk: the picture kept before stays rather than half a new one)
            part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 84, it) } && part.renameTo(file)
        }.getOrDefault(false)
        if (ok) {
            cache.remove(pkg)
            _shots.update { it + 1 }
        }
    }

    private fun shotFile(context: Context, pkg: String) = File(File(context.cacheDir, "switcher"), "$pkg.jpg")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Part of the TV rather than apps one switches between. */
    private val NOT_APPS = listOf(
        "android",
        "com.android.systemui",
        "com.google.android.katniss",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.tvlauncher",
        "com.google.android.tungsten.setupwraith",
        "com.google.android.leanbacklauncher",
        "com.android.tv.settings.overlay",
        "com.google.android.tv.remote.service",
        "com.google.android.backdrop",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller"
    )
}
