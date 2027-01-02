package com.lumera.app.launcher

import com.lumera.app.os.osTv

import com.lumera.app.os.noWidow
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.BuildConfig
import com.lumera.app.control.CcPage
import com.lumera.app.os.DisplayPrefs
import com.lumera.app.os.HdmiModeOwner
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames
import com.lumera.app.os.OsNotices
import com.lumera.app.os.OsSounds
import com.lumera.app.os.osPress
import com.lumera.app.os.rememberOsTurn
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.motion.osTopFade
import java.util.Locale
import java.util.TimeZone

/**
 * Neon Tokyo OS's own Settings, as Apple TV's are laid out: the list on the right, and on the
 * left a large picture of what the row in focus is about, with a line saying what it does. The
 * box's whole set of settings in one place, in its own look, instead of Android's grey pages:
 * each row either changes a setting where it stands (Reduce motion, Match frame rate, Game mode,
 * the system sounds), opens the OS's own sheet for it (the looks, the Motion panel, pairing a
 * controller, the Control Center's pages), or, last of all, Android's own page for what only
 * Android can change (language, date and time, the box's name). Back steps out a page at a time,
 * landing on the row the page was opened from.
 */
internal enum class OsSetPage(val title: String, val glyph: Glyph, val blurb: String, val parent: OsSetPage? = null) {
    General("General", Glyph.Sliders, osTv("The box’s name, its language, the date and time, when it rests")),
    Profiles("Profiles", Glyph.Person, osTv("Who watches on this box: each one’s name, photo and own Home")),
    Look("Look & feel", Glyph.Sparkle, "Whole looks, wallpapers, glass, icons, clock faces and how Home moves"),
    Video("Video & audio", Glyph.TvScreen, "Resolution, frame rate and where the sound goes"),
    Network("Network", Glyph.Wifi, osTv("How the box is connected, and to which network")),
    Phone("Phone & sharing", Glyph.Phone, osTv("Share a phone’s screen, the phone remote, links sent to the box")),
    Voice("Voice & calendar", Glyph.Mic, "Talk to the box: whose voice, what it is called, and the calendars it knows"),
    Remotes("Remotes & controllers", Glyph.Gamepad, "Pair, test and look after your controllers"),
    Games("Games", Glyph.Arcade, "Game mode and what the Guide button does"),
    Access("Accessibility", Glyph.Access, osTv("Motion, contrast, captions and sounds, box-wide")),
    Notices("Notifications", Glyph.Bell, osTv("What the box has told you this week")),
    System("System", Glyph.Chip, osTv("About this box, updates and Android’s own settings")),

    // Pages opened from a row of another page, not on the main list
    Rest("Screensaver & sleep", Glyph.Dream, osTv("When Home goes quiet, the screensaver starts and the box sleeps"), parent = General),
    // Day & night's two looks and when they turn (critic t11: five rows of it stood in the middle of Look & feel)
    DayNight("Day & night", Glyph.DayKept, "One look while the sun is up, another once it has set", parent = Look),
    // The cat before the TV: its name and its coat (round 63: "a cat that never becomes yours")
    Cat("The cat", Glyph.Cat, "Somebody has always sat before that TV. Give it a name, and the coat it has", parent = Look),
    // The box alone: every version before this one, each a press from being the box's again
    // How much Home moves: one page, opened from Look & feel, from Accessibility and from the Control Center
    // (round 67: an older panel of pills stood for it, unlike the rest of the OS)
    Motion("How Home moves", Glyph.Motion, "How far the picture leans, how tiles grow, the apps’ own icons and the wake", parent = Look),
    Versions("Earlier versions", Glyph.Restart, "Every version before this one. Choose one and the whole box goes back to it", parent = System),
    // (one profile's own page, titled by its name: round t1 found the old chip editor unlike the rest of Settings)
    Profile("Profile", Glyph.Person, "Their name, their photo and their own Home", parent = Profiles);

    /** How deep in Settings: the main list 0, its pages 1, a page opened from one 2. */
    val depth: Int get() = if (parent == null) 1 else 2

    companion object {
        fun of(name: String?): OsSetPage? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

        /** Pages only the SK3 box has (its controllers and games); the TCL edition leaves them out. */
        val boxOnly = setOf(Remotes, Games, Voice)
    }
}

/** What a row does when chosen, and how it shows that (Choice: one of a list, a check by the one chosen). */
internal enum class RowKind { Go, Toggle, Info, Act, Choice }

/** One of the values a row can take, chosen from a list of its own (as tvOS's value lists). */
internal class SetChoice(val key: String, val title: String, val note: String? = null)

internal class OsSetRow(
    val key: String,
    val title: String,
    val value: String? = null,
    val kind: RowKind = RowKind.Go,
    val on: Boolean = false,
    val glyph: Glyph? = null,
    /** Said on the left while the row is in focus. */
    val note: String? = null,
    /** A profile: its face instead of a glyph, in the row and large on the left. */
    val face: HomeProfile? = null,
    /** The values OK lists to choose from (the row then opens that list), the one chosen, and what choosing does. */
    val choices: List<SetChoice>? = null,
    val chosen: String? = null,
    val choose: (String) -> Unit = {},
    /** Values that are the theme picker's cards on this tab, for this profile: each shown as its card's picture. */
    val cards: Pair<String, HomeProfile>? = null,
    /** A value list of text sizes: each shown as a line of words at its size. */
    val sizes: Boolean = false,
    /** A value list of colour filters: each shown as colours seen through it. */
    val tints: Boolean = false,
    /** The title's size against the list's own (a text size's value written at that size). */
    val titleScale: Float = 1f,
    /** A version of the OS: Home as it looked on it, large on the left. */
    val version: com.lumera.app.os.OsVersions.Version? = null,
    val act: () -> Unit = {}
)

/**
 * The last value chosen from a list, for ten minutes: the main list's first row then puts it
 * back (an idea from round t2: a change made by mistake, a page deep, found again in one press).
 */
internal object OsSetUndo {
    class Last(val row: String, val was: String, val now: String, val at: Long, val undone: Boolean = false, val undo: () -> Unit)

    var last by mutableStateOf<Last?>(null)
        private set
    private val before = ArrayDeque<Last>()

    /** The change still offered back, if it was made in the last ten minutes. */
    fun now(): Last? = last?.takeIf { System.currentTimeMillis() - it.at < 10 * 60_000L }

    /** How many more can be put back after it: a round of changes is taken back one by one, the newest first. */
    fun more(): Int = before.count { System.currentTimeMillis() - it.at < 10 * 60_000L }

    /** A change just made ([MOST] are kept; the same row changed again goes back to where it was before the first). */
    fun made(change: Last) {
        val top = last?.takeIf { !it.undone }
        if (top != null && top.row == change.row) {
            last = if (top.was == change.now) null else Last(change.row, top.was, change.now, change.at, undo = top.undo)
            if (last == null) next()
            return
        }
        top?.let { before.addLast(it) }
        while (before.size >= MOST) before.removeFirst()
        last = change
    }

    fun undone() { last = last?.let { Last(it.row, it.was, it.now, it.at, undone = true, undo = {}) } }

    /** The one before it takes its place. */
    fun next() { last = before.removeLastOrNull() }

    fun clear() { before.clear(); last = null }

    const val MOST = 10
}

/**
 * How Settings' lists follow the focus: not at all while the row in focus stands whole in the
 * list, else just far enough that it does, landing on a whole row's step ([gap] apart, [pad] in
 * from the list's edge) so the first row shown is never cut.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private class WholeRows(private val gap: Float, private val pad: Float) : androidx.compose.foundation.gestures.BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val pitch = size + gap
        return when {
            offset >= pad - 1f && offset + size <= containerSize + 1f -> 0f
            offset < pad -> offset - pad
            else -> {
                // the lowest step where the row stands whole
                val n = kotlin.math.floor((containerSize - pad - size) / pitch).coerceAtLeast(0f)
                offset - (pad + n * pitch)
            }
        }
    }
}

/** The row that opened a panel outside Settings, for when it comes back. */
private object OsSetBack {
    @Volatile var row: String? = null
    fun take(): String? = row.also { row = null }
}

/** The main list's first row, and the list of what it found (Settings' value-list slot holds it). */
private const val FIND = "find"

/** A word to find as Settings opens (the CI's hook, standing in for the keys). */
internal object OsSetFind {
    var ask by mutableStateOf<String?>(null)
}

/** Where Settings stands: a page (null: the main list), and the row whose values are listed, if any. */
private data class SetWhere(val page: OsSetPage?, val choosing: String?) {
    val depth: Int get() = (page?.depth ?: 0) + (if (choosing != null) 1 else 0)
}

/** What the left half shows for a row. */
private data class Shown(
    val key: String, val glyph: Glyph, val line: String, val face: HomeProfile?,
    val card: Triple<String, String, HomeProfile>? = null, val size: Float? = null, val tint: String? = null,
    // (a row that only says something: no "OK Choose" at the foot beside it)
    val info: Boolean = false,
    // (what OK does here, in a word)
    val ok: String = "Choose",
    val version: com.lumera.app.os.OsVersions.Version? = null,
    // (the cat's own portrait, in this coat)
    val cat: CatCoat? = null,
    // (the one whose voice it is, in person)
    val voice: com.lumera.app.assist.AssistVoice? = null,
    // (a PC being linked: where its program is, then the digits both screens show)
    val pc: Boolean = false,
    // (a row that makes Home easier to see: the small Home itself, and the words this large)
    val easy: String? = null,
    val easyAs: String? = null,
    // (what the room acts for this row, where it has no picture of its own)
    val scene: RoomScene = RoomScene(RoomAct.Home)
) {
    /** What the room's TV holds up close: within one kind it plays on in place, between two they melt; null: the whole room. */
    val near: String? get() = when {
        card != null -> "card:$key"
        easy != null -> "easy"
        size != null -> "size"
        tint != null -> "tint"
        version != null -> "version"
        face != null -> "face:${face.id}"
        cat != null -> "cat"
        voice != null -> "voice"
        pc -> "pc"
        else -> null
    }
}

/** The rows of Accessibility that are seen on the small Home as they are turned. */
private val EasyRows = setOf("motion:all", "motion:still", "motion:lean", "motion:pop", "motion:icons", "access:still", "access:motion", "access:contrast", "access:bold", "access:text")

private val Night = Color(0xFF050A1A)
/** The night over the blurred Home: deep sea, so golden light under it turns to dusk and never to grey-brown (critic t10). */
private val Sea = Color(0xFF040D2A)
private val Faint = Color.White.copy(alpha = 0.72f)

/** Where the room's TV is in the room's own picture, and the point a picture grows from to come out of it. */
private val RoomTvAt = androidx.compose.ui.graphics.TransformOrigin(0.275f, 0.335f)
private val RoomTvFrom = androidx.compose.ui.graphics.TransformOrigin(0.11f, 0.31f)
/** The same TV on the whole sheet: Settings comes out of it and goes back in. */
private val SheetTvAt = androidx.compose.ui.graphics.TransformOrigin(0.152f, 0.333f)
private val Ink = Color(0xFF0A1222)
private val RowShape = RoundedCornerShape(14.dp)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun OsSettingsSheet(
    start: OsSetPage?,
    lookName: String?,
    onPanel: (String, OsSetPage?) -> Unit,
    onWelcome: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    com.lumera.app.assist.IslandAside()
    var page by remember { mutableStateOf(start) }
    // The row whose values are listed in place of the page (tvOS's value lists), and its name
    var choosing by remember { mutableStateOf<String?>(null) }
    var choosingTitle by remember { mutableStateOf("") }
    // Where a page was opened from, and on which row: Back goes there, whichever page that was
    val openedFrom = remember { HashMap<OsSetPage, Pair<OsSetPage?, String?>>() }
    // Back on a list, the focus lands on the row just left (a page, a sub-page or a value list)
    // (and back from a panel a row opened, the picker or the evening shown on Home, on that row)
    var cameFromRow by remember { mutableStateOf(OsSetBack.take()) }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    // The page in view, as what each row shows on the left, and the row its focus goes to first:
    // the picture on the left is the row in focus among THESE, else that first row (round 33: a
    // row of the list being left took the focus back as it went, and its page's summary stood
    // beside the new page)
    var shownRows by remember { mutableStateOf<List<Shown>>(emptyList()) }
    var shownFirst by remember { mutableIntStateOf(0) }
    // The switch just pressed and the side it was turned to, until the setting itself says so
    var turned by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(turned) { if (turned != null) { kotlinx.coroutines.delay(1_500); turned = null } }
    // Settings that are not Compose state: read again after each change
    var tick by remember { mutableIntStateOf(0) }
    var pairing by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var backingUp by remember { mutableStateOf(false) }
    // The profile whose own page is open (Settings › Profiles › a profile), and a sheet laid over
    // that page (its name, photo, background, videos, widgets, Today cards)
    var profileId by remember { mutableStateOf(ProfileOpen.id) }
    LaunchedEffect(profileId) { ProfileOpen.id = profileId }
    var profileSheet by remember { mutableStateOf<String?>(null) }
    // The box's own name being typed (General › Name)
    var namingBox by remember { mutableStateOf(false) }
    var namingCat by remember { mutableStateOf(false) }
    var namingVoice by remember { mutableStateOf(false) }
    remember { OsCat.load(context) }
    var namingLook by remember { mutableStateOf(false) }
    // Find a setting: the words typed, and the keys to type them on
    var finding by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf("") }
    fun find(q: String) {
        found = q.trim()
        Log.i("OsSettings", "finding $found")
        cameFromRow = null
        page = null
        choosingTitle = "\u2018$found\u2019"
        choosing = FIND
    }
    LaunchedEffect(OsSetFind.ask) { OsSetFind.ask?.let { OsSetFind.ask = null; find(it) } }
    // (the list steps away while a sheet is laid over it)
    val under by androidx.compose.animation.core.animateFloatAsState(if (backingUp || SubSheet.on || profileSheet != null) 0f else 1f, tween(240), label = "OsSettingsUnder")

    // On its way out: Home comes nearer out of the room's own TV
    var leaving by remember { mutableStateOf(false) }
    fun back() {
        if (leaving) return
        val c = choosing
        val p = page
        when {
            c != null -> { cameFromRow = c; choosing = null }
            p == null -> leaving = true
            // (back on Profiles, on the profile's own row)
            p == OsSetPage.Profile -> { cameFromRow = "profile:$profileId"; page = p.parent }
            openedFrom[p] != null -> openedFrom.remove(p)?.let { (from, row) -> cameFromRow = row; page = from }
            else -> { cameFromRow = "page:${p.name}"; page = p.parent }
        }
    }

    LaunchedEffect(page, choosing) {
        Log.i("OsSettings", "page ${page?.name?.lowercase() ?: "main"}${choosing?.let { " values $it" } ?: ""}")
    }
    // Asked for another page while open (the Control Center's Settings pages): that page, not the
    // one still shown (run 50456553880: Settings stayed on Remotes when System was asked for)
    LaunchedEffect(start) { if (page != start) { openedFrom.clear(); cameFromRow = null; choosing = null; page = start } }
    DisposableEffect(Unit) { onDispose { Log.i("OsSettings", "closed") } }

    Dialog(
        onDismissRequest = { back() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        // Home behind keeps its own light: the night over it is drawn here
        val view = LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            // (the film under Home blurred too, where the box can)
            blurBehind(window, blur)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 200 else 300, easing = FastOutSlowInEasing)) }
        LaunchedEffect(leaving) {
            if (!leaving) return@LaunchedEffect
            // (the keys are Home's again from the press: an arrow right after Back was lost)
            (view.parent as? DialogWindowProvider)?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            try { rise.animateTo(0f, tween(if (OsAccess.still) 120 else 200, easing = androidx.compose.animation.core.FastOutLinearInEasing)) } finally { onDone() }
        }
        val links = rememberLink()
        val pads = rememberPads()
        val profiles = remember { HomeProfiles.get(context) }
        val profileList by profiles.profiles.collectAsState()
        val activeProfile by profiles.activeId.collectAsState()
        val profileShown = profileList.firstOrNull { it.id == profileId }
        // A profile's page is titled by its name
        fun titleOf(p: OsSetPage?): String = if (p == OsSetPage.Profile) profileShown?.name ?: OsSetPage.Profile.title else p?.title ?: "Settings"
        // (asked for from Who's watching?'s Add: a new profile, its name first)
        LaunchedEffect(Unit) {
            if (!ProfileOpen.adding) return@LaunchedEffect
            ProfileOpen.adding = false
            // (the guided start makes it theirs: name, look, motion, rest and widgets)
            onWelcome()
            OsWelcome.someoneNew(context)
        }
        // (its profile removed: back to Profiles)
        LaunchedEffect(page, profileShown == null) {
            if (page != OsSetPage.Profile || profileShown != null) return@LaunchedEffect
            // (read again a moment later: a profile being made as Settings opens is not there yet)
            kotlinx.coroutines.delay(400)
            if (page == OsSetPage.Profile && profiles.profiles.value.none { it.id == profileId }) {
                cameFromRow = "profiles:add"; choosing = null; page = OsSetPage.Profiles
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { sheetNight(rise.value) }
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value * under
                        if (!OsAccess.still) {
                            // (as if stepping back from Home into the room where its TV stands, and up to it again)
                            val k = 1f + (1f - rise.value) * (if (leaving) 1.5f else 0.7f)
                            scaleX = k; scaleY = k
                            transformOrigin = SheetTvAt
                        }
                    }
                    // (no foot under the list: its next row peeks out at the screen's foot, melting,
                    // so the list says it goes on; round 37 found the 8th row hidden without a sign)
                    .padding(start = Side, end = Side, top = 44.dp)
            ) {
                // The picture of what is in focus
                Box(Modifier.weight(0.4f).fillMaxHeight().padding(bottom = 24.dp), contentAlignment = Alignment.Center) {
                    val showing = shownRows.firstOrNull { it.key == focusedKey } ?: shownRows.getOrNull(shownFirst)
                        ?: Shown(page?.name ?: "main", page?.glyph ?: Glyph.Gear, page?.blurb ?: "Neon Tokyo OS", null, scene = roomOf("page:${page?.name}", true))
                    // One picture height for every row, the line under it on one place always
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // One room all along (round 62 counted four forms here): the whole of it for a row
                        // that does something, and up at its own TV for what is to be looked at. Going in
                        // to a list of values is walking up to the TV, Back is stepping away from it
                        val sitting = profileShown.takeIf { page == OsSetPage.Profile } ?: profileList.firstOrNull { it.id == activeProfile } ?: profileList.firstOrNull()
                        AnimatedContent(
                            targetState = showing,
                            contentKey = { it.near == null },
                            transitionSpec = {
                                val into = targetState.near != null
                                if (OsAccess.still) fadeIn(tween(120)) togetherWith fadeOut(tween(120)) using null
                                else if (into) (fadeIn(tween(150, delayMillis = 60)) + scaleIn(tween(360, easing = FastOutSlowInEasing), 0.42f, RoomTvFrom)) togetherWith
                                    (fadeOut(tween(190, delayMillis = 40)) + scaleOut(tween(360, easing = FastOutSlowInEasing), 2.1f, RoomTvAt)) using null
                                else (fadeIn(tween(220, delayMillis = 40)) + scaleIn(tween(360, easing = FastOutSlowInEasing), 2.1f, RoomTvAt)) togetherWith
                                    (fadeOut(tween(170)) + scaleOut(tween(360, easing = FastOutSlowInEasing), 0.42f, RoomTvFrom)) using null
                            },
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(width = 324.dp, height = ROOM_HEIGHT),
                            label = "OsSettingsPicture"
                        ) { s ->
                            if (s.near == null) OsRoom(s.scene, sitting) else OnRoomTv(s, sitting)
                        }
                        Spacer(Modifier.height(14.dp))
                        ShowcaseLine(showing.line)
                    }
                    // The keys at the foot on the left, where every sheet of the OS says them
                    // (round 28: under the list here alone)
                    Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        // (a row that only says something has nothing for OK to do: no "OK Choose"
                        // beside it, round t6 read one under "‘Screensaver’ is back")
                        if (!showing.info) SheetHint("OK", showing.ok)
                        // (says where Back goes: the page a value list came from, the page above, Settings;
                        // nothing while the box is on its way to another version: round 61)
                        if (com.lumera.app.os.OsVersions.going !is com.lumera.app.os.OsVersions.Going.Readying) SheetHint("Back", when {
                            choosing != null -> titleOf(page)
                            page == null -> "Close"
                            else -> (openedFrom[page]?.first ?: page?.parent)?.title ?: "Settings"
                        })
                    }
                }
                Spacer(Modifier.width(40.dp))
                Column(Modifier.weight(0.6f).fillMaxHeight()) {
                    // (on the rows' own keyline, where their marks start: round 31 found the title
                    // 26 px left of them)
                    Crossfade(
                        targetState = if (choosing != null) choosingTitle else titleOf(page),
                        animationSpec = tween(if (OsAccess.still) 160 else 220),
                        label = "OsSettingsTitle"
                    ) { title ->
                        BasicText(
                            title,
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 18.dp)
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    AnimatedContent(
                        targetState = SetWhere(page, choosing),
                        transitionSpec = {
                            // Deeper in from the right, back out to the left; Reduce motion only fades
                            val d = if (targetState.depth > initialState.depth) 1 else -1
                            if (OsAccess.still) fadeIn(tween(220, delayMillis = 60)) togetherWith fadeOut(tween(120))
                            else (fadeIn(tween(260, delayMillis = 60)) + slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { d * it / 12 }) togetherWith
                                (fadeOut(tween(140)) + slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -d * it / 18 })
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        label = "OsSettingsPage"
                    ) { w ->
                        val p = w.page
                        // (any page's rows: the one shown, and every page's for Find a setting)
                        val rowsFor: @Composable (OsSetPage?) -> List<OsSetRow> = { pg -> rowsOf(
                            context, pg, tick, lookName, links, pads, profileList, activeProfile,
                            open = { openedFrom[it] = pg to focusedKey; cameFromRow = null; page = it },
                            panel = { OsSetBack.row = focusedKey; onPanel(it, pg) },
                            control = { cc ->
                                if (!NeonOverlayService.openControlPage(cc)) {
                                    com.lumera.app.os.OsNote.say(context, "Turn on Neon Tokyo’s overlay to open the Control Center")
                                }
                            },
                            changed = { tick++ },
                            pair = { pairing = true },
                            test = { testing = true },
                            backup = { backingUp = true },
                            welcome = onWelcome,
                            editProfile = { id ->
                                // A profile's own page; one added goes through the guided start that makes it theirs
                                if (id == NEW_PROFILE) {
                                    onWelcome()
                                    OsWelcome.someoneNew(context)
                                } else {
                                    profileId = id
                                    cameFromRow = null
                                    choosing = null
                                    page = OsSetPage.Profile
                                }
                            },
                            profileId = profileId,
                            profileSheet = { profileSheet = it },
                            closeProfile = { cameFromRow = "profiles:add"; choosing = null; page = OsSetPage.Profiles },
                            nameBox = { namingBox = true },
                            saveLook = { namingLook = true },
                            find = { finding = true },
                            nameCat = { namingCat = true },
                            nameVoice = { namingVoice = true }
                        ) }
                        val pageRows = rowsFor(p).map { r ->
                            // A row with values to choose from opens their list
                            if (r.choices == null) r else OsSetRow(
                                r.key, r.title, r.value, RowKind.Go, r.on, r.glyph, r.note, r.face, r.choices, r.chosen, r.choose,
                                cards = r.cards, sizes = r.sizes, tints = r.tints, version = r.version
                            ) { cameFromRow = null; choosingTitle = r.version?.let { v ->
                                // (by when it was, as one remembers it; its number says nothing to anyone, critic round 65)
                                val at = v.used.takeIf { it > 0L } ?: v.at
                                // (the one before the last update is that, not "today at 03:59": one had to work out which was meant, critic 67)
                                if (r.title == BEFORE_UPDATE) "Go back to before the update?"
                                else "${if (r.glyph == Glyph.Update) "Go" else "Go back"} to ${if (at > 0L) com.lumera.app.os.OsVersions.moment(at) else v.short}?"
                            } ?: r.title; choosing = r.key }
                        }
                        val boxScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                        val rows = if (w.choosing == FIND) {
                            // Every row on every page whose words have what was typed, each opening
                            // its page on it (the profile's own page is reached from Profiles)
                            val q = found.lowercase()
                            val hits = OsSetPage.entries.filter { it != OsSetPage.Profile && it != OsSetPage.Versions }.flatMap { pg ->
                                rowsFor(pg).filter { r ->
                                    r.kind != RowKind.Info && r.key != "undo" && r.key != "wayback" && r.key != FIND && r.key != "motion:still" &&
                                        (r.title.lowercase().contains(q) || r.note?.lowercase()?.contains(q) == true || r.value?.lowercase()?.contains(q) == true)
                                }.map { r ->
                                    // (its own value at the right, as on its page, and the page it is on
                                    // in the words at the left: round t4 read the page in the value's
                                    // place as hiding what the row was set to)
                                    // (a switch turns right here; everything else opens on its own page)
                                    if (r.kind == RowKind.Toggle) OsSetRow(
                                        "found:${pg.name}:${r.key}", r.title, null, RowKind.Toggle, r.on, r.glyph,
                                        listOfNotNull("In ${pg.title}", r.note).joinToString(". "), r.face, act = r.act
                                    ) else OsSetRow(
                                        "found:${pg.name}:${r.key}", r.title, r.value ?: pg.title, RowKind.Go, glyph = r.glyph,
                                        note = listOfNotNull("In ${pg.title}", r.note).joinToString(". "), face = r.face
                                    ) {
                                        Log.i("OsSettings", "found ${r.key}")
                                        cameFromRow = r.key
                                        choosing = null
                                        page = pg
                                    }
                                }
                            }
                            // (the title says how many: "‘sleep’ · 2 found")
                            val said = "\u2018$found\u2019" + if (hits.isEmpty()) "" else " \u00b7 ${hits.size} found"
                            SideEffect { if (choosing == FIND) choosingTitle = said }
                            hits.ifEmpty { listOf(OsSetRow("found:none", "Nothing in Settings says \u2018$found\u2019", null, RowKind.Info, glyph = Glyph.Search, note = "Back, then Find a setting, to try another word")) }
                        } else if (w.choosing == null) pageRows else {
                            val of = pageRows.firstOrNull { it.key == w.choosing }
                            of?.choices.orEmpty().map { c ->
                                OsSetRow(
                                    "choice:${of?.key}:${c.key}", c.title, null, RowKind.Choice, on = c.key == of?.chosen,
                                    glyph = null, note = c.note ?: of?.note,
                                    // (each text size written at its size, round t3; against the box's
                                    // own scale, so the chosen one reads as the list does)
                                    titleScale = if (of?.sizes == true) (OsAccess.textScales.firstOrNull { it.second == c.key }?.first ?: 1f) / boxScale else 1f
                                ) {
                                    // (kept to be put back from the main list for a while)
                                    val was = of?.chosen
                                    if (of != null && was != null && was != c.key) {
                                        // (a value set outside the list, as the emulator's own screensaver time, by what the row said)
                                        val wasTitle = of.choices?.firstOrNull { it.key == was }?.title ?: of.value
                                        val back = of.choose
                                        if (wasTitle != null) OsSetUndo.made(OsSetUndo.Last(of.title, wasTitle, c.title, System.currentTimeMillis()) { back(was) })
                                    }
                                    of?.choose?.invoke(c.key)
                                    tick++
                                    // (back to the page, on the row, as tvOS goes back once a value is chosen)
                                    cameFromRow = of?.key
                                    choosing = null
                                }
                            }
                        }
                        val first = remember(w) { FocusRequester() }
                        val target = when {
                            w.choosing != null -> rows.indexOfFirst { it.on }
                            // (the main list opens on its first page, past Find and Undo: never one press from undoing)
                            // (and a page on its first row that does something, past rows that only tell:
                            // round 60 found System opening on its version)
                            else -> rows.indexOfFirst { it.key == cameFromRow }.let { if (it < 0) rows.indexOfFirst { r -> r.key != FIND && r.key != "undo" && r.key != "wayback" && !(page == OsSetPage.Versions && r.glyph == Glyph.Update) && r.kind != RowKind.Info }.let { a -> if (a < 0) rows.indexOfFirst { r -> r.kind != RowKind.Info }.coerceAtLeast(0) else a } else it }
                        }.coerceAtLeast(0)
                        // The picture on the left says the row the focus is going to from the start
                        // (round 32: a gear and "Neon Tokyo OS" stood there until the focus arrived)
                        if (w == SetWhere(page, choosing)) {
                            val chooser = pageRows.firstOrNull { it.key == w.choosing }
                            val dream = remember(tick, page, activeProfile, profileList) { dreamName(context, profileList.firstOrNull { it.id == activeProfile } ?: profileList.firstOrNull()) }
                            val said = rows.map { r ->
                                val value = r.key.substringAfter("choice:${chooser?.key}:", "")
                                val about = if (value.isNotEmpty()) chooser?.key ?: r.key else if (r.key.startsWith("found:")) r.key.substringAfter(':').substringAfter(':') else r.key
                                Shown(
                                    r.key, r.glyph ?: chooser?.glyph ?: p?.glyph ?: Glyph.Gear, r.note ?: p?.blurb ?: "",
                                    // (their name: them on the room's TV, as their photo's row has them)
                                    r.face ?: if (r.key == "profile:name") rows.firstOrNull { it.key == "profile:photo" }?.face else null,
                                    card = chooser?.cards?.takeIf { value.isNotEmpty() }?.let { (tab, who) -> Triple(tab, value, who) },
                                    size = if (chooser?.sizes == true && value.isNotEmpty()) OsAccess.textScales.firstOrNull { it.second == value }?.first else null,
                                    easy = about.takeIf { com.lumera.app.os.NeonOs.active && it in EasyRows },
                                    easyAs = value.ifEmpty { null },
                                    tint = value.takeIf { chooser?.tints == true && it.isNotEmpty() },
                                    info = r.kind == RowKind.Info,
                                    ok = when {
                                        r.kind == RowKind.Toggle -> if (turned?.takeIf { it.first == r.key }?.second ?: r.on) "Turn off" else "Turn on"
                                        r.key == "undo" || r.key == "wayback" -> "Put back"
                                        r.key.startsWith("version:") -> "Choose"
                                        r.key == "rest:preview" -> "Play"
                                        r.kind == RowKind.Go -> "Open"
                                        else -> "Choose"
                                    },
                                    version = r.version ?: chooser?.version,
                                    cat = if (about.startsWith("cat:") || about == "page:Cat") (if (about == "cat:coat" && value.isNotEmpty()) CatCoat.of(value) else OsCat.coat) else null,
                                    voice = if (about == "voice:who" || about == "voice:name") com.lumera.app.assist.AssistVoice.of(value.ifEmpty { com.lumera.app.assist.Island.voice.name }) else null,
                                    pc = about == "pc:add" && (r.value == "Waiting for it" || r.value == "OK if they are the same") || about == "pc:no",
                                    // (a switch just pressed: the room shows its new side at once)
                                    scene = roomOf(
                                        about,
                                        on = turned?.takeIf { it.first == r.key }?.second ?: (r.kind != RowKind.Toggle || r.on),
                                        // (what the row is set to, where the room shows that very thing: critic t10
                                        // read "Deep Blue" beside the neon skyline)
                                        value = when {
                                            about == "profiles:wake" || about == "look:wakelate" -> value.ifEmpty { if (about == "look:wakelate") HomeMotion.wakeLate else if (com.lumera.app.os.OsProfilesWake.ask(context)) "ask" else "last" }
                                            about == "page:Rest" || about == "look:saver" || (about.startsWith("rest:") && about != "rest:sleep") -> dream
                                            // (what Home does now: what is chosen, unless Reduce motion holds it)
                                            about == "motion:lean" -> value.ifEmpty { HomeMotion.lean.key }
                                            about == "motion:pop" -> value.ifEmpty { HomeMotion.pop.key }
                                            about == "motion:icons" -> value.ifEmpty { HomeMotion.icons.key }
                                            else -> value.ifEmpty { null }
                                        }
                                    ).let { if (about == "look:turn" && value.isNotEmpty()) it.copy(label = OsDayNight.clockOf(value))
                                        else if (value.isNotEmpty() && about in setOf("rest:quiet", "rest:saver", "rest:sleep")) it.copy(label = r.title) else it }
                                )
                            }
                            SideEffect { shownRows = said; shownFirst = target }
                        }
                        FocusOnceShown(first) { rows.any { it.key == focusedKey } }
                        // (Earlier versions, opened before the box has answered: the focus goes on
                        // from the version in use to the first one to go back to, as they come)
                        if (p == OsSetPage.Versions && w.choosing == null) {
                            val any = rows.any { it.kind != RowKind.Info }
                            val late = remember(w) { !any }
                            LaunchedEffect(any) {
                                if (!late || !any) return@LaunchedEffect
                                repeat(10) {
                                    if (focusedKey?.startsWith("version:") == true) return@LaunchedEffect
                                    runCatching { first.requestFocus() }
                                    kotlinx.coroutines.delay(60)
                                }
                            }
                        }
                        val list = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = (target - 5).coerceAtLeast(0))
                        // (whole rows: the list moves only when the focus would leave it, and then by
                        // whole rows, so none stands cut under the title: round 54 found Reduce motion
                        // half gone above Accessibility's Text size)
                        val density = androidx.compose.ui.platform.LocalDensity.current
                        val wholeRows = remember(density) { with(density) { WholeRows(gap = 8.dp.toPx(), pad = 4.dp.toPx()) } }
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides wholeRows) {
                        LazyColumn(
                            state = list,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            // (room for a row's growth in focus; rows past the foot melt away, not cut; at
                            // the list's end its last row stands clear of the screen's edge, round t6
                            // found it flush against the foot)
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 4.dp, bottom = 30.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .osBottomFade(36.dp) { list.canScrollForward }
                                .osTopFade(10.dp, clear = 0f) { list.canScrollBackward }
                        ) {
                            itemsIndexed(rows, key = { _, r -> r.key }) { i, r ->
                                SetRowView(
                                    r,
                                    modifier = if (i == target) Modifier.focusRequester(first) else Modifier,
                                    waiting = i == target && rows.none { it.key == focusedKey },
                                    onTurn = { turned = r.key to it },
                                    onFocus = {
                                        focusedKey = r.key
                                        Log.i("OsSettings", "in focus ${r.key}")
                                    }
                                )
                            }
                        }
                        }
                    }
                }
            }
        }
    }
    if (pairing) PadPair(over = true, onClose = { pairing = false })
    if (testing) PadTest(over = true, onClose = { testing = false })
    if (backingUp) OsBackupSheet(onClose = { backingUp = false })
    if (namingBox) OsNameSheet(
        title = "Name the box",
        initial = deviceName(context),
        face = null,
        maxLength = 32,
        extra = "0123456789",
        onDone = { n -> nameBoxAs(context, n); namingBox = false; tick++ },
        onClose = { namingBox = false }
    )
    if (namingVoice) AssistNameSheet(HomeProfiles.get(context).active().id) { namingVoice = false; tick++ }
    if (namingCat) CatNameSheet { namingCat = false; tick++ }
    // Find a setting: a word typed, then every row that has it (an idea from round t3)
    if (finding) OsNameSheet(
        title = "Find a setting",
        initial = "",
        face = null,
        maxLength = 24,
        extra = "0123456789",
        mark = Glyph.Search,
        onDone = { q ->
            finding = false
            if (q.isNotBlank()) find(q)
        },
        onClose = { finding = false }
    )
    // A mix kept as a look of its own (Look & feel › Save as a look)
    if (namingLook) OsNameSheet(
        title = "Name this look",
        initial = "My look",
        face = null,
        maxLength = 18,
        extra = "0123456789",
        onDone = { n ->
            // (the sheet sits outside the page's scope: read the profiles where they are kept)
            val hp = HomeProfiles.get(context)
            val all = hp.profiles.value
            val pr = all.firstOrNull { it.id == hp.activeId.value } ?: all.firstOrNull()
            if (pr != null && n.isNotBlank()) OsMyLooks.save(context, n, pr, wornThemeKey(pr))
            namingLook = false
            tick++
        },
        onClose = { namingLook = false }
    )
    profileSheet?.let { which ->
        val hp = remember { HomeProfiles.get(context) }
        val list by hp.profiles.collectAsState()
        val pr = list.firstOrNull { it.id == profileId }
        if (pr == null) LaunchedEffect(Unit) { profileSheet = null }
        else ProfileSheet(which, pr, hp) { cameFromRow = "profile:$which"; profileSheet = null; tick++ }
    }
}

/** The profile whose page Settings had open, kept while the theme picker opened from it is up. */
private object ProfileOpen {
    var id: String? = null
    /** A profile to be made as Settings opens, its name asked first (Who's watching?'s Add). */
    var adding = false
}

/**
 * Settings opened on a profile's own page ([id]), or on a new profile's name ([id] null): what
 * Who's watching?'s Customise and Add do in the OS, one place to change a profile (round t1).
 */
internal fun openProfileSettings(id: String?) {
    ProfileOpen.id = id
    ProfileOpen.adding = id == null
    HomePanelAsk.want = "settings:profile"
}

/** [OsSettingsSheet]'s word for a profile being added rather than changed. */
private const val NEW_PROFILE = "+"


/** What the updater knows now, for its row's value; nothing said until it has looked. */
@Composable
private fun updatesSay(context: Context): String? {
    val state by remember { homeUpdates(context.applicationContext) }.state.collectAsState()
    return when (val s = state) {
        is com.lumera.app.data.update.UpdateState.UpdateAvailable -> "${s.info.versionName.substringAfterLast('-')} is out"
        is com.lumera.app.data.update.UpdateState.Downloading -> "Coming in"
        is com.lumera.app.data.update.UpdateState.ReadyToInstall -> "Ready"
        com.lumera.app.data.update.UpdateState.UpToDate -> "Up to date"
        com.lumera.app.data.update.UpdateState.Checking -> "Looking\u2026"
        is com.lumera.app.data.update.UpdateState.Error -> "Couldn\u2019t look"
        else -> "Not checked yet"
    }
}

/** When the box's settings last went to a phone: "28 Dec", or that they never have. */
private fun lastBackup(context: Context): String {
    val at = context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE).getLong("at", 0L)
    return if (at == 0L) "Never" else java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(at))
}

/** The way to the page for how much Home moves, the same row on each page that has it. */
private fun motionRow(key: String, still: Boolean, open: () -> Unit) =
    OsSetRow(key, OsSetPage.Motion.title, if (still) "Held still" else GuideMotion.now?.title ?: "Your own mix", glyph = Glyph.Pulse, note = OsSetPage.Motion.blurb, act = open)

/** The rows of a page ([page] null: the main list), each read as it is now. */
@Composable
private fun rowsOf(
    context: Context,
    page: OsSetPage?,
    tick: Int,
    lookName: String?,
    link: LinkNow,
    pads: List<OsGames.Pad>,
    profileList: List<HomeProfile>,
    activeProfile: String?,
    open: (OsSetPage) -> Unit,
    panel: (String) -> Unit,
    control: (CcPage) -> Unit,
    changed: () -> Unit,
    pair: () -> Unit,
    test: () -> Unit,
    backup: () -> Unit,
    welcome: () -> Unit,
    editProfile: (String) -> Unit,
    profileId: String?,
    profileSheet: (String) -> Unit,
    closeProfile: () -> Unit,
    nameBox: () -> Unit,
    saveLook: () -> Unit,
    find: () -> Unit = {},
    nameCat: () -> Unit = {},
    nameVoice: () -> Unit = {}
): List<OsSetRow> {
    // (read so that a change made here is shown at once)
    @Suppress("UNUSED_VARIABLE") val t = tick
    // Forget all phones asks twice: the first OK says what it does, the second does it
    var forgetArmed by remember(page) { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // (an undone Undo row says so for a few seconds, then goes: round t8 found it standing in the
    // list for good, every row under it 77 px lower; the focus has gone on to the row under it)
    val undone = OsSetUndo.now()?.undone == true
    LaunchedEffect(undone) {
        if (!undone) return@LaunchedEffect
        // (and the change before it is offered then, if there was one)
        kotlinx.coroutines.delay(if (OsSetUndo.more() > 0) 2_500 else 6_000)
        if (OsSetUndo.now()?.undone == true) { OsSetUndo.next(); changed() }
    }
    val still = OsAccess.reduceMotion
    val contrast = OsAccess.moreContrast
    val gameMode = OsGames.modeNow
    remember { OsGames.ticks(context) }
    val unread = OsNotices.unread
    val notices = OsNotices.list.size
    val linkName = when {
        link.link == BoxLink.None -> "Not connected"
        link.link == BoxLink.Cable -> "Cable"
        link.link == BoxLink.Wifi -> "Wi-Fi"
        else -> "Connected"
    }
    val picture = remember(tick) { pictureName(context) }
    fun openAndroid(action: String, fallback: String = Settings.ACTION_SETTINGS) {
        val ok = runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!ok) runCatching { context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    // The theme picker opened on one of its tabs
    fun themes(tab: String) {
        OsThemeStart.tab = tab
        panel("themes")
    }
    val restTick = com.lumera.app.os.OsRest.tick
    val active = profileList.firstOrNull { it.id == activeProfile } ?: profileList.firstOrNull()
    return when (page) {
        null -> listOf(
            OsSetRow(FIND, "Find a setting", null, glyph = Glyph.Search, note = "Type a word and see every row in Settings that has it") { find() }
        ) + listOfNotNull(OsSetUndo.now()?.let { u ->
            // (its value is what OK puts back: "Back to After 5 minutes" read twice over)
            // (once undone it stays where it is, saying so, until its ten minutes are up: the row the
            // focus stood on going away left the list with nothing in focus)
            // (no value at the right: round t5 read the old value standing there, "Never", as what
            // the setting is now; the line under the row says what OK puts back)
            // (undone, the row only says so: an info row, OK does nothing on it; quotes are the OS's
            // single curly ones, as Find and the picker's Back say them, round t6)
            if (u.undone) OsSetRow("undo", "\u2018${u.row}\u2019 is as it was", null, kind = RowKind.Info, glyph = Glyph.Check,
                note = "Put back to \u2018${u.was}\u2019.") {}
            else OsSetRow("undo", "Undo \u2018${u.row}\u2019", OsSetUndo.more().takeIf { it > 0 }?.let { "${it + 1} changes" }, kind = RowKind.Act, glyph = Glyph.Undo,
                note = "Set to \u2018${u.now}\u2019 ${if (System.currentTimeMillis() - u.at < 60_000L) "just now" else "a few minutes ago"}. OK puts back \u2018${u.was}\u2019.${OsSetUndo.more().let { if (it == 0) "" else if (it == 1) " One more change can go back after it." else " $it more changes can go back after it." }}") {
                android.util.Log.i("OsSettings", "undid ${u.row}")
                u.undo()
                OsSetUndo.undone()
                changed()
                // (undone, the row only tells: the focus goes on to the row under it, round t7 found
                // it left on a row OK did nothing on)
                runCatching { focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
            }
        }) + listOfNotNull(remember(tick) { com.lumera.app.os.OsVersions.updatedAt(context) }.takeIf { it > 0L }?.let { at ->
            // (the day after an update, the way back from it stands first: no hunting for it when something is wrong)
            OsSetRow("wayback", "Not happy with the update?", "Go back", glyph = Glyph.Restart,
                note = "The box was updated ${com.lumera.app.os.OsVersions.day(at).replaceFirstChar { it.lowercase() }}. The version before it is kept, one press away") { open(OsSetPage.Versions) }
        }) + OsSetPage.entries.filter { it.parent == null && (com.lumera.app.os.NeonOs.box || it !in OsSetPage.boxOnly) }.map { p ->
            val value = when (p) {
                OsSetPage.General -> Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)
                OsSetPage.Profiles -> when (profileList.size) { 1 -> profileList.first().name; else -> "${profileList.size} profiles" }
                OsSetPage.Look -> lookName
                OsSetPage.Video -> picture
                OsSetPage.Network -> if (link.link != BoxLink.None && !link.online) "$linkName · no internet" else linkName
                OsSetPage.Phone -> if (com.lumera.app.os.NeonOs.lite) (if (com.lumera.app.remote_input.phone.PhoneRemote.isOn(context)) "Phone remote on" else "Phone remote off")
                    else if (com.lumera.app.os.share.ScreenShare.isOn(context)) "Screen sharing on" else "Screen sharing off"
                OsSetPage.Voice -> active?.let { com.lumera.app.assist.AssistPrefs.name(context, it.id) }
                OsSetPage.Remotes -> when (pads.size) { 0 -> "None connected"; 1 -> "1 controller"; else -> "${pads.size} controllers" }
                OsSetPage.Games -> if (gameMode == OsGames.Mode.Auto) "Game mode on · low latency" else "Game mode off"
                OsSetPage.Access -> when {
                    still && contrast -> "Less motion, more contrast"
                    still -> "Reduce motion on"
                    contrast -> "Increase contrast on"
                    // (nothing said when nothing is on, as tvOS: round 31 read "Off" as the whole
                    // page switched off; round 48 found it the one row with no value: the text
                    // size then, which is always something)
                    else -> "${textSize(context)} text"
                }
                OsSetPage.Notices -> if (unread > 0) "$unread new" else "Nothing new"
                OsSetPage.System -> "Neon Tokyo ${BuildConfig.VERSION_NAME}"
                OsSetPage.Rest, OsSetPage.Profile, OsSetPage.Versions, OsSetPage.DayNight, OsSetPage.Cat, OsSetPage.Motion -> null
            }
            OsSetRow("page:${p.name}", p.title, value, glyph = p.glyph, note = p.blurb, act = { open(p) })
        }
        OsSetPage.General -> listOf(
            OsSetRow("general:more", osTv("What the box can do"), active?.let { OsGuide.fresh(context, it.id).size }?.takeIf { it > 0 }?.let { "$it new" }, glyph = Glyph.Sparkle,
                note = "Each thing it can do, shown in a small picture, and which button or page opens it") { welcome(); OsWelcome.begin(OsWelcome.Run.More) },
            // (typed here with the remote, round t1; Android's About page where the box may not write it)
            OsSetRow("general:name", "Name", deviceName(context), glyph = Glyph.Tag, note = osTv("What phones, speakers and AirPlay call this box")) {
                if (canNameBox(context)) nameBox() else openAndroid(Settings.ACTION_DEVICE_INFO_SETTINGS)
            },
            OsSetRow("general:language", "Language", Locale.getDefault().getDisplayLanguage(Locale.ENGLISH), glyph = Glyph.Globe, note = osTv("The box’s own words are English; this sets Android’s and the apps'")) {
                openAndroid(Settings.ACTION_LOCALE_SETTINGS)
            },
            OsSetRow("general:time", "Date & time", TimeZone.getDefault().id.substringAfterLast('/').replace('_', ' '), glyph = Glyph.Calendar, note = "The time zone the clock, the sky card and Deep Blue’s light follow") {
                openAndroid(Settings.ACTION_DATE_SETTINGS)
            },
            OsSetRow("general:weather", "Weather & Today", HomeWeather.place(context)?.name ?: HomeWeather.zoneCity()?.takeUnless { TimeZone.getDefault().id.startsWith("Etc/") } ?: "From the time zone", glyph = Glyph.Sun,
                note = if (com.lumera.app.os.NeonOs.lite) "The town the weather and the sun’s times follow, the hockey team, Today’s cards" else "The town the weather and Deep Blue’s sunlight follow, the hockey team, Today’s cards") { panel("today") },
            run {
                @Suppress("UNUSED_VARIABLE") val r = restTick
                val after = com.lumera.app.os.OsRest.saverMinutes(context)
                // (what plays and when, round t1: "No screen saver" stood against the screensaver chosen)
                OsSetRow("page:Rest", "Screensaver & sleep", "${dreamName(context, active)} · ${if (after <= 0) "Never sleeps" else "Sleeps after " + com.lumera.app.os.OsRest.name(after)}", glyph = Glyph.Dream,
                    note = OsSetPage.Rest.blurb) { open(OsSetPage.Rest) }
            }
        )
        OsSetPage.Rest -> {
            @Suppress("UNUSED_VARIABLE") val r = restTick
            val rest = com.lumera.app.os.OsRest
            val quiet = rest.quietSeconds(context)
            val saver = rest.saverMinutes(context)
            val sleep = rest.sleepMinutes(context)
            val own = rest.canWrite(context)
            fun after(v: Int, seconds: Boolean = false) = if (v <= 0) "Never" else "After ${rest.name(v, seconds)}"
            val system = if (own) "" else if (com.lumera.app.os.NeonOs.lite) ". Needs the permission the TV setup gives Neon Tokyo" else ". Needs Neon Tokyo OS installed as the box’s system"
            listOfNotNull(
                OsSetRow("rest:dream", "Screensaver", dreamName(context, active), glyph = Glyph.Dream,
                    note = osTv("What plays when the box rests: Home’s own wallpaper, the neon skyline, a night drive or your album")) { themes("Screensaver") },
                OsSetRow("rest:preview", "Preview the screensaver", null, kind = RowKind.Act, glyph = Glyph.Play,
                    note = "It starts right away; any key ends it") {
                    // (the system's own start of the screen saver, as the box would at rest; else ours played as a page)
                    val system = Intent(Intent.ACTION_MAIN).setComponent(android.content.ComponentName("com.android.systemui", "com.android.systemui.Somnambulator"))
                    val asSystem = own && runCatching { context.packageManager.resolveActivity(system, 0) != null }.getOrDefault(false) &&
                        runCatching { context.startActivity(system.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                    if (!asSystem) runCatching {
                        context.startActivity(Intent(context, com.lumera.app.dream.NeonDreamPreviewActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                OsSetRow("rest:quiet", "Home goes quiet", after(quiet, seconds = true), glyph = Glyph.Hourglass,
                    note = "With no key pressed, Home’s rows and glass fade away over its picture and a large clock comes in",
                    choices = rest.quietChoices.map { SetChoice("$it", if (it <= 0) "Never" else "After ${rest.name(it, seconds = true)}") },
                    chosen = "$quiet", choose = { rest.setQuiet(context, it.toInt()) }),
                HourShow.on(context).let { hour ->
                    OsSetRow("rest:hour", "Show each new hour", null, kind = RowKind.Toggle, on = hour, glyph = Glyph.Clock,
                        note = "At every full hour on a quiet Home the fish gather into its number for a moment, then swim on") { HourShow.set(context, !hour); changed() }
                },
                OsSetRow("rest:saver", "Screensaver starts", after(saver), glyph = Glyph.Timer,
                    note = "After this long with no key pressed and nothing playing$system",
                    choices = rest.saverChoices.map { SetChoice("$it", if (it <= 0) "Never" else "After ${rest.name(it)}") },
                    chosen = "$saver", choose = { rest.setSaver(context, it.toInt()) }),
                OsSetRow("rest:sleep", osTv("The box sleeps"), after(sleep), glyph = Glyph.Power,
                    note = if (com.lumera.app.os.NeonOs.lite) "After this long at rest the TV turns itself off$system" else "After this long at rest the box sleeps, and the TV with it" + (if (OsCat.name.isEmpty()) "" else ". ${OsCat.name} too") + system,
                    choices = rest.sleepChoices.map { SetChoice("$it", if (it <= 0) "Never" else "After ${rest.name(it)}") },
                    chosen = "$sleep", choose = { rest.setSleep(context, it.toInt()) })
            )
        }
        OsSetPage.Profiles -> profileList.map { pr ->
            // (what only the one here wears is read for them alone: the clock, the sounds and the light are the box's as it stands)
            val look = (if (pr.id == active?.id) wornLookName(context, pr) else null) ?: osThemeShort(pr.style, ProfileOwn.light(pr))
            OsSetRow(
                // (one meaning in the value column, the look; who is in use said after it, round t3)
                "profile:${pr.id}", pr.name, look + if (pr.id == active?.id) " \u00b7 In use" else "", face = pr,
                note = (if (pr.id == active?.id) "Your name, photo and own Home" else "Their name, photo and own Home") + " \u00b7 $look"
            ) { editProfile(pr.id) }
        } + listOfNotNull(
            // (six at most, as "Who's watching?" has room for)
            if (profileList.size >= MaxProfiles) null else OsSetRow("profiles:add", "Add a profile", null, glyph = Glyph.PersonAdd,
                note = "Someone else’s own Home. A guided start helps them make it theirs, and shows how it all works") { editProfile(NEW_PROFILE) },
            OsSetRow("profiles:guide", "Set up your Home again", null, kind = RowKind.Act, glyph = Glyph.Welcome,
                note = "The guided start once more, for ${active?.name ?: "you"}: each choice shown on the TV as you make it. Nothing changes until you choose") { welcome(); OsWelcome.begin(OsWelcome.Run.Person) },
            OsSetRow("profiles:wake", osTv("Who is watching when it wakes"), if (com.lumera.app.os.OsProfilesWake.ask(context)) "Ask who’s watching" else "Last one watching",
                glyph = Glyph.People,
                note = osTv("Whose Home the box wakes on"),
                choices = listOf(
                    SetChoice("last", "Last one watching", osTv("The box wakes on the Home that was showing")),
                    SetChoice("ask", "Ask who’s watching", osTv("Who’s watching? comes up as the box wakes, when it has more than one profile"))
                ),
                chosen = if (com.lumera.app.os.OsProfilesWake.ask(context)) "ask" else "last",
                choose = { com.lumera.app.os.OsProfilesWake.setAsk(context, it == "ask") }),
            com.lumera.app.os.OsProfilesWake.greets(context).let { greet ->
                OsSetRow("profiles:greet", "Greet by name", if (greet) "On" else "Off", kind = RowKind.Toggle, on = greet, glyph = Glyph.Hello,
                    note = "The wake says ‘${com.lumera.app.os.OsGreeting.now()}, ${active?.name ?: "you"}’ to the profile it wakes on") {
                    com.lumera.app.os.OsProfilesWake.setGreets(context, !greet); changed()
                }
            }
        )
        OsSetPage.Profile -> {
            val pr = profileList.firstOrNull { it.id == profileId } ?: return emptyList()
            val hp = HomeProfiles.get(context)
            val who = pr.name
            // The picker on one of its tabs dresses the profile on Home, so this one is put on Home first
            fun dress(tab: String) { hp.select(pr.id); themes(tab) }
            fun values(tab: String) = tabValues(context, hp, pr, tab)
            var removing by remember(pr.id) { mutableStateOf(false) }
            LaunchedEffect(removing) { if (removing) { kotlinx.coroutines.delay(4000); removing = false } }
            listOfNotNull(
                OsSetRow("profile:name", "Name", who, glyph = Glyph.Tag, note = osTv("The name on Who’s watching? and in the greeting as the box wakes")) { profileSheet("name") },
                OsSetRow("profile:photo", "Photo", if (pr.photo != null) "From a phone" else "First letter", glyph = Glyph.Person, face = pr,
                    note = "A photo sent from a phone with a code: their face on Who’s watching? and in the Control Center") { profileSheet("photo") },
                OsSetRow("profile:look", "Look", wornLookName(context, pr) ?: "Their own mix", glyph = Glyph.Palette,
                    note = "Opens the theme picker on $who’s Home, to try the whole looks on it") { dress("Looks") },
                OsSetRow("profile:wallpaper", "Wallpaper", wornOn(context, pr, "Wallpaper"), glyph = Glyph.Picture,
                    note = "Opens the theme picker’s wallpapers on $who’s Home") { dress("Wallpaper") },
                values("Glass")?.let { v ->
                    OsSetRow("profile:glass", "Glass", v.chosenTitle, glyph = Glyph.Layers, note = "What $who’s tiles and menus are made of",
                        choices = v.choices, chosen = v.chosen, choose = v.choose, cards = "Glass" to pr)
                },
                values("Icons")?.let { v ->
                    OsSetRow("profile:icons", "Icons", v.chosenTitle, glyph = Glyph.Grid, note = "Every app’s own icon, remixed into one set of colours, or Neon Tokyo’s line signs",
                        choices = v.choices, chosen = v.chosen, choose = v.choose, cards = "Icons" to pr)
                },
                values("Motion")?.let { v ->
                    OsSetRow("profile:motion", "Motion", v.chosenTitle, glyph = Glyph.Pulse, note = "What a tile of liquid glass plays as the focus lands on it",
                        choices = v.choices, chosen = v.chosen, choose = v.choose, cards = "Motion" to pr)
                },
                OsSetRow("profile:rows", "Watch & listen", if (pr.watchDown) "At the bottom" else "At the top", glyph = Glyph.Clapper,
                    note = "Where the row of films, music and videos sits on $who’s Home",
                    choices = listOf(SetChoice("top", "At the top", "The row of films, music and videos first, the apps under it"), SetChoice("bottom", "At the bottom", "The apps first, the row of films, music and videos under them")),
                    chosen = if (pr.watchDown) "bottom" else "top", choose = { k -> hp.edit(pr.id) { it.copy(rowsDown = k == "bottom") } }),
                OsSetRow("profile:consoles", "Consoles on Home", if (pr.showConsoles) "On" else "Off", kind = RowKind.Toggle, on = pr.showConsoles, glyph = Glyph.Gamepad,
                    note = "The consoles on the TV’s inputs as tiles on $who’s Home") { hp.edit(pr.id) { it.copy(consolesOnHome = !pr.showConsoles) }; changed() },
                OsSetRow("profile:names", "App names", if (pr.namesAlways) "Always" else "In focus", glyph = Glyph.TextSize,
                    note = "The apps’ names under their tiles",
                    choices = listOf(SetChoice("always", "Always", "Every tile’s name under it"), SetChoice("focus", "In focus", "Only the name of the tile in focus")),
                    chosen = if (pr.namesAlways) "always" else "focus", choose = { k -> hp.edit(pr.id) { it.copy(names = k == "always") } }),
                OsSetRow("profile:tiles", "Tiles", if (pr.square) "Square icons" else "Wide", glyph = Glyph.Tiles,
                    note = "The shape of the apps’ tiles",
                    choices = listOf(SetChoice("wide", "Wide", "Wide tiles, as the apps’ banners are drawn"), SetChoice("square", "Square icons", "Square tiles, more of them on a row")),
                    chosen = if (pr.square) "square" else "wide", choose = { k -> hp.edit(pr.id) { it.copy(squareIcons = k == "square") } }),
                OsSetRow("profile:widgets", "Under the clock", null, glyph = Glyph.Sun, note = "What stands under $who’s clock on Home") { profileSheet("widgets") },
                if (com.lumera.app.os.NeonOs.box) {
                    val board = HomeBoard.get(context, pr.id)
                    OsSetRow("profile:board", "Widgets on Home", if (board.inSight) "In sight" else "One press down", glyph = Glyph.Tiles,
                        note = "Whether the first row of $who’s widgets stands under the apps, or waits there until Down is pressed. Hold OK on a widget to change it",
                        choices = listOf(SetChoice("sight", "In sight", "The first row of widgets stands under the apps"), SetChoice("down", "One press down", "Home stays bare, and Down from the apps brings the widgets up")),
                        chosen = if (board.inSight) "sight" else "down", choose = { k -> HomeBoard.set(context, pr.id, HomeBoard.get(context, pr.id).copy(inSight = k == "sight")); changed() })
                } else null,
                OsSetRow("profile:today", if (com.lumera.app.os.NeonOs.box) "What the widgets show" else "Today cards", null, glyph = Glyph.Calendar,
                    note = if (com.lumera.app.os.NeonOs.box) "The town for the weather, the team to follow and the lamps at home" else "The cards in $who’s Today row: the weather, the match, the lights") { profileSheet("today") },
                OsSetRow("profile:background", "Background photo", if (pr.background != null) "From a phone" else null, glyph = Glyph.Phone,
                    note = "A photo of their own behind Home instead of the wallpaper, sent from a phone") {
                    // (whoever is on Home chooses among the album's pictures, in their full resolution)
                    if (com.lumera.app.os.NeonOs.box && pr.id == hp.active().id) com.lumera.app.album.AlbumActivity.open(context, "photos") else profileSheet("background")
                },
                OsSetRow("profile:video", "Background video", null, glyph = Glyph.Projector,
                    note = "A video of their own looping behind Home, sent from a phone") { profileSheet("video") },
                OsSetRow("profile:dream", "Screensaver video", if (pr.dreamVideo != null) "From a phone" else null, glyph = Glyph.Dream,
                    note = "A video of their own as the screensaver, sent from a phone") { profileSheet("dream") },
                if (pr.background != null) OsSetRow("profile:nobackground", "Remove the background", null, RowKind.Act, glyph = Glyph.Bin,
                    note = osTv("Back to the look’s own wallpaper; the file goes from the box")) { hp.edit(pr.id) { it.copy(background = null) }; changed() } else null,
                if (pr.dreamVideo != null) OsSetRow("profile:nodream", "Remove the screensaver video", null, RowKind.Act, glyph = Glyph.Bin,
                    note = osTv("Back to the screensaver chosen in Look & feel; the file goes from the box")) { hp.edit(pr.id) { it.copy(dreamVideo = null) }; changed() } else null,
                if (profileList.size > 1) OsSetRow("profile:remove", if (removing) "OK again to remove $who" else "Remove this profile", null, RowKind.Act, glyph = Glyph.Bin,
                    note = osTv("$who’s Home, looks and Continue watching go from the box")) {
                    if (!removing) removing = true
                    else { removing = false; hp.remove(pr.id); closeProfile() }
                } else null
            )
        }
        OsSetPage.Cat -> listOf(
            OsSetRow("cat:name", "Name", OsCat.name.ifEmpty { "No name yet" }, glyph = Glyph.Tag,
                note = if (OsCat.name.isEmpty()) "What do you call it?" else "${OsCat.name} it is. The box says it too, where it speaks of the cat") { nameCat() },
            OsSetRow("cat:coat", "Coat", OsCat.coat.title, glyph = Glyph.Palette, note = "Black as the night, or in a colour of its own: here, in every picture of the room, and in the welcome",
                choices = CatCoat.entries.map { SetChoice(it.key, it.title, it.blurb) }, chosen = OsCat.coat.key,
                choose = { OsCat.dress(context, CatCoat.of(it)) })
        )
        OsSetPage.Look -> {
            // Each of the theme picker's tabs, by what is worn there now, opening the picker on it
            val pr = active
            HomeMotion.load(context)
            fun worn(tab: String) = pr?.let { wornOn(context, it, tab) }
            // Day & night's two looks, chosen here while it is the look (round t1: always the same pair)
            val dayNight = OsDayNight.on(context)
            // (which of the two a change would touch, said by each part's own row while Day & night is on)
            val halfOn = OsDayNight.nameOf(if (OsDayNight.nightNow() && !OsDayNight.keptDay()) OsDayNight.night else OsDayNight.day)
            fun part(note: String) = if (dayNight) "\u2018$halfOn\u2019 is on now. Another choice makes a mix of yours and turns Day & night off" else note
            // (read again here: a look just kept or forgotten changes the name before Home hears of it)
            val nowLook = pr?.let { wornLookName(context, it) }
            val mine = OsMyLooks.list.firstOrNull { !dayNight && it.name == nowLook }
            remember { PhotoEvening.load(context); 0 }
            var forgetting by remember(mine?.key) { mutableStateOf(false) }
            LaunchedEffect(forgetting) { if (forgetting) { kotlinx.coroutines.delay(4000); forgetting = false } }
            var resetting by remember { mutableStateOf(false) }
            LaunchedEffect(resetting) { if (resetting) { kotlinx.coroutines.delay(4000); resetting = false } }
            listOfNotNull(
                // (each row by its tab's own name in the picker, round t1: "Whole look" against "Looks")
                OsSetRow("look:themes", "Look", nowLook ?: "Your own mix", glyph = Glyph.Palette,
                    note = "A wallpaper with the glass, icons, clock, screensaver, wake and sounds that go with it, put on together") { themes("Looks") },
                // A mix of the person's own kept under a name, first among the Looks
                if (pr != null && nowLook == null) OsSetRow("look:save", "Save as a look", null, kind = RowKind.Act, glyph = Glyph.Star,
                    note = "Keep this mix under a name of its own, first among the Looks, to come back to after trying others") { saveLook() } else null,
                OsSetRow("look:daynight", "Day & night", if (dayNight) "${OsDayNight.nameOf(OsDayNight.day)} \u00B7 ${OsDayNight.nameOf(OsDayNight.night)}" else "Off", glyph = Glyph.DayKept,
                    note = OsSetPage.DayNight.blurb + (if (dayNight) OsDayNight.nextTurn()?.let { ". $it" } ?: "" else "")) { open(OsSetPage.DayNight) },
                OsSetRow("look:wallpaper", "Wallpaper", worn("Wallpaper"), glyph = Glyph.Picture,
                    note = part("Deep Blue’s living sea in its lights of the day, the films, the paintings, the neon city")) { themes("Wallpaper") },
                // (a photo of one's own on Home, or a film with no hours of its own: it warms and darkens with the evening, or stays as it was taken)
                if (com.lumera.app.os.NeonOs.box && pr != null && (pr.background?.let { !isVideo(it) } ?: (pr.style != HomeStyle.DeepBlue && pr.style.video != null))) {
                    OsSetRow("look:evening", if (pr.background != null) "Evening on your photo" else "Evening on the wallpaper", null, kind = RowKind.Toggle, on = PhotoEvening.on, glyph = Glyph.Sunset,
                        note = "${if (pr.background != null) "Your photo" else "The picture"} on Home warms as the sun sets and rests lower at night; off, it stays as it was taken") { PhotoEvening.set(context, !PhotoEvening.on); changed() }
                } else null,
                // (rain and frost on the tile in focus, by the weather where the box is)
                if (com.lumera.app.os.NeonOs.box) {
                    remember { com.lumera.app.launcher.glass.GlassWeather.load(context); 0 }
                    val wet = com.lumera.app.launcher.glass.GlassWeather
                    OsSetRow("look:weather", "Weather on the glass", null, kind = RowKind.Toggle, on = wet.on, glyph = Glyph.Rain,
                        note = "When it rains outside, drops gather on the tile you rest on and the next press wipes them off; when it snows, frost grows in from its corners") { wet.set(context, !wet.on); changed() }
                } else null,
                OsSetRow("look:glass", "Glass", worn("Glass"), glyph = Glyph.Layers, note = part("What Home’s tiles and the menus are made of")) { themes("Glass") },
                OsSetRow("look:icons", "Icons", worn("Icons"), glyph = Glyph.Grid, note = part("Every app’s own icon, remixed into one set of colours, or Neon Tokyo’s line signs")) { themes("Icons") },
                OsSetRow("look:focus", "Motion", worn("Motion"), glyph = Glyph.Pulse, note = part("What a tile of liquid glass plays as the focus lands on it")) { themes("Motion") },
                OsSetRow("look:clock", "Clock", worn("Clock"), glyph = Glyph.Clock, note = part("The clock’s face when Home goes quiet")) { themes("Clock") },
                OsSetRow("look:saver", "Screensaver", worn("Screensaver"), glyph = Glyph.Dream, note = part(osTv("What plays when the box rests"))) { themes("Screensaver") },
                if (com.lumera.app.os.NeonOs.box) OsSetRow("look:album", "Your album", com.lumera.app.album.AlbumStore.load(context).size.let { if (it == 0) "Empty" else if (it == 1) "1 picture" else "$it pictures" }, glyph = Glyph.Picture,
                    note = "Your own pictures from your phone: as the screensaver in eight views, and behind Home") { com.lumera.app.album.AlbumActivity.open(context) } else null,
                OsSetRow("look:wake", "Wake", worn("Wake"), glyph = Glyph.Sunrise, note = part(osTv("How the box comes on: the neon sign, the rising tide, the old TV, or straight to Home"))) { themes("Wake") },
                // (a quiet late night: the calm tide, or no wake at all, from 10 at night to 6)
                if (HomeMotion.wakeIntro) OsSetRow("look:wakelate", "Late at night", HomeMotion.lateWakes.firstOrNull { it.key == HomeMotion.wakeLate }?.title, glyph = Glyph.LateClock,
                    note = osTv("From 10 at night to 6 in the morning. A choice here goes before the wake your look brings"),
                    choices = HomeMotion.lateWakes, chosen = HomeMotion.wakeLate,
                    choose = { HomeMotion.setWakeLate(context, it); changed() }) else null,
                OsSetRow("look:sounds", "Sound", OsSounds.voice.title, glyph = Glyph.Note, note = part("The faint sounds as you move and choose, in another voice")) { themes("Sound") },
                OsSetRow("look:youtube", "YouTube", worn("YouTube"), glyph = Glyph.YouTube, note = part(osTv("YouTube’s night and its light in focus, for the whole box"))) { themes("YouTube") },
                OsSetRow("look:films", "Films", worn("Films"), glyph = Glyph.Clapper, note = part("Deep Blue’s glass in the film app, in another light")) { themes("Films") },
                OsSetRow("page:Cat", OsCat.called(), if (OsCat.name.isEmpty()) "No name yet" else OsCat.coat.title, glyph = Glyph.Cat, note = OsSetPage.Cat.blurb) { open(OsSetPage.Cat) },
                motionRow("look:motion", still) { open(OsSetPage.Motion) },
                // (forgetting a look of your own stands at the foot with the other way back, asked
                // twice: round t6 found it second on the page, one press under the Look row)
                if (mine != null) OsSetRow("look:forget", if (forgetting) "OK again to forget it" else "Forget \u2018${mine.name}\u2019", null, kind = RowKind.Act, glyph = Glyph.Bin,
                    note = osTv("It goes from the Looks; what the box wears now stays on")) {
                    if (!forgetting) forgetting = true
                    else { forgetting = false; OsMyLooks.forget(context, mine.key); changed() }
                } else null,
                // A way back from any mix: every part as the OS was made, asked twice
                if (pr != null) OsSetRow("look:reset", if (resetting) "OK again to put it all back" else "Start again from Neon Tokyo", null, kind = RowKind.Act, glyph = Glyph.NeonTokyo,
                    note = "Every part of the look back as the OS was made. Looks of your own stay among the Looks") {
                    if (!resetting) resetting = true
                    else { resetting = false; putOnFirstLook(context, HomeProfiles.get(context), pr); changed() }
                } else null
            )
        }
        OsSetPage.DayNight -> {
            val pr = active
            val dayNight = OsDayNight.on(context)
            val wholeLooks = if (dayNight) OsDayNight.choices() else emptyList()
            val inUse = OsDayNight.nameOf(if (OsDayNight.nightNow() && !OsDayNight.keptDay()) OsDayNight.night else OsDayNight.day)
            listOfNotNull(
                OsSetRow("look:follow", "Turn with the sun", if (dayNight) "On" else "Off", kind = RowKind.Toggle, on = dayNight, glyph = Glyph.DayKept,
                    note = if (dayNight) "\u2018$inUse\u2019 is on now" + (OsDayNight.nextTurn()?.let { ". $it" } ?: "") else "The whole look turns with the sun: one by day, another once it has set") {
                    OsDayNight.set(context, !dayNight, worn = false)
                    if (!dayNight) OsDayNight.follow(context)
                    changed()
                },
                if (dayNight) OsSetRow("look:day", "By day", OsDayNight.nameOf(OsDayNight.day), glyph = Glyph.Sun,
                    note = osTv("The whole look Day & night puts on while the sun is up where the box is") + (OsDayNight.nextTurn()?.let { ". $it" } ?: ""),
                    choices = wholeLooks, cards = pr?.let { "Looks" to it }, chosen = OsDayNight.day,
                    choose = { OsDayNight.choose(context, byDay = true, asked = it); changed() }) else null,
                if (dayNight) OsSetRow("look:night", "After sunset", OsDayNight.nameOf(OsDayNight.night), glyph = Glyph.Moon,
                    note = "The whole look it turns to as the sun goes down, until it rises" + (OsDayNight.nextTurn()?.let { ". $it" } ?: ""),
                    choices = wholeLooks, cards = pr?.let { "Looks" to it }, chosen = OsDayNight.night,
                    choose = { OsDayNight.choose(context, byDay = false, asked = it); changed() }) else null,
                // (when the evening comes: by the sun, an hour later, or a fixed hour; round t3's idea)
                if (dayNight) OsSetRow("look:turn", "Evening starts", OsDayNight.turns.firstOrNull { it.key == OsDayNight.turnAt }?.title ?: "At sunset", glyph = Glyph.Sunset,
                    note = "When After sunset's look comes on; it turns back to the day look as the sun rises",
                    choices = OsDayNight.turns.map { t -> if (t.key.startsWith("sunset")) SetChoice(t.key, t.title, listOfNotNull(OsDayNight.clockOf(t.key).takeIf { it.isNotEmpty() }?.let { "$it today" }, t.note?.replaceFirstChar { it.lowercase() }).joinToString(", ")) else t }, chosen = OsDayNight.turnAt,
                    choose = { OsDayNight.chooseTurn(context, it); changed() }) else null,
                // (seen before the evening is there: Home goes from the one to the other, and Settings comes back)
                if (dayNight && com.lumera.app.os.NeonOs.box) OsSetRow("look:see", "See the evening come", "10 seconds", kind = RowKind.Act, glyph = Glyph.Play,
                    note = "Home by day, then in its evening look, for a few seconds. Any press brings you back here") { panel("turn") } else null,
                // (for a late film or friends round: the day look stays this one evening, round t2's idea)
                if (dayNight) run {
                    val kept = OsDayNight.keptDay()
                    OsSetRow("look:tonight", "Keep the day look tonight", if (kept) "On" else "Off", kind = RowKind.Toggle, on = kept, glyph = Glyph.DayOverNight,
                        note = "This evening stays in ${OsDayNight.nameOf(OsDayNight.day)}; tomorrow it turns with the sun again") {
                        OsDayNight.keepDayTonight(context, !kept); changed()
                    }
                } else null,
            )
        }
        OsSetPage.Video -> if (com.lumera.app.os.NeonOs.lite) listOf(
            OsSetRow("video:tvpicture", "Picture", null, glyph = Glyph.TvScreen, note = "The TV’s own picture settings: picture mode, brightness, motion") {
                openAndroid("android.settings.DISPLAY_SETTINGS")
            },
            OsSetRow("video:diagnostics", "Signal check", null, glyph = Glyph.Pulse, note = "What plays now: resolution, HDR, frame rate and dropped frames") {
                com.lumera.app.overlay.NeonOverlayService.diagnosticsNow()
            },
            OsSetRow("video:sound", "Sound output", soundOut(context), glyph = Glyph.Speaker, note = "The TV, a soundbar or headphones over Bluetooth") { control(CcPage.Audio) },
            OsSetRow("video:eq", "Equaliser", com.lumera.app.control.NeonEq.presetIn(context).title, glyph = Glyph.Equaliser, note = "A sound for every output: the TV, a soundbar, your headphones") { control(CcPage.Eq) },
            OsSetRow("video:sounds", "Interface sounds", OsSounds.voice.title, glyph = Glyph.Note, note = "The faint sounds as you move and choose, in another voice",
                choices = soundChoices(), chosen = OsSounds.voice.key, choose = { chooseSound(context, it) })
        ) else listOf(
            OsSetRow("video:picture", "Resolution", picture, glyph = Glyph.TvScreen, note = osTv("What the box sends the TV for Home and the menus; films switch to their own")) { control(CcPage.Picture) },
            OsSetRow("video:rate", "Match frame rate", if (DisplayPrefs.matchRate(context)) "On" else "Off", kind = RowKind.Toggle, on = DisplayPrefs.matchRate(context), glyph = Glyph.Play,
                note = "Films play at the rate they were shot (24, 25 or 30 a second), no judder") {
                DisplayPrefs.setMatchRate(context, !DisplayPrefs.matchRate(context)); changed()
            },
            OsSetRow("video:upscale", "Upscale films under 4K", DisplayPrefs.upscaleName(DisplayPrefs.upscale(context)), glyph = Glyph.Expand,
                note = osTv("Who brings 720p and 1080p up to the screen: the box’s own AI, or the TV’s (the film then goes out at its own size). 4K films and games are left alone"),
                choices = listOf(
                    SetChoice("off", DisplayPrefs.upscaleName("off"), "The film as it is, sized up plainly"),
                    SetChoice("box", DisplayPrefs.upscaleName("box"), "The box draws in the detail before the TV sees it"),
                    SetChoice("tv", DisplayPrefs.upscaleName("tv"), "The film goes out at its own size and the TV does the rest")
                ), chosen = DisplayPrefs.upscale(context), choose = { DisplayPrefs.setUpscale(context, it); changed() }),
            OsSetRow("video:modes", "Picture modes", null, glyph = Glyph.Picture, note = "The TV’s own picture settings for films, games and the rest") { control(CcPage.Modes) },
            OsSetRow("video:sound", "Sound output", soundOut(context), glyph = Glyph.Speaker, note = "The TV, a soundbar or headphones over Bluetooth") { control(CcPage.Audio) },
            OsSetRow("video:eq", "Equaliser", com.lumera.app.control.NeonEq.presetIn(context).title, glyph = Glyph.Equaliser, note = "A sound for every output: the TV, a soundbar, your headphones") { control(CcPage.Eq) },
            OsSetRow("video:sounds", "Interface sounds", OsSounds.voice.title, glyph = Glyph.Note, note = "The faint sounds as you move and choose, in another voice",
                choices = soundChoices(), chosen = OsSounds.voice.key, choose = { chooseSound(context, it) })
        )
        OsSetPage.Network -> listOf(
            OsSetRow("network:link", "Connection", if (link.link != BoxLink.None && !link.online) "$linkName · no internet" else linkName, kind = RowKind.Info,
                glyph = when (link.link) { BoxLink.Cable -> Glyph.Ethernet; BoxLink.Wifi -> Glyph.Wifi; BoxLink.None -> Glyph.Offline; else -> Glyph.Globe },
                note = when {
                    link.link == BoxLink.None -> "Not connected: choose a Wi-Fi network below, or plug in a cable"
                    // (the same words as the value beside it: round 36 read "Connected" against "Wi-Fi")
                    !link.online -> "On the network, but no internet: the router may be down"
                    link.link == BoxLink.Cable -> "Online over a network cable"
                    link.link == BoxLink.Wifi -> "Online over Wi-Fi"
                    else -> "Online"
                }),
            OsSetRow("network:ip", "IP address", ipOf(context) ?: "None", kind = RowKind.Info, glyph = Glyph.Server, note = osTv("The box’s address on your home network")),
            OsSetRow("network:wifi", "Wi-Fi", null, glyph = Glyph.Wifi, note = osTv("The networks the box can see")) { control(CcPage.Wifi) },
            OsSetRow("network:android", "Network settings", null, glyph = Glyph.Gear, note = "Android’s own page: proxies, static addresses, private DNS") {
                openAndroid(Settings.ACTION_WIFI_SETTINGS)
            }
        )
        OsSetPage.Phone -> {
            val sharing = com.lumera.app.os.share.ScreenShare.isOn(context)
            val remote = com.lumera.app.remote_input.phone.PhoneRemote.isOn(context)
            val shareName = com.lumera.app.os.share.ScreenShare.name(context)
            val ytCast = com.lumera.app.youtube.YtCast.isOn(context)
            listOf(
                OsSetRow("phone:connect", "Connect a phone", if (remote) null else "Off", glyph = Glyph.Phone, note = osTv("One code: the phone becomes the remote and the keyboard, and keeps this box on its Home Screen")) { panel("phone") },
                OsSetRow("phone:share", "Screen sharing", if (sharing) "On" else "Off", kind = RowKind.Toggle, on = sharing, glyph = Glyph.AirPlay,
                    note = osTv("Phones list this box as $shareName: an iPhone under Screen Mirroring and AirPlay, Android under Smart View")) {
                    com.lumera.app.os.share.ScreenShare.setOn(context, !sharing); changed()
                },
                OsSetRow("phone:sharenow", "Share a screen now", null, glyph = Glyph.Cast, note = osTv("How to pick the box on an iPhone or an Android phone, step by step")) {
                    runCatching { context.startActivity(Intent(context, ScreenShareActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                },
                OsSetRow("phone:youtube", "YouTube from phones", if (ytCast) "On" else "Off", kind = RowKind.Toggle, on = ytCast, glyph = Glyph.YouTube,
                    note = osTv("Phones on the same Wi-Fi list this box as $shareName under Cast in the YouTube app, and the phone becomes the remote")) {
                    com.lumera.app.youtube.YtCast.setOn(context, !ytCast); changed()
                },
                OsSetRow("phone:tvcode", "Link with TV code", null, glyph = Glyph.Key, note = osTv("A code for the YouTube app's Watch on TV setting: once per phone, and it finds the box away from home too")) {
                    runCatching {
                        context.startActivity(Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java).putExtra("linkphone", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    }
                },
                OsSetRow("phone:watch", "What should we watch?", null, glyph = Glyph.Match, note = "Everyone swipes films on their own phone, and the first one you all like shows up on the TV") { panel("watch") },
                OsSetRow("phone:remote", "Phone remote", if (remote) "On" else "Off", kind = RowKind.Toggle, on = remote, glyph = Glyph.Phone,
                    note = osTv("A phone on the same network as the remote: the arrows, typing with its keyboard, links pasted or shared to the box")) {
                    com.lumera.app.remote_input.phone.PhoneRemote.setOn(context, !remote); changed()
                },
                // (for a lost or sold phone: every phone needs the code again; the TV app's own page had it, the OS's had not)
                OsSetRow("phone:forget", "Forget all phones", if (forgetArmed) "OK again to forget" else null, kind = RowKind.Act, glyph = Glyph.Bin,
                    note = if (forgetArmed) "Every phone will need the code on the TV again" else "For a lost or sold phone: each phone needs the code again") {
                    if (!forgetArmed) forgetArmed = true
                    else {
                        // (the row at once; the note once it is so: it writes to the disk twice and hangs up on every phone)
                        forgetArmed = false
                        changed()
                        val app = context.applicationContext
                        kotlin.concurrent.thread(name = "phones-forgotten") {
                            com.lumera.app.remote_input.phone.PhoneRemote.forgetPhones(app)
                            com.lumera.app.os.OsNote.say(app, "Every phone is forgotten: connect each with the code again")
                        }
                    }
                }
            // (the TCL edition: Google TV's own Chromecast takes the phone's Cast and its screen;
            // the box's own receivers are the SK3's alone)
            ).filter { com.lumera.app.os.NeonOs.box || it.key !in PhoneBoxRows }
        }
        OsSetPage.Voice -> if (active == null) emptyList() else voiceRows(context, active, tick, changed, nameVoice)
        OsSetPage.Remotes -> pads.map { pad ->
            OsSetRow(
                "pad:${pad.id}", OsGames.shortName(pad),
                pad.battery?.let { if (pad.charging) "$it% · charging" else "$it%" } ?: "Connected",
                // (OK finds it, as its card on the Games tab does)
                kind = RowKind.Act, glyph = OsGames.glyphOf(pad.kind), note = "${pad.name}. OK rumbles it and flashes its light"
            ) { OsGames.find(context, pad.id) }
        } + listOf(
            OsSetRow("remotes:pair", "Pair a controller", null, glyph = Glyph.Bluetooth, note = "A DualSense, 8BitDo, Xbox or Switch Pro, step by step") { pair() },
            OsSetRow("remotes:test", "Test a controller", null, glyph = Glyph.PadCheck, note = "Every button, the sticks and triggers, rumble and the light bar") { test() },
            OsSetRow("remotes:tick", "Rumble on each choice", if (OsGames.tickNow) "On" else "Off", kind = RowKind.Toggle, on = OsGames.tickNow, glyph = Glyph.Rumble,
                note = "A short, faint rumble in the controller as A or Cross chooses on Home, as a console’s does") {
                OsGames.setTicks(context, !OsGames.ticks(context)); changed()
            },
            OsSetRow("remotes:bt", "Bluetooth devices", null, glyph = Glyph.Headphones, note = "Headphones, speakers and the rest") { panel("bluetooth") }
        )
        OsSetPage.Games -> listOf(
            OsSetRow("games:mode", "Game mode", if (gameMode == OsGames.Mode.Auto) "On" else "Off", kind = RowKind.Toggle, on = gameMode == OsGames.Mode.Auto, glyph = Glyph.Pulse,
                note = "While a game plays, the TV is asked for its game mode (least delay)") {
                OsGames.setMode(context, if (gameMode == OsGames.Mode.Auto) OsGames.Mode.Off else OsGames.Mode.Auto); changed()
            },
            OsSetRow("games:guide", "Guide button", "Game bar", kind = RowKind.Info, glyph = Glyph.Gamepad,
                note = "PS, Xbox or Home on a controller: in a game the game bar, held Home; streaming apps keep it")
        )
        OsSetPage.Access -> listOf(
            OsSetRow("access:still", "Reduce motion", if (still) "On" else "Off", kind = RowKind.Toggle, on = still, glyph = Glyph.Motion,
                note = "Fades instead of zooms; Home and film starts held still") {
                OsAccess.set(context, reduceMotion = !still)
            },
            motionRow("access:motion", still) { open(OsSetPage.Motion) },
            OsSetRow("access:contrast", "Increase contrast", if (contrast) "On" else "Off", kind = RowKind.Toggle, on = contrast, glyph = Glyph.Contrast,
                note = "Solid menus behind the words, and small writing brighter") {
                OsAccess.set(context, moreContrast = !contrast)
            },
            OsAccess.bold.let { bold ->
                OsSetRow("access:bold", "Bold text", if (bold) "On" else "Off", kind = RowKind.Toggle, on = bold, glyph = Glyph.Bold,
                    note = osTv("Every word of the box’s own screens heavier, the clock’s too")) {
                    OsAccess.setBold(context, !bold); changed()
                }
            },
            OsSetRow("access:text", "Text size", textSize(context), glyph = Glyph.TextSize,
                note = osTv("Larger words on every screen of the box, and in the apps"),
                choices = OsAccess.textScales.map { (scale, name) ->
                    SetChoice(name, name, if (scale == 1f) osTv("The size the box came with") else if (scale == OsAccess.textScales.last().first) "The largest words" else "Every word ${((scale - 1f) * 100).toInt()}% larger")
                },
                chosen = textSize(context),
                sizes = true,
                choose = { name ->
                    val scale = OsAccess.textScales.firstOrNull { it.second == name }?.first ?: 1f
                    if (!OsAccess.setTextScale(context, scale)) openAndroid(Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_DISPLAY_SETTINGS)
                }),
            // Android's own colour correction, here rather than three menus down in Android's settings
            run {
                val filter = OsAccess.colourFilter(context)
                OsSetRow("access:colour", "Colour filters", OsAccess.colourFilters.firstOrNull { it.first == filter }?.second ?: "Off", glyph = Glyph.Filters,
                    note = "Colours drawn further apart for colour blindness, or the whole picture in grey",
                    choices = OsAccess.colourFilters.map { (key, name, line) -> SetChoice(key, name, line) },
                    chosen = filter,
                    tints = true,
                    choose = { key ->
                        if (!OsAccess.setColourFilter(context, key)) openAndroid(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        changed()
                    })
            },
            // (round 29: two switches and a link read as a thin page; these two are the box's own)
            run {
                val yt = remember { com.lumera.app.youtube.YtSettings.get(context) }
                val lang = yt.captionLang
                val name = when (lang.lowercase()) { "" -> "Off"; "en" -> "English"; "sv" -> "Swedish"; else -> Locale(lang).getDisplayLanguage(Locale.ENGLISH) }
                // (a list of its values as every other row with values, not a press that turns
                // them round: round t3 found it the one row that changed on OK)
                OsSetRow("access:captions", "Captions on YouTube", name, glyph = Glyph.YouTube,
                    note = "On every video that has them in this language, written ones before auto-generated",
                    choices = listOf(
                        SetChoice("", "Off", "No captions unless you turn them on in a video"),
                        SetChoice("en", "English", "English captions on every video that has them"),
                        SetChoice("sv", "Swedish", "Swedish captions on every video that has them")
                    ).let { c -> if (c.any { it.key == lang.lowercase() }) c else c + SetChoice(lang.lowercase(), name) },
                    chosen = lang.lowercase(),
                    choose = { yt.captionLang = it; changed() })
            },
            // (the same row as Video & audio's, the same list of voices, Off among them: round 34
            // read "Soft" there and "On" here)
            OsSetRow("access:sounds", "Interface sounds", OsSounds.voice.title, glyph = Glyph.Note,
                note = "The faint sounds as you move and choose, or none at all",
                choices = soundChoices(), chosen = OsSounds.voice.key, choose = { chooseSound(context, it) }),
            OsSetRow("access:android", "Screen reader and more", null, glyph = Glyph.Access,
                note = "Android’s own accessibility: TalkBack, magnification and the rest") {
                openAndroid(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }
        )
        OsSetPage.Motion -> {
            remember { HomeMotion.load(context); 0 }
            // (with Reduce motion on the choices stay, to be there when it goes off; the page says so once, on top)
            fun now(title: String) = if (still) "Still for now" else title
            fun says(note: String) = if (still) "Held still by Reduce motion. $note" else note
            listOfNotNull(
                OsSetRow("motion:still", "Reduce motion", if (still) "On" else "Off", kind = RowKind.Toggle, on = still, glyph = Glyph.Motion,
                    note = if (still) "Home holds still, whatever is chosen below. Off, it moves as chosen again" else "Holds Home still, and fades instead of zooming everywhere") {
                    OsAccess.set(context, reduceMotion = !still)
                },
                // (the guide's four whole ways first, by the guide's names: what was picked there couldn't be found again, critic t17)
                active?.let { who ->
                    val moves = GuideMotion.now
                    OsSetRow("motion:all", "Movement", now(moves?.title ?: "Your own mix"), glyph = Glyph.Tv,
                        note = says(moves?.says ?: "The parts below, as you have set them"),
                        choices = GuideMotion.entries.map { SetChoice(it.name, it.title, it.says) }, chosen = moves?.name ?: "",
                        choose = { k -> GuideMotion.entries.firstOrNull { it.name == k }?.put(context.applicationContext, HomeProfiles.get(context), who); changed() })
                },
                OsSetRow("motion:lean", "Picture behind Home", now(HomeMotion.lean.title), glyph = Glyph.Layers,
                    note = says("The picture leans a little the way you go, as if it lay deeper than the tiles"),
                    choices = listOf(
                        SetChoice("off", "Off", "The picture stays where it is"),
                        SetChoice("subtle", "Subtle", "Felt more than seen"),
                        SetChoice("normal", "Normal", "A window you move past"),
                        SetChoice("strong", "Strong", "Deep behind the tiles, and far to lean")
                    ), chosen = HomeMotion.lean.key,
                    choose = { k -> HomeMotion.Lean.entries.firstOrNull { it.key == k }?.let { HomeMotion.set(context, lean = it) }; changed() }),
                OsSetRow("motion:pop", "Tiles in focus", now(HomeMotion.pop.title), glyph = Glyph.Grid,
                    note = says("How a tile comes up to you as you land on it"),
                    choices = listOf(
                        SetChoice("still", "Still", "It lights, and hardly grows"),
                        SetChoice("soft", "Soft", "It comes up and settles"),
                        SetChoice("bouncy", "Bouncy", "It comes up a little too far, and springs back")
                    ), chosen = HomeMotion.pop.key,
                    choose = { k -> HomeMotion.Pop.entries.firstOrNull { it.key == k }?.let { HomeMotion.set(context, pop = it) }; changed() }),
                OsSetRow("motion:icons", "App icons", now(HomeMotion.icons.title), glyph = Glyph.Sparkle,
                    note = says("The small scene each app’s own icon plays as you rest on it"),
                    choices = listOf(
                        SetChoice("off", "Off", "The icons stand still"),
                        SetChoice("calm", "Calm", "The same scenes, half as large"),
                        SetChoice("full", "Full", "Every scene as it was drawn")
                    ), chosen = HomeMotion.icons.key,
                    choose = { k -> HomeMotion.Icons.entries.firstOrNull { it.key == k }?.let { HomeMotion.set(context, icons = it) }; changed() }),
                OsSetRow("motion:wake", "Wake animation", null, kind = RowKind.Toggle, on = HomeMotion.wakeIntro, glyph = Glyph.Sunrise,
                    note = osTv("The box comes on with the wake your look brings. Off, it goes straight to Home")) {
                    HomeMotion.set(context, wakeIntro = !HomeMotion.wakeIntro); changed()
                }
            )
        }
        OsSetPage.Notices -> listOf(
            OsSetRow("notices:list", "Notifications", if (unread > 0) "$unread new" else if (notices > 0) "$notices this week" else "Nothing new", glyph = Glyph.Bell,
                note = osTv("Headphones, controllers, low batteries, captures: everything the box has said")) { control(CcPage.Notices) },
            OsSetRow("notices:clear", "Clear all", null, kind = RowKind.Act, glyph = Glyph.Cross, note = if (notices > 0) "Clears the $notices notifications kept" else "There are none to clear") {
                OsNotices.clear(context); changed()
            }
        )
        OsSetPage.Versions -> versionRows(context)
        OsSetPage.System -> listOfNotNull(
            OsSetRow("system:updates", "Updates", updatesSay(context), glyph = Glyph.Update, note = "New versions of Neon Tokyo, and what each brings") { panel("updates") },
            if (com.lumera.app.os.NeonOs.box) OsSetRow("system:versions", "Earlier versions", remember(com.lumera.app.os.OsVersions.list) { com.lumera.app.os.OsVersions.seen(context) }.let { if (it > 0) "$it to go back to" else "None yet" }, glyph = Glyph.Restart,
                note = "Go back to the whole box as it was before an update. Your profiles and history come along") { open(OsSetPage.Versions) } else null,
            OsSetRow("system:backup", "Back up & restore", lastBackup(context), glyph = Glyph.Archive, note = osTv("This box’s settings as one file on your phone, and back again")) { backup() },
            // (what the box is, after what one can do about it: critic t11 met three rows that do nothing first)
            OsSetRow("system:os", if (com.lumera.app.os.NeonOs.lite) "Neon Tokyo" else "Neon Tokyo OS", BuildConfig.VERSION_NAME, kind = RowKind.Info, glyph = Glyph.NeonTokyo, note = osTv("The version running on this box")),
            OsSetRow("system:model", "Model", "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}", kind = RowKind.Info, glyph = Glyph.Tv, note = "Android ${Build.VERSION.RELEASE}"),
            OsSetRow("system:storage", "Storage", storageOf(), kind = RowKind.Info, glyph = Glyph.Folder, note = "Room left for apps, saved films and captures"),
            OsSetRow("system:welcome", "Show the welcome again", null, kind = RowKind.Act, glyph = Glyph.Welcome, note = "The first-start steps: network, controllers, phone, and your own Home after them") { welcome(); OsWelcome.begin(OsWelcome.Run.Box) },
            // The TCL edition: the way back to the classic Neon Tokyo (and on again from its Settings)
            if (com.lumera.app.os.NeonOs.lite) OsSetRow("system:oslook", "New look", "On", kind = RowKind.Toggle, on = true, glyph = Glyph.NeonTokyo,
                note = "The Neon Tokyo OS look. Off goes back to the classic Neon Tokyo on this TV; the app starts again") {
                com.lumera.app.os.NeonOsSwitch.turn(context, on = false)
            } else run {
                // Restart asks twice: OK, then OK again within four seconds (a slip of the thumb never restarts the box)
                var armed by remember { mutableStateOf(false) }
                LaunchedEffect(armed) { if (armed) { kotlinx.coroutines.delay(4000); armed = false } }
                val may = context.checkSelfPermission("android.permission.REBOOT") == android.content.pm.PackageManager.PERMISSION_GRANTED
                OsSetRow("system:restart", "Restart", if (armed) "OK again to restart" else null, kind = RowKind.Act, glyph = Glyph.Restart,
                    note = if (may) osTv("The box starts again in about half a minute; whatever plays stops") else osTv("Needs Neon Tokyo OS installed as the box’s system")) {
                    if (may && !armed) {
                        armed = true
                    } else if (may) {
                        Log.i("OsSettings", "restart")
                        runCatching { context.getSystemService(android.os.PowerManager::class.java)?.reboot(null) }
                            .onFailure { Log.w("OsSettings", "restart refused: ${it.message}") }
                    }
                }
            },
            OsSetRow("system:android", "All Android settings", null, glyph = Glyph.Gear, note = "Android’s own pages, for anything not here") { openAndroid(Settings.ACTION_SETTINGS) }
        )
    }
}

private const val BEFORE_UPDATE = "Before the last update"

/**
 * Settings › System › Earlier versions: the version in use, every one before it under it, newest
 * first, by the day the box was last on it, with Home as it looked then on the left; one newer than
 * this, left before, stands above. OK on one asks how to go to it; while the box is on its way the
 * row says where that stands.
 */
@Composable
private fun versionRows(context: Context): List<OsSetRow> {
    val v = com.lumera.app.os.OsVersions
    LaunchedEffect(Unit) { v.look(context) }
    val going = v.going
    val mine = remember { v.current(context) }
    val since = remember { v.updatedAt(context) }
    val here = OsSetRow("versions:now", "This version", mine.short, kind = RowKind.Info, glyph = Glyph.NeonTokyo,
        note = (if (since > 0L) "On the box since ${v.day(since).replaceFirstChar { it.lowercase() }}. " else "") + "New in it: ${com.lumera.app.os.OsNews.NOW}", version = mine)
    val before = v.list.firstOrNull { it.code < mine.code && it.kept }.takeIf { v.list.none { n -> n.code > mine.code } }
    val after = v.list.filter { it.code > mine.code }.minByOrNull { it.code }
    val rows = v.list.map { one ->
        val newer = one.code > mine.code
        val mark = if (newer) Glyph.Update else Glyph.Restart
        val at = one.used.takeIf { it > 0L } ?: one.at
        val day = if (at > 0L) v.day(at) else null
        // (the one left behind by going back is named for what it is, its time at the right: round 61
        // read "Today, 11:32" as its name)
        val title = if (one == before) BEFORE_UPDATE else if (one == after) "The newer version" else day ?: one.short
        val size = ((one.zip.takeIf { one.apk == null || v.restarts(one) } ?: one.apk)?.size ?: 0L) / 1_000_000
        val said = listOfNotNull(if (title == day || title == one.short) null else day, one.short.takeIf { title != it }, if (one.kept && newer && one != after) "Newer" else null).joinToString(" \u00b7 ").ifEmpty { null }
        // (how much there is to fetch is said under the TV, on the one in focus: critic round 70 read megabytes before days)
        val no = (going as? com.lumera.app.os.OsVersions.Going.No)?.takeIf { it.code == one.code }?.why
        val fetching = (going as? com.lumera.app.os.OsVersions.Going.Fetching)
        val busy = fetching != null || going is com.lumera.app.os.OsVersions.Going.Readying
        val how = when {
            one.kept -> "Kept on the box: under a minute, no internet needed"
            v.offline -> "No internet now, and this one has to be fetched first"
            else -> "Fetched from GitHub first, $size MB"
        }
        when {
            fetching?.code == one.code -> OsSetRow("version:${one.code}", title, "Fetching ${(fetching.part * 100).toInt()} %", kind = RowKind.Act, glyph = mark, version = one,
                note = "The box goes to it by itself once it is here. OK stops it") { v.stop() }
            (going as? com.lumera.app.os.OsVersions.Going.Readying)?.code == one.code -> OsSetRow("version:${one.code}", title, (going as? com.lumera.app.os.OsVersions.Going.Readying)?.doing ?: if (newer) "On its way\u2026" else "Going back\u2026", kind = RowKind.Info, glyph = mark, version = one,
                note = if (v.restarts(one)) "The box restarts for this one. Leave it on" else "The screen goes dark for a moment, then Home comes back. Leave the box on")
            busy -> OsSetRow("version:${one.code}", title, said, kind = RowKind.Info, glyph = mark, note = how, version = one)
            v.noRoot -> OsSetRow("version:${one.code}", title, "Needs root", kind = RowKind.Act, glyph = mark, version = one,
                note = "Magisk hasn\u2019t let Neon Tokyo OS do this. OK asks it again; or allow it there, under Superuser") { v.look(context) }
            else -> OsSetRow(
                "version:${one.code}", title, if (no != null) "Didn\u2019t go through" else said, glyph = mark, note = no ?: one.brought?.let { if (one.kept) it else "$how. $it" } ?: how, version = one,
                choices = listOfNotNull(
                    // (what differs said first: round 61 read two alike lines)
                    SetChoice("now", if (one.settings && !newer) "Go back, keep my Home" else if (newer) "Go to it" else "Go back", "${if (newer) "To" else "Back to"} ${one.short}, and your profiles, history and settings come along. If it doesn\u2019t start, the box returns to this version by itself"),
                    if (one.settings && !newer) SetChoice("then", "Go back, Home as it was then", "Back to ${one.short}, with Home and settings as they were ${day?.replaceFirstChar { it.lowercase() } ?: "then"}. Profiles and history come along as they are now") else null,
                    // (a clear way to leave it be: critic t10 read "Keep my Home" as the way out)
                    SetChoice("stay", "Stay as it is now", "The box stays on ${mine.short}. Nothing changes")
                ),
                choose = { how2 -> if (how2 != "stay") v.back(context, one, asThen = how2 == "then") }
            )
        }
    }
    if (rows.isNotEmpty()) return rows.filter { it.glyph == Glyph.Update } + here + rows.filter { it.glyph != Glyph.Update }
    return listOf(here, when {
        v.looking -> OsSetRow("versions:none", "Looking for earlier versions\u2026", null, kind = RowKind.Info, glyph = Glyph.Restart)
        v.noRoot -> OsSetRow("versions:none", "Going back needs root", "Ask again", kind = RowKind.Act, glyph = Glyph.Restart,
            note = "Magisk hasn\u2019t let Neon Tokyo OS do this. OK asks it again; or allow it there, under Superuser") { v.look(context) }
        else -> OsSetRow("versions:none", "No earlier version yet", null, kind = RowKind.Info, glyph = Glyph.Restart, note = "From the next update on, the version before it is kept here")
    })
}

/**
 * Earlier versions as Homes standing behind each other, the newest nearest: down the list the
 * camera goes back through them, past the ones left, until [v]'s stands in front. Going to one,
 * the others fall away and it comes slowly forward until it fills the TV and the box goes dark.
 * One without a kept picture shows the wallpaper Home wears, its name on it.
 */
@Composable
private fun HomesInDepth(v: com.lumera.app.os.OsVersions.Version) {
    val context = LocalContext.current
    val vs = com.lumera.app.os.OsVersions
    val mine = remember { vs.current(context) }
    val all = remember(vs.list, mine) { (vs.list + mine).distinctBy { it.code }.sortedByDescending { it.code } }
    val index = all.indexOfFirst { it.code == v.code }.coerceAtLeast(0)
    val at = animateFloatAsState(
        index.toFloat(),
        if (OsAccess.still) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = 0.88f, stiffness = 130f), label = "HomesInDepth"
    )
    val going = vs.going
    val leaving = (going as? com.lumera.app.os.OsVersions.Going.Readying)?.code == v.code
    val into = animateFloatAsState(if (leaving) 1f else 0f, tween(1600, easing = FastOutSlowInEasing), label = "HomesInto")
    val fetched = (going as? com.lumera.app.os.OsVersions.Going.Fetching)?.takeIf { it.code == v.code }?.part
    // How far the way there has come: fetched so far, or the half minute it takes to go. The old Home
    // coming forward out of the depth is itself the progress (round 62: a full bar said nothing)
    val full = remember { Animatable(0f) }
    LaunchedEffect(leaving) { if (leaving) full.animateTo(1f, tween(24_000, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) else full.snapTo(0f) }
    val far = animateFloatAsState(if (fetched != null) 1f else 0f, tween(420), label = "HomesFar")
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.radialGradient(listOf(Color(0xFF16307E), Color(0xFF070D2E)), center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.42f), radius = size.width * 0.62f))
            // (the way on back into the dark: frames of light, so the depth is there with one version too)
            val edge = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
            for (n in 6 downTo 0) {
                val d = n - 0.0f + (all.size - at.value).coerceAtLeast(0f)
                val k = depthScale(d)
                val w = size.width * k; val h = size.height * k
                val left = (size.width - w) / 2f; val top = (size.height - h) / 2f + depthRise(d) * size.height
                drawRoundRect(
                    Color(0xFF7FC4FF).copy(alpha = (0.5f - 0.075f * d).coerceIn(0f, 1f) * (1f - into.value)),
                    androidx.compose.ui.geometry.Offset(left, top), androidx.compose.ui.geometry.Size(w, h),
                    androidx.compose.ui.geometry.CornerRadius(edge.topStart.toPx(size, this) * k), style = Stroke(1.dp.toPx())
                )
            }
        },
        contentAlignment = Alignment.Center
    ) {
        // (the farthest first, four of them behind the one in front; those passed are behind the camera)
        for (i in all.indices.reversed()) if (i in index - 2..index + 4) androidx.compose.runtime.key(all[i].code) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val d = i - at.value
                        val go = into.value
                        // (its own part of the way: from the depth it is fetched in, up to the glass)
                        val near = if (i != index) 0f else if (leaving) 0.16f * go + 0.84f * full.value else 0f
                        val back = if (i == index && fetched != null) 1.6f * far.value * (1f - fetched) else 0f
                        val k0 = if (d >= 0f) depthScale(d + back) else depthScale(0f) - d * 0.7f
                        val k = k0 + (1f - k0) * near
                        scaleX = k; scaleY = k
                        translationY = (if (d >= 0f) depthRise(d + back) else -d * 0.3f) * size.height * (1f - near)
                        alpha = (if (d >= 0f) (1f - 0.16f * d) else 1f + d * 1.7f).coerceIn(0f, 1f) * (if (i == index) 1f else 1f - go)
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp * (1f - near))
                        clip = true
                    }
                    .drawWithContent {
                        drawContent()
                        // (the farther back, the deeper in the night; one on its way here comes out of it)
                        val d = (i - at.value).coerceAtLeast(0f)
                        val dim = 0.3f * d + (if (i == index && fetched != null) 0.55f * far.value * (1f - fetched) else 0f)
                        if (dim > 0f) drawRect(Night.copy(alpha = dim.coerceAtMost(0.8f)))
                    }
                    .border(1.dp, Color.White.copy(alpha = 0.4f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            ) { HomeThenPicture(all[i]) }
        }
    }
}

/** How large, and how far up the TV, a Home stands [d] steps back in the depth. */
private fun depthScale(d: Float): Float = 0.8f / (1f + 0.17f * d)
private fun depthRise(d: Float): Float = 0.072f - 0.15f * d / (1f + 0.17f * d)

/** Home as it looked on [v]; the wallpaper it wears with the version's name where no picture was kept. */
@Composable
private fun HomeThenPicture(v: com.lumera.app.os.OsVersions.Version) {
    val context = LocalContext.current
    val look by androidx.compose.runtime.produceState(HomeThen.of[v.code], v.code) {
        value = HomeThen.of[v.code]
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.os.OsVersions.pictureOf(context.applicationContext, v)?.asImageBitmap() }?.also { HomeThen.of[v.code] = it }
    }
    val key = remember { runCatching { roomWallpaper(HomeProfiles.get(context).active()) }.getOrDefault("deepblue") }
    val wallpaper by androidx.compose.runtime.produceState(roomPicture(null, key), key) {
        value = roomPicture(null, key) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { roomPicture(context.applicationContext, key) }
    }
    val l = look ?: wallpaper
    Box(Modifier.fillMaxSize().background(Color(0xFF0B1B4A)), contentAlignment = Alignment.BottomStart) {
        if (l != null) androidx.compose.foundation.Image(l, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (look == null) {
            // (no picture kept: Home drawn small on it, and which version it is)
            Box(Modifier.fillMaxSize()) { MiniHomeOn() }
            BasicText(v.short, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Color.White), modifier = Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 9.dp))
        }
    }
}

/** The pictures read so far, so moving down the list shows each at once (a handful, half a megapixel each). */
private object HomeThen {
    val of = object : LinkedHashMap<Long, androidx.compose.ui.graphics.ImageBitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, androidx.compose.ui.graphics.ImageBitmap>?) = size > 8
    }
}

/** The Phone page's rows only the SK3 box has (its own screen-sharing and YouTube Cast receivers). */
private val PhoneBoxRows = setOf("phone:share", "phone:sharenow", "phone:youtube", "phone:tvcode")

/** One row: bare at rest, a white plate with dark writing in focus (as Apple TV's lists). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SetRowView(row: OsSetRow, modifier: Modifier, waiting: Boolean = false, onTurn: (Boolean) -> Unit = {}, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // A switch turns at the press, and its setting is written after the frame that shows it
    val turn = rememberOsTurn(row.key, row.on, row.act)
    // [waiting]: the row the focus is on its way to is drawn in focus from the sheet's first frame
    // (critic round 31: on a slow box the sheet stood seconds with no row lit until its window had
    // the focus)
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(if (focused || waiting) 150 else 220), label = "OsSetRowLit")
    // A row that only says something (Worn now) is quieter, and in focus it takes a faint plate of
    // glass, not the white one OK presses (round t5 read "Worn now" as something to choose)
    val info = row.kind == RowKind.Info
    val ink = if (info) Color.White.copy(alpha = (if (OsAccess.contrast) 0.85f else 0.72f) + 0.18f * lit) else lerp(Color.White, Ink, lit)
    val dim = if (info) Color.White.copy(alpha = (if (OsAccess.contrast) 0.8f else 0.55f) + 0.15f * lit)
    else lerp(Color.White.copy(alpha = if (OsAccess.contrast) 0.85f else 0.6f), Ink.copy(alpha = 0.66f), lit)
    Surface(
        onClick = {
            when (row.kind) {
                RowKind.Info -> {}
                RowKind.Toggle -> { turn.press(); onTurn(turn.shown) }
                else -> row.act()
            }
        },
        modifier = modifier
            .fillMaxWidth()
            // (the lit plate reaches 6 dp past the row each side: it stands that far in from the
            // keyline at rest, so in focus its pill ends on the keyline, not past it; round 38)
            .padding(end = 6.dp)
            .height(50.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            // (the whole row gives under the thumb as OK goes down, its plate with it)
            .osPress(!info)
            // (only the plate grows, the words stand still: round 61 measured every focused row's
            // text 4 to 8 px left of its place)
            .drawBehind {
                val more = if (OsAccess.still) 1f else lit
                val w = 6.dp.toPx() * more
                val h = 1.dp.toPx() * more
                val at = Offset(-w, -h)
                val box = androidx.compose.ui.geometry.Size(size.width + 2 * w, size.height + 2 * h)
                val r = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx())
                // Bare at rest, as Apple's are (a white wash read grey over Home's light);
                // Increase contrast lays a little night under the words instead
                if (OsAccess.contrast && lit < 1f) drawRoundRect(Night.copy(alpha = 0.42f * (1f - lit)), cornerRadius = r)
                if (lit > 0f) drawRoundRect(Color.White.copy(alpha = (if (info) 0.2f else 0.95f) * lit), topLeft = at, size = box, cornerRadius = r)
                // (a row that only tells: a clear plate with a white rim, the same size as OK's white one)
                if (info && lit > 0f) {
                    val line = 1.dp.toPx()
                    drawRoundRect(
                        Color.White.copy(alpha = 0.42f * lit), topLeft = at + Offset(line / 2, line / 2),
                        size = androidx.compose.ui.geometry.Size(box.width - line, box.height - line), cornerRadius = r,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(line)
                    )
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape = RowShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        // (drawn plainly, not in GL glass: a list is many rows, and Apple's rows are bare at rest)
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (row.face != null) {
                // A profile: its own face, a touch larger than a mark, ringed in the row's ink
                // (in the marks' own room, so its name starts where theirs do: round t2 read 5 px apart)
                ProfileFace(row.face, Modifier.size(24.dp).border(1.dp, ink.copy(alpha = 0.35f), androidx.compose.foundation.shape.CircleShape), letterSize = 12.sp)
                Spacer(Modifier.width(12.dp))
            } else if (row.glyph != null) {
                // (all line icons in the list: a filled monitor or speaker among them read heavier, round 31)
                NeonGlyph(row.glyph, { ink }, Modifier.size(22.dp), plain = true, lines = true)
                Spacer(Modifier.width(14.dp))
            }
            BasicText(
                row.title,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = (17f * row.titleScale).sp, color = ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // (On and Off is the OS's one switch, not a word to read: round 61)
            if (row.kind == RowKind.Toggle) {
                Spacer(Modifier.width(14.dp))
                com.lumera.app.os.OsSwitch(turn.shown, { lit })
            } else row.value?.let {
                Spacer(Modifier.width(14.dp))
                BasicText(
                    it,
                    style = TextStyle(
                        fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp,
                        color = dim
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (row.kind == RowKind.Go) {
                Spacer(Modifier.width(12.dp))
                Chevron({ dim }, Modifier.size(width = 8.dp, height = 14.dp))
            } else if (row.kind == RowKind.Choice) {
                // The value chosen: a check at the right, where a page's chevrons stand
                Spacer(Modifier.width(12.dp))
                if (row.on) NeonGlyph(Glyph.Check, { ink }, Modifier.size(18.dp), plain = true, lines = true)
                else Spacer(Modifier.size(18.dp))
            } else if (row.value != null && row.kind != RowKind.Toggle) {
                // (the chevron's room kept, so every value ends on one right edge: round 45)
                Spacer(Modifier.width(20.dp))
            }
        }
    }
}

/**
 * The night over Home under a full sheet (Settings, a game's options): Home, blurred into light
 * under it ([homeVeil]), shows through most on the left and at the edges, and is deepest under the
 * list's words. A deep blue night, never grey, and nothing white laid over it. [a] is the rise.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.sheetNight(a: Float) {
    val more = if (OsAccess.contrast) 0.2f else 0f
    drawRect(
        Brush.horizontalGradient(
            0f to Sea.copy(alpha = a * (0.3f + more)),
            0.4f to Sea.copy(alpha = a * (0.4f + more)),
            0.58f to Sea.copy(alpha = a * (0.6f + more)),
            0.94f to Sea.copy(alpha = a * (0.64f + more)),
            1f to Sea.copy(alpha = a * (0.5f + more))
        )
    )
}

/** A full sheet's way in, 0..1: its night first ([sheetNight]), its words after ([sheetWords]). */
@Composable
internal fun rememberSheetRise(): androidx.compose.runtime.State<Float> {
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(240, easing = FastOutSlowInEasing)) }
    return rise.asState()
}

/**
 * A full sheet's words come once Home's own have gone into the light under them: both were read at
 * once for a moment, the clock and the tabs through the sheet's title (whole-OS round 62).
 */
internal fun Modifier.sheetWords(rise: androidx.compose.runtime.State<Float>): Modifier = graphicsLayer {
    val a = rise.value
    alpha = ((a - 0.3f) / 0.7f).coerceIn(0f, 1f)
    if (!OsAccess.still) translationY = (1f - a) * 18.dp.toPx()
}

/** The ">" at the end of a row that opens something. */
@Composable
private fun Chevron(color: () -> Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = 2.dp.toPx()
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w, w)
            lineTo(size.width - w, size.height / 2f)
            lineTo(w, size.height - w)
        }
        drawPath(path, color(), style = Stroke(w, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/** The left half: a large glass tile with the row's picture, and what the row does under it. */
@Composable
internal fun Showcase(what: Pair<Glyph, String>, face: HomeProfile? = null) {
    Crossfade(targetState = Triple(what.first, what.second, face), animationSpec = tween(if (OsAccess.still) 160 else 260), label = "OsSetShowcase") { (glyph, line, person) ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(220.dp).drawBehind {
                    // (a face stands on its own: round t1 found a circle in a rounded square, a double frame)
                    if (person != null) {
                        drawCircle(
                            Brush.radialGradient(0f to Color.Black.copy(alpha = 0.4f), 0.7f to Color.Black.copy(alpha = 0.18f), 1f to Color.Transparent,
                                center = center.copy(y = center.y + 10.dp.toPx()), radius = size.minDimension * 0.52f),
                            radius = size.minDimension * 0.52f, center = center.copy(y = center.y + 10.dp.toPx())
                        )
                        return@drawBehind
                    }
                    val r = androidx.compose.ui.geometry.CornerRadius(44.dp.toPx())
                    // Clear glass: a little deeper than what is behind it, a sheen along its top
                    // and a rim that catches the light above, no milky fill
                    drawRoundRect(Brush.verticalGradient(listOf(Night.copy(alpha = 0.34f), Night.copy(alpha = 0.18f))), cornerRadius = r)
                    drawRoundRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.1f), 0.42f to Color.Transparent), cornerRadius = r)
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0.06f))),
                        cornerRadius = r, style = Stroke(1.2.dp.toPx())
                    )
                },
                contentAlignment = Alignment.Center
            ) {
                if (person != null) {
                    // A profile: its face large in the glass, as Who's watching? shows it
                    ProfileFace(
                        person,
                        Modifier.size(190.dp).border(1.5.dp, Color.White.copy(alpha = 0.3f), androidx.compose.foundation.shape.CircleShape),
                        letterSize = 80.sp
                    )
                } else {
                    // (lines, as the list's marks: round 32 found a filled monitor among outline pictures)
                    NeonGlyph(glyph, Color.White.copy(alpha = 0.92f), Modifier.size(110.dp), plain = true, lines = true)
                }
            }
            Spacer(Modifier.height(26.dp))
            BasicText(
                line.noWidow(),
                style = TextStyle(
                    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp,
                    color = if (OsAccess.contrast) Color.White.copy(alpha = 0.9f) else Faint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ),
                // (room for three lines whatever this one takes, so the picture above never moves:
                // round 34 saw it jump 13 px between a one-line note and a two-line one)
                modifier = Modifier.width(320.dp).heightIn(min = 64.dp)
            )
        }
    }
}

/** Up at the room's TV: what [s] is about on its screen, that picture's own light on the room round it. */
@Composable
private fun OnRoomTv(s: Shown, sitting: HomeProfile?) {
    val worn = rememberRoomLight(sitting)
    val light = when {
        s.face != null -> faceLight(s.face)
        s.tint != null -> Color(0xFFB9A4FF)
        s.card?.first == "Wake" -> Color(0xFF3EF0FF)
        s.cat != null -> CatLight
        s.voice != null -> com.lumera.app.assist.lightOf(s.voice)
        else -> worn
    }
    // (the one on the cushion wears the coat in focus too, until the list is left)
    val coat = s.cat
    DisposableEffect(coat) {
        OsCat.trying = coat
        onDispose { OsCat.trying = null }
    }
    RoomFront(light, Triple(s.near, s.size, s.cat ?: s.voice)) {
        AnimatedContent(
            targetState = s,
            contentKey = { Triple(it.near, it.cat, it.voice) },
            transitionSpec = { fadeIn(tween(if (OsAccess.still) 100 else 150)) togetherWith fadeOut(tween(if (OsAccess.still) 100 else 150)) using null },
            label = "OnRoomTv"
        ) { t ->
            Box(Modifier.fillMaxSize()) {
                when {
                    // (a value that is one of the picker's cards: its picture, round t2)
                    t.card != null -> PickPicture(t.card.first, t.card.second, t.card.third)
                    t.easy != null -> EasyOnTv(sitting ?: HomeProfiles.get(LocalContext.current).active(), t.easy, t.size, t.easyAs)
                    // (a text size: words at that size, round t2: "As the box is drawn" said nothing)
                    t.size != null -> SizePicture(t.size)
                    // (a colour filter: colours as it draws them apart)
                    t.tint != null -> TintPicture(t.tint)
                    // (a version of the OS: Home as it looked then, the ones before it behind)
                    t.version != null -> HomesInDepth(t.version)
                    t.face != null -> PersonOnTv(t.face)
                    t.cat != null -> CatOnTv(t.cat, OsCat.name)
                    t.voice != null -> com.lumera.app.assist.VoiceInPerson(t.voice)
                    t.pc -> PcOnTv()
                }
            }
        }
    }
}

/** The light a person's own colour throws (their face's, as Who's watching? draws it). */
@Composable
internal fun faceLight(person: HomeProfile): Color {
    val list by HomeProfiles.get(LocalContext.current).profiles.collectAsState()
    return faceColours(list.indexOfFirst { it.id == person.id }.coerceAtLeast(0)).first
}

/** A person on the room's TV: their face over their own Home's wallpaper, their name under it . */
@Composable
internal fun PersonOnTv(person: HomeProfile) {
    val context = LocalContext.current
    val key = remember(person) { roomWallpaper(person) }
    val wallpaper by androidx.compose.runtime.produceState(roomPicture(null, key), key) {
        value = roomPicture(null, key) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { roomPicture(context.applicationContext, key) }
    }
    val light = faceLight(person)
    Box(Modifier.fillMaxSize().background(Color(0xFF0B1B4A)), contentAlignment = Alignment.Center) {
        wallpaper?.let { androidx.compose.foundation.Image(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        // (their colour over the picture, deep at the edges, so the face stands out of its own light)
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Sea.copy(alpha = 0.46f))
            val c = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.42f)
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.75f), light.copy(alpha = 0f)), center = c, radius = size.height * 0.66f), radius = size.height * 0.66f, center = c)
        })
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 6.dp)) {
            ProfileFace(person, Modifier.size(92.dp).border(2.dp, Color.White.copy(alpha = 0.92f), androidx.compose.foundation.shape.CircleShape), letterSize = 40.sp)
            Spacer(Modifier.height(9.dp))
            BasicText(
                person.name.ifBlank { " " },
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 21.sp, color = Color.White, shadow = androidx.compose.ui.graphics.Shadow(Color(0x99020820), blurRadius = 10f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    }
}

/** Words on the room's TV as they are typed (the box's name, a look's, a setting to find), under the [mark] of what they name. */
@Composable
internal fun WordsOnTv(mark: Glyph, words: String) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14307F), Color(0xFF081240)))), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            NeonGlyph(mark, Color.White.copy(alpha = 0.92f), Modifier.size(if (words.isBlank()) 64.dp else 40.dp), plain = true, lines = true)
            if (words.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                BasicText(
                    words.trimEnd().let { if (it.length > 20) "\u2026" + it.takeLast(19) else it }, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 25.sp, color = Color.White),
                    maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }
    }
}

/** A text size: the same words as the box writes them, growing to that size as the focus lands on it. */
@Composable
private fun SizePicture(scale: Float) {
    val grown by animateFloatAsState(scale, if (OsAccess.still) androidx.compose.animation.core.snap() else androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 260f), label = "TextGrows")
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14307F), Color(0xFF081240)))).padding(start = 22.dp),
        verticalArrangement = Arrangement.Center
    ) {
        // (sized against the box's own scale, so each value shows as it will read)
        val now = androidx.compose.ui.platform.LocalDensity.current.fontScale
        BasicText("Aa", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = (54f * grown / now).sp, color = Color.White))
        Spacer(Modifier.height(4.dp))
        BasicText("Continue watching", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = (20f * grown / now).sp, color = Color.White), maxLines = 1)
        BasicText("Episode 4 \u00b7 32 min left", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = (15f * grown / now).sp, color = Faint), maxLines = 1)
    }
}

/**
 * A colour filter on the room's TV: the colours of the spectrum as they are drawn in its upper half,
 * and in the lower one as the filter draws them ([key] as in [OsAccess.colourFilters]). The
 * correction is worked out as Android's own is (the colours a viewer would miss moved into those
 * they see; round t3: the picture showed plain colours, nothing corrected).
 */
@Composable
private fun TintPicture(key: String) {
    val bars = remember {
        listOf(0xFFE5484D, 0xFFF5A524, 0xFFF2D94E, 0xFF3FB950, 0xFF39C6FF, 0xFF4C6FFF, 0xFFB45CFF).map { Color(it) }
    }
    // (each bar on its way to its new colour as the focus moves from filter to filter)
    val through = bars.map { androidx.compose.animation.animateColorAsState(filtered(it, key), tween(if (OsAccess.still) 100 else 260), label = "Filtered").value }
    val split by animateFloatAsState(if (key == "off") 1f else 0.5f, tween(if (OsAccess.still) 100 else 260, easing = FastOutSlowInEasing), label = "FilterSplit")
    Box(Modifier.fillMaxSize().drawBehind {
        val w = size.width / bars.size
        val at = size.height * split
        bars.forEachIndexed { i, c -> drawRect(c, androidx.compose.ui.geometry.Offset(i * w, 0f), androidx.compose.ui.geometry.Size(w + 1f, at)) }
        through.forEachIndexed { i, c -> drawRect(c, androidx.compose.ui.geometry.Offset(i * w, at), androidx.compose.ui.geometry.Size(w + 1f, size.height - at)) }
        if (split < 0.99f) drawRect(Color(0xFF04071A), androidx.compose.ui.geometry.Offset(0f, at - 1.5.dp.toPx()), androidx.compose.ui.geometry.Size(size.width, 3.dp.toPx()))
    }) {
        FilterSaid("As drawn", Modifier.align(Alignment.TopEnd))
        if (key != "off") FilterSaid("Through the filter", Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun FilterSaid(said: String, modifier: Modifier) = BasicText(
    said, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Color.White),
    modifier = modifier.padding(10.dp).background(Color(0xCC040D2A), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp)
)

/** [c] as the colour filter [key] draws it: greyscale, or the daltonizer's correction for one kind of colour blindness. */
private fun filtered(c: Color, key: String): Color {
    val r = c.red; val g = c.green; val b = c.blue
    if (key == "0") return (0.299f * r + 0.587f * g + 0.114f * b).let { Color(it, it, it) }
    if (key == "off") return c
    // into the eye's three cone responses
    val l = 17.8824f * r + 43.5161f * g + 4.11935f * b
    val m = 3.45565f * r + 27.1554f * g + 3.86714f * b
    val s = 0.0299566f * r + 0.184309f * g + 1.46709f * b
    // what a viewer missing one of them sees
    val (sl, sm, ss) = when (key) {
        "11" -> Triple(2.02344f * m - 2.52581f * s, m, s)
        "13" -> Triple(l, m, -0.395913f * l + 0.801109f * m)
        else -> Triple(l, 0.494207f * l + 1.24827f * s, s)
    }
    val vr = 0.0809444479f * sl - 0.130504409f * sm + 0.116721066f * ss
    val vg = -0.0102485335f * sl + 0.0540193266f * sm - 0.113614708f * ss
    val vb = -0.000365296938f * sl - 0.00412161469f * sm + 0.693511405f * ss
    // what is lost, moved into the colours they do see
    val er = r - vr; val eg = g - vg; val eb = b - vb
    return Color(
        r.coerceIn(0f, 1f),
        (g + 0.7f * er + eg).coerceIn(0f, 1f),
        (b + 0.7f * er + eb).coerceIn(0f, 1f)
    )
}

/** A game's own cover in [Showcase]'s place (2:3, lifted on a soft shadow), what is in focus under it. */
@Composable
internal fun CoverShowcase(cover: androidx.compose.ui.graphics.ImageBitmap, line: String) {
    // (a box of another shape, a Super Nintendo's lying wide, is shown whole at its own shape,
    // never cut to 2:3: no wider than 340 dp, no taller than 280)
    val aspect = cover.width / cover.height.toFloat()
    val cut = kotlin.math.abs(aspect - 2f / 3f) < 0.07f
    val h = if (cut) 280f else minOf(280f, 340f / aspect)
    val w = if (cut) 280f * 2f / 3f else h * aspect
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(
            cover, null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .size(width = w.dp, height = h.dp)
                .graphicsLayer {
                    shadowElevation = 28.dp.toPx()
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                    clip = true
                }
        )
        Spacer(Modifier.height(24.dp))
        ShowcaseLine(line)
    }
}

/**
 * A game with no picture of its own, on the left of its options: its drawn cover ([face], as the
 * game view's grid draws it) at the size a cover stands there, and the row's line under it
 * (round 46: a square of glass with a pad mark read as a different thing from the grid's cover).
 */
@Composable
internal fun FaceShowcase(line: String, face: @Composable (Modifier) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        face(
            Modifier
                .size(width = (280f * 2f / 3f).dp, height = 280.dp)
                .graphicsLayer {
                    shadowElevation = 28.dp.toPx()
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                    clip = true
                }
        )
        Spacer(Modifier.height(24.dp))
        ShowcaseLine(line)
    }
}

@Composable
private fun ShowcaseLine(line: String) {
    run {
        Crossfade(targetState = line, animationSpec = tween(if (OsAccess.still) 160 else 260), label = "CoverShowcase") { l ->
            BasicText(
                l.trimEnd('.').noWidow(),
                style = TextStyle(
                    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp,
                    color = if (OsAccess.contrast) Color.White.copy(alpha = 0.9f) else Faint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineBreak = androidx.compose.ui.text.style.LineBreak.Heading
                ),
                // (what a version brought can be long: never down onto the keys at the foot)
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(320.dp).heightIn(min = 64.dp)
            )
        }
    }
}

/** The interface sounds' voices, as a value list (the theme picker's Sound tab in words). */
private fun soundChoices(): List<SetChoice> = OsSounds.Voice.entries.map { v ->
    SetChoice(v.key, v.title, when (v) {
        OsSounds.Voice.Soft -> "Faint ticks as the focus moves, a small drop of water on OK"
        OsSounds.Voice.Wood -> "A marimba played gently: a small knock, one warm wooden note on OK"
        OsSounds.Voice.Warm -> "The same sounds a little lower and slower, rounder"
        OsSounds.Voice.Light -> "The same sounds a little higher and quieter"
        OsSounds.Voice.Whisper -> "Half as loud: there when the room is quiet"
        OsSounds.Voice.Off -> "No interface sounds at all"
    })
}

/** A voice chosen from that list, heard once as it is put on. */
private fun chooseSound(context: Context, key: String) {
    val v = OsSounds.Voice.of(key)
    OsSounds.choose(context, v)
    OsSounds.taste(v)
}

/** What plays when the box rests, by the theme picker's name for it. */
private fun dreamName(context: Context, profile: HomeProfile?): String =
    profile?.let { wornOn(context, it, "Screensaver") } ?: "Home’s wallpaper"

/** Where the sound plays now: a Bluetooth device by its name, else the output the equaliser goes by. */
private fun soundOut(context: Context): String = runCatching {
    val am = context.getSystemService(android.media.AudioManager::class.java) ?: return@runCatching "TV"
    val outs = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).toList()
    val bt = outs.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == 26 || it.type == 27 }
    if (bt != null) return@runCatching bt.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth"
    when (com.lumera.app.control.EqRules.output(outs.map { it.type })) {
        com.lumera.app.control.EqOutput.Receiver -> "Receiver (ARC)"
        com.lumera.app.control.EqOutput.Usb -> "USB audio"
        com.lumera.app.control.EqOutput.Line -> "Line out"
        else -> "TV"
    }
}.getOrDefault("TV")

/** The picture Home and the menus are sent at, as the Control Center's Picture page names it. */
private fun pictureName(context: Context): String = runCatching {
    val (modes, _) = HdmiModeOwner.read(context)
    val pick = DisplayPrefs.uiPick(context)
    val mode = HdmiModeOwner.uiMode(modes, pick.takeIf { it.isNotEmpty() })
    when {
        mode == null -> "Automatic"
        pick.isEmpty() -> "Automatic · ${DisplayPrefs.name(mode)}"
        else -> DisplayPrefs.name(mode)
    }
}.getOrDefault("Automatic")

/** Whether the box may write its own name (a system app, as on the box). */
private fun canNameBox(context: Context): Boolean =
    context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED

/** The box's name for phones and speakers: Android's device name, and its Bluetooth name where allowed. */
private fun nameBoxAs(context: Context, name: String) {
    val ok = runCatching { Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, name) }.getOrDefault(false)
    runCatching {
        @Suppress("DEPRECATION", "MissingPermission")
        android.bluetooth.BluetoothAdapter.getDefaultAdapter()?.setName(name)
    }
    Log.i("OsSettings", "box named $name${if (ok) "" else " (not allowed)"}")
}

private fun deviceName(context: Context): String =
    runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

private fun ipOf(context: Context): String? = runCatching {
    val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return@runCatching null
    val props = cm.getLinkProperties(cm.activeNetwork) ?: return@runCatching null
    props.linkAddresses.map(LinkAddress::getAddress).firstOrNull { it is java.net.Inet4Address }?.hostAddress
}.getOrNull()

private fun storageOf(): String = runCatching {
    val stat = StatFs(Environment.getDataDirectory().path)
    val free = stat.availableBytes / 1_000_000_000.0
    val all = stat.totalBytes / 1_000_000_000.0
    String.format(Locale.US, "%.1f GB free of %.0f GB", free, all)
}.getOrDefault("Unknown")

/** The text size Android is set to, by the names Settings' list gives them. */
private fun textSize(context: Context): String {
    val scale = runCatching { Settings.System.getFloat(context.contentResolver, Settings.System.FONT_SCALE) }.getOrNull()
        ?: context.resources.configuration.fontScale
    return when {
        scale < 0.95f -> "Small"
        scale <= 1.07f -> "Default"
        scale <= 1.22f -> "Large"
        else -> "Largest"
    }
}
