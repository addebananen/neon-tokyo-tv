package com.lumera.app.youtube.ui

import android.content.Intent
import com.lumera.app.os.OsGhostLine
import com.lumera.app.os.osEn
import com.lumera.app.os.osGhost
import com.lumera.app.os.rememberOsBreath
import com.lumera.app.ui.motion.osTrailingFade
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter

/**
 * Search, laid out as YouTube's own TV app does it: a keyboard on the left that the remote types
 * on, what YouTube suggests (or what you searched before) under it, and the results on the right,
 * filling in live as you type. No system keyboard covers half the screen; it is one key away for
 * those who want it, and so is the voice search. Keys from a real keyboard (or `adb input text`)
 * type straight in.
 */
@Composable
fun YtSearch(
    model: YtModel,
    open: OpenCard,
    /** Neon Tokyo OS: a search in this channel alone (from its page): its own results, no history kept */
    channel: com.lumera.app.youtube.YtScreen.ChannelSearch? = null
) {
    val context = LocalContext.current
    val settings = remember { YtSettings.get(context) }
    // Kept in the model too: coming back to Search shows what you searched for above its results
    // (a channel's search is its page's own: Back from a video of its is back to what was searched)
    val place = LocalYtPlace.current
    val inChannel = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val everywhere = remember { mutableStateOf(model.searchQuery.value) }
    var query by (if (channel != null) inChannel else everywhere)
    var suggestions by remember { mutableStateOf(emptyList<String>()) }
    var history by remember { mutableStateOf(if (channel != null) emptyList() else settings.searchHistory) }
    var symbols by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var resultsFocused by remember { mutableStateOf(false) }
    var chipsHeld by remember { mutableStateOf(false) }
    val feed = if (channel != null) model.channelResults else model.searchResults
    val results by feed.collectAsState()
    // (Neon Tokyo OS: the history looked through by itself: what it holds is known here, nothing is asked for)
    val inPast = com.lumera.app.os.NeonOs.active && channel?.channelId == com.lumera.app.youtube.OwnSearch.IN_HISTORY
    fun runSearch(q: String) { if (inPast) Unit else if (channel != null) model.searchChannel(channel.channelId, channel.title, q) else model.search(q) }

    // (chosen words, a suggestion or the voice's, take the focus on to what they find; a key pressed
    // meanwhile, and it stays with the keys)
    var landOnResults by remember { mutableStateOf(false) }

    fun setQuery(q: String) {
        query = q
        if (com.lumera.app.os.NeonOs.active) landOnResults = false
        if (channel != null) { if (q.isBlank()) model.clearChannelSearch(); return }
        model.searchQuery.value = q
        if (q.isBlank()) model.clearSearch()
    }
    // Neon Tokyo OS: a link in the field opens what it is, and is no word to look for. One still being
    // typed ([typing]) opens by itself only where its end is sure: a video's and a channel's id have
    // their length; a name or a list goes on until Search is pressed (or it was pasted whole).
    fun follow(q: String, typing: Boolean): Boolean {
        val link = (if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtAsk.link(q) else null) ?: return false
        if (typing && (link is com.lumera.app.youtube.YtAsk.Link.Handle || link is com.lumera.app.youtube.YtAsk.Link.Playlist)) return true
        setQuery("")
        android.util.Log.i("NeonYouTube", "search: a link, $link")
        // (from where its link says it starts: one shared from the middle opened from its first second)
        if (link is com.lumera.app.youtube.YtAsk.Link.Video && link.startS > 0 && !link.music) com.lumera.app.youtube.YtPlayback.startAt(link.id, link.startS * 1_000L)
        if (link is com.lumera.app.youtube.YtAsk.Link.Video) open(YtVideo.bare(link.id).let { if (link.music) it.copy(kind = YtVideo.Kind.Music) else it }, null, link.music) else model.openLink(link)
        return true
    }
    // Neon Tokyo OS: words searched from outside the keys (a link, the CI's hook) show in the field
    if (com.lumera.app.os.NeonOs.active && channel == null) LaunchedEffect(Unit) { model.searchQuery.collect { if (it != query) query = it } }
    // (a channel's search starts empty: the last channel's results are gone)
    if (channel != null) LaunchedEffect(channel.channelId) { if (query.isBlank()) model.clearChannelSearch() }

    // The keyboard remembers the key you left, so coming back from the results lands on it
    val keyRequesters = remember { List(KEY_COUNT) { FocusRequester() } }
    var lastKey by remember { mutableIntStateOf(0) }
    val field = remember { FocusRequester() }
    fun focusKeyboard() { runCatching { keyRequesters[lastKey].requestFocus() } }

    // Opened from the Search pill, OK on Search in the menu, or "Sök & köa": the keyboard takes the
    // focus. Just passing over Search in the menu leaves the focus in the menu.
    val ask by model.searchFocus.collectAsState()
    LaunchedEffect(ask) {
        // (the history opens on the last thing watched: below, once it is there)
        if (channel != null) { if (!inPast || query.isNotBlank() || place?.back == true) place.settle(keyRequesters[lastKey], 180); return@LaunchedEffect }
        if (ask != 0L && System.nanoTime() - ask < 2_000_000_000L) { delay(180); focusKeyboard() }
    }

    // (Neon Tokyo OS: what else the voice may have heard: for the words it took, and what follows it)
    var alsoHeard by remember { mutableStateOf<Pair<String, List<String>>?>(null) }

    // Suggestions follow the letters; with nothing typed the list shows your last searches
    LaunchedEffect(query) {
        if (query.isBlank()) { suggestions = emptyList(); return@LaunchedEffect }
        val other = alsoHeard?.takeIf { it.first == query.trim() }?.second.orEmpty()
        if (other.isNotEmpty()) suggestions = other
        delay(200)
        // (Neon Tokyo OS: a channel's search suggests the channel's own titles that hold every
        // word typed, then YouTube's; function critic round 17, m-106)
        val own = if (com.lumera.app.os.NeonOs.active && channel != null) {
            // (letters without their marks: "malning" finds a "M\u00E5lning"; critic, 26 Dec)
            val words = com.lumera.app.youtube.OwnSearch.plain(query).split(' ').filter { it.isNotBlank() }
            // (the channel's own name taken off each title's front: inside its search every line
            // began "Rick Astley -" and was cut; looks critic round 22, m-106)
            // (after a bracketed mark too, "[mark] Name - ...": looks critic round 23, m-106)
            model.channelTitles[channel.channelId].orEmpty().filter { t -> val l = com.lumera.app.youtube.OwnSearch.plain(t); words.all { it in l } }
                .map { t -> withoutOwnName(t, channel.title).take(60) }.distinct().take(6)
        } else emptyList()
        suggestions = if (own.size >= 6 || (com.lumera.app.os.NeonOs.active && channel != null)) own else (own + YtEngine.suggestions(query)).let { l -> if (com.lumera.app.os.NeonOs.active) (other + l).distinctBy { it.lowercase() } else l }.take(6)
    }
    // ...and so do the results, once you stop typing for a moment
    val lengthWas = remember { intArrayOf(0) }
    LaunchedEffect(query) {
        val q = query.trim()
        // (many letters at once were pasted, or sent whole from a phone)
        val typing = q.length - lengthWas[0] < 5
        lengthWas[0] = q.length
        // (Neon Tokyo OS: from the first letter, as on YouTube: with one of them the page still said
        // "Type with the remote"; SK3's critic round 61)
        val os = com.lumera.app.os.NeonOs.active
        if (q.length < (if (os) 1 else 2)) return@LaunchedEffect
        // (the last wish wins anyway, and what is known on this TV stands meanwhile: critic round 73)
        delay(if (!os) 650 else if (q.length == 1) 500 else 320)
        if (follow(q, typing)) return@LaunchedEffect
        runSearch(q)
    }

    // Neon Tokyo OS: what was watched and heard on this TV: the latest before a letter is typed,
    // and what the words find among it before YouTube's own answer ([OwnSearch])
    var own by remember { mutableStateOf(emptyList<YtRow>()) }
    var ownFor by remember { mutableStateOf("") }
    if (com.lumera.app.os.NeonOs.active && channel == null) {
        val musicNow by model.searchMusic.collectAsState()
        val filterNow by model.searchFilter.collectAsState()
        val kept by com.lumera.app.youtube.LocalResume.version.collectAsState()
        val heard by com.lumera.app.youtube.MusicListens.changes.collectAsState()
        // (a search's own finds stay as they were while one of them is watched and come back from)
        LaunchedEffect(query, musicNow, filterNow, if (query.isBlank()) kept to heard else null) {
            val q = query.trim()
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { if (q.isEmpty()) com.lumera.app.youtube.OwnSearch.recent(musicNow) else listOfNotNull(com.lumera.app.youtube.OwnSearch.find(q, musicNow, filterNow)) }.getOrDefault(emptyList())
            }
            own = found
            ownFor = q
            // (a line of a song heard here finds it, read from the disk behind what is known at once:
            // [LyricsFinder.sung])
            val sung = if (q.isEmpty() || filterNow > 0) emptyList() else com.lumera.app.youtube.LyricsFinder.sung(q)
            if (sung.isNotEmpty()) {
                val ids = sung.mapTo(HashSet()) { it.id }
                val row = found.firstOrNull()
                own = listOf(row?.copy(items = sung + row.items.filter { it.id !in ids }) ?: YtRow("Heard on this TV", sung, null, 0))
            }
            if (own.isNotEmpty()) android.util.Log.i("NeonYouTube", "search: ${own.joinToString { r -> "${r.items.size} ${r.title}" }} for \"${q.take(40)}\"")
        }
    }
    // (the history by its days before a letter is typed, then what the words find in it)
    var pastPick by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(com.lumera.app.youtube.OwnSearch.Past.All) }
    var pastLooked by remember { mutableStateOf(false) }
    // (signed in, page after page of it comes: nothing is missing in it before the last; critic, 26 Dec, round 3)
    val pastBusy = inPast && model.pastBusy.collectAsState().value
    val pastSize = if (inPast) model.past.collectAsState().value.size else 0
    var pastFound by remember { mutableStateOf<com.lumera.app.youtube.Feed?>(null) }
    // (asked for in words, "the one about the lighthouse we watched last week": the week is a guess
    // at when, and gives way when nothing in it has the words)
    var pastWide by remember { mutableStateOf(false) }
    fun ofPast(b: com.lumera.app.youtube.YtAsk.Before) {
        pastPick = b.past
        setQuery(b.words)
        pastWide = b.words.isNotEmpty() && b.past != com.lumera.app.youtube.OwnSearch.Past.All
        landOnResults = true
    }
    if (inPast) {
        LaunchedEffect(Unit) { model.pastAsked.collect { b -> if (b != null) { model.pastAsked.value = null; ofPast(b) } } }
        val all by model.past.collectAsState()
        // (come back to from a video it stands as it was left: read again, the card one left moved from under the focus)
        LaunchedEffect(Unit) { if (place?.back != true || model.past.value.isEmpty()) model.readPast() }
        LaunchedEffect(query, pastPick, all, pastWide && pastBusy) {
            // (a moment for it to be read before it is said to be empty)
            if (all.isEmpty() && !pastLooked) delay(1_500)
            val q = query.trim()
            // (signed in, they are the account's: taken out of its history from their menu)
            val whose = if (com.lumera.app.youtube.YtEngine.account.value == null) null else com.lumera.app.youtube.YtLists.HISTORY
            val (days, hits) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val at = { id: String -> com.lumera.app.youtube.LocalResume.whenSeen(id) }
                val l = com.lumera.app.youtube.OwnSearch.past(all, q, pastPick, System.currentTimeMillis(), at = at)
                if (q.isNotEmpty()) emptyList<YtRow>() to com.lumera.app.youtube.OwnSearch.dated(l)
                else {
                    var from = 0
                    com.lumera.app.youtube.YtWhen.days(l, at) { com.lumera.app.youtube.KeptPages.dayWas(it) }.map { (day, n) ->
                        YtRow(day ?: "Watched lately", l.subList(from, from + n), null, 0, list = whose).also { from += n }
                    }.take(PAST_DAYS) to l
                }
            }
            if (hits.isNotEmpty()) pastWide = false
            else if (pastWide && q.isNotEmpty() && all.isNotEmpty() && !model.pastBusy.value) {
                android.util.Log.i("NeonYouTube", "history: nothing of \"${q.take(40)}\" under ${pastPick.word}, all of it looked through")
                pastWide = false
                val land = landOnResults
                pastPick = com.lumera.app.youtube.OwnSearch.Past.All
                landOnResults = land
                return@LaunchedEffect
            }
            own = days
            ownFor = q
            pastLooked = true
            pastFound = if (q.isEmpty()) null else com.lumera.app.youtube.Feed(if (hits.isEmpty()) emptyList() else listOf(YtRow("", hits, null, 0, list = whose)))
            android.util.Log.i("NeonYouTube", "history: ${hits.size} of ${all.size} for \"${q.take(40)}\" (${pastPick.word})")
        }
    }
    val songs by model.searchSongs.collectAsState()
    // (Neon Tokyo OS: the corner video small while results are on the page: they run under it)
    if (com.lumera.app.os.NeonOs.active) {
        val any = results.rows.isNotEmpty() || own.isNotEmpty() || pastFound?.rows?.isNotEmpty() == true
        val me = remember { Any() }
        androidx.compose.runtime.DisposableEffect(any) { YtFocusSpot.holdSmall(me, any); onDispose { YtFocusSpot.holdSmall(me, false) } }
    }

    // A chosen search (a suggestion, a past search, the voice, the system keyboard's Search) goes
    // into the history and the focus goes on to the first result once it is there
    val firstResult = remember { FocusRequester() }
    fun go(q: String) {
        val t = q.trim()
        if (t.isEmpty() || follow(t, typing = false)) return
        setQuery(t)
        if (channel == null) { settings.rememberSearch(t); history = settings.searchHistory }
        landOnResults = true
        runSearch(t)
    }
    // Neon Tokyo OS: words that were said: read for the filters they name ([YtAsk]), which show as
    // the chips chosen, and what else they may have been first among the suggestions
    fun said(all: List<String>) {
        val first = all.firstOrNull { it.isNotBlank() }?.trim() ?: return
        // (said of what was watched here, "the one about trains we started": of the history)
        val before = if (com.lumera.app.os.NeonOs.active && (inPast || (channel == null && !model.searchMusic.value))) com.lumera.app.youtube.YtAsk.past(first) else null
        if (before != null) { if (inPast) ofPast(before) else model.askPast(before); return }
        if (!com.lumera.app.os.NeonOs.active || channel != null) { go(first); return }
        // (said of the answer that stands there, "only the long ones": the same words, narrowed)
        // (by what it was most likely, not by any of its other readings: a guess at the bottom of the
        // list narrowed the answer that stood there, and the words said were never searched for)
        if (model.narrow(first)) { landOnResults = true; return }
        val asked = com.lumera.app.youtube.YtAsk.read(first, model.searchMusic.value)
        alsoHeard = asked.words to all.drop(1).map { com.lumera.app.youtube.YtAsk.read(it, model.searchMusic.value).words }.filter { it.isNotBlank() && !it.equals(asked.words, true) }.distinctBy { it.lowercase() }.take(3)
        model.searchFilter.value = asked.filters.fold(0) { set, one -> mixFilter(set, one) }
        android.util.Log.i("NeonYouTube", "search: said \"${asked.words.take(40)}\" filter ${model.searchFilter.value}, ${alsoHeard?.second?.size ?: 0} other ways")
        go(asked.words)
    }
    // (searched for from outside, by the TV's remote or the phone's: its first find takes the focus too)
    val landAt by model.landAsked.collectAsState()
    if (com.lumera.app.os.NeonOs.active && channel == null) LaunchedEffect(landAt) {
        if (landAt == 0L || System.nanoTime() - landAt > 20_000_000_000L) return@LaunchedEffect
        landOnResults = true
        settings.rememberSearch(model.searchQuery.value)
        history = settings.searchHistory
    }
    // Neon Tokyo OS: the phone's keyboard types into the search while it shows (its Go searches)
    // (and again once a playlist's name, typed over the page, has been the one to take the words)
    androidx.compose.runtime.key(YtNaming.closed) { com.lumera.app.remote_input.phone.PhoneTypes(query, hint = if (inPast) "Search your history" else if (channel != null) "Search ${channel.title}" else "Search YouTube", app = "YouTube", onSubmit = { go(query) }) { setQuery(it) } }
    // (the history opened: on the newest picture in it, the keys one step to the left; critic, 26 Dec, round 3)
    if (inPast) LaunchedEffect(Unit) {
        if (query.isNotBlank() || place?.back == true) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull(1_400) { androidx.compose.runtime.snapshotFlow { own.isNotEmpty() }.first { it } }
        place?.first = keyRequesters[0]
        repeat(if (own.isEmpty()) 0 else 12) {
            if (resultsFocused) { place?.settled = true; return@LaunchedEffect }
            runCatching { firstResult.requestFocus() }
            delay(80)
        }
        if (!resultsFocused) place.settle(keyRequesters[lastKey])
    }
    // (what had the focus is gone: the answer's first, or the keys; critic round 76)
    if (com.lumera.app.os.NeonOs.active && channel == null) LaunchedEffect(Unit) { model.focusLost.collect {
        delay(if (android.os.SystemClock.uptimeMillis() - YtCardMenu.closedAt < 600L) 260 else 60)
        if (model.held || model.stack.value.isNotEmpty() || model.tab.value != com.lumera.app.youtube.YtTab.Search) return@collect
        if (runCatching { firstResult.requestFocus() }.isFailure || !model.held) focusKeyboard()
    } }
    val haveResults = results.rows.isNotEmpty() && !results.loading
    // (Neon Tokyo OS: this TV's own finds are an answer too, and so is an empty one, whose button is
    // the way on; asked for until it holds: a suggestion chosen left the focus on its line; critic, 26 Dec)
    val arrived = if (!com.lumera.app.os.NeonOs.active) haveResults else if (inPast && query.isBlank()) ownFor.isBlank() && own.isNotEmpty() else query.isNotBlank() && ((ownFor == query.trim() && (own.isNotEmpty() || (inPast && (!pastBusy || pastFound?.rows?.isNotEmpty() == true)))) || (!results.loading && (haveResults || (channel == null && model.searchedFor == query.trim()))))
    LaunchedEffect(arrived, landOnResults) {
        if (!arrived || !landOnResults) return@LaunchedEffect
        // (held for two rounds it is there to stay, and whoever goes up from it now is left in peace)
        var held = 0
        for (n in 1..(if (com.lumera.app.os.NeonOs.active) 14 else 1)) {
            delay(90)
            if (resultsFocused) { if (++held >= 2) break; continue }
            held = 0
            runCatching { firstResult.requestFocus() }
        }
        landOnResults = false
    }
    val openResult: OpenCard = { v, r, music ->
        // what led to something you opened is worth finding again
        if (channel == null) { settings.rememberSearch(query); history = settings.searchHistory }
        open(v, r, music)
    }

    // Back from the results goes to the keyboard first, as on YouTube; Back there leaves Search
    // (the history opens on its pictures, with nothing typed: Back leaves it at once)
    BackHandler(enabled = resultsFocused && !(inPast && query.isBlank())) { focusKeyboard() }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.let { said(it) }
    }
    val voiceMusic = model.searchMusic.collectAsState().value && com.lumera.app.os.NeonOs.active && channel == null
    val voiceIntent = remember(voiceMusic) {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, if (voiceMusic) "Say what you want to hear" else osEn("Säg vad du vill se", "Say what you want to watch"))
            // (Neon Tokyo OS: Swedish and English both: with no language named it listened in the box's
            // own, English, and Swedish words came out as nonsense; critic, 26 Dec)
            .apply {
                if (com.lumera.app.os.NeonOs.active) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "sv-SE")
                    putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("en-US"))
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                }
            }
    }
    val canSpeak = remember { voiceIntent.resolveActivity(context.packageManager) != null }

    // (Neon Tokyo OS: in a channel's search every card is the channel's: its name left off them,
    // as on its page; looks critic round 13, m-104)
    // (and a line too long for its card gives up the views before the age: what is new is what one
    // looks for; critic, 26 Dec)
    androidx.compose.runtime.CompositionLocalProvider(LocalYtOwnChannel provides channel?.title?.takeIf { !inPast }, LocalYtKeepsAge provides com.lumera.app.os.NeonOs.active) {
    Row(
        Modifier
            .fillMaxSize()
            // (Neon Tokyo OS: the results end on the OS's right keyline, as the player's deck does:
            // looks critic round 8 found the grid running on to 30 dp from the edge)
            // (a channel's own search has no menu at its left: it starts on the OS's 55 dp keyline,
            // not 28 dp from the screen's edge; whole-OS critic round 56)
            .padding(start = if (com.lumera.app.os.NeonOs.active && channel != null) YtPageGutter else 28.dp, top = 36.dp, end = if (com.lumera.app.os.NeonOs.active) SEARCH_END else 24.dp)
            // A real keyboard types straight into the search
            .onPreviewKeyEvent { e ->
                if (editing || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (e.key == Key.Backspace) { setQuery(query.dropLast(1)); return@onPreviewKeyEvent true }
                val c = e.nativeKeyEvent.unicodeChar
                if (c == 0 || Character.isISOControl(c)) return@onPreviewKeyEvent false
                // (from among the results the focus comes along at once: the card it stood on goes with the
                // first letter, and the letters after it were heard by nothing; run 827)
                if (com.lumera.app.os.NeonOs.active && resultsFocused) focusKeyboard()
                setQuery(query + String(Character.toChars(c)))
                true
            }
    ) {
        // ── Left: what you typed, the keyboard, suggestions ──
        val panelDim by animateFloatAsState(if (resultsFocused) 0.55f else 1f, tween(260), label = "panel")
        val forMusic = com.lumera.app.os.NeonOs.active && channel == null && model.searchMusic.collectAsState().value
        // (Neon Tokyo OS: with the focus among the results the one in it is read out large where the
        // suggestions were; critic of finding something to watch, 26 Dec, round 2)
        // (not a chip over them: it read out the card one had come from; code critic round 63)
        val reads = com.lumera.app.os.NeonOs.active && resultsFocused && !chipsHeld && (own.isNotEmpty() || results.rows.isNotEmpty() || pastFound?.rows?.isNotEmpty() == true)
        val linesLit by animateFloatAsState(if (reads) 0f else 1f, tween(200), label = "lines")
        Box(Modifier.width(PANEL).fillMaxHeight()) {
        if (com.lumera.app.os.NeonOs.active) CardReading(model, reads, { it.title.isNotBlank() }, Modifier.padding(start = 6.dp, top = READING_AT).fillMaxWidth()) { v ->
            if (v == null) Spacer(Modifier.fillMaxWidth().height(1.dp))
            else Column(Modifier.fillMaxWidth()) {
                Text(remember(v.title) { if (v.playable) playerTitle(v.title) else v.title }, style = Yt.body(21.sp, Yt.Text, FontWeight.SemiBold).copy(lineHeight = 27.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
                val facts = remember(v) { if (v.kind == YtVideo.Kind.Channel) v.subtitle else com.lumera.app.youtube.HomeLead.facts(v).replace(WHOLE, "\u00A0") }
                if (facts.isNotBlank()) Text(facts, style = Yt.body(15.sp, Yt.Muted).copy(lineHeight = 21.sp), maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = panelDim }) {
            QueryBox(
                // (one ring for one search: with nothing on the page yet its own turns in the middle; looks critic round 69)
                query, editing, results.loading && !com.lumera.app.os.NeonOs.active, field,
                // (Neon Tokyo OS: opened from the music, it says YouTube Music: looks critic round 7
                // read "Search YouTube" inside the music)
                hint = if (inPast) "Search your history" else if (channel != null) "Search ${channel.title}" else if (forMusic) "Search YouTube Music" else osEn("Sök på YouTube", "Search YouTube"),
                onEdit = { setQuery(it) },
                onImeSearch = { editing = false; go(query) },
                onFieldFocus = { if (!it) editing = false }
            )
            LaunchedEffect(editing) { if (editing) { delay(60); runCatching { field.requestFocus() } } }
            Spacer(Modifier.height(12.dp))
            SearchKeyboard(
                symbols = symbols,
                requesters = keyRequesters,
                onFocusKey = { lastKey = it },
                onChar = { setQuery(query + it) },
                onSpace = { if (query.isNotEmpty() && !query.endsWith(" ")) setQuery("$query ") },
                onBackspace = { setQuery(query.dropLast(1)) },
                onClear = { setQuery("") },
                onSymbols = { symbols = !symbols },
                onVoice = if (canSpeak) ({ runCatching { voice.launch(voiceIntent) } }) else null,
                onSystemKeyboard = { editing = true }
            )
            Spacer(Modifier.height(10.dp))
            val showingHistory = query.isBlank()
            val guestNow by com.lumera.app.youtube.YtGuest.on.collectAsState()
            // (a channel's own titles only until its results stand at the right, where the same ones are
            // whole: looks critic round 44, m-112)
            // (five whole ones: the sixth stood cut through at the screen's foot under the taller keys; round 72)
            val lines = (if (showingHistory) history.take(6) else if (com.lumera.app.os.NeonOs.active && channel != null && results.rows.isNotEmpty()) emptyList() else suggestions).let { if (com.lumera.app.os.NeonOs.active) it.take(5) else it }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().graphicsLayer { alpha = linesLit }, contentPadding = PaddingValues(bottom = 24.dp)) {
                if (showingHistory && lines.isNotEmpty()) item(key = "h") {
                    Text(osEn("SENASTE SÖKNINGAR", "RECENT SEARCHES"), style = YtType.eyebrow(10.sp), modifier = Modifier.padding(start = 10.dp, top = 4.dp, bottom = 4.dp))
                }
                itemsIndexed(lines, key = { _, s -> (if (showingHistory) "h:" else "s:") + s }) { _, s ->
                    // (a past search held is taken out, the first press asking: one word looked up for a
                    // present stood there for good, or all of them went; function critic round 46)
                    var asks by remember { mutableStateOf(false) }
                    val holds = com.lumera.app.os.NeonOs.active && showingHistory
                    LaunchedEffect(asks) { if (asks) { delay(6_000); asks = false } }
                    SuggestionLine(
                        if (asks) "Remove \u201C$s\u201D?" else s, if (asks) Icons.Rounded.Clear else if (showingHistory) Icons.Rounded.History else Icons.Rounded.Search, if (asks) "" else query,
                        modifier = if (!holds) Modifier else Modifier.onFocusChanged { if (!it.hasFocus) asks = false }.holdForMenu { asks = true }
                    ) {
                        if (asks) {
                            settings.forgetSearch(s)
                            history = settings.searchHistory
                            model.toast("Removed from your searches")
                            focusKeyboard()
                        } else go(s)
                    }
                }
                // Neon Tokyo OS: what a phone can do here, told where the typing is slow (gap critic,
                // 25 Dec: the phone's keyboard and Cast were there and nobody would find them)
                // (what was watched once is looked for in the history alone, by its days; critic, 26 Dec, round 2)
                if (com.lumera.app.os.NeonOs.active && showingHistory && channel == null && !forMusic) item(key = "past") {
                    SuggestionLine("Find something you watched", Icons.Rounded.History, "") { model.push(com.lumera.app.youtube.YtScreen.ChannelSearch(com.lumera.app.youtube.OwnSearch.IN_HISTORY, "History")) }
                }
                // (and the words that found nothing there, or not the right thing, go on to all of YouTube)
                if (inPast && !showingHistory) item(key = "everywhere") {
                    SuggestionLine("Search all of YouTube", Icons.Rounded.Search, "") { model.searchEverywhere(query.trim()) }
                }
                if (com.lumera.app.os.NeonOs.active && showingHistory && channel == null && !guestNow) item(key = "phone") {
                    SuggestionLine("Send from your phone", Icons.Rounded.Smartphone, "") { model.push(com.lumera.app.youtube.YtScreen.LinkPhone) }
                }
                if (showingHistory && lines.isNotEmpty()) item(key = "clear") {
                    SuggestionLine(osEn("Rensa sökhistoriken", "Clear search history"), Icons.Rounded.Clear, "", muted = true) {
                        settings.searchHistory = emptyList(); history = emptyList(); focusKeyboard()
                    }
                }
            }
        }
        }
        Spacer(Modifier.width(if (com.lumera.app.os.NeonOs.active) 14.dp else 24.dp))
        // ── Right: the results, live ──
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .onFocusChanged { resultsFocused = it.hasFocus }
        ) {
            // Neon Tokyo OS: a channel's own search says whose it is, its picture and name over the
            // results (looks critic round 7: nothing but the hint told it from the whole of YouTube)
            if (com.lumera.app.os.NeonOs.active && channel != null) ChannelScope(channel, inPast)
            if (inPast) Row(
                Modifier.onFocusChanged { chipsHeld = it.hasFocus }.horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = RESULTS_IN, top = 3.dp, bottom = 13.dp, end = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.lumera.app.youtube.OwnSearch.Past.entries.forEach { k -> FilterChip(k.word, on = k == pastPick) { pastWide = false; pastPick = k } }
            }
            // Neon Tokyo OS: what kind of result, how new, how long, as YouTube's own filters
            if (com.lumera.app.os.NeonOs.active && query.isNotBlank() && channel == null) {
                val filter by model.searchFilter.collectAsState()
                val forMusic by model.searchMusic.collectAsState()
                Box(Modifier.onFocusChanged { chipsHeld = it.hasFocus }) {
                    SearchFilters(filter, music = forMusic) { f ->
                        model.searchFilter.value = f
                        android.util.Log.i("NeonYouTube", "search filter $f")
                        model.search(query)
                    }
                }
            }
            // (the words are a channel's own name: it stands first, its three newest under it. One searched
            // for a channel and met everybody's clips of it; critic, 26 Dec, round 3)
            var named by remember { mutableStateOf<Pair<YtVideo, List<YtVideo>>?>(null) }
            if (com.lumera.app.os.NeonOs.active && channel == null && !forMusic) {
                val filterNow by model.searchFilter.collectAsState()
                LaunchedEffect(results.rows, query, filterNow) {
                    // (what stands back until the new answer comes stands as it was)
                    if (results.old) return@LaunchedEffect
                    // (one letter of it wrong is still its name, where YouTube has it among its first ten)
                    val hits = results.rows.flatMap { it.items }
                    val channels = hits.filter { it.kind == YtVideo.Kind.Channel && it.channelId != null }
                    val near = hits.take(NEAR_HITS).count { it.kind == YtVideo.Kind.Channel && it.channelId != null }
                    val who = if (filterNow != 0) null else channels.getOrNull(com.lumera.app.youtube.OwnSearch.named(query, channels.map { it.title }, near))
                    if (who == null) { named = null; return@LaunchedEffect }
                    // (asked again where the last ask was cut off by the answer's next part)
                    // (their places are kept meanwhile: they pushed down what one was already looking at;
                    // critic round 72)
                    val before = named?.second?.firstOrNull()?.id
                    if (named?.first?.channelId != who.channelId) named = who to List(3) { YtVideo.bare("$COMING$it") }
                    else if (before != null && !before.startsWith(COMING)) return@LaunchedEffect
                    val new = com.lumera.app.youtube.YtEngine.channelUploads(who.channelId!!)?.items.orEmpty().filter { it.playable && !it.isUpcoming && it.id !in com.lumera.app.youtube.HomeRows.dropped }.take(3)
                    android.util.Log.i("NeonYouTube", "search: the channel ${who.title.take(30)} first, ${new.size} new from it")
                    // (fewer than three: the row is filled with what the answer has of it, so nothing under it
                    // moves up beneath the focus; three places or none, as they were)
                    val row = new + hits.filter { h -> h.playable && !h.isShorts && h.channelId == who.channelId && new.none { it.id == h.id } }.distinctBy { it.id }.take(3 - new.size)
                    named = who to (if (row.size == 3) row else emptyList())
                }
            }
            // (a channel's: the videos named by the words first, its Shorts in a row of their own under them)
            val (found, shorts) = remember(results, channel, pastFound, pastBusy, own.isEmpty(), query.isBlank()) { if (inPast) ((pastFound?.takeIf { query.isNotBlank() } ?: com.lumera.app.youtube.Feed()).copy(loading = pastBusy && (query.isNotBlank() || own.isEmpty()))) to null else if (channel == null || !com.lumera.app.os.NeonOs.active) results to null else com.lumera.app.youtube.HomeRows.inChannel(results, query) }
            Box(Modifier.weight(1f)) {
                SearchResults(
                    results = found,
                    query = query,
                    firstRequester = firstResult,
                    open = openResult,
                    onFocused = { model.focused.value = it },
                    onNeedMore = { model.more(feed, it) },
                    onRetry = if (com.lumera.app.os.NeonOs.active) ({ runSearch(query) }) else null,
                    own = if (inPast && query.isNotBlank()) emptyList() else own,
                    songs = if (channel == null) songs?.takeIf { it.first == query.trim() && (results.old || model.searchFilter.value == 0) }?.second else null,
                    shorts = if (channel != null) shorts else null,
                    asked = !com.lumera.app.os.NeonOs.active || (if (inPast) pastLooked && ownFor.isBlank() == query.isBlank() else if (channel != null) model.askedIn(channel.channelId, query) else model.searchedFor == query.trim()),
                    music = forMusic,
                    under = if (com.lumera.app.os.NeonOs.active && channel == null) filterWords(model.searchFilter.collectAsState().value, forMusic) else "",
                    past = if (inPast) (if (pastPick == com.lumera.app.youtube.OwnSearch.Past.All) "" else pastPick.word) else null,
                    pastSize = pastSize,
                    lead = named,
                    top = com.lumera.app.os.NeonOs.active && channel == null && !forMusic,
                    musicComing = forMusic && model.musicComing.collectAsState().value,
                    onUnfiltered = {
                        if (inPast) { model.searchEverywhere(query.trim()); return@SearchResults }
                        android.util.Log.i("NeonYouTube", "search: without filters")
                        model.searchFilter.value = 0
                        landOnResults = true
                        model.search(query)
                    }
                )
                // (Neon Tokyo OS: a search that failed for the network asks again when it returns)
                if (com.lumera.app.os.NeonOs.active) LaunchedEffect(query) {
                    model.networkBack.collect { if (feed.value.error != null && query.isNotBlank()) runSearch(query) }
                }
            }
        }
    }
    }
}

private val PANEL = 300.dp

/** Neon Tokyo OS: where the result in focus is read out: under the field and the keys. */
private val READING_AT = 326.dp

/** Neon Tokyo OS: how many days of the history stand under each other before a letter is typed. */
private const val PAST_DAYS = 30

/** Neon Tokyo OS: "Searching in" and the channel, its picture (or its initial on its colour) beside. */
@Composable
private fun ChannelScope(channel: com.lumera.app.youtube.YtScreen.ChannelSearch, past: Boolean = false) {
    val who = channel.title.trim()
    Row(Modifier.padding(start = RESULTS_IN, top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(
                    if (who.isEmpty() || past) Color.White.copy(alpha = 0.08f)
                    else androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(who), Color(0xFF0A1222), 0.45f)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (past) Icon(Icons.Rounded.History, null, tint = Yt.Text, modifier = Modifier.size(22.dp))
            else if (who.isNotEmpty()) Text(who.take(1).uppercase(), style = Yt.body(18.sp, Color.White, FontWeight.SemiBold))
            ChannelPictures.of(channel.channelId)?.let { AsyncImage(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.size(40.dp).clip(CircleShape)) }
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("SEARCHING IN", style = YtType.eyebrow(11.sp))
            CutText(who, style = YtType.headline(20.sp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

private typealias SO = com.liskovsoft.mediaserviceinterfaces.data.SearchOptions

/**
 * Neon Tokyo OS: the search filters, each one of SmartTube's search option bits (0: all). They
 * mix, one of each kind (what, when, how long, the order; Live and 4K both at once), as on
 * YouTube's own filter page: the function critic's round 11 could pick only one at a time.
 */
// (what one asks of an evening first, live, new, how long, before what kind of page it is: "Over 20
// min" was the eleventh, off the screen; critic of finding something to watch, 26 Dec)
private val FILTERS = listOf(
    "All" to 0,
    "Live" to SO.FEATURE_LIVE,
    "This week" to SO.UPLOAD_DATE_THIS_WEEK,
    "Under 4 min" to SO.DURATION_UNDER_4,
    "4\u201320 min" to SO.DURATION_BETWEEN_4_20,
    "Over 20 min" to SO.DURATION_OVER_20,
    "Channels" to SO.TYPE_CHANNEL,
    "Playlists" to SO.TYPE_PLAYLIST,
    "Newest first" to SO.SORT_BY_UPLOAD_DATE,
    "Most viewed" to SO.SORT_BY_VIEW_COUNT,
    "Today" to SO.UPLOAD_DATE_TODAY,
    "This month" to SO.UPLOAD_DATE_THIS_MONTH,
    "4K" to SO.FEATURE_4K,
    "Videos" to SO.TYPE_VIDEO
)

/** Neon Tokyo OS: the chosen filters by their chips' names, "Live \u00B7 This week"; blank with none. */
internal fun filterWords(chosen: Int, music: Boolean): String =
    if (chosen == 0) "" else if (music) MUSIC_FILTERS.firstOrNull { it.second == chosen }?.first.orEmpty()
    else FILTERS.filter { it.second != 0 && chosen > 0 && chosen and it.second == it.second }.joinToString(" \u00B7 ") { it.first }

/** The kinds of filter: within one kind a new choice takes the place of the old. */
private val FILTER_KINDS = listOf(
    SO.TYPE_VIDEO or SO.TYPE_CHANNEL or SO.TYPE_PLAYLIST or SO.TYPE_MOVIE,
    SO.UPLOAD_DATE_LAST_HOUR or SO.UPLOAD_DATE_TODAY or SO.UPLOAD_DATE_THIS_WEEK or SO.UPLOAD_DATE_THIS_MONTH or SO.UPLOAD_DATE_THIS_YEAR,
    SO.DURATION_UNDER_4 or SO.DURATION_BETWEEN_4_20 or SO.DURATION_OVER_20,
    SO.SORT_BY_RELEVANCE or SO.SORT_BY_UPLOAD_DATE or SO.SORT_BY_VIEW_COUNT or SO.SORT_BY_RATING
)

/** Neon Tokyo OS: [chosen] with the chip [bits] turned on (in place of its kind's other choice) or off again. */
internal fun mixFilter(chosen: Int, bits: Int): Int {
    if (bits == 0 || chosen < 0) return bits
    if (chosen and bits == bits) return chosen and bits.inv()
    val kind = FILTER_KINDS.firstOrNull { it and bits != 0 } ?: bits
    // (channels and playlists have no date, length, feature or order YouTube filters them by: such
    // a mix came back empty, read as "No results"; picking one clears the other, function critic
    // round 12)
    val lists = SO.TYPE_CHANNEL or SO.TYPE_PLAYLIST
    if (bits and lists != 0) return bits
    return ((chosen and lists.inv()) and kind.inv()) or bits
}

/**
 * Neon Tokyo OS: a music search's chips, YouTube Music's own kinds (numbers below 0, see
 * YtMusicApi.searchKind); the function critic's round 7 found YouTube's video filters over it.
 */
private val MUSIC_FILTERS = listOf("All" to 0, "Songs" to -1, "Albums" to -3, "Artists" to -4, "Playlists" to -5, "Videos" to -2)

/** Neon Tokyo OS, for CI: a filter's bits by its chip's name ("Live", "4K"...). */
// ("Live+Most viewed": chips mixed, as picked one after the other)
internal fun searchFilterNamed(name: String, music: Boolean = false): Int? {
    val chips = if (music) MUSIC_FILTERS else FILTERS
    val picked = name.split('+').mapNotNull { n -> chips.firstOrNull { it.first.equals(n.trim(), true) }?.second }
    if (picked.isEmpty()) return null
    return if (music) picked.first() else picked.fold(0) { acc, bits -> mixFilter(acc, bits) }
}

/** A row of small chips over the results; the chosen one lit. */
@Composable
private fun SearchFilters(chosen: Int, music: Boolean = false, onPick: (Int) -> Unit) {
    val all = if (music) MUSIC_FILTERS else FILTERS
    val row = androidx.compose.foundation.lazy.rememberLazyListState()
    fun isOn(bits: Int, of: Int = chosen) = if (music || bits == 0) bits == of else of > 0 && of and bits == bits
    // (Neon Tokyo OS: those chosen stand first after All, once the focus has left the chips: one far
    // along the line stayed on unseen over the next search; critic, 26 Dec)
    var here by remember { mutableStateOf(false) }
    var front by remember { mutableIntStateOf(chosen) }
    LaunchedEffect(chosen, here) { if (!here && front != chosen) { front = chosen; row.scrollToItem(0) } }
    val chips = remember(all, front) { if (!com.lumera.app.os.NeonOs.active) all else all.filter { it.second == 0 } + all.filter { it.second != 0 && isOn(it.second, front) } + all.filter { it.second != 0 && !isOn(it.second, front) } }
    androidx.compose.foundation.lazy.LazyRow(
        state = row,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // (Neon Tokyo OS: the chips run out under a soft fade at the right, not a hard cut: looks
        // critic round 6; room at the end so the last chip comes out of it)
        contentPadding = PaddingValues(start = if (com.lumera.app.os.NeonOs.active) RESULTS_IN else 6.dp, end = if (com.lumera.app.os.NeonOs.active) 56.dp + SEARCH_END else 6.dp),
        modifier = Modifier
            // (Neon Tokyo OS: the chips run on to the screen's very edge, past the page's own end
            // line, and fade there: they stopped in a hard cut 50 dp short of it; whole-OS critic round 53)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.layout { m, c ->
                val extra = SEARCH_END.roundToPx()
                val p = m.measure(c.copy(minWidth = c.maxWidth + extra, maxWidth = c.maxWidth + extra))
                layout(c.maxWidth, p.height) { p.place(0, 0) }
            } else Modifier.fillMaxWidth())
            // (Neon Tokyo OS: centred on the query field's line beside them: looks critic round 18
            // found the chips 8 px above it, m-107)
            .padding(top = if (com.lumera.app.os.NeonOs.active) 9.dp else 4.dp, bottom = if (com.lumera.app.os.NeonOs.active) 8.dp else 10.dp)
            .osTrailingFade(64.dp, clear = 4.dp) { row.canScrollForward }
            .onFocusChanged { here = it.hasFocus }
    ) {
        items(chips.size, key = { i -> (if (music) "m" else "y") + chips[i].first }) { i ->
            val (label, bits) = chips[i]
            // (YouTube's filters mix; YouTube Music's kinds are one at a time)
            val on = isOn(bits)
            FilterChip(label, on = on) { onPick(if (music) bits else mixFilter(chosen, bits)) }
        }
    }
}

@Composable
private fun FilterChip(label: String, on: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "filter")
    Text(
        label,
        style = Yt.body(if (com.lumera.app.os.NeonOs.active) 14.sp else 13.sp, if (focused) Yt.Night else if (on) Yt.Text else Yt.Muted, if (on && com.lumera.app.os.NeonOs.active) FontWeight.Bold else if (on) FontWeight.SemiBold else FontWeight.Medium),
        modifier = Modifier
            // (Neon Tokyo OS: the chosen one's dot under it, as every chosen chip has, the channel's
            // sorts and the moods: looks critic round 18 found it here alone without, m-107)
            .then(if (on && com.lumera.app.os.NeonOs.active) Modifier.drawBehind {
                drawCircle(Color.White, 2.5.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width / 2f, size.height + 7.dp.toPx()), alpha = 1f - 0.4f * f)
            } else Modifier)
            .graphicsLayer { val k = 1f + 0.05f * f; scaleX = k; scaleY = k }
            .clip(RoundedCornerShape(18.dp))
            // (Neon Tokyo OS: the chosen one lit red as the channel's sort chips are, so it never reads
            // as a dimmer focus: whole-OS critic round 55 read "All" mid-grey beside the focused
            // near-white "Live" as two kinds of chosen, m-103/104)
            // (Neon Tokyo OS: chosen as the channel's sort chips and every lit chip are, a dark plate
            // with a white rim: a tinted fill read as grey; looks critic round 15)
            // (and then as a button that is on: a light plate under bold words, the bright rim left
            // to the focus; looks critic round 17 read the rimmed chosen chip as focused, m-107)
            .background(if (focused) Yt.GlowCore else if (on) (if (com.lumera.app.os.NeonOs.active) Color(0x4DFFFFFF) else Color.White.copy(alpha = 0.2f)) else Color.White.copy(alpha = 0.07f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.height(FILTER_H).padding(horizontal = 14.dp).wrapContentHeight(Alignment.CenterVertically) else Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
    )
}
private const val KEY_COUNT = 32 + 6

/** Neon Tokyo OS: the id a card's kept place has until its video comes. */
private const val COMING = "coming:"

/** Neon Tokyo OS: the search page's own end line, off the screen's right edge. */
private val SEARCH_END = 45.dp
/** Neon Tokyo OS: how far in the results stand, on both sides, for the ring round the card in focus. */
private val RESULTS_IN = 16.dp

/** What you typed, YouTube's red caret after it; becomes a real text field for the system keyboard. */
@Composable
private fun QueryBox(
    query: String,
    editing: Boolean,
    loading: Boolean,
    field: FocusRequester,
    hint: String = osEn("Sök på YouTube", "Search YouTube"),
    onEdit: (String) -> Unit,
    onImeSearch: () -> Unit,
    onFieldFocus: (Boolean) -> Unit
) {
    val lit by animateFloatAsState(if (editing) 1f else 0f, tween(200), label = "box")
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(Color.White.copy(alpha = 0.07f + 0.05f * lit))
            .border(1.dp, Color.White.copy(alpha = 0.14f + 0.6f * lit), RoundedCornerShape(25.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = Yt.Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (editing) {
                BasicTextField(
                    value = query,
                    onValueChange = onEdit,
                    singleLine = true,
                    textStyle = Yt.body(18.sp, Yt.Text, FontWeight.Medium),
                    cursorBrush = SolidColor(Yt.Glow),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onImeSearch() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { onFieldFocus(it.isFocused) }
                )
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                // a still caret (nothing in the tabs may redraw the screen forever): after the
                // words, or before the grey hint while nothing is typed
                val caret = @Composable { Box(Modifier.padding(horizontal = 1.dp).width(2.dp).height(22.dp).background(Yt.Glow)) }
                if (query.isEmpty()) {
                    caret()
                    CutText(hint, style = Yt.body(18.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (com.lumera.app.os.NeonOs.active) {
                    // (Neon Tokyo OS: a query longer than the box shows its end, the words being
                    // typed, by the caret, its start passing out at the left: function critic
                    // round 32 found the typed end hidden behind "…")
                    val run = androidx.compose.foundation.rememberScrollState()
                    LaunchedEffect(query, run.maxValue) { run.scrollTo(run.maxValue) }
                    Text(
                        query, style = Yt.body(18.sp, Yt.Text, FontWeight.Medium), maxLines = 1, softWrap = false,
                        modifier = Modifier.weight(1f, fill = false).horizontalScroll(run, enabled = false)
                    )
                    caret()
                } else {
                    Text(
                        query, style = Yt.body(18.sp, Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    caret()
                }
            }
        }
        // (Neon Tokyo OS: what is dimmed or still a shape under it says it)
        if (loading && !com.lumera.app.os.NeonOs.active) NeonSpinner(Modifier.padding(start = 8.dp), size = 20.dp)
    }
}

/**
 * The remote's keyboard: letters with å, ä and ö (or digits and signs), then space, delete, clear,
 * the signs, the voice and the system keyboard. Each key glows as the buttons do.
 */
@Composable
private fun SearchKeyboard(
    symbols: Boolean,
    requesters: List<FocusRequester>,
    onFocusKey: (Int) -> Unit,
    onChar: (String) -> Unit,
    onSpace: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onSymbols: () -> Unit,
    onVoice: (() -> Unit)?,
    onSystemKeyboard: () -> Unit
) {
    // (Neon Tokyo OS: six to a line, as every search in the OS has them: SK3's critic round 61)
    if (com.lumera.app.os.NeonOs.active) {
        KeysOfSix(symbols, requesters, onFocusKey, onChar) {
            KbKey(if (symbols) "ABC" else "&123", requesters[32], { onFocusKey(32) }, small = true, tall = SIX_TALL, onClick = onSymbols)
            KbKey(null, requesters[33], { onFocusKey(33) }, icon = Icons.Rounded.SpaceBar, label = "Space", weight = 2f, tall = SIX_TALL, onClick = onSpace)
            KbKey(null, requesters[34], { onFocusKey(34) }, icon = Icons.AutoMirrored.Rounded.Backspace, label = "Delete", tall = SIX_TALL, onClick = onBackspace)
            KbKey(null, requesters[35], { onFocusKey(35) }, icon = Icons.Rounded.Clear, label = "Clear", tall = SIX_TALL, onClick = onClear)
            // (the box's own keyboard is behind the signs, the voice in front)
            if (onVoice != null && !symbols) KbKey(null, requesters[36], { onFocusKey(36) }, icon = Icons.Rounded.Mic, label = "Voice search", tall = SIX_TALL, onClick = onVoice)
            else KbKey(null, requesters[37], { onFocusKey(37) }, icon = Icons.Rounded.Keyboard, label = "Keyboard", tall = SIX_TALL, onClick = onSystemKeyboard)
        }
        return
    }
    val keys = if (symbols) SYMBOLS else LETTERS
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        keys.chunked(8).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEachIndexed { c, k ->
                    val i = r * 8 + c
                    KbKey(k, requesters[i], { onFocusKey(i) }) { onChar(k) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            KbKey(if (symbols) "ABC" else "&123", requesters[32], { onFocusKey(32) }, weight = 1.4f, small = true, onClick = onSymbols)
            KbKey(null, requesters[33], { onFocusKey(33) }, icon = Icons.Rounded.SpaceBar, label = osEn("Mellanslag", "Space"), weight = 2.2f, onClick = onSpace)
            KbKey(null, requesters[34], { onFocusKey(34) }, icon = Icons.AutoMirrored.Rounded.Backspace, label = osEn("Radera", "Delete"), weight = 1.2f, onClick = onBackspace)
            KbKey(null, requesters[35], { onFocusKey(35) }, icon = Icons.Rounded.Clear, label = osEn("Rensa", "Clear"), weight = 1.2f, onClick = onClear)
            if (onVoice != null) KbKey(null, requesters[36], { onFocusKey(36) }, icon = Icons.Rounded.Mic, label = osEn("Röstsökning", "Voice search"), weight = 1.2f, onClick = onVoice)
            KbKey(null, requesters[37], { onFocusKey(37) }, icon = Icons.Rounded.Keyboard, label = osEn("Tangentbord", "Keyboard"), weight = 1.2f, onClick = onSystemKeyboard)
        }
    }
}

/** Neon Tokyo OS: the letters, or the signs, six to a line, and the [last] line under them on the same six columns. */
@Composable
private fun KeysOfSix(signs: Boolean, requesters: List<FocusRequester>, onFocusKey: (Int) -> Unit, onChar: (String) -> Unit, last: @Composable RowScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        (if (signs) SYMBOLS_OF_SIX else LETTERS_OF_SIX).chunked(6).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEachIndexed { c, k ->
                    val i = r * 6 + c
                    KbKey(k, requesters[i], { onFocusKey(i) }, tall = SIX_TALL) { onChar(k) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), content = last)
    }
}
private val SIX_TALL = 37.dp
/** Between a card's facts: the first gives way to a new line, whose it is over what is known of it. */
private const val FACT_DOT = "  \u00B7  "

internal val LETTERS_OF_SIX = listOf(
    "a", "b", "c", "d", "e", "f",
    "g", "h", "i", "j", "k", "l",
    "m", "n", "o", "p", "q", "r",
    "s", "t", "u", "v", "w", "x",
    "y", "z", "å", "ä", "ö", "-"
)
internal val SYMBOLS_OF_SIX = listOf(
    "1", "2", "3", "4", "5", "6",
    "7", "8", "9", "0", ".", ",",
    "?", "!", "'", "&", ":", "/",
    "(", ")", "#", "@", "+", "\"",
    "é", "ü", "ø", "æ", "%", "*"
)

internal val LETTERS = listOf(
    "a", "b", "c", "d", "e", "f", "g", "h",
    "i", "j", "k", "l", "m", "n", "o", "p",
    "q", "r", "s", "t", "u", "v", "w", "x",
    "y", "z", "å", "ä", "ö", "-", "'", "&"
)
internal val SYMBOLS = listOf(
    "1", "2", "3", "4", "5", "6", "7", "8",
    "9", "0", ".", ",", "?", "!", ":", "/",
    "(", ")", "#", "@", "+", "\"", "*", "%",
    "é", "ü", "ø", "æ", "ñ", "ç", "ß", "$"
)

@Composable
internal fun RowScope.KbKey(
    text: String?,
    requester: FocusRequester,
    onFocus: () -> Unit,
    icon: ImageVector? = null,
    label: String? = null,
    weight: Float = 1f,
    small: Boolean = false,
    /** Neon Tokyo OS: a key that is on (the capital letter's) */
    lit: Boolean = false,
    /** Neon Tokyo OS: where the arrows stop (focusProperties) */
    edge: Modifier = Modifier,
    tall: androidx.compose.ui.unit.Dp = 33.dp,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "key")
    Box(
        Modifier
            .weight(weight)
            .height(tall)
            .graphicsLayer { val s = 1f + 0.10f * f; scaleX = s; scaleY = s }
            // white-hot in focus with the red halo, like the player's buttons
            .drawBehind {
                val r = CornerRadius(8.dp.toPx())
                if (f > 0.01f) drawRoundRect(Yt.Glow, topLeft = androidx.compose.ui.geometry.Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                    cornerRadius = CornerRadius(11.dp.toPx()), alpha = 0.30f * f)
                drawRoundRect(lerp(Color.White.copy(alpha = if (lit) 0.26f else 0.08f), Yt.GlowCore, f), cornerRadius = r)
            }
            .then(edge)
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val tint = lerp(Yt.Text, Yt.Night, f)
        if (icon != null) Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp))
        else Text(text.orEmpty(), style = Yt.body(if (small) 12.sp else 16.sp, tint, FontWeight.Medium))
    }
}

/** One suggestion or past search; the letters you typed stay grey, the rest of the words bright. */
@Composable
private fun SuggestionLine(text: String, icon: ImageVector, typed: String, muted: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "sug")
    Row(
        Modifier
            .fillMaxWidth()
            .height(34.dp)
            .drawBehind { if (f > 0.01f) drawRoundRect(Yt.GlowCore, cornerRadius = CornerRadius(17.dp.toPx()), alpha = f) }
            .then(modifier)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val ink = lerp(if (muted) Yt.Muted else Yt.Text, Yt.Night, f)
        Icon(icon, null, tint = lerp(Yt.Muted, Yt.Night, f), modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        val start = typed.trim()
        // (Neon Tokyo OS: the words typed grey wherever they begin a word in the line, not only at
        // its front, and no gap left before a colon or comma: looks critic round 23 read a word, a
        // gap and a colon, and grey on two rows of six, m-106)
        val os = com.lumera.app.os.NeonOs.active
        val shown = if (os) fullWidthGaps(text.replace(GAP_BEFORE_MARK, "$1")) else text
        val at = when {
            start.isEmpty() -> -1
            // (a line that is just what was typed reads whole and white: all grey it looked
            // turned off; looks critic round 24, m-107)
            os && shown.trim().equals(start, ignoreCase = true) -> -1
            shown.startsWith(start, ignoreCase = true) -> 0
            os -> Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(start), RegexOption.IGNORE_CASE).find(shown)?.range?.first ?: -1
            else -> -1
        }
        // (a suggestion too long for its line ends on its last whole word, no space before the dots:
        // looks critic round 31, m-107)
        var cut by remember(shown) { mutableStateOf<String?>(null) }
        // (focused, a line cut short runs on slowly to show the rest, as a focused song's name does
        // in the Control Center: looks critic round 32 could not read the end of a long one, m-107)
        // (also a line no word end could cut, a long Japanese one: function critic round 33)
        var long by remember(shown) { mutableStateOf(false) }
        val runs = os && focused && (cut != null || long)
        val body = if (runs) shown else cut ?: shown
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                val bold = androidx.compose.ui.text.SpanStyle(fontWeight = if (at >= 0) FontWeight.Bold else FontWeight.Medium)
                val a0 = at.coerceAtMost(body.length)
                val a1 = (at + start.length).coerceAtMost(body.length)
                if (at > 0) { pushStyle(bold); append(body.substring(0, a0)); pop() }
                if (at >= 0) {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = lerp(Yt.Muted, Yt.Night.copy(alpha = 0.6f), f)))
                    append(body.substring(a0, a1)); pop()
                }
                pushStyle(bold)
                append(body.substring(if (at >= 0) a1 else 0)); pop()
            },
            // (a line opening with a full-width bracket set flush with the others: looks critic round 26, m-106)
            style = Yt.body(15.sp, ink).let { if (os && opensFullWidth(shown)) it.copy(fontFeatureSettings = "halt") else it }, maxLines = 1,
            overflow = if (runs) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = if (runs) Modifier.suggestionRuns() else Modifier,
            onTextLayout = { r ->
                if (os && cut == null && r.lineCount > 0 && r.isLineEllipsized(0)) { long = true; cutAtWord(shown, 0, r.getLineEnd(0, visibleEnd = true))?.let { cut = it } }
            }
        )
    }
}

private val GAP_BEFORE_MARK = Regex("\\s+([:;,!?])")

/** A number and what it counts, which a line never parts: "1 h" stood over "5 min". */
private val WHOLE = Regex("(?<=\\d) (?=(?:h|min|views|view)\\b)|(?<=\\d h) (?=\\d)")

/** A focused suggestion's whole line running on slowly, from a pause, with a gap before it comes round. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.suggestionRuns(): Modifier = basicMarquee(
    // (a pause each time round, the line's start read at rest: looks critic round 33)
    iterations = Int.MAX_VALUE, initialDelayMillis = 1200, repeatDelayMillis = 1500,
    spacing = androidx.compose.foundation.MarqueeSpacing(48.dp)
)

/** A result: a video or playlist card in the grid, or a channel across the whole width. */
private sealed interface Hit {
    val video: YtVideo
    val row: YtRow
    data class Card(override val video: YtVideo, override val row: YtRow) : Hit
    data class Channel(override val video: YtVideo, override val row: YtRow) : Hit
    /** Neon Tokyo OS: the likeliest answer, one wide plate over the rest ([TopHit]). */
    data class Top(override val video: YtVideo, override val row: YtRow) : Hit
    /** Neon Tokyo OS: the show most of the answer is episodes of, across the grid: [com.lumera.app.youtube.YtShows.among]. */
    data class Series(override val video: YtVideo, override val row: YtRow, val show: com.lumera.app.youtube.YtShows.Show) : Hit
    /** Across the whole grid. */
    val wide: Boolean get() = this !is Card
}

/** How a search's hits stood the last time they were laid, and for what. */
private class HitsWas(val of: List<Any?>, val at: Map<String, Int>)

/** All of YouTube's result shelves as one grid, as its TV app shows them; Shorts kept to a few. */
private fun hits(rows: List<YtRow>, noShorts: Boolean = false): List<Hit> {
    val seen = HashSet<String>()
    var shorts = 0
    val out = ArrayList<Hit>()
    rows.forEach { row ->
        row.items.forEach { v ->
            // (Neon Tokyo OS: a Short in its own row under the first lines)
            if (noShorts && v.isShorts) return@forEach
            // (a song YouTube Music found and the same video among YouTube's hits: once)
            if (!seen.add(if (v.playable) "play:${v.id}" else v.key)) return@forEach
            if (v.isShorts && ++shorts > 6) return@forEach
            out += if (v.kind == YtVideo.Kind.Channel) Hit.Channel(v, row) else Hit.Card(v, row)
        }
    }
    return out
}

/**
 * The Shorts of a search's answer as a row of their own (null: too few of them among its first hits to
 * be one). They stood tall and dark in cards cut for films, six among the first twenty (critic of
 * finding something to watch, 27 Dec). The first answer says whether there is a row, so a later page
 * never takes one out from under the focus.
 */
internal fun shortsFound(rows: List<YtRow>): YtRow? {
    val all = rows.flatMap { it.items }
    if (all.take(FIRST_HITS).count { it.isShorts } < 3) return null
    return YtRow("Shorts", all.filter { it.isShorts && it.playable }.distinctBy { it.id }.take(30), null, 0).takeIf { it.items.size >= 3 }
}

/** Where in [spans] (how many of a line's three places each hit takes; 3: a line of its own) [lines] whole lines end. */
internal fun afterLines(spans: List<Int>, lines: Int): Int {
    var cells = 0
    var at = 0
    while (at < spans.size && (cells < 3 * lines || cells % 3 != 0)) { cells += if (spans[at] == 3) 3 - cells % 3 else 1; at++ }
    return at
}

/**
 * YouTube's answer with what the words name first: a channel by its own name with its newest right
 * under it ([lead]), or the very episode asked for ("harbour days part 7"), which lay among the
 * others of its show (critic, 26 Dec, round 3). A [show] that is what was named stands as one card over
 * its episodes, under the one that was asked for by its number.
 */
private fun ordered(all: List<Hit>, query: String, lead: Pair<YtVideo, List<YtVideo>>?, show: com.lumera.app.youtube.YtShows.Show?): List<Hit> {
    val series = show?.let { s -> com.lumera.app.youtube.YtShows.card(s).let { c -> Hit.Series(c, YtRow(s.name, listOf(c), null, 0), s) } }
    if (lead != null) {
        val (who, new) = lead
        val row = all.firstOrNull { it.video.key == who.key }?.row ?: return all
        val ids = new.mapTo(HashSet()) { it.id }
        val own = YtRow(who.title, new, null, 0)
        return listOf(Hit.Channel(who, row)) + new.map { Hit.Card(it, own) } + listOfNotNull(series) + all.filter { it.video.key != who.key && it.video.id !in ids }
    }
    val asked = episodeAsked(query) ?: return listOfNotNull(series) + all
    // (among the first of them only: one from a later part would come in over what is being read)
    val (named, others) = all.take(FIRST_HITS).partition { h -> h is Hit.Card && h.video.kind == YtVideo.Kind.Video && isEpisode(h.video.title, asked) }
    return if (named.isEmpty()) listOfNotNull(series) + all else named + listOfNotNull(series) + others + all.drop(FIRST_HITS)
}

/** Among how many of the first hits a channel by nearly the name asked for is that one. */
private const val NEAR_HITS = 10

/** How many of YouTube's hits its first answer holds. */
private const val FIRST_HITS = 20

/** The episode [query] asks for by its number, null: none, or a number alone. */
internal fun episodeAsked(query: String): com.lumera.app.youtube.YtSeries.Episode? {
    val q = query.trim()
    val e = com.lumera.app.youtube.YtSeries.of(q) ?: return null
    if (e.show.length >= 3) return e
    // (said the other way round, "part 7 of harbour days", "avsnitt 7 av ...")
    val (number, show) = NUMBER_FIRST.find(q)?.destructured ?: return null
    return com.lumera.app.youtube.YtSeries.of("$show $number")?.takeIf { it.show.length >= 3 }
}
private val NUMBER_FIRST = Regex("^(\\D{1,12}?\\s?\\d{1,4}(?:\\D{1,12}?\\d{1,4})?)\\s+(?:(?:of|av|from|fr\u00E5n|i|in|ur)\\s+)?(\\D.{2,})$", RegexOption.IGNORE_CASE)

/** Whether [title] is the episode [asked] for: its number, its season when one was said, and its show's name. */
internal fun isEpisode(title: String, asked: com.lumera.app.youtube.YtSeries.Episode): Boolean {
    val e = com.lumera.app.youtube.YtSeries.of(title) ?: return false
    if (e.number != asked.number || (asked.season > 0 && e.season != asked.season)) return false
    return com.lumera.app.youtube.OwnSearch.plain(asked.show) in com.lumera.app.youtube.OwnSearch.plain(title).replace(" ", "")
}

/**
 * YouTube Music's answer as its own shelves, albums right after what the words name: poured into one
 * grid, a record searched for by its name lay far under twenty songs (critic of an evening with
 * music, round 3). Where a song is what was named, the songs come first.
 */
internal fun musicShelves(rows: List<YtRow>): List<YtRow> {
    // (YouTube's own hits after them, those not there already, in rows that go on growing)
    val (theirs, own) = rows.partition { it.raw != null }
    val shown = own.flatMapTo(HashSet()) { r -> r.items.map { it.id } }
    val others = theirs.map { r -> r.copy(title = r.title.ifBlank { "On YouTube" }, items = r.items.filter { !it.isShorts && it.id !in shown }) }
    val top = own.firstOrNull { it.title == "Top result" }
    val song = top?.items?.firstOrNull()?.kind == YtVideo.Kind.Music
    return own.sortedBy { r ->
        when {
            r === top -> 0
            r.title == "Songs" -> if (song) 1 else 4
            r.title == "Albums" -> 2
            r.title == "Artists" -> 3
            else -> 5
        }
    }.plus(others).filter { it.items.isNotEmpty() }
}

@Composable
private fun SearchResults(
    results: com.lumera.app.youtube.Feed,
    query: String,
    firstRequester: FocusRequester,
    open: OpenCard,
    onFocused: (YtVideo) -> Unit,
    onNeedMore: (YtRow) -> Unit,
    onRetry: (() -> Unit)? = null,
    /** Neon Tokyo OS: what this TV remembers: before anything is typed, or what the words find of it */
    own: List<YtRow> = emptyList(),
    /** Neon Tokyo OS: the songs the words name, a row among the videos */
    songs: YtRow? = null,
    /** Neon Tokyo OS: a channel's Shorts for the words, a row under its videos */
    shorts: YtRow? = null,
    /** Neon Tokyo OS: whether these words have been searched for, so nothing found means nothing there */
    asked: Boolean = true,
    /** Neon Tokyo OS: YouTube Music is what is searched. */
    music: Boolean = false,
    /** Neon Tokyo OS: the filters chosen, by name: with nothing found it is they that found nothing */
    under: String = "",
    /** Neon Tokyo OS: the same words searched for without them */
    onUnfiltered: () -> Unit = {},
    /** Neon Tokyo OS: it is the history that is looked through, narrowed to this ("": all of it); null: it isn't */
    past: String? = null,
    /** Neon Tokyo OS: ... and how many it holds */
    pastSize: Int = 0,
    /** Neon Tokyo OS: the channel whose name the words are, and its newest: first in the answer */
    lead: Pair<YtVideo, List<YtVideo>>? = null,
    /** Neon Tokyo OS: the first find stands wide over the rest */
    top: Boolean = false,
    /** Neon Tokyo OS: YouTube Music's own answer is still on its way, over what stands here */
    musicComing: Boolean = false
) {
    // (never "No results on YouTube" for "Live" of today: the filters are what is in the way)
    val filtered = under.isNotEmpty() && !results.unanswered
    val shorts = shorts ?: remember(results.rows, music, past) { if (com.lumera.app.os.NeonOs.active && !music && past == null) shortsFound(results.rows) else null }
    val show = remember(results.rows, query, music, past) {
        if (!com.lumera.app.os.NeonOs.active || music || past != null) null
        else com.lumera.app.youtube.YtShows.among(results.rows.flatMap { it.items }.take(FIRST_HITS), query)?.also { s ->
            com.lumera.app.youtube.YtShows.offered[s.id] = s
            android.util.Log.i("NeonYouTube", "search: a show, \"${s.name.take(30)}\", ${s.known.size} episodes of it in the answer")
        }
    }
    // (the likeliest of them stands wide over the rest, as the music's does; not under a filter, where one
    // looks through a list, nor in a channel's own search)
    val topped = remember(results.rows) { top && under.isEmpty() }
    val hitsRaw = remember(results.rows, lead, query, shorts, show, topped) {
        hits(results.rows, shorts != null).let { if (com.lumera.app.os.NeonOs.active && past == null) ordered(it, query, lead, show) else it }
            .let { l -> val f = l.firstOrNull(); if (topped && f is Hit.Card && f.video.kind == YtVideo.Kind.Video && f.video.playable && !f.video.isShorts && l.size > 3) listOf(Hit.Top(f.video, f.row)) + l.drop(1) else l }
    }
    // (a later part of the answer goes on after what stands there: each of YouTube's rows grew by its own end,
    // and the cards under the focus moved a line down; critic round 75)
    val hitsWas = remember { arrayOfNulls<HitsWas>(1) }
    val hits = remember(hitsRaw) {
        if (!com.lumera.app.os.NeonOs.active) return@remember hitsRaw
        val of = listOf(query, lead, show?.id, topped, shorts != null)
        val was = hitsWas[0]?.takeIf { it.of == of && it.at.size < hitsRaw.size }
        val keys = hitsRaw.mapTo(HashSet()) { it.video.key }
        (if (was != null && was.at.keys.all { it in keys }) hitsRaw.sortedBy { was.at[it.video.key] ?: Int.MAX_VALUE } else hitsRaw)
            .also { l -> hitsWas[0] = HitsWas(of, l.withIndex().associate { (i, h) -> h.video.key to i }) }
    }
    // (each its own key wherever it stands: the channel's newest come in over what is in focus)
    val hitKeys = remember(hits) {
        if (com.lumera.app.os.NeonOs.active) countedKeys(hits.map { it.video.key }) else hits.mapIndexed { i, h -> "${h.video.key}#$i" }
    }
    val grid = rememberLazyGridState()
    // (one not wanted, from its menu: the next in its place has the focus, as in every row; critic round 76)
    val hitHeir = remember { Heir() }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(hitKeys) { hitHeir.handOver(hitKeys) }
    val shelves = androidx.compose.foundation.lazy.rememberLazyListState()
    val days = rememberLazyGridState()
    // (the next part of the answer asked for three lines before the end, and again by itself when it didn't come)
    val rowsNow by androidx.compose.runtime.rememberUpdatedState(results.rows)
    val needNow by androidx.compose.runtime.rememberUpdatedState(onNeedMore)
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(grid, query, under, past) {
        var tries = 0
        while (true) {
            androidx.compose.runtime.snapshotFlow { grid.layoutInfo.let { l -> l.totalItemsCount > 0 && (l.visibleItemsInfo.lastOrNull()?.index ?: -1) >= l.totalItemsCount - 12 } && rowsNow.any { it.canGrow } }.first { it }
            // (the next that can grow after a miss: one that fails held all the others back; critic round 76)
            val grow = rowsNow.filter { it.canGrow }.let { l -> l.getOrNull(tries % l.size.coerceAtLeast(1)) } ?: continue
            val had = rowsNow.sumOf { it.items.size }
            needNow(grow)
            val came = kotlinx.coroutines.withTimeoutOrNull((4_000L * (tries + 1)).coerceAtMost(60_000L)) {
                kotlinx.coroutines.flow.merge(androidx.compose.runtime.snapshotFlow { rowsNow.sumOf { it.items.size } != had || rowsNow.none { it.canGrow } }.filter { it }, com.lumera.app.youtube.YtNet.back.map { true }).first()
            }
            tries = if (came == true) 0 else tries + 1
        }
    }
    // (YouTube Music's whole answer in its own shelves; under one of its chips it is one list, and a grid)
    // (from the first of it: the grid giving way to the shelves as the answer came threw the focus away)
    val inShelves = com.lumera.app.os.NeonOs.active && music && under.isEmpty() && past == null
    val ofMusic = remember(results.rows, inShelves) { if (inShelves) musicShelves(results.rows) else emptyList() }
    // (the first of the Top result large, the rest of it right under, with no name of their own)
    val best = ofMusic.firstOrNull()?.takeIf { it.title == "Top result" }
    val shelvesUnder = remember(ofMusic) { if (best == null) ofMusic else listOfNotNull(best.copy(title = underBest(best.items), items = best.items.drop(1)).takeIf { it.items.isNotEmpty() }) + ofMusic.drop(1) }
    val shelfKeys = remember(shelvesUnder) { com.lumera.app.youtube.HomeRows.keys(shelvesUnder) }
    LaunchedEffect(ofMusic) { if (ofMusic.isNotEmpty()) android.util.Log.i("NeonYouTube", "search shelves: ${ofMusic.joinToString { r -> "${r.title} ${r.items.size}" }}") }
    // (room for the whole ring round a card at the page's side: it was sliced; looks critic round 66, m-171)
    val inset = if (com.lumera.app.os.NeonOs.active) RESULTS_IN else 6.dp
    // One of this TV's rows, or the songs, across the grid and its own way to the side
    val shelf: @Composable (YtRow, Boolean, FocusRequester?) -> Unit = { row, square, first ->
        androidx.compose.runtime.CompositionLocalProvider(LocalYtGutter provides inset) {
            YtRowView(row, onOpen = { v, r -> open(v, r, v.kind == YtVideo.Kind.Music) }, onFocused = onFocused, onNeedMore = onNeedMore, square = square, firstRequester = first)
        }
    }
    fun allSongs(r: YtRow) = r.items.all { it.kind == YtVideo.Kind.Music }
    // New words, new answer: back to its top (a next page keeps the first hit, so it stays put)
    // (and to this TV's own finds, when they come over an answer already there)
    // (come back to, the answer is the same one: it stays where it stood)
    // (by YouTube's own first hit: a channel put before it, a moment after, threw one back to the top)
    var answer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val firstHit = if (com.lumera.app.os.NeonOs.active) results.rows.firstNotNullOfOrNull { it.items.firstOrNull() }?.key else hits.firstOrNull()?.video?.key
    LaunchedEffect(firstHit, if (query.isBlank()) null else own.firstOrNull()?.title) {
        val now = "$firstHit|${if (query.isBlank()) null else own.firstOrNull()?.title}"
        if (now == answer) return@LaunchedEffect
        answer = now
        if (grid.firstVisibleItemIndex > 0) grid.scrollToItem(0)
        if (shelves.firstVisibleItemIndex > 0) shelves.scrollToItem(0)
    }
    // (and what came in over the first hit is seen by whoever still stands at the top: the grid holds
    // on to the card it had there, and the new ones lay over the edge)
    val topHit = hitKeys.firstOrNull()
    val topWas = remember { arrayOfNulls<String>(1) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(topHit) {
        val was = topWas[0]
        topWas[0] = topHit
        if (was == null || topHit == null || was == topHit) return@LaunchedEffect
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        if (grid.firstVisibleItemIndex > 0 && grid.layoutInfo.visibleItemsInfo.firstOrNull()?.key == was) grid.scrollToItem(0)
    }
    // (and the music that came in over YouTube's own hits, for whoever isn't among them; critic round 74)
    val shelfTop = if (best != null) "top-result" else shelfKeys.firstOrNull()
    val shelfWas = remember { arrayOfNulls<Any>(1) }
    var amongShelves by remember { mutableStateOf(false) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(shelfTop) {
        val was = shelfWas[0]
        shelfWas[0] = shelfTop
        if (was == null || shelfTop == null || was == shelfTop || amongShelves) return@LaunchedEffect
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        if (shelves.firstVisibleItemIndex > 0) shelves.scrollToItem(0)
    }
    // (words typed and not asked for yet are waited for, not said to have found nothing)
    val waiting = results.loading || (!asked && (past != null || query.trim().length >= (if (com.lumera.app.os.NeonOs.active) 1 else 2)))
    val state = when {
        hits.isNotEmpty() || shorts != null || (own.isNotEmpty() && query.isNotBlank()) -> 0
        waiting -> 1
        query.isBlank() && own.isNotEmpty() -> 4
        past != null && asked -> 3
        query.isBlank() || !asked -> 2
        else -> 3
    }
    // Under this TV's own finds: the answer on its way, or none
    val rest: @Composable () -> Unit = {
        if (waiting && com.lumera.app.os.NeonOs.active) { if (inShelves) ShelvesComing(inset, wide = true) else HitsComing(square = music, lines = 2) }
        else if (waiting) Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { NeonSpinner() }
        // (this TV's own finds stay, YouTube's answer said under them: they came and went
        // again when YouTube failed or found nothing; function critic round 44)
        else if (asked) Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (filtered) "Nothing on YouTube under $under" else results.error ?: "YouTube found nothing more", style = Yt.body(16.sp, Yt.Muted))
            if (filtered) TextChip("Search without filters", lit = false, modifier = Modifier.padding(top = 14.dp)) { onUnfiltered() }
            else if (results.error != null && onRetry != null) TextChip("Try again", lit = false, modifier = Modifier.padding(top = 14.dp)) { onRetry() }
        }
    }
    val inOwn = remember { booleanArrayOf(false) }
    // (the last filter's cards, until this one's come)
    val standsBack = animateFloatAsState(if (results.old) 0.42f else 1f, tween(if (results.old) 120 else 200), label = "old")
    AnimatedContent(state, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) }, label = "results") { s ->
        when (s) {
            // (Neon Tokyo OS: the answer's own shape from the first letter, the wide one and three to a line)
            1 -> if (inShelves) ShelvesComing(inset, wide = true, modifier = Modifier.padding(top = 12.dp))
            else if (com.lumera.app.os.NeonOs.active) HitsComing(Modifier.padding(top = 20.dp, start = inset, end = inset), wide = top && under.isEmpty(), square = music && past == null, lines = 3)
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { NeonSpinner() }
            // (the history, nothing typed: its days under each other, three to a line. A row for each day
            // was one picture wide on most of them; critic, 26 Dec, round 3)
            4 -> if (past != null) {
                // (each card its own key, over all the days: one taken out hands the focus to the next)
                val cards = remember(own) { countedKeys(own.flatMap { d -> d.items.map { it.key } }) }
                val names = remember(own) { countedKeys(own.map { "day:${it.title}" }) }
                val from = remember(own) { own.runningFold(0) { n, d -> n + d.items.size } }
                val heir = remember { Heir() }
                LaunchedEffect(cards) { heir.handOver(cards) }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3), state = days, modifier = Modifier.fillMaxSize().onFocusChanged { heir.focus(it.hasFocus) }.ytFootFade { true },
                    contentPadding = PaddingValues(top = 20.dp, bottom = 150.dp, start = inset, end = inset),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    own.forEachIndexed { d, day ->
                        item(key = names[d], span = { GridItemSpan(maxLineSpan) }) {
                            Text(day.title, style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1, modifier = Modifier.padding(top = if (d == 0) 0.dp else 6.dp))
                        }
                        itemsIndexed(day.items, key = { i, _ -> cards[from[d] + i] }) { i, v ->
                            val at = from[d] + i
                            val m = if (at == 0) Modifier.focusRequester(firstRequester) else Modifier
                            androidx.compose.runtime.CompositionLocalProvider(LocalYtAccountRow provides day.takeIf { it.list != null }, LocalYtPlaceRow provides day.title) {
                                YtCard(v, onClick = { open(v, day, false) }, onFocused = { heir.held(cards[at], at); onFocused(v) }, modifier = if (at == heir.at) m.focusRequester(heir.spot) else m, fill = true)
                            }
                        }
                    }
                }
            }
            // (nothing typed yet: the latest watched and heard here, to find again without a word)
            else YtRowsPivot(at = if (com.lumera.app.os.NeonOs.active) 52.dp else 24.dp) {
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxSize().ytFootFade { true },
                    contentPadding = PaddingValues(top = 12.dp, bottom = 150.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(own.size, key = { own[it].title }) { i -> shelf(own[i], allSongs(own[i]), if (i == 0) firstRequester else null) }
                }
            }
            2 -> Column(Modifier.fillMaxSize().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.Search, null, tint = Yt.Faint, modifier = Modifier.size(56.dp))
                Text(osEn("Skriv med fjärrkontrollen, eller säg det", "Type with the remote, or say it"), style = Yt.body(18.sp, Yt.Text, FontWeight.Medium), modifier = Modifier.padding(top = 14.dp))
                Text(osEn("Videor, kanaler, låtar och spellistor visas här medan du skriver", "Videos, channels, songs and playlists show up here as you type"), style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 6.dp))
            }
            3 -> Column(Modifier.fillMaxSize().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                // (the history that holds nothing by those words: on to all of YouTube with them)
                if (past != null) {
                    Text(
                        if (query.isBlank() && past.isEmpty()) "Nothing watched yet" else if (query.isBlank()) "Nothing here under \u201C$past\u201D"
                        else if (pastSize > 1) "Not among the last $pastSize you watched" + (if (past.isEmpty()) "" else ", under \u201C$past\u201D") else "Nothing you\u2019ve watched by that name",
                        style = Yt.body(18.sp, Yt.Text, FontWeight.Medium)
                    )
                    if (query.isNotBlank()) TextChip("Search YouTube for \u201C${query.trim().let { if (it.length > 32) it.take(30).trimEnd() + "\u2026" else it }}\u201D", lit = true, modifier = Modifier.padding(top = 16.dp).focusRequester(firstRequester)) { onUnfiltered() }
                    return@Column
                }
                Text(if (filtered) "Nothing under $under" else results.error ?: osEn("Inga träffar", "No results"), style = Yt.body(18.sp, Yt.Text, FontWeight.Medium))
                if (filtered) TextChip("Search without filters", lit = true, modifier = Modifier.padding(top = 16.dp).focusRequester(firstRequester)) { onUnfiltered() }
                else if (com.lumera.app.os.NeonOs.active && results.error != null && onRetry != null) TextChip("Try again", lit = true, modifier = Modifier.padding(top = 16.dp).focusRequester(firstRequester)) { onRetry() }
                else if (results.error != null && onRetry != null) TextChip("Try again", lit = true, modifier = Modifier.padding(top = 16.dp)) { onRetry() }
                else Text(osEn("Prova andra ord, eller kolla stavningen", "Try other words, or check the spelling"), style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 6.dp))
            }
            else -> if (inShelves) YtRowsPivot(at = if (com.lumera.app.os.NeonOs.active) 52.dp else 24.dp) {
                val mine = if (query.isBlank()) emptyList() else own
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier.fillMaxSize().onFocusChanged { amongShelves = it.hasFocus }.graphicsLayer { alpha = standsBack.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }.ytFootFade { true }, state = shelves,
                    contentPadding = PaddingValues(top = 12.dp, bottom = 150.dp), verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(mine.size, key = { "own:${mine[it].title}" }) { i -> shelf(mine[i], allSongs(mine[i]), if (i == 0) firstRequester else null) }
                    if (ofMusic.isEmpty()) item(key = "wait") { rest() }
                    // (YouTube's hits are here first: where the music's own answer goes, its shape)
                    else if (musicComing && best == null) item(key = "music-coming") {
                        Column(Modifier.padding(horizontal = inset)) {
                            OsGhostLine(rememberOsBreath(), 96.dp, 13.dp, Modifier.padding(top = 4.dp, bottom = 13.dp))
                            HitsComing(wide = true, square = true, lines = 0)
                        }
                    }
                    if (best != null) item(key = "top-result") {
                        Column(Modifier.padding(horizontal = inset)) {
                            Text(best.title, style = YtType.rowTitle(16.sp).copy(color = Yt.Text), modifier = Modifier.padding(bottom = 10.dp))
                            val v = best.items.first()
                            YtTopResult(v, if (mine.isEmpty()) firstRequester else null, onOpen = { open(v, best, v.kind == YtVideo.Kind.Music) }, onFocused = { onFocused(v) })
                            // (another answer has its own: the last one's songs stood under it until read anew)
                            androidx.compose.runtime.key(v.id) { YtTopSongs(v, onOpen = { s, r -> open(s, r, true) }, onFocused = onFocused) }
                        }
                    }
                    items(shelvesUnder.size, key = { shelfKeys[it] }) { i ->
                        val r = shelvesUnder[i]
                        // (sleeves and faces stand square and round, music videos as the wide pictures they are)
                        shelf(r, r.items.count { it.kind == YtVideo.Kind.Channel || it.thumb?.contains("googleusercontent.com") == true } * 2 >= r.items.size, if (i == 0 && best == null && mine.isEmpty()) firstRequester else null)
                    }
                }
            } else YtRowsPivot(at = 24.dp, named = if (com.lumera.app.os.NeonOs.active) ({ inOwn[0] }) else null) {
                // (Neon Tokyo OS: an answer of albums, playlists or songs alone, each with its square
                // sleeve, stands as square sleeves four to a line, as YouTube Music lays them: looks
                // critic round 11 found sleeves in wide cards on a wash)
                val sleeves = com.lumera.app.os.NeonOs.active && hits.size >= 2 && hits.all { h ->
                    h is Hit.Card && h.video.kind != YtVideo.Kind.Video && h.video.thumb?.contains("googleusercontent.com") == true
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (sleeves) 4 else 3),
                    state = grid,
                    // (always: its room under the last row keeps the end clear of the fade, and run 643's
                    // channel and music answers showed none; looks critic round 24, m-106/m-109)
                    modifier = if (com.lumera.app.os.NeonOs.active) Modifier.graphicsLayer { alpha = standsBack.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }.onFocusChanged { hitHeir.focus(it.hasFocus) }.ytFootFade { true } else Modifier,
                    // room under the last row for the mini player
                    contentPadding = PaddingValues(top = if (com.lumera.app.os.NeonOs.active) 20.dp else 8.dp, bottom = 150.dp, start = inset, end = inset),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // (Neon Tokyo OS: found among what was watched and heard here, first)
                    val mine = if (query.isBlank()) emptyList() else own
                    mine.forEachIndexed { n, r -> item(key = "own:${r.title}", span = { GridItemSpan(maxLineSpan) }) {
                        // (its cards as wide as the answer's under it, on the same columns: looks critic round 45, m-144)
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val cell = (maxWidth - 32.dp) / 3
                            androidx.compose.runtime.CompositionLocalProvider(LocalYtCardWidth provides cell.takeIf { com.lumera.app.os.NeonOs.active }) {
                                Box(Modifier.outOfGrid(inset).onFocusChanged { inOwn[0] = it.hasFocus }) { shelf(r, allSongs(r), if (n == 0) firstRequester else null) }
                            }
                        }
                    } }
                    // (and where YouTube's own answer begins under this TV's finds)
                    if (com.lumera.app.os.NeonOs.active && mine.isNotEmpty() && hits.isNotEmpty()) item(key = "theirs", span = { GridItemSpan(maxLineSpan) }) {
                        Text(if (music) "On YouTube Music" else "On YouTube", style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1)
                    }
                    if (hits.isEmpty() && shorts == null) item(key = "wait", span = { GridItemSpan(maxLineSpan) }) {
                        rest()
                    }
                    // (the songs after YouTube's first two lines, whole lines on both sides of them)
                    // (and the Shorts after four)
                    val spans = hits.map { if (it.wide) 3 else 1 }
                    val songsIn = songs != null && !sleeves
                    val cut = if (songsIn) afterLines(spans, 2) else 0
                    val shortsAt = if (shorts != null) afterLines(spans, 4).coerceAtLeast(cut) else hits.size
                    val one: @Composable (Int, Hit) -> Unit = { i, h ->
                        // near the end, YouTube's next page of results
                        if (!com.lumera.app.os.NeonOs.active && i >= hits.size - 6) {
                            val grow = results.rows.firstOrNull { it.canGrow }
                            if (grow != null) LaunchedEffect(grow.items.size) { onNeedMore(grow) }
                        }
                        val m = (if (i == 0 && mine.isEmpty()) Modifier.focusRequester(firstRequester) else Modifier).then(if (i == hitHeir.at) Modifier.focusRequester(hitHeir.spot) else Modifier)
                            .then(if (com.lumera.app.os.NeonOs.active) Modifier.onFocusChanged { if (it.hasFocus) hitHeir.held(hitKeys[i], i) } else Modifier)
                        // (whose list they are, for a card's own menu: the history's say "Remove from History")
                        androidx.compose.runtime.CompositionLocalProvider(LocalYtAccountRow provides h.row.takeIf { it.list != null }) { when (h) {
                            is Hit.Channel -> ChannelHit(h.video, m, onFocused = { onFocused(h.video) }) { open(h.video, h.row, false) }
                            is Hit.Top -> TopHit(h.video, m, onFocused = { onFocused(h.video) }) { open(h.video, h.row, false) }
                            is Hit.Series -> SeriesHit(h.video, h.show, m, onFocused = { onFocused(h.video) }) { open(h.video, h.row, false) }
                            is Hit.Card -> if (h.video.id.startsWith(COMING)) CardComing(rememberOsBreath(), Modifier.lateIn()) else YtCard(
                                h.video,
                                onClick = { open(h.video, h.row, h.video.kind == YtVideo.Kind.Music) },
                                onFocused = { onFocused(h.video) },
                                modifier = m,
                                square = sleeves,
                                fill = true
                            )
                        } }
                    }
                    fun part(from: Int, to: Int) {
                        if (to > from) itemsIndexed(
                            hits.subList(from, to),
                            key = { i, _ -> hitKeys[from + i] },
                            span = { _, h -> if (h.wide) GridItemSpan(maxLineSpan) else GridItemSpan(1) }
                        ) { i, h -> one(from + i, h) }
                    }
                    part(0, cut)
                    if (songsIn) songs?.let { r -> item(key = "songs", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.outOfGrid(inset)) { shelf(r, true, null) } } }
                    part(cut, shortsAt)
                    if (shorts != null) item(key = "shorts", span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.outOfGrid(inset)) {
                            androidx.compose.runtime.CompositionLocalProvider(LocalYtGutter provides inset) {
                                YtRowView(shorts, onOpen = { v, r -> open(v, r, false) }, onFocused = onFocused, onNeedMore = {}, vertical = true, firstRequester = if (hits.isEmpty() && mine.isEmpty()) firstRequester else null)
                            }
                        }
                    }
                    part(shortsAt, hits.size)
                    // (more of it is on its way: its places, so Down never meets the page's bare end)
                    if (com.lumera.app.os.NeonOs.active && hits.size > 2 && results.rows.any { it.canGrow }) {
                        items(if (sleeves) 4 else 3, key = { "more-coming$it" }) { CardComing(rememberOsBreath(), Modifier.lateIn(1_200), square = sleeves) }
                    }
                }
            }
        }
    }
}

/** A card's place in the grid until it comes: its picture and its two lines. */
@Composable
private fun CardComing(breath: androidx.compose.runtime.State<Float>, modifier: Modifier = Modifier, square: Boolean = false) = Column(modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f).osGhost(breath, Yt.CardCorner))
    Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f).height(11.dp).osGhost(breath, 6.dp))
    Box(Modifier.padding(top = 7.dp).fillMaxWidth(0.5f).height(9.dp).osGhost(breath, 5.dp))
}

/** Neon Tokyo OS: a search's answer on its way, in its own shape: the likeliest wide when [wide], the rest three to a line. */
@Composable
private fun HitsComing(modifier: Modifier = Modifier, wide: Boolean = false, square: Boolean = false, lines: Int) {
    val breath = rememberOsBreath()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        if (wide) Row(Modifier.fillMaxWidth().height(TOP_HIT).osGhost(breath, 18.dp).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(if (square) 1f else 16f / 9f).osGhost(breath, 12.dp))
            Column(Modifier.padding(start = 18.dp)) {
                OsGhostLine(breath, 220.dp, 18.dp)
                OsGhostLine(breath, 140.dp, 11.dp, Modifier.padding(top = 12.dp))
            }
        }
        repeat(lines) { Row(Modifier.lateIn(), horizontalArrangement = Arrangement.spacedBy(16.dp)) { repeat(if (square) 4 else 3) { CardComing(breath, Modifier.weight(1f), square) } } }
    }
}
private val TOP_HIT = 132.dp

/** Neon Tokyo OS: YouTube Music's answer on its way: the best of it wide, and its shelves under it (critic round 73: a grid stood there). */
@Composable
private fun ShelvesComing(inset: androidx.compose.ui.unit.Dp, wide: Boolean, modifier: Modifier = Modifier) {
    val breath = rememberOsBreath()
    Column(modifier.fillMaxWidth()) {
        if (wide) Column(Modifier.padding(horizontal = inset)) {
            OsGhostLine(breath, 96.dp, 13.dp, Modifier.padding(top = 4.dp, bottom = 13.dp))
            HitsComing(wide = true, square = true, lines = 0)
        }
        repeat(2) {
            OsGhostLine(breath, 120.dp, 13.dp, Modifier.padding(start = inset, top = 24.dp, bottom = 14.dp))
            CardsComing(Modifier.padding(start = inset).lateIn(), square = true)
        }
    }
}

/**
 * Neon Tokyo OS: the likeliest answer to the words, one wide plate over the rest: its picture large, its
 * whole name, whose it is, and OK plays it. It was the first of three equal cards.
 */
@Composable
private fun TopHit(video: YtVideo, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "top")
    val self = remember { FocusRequester() }
    val sink = LocalFocusSink.current
    val context = LocalContext.current
    val memory = remember(video.id) { arrayOfNulls<coil.memory.MemoryCache.Key>(1) }
    LaunchedEffect(focused, video.id) { if (focused) restThenWarm(video) }
    Row(
        modifier
            .fillMaxWidth()
            .height(TOP_HIT)
            .graphicsLayer { val s = 1f + 0.02f * f; scaleX = s; scaleY = s }
            .drawBehind {
                val r = CornerRadius(18.dp.toPx())
                drawRoundRect(Color.White, cornerRadius = r, alpha = 0.05f)
            }
            // (the ring every card has: a grey fill and a thin line were its own; looks critic round 78)
            .ytFocusRing(Color.White, 18.dp) { if (focused) 1f else 0f }
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { sink(self); onFocused() } }
            .holdForMenu(onPress = { if (video.playable) com.lumera.app.youtube.YtPlayback.warm(video) else com.lumera.app.youtube.YtPagesKept.warm(video) }) { YtCardMenu.ask(video) }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f).ytPictureSpot(focused, 12.dp, id = video.id, url = video.thumb, key = { memory[0] }, lift = 1.02f).clip(RoundedCornerShape(12.dp)).background(Yt.Raised)) {
            AsyncImage(
                remember(video.thumb) { ImageRequest.Builder(context).data(video.thumb).noBars().crossfade(180).build() }, null,
                onSuccess = { memory[0] = it.result.memoryCacheKey },
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
            if (video.watchedPercent in 1..99) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).drawBehind {
                drawRect(Color.White.copy(alpha = 0.2f))
                drawRect(Yt.Red, androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Size(size.width * video.watchedPercent / 100f, size.height))
            })
        }
        Column(Modifier.padding(start = 18.dp, end = 10.dp).weight(1f)) {
            CutText(remember(video.title) { playerTitle(video.title) }, style = Yt.body(20.sp, Yt.Text, FontWeight.Bold).copy(lineHeight = 25.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            val facts = remember(video) { com.lumera.app.youtube.HomeLead.facts(video).replace(WHOLE, "\u00A0").replaceFirst(FACT_DOT, "\n") }
            if (facts.isNotBlank()) Text(facts, style = Yt.body(13.5.sp, Yt.Muted).copy(lineHeight = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A row with a start of its own inside the grid's: out over the grid's [by], so both begin at one line (run 748, m-144). */
private fun Modifier.outOfGrid(by: androidx.compose.ui.unit.Dp): Modifier = if (!com.lumera.app.os.NeonOs.active) this else layout { measurable, constraints ->
    val px = by.roundToPx()
    val wide = constraints.maxWidth + 2 * px
    val placed = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
    layout(constraints.maxWidth, placed.height) { placed.place(-px, 0) }
}

/** Neon Tokyo OS: a show among the results: the picture of the episode one is at, over two more behind it, its name, and where OK leads. */
@Composable
private fun SeriesHit(video: YtVideo, show: com.lumera.app.youtube.YtShows.Show, modifier: Modifier, onFocused: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "series")
    val self = remember { FocusRequester() }
    val sink = LocalFocusSink.current
    val context = LocalContext.current
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { val s = 1f + 0.02f * f; scaleX = s; scaleY = s }
            .drawBehind {
                // (on a plate as the top result has: its words stood loose among the cards; looks critic round 75)
                val r = CornerRadius(18.dp.toPx())
                drawRoundRect(Color.White, cornerRadius = r, alpha = 0.05f)
            }
            // (the ring every card has: a grey fill and a thin line were its own; looks critic round 78)
            .ytFocusRing(Color.White, 18.dp) { if (focused) 1f else 0f }
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { sink(self); onFocused() } }
            .holdForMenu { YtCardMenu.ask(video) }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = 12.dp, end = 18.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (a pile of them: two more edges behind the one in front)
        Box(Modifier.width(144.dp).height(80.dp)) {
            for (n in 2 downTo 1) Box(Modifier.padding(start = 8.dp * n).align(Alignment.CenterEnd).width(128.dp - 8.dp * n).height(72.dp - 9.dp * n).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = if (n == 2) 0.10f else 0.18f)))
            AsyncImage(
                remember(video.thumb) { ImageRequest.Builder(context).data(video.thumb).noBars().crossfade(180).build() }, null,
                contentScale = ContentScale.Crop, modifier = Modifier.width(128.dp).height(72.dp).align(Alignment.CenterStart).clip(RoundedCornerShape(10.dp)).background(Yt.Raised)
            )
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            // (a series of a channel's often begins with the channel's own name: what tells it apart comes last, run 853)
            CutText(show.name, style = Yt.body(17.sp, Yt.Text, FontWeight.Bold).copy(lineHeight = 21.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            val on = show.on
            val where = if (on == null) null else com.lumera.app.youtube.YtSeries.label(on.title)?.let { l -> if (show.begun) "Go on with $l" else if (on.id == show.known.first().id) "Begins with $l" else "$l is next" }
            CutText(listOfNotNull(where, com.lumera.app.youtube.bylineName(show.channel).ifBlank { null }).joinToString("  \u00B7  "), style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Text("ALL EPISODES", style = YtType.eyebrow(10.sp))
    }
}

/** A channel among the results: its round picture, its name and subscribers, across the grid. */
@Composable
private fun ChannelHit(video: YtVideo, modifier: Modifier, onFocused: () -> Unit = {}, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "ch")
    val self = remember { FocusRequester() }
    val sink = LocalFocusSink.current
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { val s = 1f + 0.02f * f; scaleX = s; scaleY = s }
            .drawBehind {
                if (f > 0.01f) {
                    val r = CornerRadius(18.dp.toPx())
                    drawRoundRect(Color.White, cornerRadius = r, alpha = 0.10f * f)
                    drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.7f * f, style = Stroke(2.dp.toPx()))
                }
            }
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { sink(self); if (com.lumera.app.os.NeonOs.active) onFocused() } }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(video.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(CircleShape).background(Yt.Raised))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            CutText(video.title, style = Yt.body(19.sp, Yt.Text, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (video.subtitle.isNotBlank()) CutText(video.subtitle, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(com.lumera.app.os.osEn("KANAL", "CHANNEL"), style = YtType.eyebrow(10.sp))
    }
}

/** What the cards under music search's large answer are called: more from the one it is by, when most of them are. */
internal fun underBest(of: List<YtVideo>): String {
    val first = of.firstOrNull() ?: return ""
    val who = (if (first.kind == YtVideo.Kind.Channel) first.title else com.lumera.app.youtube.MusicListens.leadArtist(first.channel)).trim()
    val rest = of.drop(1)
    val n = com.lumera.app.youtube.CoverRules.norm(who)
    if (n.isEmpty() || rest.isEmpty()) return "Also found"
    val theirs = rest.count { com.lumera.app.youtube.CoverRules.norm(it.channel).contains(n) || com.lumera.app.youtube.CoverRules.norm(it.subtitle).contains(n) }
    return if (theirs * 2 >= rest.size) "More from $who" else "Also found"
}
