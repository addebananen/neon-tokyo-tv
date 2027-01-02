package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.MainActivity
import com.lumera.app.os.osPress
import com.lumera.app.livetv.LiveTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import com.lumera.app.os.prefsOf

/** The everyday cards a profile can have in the Today row on Neon Home. */
enum class TodayCard(val title: String) {
    Weather("Weather"),
    Hockey("Hockey"),
    Music("Now playing"),
    Lights("Lights")
}

/**
 * Which Today cards each home profile shows. In the Google TV app all of them are on until a
 * profile turns one off; on the SK3 the weather and the hockey wait until a profile adds them
 * (Adrian, 2026-12-25: not there from the start, but there to add). A card with nothing to say
 * (no lights at home, say) keeps out of the row by itself, and with none the row is gone.
 */
object HomeToday {
    private const val PREFS = "neon_home_today"
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /** What a profile shows before it has chosen. */
    internal fun defaults(box: Boolean = com.lumera.app.os.NeonOs.box): Set<TodayCard> =
        if (box) TodayCard.entries.toSet() - setOf(TodayCard.Weather, TodayCard.Hockey) else TodayCard.entries.toSet()

    fun cards(context: Context, profileId: String): Set<TodayCard> = runCatching {
        val text = context.prefsOf(PREFS).getString(profileId, null) ?: return defaults()
        val off = JSONArray(text).let { a -> (0 until a.length()).mapNotNull { i -> runCatching { TodayCard.valueOf(a.getString(i)) }.getOrNull() } }
        TodayCard.entries.toSet() - off.toSet()
    }.getOrDefault(defaults())

    /** The cards [profileId] chose itself, or null when it never has (Home's board starts from them: [HomeBoard]). */
    internal fun chosen(context: Context, profileId: String): Set<TodayCard>? =
        if (context.prefsOf(PREFS).getString(profileId, null) == null) null else cards(context, profileId)

    /** Back to what a new profile shows ([defaults]). */
    fun reset(context: Context, profileId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(profileId).apply()
        _version.update { it + 1 }
    }

    fun set(context: Context, profileId: String, cards: Set<TodayCard>) {
        val off = TodayCard.entries.filter { it !in cards }.map { it.name }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(profileId, JSONArray(off).toString()).apply()
        _version.update { it + 1 }
    }

    fun changed() = _version.update { it + 1 }

    /** Neon Tokyo OS: the [TodayExtra] cards of the kind a person adds that [profileId] has added, by key. */
    fun added(context: Context, profileId: String): Set<String> =
        context.prefsOf(PREFS).getStringSet("added:$profileId", null)?.toSet().orEmpty()

    fun setAdded(context: Context, profileId: String, keys: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("added:$profileId", keys.toSet()).apply()
        _version.update { it + 1 }
    }

    /** Made-up weather, game, song and lights, for the emulator test and its screenshots. */
    var demo by androidx.compose.runtime.mutableStateOf(false)
}

/** What the demo row shows: the same every run, so the test can look for it. */
internal object TodayDemo {
    private const val H = 3_600_000L
    fun forecast(now: Long): Forecast {
        val hour = now - now % H
        val kinds = listOf(WeatherKind.Snow, WeatherKind.Snow, WeatherKind.Clouds, WeatherKind.Clouds, WeatherKind.Clear, WeatherKind.Clear)
        return Forecast(
            now = Weather(-3, WeatherKind.Snow, true, "Luleå", now),
            feels = -8, wind = 4,
            hours = (1..14).map { i -> WeatherHour(hour + i * H, -3 - i / 3, kinds[i % kinds.size], i < 3, if (i < 3) 70 else 10) },
            days = (0..6).map { d -> WeatherDay(now + d * 24 * H, -1 - d % 3, -7 - d % 4, kinds[(d + 1) % kinds.size], if (d % 3 == 0) 60 else 10) },
            sunrise = hour + 2 * H, sunset = hour + 5 * H
        )
    }
    private val lhf = HockeyTeam("LHF", "Luleå", "Luleå Hockey", "https://sportality.cdn.s8y.se/team-logos/lhf1_lhf.svg")
    private val fbk = HockeyTeam("FBK", "Färjestad", "Färjestad BK", null)
    private val fhc = HockeyTeam("FHC", "Frölunda", "Frölunda HC", null)
    private val saik = HockeyTeam("SAIK", "Skellefteå", "Skellefteå AIK", null)
    fun games(now: Long): List<HockeyGame> = listOf(
        HockeyGame("d1", now - 72 * H, "post-game", saik, lhf, 2, 3, true, false, "Skellefteå Kraft Arena", 14),
        HockeyGame("d2", now - 40 * 60_000L, "live", lhf, fbk, 2, 1, false, false, "Coop Norrbotten Arena", 15),
        HockeyGame("d3", now + 48 * H, "pre-game", fhc, lhf, null, null, false, false, "Scandinavium", 16),
        HockeyGame("d4", now + 96 * H, "pre-game", lhf, saik, null, null, false, false, "Coop Norrbotten Arena", 17)
    )
    fun track(): Track = Track(
        "Night Drive", "Neon Tokyo", HomeCatalog.Spotify.packages.first(), true,
        album = "City Lights", duration = 240_000L, position = 80_000L, positionAt = SystemClock.elapsedRealtime()
    )
    val lights = listOf(
        HomeLight(LightHub.Hue, "1", "Living room", true, 0.8f, 0xFFFFB46B.toInt(), colorful = true, room = true),
        HomeLight(LightHub.Hue, "2", "Kitchen", false, 1f, null, room = true),
        HomeLight(LightHub.Hue, "3", "Bedroom", true, 0.4f, 0xFFFF2E9A.toInt(), colorful = true, room = true)
    )
}

// Neon Tokyo OS: a little lower cards, clear of the screen's edge, on the same grid as the tiles
private val TodayHeight get() = if (com.lumera.app.os.NeonOs.active) 84.dp else 92.dp
private val os get() = com.lumera.app.os.NeonOs.active
// Room at the row's start for a focused card's growth and glow
private val TodayRoom = 24.dp

/** Neon Tokyo OS: the gap between Today's cards, the tiles' own over them (GlassGap). */
private val TodayGap = 15.dp
private val LiveRed = Color(0xFFFF3B4E)
internal val LuleaRed = Color(0xFFE5243B)

internal fun weatherColor(kind: WeatherKind, day: Boolean): Color = when (kind) {
    WeatherKind.Clear -> if (day) Color(0xFFFFC857) else Color(0xFF9AA8FF)
    WeatherKind.Clouds -> Color(0xFFB8C6E6)
    WeatherKind.Fog -> Color(0xFFC9CED6)
    WeatherKind.Drizzle, WeatherKind.Rain -> Color(0xFF5EC8FF)
    WeatherKind.Snow -> Color(0xFFDDF1FF)
    WeatherKind.Storm -> Color(0xFFB48CFF)
}

internal fun appColor(pkg: String?, fallback: Color): Color = when (pkg) {
    in HomeCatalog.Spotify.packages -> HomeCatalog.Spotify.color
    in HomeCatalog.YtMusic.packages -> HomeCatalog.YtMusic.color
    in HomeCatalog.YouTube.packages -> HomeCatalog.YouTube.color
    else -> fallback
}

private fun appName(context: Context, pkg: String?): String? = when (pkg) {
    null -> null
    in HomeCatalog.Spotify.packages -> "Spotify"
    in HomeCatalog.YtMusic.packages -> "YT Music"
    in HomeCatalog.YouTube.packages -> "YouTube"
    // asked of the package manager once per app: the music card recomposes as the track moves
    else -> appNames[pkg] ?: runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }
        .getOrNull()?.also { appNames[pkg] = it }
}

private val appNames = java.util.concurrent.ConcurrentHashMap<String, String>()

private fun clock(context: Context, time: Long): String =
    if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.osClock(context, time) else java.text.SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", java.util.Locale.getDefault()).format(time)

// ---- What the cards read, kept fresh while Home shows ----

/** A clock that ticks each minute, for "Tonight 19:00" and the like to roll over. */
@Composable
internal fun rememberMinute(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - now % 60_000L)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
internal fun rememberForecast(on: Boolean): Forecast? {
    val context = LocalContext.current
    var forecast by remember { mutableStateOf(HomeWeather.keptForecast(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val version by HomeToday.version.collectAsState()
    LaunchedEffect(on, lifecycle, version) {
        if (!on) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var retry = 15_000L
            while (true) {
                val got = HomeWeather.forecast(context)
                got?.let { forecast = it }
                // Neon Tokyo OS: a fetch that failed (the box just woke and its Wi-Fi is not up yet)
                // is tried again soon, a little later each time, not half an hour on
                val fresh = got != null && HomeWeather.fresh(got)
                if (com.lumera.app.os.NeonOs.active && !fresh) {
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(HomeWeather.FRESH_MS)
                } else {
                    retry = 15_000L
                    delay(HomeWeather.FRESH_MS)
                }
            }
        }
    }
    return forecast
}

internal class HockeyState(val games: List<HockeyGame>, val team: String)

@Composable
internal fun rememberHockey(on: Boolean): HockeyState? {
    val context = LocalContext.current
    var state by remember { mutableStateOf(HomeHockey.kept(context)?.let { HockeyState(it.first, HomeHockey.team(context)) }) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val version by HomeToday.version.collectAsState()
    LaunchedEffect(on, lifecycle, version) {
        if (!on) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var retry = 15_000L
            while (true) {
                val team = HomeHockey.team(context)
                val games = HomeHockey.games(context)
                if (games != null) {
                    state = HockeyState(games, team)
                    // OS: every crest of the season is fetched ahead, so a card that turns to the
                    // final score never shows the letters in its place (critic round 17)
                    if (com.lumera.app.os.NeonOs.active) warmCrests(context, games)
                }
                val now = System.currentTimeMillis()
                val hot = games?.any { it.live(now) || (it.coming && it.start - now in 0..15 * 60_000L) } == true
                // Each minute while a game is on for a fresh score, else now and then
                // (Neon Tokyo OS: a fetch that failed is tried again soon, as the forecast's is: at
                // boot Home is up before the network)
                if (com.lumera.app.os.NeonOs.active && !hot && HomeHockey.stale(context)) {
                    delay(retry)
                    retry = (retry * 2).coerceAtMost(15 * 60_000L)
                } else {
                    retry = 15_000L
                    delay(if (hot) HomeHockey.LIVE_FRESH_MS else 15 * 60_000L)
                }
            }
        }
    }
    return state
}

@Composable
internal fun rememberMusic(on: Boolean): Pair<NowPlaying, Track?> {
    val context = LocalContext.current
    val now = remember { NowPlaying(context.applicationContext) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(on, lifecycle) {
        if (!on) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                // The switch can be flipped while Home is away; look again on each return
                while (true) {
                    now.start()
                    delay(30_000L)
                }
            } finally {
                now.stop()
            }
        }
    }
    val track by now.track.collectAsState()
    return now to track
}

internal data class LightsState(val lights: List<HomeLight>, val linked: Boolean, val bridge: String?)

@Composable
internal fun rememberLights(on: Boolean, bump: Int): LightsState {
    val context = LocalContext.current
    var state by remember { mutableStateOf(LightsState(emptyList(), (HomeLights.ready || !com.lumera.app.os.NeonOs.active) && HomeLights.linked(context), null)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val version by HomeLights.version.collectAsState()
    LaunchedEffect(on, lifecycle, version, bump) {
        if (!on) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!withContext(Dispatchers.IO) { HomeLights.linked(context) }) {
                // No hub yet: a Hue bridge on the network is offered once a session
                // (Neon Tokyo OS: a look that found none is not made again for an hour: six
                // seconds of network search and a call out at every return to Home before)
                val os = com.lumera.app.os.NeonOs.active
                val now = android.os.SystemClock.elapsedRealtime()
                val lookedLately = os && TodayCache.noBridgeAt > 0L && now - TodayCache.noBridgeAt < 60 * 60_000L
                var found = TodayCache.bridge
                // (with no network yet there is nothing to look on: a box that came up before its
                // router looked in vain and offered no bridge for the hour after)
                while (os && found == null && !lookedLately && !com.lumera.app.data.Online.connected(context)) delay(10_000L)
                if (found == null && !lookedLately) {
                    found = HomeLights.findHueBridge(context)
                    if (found != null) TodayCache.bridge = found
                    else if (os) TodayCache.noBridgeAt = android.os.SystemClock.elapsedRealtime()
                }
                state = LightsState(emptyList(), false, found)
                return@repeatOnLifecycle
            }
            while (true) {
                val all = HomeLights.all(context)
                TodayCache.allLights = all
                state = LightsState(HomeLights.forRow(context, all), true, null)
                // Someone may switch a lamp by the wall: look again now and then
                delay(15_000L)
            }
        }
    }
    return state
}

/** What outlives one visit to Home: the bridge found on the network and the lights last read. */
internal object TodayCache {
    @Volatile var bridge: String? = null
    /** Neon Tokyo OS: when the last look for a Hue bridge found none (elapsedRealtime, 0 never). */
    @Volatile var noBridgeAt = 0L
    @Volatile var allLights: List<HomeLight> = emptyList()
    /** Whether the TV lets Neon Tokyo see what plays, and whether Spotify is on it, as last asked. */
    @Volatile var listening: Boolean? = null
    @Volatile var spotify: Boolean? = null
    /** Neon Tokyo OS: the cards the row last showed, so one just added waits for its answer in its place. */
    @Volatile var seenCards: Set<TodayCard>? = null
    /** Neon Tokyo OS: the row has waited for its cards once since Home started. */
    @Volatile var settled = false
}

private sealed class TodayPanel {
    data object Weather : TodayPanel()
    data object Hockey : TodayPanel()
    data object Music : TodayPanel()
    data object Listen : TodayPanel()
    data class Light(val key: String) : TodayPanel()
    data class HuePair(val ip: String) : TodayPanel()
    data object Sky : TodayPanel()
}

// ---- The row ----

/**
 * Neon Tokyo OS: cards other parts of the OS put first in the Today row, set from those parts' own
 * code on the main thread: one that comes by itself while its part is in use (the bass & guitar
 * mode, com.lumera.app.jam), or one a person adds to the row ([Card.byChoice]), off until they have.
 * A card is its own: focus, glow and OK; the row gives it its width and the row's height.
 */
internal object TodayExtra {
    /** [title] names one of [byChoice] on the page where Today's cards are chosen. */
    data class Card(
        val key: String,
        val title: String,
        val width: Dp = 236.dp,
        val byChoice: Boolean = false,
        val content: @Composable (Modifier) -> Unit
    )

    var cards by mutableStateOf<List<Card>>(emptyList())
        private set

    /** Puts [card] in the row, or in the place of the one with its key. */
    fun put(card: Card, /** News goes before what was there. */ first: Boolean = false) {
        val at = cards.indexOfFirst { it.key == card.key }
        if (at >= 0 && cards[at] == card) return
        cards = if (at < 0) (if (first) listOf(card) + cards else cards + card) else cards.toMutableList().also { it[at] = card }
    }

    fun remove(key: String) {
        if (cards.any { it.key == key }) cards = cards.filter { it.key != key }
    }

    /** The cards that show, with the ones a person [added]. */
    fun shown(cards: List<Card>, added: Set<String>): List<Card> = cards.filter { !it.byChoice || it.key in added }
}

/**
 * Today: the weather, the followed team's next game, what plays, and the home's lights, as cards
 * in a row under the apps. Each card is quiet until it has something to say, and only the card
 * in focus moves.
 */
@Composable
internal fun TodayRow(
    profileId: String,
    shape: RoundedCornerShape,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    sea: Boolean = false
) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val version by HomeToday.version.collectAsState()
    val cards = remember(version, profileId) { HomeToday.cards(context, profileId) }
    val added = remember(version, profileId) { if (os) HomeToday.added(context, profileId) else emptySet() }
    val extras = if (os) TodayExtra.shown(TodayExtra.cards, added) else emptyList()
    if (cards.isEmpty() && extras.isEmpty()) return
    var panel by remember { mutableStateOf<TodayPanel?>(null) }
    // A closed panel gives the focus back to the card that opened it, or it would land nowhere
    val requesters = remember { HashMap<String, FocusRequester>() }
    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }
    var opener by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(panel) {
        if (panel != null) return@LaunchedEffect
        val back = opener ?: return@LaunchedEffect
        opener = null
        if (com.lumera.app.os.NeonOs.active && HomeSheets.walked) return@LaunchedEffect
        withFrameNanos { }
        runCatching { requesters[back]?.requestFocus() }
    }
    fun open(key: String, next: TodayPanel) {
        opener = key
        HomeSheets.walked = false
        panel = next
    }
    var lightsBump by remember { mutableStateOf(0) }
    val minute = rememberMinute()
    val demo = HomeToday.demo
    val demoNow = remember(demo) { System.currentTimeMillis() }
    val forecast = if (demo) remember(demoNow) { TodayDemo.forecast(demoNow) } else rememberForecast(TodayCard.Weather in cards)
    val hockey = if (demo) remember(demoNow) { HockeyState(TodayDemo.games(demoNow), HomeHockey.DEFAULT_TEAM) } else rememberHockey(TodayCard.Hockey in cards)
    val (player, realTrack) = rememberMusic(TodayCard.Music in cards && !demo)
    val track = if (demo) remember(demoNow) { TodayDemo.track() } else realTrack
    val lights = if (demo) remember { LightsState(TodayDemo.lights, true, null) } else rememberLights(TodayCard.Lights in cards, lightsBump)
    // Lights changed here show at once, before the hub answers
    val switched = remember { mutableStateOf(mapOf<String, HomeLight>()) }
    LaunchedEffect(lights) { switched.value = emptyMap() }
    val scope = rememberCoroutineScope()
    val lamps = if (!com.lumera.app.os.NeonOs.active || demo) null else remember(scope) {
        LampsAtOnce(scope, context) { light ->
            com.lumera.app.os.OsNote.say(context, "${light.name} didn't answer")
        }
    }
    if (lamps != null) LaunchedEffect(lights) { lamps.told(lights.lights) }
    // Both are questions to the system, asked off the main thread: the row comes on as Home's tab
    // slides in, and the answers from the last visit stand in until the new ones come
    // The very first time they are asked here, at once (about a millisecond), so the music card
    // never shows and then goes
    val musicAllowed = demo || produceState(TodayCache.listening ?: NowPlaying.allowed(context).also { TodayCache.listening = it }, track, minute) {
        value = withContext(Dispatchers.IO) { NowPlaying.allowed(context) }.also { TodayCache.listening = it }
    }.value
    val spotify = produceState(TodayCache.spotify ?: HomeApps.isInstalled(context, HomeCatalog.Spotify).also { TodayCache.spotify = it }) {
        value = withContext(Dispatchers.IO) { HomeApps.isInstalled(context, HomeCatalog.Spotify) }.also { TodayCache.spotify = it }
    }.value

    // Three passes over the season: once a minute or when the games change, not on every recomposition
    val hockeyNow = remember(hockey, minute) { hockey?.let { HomeHockey.pick(it.games, it.team, System.currentTimeMillis()) } }
    val showWeather = TodayCard.Weather in cards && forecast != null
    val showHockey = TodayCard.Hockey in cards && hockeyNow != null
    // Neon Tokyo OS: no music card, as the music shelf above already shows what plays
    val showMusic = !os && TodayCard.Music in cards && (track != null || spotify || !musicAllowed)
    val showLights = TodayCard.Lights in cards && (lights.lights.isNotEmpty() || lights.bridge != null)
    // Neon Tokyo OS: for the first few seconds a card still on its way keeps its place as a faint
    // pane, so the row never reflows from one card to two to three as the answers come in
    var waiting by remember { mutableStateOf(os && !TodayCache.settled) }
    // (and again for a card just added in Settings, or by the CI: h7 saw the row lay itself out
    // three times as the weather, the game and the sky came one by one after the start's wait)
    LaunchedEffect(cards) {
        val seen = TodayCache.seenCards ?: cards
        val added = cards.any { it !in seen }
        TodayCache.seenCards = cards
        if (!waiting && !(os && added)) return@LaunchedEffect
        waiting = true
        delay(if (added) 8_000 else 4_000)
        waiting = false
        TodayCache.settled = true
    }
    val holdWeather = waiting && !showLights && !showWeather && TodayCard.Weather in cards
    val holdHockey = waiting && !showLights && !showHockey && TodayCard.Hockey in cards
    // Neon Tokyo OS: the day's sky beside the weather (sunrise, sunset, the light the sea is in and
    // the next one), worked out on the box itself; it takes the rest of the row up to the tiles' edge
    // (only once the sun's place is the weather's town: before, it gave another town's sunset,
    // then jumped, round 20)
    val showSky = os && TodayCard.Weather in cards && DeepBlueTide.changes.intValue >= 0 && DeepBlueTide.placeKnown
    // Neon Tokyo OS: a mode in use puts its own card first (TodayExtra: the bass & guitar mode)
    val extra = extras.isNotEmpty()
    val sky = if (showSky) remember(minute, sea, DeepBlueTide.changes.intValue) { OsSky.today(System.currentTimeMillis(), sea) } else null
    // (the sky card keeps its place too while the sun's town is still being found: critic h1 saw
    // the row grow from two cards to three)
    val holdSky = waiting && sky == null && os && TodayCard.Weather in cards && !showLights
    val screenWide = LocalConfiguration.current.screenWidthDp
    // Neon Tokyo OS: the weather, the game and the sky as three equal columns of the tiles' own
    // 12-column grid, the tiles' gap between them, so the row's edges stand on the tiles' lines
    // (critic h6: Today's columns sat on no line of the tiles above)
    val grid = os && !showLights && !extra && (showWeather || holdWeather) && (showHockey || holdHockey) && (sky != null || holdSky)
    val third = ((screenWide - 2 * Side.value - 2 * TodayGap.value) / 3f).dp
    val skyWidth = if (grid) third else if (showLights) 236.dp else {
        val taken = (if (showWeather || holdWeather) 251 else 0) + (if (showHockey || holdHockey) 251 else 0) +
            extras.sumOf { it.width.value.toInt() + 15 }
        // (to the tiles' edge however many cards stand before it: capped, it left the row's end
        // empty when the weather was missing, round 18)
        (screenWide - 2 * Side.value.toInt() - taken).dp.coerceAtLeast(236.dp)
    }
    if (!showWeather && !showHockey && !showMusic && !showLights && !holdWeather && !holdHockey && !holdSky && !extra) return

    // Neon Tokyo OS: small cards of their own size, as tvOS keeps its glanceable bits quiet
    val fill = 1f
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        RowTitle("Today")
        // A scrolling row clips at its own edges: it reaches out past the row's start, with the
        // same room inside, so a focused card grows and glows without a cut along its side
        Row(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val out = TodayRoom.roundToPx()
                    val wide = if (constraints.hasBoundedWidth) constraints.maxWidth + out else constraints.maxWidth
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = wide))
                    layout((placeable.width - out).coerceAtLeast(0), placeable.height) { placeable.place(-out, 0) }
                }
                .horizontalScroll(rememberScrollState())
                .padding(start = TodayRoom, end = Side),
            horizontalArrangement = Arrangement.spacedBy(if (os) TodayGap else Gap)
        ) {
            extras.forEach { card -> key("extra:${card.key}") { card.content(Modifier.width(card.width).height(TodayHeight)) } }
            if (holdWeather) key("weather") { TodayHold(if (grid) third else (if (os) 236.dp else 222.dp) * fill, shape) }
            if (showWeather && forecast != null) key("weather") {
                val color = weatherColor(forecast.now.kind, forecast.now.day)
                NeonTile(
                    width = if (grid) third else if (os) 236.dp * fill else 236.dp, height = TodayHeight, shape = shape, color = color,
                    onClick = { open("weather", TodayPanel.Weather) },
                    focusRequester = requester("weather"),
                    onFocus = { onFocusColor(null, "Weather", color) },
                    onFocusRect = { onSpot(Spot(it, color)) }
                ) { focused -> WeatherCard(forecast, color, focused, minute) }
            }
            if (holdHockey) key("hockey") { TodayHold(if (grid) third else (if (os) 236.dp else 266.dp * fill), shape) }
            if (showHockey && hockeyNow != null) key("hockey") {
                val color = if (hockeyNow.team == HomeHockey.DEFAULT_TEAM) LuleaRed else look.accent
                NeonTile(
                    width = if (grid) third else if (os) 236.dp else 284.dp, height = TodayHeight, shape = shape, color = color,
                    onClick = { open("hockey", TodayPanel.Hockey) },
                    focusRequester = requester("hockey"),
                    onFocus = { onFocusColor(null, hockeyNow.game.side(hockeyNow.team).long, color) },
                    onFocusRect = { onSpot(Spot(it, color)) }
                ) { focused -> HockeyCard(hockeyNow, color, focused, minute) }
            }
            if (holdSky) key("sky") { TodayHold(skyWidth, shape) }
            if (sky != null) key("sky") {
                val color = OsSky.colour(sky.look)
                NeonTile(
                    width = skyWidth, height = TodayHeight, shape = shape, color = color,
                    onClick = { open("sky", TodayPanel.Sky) },
                    focusRequester = requester("sky"),
                    onFocus = { onFocusColor(null, OsSky.name(sky.look), color) },
                    onFocusRect = { onSpot(Spot(it, color)) }
                ) { focused -> SkyCard(sky, color, focused, wide = skyWidth > 430.dp, roomy = skyWidth >= 320.dp, narrow = skyWidth < 300.dp) }
            }
            if (showMusic) key("music") {
                val color = appColor(track?.packageName, look.accent)
                NeonTile(
                    width = if (os) 231.dp * fill else 252.dp, height = TodayHeight, shape = shape, color = color,
                    onClick = {
                        when {
                            !musicAllowed -> open("music", TodayPanel.Listen)
                            track != null -> player.toggle()
                            else -> HomeApps.open(context, HomeCatalog.Spotify)
                        }
                    },
                    onLongClick = { if (track != null) open("music", TodayPanel.Music) else if (!musicAllowed) open("music", TodayPanel.Listen) },
                    focusRequester = requester("music"),
                    onFocus = { onFocusColor(track?.packageName, track?.title ?: "Now playing", color) },
                    onFocusRect = { onSpot(Spot(it, color)) }
                ) { focused -> MusicCard(context, track, musicAllowed, color, focused) }
            }
            if (showLights) {
                if (lights.lights.isEmpty() && lights.bridge != null) key("hue") {
                    val color = Color(0xFFFFC07A)
                    NeonTile(
                        width = 196.dp, height = TodayHeight, shape = shape, color = color,
                        onClick = { open("hue", TodayPanel.HuePair(lights.bridge)) },
                        focusRequester = requester("hue"),
                        onFocus = { onFocusColor(null, "Lights", color) },
                        onFocusRect = { onSpot(Spot(it, color)) }
                    ) { focused -> HueFoundCard(color, focused) }
                }
                lights.lights.forEach { base ->
                    key(base.key) {
                        val light = lamps?.shown(base) ?: switched.value[base.key] ?: base
                        val color = lightColor(light)
                        NeonTile(
                            width = 140.dp, height = TodayHeight, shape = shape, color = color,
                            onClick = {
                                if (!light.reachable) return@NeonTile
                                // (turned round from what it shows now, a second press in the same frame too)
                                if (lamps != null) {
                                    val now = lamps.shown(base)
                                    lamps.ask(base, now.copy(on = !now.on), on = !now.on)
                                    return@NeonTile
                                }
                                val next = light.copy(on = !light.on)
                                switched.value = switched.value + (light.key to next)
                                if (!demo) scope.launch { HomeLights.set(context, light, on = next.on) }
                            },
                            onLongClick = { if (light.reachable) open(light.key, TodayPanel.Light(light.key)) },
                            focusRequester = requester(light.key),
                            onFocus = { onFocusColor(null, light.name, color) },
                            onFocusRect = { onSpot(Spot(it, color)) }
                        ) { focused -> LightCard(light, color, focused) }
                    }
                }
            }
        }
    }

    when (val open = panel) {
        TodayPanel.Weather -> forecast?.let { WeatherPanel(it, onDismiss = { panel = null }) }
        TodayPanel.Hockey -> hockey?.let {
            if (com.lumera.app.os.NeonOs.box) SeasonPage(it.games, it.team, remember { HomeProfiles.get(context).active().id }, onClose = { panel = null }, watch = ::watchGame)
            else HockeyPanel(it.games, it.team, onDismiss = { panel = null })
        }
        TodayPanel.Music -> MusicPanel(player, track, onDismiss = { panel = null })
        TodayPanel.Listen -> ListenPanel(onDismiss = { panel = null })
        is TodayPanel.Light -> {
            val light = lamps?.shown(open.key) ?: switched.value[open.key] ?: TodayCache.allLights.firstOrNull { it.key == open.key } ?: lights.lights.firstOrNull { it.key == open.key }
            if (light != null) LightPanel(
                light, demo, onChange = { next -> switched.value = switched.value + (next.key to next) },
                ask = lamps?.let { l -> { next: HomeLight, on: Boolean?, brightness: Float?, tone: LightTone? -> l.ask(light, next, on, brightness, tone) } },
                onDismiss = { panel = null }
            )
        }
        is TodayPanel.HuePair -> HuePairPanel(open.ip, onDone = { panel = null; lightsBump++ })
        TodayPanel.Sky -> sky?.let { if (com.lumera.app.os.NeonOs.box) SkyPage(it.sea, onClose = { panel = null }) else SkyPanel(it, onDismiss = { panel = null }) }
        null -> Unit
    }
}

private fun lightColor(light: HomeLight): Color = when {
    !light.reachable || !light.on -> Color(0xFF8C8FA3)
    light.color != null -> Color(light.color)
    else -> Color(0xFFFFC07A)
}

// ---- Words ----

@Composable
private fun Words(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    color: Color? = null,
    bold: Boolean = false,
    glow: Color? = null,
    end: Boolean = false
) {
    val look = LocalHomeLook.current
    // Neon Tokyo OS, Increase contrast: the quieter lines come most of the way up to full
    val shown = if (com.lumera.app.os.OsAccess.contrast && alpha < 1f) alpha + (1f - alpha) * 0.7f else alpha
    BasicText(
        text = osDots(text),
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = look.font,
            fontWeight = if (bold) FontWeight.SemiBold else look.weight,
            fontSize = size,
            textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Unspecified,
            color = (color ?: look.text).copy(alpha = shown),
            shadow = when {
                glow != null && look.glowingText -> Shadow(glow.copy(alpha = 0.7f), blurRadius = 14f)
                look.shade != null -> Shadow(look.shade, blurRadius = 8f)
                else -> null
            }
        )
    )
}

// ---- The sky (Neon Tokyo OS) ----

@Composable
private fun BoxScope.SkyCard(sky: SkyDay, color: Color, focused: Boolean, wide: Boolean = false, roomy: Boolean = false, narrow: Boolean = false) {
    val next = sky.next
    val moon = "Moon ${(sky.moon * 100).roundToInt()}% lit"
    // The next light, and the sun times not already said by it (round 19: "Dawn at 07:40" over
    // "Sunrise 07:40" said the same time twice)
    val toSunrise = next.look == "dawn" && kotlin.math.abs(next.at % 24 - sky.rise) < 0.02
    // (times said one way on every line, as "Sunset 15:28" is: round 24 read "Sunrise at" over "Sunset")
    // ("Next:" so the coming light isn't read as the one now: round 30 read "Holiday lights" over
    // "Before dawn 06:59" as two lights at once)
    val nextLine = if (toSunrise) "Sunrise ${OsSky.clock(sky.rise)}" else "Next: ${OsSky.name(next.look)} ${OsSky.clock(next.at)}"
    val sunLine = when {
        toSunrise -> listOfNotNull("Sunset ${OsSky.clock(sky.set)}", moon.takeIf { !wide }).joinToString("  ·  ")
        sky.up || sky.hour > sky.set -> "Sunrise ${OsSky.clock(sky.rise)}  ·  Sunset ${OsSky.clock(sky.set)}"
        else -> "$moon  ·  Sunrise ${OsSky.clock(sky.rise)}"
    }
    val daylight = "${sky.daylightMinutes / 60} h ${sky.daylightMinutes % 60} min"
    if (!wide) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = if (roomy) 7.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
            // (a third of the row: the arc a little narrower, so "Sunrise · Sunset" keeps its room)
            SkyArc(sky, Modifier.width(if (narrow) 76.dp else 92.dp).fillMaxHeight())
            Spacer(Modifier.width(if (narrow) 10.dp else 12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (roomy) 1.dp else 2.dp)) {
                Words(OsSky.name(sky.look), 15.sp, bold = true, glow = color)
                // (a size up and brighter: round 40 read the sublines as 9-10 px at 60 %)
                Words(nextLine, 12.sp, alpha = 0.86f)
                Words(sunLine, 11.5.sp, alpha = 0.74f)
                // (a card with room gives the day's length too: round 19 found 130 px of it unused)
                if (roomy) Words("$daylight of daylight", 11.5.sp, alpha = 0.64f)
            }
        }
        return
    }
    // As wide as the row's end: the words, then the day drawn out at full width with its lights
    // marked on the horizon, and the day's length in its own corner (round 19: a dead middle)
    Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(184.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(OsSky.name(sky.look), 15.sp, bold = true, glow = color)
            Words(nextLine, 12.sp, alpha = 0.86f)
            Words(sunLine, 11.5.sp, alpha = 0.74f)
        }
        Spacer(Modifier.width(10.dp))
        SkyArc(sky, Modifier.weight(1f).fillMaxHeight(), marks = true)
        Spacer(Modifier.width(16.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(daylight, 15.sp, bold = true)
            Words("of daylight", 11.5.sp, alpha = 0.74f)
            Words(moon, 11.5.sp, alpha = 0.74f)
        }
    }
}

/** The day's lights in a line, the one now ringed, with sunrise, sunset and the daylight's length. */
@Composable
internal fun SkyPanel(sky: SkyDay, onDismiss: () -> Unit) {
    val look = LocalHomeLook.current
    val first = remember { FocusRequester() }
    TodayDialog(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column {
                PanelTitle(if (sky.sea) "The sea today" else "The sky today", look)
                val hours = sky.daylightMinutes / 60
                val minutes = sky.daylightMinutes % 60
                PanelNote(
                    listOfNotNull(
                        "Sunrise ${OsSky.clock(sky.rise)}", "Sunset ${OsSky.clock(sky.set)}",
                        "$hours h $minutes min of daylight", "Moon ${(sky.moon * 100).roundToInt()}% lit"
                    ).joinToString("  ·  "),
                    look
                )
            }
        }
        // One sun on its way over the whole panel, and under it each light of the day with the hour it
        // comes, the one in force now in full light (a small sun beside a second row of dots with a
        // ring of its own said "now" twice, round 65)
        SkyArc(sky, Modifier.fillMaxWidth().height(112.dp))
        Row(Modifier.fillMaxWidth()) {
            sky.beats.forEach { beat ->
                val now = beat.look == sky.look
                val c = OsSky.colour(beat.look)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(28.dp, 5.dp).background(Brush.horizontalGradient(listOf(lerp(c, Color.White, 0.3f), c)), CircleShape))
                    Words(OsSky.clock(beat.at), 13.sp, bold = true, alpha = if (now) 1f else 0.85f)
                    Words(OsSky.name(beat.look), 11.sp, alpha = if (now) 0.95f else 0.6f)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelButton("Done", look, primary = true, modifier = Modifier.focusRequester(first), onClick = leaveOr(onDismiss))
            Spacer(Modifier.weight(1f))
            PanelNote(
                if (sky.sea) "Deep Blue follows the sun and the seasons"
                else "Times for the sun where you are",
                look
            )
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

// ---- Weather ----

@Composable
private fun BoxScope.WeatherCard(forecast: Forecast, color: Color, focused: Boolean, minute: Long) {
    val now = forecast.now
    if (focused) Sky(now.kind, now.day, color)
    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (com.lumera.app.os.NeonOs.active) OsWeatherIcon(now.kind, now.day, Modifier.size(44.dp))
        else NeonGlyph(HomeWeather.glyph(now), color, Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Words("${now.celsius}°", 26.sp, glow = color)
                Spacer(Modifier.width(7.dp))
                Words(HomeWeather.words(now.kind, now.day), 12.sp, Modifier.padding(bottom = 4.dp), alpha = 0.85f)
            }
            val today = forecast.today
            // (Neon Tokyo OS: the size and the tight dot the sky and hockey cards' lines have, so the
            // three cards read as one row: critic h4 measured three sizes)
            if (com.lumera.app.os.NeonOs.active) Words(listOfNotNull(now.place, today?.let { "H ${it.high}°  L ${it.low}°" }).joinToString(" · "), 11.5.sp, alpha = 0.74f)
            else Words(listOfNotNull(now.place, today?.let { "H ${it.high}°  L ${it.low}°" }).joinToString("  ·  "), 10.5.sp, alpha = 0.7f)
            // The next few hours, small, along the foot
            // Two on Neon Tokyo OS, whose times are written out in full and need the room
            val coming = forecast.hours.filter { it.at > minute }.take(if (com.lumera.app.os.NeonOs.active) 2 else 3)
            if (coming.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 18.dp else 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    coming.forEach { hour ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val os = com.lumera.app.os.NeonOs.active
                            Words(java.text.SimpleDateFormat(if (os) "HH:mm" else "HH", java.util.Locale.getDefault()).format(hour.at), if (os) 10.5.sp else 9.5.sp, alpha = if (os) 0.7f else 0.55f)
                            Spacer(Modifier.width(2.dp))
                            // (Neon Tokyo OS: a size the eye can read from the sofa, in the words'
                            // white: critic h1 read 11 dp marks in the weather's colours as dashes)
                            // (h3: a cloud drawn 14 dp across stood only ~9 px tall: 17 dp)
                            // (h4: the outline cloud still read ~9 dp beside the filled colour one
                            // over it: the same filled colour set, smaller)
                            if (os) OsWeatherIcon(hour.kind, hour.day, Modifier.size(21.dp))
                            else NeonGlyph(HomeWeather.glyph(hour.kind, hour.day), weatherColor(hour.kind, hour.day), Modifier.size(11.dp), plain = true)
                            Spacer(Modifier.width(2.dp))
                            Words("${hour.celsius}°", if (os) 10.5.sp else 9.5.sp, alpha = 0.85f)
                        }
                    }
                }
            }
        }
    }
}

/** The sky on the card in focus: the sun breathing, rain or snow falling, stars, or cloud drifting. */
@Composable
private fun BoxScope.Sky(kind: WeatherKind, day: Boolean, color: Color) {
    val time by rememberBeatLoop(0f, 1f, 6000, rests = true)
    val come by animateFloatAsState(1f, tween(500), label = "SkyIn")
    Box(
        Modifier
            .matchParentSize()
            .clip(RoundedCornerShape(LocalHomeLook.current.corner))
            .drawBehind {
                val t = time
                val w = size.width
                val h = size.height
                val a = come
                when (kind) {
                    WeatherKind.Clear -> if (day) {
                        val pulse = 0.75f + 0.25f * sin(t * 2 * PI.toFloat())
                        drawCircle(
                            Brush.radialGradient(listOf(color.copy(alpha = 0.32f * a * pulse), Color.Transparent), center = Offset(w * 0.12f, h * 0.2f), radius = h * 1.3f),
                            radius = h * 1.3f, center = Offset(w * 0.12f, h * 0.2f)
                        )
                    } else {
                        for (i in 0 until 14) {
                            val x = ((i * 73) % 100) / 100f * w
                            val y = ((i * 41) % 100) / 100f * h
                            val tw = 0.5f + 0.5f * sin((t * 2 + i * 0.37f) * 2 * PI.toFloat())
                            drawCircle(Color.White.copy(alpha = 0.55f * tw * a), radius = 1.1.dp.toPx(), center = Offset(x, y))
                        }
                    }
                    WeatherKind.Rain, WeatherKind.Drizzle, WeatherKind.Storm -> {
                        val drops = if (kind == WeatherKind.Drizzle) 12 else 22
                        for (i in 0 until drops) {
                            val x = ((i * 37) % 100) / 100f * w + 6.dp.toPx()
                            val y = (((i * 53) % 100) / 100f + t * 3f) % 1f * (h + 20f) - 10f
                            drawLine(color.copy(alpha = 0.35f * a), Offset(x, y), Offset(x - 3.dp.toPx(), y + 9.dp.toPx()), strokeWidth = 1.dp.toPx())
                        }
                        if (kind == WeatherKind.Storm) {
                            val flash = ((t * 6f) % 1f).let { if (it < 0.05f) 1f - it / 0.05f else 0f }
                            drawRect(Color.White.copy(alpha = 0.12f * flash * a))
                        }
                    }
                    WeatherKind.Snow -> for (i in 0 until 18) {
                        val drift = sin((t * 2 + i * 0.29f) * 2 * PI.toFloat()) * 5.dp.toPx()
                        val x = ((i * 37) % 100) / 100f * w + drift
                        val y = (((i * 53) % 100) / 100f + t) % 1f * (h + 10f) - 5f
                        drawCircle(Color.White.copy(alpha = 0.6f * a), radius = (1 + i % 3 * 0.6f).dp.toPx(), center = Offset(x, y))
                    }
                    WeatherKind.Clouds, WeatherKind.Fog -> for (i in 0 until 3) {
                        val x = ((t + i / 3f) % 1f) * (w + h * 2) - h
                        drawCircle(
                            Brush.radialGradient(listOf(color.copy(alpha = 0.16f * a), Color.Transparent), center = Offset(x, h * (0.3f + 0.25f * i)), radius = h * 0.9f),
                            radius = h * 0.9f, center = Offset(x, h * (0.3f + 0.25f * i))
                        )
                    }
                }
            }
    )
}

@Composable
internal fun WeatherPanel(forecast: Forecast, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val now = forecast.now
    val color = weatherColor(now.kind, now.day)
    val first = remember { FocusRequester() }
    TodayDialog(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (com.lumera.app.os.NeonOs.active) OsWeatherIcon(now.kind, now.day, Modifier.size(70.dp))
            else NeonGlyph(HomeWeather.glyph(now), color, Modifier.size(64.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Words("${now.celsius}°${if (com.lumera.app.os.NeonOs.active) " " else "  "}${HomeWeather.words(now.kind, now.day)}", 30.sp, glow = color)
                Words(
                    listOfNotNull(
                        now.place,
                        "Feels like ${forecast.feels}°",
                        "Wind ${forecast.wind} m/s",
                        forecast.sunset?.takeIf { it > System.currentTimeMillis() }?.let { "Sunset ${clock(context, it)}" }
                            ?: forecast.sunrise?.takeIf { it > System.currentTimeMillis() }?.let { "Sunrise ${clock(context, it)}" }
                    ).joinToString("  ·  "),
                    12.sp, alpha = 0.75f
                )
            }
        }
        // The next twelve hours
        val hours = forecast.hours.filter { it.at > System.currentTimeMillis() - 30 * 60_000L }.take(12)
        if (hours.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.22f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                hours.forEachIndexed { i, hour ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Words(if (i == 0) "Now" else java.text.SimpleDateFormat("HH", java.util.Locale.getDefault()).format(hour.at), 11.sp, alpha = 0.65f)
                        if (com.lumera.app.os.NeonOs.active) OsWeatherIcon(hour.kind, hour.day, Modifier.size(26.dp))
                        else NeonGlyph(HomeWeather.glyph(hour.kind, hour.day), weatherColor(hour.kind, hour.day), Modifier.size(22.dp))
                        Words("${hour.celsius}°", 13.sp)
                        Words(if (hour.wet >= 20) "${hour.wet}%" else " ", 9.5.sp, color = Color(0xFF5EC8FF))
                    }
                }
            }
        }
        // The week: each day's low to high along the week's own span
        val days = forecast.days
        if (days.isNotEmpty()) {
            val low = days.minOf { it.low }
            val high = days.maxOf { it.high }.coerceAtLeast(low + 1)
            // (Neon Tokyo OS: the week a little tighter, so the panel's foot stays inside the
            // screen's safe edge: h5 found it 12 px from the bottom)
            Column(verticalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 3.dp else 5.dp)) {
                days.forEachIndexed { i, day ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // (named at the place's noon: its midnight is the day before on a clock west of it, round 19)
                        Words(if (i == 0) "Today" else java.text.SimpleDateFormat("EEE", java.util.Locale.ENGLISH).format(day.at + if (com.lumera.app.os.NeonOs.active) 12 * 3_600_000L else 0L), 13.sp, Modifier.width(60.dp))
                        // (Neon Tokyo OS: a day's rain drawn only when its chance is said beside it,
                        // 20 % or more; a rain cloud with no chance beside it read as a ragged column
                        // and Today's rain cloud stood against the card's "Cloudy", round 47)
                        val dayKind = if (com.lumera.app.os.NeonOs.active && day.wet < 20 && (day.kind == WeatherKind.Drizzle || day.kind == WeatherKind.Rain)) WeatherKind.Clouds else day.kind
                        if (com.lumera.app.os.NeonOs.active) OsWeatherIcon(dayKind, true, Modifier.size(22.dp))
                        else NeonGlyph(HomeWeather.glyph(day.kind, true), weatherColor(day.kind, true), Modifier.size(20.dp), plain = true)
                        Words(if (day.wet >= 20) "${day.wet}%" else "", 10.sp, Modifier.width(44.dp).padding(start = 8.dp), color = Color(0xFF5EC8FF))
                        Words("${day.low}°", 13.sp, Modifier.width(36.dp), alpha = 0.6f)
                        Box(Modifier.weight(1f).height(5.dp).background(look.text.copy(alpha = 0.1f), RoundedCornerShape(3.dp))) {
                            val from = (day.low - low).toFloat() / (high - low)
                            val to = (day.high - low).toFloat() / (high - low)
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(to.coerceIn(0.05f, 1f))
                                    .drawBehind {
                                        val start = size.width * (from / to.coerceAtLeast(0.05f))
                                        drawRoundRect(
                                            Brush.horizontalGradient(listOf(Color(0xFF5EC8FF), Color(0xFFFFC857)), startX = start, endX = size.width),
                                            topLeft = Offset(start, 0f), size = Size(size.width - start, size.height), cornerRadius = CornerRadius(size.height / 2)
                                        )
                                    }
                            )
                        }
                        Words("${day.high}°", 13.sp, Modifier.width(40.dp).padding(start = 10.dp))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelButton("Done", look, primary = true, modifier = Modifier.focusRequester(first), onClick = leaveOr(onDismiss))
            Spacer(Modifier.weight(1f))
            PanelNote(if (com.lumera.app.os.NeonOs.active) "Source: Open-Meteo  ·  Change town in Settings › General" else "Open-Meteo · the town is set in the profile menu, Today", look)
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

// ---- Hockey ----

@Composable
private fun BoxScope.HockeyCard(now: HockeyNow, color: Color, focused: Boolean, minute: Long) {
    val game = now.game
    val live = now.mode == HockeyNow.Mode.Live
    if (focused) Ice(color)
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Stick, color, Modifier.size(13.dp), plain = true)
            Spacer(Modifier.width(5.dp))
            Words(listOfNotNull("SHL", game.round?.let { "Round $it" }).joinToString(" · "), 9.5.sp, Modifier.weight(1f), alpha = if (com.lumera.app.os.NeonOs.active) 0.74f else 0.6f)
            when (now.mode) {
                HockeyNow.Mode.Live -> LiveDot()
                HockeyNow.Mode.Result -> {
                    val final = listOfNotNull("Final", "OT".takeIf { game.overtime && !game.shootout }, "SO".takeIf { game.shootout }).joinToString(" · ")
                    // OS: the day first ("Yesterday · Final"), so under the row's "Today" it never
                    // reads as a game today
                    Words(
                        if (com.lumera.app.os.NeonOs.active) HomeHockey.dayText(game.start, minute) + " · " + final
                        else final + "  " + HomeHockey.dayText(game.start, minute),
                        9.5.sp, alpha = 0.75f
                    )
                }
                HockeyNow.Mode.Next -> if (com.lumera.app.os.NeonOs.active) {
                    // White on the glass, which red on a bright film is not; no red dot, which
                    // reads as "live" (only a game on now gets one)
                    Words(HomeHockey.whenText(game.start, minute), 10.5.sp, color = Color.White.copy(alpha = 0.9f), bold = true)
                } else Words(HomeHockey.whenText(game.start, minute), 10.5.sp, color = color, bold = true)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val small = com.lumera.app.os.NeonOs.active
            TeamBadge(game.home, Modifier.size(if (small) 22.dp else 28.dp))
            Spacer(Modifier.width(6.dp))
            // OS: a score in the middle leaves the names less room: a size smaller and a tight dash,
            // so "Frölunda" stays whole on the small card
            val scored = game.homeScore != null && game.awayScore != null
            val nameSize = if (small && scored) 12.sp else 13.sp
            Words(game.home.short, nameSize, Modifier.weight(1f), bold = game.home.code == now.team)
            val score = if (scored) (if (small) "${game.homeScore}\u2013${game.awayScore}" else "${game.homeScore} – ${game.awayScore}") else "vs"
            AnimatedContent(
                targetState = score,
                transitionSpec = { (slideInVertically { -it / 2 } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut()) },
                label = "Score"
            ) { text ->
                Words(text, if (text == "vs") 12.sp else if (small) 17.sp else 20.sp, Modifier.padding(horizontal = 6.dp), alpha = if (text == "vs") 0.6f else 1f, glow = color.takeIf { text != "vs" }, bold = text != "vs")
            }
            // (Neon Tokyo OS: the away name against its crest, as the home name is against its own:
            // critic h2 saw Luleå 60 px from its crest)
            Words(game.away.short, nameSize, Modifier.weight(1f).padding(start = if (small) 2.dp else 6.dp), bold = game.away.code == now.team, end = small)
            if (small) Spacer(Modifier.width(6.dp))
            TeamBadge(game.away, Modifier.size(if (small) 22.dp else 28.dp))
        }
        val foot = when (now.mode) {
            HockeyNow.Mode.Next -> game.venue ?: "SHL"
            HockeyNow.Mode.Live -> listOfNotNull("On now", game.venue).joinToString(" · ")
            HockeyNow.Mode.Result -> when (game.won(now.team)) {
                true -> "${game.side(now.team).short} won" + (game.venue?.let { " · $it" } ?: "")
                false -> "${game.other(now.team).short} won" + (game.venue?.let { " · $it" } ?: "")
                null -> game.venue ?: ""
            }
        }
        Words(foot, 11.5.sp, alpha = 0.74f)
    }
    if (com.lumera.app.os.NeonOs.active) GoalPulse(now, color)
}

/**
 * Neon Tokyo OS: the team you follow scores while the game is on, and the card answers: a burst of
 * the team's light from the score, GOAL across the glass, the light running out to the edges, all
 * gone in under three seconds. Only a score that went up since the card last saw it, so opening
 * Home in the middle of a game is quiet.
 */
@Composable
private fun BoxScope.GoalPulse(now: HockeyNow, color: Color) {
    val game = now.game
    val mine = if (game.home.code == now.team) game.homeScore else game.awayScore
    val seen = remember(game.id) { intArrayOf(mine ?: -1) }
    val pulse = remember(game.id) { Animatable(0f) }
    LaunchedEffect(game.id, mine) {
        val before = seen[0]
        seen[0] = mine ?: -1
        if (now.mode != HockeyNow.Mode.Live || mine == null || before < 0 || mine <= before) return@LaunchedEffect
        android.util.Log.i("HomeHockey", "goal ${game.id} $before -> $mine")
        pulse.snapTo(0f)
        pulse.animateTo(1f, tween(2600, easing = androidx.compose.animation.core.LinearEasing))
        pulse.snapTo(0f)
    }
    val t = pulse.value
    if (t <= 0f || t >= 1f) return
    val light = androidx.compose.ui.graphics.lerp(color, Color.White, 0.35f)
    Box(
        Modifier.matchParentSize().clip(RoundedCornerShape(LocalHomeLook.current.corner)).drawBehind {
            // The burst: a ring of the team's light from the middle out to the corners, then a fading wash
            val r = size.width * (0.15f + 0.95f * (1f - (1f - t) * (1f - t)))
            val fade = if (t < 0.12f) t / 0.12f else (1f - (t - 0.12f) / 0.88f)
            drawRect(color.copy(alpha = 0.22f * fade))
            drawCircle(
                Brush.radialGradient(
                    0f to Color.Transparent, 0.72f to light.copy(alpha = 0f), 0.9f to light.copy(alpha = 0.55f * fade), 1f to Color.Transparent,
                    center = center, radius = r
                ),
                radius = r, center = center
            )
        }
    )
    // GOAL, landing big and settling, then leaving with the light
    val inT = (t / 0.18f).coerceIn(0f, 1f)
    val outT = ((t - 0.7f) / 0.3f).coerceIn(0f, 1f)
    BasicText(
        "GOAL",
        style = TextStyle(
            fontFamily = OutfitFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = 4.sp, color = Color.White,
            shadow = androidx.compose.ui.graphics.Shadow(light, blurRadius = 24f)
        ),
        modifier = Modifier.align(Alignment.Center).graphicsLayer {
            val s = 1.35f - 0.35f * (1f - (1f - inT) * (1f - inT) * (1f - inT))
            scaleX = s
            scaleY = s
            alpha = inT * (1f - outT)
        }
    )
}

/** A cold light sweeping along the ice, on the card in focus. */
@Composable
private fun BoxScope.Ice(color: Color) {
    val sweep by rememberBeatLoop(-0.3f, 1.3f, 3200, FastOutSlowInEasing, rests = true)
    Box(
        Modifier.matchParentSize().clip(RoundedCornerShape(LocalHomeLook.current.corner)).drawBehind {
            val x = sweep * size.width
            // Neon Tokyo OS: white light on clear glass; the team's colour reads as a dark smudge there
            val tint = if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.08f) else color.copy(alpha = 0.14f)
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, tint, Color.Transparent), startX = x - size.width * 0.25f, endX = x + size.width * 0.25f))
        }
    )
}

@Composable
private fun LiveDot() {
    val pulse by rememberBeatLoop(0.35f, 1f, 700, FastOutSlowInEasing, reverse = true)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).graphicsLayer { alpha = pulse }.background(LiveRed, CircleShape))
        Spacer(Modifier.width(5.dp))
        Words("LIVE", 10.sp, color = LiveRed, bold = true)
    }
}

private val warmedCrests = java.util.Collections.synchronizedSet(HashSet<String>())

/** Loads each team's crest into the disk cache once, so its first showing is quick. */
private fun warmCrests(context: Context, games: List<HockeyGame>) {
    val loader = coil.Coil.imageLoader(context.applicationContext)
    games.asSequence().flatMap { sequenceOf(it.home.icon, it.away.icon) }.filterNotNull().distinct()
        .filter { warmedCrests.add(it) }
        .forEach { url -> loader.enqueue(ImageRequest.Builder(context).data(url).decoderFactory(SvgDecoder.Factory()).size(HomeHockey.crestPx(context)).build()) }
}

/** The team's own colour, for its mark while no crest is there. */
internal fun teamColour(code: String): Color = when (code.uppercase()) {
    "LHF" -> Color(0xFFD9192E)
    "FHC" -> Color(0xFF0B7A3B)
    "FBK" -> Color(0xFF138A44)
    "SAIK" -> Color(0xFFE3B300)
    "VLH" -> Color(0xFFE5671B)
    "RBK" -> Color(0xFF13804A)
    "HV71" -> Color(0xFF0E4C9A)
    "LIF" -> Color(0xFF1F5AAE)
    "MIF" -> Color(0xFFC0182E)
    "TIK" -> Color(0xFFC8162E)
    "OHK" -> Color(0xFFD01F35)
    "BIF" -> Color(0xFFCF2233)
    "LHC" -> Color(0xFF1360B5)
    "DIF" -> Color(0xFF1C3C8C)
    "BIK" -> Color(0xFF0E7A40)
    "MODO" -> Color(0xFFC21E2E)
    else -> Color(0xFF3B5B8C)
}

/** A round mark in the team's colour with the first letter of its name, lit from the top like a crest. */
@Composable
private fun TeamMark(team: HockeyTeam, modifier: Modifier, alpha: Float = 1f) {
    val c = teamColour(team.code)
    Box(
        modifier
            .graphicsLayer { this.alpha = alpha }
            .background(Brush.verticalGradient(listOf(lerp(c, Color.White, 0.18f), lerp(c, Color.Black, 0.32f))), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val size = with(LocalDensity.current) { (maxWidth * 0.52f).toSp() }
            BasicText(
                team.short.take(1).uppercase(),
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = size, color = Color.White, textAlign = TextAlign.Center)
            )
        }
    }
}

@Composable
internal fun TeamBadge(team: HockeyTeam, modifier: Modifier) {
    val context = LocalContext.current
    var failed by remember(team.icon) { mutableStateOf(team.icon == null) }
    // (Neon Tokyo OS: a crest that failed is asked for again, after 3, 10 and 30 s: h10 found
    // Luleå's letters standing for good after one dropped connection, its crest cached minutes later)
    var tries by remember(team.icon) { mutableStateOf(0) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(failed, tries) {
        if (failed && team.icon != null && tries < 3) {
            kotlinx.coroutines.delay(longArrayOf(3_000L, 10_000L, 30_000L)[tries])
            tries += 1
            failed = false
        }
    }
    // OS: the team's letters in a ring hold the crest's place until the crest has come, so a
    // slow crest never leaves a hole in the list (critic 2026-12-17)
    var shown by remember(team.icon) { mutableStateOf(false) }
    // (Neon Tokyo OS: a faint disc of light behind every crest, so a dark one (Luleå's) still
    // reads on the dark glass: critic h1)
    // (h9: the dark crests still sank into the glass: once a crest has come it stands on a plate
    // of light, as a club's badge is printed on white; the letters before it keep the faint disc)
    val plate by animateFloatAsState(if (shown) 1f else 0f, tween(320), label = "crestPlate")
    Box(
        modifier.then(if (com.lumera.app.os.NeonOs.active) Modifier.drawBehind {
            drawCircle(Color.White.copy(alpha = 0.12f + 0.76f * plate), radius = size.minDimension / 2f + 3.dp.toPx() + 1.dp.toPx() * plate)
        } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!failed) {
            // (it fades as the crest dissolves in, so the two cross instead of the letters popping
            // away: critic h4)
            val markAlpha by animateFloatAsState(if (shown) 0f else 0.7f, tween(320), label = "crestMark")
            if (com.lumera.app.os.NeonOs.active && markAlpha > 0.01f) TeamMark(team, Modifier.fillMaxSize(), alpha = markAlpha)
            val request = remember(team.icon) {
                ImageRequest.Builder(context).data(team.icon).decoderFactory(SvgDecoder.Factory()).crossfade(true).build()
            }
            AsyncImage(
                model = request,
                contentDescription = team.long,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
                onSuccess = {
                    shown = true
                    // (round 26: crests drawn blank in the panel on the test emulator: what came)
                    if (com.lumera.app.os.NeonOs.active) android.util.Log.i(
                        "HockeyCrest", "${team.code} ${it.result.drawable.intrinsicWidth}x${it.result.drawable.intrinsicHeight} from ${it.result.dataSource}"
                    )
                },
                onError = {
                    failed = true
                    if (com.lumera.app.os.NeonOs.active) android.util.Log.i("HockeyCrest", "${team.code} failed: ${it.result.throwable.message}")
                }
            )
        } else if (com.lumera.app.os.NeonOs.active) {
            TeamMark(team, Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().border(1.dp, LocalHomeLook.current.text.copy(alpha = 0.4f), CircleShape), contentAlignment = Alignment.Center) {
                Words(team.code.take(3), 8.sp, alpha = 0.8f, bold = true)
            }
        }
    }
}

@Composable
internal fun HockeyPanel(games: List<HockeyGame>, team: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val now = System.currentTimeMillis()
    val first = remember { FocusRequester() }
    // (OS: whether the focus has reached it, for FocusOnceShown below)
    var firstIn by remember { mutableStateOf(false) }
    val firstAt = Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) firstIn = true }
    val mine = games.firstOrNull()?.side(team)
    val liveTv = remember { LiveTv.source(context) != null }
    val current = HomeHockey.pick(games, team, now)
    TodayDialog(onDismiss, gap = if (com.lumera.app.os.NeonOs.active) 12.dp else 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (mine != null) TeamBadge(mine, Modifier.size(if (com.lumera.app.os.NeonOs.active) 48.dp else 54.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                PanelTitle(mine?.long ?: "Hockey", look)
                val played = games.filter { it.played }
                val wins = played.count { it.won(team) == true }
                PanelNote("SHL 2026/27  ·  ${played.size} played  ·  $wins won", look)
            }
        }
        val os = com.lumera.app.os.NeonOs.active
        // Neon Tokyo OS: the ways to watch the next game come first, right under the team
        // (the game on now, else the next one not yet played: a game already over is in PLAYED)
        val upNext = current?.takeIf { it.mode == HockeyNow.Mode.Live }?.game
            ?: games.filter { it.coming && it.start > now }.minByOrNull { it.start }
        if (os && upNext != null) {
            val tv4 = remember { HomeApps.isInstalled(context, HomeCatalog.Tv4Play) }
            val game = upNext
            val live = current?.mode == HockeyNow.Mode.Live
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PanelNote(
                    (if (live) "ON NOW  ·  " else "NEXT  ·  ") + game.home.short + (if (com.lumera.app.os.NeonOs.active) " vs " else " – ") + game.away.short + "  ·  " +
                        listOfNotNull(if (live) null else HomeHockey.whenText(game.start, now), game.venue).joinToString("  ·  "),
                    look
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Without a TV service in Live TV the button says it sets one up, and the focus
                    // starts on a way that plays (TV4 Play), else on Done (round 37: the panel opened
                    // on a "Live TV" that could show no game)
                    PanelButton(
                        if (!liveTv) "Set up Live TV" else if (live) "Watch on Live TV" else "Live TV",
                        look, primary = live && liveTv,
                        modifier = if (liveTv) firstAt else Modifier
                    ) {
                        watchGame(context, game)
                        onDismiss()
                    }
                    if (tv4) PanelButton("TV4 Play", look, modifier = if (!liveTv) firstAt else Modifier) {
                        HomeApps.open(context, HomeCatalog.Tv4Play)
                        onDismiss()
                    }
                    if (!liveTv) PanelNote("Games play here once your TV service is added", look)
                }
            }
        }
        // OS: the game named in NEXT above isn't listed again as the first of COMING
        // (and four of each, so the panel stands clear of Home's date over it: round 55 / h6 saw
        // its top cut through "Wednesday 23 December")
        val rows = if (os) 4 else 5
        val coming = games.filter { (it.live(now) || (it.coming && it.start > now)) && !(os && it == upNext) }.take(rows)
        val played = games.filter { it.played }.takeLast(rows).asReversed()
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (os) 10.dp else 6.dp)) {
                PanelNote("COMING", look)
                if (coming.isEmpty()) Words("No games left this season", 12.sp, alpha = 0.6f)
                coming.forEach { game ->
                    val home = game.home.code == team
                    Row(if (os) Modifier.height(18.dp) else Modifier, verticalAlignment = Alignment.CenterVertically) {
                        val live = game.live(now)
                        val score = if (live && game.homeScore != null && game.awayScore != null) {
                            val mine = if (home) game.homeScore else game.awayScore
                            val theirs = if (home) game.awayScore else game.homeScore
                            if (os) "LIVE  $mine\u2013$theirs" else "LIVE  $mine – $theirs"
                        } else if (live) "LIVE" else HomeHockey.whenText(game.start, now)
                        Words(score, 12.sp, Modifier.width(118.dp), color = if (live) LiveRed else null, alpha = 0.85f, bold = live)
                        // (Neon Tokyo OS: on its plate of light 25 dp across, clear of the one over it: round 63)
                        TeamBadge(game.other(team), Modifier.size(if (os) 17.dp else 20.dp))
                        Spacer(Modifier.width(if (os) 11.dp else 7.dp))
                        Words((if (home) "vs " else if (com.lumera.app.os.NeonOs.active) "at " else "@ ") + game.other(team).short, 13.sp, Modifier.weight(1f))
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (os) 10.dp else 6.dp)) {
                PanelNote("PLAYED", look)
                played.forEach { game ->
                    val won = game.won(team)
                    val mineScore = if (game.home.code == team) game.homeScore else game.awayScore
                    val theirs = if (game.home.code == team) game.awayScore else game.homeScore
                    Row(if (os) Modifier.height(18.dp) else Modifier, verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(18.dp).background((if (won == true) Color(0xFF34D27B) else LiveRed).copy(alpha = 0.85f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) { Words(if (won == true) "W" else "L", 9.sp, color = Color.White, bold = true) }
                        Spacer(Modifier.width(8.dp))
                        // OS: one way to write a score, a tight dash ("3–2") as on the Today card
                        Words(if (os) "$mineScore\u2013$theirs" else "$mineScore – $theirs", 13.sp, Modifier.width(54.dp), bold = true)
                        // Neon Tokyo OS: the crest beside the name, as the games coming have it
                        if (os) {
                            TeamBadge(game.other(team), Modifier.size(17.dp))
                            Spacer(Modifier.width(11.dp))
                        }
                        Words(
                            (if (game.home.code == team) "vs " else if (com.lumera.app.os.NeonOs.active) "at " else "@ ") + game.other(team).short +
                                (if (game.shootout) (if (os) " · SO" else "  SO") else if (game.overtime) (if (os) " · OT" else "  OT") else ""),
                            12.sp, Modifier.weight(1f)
                        )
                        Words(if (os) HomeHockey.listDay(game.start) else HomeHockey.dayText(game.start, now), 10.5.sp, alpha = 0.55f)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (os && upNext != null) {
                val doneFirst = !liveTv && !remember { HomeApps.isInstalled(context, HomeCatalog.Tv4Play) }
                PanelButton("Done", look, primary = doneFirst, modifier = if (doneFirst) firstAt else Modifier, onClick = leaveOr(onDismiss))
            } else if (liveTv && current != null) {
                PanelButton(if (current.mode == HockeyNow.Mode.Live) "● Watch now" else "Find it on Live TV", look, primary = true, modifier = firstAt) {
                    watchGame(context, current.game)
                    onDismiss()
                }
                PanelButton("Done", look, onClick = leaveOr(onDismiss))
            } else {
                PanelButton("Done", look, primary = true, modifier = firstAt, onClick = leaveOr(onDismiss))
            }
            Spacer(Modifier.weight(1f))
            PanelNote(if (com.lumera.app.os.NeonOs.active) "Source: SHL  ·  Change team in Settings › General" else "From shl.se · the team is set in the profile menu, Today", look)
        }
    }
    // Neon Tokyo OS: once the panel's own window has the focus (round 38's emulator opened it with
    // the window's own first choice, "Set up Live TV", lit instead of Done)
    if (com.lumera.app.os.NeonOs.active) FocusOnceShown(first) { firstIn }
    else LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

/** Opens Live TV on the channel whose guide has [game], or on the hockey channels when none says so. */
internal fun watchGame(context: Context, game: HockeyGame) {
    val words = listOf(game.home.short, game.away.short, game.home.long, game.away.long).distinct()
    LiveTv.want(LiveTv.MATCH_PREFIX + words.joinToString("|"))
    HomeApps.start(context, Intent(context, MainActivity::class.java))
}

// ---- Music ----

@Composable
private fun BoxScope.MusicCard(context: Context, track: Track?, allowed: Boolean, color: Color, focused: Boolean) {
    Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            when {
                track?.art != null -> ArtImage(track.art, Modifier.fillMaxSize())
                track?.artUri != null -> AsyncImage(model = track.artUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                track == null && allowed -> NeonGlyph(Glyph.Spotify, color, Modifier.size(38.dp))
                else -> NeonGlyph(Glyph.Note, color, Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when {
                !allowed -> {
                    Words("Now playing", 13.sp, bold = true)
                    // It asks for the TV's permission to see what plays, which on its own reads as a Spotify setting
                    // Neon Tokyo OS: a quiet card, as a widget with nothing to show yet; OK still asks
                    Words(if (os) "Nothing playing" else "Show Spotify on Home", 11.sp, alpha = if (os) 0.65f else 0.7f)
                    if (!os) Words("OK to turn on", 10.sp, color = color, alpha = 0.9f)
                }
                track == null -> {
                    Words("Spotify", 13.sp, bold = true)
                    Words("Nothing playing", 11.sp, alpha = 0.7f)
                    Words("OK opens Spotify", 10.sp, color = color, alpha = 0.9f)
                }
                else -> {
                    Words(track.title, 13.sp, bold = true)
                    Words(track.artist ?: appName(context, track.packageName) ?: "", 11.sp, alpha = 0.72f)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Equalizer(track.playing && focused, track.playing, color, Modifier.size(width = 14.dp, height = 11.dp))
                        Spacer(Modifier.width(7.dp))
                        TrackLine(track, color, Modifier.weight(1f).height(3.dp))
                    }
                    Words(if (track.playing) "OK pauses · hold for more" else "OK plays · hold for more", 9.sp, Modifier.padding(top = 2.dp), alpha = if (focused) 0.6f else 0f)
                }
            }
        }
    }
}

@Composable
internal fun ArtImage(art: Bitmap, modifier: Modifier) {
    val image = remember(art) { art.asImageBitmap() }
    Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

/** Three bars dancing while it plays, standing still when paused or out of focus. */
@Composable
private fun Equalizer(moving: Boolean, playing: Boolean, color: Color, modifier: Modifier) {
    val time = if (moving) {
        rememberBeatLoop(0f, 1f, 1200)
    } else null
    Box(
        modifier.drawBehind {
            val t = time?.value ?: 0f
            val bar = size.width / 5f
            for (i in 0 until 3) {
                val level = when {
                    !playing -> 0.25f
                    time == null -> floatArrayOf(0.6f, 1f, 0.45f)[i]
                    else -> 0.3f + 0.7f * (0.5f + 0.5f * sin((t * 2 + i * 0.31f) * 2 * PI.toFloat() * (1 + i * 0.4f)))
                }
                val h = size.height * level
                drawRoundRect(color, topLeft = Offset(i * bar * 2, size.height - h), size = Size(bar, h), cornerRadius = CornerRadius(bar / 2))
            }
        }
    )
}

/** How far into the track, moved on in the draw alone so the card never recomposes for it. */
@Composable
private fun TrackLine(track: Track, color: Color, modifier: Modifier) {
    val look = LocalHomeLook.current
    var tick by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(track.playing, track.position) {
        while (track.playing) {
            delay(1000)
            tick = SystemClock.elapsedRealtime()
        }
    }
    Box(
        modifier.drawBehind {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(look.text.copy(alpha = 0.16f), cornerRadius = r)
            if (track.duration > 0 && track.position >= 0) {
                val at = track.positionNow(tick).toFloat() / track.duration
                drawRoundRect(color, size = Size(size.width * at.coerceIn(0f, 1f), size.height), cornerRadius = r)
            }
        }
    )
}

@Composable
private fun MusicPanel(player: NowPlaying, track: Track?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val first = remember { FocusRequester() }
    val color = appColor(track?.packageName, look.accent)
    TodayDialog(onDismiss, width = 640.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(150.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                when {
                    track?.art != null -> ArtImage(track.art, Modifier.fillMaxSize())
                    track?.artUri != null -> AsyncImage(model = track.artUri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else -> NeonGlyph(Glyph.Note, color, Modifier.size(60.dp))
                }
            }
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PanelNote((appName(context, track?.packageName) ?: "Now playing").uppercase(), look)
                Words(track?.title ?: "Nothing playing", 22.sp, glow = color)
                track?.artist?.let { Words(it, 14.sp, alpha = 0.8f) }
                track?.album?.let { Words(it, 12.sp, alpha = 0.55f) }
                if (track != null) {
                    Spacer(Modifier.height(8.dp))
                    TrackLine(track, color, Modifier.fillMaxWidth().height(4.dp))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelButton("⏮  Back", look) { player.previous() }
            PanelButton(if (track?.playing == true) "⏸  Pause" else "▶  Play", look, primary = true, modifier = Modifier.focusRequester(first)) { player.toggle() }
            PanelButton("Next  ⏭", look) { player.next() }
            Spacer(Modifier.weight(1f))
            track?.packageName?.let { pkg -> PanelButton("Open ${appName(context, pkg) ?: "app"}", look) { onDismiss(); HomeApps.open(context, pkg) } }
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

/** Turning on what plays: a press when the TV lets Neon Tokyo, else the TV's page, else the PC line. */
@Composable
internal fun ListenPanel(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val first = remember { FocusRequester() }
    val canSelf = remember { context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) == android.content.pm.PackageManager.PERMISSION_GRANTED }
    var note by remember { mutableStateOf<String?>(null) }
    TodayDialog(onDismiss, width = 640.dp) {
        PanelTitle("Show what plays", look)
        PanelNote("Spotify, YT Music and the rest tell Android what they play. The TV shares it once it says yes.", look)
        Words(
            if (canSelf) "One press and the card shows the song, the cover and a play button."
            else "Turn on Neon Tokyo under Notification access. If this TV has no such page, run this once from the PC:",
            13.sp, alpha = 0.85f
        )
        if (!canSelf) {
            Box(Modifier.background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(8.dp)).padding(10.dp)) {
                Words("adb shell cmd notification allow_listener ${context.packageName}/${NowPlayingListener::class.java.name}", 11.sp, alpha = 0.9f)
            }
        }
        note?.let { Words(it, 12.sp, color = look.accent) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PanelButton(if (canSelf) "Turn on" else "Open the TV's page", look, primary = true, modifier = Modifier.focusRequester(first)) {
                if (canSelf) {
                    if (NowPlaying.allow(context)) { HomeToday.changed(); onDismiss() } else note = "The TV said no"
                } else if (!NowPlaying.openSettings(context)) note = "This TV has no such page: use the line above from the PC"
            }
            PanelButton("Not now", look, onClick = leaveOr(onDismiss))
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

// ---- Lights ----

@Composable
private fun BoxScope.LightCard(light: HomeLight, color: Color, focused: Boolean) {
    val glow by animateFloatAsState(if (light.on && light.reachable) 1f else 0f, tween(450), label = "Lamp")
    Box(
        Modifier.matchParentSize().clip(RoundedCornerShape(LocalHomeLook.current.corner)).drawBehind {
            if (glow > 0f) drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = 0.34f * glow), Color.Transparent), center = Offset(size.width * 0.22f, size.height * 0.32f), radius = size.height),
                radius = size.height, center = Offset(size.width * 0.22f, size.height * 0.32f)
            )
        }
    )
    Column(Modifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 9.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Bulb, { lerpColor(Color(0xFF8C8FA3), color, glow) }, Modifier.size(26.dp))
            Spacer(Modifier.weight(1f))
            Switch(light.on && light.reachable, color)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words(light.name, 12.5.sp, bold = true)
            Words(
                when {
                    !light.reachable -> "Unreachable"
                    !light.on -> "Off"
                    light.dimmable -> "On · ${(light.brightness * 100).roundToInt()}%"
                    else -> "On"
                },
                10.sp, alpha = 0.65f
            )
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

/** A little switch, its knob sliding over as the lamp goes on. */
@Composable
private fun Switch(on: Boolean, color: Color) {
    val at by animateFloatAsState(if (on) 1f else 0f, tween(260, easing = FastOutSlowInEasing), label = "Switch")
    val look = LocalHomeLook.current
    Box(
        Modifier.size(width = 26.dp, height = 15.dp).drawBehind {
            drawRoundRect(lerpColor(look.text.copy(alpha = 0.18f), color.copy(alpha = 0.85f), at), cornerRadius = CornerRadius(size.height / 2))
            val r = size.height / 2 - 2.dp.toPx()
            drawCircle(Color.White, radius = r, center = Offset(size.height / 2 + (size.width - size.height) * at, size.height / 2))
        }
    )
}

@Composable
private fun BoxScope.HueFoundCard(color: Color, focused: Boolean) {
    Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        NeonGlyph(Glyph.Bulb, color, Modifier.size(34.dp))
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Words("Hue bridge found", 13.sp, bold = true)
            Words("Your lights, here on Home", 10.5.sp, alpha = 0.7f)
            Words("OK to link", 10.sp, color = color)
        }
    }
}

@Composable
private fun LightPanel(
    light: HomeLight, demo: Boolean, onChange: (HomeLight) -> Unit,
    /** Neon Tokyo OS: shown at once, and the hub told behind it ([LampsAtOnce]). */
    ask: ((next: HomeLight, on: Boolean?, brightness: Float?, tone: LightTone?) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var current by remember(light.key) { mutableStateOf(light) }
    var sliderFocused by remember { mutableStateOf(false) }
    fun change(next: HomeLight, on: Boolean? = null, brightness: Float? = null, tone: LightTone? = null) {
        current = next
        if (ask != null) return ask(next, on, brightness, tone)
        onChange(next)
        if (!demo) scope.launch { HomeLights.set(context, light, on, brightness, tone) }
    }
    // (the hub didn't take it, or it was changed elsewhere)
    if (ask != null) LaunchedEffect(light) { current = light }
    val color = lightColor(current)
    TodayDialog(onDismiss, width = 620.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Bulb, color, Modifier.size(52.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                PanelTitle(current.name, look)
                PanelNote(if (current.hub == LightHub.Hue) (if (current.room) "Hue room" else "Hue") else "Home Assistant", look)
            }
        }
        if (current.dimmable) {
            // Left and right dim and brighten in tens; the bar fills as it goes
            val shown by animateFloatAsState(if (current.on) current.brightness else 0f, tween(220), label = "Bri")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words("☀", 14.sp, Modifier.width(22.dp), alpha = 0.6f)
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .focusRequester(first)
                        .onFocusChanged { sliderFocused = it.isFocused }
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            val step = when (event.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> -0.1f
                                KeyEvent.KEYCODE_DPAD_RIGHT -> 0.1f
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                    change(current.copy(on = !current.on), on = !current.on)
                                    return@onKeyEvent true
                                }
                                else -> return@onKeyEvent false
                            }
                            val from = if (current.on) current.brightness else 0f
                            val to = ((from + step) * 10).roundToInt() / 10f
                            if (to <= 0f) change(current.copy(on = false), on = false)
                            else change(current.copy(on = true, brightness = to.coerceAtMost(1f)), brightness = to.coerceAtMost(1f))
                            true
                        }
                        .focusable()
                        .drawBehind {
                            val r = CornerRadius(size.height / 2)
                            drawRoundRect(look.text.copy(alpha = 0.12f), cornerRadius = r)
                            drawRoundRect(
                                Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color)),
                                size = Size(size.width * shown.coerceIn(0f, 1f), size.height), cornerRadius = r
                            )
                            if (sliderFocused) drawRoundRect(Color.White, cornerRadius = r, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Words(if (current.on) "${(current.brightness * 100).roundToInt()}%" else "Off", 13.sp, bold = true)
                }
            }
            PanelNote("◀ ▶ dims and brightens · OK switches it on or off", look)
        }
        if (current.colorful || current.dimmable) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LightTone.entries.filter { current.colorful || it.kelvin != null }.forEach { tone ->
                    ToneDot(tone) { change(current.copy(on = true, color = tone.argb), tone = tone) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            PanelButton(if (current.on) "Turn off" else "Turn on", look, primary = !current.dimmable, modifier = if (current.dimmable) Modifier else Modifier.focusRequester(first)) {
                change(current.copy(on = !current.on), on = !current.on)
            }
            PanelButton("Done", look, onClick = leaveOr(onDismiss))
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

@Composable
private fun ToneDot(tone: LightTone, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.2f else 1f, tween(160), label = "Tone")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .osPress()
                .size(30.dp)
                .graphicsLayer { scaleX = grow; scaleY = grow }
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type == KeyEventType.KeyUp && (e.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || e.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                        onClick(); true
                    } else false
                }
                .focusable()
                .background(Color(tone.argb), CircleShape)
                .border(if (focused) 2.dp else 0.5.dp, Color.White.copy(alpha = if (focused) 1f else 0.3f), CircleShape)
        )
        Spacer(Modifier.height(4.dp))
        Words(tone.title, 9.sp, alpha = if (focused) 0.95f else 0.5f)
    }
}

/** Linking the Hue bridge: press its round button; the TV keeps asking for half a minute. */
@Composable
internal fun HuePairPanel(ip: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val first = remember { FocusRequester() }
    var state by remember { mutableStateOf<HuePairing?>(null) }
    var tries by remember { mutableStateOf(0) }
    val left = remember { Animatable(1f) }
    LaunchedEffect(tries) {
        state = null
        left.snapTo(1f)
        launch { left.animateTo(0f, tween(30_000, easing = LinearEasing)) }
        val until = SystemClock.elapsedRealtime() + 30_000L
        while (SystemClock.elapsedRealtime() < until) {
            val answer = HomeLights.pairHue(context, ip)
            if (answer == HuePairing.Paired) {
                state = answer
                left.snapTo(0f)
                delay(1400)
                onDone()
                return@LaunchedEffect
            }
            if (answer == HuePairing.Unreachable) state = answer
            delay(2000)
        }
        state = HuePairing.PressButton
    }
    TodayDialog(onDone, width = 560.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(70.dp), contentAlignment = Alignment.Center) {
                val ring = look.accent
                Box(Modifier.fillMaxSize().drawBehind {
                    drawCircle(ring.copy(alpha = 0.15f), style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                    drawArc(ring, -90f, 360f * left.value, false, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                })
                NeonGlyph(if (state == HuePairing.Paired) Glyph.Check else Glyph.Bulb, Color(0xFFFFC07A), Modifier.size(34.dp))
            }
            Spacer(Modifier.width(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PanelTitle(if (state == HuePairing.Paired) "Linked" else "Press the bridge's button", look)
                Words(
                    when (state) {
                        HuePairing.Paired -> "Your rooms are coming to Home."
                        HuePairing.Unreachable -> "The bridge at $ip does not answer. Is it on?"
                        else -> "The big round button on top of the Hue bridge. The TV links by itself within half a minute."
                    },
                    12.sp, alpha = 0.8f
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PanelButton("Try again", look, primary = left.value == 0f && state != HuePairing.Paired, modifier = Modifier.focusRequester(first)) { tries++ }
            PanelButton("Not now", look, onClick = onDone)
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

// ---- Panels ----

@Composable
private fun TodayDialog(onDismiss: () -> Unit, width: Dp = 760.dp, gap: Dp = 16.dp, content: @Composable () -> Unit) {
    val look = LocalHomeLook.current
    val os = com.lumera.app.os.NeonOs.active
    HomePanelDialog(onDismiss) {
        Column(
            Modifier
                .widthIn(max = width)
                .fillMaxWidth()
                .panelIn()
                // (deep enough that Home's tabs and tiles, kept dim behind, don't read through
                // the panel's own words: round 30, "Home / All apps / Games" over the sky's arc)
                .homePanelGround()
                .homePanel(look, RoundedCornerShape(18.dp))
                // (Neon Tokyo OS: a little less air top and foot, so the tallest, the hockey
                // panel, stays clear of Home's date: round 55)
                .padding(horizontal = 30.dp, vertical = if (os) 20.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) { content() }
    }
}

/** A panel over Home, in the middle of the screen; on the box Home is blurred light behind it. */
@Composable
internal fun HomePanelDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    // Neon Tokyo OS: Home blurs into light behind the panel, as behind Settings (round 26: a
    // panel over Home dimmed to near black read as a different, heavier way of opening something)
    if (com.lumera.app.os.NeonOs.active) com.lumera.app.assist.IslandAside()
    val leaving = if (com.lumera.app.os.NeonOs.active) rememberLeaving(gone = onDismiss) else null
    Dialog(onDismissRequest = { leaving?.go() ?: onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) { androidx.compose.runtime.CompositionLocalProvider(LocalLeave provides leaving) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = leaving?.left ?: 1f }, contentAlignment = Alignment.Center) {
            // Neon Tokyo OS: a dialog is a window of its own, which NeonGlass doesn't draw under,
            // so it brings its own night: the blurred home behind steps back and the panel is dark smoked glass
            if (com.lumera.app.os.NeonOs.active) {
                val view = androidx.compose.ui.platform.LocalView.current
                androidx.compose.runtime.DisposableEffect(view) {
                    (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { window ->
                        leaving?.window = window
                        window.setDimAmount(0f)
                        // The whole screen, so the panel stands in its middle with the night all
                        // round it (round 28: the window took the top half, and the hockey panel
                        // cut through Home's date)
                        window.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                        // (and no status bar over it: a dialog is a window of its own, and a box
                        // build that has one showed its clock and icons over the panel's night, as
                        // Home itself never does: run 551's sky panel)
                        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
                        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                        }
                    }
                    onDispose { }
                }
                Box(Modifier.fillMaxSize().background(Color(0xFF050B1E).copy(alpha = if (com.lumera.app.os.OsAccess.contrast) 0.66f else 0.46f)))
            }
            content()
        }
    } }
}

/** What lies under a panel's glass on the box: deep enough that nothing behind reads through its words. */
internal fun Modifier.homePanelGround(): Modifier = if (com.lumera.app.os.NeonOs.active) background(Color(0xEB0B1A33), RoundedCornerShape(18.dp)) else this

// ---- The profile menu's Today page ----

private val WeatherTowns = listOf("Luleå", "Stockholm", "Göteborg", "Malmö", "Uppsala", "Umeå")

/**
 * The profile menu's page for the Today row: which cards show, the town for the weather, the team
 * to follow, and the home's lights (a Hue bridge found and paired here, Home Assistant from the
 * phone). The town and team are the TV's; the cards are the profile's own.
 */
@Composable
internal fun HomeTodayDialog(profile: HomeProfile, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    var cards by remember(profile.id) { mutableStateOf(HomeToday.cards(context, profile.id)) }
    var added by remember(profile.id) { mutableStateOf(HomeToday.added(context, profile.id)) }
    var place by remember { mutableStateOf(HomeWeather.place(context)?.name) }
    var team by remember { mutableStateOf(HomeHockey.team(context)) }
    var phone by remember { mutableStateOf(false) }
    var pairing by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val version by HomeLights.version.collectAsState()
    val hue = remember(version) { HomeLights.hueLinked(context) }
    val ha = remember(version) { HomeLights.homeAssistantLinked(context) }
    var all by remember { mutableStateOf(TodayCache.allLights) }
    var shown by remember(version) { mutableStateOf(HomeLights.shown(context)) }
    LaunchedEffect(version) { if (hue || ha) all = HomeLights.all(context).also { TodayCache.allLights = it } }

    Dialog(onDismissRequest = { if (phone) phone = false else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .width(860.dp)
                    .panelIn().homePanel(look, RoundedCornerShape(18.dp))
                    .padding(horizontal = 30.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                // (the box has its widgets instead, chosen on Home itself: here is what they are told)
                val board = com.lumera.app.os.NeonOs.box
                PanelTitle(if (board) "What the widgets show" else "Today for ${profile.name}", look)
                PanelNote(if (board) "The town, the team and the lamps. Hold OK on a widget on Home to move it, change its size or add another." else "Everyday cards under the apps on Home. A card with nothing to say keeps out of the way.", look)
                if (!board) TodayOption("CARDS", look) {
                    TodayCard.entries.forEachIndexed { i, card ->
                        PanelButton((if (card in cards) "✓ " else "") + card.title, look, primary = card in cards, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier) {
                            cards = if (card in cards) cards - card else cards + card
                            HomeToday.set(context, profile.id, cards)
                        }
                    }
                    if (os) TodayExtra.cards.filter { it.byChoice }.forEach { card ->
                        val on = card.key in added
                        PanelButton((if (on) "✓ " else "") + card.title, look, primary = on) {
                            added = if (on) added - card.key else added + card.key
                            HomeToday.setAdded(context, profile.id, added)
                        }
                    }
                }
                TodayOption("WEATHER IN", look) {
                    PanelButton("TV's time zone", look, primary = place == null, modifier = if (board) Modifier.focusRequester(first) else Modifier) {
                        HomeWeather.setPlace(context, null); place = null; HomeToday.changed()
                    }
                    WeatherTowns.forEach { town ->
                        PanelButton(town, look, primary = place == town) {
                            scope.launch {
                                val found = HomeWeather.find(town, 1).firstOrNull()
                                if (found != null) {
                                    HomeWeather.setPlace(context, found); place = found.name; HomeToday.changed()
                                } else note = "No network to look up $town"
                            }
                        }
                    }
                    if (place != null && place !in WeatherTowns) PanelButton(place!!, look, primary = true) {}
                    PanelButton("Other…", look) { phone = true }
                }
                TodayOption("HOCKEY TEAM", look) {
                    HomeHockey.teams.forEach { (code, name) ->
                        PanelButton(name, look, primary = team == code) {
                            HomeHockey.setTeam(context, code); team = code; HomeToday.changed()
                        }
                    }
                }
                TodayOption("LIGHTS", look) {
                    if (hue) PanelButton("Hue linked  ✕", look) { HomeLights.forget(context, LightHub.Hue) }
                    else PanelButton(if (searching) "Looking…" else "Find Hue bridge", look, primary = true) {
                        if (searching) return@PanelButton
                        searching = true
                        scope.launch {
                            val ip = TodayCache.bridge ?: HomeLights.findHueBridge(context)?.also { TodayCache.bridge = it }
                            searching = false
                            if (ip == null) note = "No Hue bridge on this network" else pairing = ip
                        }
                    }
                    if (ha) PanelButton("Home Assistant linked  ✕", look) { HomeLights.forget(context, LightHub.HomeAssistant) }
                    else PanelButton("Home Assistant…", look) { phone = true }
                }
                if (all.isNotEmpty()) {
                    TodayOption("ON HOME", look) {
                        PanelButton("First ${HomeLights.MAX_SHOWN}", look, primary = shown.isEmpty()) { HomeLights.setShown(context, emptyList()) }
                        all.forEach { light ->
                            val on = light.key in shown
                            PanelButton((if (on) "✓ " else "") + light.name, look, primary = on) {
                                val next = if (on) shown - light.key else (shown + light.key).take(HomeLights.MAX_SHOWN)
                                HomeLights.setShown(context, next)
                            }
                        }
                    }
                }
                note?.let { PanelNote(it, look) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PanelButton("Done", look, primary = true, onClick = leaveOr(onDismiss))
                    PanelButton("Set up from phone", look) { phone = true }
                    Spacer(Modifier.weight(1f))
                    PanelNote("Back closes", look)
                }
            }
        }
    }
    pairing?.let { ip -> HuePairPanel(ip, onDone = { pairing = null; HomeToday.changed() }) }
    if (phone) TodayPhoneDialog(onDismiss = { phone = false; place = HomeWeather.place(context)?.name })
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

@Composable
private fun TodayOption(label: String, look: HomeLook, choices: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PanelNote(label, look, Modifier.width(110.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) { choices() }
    }
}

/** The QR code for the phone page: the town, and Home Assistant's address and token. */
@Composable
private fun TodayPhoneDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val manager = remember { TodaySetupServer.Manager() }
    var url by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(0) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        val info = manager.start(context.applicationContext) {
            saved++
            HomeToday.changed()
        }
        if (info == null) failed = true
        else {
            url = info.url
            qr = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.ui.profiles.qrCode(info.url) }?.asImageBitmap()
        }
    }
    DisposableEffect(Unit) { onDispose { manager.stop() } }
    TodayDialog(onDismiss, width = 640.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(190.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
                qr?.let { Image(it, contentDescription = "QR code", modifier = Modifier.fillMaxSize()) }
                    ?: Words(if (failed) "No network" else "…", 12.sp, color = Color.Black)
            }
            Spacer(Modifier.width(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PanelTitle("Set up from your phone", look)
                Words("Scan with the phone's camera, on the same Wi-Fi as the TV.", 12.sp, alpha = 0.8f)
                Words("The town for the weather, and Home Assistant's address and token.", 12.sp, alpha = 0.8f)
                url?.let { Words(it, 10.sp, alpha = 0.5f) }
                if (saved > 0) Words("✓ Saved on the TV", 12.sp, color = look.accent)
            }
        }
        PanelButton("Done", look, primary = true, modifier = Modifier.focusRequester(first), onClick = leaveOr(onDismiss))
    }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
}

/** Neon Tokyo OS: the place of a Today card still on its way, a faint pane of the card's size. */
@Composable
private fun TodayHold(width: androidx.compose.ui.unit.Dp, shape: androidx.compose.ui.graphics.Shape) {
    if (!com.lumera.app.os.NeonOs.active) {
        Box(Modifier.size(width, TodayHeight).graphicsLayer { alpha = 0.3f }.background(Color.White.copy(alpha = 0.16f), shape))
        return
    }
    // Neon Tokyo OS: a card on its way shows where its mark and lines will be, a slow sheen
    // crossing it, so it reads as coming rather than as an empty pane
    val sheen = androidx.compose.animation.core.rememberInfiniteTransition(label = "todayHold")
    val p by sheen.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1700, easing = androidx.compose.animation.core.LinearEasing)),
        label = "todayHoldSheen"
    )
    Box(
        Modifier
            .size(width, TodayHeight)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .drawBehind {
                val bar = Color.White.copy(alpha = 0.075f)
                val pad = 18.dp.toPx()
                val mark = 15.dp.toPx()
                drawCircle(bar, radius = mark, center = Offset(pad + mark, size.height / 2f))
                val x = pad + mark * 2f + 14.dp.toPx()
                drawRoundRect(bar, Offset(x, size.height * 0.3f), Size(size.width * 0.34f, 13.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(6.5.dp.toPx()))
                drawRoundRect(bar, Offset(x, size.height * 0.3f + 21.dp.toPx()), Size(size.width * 0.46f, 8.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                drawRoundRect(bar, Offset(x, size.height * 0.3f + 35.dp.toPx()), Size(size.width * 0.3f, 8.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
                val sx = -size.width * 0.4f + p * size.width * 1.8f
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent),
                        start = Offset(sx - size.width * 0.25f, 0f),
                        end = Offset(sx + size.width * 0.25f, size.height)
                    )
                )
            }
            .border(1.dp, Color.White.copy(alpha = 0.07f), shape)
    )
}
