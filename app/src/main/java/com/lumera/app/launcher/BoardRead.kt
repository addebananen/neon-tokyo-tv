package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lumera.app.album.AlbumActivity
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.Photo
import com.lumera.app.data.local.AddonDao
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.domain.continueWatching
import com.lumera.app.launcher.glass.DeepBlueTide
import com.lumera.app.os.OsNote
import com.lumera.app.os.prefsOf
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/*
 * What each of Home's widgets reads, and what OK does on it: the thing itself (the film, the lamp,
 * the picture), never a page of settings. Drawn by BoardFaces.kt, laid out by BoardRow.kt.
 */

/** A page a widget opens over Home. */
internal sealed class BoardPanel {
    data object Weather : BoardPanel()
    data object Sky : BoardPanel()
    data object Hockey : BoardPanel()
    data object Listen : BoardPanel()
    data object Note : BoardPanel()
    data class Hue(val ip: String) : BoardPanel()
}

/** What every widget is given: whose Home it is, what they are watching, and how it asks for more. */
internal class BoardRoom(
    val profile: HomeProfile,
    val watching: HomeWatching?,
    val sea: Boolean,
    /** Hockey stands on the board, so tonight's match belongs on the evening's line too. */
    val hockey: Boolean,
    /** In the gallery a widget with nothing of its own yet shows what it will be like. */
    val sample: Boolean = false,
    val change: (BoardItem) -> Unit = {},
    val open: (BoardPanel) -> Unit = {}
)

/** A widget ready to be drawn: its light, what lies on its glass, its face, and what OK does. */
internal class BoardFact(
    val color: Color,
    /** What TalkBack and the logs call it. */
    val label: String,
    val act: () -> Unit,
    val under: (@Composable BoxScope.(BoardSize) -> Unit)? = null,
    /** [under] covers all of it: a lit edge of its own, as the glass beside it has. */
    val whole: Boolean = false,
    val face: @Composable BoxScope.(BoardSize, Boolean) -> Unit
)

@Composable
internal fun boardFact(item: BoardItem, room: BoardRoom): BoardFact = when (item.kind) {
    BoardKind.Tonight -> tonightFact(room)
    BoardKind.Countdown -> countdownFact(item, room)
    BoardKind.Photo -> photoFact(item, room)
    BoardKind.Household -> householdFact(room)
    BoardKind.Note -> noteFact(room)
    BoardKind.City -> cityFact(item, room)
    BoardKind.Music -> musicFact(room)
    BoardKind.Lights -> lightsFact(item, room)
    BoardKind.Sky -> skyFact(room)
    BoardKind.Weather -> weatherFact(room)
    BoardKind.Hockey -> hockeyFact(room)
    // (a guest draws itself, see BoardRow)
    BoardKind.Extra -> BoardFact(Color.White, item.opts["key"].orEmpty(), {}) { size, _ ->
        BoardHush(Glyph.Note, TodayExtra.cards.firstOrNull { it.key == item.opts["key"] }?.title ?: "Widget", null, size)
    }
}

// ---- Tonight ----

@Composable
private fun tonightFact(room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val minute = rememberMinute()
    val hockey = if (HomeToday.demo) null else rememberHockey(room.hockey)
    val real = room.watching?.entries.orEmpty()
    val demo = TopShelfDemo.on || HomeBoard.demo || (room.sample && real.isEmpty())
    val entries = if (demo) BoardSamples.evening else real
    val evening = remember(entries, minute, hockey) {
        val match = hockey?.let { h -> HomeHockey.pick(h.games, h.team, minute) }?.game?.takeIf { it.coming }
        // (nothing begun yet: how late a film and an episode would make it, h14)
        Evening.of(entries, minute, match?.let { it.start to "${it.home.short} \u2013 ${it.away.short}" }).orAny()
    }
    val first = evening.picks.firstOrNull()?.entry
    return BoardFact(BoardWarm, "Tonight", act = {
        val id = room.watching?.profileId
        when {
            demo -> Unit
            first != null && id != null -> HomeWatchingSource.open(context, id, first)
            else -> HomeApps.open(context, HomeCatalog.NeonTokyo)
        }
    }) { size, focused -> TonightFace(evening, size, focused) }
}

// ---- Countdown ----

@Composable
private fun countdownFact(item: BoardItem, room: BoardRoom): BoardFact {
    val minute = rememberMinute()
    val c = remember(item.opts, minute) { Countdown.of(item.opts, minute) }
    val from = remember(item.opts, c.day) { Countdown.from(item.opts, c) }
    val turn = item.opts["turn"]?.toIntOrNull() ?: 0
    val photo = rememberPhotos().firstOrNull { it.id == item.opts["photo"] }
    return BoardFact(
        BoardWarm, "Countdown, ${c.count(0).first} ${c.count(0).second} ${c.name}",
        act = { room.change(item.with("turn", "${(turn + 1) % 3}")) },
        under = photo?.let { p -> { size -> BoardPicture(size, words = true) { m -> PhotoView(p, size, m) } } }, whole = photo != null
    ) { size, focused -> CountdownFace(c, from, turn, size, focused, photo != null) }
}

// ---- Photo ----

/** The album's pictures, read off the main thread the first time; empty until then. */
@Composable
internal fun rememberPhotos(): List<Photo> {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AlbumStore.load(context) } }
    val photos by AlbumStore.photos.collectAsState()
    return photos
}

/** Which of [ids] a photo widget [widget] shows in the [turn]th day or hour: each in its turn, another for every widget. */
internal fun photoOf(ids: List<String>, widget: String, turn: Long): String? {
    if (ids.isEmpty()) return null
    // (an order of its own that stays the same however many pictures come: by each id's own number)
    val order = ids.sortedBy { (it + "neon").hashCode() }
    return order[Math.floorMod(turn + widget.hashCode(), order.size.toLong()).toInt()]
}

@Composable
private fun photoFact(item: BoardItem, room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val photos = rememberPhotos()
    val minute = rememberMinute()
    val every = item.opts["every"] ?: "day"
    val turn = if (every == "hour") minute / 3_600_000L else dayOf(minute)
    val photo = remember(photos, turn, item.opts["photo"], item.id) {
        photos.firstOrNull { it.id == item.opts["photo"] } ?: photoOf(photos.map { it.id }, item.id, turn)?.let { id -> photos.first { it.id == id } }
    }
    // (the gallery shows what it will be, also before the first picture is sent)
    val example = photo == null && (room.sample || HomeBoard.demo)
    return BoardFact(
        photo?.let { Color(it.tone) } ?: Color(0xFF8FD0FF), "Photo",
        act = { AlbumActivity.open(context, "photos", add = photo == null) },
        under = if (photo != null) ({ size -> BoardPicture(size, words = false) { m -> PhotoView(photo, size, m) } })
        else if (example) ({ size -> BoardPicture(size, words = false) { m -> ExamplePhoto(m) } }) else null,
        whole = photo != null || example
    ) { size, _ ->
        if (photo == null && !example) BoardHush(Glyph.Picture, "Your own pictures", if (size == BoardSize.Small) "OK to send some" else "OK, and send some from the phone. Another one every day", size)
    }
}

/** A picture of the OS's own in a photo's place, where the gallery shows what one looks like on Home. */
@Composable
private fun ExamplePhoto(modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val picture by produceState<Bitmap?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                android.graphics.BitmapFactory.decodeResource(context.resources, com.lumera.app.R.drawable.home_style_nature, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2; inScaled = false })
            }.getOrNull()
        }
    }
    Box(modifier.background(Color(0xFF2A4A5E))) {
        picture?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
    }
}

/** [photo] filling [modifier], what it is about kept in view, read to the size it is drawn at. */
@Composable
private fun PhotoView(photo: Photo, size: BoardSize, modifier: Modifier) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val (w, h) = boardDims(size)
    val wide = with(density) { w.toPx() }
    val tall = with(density) { h.toPx() }
    val picture by produceState<Bitmap?>(null, photo.id, size) {
        value = withContext(Dispatchers.IO) {
            // (never larger than the file: a small picture is drawn from all it has)
            val k = maxOf(wide / photo.w, tall / photo.h).coerceAtMost(1f)
            AlbumRead.picture(photo, (photo.w * k).roundToInt().coerceAtLeast(1), (photo.h * k).roundToInt().coerceAtLeast(1))
        }
    }
    Box(modifier.background(Color(photo.tone).copy(alpha = 0.5f))) {
        picture?.let {
            Image(
                it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                alignment = BiasAlignment((photo.fx * 2f - 1f).coerceIn(-1f, 1f), (photo.fy * 2f - 1f).coerceIn(-1f, 1f))
            )
        }
    }
}

// ---- Everyone ----

@OptIn(ExperimentalCoroutinesApi::class)
private fun lastSeen(dao: AddonDao, people: List<HomeProfile>): Flow<List<Pair<Seen, ContinueEntry>>> =
    dao.getProfiles().distinctUntilChanged().flatMapLatest { all ->
        val pairs = people.mapNotNull { p -> HomeWatchingSource.match(p.name, all)?.let { p to it.id } }
        if (pairs.isEmpty()) return@flatMapLatest flowOf(emptyList())
        combine(pairs.map { (_, id) -> dao.getLastWatchedFlowOf(id) }) { rows ->
            rows.mapIndexedNotNull { i, row ->
                val (who, id) = pairs[i]
                val last = row.firstOrNull() ?: return@mapIndexedNotNull null
                val e = continueWatching(listOf(last.copy(watched = false))).firstOrNull() ?: return@mapIndexedNotNull null
                Seen(who, e.name, episodeLabel(e), last.lastWatched, profileId = id) to e
            }.sortedByDescending { it.first.at }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

@Composable
private fun householdFact(room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val minute = rememberMinute()
    val people by HomeProfiles.get(context).profiles.collectAsState()
    val flow = remember(people) {
        lastSeen(EntryPointAccessors.fromApplication(context.applicationContext, HomeWatchingEntryPoint::class.java).dao(), people)
    }
    val real by flow.collectAsStateWithLifecycle(initialValue = null)
    val seen = if (HomeBoard.demo || (room.sample && real.isNullOrEmpty())) BoardSamples.seen(room.profile, minute) else real.orEmpty().map { it.first }
    return BoardFact(Color(0xFF9FC4FF), "Everyone", act = {
        // (what somebody else saw last, opened as one's own)
        val list = real.orEmpty()
        val other = list.firstOrNull { it.first.who.id != room.profile.id } ?: list.firstOrNull()
        val me = room.watching?.profileId ?: other?.first?.profileId
        if (other != null && me != null) HomeWatchingSource.open(context, me, other.second) else HomeApps.open(context, HomeCatalog.NeonTokyo)
    }) { size, _ -> HouseholdFace(seen, minute, size) { who, d -> BoardPerson(who, d) } }
}

/** [who]'s face at [d], its letter in step with it. */
@Composable
private fun BoardPerson(who: HomeProfile, d: androidx.compose.ui.unit.Dp) {
    val letter = androidx.compose.ui.unit.TextUnit(d.value * 0.44f, androidx.compose.ui.unit.TextUnitType.Sp)
    if (!who.id.startsWith("sample")) { ProfileFace(who, Modifier.size(d), letterSize = letter); return }
    // (the gallery's made-up people have no place on the box, and so no colour of their own)
    val c = faceColours(who.id.last() - '0')
    Box(Modifier.size(d).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.first, c.second)), androidx.compose.foundation.shape.CircleShape), contentAlignment = androidx.compose.ui.Alignment.Center) {
        BoardWords(who.name.take(1), d.value * 0.44f, bold = true)
    }
}

// ---- Note ----

/** The one note of the home: whoever is on Home reads it, whoever wrote it. */
internal object HomeNote {
    private const val PREFS = "neon_home_note"
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun get(context: Context, people: List<HomeProfile>): BoardNote? {
        val p = context.prefsOf(PREFS)
        val words = p.getString("words", null)?.takeIf { it.isNotBlank() } ?: return null
        return BoardNote(words, people.firstOrNull { it.id == p.getString("who", null) }, p.getLong("at", 0L))
    }

    fun write(context: Context, words: String?, who: HomeProfile) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (words.isNullOrBlank()) clear() else putString("words", words.trim()).putString("who", who.id).putLong("at", System.currentTimeMillis())
        }.apply()
        _version.value += 1
    }

    /** The signs a note takes beside letters and spaces. */
    const val SIGNS = ".,!?:0123456789"
    const val MOST = 90
}

@Composable
private fun noteFact(room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val minute = rememberMinute()
    val people by HomeProfiles.get(context).profiles.collectAsState()
    val version by HomeNote.version.collectAsState()
    val real = remember(version, people) { HomeNote.get(context, people) }
    val note = if (HomeBoard.demo || (room.sample && real == null)) BoardSamples.note(room.profile, minute) else real
    val ink = note?.who?.let { faceLight(it) } ?: Color(0xFF8FD0FF)
    return BoardFact(ink, "Note", act = { room.open(BoardPanel.Note) }) { size, _ ->
        NoteFace(note, ink, maxOf(minute, note?.at ?: 0L), size) { who, d -> BoardPerson(who, d) }
    }
}

// ---- City ----

@Composable
private fun cityFact(item: BoardItem, room: BoardRoom): BoardFact {
    val minute = rememberMinute()
    val city = BoardCity.of(item.opts["city"])
    val now = remember(city, minute) { CityNow.of(city, minute) }
    // OK looks in on it: for a few seconds Home's own sea has that city's light (its tools change
    // the city; h14: an idle press turned Tokyo into Paris for good)
    var looks by remember { mutableStateOf(0) }
    LaunchedEffect(looks) { if (looks > 0) { delay(DeepBlueTide.VISIT_MS); looks = 0 } }
    val evening = rememberSky(room.sea)?.up == false
    return BoardFact(
        skyColours(now.sun, now.rising).last(), "${city.title}, ${now.clock}",
        act = {
            // (once more: back home at once)
            if (looks > 0) { looks = 0; DeepBlueTide.home() }
            else { looks = 1; if (room.sea) DeepBlueTide.visit(now.look) }
        },
        // (a noon sky at midnight outshone the whole of Home)
        under = { size -> CityView(now, size, dim = if (evening && now.sun > 0) 0.24f else 0f) },
        whole = true
    ) { size, _ -> CityFace(now, size, looking = looks > 0, sea = room.sea) }
}

// ---- Now playing ----

@Composable
private fun musicFact(room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val demo = HomeToday.demo || HomeBoard.demo
    val (player, real) = rememberMusic(!demo)
    val sampled = remember { TodayDemo.track() }
    val track = if (demo || (room.sample && real == null)) sampled else real
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val allowed = demo || produceState(TodayCache.listening ?: true, real) {
        value = withContext(Dispatchers.IO) { NowPlaying.allowed(context) }.also { TodayCache.listening = it }
    }.value
    // (OK shows as done at the press; the player says the same a moment later)
    var pressed by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(real?.playing) { pressed = null }
    LaunchedEffect(pressed) { if (pressed != null) { delay(2_500); pressed = null } }
    val playing = pressed ?: (track?.playing == true)
    fun share(): Float? = track?.takeIf { it.duration > 0 && it.positionAt > 0 }?.let { it.positionNow().toFloat() / it.duration }
    var at by remember(track?.title, track?.positionAt) { mutableStateOf(share()) }
    LaunchedEffect(track?.title, track?.positionAt, playing) {
        if (playing && !demo) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { at = share(); delay(1_000) } }
    }
    val art = track?.art
    val cover: (@Composable (Modifier) -> Unit)? = art?.let { a -> { m -> Image(a.asImageBitmap(), null, m, contentScale = ContentScale.Crop) } }
    return BoardFact(
        appColor(track?.packageName, Color(0xFFB79CFF)), "Now playing${track?.let { ", ${it.title}" } ?: ""}",
        act = {
            when {
                !allowed -> room.open(BoardPanel.Listen)
                real != null -> { pressed = !playing; player.toggle() }
                HomeApps.isInstalled(context, HomeCatalog.Spotify) -> HomeApps.open(context, HomeCatalog.Spotify)
                else -> HomeApps.open(context, HomeCatalog.YtMusic)
            }
        },
        under = if (track == null) null else { size ->
            if (size != BoardSize.Small) Box(
                Modifier.fillMaxHeight().width(boardDims(size).second).background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = androidx.compose.ui.Alignment.Center
            ) {
                if (cover != null) cover(Modifier.matchParentSize())
                else NeonGlyph(Glyph.Note, Color.White.copy(alpha = 0.7f), Modifier.width(boardDims(size).second * 0.42f).fillMaxHeight(0.42f), plain = true)
            }
        }
    ) { size, _ ->
        if (track == null) BoardHush(Glyph.Note, "Nothing plays", if (size == BoardSize.Small) null else "OK opens your music", size)
        else BoardMusicFace(track, at, size, playing, cover)
    }
}

// ---- Lights ----

@Composable
private fun lightsFact(item: BoardItem, room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val demo = HomeToday.demo || HomeBoard.demo
    var bump by remember { mutableStateOf(0) }
    val state = if (demo) remember { LightsState(TodayDemo.lights, true, null) } else rememberLights(true, bump)
    val sampled = room.sample && state.lights.isEmpty()
    val base = if (sampled) TodayDemo.lights else state.lights
    val lamps = remember(scope) {
        LampsAtOnce(scope, { l -> OsNote.say(context, "${l.name} didn\u2019t answer") }) { l, on, b, t -> if (demo) true else HomeLights.set(context, l, on, b, t) }
    }
    LaunchedEffect(state.lights) { if (!demo) lamps.told(state.lights) }
    val lights = base.map { lamps.shown(it) }
    val only = item.opts["lamp"]
    val lit = lights.firstOrNull { it.on && it.reachable }
    return BoardFact(lit?.let { lampColour(it) } ?: Color(0xFFFFC98A), "Lights", act = {
        when {
            base.isEmpty() && state.bridge != null -> room.open(BoardPanel.Hue(state.bridge))
            base.isEmpty() -> bump += 1
            item.size == BoardSize.Small -> {
                val one = lights.firstOrNull { it.key == only } ?: lit ?: lights.first()
                lamps.ask(one, one.copy(on = !one.on), on = !one.on)
            }
            // (one press puts the home out; with everything out it puts it on again)
            else -> {
                val on = lights.none { it.on && it.reachable }
                lights.filter { it.reachable && it.on != on }.forEach { l -> lamps.ask(l, l.copy(on = on), on = on) }
            }
        }
    }) { size, _ ->
        if (lights.isEmpty()) BoardHush(
            Glyph.Bulb, if (state.bridge != null) "A Hue bridge is here" else "No lamps yet",
            if (state.bridge != null) "OK to link it" else if (size == BoardSize.Small) null else "Hue and Home Assistant are linked in Settings", size
        ) else LightsFace(lights, size, only)
    }
}

// ---- Sky, weather, hockey ----

@Composable
internal fun rememberSky(sea: Boolean): SkyDay? {
    val minute = rememberMinute()
    val changes = DeepBlueTide.changes.intValue
    return if (changes >= 0 && (DeepBlueTide.placeKnown || HomeToday.demo || HomeBoard.demo)) remember(minute, sea, changes) { OsSky.today(minute, sea) } else null
}

@Composable
private fun skyFact(room: BoardRoom): BoardFact {
    // (the sun's town is the weather's, read with it)
    if (!HomeToday.demo) rememberForecast(true)
    val sky = rememberSky(room.sea)
    return BoardFact(sky?.let { OsSky.colour(it.look) } ?: Color(0xFFFFC98A), "Sky", act = { if (sky != null) room.open(BoardPanel.Sky) }) { size, _ ->
        if (sky != null) BoardSkyFace(sky, size) else BoardHush(Glyph.Sun, "The sky", if (size == BoardSize.Small) null else "Finding where home is", size)
    }
}

@Composable
internal fun boardForecast(): Forecast? = if (HomeToday.demo || HomeBoard.demo) remember { TodayDemo.forecast(System.currentTimeMillis()) } else rememberForecast(true)

@Composable
private fun weatherFact(room: BoardRoom): BoardFact {
    val minute = rememberMinute()
    val real = boardForecast()
    val f = real ?: if (room.sample) remember { TodayDemo.forecast(System.currentTimeMillis()) } else null
    return BoardFact(f?.let { weatherColor(it.now.kind, it.now.day) } ?: Color(0xFF8FD0FF), "Weather", act = { if (real != null) room.open(BoardPanel.Weather) }) { size, _ ->
        if (f != null) BoardWeatherFace(f, minute, size) else BoardHush(Glyph.Cloud, "The weather", if (size == BoardSize.Small) "Not in yet" else "It comes as soon as the box is online", size)
    }
}

@Composable
internal fun boardHockey(): HockeyState? =
    if (HomeToday.demo || HomeBoard.demo) remember { HockeyState(TodayDemo.games(System.currentTimeMillis()), HomeHockey.DEFAULT_TEAM) } else rememberHockey(true)

@Composable
private fun hockeyFact(room: BoardRoom): BoardFact {
    val minute = rememberMinute()
    val real = boardHockey()
    val state = real ?: if (room.sample) remember { HockeyState(TodayDemo.games(System.currentTimeMillis()), HomeHockey.DEFAULT_TEAM) } else null
    val now = remember(state, minute) { state?.let { HomeHockey.pick(it.games, it.team, minute) } }
    val coming = remember(state, minute) { state?.games.orEmpty().filter { it.coming && it.start > minute && (it.home.code == state?.team || it.away.code == state?.team) }.sortedBy { it.start } }
    return BoardFact(now?.let { teamColour(it.team) } ?: Color(0xFFFF6B78), "Hockey", act = { if (real != null) room.open(BoardPanel.Hockey) }) { size, _ ->
        if (now != null) BoardHockeyFace(now, coming, minute, size) { team, m -> TeamBadge(team, m) }
        else BoardHush(Glyph.Match, "No match ahead", if (size == BoardSize.Small) null else "The season\u2019s next one shows here", size)
    }
}

/** Made-up evenings and people: the emulator's shots, and what the gallery shows of a widget with nothing in it yet. */
internal object BoardSamples {
    private const val H = 3_600_000L
    val evening: List<ContinueEntry> get() = TopShelfDemo.entries.let { listOf(it[3], it[0], it[1]) }

    fun seen(me: HomeProfile, now: Long) = listOf(
        Seen(HomeProfile("sample1", "Sara", HomeStyle.DeepBlue), "Bridgerton", "S3 \u00B7 E4", now - 2 * H),
        Seen(me, "Slow Horses", "S4 \u00B7 E2", now - 26 * H),
        Seen(HomeProfile("sample2", "Leo", HomeStyle.DeepBlue), "Spirited Away", null, now - 74 * H),
    )

    fun note(me: HomeProfile, now: Long) = BoardNote("Pizza in the fridge. Home at nine, start without me", me, now - 70 * 60_000L)
}
