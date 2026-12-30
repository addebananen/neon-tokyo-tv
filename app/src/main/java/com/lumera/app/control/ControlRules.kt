package com.lumera.app.control

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** What a press of Home turns into while the Control Center listens for a hold. */
enum class HomeStep {
    /** Not ours: it goes on to the TV as it came. */
    Pass,

    /** Held back while it is not yet known whether it is a press or a hold. */
    Swallow,

    /** Let go before it became a hold: the TV gets its Home after all. */
    PressHome
}

/**
 * Tells a held Home from a pressed one, as the TV sees the remote before any app does.
 *
 * Google TV keeps a held Home for its own panel, so the press can't go on to the TV and be taken
 * back later: Home goes down and nobody knows yet what it is. It is held back until it is let go,
 * a press that the TV then gets as Home, or until it was held for [holdMs], when it opens the
 * Control Center and the rest of it stays here.
 */
class HomeHold(private val holdMs: Long = HOLD_MS) {
    private var downAt = -1L
    private var fired = false

    /** Home is down and was not let go yet. */
    val holding: Boolean get() = downAt >= 0

    fun onKey(action: Int, repeat: Int, time: Long): HomeStep {
        if (action == KeyEvent.ACTION_DOWN) {
            if (repeat == 0) {
                downAt = time
                fired = false
                return HomeStep.Swallow
            }
            // Repeats of a press whose start went by (the service came on mid-press) are the TV's
            return if (downAt >= 0) HomeStep.Swallow else HomeStep.Pass
        }
        if (action != KeyEvent.ACTION_UP || downAt < 0) return HomeStep.Pass
        val wasHold = fired || time - downAt >= holdMs
        downAt = -1L
        fired = false
        return if (wasHold) HomeStep.Swallow else HomeStep.PressHome
    }

    /** True once, when Home has been held long enough at [now]. */
    fun due(now: Long): Boolean {
        if (downAt < 0 || fired || now - downAt < holdMs) return false
        fired = true
        return true
    }

    /** When the hold is due, from the moment Home went down. */
    fun dueAt(): Long = if (downAt < 0 || fired) -1L else downAt + holdMs

    fun reset() {
        downAt = -1L
        fired = false
    }

    companion object {
        /** About as long as Apple TV waits on its TV button, a little less than Google TV's own. */
        const val HOLD_MS = 600L
    }
}

/** The buttons of the Control Center's front page. */
enum class CcItem { Profile, Power, Wifi, Quiet, Audio, Sleep, Screensaver, Diagnostics, Gaming, Settings, AirPlay, Inputs, Bluetooth, Motion, Notices, NowPlaying, Extra }

/** Where a button sits on the page's grid, in cells: four across, the header a row above. */
data class CcCell(val item: CcItem, val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
    val cx get() = x + w / 2f
    val cy get() = y + h / 2f
}

enum class Direction { Up, Down, Left, Right }

/**
 * The Control Center's layout and how the remote moves round it. The page is laid out as Apple
 * TV's is: the profile at the top, Power large beside Wi-Fi and Do Not Disturb, the sound and
 * the sleep timer under them, and a row of round buttons at the foot.
 */
object CcLayout {
    /** The page's buttons; Neon Tokyo OS adds a row for what left Home's top bar (Apple's layout). */
    val CELLS: List<CcCell> get() = if (com.lumera.app.os.NeonOs.active) withNow(OS_BASE + OS_ROW, playing, CcExtra.shown) else BASE

    /**
     * Neon Tokyo OS: something plays on the box (a film, YouTube, music in any app), so Now Playing
     * heads the page across its whole width, as tvOS 26's Control Center does, and the buttons step
     * down under it. Set by the Control Center as it opens and while it shows.
     */
    var playing by androidx.compose.runtime.mutableStateOf(false)

    /** How tall the Now Playing tile is, in rows: room for its cover beside two lines and the time. */
    const val NOW_H = 1.5f

    /**
     * [cells] with Now Playing at the top when [playing], and under it the wide tile of a mode in
     * use ([extra], [CcExtra]); everything under the header steps down under them.
     */
    fun withNow(cells: List<CcCell>, playing: Boolean, extra: Boolean = false): List<CcCell> {
        val head = mutableListOf<CcCell>()
        var top = 0f
        if (playing) { head += CcCell(CcItem.NowPlaying, 0f, 0f, 4f, NOW_H); top += NOW_H }
        if (extra) { head += CcCell(CcItem.Extra, 0f, top, 4f, 1f); top += 1f }
        if (top == 0f) return cells
        return head + cells.map { if (it.y >= 0f) it.copy(y = it.y + top) else it }
    }

    private val OS_ROW = listOf(
        CcCell(CcItem.AirPlay, 0f, 4f, 1f, 1f),
        CcCell(CcItem.Inputs, 1f, 4f, 1f, 1f),
        CcCell(CcItem.Bluetooth, 2f, 4f, 1f, 1f),
        CcCell(CcItem.Motion, 3f, 4f, 1f, 1f),
        // what happened that may have been missed, across the foot of the panel (the page steps it
        // down while a round button above it has the focus, so the button's name has its room)
        CcCell(CcItem.Notices, 0f, 5f, 4f, 1f)
    )

    /** Neon Tokyo OS: the sound on the large tile, Power off as large as the sleep timer beside it. */
    private val OS_BASE = listOf(
        CcCell(CcItem.Profile, 2f, -1f, 2f, 1f),
        CcCell(CcItem.Audio, 0f, 0f, 2f, 2f),
        CcCell(CcItem.Wifi, 2f, 0f, 2f, 1f),
        CcCell(CcItem.Quiet, 2f, 1f, 2f, 1f),
        CcCell(CcItem.Sleep, 0f, 2f, 2f, 1f),
        CcCell(CcItem.Power, 2f, 2f, 2f, 1f),
        CcCell(CcItem.Screensaver, 0f, 3f, 1f, 1f),
        CcCell(CcItem.Diagnostics, 1f, 3f, 1f, 1f),
        CcCell(CcItem.Gaming, 2f, 3f, 1f, 1f),
        CcCell(CcItem.Settings, 3f, 3f, 1f, 1f)
    )

    private val BASE = listOf(
        CcCell(CcItem.Profile, 2f, -1f, 2f, 1f),
        CcCell(CcItem.Power, 0f, 0f, 2f, 2f),
        CcCell(CcItem.Wifi, 2f, 0f, 2f, 1f),
        CcCell(CcItem.Quiet, 2f, 1f, 2f, 1f),
        CcCell(CcItem.Audio, 0f, 2f, 2f, 1f),
        CcCell(CcItem.Sleep, 2f, 2f, 2f, 1f),
        CcCell(CcItem.Screensaver, 0f, 3f, 1f, 1f),
        CcCell(CcItem.Diagnostics, 1f, 3f, 1f, 1f),
        CcCell(CcItem.Gaming, 2f, 3f, 1f, 1f),
        CcCell(CcItem.Settings, 3f, 3f, 1f, 1f)
    )

    /** Where the focus lands as the page opens: the sound, the thing most often changed. */
    val FIRST = CcItem.Audio

    fun cell(item: CcItem): CcCell = CELLS.first { it.item == item }

    /**
     * The button the remote reaches from [from] going [dir]: the nearest one that lies wholly that
     * way, the one in line with it before one off to the side, and the closer of two in line.
     */
    fun move(from: CcItem, dir: Direction, cells: List<CcCell> = CELLS): CcItem? {
        val a = cells.firstOrNull { it.item == from } ?: return null
        val e = 0.001f
        return cells.asSequence()
            .filter { it.item != from }
            .filter {
                when (dir) {
                    Direction.Right -> it.x >= a.right - e
                    Direction.Left -> it.right <= a.x + e
                    Direction.Down -> it.y >= a.bottom - e
                    Direction.Up -> it.bottom <= a.y + e
                }
            }
            .map { b ->
                val horizontal = dir == Direction.Left || dir == Direction.Right
                val gap = when (dir) {
                    Direction.Right -> b.x - a.right
                    Direction.Left -> a.x - b.right
                    Direction.Down -> b.y - a.bottom
                    Direction.Up -> a.y - b.bottom
                }
                // How far apart they lie across the way of travel: nothing while they overlap
                val side = if (horizontal) apart(a.y, a.bottom, b.y, b.bottom) else apart(a.x, a.right, b.x, b.right)
                val centre = if (horizontal) kotlin.math.abs(a.cy - b.cy) else kotlin.math.abs(a.cx - b.cx)
                Triple(b, gap + 2f * side, centre)
            }
            .sortedWith(compareBy<Triple<CcCell, Float, Float>> { it.second }.thenBy { it.third })
            .firstOrNull()?.first?.item
    }

    private fun apart(a0: Float, a1: Float, b0: Float, b1: Float): Float = when {
        b0 >= a1 -> b0 - a1
        a0 >= b1 -> a0 - b1
        else -> 0f
    }
}

/** The next row that takes the focus, from [index] by [step], or [index] when there is none. */
fun nextRow(selectable: List<Boolean>, index: Int, step: Int): Int {
    var i = index + step
    while (i in selectable.indices) {
        if (selectable[i]) return i
        i += step
    }
    return index
}

/** The first row that takes the focus, or 0. */
fun firstRow(selectable: List<Boolean>, preferred: Int = 0): Int =
    if (preferred in selectable.indices && selectable[preferred]) preferred
    else selectable.indexOfFirst { it }.coerceAtLeast(0)

/** A network the TV can see. */
data class WifiScan(val ssid: String, val rssi: Int, val secure: Boolean, val frequency: Int)

/** The output just picked on the Sound page: [key] is its row; [failed]: the box couldn't, said for a moment. */
data class SoundAsk(val key: String, val failed: Boolean = false)

/** Neon Tokyo OS: how the Sound page shows a pick before the box is there. */
object SoundAskRules {
    /** The tick: at once on the row picked, back on the one in use ([truth]) if it couldn't. */
    fun ticked(key: String, truth: String, ask: SoundAsk?): Boolean =
        if (ask == null || ask.failed) key == truth else key == ask.key

    /** The row's second line while it is on its way, or for a moment when it couldn't; null: its own. */
    fun says(key: String, ask: SoundAsk?): String? = when {
        ask?.key != key -> null
        ask.failed -> if (key.startsWith("bt:")) "Couldn\u2019t connect" else "Couldn\u2019t switch"
        key.startsWith("bt:") -> "Connecting\u2026"
        else -> "Switching\u2026"
    }

    fun there(asked: String, truth: String): Boolean = asked == truth
}

object NetRules {
    /** Four bars as the TV draws them, from the signal's strength in dBm. */
    fun bars(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -66 -> 3
        rssi >= -77 -> 2
        rssi >= -88 -> 1
        else -> 0
    }

    fun band(frequency: Int): String? = when (frequency) {
        in 2_400..2_500 -> "2.4 GHz"
        in 4_900..5_900 -> "5 GHz"
        in 5_925..7_125 -> "6 GHz"
        else -> null
    }

    /** A network's name as Android gives it, without its quotes, or null when it is hidden from the app. */
    fun ssid(raw: String?): String? {
        val name = raw?.trim()?.removeSurrounding("\"") ?: return null
        return name.takeIf { it.isNotBlank() && it != "<unknown ssid>" && it != "0x" }
    }

    /**
     * The networks to list: each name once, at its strongest, the one the TV is on first, then by
     * strength. Hidden networks have no name to list.
     */
    fun networks(scans: List<WifiScan>, current: String?): List<WifiScan> =
        scans.filter { it.ssid.isNotBlank() }
            .groupBy { it.ssid }
            .map { (_, same) -> same.maxBy { it.rssi } }
            .sortedWith(compareByDescending<WifiScan> { it.ssid == current }.thenByDescending { it.rssi }.thenBy { it.ssid.lowercase() })
}

object SleepRules {
    /** The sleep timer's choices in minutes; 0 is off. */
    val CHOICES = listOf(0, 15, 30, 45, 60, 90, 120)

    /** The last minute is a warning, which any button cuts short. */
    const val WARN_MS = 60_000L

    fun label(minutes: Int): String = when {
        minutes <= 0 -> "Off"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0 -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }

    /** What is left, as the button shows it: 1:05:00, 42:10 or 0:59. */
    fun left(ms: Long): String {
        val s = (ms.coerceAtLeast(0L) + 999L) / 1000L
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}

/** Neon Tokyo OS: where OK on a notice in the Control Center goes. */
object NoticeRules {
    /** Neon Tokyo OS: the button a notice that goes somewhere shows first in focus. */
    const val OPEN = "Open"

    enum class To { App, Sound, Controllers, Captures, Phone, YouTube, Nowhere }

    /** The key of the box's own notice that a channel with a bell went live: the stream it tells of. */
    const val LIVE = "yt-live:"

    /** The stream a "… is live on YouTube" notice tells of, from its [key]; else null. */
    fun liveVideo(key: String?): String? = key?.takeIf { it.startsWith(LIVE) }?.removePrefix(LIVE)?.takeIf { it.isNotBlank() }

    /**
     * Another app's notice opens that app; the box's own open the page about what they tell (and a
     * channel gone live, that stream in YouTube: the YouTube thread's critic found it opened nothing).
     */
    fun goesTo(pkg: String?, glyph: com.lumera.app.launcher.Glyph, key: String? = null): To {
        if (pkg != null) return To.App
        if (liveVideo(key) != null) return To.YouTube
        return when (glyph) {
            com.lumera.app.launcher.Glyph.Earbuds, com.lumera.app.launcher.Glyph.Headphones,
            com.lumera.app.launcher.Glyph.Speaker, com.lumera.app.launcher.Glyph.Bluetooth -> To.Sound
            com.lumera.app.launcher.Glyph.Gamepad, com.lumera.app.launcher.Glyph.Xbox -> To.Controllers
            com.lumera.app.launcher.Glyph.Picture, com.lumera.app.launcher.Glyph.Replay -> To.Captures
            com.lumera.app.launcher.Glyph.Phone, com.lumera.app.launcher.Glyph.YouTube -> To.Phone
            else -> To.Nowhere
        }
    }

    /**
     * Neon Tokyo OS: whose a notice of the box's own is, for the small line over its title, as an
     * app's notice names its app ("Sound · 1 min ago" over "AirPods Pro"): one layout for both
     * (critic h5 found the headphones' notice laid out apart from the apps').
     */
    fun source(glyph: com.lumera.app.launcher.Glyph, key: String? = null): String = when (goesTo(null, glyph, key)) {
        To.Sound -> "Sound"
        To.Controllers -> "Controllers"
        To.Captures -> "Captures"
        To.Phone -> "Phone"
        To.YouTube -> "YouTube"
        else -> "Neon Tokyo"
    }

    /** Neon Tokyo OS: what Clear all's Undo row says it took. */
    fun clearedAll(count: Int): String = if (count == 1) "Notification cleared" else "$count notifications cleared"

    /**
     * The titles it took, as a phone names a stack: "New episode and AirPods Pro", or from three on
     * "New episode and 2 more", which fits the Undo row's one line (critic h6: "A, B and 2 m…").
     */
    fun names(titles: List<String>): String {
        val seen = titles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return when (seen.size) {
            0 -> ""
            1 -> seen[0]
            2 -> "${seen[0]} and ${seen[1]}"
            else -> "${seen[0]} and ${seen.size - 1} more"
        }
    }
}

/**
 * Neon Tokyo OS: a mode another part of the OS adds to the Control Center while it is in use (the
 * bass & guitar mode, com.lumera.app.jam): a wide tile under Now Playing, its icon, name and state
 * ("Live · Warm"). That part sets these from its own code; nothing here knows it. OK on the tile
 * closes the Control Center and calls [open].
 */
object CcExtra {
    var shown by androidx.compose.runtime.mutableStateOf(false)
    var title by androidx.compose.runtime.mutableStateOf("")
    var status by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** On (the tile's disc fills, as Do Not Disturb's does): playing live. */
    var live by androidx.compose.runtime.mutableStateOf(false)
    /** Its own mark, drawn in the colour given (white at rest, dark on the white plate in focus). */
    @Volatile var icon: (@androidx.compose.runtime.Composable (androidx.compose.ui.graphics.Color) -> Unit)? = null
    /** Something it shows at the tile's right end (the bass mode: the song's chord), in the colour given. */
    @Volatile var trailing: (@androidx.compose.runtime.Composable (androidx.compose.ui.graphics.Color) -> Unit)? = null
    @Volatile var open: ((android.content.Context) -> Unit)? = null
}
