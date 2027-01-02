package com.lumera.app.control

import com.lumera.app.os.osTv

import com.lumera.app.overlay.ScreenStill
import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lumera.app.launcher.BluetoothHelper
import com.lumera.app.launcher.BtConnect
import com.lumera.app.launcher.BtDevice
import com.lumera.app.launcher.BtKind
import com.lumera.app.launcher.BtRules
import com.lumera.app.launcher.HomeBluetooth
import com.lumera.app.launcher.HomeProfile
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.launcher.HomeSounds
import com.lumera.app.launcher.SettingsHand
import com.lumera.app.launcher.SoundOutputs
import com.lumera.app.launcher.WiredOutput
import com.lumera.app.launcher.WiredSound
import com.lumera.app.overlay.OverlayPrefs
import com.lumera.app.os.DisplayPrefs
import com.lumera.app.os.HdmiModeOwner
import com.lumera.app.os.NeonOs
import com.lumera.app.overlay.OverlayWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Whether the Control Center is on screen, for Home (same process) to step its top buttons back. */
object CcShown {
    var on by mutableStateOf(false)
    /** Neon Tokyo OS: Home is what lies under it, blurred into light by itself: the panel's own veil is only a breath. */
    var home by mutableStateOf(false)
}

/** The pages of the Control Center: the buttons, and the lists some of them open. */
enum class CcPage { Main, Audio, Wifi, Profiles, Sleep, Eq, Picture, Modes, Notices, Playing, Queue }

/** A row of a list page. A [header] row only names the rows under it and never takes the focus. */
data class CcRow(
    val key: String,
    val title: String,
    val detail: String? = null,
    val kind: Kind = Kind.Plain,
    val checked: Boolean = false,
    val header: Boolean = false,
    val battery: Int? = null,
    val bars: Int? = null,
    val secure: Boolean = false,
    val profile: HomeProfile? = null,
    /** A switch rather than a pick: on or off, shown as a little glass switch (null = not one). */
    val toggle: Boolean? = null,
    /** Opens a page of its own: ends in an arrow. */
    val opens: Boolean = false,
    /** Its own mark, where its kind has none (a notice: the mark of what it tells). */
    val glyph: com.lumera.app.launcher.Glyph? = null,
    /** A choice that steps on with each press: its value, written at the right in the OS, as a switch's On is. */
    val value: String? = null,
    /** Neon Tokyo OS: another app's notification: that app's package, for its own icon in the row. */
    val pkg: String? = null,
    /** Neon Tokyo OS: a notice's own buttons, Right from the row into them (its app's, then Clear). */
    val chips: List<String> = emptyList(),
    /** Neon Tokyo OS: a small line over the title (an app's notice: the app's name, as its banner has it). */
    val eyebrow: String? = null,
    /** Neon Tokyo OS: its own small cover in place of the mark (a song in Up next). */
    val art: android.graphics.Bitmap? = null
) {
    enum class Kind { Plain, Tv, Hdmi, Headphones, Earbuds, Speaker, Wifi, Profile, Timer, Settings, Note, Eq, Display, Film, Pulse, Theme }
}

/** Everything the Control Center shows, as Compose state, so the panel follows it as it changes. */
class CcModel {
    var page by mutableStateOf(CcPage.Main)
    var focus by mutableStateOf(CcLayout.FIRST)
    var row by mutableStateOf(0)
    var clock by mutableStateOf("")
    var net by mutableStateOf(NetInfo(NetInfo.Kind.Offline))
    var canName by mutableStateOf(true)
    var networks by mutableStateOf<List<WifiScan>>(emptyList())
    var devices by mutableStateOf<List<BtDevice>>(emptyList())
    var batteries by mutableStateOf<Map<String, Int>>(emptyMap())
    var btReady by mutableStateOf(true)
    /** A still of what lay under the panel as it opened, for its glass; null over a protected film. */
    var still by mutableStateOf<ImageBitmap?>(null)
    /** The TV's own outputs (its speakers, a sound system on HDMI), read as the Sound page opens. */
    var wired by mutableStateOf<WiredSound?>(null)
    var offerHdmi by mutableStateOf(false)
    /** Neon Tokyo OS: the sound output just picked, shown as picked while the box moves the sound there. */
    var soundAsk by mutableStateOf<SoundAsk?>(null)
    /** Neon Tokyo OS: the network just picked, ticked while the box joins it. */
    var wifiAsk by mutableStateOf<String?>(null)
    /** Neon Tokyo OS: the hand works in the box's settings under the panel: the still stands over it. */
    var covering by mutableStateOf(false)
    var profiles by mutableStateOf<List<HomeProfile>>(emptyList())
    var profile by mutableStateOf<HomeProfile?>(null)
    /** Neon Tokyo OS: the whole look the profile wears, by the picker's name for it, or null. */
    var lookName by mutableStateOf<String?>(null)
    var quiet by mutableStateOf(false)
    var sleepLeft by mutableLongStateOf(-1L)
    var sleepMinutes by mutableStateOf(0)
    /** The button just pressed, for its little press, with when, so a second press shows again. */
    var pressed by mutableStateOf<Pair<CcItem, Long>?>(null)
    var poweringOff by mutableStateOf(false)
    /** Neon Tokyo OS: the round button OK is down on, the one picked up to be moved or changed, and that one can be. */
    var held by mutableStateOf<CcItem?>(null)
    var edit by mutableStateOf<CcItem?>(null)
    var tip by mutableStateOf(false)
    /** The equalizer: where the sound goes, the preset it has there, and whether the TV took it. */
    var eqOutput by mutableStateOf(EqOutput.Tv)
    var eqPreset by mutableStateOf("off")
    var eqGlobal by mutableStateOf<Boolean?>(null)
    /** A row of the list just pressed, so a preset can flash as it takes. */
    var rowPressed by mutableStateOf<Pair<String, Long>?>(null)
    /** Neon Tokyo OS, Picture page: the TV's modes, the one showing, the pick, frame rate matching. */
    var modes by mutableStateOf<List<HdmiModeOwner.Mode>>(emptyList())
    var modeNow by mutableStateOf<HdmiModeOwner.Mode?>(null)
    var uiPick by mutableStateOf("")
    var matchRate by mutableStateOf(true)
    var ugoosAfr by mutableStateOf(false)
    var bestPicture by mutableStateOf(false)
    /** Who brings films under 4K up to the screen: "off", "box" or "tv" (see [DisplayPrefs.upscale]). */
    var upscale by mutableStateOf("off")
    /** Neon Tokyo OS: the row of Up next its train rides to, a song just picked there (-1: none). */
    var ride by mutableStateOf(-1)
    /** Neon Tokyo OS: what plays on the box now, for Now Playing (null: nothing). */
    var track by mutableStateOf<com.lumera.app.launcher.Track?>(null)
    /** A transport button just pressed on the Now Playing page, for its little press. */
    var nowPressed by mutableStateOf<Pair<NowRules.Key, Long>?>(null)

    /** Neon Tokyo OS: the Now Playing page's time line has the focus (Left/Right step through the track). */
    var nowScrub by mutableStateOf(false)
    fun pressedKey(key: NowRules.Key): Long? = nowPressed?.takeIf { it.first == key }?.second
    /** The Now Playing page's controls for the track showing. */
    val nowKeys: List<NowRules.Key> get() = track?.let { NowRules.keys(it.actions, it.duration, it.extras.size, it.hasQueue()) } ?: emptyList()

    val connected: BtDevice? get() = devices.firstOrNull { it.connected }

    /** The Sound page's row where the sound comes out now. */
    val soundNow: String get() = connected?.let { "bt:${it.address}" } ?: if (wired?.inUse == WiredOutput.Hdmi) "hdmi" else "tv"

    /** Neon Tokyo OS: the output's name for the front page's tile, the one just picked before it is there. */
    val soundAsked: String? get() = soundAsk?.takeIf { !it.failed }?.let { ask ->
        when (ask.key) {
            "tv" -> "TV speakers"
            "hdmi" -> wired?.hdmiName ?: "Sound system"
            else -> devices.firstOrNull { "bt:${it.address}" == ask.key }?.name
        }
    }

    /** The rows of the list page showing now. */
    val rows: List<CcRow>
        get() = when (page) {
            CcPage.Main, CcPage.Playing -> emptyList()
            CcPage.Audio -> audioRows()
            CcPage.Wifi -> wifiRows()
            CcPage.Profiles -> profiles.map { p ->
                val look = if (com.lumera.app.os.NeonOs.active) com.lumera.app.launcher.osThemeName(p.style) else p.style.title
                CcRow("profile:${p.id}", p.name, if (p.id == profile?.id) (if (NeonOs.active) "In use" else "Now on the TV") else look, CcRow.Kind.Profile, checked = p.id == profile?.id, profile = p)
            } + themeRows()
            CcPage.Sleep -> SleepRules.CHOICES.map { m ->
                CcRow("sleep:$m", SleepRules.label(m), if (m == 0) (if (NeonOs.active) "The box stays on" else "The TV stays on") else null, CcRow.Kind.Timer, checked = m == sleepMinutes)
            }
            CcPage.Eq -> eqRows()
            CcPage.Picture -> pictureRows()
            CcPage.Modes -> modeRows()
            CcPage.Notices -> noticeRows()
            // Neon Tokyo OS: Now Playing's queue, what the app plays after this, in its order
            // (what plays now at its head, as the app's own queue starts, then what comes; each
            // with the cover the app gives it: h6 read a list of bare titles with no "now")
            CcPage.Queue -> track?.let { t ->
                // (no headings: the line down their left side says which plays and which come, and
                // round 61 found "NOW PLAYING" cut at the list's top)
                buildList {
                    add(
                        CcRow(
                            "queue-now", t.title, t.artist?.takeIf { it.isNotBlank() }, CcRow.Kind.Note,
                            glyph = com.lumera.app.launcher.Glyph.Note, art = t.art, value = if (t.playing) "Playing" else "Paused"
                        )
                    )
                    t.queue.forEach { e ->
                        add(CcRow("queue:${e.id}", e.title, e.artist, CcRow.Kind.Note, glyph = com.lumera.app.launcher.Glyph.Note, art = e.art))
                    }
                }
            }.orEmpty()
        }

    /**
     * Neon Tokyo OS: the notices from this time on were new as their page opened (and those that
     * come while it shows are new too): they keep the NEW heading while the page shows, through a
     * Clear and its Undo (h7 saw a new one brought back by Undo filed under EARLIER).
     */
    /** Those nobody had read as the page opened. */
    var noticesNew by mutableStateOf<List<com.lumera.app.os.OsNotices.Notice>>(emptyList())
    var noticesOpenedAt by mutableStateOf(0L)

    /**
     * Neon Tokyo OS: the notice just cleared and where it stood, for a few seconds: its place shows
     * "Notification cleared" with Undo, as a phone's swipe away can be taken back (critic h4).
     */
    var undo by mutableStateOf<Pair<com.lumera.app.os.OsNotices.Notice, Int>?>(null)

    /** Neon Tokyo OS: what Clear all just took, for a few seconds: "N notifications cleared" with Undo. */
    var undoAll by mutableStateOf<List<com.lumera.app.os.OsNotices.Notice>?>(null)

    /** Neon Tokyo OS: which of the focused row's [CcRow.chips] has the focus (-1: the row itself). */
    var chip by mutableStateOf(-1)

    /** Neon Tokyo OS: the apps whose banners are off (package to name), read as the Notices page opens. */
    var mutedApps by mutableStateOf(emptyMap<String, String>())

    /** The notices as the page lists them: the unread ones first, and each of the two by their time (h20 read 3, 3, 2 and 7, 8, 7 min). */
    fun noticesShown(): List<com.lumera.app.os.OsNotices.Notice> {
        val all = com.lumera.app.os.OsNotices.list
        val fresh = all.takeWhile { it in noticesNew || it.at > noticesOpenedAt }.size
        return all.take(fresh).sortedByDescending { it.at } + all.drop(fresh).sortedByDescending { it.at }
    }

    /** Neon Tokyo OS: what happened, newest first, the new ones under their own heading; then a way to clear them. */
    private fun noticeRows(): List<CcRow> = buildList {
        val all = noticesShown()
        val undone = undo
        val undoRow = undone?.let { CcRow("notice-undo", "Notification cleared", it.first.title, CcRow.Kind.Note, glyph = com.lumera.app.launcher.Glyph.Undo, value = "Undo") }
        // (Clear all can be taken back too, as one notice's Clear can: what went, named)
        undoAll?.let { gone ->
            add(CcRow("notice-undo-all", NoticeRules.clearedAll(gone.size), NoticeRules.names(gone.map { it.title }), CcRow.Kind.Note, glyph = com.lumera.app.launcher.Glyph.Undo, value = "Undo"))
        }
        if (all.isEmpty()) {
            undoRow?.let { add(it) }
            // (said once: "4 notifications cleared" and "Nothing new" stood together, h14)
            if (undoAll == null && undoRow == null) add(CcRow("notices-none", "Nothing new", "Apps, devices and captures show up here", CcRow.Kind.Note, glyph = com.lumera.app.launcher.Glyph.Bell))
            // (the apps' banner switches stay in reach under it: those just cleared while their
            // Undo shows, and those quietened; h8 found them gone after Clear all)
            bannerRows(undoAll.orEmpty() + listOfNotNull(undone?.first))
            return@buildList
        }
        val now = System.currentTimeMillis()
        val os = com.lumera.app.os.NeonOs.active
        // (newest first, so the new ones are the list's head)
        // (and as many as the bell said: a device that came on since stands under the rest, h19)
        val fresh = all.takeWhile { it in noticesNew || it.at > noticesOpenedAt }.size
        all.forEachIndexed { i, n ->
            if (i == 0 && fresh > 0) add(CcRow("h:new", "NEW", header = true))
            // (all of them seen: they still stand under a heading, as the banners' switches do: critic h3)
            if (i == fresh) add(CcRow("h:earlier", "EARLIER", header = true))
            if (undoRow != null && undone?.second == i) add(undoRow)
            add(
                CcRow(
                    "notice:${n.at}:$i", n.title,
                    // An app's: its name small over the title, as its banner has it (critic h1: the
                    // icon alone did not say whose; h2: the name before the words cut them at 28
                    // letters), its time at the end of that line, its words under the title, all
                    // of them in focus (h3). The box's own: the time stands at the right
                    n.detail,
                    CcRow.Kind.Note, glyph = n.glyph, pkg = n.pkg,
                    eyebrow = if (n.pkg != null) n.app?.takeIf { it != n.title }
                        else if (com.lumera.app.os.NeonOs.active) NoticeRules.source(n.glyph, n.key) else null,
                    value = com.lumera.app.os.OsNotices.ago(n.at, now),
                    // (Open first where OK takes it somewhere, as the row's arrow said before its
                    // buttons took that place: h6 found a focused notice with no way to open it in
                    // sight; then its app's button a TV can press, then a way to clear just this one)
                    chips = noticeButtons(n, os),
                    // (no arrow on any notice: its Open button says where OK goes once it has the
                    // focus; h10 found the headphones' notice with an arrow at rest that gave way
                    // to its buttons in focus)
                    opens = false
                )
            )
        }
        if (undoRow != null && (undone?.second ?: -1) >= all.size) add(undoRow)
        add(CcRow("notices-clear", "Clear all", null, CcRow.Kind.Note, glyph = com.lumera.app.launcher.Glyph.Cross))
        bannerRows(all)
    }

    /** A notice's buttons: [NoticeRules.OPEN] where it goes somewhere (unless its app has its own), the app's, then Clear. */
    private fun noticeButtons(n: com.lumera.app.os.OsNotices.Notice, os: Boolean): List<String> {
        val own = com.lumera.app.os.OsAppNotices.buttonsOf(n.key)
        val opens = os && NoticeRules.goesTo(n.pkg, n.glyph, n.key) != NoticeRules.To.Nowhere && own.none { it.equals(NoticeRules.OPEN, ignoreCase = true) }
        return (if (opens) listOf(NoticeRules.OPEN) else emptyList()) + own + "Clear"
    }

    /**
     * Neon Tokyo OS: under the notices, each app that spoke (and each one already quietened, so it
     * can be turned back on after Clear all): its banners on or off. Its notifications are kept here
     * either way; off, they come in quietly, as Google TV's per-app switch and tvOS's do.
     */
    private fun MutableList<CcRow>.bannerRows(all: List<com.lumera.app.os.OsNotices.Notice>) {
        val apps = LinkedHashMap<String, String>()
        all.forEach { n -> n.pkg?.let { apps.getOrPut(it) { n.app ?: it } } }
        mutedApps.forEach { (pkg, name) -> apps.getOrPut(pkg) { name } }
        if (apps.isEmpty()) return
        add(CcRow("h:banners", "BANNERS", header = true))
        apps.forEach { (pkg, name) ->
            val on = pkg !in mutedApps
            add(CcRow("mute:$pkg", name, if (on) "Shows over what you watch" else "Kept here quietly", CcRow.Kind.Note, toggle = on, pkg = pkg))
        }
    }

    /** Neon Tokyo OS: the way to the theme picker, under the faces it dresses. */
    private fun themeRows(): List<CcRow> {
        if (!com.lumera.app.os.NeonOs.active) return emptyList()
        val now = profile ?: return emptyList()
        return listOf(
            CcRow("h:theme", "LOOK", header = true),
            CcRow("themes", "Themes", lookName ?: com.lumera.app.launcher.osThemeName(now.style), CcRow.Kind.Theme, opens = true)
        )
    }

    /** The mode Home shows: the pick, or Auto's choice. */
    val homeMode: HdmiModeOwner.Mode? get() = HdmiModeOwner.uiMode(modes, uiPick)

    private fun pictureRows(): List<CcRow> = buildList {
        add(CcRow("h:display", "DISPLAY", header = true))
        // One press: 4K at 60 Hz, films at their own rate, the box's own picture extras off
        add(CcRow("pic-best", "Best picture for this TV", if (bestPicture) "On · 4K 60 Hz, films at their own speed" else "4K 60 Hz, films at their own speed", CcRow.Kind.Display, checked = bestPicture))
        val home = homeMode
        add(CcRow("pic-format", "Resolution", (if (uiPick.isEmpty()) "Automatic · " else "") + (home?.let { DisplayPrefs.name(it) } ?: "Not reported"), CcRow.Kind.Display, opens = true))
        add(CcRow("pic-match", "Match frame rate", if (ugoosAfr) "Ugoos AFR switches the rate" else "Films play at 24, 25 or 50 Hz", CcRow.Kind.Film, toggle = matchRate && !ugoosAfr))
        // Films under 4K: brought up by the box's own AI, or sent at their own size for the TV's
        // (Neon Tokyo OS: the choice at the right as the switches' On and Off are, what it does
        // under the name; round 42 read the row as one with no value and nowhere to go)
        val os = com.lumera.app.os.NeonOs.active
        add(CcRow("pic-upscale", "Upscale films under 4K", when (upscale) {
            "box" -> if (os) "Its AI sharpens 720p and 1080p" else osTv("By the box · its AI sharpens 720p and 1080p")
            "tv" -> if (os) "Films go out at their own size" else "By the TV · films go out at their own size"
            else -> if (os) osTv("The box’s plain scaler") else osTv("Off · the box’s plain scaler")
        }, CcRow.Kind.Display, value = if (!os) null else when (upscale) { "box" -> osTv("By the box"); "tv" -> "By the TV"; else -> "Off" }))
        // (not "PICTURE" again under the Picture page's own name: round 21)
        add(CcRow("h:picture", "SIGNAL AND COLOUR", header = true))
        add(CcRow("pic-diag", "Signal check", modeNow?.let { "Now ${DisplayPrefs.name(it)} · HDR and frame pacing" } ?: "HDR, frame rate and frame pacing", CcRow.Kind.Pulse, opens = true))
        add(CcRow("pic-box", "Colour and HDR output", osTv("The box’s own picture settings"), CcRow.Kind.Settings))
    }

    private fun modeRows(): List<CcRow> = buildList {
        val auto = HdmiModeOwner.uiMode(modes)
        add(CcRow("mode:auto", "Automatic", auto?.let { "${DisplayPrefs.name(it)} · the sharpest picture at 60 Hz" } ?: "The sharpest picture at 60 Hz", CcRow.Kind.Display, checked = uiPick.isEmpty()))
        val sizes = modes.groupBy { it.width to it.height }
        sizes.toList()
            .sortedByDescending { (size, _) -> size.first.toLong() * size.second }
            .forEach { (size, list) ->
                // A size heading only where the TV offers more than one size
                if (sizes.size > 1) add(CcRow("h:${size.first}x${size.second}", DisplayPrefs.sizeName(list.first()), header = true))
                list.sortedByDescending { it.hz }.distinctBy { DisplayPrefs.key(it) }.forEach { m ->
                    val key = DisplayPrefs.key(m)
                    add(CcRow("mode:$key", if (sizes.size > 1) DisplayPrefs.hzName(m.hz) else DisplayPrefs.name(m), "${size.first} × ${size.second}", CcRow.Kind.Display, checked = uiPick == key))
                }
            }
        add(CcRow("mode-note", if (com.lumera.app.os.NeonOs.active) "For Home and the built-in players. Films still play at their own frame rate." else "Used by Home and Neon's players. Films still play at their own frame rate", kind = CcRow.Kind.Note, header = true))
    }

    private fun eqRows(): List<CcRow> {
        val list = mutableListOf<CcRow>()
        var group: EqGroup? = null
        EqRules.PRESETS.forEach { p ->
            if (p.group != group) {
                group = p.group
                // Neon Tokyo OS: the first group (Off) gets a header too, so every group reads alike
                val title = if (p.group == EqGroup.Off && com.lumera.app.os.NeonOs.active) "AS RECORDED" else p.group.title
                if (title.isNotEmpty()) list += CcRow("h:${p.group.name}", title, header = true)
            }
            list += CcRow("eq:${p.id}", p.title, p.detail, CcRow.Kind.Eq, checked = p.id == eqPreset)
        }
        if (eqGlobal == false) list += CcRow("eq-note", "This TV only lets apps shape players that announce themselves (Spotify, YouTube in Neon, films)", kind = CcRow.Kind.Note, header = true)
        list += CcRow("eq-tv", "TV sound settings…", "The TV's own sound modes", CcRow.Kind.Settings)
        return list
    }

    private fun audioRows(): List<CcRow> {
        val now = connected
        val w = wired
        val onHdmi = now == null && w?.inUse == WiredOutput.Hdmi
        val ask = soundAsk
        val truth = soundNow
        fun ticked(key: String) = SoundAskRules.ticked(key, truth, ask)
        // Neon Tokyo OS: the wired outputs get their own header, as the Bluetooth groups below do
        val list = mutableListOf<CcRow>()
        // (named for where the sound comes out, so it never reads as the Bluetooth speakers' group
        // again further down: round 22 saw two SPEAKERS headers and the soundbar under neither)
        if (com.lumera.app.os.NeonOs.active) list += CcRow("h:wired", "TV & HDMI", header = true)
        // (Neon Tokyo OS: every device with its second line, in use or not, so the rows stand at one
        // height and say what each is: h9 found names alone beside two-line rows)
        val os = com.lumera.app.os.NeonOs.active
        val tv = if (ask != null) ticked("tv") else now == null && !onHdmi
        list += CcRow("tv", if (os) "TV speakers" else "TV Speakers", SoundAskRules.says("tv", ask) ?: if (tv) "Playing now" else if (os) "Built into the TV" else null, CcRow.Kind.Tv, checked = tv)
        if (offerHdmi || w?.hdmiOn == true) {
            val arc = if (w?.earc == true) "HDMI eARC" else "HDMI ARC"
            val hdmi = if (ask != null) ticked("hdmi") else onHdmi
            val detail = SoundAskRules.says("hdmi", ask) ?: when {
                hdmi -> "Playing now · $arc"
                w?.hdmiOn == false -> "$arc · off or not linked"
                else -> arc
            }
            list += CcRow("hdmi", w?.hdmiName ?: "Sound system", detail, CcRow.Kind.Hdmi, checked = hdmi)
        }
        val phones = devices.filter { it.kind == BtKind.Headphones || it.kind == BtKind.Earbuds }
        val speakers = devices - phones.toSet()
        fun add(title: String, group: List<BtDevice>) {
            if (group.isEmpty()) return
            list += CcRow("h:$title", title, header = true)
            group.forEach { d ->
                val key = "bt:${d.address}"
                val on = if (ask != null) ticked(key) else d.connected
                list += CcRow(
                    key, d.name, SoundAskRules.says(key, ask) ?: if (on) "Connected" else if (os) "Not connected" else null,
                    when (d.kind) {
                        BtKind.Earbuds -> CcRow.Kind.Earbuds
                        BtKind.Headphones -> CcRow.Kind.Headphones
                        else -> CcRow.Kind.Speaker
                    },
                    // Neon Tokyo OS: a level only for a device that is there now, never a stale one
                    checked = on, battery = batteries[d.address]?.takeIf { (d.connected && on) || !com.lumera.app.os.NeonOs.active }
                )
            }
        }
        add("HEADPHONES", phones)
        add(if (com.lumera.app.os.NeonOs.active) "BLUETOOTH SPEAKERS" else "SPEAKERS", speakers)
        if (!btReady) list += CcRow("note", "Bluetooth is off, or Neon Home hasn't asked for it yet", kind = CcRow.Kind.Note, header = true)
        list += CcRow("bt-settings", if (com.lumera.app.os.NeonOs.active) "Pair new device" else "Pair a new device…", kind = CcRow.Kind.Settings)
        // The sound's shape under its own name, so it never reads as one of the speakers
        // (not "SOUND" again under the Sound page's own name: round 21)
        list += CcRow("h:sound", "TONE", header = true)
        list += CcRow("eq-open", com.lumera.app.os.osEn("Equalizer", "Equaliser"), EqRules.preset(eqPreset).title, CcRow.Kind.Eq)
        return list
    }

    private fun wifiRows(): List<CcRow> {
        val list = mutableListOf<CcRow>()
        val n = net
        val here = n.ssid
        when (n.kind) {
            NetInfo.Kind.Ethernet -> list += CcRow("eth", "Ethernet", listOfNotNull(if (n.internet) "Internet" else "No internet", n.ip).joinToString(" · "), CcRow.Kind.Settings, checked = true)
            NetInfo.Kind.Wifi -> list += CcRow(
                "wifi:${here.orEmpty()}", here ?: "Wi-Fi", listOfNotNull(if (n.internet) "Connected" else "No internet", n.band, n.mbps?.let { "$it Mbit/s" }, n.ip).joinToString(" · "),
                CcRow.Kind.Wifi, checked = wifiAsk == null, bars = n.bars
            )
            NetInfo.Kind.Other -> list += CcRow("other", "Network", listOfNotNull(if (n.internet) "Internet" else "No internet", n.ip).joinToString(" · "), CcRow.Kind.Settings, checked = true)
            NetInfo.Kind.Offline -> list += CcRow("offline", "Not connected", "Pick a network below", CcRow.Kind.Note, header = true)
        }
        val others = networks.filter { it.ssid != here }
        if (others.isNotEmpty()) {
            list += CcRow("h:near", "OTHER NETWORKS", header = true)
            others.take(12).forEach { s ->
                list += CcRow("wifi:${s.ssid}", s.ssid, if (wifiAsk == s.ssid) "Connecting\u2026" else NetRules.band(s.frequency), CcRow.Kind.Wifi, checked = wifiAsk == s.ssid, bars = NetRules.bars(s.rssi), secure = s.secure)
            }
        } else if (!canName) {
            list += CcRow("allow-names", "Show network names", "Android asks once. Nothing is located", CcRow.Kind.Settings)
        }
        list += CcRow("wifi-settings", "Network settings…", kind = CcRow.Kind.Settings)
        return list
    }
}

/**
 * Apple TV's Control Center, for the whole TV: hold Home on any remote, over any app, film or
 * console, and the panel comes down in the top right corner. From there the sound goes to
 * headphones, a speaker or back to the TV, the home profile changes, the network shows and
 * changes, Do Not Disturb and a sleep timer switch, and the TV turns off.
 *
 * It lives in [com.lumera.app.overlay.NeonOverlayService], the one place an app sees the remote
 * before the app in front does. The panel never takes the focus: while it shows, the service
 * keeps the remote's arrows, OK and Back for it, so the film beneath plays on and keeps its place.
 */
class ControlCenter(private val service: AccessibilityService, private val actions: Actions) {
    /** What the panel's round buttons ask of the service it lives in. */
    interface Actions {
        fun diagnostics()
        fun hud()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val hold = HomeHold()
    private val net = NetReader(service)
    private val power = service.getSystemService(PowerManager::class.java)
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + com.lumera.app.os.OsHealth.guard("control center"))
    private var sounds: HomeSounds? = null
    private var window: OverlayWindow? = null
        set(value) {
            field = value
            publish()
        }
    private var warning: OverlayWindow? = null
        set(value) {
            field = value
            publish()
        }
    private var bluetooth: HomeBluetooth? = null
    private var live: Job? = null
    private var stopWatching: (() -> Unit)? = null
    private var lastKey = 0L
    /** The page a number key opened on its own: Back or Left there puts the panel away, as it came. */
    private var shortcutPage: CcPage? = null
    /** The equalizer was opened from the sound list: Back goes back there. */
    private var eqFromAudio = false
    /** Home pressed for the TV by the service: its own press, which must go straight through. */
    private var replayUntil = 0L
    /** A key that cut the sleep warning short: its release is ours too. */
    private var swallowUp = -1
        set(value) {
            field = value
            publish()
        }
    /** Made-up devices for a preview, from ADB. */
    private var previewDevices: List<BtDevice>? = null
    /** Neon Tokyo OS: what plays on the box, read while the panel shows (Now Playing). */
    private var nowPlaying: com.lumera.app.launcher.NowPlaying? = null
    /** The CI's stand-in for what plays (the emulator plays nothing), from ADB. */
    private var demoTrack: com.lumera.app.launcher.Track? = null
    /** The page the sound list was opened from (Now Playing, a notice), where Back goes back to; null: the front page. */
    private var audioFrom: CcPage? = null

    val model = CcModel()

    val isOpen: Boolean get() = window?.isShowing == true

    /**
     * Something of the Control Center's is up, so any button may be its: read off the main thread
     * by the service, which sends only those presses (and Home and Settings) over to it.
     */
    @Volatile
    var engaged = false
        private set

    private fun publish() {
        engaged = window != null || warning != null || swallowUp >= 0
    }

    private val sleepEndsAt = longArrayOf(0L)

    private val checkHold = Runnable { if (hold.due(SystemClock.uptimeMillis())) toggle() }
    private val sleepTick = object : Runnable {
        override fun run() = sleepStep()
    }
    private val idleMs get() = IDLE_MS * com.lumera.app.os.OsHealth.patience
    private val idle = Runnable { if (SystemClock.uptimeMillis() - lastKey >= idleMs - 50) close() }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // The TV went to sleep: nothing is left up for when it wakes
            hold.reset()
            setSleep(0, quiet = true)
            closeNow()
        }
    }

    fun attach() {
        BtBattery.listen(service)
        // Neon Tokyo OS: the box lets itself see what other apps play (its own privileged permission
        // to write the setting; on a TV the owner flips it), for Now Playing and the notifications
        if (NeonOs.active && !com.lumera.app.launcher.NowPlaying.allowed(service) && OverlayPrefs.canSwitch(service)) {
            Log.i(TAG, "media and notifications listener on: ${com.lumera.app.launcher.NowPlaying.allow(service)}")
        }
        ContextCompat.registerReceiver(service, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_EXPORTED)
        handler.postDelayed(netWarm, 8_000L)
    }

    fun detach() {
        runCatching { service.unregisterReceiver(screenOff) }
        handler.removeCallbacksAndMessages(null)
        closeNow()
        warning?.close()
        warning = null
        // Neon Tokyo OS: its sounds go with it (a new Control Center comes with each reconnect of
        // the overlay service, and each kept a SoundPool of its own)
        if (NeonOs.active) { sounds?.release(); sounds = null }
        scope.cancel()
    }

    /**
     * The remote's buttons, before the overlays' chords: true keeps a press, false lets it go
     * on to the TV, null when it isn't the Control Center's at all.
     */
    fun onKey(event: KeyEvent): Boolean? {
        val code = event.keyCode
        val action = event.action
        // (pressed anew: the release of the last one never came, a remote that went to sleep holding it)
        if (swallowUp == code && action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) swallowUp = -1
        if (swallowUp == code) {
            if (action == KeyEvent.ACTION_UP) swallowUp = -1
            return true
        }
        if (code == KeyEvent.KEYCODE_HOME) return onHome(event)
        if (code == KeyEvent.KEYCODE_SETTINGS) return onSettings(event)
        if (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) onDigit(event)?.let { return it }
        // The last minute before the sleep timer turns the TV off: any button keeps it on
        if (warning != null && action == KeyEvent.ACTION_DOWN && !isOpen) {
            setSleep(0, quiet = true)
            com.lumera.app.os.OsNote.say(service, "Sleep timer off")
            swallowUp = code
            return true
        }
        if (!isOpen) return null
        // (the settings hand's own Back, out of the page it worked on under the panel)
        if (com.lumera.app.launcher.SettingsHand.leaving && code == KeyEvent.KEYCODE_BACK && event.deviceId == android.view.KeyCharacterMap.VIRTUAL_KEYBOARD) return false
        com.lumera.app.os.OsAnswer.key(event, window?.root, "the Control Center")
        if (model.poweringOff) return true
        return when (code) {
            // The sound and the power stay the TV's
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_TV_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP -> false
            // (and the remote's play, pause and skip keys work the film, song or game under the
            // panel as ever: Now Playing follows what they do)
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_STOP -> if (NeonOs.active) false else {
                if (action == KeyEvent.ACTION_DOWN) press(code, event.repeatCount)
                true
            }
            else -> {
                if (action == KeyEvent.ACTION_DOWN) {
                    lastKey = SystemClock.uptimeMillis()
                    handler.removeCallbacks(idle)
                    handler.postDelayed(idle, idleMs)
                    press(code, event.repeatCount)
                } else if (action == KeyEvent.ACTION_UP && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) {
                    back()
                } else if (action == KeyEvent.ACTION_UP && code in OK_KEYS) okUp()
                true
            }
        }
    }

    // ---- The round buttons, each person's own (CcRounds.kt) ----

    /** OK has been down on a round button long enough: it is in the hand. */
    private val pickUp = Runnable {
        val item = model.held ?: return@Runnable
        model.held = null
        if (!isOpen || model.page != CcPage.Main || model.focus != item) return@Runnable
        model.edit = item
        before = CcRounds.items to item
        model.tip = false
        CcRounds.told(service, known = true)
        sounds?.select()
        Log.i(TAG, "round button ${item.name} in the hand")
    }

    private fun okUp() {
        handler.removeCallbacks(pickUp)
        val item = model.held ?: return
        model.held = null
        if (isOpen && model.page == CcPage.Main && model.focus == item) select()
    }

    private fun putDown() {
        model.edit = null
        sounds?.back()
        Log.i(TAG, "round buttons ${CcRoundRules.write(CcRounds.items)}")
    }

    /** The round buttons as they stood when one was picked up, and which one it was. */
    private var before: Pair<List<CcItem>, CcItem>? = null

    /** Back with a button in the hand: it was never moved or turned. */
    private fun putBack() {
        before?.let { (items, item) ->
            if (items != CcRounds.items) CcRounds.keep(service, items)
            model.focus = item
        }
        putDown()
    }

    /** With a button in the hand: Left and Right move it, Up and Down turn it into another. */
    private fun editMove(item: CcItem, dir: Direction) {
        when (dir) {
            Direction.Left, Direction.Right -> {
                val next = CcRoundRules.move(CcRounds.items, item, if (dir == Direction.Right) 1 else -1) ?: return sounds?.edge() ?: Unit
                CcRounds.keep(service, next)
            }
            Direction.Up, Direction.Down -> {
                val to = CcRoundRules.turn(CcRounds.items, item, if (dir == Direction.Down) 1 else -1) { CcRounds.can(service, it) } ?: return sounds?.edge() ?: Unit
                CcRounds.keep(service, CcRounds.items.map { if (it == item) to else it })
                model.edit = to
                model.focus = to
            }
        }
        sounds?.move()
    }

    /** A moment's rest on a round button says that it can be held, the first few times. */
    private val sayTip = Runnable {
        if (!isOpen || model.page != CcPage.Main || model.edit != null || !round(model.focus) || !CcRounds.tipLeft(service)) return@Runnable
        model.tip = true
        CcRounds.told(service)
    }

    private fun tipSoon() {
        handler.removeCallbacks(sayTip)
        model.tip = false
        if (NeonOs.active && model.page == CcPage.Main && model.edit == null && round(model.focus)) handler.postDelayed(sayTip, TIP_MS)
    }

    /** All the home's lamps at once: off when any is lit, on when none is. Shown at the press, the hubs told behind it. */
    private fun turnLamps() {
        val was = CcRounds.lampsOn
        val on = was != true
        CcRounds.lampsOn = on
        lampScope.launch {
            val lamps = com.lumera.app.launcher.TodayCache.allLights.ifEmpty { com.lumera.app.launcher.HomeLights.all(service) }
            val took = lamps.map { l -> async { com.lumera.app.launcher.HomeLights.set(service, l, on = on) } }.awaitAll()
            if (took.none { it }) {
                CcRounds.lampsOn = was
                com.lumera.app.os.OsNote.say(service, if (lamps.isEmpty()) "No lights answered" else "The lights didn\u2019t answer")
            } else com.lumera.app.launcher.TodayCache.allLights = lamps.map { it.copy(on = on) }
        }
    }

    private val lampScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main + com.lumera.app.os.OsHealth.guard("the lamps")) }

    /** Who is on the box now has their own round buttons; and how the lamps stand, where there are any. */
    private fun readRounds() {
        handler.removeCallbacks(pickUp)
        handler.removeCallbacks(sayTip)
        model.held = null
        model.edit = null
        model.tip = false
        if (!NeonOs.active) return
        CcRounds.load(service, HomeProfiles.get(service).active().id)
        val known = com.lumera.app.launcher.TodayCache.allLights
        CcRounds.lampsOn = if (known.isEmpty()) null else known.any { it.on }
        if (CcItem.Lamps in CcRounds.items) lampScope.launch {
            val all = com.lumera.app.launcher.HomeLights.all(service)
            if (all.isNotEmpty()) { com.lumera.app.launcher.TodayCache.allLights = all; CcRounds.lampsOn = all.any { it.on } }
        }
    }

    private fun onHome(event: KeyEvent): Boolean? {
        if (!OverlayPrefs.controlCenter(service)) return null
        // A press the service made for the TV, or the screen is off: the TV's own
        if (SystemClock.uptimeMillis() < replayUntil && !hold.holding) return null
        if (power?.isInteractive == false) return null
        return when (hold.onKey(event.action, event.repeatCount, event.eventTime)) {
            HomeStep.Pass -> null
            HomeStep.Swallow -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    handler.removeCallbacks(checkHold)
                    val at = hold.dueAt()
                    if (at >= 0) handler.postAtTime(checkHold, at)
                    // A held Home repeats: the repeat can come before the timer does
                    if (event.repeatCount > 0 && hold.due(event.eventTime)) {
                        handler.removeCallbacks(checkHold)
                        toggle()
                    }
                }
                true
            }
            HomeStep.PressHome -> {
                handler.removeCallbacks(checkHold)
                if (isOpen || opening) closeNow()
                replayUntil = SystemClock.uptimeMillis() + REPLAY_MS
                if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)) {
                    Log.w(TAG, "The TV did not take Home")
                }
                true
            }
        }
    }

    /**
     * The remote's Settings button opens and closes the Control Center, a press away: Google TV
     * keeps a held Home for itself on some remotes. The TV's settings are one button on the panel.
     */
    private fun onSettings(event: KeyEvent): Boolean? {
        if (!OverlayPrefs.controlCenter(service)) return null
        if (power?.isInteractive == false) return null
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (model.poweringOff) return true
            val now = SystemClock.uptimeMillis()
            lastKey = now
            // The gear twice, quickly: straight to the sound, where the sound goes (Bluetooth, the
            // TV's speakers, the sound system on HDMI). Once still opens the panel at once
            if (opening) {
                // The second press came while the still was being taken
                if (now - gearOpenedAt < GEAR_TWICE_MS) openingPage = CcPage.Audio
                return true
            }
            if (isOpen && now - gearOpenedAt < GEAR_TWICE_MS) {
                gearOpenedAt = 0L
                eqFromAudio = false
                show(CcPage.Audio)
                return true
            }
            val wasOpen = isOpen
            toggle()
            gearOpenedAt = if (wasOpen) 0L else now
        }
        return true
    }

    /** When the gear last opened the panel, for a second press to go on to the sound. */
    private var gearOpenedAt = 0L

    /** A number key: its shortcut, over any app. The same key again puts its page away. */
    private fun onDigit(event: KeyEvent): Boolean? {
        val shortcut = Shortcuts.of(event.keyCode - KeyEvent.KEYCODE_0) ?: return null
        if (!OverlayPrefs.numberKeys(service)) return null
        if (power?.isInteractive == false) return null
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return true
        if (model.poweringOff) return true
        lastKey = SystemClock.uptimeMillis()
        if (isOpen) {
            handler.removeCallbacks(idle)
            handler.postDelayed(idle, idleMs)
        }
        val page = Shortcuts.page(shortcut)
        if (page != null) {
            if (isOpen && model.page == page) close() else {
                // Opened over an app it stands alone; opened over the panel it is a page of it
                if (!isOpen) shortcutPage = page
                eqFromAudio = false
                open(page)
            }
            return true
        }
        when (shortcut) {
            Shortcut.Quiet -> {
                val on = !Quiet.on(service)
                Quiet.set(service, on)
                model.quiet = on
                com.lumera.app.os.OsNote.say(service, if (on) "Do Not Disturb on" else "Do Not Disturb off")
            }
            Shortcut.Picture -> { closeNow(); actions.diagnostics() }
            Shortcut.Gaming -> { closeNow(); actions.hud() }
            Shortcut.Screensaver -> { closeNow(); startScreensaver() }
            else -> Unit
        }
        return true
    }

    fun toggle() = if (isOpen || opening) close() else open()

    /**
     * Opens on [page], from ADB or the Siri Remote. [devices] fills the sound list for a preview;
     * [nowDemo] ("music", "video") stands in for what plays and [focus] puts the focus on a
     * button, for the CI's screenshots (its keys never reach the panel).
     */
    fun open(page: CcPage = CcPage.Main, devices: List<String>? = null, nowDemo: String? = null, focus: CcItem? = null) {
        if (NeonOs.active) com.lumera.app.os.OsNotices.load(service)
        demoTrack = if (NeonOs.active) NowDemo.track(nowDemo) else null
        // (an open panel asked again without the stand-in goes back to what really plays)
        demoTrack.let { if (it != null) setTrack(it) else if (isOpen) setTrack(nowPlaying?.track?.value) }
        openFocus = focus
        val preview = devices?.mapIndexed { i, name ->
            BtDevice("00:00:00:00:00:0$i", name, BtRules.previewKind(name), connected = i == 0)
        }
        if (isOpen) {
            preview?.let { previewDevices = it }
            show(page)
            focus?.let { if (page == CcPage.Main && CcLayout.CELLS.any { c -> c.item == it }) model.focus = it }
            return
        }
        if (opening) {
            if (page != CcPage.Main) openingPage = page
            preview?.let { openingPreview = it }
            return
        }
        // A still of the screen first, for the glass to blur and bend; the panel opens as it
        // comes, or a moment later without it
        opening = true
        openingPage = page
        openingPreview = preview
        if (NeonOs.active) {
            // Neon Tokyo OS: heard at the press, seen within a blink: a still that takes longer
            // comes in under the glass while the panel is on its way (the speed critic, round 25)
            if (sounds == null) sounds = runCatching { HomeSounds(service) }.getOrNull()
            sounds?.open()
            val asked = SystemClock.uptimeMillis()
            handler.postDelayed(stillLate, OS_STILL_WAIT_MS)
            ScreenStill.take(service) { still ->
                if (opening) arrive(still)
                else if (still != null && isOpen && model.still == null && SystemClock.uptimeMillis() - asked < STILL_WAIT_MS) model.still = still
            }
            return
        }
        handler.postDelayed(stillLate, STILL_WAIT_MS)
        ScreenStill.take(service) { arrive(it) }
    }

    /** Opening, waiting a moment for the still of the screen. */
    private var opening = false
    /** The button the CI asked to see in focus as the panel opens. */
    private var openFocus: CcItem? = null
    private var openingPage = CcPage.Main
    private var openingPreview: List<BtDevice>? = null
    private val stillLate = Runnable { arrive(null) }

    private fun arrive(still: ImageBitmap?) {
        if (!opening) return
        opening = false
        handler.removeCallbacks(stillLate)
        model.still = still
        openNow(openingPage, openingPreview)
        openingPreview = null
    }

    private fun stopOpening() {
        if (!opening) return
        opening = false
        handler.removeCallbacks(stillLate)
        openingPreview = null
    }

    private fun openNow(page: CcPage, preview: List<BtDevice>?) {
        previewDevices = preview
        warning?.hide()
        warning = null
        model.page = CcPage.Main
        model.focus = CcLayout.FIRST
        model.row = 0
        model.poweringOff = false
        model.quiet = Quiet.on(service)
        if (scope.coroutineContext[Job]?.isActive != true) scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + com.lumera.app.os.OsHealth.guard("control center"))
        readRounds()
        refresh()
        NeonEq.refresh()
        startLive()
        if (sounds == null) sounds = runCatching { HomeSounds(service) }.getOrNull()
        val w = OverlayWindow(service, OverlayWindow.FULL, exitMs = 220L, fullScreen = true) { shown ->
            ControlPanel(model, shown)
        }
        window = w
        if (!w.show()) {
            window = null
            stopLive()
            return
        }
        CcShown.on = true
        if (!NeonOs.active) sounds?.open()
        lastKey = SystemClock.uptimeMillis()
        handler.postDelayed(idle, idleMs)
        if (page != CcPage.Main) show(page)
        openFocus?.let { f -> if (CcLayout.CELLS.any { it.item == f }) model.focus = f }
        openFocus = null
        android.util.Log.i("ControlCenter", "open $page, still ${model.still != null}, playing ${model.track?.title}")
    }

    fun close() {
        stopOpening()
        val w = window ?: return
        android.util.Log.i("ControlCenter", "close ${model.page}")
        sounds?.close()
        CcShown.on = false
        shortcutPage = null
        eqFromAudio = false
        audioFrom = null
        handler.removeCallbacks(idle)
        w.hide {
            if (window === w) {
                window = null
                model.still = null
            }
            stopLive()
        }
    }

    private fun closeNow() {
        CcShown.on = false
        // (the panel was gone, but Settings and the number keys stayed swallowed after a Power off
        // from here, until something else opened it: the speed critic, round 16)
        model.poweringOff = false
        stopOpening()
        model.still = null
        shortcutPage = null
        eqFromAudio = false
        audioFrom = null
        handler.removeCallbacks(idle)
        window?.close()
        window = null
        stopLive()
    }

    // ---- The remote ----

    private fun press(code: Int, repeat: Int) {
        val dir = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> Direction.Up
            KeyEvent.KEYCODE_DPAD_DOWN -> Direction.Down
            KeyEvent.KEYCODE_DPAD_LEFT -> Direction.Left
            KeyEvent.KEYCODE_DPAD_RIGHT -> Direction.Right
            else -> null
        }
        if (dir != null) {
            model.edit?.let { return editMove(it, dir) }
            if (model.held != null) { handler.removeCallbacks(pickUp); model.held = null }
            move(dir)
            tipSoon()
            // (Left put the panel away: the rest of that press is not the app's under it, where a
            // Left still held wound the film back, the speed critic, round 24)
            if (!isOpen && NeonOs.active) swallowUp = code
            return
        }
        if (repeat > 0) return
        if (NeonOs.active && code in OK_KEYS && model.page == CcPage.Main) {
            if (model.edit != null) return putDown()
            // (pressed in at once, done as it is let go: held, it is picked up)
            if (round(model.focus) && model.ride < 0) {
                model.held = model.focus
                handler.removeCallbacks(pickUp)
                handler.postDelayed(pickUp, PICK_UP_MS)
                return
            }
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> select()
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> close()
        }
    }

    private fun move(dir: Direction) {
        if (model.ride >= 0) return
        if (model.page == CcPage.Playing) {
            // Neon Tokyo OS: the time line, over the buttons: Left and Right step 10 s through the
            // track, Down goes back to play/pause
            if (model.nowScrub) {
                when (dir) {
                    Direction.Left, Direction.Right -> nowSeek(if (dir == Direction.Left) -NowRules.STEP_MS else NowRules.STEP_MS)
                    Direction.Down -> { model.nowScrub = false; model.row = NowRules.first(model.nowKeys); sounds?.move() }
                    Direction.Up -> sounds?.edge()
                }
                return
            }
            val track = model.track
            val transportEnd = NowRules.rowEnd(model.nowKeys)
            if (dir == Direction.Up && com.lumera.app.os.NeonOs.active && model.row < transportEnd && track != null && NowRules.scrubs(track.actions, track.duration) && track.position >= 0) {
                model.nowScrub = true
                Log.i(TAG, "now playing: Scrub")
                sounds?.move()
                return
            }
            val next = NowRules.move(model.nowKeys, model.row, dir)
            if (next == null) {
                if (dir == Direction.Left) back() else sounds?.edge()
                return
            }
            model.row = next
            sounds?.move()
            return
        }
        if (model.page == CcPage.Main) {
            // (a tile that left while it had the focus, Now Playing or a mode's: back to the sound)
            if (CcLayout.CELLS.none { it.item == model.focus }) { model.focus = CcLayout.FIRST; return }
            val next = CcLayout.move(model.focus, dir) ?: return sounds?.edge() ?: Unit
            model.focus = next
            sounds?.move()
            return
        }
        when (dir) {
            // (Neon Tokyo OS: a notice's buttons stand to the right of it: Right into them, Left
            // back out to the row, then out of the page)
            Direction.Left -> if (model.chip >= 0) { model.chip -= 1; sounds?.move() } else back()
            Direction.Right -> {
                val chips = model.rows.getOrNull(model.row)?.chips.orEmpty()
                if (model.chip < chips.lastIndex) { model.chip += 1; sounds?.move() } else if (chips.isNotEmpty()) sounds?.edge()
            }
            else -> {
                model.chip = -1
                val rows = model.rows
                val next = nextRow(rows.map { !it.header }, model.row, if (dir == Direction.Down) 1 else -1)
                if (next != model.row) {
                    model.row = next
                    sounds?.move()
                }
            }
        }
    }

    private fun back() {
        if (model.ride >= 0) return
        if (model.edit != null) return putBack()
        if (model.page == CcPage.Main) return close()
        if (model.page == CcPage.Eq && eqFromAudio) {
            eqFromAudio = false
            sounds?.back()
            return show(CcPage.Audio)
        }
        val audioBack = audioFrom
        if (model.page == CcPage.Audio && audioBack != null) {
            audioFrom = null
            sounds?.back()
            show(audioBack)
            if (audioBack == CcPage.Playing) model.row = model.nowKeys.indexOf(NowRules.Key.Sound).coerceAtLeast(0)
            return
        }
        if (model.page == CcPage.Queue) {
            sounds?.back()
            show(CcPage.Playing)
            model.row = model.nowKeys.indexOf(NowRules.Key.UpNext).takeIf { it >= 0 } ?: NowRules.first(model.nowKeys)
            return
        }
        if (model.page == CcPage.Modes) {
            sounds?.back()
            show(CcPage.Picture)
            model.row = model.rows.indexOfFirst { it.key == "pic-format" }.coerceAtLeast(0)
            return
        }
        if (model.page == shortcutPage) return close()
        val from = when (model.page) {
            CcPage.Audio -> CcItem.Audio
            CcPage.Wifi -> CcItem.Wifi
            CcPage.Profiles -> CcItem.Profile
            CcPage.Sleep -> CcItem.Sleep
            CcPage.Eq -> CcItem.Audio
            CcPage.Picture, CcPage.Modes -> CcItem.Diagnostics
            CcPage.Notices -> CcItem.Notices
            CcPage.Playing, CcPage.Queue -> if (model.track != null) CcItem.NowPlaying else CcLayout.FIRST
            CcPage.Main -> model.focus
        }
        model.page = CcPage.Main
        model.focus = from
        sounds?.back()
    }

    private fun show(page: CcPage) {
        // Neon Tokyo OS: the notices new as the page opens keep their heading while it shows
        model.undo = null
        model.undoAll = null
        if (page == CcPage.Notices) {
            val list = com.lumera.app.os.OsNotices.list
            val unread = com.lumera.app.os.OsNotices.unread
            model.noticesNew = list.take(unread)
            model.noticesOpenedAt = System.currentTimeMillis()
            com.lumera.app.os.OsNotices.seen(service)
            model.mutedApps = com.lumera.app.os.OsAppNotices.mutedApps(service)
        }
        if (page == CcPage.Playing) {
            if (model.track == null) return
            model.page = page
            model.nowScrub = false
            model.row = NowRules.first(model.nowKeys)
            return
        }
        model.page = page
        model.chip = -1
        if (page == CcPage.Wifi) net.scan()
        if (page == CcPage.Audio) readWired()
        refresh()
        val rows = model.rows
        // The list opens on what is in use now
        val now = rows.indexOfFirst { it.checked && !it.header }
        model.row = firstRow(rows.map { !it.header }, if (now >= 0) now else 0)
        // (Up next opens on what comes next, what plays now one Up above it)
        if (page == CcPage.Queue) rows.indexOfFirst { it.key.startsWith("queue:") }.takeIf { it >= 0 }?.let { model.row = it }
    }

    private fun select() {
        if (model.ride >= 0) return
        // OS: a switch says so with its own click instead of the drop
        if (!(NeonOs.active && model.page == CcPage.Main && model.focus == CcItem.Quiet)) sounds?.select()
        if (model.page == CcPage.Main) {
            model.pressed = model.focus to SystemClock.uptimeMillis()
            when (model.focus) {
                CcItem.Profile -> show(CcPage.Profiles)
                CcItem.Power -> powerOff()
                CcItem.Wifi -> show(CcPage.Wifi)
                CcItem.Quiet -> {
                    val on = !model.quiet
                    Quiet.set(service, on)
                    model.quiet = on
                    sounds?.toggle(on)
                }
                CcItem.Audio -> show(CcPage.Audio)
                CcItem.Sleep -> show(CcPage.Sleep)
                CcItem.Screensaver -> { closeNow(); startScreensaver() }
                // Neon Tokyo OS: the Picture page (modes, frame rate matching, the signal check)
                CcItem.Diagnostics -> if (NeonOs.box) show(CcPage.Picture) else { closeNow(); actions.diagnostics() }
                CcItem.Gaming -> { closeNow(); actions.hud() }
                // Neon Tokyo OS: its own Settings over Home (Android's own are its last row)
                CcItem.Settings -> if (com.lumera.app.os.NeonOs.active) leaveTo("settings") else { closeNow(); start(Intent(Settings.ACTION_SETTINGS)) }
                // Neon Tokyo OS: what left Home's top bar for Apple's layout
                // (its own phone mode, built in: the code, screen sharing, YouTube from phones, the
                // room; never another company's receiver app)
                CcItem.AirPlay -> if (NeonOs.active) leaveTo("phone") else { closeNow(); com.lumera.app.launcher.HomeApps.open(service, com.lumera.app.launcher.HomeCatalog.AirPlay) }
                CcItem.Inputs -> leaveTo("inputs")
                CcItem.Bluetooth -> leaveTo("bluetooth")
                CcItem.Motion -> leaveTo("motion")
                CcItem.Notices -> show(CcPage.Notices)
                CcItem.NowPlaying -> show(CcPage.Playing)
                CcItem.Themes -> leaveTo("themes")
                CcItem.Photos -> leaving { com.lumera.app.album.AlbumActivity.open(service) }
                CcItem.Equalizer -> { eqFromAudio = false; show(CcPage.Eq) }
                CcItem.Lamps -> turnLamps()
                // (a mode another part of the OS added while it is in use, see CcExtra)
                CcItem.Extra -> { closeNow(); CcExtra.open?.invoke(service) }
            }
            return
        }
        if (model.page == CcPage.Playing) return nowSelect()
        val row = model.rows.getOrNull(model.row)?.takeIf { !it.header } ?: return
        if (model.chip >= 0 && row.key.startsWith("notice:")) return noticeChip(row, model.chip)
        when {
            NeonOs.active && (row.key == "tv" || row.key == "hdmi" || row.key.startsWith("bt:")) -> pickSound(row.key)
            row.key == "tv" || row.key == "hdmi" -> {
                val to = if (row.key == "tv") WiredOutput.Speakers else WiredOutput.Hdmi
                val now = model.connected
                val switchWired = model.wired?.let { it.inUse != to } ?: (to == WiredOutput.Hdmi)
                if (now == null && !switchWired) return back()
                closeNow()
                if (previewDevices != null) return
                if (now != null) {
                    // The Bluetooth device lets go first; then the TV's own output, if it must change
                    val app = service.applicationContext
                    sendSound(now, disconnect = true, then = if (switchWired) fun() { SoundOutputs.switch(app, to, back = true) } else null)
                } else if (!SoundOutputs.switch(service, to, back = true)) {
                    com.lumera.app.os.OsNote.say(service, "Nothing on this TV can open that")
                }
            }
            row.key.startsWith("bt:") -> {
                val device = model.devices.firstOrNull { "bt:${it.address}" == row.key } ?: return
                // A device that is connected lets go, and the sound comes back to the TV's speakers
                closeNow()
                sendSound(device, disconnect = device.connected)
            }
            row.key == "bt-settings" -> leaving { start(BluetoothHelper.settingsIntent(service)) }
            row.key.startsWith("wifi:") -> {
                if (row.checked) return back()
                val name = row.key.removePrefix("wifi:")
                if (NeonOs.box && pickWifi(name)) return
                closeNow()
                val helped = BluetoothHelper.request(service, name, BluetoothHelper.Task.Wifi, back = true)
                if (!start(Intent(Settings.ACTION_WIFI_SETTINGS))) BluetoothHelper.cancel()
                else if (!helped) com.lumera.app.os.OsNote.say(service, "Pick $name in the list", long = true)
            }
            row.key == "wifi-settings" || row.key == "eth" -> leaving { start(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            row.key == "allow-names" -> leaving { ControlSetupActivity.open(service, names = true) }
            row.key == "themes" -> leaveTo("themes")
            row.key.startsWith("profile:") -> {
                HomeProfiles.get(service).select(row.key.removePrefix("profile:"))
                readRounds()
                com.lumera.app.launcher.OsDayNight.follow(service)
                refresh()
                back()
            }
            row.key == "eq-open" -> { eqFromAudio = true; show(CcPage.Eq) }
            row.key.startsWith("eq:") -> {
                // The sound changes at once and the list stays, to hear the next one
                NeonEq.pick(service, row.key.removePrefix("eq:"))
                model.rowPressed = row.key to SystemClock.uptimeMillis()
                readEq()
            }
            row.key == "eq-tv" -> leaving { start(Intent(Settings.ACTION_SOUND_SETTINGS)) }
            row.key == "pic-format" -> show(CcPage.Modes)
            row.key == "notices-clear" -> {
                val gone = com.lumera.app.os.OsNotices.list
                com.lumera.app.os.OsNotices.clear(service)
                model.undo = null
                model.row = 0
                // Neon Tokyo OS: the top says what went, with Undo, the focus on it; it stays while
                // the focus does and goes six seconds after the focus moves on
                if (com.lumera.app.os.NeonOs.active && gone.isNotEmpty()) {
                    Log.i(TAG, "notices cleared ${gone.size}")
                    model.undoAll = gone
                    keepWhileFocused("notice-undo-all", { model.undoAll === gone }) { model.undoAll = null }
                }
            }
            row.key == "notice-undo-all" -> {
                model.undoAll?.let { gone ->
                    Log.i(TAG, "notices restored ${gone.size}")
                    model.undoAll = null
                    com.lumera.app.os.OsNotices.restoreAll(service, gone)
                    model.row = 0
                    val sel = model.rows.map { !it.header }
                    if (sel.getOrNull(0) == false) model.row = nextRow(sel, 0, 1)
                }
            }
            row.key == "notices-none" -> back()
            row.key == "notice-undo" -> {
                model.undo?.let { (n, at) ->
                    Log.i(TAG, "notice restored ${n.title}")
                    model.undo = null
                    com.lumera.app.os.OsNotices.restore(service, n, at)
                }
            }
            row.key.startsWith("notice:") -> openNotice(row.key)
            row.key.startsWith("queue:") -> nowQueue(row.key.removePrefix("queue:").toLongOrNull() ?: return)
            // (what plays now, at the queue's head: OK goes back to its page)
            row.key == "queue-now" -> show(CcPage.Playing)
            row.key.startsWith("mute:") -> {
                // The switch turns in place, the list stays
                val pkg = row.key.removePrefix("mute:")
                val quieten = pkg !in model.mutedApps
                com.lumera.app.os.OsAppNotices.setMuted(service, pkg, quieten)
                model.mutedApps = com.lumera.app.os.OsAppNotices.mutedApps(service)
                model.rowPressed = row.key to SystemClock.uptimeMillis()
                Log.i(TAG, "banners ${if (quieten) "off" else "on"} for $pkg")
            }
            row.key == "pic-best" -> {
                model.rowPressed = row.key to SystemClock.uptimeMillis()
                // (on at once; what the box then says stands)
                model.bestPicture = true
                // It may ask for root (Magisk asks Adrian once) and reads the system: off the main thread
                Thread {
                    com.lumera.app.os.BestPicture.apply(service)
                    handler.post { readDisplaySoon() }
                    handler.postDelayed({ readDisplaySoon() }, 1200)
                }.apply { isDaemon = true }.start()
            }
            row.key == "pic-match" -> {
                if (model.ugoosAfr) return
                DisplayPrefs.setMatchRate(service, !model.matchRate)
                // (turned at the press; what the system says is read behind it: speed critic, round 31)
                model.matchRate = !model.matchRate
                model.rowPressed = row.key to SystemClock.uptimeMillis()
                readDisplaySoon()
            }
            row.key == "pic-upscale" -> {
                DisplayPrefs.nextUpscale(model.upscale).let { DisplayPrefs.setUpscale(service, it); model.upscale = it }
                model.rowPressed = row.key to SystemClock.uptimeMillis()
                readDisplaySoon()
            }
            row.key == "pic-diag" -> { closeNow(); actions.diagnostics() }
            row.key == "pic-box" -> {
                leaving { if (!start(Intent("android.settings.DISPLAY_SETTINGS"))) start(Intent(Settings.ACTION_SETTINGS)) }
            }
            row.key.startsWith("mode:") -> {
                // The picture changes behind the panel at once and the list stays, to see the next
                row.key.removePrefix("mode:").let { if (it == "auto") "" else it }.let { DisplayPrefs.setUiPick(service, it); model.uiPick = it }
                model.rowPressed = row.key to SystemClock.uptimeMillis()
                readDisplaySoon()
                handler.postDelayed({ readDisplaySoon() }, 1200)
            }
            row.key.startsWith("sleep:") -> {
                setSleep(row.key.removePrefix("sleep:").toIntOrNull() ?: 0, quiet = false)
                back()
            }
        }
    }

    /**
     * Neon Tokyo OS: OK on a notice. An app's opens that app where the notification points (and
     * leaves the list, as it does on a phone); the box's own open the page about what they tell.
     */
    /** The notice a row of the Notices page is ("notice:<at>:<index>"). */
    private fun noticeOf(key: String): com.lumera.app.os.OsNotices.Notice? {
        val parts = key.split(':')
        val at = parts.getOrNull(1)?.toLongOrNull() ?: return null
        val list = model.noticesShown()
        return list.getOrNull(parts.getOrNull(2)?.toIntOrNull() ?: -1)?.takeIf { it.at == at } ?: list.firstOrNull { it.at == at }
    }

    /**
     * An Undo row's life: it stays while the focus is on [key] and goes six seconds after the focus
     * moves on (while [still] holds); [end] takes it away, and the focus stays where it was.
     */
    private fun keepWhileFocused(key: String, still: () -> Boolean, end: () -> Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        val expire = object : Runnable {
            override fun run() {
                if (!still()) return
                if (model.rows.getOrNull(model.row)?.key == key) { main.postDelayed(this, 6_000L); return }
                val focused = model.rows.getOrNull(model.row)?.key
                val wasAbove = model.rows.indexOfFirst { it.key == key }.let { it in 0 until model.row }
                end()
                val left = model.rows.map { !it.header }
                if (left.isNotEmpty()) {
                    // (the row in focus keeps it, though the list above it got one shorter)
                    val same = model.rows.indexOfFirst { it.key == focused }
                    val at = (if (same >= 0) same else if (wasAbove) model.row - 1 else model.row).coerceIn(0, left.lastIndex)
                    model.row = if (left[at]) at else nextRow(left, at, -1)
                }
            }
        }
        main.postDelayed(expire, 6_000L)
    }

    /**
     * Neon Tokyo OS: OK on one of a notice's buttons. Clear takes just that notice out of the list,
     * the focus staying on the row that comes up into its place; the app's own button does what it
     * says in the app (the notice goes, as a phone's does once acted on).
     */
    private fun noticeChip(row: CcRow, index: Int) {
        val n = noticeOf(row.key) ?: return
        val label = row.chips.getOrNull(index) ?: return
        model.chip = -1
        model.rowPressed = row.key to SystemClock.uptimeMillis()
        // (an Open of the box's own before the app's buttons: OK on it does what OK on the row does)
        val lead = (row.chips.size - 1 - com.lumera.app.os.OsAppNotices.buttonsOf(n.key).size).coerceAtLeast(0)
        if (lead > 0 && index == 0) {
            Log.i(TAG, "notice ${n.title}: $label")
            openNotice(row.key)
            return
        }
        if (index == row.chips.lastIndex) {
            Log.i(TAG, "notice cleared ${n.title}")
            val place = model.noticesShown().indexOf(n)
            com.lumera.app.os.OsNotices.drop(service, n)
            // (its place says so, with Undo, the focus on it: it stays while the focus does, and
            // goes six seconds after the focus moves on)
            if (com.lumera.app.os.NeonOs.active && place >= 0) {
                val gone = n to place
                model.undo = gone
                keepWhileFocused("notice-undo", { model.undo === gone }) { model.undo = null }
            }
            val rows = model.rows
            val sel = rows.map { !it.header }
            val at = model.row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
            model.row = if (sel.getOrNull(at) == true) at else nextRow(sel, at, 1).takeIf { it != at } ?: nextRow(sel, at, -1)
            return
        }
        Log.i(TAG, "notice ${n.title}: $label")
        val key = n.key
        closeNow()
        if (key == null || !com.lumera.app.os.OsAppNotices.press(key, index - lead)) com.lumera.app.os.OsNote.say(service, "Couldn't do that")
        else com.lumera.app.os.OsNotices.drop(service, n)
    }

    private fun openNotice(key: String) {
        val n = noticeOf(key) ?: return
        val to = NoticeRules.goesTo(n.pkg, n.glyph, n.key)
        Log.i(TAG, "notice ${n.title} -> $to")
        when (to) {
            NoticeRules.To.App -> leaving {
                if (!com.lumera.app.os.OsAppNotices.open(service, n)) com.lumera.app.os.OsNote.say(service, "Couldn't open it")
                else com.lumera.app.os.OsNotices.drop(service, n)
            }
            NoticeRules.To.Sound -> { audioFrom = CcPage.Notices; show(CcPage.Audio) }
            NoticeRules.To.Controllers -> leaveTo("settings:remotes")
            NoticeRules.To.Captures -> leaving {
                start(
                    Intent(service, com.lumera.app.launcher.NeonHomeActivity::class.java)
                        .putExtra("tab", "games")
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
            NoticeRules.To.Phone -> leaveTo("phone")
            // (the stream that went live, in the box's own YouTube: the notice goes, as an app's
            // does once opened)
            NoticeRules.To.YouTube -> {
                val id = NoticeRules.liveVideo(n.key) ?: return
                leaving { val open = runCatching {
                    service.startActivity(
                        Intent(service, com.lumera.app.youtube.YouTubeActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_VIDEO, id)
                            .putExtra("title", n.detail.orEmpty())
                    )
                }.isSuccess
                if (open) com.lumera.app.os.OsNotices.drop(service, n) else com.lumera.app.os.OsNote.say(service, "Couldn't open it") }
            }
            NoticeRules.To.Nowhere -> Unit
        }
    }

    /** Neon Tokyo OS: a title picked from the queue plays, and the page of what plays comes back. */
    private fun nowQueue(id: Long, there: Boolean = false) {
        val track = model.track ?: return
        val at = track.queue.indexOfFirst { it.id == id }
        val entry = track.queue.getOrNull(at) ?: return
        if (!there) Log.i(TAG, "now playing: queue ${entry.title}")
        val demo = demoTrack
        // The app is asked at the press; the line's train rides to the song before the page turns
        // (what the app says meanwhile is shown when it is there)
        if (!there && NeonOs.active) {
            model.ride = at + 1
            if (demo == null) nowPlaying?.skipTo(id)
            handler.postDelayed({
                if (model.ride < 0) return@postDelayed
                model.ride = -1
                if (demo != null) nowQueue(id, there = true)
                else { setTrack(nowPlaying?.track?.value); if (isOpen && model.track != null) show(CcPage.Playing) }
            }, NightLineRules.RIDE_MS + 40L)
            return
        }
        if (demo != null) {
            val rest = demo.queue.drop(at + 1)
            setTrack(demo.copy(
                title = entry.title, artist = entry.artist ?: demo.artist, art = entry.art ?: demo.art, position = 0L, positionAt = SystemClock.elapsedRealtime(),
                queue = rest, upNext = rest.firstOrNull()?.title, extras = demo.extras.map { it.copy(on = false) }
            ).also { demoTrack = it })
        } else nowPlaying?.skipTo(id)
        show(CcPage.Playing)
    }

    /** Neon Tokyo OS: a step through what plays from its time line (the CI's stand-in moves too). */
    private fun nowSeek(ms: Long) {
        val demo = demoTrack
        Log.i(TAG, "now playing: seek ${if (ms < 0) "back" else "ahead"}")
        if (demo != null) {
            val now = SystemClock.elapsedRealtime()
            val to = (demo.positionNow(now) + ms).coerceIn(0L, demo.duration.coerceAtLeast(0L))
            setTrack(demo.copy(position = to, positionAt = now).also { demoTrack = it })
        } else {
            // (the line moves with every step, and the app is asked once, when the steps rest: a
            // held key asked twenty times a second, each time from the place the app last told,
            // so it crept or leapt and a streamed song loaded at every step, the speed critic,
            // round 24)
            val track = model.track
            val step = SystemClock.uptimeMillis()
            if (track == null || track.position < 0 || !NowRules.seeks(track.actions)) nowPlaying?.seekBy(ms)
            else {
                if (step - seekStepAt < SEEK_PACE_MS) return
                seekStepAt = step
                val now = SystemClock.elapsedRealtime()
                val from = seekTo.takeIf { it >= 0 } ?: track.positionNow(now)
                seekTo = (from + ms).coerceIn(0L, track.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
                seekSent = false
                setTrack(track)
                handler.removeCallbacks(seekSend)
                handler.removeCallbacks(seekOver)
                handler.postDelayed(seekSend, SEEK_REST_MS)
            }
        }
        sounds?.move()
    }

    /** Neon Tokyo OS: where the time line is being moved to, -1 while it isn't. */
    private var seekTo = -1L
    private var seekStepAt = 0L
    /** The app has been asked to go there, and has not said yet that it has. */
    private var seekSent = false
    private val seekSend = Runnable { sendSeek() }
    private val seekOver = Runnable {
        seekTo = -1L
        if (demoTrack == null && isOpen) setTrack(nowPlaying?.track?.value)
    }

    private fun sendSeek() {
        handler.removeCallbacks(seekSend)
        if (seekTo < 0 || seekSent) return
        seekSent = true
        Log.i(TAG, "now playing: seek to ${seekTo / 1000} s")
        nowPlaying?.seekTo(seekTo)
        // (an app that never tells where it went: its own word again after this)
        handler.postDelayed(seekOver, SEEK_TOLD_MS)
    }

    /** [track] as it is shown: at the place it is being moved to until its app is there. */
    private fun moving(track: com.lumera.app.launcher.Track?): com.lumera.app.launcher.Track? {
        if (seekTo < 0) return track
        // (another title, or gone: what was being moved is not there any more)
        val was = model.track
        val other = track == null || (was != null && (was.title != track.title || was.packageName != track.packageName))
        if (other || (seekSent && kotlin.math.abs(track!!.positionNow() - seekTo) < SEEK_THERE_MS)) {
            handler.removeCallbacks(seekSend)
            handler.removeCallbacks(seekOver)
            seekTo = -1L
            return track
        }
        return track!!.copy(position = seekTo, positionAt = SystemClock.elapsedRealtime())
    }

    /** OK on the Now Playing page: the button in focus does what it says. */
    private fun nowSelect() {
        // (OK on the time line plays or pauses, as tvOS's does)
        if (model.nowScrub) {
            val play = model.nowKeys.indexOf(NowRules.Key.Play)
            if (play >= 0) { model.row = play; model.nowScrub = false; nowSelect(); model.nowScrub = true }
            return
        }
        val key = model.nowKeys.getOrNull(model.row) ?: return
        model.nowPressed = key to SystemClock.uptimeMillis()
        Log.i(TAG, "now playing: $key")
        val np = nowPlaying
        val demo = demoTrack
        when (key) {
            NowRules.Key.Play -> if (demo != null) {
                // (the CI's stand-in pauses and plays as a real one would)
                val now = SystemClock.elapsedRealtime()
                setTrack(demo.copy(playing = !demo.playing, position = demo.positionNow(now), positionAt = now).also { demoTrack = it })
            } else if (NeonOs.active) {
                val want = !(model.track?.playing ?: return)
                playWish = want
                wish()
                np?.play(want)
            } else np?.toggle()
            NowRules.Key.Previous -> np?.previous()
            NowRules.Key.Next -> np?.next()
            NowRules.Key.Back -> np?.seekBy(-NowRules.STEP_MS)
            NowRules.Key.Ahead -> np?.seekBy(NowRules.STEP_MS)
            NowRules.Key.Open -> {
                closeNow()
                if (demo == null && np?.open() != true) com.lumera.app.os.OsNote.say(service, "Couldn't open it")
            }
            NowRules.Key.Sound -> {
                audioFrom = CcPage.Playing
                show(CcPage.Audio)
            }
            NowRules.Key.UpNext -> show(CcPage.Queue)
            // The app's own buttons (like, shuffle): sent to it as its own remote would; the CI's
            // stand-in lights its own
            NowRules.Key.ExtraA, NowRules.Key.ExtraB -> {
                val track = model.track ?: return
                val at = NowRules.extraAt(key, track.extras.size) ?: return
                val extra = track.extras.getOrNull(at) ?: return
                Log.i(TAG, "now playing: ${extra.name}")
                if (demo != null) {
                    val turned = demo.extras.mapIndexed { i, e -> if (i == at) e.copy(on = !e.on) else e }
                    setTrack(demo.copy(extras = turned).also { demoTrack = it })
                } else {
                    if (NeonOs.active) {
                        extraWish = if (extraWish == null) extra else null
                        wish()
                    }
                    np?.custom(extra.action)
                }
            }
        }
    }

    // Neon Tokyo OS: Play and the app's own buttons (like, shuffle) show as pressed at once. The
    // app's word takes over as it says the same, or after [WISH_MS]: one that did nothing with it
    // gets its own state back (the speed critic, round 25: they turned only when it answered)
    private var playWish: Boolean? = null
    private var extraWish: com.lumera.app.launcher.TrackExtra? = null
    private var wishFor: String? = null
    private val wishOver = Runnable {
        playWish = null
        extraWish = null
        if (demoTrack == null && isOpen) setTrack(nowPlaying?.track?.value)
    }

    private fun wish() {
        wishFor = model.track?.let { it.packageName + it.title }
        handler.removeCallbacks(wishOver)
        handler.postDelayed(wishOver, WISH_MS)
        setTrack(nowPlaying?.track?.value)
    }

    /** [track] with what was asked of it and isn't told yet. */
    private fun wished(track: com.lumera.app.launcher.Track?): com.lumera.app.launcher.Track? {
        if (playWish == null && extraWish == null) return track
        if (track == null || wishFor != track.packageName + track.title) {
            playWish = null
            extraWish = null
            handler.removeCallbacks(wishOver)
            return track
        }
        var shown: com.lumera.app.launcher.Track = track
        playWish?.let { want ->
            if (track.playing == want) playWish = null
            else {
                val now = SystemClock.elapsedRealtime()
                shown = shown.copy(playing = want, position = if (track.position < 0) track.position else track.positionNow(now), positionAt = now)
            }
        }
        extraWish?.let { pressed ->
            // (another icon, name or action is the app's own answer)
            if (track.extras.none { it == pressed }) extraWish = null
            else shown = shown.copy(extras = track.extras.map { if (it == pressed) it.copy(on = !it.on) else it })
        }
        return shown
    }

    /** What plays changed (or stopped): Now Playing follows, and the focus never stays on a tile that left. */
    private fun setTrack(told: com.lumera.app.launcher.Track?) {
        // (on the way to a song picked from Up next: the list stands still under the train)
        if (model.ride >= 0 && told != null) return
        val track = wished(moving(told))
        model.track = track
        CcLayout.playing = track != null
        if (track == null) {
            model.nowScrub = false
            // (and Up next with it: Back there led to a page with nothing playing, and did nothing)
            if (model.page == CcPage.Playing || model.page == CcPage.Queue) {
                model.page = CcPage.Main
                model.focus = CcLayout.FIRST
            }
            if (model.focus == CcItem.NowPlaying) model.focus = CcLayout.FIRST
        } else if (model.page == CcPage.Playing) {
            model.row = model.row.coerceIn(0, (model.nowKeys.size - 1).coerceAtLeast(0))
            // (a new track whose line can't be moved: the focus goes back to its buttons)
            if (model.nowScrub && !(NowRules.scrubs(track.actions, track.duration) && track.position >= 0)) model.nowScrub = false
        }
    }

    // ---- Neon Tokyo OS: the sound moves at the press, the page stays ----

    /** Picked while another pick was still on its way: the last one, sent when that one is over. */
    private var soundNext: String? = null
    private val soundLate = Runnable { soundOver(false) }
    private val soundSaid = Runnable { if (model.soundAsk?.failed == true) model.soundAsk = null }

    /**
     * OK on an output: its row is ticked and says what goes on, the panel stays. The box moves the
     * sound behind it (the settings hand works under the panel's own still of the screen); where
     * it can't, the tick goes back and the row says so. A device already in use lets go.
     */
    private fun pickSound(key: String) {
        val asking = model.soundAsk?.takeIf { !it.failed }
        val truth = model.soundNow
        // (it lets go: the sound goes back to the box's own way out)
        val own = if (model.wired?.inUse == WiredOutput.Hdmi) "hdmi" else "tv"
        val to = if (key == truth && asking == null && key.startsWith("bt:")) own else key
        if (asking != null) {
            // One at a time: shown now, sent when the one under way is done
            if (to == asking.key) return
            model.rowPressed = to to SystemClock.uptimeMillis()
            soundNext = to
            model.soundAsk = SoundAsk(to)
            return
        }
        if (to == truth) return back()
        sendAsk(to)
    }

    private fun sendAsk(to: String) {
        handler.removeCallbacks(soundLate)
        handler.removeCallbacks(soundSaid)
        soundNext = null
        // (changed back again before the first pick was through: it is there already)
        if (SoundAskRules.there(to, model.soundNow)) { model.soundAsk = null; return }
        soundSent = to
        model.soundAsk = SoundAsk(to)
        Log.i(TAG, "sound: $to asked")
        handler.postDelayed(soundLate, SOUND_LATE_MS)
        val preview = previewDevices
        if (preview != null) {
            // (the CI's stand-ins take as long as a real pair of headphones about does)
            handler.postDelayed({
                val list = preview.map { it.copy(connected = "bt:${it.address}" == to) }
                previewDevices = list
                model.devices = list
                model.wired = model.wired?.copy(inUse = if (to == "hdmi") WiredOutput.Hdmi else WiredOutput.Speakers)
                soundOver(true)
            }, 14_000L)
            return
        }
        // (the first frame of the tick before the work: opening a page of the box's takes a while)
        handler.postDelayed({ if (isOpen && soundSent == to) moveSound(to) }, 48L)
    }

    /** How long a network has to answer before its row says it did not. */
    private val WIFI_TOLD_MS = 15_000L

    private var soundSent: String? = null

    private fun moveSound(to: String) {
        val bt = bluetooth ?: HomeBluetooth(service)
        val app = service.applicationContext
        val now = model.connected
        SettingsHand.ended = { done -> soundOver(done) }
        val how: BtConnect = if (to.startsWith("bt:")) {
            bt.connect(to.removePrefix("bt:"), back = true)
        } else {
            val out = if (to == "hdmi") WiredOutput.Hdmi else WiredOutput.Speakers
            val wire = model.wired?.let { it.inUse != out } ?: (out == WiredOutput.Hdmi)
            // The Bluetooth device lets go first; then the TV's own output, if it must change
            if (now != null) bt.connect(now.address, disconnect = true, back = true, then = if (wire) fun() { SoundOutputs.switch(app, out, back = true) } else null)
            else if (!SoundOutputs.switch(service, out, back = true)) BtConnect.Failed
            else if (SettingsHand.pending != null) BtConnect.Helper else BtConnect.Settings
        }
        when (how) {
            BtConnect.Direct -> soundOver(true, SOUND_DIRECT_MS)
            // (the hand's page comes up under the panel: the still of what was there stands over it)
            BtConnect.Helper -> model.covering = true
            // (no hand to press it: the page is the remote's, and says what to pick)
            BtConnect.Settings -> {
                val name = model.devices.firstOrNull { "bt:${it.address}" == to }?.name
                closeNow()
                val note = if (name != null) "Pick $name and press Connect" else now?.let { "Pick ${it.name} and press Disconnect" }
                note?.let { com.lumera.app.os.OsNote.say(service, it, long = true) }
            }
            BtConnect.Failed -> soundOver(false)
        }
    }

    /** The box is done moving the sound, or gave up ([done] false). */
    private fun soundOver(done: Boolean, toldMs: Long = SOUND_TOLD_MS) {
        handler.removeCallbacks(soundLate)
        val sent = soundSent ?: return
        soundSent = null
        SettingsHand.ended = null
        if (!isOpen) { model.soundAsk = null; model.covering = false; return }
        val next = soundNext
        Log.i(TAG, "sound: $sent ${if (done) "done" else "not done"}")
        if (!done && model.covering) {
            // (the hand never found it: its page is still up under the panel, for the remote)
            BluetoothHelper.cancel()
            closeNow()
            com.lumera.app.os.OsNote.say(service, "Pick it here with the remote", long = true)
            return
        }
        model.covering = false
        if (next != null && next != sent) return sendAsk(next)
        scope.launch {
            // (the list hears of a connection a moment after the page that made it)
            if (done && previewDevices == null) {
                if (!sent.startsWith("bt:")) runCatching { SoundOutputs.read(service) }.getOrNull()?.let { model.wired = it }
                val end = SystemClock.uptimeMillis() + toldMs
                while (soundNext == null && !SoundAskRules.there(sent, model.soundNow) && SystemClock.uptimeMillis() < end) { bluetooth?.refresh(); delay(250) }
            }
            // (the panel went, or another pick is on its way)
            if (!isOpen || model.soundAsk == null || soundSent != null) return@launch
            soundNext?.takeIf { it != sent }?.let { return@launch sendAsk(it) }
            soundNext = null
            if (SoundAskRules.there(sent, model.soundNow)) model.soundAsk = null
            else {
                model.soundAsk = SoundAsk(sent, failed = true)
                handler.postDelayed(soundSaid, SOUND_SAID_MS)
            }
        }
    }

    /**
     * Neon Tokyo OS: OK on another network: its row is ticked and says so, and the panel stays while
     * the box joins it (the settings hand works under the panel's own still, as for the sound). It
     * was gone at the press and Android's page stood bare over what was there (speed critic, round
     * 31). False when no hand can press it: then the page is the remote's.
     */
    private fun pickWifi(name: String): Boolean {
        if (model.wifiAsk != null) return true
        if (!BluetoothHelper.available(service)) return false
        if (soundSent != null) dropSound()
        SettingsHand.ended = { done -> wifiOver(name, done) }
        if (!BluetoothHelper.request(service, name, BluetoothHelper.Task.Wifi, back = true)) { SettingsHand.ended = null; return false }
        Log.i(TAG, "wifi: joining")
        model.wifiAsk = name
        model.covering = true
        // (the tick's own frame first: opening a page of the box's takes a while)
        handler.postDelayed({
            if (model.wifiAsk == name && !start(Intent(Settings.ACTION_WIFI_SETTINGS))) { BluetoothHelper.cancel(); wifiOver(name, done = false) }
        }, 48L)
        return true
    }

    /** The hand pressed it and is out of the way, or left the page to the remote (a password, a name it never found). */
    private fun wifiOver(name: String, done: Boolean) {
        if (model.wifiAsk != name) return
        Log.i(TAG, "wifi: ${if (done) "pressed" else "left to the remote"}")
        if (!done) {
            model.wifiAsk = null
            BluetoothHelper.cancel()
            closeNow()
            com.lumera.app.os.OsNote.say(service, "Join $name here with the remote", long = true)
            return
        }
        model.covering = false
        scope.launch {
            val end = SystemClock.uptimeMillis() + WIFI_TOLD_MS
            while (isOpen && model.wifiAsk == name && model.net.ssid != name && SystemClock.uptimeMillis() < end) {
                delay(500)
                handler.removeCallbacks(netRefresh)
                handler.post(netRefresh)
            }
            if (model.wifiAsk != name) return@launch
            model.wifiAsk = null
            if (isOpen && model.net.ssid != name && model.canName) com.lumera.app.os.OsNote.say(service, "$name didn\u2019t answer", long = true)
        }
    }

    private fun dropSound() {
        handler.removeCallbacks(soundLate)
        handler.removeCallbacks(soundSaid)
        soundNext = null
        soundSent = null
        SettingsHand.ended = null
        model.soundAsk = null
        model.covering = false
        model.wifiAsk = null
        model.ride = -1
    }

    private fun sendSound(device: BtDevice, disconnect: Boolean, then: (() -> Unit)? = null) {
        if (previewDevices != null) return
        val bt = bluetooth ?: HomeBluetooth(service)
        val result = bt.connect(device.address, disconnect = disconnect, back = true, then = then)
        val note = when (result) {
            BtConnect.Direct -> "Connecting ${device.name}…"
            BtConnect.Helper -> null
            BtConnect.Settings -> if (disconnect) "Pick ${device.name} and press Disconnect" else "Pick ${device.name} and press Connect"
            BtConnect.Failed -> "Couldn't reach ${device.name}"
        }
        note?.let { com.lumera.app.os.OsNote.say(service, it, long = true) }
    }

    /** Brings Neon Home forward with one of its panels open (inputs, Bluetooth, motion). */
    /**
     * To one of Home's panels: asked for first, and this one springs out as it comes. It was gone at
     * once, and over a film or a game what lay under it stood bare until Home was up (speed critic,
     * round 29).
     */
    private fun leaveTo(panel: String) = leaving { openHomePanel(panel) }

    /** What is [asked] for first, the panel out of the way as it comes (a notice's app, a stream). */
    private fun leaving(asked: () -> Unit) {
        if (!NeonOs.box) closeNow()
        asked()
        if (NeonOs.box) close()
    }

    private fun openHomePanel(panel: String) {
        start(
            Intent(service, com.lumera.app.launcher.NeonHomeActivity::class.java)
                .putExtra(com.lumera.app.launcher.NeonHomeActivity.EXTRA_PANEL, panel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        )
    }

    private fun start(intent: Intent): Boolean = runCatching {
        service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Log.w(TAG, "Could not open $intent", it)
        com.lumera.app.os.OsNote.say(service, "Nothing on this TV can open that")
    }.isSuccess

    /** The TV's screensaver now: Android's own way in, or Neon Tokyo's when the TV has none. */
    private fun startScreensaver() {
        val system = Intent(Intent.ACTION_MAIN).setComponent(ComponentName("com.android.systemui", "com.android.systemui.Somnambulator"))
        val found = runCatching { service.packageManager.resolveActivity(system, 0) != null }.getOrDefault(false)
        if (found && runCatching { service.startActivity(system.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        start(Intent().setClassName(service, "com.lumera.app.dream.NeonDreamPreviewActivity"))
    }

    /** The screen fades to a line as an old TV's did, then the TV goes to standby. */
    private fun powerOff() {
        model.poweringOff = true
        handler.postDelayed({
            com.lumera.app.os.SleepQuiet.now(service)
            val asleep = Build.VERSION.SDK_INT >= 28 && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            if (!asleep) com.lumera.app.os.OsNote.say(service, "This TV doesn't let apps turn it off", long = true)
            closeNow()
        }, POWER_OFF_MS)
    }

    // ---- The sleep timer ----

    fun setSleep(minutes: Int, quiet: Boolean) {
        handler.removeCallbacks(sleepTick)
        model.sleepMinutes = minutes.coerceAtLeast(0)
        com.lumera.app.launcher.SleepTide.set(minutes)
        if (minutes <= 0) {
            sleepEndsAt[0] = 0L
            model.sleepLeft = -1L
            warning?.hide()
            warning = null
            com.lumera.app.remote_input.phone.PhoneRemote.fieldChanged()
            return
        }
        sleepEndsAt[0] = SystemClock.elapsedRealtime() + minutes * 60_000L
        com.lumera.app.remote_input.phone.PhoneRemote.fieldChanged()
        model.sleepLeft = minutes * 60_000L
        if (!quiet) com.lumera.app.os.OsNote.say(service, "The TV turns off in ${SleepRules.label(minutes)}")
        handler.post(sleepTick)
    }

    /** What is left of it now, or null while there is none. */
    fun sleepLeftNow(): Long? = sleepEndsAt[0].takeIf { it > 0L }?.let { (it - SystemClock.elapsedRealtime()).coerceAtLeast(0L) }

    private fun sleepStep() {
        val end = sleepEndsAt[0]
        if (end <= 0L) return
        val left = end - SystemClock.elapsedRealtime()
        model.sleepLeft = left.coerceAtLeast(0L)
        if (left <= 0L) {
            setSleep(0, quiet = true)
            closeNow()
            com.lumera.app.os.SleepQuiet.now(service)
            if (Build.VERSION.SDK_INT >= 28) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            return
        }
        if (left <= SleepRules.WARN_MS && warning == null && !isOpen) {
            val w = OverlayWindow(service, OverlayWindow.TOP_RIGHT, exitMs = 200L) { shown -> SleepWarning(model, shown) }
            if (w.show()) warning = w
        }
        // Each second while the number shows, each half minute before
        val next = if (left <= SleepRules.WARN_MS || isOpen) 1_000L - (left % 1_000L) else minOf(30_000L, left - SleepRules.WARN_MS)
        handler.postDelayed(sleepTick, next.coerceAtLeast(50L))
    }

    // ---- What the panel shows ----

    /** Where the TV's own sound goes, read off the main thread; the rows follow when it comes. */
    private fun readWired() {
        model.offerHdmi = SoundOutputs.isTv(service)
        if (previewDevices != null) {
            model.wired = WiredSound("Soundbar", hdmiOn = true, earc = true, inUse = WiredOutput.Speakers)
            return
        }
        scope.launch {
            val read = runCatching { SoundOutputs.read(service) }.getOrNull() ?: return@launch
            val key = model.rows.getOrNull(model.row)?.key
            model.wired = read
            // The focus stays on its row as the HDMI row comes in above the others
            if (key != null) model.rows.indexOfFirst { it.key == key }.takeIf { it >= 0 }?.let { model.row = it }
        }
    }

    private var netKnown = false
    private var namedFor: String? = null

    private fun refresh() {
        model.clock = clockNow()
        // The last reading shows while a fresh one is made off the main thread, so the panel's
        // opening spring never waits on it. Opened before there is any ([netWarm]): the connection
        // alone right away; the networks around, a whole scan's list from the system, never here
        // (the first opening stood still for it, run 752)
        if (!netKnown) {
            model.net = net.read()
            model.canName = net.canName
            netKnown = true
        }
        handler.removeCallbacks(netRefresh)
        handler.post(netRefresh)
        val profiles = HomeProfiles.get(service)
        model.profiles = profiles.profiles.value
        model.profile = profiles.active()
        // (the look's name and the TV's modes, a dozen readings of what is worn and a list from the
        // system: off the main thread, the last ones shown meanwhile; speed critic, round 29)
        if (NeonOs.active) {
            val of = model.profile
            if (of?.id != namedFor) { namedFor = of?.id; model.lookName = null }
            scope.launch {
                val name = of?.let { withContext(Dispatchers.Default) { com.lumera.app.launcher.wornLookName(service, it) } }
                if (model.profile?.id == of?.id) model.lookName = name
            }
        } else model.lookName = null
        model.quiet = Quiet.on(service)
        readEq()
        if (NeonOs.box) readDisplaySoon()
        previewDevices?.let { list ->
            model.devices = list
            model.btReady = true
            model.batteries = list.zip(listOf(98, 90)).associate { (d, level) -> d.address to level }
        }
    }

    /** The time as Home writes it in Neon Tokyo OS (4:44 or 16:44, no AM/PM), else the TV's own way. */
    private fun clockNow(): String =
        if (NeonOs.active) com.lumera.app.os.osClock(service)
        else DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())

    /** What the picture's page says, asked of the system off the main thread. */
    private fun readDisplaySoon() {
        scope.launch {
            val read = withContext(Dispatchers.Default) { HdmiModeOwner.read(service) to !HdmiModeOwner.neonSwitches(service) }
            readDisplay(read.first, read.second)
        }
    }

    private fun readDisplay(read: Pair<List<HdmiModeOwner.Mode>, HdmiModeOwner.Mode?> = HdmiModeOwner.read(service), ugoos: Boolean = !HdmiModeOwner.neonSwitches(service)) {
        val (modes, now) = read
        model.modes = modes
        model.modeNow = now
        model.uiPick = DisplayPrefs.uiPick(service)
        model.matchRate = DisplayPrefs.matchRate(service)
        model.upscale = DisplayPrefs.upscale(service)
        model.ugoosAfr = ugoos
        model.bestPicture = com.lumera.app.os.BestPicture.applied(service) && model.uiPick.isEmpty() && model.matchRate && !model.ugoosAfr
    }

    private fun readEq() {
        model.eqOutput = NeonEq.outputNow
        model.eqPreset = NeonEq.presetNow.id
        model.eqGlobal = NeonEq.global
    }

    private fun startLive() {
        if (live?.isActive == true) return
        val bt = if (previewDevices == null) HomeBluetooth(service).also { it.start() } else null
        bluetooth = bt
        // Scans, signal changes and network moves come in bursts: read the network once they settle,
        // off the main thread, so the panel's focus and springs never wait on the system
        stopWatching = net.watch {
            handler.removeCallbacks(netRefresh)
            handler.postDelayed(netRefresh, 400L)
        }
        NeonEq.onChange = { handler.post { if (isOpen) readEq() } }
        val np = if (NeonOs.active) (nowPlaying ?: com.lumera.app.launcher.NowPlaying(service).also { nowPlaying = it }).also { it.start() } else null
        live = scope.launch {
            // Neon Tokyo OS: Now Playing, as what plays changes (the CI's stand-in, while one is set)
            if (np != null) launch { np.track.collect { t -> setTrack(demoTrack ?: t) } }
            if (bt != null) {
                launch {
                    combine(bt.devices, bt.owners, bt.on, bt.permitted) { devices, owners, on, permitted -> listOf(devices, owners, on, permitted) }
                        .collect {
                            val profileId = HomeProfiles.get(service).active().id
                            val list = BtRules.corner(bt.devices.value, bt.owners.value, profileId)
                            model.devices = list
                            model.btReady = bt.on.value && bt.permitted.value
                            model.batteries = withContext(Dispatchers.IO) {
                                list.mapNotNull { d -> BtBattery.of(service, d.address)?.let { d.address to it } }.toMap()
                            }
                        }
                }
            }
            // The clock on its own beat, turned on the minute, never held up by the network's
            // reading below (round 25: the header said 22:16 while Home behind said 22:17)
            launch {
                while (isActive) {
                    model.clock = clockNow()
                    val end = sleepEndsAt[0]
                    model.sleepLeft = if (end > 0) (end - SystemClock.elapsedRealtime()).coerceAtLeast(0L) else -1L
                    delay(1_000L - System.currentTimeMillis() % 1_000L + 5L)
                }
            }
            while (isActive) {
                delay(1_000L)
                // four calls across processes: off the main thread, so the panel's focus never waits on them
                if (model.page != CcPage.Wifi) {
                    val read = withContext(Dispatchers.IO) { net.read() }
                    if (model.page != CcPage.Wifi) model.net = read
                }
            }
        }
    }

    /** The first reading, made well before anyone opens the panel. */
    private val netWarm = Runnable {
        if (netKnown) return@Runnable
        scope.launch {
            val (info, named) = withContext(Dispatchers.IO) { net.read() to net.canName }
            if (netKnown) return@launch
            model.net = info
            model.canName = named
            netKnown = true
        }
    }

    private val netRefresh = Runnable {
        if (!isOpen) return@Runnable
        scope.launch {
            val (info, list) = withContext(Dispatchers.IO) { net.read().let { it to net.networks(it.ssid) } }
            if (!isOpen) return@launch
            model.net = info
            model.canName = net.canName
            model.networks = list
        }
    }

    private fun stopLive() {
        handler.removeCallbacks(pickUp)
        handler.removeCallbacks(sayTip)
        model.held = null
        model.edit = null
        model.tip = false
        dropSound()
        handler.removeCallbacks(netRefresh)
        live?.cancel()
        live = null
        stopWatching?.invoke()
        stopWatching = null
        NeonEq.onChange = null
        bluetooth?.stop()
        bluetooth = null
        // (closed in the middle of moving the time line: it goes where it was let go)
        if (seekTo >= 0) {
            sendSeek()
            handler.removeCallbacks(seekOver)
            seekTo = -1L
        }
        nowPlaying?.stop()
    }

    companion object {
        private const val TAG = "ControlCenter"
        private val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A)
        /** As long as the tiles on Home wait before they are picked up. */
        private const val PICK_UP_MS = 480L
        private const val TIP_MS = 1_400L
        /** A held arrow's pace along what plays: ten steps of 10 s a second. */
        private const val SEEK_PACE_MS = 95L
        /** How long the time line rests before the app is asked to go there. */
        private const val SEEK_REST_MS = 320L
        /** How long the app has to say it is there, and how close to it counts. */
        private const val SEEK_TOLD_MS = 2_500L
        private const val SEEK_THERE_MS = 3_000L
        /** Neon Tokyo OS: the longest a picked output shows as on its way, how long the list has to
         *  hear of it, and how long a row says that it couldn't. */
        private const val SOUND_LATE_MS = 32_000L
        private const val SOUND_TOLD_MS = 4_000L
        private const val SOUND_DIRECT_MS = 12_000L
        private const val SOUND_SAID_MS = 5_000L
        /** Left open and forgotten, it goes by itself. */
        private const val IDLE_MS = 45_000L
        private const val GEAR_TWICE_MS = 600L

        /** Neon Tokyo OS: how long a press on Now Playing shows as done before the app has said so. */
        private const val WISH_MS = 1_500L
        private const val OS_STILL_WAIT_MS = 90L

        /** How long the panel waits for its still of the screen before it opens without one. */
        private const val STILL_WAIT_MS = 260L
        private const val REPLAY_MS = 400L
        private const val POWER_OFF_MS = 560L
    }
}
