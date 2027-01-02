package com.lumera.app.ui.watchlist

import com.lumera.app.os.osLabelSpaced
import com.lumera.app.os.osPageHead
import com.lumera.app.ui.theme.themed

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.ui.motion.osBottomFade
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.hilt.navigation.compose.hiltViewModel
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.ui.home.DpadRepeatGate
import com.lumera.app.ui.home.InfiniteLoopRow
import com.lumera.app.ui.details.osAhead
import com.lumera.app.ui.home.UpKeyDebouncer
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import com.lumera.app.ui.motion.osLeadingFade

@Composable
fun WatchlistScreen(
    currentProfile: ProfileEntity?,
    entryRequester: FocusRequester,
    drawerRequester: FocusRequester,
    onMovieClick: (MetaItem) -> Unit,
    watchedIds: Set<String> = emptySet(),
    /** OS: the empty list's one button, to the films to pick from. */
    onBrowse: (() -> Unit)? = null,
    /** OS: titles out of the person's own rows for an empty list to begin with ([osListIdeas]). */
    ideas: List<MetaItem> = emptyList(),
    /** OS: saves one of them, or takes it off again. */
    onKeep: ((MetaItem, Boolean) -> Unit)? = null,
    viewModel: WatchlistViewModel = hiltViewModel()
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ahead = com.lumera.app.ui.details.rememberTitleAhead()
    val savedMovies by viewModel.movieItems.collectAsState()
    val savedSeries by viewModel.seriesItems.collectAsState()
    // Neon Tokyo OS: what was watched lately, under what is saved (Netflix's viewing history)
    val watchedTitles by viewModel.watchedLately.collectAsState()
    // (and the matches of the household's team, among them by when they were seen)
    val matches = if (com.lumera.app.os.NeonOs.box) com.lumera.app.livetv.OsMatchTickets.list else emptyList()
    if (com.lumera.app.os.NeonOs.box) LaunchedEffect(currentProfile?.id) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.livetv.OsMatchTickets.load(context, currentProfile?.id ?: 0) }
    }
    val hiddenScores = com.lumera.app.livetv.OsLiveScore.hidden
    val watchedLately = remember(watchedTitles, matches, hiddenScores) {
        if (matches.isEmpty()) watchedTitles else (watchedTitles + matches.map { osMatchWatched(it, hiddenScores) }).sortedByDescending { it.at }
    }
    val showWatched = com.lumera.app.os.NeonOs.active && watchedLately.isNotEmpty()
    var order by remember { mutableStateOf(WatchlistOrder.fromSaved(context)) }
    // Neon Tokyo OS: a short list stands on one row, films and series together: two titles filled two
    // rows, one poster each, with the page empty beside them (critic film round 69)
    val together = com.lumera.app.os.NeonOs.active && savedMovies.isNotEmpty() && savedSeries.isNotEmpty() && savedMovies.size + savedSeries.size <= ONE_ROW
    val movies = remember(savedMovies, savedSeries, together, order, watchedIds) { order.apply(if (together) savedMovies + savedSeries else savedMovies, watchedIds) }
    val series = remember(savedSeries, together, order, watchedIds) { if (together) emptyList() else order.apply(savedSeries, watchedIds) }

    androidx.activity.compose.BackHandler { drawerRequester.requestFocus() }

    val upKeyDebouncer = remember { UpKeyDebouncer() }
    val dpadRepeatGate = remember { DpadRepeatGate() }

    var lastFocusedKey by remember { mutableStateOf(viewModel.lastFocusedKey) }

    // Redirect focus when the focused item was removed (e.g., unwatchlisted from details)
    LaunchedEffect(movies, series) {
        val key = lastFocusedKey ?: return@LaunchedEffect
        // "row_id_index"; an id may itself hold an underscore, so the index is the last part
        val parts = key.split("_")
        val rowIndex = parts.getOrNull(0)?.toIntOrNull()
        if (parts.size < 3) return@LaunchedEffect
        val itemId = parts.subList(1, parts.size - 1).joinToString("_")
        val oldIndex = parts.last().toIntOrNull() ?: 0

        val items = if (rowIndex == 0) movies else series
        val stillExists = items.any { it.id == itemId }
        if (!stillExists && items.isNotEmpty()) {
            // The title that slid into the removed one's place (or the new last one)
            val fallbackIndex = oldIndex.coerceIn(0, items.lastIndex)
            val fallbackItem = items[fallbackIndex]
            lastFocusedKey = "${rowIndex}_${fallbackItem.id}_$fallbackIndex"
            viewModel.lastFocusedKey = lastFocusedKey
        } else if (!stillExists && items.isEmpty()) {
            // Row is now empty — focus the other row if it exists
            val otherItems = if (rowIndex == 0) series else movies
            if (otherItems.isNotEmpty()) {
                val otherRow = if (rowIndex == 0) 1 else 0
                lastFocusedKey = "${otherRow}_${otherItems.first().id}_0"
                viewModel.lastFocusedKey = lastFocusedKey
            } else {
                lastFocusedKey = null
                viewModel.lastFocusedKey = null
            }
        }
    }

    // (the CI's OS pass: tickets of other days, once)
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(Unit) {
        if (com.lumera.app.NtTab.tickets) { com.lumera.app.NtTab.tickets = false; viewModel.seedTickets(context.applicationContext, currentProfile?.id) }
    }
    // Resolve missing posters (e.g., items pulled from Trakt)
    LaunchedEffect(movies) { movies.forEach { viewModel.resolvePosterIfNeeded(it) } }
    // (the days they came out, for "Newest release": a saved title keeps none)
    LaunchedEffect(savedMovies, savedSeries, order) { if (order == WatchlistOrder.NEWEST) viewModel.learnReleased(savedMovies + savedSeries) }
    LaunchedEffect(series) { series.forEach { viewModel.resolvePosterIfNeeded(it) } }

    val isTopNav = currentProfile?.navPosition == "top"
    val startPadding = if (isTopNav) 50.dp else 120.dp
    // (Neon Tokyo OS: WATCHLIST at the height LIVE TV's name has, 36 dp: at 24 dp the two pages'
    // names stood at two heights, critic film round 36)
    val topPadding = if (isTopNav) 24.dp else if (com.lumera.app.os.NeonOs.active) 28.dp else 16.dp

    // (a list that had titles a moment ago is not "Nothing saved yet": the last one was taken off
    // here, critic film round 29)
    var hadTitles by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (movies.isNotEmpty() || series.isNotEmpty()) hadTitles = true
    // (and one whose watched lately row was just cleared by hand: the first-run words stood
    // there, critic film round 30)
    var hadWatched by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    if (showWatched) hadWatched = true
    val osAfter = com.lumera.app.os.NeonOs.active && (hadTitles || hadWatched)
    // Neon Tokyo OS: what is coming up (recordings, reminders, days out waited for)
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(Unit) { com.lumera.app.os.OsComingSoon.load(context) }
    // Neon Tokyo OS: an empty list begins itself (OsListStart). While titles are being saved out of
    // that row the page stays as it is, and is the list once it is left or "See your list" is pressed
    var begun by remember { mutableStateOf<Set<String>?>(null) }
    val ideasNow = if (com.lumera.app.os.NeonOs.active && onKeep != null) ideas else emptyList()
    var offered by remember { mutableStateOf<List<MetaItem>>(emptyList()) }
    val known by viewModel.known.collectAsState()
    val bare = com.lumera.app.os.NeonOs.active && known && savedMovies.isEmpty() && savedSeries.isEmpty()
    // (once shown they stay as they are: the rows behind may renew)
    if (bare && offered.isEmpty() && ideasNow.isNotEmpty()) offered = ideasNow
    val starting = begun != null || (bare && offered.isNotEmpty())
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun seeTheList() {
        android.util.Log.i("NeonFilm", "watchlist start: see the list, ${begun?.size}")
        begun = null
        offered = emptyList()
        // (its first poster takes the focus the pill had)
        scope.launch {
            repeat(12) {
                androidx.compose.runtime.withFrameNanos { }
                if (runCatching { entryRequester.requestFocus() }.isSuccess) return@launch
            }
        }
    }
    fun keepIdea(m: MetaItem, on: Boolean) {
        begun = begun.orEmpty().let { if (on) it + m.id else it - m.id }
        if (on) viewModel.knowYear(m)
        onKeep?.invoke(m, on)
    }
    val recordingsNow = if (com.lumera.app.BuildConfig.NEON_OS) com.lumera.app.livetv.LiveRecordings.list else emptyList()
    val remindersNow = com.lumera.app.livetv.LiveReminders.all.toList()
    val waitsNow = com.lumera.app.os.OsComingSoon.list
    val upcoming = remember(recordingsNow, remindersNow, waitsNow) {
        if (!com.lumera.app.os.NeonOs.active) emptyList()
        else osUpcoming(recordingsNow, remindersNow, waitsNow, System.currentTimeMillis())
    }
    LaunchedEffect(upcoming.size) { if (upcoming.isNotEmpty()) android.util.Log.i("NeonFilm", "coming up: ${upcoming.size}, first ${upcoming.first().title}") }
    val comingUpFirst = remember { FocusRequester() }

    // Neon Tokyo OS: a title just cleared from Watched lately, and OK to undo it while its notice
    // stands, 6 s (one hold cleared it for good with no way back, critic film round 46)
    val forgotten by viewModel.forgotten.collectAsState()
    val restoredId by viewModel.restored.collectAsState()
    LaunchedEffect(forgotten) { if (forgotten != null) { kotlinx.coroutines.delay(6_000L); viewModel.keepForgotten() } }
    var undoKeyUp by remember { mutableStateOf(false) }

    androidx.compose.runtime.CompositionLocalProvider(com.lumera.app.ui.components.LocalWatchedIds provides watchedIds) {
    Box(modifier = Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent
        val ok = n.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || n.keyCode == android.view.KeyEvent.KEYCODE_ENTER
        when {
            !ok -> false
            forgotten != null && n.action == android.view.KeyEvent.ACTION_DOWN -> {
                if (n.repeatCount == 0) { viewModel.undoForget(); undoKeyUp = true }
                true
            }
            undoKeyUp && n.action == android.view.KeyEvent.ACTION_UP -> { undoKeyUp = false; true }
            else -> false
        }
    }) {
        // (not read yet, a frame or two: nothing is said, so a full list never flashes as an empty one)
        if (com.lumera.app.os.NeonOs.active && !known && movies.isEmpty() && series.isEmpty()) Unit
        else if (com.lumera.app.os.NeonOs.active && (starting || (movies.isEmpty() && series.isEmpty())) && !showWatched && upcoming.isEmpty()) {
            // (OS: the empty list as the list with only Watched lately has it, at the top left
            // under WATCHLIST, one headline and one pill: centred here and top left there, the two
            // read as two pages, critic film round 36)
            Column(Modifier.fillMaxSize().padding(top = topPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonText(
                    text = if (starting) watchlistCount(offered.count { it.type != "series" && it.id in begun.orEmpty() }, offered.count { it.type == "series" && it.id in begun.orEmpty() }) else watchlistCount(0, 0),
                    style = NeonType.eyebrow(13.sp).themed().osLabelSpaced(3f).osPageHead(),
                    maxLines = 1,
                    modifier = Modifier.padding(start = startPadding, end = 50.dp)
                )
                Column(Modifier.padding(start = startPadding, end = 50.dp, top = 2.dp)) {
                    // (one size with rows under it or without, so it never grows as the last row goes,
                    // critic film round 66)
                    NeonText(startHead(begun?.size ?: 0), style = NeonType.headline(20.sp).themed())
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                begun?.isNotEmpty() == true -> "Saved as you press. The next one is a step away."
                                starting && hadTitles -> "That was the last one. A few from your own rows to go on with."
                                starting -> "A few from your own rows to begin with. OK saves one here."
                                osAfter && hadTitles -> "That was the last one. Press the bookmark on a film or series to add one again."
                                osAfter -> "Watched lately is clear now. Press the bookmark on a film or series to save one here."
                                else -> "Press the bookmark on a film or series to save one here"
                            },
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        val seeList = begun?.isNotEmpty() == true
                        if (onBrowse != null || seeList) {
                            Spacer(Modifier.width(18.dp))
                            OsListPill(
                                if (seeList) "See your list" else "Browse popular films",
                                if (starting) Modifier else Modifier.focusRequester(entryRequester)
                            ) {
                                if (seeList) seeTheList() else {
                                    android.util.Log.i("NeonFilm", "watchlist: browse popular films")
                                    onBrowse?.invoke()
                                }
                            }
                            // (the last title or watched one just taken off here: the focus to the
                            // pill at once, before the rail can take it)
                            LaunchedEffect(Unit) {
                                if (osAfter) for (i in 0 until 12) { kotlinx.coroutines.delay(16); if (runCatching { entryRequester.requestFocus() }.isSuccess) break }
                            }
                        }
                    }
                }
                if (starting) {
                    Spacer(Modifier.height(4.dp))
                    OsListStart(offered, begun.orEmpty(), startPadding, entryRequester, drawerRequester, ::keepIdea, onMovieClick)
                }
            }
        } else if (!com.lumera.app.os.NeonOs.active && movies.isEmpty() && series.isEmpty() && !showWatched) {
            // (OS: centred on the page's own column, right of the rail, with a button to press:
            // centred on the whole frame with nothing to press, the focus fell into the rail,
            // critic film round 31)
            val os = com.lumera.app.os.NeonOs.active
            Box(Modifier.fillMaxSize().then(if (os) Modifier.padding(start = startPadding, end = 50.dp) else Modifier), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    NeonText("WATCHLIST", style = NeonType.eyebrow(13.sp).themed().osLabelSpaced(3f).osPageHead())
                    Spacer(Modifier.height(8.dp))
                    NeonText(if (osAfter) "Nothing on your list" else "Nothing on your list yet", style = NeonType.headline(30.sp).themed())
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when {
                            osAfter && hadTitles -> "That was the last one. Press the bookmark on a film or series to add one again."
                            osAfter -> "Watched lately is clear now. Press the bookmark on a film or series to save one here."
                            else -> "Press the bookmark on a film or series and it waits for you here."
                        },
                        // (lines of even length: "here." stood alone on the second, critic film round 29)
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 24.sp, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                        // (OS: the grey of every other subline, not a tint of its own, round 30)
                        color = if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.62f) else NeonPalette.Lilac,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 460.dp)
                    )
                    if (os && onBrowse != null) {
                        Spacer(Modifier.height(24.dp))
                        val browseSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                        val browseFocused by browseSource.collectIsFocusedAsState()
                        val pill = androidx.compose.foundation.shape.RoundedCornerShape(26.dp)
                        Box(
                            Modifier
                                .focusRequester(entryRequester)
                                .height(52.dp)
                                .clip(pill)
                                .background(if (browseFocused) Color(0xFFEEF3FA) else Color.White.copy(alpha = 0.1f))
                                .border(1.dp, Color.White.copy(alpha = if (browseFocused) 0f else 0.16f), pill)
                                .clickable(interactionSource = browseSource, indication = null) {
                                    android.util.Log.i("NeonFilm", "watchlist: browse popular films")
                                    onBrowse()
                                }
                                .focusable(interactionSource = browseSource)
                                .padding(horizontal = 26.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Browse popular films",
                                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (browseFocused) Color(0xFF0A1426) else Color.White
                            )
                        }
                        // (the last title just taken off here: the focus goes to the button, not the rail)
                        LaunchedEffect(Unit) {
                            if (osAfter) { kotlinx.coroutines.delay(120); runCatching { entryRequester.requestFocus() } }
                        }
                    }
                }
            }
        } else {
            val pageScroll = androidx.compose.foundation.rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // (scrolled down, the page melts into the top edge instead of slicing through
                    // WATCHLIST and its lines, critic film round 37)
                    .osTopFade(56.dp, clear = 0.25f) { pageScroll.value > 0 }
                    // (and into its foot while more lies below, as Home's rows do: Watched lately's
                    // card was cut mid-title at the frame's foot, "Tokyo / Ni…", critic film round 61)
                    .osBottomFade(80.dp) { pageScroll.canScrollForward }
                    // (OS: a third row, so the page goes down to it)
                    .then(if (com.lumera.app.os.NeonOs.active) Modifier.verticalScroll(pageScroll) else Modifier)
                    .padding(top = topPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Takes the place of the old top gap, so both rows still fit on the screen
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = startPadding, end = 50.dp)
                ) {
                    NeonText(
                        text = if (starting) watchlistCount(offered.count { it.type != "series" && it.id in begun.orEmpty() }, offered.count { it.type == "series" && it.id in begun.orEmpty() }) else watchlistCount(savedMovies.size, savedSeries.size),
                        style = NeonType.eyebrow(13.sp).themed().osLabelSpaced(3f).osPageHead(),
                        maxLines = 1
                    )
                    Spacer(Modifier.weight(1f))
                    fun reorder(to: WatchlistOrder) {
                        order = to
                        order.save(context)
                        android.util.Log.i("NeonFilm", "watchlist order: ${order.label}")
                        // Back to the start of each row so the new first title is in view
                        viewModel.movieRowState.requestScrollToItem(0)
                        viewModel.seriesRowState.requestScrollToItem(0)
                    }
                    // (OS: an order only for two titles or more: over "Nothing saved yet" it
                    // offered to sort nothing, critic film round 33)
                    if (!com.lumera.app.os.NeonOs.active || (movies.size + series.size >= 2 && !starting)) com.lumera.app.ui.components.BrowsePill(
                        label = order.label,
                        leading = "⇅",
                        active = order != WatchlistOrder.RECENT,
                        onClick = { reorder(order.next()) },
                        // (OS: Left and Right step through the orders on the pill itself, OK on
                        // as before, critic film round 29; Left away from the pill was to nothing)
                        modifier = if (!com.lumera.app.os.NeonOs.active) Modifier else Modifier.onPreviewKeyEvent { e ->
                            if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (e.key) {
                                androidx.compose.ui.input.key.Key.DirectionRight -> { reorder(order.next()); true }
                                androidx.compose.ui.input.key.Key.DirectionLeft -> { reorder(order.previous()); true }
                                else -> false
                            }
                        }
                    )
                }

                // (OS: nothing saved, only what was watched lately: the page says so first, as the
                // empty list does: WATCHLIST over "Watched lately" alone never said the list was
                // empty, critic film round 32)
                // (a headline and somewhere to go, as the empty page has them: one grey line alone
                // read as a second, lesser empty state, critic film round 35)
                if (com.lumera.app.os.NeonOs.active && (starting || (movies.isEmpty() && series.isEmpty()))) {
                    Column(Modifier.padding(start = startPadding, end = 50.dp, top = 2.dp, bottom = 14.dp)) {
                        // (a row's head, as Coming up's and Watched lately's, not a headline: at
                        // title size over rows that have things in them the page read as empty,
                        // critic film round 38)
                        Text(
                            startHead(begun?.size ?: 0),
                            fontFamily = com.lumera.app.ui.theme.GlassFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when {
                                    begun?.isNotEmpty() == true -> "Saved as you press. The next one is a step away."
                                    starting -> "A few from your own rows to begin with. OK saves one here."
                                    else -> "Press the bookmark on a film or series to save one here"
                                },
                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            val seeList = begun?.isNotEmpty() == true
                            if (onBrowse != null || seeList) {
                                Spacer(Modifier.width(18.dp))
                                OsListPill(if (seeList) "See your list" else "Browse popular films") {
                                    if (seeList) seeTheList() else {
                                        android.util.Log.i("NeonFilm", "watchlist: browse popular films")
                                        onBrowse?.invoke()
                                    }
                                }
                            }
                        }
                    }
                    if (starting) OsListStart(offered, begun.orEmpty(), startPadding, entryRequester, drawerRequester, ::keepIdea, onMovieClick, wide = 112.dp)
                }

                // (the title in focus is named on its row's line: the list was posters with no word
                // for any of them, critic film round 70)
                if ((movies.isNotEmpty() || series.isNotEmpty()) && !starting) {
                var named by remember { mutableStateOf<MetaItem?>(null) }
                // (and the year of the one the focus rests on, for its line: "Film" stood alone, critic film round 72)
                if (com.lumera.app.os.NeonOs.active) LaunchedEffect(named?.id, savedMovies, savedSeries) {
                    val at = named ?: return@LaunchedEffect
                    kotlinx.coroutines.delay(300)
                    viewModel.learnReleased((savedMovies + savedSeries).filter { it.id == at.id })
                }
                var inRows by remember { mutableStateOf(false) }
                Column(Modifier.onFocusChanged { inRows = it.hasFocus }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (movies.isNotEmpty()) {
                    InfiniteLoopRow(
                        startPadding = startPadding,
                        isTopNav = isTopNav,
                        rowIndex = 0,
                        title = if (together) "On your list" else if (com.lumera.app.os.NeonOs.active) "Films" else "Movies",
                        beside = if (com.lumera.app.os.NeonOs.active) { { OsRowNames(named?.takeIf { n -> inRows && movies.any { it.id == n.id } }) } } else null,
                        items = movies,
                        onMovieClick = onMovieClick,
                        onViewMore = {},
                        onFocused = { item: MetaItem?, key: String ->
                            if (item != null) named = item
                            item?.let { ahead?.title(it.type, it.id, null, it.name, it.background, it.poster, card = it) }
                            lastFocusedKey = key
                            viewModel.lastFocusedKey = key
                        },
                        entryRequester = entryRequester,
                        drawerRequester = drawerRequester,
                        locallyFocusedItemId = if (lastFocusedKey?.startsWith("0_") == true) lastFocusedKey else null,
                        isGlobalFocusPresent = lastFocusedKey != null,
                        isFirstRow = true,
                        isInfiniteLoopEnabled = false,
                        upKeyDebouncer = upKeyDebouncer,
                        repeatGate = dpadRepeatGate,
                        externalListState = viewModel.movieRowState
                    )
                }

                if (series.isNotEmpty()) {
                    InfiniteLoopRow(
                        startPadding = startPadding,
                        isTopNav = isTopNav,
                        rowIndex = 1,
                        title = "Series",
                        beside = if (com.lumera.app.os.NeonOs.active) { { OsRowNames(named?.takeIf { n -> inRows && series.any { it.id == n.id } }) } } else null,
                        items = series,
                        onMovieClick = onMovieClick,
                        onViewMore = {},
                        onFocused = { item: MetaItem?, key: String ->
                            if (item != null) named = item
                            item?.let { ahead?.title(it.type, it.id, null, it.name, it.background, it.poster, card = it) }
                            lastFocusedKey = key
                            viewModel.lastFocusedKey = key
                        },
                        entryRequester = entryRequester,
                        drawerRequester = drawerRequester,
                        locallyFocusedItemId = if (lastFocusedKey?.startsWith("1_") == true) lastFocusedKey else null,
                        isGlobalFocusPresent = lastFocusedKey != null,
                        isFirstRow = movies.isEmpty(),
                        isInfiniteLoopEnabled = false,
                        upKeyDebouncer = upKeyDebouncer,
                        repeatGate = dpadRepeatGate,
                        externalListState = viewModel.seriesRowState
                    )
                }
                }
                }

                if (upcoming.isNotEmpty()) {
                    // (the first row: the page stays at its top while the focus is in it, so
                    // WATCHLIST keeps its place, as when the focus came back to it from Watched
                    // lately: one focus stood at two heights 46 px apart, critic film round 52)
                    var comingUpFocused by remember { androidx.compose.runtime.mutableStateOf(false) }
                    val firstRow = movies.isEmpty() && series.isEmpty() && !starting
                    LaunchedEffect(comingUpFocused, firstRow) {
                        if (!comingUpFocused || !firstRow || !com.lumera.app.os.NeonOs.active) return@LaunchedEffect
                        kotlinx.coroutines.delay(260)
                        if (pageScroll.value > 0) pageScroll.animateScrollTo(0)
                    }
                    Box(Modifier.onFocusChanged { comingUpFocused = it.hasFocus }) {
                    OsComingUpRow(
                        list = upcoming,
                        startPadding = startPadding,
                        drawerRequester = drawerRequester,
                        entryRequester = if (movies.isEmpty() && series.isEmpty() && !starting) entryRequester else null,
                        firstRequester = comingUpFirst,
                        elsewhere = if (movies.isEmpty() && series.isEmpty() && !starting) null else entryRequester,
                        onTune = { c -> com.lumera.app.livetv.LiveTv.want(c) },
                        onOpen = { u -> if (u.id != null) onMovieClick(MetaItem(id = u.id, type = u.type ?: "movie", name = u.title)) },
                        onCancel = { u ->
                            when (u.kind) {
                                OsUpcoming.Kind.RECORD, OsUpcoming.Kind.RECORDING ->
                                    com.lumera.app.livetv.LiveRecordings.cancel(u.key.removePrefix("rec:"))
                                OsUpcoming.Kind.REMIND ->
                                    com.lumera.app.livetv.LiveReminders.removeIf { it.channelId == u.channelId && it.start == u.at }
                                OsUpcoming.Kind.OUT -> Unit
                            }
                        },
                        holdsOff = forgotten != null
                    )
                    }
                }

                if (showWatched) {
                    val year by viewModel.yearSeen.collectAsState()
                    // (back from a title opened out of the year: the year again, where it was left)
                    LaunchedEffect(Unit) {
                        val left = viewModel.yearLeft ?: return@LaunchedEffect
                        if (System.currentTimeMillis() - left.third < 15 * 60_000L) viewModel.yearOpen = true else viewModel.yearLeft = null
                    }
                    // (the year put away: the focus on its card, also when a title's page was open in between,
                    // which made this page anew with the focus at its top)
                    var yearShut by remember { mutableStateOf(0) }
                    // (and back from a ticket's own page the ticket: the focus went to the page's first poster)
                    LaunchedEffect(Unit) {
                        viewModel.ticketLeft?.let { viewModel.restored.value = it }
                        viewModel.ticketLeft = null
                    }
                    year?.takeIf { viewModel.yearOpen }?.let { y ->
                        OsYearPage(
                            y, currentProfile?.name.orEmpty(), currentProfile?.id,
                            at = remember { viewModel.yearLeft?.let { it.first to it.second } },
                            onOpen = { item, month, title ->
                                viewModel.yearLeft = Triple(month, title, System.currentTimeMillis())
                                viewModel.yearOpen = false
                                onMovieClick(item)
                            },
                            onClose = { viewModel.yearLeft = null; viewModel.yearOpen = false; yearShut++ }
                        )
                    }
                    OsWatchedRow(
                        year = year,
                        yearShut = yearShut,
                        onYear = { viewModel.yearLeft = null; viewModel.yearOpen = true },
                        list = watchedLately,
                        admit = currentProfile?.name.orEmpty(),
                        profileId = currentProfile?.id,
                        others = viewModel.others.collectAsState().value.filter { it.id != currentProfile?.id }.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct(),
                        startPadding = startPadding,
                        drawerRequester = drawerRequester,
                        entryRequester = if (movies.isEmpty() && series.isEmpty() && upcoming.isEmpty() && !starting) entryRequester else null,
                        // (the last one forgotten: the focus up to the row above, Coming up or the
                        // first, and the rail stays shut, critic film round 37)
                        upRequester = if (upcoming.isNotEmpty()) comingUpFirst else if (movies.isNotEmpty() || series.isNotEmpty() || starting) entryRequester else null,
                        onOpen = { viewModel.ticketLeft = it.id; onMovieClick(it) },
                        onForget = { w ->
                            val m = matches.firstOrNull { it.id == w.item.id }
                            if (m == null) viewModel.forget(w) else {
                                val whose = currentProfile?.id ?: 0
                                com.lumera.app.livetv.OsMatchTickets.forget(context, whose, m.id)
                                viewModel.forgotten.value = OsForgotten(m.id, m.name, emptyList()) { com.lumera.app.livetv.OsMatchTickets.putBack(context, whose, m) }
                            }
                        },
                        matches = matches,
                        // (after Undo the focus to the title put back, critic film round 47)
                        focusId = restoredId,
                        onFocusedId = { viewModel.restored.value = null },
                        holdsOff = forgotten != null
                    )
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = forgotten != null,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { -it / 2 },
            exit = androidx.compose.animation.fadeOut(),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = com.lumera.app.ui.player.os.OsMini.NOTICE_TOP, end = 48.dp)
        ) {
            var shownName by remember { mutableStateOf("") }
            forgotten?.let { shownName = it.name }
            // (one line, clear of the page's own words and button: two lines covered "Browse
            // popular films", critic film round 47)
            Row(
                Modifier
                    .background(Color(0xF00A1426), androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .border(1.dp, Color.White.copy(alpha = 0.1f), androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cleared $shownName", fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = Color.White.copy(alpha = 0.94f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 240.dp))
                Spacer(Modifier.width(14.dp))
                com.lumera.app.os.OsKeyHint("OK", "Undo")
            }
        }
    }
    } // CompositionLocalProvider
}

/**
 * A match among what was watched: its score on the ticket as it was seen. Left midway the score stands
 * on the stub, over "SO FAR" while it is played and "WHEN YOU LEFT" after; with scores hidden neither says it.
 */
internal fun osMatchWatched(m: com.lumera.app.livetv.OsMatchSeen, hidden: Boolean, now: Long = System.currentTimeMillis()): OsWatched {
    val score = m.score?.takeIf { !hidden }
    return OsWatched(
        item = MetaItem(id = m.id, type = "match", name = m.name, poster = null),
        at = m.at, ids = emptyList(), done = m.done,
        left = if (m.done) null else score?.let { it.words to (if (now < m.stop) "SO FAR" else "WHEN\nYOU LEFT") }
            ?: (com.lumera.app.ui.player.base.durationWords(m.seenMs.coerceAtLeast(60_000L)) to "SEEN"),
        episode = if (!m.done) m.league else listOfNotNull(score?.let { it.words + (it.extra?.let { x -> " $x" } ?: "") }, m.league).joinToString("  \u00B7  ").ifEmpty { null }
    )
}

/** The empty list's headline, and as titles are saved out of its row. */
internal fun startHead(kept: Int): String = when (kept) {
    0 -> "Nothing on your list yet"
    1 -> "Your list has begun"
    else -> "$kept on your list"
}

/** As many titles as stand on one row without moving it. */
private const val ONE_ROW = 6

/** "WATCHLIST · 2 MOVIES · 1 SERIES", leaving out a kind with nothing saved. */
internal fun watchlistCount(movies: Int, series: Int): String = buildList {
    add("WATCHLIST")
    val film = if (com.lumera.app.os.NeonOs.active) "FILM" else "MOVIE"
    if (movies > 0) add(if (movies == 1) "1 $film" else "$movies ${film}S")
    if (series > 0) add("$series SERIES")
}.joinToString("  ·  ")

/** How the watchlist is ordered; remembered per profile. */
internal enum class WatchlistOrder(val label: String) {
    RECENT("Recently added"),
    UNWATCHED("Unwatched first"),
    // (by when it came out, the newest first, as Apple TV and Plex sort a list, critic film round 29)
    NEWEST("Newest release"),
    AZ("A–Z"),
    OLDEST("Oldest saved");

    fun next(): WatchlistOrder = entries[(ordinal + 1) % entries.size]
    fun previous(): WatchlistOrder = entries[(ordinal - 1 + entries.size) % entries.size]

    /** [saved] arrives newest first from the database. */
    fun apply(saved: List<MetaItem>, watched: Set<String>): List<MetaItem> = when (this) {
        RECENT -> saved
        UNWATCHED -> saved.sortedBy { it.id in watched }
        // (the day when known, else the year it gives; with neither, last)
        NEWEST -> saved.sortedByDescending { m -> m.released?.take(10)?.takeIf { it.length >= 4 } ?: m.releaseInfo?.let { Regex("\\d{4}").find(it)?.value } ?: "" }
        AZ -> saved.sortedBy { it.name.removePrefix("The ").lowercase() }
        OLDEST -> saved.asReversed()
    }

    fun save(context: android.content.Context) =
        com.lumera.app.ui.components.BrowsePrefs.setChoice(context, "watchlist_order", name)

    companion object {
        fun fromSaved(context: android.content.Context): WatchlistOrder =
            com.lumera.app.ui.components.BrowsePrefs.choice(context, "watchlist_order")
                ?.let { saved -> entries.firstOrNull { it.name == saved } } ?: RECENT
    }
}

/**
 * Neon Tokyo OS: "Watched lately", once per title, newest first, each on the ticket it was seen on
 * ([OsTicket]) saying when ("Today", "Monday", "2 Dec"); OK opens its page, OK held asks whom it was
 * seen with, which its ticket then says, or takes it out of the history and so out of the rows it
 * feeds (Netflix's viewing history, critic film round 26).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun OsWatchedRow(
    list: List<OsWatched>,
    /** The profile the tickets are made out to. */
    admit: String,
    profileId: Int?,
    /** The names of the box's other profiles. */
    others: List<String>,
    /** The year they add up to, a card in the row: first in December and January, else last. */
    year: OsYear?,
    onYear: () -> Unit,
    /** Counts each time the year was put away: its card takes the focus. */
    yearShut: Int,
    startPadding: androidx.compose.ui.unit.Dp,
    drawerRequester: FocusRequester,
    entryRequester: FocusRequester?,
    upRequester: FocusRequester? = null,
    onOpen: (MetaItem) -> Unit,
    onForget: (OsWatched) -> Unit,
    /** A title to put the focus on once it is in the row (one Undo put back), then [onFocusedId]. */
    focusId: String? = null,
    onFocusedId: () -> Unit = {},
    /** No hold hint while the Undo notice stands: OK then only undoes. */
    holdsOff: Boolean = false,
    /** The matches among [list], by their ids. */
    matches: List<com.lumera.app.livetv.OsMatchSeen> = emptyList()
) {
    val now = remember { System.currentTimeMillis() }
    val yearFirst = year != null && remember { osYearLeads(now) }
    val yearCard = remember { FocusRequester() }
    LaunchedEffect(yearShut) { if (yearShut > 0) com.lumera.app.os.OsFocus.whenThere(yearCard) }
    var focusedAt by remember { mutableStateOf(-1) }
    // (after a title is forgotten the focus goes to the one that takes its place)
    var refocus by remember { mutableStateOf<Int?>(null) }
    val requesters = remember(list.size) { List(list.size) { FocusRequester() } }
    val rowState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(list, focusId) {
        val i = focusId?.let { id -> list.indexOfFirst { it.item.id == id } } ?: -1
        if (i >= 0 && i < requesters.size) {
            kotlinx.coroutines.delay(80)
            // (one far along the row isn't laid out yet; and the page coming back asks for its own first
            // card about now: asked once more if that took it)
            runCatching { rowState.scrollToItem(i + (if (yearFirst) 1 else 0)) }
            com.lumera.app.os.OsFocus.whenThere(requesters[i], most = 12)
            kotlinx.coroutines.delay(120)
            if (focusedAt != i) com.lumera.app.os.OsFocus.whenThere(requesters[i], most = 4)
            onFocusedId()
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    // (whom each was seen with, and its film's colours: read with the list, and as one is changed)
    var said by remember { mutableStateOf(0) }
    val with = remember(list, profileId, said) { list.associate { it.item.id to OsTickets.with(context, profileId, it.item.id) } }
    val seats = remember(list, profileId, said) { list.associate { it.item.id to OsTickets.seat(context, profileId, it.item.id) } }
    // (off the main thread: a year of films is a file of a hundred kilobytes)
    val colours by androidx.compose.runtime.produceState(emptyMap<String, IntArray?>(), list, profileId) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            list.associate { w -> w.item.id to com.lumera.app.ui.player.os.OsFilmColours.of(context, profileId, w.lastId)?.takeIf { com.lumera.app.ui.player.os.OsFilmColours.enough(it) } }
        }
    }
    // (the one word said about each, stamped on its ticket)
    val stamped = remember(list, profileId, said) { list.associate { it.item.id to OsStamps.of(context, profileId, it.item.id) } }
    val matchOf = remember(matches) { matches.associateBy { it.id } }
    // (how one left midway ended, for its ticket's menu: the season's list, as Home's hockey has it)
    var games by remember { mutableStateOf(com.lumera.app.livetv.OsLiveScore.seen) }
    if (matches.isNotEmpty()) LaunchedEffect(matches.size) { com.lumera.app.livetv.OsLiveScore.games(context)?.let { games = it } }
    @Composable
    fun Ticket(w: OsWatched, onClick: () -> Unit, modifier: Modifier = Modifier, first: Boolean = false, word: String? = null, stamp: (@Composable () -> Unit)? = null, held: Boolean = false, onHold: (() -> Unit)? = null) {
        val m = matchOf[w.item.id]
        val hide = com.lumera.app.livetv.OsLiveScore.hidden
        OsTicket(
            w, admit = admit, whenLine = osTicketWhen(w.at, now), onClick = onClick, modifier = modifier, first = first,
            with = with[w.item.id], seat = seats[w.item.id], colours = if (m == null) colours[w.item.id] else null, word = word, stamp = stamp, held = held, onHold = onHold,
            art = if (m == null) null else { { com.lumera.app.livetv.OsMatchArt(m.first, m.second) } },
            foot = if (m == null) null else remember(m, hide) { com.lumera.app.livetv.OsMatchTickets.foot(m, hide) }
        )
    }
    var wording by remember { mutableStateOf<OsWatched?>(null) }
    wording?.let { w ->
        OsStampPicker(
            title = w.item.name,
            now = remember(w) { stamped[w.item.id] },
            ticket = { stamp ->
                Ticket(w, onClick = {}, stamp = stamp, held = true)
            },
            onSay = { word ->
                OsStamps.set(context, profileId, w.item.id, word); said++
                // (folded for them by someone at home: the word goes back)
                com.lumera.app.ui.home.OsFolds.answered(context, w.item.id, profileId, admit.trim(), word)
            },
            onClose = { wording = null }
        )
    }
    var menu by remember { mutableStateOf<Pair<Int, OsWatched>?>(null) }
    menu?.let { (at, w) ->
        val now0 = with[w.item.id]
        val guests = remember(w) { OsTickets.guests(context, profileId, w.item.id).filter { g -> others.none { it.equals(g.name, ignoreCase = true) } } }
        fun say(name: String?, seat: Int? = null) {
            OsTickets.setWith(context, profileId, w.item.id, name, seat)
            android.util.Log.i("NeonWatched", "seen with ${if (name == null) "no one" else if (name == OsTickets.GUEST) "a guest" else "another profile"}: ${w.item.name}")
            said++
        }
        val seenMatch = matchOf[w.item.id]
        val its = seenMatch?.let { m -> (com.lumera.app.livetv.LiveTv.state.value as? com.lumera.app.livetv.LiveTv.State.Ready)?.index?.byId?.get(m.channel) }
        val again = seenMatch != null && its != null && com.lumera.app.livetv.Catchup.canReplay(its, com.lumera.app.livetv.Programme(seenMatch.start, seenMatch.stop, seenMatch.title), System.currentTimeMillis())
        com.lumera.app.livetv.ChoiceDialog(
            title = w.item.name,
            // (a match the channel no longer keeps says so: its menu held nothing to watch, critic film round 71)
            subtitle = (if (seenMatch != null && its != null && !again && now > seenMatch.stop) "No longer in ${its.name}\u2019s archive  \u00B7  watched " else "Watched ") + osTicketWhen(w.at, now).let { it.replaceFirstChar { c -> if (it.startsWith("Today") || it.startsWith("Yesterday") || it.startsWith("Last") || it.startsWith("Earlier")) c.lowercaseChar() else c } },
            choices = buildList<Pair<String, () -> Unit>> {
                // (a match: seen again off the channel's archive while it keeps it, and how it ended only when asked)
                matchOf[w.item.id]?.let { m ->
                    // (left midway: on from there, its score kept hidden as the picture is behind live)
                    if (again && !m.done && m.at > m.start + 5 * 60_000L)
                        add("Play on from ${com.lumera.app.livetv.hhmm(m.at)}" to { com.lumera.app.livetv.LiveTv.wantAgain(m.channel, m.start, (m.at - 30_000L).coerceAtLeast(m.start)) })
                    if (again)
                        add("Watch it again" to { com.lumera.app.livetv.LiveTv.wantAgain(m.channel, m.start) })
                    if (!m.done && !m.told && com.lumera.app.livetv.OsMatchTickets.ended(m, games, System.currentTimeMillis()) != null)
                        add("Tell me how it ended" to { com.lumera.app.livetv.OsMatchTickets.tell(context, profileId ?: 0, m, games); android.util.Log.i("NeonWatched", "match: told how it ended") })
                }
                add((if (stamped[w.item.id] == null) "Stamp it with a word" else "Another word for it") to { wording = w })
                // (a guest whose phone was in as it played, by name; one already on the ticket can be taken off it)
                (guests + listOfNotNull(seats[w.item.id]?.let { s -> now0?.let { OsTickets.Here(it, s) } })).distinctBy { it.name }.forEach { g ->
                    if (now0 == g.name) add("Not with ${g.name}" to { say(null) }) else add("Watched with ${g.name}" to { say(g.name, g.seat) })
                }
                others.take(5).forEach { name ->
                    if (now0 == name) add("Not with $name" to { say(null) }) else add("Watched with $name" to { say(name) })
                }
                if (now0 == OsTickets.GUEST) add("Not with a guest" to { say(null) }) else add("Watched with a guest" to { say(OsTickets.GUEST) })
                add("Clear from Watched lately" to {
                    refocus = at
                    // (the last one: the focus to this page's place in the rail first, before the row goes)
                    if (list.size <= 1) {
                        val up = upRequester?.let { r -> runCatching { r.requestFocus() }.isSuccess } == true
                        if (!up) runCatching { drawerRequester.requestFocus() }
                    }
                    onForget(w)
                })
            },
            onDismiss = { menu = null }
        )
    }
    LaunchedEffect(list) {
        val at = refocus ?: return@LaunchedEffect
        refocus = null
        if (requesters.isNotEmpty()) runCatching { requesters[at.coerceIn(0, requesters.lastIndex)].requestFocus() }
    }
    Column(Modifier.padding(top = 10.dp, bottom = 40.dp)) {
        androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = startPadding, bottom = 14.dp).height(28.dp)
        ) {
            Text(
                "Watched lately",
                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                fontSize = 18.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.9f)
            )
            if (focusedAt >= 0 && !holdsOff) {
                Spacer(Modifier.width(18.dp))
                com.lumera.app.os.OsKeyHint("Hold OK", "More", small = true)
            }
        }
        // (the one in focus rests on the row's keyline as every poster does, and those passed melt
        // away before the rail: a ticket stood under the rail's icons, run 942)
        val keylinePx = with(androidx.compose.ui.platform.LocalDensity.current) { startPadding.toPx() }
        val pivot = remember(keylinePx) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = keylinePx, stiffnessProvider = { com.lumera.app.ui.motion.Glide.stiffness() }) }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot) {
        androidx.compose.foundation.lazy.LazyRow(
            state = rowState,
            modifier = Modifier.osLeadingFade(clearUntil = startPadding - 22.dp, opaqueAt = startPadding - 6.dp, tail = 40.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = startPadding, end = 160.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            if (year != null && yearFirst) item(key = "year") {
                OsYearCard(
                    year, profileId, onYear,
                    Modifier
                        .focusRequester(yearCard)
                        .then(if (entryRequester != null) Modifier.focusRequester(entryRequester) else Modifier)
                        .focusProperties { left = drawerRequester }
                )
            }
            itemsIndexed(list, key = { _, w -> w.item.id }) { i, w ->
                Ticket(
                    w,
                    first = i == 0 && !yearFirst,
                    word = stamped[w.item.id],
                    // (a match has no page: its own menu is what OK opens)
                    onClick = { if (w.item.id in matchOf) menu = i to w else onOpen(w.item) },
                    onHold = { menu = i to w },
                    modifier = Modifier
                            .focusRequester(requesters[i])
                            .then(if (i == 0 && !yearFirst && entryRequester != null) Modifier.focusRequester(entryRequester) else Modifier)
                            .then(if (i == 0 && !yearFirst) Modifier.focusProperties { left = drawerRequester } else Modifier)
                            .onFocusChanged { f -> if (f.isFocused) focusedAt = i else if (focusedAt == i) focusedAt = -1 }
                            .osAhead { if (w.item.type != "match") this.title(w.item.type, w.item.id, w.item.addonBaseUrl, w.item.name, w.item.background, w.item.poster, card = w.item) }
                )
            }
            if (year != null && !yearFirst) item(key = "year") { OsYearCard(year, profileId, onYear, Modifier.focusRequester(yearCard)) }
        }
        }
    }
}

/** The title in focus on its row's own line: its name, and what and when it is. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.OsRowNames(m: MetaItem?) {
    // (the last one stays as it fades, so the words never go before their light)
    var last by remember { mutableStateOf(m) }
    if (m != null) last = m
    val lit = androidx.compose.animation.core.animateFloatAsState(if (m != null) 1f else 0f, androidx.compose.animation.core.tween(160), label = "rowNames")
    val it = last ?: return
    val facts = listOfNotNull(if (it.type == "series") "Series" else "Film", (it.releaseInfo ?: it.released)?.let { r -> Regex("\\d{4}").find(r)?.value }).joinToString("  \u00B7  ")
    Text(
        it.name, color = Color.White.copy(alpha = 0.86f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.alignByBaseline().weight(1f, fill = false).padding(start = 20.dp).graphicsLayer { alpha = lit.value }
    )
    Text(
        facts, color = Color.White.copy(alpha = 0.58f), fontFamily = com.lumera.app.ui.theme.GlassFamily, fontSize = 13.sp, maxLines = 1, softWrap = false,
        modifier = Modifier.alignByBaseline().padding(start = 12.dp, end = 60.dp).graphicsLayer { alpha = lit.value }
    )
}
