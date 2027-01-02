package com.lumera.app.ui.search

import androidx.compose.material.icons.rounded.Check
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import com.lumera.app.ui.motion.osLeadingFade
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.ui.components.LumeraBackground
import com.lumera.app.ui.components.LumeraCard
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.theme.GlassFamily
import com.lumera.app.ui.components.filteredFor
import com.lumera.app.ui.details.osAhead
import com.lumera.app.ui.motion.neonFocus
import com.lumera.app.ui.motion.osTrailingFade
import com.lumera.app.ui.motion.osBottomFade
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.repeatOnLifecycle

// The letters as the name step has them (å, ä and ö too: round 22 found them missing here), and
// behind the &123 key the digits and the marks titles use
private val OS_KEYS = ("abcdefghijklmnopqrstuvwxyzåäö-").map { it.toString() }
private val OS_MARKS = ("1234567890&'.:!?,()+#/").map { it.toString() }
private const val KEY_ROWS = 5
internal const val OS_COLUMNS = 5

private const val KEY_COLUMNS = 6
private val KEY_GAP = 6.dp
private val KEYS_WIDTH = 300.dp

/**
 * Search in Neon Tokyo OS: what you typed over a compact grid of keys on the left (the voice,
 * space and delete on its last row), so every letter is a few presses away as in YouTube's TV app,
 * and one list of results on the right, the best match large first, instead of two short rows and
 * filter menus. Before you type, the same space shows what to watch, with the catalogs as chips.
 */
@Composable
internal fun OsSearch(
    state: SearchViewModel.SearchState,
    viewModel: SearchViewModel,
    entryRequester: FocusRequester,
    drawerRequester: FocusRequester,
    freshKeys: Int = 0,
    isTopNav: Boolean,
    resultsRequester: FocusRequester,
    discoverRequester: FocusRequester,
    lastFocusedId: String?,
    onFocusedIdChange: (String?) -> Unit,
    onMovieClick: (MetaItem) -> Unit,
    onDiscoverClick: (MetaItem) -> Unit,
    watchedIds: Set<String>,
    onPersonClick: (personId: Int, name: String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { viewModel.searchNow(it) }
    }
    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a film or a show")
    }
    val canSpeak = remember { VoiceSearch.available(context) }

    // The keys: the letters (or the digits and marks), then the voice (when the box has it), the
    // key that turns the page, space and delete
    var marks by remember { mutableStateOf(false) }
    val page = if (marks) OS_MARKS else OS_KEYS
    val keys = remember(canSpeak, marks) { page + (if (canSpeak) listOf(KEY_VOICE) else emptyList()) + listOf(KEY_PAGE, KEY_SPACE, KEY_DELETE) }
    var lastKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(freshKeys) {
        if (freshKeys > 0) {
            marks = false
            lastKey = 0
        }
    }

    val searching = state.query.length >= 3
    // (a wish of the evening's pressed: the focus goes on to its first title, unless more was typed meanwhile)
    var asked by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(asked, state.query, state.answered, state.results.isEmpty()) {
        val q = asked ?: return@LaunchedEffect
        if (state.query != q) { asked = null; return@LaunchedEffect }
        if (state.answered == q && state.results.isNotEmpty()) {
            com.lumera.app.os.OsFocus.whenThere(resultsRequester)
            asked = null
        }
    }
    androidx.compose.runtime.SideEffect { OsSearchTyped.words = state.query }
    val popular: List<MetaItem> = remember(state.discoverItems, state.decade, state.minRating) {
        state.discoverItems.filteredFor(decade = state.decade, minRating = state.minRating)
    }
    val items: List<MetaItem> = if (searching) state.results else popular

    // The box's apps, read once behind the page; matched by the start of a word of their name
    var apps by remember { mutableStateOf(emptyList<com.lumera.app.launcher.InstalledApp>()) }
    LaunchedEffect(Unit) {
        apps = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.lumera.app.launcher.HomeApps.load(context) }.getOrDefault(emptyList())
                .filter { it.packageName != context.packageName }
        }
    }
    val appHits = remember(apps, state.query) { appMatches(apps, state.query) }
    LaunchedEffect(appHits) { if (appHits.isNotEmpty()) android.util.Log.i("OsSearch", "apps: ${appHits.joinToString { it.name }}") }

    // One search for everything: the games too (the PC's and the classic ones; the box's own are
    // apps, on the line above), each played straight from here...
    var games by remember { mutableStateOf(emptyList<com.lumera.app.launcher.AnyGame>()) }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        // (the SK3 box's games alone: the TCL edition has no Games)
        if (!com.lumera.app.os.NeonOs.box) return@LaunchedEffect
        // (each time the app is in front again: a search left open didn't know the games put in since, run 1105)
        life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            val now = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val pc = com.lumera.app.os.PcLibrary.load(context, freshMs = 30 * 60_000L)
                    val classic = com.lumera.app.os.RetroLibrary.load(context, freshMs = 30 * 60_000L)
                    com.lumera.app.launcher.allGames(pc, classic, emptyList()).filter { !(it.pc?.isFrontEnd ?: false) }
                }.getOrNull()
            }
            if (now != null) games = now
        }
    }
    // (matched off the main thread: every game's name is folded and weighed at each letter, tens
    // of ms with a big library of classics, the speed critic, round 8)
    var gameHits by remember { mutableStateOf(emptyList<com.lumera.app.launcher.AnyGame>()) }
    LaunchedEffect(games, state.query) {
        val q = state.query
        val list = games
        gameHits = if (list.isEmpty() || q.isBlank()) emptyList()
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            // (given up as soon as a newer letter restarts this, the speed critic, round 9)
            val job = coroutineContext[kotlinx.coroutines.Job]
            com.lumera.app.os.OneSearch.best(list, q, most = 4, alive = { job?.isActive != false }) { it.title }
        }
    }
    LaunchedEffect(gameHits) { if (gameHits.isNotEmpty()) android.util.Log.i("OsSearch", "games: ${gameHits.joinToString { it.title }}") }
    // ...and what YouTube has for it, asked once the typing pauses
    var tube by remember { mutableStateOf(emptyList<com.lumera.app.youtube.YtVideo>()) }
    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.length < 3) { tube = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(450)
        // (a letter typed meanwhile ends this: what stands is left standing till the next answer is in.
        // It was emptied, the rows under it jumped up, and a second later it was back, critic round 33)
        val got = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.lumera.app.youtube.YtEngine.init(context, warm = false)
                kotlinx.coroutines.withTimeoutOrNull(12_000) { com.lumera.app.youtube.YtEngine.search(q).first { it.isNotEmpty() } }.orEmpty()
            }
        }.getOrDefault(emptyList())
        kotlin.coroutines.coroutineContext.ensureActive()
        tube = got.flatMap { it.items }.filter { it.playable && !it.isShorts && aboutQuery(it, q) }.distinctBy { it.id }.take(10)
        android.util.Log.i("OsSearch", "youtube: ${tube.size} for $q")
    }
    // The people whose name fits (an actor, a director), each opening their page with what they
    // were in; asked once the typing pauses, as YouTube is (critic film round 3: a search for an
    // actor found only titles with the name in them)
    var people by remember { mutableStateOf(emptyList<com.lumera.app.data.tmdb.TmdbPersonHit>()) }
    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.length < 3) { people = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(350)
        val got = runCatching { viewModel.people(q) }.getOrDefault(emptyList())
        kotlin.coroutines.coroutineContext.ensureActive()
        people = got
        if (people.isNotEmpty()) android.util.Log.i("OsSearch", "people: ${people.joinToString { it.name }}")
    }
    // The live channels whose name fits, from the household's service (read from the box, never
    // fetched for a search), each tuned on OK with what is on now beside its name
    val live by com.lumera.app.livetv.LiveTv.state.collectAsState()
    val guide = com.lumera.app.livetv.seenGuide()
    LaunchedEffect(Unit) {
        // (the household's service is read from an encrypted store: its first opening asks the
        // keystore, Tink and the disk, which held the search's first frame on main, the speed
        // critic, round 12; OsWarm opens it ahead, and here it is read off main regardless)
        val source = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.livetv.LiveTv.source(context) }
        if (live !is com.lumera.app.livetv.LiveTv.State.Ready && source != null) {
            runCatching { com.lumera.app.livetv.LiveTv.load(context) }
        }
    }
    val channels = when (val l = live) {
        is com.lumera.app.livetv.LiveTv.State.Ready -> l.channels
        is com.lumera.app.livetv.LiveTv.State.Failed -> l.channels
        else -> emptyList()
    }
    var channelHits by remember { mutableStateOf(emptyList<com.lumera.app.livetv.IptvChannel>()) }
    LaunchedEffect(channels, state.query) {
        val q = state.query.trim()
        if (q.length < 2 || channels.isEmpty()) { channelHits = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(120)
        channelHits = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val job = coroutineContext[kotlinx.coroutines.Job]
            com.lumera.app.os.OneSearch.best(channels, q, most = 4, alive = { job?.isActive != false }) { it.name }
        }
        if (channelHits.isNotEmpty()) android.util.Log.i("OsSearch", "channels: ${channelHits.joinToString { it.name }}")
    }

    // The programmes on those channels, on now and in the next hours, whose name fits ("hockey"
    // finds tonight's match): OK on one that is on tunes it, on one later sets a reminder (critic
    // film round 9: only the channels' names were found, never what is on them)
    var showHits by remember { mutableStateOf(emptyList<Pair<com.lumera.app.livetv.IptvChannel, com.lumera.app.livetv.Programme>>()) }
    LaunchedEffect(channels, guide, state.query) {
        val q = state.query.trim()
        if (q.length < 3 || channels.isEmpty() || guide.isEmpty()) { showHits = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(160)
        showHits = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            osProgrammeHits(channels, guide, q, System.currentTimeMillis())
        }
        if (showHits.isNotEmpty()) android.util.Log.i("OsSearch", "programmes: ${showHits.joinToString { "${it.second.title} ${com.lumera.app.livetv.hhmm(it.second.start)} on ${it.first.name}" }}")
    }

    fun openTube(v: com.lumera.app.youtube.YtVideo) {
        android.util.Log.i("OsSearch", "open youtube ${v.id}")
        RecentSearches.add(context, state.query)
        runCatching {
            context.startActivity(
                Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                    .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_VIDEO, v.id)
                    .putExtra("title", v.title).putExtra("channel", v.channel)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    fun press(key: String) {
        // The keys click softly (delete lower); the voice key keeps the usual drop
        if (key != KEY_VOICE) com.lumera.app.os.OsSounds.play(if (key == KEY_DELETE) com.lumera.app.os.OsSounds.Kind.Delete else com.lumera.app.os.OsSounds.Kind.Key, claim = true)
        when (key) {
            KEY_VOICE -> runCatching { voice.launch(voiceIntent) }
            KEY_PAGE -> {
                marks = !marks
                // (the focus stays on the page key, which stands at another place in the list)
                lastKey = (if (marks) OS_MARKS.size else OS_KEYS.size) + (if (canSpeak) 1 else 0)
            }
            KEY_SPACE -> viewModel.appendCharacter(" ")
            KEY_DELETE -> viewModel.removeCharacter()
            else -> viewModel.appendCharacter(key)
        }
    }

    LumeraBackground {
        Row(
            horizontalArrangement = Arrangement.spacedBy(40.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    // (one keyline however it was opened: from Home it stood 40 dp further left with bigger
                    // posters, critic round 3)
                    start = if (isTopNav) 56.dp else 96.dp,
                    end = 56.dp,
                    top = if (isTopNav) 64.dp else 36.dp
                )
                // A real keyboard (or `adb input text`) types straight in
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val ch = e.utf16CodePoint
                    when {
                        e.key == Key.Backspace || e.key == Key.Delete -> { viewModel.removeCharacter(); true }
                        ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code || ch in '0'.code..'9'.code ||
                            ch.toChar().lowercaseChar().toString().let { it in OS_KEYS || it in OS_MARKS } ->
                            { viewModel.appendCharacter(ch.toChar().lowercase()); true }
                        e.key == Key.Spacebar -> { viewModel.appendCharacter(" "); true }
                        else -> false
                    }
                }
        ) {
            // The keyboard: what you typed over a compact grid, so no letter is more than a few
            // presses away, and the results are one press to the right
            Column(Modifier.width(KEYS_WIDTH)) {
                // With a cyan caret after the words, as the name step has
                // (a long wish keeps its newest words in sight, the caret against the last letter,
                // its start melting away at the left: cut at the end, "funny 90s films und..." hid
                // what was just typed, critic film round 23)
                // (and a long one steps its type down, then takes a second line, before anything
                // scrolls out: "films under two hours" lost its start, "fi…", critic film round 25)
                val typed = state.query.length
                // (two lines from 23 letters: one line at 24 sp holds about that many, and past it
                // the start scrolled away, "nny 90s films…", while the same words wrapped once
                // recognised as a wish, critic film round 29)
                // (two lines at 20 sp, 25 high: at 24 sp the first line rose 20 dp into the room
                // over the field, up to the screen's top edge, critic film round 35)
                val fieldSize = when { typed <= 14 -> 30; typed <= 22 -> 24; else -> 20 }
                if (typed > 22) {
                    // (two lines, the caret after the last letter; past two lines' worth, the
                    // newest words with "…" before them)
                    val shownWords = if (typed > 52) "\u2026" + state.query.takeLast(51) else state.query
                    Text(
                        text = androidx.compose.ui.text.buildAnnotatedString {
                            append(shownWords)
                            withStyle(androidx.compose.ui.text.SpanStyle(color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f), fontWeight = FontWeight.Normal)) { append("\u200A|") }
                        },
                        fontFamily = GlassFamily, fontSize = fieldSize.sp, lineHeight = (fieldSize + 5).sp, fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 2,
                        // (one line's height in the column, the first line rising into the room over
                        // it, so the keys under it stay where they were as the wish grows)
                        modifier = Modifier.height(40.dp).wrapContentHeight(Alignment.Bottom, unbounded = true)
                    )
                } else {
                val fieldScroll = androidx.compose.foundation.rememberScrollState()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // (the fade first, so it stays on the field's left edge as the words scroll under it)
                    // (one height whatever the size, the two-line field's: the keys stood 13 px
                    // higher under a 24 sp query than under a long one, critic film round 29)
                    modifier = Modifier
                        .height(40.dp)
                        .then(if (fieldScroll.maxValue > 0) Modifier.osLeadingFade(clearUntil = 0.dp, opaqueAt = 28.dp) else Modifier)
                        .horizontalScroll(fieldScroll, enabled = false, reverseScrolling = true)
                ) {
                    Text(
                        text = state.query.ifEmpty { "Search" },
                        fontFamily = GlassFamily, fontSize = fieldSize.sp, fontWeight = FontWeight.SemiBold,
                        color = if (state.query.isEmpty()) Color.White.copy(alpha = 0.32f) else Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (state.query.isNotEmpty()) Box(Modifier.padding(start = 3.dp).width(2.dp).height(fieldSize.dp).background(com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f)))
                }
                }
                Spacer(Modifier.height(16.dp))
                // The last row: the voice, the page key, a wide space and delete, the width of the
                // rest; the marks' page is shorter, and its empty rows keep that row where it is
                fun span(k: String) = when (k) { KEY_SPACE -> if (canSpeak) 2 else 3; KEY_DELETE -> 2; else -> 1 }
                val grid = page.chunked(KEY_COLUMNS)
                val rows = grid + List(KEY_ROWS - grid.size) { emptyList<String>() } + listOf(keys.drop(page.size))
                Column(verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                    rows.forEachIndexed { r, row ->
                        if (row.isEmpty()) { Spacer(Modifier.height(42.dp)); return@forEachIndexed }
                        Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                            row.forEachIndexed { c, key ->
                                val i = keys.indexOf(key)
                                OsKey(
                                    key = key,
                                    label = if (key == KEY_PAGE) (if (marks) "abc" else "&123") else null,
                                    onClick = { press(key) },
                                    modifier = Modifier
                                        .weight(span(key).toFloat())
                                        .then(if (i == lastKey) Modifier.focusRequester(entryRequester) else Modifier)
                                        .onFocusChanged { if (it.isFocused) lastKey = i }
                                        // Left of the first column: the side menu (a requester not on
                                        // screen must never crash the page)
                                        .then(if (c == 0 && !isTopNav) Modifier.onPreviewKeyEvent { e ->
                                            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                                                // (a search standing alone has no menu to go to)
                                                if (!com.lumera.app.remote_input.phone.RemoteSearch.alone) runCatching { drawerRequester.requestFocus() }
                                                true
                                            } else false
                                        } else Modifier)
                                )
                            }
                            // A short last row keeps the keys their size
                            val used = row.sumOf { span(it) }
                            if (used < KEY_COLUMNS) Spacer(Modifier.weight((KEY_COLUMNS - used).toFloat()))
                        }
                    }
                }
                // Under the keys, never an empty corner: the last searches that led somewhere while
                // nothing is typed, and the titles that finish what is typed after (OK takes one)
                var forgot by remember { mutableStateOf(0) }
                val recents = remember(state.query.isEmpty(), forgot) { RecentSearches.list(context) }
                val finishes = remember(state.query, state.results) {
                    val q = state.query.trim()
                    // (not the names the best match and the first row of posters already show:
                    // the lines only said them again, critic film round 4)
                    val shown = state.results.take(OS_COLUMNS + 1).mapTo(HashSet()) { it.name.trim().lowercase() }
                    // (only titles with a poster, those that begin with the words first, and two at
                    // most: three obscure ones read as noise, critic film round 11)
                    // (and the better known first, by their IMDb rating, the poorly rated left out:
                    // "Dune Drifter" and "Dune Warriors" read as noise, critic film round 18)
                    if (q.isEmpty()) emptyList()
                    else state.results.asSequence().filter { !it.poster.isNullOrBlank() }
                        .map { it.name.trim() to it.imdbRating?.trim()?.toFloatOrNull() }
                        // (a rating known and fair: with none they still came, "Dune Drifter" and
                        // "Dune Warriors" are unrated, critic film round 34)
                        .filter { (n, r) -> n.contains(q, ignoreCase = true) && !n.equals(q, ignoreCase = true) && n.lowercase() !in shown && r != null && r >= 6.5f }
                        .distinctBy { it.first.lowercase() }.take(8).toList()
                        .sortedWith(compareBy<Pair<String, Float?>> { if (it.first.startsWith(q, ignoreCase = true)) 0 else 1 }.thenByDescending { it.second ?: 0f })
                        .map { it.first }.take(2)
                }
                // (typing, with nothing new to offer: the last searches that led somewhere instead)
                val recentNow = state.query.isEmpty() || finishes.isEmpty()
                val words = if (recentNow) recents.filter { !it.equals(state.query.trim(), ignoreCase = true) }.take(3) else finishes
                if (words.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (recentNow) "RECENT" else "SEARCH FOR",
                        color = Color.White.copy(alpha = 0.5f), fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    words.forEach { w ->
                        OsWordRow(
                            w,
                            recent = recentNow,
                            // (held, a past search is forgotten, as Netflix's and the Apple TV's are)
                            onHold = if (recentNow) ({
                                android.util.Log.i("OsSearch", "forgot the search $w")
                                RecentSearches.remove(context, w)
                                forgot += 1
                                Unit
                            }) else null
                        ) {
                            android.util.Log.i("OsSearch", "search for $w")
                            viewModel.searchNow(w)
                        }
                    }
                }
                // The phone's own keyboard types here too: said under the keys, with where to
                // connect one when none is
                // (only while no words are listed above it: under three of them it fell below the
                // screen's foot, critic round 2)
                val phones by com.lumera.app.remote_input.phone.PhoneRemote.phones.collectAsState()
                if (words.isEmpty()) Spacer(Modifier.height(14.dp))
                // (OS, with no phone joined yet: the code to scan stands right there, so the phone's
                // keyboard is one look away, not a trip to Settings, critic film round 19)
                val phoneQr = if (words.isEmpty() && phones == 0) rememberOsTypeQr() else null
                if (phoneQr != null) OsPhoneTypeHint(phoneQr)
                else if (words.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(if (phones > 0) Color(0xFF86FF6A) else Color.White.copy(alpha = 0.3f)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (phones > 0) "Your phone\u2019s keyboard types here too" else "Type on your phone: Settings › Phone & sharing",
                        color = Color.White.copy(alpha = if (phones > 0) 0.7f else 0.45f), fontSize = 12.sp, maxLines = 1
                    )
                }
            }

            Column(Modifier.weight(1f).fillMaxHeight()) {
                // The apps on the box whose name fits what was typed, one line over the titles, so
                // the one search finds apps too (as tvOS's does): "you" finds YouTube
                if (appHits.isNotEmpty()) {
                    OsAppHits(appHits) { app ->
                        android.util.Log.i("OsSearch", "open app ${app.packageName}")
                        com.lumera.app.launcher.HomeApps.open(context, app.packageName)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (channelHits.isNotEmpty()) {
                    val now = remember(channelHits) { System.currentTimeMillis() }
                    OsChannelHits(channelHits, onAir = { c -> guide[c.epgId]?.firstOrNull { it.isOn(now) }?.title }) { c ->
                        android.util.Log.i("OsSearch", "tune ${c.name}")
                        RecentSearches.add(context, state.query)
                        com.lumera.app.livetv.LiveTv.want(c.id)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                // (what is on now on a channel the Live TV line already lists is said there, with
                // its channel, so On TV leaves it out: the two lines showed the same programme,
                // whole-OS round 54)
                val listed = remember(channelHits) { channelHits.map { it.id }.toSet() }
                val tvHits = remember(showHits, listed) {
                    val t = System.currentTimeMillis()
                    showHits.filterNot { (c, p) -> c.id in listed && p.isOn(t) }
                }
                // A name typed whole ("zendaya", "tom hanks") puts that person first, as the wide
                // best match, and the line holds the others (critic film round 5: a pill for
                // Zendaya sat over a film about her)
                // (a title of the very name holds the top place over the person only when it is a
                // rated one: an unknown series called "Zendaya" stood over her, critic film round 24)
                val topPerson = if (searching) osPersonFirst(state.query, people, state.results.firstOrNull()?.takeIf { osRated(it) }?.name) else null
                val otherPeople = if (topPerson != null) people.drop(1) else people
                // What they are known for, a row of its own before the titles that only have the
                // name in them (critic film round 9: "zendaya" found "Becoming Zendaya" and not
                // Euphoria, which her own card named)
                var known by remember { mutableStateOf(emptyList<Pair<MetaItem, String?>>()) }
                LaunchedEffect(topPerson?.tmdbId) {
                    known = emptyList()
                    val who = topPerson ?: return@LaunchedEffect
                    known = runCatching { viewModel.knownFor(who.tmdbId) }.getOrDefault(emptyList())
                    android.util.Log.i("OsSearch", "known for ${who.name}: ${known.joinToString { it.first.name }}")
                }
                // The best match whole, so the wide card can say what it is (its story, genre,
                // length and IMDb rating), filled in when the title's page data comes
                val firstHit = if (searching && topPerson == null) state.results.firstOrNull() else null
                var fullHit by remember { mutableStateOf<MetaItem?>(null) }
                LaunchedEffect(firstHit?.id) {
                    val first = firstHit ?: return@LaunchedEffect
                    if (fullHit?.id == first.id) return@LaunchedEffect
                    kotlinx.coroutines.delay(350)
                    fullHit = viewModel.fuller(first)
                    viewModel.ageOf(first)
                    android.util.Log.i("OsSearch", "top result ${first.name}: ${fullHit?.genres?.firstOrNull()} · imdb ${fullHit?.imdbRating} · story ${!fullHit?.description.isNullOrBlank()}")
                }
                // (and whether this year's titles are out at home yet, for their posters' chips)
                val resultIds = if (searching) state.results.take(15).map { it.id } else emptyList()
                LaunchedEffect(resultIds) {
                    if (resultIds.isEmpty()) return@LaunchedEffect
                    kotlinx.coroutines.delay(400)
                    state.results.take(15).forEach { viewModel.notOutOf(it) }
                }
                // (and which of them is on the household's channels today: Dune: Part Two on Cinema
                // Blue at 07:22 went unsaid under the results, critic film round 68; a name two
                // results share says nothing, the guide does not tell them apart)
                LaunchedEffect(resultIds, channels, guide) {
                    if (resultIds.isEmpty() || channels.isEmpty() || guide.isEmpty()) { OsSearchAirs.chips = emptyMap(); return@LaunchedEffect }
                    kotlinx.coroutines.delay(300)
                    val items = state.results.take(15)
                    OsSearchAirs.chips = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        OsSearchAirs.of(items, channels, guide, System.currentTimeMillis())
                    }
                    if (OsSearchAirs.chips.isNotEmpty()) android.util.Log.i("OsSearch", "on tv today: ${OsSearchAirs.chips.values.joinToString()}")
                }
                // (games, programmes and people that fit too stand under the best match, not over it: what
                // one looks for in the film app's search first is a film, Home+CC's critic, 31 Dec.
                // With no best match, or a search read as a wish, they lead as before)
                var channel by remember { mutableStateOf<com.lumera.app.launcher.ChannelAsk?>(null) }
                channel?.let { c -> com.lumera.app.launcher.GameChannel(c, onStarted = { channel = null }, onDone = { channel = null }) }
                val besides: @Composable () -> Unit = {
                    Column {
                        if (gameHits.isNotEmpty()) {
                            OsGameHits(gameHits) { g ->
                                android.util.Log.i("OsSearch", "open ${g.title}")
                                // (the game's channel, the one door to every game)
                                if (com.lumera.app.launcher.hasChannel(g)) channel = com.lumera.app.launcher.ChannelAsk(g, listOf(g), null)
                                else com.lumera.app.launcher.playGame(context, g)
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        if (tvHits.isNotEmpty()) {
                            val showHits = tvHits
                            var reminded by remember(showHits) {
                                mutableStateOf(showHits.filter { (c, p) -> com.lumera.app.livetv.LiveReminders.has(c.id, p.start) }.map { (c, p) -> c.id + "@" + p.start }.toSet())
                            }
                            OsProgrammeHits(showHits, reminded) { (c, p) ->
                                RecentSearches.add(context, state.query)
                                if (p.start <= System.currentTimeMillis()) {
                                    android.util.Log.i("OsSearch", "tune ${c.name} for ${p.title}")
                                    com.lumera.app.livetv.LiveTv.want(c.id)
                                } else {
                                    val on = com.lumera.app.livetv.LiveReminders.toggle(com.lumera.app.livetv.LiveReminders.Reminder(c.id, c.name, p.title, p.start))
                                    android.util.Log.i("OsSearch", "reminder ${if (on) "on" else "off"}: ${p.title} on ${c.name}")
                                    reminded = if (on) reminded + (c.id + "@" + p.start) else reminded - (c.id + "@" + p.start)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        if (searching && otherPeople.isNotEmpty()) {
                            OsPeopleHits(otherPeople) { p ->
                                android.util.Log.i("OsSearch", "open person ${p.name}")
                                RecentSearches.add(context, state.query)
                                onPersonClick(p.tmdbId, p.name)
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                val bestFirst = searching && state.wish.isEmpty() && state.results.isNotEmpty()
                val hasBesides = gameHits.isNotEmpty() || tvHits.isNotEmpty() || otherPeople.isNotEmpty()
                if (!bestFirst && hasBesides) besides()
                // (letters from the phone while a line below has the focus: the lines go with the third one,
                // and the focus went with them, to the side menu. It goes to the keys at the first)
                var below by remember { mutableStateOf(false) }
                LaunchedEffect(state.query) { if (below && state.query.isNotEmpty()) runCatching { entryRequester.requestFocus() } }
                // (Up from the first kind, which stands left of every wish, went nowhere)
                val firstWish = remember { FocusRequester() }
                Column(Modifier.onFocusChanged { below = it.hasFocus }) {
                // Before a search: the evening it is, and what to look for on it, a press each
                if (!searching && com.lumera.app.os.NeonOs.box) {
                    val evening = remember(state.query.isEmpty()) { java.time.ZonedDateTime.now() }
                    val wishes = remember(evening) { OsTonight.wishes(evening, viewModel.favourites(), viewModel.calledMost()) }
                    val rest = androidx.compose.runtime.rememberCoroutineScope()
                    val rested = remember { com.lumera.app.os.OsRested(rest) }
                    LaunchedEffect(wishes) { android.util.Log.i("OsSearch", "tonight: ${OsTonight.head(evening)}: ${wishes.joinToString { it.said }}") }
                    // (one too long for what is left of the line gives its place to the next that fits:
                    // "You called it Beautiful" stood alone on New Year's Day, critic film round 72)
                    val ruler = androidx.compose.ui.text.rememberTextMeasurer()
                    val dense = androidx.compose.ui.platform.LocalDensity.current
                    androidx.compose.foundation.layout.BoxWithConstraints {
                    val placed = remember(wishes, maxWidth) {
                        with(dense) {
                            fun wide(s: String, size: Float, w: FontWeight) = ruler.measure(s, androidx.compose.ui.text.TextStyle(fontFamily = GlassFamily, fontSize = size.sp, fontWeight = w), maxLines = 1, softWrap = false).size.width.toDp()
                            val line = maxWidth - 20.dp - wide(OsTonight.head(evening), 16f, FontWeight.SemiBold).coerceAtLeast(72.dp)
                            osFitFirst(wishes, line.value) { wide(it.said, 14f, FontWeight.Medium).value + 30f + 8f }
                        }
                    }
                    OsHitLine(OsTonight.head(evening), placed, first = firstWish, whole = true, pill = { w, focused ->
                        Text(
                            w.said, color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, softWrap = false,
                            modifier = Modifier.padding(start = 9.dp)
                        )
                    }, onFocus = { w -> rested.on(w.query) { viewModel.wishAhead(w.query) } }) { w ->
                        android.util.Log.i("OsSearch", "tonight's wish: ${w.query}")
                        // (this line goes with the search: the keys have the focus till its titles are there)
                        runCatching { entryRequester.requestFocus() }
                        asked = w.query
                        viewModel.searchNow(w.query)
                    }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                // Before a search: the catalogs as chips, one line, no menus to open
                if (!searching && state.availableCatalogs.size + state.availableTypes.size > 1) {
                    OsChips(state, viewModel, over = firstWish.takeIf { com.lumera.app.os.NeonOs.box })
                    Spacer(Modifier.height(14.dp))
                } else {
                    Spacer(Modifier.height(6.dp))
                }
                }

                // (the last word's titles stand back while the new one's are looked for: undimmed they
                // read as its answer, speed critic round 28)
                val behind = searching && state.results.isNotEmpty() && state.answered != state.query
                val stand = animateFloatAsState(if (behind) 0.4f else 1f, tween(160, delayMillis = if (behind) 260 else 0), label = "standBack")
                Box(Modifier.graphicsLayer { alpha = stand.value }) { when {
                    searching && state.isLoading && state.results.isEmpty() -> OsSearchNote("Searching…", null)
                    // Nothing matched: say so in one line and offer what is popular, never an empty page
                    searching && state.results.isEmpty() && popular.isNotEmpty() -> OsResults(
                        items = popular,
                        topHit = false,
                        // (what the row is first, so a long query never cuts it to "· …", critic
                        // film round 29)
                        title = "Popular right now",
                        note = "Nothing found for “${state.query.trim()}”",
                        tube = tube, onTube = ::openTube,
                        entryRequester = resultsRequester,
                        lastFocusedId = lastFocusedId,
                        onFocusedIdChange = onFocusedIdChange,
                        onClick = { item -> onFocusedIdChange(item.id); onDiscoverClick(item) },
                        onNearEnd = {},
                        watchedIds = watchedIds
                    )
                    // No film or series, but YouTube has it: those alone
                    searching && state.results.isEmpty() && tube.isNotEmpty() -> OsResults(
                        items = emptyList(), topHit = false, title = null,
                        tube = tube, onTube = ::openTube,
                        entryRequester = resultsRequester, lastFocusedId = lastFocusedId, onFocusedIdChange = onFocusedIdChange,
                        onClick = {}, onNearEnd = {}, watchedIds = watchedIds
                    )
                    searching && state.results.isEmpty() -> OsSearchNote(
                        "Nothing found for “${state.query.trim()}”",
                        if (canSpeak) "Try fewer letters, or say it with the mic key" else "Try fewer letters"
                    )
                    !searching && state.isDiscoverLoading && items.isEmpty() -> OsSearchNote("Finding something to watch…", null)
                    items.isEmpty() -> OsSearchNote(
                        "Type a title, an actor or a wish",
                        if (canSpeak) "Or press the mic key and say it: \u201Cfunny 90s films\u201D" else "Like \u201Cfunny 90s films\u201D"
                    )
                    else -> OsResults(
                        items = items,
                        // (a search read as a wish has no one best match: its head says what was
                        // understood, "Comedy · 1990s · Under 2 h · Films", over the titles)
                        topHit = searching && state.wish.isEmpty(),
                        besides = if (bestFirst && hasBesides) besides else null,
                        person = topPerson,
                        fullHit = fullHit,
                        known = if (topPerson != null) known else emptyList(),
                        onPerson = { p ->
                            android.util.Log.i("OsSearch", "open person ${p.name}")
                            RecentSearches.add(context, state.query)
                            onPersonClick(p.tmdbId, p.name)
                        },
                        // "Popular films", not a bare "Popular" that only repeats the chip lit above it
                        title = if (searching) state.wish.takeIf { it.isNotEmpty() }?.joinToString("  \u00B7  ") else listOfNotNull(
                            state.selectedCatalog?.catalogName?.let { name ->
                                val kind = when (state.selectedType) { "movie" -> "films"; "series" -> "series"; else -> null }
                                if (kind == null || name.contains(kind, ignoreCase = true) || name.contains("movie", ignoreCase = true)) name else "$name $kind"
                            },
                            state.selectedGenre
                        ).joinToString(" · "),
                        // (a letter or two typed, the popular titles still stand, and the page
                        // says why: "fu" with "Popular films" under it read as a search that
                        // found nothing, critic film round 32)
                        note = state.query.trim().length.takeIf {
                            // (the box's own apps, games and channels have answered by then: no more is asked for)
                            !searching && it in 1..2 && appHits.isEmpty() && gameHits.isEmpty() && channelHits.isEmpty()
                        }?.let { n ->
                            // (an ask, not a count: "Two more letters to search for "f"" read as a
                            // rule the page kept, critic film round 53)
                            (if (n == 1) "Type 2 more letters" else "Type 1 more letter") + " to search for \u201C${state.query.trim()}\u201D"
                        },
                        // (on the head's line: under it, the posters dropped 28 px at the first
                        // letter and rose again at the third, critic film round 55)
                        noteBeside = true,
                        // (none under a wish: "funny" brought "2 Hours of BrewStew" and fail clips
                        // under the comedies it was read as, critic film round 34)
                        tube = if (searching && state.wish.isEmpty()) tube else emptyList(), onTube = ::openTube,
                        wish = if (searching) state.wish else emptyList(),
                        onDropWish = viewModel::dropWishWord,
                        wishLeftOut = if (searching) state.wishLeftOut else emptyList(),
                        onRestoreWish = viewModel::restoreWishWord,
                        entryRequester = if (searching) resultsRequester else discoverRequester,
                        lastFocusedId = lastFocusedId,
                        onFocusedIdChange = onFocusedIdChange,
                        onClick = { item ->
                            onFocusedIdChange(item.id)
                            if (searching) { RecentSearches.add(context, state.query); onMovieClick(item) } else onDiscoverClick(item)
                        },
                        onNearEnd = { if (!searching && state.hasMoreDiscover) viewModel.loadMoreDiscover() },
                        watchedIds = watchedIds
                    )
                } }
            }
        }
    }
}

private const val KEY_VOICE = "voice"
private const val KEY_PAGE = "page"
private const val KEY_SPACE = "space"
private const val KEY_DELETE = "delete"

@Composable
private fun OsKey(key: String, onClick: () -> Unit, modifier: Modifier, label: String? = null) {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(if (focused) 1.1f else 1f, tween(140), label = "key")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = lift; scaleY = lift }
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.07f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        val ink = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.82f)
        when (key) {
            KEY_VOICE -> Icon(Icons.Rounded.Mic, contentDescription = "Voice search", tint = if (focused) ink else com.lumera.app.os.OsOn.lit, modifier = Modifier.size(20.dp))
            KEY_DELETE -> Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "Delete", tint = ink, modifier = Modifier.size(18.dp))
            KEY_SPACE -> Text("space", color = ink, fontSize = 13.sp)
            KEY_PAGE -> Text(label ?: "&123", color = ink, fontSize = 13.sp)
            else -> Text(label ?: key, color = ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun OsChips(state: SearchViewModel.SearchState, viewModel: SearchViewModel, over: FocusRequester? = null) {
    data class Chip(val label: String, val on: Boolean, val gap: Boolean = false, val pick: () -> Unit)
    val chips = buildList {
        if (state.availableTypes.size > 1) state.availableTypes.forEach { t ->
            val label = when (t) { "movie" -> "Films"; "series" -> "Series"; else -> t.replaceFirstChar { it.uppercase() } }
            add(Chip(label, t == state.selectedType) { viewModel.selectType(t) })
        }
        // The catalogs a little apart from the kinds: two choices, one of each
        val apart = isNotEmpty()
        state.availableCatalogs.forEachIndexed { n, c ->
            add(Chip(com.lumera.app.os.osListName(c.catalogName), c == state.selectedCatalog, gap = apart && n == 0) { viewModel.selectCatalog(c) })
        }
    }
    val chipRow = androidx.compose.foundation.lazy.rememberLazyListState()
    // (only while a chip is cut by the edge or waits past it: the room past the last chip let the
    // row "scroll" with every chip in view, and round 42's sixth chip read "Fea" in the fade)
    val cut by remember {
        androidx.compose.runtime.derivedStateOf {
            val info = chipRow.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            last != null && (last.index < info.totalItemsCount - 1 || last.offset + last.size > info.viewportEndOffset)
        }
    }
    LazyRow(
        state = chipRow,
        // More chips past the edge fade out there instead of stopping at a cut
        modifier = Modifier.osTrailingFade(80.dp) { cut },
        // (a little closer and narrower, so three kinds and three lists stand whole side by side)
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        // room past the last chip, so it can come fully out of the fade
        contentPadding = PaddingValues(start = 4.dp, end = 84.dp, top = 4.dp, bottom = 4.dp),
    ) {
        itemsIndexed(chips) { i, chip ->
            var focused by remember { mutableStateOf(false) }
            val shape = RoundedCornerShape(50)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    // the lists a little apart from the kinds, a hairline between the two groups
                    // (critic round 3: two groups in one undivided row)
                    .then(
                        if (chip.gap) Modifier
                            .padding(start = 18.dp)
                            .drawBehind {
                                val line = 16.dp.toPx()
                                drawRect(
                                    Color.White.copy(alpha = 0.22f),
                                    topLeft = androidx.compose.ui.geometry.Offset(-12.dp.toPx(), (size.height - line) / 2f),
                                    size = androidx.compose.ui.geometry.Size(1.dp.toPx(), line)
                                )
                            }
                        else Modifier
                    )
                    .then(if (i == chips.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                    // (from any of them: a wish past the edge is out of sight, and Up never goes to one)
                    .then(if (over != null) Modifier.focusProperties { up = over } else Modifier)
                    .height(32.dp)
                    .clip(shape)
                    // Chosen as everywhere else in the OS: a filled grey pill, never a coloured ring
                    // (round 24: the cyan ring here was the only one of its kind)
                    .background(
                        when {
                            focused -> Color(0xFFF4FBFF)
                            // (round 13: at .22 the chosen one barely stood from the rest)
                            chip.on -> Color.White.copy(alpha = 0.34f)
                            else -> Color.White.copy(alpha = 0.06f)
                        }
                    )
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = chip.pick)
                    // (round 43: "Featured" still cut at 13: three kinds and three lists in 460 dp)
                    .padding(horizontal = 11.dp)
            ) {
                Text(
                    chip.label,
                    // (the chosen one in full white and a weight up, the rest quieter: chosen read
                    // only as a slightly lighter glass, round 3)
                    color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = if (chip.on) 1f else 0.6f),
                    fontWeight = if (chip.on) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }
        }
    }
}

/** Apps whose name, or a word of it, starts with [query] (two letters at least), best first, four at most. */
internal fun appMatches(apps: List<com.lumera.app.launcher.InstalledApp>, query: String): List<com.lumera.app.launcher.InstalledApp> =
    // (one way of matching for the whole search: the apps, the games; see OneSearch)
    com.lumera.app.os.OneSearch.best(apps, query, most = 4) { it.name }

/** The apps that fit the search: "Apps" and their names as pills, white in focus, as the chips. */
@Composable
private fun OsAppHits(apps: List<com.lumera.app.launcher.InstalledApp>, onOpen: (com.lumera.app.launcher.InstalledApp) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text("APPS", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp)
        Spacer(Modifier.width(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            apps.forEachIndexed { i, app ->
                var focused by remember { mutableStateOf(false) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .then(if (i == apps.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                        .height(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (focused) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.1f))
                        .onFocusChanged { focused = it.isFocused }
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpen(app) }
                        .padding(start = 6.dp, end = 16.dp)
                ) {
                    // The app's own icon at the pill's start, as Home shows it (round 37: a pill of
                    // words alone read as one more filter chip)
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val icon = androidx.compose.runtime.produceState(com.lumera.app.launcher.AppArt.cached(app.packageName, false), app.packageName) {
                        if (value == null) value = com.lumera.app.launcher.AppArt.load(context, app.packageName, banner = false)
                    }.value
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (icon != null) androidx.compose.foundation.Image(
                            icon, null,
                            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                        ) else Spacer(Modifier.width(10.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(app.name, color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The games that fit the search: "Games" and their names as pills with their covers, played on OK. */
@Composable
private fun OsGameHits(games: List<com.lumera.app.launcher.AnyGame>, onPlay: (com.lumera.app.launcher.AnyGame) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        // (one heading style with People, Live TV and On TV below it: round 56 saw small caps here alone)
        Text("Games", fontFamily = GlassFamily, color = Color.White.copy(alpha = 0.86f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 72.dp))
        Spacer(Modifier.width(14.dp))
        // (a row that scrolls with the focus: a chip that didn't fit was cut mid-word at the page's
        // margin, round 52; it melts out there, round 56; and ends at the margin, not the screen's
        // edge, whole-OS round 60: run on past it, the chips met the bezel mid-word)
        val row = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.hitRowFade(row)) {
            itemsIndexed(games) { i, g ->
                var focused by remember { mutableStateOf(false) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .then(if (i == games.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                        .height(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (focused) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.1f))
                        .onFocusChanged { focused = it.isFocused }
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onPlay(g) }
                        .padding(start = 6.dp, end = 16.dp)
                ) {
                    val cover = com.lumera.app.launcher.rememberGameCover(g)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (cover != null) androidx.compose.foundation.Image(
                            cover, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
                        ) else Box(
                            Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(g.color.copy(alpha = 0.55f)),
                            contentAlignment = Alignment.Center
                        ) {
                            // (no box art yet: the console's own tag, or the game's first letter,
                            // so the square never stands blank: Mario Kart 64's was an empty
                            // plate, whole-OS round 58, 4k-145)
                            Text(
                                g.classic?.let { com.lumera.app.launcher.cartridgeTag(it.console) }?.takeIf { it.length <= 4 } ?: g.title.take(1),
                                color = Color.White, fontSize = 8.sp, lineHeight = 9.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, softWrap = false
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        // (300 dp: "The Super Mario Galaxy M…" was cut at 220, whole-OS round 58)
                        Text(g.title, color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 300.dp))
                        Spacer(Modifier.width(8.dp))
                        // Where it plays, small: the PC's name or the console's
                        Text(g.group, color = if (focused) Color(0xFF55607A) else Color.White.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
                    }
                }
            }
        }
    }
}

/** One line of hits over the titles: its kind in small caps, then pills that melt out at the page's margin. */
/** [all] with those that fit whole side by side in [room] first, each in its turn, and the rest after them. */
internal fun <T> osFitFirst(all: List<T>, room: Float, wide: (T) -> Float): List<T> {
    var left = room
    val (now, later) = all.partition { val w = wide(it); (w <= left).also { fits -> if (fits) left -= w } }
    return now + later
}

@Composable
private fun <T> OsHitLine(label: String, hits: List<T>, first: FocusRequester? = null, whole: Boolean = false, pill: @Composable (T, Boolean) -> Unit, onFocus: (T) -> Unit = {}, onOpen: (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        // (every line's pills start at one x, whatever its label: "Live TV" and "On TV" set them
        // 10 px apart, whole-OS round 56)
        Text(label, fontFamily = GlassFamily, color = Color.White.copy(alpha = 0.86f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, modifier = Modifier.widthIn(min = 72.dp))
        Spacer(Modifier.width(14.dp))
        val row = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = if (whole) Modifier else Modifier.hitRowFade(row)) {
            itemsIndexed(hits) { i, hit ->
                var focused by remember { mutableStateOf(false) }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        // ([whole]: one that stands partly past the edge waits out of sight till the focus
                        // brings it in: a wish cut mid-word is none, critic film round 71)
                        .then(if (!whole) Modifier else Modifier.graphicsLayer {
                            val info = row.layoutInfo
                            val me = info.visibleItemsInfo.firstOrNull { it.index == i }
                            alpha = if (me == null || (me.offset >= info.viewportStartOffset - 1 && me.offset + me.size <= info.viewportEndOffset + 1)) 1f else 0f
                        })
                        .then(if (i == hits.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                        .then(if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier)
                        .height(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (focused) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.1f))
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus(hit) }
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpen(hit) }
                        .padding(start = 5.dp, end = 16.dp)
                ) { pill(hit, focused) }
            }
        }
    }
}

/** The people a search found: their face in a circle, their name, and what they are known for. */
@Composable
private fun OsPeopleHits(people: List<com.lumera.app.data.tmdb.TmdbPersonHit>, onOpen: (com.lumera.app.data.tmdb.TmdbPersonHit) -> Unit) {
    val context = LocalContext.current
    val ahead = remember { com.lumera.app.ui.details.TitleAhead.from(context) }
    OsHitLine("People", people, pill = { p, focused ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = p.photo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(24.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))
            )
            Spacer(Modifier.width(8.dp))
            Text(p.name, color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            val about = p.knownFor ?: osRoleOf(p.department)
            if (about != null) {
                Spacer(Modifier.width(8.dp))
                Text(about, color = if (focused) Color(0xFF55607A) else Color.White.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
            }
        }
    }, onFocus = { ahead.person(it.tmdbId) }, onOpen = onOpen)
}

/** The live channels a search found: the channel's logo, its name and what is on it now. */
@Composable
private fun OsChannelHits(
    channels: List<com.lumera.app.livetv.IptvChannel>,
    onAir: (com.lumera.app.livetv.IptvChannel) -> String?,
    onTune: (com.lumera.app.livetv.IptvChannel) -> Unit
) {
    OsHitLine("Live TV", channels, pill = { c, focused ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(width = 34.dp, height = 22.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF0B1426))
            ) {
                if (c.logo.isNotBlank()) AsyncImage(model = c.logo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
                // (the guide's own letters, "N24", "NOR", set on the tile's middle: one "N" sat 6 px
                // low, whole-OS round 56)
                else Text(
                    com.lumera.app.livetv.osChannelLetters(c.name),
                    color = Color.White.copy(alpha = 0.8f), fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    style = androidx.compose.ui.text.TextStyle(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(c.said, color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
            val on = onAir(c)
            if (on != null) {
                Spacer(Modifier.width(8.dp))
                Text(on, color = if (focused) Color(0xFF55607A) else Color.White.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
            }
        }
    }, onOpen = onTune)
}

/**
 * What is on the household's channels that fits the search: "On TV", each programme as a pill with
 * its channel's mark, when it is on ("On now" or its start) and its name; a bell once a reminder
 * is set for it.
 */
@Composable
private fun OsProgrammeHits(
    hits: List<Pair<com.lumera.app.livetv.IptvChannel, com.lumera.app.livetv.Programme>>,
    reminded: Set<String>,
    onOpen: (Pair<com.lumera.app.livetv.IptvChannel, com.lumera.app.livetv.Programme>) -> Unit
) {
    val now = remember(hits) { System.currentTimeMillis() }
    OsHitLine("On TV", hits, pill = { (c, p), focused ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(width = 34.dp, height = 22.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF0B1426))
            ) {
                if (c.logo.isNotBlank()) AsyncImage(model = c.logo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(2.dp))
                // (the guide's own letters, "N24", "NOR", set on the tile's middle: one "N" sat 6 px
                // low, whole-OS round 56)
                else Text(
                    com.lumera.app.livetv.osChannelLetters(c.name),
                    color = Color.White.copy(alpha = 0.8f), fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    style = androidx.compose.ui.text.TextStyle(platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))
                )
            }
            Spacer(Modifier.width(8.dp))
            val onNow = p.start <= now
            Text(
                if (onNow) "On now" else com.lumera.app.livetv.hhmm(p.start),
                color = if (focused) com.lumera.app.os.OsOn.ink else com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f),
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
            Spacer(Modifier.width(8.dp))
            Text(p.title, color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
            Spacer(Modifier.width(8.dp))
            Text(c.said, color = if (focused) Color(0xFF55607A) else Color.White.copy(alpha = 0.5f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
            if (c.id + "@" + p.start in reminded) {
                Spacer(Modifier.width(6.dp))
                androidx.compose.material3.Icon(
                    Icons.Rounded.Notifications, contentDescription = "Reminder set",
                    tint = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }, onOpen = onOpen)
}

/**
 * The programmes on now or in the next 12 hours whose name fits [query], the best fits first and
 * the same name only once (its next showing), said in the order they are on.
 */
internal fun osProgrammeHits(
    channels: List<com.lumera.app.livetv.IptvChannel>,
    guide: Map<String, List<com.lumera.app.livetv.Programme>>,
    query: String,
    now: Long,
    most: Int = 6
): List<Pair<com.lumera.app.livetv.IptvChannel, com.lumera.app.livetv.Programme>> {
    val first = query.trim().lowercase().split(Regex("\\s+")).firstOrNull { it.isNotEmpty() } ?: return emptyList()
    val until = now + 12 * 3_600_000L
    val pool = ArrayList<Pair<com.lumera.app.livetv.IptvChannel, com.lumera.app.livetv.Programme>>()
    for (c in channels) {
        val shows = guide[c.epgId] ?: continue
        for (p in shows) if (p.stop > now && p.start < until && p.title.contains(first, ignoreCase = true)) pool.add(c to p)
    }
    pool.sortBy { it.second.start }
    return com.lumera.app.os.OneSearch.best(pool, query, most) { it.second.title }.sortedBy { it.second.start }
}

/** YouTube's videos for the search: "On YouTube" over one row of pictures, each opening in Neon YouTube. */
@Composable
private fun OsTubeRow(videos: List<com.lumera.app.youtube.YtVideo>, onOpen: (com.lumera.app.youtube.YtVideo) -> Unit, firstModifier: Modifier) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)) {
            com.lumera.app.launcher.NeonGlyph(com.lumera.app.launcher.Glyph.YouTube, Color(0xFFFF4D6D), Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("On YouTube", fontFamily = GlassFamily, color = Color.White.copy(alpha = 0.9f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        // (on to the screen's edge, as a row of pictures runs on a TV: the next card's words were cut
        // at the page's margin, round 52)
        // (from the posters' own left edge, and what runs past the page's margin melts out there as
        // other rows peek: the tiles started 5 px right of the posters and ran hard to 1232,
        // critic film round 26)
        val tubeRow = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = tubeRow,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            // (the fade inside the row's own bounds: bled past them, the pane cut the tile 26 px
            // past the posters on a hard corner before the fade could take it, critic film round 27)
            contentPadding = PaddingValues(start = 0.dp, end = 24.dp),
            modifier = Modifier.osTrailingFade(96.dp) { tubeRow.canScrollForward }
        ) {
            itemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
                var focused by remember { mutableStateOf(false) }
                val grow by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.06f else 1f, label = "tube")
                Column(Modifier.width(232.dp).zIndex(if (focused) 1f else 0f)) {
                    Box(
                        Modifier
                            .then(if (i == 0) firstModifier else Modifier)
                            .then(if (i == videos.lastIndex) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                            .graphicsLayer { scaleX = grow; scaleY = grow }
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .then(if (focused) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier)
                            .onFocusChanged { focused = it.isFocused }
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpen(v) }
                    ) {
                        // (under the picture, the play mark YouTube's own cards wait with: a card
                        // whose picture has not come read as an empty glass slab, a failed
                        // thumbnail, critic film round 28)
                        com.lumera.app.launcher.NeonGlyph(com.lumera.app.launcher.Glyph.YouTube, Color.White.copy(alpha = 0.22f), Modifier.align(Alignment.Center).size(36.dp))
                        AsyncImage(model = v.wideThumb ?: v.thumb, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        val length = when {
                            v.isLive -> "LIVE"
                            v.durationMs > 0 -> com.lumera.app.youtube.ui.formatDuration(v.durationMs)
                            else -> null
                        }
                        if (length != null) Text(
                            length, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(v.title, color = Color.White.copy(alpha = if (focused) 1f else 0.88f), fontFamily = GlassFamily, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
                    // The channel, views and age as YouTube's own rows write them: one separator,
                    // and a bare count says it is views (critic round 2: "360codMW3 • 14 • 14y ago")
                    val line = remember(v.channel, v.subtitle) {
                        com.lumera.app.youtube.HomeRows.cardLine(v.channel, v.subtitle)
                            .split(Regex("\\s*[•·]\\s*|\\s{2,}|\\n")).map { it.trim() }.filter { it.isNotEmpty() }
                            .distinctBy { p -> p.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { p } }
                            .mapIndexed { i, part -> if (i > 0 && Regex("[\\d.,]+\\s?[KMB]?").matches(part)) "$part views" else com.lumera.app.youtube.HomeRows.shortAge(part) }
                            .joinToString("  \u00B7  ")
                    }
                    if (line.isNotBlank()) Text(line, color = Color.White.copy(alpha = 0.55f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun OsSearchNote(title: String, detail: String?) {
    Column(Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White.copy(alpha = 0.85f), fontFamily = GlassFamily, fontSize = 22.sp, fontWeight = FontWeight.Medium)
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            Text(detail, color = Color.White.copy(alpha = 0.65f), fontFamily = GlassFamily, fontSize = 16.sp)
        }
    }
}

/** The wish chip the focus goes back to once the search has run again without (or with) a part. */
private object OsWishFocus {
    val chip = mutableStateOf<Int?>(null)
}

/**
 * What a wish was understood as, over its titles: "UNDERSTOOD AS", then each part as a chip, so a
 * misread can be put right: OK on a chip searches again without it (critic film round 23: plain
 * words, "Comedy · 1990s · Under 2 h · Films", could only be read). Up from the titles reaches it.
 */
@Composable
private fun OsWishHead(words: List<String>, leftOut: List<String>, onDrop: (String) -> Unit, onRestore: (String) -> Unit) {
    // (after OK the focus stays in the chips, on the one that took the dropped one's place; it
    // was lost with the chip, round 24)
    // (the chip to come back to is kept outside the head: the search runs again and the results,
    // the head with them, are laid out anew, so a mark kept in the head went with it and after
    // OK nothing was in focus and no hint said what OK does, critic film round 25)
    // (each part in its own place, a left-out one where it stood: "+ 1990s" jumped to the row's
    // end and the chips moved under the focus, critic film round 30; the order a wish is read
    // in: story, decade, length, kind)
    val parts = (words.map { it to false } + leftOut.map { it to true }).sortedBy { (w, _) -> osWishPartRank(w) }
    val requesters = remember(parts.size) { List(parts.size) { FocusRequester() } }
    var refocus by OsWishFocus.chip
    var anyFocused by remember { mutableStateOf(false) }
    LaunchedEffect(words, leftOut) {
        val at = refocus ?: return@LaunchedEffect
        // (tried until a chip holds the focus: the head may still be on its way in)
        repeat(10) {
            kotlinx.coroutines.delay(60)
            runCatching { requesters[at.coerceIn(0, requesters.lastIndex)].requestFocus() }
            if (anyFocused) { refocus = null; return@LaunchedEffect }
        }
        refocus = null
    }
    // (the chip in focus by its place in the row, not by its word: the row is laid out anew
    // after OK, the focus stays on the chip in that place, and a mark kept per word was lost, so
    // the chip in focus showed no plate and the hint named the chip gone, critic film round 28)
    var focusedAt by remember { mutableStateOf(-1) }
    // (on the column's own line, where the posters and the other heads start: 4 dp in, the head
    // and UNDERSTOOD AS stood 6 px right of them, critic film round 30)
    Column(Modifier.padding(bottom = 2.dp)) {
        // (the key's hint on the head's own line: at the row's end it ran off the screen, "OK L")
        // (the hint at the line's right end, apart from the label: run on from it, it read as
        // part of it, critic film round 30)
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("UNDERSTOOD AS", fontFamily = GlassFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.9f))
            val shown = parts.getOrNull(focusedAt)
            if (shown != null && (shown.second || words.size > 1)) {
                // (near the chips it acts on, a hairline keeping it apart from the label, as the
                // title page sets its hold hint apart: at the line's far end it stood 265 px from
                // the chip in focus, critic film round 32)
                Spacer(Modifier.width(16.dp))
                Box(Modifier.size(width = 1.dp, height = 14.dp).background(Color.White.copy(alpha = 0.28f)))
                Spacer(Modifier.width(16.dp))
                com.lumera.app.os.OsKeyHint("OK", if (shown.second) "Put ${shown.first} back" else "Leave out ${shown.first}")
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            parts.forEachIndexed { index, part ->
                val (word, out) = part
                val focused = focusedAt == index
                val canDrop = !out && words.size > 1
                val shape = RoundedCornerShape(50)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .focusRequester(requesters[index])
                        .height(32.dp)
                        .clip(shape)
                        .background(if (focused) Color(0xFFF4FBFF) else if (out) Color.Transparent else Color.White.copy(alpha = 0.1f))
                        // (a part left out: an outline only, "+ 1990s", there to put back)
                        .border(1.dp, if (focused) Color.Transparent else Color.White.copy(alpha = if (out) 0.3f else 0.14f), shape)
                        .onFocusChanged {
                            if (it.isFocused) { focusedAt = index; anyFocused = true }
                            else if (focusedAt == index) { focusedAt = -1; anyFocused = false }
                        }
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (out) { refocus = index; onRestore(word) }
                            else if (canDrop) { refocus = index; onDrop(word) }
                        }
                        .padding(start = 14.dp, end = if (canDrop) 10.dp else 14.dp)
                ) {
                    Text(
                        if (out) "+ $word" else word,
                        color = if (focused) Color(0xFF0A1530) else Color.White.copy(alpha = if (out) 0.6f else 0.9f),
                        fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false
                    )
                    if (canDrop) {
                        Spacer(Modifier.width(6.dp))
                        androidx.compose.material3.Icon(
                            Icons.Filled.Close,
                            contentDescription = "Leave out $word",
                            tint = if (focused) Color(0xFF55607A) else Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        // (what the posters under it are, in a sentence: "Comedy films from the 1990s, under 2 h,
        // best known first", critic film round 26)
        Spacer(Modifier.height(14.dp))
        Text(
            remember(words) { osWishLine(words) },
            fontFamily = GlassFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Where a wish's part stands among its chips: what kind of story, the decade, the length, films or series. */
internal fun osWishPartRank(word: String): Int = when {
    word.matches(Regex("\\d{4}s")) -> 1
    word.startsWith("Under ") -> 2
    word == "Films" || word == "Series" -> 3
    else -> 0
}

@Composable
private fun OsResults(
    items: List<MetaItem>,
    topHit: Boolean,
    title: String?,
    /** A grey line under [title]: "Nothing found for “…”". */
    note: String? = null,
    /** [note] on the head's own line, right of [title], so the grid under it stays where it was. */
    noteBeside: Boolean = false,
    tube: List<com.lumera.app.youtube.YtVideo> = emptyList(),
    onTube: (com.lumera.app.youtube.YtVideo) -> Unit = {},
    entryRequester: FocusRequester,
    lastFocusedId: String?,
    onFocusedIdChange: (String?) -> Unit,
    onClick: (MetaItem) -> Unit,
    onNearEnd: () -> Unit,
    watchedIds: Set<String>,
    person: com.lumera.app.data.tmdb.TmdbPersonHit? = null,
    fullHit: MetaItem? = null,
    known: List<Pair<MetaItem, String?>> = emptyList(),
    onPerson: (com.lumera.app.data.tmdb.TmdbPersonHit) -> Unit = {},
    /** What a wish was understood as, each part a chip OK leaves out. */
    wish: List<String> = emptyList(),
    onDropWish: (String) -> Unit = {},
    wishLeftOut: List<String> = emptyList(),
    onRestoreWish: (String) -> Unit = {},
    /** What else fits the search (games, programmes, people), a line each, under the best match. */
    besides: (@Composable () -> Unit)? = null
) {
    val grid = rememberLazyGridState()
    val bothKinds = remember(items) { items.map { it.type == "series" || it.type == "anime" }.distinct().size > 1 }
    // (a person who is the best match stands first, and every title is a poster under them:
    // first a row of what they are known for, then the titles with their name in them)
    val hit = if (topHit && person == null) fullHit?.takeIf { it.id == items.first().id } ?: items.first() else null
    val knownRow = if (topHit && person != null) known.take(OS_COLUMNS) else emptyList()
    val knownNames = knownRow.mapTo(HashSet()) { it.first.name.lowercase() }
    val rest = (if (hit != null) items.drop(1) else items).filter { it.name.lowercase() !in knownNames }
    val lead = knownRow.size
    // Back from a title's page, the focus lands on the card you left (or the first one)
    val order = knownRow.map { it.first } + (if (hit != null) listOf(hit) else emptyList()) + rest
    val remembered = order.indexOfFirst { it.id == lastFocusedId }.takeIf { it >= 0 } ?: 0
    val personFirst = topHit && person != null && order.none { it.id == lastFocusedId }
    LaunchedEffect(grid, rest.size) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { last -> if (last >= rest.size - OS_COLUMNS * 2) onNearEnd() }
    }
    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Fixed(OS_COLUMNS),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 48.dp),
        // (scrolled, what goes up fades out under the chips above, as the game view's top band does:
        // the top result was cut hard there, round 52)
        // (and the next heading at the frame's foot melts into it: a bare "On YouTube" stood under
        // the title-safe line, critic film round 18)
        modifier = Modifier.fillMaxSize().topFade { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 0 }
            .osBottomFade(40.dp) { grid.canScrollForward }
    ) {
        if (topHit && person != null) {
            // (in a Box: a grid gives its items a fixed width, so the card's own narrower width
            // was stretched back to the column and grown it still ended 20 px past, round 12)
            item(key = "top-person", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth()) {
                OsPersonTopHit(
                    person = person,
                    // (behind them a still of their work, the one they're known for when it's among
                    // the titles; their own face blown up there cut it at the eyes, round 6)
                    art = (knownRow.map { it.first }.firstOrNull { !it.background.isNullOrBlank() }
                        ?: items.firstOrNull { it.name.equals(person.knownFor, ignoreCase = true) }
                        ?: items.firstOrNull { !it.background.isNullOrBlank() })?.background,
                    onClick = { onPerson(person) },
                    modifier = (if (personFirst) Modifier.focusRequester(entryRequester) else Modifier).osAhead { this.person(person.tmdbId) }
                )
            } }
            if (knownRow.isNotEmpty()) {
                item(key = "person-known-title", span = { GridItemSpan(maxLineSpan) }) {
                    OsSectionLabel("Known for")
                }
                // (a name the row's others share drops it: "Spider-Man: Homecoming", "Spider-Man: No Way
                // Home" read "Spider-Man: Homecomi…" and "Spider-Man: No Way H…", critic film round 11)
                val shown = osRowNames(knownRow.map { it.first.name })
                itemsIndexed(knownRow, key = { i, k -> "known:${k.first.id}#$i" }) { i, k ->
                    OsPosterCell(k.first, i, remembered, personFirst, entryRequester, watchedIds, onFocusedIdChange, onClick, part = k.second, shownName = shown.getOrNull(i))
                }
            }
            if (besides != null) item(key = "besides", span = { GridItemSpan(maxLineSpan) }) { besides() }
            if (rest.isNotEmpty()) item(key = "person-films-title", span = { GridItemSpan(maxLineSpan) }) {
                OsSectionLabel(if (knownRow.isNotEmpty()) "More films and series" else "Films and series")
            }
        } else if (hit != null) {
            item(key = "top-hit", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth()) {
                OsTopHit(
                    item = hit,
                    onClick = { onClick(hit) },
                    modifier = Modifier
                        .then(if (remembered == 0) Modifier.focusRequester(entryRequester) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocusedIdChange(hit.id) }
                        .osAhead { this.title(hit.type, hit.id, hit.addonBaseUrl, hit.name, hit.background, hit.poster, card = hit) }
                )
            } }
            if (besides != null) item(key = "besides", span = { GridItemSpan(maxLineSpan) }) { besides() }
        } else if (wish.isNotEmpty()) {
            item(key = "wish", span = { GridItemSpan(maxLineSpan) }) {
                OsWishHead(wish, wishLeftOut, onDropWish, onRestoreWish)
            }
        } else if (!title.isNullOrBlank()) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                if (noteBeside && !note.isNullOrBlank()) Row(Modifier.fillMaxWidth()) {
                    Text(title, fontFamily = GlassFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline())
                    Spacer(Modifier.width(18.dp))
                    Text(note, fontFamily = GlassFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline().weight(1f, fill = false))
                } else Column {
                    Text(title, fontFamily = GlassFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // (what was not found, on a grey line of its own and whole: after the head
                    // it was cut to "nothing found for “funny 90s films …", critic film round 30)
                    if (!note.isNullOrBlank()) Text(note, fontFamily = GlassFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.55f), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        // The films and series first (what the film app's search is for), their first row right
        // under the best match; then what YouTube has for it, one row of videos; then the rest of
        // the titles (critic: YouTube stood above the catalogue's own matches)
        val firstRow = rest.take(OS_COLUMNS)
        val more = rest.drop(OS_COLUMNS)
        if (tube.isNotEmpty() && hit != null && rest.isNotEmpty()) item(key = "films-title", span = { GridItemSpan(maxLineSpan) }) {
            OsSectionLabel("Films and series")
        }
        itemsIndexed(firstRow, key = { i, m -> "${m.id}#$i" }) { i, m ->
            val index = lead + if (hit != null) i + 1 else i
            OsPosterCell(m, index, remembered, hit != null || personFirst, entryRequester, watchedIds, onFocusedIdChange, onClick, kindShown = bothKinds)
        }
        if (tube.isNotEmpty()) {
            item(key = "youtube", span = { GridItemSpan(maxLineSpan) }) {
                OsTubeRow(tube, onTube, if (items.isEmpty()) Modifier.focusRequester(entryRequester) else Modifier)
            }
            if (more.isNotEmpty()) item(key = "more-title", span = { GridItemSpan(maxLineSpan) }) {
                OsSectionLabel("More films and series")
            }
        }
        itemsIndexed(more, key = { i, m -> "${m.id}#${i + OS_COLUMNS}" }) { i, m ->
            val index = lead + (if (hit != null) i + 1 else i) + OS_COLUMNS
            OsPosterCell(m, index, remembered, hit != null || personFirst, entryRequester, watchedIds, onFocusedIdChange, onClick, kindShown = bothKinds)
        }
    }
}

@Composable
private fun OsSectionLabel(text: String) {
    // (as the page's other headings, "Popular films": grey capitals here read as a second style,
    // critic film round 6)
    Text(text, fontFamily = GlassFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.9f), maxLines = 1, modifier = Modifier.padding(top = 6.dp))
}

/**
 * One title's poster in the results, its name and year under it, as the TV apps' search grids
 * write them (critic round 2: two posters of "Dune" could not be told apart until focused).
 */
@Composable
private fun OsPosterCell(
    m: MetaItem,
    index: Int,
    remembered: Int,
    hasHit: Boolean,
    entryRequester: FocusRequester,
    watchedIds: Set<String>,
    onFocusedIdChange: (String?) -> Unit,
    onClick: (MetaItem) -> Unit,
    /** In a person's "Known for" row: who they played in it, or their job on it. */
    part: String? = null,
    /** The name as the row writes it, when shorter than the title's own. */
    shownName: String? = null,
    /** False when every title here is of one kind (a Films chip, a wish for series): the caption leaves the kind out. */
    kindShown: Boolean = true
) {
    val name = shownName ?: m.name
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.zIndex(if (focused) 1f else 0f)) {
        LumeraCard(
            title = m.name,
            posterUrl = m.poster,
            onClick = { onClick(m) },
            // (watched says its tick before the caption: on the poster it lay over the title, critic film round 73)
            foldId = m.id,
            // (one not out at home says so at its top, as the title page's rows do: "In cinemas")
            badge = (OsSearchAirs.chips[m.id] ?: com.lumera.app.os.OsComingSoon.searchChips[m.id]?.takeIf { it.isNotEmpty() })?.let { com.lumera.app.os.OsComingSoon.TOP + it },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .then(if (index == remembered && !(hasHit && remembered == 0)) Modifier.focusRequester(entryRequester) else Modifier)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocusedIdChange(m.id) }
                .osAhead { this.title(m.type, m.id, m.addonBaseUrl, m.name, m.background, m.poster, card = m) }
        )
        val year = m.releaseInfo?.take(4)?.takeIf { y -> y.length == 4 && y.all { it.isDigit() } }
        // (under the lift of the poster in focus, which grows some 8 dp at its foot)
        Spacer(Modifier.height(10.dp))
        // (one size for every name: stepped down for a word too long for the cell, critic film
        // round 4, the row read as two sizes, round 35)
        val nameSize = 13f
        // (a short name over its short part, "Dune:" over "Part Three": balanced breaking still
        // made "Dune: Part" over "Three" beside "Dune:" over "Part Two", critic film round 33)
        val shown = remember(name) { osCaptionBreak(name) }
        // (balanced breaking gives up when the balance runs to a third line: "The Big" over
        // "Bang Theo…", where "The Big Bang" over "Theory" fits, critic film round 34)
        var plainBreak by remember(name) { mutableStateOf(false) }
        // (cut on the last whole letter of line two, never "Funny and …" with a space before the
        // dots, critic film round 36)
        var cut by remember(name) { mutableStateOf<String?>(null) }
        // (cut in the middle where the end says more, "Home Alone 2:" over "… New York": [cutCap]
        // letters of line two, a little less on each layout that still runs long)
        var cutHead by remember(name) { mutableStateOf("") }
        var cutRest by remember(name) { mutableStateOf("") }
        var cutEnd by remember(name) { mutableStateOf<String?>(null) }
        var cutCap by remember(name) { mutableIntStateOf(-1) }
        // (a word is hyphenated only once it was seen not to fit the cell: from ten letters up, "The
        // Ter-" over "minator" was broken where "Terminator" had a line to itself, critic film round 73)
        var broken by remember(name) { mutableStateOf(false) }
        // (the letters a hair closer before any word is cut out: "Future Part II" missed its line by
        // one letter and read "Back to the … Part II")
        var close by remember(name) { mutableStateOf(false) }
        Text(
            cut ?: shown,
            fontFamily = GlassFamily, fontSize = nameSize.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp,
            color = Color.White.copy(alpha = if (focused) 0.96f else 0.74f),
            // (two lines, kept for every name so the year lines stand level: on one, four names
            // in five were cut, "Dune: Part …", critic round 3)
            // (broken in balance, "Dune:" over "Part Two", not "Dune: Part" over "Two", critic
            // film round 32)
            // (a word wider than the cell is hyphenated, "Homecom-" over "ing", never cut bare,
            // "Homeco" over "ming", critic film round 36)
            style = androidx.compose.ui.text.TextStyle(
                lineBreak = if (plainBreak) androidx.compose.ui.text.style.LineBreak.Simple else androidx.compose.ui.text.style.LineBreak.Heading,
                // (only for a word too wide for the cell: balanced breaking hyphenated words that
                // fit, "Tru-" over "man Show", "Mon-" over "sters, Inc.", critic film round 37)
                letterSpacing = if (close) (-0.3).sp else 0.sp,
                hyphens = if (broken) androidx.compose.ui.text.style.Hyphens.Auto else androidx.compose.ui.text.style.Hyphens.None
            ),
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis,
            // (one size for every caption, a long one ending in "…" on its second line: stepped
            // down to fit, "The Big Bang Theory" stood 2 pt smaller and its year line higher than
            // the row's, critic film round 35)
            onTextLayout = { r ->
                val end0 = if (r.lineCount >= 2) r.getLineEnd(0) else 0
                val words = cut ?: shown
                if (!broken && end0 in 1 until words.length && words[end0 - 1].isLetter() && words[end0].isLetter()) broken = true
                else if (r.hasVisualOverflow && !plainBreak) plainBreak = true
                else if (r.hasVisualOverflow && !close) close = true
                else if (r.lineCount >= 2 && r.isLineEllipsized(1)) {
                    if (cut == null) {
                        val end = r.getLineEnd(1, visibleEnd = true).coerceAtMost(shown.length)
                        val kept = shown.take(end).trimEnd().trimEnd(',', '.', ':', ';', '-', '\u2013')
                        if (kept.isNotEmpty() && kept.length < shown.length) cutEnd = kept + "\u2026"
                        val first = r.getLineEnd(0).coerceAtMost(shown.length)
                        cutHead = shown.take(first).trimEnd()
                        cutRest = shown.drop(first).trim()
                        cutCap = end - r.getLineStart(1)
                        cut = osMiddleCut(cutHead, cutRest, cutCap, OsSearchTyped.words) ?: cutEnd
                    } else if (cut != cutEnd && cutCap > 4) {
                        cutCap -= 2
                        cut = osMiddleCut(cutHead, cutRest, cutCap, OsSearchTyped.words) ?: cutEnd
                    }
                }
            },
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        val seen = m.id in watchedIds || OsCalled.days[m.id] != null
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        // (a tick before the day it was seen, and after the year it was made: "\u2713 2026" and "\u2713 1990" side by
        // side were a day seen and a film's age, critic film round 74)
        val day = OsCalled.days[m.id]
        if (day != null) SeenTick(Modifier.padding(end = 3.dp))
        Text(
            // (kind first, then year, as the top result and every facts line say it, round 6)
            // (in a person's row, their part in it, "Rue · 2019", as their page captions it)
            // (the year first in a person's row, so a long part never cuts it, "2019 · Rue Bennett")
            // (a long part by its first name, "2019 · Rue", so it never ends in "Rue Be…", round 13)
            // (the kind only where the titles are of both: "Film · 2021" under every poster of a
            // Films search said nothing, critic film round 23)
            // (one's own stamped ones: the day they were seen, critic film round 72)
            // (after its tick the day alone: "Seen 10 M\u2026" did not fit beside it)
            day?.removePrefix("Seen ")?.replaceFirstChar { it.uppercaseChar() } ?: (if (part != null) listOfNotNull(year, osShortPart(part, year))
            else listOfNotNull((if (m.type == "series" || m.type == "anime") "Series" else "Film").takeIf { kindShown || year == null }, year)).joinToString(" · "),
            overflow = TextOverflow.Ellipsis,
            fontFamily = GlassFamily, fontSize = 11.sp, lineHeight = 14.sp,
            color = Color.White.copy(alpha = if (focused) 0.7f else 0.48f),
            maxLines = 1,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (seen && day == null) SeenTick(Modifier.padding(start = 5.dp))
        }
    }
}

@Composable
private fun SeenTick(modifier: Modifier) = Icon(Icons.Rounded.Check, contentDescription = "Watched", tint = com.lumera.app.os.OsOn.lit, modifier = modifier.size(12.dp))

/** Neon Tokyo OS: which of the results are on the household's channels today, by id: "On TV 21:00", "On TV now". */
internal object OsSearchAirs {
    var chips by mutableStateOf<Map<String, String>>(emptyMap())

    fun of(
        items: List<MetaItem>, channels: List<com.lumera.app.livetv.IptvChannel>,
        guide: Map<String, List<com.lumera.app.livetv.Programme>>, now: Long,
        zone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Map<String, String> {
        val twice = items.groupingBy { com.lumera.app.livetv.osTitleKey(it.name) }.eachCount().filterValues { it > 1 }.keys
        val out = HashMap<String, String>()
        for (m in items) {
            if (com.lumera.app.livetv.osTitleKey(m.name) in twice) continue
            val (_, p) = com.lumera.app.livetv.osTvAiring(channels, guide, m.name, now) ?: continue
            if (p.start <= now) { out[m.id] = "On TV now"; continue }
            // (today's alone: a day's name with it no longer fits a poster)
            val at = com.lumera.app.livetv.osAiringWhen(p.start, now, zone).removePrefix("Tonight ").removePrefix("Today ")
            if (at.length == 5) out[m.id] = "On TV $at"
        }
        return out
    }
}

/** The best match, wide: its own backdrop, its logo or name, what it is and when. */
@Composable
private fun OsTopHit(item: MetaItem, onClick: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    val anchor = remember { com.lumera.app.ui.components.PosterFlight.Anchor() }
    val open = {
        com.lumera.app.ui.components.PosterFlight.launch(item.poster ?: item.background, anchor, poster = false)
        onClick()
    }
    val shape = RoundedCornerShape(18.dp)
    Box(
        // (the whole column, and in focus a rim and its glow, not grown: short of the line it read
        // as 18 px off while typing, grown it ran past, critic film rounds 10 and 14)
        modifier = modifier
            .fillMaxWidth()
            .height(TOP_HIT_TALL)
            .neonFocus(focused, shape, lift = 1f, breathe = false, pinLeft = true)
            .clip(shape)
            .background(Color(0xFF0A1530))
            .border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.08f), shape)
            .onPlaced { anchor.coordinates = it }
            .onFocusChanged { focused = it.isFocused; if (!it.isFocused) held = false }
            // (held: it plays at once, its page opening on the film's way in, as Play in the title
            // menu of the rows does, critic film round 65)
            .onPreviewKeyEvent { e ->
                val k = e.nativeKeyEvent
                val ok = k.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == android.view.KeyEvent.KEYCODE_ENTER || k.keyCode == android.view.KeyEvent.KEYCODE_NUMPAD_ENTER
                when {
                    !ok -> false
                    k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount > 0 -> {
                        if (!held && com.lumera.app.ui.home.OsTitleMenu.isHold(k)) {
                            held = true
                            android.util.Log.i("NeonFilm", "search: top result held, plays ${item.id}")
                            com.lumera.app.ui.home.OsTitleMenu.playNow = item.id
                            open()
                        }
                        true
                    }
                    else -> false
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { if (!held) open() })
    ) {
        val topArt = item.background ?: item.poster
        if (topArt.isNullOrBlank()) {
            // (no picture: the night with a soft glow at the right, as a person's card has, not
            // a flat plate that read as one still to load, whole-OS round 56)
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.horizontalGradient(0f to Color(0xFF0A1530), 1f to Color(0xFF0E2140)))
                    .background(Brush.radialGradient(listOf(com.lumera.app.os.OsOn.lit.copy(alpha = 0.16f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f), radius = 900f))
            )
        } else AsyncImage(
            model = topArt,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        // Dark from the left, where the words are
        Box(
            Modifier.fillMaxSize().background(
                // (dark to where a wide logo ends: Dune's thin D and E ran into the faces, critic
                // film round 66)
                Brush.horizontalGradient(0f to Color(0xF2050B1E), 0.4f to Color(0xD9050B1E), 0.62f to Color(0x8C050B1E), 1f to Color(0x1F050B1E))
            ).background(
                // and a touch of night at its foot, so a pale sky never reads milky
                Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x66050B1E))
            )
        )
        // (its keys while it has the focus, on the label's line at the other end: nothing on the
        // page's largest card said what a press or a hold does, critic film round 65)
        val hintsOn by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, androidx.compose.animation.core.tween(160), label = "topHitKeys")
        if (hintsOn > 0.01f) Row(
            Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 18.dp).graphicsLayer { alpha = hintsOn },
            verticalAlignment = Alignment.CenterVertically
        ) {
            com.lumera.app.os.OsKeyHint("OK", "Open", wordColor = Color.White.copy(alpha = 0.9f), shadow = true, small = true)
            Spacer(Modifier.width(16.dp))
            com.lumera.app.os.OsKeyHint("Hold OK", "Play", wordColor = Color.White.copy(alpha = 0.9f), shadow = true, small = true)
        }
        // (the label at the same spot as a person's top result, 28 dp in and 18 dp down: it stood
        // top left on a film and beside the photo on a person, critic film round 20)
        // (as tall as the card less its margins, so the story takes the lines left in it: a fixed
        // two lines ran past the card's foot, the second sliced, whole-OS round 58, 4k-146)
        Column(Modifier.align(Alignment.TopStart).padding(start = 28.dp, top = 18.dp, end = 28.dp).width(460.dp).height(TOP_HIT_TALL - 30.dp)) {
            // (every line at a height of its own: at the theme's the story had room for one line of
            // its two, critic film rounds 65 and 66)
            Text("TOP RESULT", fontFamily = GlassFamily, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp, color = com.lumera.app.os.OsOn.lit)
            // (8, 6 and 6 dp between the lines: at 10, 10 and 8 the story's second line ran into
            // the card's foot, whole-OS round 56, 4k-145)
            Spacer(Modifier.height(8.dp))
            // (the name stands until the logo has come, and stays if it never does: a logo that
            // failed to load left the top result with no title at all, whole-OS round 54)
            var logoShown by remember(item.logo) { mutableStateOf(false) }
            var logoFailed by remember(item.logo) { mutableStateOf(item.logo.isNullOrBlank()) }
            // (as tall as the logo whether the name or the logo shows, so nothing under it moves
            // when one gives way to the other: the name stood 18 px higher and the story took a
            // line more, whole-OS round 56; a name on two lines steps down a size to fit)
            // (84 dp tall, 280 wide: at 64 most logos came out some 110 dp wide, the smallest title
            // on the page on its largest card, critic film round 65)
            Box(Modifier.height(84.dp), contentAlignment = Alignment.CenterStart) {
                if (!logoShown) {
                    var nameSize by remember(item.name) { mutableStateOf(30f) }
                    Text(
                        item.name, fontFamily = GlassFamily, fontSize = nameSize.sp, lineHeight = (nameSize + 2f).sp, fontWeight = FontWeight.Bold, color = Color.White,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        onTextLayout = { r -> if (r.lineCount > 1 && nameSize > 23f) nameSize = 23f }
                    )
                }
                if (!logoFailed) {
                    // (cropped to its lettering as the title page's logo is: Dune's own margin
                    // set it 30 px right of TOP RESULT and the facts under it, critic film round 31)
                    val logoCtx = androidx.compose.ui.platform.LocalContext.current
                    AsyncImage(
                        model = remember(item.logo) { item.logo?.let { com.lumera.app.ui.components.logoRequest(logoCtx, it) } },
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        onSuccess = { logoShown = true },
                        onError = { logoFailed = true },
                        modifier = Modifier.height(84.dp).width(280.dp).graphicsLayer { alpha = if (logoShown) 1f else 0f }
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            val kind = when (item.type) { "movie" -> "Film"; "series" -> "Series"; "anime" -> "Anime"; else -> item.type.replaceFirstChar { it.uppercase() } }
            // (in the title page's order and words, and the IMDb badge, the length and a line of
            // the story: "Dune / Film · 2021" alone left a wide card thin, critic film round 13)
            val head = listOfNotNull(
                kind,
                item.genres?.firstOrNull()?.takeIf { it.isNotBlank() },
                item.releaseInfo?.take(4)?.takeIf { it.isNotBlank() }
            )
            val length = if (item.type == "movie") com.lumera.app.domain.SmartHome.runtimeMinutes(item.runtime)?.takeIf { it > 0 }?.let { com.lumera.app.ui.details.osLength(it) } else null
            // (its age rating boxed after the year, as Home, the title page, the menu and the pause
            // screen have it: the top result alone had none, critic film round 26)
            val age = com.lumera.app.ui.home.OsHomeSeasons.ages[item.id]?.takeIf { it.isNotBlank() }
            val imdb = item.imdbRating?.trim()?.takeIf { r -> r.isNotEmpty() && r != "0" && r != "0.0" }
            Row(Modifier.height(21.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(head.joinToString("  ·  "), color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (age != null) {
                    Text("  ·  ", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 20.sp)
                    Text(
                        // (the line's own grey at medium weight, critic film round 27)
                        age, color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        modifier = Modifier
                            .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
                if (length != null) Text("  ·  $length", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1)
                if (imdb != null) {
                    Text("  ·  ", color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 20.sp)
                    androidx.compose.foundation.Image(
                        painter = androidx.compose.ui.res.painterResource(com.lumera.app.R.drawable.imdb_logo),
                        contentDescription = "IMDb",
                        modifier = Modifier.height(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(imdb, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            item.description?.trim()?.takeIf { it.isNotEmpty() }?.let {
                Spacer(Modifier.height(6.dp))
                // (on a whole word with the dots after it, critic film round 19: "after a …")
                // (as many whole lines as the card has room for, two at most, never one cut through)
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val lineDp = with(androidx.compose.ui.platform.LocalDensity.current) { 18.sp.toDp() }
                    val lines = (maxHeight / lineDp).toInt().coerceIn(0, 2)
                    if (lines > 0) com.lumera.app.os.OsWholeWordText(it, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp, lineHeight = 18.sp, maxLines = lines)
                }
            }
        }
    }
}


/** The top result's height, a title's and a person's alike. */
private val TOP_HIT_TALL = 224.dp

/**
 * The person a search is for, when the name was typed whole ("zendaya", "tom hanks") or all but
 * its last letters in two words or more ("tom hank"), and no title is called just that.
 */
internal fun osPersonFirst(query: String, people: List<com.lumera.app.data.tmdb.TmdbPersonHit>, firstTitle: String?): com.lumera.app.data.tmdb.TmdbPersonHit? {
    fun plain(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()
    val q = plain(query)
    if (q.length < 4) return null
    val p = people.firstOrNull() ?: return null
    // (a title of that very name keeps the top place, unless the person is plainly someone known,
    // a face and titles to their name: "zendaya" crowned an unknown series called "Zendaya" over
    // the actor, critic film round 24)
    val famous = p.photo != null && p.knownForTitles.size >= 2
    if (firstTitle != null && plain(firstTitle) == q && !famous) return null
    val name = plain(p.name)
    return p.takeIf { name == q || (q.contains(' ') && q.length >= 6 && name.startsWith(q)) }
}

/** A person as the best match: their face, their name and what they are known for, wide. */
@Composable
private fun OsPersonTopHit(person: com.lumera.app.data.tmdb.TmdbPersonHit, art: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            // (the whole column, not grown in focus, as a film's top result)
            .fillMaxWidth()
            // (as tall as a film's top result: at 150 dp the rows under it jumped while typing
            // turned a title into a name, critic film round 7)
            .height(TOP_HIT_TALL)
            .neonFocus(focused, shape, lift = 1f, breathe = false, pinLeft = true)
            .clip(shape)
            .background(Brush.horizontalGradient(0f to Color(0xFF0E2140), 1f to Color(0xFF0A1530)))
            .border(if (focused) 2.dp else 1.dp, if (focused) Color(0xFFF4FBFF) else Color.White.copy(alpha = 0.08f), shape)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        if (!art.isNullOrBlank()) {
            AsyncImage(
                model = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                // (soft and quieter behind the words: "Actor · Spider-Man, Euphoria, Dune" sat on the
                // brightest part of a Spider-Man still and read as a film's card, critic film round 15)
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.62f)
                    .blur(14.dp)
                    .graphicsLayer { alpha = 0.7f }
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0.5f to Color(0xFF0B1834), 0.78f to Color(0xC70B1834), 1f to Color(0x660B1834))
                )
            )
        }
        // (the label where a film's top result has it, over the photo, not beside it)
        Column(Modifier.align(Alignment.TopStart).padding(start = 28.dp, top = 18.dp, end = 28.dp)) {
        Text("TOP RESULT", fontFamily = GlassFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 3.sp, color = com.lumera.app.os.OsOn.lit)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = person.photo,
                contentDescription = person.name,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .size(146.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.1f))
                    .border(2.dp, Color.White.copy(alpha = if (focused) 0.9f else 0.25f), RoundedCornerShape(50))
            )
            Spacer(Modifier.width(22.dp))
            Column(Modifier.width(360.dp)) {
                Text(person.name, fontFamily = GlassFamily, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                // "Actor  ·  Spider-Man, Dune, Euphoria": the work, not "Known for" and one long
                // title cut short (critic film round 7)
                val what = osRoleOf(person.department) ?: "Actor"
                val work = person.knownForTitles.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: person.knownFor
                val facts = listOfNotNull(what, work)
                Text(facts.joinToString("  ·  "), color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        }
    }
}

/** Who someone played, short enough for a poster's caption beside the year: "Rue Bennett" is "Rue". */
internal fun osShortPart(part: String, year: String?): String {
    val p = part.trim()
    val room = 16 - (year?.let { it.length + 3 } ?: 0)
    return if (p.length <= room) p else p.split(' ', '/').firstOrNull { it.isNotBlank() }?.trim() ?: p
}

/**
 * Names for one row of posters: a "Prefix: " two or more of them share is left off, so "Spider-Man:
 * Homecoming" and "Spider-Man: No Way Home" read "Homecoming" and "No Way Home"; the rest as they are.
 */
internal fun osRowNames(names: List<String>): List<String> {
    fun head(n: String) = n.substringBefore(':', "").trim().takeIf { it.isNotEmpty() && n.substringAfter(':').isNotBlank() }
    val shared = names.mapNotNull { head(it) }.groupingBy { it.lowercase() }.eachCount().filterValues { it >= 2 }.keys
    return names.map { n -> head(n)?.takeIf { it.lowercase() in shared }?.let { n.substringAfter(':').trim() } ?: n }
}

/**
 * A person's best known work for the search's "Known for" row: what is out, with a poster, the
 * most rated first, never a talk show they were on as themselves (as their page orders it).
 */
internal fun osKnownForWork(
    credits: List<com.lumera.app.data.tmdb.TmdbMetaPreview>,
    year: Int,
    count: Int = OS_COLUMNS
): List<com.lumera.app.data.tmdb.TmdbMetaPreview> =
    credits.asSequence()
        .distinctBy { it.tmdbId }
        .filter { !it.poster.isNullOrBlank() && it.votes > 0 }
        .filter { m -> m.releaseInfo?.take(4)?.toIntOrNull()?.let { it <= year } ?: false }
        .filterNot { it.type == "tv" && it.role == null }
        .sortedByDescending { it.votes }
        .take(count)
        .toList()

/** What a person does, as a word for them: "Actor", "Director" (TMDB says "Acting", "Directing"). */
internal fun osRoleOf(department: String?): String? {
    val d = department?.trim().orEmpty()
    return when (d) {
        "" -> null
        "Acting" -> "Actor"
        "Directing" -> "Director"
        "Writing" -> "Writer"
        "Production" -> "Producer"
        "Sound" -> "Composer"
        "Camera" -> "Cinematographer"
        "Editing" -> "Editor"
        else -> d
    }
}

private val NAME_KEYS = ("abcdefghijklmnopqrstuvwxyzåäö-").map { it.toString() }
// (behind &123 as on search: digits and the marks a name may have, critic film round 18: the name
// step lacked the page key search has)
private val NAME_MARKS = ("1234567890'.&_").map { it.toString() }
private const val KEY_DONE = "done"

/**
 * Neon Tokyo OS: the name step of a new profile types on the same grid of keys as search, never
 * the phone keyboard that slid up over the page (critic 2026-12-17). Letters start upper case at
 * the start of the name and after a space or a dash; the last row is space, delete and Next.
 */
@Composable
internal fun OsNameKeys(
    nameState: androidx.compose.runtime.MutableState<String>,
    onDone: () -> Unit,
    entryRequester: FocusRequester,
    modifier: Modifier = Modifier,
    /** The last key's word: Next for a name, Results for the game view's search. */
    doneLabel: String = "Next",
    /** Whether that key may be pressed with nothing typed (a search's results are every game then). */
    doneWhenEmpty: Boolean = false,
) {
    // Read and written through the state itself, never a copy from the last frame: keys typed
    // faster than a frame (a real keyboard, `adb input text`) each add their letter
    var name by nameState
    var marks by remember { mutableStateOf(false) }
    fun onName(v: String) { name = v }
    // (the voice too, as the search's keys have it: the name said, each word with its capital,
    // critic film round 29)
    val context = LocalContext.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { said ->
            val clean = said.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                .joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }.take(24)
            if (clean.isNotBlank()) {
                android.util.Log.i("NeonProfiles", "name said: ${clean.length} letters")
                onName(clean)
            }
        }
    }
    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say your name")
    }
    val canSpeak = remember { voiceIntent.resolveActivity(context.packageManager) != null }
    fun type(ch: String) {
        if (name.length >= 24) return
        val upper = name.isEmpty() || name.endsWith(" ") || name.endsWith("-")
        onName(name + if (upper) ch.uppercase() else ch)
    }
    fun press(key: String) {
        if (key != KEY_DONE && key != KEY_VOICE) com.lumera.app.os.OsSounds.play(if (key == KEY_DELETE) com.lumera.app.os.OsSounds.Kind.Delete else com.lumera.app.os.OsSounds.Kind.Key, claim = true)
        when (key) {
            KEY_VOICE -> runCatching { voice.launch(voiceIntent) }
            KEY_SPACE -> if (name.isNotEmpty() && !name.endsWith(" ")) onName("$name ")
            KEY_DELETE -> if (name.isNotEmpty()) onName(name.dropLast(1))
            KEY_DONE -> if (name.isNotBlank() || doneWhenEmpty) onDone()
            KEY_PAGE -> marks = !marks
            else -> type(key)
        }
    }
    // (the keys say what they type: capitals while the next letter starts a word, whole-OS round 55)
    val upperNext = name.isEmpty() || name.endsWith(" ") || name.endsWith("-")
    // (the marks' page is shorter: its empty rows keep the last row where it is, as on search)
    val page = if (marks) NAME_MARKS else NAME_KEYS
    val grid = page.chunked(KEY_COLUMNS)
    val rows = grid + List((NAME_KEYS.size + KEY_COLUMNS - 1) / KEY_COLUMNS - grid.size) { emptyList<String>() } +
        // (the mic first, then the page key, as the search's own last row has them: the two
        // stood the other way round here, critic film round 30)
        listOf(if (canSpeak) listOf(KEY_VOICE, KEY_PAGE, KEY_SPACE, KEY_DELETE, KEY_DONE) else listOf(KEY_PAGE, KEY_SPACE, KEY_DELETE, KEY_DONE))
    Column(
        modifier
            .width(360.dp)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val ch = e.utf16CodePoint
                when {
                    e.key == Key.Backspace || e.key == Key.Delete -> { press(KEY_DELETE); true }
                    // A keyboard's Enter is Next (the remote's OK still types the key in focus)
                    e.key == Key.Enter || e.key == Key.NumPadEnter -> { press(KEY_DONE); true }
                    ch in 'a'.code..'z'.code || ch in 'A'.code..'Z'.code -> { type(ch.toChar().lowercase()); true }
                    ch in '0'.code..'9'.code -> { type(ch.toChar().toString()); true }
                    e.key == Key.Spacebar -> { press(KEY_SPACE); true }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(KEY_GAP),
    ) {
        rows.forEachIndexed { r, row ->
            if (row.isEmpty()) { Spacer(Modifier.height(42.dp)); return@forEachIndexed }
            Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                row.forEachIndexed { c, key ->
                    // (the last row's edges stand on the six-wide grid above: round 45, m-22; the
                    // page key and delete one column each, space and Next two)
                    // (with the voice key, space takes one column, as the search's does)
                    val span = when (key) { KEY_DONE -> 2f; KEY_SPACE -> if (canSpeak) 1f else 2f; else -> 1f }
                    if (key == KEY_DONE) {
                        OsDoneKey(enabled = name.isNotBlank() || doneWhenEmpty, onClick = { press(key) }, modifier = Modifier.weight(span), label = doneLabel)
                    } else {
                        OsKey(
                            key = key,
                            label = if (key == KEY_PAGE) (if (marks) "abc" else "&123")
                                else if (upperNext && !marks && key.length == 1 && key[0].isLetter()) key.uppercase() else null,
                            onClick = { press(key) },
                            modifier = Modifier
                                .weight(span)
                                .then(if (r == 0 && c == 0) Modifier.focusRequester(entryRequester) else Modifier),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OsDoneKey(enabled: Boolean, onClick: () -> Unit, modifier: Modifier, label: String = "Next") {
    var focused by remember { mutableStateOf(false) }
    val lift by animateFloatAsState(if (focused) 1.06f else 1f, tween(140), label = "done")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer { scaleX = lift; scaleY = lift }
            .height(42.dp)
            .clip(RoundedCornerShape(21.dp))
            .background(
                when {
                    focused -> Color(0xFFF4FBFF)
                    // a name is in: the way on is outlined in the OS's cyan, so it reads as the next
                    // step without looking chosen beside the key in focus (round 1: a filled cyan
                    // Next and the white key read as two things selected)
                    // (round 11: stronger than the letters' glass once a name is in, so it reads as
                    // the way on, yet not the white of the key in focus)
                    enabled -> Color.White.copy(alpha = 0.2f)
                    else -> Color.White.copy(alpha = 0.05f)
                }
            )
            // (round 8: the cyan outline still read as a second thing selected beside the key in
            // focus; a plain key whose word alone is cyan)
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Text(
            label,
            color = if (focused) Color(0xFF0A1530) else if (enabled) Color.White else Color.White.copy(alpha = 0.35f),
            fontFamily = GlassFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** A line of hits that runs on past the screen melts out over its last 96 dp (and in at its start once scrolled). */
private fun Modifier.hitRowFade(row: androidx.compose.foundation.lazy.LazyListState): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val fade = (96.dp.toPx() / size.width).coerceIn(0f, 0.5f)
        val start = if (row.canScrollBackward) fade * 0.5f else 0f
        val end = if (row.canScrollForward) 1f - fade else 1f
        if (start > 0f || end < 1f) drawRect(
            Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = if (start > 0f) 0f else 1f), start to Color.Black,
                end to Color.Black, 1f to Color.Black.copy(alpha = if (end < 1f) 0f else 1f)
            ),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
        )
    }

/** While [on], the top 28 dp fade out (what scrolls under the band above goes softly, not cut). */
private fun Modifier.topFade(on: () -> Boolean): Modifier = this
    // (a layer of its own only while it fades, so an unscrolled page costs nothing more)
    .graphicsLayer { compositingStrategy = if (on()) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (on()) {
            val h = 28.dp.toPx()
            drawRect(
                androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = h),
                size = androidx.compose.ui.geometry.Size(size.width, h),
                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
            )
        }
    }

/** A YouTube video about what was typed: a word of it (3+ letters, or the whole of a short one) in its title or channel. */
private fun aboutQuery(v: com.lumera.app.youtube.YtVideo, query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return false
    val words = q.split(Regex("\\s+")).filter { it.length >= 3 }.ifEmpty { listOf(q) }
    val hay = (v.title + " " + v.channel).lowercase()
    return words.any { it in hay }
}

/**
 * Whether the box takes a spoken search: a call to the package manager, asked once a process
 * (OsWarm asks it ahead), not in the search's first frame on main (the speed critic, round 12).
 */
internal object VoiceSearch {
    @Volatile private var kept: Boolean? = null
    fun available(c: android.content.Context): Boolean = kept ?: runCatching {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(c.packageManager) != null
    }.getOrDefault(false).also { kept = it }
}

/** The last searches of a profile that led somewhere (a title or video opened), newest first, five at most. */
internal object RecentSearches {
    private fun prefs(c: android.content.Context) = c.applicationContext.getSharedPreferences("os_search", android.content.Context.MODE_PRIVATE)
    // (each profile's own: another profile saw them before the speed critic's round 16)
    private fun key(c: android.content.Context) =
        "recent." + c.applicationContext.getSharedPreferences("profile_configuration_prefs", android.content.Context.MODE_PRIVATE).getInt("last_active_profile_id", 0)
    fun list(c: android.content.Context): List<String> =
        prefs(c).getString(key(c), "").orEmpty().split('\n').filter { it.isNotBlank() }
    fun add(c: android.content.Context, query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val l = (listOf(q) + list(c).filterNot { it.equals(q, ignoreCase = true) }).take(5)
        prefs(c).edit().putString(key(c), l.joinToString("\n")).apply()
    }
    fun remove(c: android.content.Context, query: String) {
        val l = list(c).filterNot { it.equals(query.trim(), ignoreCase = true) }
        prefs(c).edit().putString(key(c), l.joinToString("\n")).apply()
    }
}

/** One word to search for under the keys: a past search (with its clock) or a title that finishes what is typed. */
@Composable
private fun OsWordRow(text: String, recent: Boolean, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val ink = if (focused) com.lumera.app.ui.theme.Glass.OnFocused else Color.White.copy(alpha = 0.78f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // (its plate hangs 10 dp left of the keys' line, so the icon and word stand on it with the
        // query and the keys: they stood 14 px in, critic film round 16)
        modifier = Modifier
            .offset(x = (-10).dp)
            .fillMaxWidth()
            .height(32.dp)
            .clip(shape)
            .background(if (focused) com.lumera.app.ui.theme.Glass.PaneFocused else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .then(if (onHold == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                if (!ok) return@onPreviewKeyEvent false
                val n = e.nativeKeyEvent
                when {
                    e.type == KeyEventType.KeyDown && !held && (n.isLongPress || n.repeatCount >= 8) -> { held = true; onHold(); true }
                    e.type == KeyEventType.KeyDown -> held
                    e.type == KeyEventType.KeyUp && held -> { held = false; true }
                    else -> false
                }
            })
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp)
    ) {
        Icon(
            if (recent) androidx.compose.material.icons.Icons.Rounded.History else androidx.compose.material.icons.Icons.Rounded.Search,
            contentDescription = null,
            tint = ink.copy(alpha = if (focused) 0.7f else 0.5f),
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(text, color = ink, fontFamily = GlassFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        // (in focus, a past search says how it goes away)
        if (focused && onHold != null) {
            Spacer(Modifier.weight(1f))
            Text("Hold OK to forget", color = ink.copy(alpha = 0.55f), fontFamily = GlassFamily, fontSize = 12.sp, maxLines = 1, softWrap = false)
        }
    }
}

/**
 * The phone remote's own pairing link as a code to scan, or null while the remote is off (it is
 * never switched on from here) or the box has no address on the network.
 */
@Composable
private fun rememberOsTypeQr(): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    var qr by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        val remote = com.lumera.app.remote_input.phone.PhoneRemote
        if (!remote.isOn(context)) return@LaunchedEffect
        remote.ensureRunning()
        // (the page's server may still be finding its port)
        repeat(20) {
            val url = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { remote.pairUrl(context) }
            if (url != null && remote.port > 0) {
                qr = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.lumera.app.ui.profiles.qrCode(url, 240)?.asImageBitmap()
                }
                android.util.Log.i("NeonSearch", "phone code shown")
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(250)
        }
    }
    return qr
}

/** Under the keys: the code to scan and what it does, in two short lines beside it. */
@Composable
private fun OsPhoneTypeHint(qr: androidx.compose.ui.graphics.ImageBitmap) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(
            bitmap = qr,
            contentDescription = "Code to type on your phone",
            filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .padding(4.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text("Type on your phone", color = Color.White.copy(alpha = 0.86f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(Modifier.height(3.dp))
            // (plain words at a set line height: "its camera, and its keyboard" read as two loose
            // lines, critic film round 21)
            Text("Scan with your phone\u2019s camera, then type on it", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2)
        }
    }
}

/** The search as typed, for the captions' cuts to keep its words (set as the screen composes). */
internal object OsSearchTyped {
    @Volatile var words: String = ""
}
