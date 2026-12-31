package com.lumera.app.youtube.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtScreen
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/** What was found for a subject, by its name and the kind asked for: come back to within ten minutes it is there at once. */
private object SubjectShelves {
    private const val KEEP_MS = 10 * 60_000L
    private val kept = LinkedHashMap<String, Pair<Long, List<YtRow>>>()
    fun of(key: String, back: Boolean): List<YtRow>? = kept[key]?.takeIf { back || System.currentTimeMillis() - it.first < KEEP_MS }?.second
        // (less what has been turned down since)
        ?.let { com.lumera.app.youtube.HomeRows.recommended(it) }?.takeIf { it.isNotEmpty() }
    fun keep(key: String, rows: List<YtRow>) {
        kept.remove(key)
        kept[key] = System.currentTimeMillis() to rows
        while (kept.size > 12) kept.remove(kept.keys.first())
    }
    /** More of a row, into what is kept: as old as it was. */
    fun grow(key: String, change: (List<YtRow>) -> List<YtRow>) { kept[key]?.let { (at, rows) -> kept[key] = at to change(rows) } }
}

/** What YouTube has for [query]; an empty row when it has none, null when it didn't answer. */
private suspend fun shelf(name: String, query: String, options: Int): YtRow? {
    val asked = System.currentTimeMillis()
    var failed = false
    val r = YtEngine.search(query, options or com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.TYPE_VIDEO).catch { failed = true }.firstOrNull()?.firstOrNull()
    if (r != null) return onSubject(r).copy(title = name)
    return if (failed || YtEngine.noAnswerAt >= asked || !YtPlayback.onlineNow()) null else YtRow(name, emptyList(), null, 0)
}

/**
 * Neon Tokyo OS: a subject's own page: a shelf for each of its ways of asking, tonight's first. Down
 * goes to another kind of the same, Right deeper into one, and the chips over them narrow all of them
 * at once (critic of finding something to watch, 26 Dec, round 3: it was one search as one flat
 * grid, and two of the three ways waited for another evening).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun YtSubjectScreen(model: YtModel, screen: YtScreen.SubjectPage, open: OpenCard) {
    val subject = remember(screen.name) { SUBJECTS.firstOrNull { it.name == screen.name } } ?: return
    val place = LocalYtPlace.current
    var kind by remember(screen) { mutableIntStateOf(screen.kind) }
    var rows by remember(screen) { mutableStateOf(SubjectShelves.of("${screen.name}|${screen.kind}", place?.back == true).orEmpty()) }
    var shown by remember(screen) { mutableIntStateOf(if (rows.isEmpty()) -1 else screen.kind) }
    var busy by remember(screen) { mutableStateOf(rows.isEmpty()) }
    var lost by remember(screen) { mutableStateOf(false) }
    var attempt by remember(screen) { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var chipsHeld by remember { mutableStateOf(false) }
    var rowsHeld by remember { mutableStateOf(false) }
    // (the page says its name as it opens; from the first step on, the card in focus)
    var walked by androidx.compose.runtime.saveable.rememberSaveable(screen.name) { mutableStateOf(false) }
    DisposableEffect(Unit) { YtFocusSpot.holdSmall(screen, true); onDispose { YtFocusSpot.holdSmall(screen, false) } }
    LaunchedEffect(screen) { model.networkBack.collect { if (rows.isEmpty() && !busy) attempt++ } }
    LaunchedEffect(screen) {
        model.turnedDown.collect { out ->
            if (rows.none { r -> r.items.any(out) }) return@collect
            rows = rows.map { r -> r.copy(items = r.items.filterNot(out)) }.filter { it.items.isNotEmpty() }
            if (shown >= 0) SubjectShelves.keep("${screen.name}|$shown", rows)
        }
    }
    LaunchedEffect(screen, kind, attempt) {
        if (kind == shown) { busy = false; return@LaunchedEffect }
        val key = "${screen.name}|$kind"
        SubjectShelves.of(key, false)?.let { rows = it; shown = kind; screen.kind = kind; busy = false; lost = false; return@LaunchedEffect }
        busy = true
        lost = false
        // (passed by on the way to another: nothing asked for)
        if (shown >= 0) delay(260)
        val options = KINDS[kind].second
        val found = ArrayList<YtRow>()
        var answered = 0
        coroutineScope {
            val asks = subject.shelves.map { (name, query) -> async { runCatching { shelf(name, query, options) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull() } }
            // (laid in their order, whichever comes first, so none comes in over the one in focus)
            // (one that is slow is passed by after a moment and laid last: the first held all the others back; critic round 75)
            val late = ArrayDeque<kotlinx.coroutines.Deferred<YtRow?>>()
            val os = com.lumera.app.os.NeonOs.active
            suspend fun lay(ask: kotlinx.coroutines.Deferred<YtRow?>) {
                val r = ask.await() ?: return
                answered++
                val had = found.flatMapTo(HashSet()) { x -> x.items.map { it.id } }
                val left = r.copy(items = r.items.filter { it.id !in had })
                if (left.items.size < 2) return
                found += left
                rows = found.toList()
                shown = kind
                screen.kind = kind
            }
            // (a second and a half for all of them together: each slow one had its own, in turn; critic round 76)
            val until = android.os.SystemClock.uptimeMillis() + 1_500
            for (ask in asks) {
                if (os && !ask.isCompleted && kotlinx.coroutines.withTimeoutOrNull((until - android.os.SystemClock.uptimeMillis()).coerceAtLeast(1L)) { ask.join(); true } == null) late += ask else lay(ask)
            }
            while (late.isNotEmpty()) {
                val next = kotlinx.coroutines.selects.select<kotlinx.coroutines.Deferred<YtRow?>> { late.forEach { a -> a.onJoin { a } } }
                late.remove(next)
                lay(next)
            }
        }
        if (found.isNotEmpty()) SubjectShelves.keep(key, found.toList())
        else if (answered > 0) { rows = emptyList(); shown = kind; screen.kind = kind }
        // (no answer is not an empty one: what stands there and its chip stay as they were)
        else if (rows.isNotEmpty()) {
            model.toast("YouTube didn\u2019t answer. Try \u201C${KINDS[kind].first}\u201D again in a moment")
            kind = shown
        } else lost = true
        busy = false
        android.util.Log.i("NeonYouTube", "${screen.name}, ${KINDS[kind].first}: ${found.sumOf { it.items.size }} in ${found.joinToString { it.title }}")
    }
    // (another kind: from its top; the focus gone down among the old ones left with them)
    LaunchedEffect(shown) {
        if (shown < 0) return@LaunchedEffect
        if (place?.settled != true) return@LaunchedEffect
        runCatching { list.scrollToItem(0) }
        if (!chipsHeld && rowsHeld.not()) { delay(60); runCatching { first.requestFocus() } }
    }
    LaunchedEffect(rows.isNotEmpty()) { if (rows.isNotEmpty()) place.settle(first, 60) { list.scrollToItem(0) } }
    /** Whether the first shelf has the focus: the page stands at its top then. */
    val onFirst = remember { booleanArrayOf(true) }
    val dim by animateFloatAsState(if (busy && rows.isNotEmpty() && kind != shown) 0.4f else 1f, tween(200), label = "turning")
    CompositionLocalProvider(LocalYtGutter provides YtPageGutter) {
        Box(Modifier.fillMaxSize()) {
            YtBackground()
            Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
                HeadReading(model, screen.name, "EXPLORE", rowsHeld && walked, Modifier.padding(start = YtPageGutter, end = 55.dp, bottom = 12.dp))
                // (up from the cards to the kind chosen, whichever stands nearest)
                val spots = remember { KINDS.map { FocusRequester() } }
                Row(
                    Modifier.padding(start = YtPageGutter, bottom = 4.dp).onFocusChanged { chipsHeld = it.hasFocus }
                        .focusProperties { enter = { spots.getOrNull(kind) ?: FocusRequester.Default } }.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    KINDS.forEachIndexed { k, (name, _) -> TextChip(name, chosen = k == kind, filter = true, modifier = Modifier.focusRequester(spots[k])) { kind = k } }
                }
                when {
                    rows.isEmpty() && busy -> YtSkeletonRows()
                    rows.isEmpty() && lost -> RetryNote("Couldn\u2019t load this right now") { attempt++ }
                    rows.isEmpty() -> EmptyNote("Nothing here under \u201C${KINDS[kind].first}\u201D just now")
                    // (the row in focus with its name whole under the top's fade, and from the first of them the page at
                    // its very top; looks critic, 27 Dec: every row's name but the first's stood half faded)
                    else -> YtRowsPivot(at = 68.dp, skip = { onFirst[0] }) {
                        LazyColumn(
                            state = list,
                            modifier = Modifier.graphicsLayer { alpha = dim }.onFocusChanged { rowsHeld = it.hasFocus }
                                .osTopFade(28.dp) { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 },
                            contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(rows, key = { it.title }) { row ->
                                YtRowView(
                                    row,
                                    onOpen = { v, r -> open(v, r, false) },
                                    onFocused = { v ->
                                        model.focused.value = v
                                        if (v.id != rows.firstOrNull()?.items?.firstOrNull()?.id) walked = true
                                        onFirst[0] = row === rows.firstOrNull()
                                        if (onFirst[0] && (list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0)) scope.launch { list.animateScrollToItem(0) }
                                    },
                                    onNeedMore = { r ->
                                        val at = r.raw?.nextPageKey
                                        val from = "${screen.name}|$shown"
                                        if (at != null && growing.add(at)) scope.launch {
                                            // (the page left while it was on its way: the key let go of
                                            // too, or the shelf never grew again; and what came kept with
                                            // the rest, for Back to land on the card opened far along it)
                                            try {
                                                val more = runCatching { YtEngine.more(r) }.getOrNull()
                                                ensureActive()
                                                if (more != null) {
                                                    val grown = { all: List<YtRow> -> all.map { x -> if (x.raw?.nextPageKey == at) x.grownBy(onSubject(more)) else x } }
                                                    rows = grown(rows)
                                                    SubjectShelves.grow(from, grown)
                                                } else delay(5_000)
                                            } finally {
                                                growing.remove(at)
                                            }
                                        }
                                    },
                                    firstRequester = if (row === rows.first()) first else null
                                )
                            }
                            // (the next shelf still on its way: its place, under those that are here; critic round 73)
                            if (busy && kind == shown) item(key = "coming") {
                                com.lumera.app.os.OsGhostLine(com.lumera.app.os.rememberOsBreath(), 180.dp, 14.dp, Modifier.padding(start = YtPageGutter, top = 4.dp, bottom = 4.dp))
                                CardsComing(Modifier.padding(start = YtPageGutter, top = 10.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The pages being read now, by their keys. */
private val growing = HashSet<String>()
