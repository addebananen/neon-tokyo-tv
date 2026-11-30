package com.lumera.app.youtube

import android.util.Log
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One screen's worth of rows, as they arrive. */
data class Feed(
    val rows: List<YtRow> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val loadedAt: Long = 0L
) {
    /** Worth fetching again: never while a fetch is running (that would cancel it), soon after an empty answer. */
    val stale: Boolean get() {
        if (loading) return false
        val age = System.currentTimeMillis() - loadedAt
        return loadedAt == 0L || (rows.isEmpty() && age > 15_000L) || age > 20 * 60_000L
    }
}

/** What Home adds to YouTube's own feed: where you left off (on any device), and the Shorts. */
data class HomeExtras(val resume: YtRow? = null, val shorts: YtRow? = null)

/** How Home is laid out, apart from Compose so the tests can read it. */
object HomeRows {
    /** A row of Shorts: named so, or mostly Shorts. */
    fun isShorts(row: YtRow): Boolean =
        row.title.contains("shorts", ignoreCase = true) ||
            (row.items.size >= 3 && row.items.count { it.isShorts } * 2 >= row.items.size)

    /** Videos started and not finished, here or on the phone: YouTube keeps the place for the account. */
    fun resume(history: YtRow?): YtRow? {
        val items = history?.items.orEmpty().filter { it.playable && !it.isLive && it.watchedPercent in 3..95 }.take(20)
        return if (items.isEmpty()) null else history!!.copy(title = "Fortsätt titta", items = items, raw = null)
    }

    /**
     * Your own recommendations as YouTube sends them, with where you left off first and one row
     * of Shorts a few rows down ([SHORTS_AT]), whether YouTube put it there or not.
     */
    fun arrange(rows: List<YtRow>, extras: HomeExtras): List<YtRow> {
        val inFeed = rows.firstOrNull { isShorts(it) }
        val rest = rows.filterNot { isShorts(it) }.filterNot { extras.resume != null && it.title.equals(extras.resume.title, ignoreCase = true) }
        val shorts = (inFeed ?: extras.shorts)?.let { it.copy(title = "Shorts") }
        return buildList {
            extras.resume?.let { add(it) }
            addAll(rest.take(SHORTS_AT))
            if (shorts != null && rest.isNotEmpty()) add(shorts)
            addAll(rest.drop(SHORTS_AT))
        }
    }

    const val SHORTS_AT = 3

    private val LIKED = Regex("liked music|gillad musik|gillade låtar|liked songs|liked videos|gillade videor|videor jag gillar", RegexOption.IGNORE_CASE)

    /** The liked-music playlist among the account's playlists: YouTube Music's own first, then liked videos. */
    fun liked(playlists: YtRow?): YtVideo? {
        val list = playlists?.items.orEmpty()
        return list.firstOrNull { it.title.contains("music", true) && LIKED.containsMatchIn(it.title) }
            ?: list.firstOrNull { it.title.contains("musik", true) && LIKED.containsMatchIn(it.title) }
            ?: list.firstOrNull { LIKED.containsMatchIn(it.title) || it.playlistId == "LM" || it.id == "LM" }
            ?: list.firstOrNull { it.playlistId == "LL" || it.id == "LL" }
    }
}

/** The screens on top of the tabs. */
sealed interface YtScreen {
    data class Grid(val title: String, val eyebrow: String?, val load: suspend () -> YtRow?) : YtScreen
    data class Channel(val channelId: String, val title: String) : YtScreen
    data object Player : YtScreen
    data object NowPlaying : YtScreen
    data object SignIn : YtScreen
}

enum class YtTab(val label: String) { Search("Sök"), Home("Hem"), Subscriptions("Prenumerationer"), Music("Musik"), Library("Bibliotek"), Account("Konto") }

/**
 * What the YouTube screens show, kept for the whole visit so going back and forth between tabs is
 * instant. Feeds are fetched once and refreshed when they get old or the account changes.
 */
class YtModel(private val scope: CoroutineScope) {
    private val tag = "YtModel"

    // The feeds outlive one visit: opening YouTube again shows the rows at once (and refreshes
    // them when they are old) instead of starting over from empty skeletons every time
    val home = Kept.home
    val music = Kept.music
    val library = Kept.library
    val subscriptions = Kept.subscriptions
    val searchResults = Kept.searchResults
    val homeExtras = Kept.homeExtras

    private object Kept {
        val home = MutableStateFlow(Feed())
        val music = MutableStateFlow(Feed())
        val library = MutableStateFlow(Feed())
        val subscriptions = MutableStateFlow(Feed())
        val searchResults = MutableStateFlow(Feed())
        val homeExtras = MutableStateFlow(HomeExtras())
        /** Whose feeds these are; null until a visit has read the account. */
        var email: String? = null
        var known = false
    }

    /** The account this visit found: kept feeds of another account are thrown away. */
    fun accountSeen(email: String?) {
        if (Kept.known && Kept.email != email) resetAll()
        Kept.email = email
        Kept.known = true
    }

    init {
        // A fetch cut off when the last visit ended would otherwise read as loading for good
        listOf(home, music, library, subscriptions, searchResults).forEach { f ->
            f.update { if (it.loading) it.copy(loading = false, loadedAt = 0L) else it }
        }
    }

    val tab = MutableStateFlow(YtTab.Home)
    val stack = MutableStateFlow<List<YtScreen>>(emptyList())
    val focused = MutableStateFlow<YtVideo?>(null)

    /** A song picked while music plays, waiting for "in the queue / next / now". */
    val pendingAdd = MutableStateFlow<Pair<YtVideo, YtRow?>?>(null)

    /** A short note at the top ("Tillagd i kön"), with the time so the same text shows again. */
    val toast = MutableStateFlow<Pair<String, Long>?>(null)
    fun toast(text: String) { toast.value = text to System.nanoTime() }

    /** The card that had focus before a screen opened on top, to give it back afterwards. */
    var lastFocus: FocusRequester? = null

    private val jobs = HashMap<MutableStateFlow<Feed>, Job>()

    fun push(screen: YtScreen) = stack.update { it.filterNot { s -> s == screen } + screen }
    fun pop(): Boolean {
        val s = stack.value
        if (s.isEmpty()) return false
        stack.value = s.dropLast(1)
        return true
    }
    fun popTo(predicate: (YtScreen) -> Boolean) = stack.update { list -> list.filterNot(predicate) }

    /** Set once the signed-in account is known; feeds wait for it. */
    var ready = false

    fun ensure(t: YtTab) {
        if (!ready) return
        when (t) {
            // Signed out, YouTube's TV home can come back empty: trending fills it instead
            YtTab.Home -> if (home.value.stale) {
                loadHomeExtras()
                load(home, maxRows = 40, fallback = {
                // Trending first; if YouTube sends nothing signed out, what's popular in search and music
                flow { for (f in listOf({ YtEngine.trending() }, { YtEngine.search("populärt idag") }, { YtEngine.music() })) emitAll(f().catch { }) }
            }) { YtEngine.home() }
            }
            YtTab.Music -> if (music.value.stale) loadMusic()
            YtTab.Library -> if (library.value.stale) loadLibrary()
            YtTab.Subscriptions -> if (subscriptions.value.stale) loadSubscriptions()
            else -> Unit
        }
    }

    /** Throws away everything, for a new account. */
    fun resetAll() {
        listOf(home, music, library, subscriptions, searchResults).forEach { jobs[it]?.cancel(); it.value = Feed() }
        homeExtras.value = HomeExtras()
        ensure(tab.value)
    }

    fun refresh(t: YtTab) {
        val flow = when (t) {
            YtTab.Home -> home; YtTab.Music -> music; YtTab.Library -> library; YtTab.Subscriptions -> subscriptions
            else -> return
        }
        flow.value = Feed()
        ensure(t)
    }

    fun search(query: String) {
        if (query.isBlank()) return
        load(searchResults, maxRows = 12) { YtEngine.search(query) }
    }

    /** Fetches the next page of [row] in [feed] and puts it in place. */
    fun more(feed: MutableStateFlow<Feed>, row: YtRow) {
        if (!row.canGrow || growing.contains(row.raw?.nextPageKey)) return
        val key = row.raw?.nextPageKey ?: return
        growing += key
        scope.launch {
            val more = runCatching { YtEngine.more(row) }.getOrNull()
            feed.update { f -> f.copy(rows = f.rows.map { if (it.raw === row.raw) it.grownBy(more) else it }) }
            growing -= key
        }
    }

    private val growing = HashSet<String>()

    private fun load(target: MutableStateFlow<Feed>, maxRows: Int, fallback: (() -> Flow<List<YtRow>>)? = null, source: () -> Flow<List<YtRow>>) {
        jobs[target]?.cancel()
        // An old feed being refreshed stays on screen until the new rows arrive (no skeleton flash)
        target.value = if (target !== searchResults && target.value.rows.isNotEmpty()) target.value.copy(loading = true) else Feed(loading = true)
        jobs[target] = scope.launch {
            var rows = emptyList<YtRow>()
            source()
                .catch { e ->
                    Log.w(tag, "Feed failed", e)
                    target.update { it.copy(loading = false, error = if (rows.isEmpty()) "YouTube svarar inte just nu" else null) }
                }
                .collect { chunk ->
                    rows = (rows + chunk).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    target.value = Feed(rows.take(maxRows), loading = true, loadedAt = System.currentTimeMillis())
                    if (rows.size >= maxRows) throw StopFeed()
                }
            if (rows.isEmpty()) {
                // One quiet second try before anything else: a dropped connection is the usual cause
                delay(1_500)
                source().catch { e -> Log.w(tag, "Feed retry failed", e) }.collect { chunk ->
                    rows = (rows + chunk).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    target.value = Feed(rows.take(maxRows), loading = true, loadedAt = System.currentTimeMillis())
                    if (rows.size >= maxRows) throw StopFeed()
                }
            }
            if (rows.isEmpty() && fallback != null) {
                fallback().catch { e -> Log.w(tag, "Fallback failed", e) }.collect { chunk ->
                    rows = (rows + chunk).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    target.value = Feed(rows.take(maxRows), loading = true, loadedAt = System.currentTimeMillis())
                    if (rows.size >= 8) throw StopFeed()
                }
            }
            target.update { it.copy(loading = false, loadedAt = System.currentTimeMillis(), error = if (rows.isEmpty()) "YouTube svarar inte just nu" else null) }
            Log.i("NeonYouTube", "feed rows=${target.value.rows.size}")
        }.also { job ->
            job.invokeOnCompletion { e -> if (e is StopFeed) { target.update { it.copy(loading = false) }; Log.i("NeonYouTube", "feed rows=${target.value.rows.size}") } }
        }
    }

    private var extrasJob: Job? = null

    /** Where you left off and the Shorts, beside YouTube's own home feed. */
    private fun loadHomeExtras() {
        extrasJob?.cancel()
        extrasJob = scope.launch {
            val signedIn = YtEngine.account.value != null
            val shorts = launch {
                runCatching { YtEngine.shorts() }.getOrNull()?.let { s -> homeExtras.update { it.copy(shorts = s) } }
            }
            if (signedIn) {
                val resume = HomeRows.resume(runCatching { YtEngine.history() }.getOrNull())
                homeExtras.update { it.copy(resume = resume) }
            } else homeExtras.update { it.copy(resume = null) }
            shorts.join()
        }
    }

    private class StopFeed : kotlinx.coroutines.CancellationException("enough rows")

    private fun loadMusic() {
        jobs[music]?.cancel()
        music.value = Feed(loading = true)
        jobs[music] = scope.launch {
            val signedIn = YtEngine.account.value != null
            // Your own music first: liked songs arrive as the first row of the music feed, your
            // playlists (YT Music's ones are YouTube playlists too) right after
            val all = if (signedIn) runCatching { YtEngine.playlists() }.getOrNull() else null
            val likedCard = HomeRows.liked(all)
            val liked = likedCard?.let { c -> runCatching { YtEngine.open(c) }.getOrNull()?.copy(title = "Gillade låtar") }
            val playlists = all?.let { p -> p.copy(title = "Dina spellistor", items = p.items.filterNot { it === likedCard && liked != null }) }?.takeIf { it.items.isNotEmpty() }
            var rows = emptyList<YtRow>()
            fun publish(loading: Boolean) {
                val all = buildList {
                    liked?.let { add(it) }
                    playlists?.let { add(it) }
                    addAll(rows)
                }
                music.value = Feed(all.take(24), loading = loading, loadedAt = System.currentTimeMillis())
            }
            publish(true)
            runCatching {
                YtEngine.music().collect { chunk ->
                    rows = (rows + chunk).distinctBy { r -> r.title + r.items.firstOrNull()?.key }
                    publish(true)
                }
            }.onFailure { Log.w(tag, "Music failed", it) }
            publish(false)
            Log.i("NeonYouTube", "music rows=${music.value.rows.size}")
            if (music.value.rows.isEmpty()) music.update { it.copy(error = "Ingen musik kunde hämtas just nu") }
        }
    }

    private fun loadLibrary() {
        jobs[library]?.cancel()
        library.value = Feed(loading = true)
        jobs[library] = scope.launch {
            val rows = mutableListOf<YtRow>()
            runCatching { YtEngine.history() }.getOrNull()?.let { rows += it.copy(title = "Historik") }
            library.value = Feed(rows.toList(), loading = true, loadedAt = System.currentTimeMillis())
            runCatching { YtEngine.playlists() }.getOrNull()?.let { rows += it.copy(title = "Spellistor") }
            library.value = Feed(rows.toList(), loading = true, loadedAt = System.currentTimeMillis())
            runCatching {
                YtEngine.playlistRows().collect { chunk ->
                    rows += chunk
                    library.value = Feed(rows.distinctBy { it.title }.take(16), loading = true, loadedAt = System.currentTimeMillis())
                }
            }
            library.value = Feed(rows.distinctBy { it.title }.take(16), loading = false, loadedAt = System.currentTimeMillis(),
                error = if (rows.isEmpty()) "Logga in för att se ditt bibliotek" else null)
        }
    }

    private fun loadSubscriptions() {
        jobs[subscriptions]?.cancel()
        subscriptions.value = Feed(loading = true)
        jobs[subscriptions] = scope.launch {
            val channels = runCatching { YtEngine.subscribedChannels() }.getOrNull()?.copy(title = "Dina kanaler")
            val videos = runCatching { YtEngine.subscriptions() }.getOrNull()
            // The newest videos, cut into rows of six so the D-pad can walk them like the home feed
            val chunks = videos?.items.orEmpty().chunked(6).mapIndexed { i, part ->
                YtRow(if (i == 0) "Senaste från dina kanaler" else "", part, if (i == videos!!.items.chunked(6).lastIndex) videos.raw else null, videos.type)
            }
            val rows = listOfNotNull(channels) + chunks
            subscriptions.value = Feed(rows, loading = false, loadedAt = System.currentTimeMillis(),
                error = if (rows.isEmpty()) "Logga in för att se dina prenumerationer" else null)
        }
    }
}
