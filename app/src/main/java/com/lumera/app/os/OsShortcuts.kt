package com.lumera.app.os

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Neon Tokyo OS: games played on a PC in the house, by the apps that stream them (Moonlight, Steam
 * Link). As the box's Home, the OS reads the shortcuts those apps give a home screen: Moonlight
 * gives one for each PC it has paired with, and one for a game when "Create shortcut" is chosen on
 * it, which Android asks the Home to keep ([accept], from the pin request). The Games tab shows them
 * in a row of their own; OK starts the shortcut, as a phone's home screen does.
 */
object OsShortcuts {
    private const val TAG = "OsShortcuts"
    private const val DEMO = "neon-demo:"

    /** A shortcut of a game app, as the Games tab shows it. */
    data class Entry(
        val pkg: String,
        val id: String,
        /** The game's or the PC's name. */
        val name: String,
        /** The PC a streamed game plays on, where its label says (Moonlight: "Game (PC)"), else null. */
        val host: String?,
        /** Kept by the Home on request (a game); otherwise one the app keeps up itself (a PC). */
        val pinned: Boolean,
        val service: OsGames.Service?,
        /** Android's shortcut, to start it and draw its icon; null for the CI's stand-ins. */
        val info: ShortcutInfo?
    ) {
        val key: String get() = "$pkg/$id"
    }

    /** Goes up each time a game app's shortcuts change (or one is kept), so the tab reads them again. */
    var changed by mutableIntStateOf(0)
        private set

    /** Splits Moonlight's "Game (PC)" into the game and the PC; any other label is the name alone. */
    fun split(label: String): Pair<String, String?> {
        val m = Regex("""^(.+?)\s+\(([^()]+)\)$""").find(label.trim()) ?: return label.trim() to null
        return m.groupValues[1].trim() to m.groupValues[2].trim()
    }

    /** Whether the shortcuts of [pkg] belong in the Games tab: a game app, or a way to stream one. */
    private fun forGames(context: Context, pkg: String, pinned: Boolean): Boolean {
        val service = OsGames.serviceOf(pkg)
        // An app's own shortcuts (the PCs) only from the apps that stream; one the owner asked to
        // keep, from any game
        return if (pinned) OsGames.isGame(context, pkg) else service != null && OsGames.streams(pkg)
    }

    /**
     * The game apps' shortcuts, the games kept first (newest first), then the PCs. Empty where the
     * OS isn't the box's Home (Android shows shortcuts only to the Home); the CI's stand-ins when
     * [OsGames.demo] is on and there are none.
     */
    fun load(context: Context): List<Entry> {
        if (!NeonOs.active) return emptyList()
        val la = context.getSystemService(LauncherApps::class.java)
        val real = if (la == null || !runCatching { la.hasShortcutHostPermission() }.getOrDefault(false)) {
            Log.i(TAG, "not the Home: no shortcuts")
            emptyList()
        } else {
            val q = LauncherApps.ShortcutQuery().setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
            )
            val all = runCatching { la.getShortcuts(q, Process.myUserHandle()) }
                .onFailure { Log.w(TAG, "shortcuts unread: ${it.message}") }
                .getOrNull().orEmpty()
            all.asSequence()
                .filter { it.isEnabled }
                .filter { forGames(context, it.`package`, it.isPinned) }
                .distinctBy { it.`package` + "/" + it.id }
                .sortedWith(compareByDescending<ShortcutInfo> { it.isPinned }
                    .thenByDescending { if (it.isPinned) it.lastChangedTimestamp else 0L }
                    .thenBy { it.rank })
                .map { s ->
                    val (name, host) = split((s.shortLabel ?: s.longLabel ?: s.id).toString())
                    Entry(s.`package`, s.id, name, host, s.isPinned, OsGames.serviceOf(s.`package`), s)
                }
                .toList()
        }
        val out = if (real.isEmpty() && OsGames.demo) demo() else real
        Log.i(TAG, "games ${out.count { it.pinned }} · PCs ${out.count { !it.pinned }}" + if (real.isEmpty() && OsGames.demo) " (demo)" else "")
        return out
    }

    /** The CI's stand-ins (`--es games demo`): a game kept from Moonlight and the PC it plays on. */
    private fun demo(): List<Entry> {
        val moonlight = OsGames.services.firstOrNull { it.name == "Moonlight" }
        val pkg = moonlight?.packages?.first() ?: "com.limelight"
        return listOf(
            Entry(pkg, DEMO + "game", "Cyberpunk 2077", "Gaming PC", pinned = true, service = moonlight, info = null),
            Entry(pkg, DEMO + "pc", "Gaming PC", null, pinned = false, service = moonlight, info = null)
        )
    }

    /** Starts [e] as its app asked (Moonlight wakes the PC first if it sleeps). */
    fun open(context: Context, e: Entry) {
        val info = e.info
        if (info == null) {
            Log.i(TAG, "open ${e.name} (stand-in)")
            return
        }
        val la = context.getSystemService(LauncherApps::class.java) ?: return
        // (Moonlight set up for the box first, the first time only)
        if (OsGames.serviceOf(e.pkg)?.name == "Moonlight") {
            MoonlightTune.thenStart(context, e.pkg) { start(context, la, e, info) }
        } else start(context, la, e, info)
    }

    private fun start(context: Context, la: LauncherApps, e: Entry, info: android.content.pm.ShortcutInfo) {
        runCatching { la.startShortcut(info, null, null) }
            .onSuccess { Log.i(TAG, "open ${e.name} in ${e.pkg}") }
            .onFailure {
                Log.w(TAG, "open ${e.name} failed: ${it.message}")
                // (the app's own start, so OK never does nothing)
                context.packageManager.getLeanbackLaunchIntentForPackage(e.pkg)
                    ?.let { i -> runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
    }

    /** Takes a kept game [e] off the Games tab: the Home stops keeping it (its app can ask again). */
    fun remove(context: Context, e: Entry) {
        val info = e.info
        if (info == null || !e.pinned) {
            Log.i(TAG, "removed ${e.name} (stand-in)")
            return
        }
        val la = context.getSystemService(LauncherApps::class.java) ?: return
        val user = Process.myUserHandle()
        val kept = runCatching {
            la.getShortcuts(
                LauncherApps.ShortcutQuery().setPackage(info.`package`).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
                user
            )
        }.getOrNull().orEmpty().map { it.id }.filter { it != info.id }
        runCatching { la.pinShortcuts(info.`package`, kept, user) }
            .onSuccess { Log.i(TAG, "removed ${e.name}"); changed++ }
            .onFailure { Log.w(TAG, "removing ${e.name} failed: ${it.message}") }
    }

    private val icons by lazy { LruCache<String, ImageBitmap>(24) }

    fun cachedIcon(e: Entry): ImageBitmap? = icons.get(e.key)

    /**
     * [e]'s picture: for a game Moonlight kept, its box art whole (Android keeps it as the
     * foreground of an adaptive icon, which a launcher would crop to a circle); else its icon drawn.
     * Off the main thread.
     */
    fun icon(context: Context, e: Entry): ImageBitmap? {
        icons.get(e.key)?.let { return it }
        val info = e.info ?: return null
        val la = context.getSystemService(LauncherApps::class.java) ?: return null
        val d = runCatching { la.getShortcutIconDrawable(info, context.resources.displayMetrics.densityDpi) }.getOrNull() ?: return null
        val raw = ((d as? AdaptiveIconDrawable)?.foreground as? BitmapDrawable)?.bitmap ?: (d as? BitmapDrawable)?.bitmap
        val bmp = raw ?: runCatching {
            val side = 192
            Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { b ->
                d.setBounds(0, 0, side, side)
                d.draw(Canvas(b))
            }
        }.getOrNull() ?: return null
        return bmp.asImageBitmap().also { icons.put(e.key, it) }
    }

    /** Whether [bmp] is a box (taller than wide, as Moonlight's art is) rather than an app's square icon. */
    fun isBox(bmp: ImageBitmap): Boolean = bmp.height > bmp.width * 1.15f

    private var callback: LauncherApps.Callback? = null

    /** Listens for the game apps' shortcuts changing (a PC paired or removed, a game kept), once. */
    fun watch(context: Context) {
        if (!NeonOs.active || callback != null) return
        val la = context.getSystemService(LauncherApps::class.java) ?: return
        val cb = object : LauncherApps.Callback() {
            override fun onPackageRemoved(packageName: String, user: UserHandle) { if (OsGames.serviceOf(packageName) != null) changed++ }
            override fun onPackageAdded(packageName: String, user: UserHandle) { if (OsGames.serviceOf(packageName) != null) changed++ }
            override fun onPackageChanged(packageName: String, user: UserHandle) {}
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {}
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {}
            override fun onShortcutsChanged(packageName: String, shortcuts: MutableList<ShortcutInfo>, user: UserHandle) {
                if (OsGames.isGame(context, packageName)) {
                    Log.i(TAG, "changed in $packageName")
                    icons.evictAll()
                    changed++
                }
            }
        }
        runCatching { la.registerCallback(cb, Handler(Looper.getMainLooper())) }.onSuccess { callback = cb }
    }

    /**
     * Android asks the Home to keep a shortcut (Moonlight's "Create shortcut" on a game): kept when
     * it is a game's, refused otherwise. Returns the game's name when kept.
     */
    fun accept(context: Context, intent: Intent): String? {
        val la = context.getSystemService(LauncherApps::class.java) ?: return null
        val request = runCatching { la.getPinItemRequest(intent) }.getOrNull() ?: return null
        if (request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || !request.isValid) return null
        val info = request.shortcutInfo ?: return null
        if (!OsGames.isGame(context, info.`package`)) {
            Log.i(TAG, "not kept: ${info.`package`} isn't a game")
            return null
        }
        val ok = runCatching { request.accept() }.getOrDefault(false)
        val name = split((info.shortLabel ?: info.id).toString()).first
        Log.i(TAG, if (ok) "kept $name from ${info.`package`}" else "keeping $name failed")
        if (ok) changed++
        return if (ok) name else null
    }
}
