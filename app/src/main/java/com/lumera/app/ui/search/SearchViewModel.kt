package com.lumera.app.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.data.repository.AddonRepository
import com.lumera.app.data.repository.AddonRepository.DiscoverCatalog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: AddonRepository,
    private val tmdbMetadata: com.lumera.app.data.tmdb.TmdbMetadataService,
    private val tmdbIds: com.lumera.app.data.tmdb.TmdbService,
    private val smart: com.lumera.app.data.smart.SmartHomeRepository,
    private val profiles: com.lumera.app.data.profile.ProfileConfigurationManager,
    private val dao: com.lumera.app.data.local.AddonDao,
    @dagger.hilt.android.qualifiers.ApplicationContext private val app: android.content.Context
) : ViewModel() {

    /** Neon Tokyo OS: the word most often stamped on this profile's tickets, once it is on three. */
    fun calledMost(): String? = OsCalled.offered(com.lumera.app.ui.watchlist.OsStamps.all(app, profiles.getLastActiveProfileId()).filterKeys { !it.startsWith("match|") }.values)

    /** The titles this profile stamped with [word], the last seen first. */
    private suspend fun calledTitles(word: String): List<MetaItem> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val ids = com.lumera.app.ui.watchlist.OsStamps.all(app, profiles.getLastActiveProfileId()).filterValues { it == word }.keys
        com.lumera.app.ui.watchlist.osWatchedLately(dao.getRecentHistory(4000).first(), max = 4000).filter { it.item.id in ids }
            .also { all -> val now = System.currentTimeMillis(); OsCalled.days = all.associate { it.item.id to "Seen " + com.lumera.app.ui.watchlist.osWatchedWhen(it.at, now).let { w -> if (w.startsWith("Today") || w.startsWith("Yesterday") || w.startsWith("Earlier")) w.replaceFirstChar { c -> c.lowercaseChar() } else w } } }
            .map { it.item }
            .also { android.util.Log.i("OsSearch", "called $word: ${it.size} titles") }
    }


    /**
     * Neon Tokyo OS: the top result's age rating, kept where Home keeps them, so its facts carry
     * the same boxed "PG-13" as Home, the title page and the menu (critic film round 26).
     */
    /**
     * Neon Tokyo OS: whether a result is out at home yet, for its poster's chip
     * ([com.lumera.app.os.OsComingSoon.searchChips]); only titles of this year and on are asked.
     */
    suspend fun notOutOf(item: com.lumera.app.data.model.stremio.MetaItem) {
        if (!com.lumera.app.os.NeonOs.active || (item.type != "movie" && item.type != "series")) return
        val chips = com.lumera.app.os.OsComingSoon.searchChips
        if (chips.containsKey(item.id)) return
        val year = item.releaseInfo?.take(4)?.toIntOrNull() ?: return
        if (year < java.time.LocalDate.now().year) return
        val day = item.released?.takeIf { it.length >= 10 } ?: runCatching {
            kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                val mediaType = tmdbIds.normalizeMediaType(item.type)
                val id = tmdbIds.ensureTmdbId(item.id, mediaType) ?: return@withTimeoutOrNull null
                tmdbMetadata.fetchEnrichment(id, mediaType)?.releaseInfo
            }
        }.getOrNull()
        val chip = com.lumera.app.os.OsComingSoon.rowChip(day, film = item.type == "movie").orEmpty()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { chips[item.id] = chip }
        if (chip.isNotEmpty()) android.util.Log.i("OsSearch", "not out: ${item.name} · $chip")
    }

    suspend fun ageOf(item: com.lumera.app.data.model.stremio.MetaItem) {
        if (!com.lumera.app.os.NeonOs.active || (item.type != "movie" && item.type != "series")) return
        if (com.lumera.app.ui.home.OsHomeSeasons.ages.containsKey(item.id)) return
        val age = runCatching {
            kotlinx.coroutines.withTimeoutOrNull(6_000L) {
                val mediaType = tmdbIds.normalizeMediaType(item.type)
                val id = tmdbIds.ensureTmdbId(item.id, mediaType) ?: return@withTimeoutOrNull null
                tmdbMetadata.fetchEnrichment(id, mediaType)?.ageRating?.trim().orEmpty()
            }
        }.getOrNull() ?: return
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            com.lumera.app.ui.home.OsHomeSeasons.ages[item.id] = age
        }
    }

    /**
     * The best match whole, as its title page reads it: a search catalog's item is often only a
     * name, a poster and a year, and the wide top result then had nothing to say beside "Film ·
     * 2021" (critic film round 14). What the catalog did give is kept where the page has nothing.
     */
    suspend fun fuller(item: com.lumera.app.data.model.stremio.MetaItem): com.lumera.app.data.model.stremio.MetaItem {
        val meta = runCatching {
            kotlinx.coroutines.withTimeoutOrNull(6_000L) { repository.resolveMetaDetails(item.type, item.id) }
        }.getOrNull() ?: return item
        if (meta.id != item.id && meta.name.isBlank()) return item
        // (OS: the genres TMDB gives, as the title page shows them: the add-on's page was the
        // catalog's own and still called Dune "Action" where its title page says "Science
        // Fiction", critic film round 60)
        val tmdbGenres = if (!com.lumera.app.os.NeonOs.active || (item.type != "movie" && item.type != "series")) null
            else runCatching {
                kotlinx.coroutines.withTimeoutOrNull(4_000L) {
                    val mediaType = tmdbIds.normalizeMediaType(item.type)
                    val id = tmdbIds.ensureTmdbId(item.id, mediaType) ?: return@withTimeoutOrNull null
                    tmdbMetadata.fetchEnrichment(id, mediaType)?.genres
                }
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        return item.copy(
            description = item.description?.takeIf { it.isNotBlank() } ?: meta.description,
            // (OS: the page's own genres first, as the title page reads them: the catalog that
            // found it called Dune "Action" where its page says "Science Fiction", critic film
            // round 58)
            genres = if (com.lumera.app.os.NeonOs.active) tmdbGenres ?: meta.genres?.takeIf { it.isNotEmpty() } ?: item.genres
                else item.genres?.takeIf { it.isNotEmpty() } ?: meta.genres,
            imdbRating = item.imdbRating?.takeIf { it.isNotBlank() } ?: meta.imdbRating,
            runtime = item.runtime?.takeIf { it.isNotBlank() } ?: meta.runtime,
            logo = item.logo?.takeIf { it.isNotBlank() } ?: meta.logo,
            background = item.background?.takeIf { it.isNotBlank() } ?: meta.background
        )
    }

    /** The people whose name fits [query] (the OS search's People line). */
    suspend fun people(query: String): List<com.lumera.app.data.tmdb.TmdbPersonHit> = tmdbMetadata.searchPeople(query)

    /**
     * What a person a search put first is best known for, as titles to open, each with the part
     * they played (or their job on it): the OS search's "Known for" row.
     */
    suspend fun knownFor(personId: Int): List<Pair<com.lumera.app.data.model.stremio.MetaItem, String?>> {
        val person = tmdbMetadata.fetchPersonDetail(personId) ?: return emptyList()
        return osKnownForWork(person.movieCredits + person.tvCredits, java.time.LocalDate.now().year).map { m ->
            com.lumera.app.data.model.stremio.MetaItem(
                id = "tmdb:${m.tmdbId}",
                type = if (m.type == "tv") "series" else m.type,
                name = m.name,
                poster = m.poster,
                background = m.backdrop,
                description = m.description,
                releaseInfo = m.releaseInfo
            ) to m.role
        }
    }

    companion object {
        private const val DISCOVER_INITIAL_LIMIT = 100
        private const val DISCOVER_BATCH_SIZE = 50
    }

    data class SearchState(
        val query: String = "",
        val results: List<MetaItem> = emptyList(),
        val movies: List<MetaItem> = emptyList(),
        val series: List<MetaItem> = emptyList(),
        val isLoading: Boolean = false,
        /** The words [results] answer: another than [query] while the new one's are on their way. */
        val answered: String = "",

        // Discover
        val discoverCatalogs: List<DiscoverCatalog> = emptyList(),
        val availableTypes: List<String> = emptyList(),
        val selectedType: String = "movie",
        val availableCatalogs: List<DiscoverCatalog> = emptyList(),
        val selectedCatalog: DiscoverCatalog? = null,
        val availableGenres: List<String> = emptyList(),
        val selectedGenre: String? = null,
        val discoverItems: List<MetaItem> = emptyList(),
        val isDiscoverLoading: Boolean = false,
        val hasMoreDiscover: Boolean = true,
        /** Narrowing on what the catalog gave: decade and lowest rating. */
        val decade: com.lumera.app.ui.components.BrowseDecade = com.lumera.app.ui.components.BrowseDecade.ANY,
        val minRating: Float = 0f,
        /** Neon Tokyo OS: a search read as a wish, what was understood ("Comedy", "1990s", "Films"). */
        val wish: List<String> = emptyList(),
        /** What OK on the wish's chips has left out, each to put back. */
        val wishLeftOut: List<String> = emptyList()
    )

    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state

    private var searchJob: Job? = null
    private var discoverJob: Job? = null
    private var moreJob: Job? = null
    private var isLoadingMoreDiscover = false
    private var pendingDiscoverItems = mutableListOf<MetaItem>()
    private var allFetchedIds = mutableSetOf<String>()

    // Discover grid scroll position — survives navigation to details and back
    var discoverScrollIndex: Int = 0
        private set
    var discoverScrollOffset: Int = 0
        private set

    fun updateDiscoverScrollPosition(index: Int, offset: Int) {
        discoverScrollIndex = index
        discoverScrollOffset = offset
    }

    init {
        loadDiscoverCatalogs()
    }

    // ═══════════════════════════════════════
    // SEARCH
    // ═══════════════════════════════════════

    fun appendCharacter(char: String) {
        val current = _state.value.query
        onQueryChange(current + char)
    }

    fun removeCharacter() {
        val current = _state.value.query
        if (current.isNotEmpty()) {
            onQueryChange(current.dropLast(1))
        }
    }

    /** What OK on the wish head's chips has left out of the wish being searched now. */
    private var wishDropped: Set<String> = emptySet()

    /** Neon Tokyo OS: the wish searched again without [word] ("1990s"), the field as it was. */
    fun dropWishWord(word: String) {
        if (_state.value.wish.size < 2 || word !in _state.value.wish) return
        wishDropped = wishDropped + word
        android.util.Log.i("OsSearch", "wish without $word")
        searchJob?.cancel()
        val query = _state.value.query
        searchJob = viewModelScope.launch { performSearch(query) }
    }

    /** Neon Tokyo OS: a part left out of the wish put back ("+ 1990s"). */
    fun restoreWishWord(word: String) {
        if (word !in wishDropped) return
        wishDropped = wishDropped - word
        android.util.Log.i("OsSearch", "wish with $word again")
        searchJob?.cancel()
        val query = _state.value.query
        searchJob = viewModelScope.launch { performSearch(query) }
    }

    /** Said, or picked from a list: whole already, so it is asked at once and not as if more letters came. */
    fun searchNow(words: String) = onQueryChange(words, waitMs = 0L)

    /** Neon Tokyo OS: the genres the profile watches most, best first, as its own rows on Home have them. */
    fun favourites(): List<String> {
        val lead = com.lumera.app.domain.SmartHome.genreRowId("")
        return profiles.getLastActiveProfileId()?.let { smart.cached(it) }?.genres.orEmpty().map { it.id }.filter { it.startsWith(lead) }.map { it.removePrefix(lead) }
    }

    // (a wish the focus rests on, read ahead: OK on it then has its titles there)
    private val wishAhead = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<List<MetaItem>>>()
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun wishAhead(words: String) {
        val wish = osMoodOf(words) ?: return
        val key = wish.words.joinToString()
        if (wishAhead[key]?.let { !it.isCompleted || (!it.isCancelled && runCatching { it.getCompleted() }.getOrNull().orEmpty().isNotEmpty()) } == true) return
        if (wishAhead.size > 8) wishAhead.clear()
        wishAhead[key] = viewModelScope.async { runCatching { wishResults(wish) }.getOrDefault(emptyList()) }
    }

    fun onQueryChange(newQuery: String) = onQueryChange(newQuery, waitMs = if (com.lumera.app.os.NeonOs.active) 350L else 500L)

    private fun onQueryChange(newQuery: String, waitMs: Long) {
        if (newQuery != _state.value.query) wishDropped = emptySet()
        _state.value = _state.value.copy(query = newQuery)
        searchJob?.cancel()

        if (newQuery.length < 3) {
            _state.value = _state.value.copy(
                results = emptyList(), movies = emptyList(),
                series = emptyList(), isLoading = false, answered = "", wish = emptyList()
            )
            return
        }

        // (Neon Tokyo OS: on its way from the first moment. The half second before it asks showed
        // "No films or series" at the third letter of every search: the speed critic, round 16)
        if (com.lumera.app.os.NeonOs.active) _state.value = _state.value.copy(isLoading = true)
        searchJob = viewModelScope.launch {
            delay(waitMs)
            performSearch(newQuery)
        }
    }

    private suspend fun performSearch(query: String) {
        _state.value = _state.value.copy(isLoading = true)
        try {
            // (one's own word for them: what the tickets say, nothing to ask anyone for)
            OsCalled.days = emptyMap()
            if (com.lumera.app.os.NeonOs.box) OsCalled.of(query)?.let { word ->
                val own = calledTitles(word)
                if (own.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    _state.value = _state.value.copy(
                        results = own, movies = own.filter { it.type == "movie" }, series = own.filter { it.type != "movie" },
                        isLoading = false, answered = query, wish = listOf("$OS_STAMPED$word"), wishLeftOut = emptyList()
                    )
                    return
                }
            }
            // (Neon Tokyo OS: said or typed as a wish, "funny 90s films under two hours", the
            // titles that fit it, best known first; a title of that very name still comes first)
            val wish = if (com.lumera.app.os.NeonOs.active) osMoodOf(query)?.without(wishDropped) else null
            var wished = emptyList<MetaItem>()
            // (a wish nothing fits, or that couldn't be asked: the sources' own titles as they come,
            // like any other word's; it waited for the slowest of them, speed critic round 30)
            var plain = wish == null
            var partly: List<MetaItem>? = null
            val results = coroutineScope {
                val fits = async { if (wish == null) emptyList() else (wishAhead[wish.words.joinToString()]?.await()?.takeIf { it.isNotEmpty() } ?: runCatching { wishResults(wish) }.getOrDefault(emptyList())) }
                // (Neon Tokyo OS: each source's titles as they come. What stands never moves: the
                // later ones go in after it)
                val titles = async {
                    if (!com.lumera.app.os.NeonOs.active) repository.searchMovies(query)
                    else repository.searchMovies(query) { part -> partly = part; if (plain) show(query, osMixKinds(part, query), more = true) }
                }
                // (a wish's own titles as they are known, unless the sources answer in a moment: they
                // waited for the slowest of them; speed critic, round 29)
                val known = wish != null && wishAhead[wish.words.joinToString()]?.isCompleted == true
                val early = if (wish == null) null else launch {
                    val fit = fits.await()
                    if (fit.isEmpty()) { plain = true; partly?.let { show(query, osMixKinds(it, query), more = true) }; return@launch }
                    if (!known) delay(500)
                    wishShown(query, fit, wish, more = true)
                }
                val found = titles.await().also { early?.cancelAndJoin() }.let { if (com.lumera.app.os.NeonOs.active) osMixKinds(it, query) else it }
                wished = fits.await()
                if (wished.isEmpty()) found else {
                    val q = query.trim()
                    val (named, rest) = found.partition { it.name.trim().equals(q, ignoreCase = true) }
                    val seen = HashSet<String>()
                    (named + wished + rest).filter { seen.add(it.name.trim().lowercase() + "|" + it.releaseInfo?.take(4)) }
                }
            }
            // (a letter typed meanwhile: these are the last word's)
            currentCoroutineContext().ensureActive()
            if (com.lumera.app.os.NeonOs.active && wished.isEmpty()) {
                show(query, results, more = false)
                return
            }
            if (com.lumera.app.os.NeonOs.active) { wishShown(query, results, wish, more = false); return }
            val movies = results.filter { it.type == "movie" }
            // Anime catalogs use their own "anime" type; they are shows, so list them with series
            val series = results.filter { it.type == "series" || it.type == "anime" }
            _state.value = _state.value.copy(
                results = results, movies = movies,
                series = series, isLoading = false, answered = query, wish = emptyList(), wishLeftOut = emptyList()
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = _state.value.copy(isLoading = false)
            if (com.lumera.app.os.NeonOs.active) show(query, emptyList(), more = false)
        }
    }

    /** The titles that fit [wish], with the words of it that are searched by; [more] still to come after them. */
    private suspend fun wishShown(query: String, all: List<MetaItem>, wish: OsMood?, more: Boolean) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        ensureActive()
        _state.value = _state.value.copy(
            results = all, movies = all.filter { it.type == "movie" },
            series = all.filter { it.type == "series" || it.type == "anime" },
            isLoading = more, answered = query, wish = wish?.words.orEmpty(),
            wishLeftOut = osMoodOf(query)?.words.orEmpty().filter { it in wishDropped }
        )
    }

    /** [found] for [query] on the page, after what already stands there for it. */
    private suspend fun show(query: String, found: List<MetaItem>, more: Boolean) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        ensureActive()
        val now = _state.value
        val all = if (now.answered == query && now.wish.isEmpty()) osGrown(now.results, found) else found
        if (more && all.isEmpty()) return@withContext
        _state.value = now.copy(
            results = all, movies = all.filter { it.type == "movie" },
            series = all.filter { it.type == "series" || it.type == "anime" },
            isLoading = more, answered = query, wish = emptyList(), wishLeftOut = emptyList()
        )
    }

    /** The best known titles that fit [wish], films and series in turn when it names neither. */
    private suspend fun wishResults(wish: OsMood): List<MetaItem> = coroutineScope {
        val kinds = when (wish.type) { "movie" -> listOf(false); "series" -> listOf(true); else -> listOf(false, true) }
        val lists = kinds.map { series ->
            async {
                val ids = wish.genres.mapNotNull { g -> OS_MOOD_GENRES[g]?.let { if (series) it.second else it.first } }
                tmdbMetadata.discoverWish(series, ids, wish.fromYear, wish.toYear, if (series) null else wish.maxMinutes)
            }
        }.awaitAll()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        val mixed = (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
        android.util.Log.i("OsSearch", "wish ${wish.words.joinToString(" · ")}: ${mixed.size} titles" + (mixed.firstOrNull()?.let { ", first ${it.name}" } ?: ""))
        mixed.take(40).map { m ->
            MetaItem(
                id = "tmdb:${m.tmdbId}",
                type = m.type,
                name = m.name,
                poster = m.poster,
                background = m.backdrop,
                description = m.description,
                releaseInfo = m.releaseInfo
            )
        }
    }

    // ═══════════════════════════════════════
    // DISCOVER
    // ═══════════════════════════════════════

    private fun loadDiscoverCatalogs() {
        viewModelScope.launch {
            val catalogs = repository.getDiscoverCatalogs()
            if (catalogs.isEmpty()) return@launch

            val types = catalogs.map { it.type }.distinct().sorted()
            val defaultType = if ("movie" in types) "movie" else types.first()

            _state.value = _state.value.copy(discoverCatalogs = catalogs)
            selectType(defaultType)
        }
    }

    fun selectType(type: String) {
        val allCatalogs = _state.value.discoverCatalogs
        val filtered = allCatalogs.filter { it.type == type }
        val defaultCatalog = filtered.firstOrNull()

        resetDiscoverBuffer()
        _state.value = _state.value.copy(
            selectedType = type,
            // (the OS: films, series, then the rest, as every other page has them, critic film round 71)
            availableTypes = allCatalogs.map { it.type }.distinct().sorted().let { all -> if (com.lumera.app.os.NeonOs.active) all.sortedBy { when (it) { "movie" -> 0; "series" -> 1; else -> 2 } } else all },
            availableCatalogs = filtered,
            selectedCatalog = defaultCatalog,
            availableGenres = buildGenreList(defaultCatalog),
            selectedGenre = null,
            discoverItems = emptyList(),
            hasMoreDiscover = true
        )
        loadDiscoverContent()
    }

    fun selectCatalog(catalog: DiscoverCatalog) {
        resetDiscoverBuffer()
        _state.value = _state.value.copy(
            selectedCatalog = catalog,
            availableGenres = buildGenreList(catalog),
            selectedGenre = null,
            discoverItems = emptyList(),
            hasMoreDiscover = true
        )
        loadDiscoverContent()
    }

    fun selectDecade(decade: com.lumera.app.ui.components.BrowseDecade) {
        discoverScrollIndex = 0
        discoverScrollOffset = 0
        _state.value = _state.value.copy(decade = decade)
    }

    fun selectMinRating(min: Float) {
        discoverScrollIndex = 0
        discoverScrollOffset = 0
        _state.value = _state.value.copy(minRating = min)
    }

    fun selectGenre(genre: String) {
        val actualGenre = if (genre == "All") null else genre
        resetDiscoverBuffer()
        _state.value = _state.value.copy(
            selectedGenre = actualGenre,
            discoverItems = emptyList(),
            hasMoreDiscover = true
        )
        loadDiscoverContent()
    }

    private fun resetDiscoverBuffer() {
        pendingDiscoverItems.clear()
        allFetchedIds.clear()
        discoverScrollIndex = 0
        discoverScrollOffset = 0
    }

    private fun buildGenreList(catalog: DiscoverCatalog?): List<String> {
        val genres = catalog?.genres ?: emptyList()
        return if (genres.isNotEmpty()) listOf("All") + genres else emptyList()
    }

    private fun loadDiscoverContent() {
        discoverJob?.cancel()
        // (and the page on its way for the last list: it landed among the new one's titles)
        moreJob?.cancel()
        discoverJob = viewModelScope.launch {
            val catalog = _state.value.selectedCatalog ?: return@launch
            _state.value = _state.value.copy(isDiscoverLoading = true)

            try {
                val items = repository.fetchDiscoverPage(
                    transportUrl = catalog.transportUrl,
                    type = catalog.type,
                    catalogId = catalog.catalogId,
                    genre = _state.value.selectedGenre,
                    skip = 0
                )
                ensureActive()

                // Track all fetched IDs for deduplication
                allFetchedIds.clear()
                items.forEach { allFetchedIds.add("${it.type}:${it.id}") }

                // Batch: show first DISCOVER_INITIAL_LIMIT, buffer the rest
                val visible = items.take(DISCOVER_INITIAL_LIMIT)
                pendingDiscoverItems.clear()
                if (items.size > DISCOVER_INITIAL_LIMIT) {
                    pendingDiscoverItems.addAll(items.drop(DISCOVER_INITIAL_LIMIT))
                }

                val hasMore = pendingDiscoverItems.isNotEmpty() ||
                        (catalog.supportsSkip && items.isNotEmpty())

                _state.value = _state.value.copy(
                    discoverItems = visible,
                    hasMoreDiscover = hasMore,
                    isDiscoverLoading = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(isDiscoverLoading = false)
            }
        }
    }

    fun loadMoreDiscover() {
        if (isLoadingMoreDiscover || _state.value.isDiscoverLoading || !_state.value.hasMoreDiscover) return

        // First: reveal items from the pending buffer (no API call needed)
        if (pendingDiscoverItems.isNotEmpty()) {
            val batch = pendingDiscoverItems.take(DISCOVER_BATCH_SIZE)
            pendingDiscoverItems = pendingDiscoverItems.drop(DISCOVER_BATCH_SIZE).toMutableList()

            val catalog = _state.value.selectedCatalog
            val hasMore = pendingDiscoverItems.isNotEmpty() ||
                    (catalog?.supportsSkip == true)

            _state.value = _state.value.copy(
                discoverItems = _state.value.discoverItems + batch,
                hasMoreDiscover = hasMore
            )
            return
        }

        // Pending buffer empty — fetch next page from API
        val catalog = _state.value.selectedCatalog ?: return
        if (!catalog.supportsSkip) {
            _state.value = _state.value.copy(hasMoreDiscover = false)
            return
        }

        isLoadingMoreDiscover = true
        moreJob = viewModelScope.launch {
            try {
                // Skip = total fetched count (visible + already consumed from pending)
                val totalFetched = allFetchedIds.size
                val newItems = repository.fetchDiscoverPage(
                    transportUrl = catalog.transportUrl,
                    type = catalog.type,
                    catalogId = catalog.catalogId,
                    genre = _state.value.selectedGenre,
                    skip = totalFetched
                )
                ensureActive()
                // Deduplicate against all previously fetched items
                val newUniqueItems = newItems.filter { item ->
                    allFetchedIds.add("${item.type}:${item.id}")
                }
                if (newUniqueItems.isNotEmpty()) {
                    // Show first batch immediately, buffer the rest
                    val batch = newUniqueItems.take(DISCOVER_BATCH_SIZE)
                    if (newUniqueItems.size > DISCOVER_BATCH_SIZE) {
                        pendingDiscoverItems.addAll(newUniqueItems.drop(DISCOVER_BATCH_SIZE))
                    }
                    val hasMore = pendingDiscoverItems.isNotEmpty() ||
                            (catalog.supportsSkip && newItems.isNotEmpty())
                    _state.value = _state.value.copy(
                        discoverItems = _state.value.discoverItems + batch,
                        hasMoreDiscover = hasMore
                    )
                } else {
                    _state.value = _state.value.copy(hasMoreDiscover = false)
                }
            } catch (_: Exception) {
                // Silently fail
            } finally {
                isLoadingMoreDiscover = false
            }
        }
    }
}
