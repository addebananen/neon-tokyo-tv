package com.lumera.app.launcher

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
    /** The week ahead, out of every calendar linked ([AgendaPage]). */
    data object Agenda : BoardPanel()
    data object Listen : BoardPanel()
    data object Note : BoardPanel()
    /** What the last seven days held ([WeekPage]). */
    data object Week : BoardPanel()
    /** What there is time for tonight ([EveningPage]). */
    data object Evening : BoardPanel()
    /** A Home of one's own from three questions ([StartPage]). */
    data object Start : BoardPanel()
    /** The note for the one on Home, to read and answer ([MailPage]). */
    data object Mail : BoardPanel()
    /** When to call the city of the widget [id] ([HoursPage]). */
    data class Hours(val id: String) : BoardPanel()
    /** Who lives in the city of the widget [id]. */
    data class Who(val id: String) : BoardPanel()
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
    /** An answer just given, said where the note was. */
    val said: BoardSaid? = null,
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
    BoardKind.Week -> weekFact(room)
    BoardKind.Note -> noteFact(item, room)
    BoardKind.City -> cityFact(item, room)
    BoardKind.Music -> musicFact(room)
    BoardKind.Lights -> lightsFact(item, room)
    BoardKind.Sky -> skyFact(room)
    BoardKind.Weather -> weatherFact(room)
    BoardKind.Hockey -> hockeyFact(room)
    BoardKind.Agenda -> agendaFact(room)
    // (a guest draws itself, see BoardRow)
    BoardKind.Extra -> BoardFact(Color.White, item.opts["key"].orEmpty(), {}) { size, _ ->
        BoardHush(Glyph.Note, TodayExtra.cards.firstOrNull { it.key == item.opts["key"] }?.title ?: "Widget", null, size)
    }
}

// ---- Tonight ----

@Composable
private fun tonightFact(room: BoardRoom): BoardFact {
    val evening = rememberEvening(room)
    // (OK asks what there is time for: the whole evening on one line, the last thing watched under
    // the hand, so OK once more starts it)
    return BoardFact(BoardWarm, "Tonight", act = { room.open(BoardPanel.Evening) }) { size, focused -> TonightFace(evening, size, focused) }
}

/** The evening's things as [room] has them, from this minute on. */
@Composable
internal fun rememberEvening(room: BoardRoom): Evening {
    val minute = rememberMinute()
    val hockey = if (HomeToday.demo) null else rememberHockey(room.hockey)
    val real = room.watching?.entries.orEmpty()
    val saved = room.watching?.saved.orEmpty()
    val entries = if (TopShelfDemo.on || HomeBoard.demo || (room.sample && real.isEmpty() && saved.isEmpty())) BoardSamples.evening else real
    return remember(entries, saved, minute, hockey) {
        val match = hockey?.let { h -> HomeHockey.pick(h.games, h.team, minute) }?.game?.takeIf { it.coming && (entries.isNotEmpty() || saved.isNotEmpty()) }
        // (a game alone is no evening's line: its own widget says it already, h20)
        // (nothing begun yet: how late a film and an episode would make it, h14)
        Evening.of(entries, minute, match?.let { it.start to "${it.home.short} \u2013 ${it.away.short}" }, saved).orAny()
    }.let { e ->
        // (the moon stands on the widget's own line too, once somebody has said when they go to bed)
        val context = LocalContext.current
        val kept by HomeBoard.version.collectAsState()
        val bed = remember(kept, room.profile.id, minute) { HomeBoard.bed(context, room.profile.id)?.let { Bedtime.next(it, minute) } }
        remember(e, bed) { if (bed == null) e else e.copy(bed = bed) }
    }
}

/** [pick]'s own picture, or the sign of what it is while it has none. */
@Composable
internal fun EveningArt(pick: EveningPick, modifier: Modifier) {
    Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        NeonGlyph(if (pick.series || pick.title == "An episode") Glyph.Tv else Glyph.Clapper, Color.White.copy(alpha = 0.72f), Modifier.size(34.dp), plain = true)
        if (pick.art != null) coil.compose.AsyncImage(pick.art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.4f))
    }
}

/** The box's own sleep timer, set to an hour rather than for a while: the Control Center keeps it. */
internal object SleepAt {
    /** Turns the box off at [at] (null: not at all); false when nothing could be set. */
    fun set(at: Long?): Boolean = com.lumera.app.overlay.NeonOverlayService.sleepIn(if (at == null) 0 else ((at - System.currentTimeMillis() + 30_000L) / 60_000L).toInt().coerceAtLeast(1))

    /** It is set to [at], give or take two minutes. */
    fun isAt(at: Long): Boolean = com.lumera.app.overlay.NeonOverlayService.sleepsIn()?.let { left -> kotlin.math.abs(System.currentTimeMillis() + left - at) < 2 * 60_000L } == true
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
        under = photo?.let { p -> { size -> BoardPicture(size, words = true) { m -> PrintView(remember(p) { p.print() }, boardDims(size), m) } } }, whole = photo != null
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
internal fun photoOf(ids: List<String>, widget: String, turn: Long): String? = photosOf(ids, widget, turn, 1).firstOrNull()

/** The [turn]th one and the ones it had before it, [most] in all: a new one comes in first and the others move along. */
internal fun photosOf(ids: List<String>, widget: String, turn: Long, most: Int): List<String> {
    if (ids.isEmpty()) return emptyList()
    // (an order of its own that stays the same however many pictures come: by each id's own number)
    val order = ids.sortedBy { (it + "neon").hashCode() }
    return (0 until minOf(most, order.size)).map { order[Math.floorMod(turn - it + widget.hashCode(), order.size.toLong()).toInt()] }
}

/** One picture for a widget: how it is shaped, what it is about, its light until it is read, and how it is read. */
private class Print(val key: String, val shape: Float, val fx: Float, val fy: Float, val tone: Color, val small: (Context) -> Bitmap? = { null }, val read: (wide: Int, tall: Int) -> Bitmap?)

/**
 * The pictures the widgets have read, the last few of them: a widget that changes size, or one that
 * comes back as Home does, draws what is known at once and never a dark pane while a file is read.
 */
private object PrintsKept {
    private val kept = com.lumera.app.os.OsMemory.keep(object : android.util.LruCache<String, Bitmap>(28 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024 + 1 })
    // (the largest there is of each, whatever it was read for)
    private val any = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun at(print: String, wide: Int, tall: Int): Bitmap? = kept.get("$print@$wide$tall")
    fun some(print: String): Bitmap? = any[print]?.let { kept.get(it) }
    fun keep(print: String, wide: Int, tall: Int, b: Bitmap) {
        val key = "$print@$wide$tall"
        kept.put(key, b)
        if ((some(print)?.width ?: 0) <= b.width) any[print] = key
    }
}

private fun Photo.print() = Print(id, w.toFloat() / h, fx, fy, Color(tone), small = { c -> AlbumStore.thumb(c, this).takeIf { it.exists() }?.let { android.graphics.BitmapFactory.decodeFile(it.path) } }) { wide, tall ->
    // (never larger than the file: a small picture is drawn from all it has)
    val k = maxOf(wide.toFloat() / w, tall.toFloat() / h).coerceAtMost(1f)
    AlbumRead.picture(this, (w * k).roundToInt().coerceAtLeast(1), (h * k).roundToInt().coerceAtLeast(1))
}

/** Pictures of the OS's own in the photos' place, where the gallery shows what they look like on Home. */
private fun examples(context: Context): List<Print> = listOf<Pair<Int, Float>>(
    com.lumera.app.R.drawable.home_style_nature to 1.5f, com.lumera.app.R.drawable.home_style_icelake to 1.78f, com.lumera.app.R.drawable.home_style_aurora to 1.33f
).map { (res, shape) ->
    Print("example$res", shape, 0.5f, 0.5f, Color(0xFF2A4A5E)) { _, _ ->
        android.graphics.BitmapFactory.decodeResource(context.resources, res, android.graphics.BitmapFactory.Options().apply { inSampleSize = 2; inScaled = false })
    }
}

@Composable
private fun photoFact(item: BoardItem, room: BoardRoom): BoardFact {
    val context = LocalContext.current
    val photos = rememberPhotos()
    val minute = rememberMinute()
    val every = item.opts["every"] ?: "day"
    val turn = if (every == "hour") minute / 3_600_000L else dayOf(minute)
    val mine = remember(photos, turn, item.opts["photo"], item.id) {
        val picked = listOfNotNull(item.opts["photo"]?.takeIf { p -> photos.any { it.id == p } })
        (picked + photosOf(photos.map { it.id }, item.id, turn, MOST_PRINTS)).distinct().mapNotNull { id -> photos.firstOrNull { it.id == id } }
    }
    val photo = mine.firstOrNull()
    // (the gallery shows what it will be, also before the first picture is sent)
    val example = photo == null && (room.sample || HomeBoard.demo)
    val prints = remember(mine, example) { if (example) examples(context.applicationContext) else mine.map { it.print() } }
    // (the only one, in the wide frame: whole beside a word that there is room for more)
    fun alone(size: BoardSize) = mine.size == 1 && size == BoardSize.Wide && item.size == BoardSize.Wide
    return BoardFact(
        photo?.let { Color(it.tone) } ?: Color(0xFF8FD0FF), "Photo",
        act = { AlbumActivity.open(context, "photos", add = photo == null) },
        under = if (prints.isEmpty()) null else ({ size ->
            if (alone(size)) BoardPicture(size, words = true) { m -> PrintView(prints.first(), boardDims(size), m) }
            else PrintRow(prints.map { it.key to it.shape }, size, item.size) { i, dims -> PrintView(prints[i], dims, Modifier.fillMaxSize()) }
        }),
        whole = prints.isNotEmpty()
    ) { size, _ ->
        if (prints.isEmpty()) BoardHush(Glyph.Picture, "Your own pictures", if (size == BoardSize.Small) "OK to send some" else "OK, and send some from the phone. Another one every day", size)
        else if (alone(size)) Box(Modifier.fillMaxHeight().width(170.dp)) { BoardHush(Glyph.Picture, "One so far", "OK for more", size) }
    }
}

/** [print] filling [modifier], what it is about kept in view, read to fill [dims]. */
@Composable
private fun PrintView(print: Print, dims: Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp>, modifier: Modifier) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val wide = with(density) { dims.first.roundToPx() }
    val tall = with(density) { dims.second.roundToPx() }
    val context = LocalContext.current.applicationContext
    var picture by remember(print.key) { mutableStateOf(PrintsKept.at(print.key, wide, tall) ?: PrintsKept.some(print.key)) }
    LaunchedEffect(print.key, wide, tall) {
        PrintsKept.at(print.key, wide, tall)?.let { picture = it; return@LaunchedEffect }
        // (the album's own small copy first: it is read in a blink)
        if (picture == null) picture = withContext(Dispatchers.IO) { runCatching { print.small(context) }.getOrNull() }
        withContext(Dispatchers.IO) { runCatching { print.read(wide, tall) }.getOrNull() }?.let { PrintsKept.keep(print.key, wide, tall, it); picture = it }
    }
    Box(modifier.background(print.tone.copy(alpha = 0.5f))) {
        picture?.let {
            Image(
                it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop,
                alignment = BiasAlignment((print.fx * 2f - 1f).coerceIn(-1f, 1f), (print.fy * 2f - 1f).coerceIn(-1f, 1f))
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

/** What each of [people] watched last, for "Who's watching?": the newest first, empty until it is read. */
@Composable
internal fun rememberLastSeen(people: List<HomeProfile>): List<Seen> {
    val context = LocalContext.current
    val minute = rememberMinute()
    if (HomeBoard.demo) return people.firstOrNull()?.let { BoardSamples.seen(it, minute) }.orEmpty()
    val flow = remember(people) { lastSeen(EntryPointAccessors.fromApplication(context.applicationContext, HomeWatchingEntryPoint::class.java).dao(), people) }
    val real by flow.collectAsStateWithLifecycle(initialValue = null)
    return real.orEmpty().map { it.first }
}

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
internal fun BoardPerson(who: HomeProfile, d: androidx.compose.ui.unit.Dp) {
    val letter = androidx.compose.ui.unit.TextUnit(d.value * 0.44f, androidx.compose.ui.unit.TextUnitType.Sp)
    if (!who.id.startsWith("sample")) { ProfileFace(who, Modifier.size(d), letterSize = letter); return }
    // (the gallery's made-up people have no place on the box, and so no colour of their own)
    val c = faceColours(who.id.last() - '0')
    Box(Modifier.size(d).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.first, c.second)), androidx.compose.foundation.shape.CircleShape), contentAlignment = androidx.compose.ui.Alignment.Center) {
        BoardWords(who.name.take(1), d.value * 0.44f, bold = true)
    }
}

// ---- The week ----

/** The last seven days of whoever is on Home, as they are now. */
@Composable
internal fun rememberWeek(room: BoardRoom): List<WeekDay> {
    val context = LocalContext.current
    val version by HomeWeek.version.collectAsState()
    val today = WeekRules.day(rememberMinute())
    val real = remember(version, today, room.profile.id) { HomeWeek.get(context, room.profile.id) }
    return remember(real, today, room.sample) { WeekRules.week(if (HomeBoard.demo || (room.sample && real.sumOf { it.seconds } < 3600)) BoardSamples.week(today) else real, today) }
}

/** What those days went to by name, as far as it was told. */
@Composable
internal fun rememberWeekNames(room: BoardRoom): List<WeekName> {
    val context = LocalContext.current
    val version by HomeWeek.version.collectAsState()
    val today = WeekRules.day(rememberMinute())
    return remember(version, today, room.profile.id) { if (HomeBoard.demo) BoardSamples.names(today) else HomeWeek.names(context, room.profile.id) }
}

@Composable
private fun weekFact(room: BoardRoom): BoardFact {
    val days = rememberWeek(room)
    return BoardFact(
        days.flatMap { it.bits }.groupBy { it.kind }.maxByOrNull { (_, b) -> b.sumOf { it.seconds } }?.key?.light ?: BoardWarm, "This week",
        act = { room.open(BoardPanel.Week) }, under = { size -> WeekView(days, size) }, whole = true
    ) { size, _ -> WeekFace(days, size) }
}

// ---- Note ----

/**
 * The one note of the home: whoever is on Home reads it, whoever wrote it. One written to somebody
 * is theirs alone: it waits first on their Home, wherever they keep their widgets, until they have
 * read it, and then the one who wrote it sees that they have.
 */
internal object HomeNote {
    private const val PREFS = "neon_home_note"
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()
    /** A note for the one on Home, for the emulator's shots. */
    var demoMail = false
        set(value) { field = value; _version.value += 1 }

    fun get(context: Context, people: List<HomeProfile>): BoardNote? {
        val p = context.prefsOf(PREFS)
        val words = p.getString("words", null)?.takeIf { it.isNotBlank() } ?: return null
        fun who(key: String) = people.firstOrNull { it.id == p.getString(key, null) }
        return BoardNote(words, who("who"), p.getLong("at", 0L), who("to"), p.getLong("read", 0L), p.getString("re", null))
    }

    /** The one that waits for [me], as the emulator's shots or the home's own have it. */
    fun mail(context: Context, people: List<HomeProfile>, me: HomeProfile, now: Long): BoardNote? = if (demoMail) BoardSamples.mail(me, now) else get(context, people)

    /** [words] back to whoever wrote [note], with what they answer: it waits on their Home as any note to them does. */
    fun answer(context: Context, note: BoardNote, words: String, me: HomeProfile) {
        val to = note.who
        if (demoMail || to == null) { read(context); return }
        change(context) { putString("words", words.trim()).putString("who", me.id).putString("to", to.id).putString("re", note.words).putLong("at", System.currentTimeMillis()).remove("read") }
    }

    /** Whom it is, or the next one will be, for: a profile's id, null for everyone. */
    fun to(context: Context): String? = context.prefsOf(PREFS).getString("to", null)

    /** A note written to [profileId] that they have not read yet. */
    fun waits(context: Context, profileId: String): Boolean = demoMail || context.prefsOf(PREFS).let { p ->
        !p.getString("words", null).isNullOrBlank() && p.getString("to", null) == profileId && p.getLong("read", 0L) == 0L
    }

    fun write(context: Context, words: String?, who: HomeProfile) = change(context) {
        if (words.isNullOrBlank()) clear()
        else putString("words", words.trim()).putString("who", who.id).putLong("at", System.currentTimeMillis()).remove("read").remove("re")
    }

    /** The next one it can be for: everyone, then each of [others]. A note already read by one waits again for the next. */
    fun turn(context: Context, others: List<String>, step: Int) {
        val all = listOf<String?>(null) + others
        val next = all[Math.floorMod(all.indexOf(to(context)).coerceAtLeast(0) + step, all.size)]
        change(context) { if (next == null) remove("to") else putString("to", next); remove("read") }
    }

    fun read(context: Context) {
        if (demoMail) { demoMail = false; return }
        change(context) { putLong("read", System.currentTimeMillis()) }
    }

    private fun change(context: Context, how: android.content.SharedPreferences.Editor.() -> Unit) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(how).apply()
        _version.value += 1
    }

    /** The signs a note takes beside letters and spaces. */
    const val SIGNS = ".,!?:0123456789"
    const val MOST = 90
}

/** "Sent to Sara", with what was said, where her note stood. */
@Composable
private fun saidFact(said: BoardSaid): BoardFact = BoardFact(faceLight(said.to), "Sent to ${said.to.name}", act = {}) { _, _ -> SaidFace(said) { who, d -> BoardPerson(who, d) } }

@Composable
private fun noteFact(item: BoardItem, room: BoardRoom): BoardFact {
    val context = LocalContext.current
    // (what was sent stands until the tile is gone: the note under it is one's own by then, and
    // would be read for a moment as if somebody had written it, h17)
    val sent = remember { arrayOfNulls<BoardSaid>(1) }
    if (room.said != null) sent[0] = room.said
    if (item.id == BoardUi.MAIL) sent[0]?.let { said ->
        HomeNote.version.collectAsState().value
        if (room.said != null || !HomeNote.waits(context, room.profile.id)) return saidFact(said)
        sent[0] = null
    }
    val minute = rememberMinute()
    val people by HomeProfiles.get(context).profiles.collectAsState()
    val version by HomeNote.version.collectAsState()
    val real = remember(version, people) { HomeNote.get(context, people) }
    val mail = item.id == BoardUi.MAIL
    // (drawn as it was while it leaves, once it is read)
    val kept = remember { arrayOfNulls<BoardNote>(1) }
    val note = when {
        mail && (HomeNote.demoMail || kept[0]?.who?.id?.startsWith("sample") == true) -> BoardSamples.mail(room.profile, minute)
        HomeBoard.demo || (room.sample && real == null) -> BoardSamples.note(room.profile, minute)
        else -> real
    }
    if (mail) kept[0] = note
    val ink = note?.who?.let { faceLight(it) } ?: Color(0xFF8FD0FF)
    val hidden = !mail && note?.to != null && note.to.id != room.profile.id && note.who?.id != room.profile.id
    return BoardFact(ink, if (mail) "A note for you" else "Note", act = {
        room.open(if (mail) BoardPanel.Mail else BoardPanel.Note)
    }) { size, focused ->
        NoteFace(note, ink, maxOf(minute, note?.at ?: 0L), size, mail = mail, mine = mail || note?.to?.id == room.profile.id, hidden = hidden, focused = focused) { who, d -> BoardPerson(who, d) }
    }
}

// ---- City ----

@Composable
private fun cityFact(item: BoardItem, room: BoardRoom): BoardFact {
    val minute = rememberMinute()
    val city = BoardCity.of(item.opts["city"])
    val now = remember(city, minute) { CityNow.of(city, minute) }
    // (a city means somebody: the name of whoever lives there, and whether it is an hour to ring them)
    val who = item.opts["who"]?.takeIf { it.isNotBlank() }
    val context = LocalContext.current
    val told by HomeCalls.version.collectAsState()
    val call = remember(told, item.id, room.profile.id, minute) { HomeCalls.of(context, HomeCalls.keyOf(room.profile.id, item.id))?.takeIf { it.at > minute && !room.sample } }
    val evening = rememberSky(room.sea)?.up == false
    return BoardFact(
        skyColours(now.sun, now.rising).last(), listOfNotNull(who, city.title, now.clock).joinToString(", "),
        // OK: the day here and there on one page, and the hour that is good for both (HoursPage; the
        // sea takes that hour's light as it closes)
        act = { room.open(BoardPanel.Hours(item.id)) },
        // (a noon sky at midnight outshone the whole of Home)
        under = { size -> CityView(now, size, dim = if (evening && now.sun > 0) 0.24f else 0f, home = who != null) },
        whole = true
    ) { size, _ -> CityFace(now, size, who = who, call = call?.let { HomeCalls.said(it, minute) }) }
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
    // (until the box knows its own town, Stockholm's: a card that only said it was looking stood
    // there for as long as the box was offline)
    return if (changes >= 0) remember(minute, sea, changes) { OsSky.today(minute, sea) } else null
}

@Composable
private fun skyFact(room: BoardRoom): BoardFact {
    // (the sun's town is the weather's, read with it)
    if (!HomeToday.demo) rememberForecast(true)
    val sky = rememberSky(room.sea)
    return BoardFact(sky?.let { OsSky.colour(it.look) } ?: Color(0xFFFFC98A), "Sky", act = { if (sky != null) room.open(BoardPanel.Sky) }) { size, _ ->
        if (sky != null) BoardSkyFace(sky, size) else BoardHush(Glyph.Sun, "The sky", if (size == BoardSize.Small) null else "In a moment", size)
    }
}

@Composable
internal fun boardForecast(): Forecast? = if (HomeToday.demo || HomeBoard.demo) remember { TodayDemo.forecast(System.currentTimeMillis()) } else rememberForecast(true)

@Composable
private fun weatherFact(room: BoardRoom): BoardFact {
    val minute = rememberMinute()
    val real = boardForecast()
    val f = real ?: if (room.sample) remember { TodayDemo.forecast(System.currentTimeMillis()) } else null
    // (offline for a while: what it was to be this hour, and since when it has been known)
    val stands = remember(f, minute) { f?.standing(minute) }
    return BoardFact(f?.let { weatherColor(it.now.kind, it.now.day) } ?: Color(0xFF8FD0FF), "Weather", act = { if (real != null) room.open(BoardPanel.Weather) }) { size, _ ->
        if (stands != null) BoardWeatherFace(stands.first, minute, size, stands.second) else BoardHush(Glyph.Cloud, "The weather", if (size == BoardSize.Small) "When online" else "It comes as soon as the box is online", size)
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
        // (never heard from is not the same as a season that is over)
        else if (state == null) BoardHush(Glyph.Hockey, "The next match", if (size == BoardSize.Small) "When online" else "It comes as soon as the box is online", size)
        else BoardHush(Glyph.Hockey, "No match ahead", if (size == BoardSize.Small) null else "The season\u2019s next one shows here", size)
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

    /** A week of evenings: films most, music while cooking, a long Friday, a Saturday with a game on. */
    fun week(today: Long): List<WeekBit> {
        fun b(ago: Int, hour: Int, kind: WeekKind, min: Int) = WeekBit(today - ago, hour, kind, min * 60)
        return listOf(
            b(6, 17, WeekKind.Music, 50), b(6, 20, WeekKind.Films, 55), b(6, 21, WeekKind.Films, 50),
            b(5, 20, WeekKind.Clips, 40), b(5, 21, WeekKind.Films, 60), b(5, 22, WeekKind.Films, 20),
            b(4, 18, WeekKind.Bass, 45), b(4, 21, WeekKind.Films, 58),
            b(2, 17, WeekKind.Music, 60), b(2, 18, WeekKind.Music, 35), b(2, 19, WeekKind.Clips, 30), b(2, 20, WeekKind.Films, 60), b(2, 21, WeekKind.Films, 60), b(2, 22, WeekKind.Films, 60), b(2, 23, WeekKind.Films, 40),
            b(1, 11, WeekKind.Music, 55), b(1, 14, WeekKind.Games, 60), b(1, 15, WeekKind.Games, 60), b(1, 16, WeekKind.Games, 30), b(1, 20, WeekKind.Films, 60), b(1, 21, WeekKind.Films, 60),
            b(0, 17, WeekKind.Music, 40), b(0, 19, WeekKind.Clips, 30)
        )
    }

    /** What [week] went to. */
    fun names(today: Long): List<WeekName> {
        fun n(ago: Int, kind: WeekKind, name: String, min: Int) = WeekName(today - ago, kind, name, min * 60)
        return listOf(
            n(6, WeekKind.Music, "Hiroshi Sato", 50), n(6, WeekKind.Films, "Slow Horses", 105),
            n(5, WeekKind.Clips, "Abroad in Japan", 40), n(5, WeekKind.Films, "Slow Horses", 80),
            n(4, WeekKind.Films, "Frieren", 58),
            n(2, WeekKind.Music, "Mariya Takeuchi", 55), n(2, WeekKind.Music, "Tatsuro Yamashita", 40), n(2, WeekKind.Clips, "Abroad in Japan", 20), n(2, WeekKind.Clips, "Davie504", 10), n(2, WeekKind.Films, "Spirited Away", 125), n(2, WeekKind.Films, "Slow Horses", 95),
            n(1, WeekKind.Music, "Anri", 55), n(1, WeekKind.Games, "Mario Kart 8", 150), n(1, WeekKind.Films, "Dune", 120),
            n(0, WeekKind.Music, "Anri", 40), n(0, WeekKind.Clips, "Abroad in Japan", 30)
        )
    }

    fun note(me: HomeProfile, now: Long) = BoardNote("Pizza in the fridge. Home at nine, start without me", me, now - 70 * 60_000L)

    fun mail(me: HomeProfile, now: Long) = BoardNote("I saved the last episode for us. Don\u2019t start without me", HomeProfile("sample1", "Sara", HomeStyle.DeepBlue), now - 3 * H, to = me)
}
