package com.lumera.app.data.tmdb

import android.util.Log
import com.lumera.app.BuildConfig
import com.lumera.app.data.RecentCache
import com.lumera.app.data.model.tmdb.*
import com.lumera.app.data.remote.TmdbApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import java.util.Optional
import javax.inject.Singleton

private const val TAG = "TmdbMetadataService"

@Singleton
class TmdbMetadataService @Inject constructor(
    private val tmdbApi: TmdbApiService
) {
    private val apiKey get() = BuildConfig.TMDB_API_KEY

    private val enrichmentCache = RecentCache<String, TmdbEnrichment>(most = 80, forMs = 6 * RecentCache.HOUR_MS)
    private val episodeCache = RecentCache<String, Map<Pair<Int, Int>, TmdbEpisodeEnrichment>>(most = 40, forMs = 6 * RecentCache.HOUR_MS)
    private val personCache = RecentCache<String, TmdbPersonDetail>(most = 40, forMs = 24 * RecentCache.HOUR_MS)
    private val recommendationsCache = RecentCache<String, List<TmdbMetaPreview>>(most = 80, forMs = 24 * RecentCache.HOUR_MS)
    private val collectionCache = RecentCache<String, List<TmdbMetaPreview>>(most = 40, forMs = 24 * RecentCache.HOUR_MS)
    // Neon Tokyo OS: a title's clips, its trailer and a studio, read while their card has the focus
    // (ui.details.TitleAhead), so the page they open finds them here
    private val videosCache = RecentCache<String, List<TmdbVideoInfo>>(most = 40, forMs = 6 * RecentCache.HOUR_MS)
    private val trailerCache = RecentCache<String, Optional<TmdbVideoInfo>>(most = 40, forMs = 6 * RecentCache.HOUR_MS)
    private val entityCache = RecentCache<String, TmdbEntityDetail>(most = 20, forMs = 24 * RecentCache.HOUR_MS)
    private val discoverCache = RecentCache<String, Pair<List<TmdbMetaPreview>, Int>>(most = 24, forMs = 6 * RecentCache.HOUR_MS)

    /**
     * Fetch full metadata enrichment for a title: details, credits, images, age ratings — all in parallel.
     */
    suspend fun fetchEnrichment(
        tmdbId: String,
        mediaType: String,
        language: String = "en"
    ): TmdbEnrichment? = withContext(Dispatchers.IO) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val tmdbType = if (mediaType == "tv" || mediaType == "series") "tv" else "movie"
        val cacheKey = "$tmdbId:$tmdbType:$normalizedLanguage"
        enrichmentCache[cacheKey]?.let { return@withContext it }

        val numericId = tmdbId.toIntOrNull() ?: return@withContext null

        try {
            val includeImageLanguage = buildString {
                append(normalizedLanguage.substringBefore("-"))
                append(",")
                append(normalizedLanguage)
                append(",en,null")
            }

            val (details, credits, images, ageRating) = coroutineScope {
                val detailsDeferred = async {
                    when (tmdbType) {
                        "tv" -> tmdbApi.getTvDetails(numericId, apiKey, normalizedLanguage)
                        else -> tmdbApi.getMovieDetails(numericId, apiKey, normalizedLanguage)
                    }.body()
                }
                val creditsDeferred = async {
                    when (tmdbType) {
                        "tv" -> tmdbApi.getTvCredits(numericId, apiKey, normalizedLanguage)
                        else -> tmdbApi.getMovieCredits(numericId, apiKey, normalizedLanguage)
                    }.body()
                }
                val imagesDeferred = async {
                    when (tmdbType) {
                        "tv" -> tmdbApi.getTvImages(numericId, apiKey, includeImageLanguage)
                        else -> tmdbApi.getMovieImages(numericId, apiKey, includeImageLanguage)
                    }.body()
                }
                val ageRatingDeferred = async {
                    when (tmdbType) {
                        "tv" -> {
                            val ratings = tmdbApi.getTvContentRatings(numericId, apiKey).body()?.results.orEmpty()
                            selectTvAgeRating(ratings, normalizedLanguage)
                        }
                        else -> {
                            val releases = tmdbApi.getMovieReleaseDates(numericId, apiKey).body()?.results.orEmpty()
                            selectMovieAgeRating(releases, normalizedLanguage)
                        }
                    }
                }
                Quadruple(
                    detailsDeferred.await(),
                    creditsDeferred.await(),
                    imagesDeferred.await(),
                    ageRatingDeferred.await()
                )
            }

            val genres = details?.genres?.mapNotNull { it.name.trim().takeIf { n -> n.isNotBlank() } } ?: emptyList()
            val description = details?.overview?.takeIf { it.isNotBlank() }
            val releaseInfo = details?.releaseDate ?: details?.firstAirDate
            val status = details?.status?.trim()?.takeIf { it.isNotBlank() }
            val rating = details?.voteAverage
            val runtime = details?.runtime ?: details?.episodeRunTime?.firstOrNull()
            val localizedTitle = (details?.title ?: details?.name)?.takeIf { it.isNotBlank() }

            val countries = details?.productionCountries
                ?.mapNotNull { it.iso31661?.trim()?.uppercase()?.takeIf { code -> code.isNotBlank() } }
                ?.takeIf { it.isNotEmpty() }
                ?: details?.originCountry?.takeIf { it.isNotEmpty() }
            val originalLanguage = details?.originalLanguage?.takeIf { it.isNotBlank() }

            val productionCompanies = details?.productionCompanies.orEmpty().mapNotNull { company ->
                val name = company.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                TmdbCompanyInfo(name = name, logo = buildImageUrl(company.logoPath, "w300"), tmdbId = company.id)
            }.distinctBy { it.tmdbId to it.name }
            val networks = details?.networks.orEmpty().mapNotNull { network ->
                val name = network.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                TmdbCompanyInfo(name = name, logo = buildImageUrl(network.logoPath, "w300"), tmdbId = network.id)
            }.distinctBy { it.tmdbId to it.name }

            val poster = buildImageUrl(details?.posterPath, "w500")
            val backdrop = buildImageUrl(details?.backdropPath, "w1280")
            val logoPath = images?.logos?.let { selectBestLocalizedImagePath(it, normalizedLanguage) }
            val logo = buildImageUrl(logoPath, "w500")

            val castMembers = credits?.cast.orEmpty().mapNotNull { member ->
                val name = member.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                TmdbCastInfo(
                    name = name,
                    character = member.character?.takeIf { it.isNotBlank() },
                    photo = buildImageUrl(member.profilePath, "w500"),
                    tmdbId = member.id
                )
                // (one actor in two parts is listed twice, and the cast row is keyed by the person:
                // the same key twice ends the app)
            }.distinctBy { it.tmdbId ?: it.name.lowercase() }

            // Crew: creators (TV), directors (movies), writers
            val creatorMembers = if (tmdbType == "tv") {
                details?.createdBy.orEmpty().mapNotNull { creator ->
                    val id = creator.id ?: return@mapNotNull null
                    val name = creator.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    TmdbCastInfo(name = name, character = "Creator", photo = buildImageUrl(creator.profilePath, "w500"), tmdbId = id)
                }.distinctBy { it.tmdbId ?: it.name.lowercase() }
            } else emptyList()

            val directorMembers = credits?.crew.orEmpty()
                .filter { it.job.equals("Director", ignoreCase = true) }
                .mapNotNull { member ->
                    val id = member.id ?: return@mapNotNull null
                    val name = member.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    TmdbCastInfo(name = name, character = "Director", photo = buildImageUrl(member.profilePath, "w500"), tmdbId = id)
                }.distinctBy { it.tmdbId ?: it.name.lowercase() }

            val writerMembers = credits?.crew.orEmpty()
                .filter { crew ->
                    val job = crew.job?.lowercase() ?: ""
                    job.contains("writer") || job.contains("screenplay")
                }
                .mapNotNull { member ->
                    val id = member.id ?: return@mapNotNull null
                    val name = member.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    TmdbCastInfo(name = name, character = "Writer", photo = buildImageUrl(member.profilePath, "w500"), tmdbId = id)
                }.distinctBy { it.tmdbId ?: it.name.lowercase() }

            // Prefer creator (TV) or director (movie); fall back to writer
            val hasCreator = creatorMembers.isNotEmpty()
            val hasDirector = directorMembers.isNotEmpty()
            val exposedDirectorMembers = when {
                tmdbType == "tv" && hasCreator -> creatorMembers
                tmdbType != "tv" && hasDirector -> directorMembers
                else -> emptyList()
            }
            val exposedWriterMembers = when {
                tmdbType == "tv" && hasCreator -> emptyList()
                tmdbType != "tv" && hasDirector -> emptyList()
                else -> writerMembers
            }

            val collectionId = details?.belongsToCollection?.id
            val collectionName = details?.belongsToCollection?.name

            // Don't cache empty results
            if (genres.isEmpty() && description == null && backdrop == null && logo == null &&
                poster == null && castMembers.isEmpty() && releaseInfo == null && rating == null &&
                runtime == null && productionCompanies.isEmpty() && networks.isEmpty()
            ) {
                return@withContext null
            }

            val enrichment = TmdbEnrichment(
                localizedTitle = localizedTitle,
                description = description,
                genres = genres,
                backdrop = backdrop,
                logo = logo,
                poster = poster,
                directorMembers = exposedDirectorMembers,
                writerMembers = exposedWriterMembers,
                castMembers = castMembers,
                releaseInfo = releaseInfo,
                rating = rating,
                runtimeMinutes = runtime,
                productionCompanies = productionCompanies,
                networks = networks,
                ageRating = ageRating,
                status = status,
                countries = countries,
                language = originalLanguage,
                collectionId = collectionId,
                collectionName = collectionName,
                seasons = details?.numberOfSeasons?.takeIf { tmdbType == "tv" && it > 0 },
                // (a picture of its own for each trailer card still to come: the stand-ins all
                // showed the one backdrop, critic film round 26)
                stills = images?.backdrops.orEmpty()
                    .sortedBy { if (it.iso6391 == null) 0 else 1 }
                    .mapNotNull { buildImageUrl(it.filePath, "w780") }
                    .filter { it != buildImageUrl(details?.backdropPath, "w780") }
                    .distinct().take(8)
            )
            enrichmentCache[cacheKey] = enrichment
            enrichment
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch TMDB enrichment: ${e.message}", e)
            null
        }
    }

    /**
     * Fetch localized episode metadata for given seasons.
     */
    suspend fun fetchEpisodeEnrichment(
        tmdbId: String,
        seasonNumbers: List<Int>,
        language: String = "en"
    ): Map<Pair<Int, Int>, TmdbEpisodeEnrichment> = withContext(Dispatchers.IO) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val cacheKey = "$tmdbId:${seasonNumbers.sorted().joinToString(",")}:$normalizedLanguage"
        episodeCache[cacheKey]?.let { return@withContext it }

        val numericId = tmdbId.toIntOrNull() ?: return@withContext emptyMap()
        val result = java.util.concurrent.ConcurrentHashMap<Pair<Int, Int>, TmdbEpisodeEnrichment>()

        // (six at a time: one after another, a series with thirty seasons took half a minute)
        val lanes = kotlinx.coroutines.sync.Semaphore(6)
        seasonNumbers.distinct().map { season -> async { lanes.withPermit {
            try {
                val response = tmdbApi.getTvSeasonDetails(numericId, season, apiKey, normalizedLanguage)
                response.body()?.episodes.orEmpty().forEach { ep ->
                    val epNum = ep.episodeNumber ?: return@forEach
                    result[season to epNum] = TmdbEpisodeEnrichment(
                        title = ep.name?.takeIf { it.isNotBlank() },
                        overview = ep.overview?.takeIf { it.isNotBlank() },
                        thumbnail = ep.stillPath?.takeIf { it.isNotBlank() }?.let { "https://image.tmdb.org/t/p/w500$it" },
                        airDate = ep.airDate?.takeIf { it.isNotBlank() },
                        runtimeMinutes = ep.runtime
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch TMDB season $season: ${e.message}")
            }
        } } }.awaitAll()

        if (result.isNotEmpty()) episodeCache[cacheKey] = result
        result
    }

    /**
     * Fetch "More Like This" recommendations.
     */
    suspend fun fetchRecommendations(
        tmdbId: String,
        mediaType: String,
        language: String = "en",
        maxItems: Int = 12
    ): List<TmdbMetaPreview> = withContext(Dispatchers.IO) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val tmdbType = if (mediaType == "tv" || mediaType == "series") "tv" else "movie"
        val cacheKey = "$tmdbId:$tmdbType:$normalizedLanguage:recs"
        recommendationsCache[cacheKey]?.let { return@withContext it }

        val numericId = tmdbId.toIntOrNull() ?: return@withContext emptyList()

        try {
            val recommendations = when (tmdbType) {
                "tv" -> tmdbApi.getTvRecommendations(numericId, apiKey, normalizedLanguage).body()
                else -> tmdbApi.getMovieRecommendations(numericId, apiKey, normalizedLanguage).body()
            }

            val languageCode = normalizedLanguage.substringBefore("-")
            // Neon Tokyo OS: like this one first, then what was popular with its viewers
            if (com.lumera.app.os.NeonOs.active) {
                val byMaker = HashMap<Int, String>()
                val ranked = osRankedLikeThis(numericId, tmdbType, normalizedLanguage, recommendations?.results.orEmpty(), byMaker)
                if (ranked.isNotEmpty()) {
                    // (the maker's own titles say whose they are under the poster, "Arrival · 2016
                    // · Denis Villeneuve": first in the row, they read as picked for no reason,
                    // critic film round 26)
                    val items = ranked.take(maxItems).mapNotNull { rec -> rec.toPreview(tmdbType)?.let { p -> byMaker[rec.id]?.let { who -> p.copy(role = who) } ?: p } }
                    recommendationsCache[cacheKey] = items
                    return@withContext items
                }
            }
            val rawResults = recommendations?.results.orEmpty().filter { it.id > 0 }.distinctBy { it.id }

            val sorted = rawResults.sortedWith(
                compareByDescending<TmdbRecommendationResult> {
                    it.originalLanguage?.equals(languageCode, ignoreCase = true) == true
                }.thenByDescending { it.voteCount ?: 0 }
                    .thenByDescending { it.voteAverage ?: 0.0 }
            )

            val filtered = sorted.filter { rec ->
                val localized = rec.originalLanguage?.equals(languageCode, ignoreCase = true) == true
                localized || (rec.voteCount ?: 0) >= 20 || (rec.voteAverage ?: 0.0) >= 6.0
            }.ifEmpty { sorted }

            val items = filtered.take(maxItems).mapNotNull { rec ->
                val title = rec.title?.takeIf { it.isNotBlank() }
                    ?: rec.name?.takeIf { it.isNotBlank() }
                    ?: rec.originalTitle?.takeIf { it.isNotBlank() }
                    ?: rec.originalName?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val recType = when (rec.mediaType?.trim()?.lowercase()) {
                    "tv" -> "series"
                    "movie" -> "movie"
                    else -> if (tmdbType == "tv") "series" else "movie"
                }

                TmdbMetaPreview(
                    tmdbId = rec.id,
                    type = recType,
                    name = title,
                    poster = buildImageUrl(rec.posterPath, "w500"),
                    backdrop = buildImageUrl(rec.backdropPath, "w1280"),
                    description = rec.overview?.takeIf { it.isNotBlank() },
                    releaseInfo = rec.releaseDate?.take(4) ?: rec.firstAirDate?.take(4),
                    rating = rec.voteAverage,
                    releaseDate = rec.releaseDate ?: rec.firstAirDate
                )
            }

            recommendationsCache[cacheKey] = items
            items
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch recommendations for $tmdbId: ${e.message}")
            emptyList()
        }
    }

    private fun TmdbRecommendationResult.toPreview(sourceType: String): TmdbMetaPreview? {
        val title = title?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: originalTitle?.takeIf { it.isNotBlank() }
            ?: originalName?.takeIf { it.isNotBlank() }
            ?: return null
        val recType = when (mediaType?.trim()?.lowercase()) {
            "tv" -> "series"
            "movie" -> "movie"
            else -> if (sourceType == "tv") "series" else "movie"
        }
        return TmdbMetaPreview(
            tmdbId = id,
            type = recType,
            name = title,
            poster = buildImageUrl(posterPath, "w500"),
            backdrop = buildImageUrl(backdropPath, "w1280"),
            description = overview?.takeIf { it.isNotBlank() },
            releaseInfo = releaseDate?.take(4) ?: firstAirDate?.take(4),
            rating = voteAverage,
            // (its whole first day, so a row knows one not out at home yet: the OS's ranked "More
            // like this" gave none, and "Dune: Part Three" stood at the film end with no chip,
            // critic film round 46)
            releaseDate = releaseDate ?: firstAirDate
        )
    }

    /**
     * Neon Tokyo OS: "More like this" ranked by how like this title each one is: its director's or
     * creator's other work, TMDB's recommendations in their own order and its similar titles, each
     * weighed by the genres it shares; what is barely known goes last. Sorted by votes alone the
     * row for Dune: Part Two was Thor, X-Men and Star Wars (critic film round 22).
     */
    private suspend fun osRankedLikeThis(
        id: Int,
        tmdbType: String,
        language: String,
        recommended: List<TmdbRecommendationResult>,
        /** Filled with the maker's name for each of the maker's titles that lead the row. */
        byMaker: MutableMap<Int, String> = HashMap()
    ): List<TmdbRecommendationResult> = coroutineScope {
        val tv = tmdbType == "tv"
        val similarD = async { runCatching { (if (tv) tmdbApi.getTvSimilar(id, apiKey, language) else tmdbApi.getMovieSimilar(id, apiKey, language)).body()?.results.orEmpty() }.getOrDefault(emptyList()) }
        val detailsD = async { runCatching { (if (tv) tmdbApi.getTvDetails(id, apiKey, language) else tmdbApi.getMovieDetails(id, apiKey, language)).body() }.getOrNull() }
        val makersD = async {
            runCatching {
                if (tv) emptyList()
                else tmdbApi.getMovieCredits(id, apiKey, language).body()?.crew.orEmpty()
                    .filter { it.job == "Director" && it.id != null }.map { it.id!! to it.name.orEmpty() }.distinctBy { it.first }.take(2)
            }.getOrDefault(emptyList())
        }
        val details = detailsD.await()
        val genres = details?.genres.orEmpty().map { it.id }.toSet()
        val makers = (makersD.await() + details?.createdBy.orEmpty().filter { it.id != null }.map { it.id!! to it.name.orEmpty() })
            .distinctBy { it.first }.take(2)
        val madeBy = makers.map { (person, who) ->
            async {
                runCatching {
                    tmdbApi.getPersonCombinedCredits(person, apiKey, language).body()?.crew.orEmpty()
                        .filter { it.id != id && (if (tv) it.job == "Creator" && it.mediaType == "tv" else it.job == "Director" && it.mediaType == "movie") }
                        .map { it to who }
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
        val made = madeBy.map { it.first }
        val similar = similarD.await()

        val score = HashMap<Int, Double>()
        val pick = HashMap<Int, TmdbRecommendationResult>()
        fun shared(ids: List<Int>?): Double {
            if (genres.isEmpty() || ids.isNullOrEmpty()) return 0.0
            val both = ids.count { it in genres }
            return both.toDouble() / (genres.size + ids.size - both).coerceAtLeast(1)
        }
        fun add(r: TmdbRecommendationResult, base: Double) {
            if (r.id <= 0 || r.id == id) return
            pick.putIfAbsent(r.id, r)
            score[r.id] = (score[r.id] ?: 0.0) + base
        }
        recommended.forEachIndexed { i, r -> add(r, 1.0 - i / 40.0) }
        similar.forEachIndexed { i, r -> add(r, 0.6 - i / 60.0) }
        // The maker's best known other titles lead the row, by votes (critic film round 23: at
        // +1.1 they sank under TMDB's first picks, X-Men above Arrival and no Sicario at all)
        val today = java.time.LocalDate.now().toString()
        val leading = made.distinctBy { it.id }
            .filter { !it.posterPath.isNullOrBlank() && (it.voteCount ?: 0) >= 500 && (it.releaseDate ?: it.firstAirDate ?: "9999") <= today }
            .sortedByDescending { it.voteCount ?: 0 }
            // (six: the page leaves out what its collection's own row shows, so for Dune: Part
            // Two the first Dune went and four were left, Enemy missing, critic film round 25)
            .take(6)
            // (all five ahead of anything ranked by fit: at 3.0 down, Episode III, picked by TMDB
            // twice over, still came before Arrival, critic film round 24)
            .mapIndexed { i, c -> c.id to 10.0 - i * 0.1 }
            .toMap()
        madeBy.forEach { (c, who) -> if (c.id in leading && who.isNotBlank() && c.id !in byMaker) byMaker[c.id] = who }
        made.distinctBy { it.id }.forEach { c ->
            add(
                TmdbRecommendationResult(
                    id = c.id, title = c.title, name = c.name, mediaType = c.mediaType,
                    originalLanguage = c.originalLanguage, posterPath = c.posterPath, backdropPath = c.backdropPath,
                    overview = c.overview, releaseDate = c.releaseDate, firstAirDate = c.firstAirDate,
                    voteAverage = c.voteAverage, voteCount = c.voteCount, genreIds = c.genreIds
                ),
                leading[c.id] ?: 1.1
            )
        }
        // (a pick that shares not even the title's first genre sinks: "Science Fiction" for Dune)
        val primary = details?.genres?.firstOrNull()?.id
        val firstPass = pick.values
            .filter { !it.posterPath.isNullOrBlank() }
            .map { r ->
                val votes = r.voteCount ?: 0
                val known = if (votes < 150) -0.6 else if (votes < 500) -0.3 else 0.0
                val liked = if ((r.voteAverage ?: 0.0) >= 7.2) 0.2 else 0.0
                val offGenre = if (primary != null && r.id !in leading && r.genreIds != null && primary !in r.genreIds) -0.5 else 0.0
                r to (score[r.id] ?: 0.0) + 1.2 * shared(r.genreIds) + known + liked + offGenre
            }
            .sortedByDescending { it.second }
        // (a chapter of another franchise sinks, not by the title's makers: Star Wars: Episode
        // III, picked by TMDB twice over for its genres, stood among Villeneuve's films for Dune:
        // Part Two (critic film round 53), then X-Men: Days of Future Past, ten years old, round
        // 54; the first picks' own pages asked once, in one go, for the franchise they are in)
        val ownSaga = details?.belongsToCollection?.id
        val sunk: Set<Int> = if (tv) emptySet() else firstPass
            .asSequence()
            .map { it.first }
            .filter { it.id !in leading && (it.mediaType == null || it.mediaType == "movie") }
            // (twelve pages asked for one row: not on the TCL)
            .take(if (com.lumera.app.os.NeonOs.box) 12 else 0)
            .toList()
            .map { r ->
                async {
                    val saga = runCatching { tmdbApi.getMovieDetails(r.id, apiKey, language).body()?.belongsToCollection?.id }.getOrNull()
                    r.id.takeIf { saga != null && saga != ownSaga }
                }
            }
            .awaitAll()
            .filterNotNull()
            .toSet()
        firstPass
            .map { (r, v) -> r to if (r.id in sunk) v - 0.9 else v }
            .sortedByDescending { it.second }
            .also { list -> Log.i(TAG, "like this $id: " + list.take(6).joinToString { "${it.first.title ?: it.first.name} ${"%.2f".format(it.second)}" }) }
            .map { it.first }
    }

    /**
     * Fetch all movies in a collection, ordered by release date.
     */
    /**
     * Neon Tokyo OS: the streaming services a title is on in [region] (subscription, then free
     * ones), by their own names, most watched first; empty when TMDB has none for it there.
     */
    suspend fun fetchStreamingOn(
        tmdbId: String,
        mediaType: String,
        region: String = "SE"
    ): List<String> = withContext(Dispatchers.IO) {
        val id = tmdbId.toIntOrNull() ?: return@withContext emptyList()
        runCatching {
            val body = (if (mediaType == "tv" || mediaType == "series") tmdbApi.getTvWatchProviders(id, apiKey)
                else tmdbApi.getMovieWatchProviders(id, apiKey)).body()
            val there = body?.results?.get(region) ?: return@runCatching emptyList<String>()
            (there.flatrate.orEmpty().sortedBy { it.displayPriority ?: 99 } +
                there.free.orEmpty().sortedBy { it.displayPriority ?: 99 } +
                there.ads.orEmpty().sortedBy { it.displayPriority ?: 99 })
                .mapNotNull { it.providerName?.let(::osServiceName) }
                .distinct()
        }.getOrDefault(emptyList())
    }

    /**
     * Neon Tokyo OS: the scenes a film keeps in its credits, from its TMDB keywords
     * ("duringcreditsstinger", "aftercreditsstinger"); null when TMDB could not be asked.
     */
    suspend fun fetchCreditsScenes(tmdbId: String): com.lumera.app.os.OsCreditsScenes? = withContext(Dispatchers.IO) {
        val id = tmdbId.toIntOrNull() ?: return@withContext null
        creditsScenesCache[id]?.let { return@withContext it }
        runCatching {
            val words = tmdbApi.getMovieKeywords(id, apiKey).body()?.keywords.orEmpty()
            com.lumera.app.os.OsCreditsScenes.of(words.mapNotNull { it.id }, words.mapNotNull { it.name })
                .also { creditsScenesCache[id] = it }
        }.getOrNull()
    }

    private val creditsScenesCache = java.util.concurrent.ConcurrentHashMap<Int, com.lumera.app.os.OsCreditsScenes>()

    suspend fun fetchCollection(
        collectionId: Int,
        language: String = "en"
    ): List<TmdbMetaPreview> = withContext(Dispatchers.IO) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val cacheKey = "$collectionId:$normalizedLanguage:collection"
        collectionCache[cacheKey]?.let { return@withContext it }

        try {
            val collection = tmdbApi.getCollectionDetails(collectionId, apiKey, normalizedLanguage).body()
            val parts = collection?.parts.orEmpty().distinctBy { it.id }.sortedBy { it.releaseDate ?: "9999" }

            val items = parts.mapNotNull { part ->
                val title = part.title ?: return@mapNotNull null
                TmdbMetaPreview(
                    tmdbId = part.id,
                    type = "movie",
                    name = title,
                    poster = buildImageUrl(part.posterPath, "w500"),
                    backdrop = buildImageUrl(part.backdropPath, "w1280"),
                    description = part.overview?.takeIf { it.isNotBlank() },
                    releaseInfo = part.releaseDate?.take(4),
                    rating = part.voteAverage,
                    releaseDate = part.releaseDate
                )
            }

            collectionCache[cacheKey] = items
            items
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch collection $collectionId: ${e.message}")
            emptyList()
        }
    }

    /** A film's first day to stream (TMDB's digital day: Sweden's, the US', anywhere's), or null. */
    suspend fun streamDay(tmdbId: Int): java.time.LocalDate? = withContext(Dispatchers.IO) {
        val releases = runCatching { tmdbApi.getMovieReleaseDates(tmdbId, apiKey).body()?.results }.getOrNull().orEmpty()
        com.lumera.app.os.OsComingSoon.streamDay(
            releases.associate { c -> (c.iso31661 ?: "") to c.releaseDates.orEmpty().map { d -> (d.type ?: 0) to d.releaseDate } }
        )
    }

    private val titleHitCache = java.util.concurrent.ConcurrentHashMap<String, Optional<TmdbTitleHit>>()

    /**
     * A guide programme as a film or series, by its name written as both write it ("Dune: Part
     * Two" and "DUNE - Part Two (2024)"), the best known if several share it; null for a news
     * show or a match, which no title fits whole, or a title too little known to be the one.
     */
    suspend fun findTitle(name: String): TmdbTitleHit? = withContext(Dispatchers.IO) {
        val key = com.lumera.app.livetv.osTitleKey(name)
        if (key.length < 3) return@withContext null
        titleHitCache[key]?.let { return@withContext it.orElse(null) }
        val hit = runCatching {
            tmdbApi.searchMulti(apiKey, name.replace(Regex("""\((19|20)\d\d\)"""), " ").trim(), "en-US").body()?.results.orEmpty()
                .asSequence()
                .filter { it.mediaType == "movie" || it.mediaType == "tv" }
                .filter { r -> com.lumera.app.livetv.osTitleKey(r.title ?: r.name ?: "") == key && (r.voteCount ?: 0) >= 50 }
                .maxByOrNull { it.voteCount ?: 0 }
                ?.let { r ->
                    TmdbTitleHit(
                        tmdbId = r.id,
                        type = if (r.mediaType == "tv") "series" else "movie",
                        name = (r.title ?: r.name).orEmpty().trim(),
                        poster = buildImageUrl(r.posterPath, "w342"),
                        background = buildImageUrl(r.backdropPath, "w1280")
                    )
                }
        }.getOrElse { e -> Log.w(TAG, "findTitle($name) failed: ${e.message}"); return@withContext null }
        titleHitCache[key] = Optional.ofNullable(hit)
        hit
    }

    /**
     * The people whose name fits a search, for the OS search's People line: only the known ones
     * with a face (search/person lists hundreds of namesakes), and only where a word of the name
     * starts with what was typed ("dune" finds no "Kirsten Dunst").
     */
    suspend fun searchPeople(query: String, limit: Int = 5): List<TmdbPersonHit> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 3) return@withContext emptyList()
        val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        runCatching {
            tmdbApi.searchPerson(apiKey, q, "en-US").body()?.results.orEmpty()
                .asSequence()
                .filter { !it.profilePath.isNullOrBlank() && !it.name.isNullOrBlank() && (it.popularity ?: 0.0) >= 2.0 }
                .filter { r ->
                    val parts = r.name!!.lowercase().split(Regex("[\\s.\\-']+"))
                    words.all { w -> parts.any { it.startsWith(w) } }
                }
                .sortedByDescending { it.popularity ?: 0.0 }
                .take(limit)
                .map { r ->
                    TmdbPersonHit(
                        tmdbId = r.id,
                        name = r.name!!.trim(),
                        photo = buildImageUrl(r.profilePath, "w185"),
                        department = r.knownForDepartment?.trim()?.takeIf { it.isNotEmpty() },
                        knownFor = r.knownFor.orEmpty().firstNotNullOfOrNull { (it.title ?: it.name)?.trim()?.takeIf { t -> t.isNotEmpty() } },
                        knownForTitles = r.knownFor.orEmpty()
                            .mapNotNull { (it.title ?: it.name)?.substringBefore(':')?.trim()?.takeIf { t -> t.isNotEmpty() } }
                            .distinct()
                            .take(3)
                    )
                }
                .toList()
        }.getOrDefault(emptyList())
    }

    /**
     * Fetch person detail with filmography.
     */
    suspend fun fetchPersonDetail(
        personId: Int,
        language: String = "en"
    ): TmdbPersonDetail? = withContext(Dispatchers.IO) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val cacheKey = "$personId:$normalizedLanguage"
        personCache[cacheKey]?.let { return@withContext it }

        try {
            val (person, credits) = coroutineScope {
                val personDeferred = async {
                    tmdbApi.getPersonDetails(personId, apiKey, normalizedLanguage).body()
                }
                val creditsDeferred = async {
                    tmdbApi.getPersonCombinedCredits(personId, apiKey, normalizedLanguage).body()
                }
                Pair(personDeferred.await(), creditsDeferred.await())
            }

            if (person == null) return@withContext null

            // English fallback for empty biography
            val biography = if (person.biography.isNullOrBlank() && normalizedLanguage != "en") {
                runCatching { tmdbApi.getPersonDetails(personId, apiKey, "en").body()?.biography }.getOrNull()
            } else {
                person.biography
            }?.takeIf { it.isNotBlank() }

            val preferCrew = person.knownForDepartment?.trim()?.lowercase()?.let {
                it.isNotBlank() && it != "acting" && it != "actors"
            } ?: false

            val movieCredits = mapCredits(credits?.cast.orEmpty(), credits?.crew.orEmpty(), "movie", preferCrew)
            val tvCredits = mapCredits(credits?.cast.orEmpty(), credits?.crew.orEmpty(), "tv", preferCrew)

            val detail = TmdbPersonDetail(
                tmdbId = person.id,
                name = person.name ?: "Unknown",
                biography = biography,
                birthday = person.birthday?.takeIf { it.isNotBlank() },
                deathday = person.deathday?.takeIf { it.isNotBlank() },
                placeOfBirth = person.placeOfBirth?.takeIf { it.isNotBlank() },
                profilePhoto = buildImageUrl(person.profilePath, "w500"),
                knownFor = person.knownForDepartment?.takeIf { it.isNotBlank() },
                movieCredits = movieCredits,
                tvCredits = tvCredits
            )
            personCache[cacheKey] = detail
            detail
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch person detail: ${e.message}", e)
            null
        }
    }

    /**
     * Fetch trailers/videos for a title.
     */
    suspend fun fetchVideos(
        tmdbId: String,
        mediaType: String,
        language: String = "en"
    ): List<TmdbVideoInfo> = withContext(Dispatchers.IO) {
        val numericId = tmdbId.toIntOrNull() ?: return@withContext emptyList()
        val tmdbType = if (mediaType == "tv" || mediaType == "series") "tv" else "movie"
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val kept = "$numericId:$tmdbType:$normalizedLanguage"
        if (com.lumera.app.os.NeonOs.active) videosCache[kept]?.let { return@withContext it }

        try {
            val response = when (tmdbType) {
                "tv" -> tmdbApi.getTvVideos(numericId, apiKey, normalizedLanguage)
                else -> tmdbApi.getMovieVideos(numericId, apiKey, normalizedLanguage)
            }
            val results = response.body()?.results.orEmpty()

            // Prioritize: official trailers > trailers > teasers > others
            results
                .filter { it.site.equals("YouTube", ignoreCase = true) && !it.key.isNullOrBlank() }
                .distinctBy { it.key }
                .sortedWith(
                    compareByDescending<TmdbVideoResult> { it.official == true }
                        .thenByDescending { it.type.equals("Trailer", ignoreCase = true) }
                        .thenByDescending { it.type.equals("Teaser", ignoreCase = true) }
                        .thenByDescending { it.size ?: 0 }
                )
                .map { video ->
                    TmdbVideoInfo(
                        name = video.name ?: "Trailer",
                        key = video.key!!,
                        type = video.type ?: "Video",
                        thumbnail = "https://img.youtube.com/vi/${video.key}/hqdefault.jpg",
                        publishedAt = video.publishedAt,
                        official = video.official == true
                    )
                }
                .also { if (response.isSuccessful) videosCache[kept] = it }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch videos for $tmdbId: ${e.message}")
            emptyList()
        }
    }

    /**
     * Fetch the best single trailer key (YouTube video ID) for a title.
     * Tries the preferred language first, falls back to English.
     * Only considers trailers and teasers, ranked by: trailer > teaser, official first, larger size, newest.
     */
    suspend fun fetchBestTrailerKey(
        tmdbId: String,
        mediaType: String,
        language: String = "en"
    ): TmdbVideoInfo? = withContext(Dispatchers.IO) {
        val numericId = tmdbId.toIntOrNull() ?: return@withContext null
        val tmdbType = if (mediaType == "tv" || mediaType == "series") "tv" else "movie"
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val kept = "$numericId:$tmdbType:$normalizedLanguage"
        if (com.lumera.app.os.NeonOs.active) trailerCache[kept]?.let { return@withContext it.orElse(null) }

        try {
            // Try preferred language first
            val localizedResult = fetchAndRankTrailers(numericId, tmdbType, normalizedLanguage)
            if (localizedResult != null) return@withContext localizedResult.also { trailerCache[kept] = Optional.of(it) }

            // Fallback to English if different
            if (!normalizedLanguage.equals("en", ignoreCase = true) && !normalizedLanguage.startsWith("en-")) {
                val englishResult = fetchAndRankTrailers(numericId, tmdbType, "en-US")
                if (englishResult != null) return@withContext englishResult.also { trailerCache[kept] = Optional.of(it) }
            }

            // (it has none, and that was the answer: the page asked again and waited for it)
            trailerCache[kept] = Optional.empty()
            null
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch best trailer for $tmdbId: ${e.message}")
            null
        }
    }

    private suspend fun fetchAndRankTrailers(tmdbId: Int, tmdbType: String, language: String): TmdbVideoInfo? {
        val response = when (tmdbType) {
            "tv" -> tmdbApi.getTvVideos(tmdbId, apiKey, language)
            else -> tmdbApi.getMovieVideos(tmdbId, apiKey, language)
        }
        if (com.lumera.app.os.NeonOs.active && !response.isSuccessful) throw java.io.IOException("no answer, ${response.code()}")
        val results = response.body()?.results.orEmpty()

        return results
            .filter { it.site.equals("YouTube", ignoreCase = true) && !it.key.isNullOrBlank() }
            .filter {
                val t = it.type?.trim()?.lowercase()
                t == "trailer" || t == "teaser"
            }
            .sortedWith(
                compareBy<TmdbVideoResult> { if (it.type.equals("Trailer", ignoreCase = true)) 0 else 1 }
                    .thenBy { if (it.official == true) 0 else 1 }
                    .thenByDescending { it.size ?: 0 }
            )
            .firstOrNull()
            ?.let { video ->
                TmdbVideoInfo(
                    name = video.name ?: "Trailer",
                    key = video.key!!,
                    type = video.type ?: "Trailer",
                    thumbnail = "https://img.youtube.com/vi/${video.key}/hqdefault.jpg"
                )
            }
    }

    /**
     * Fetch company or network detail.
     */
    suspend fun fetchEntityDetail(
        entityId: Int,
        kind: String // "company" or "network"
    ): TmdbEntityDetail? = withContext(Dispatchers.IO) {
        if (com.lumera.app.os.NeonOs.active) entityCache["$kind:$entityId"]?.let { return@withContext it }
        askEntityDetail(entityId, kind)?.also { entityCache["$kind:$entityId"] = it }
    }

    private suspend fun askEntityDetail(entityId: Int, kind: String): TmdbEntityDetail? = withContext(Dispatchers.IO) {
        try {
            if (kind == "network") {
                val resp = tmdbApi.getNetworkDetails(entityId, apiKey).body() ?: return@withContext null
                TmdbEntityDetail(
                    tmdbId = resp.id, kind = kind, name = resp.name ?: "Unknown",
                    logo = buildImageUrl(resp.logoPath, "w500"),
                    originCountry = resp.originCountry?.takeIf { it.isNotBlank() },
                    headquarters = resp.headquarters?.takeIf { it.isNotBlank() },
                    description = null
                )
            } else {
                val resp = tmdbApi.getCompanyDetails(entityId, apiKey).body() ?: return@withContext null
                TmdbEntityDetail(
                    tmdbId = resp.id, kind = kind, name = resp.name ?: "Unknown",
                    logo = buildImageUrl(resp.logoPath, "w500"),
                    originCountry = resp.originCountry?.takeIf { it.isNotBlank() },
                    headquarters = resp.headquarters?.takeIf { it.isNotBlank() },
                    description = resp.description?.takeIf { it.isNotBlank() }
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch $kind detail $entityId: ${e.message}", e)
            null
        }
    }

    /**
     * Fetch discover results for a company or network, and how many pages there are ([NO_ANSWER]
     * when TMDB didn't say: not the same as none left).
     */
    suspend fun fetchDiscover(
        entityId: Int,
        kind: String,
        mediaType: String,
        sortBy: String,
        page: Int = 1,
        voteCountGte: Int? = null,
        dateLte: String? = null,
        language: String = "en"
    ): Pair<List<TmdbMetaPreview>, Int> = withContext(Dispatchers.IO) {
        val kept = "$entityId:$kind:$mediaType:$sortBy:$page:$voteCountGte:$dateLte:$language"
        if (com.lumera.app.os.NeonOs.active) discoverCache[kept]?.let { return@withContext it }
        try {
            val normalizedLanguage = normalizeTmdbLanguage(language)
            val resp = if (mediaType == "movie") {
                tmdbApi.discoverMovies(
                    apiKey = apiKey, language = normalizedLanguage, page = page,
                    sortBy = sortBy, withCompanies = entityId.toString(),
                    releaseDateLte = dateLte, voteCountGte = voteCountGte
                ).body()
            } else {
                tmdbApi.discoverTv(
                    apiKey = apiKey, language = normalizedLanguage, page = page,
                    sortBy = sortBy,
                    withCompanies = if (kind == "company") entityId.toString() else null,
                    withNetworks = if (kind == "network") entityId.toString() else null,
                    firstAirDateLte = dateLte, voteCountGte = voteCountGte
                ).body()
            }
            val items = resp?.results?.mapNotNull { r ->
                val title = (if (mediaType == "tv") r.name ?: r.title else r.title ?: r.name) ?: return@mapNotNull null
                val poster = buildImageUrl(r.posterPath, "w500") ?: return@mapNotNull null
                val year = if (mediaType == "tv") r.firstAirDate?.take(4) else r.releaseDate?.take(4)
                TmdbMetaPreview(
                    tmdbId = r.id, type = if (mediaType == "tv") "series" else "movie",
                    name = title, poster = poster,
                    backdrop = buildImageUrl(r.backdropPath, "w1280"),
                    description = r.overview?.takeIf { it.isNotBlank() },
                    releaseInfo = year, rating = r.voteAverage
                )
            } ?: emptyList()
            Pair(items, resp?.totalPages ?: NO_ANSWER).also { if (it.second != NO_ANSWER) discoverCache[kept] = it }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to discover $mediaType for $kind $entityId: ${e.message}")
            Pair(emptyList(), NO_ANSWER)
        }
    }

    /**
     * Neon Tokyo OS: the best known titles of [genreIds] (all of them), from [fromYear] to
     * [toYear], films no longer than [maxMinutes]: what a search said as a wish finds.
     */
    suspend fun discoverWish(
        series: Boolean,
        genreIds: List<Int>,
        fromYear: Int?,
        toYear: Int?,
        maxMinutes: Int?
    ): List<TmdbMetaPreview> = withContext(Dispatchers.IO) {
        try {
            val genres = genreIds.distinct().joinToString(",").ifEmpty { null }
            val resp = if (!series) tmdbApi.discoverWishMovies(
                apiKey = apiKey, genres = genres,
                from = fromYear?.let { "$it-01-01" }, to = toYear?.let { "$it-12-31" },
                maxMinutes = maxMinutes, minMinutes = if (maxMinutes != null) 60 else null
            ).body() else tmdbApi.discoverWishTv(
                apiKey = apiKey, genres = genres,
                from = fromYear?.let { "$it-01-01" }, to = toYear?.let { "$it-12-31" }
            ).body()
            resp?.results.orEmpty().mapNotNull { r ->
                val title = (if (series) r.name ?: r.title else r.title ?: r.name) ?: return@mapNotNull null
                val poster = buildImageUrl(r.posterPath, "w500") ?: return@mapNotNull null
                TmdbMetaPreview(
                    tmdbId = r.id, type = if (series) "series" else "movie",
                    name = title, poster = poster,
                    backdrop = buildImageUrl(r.backdropPath, "w1280"),
                    description = r.overview?.takeIf { it.isNotBlank() },
                    releaseInfo = (if (series) r.firstAirDate else r.releaseDate)?.take(4),
                    rating = r.voteAverage,
                    votes = r.voteCount ?: 0
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to find the wish: ${e.message}")
            emptyList()
        }
    }

    // ── Private helpers ──

    /** "Paul Atreides" from "Paul Atreides (voice)"; nothing for themselves or no name. */
    private fun roleOf(raw: String?): String? {
        val r = raw?.substringBefore(" (")?.substringBefore(" / ")?.trim().orEmpty()
        if (r.isEmpty()) return null
        if (r.lowercase() in setOf("self", "himself", "herself", "themselves")) return null
        return r
    }

    private fun mapCredits(
        cast: List<TmdbPersonCreditCast>,
        crew: List<TmdbPersonCreditCrew>,
        targetType: String,
        preferCrew: Boolean
    ): List<TmdbMetaPreview> {
        val seenIds = mutableSetOf<Int>()

        val castCredits = cast
            .filter { it.mediaType == targetType && it.posterPath != null }
            .sortedByDescending { it.voteAverage ?: 0.0 }
            .mapNotNull { credit ->
                if (!seenIds.add(credit.id)) return@mapNotNull null
                val title = (if (targetType == "tv") credit.name ?: credit.title else credit.title ?: credit.name)
                    ?: return@mapNotNull null
                val year = if (targetType == "tv") credit.firstAirDate?.take(4) else credit.releaseDate?.take(4)
                TmdbMetaPreview(
                    tmdbId = credit.id,
                    type = if (targetType == "tv") "series" else "movie",
                    name = title,
                    poster = buildImageUrl(credit.posterPath, "w500"),
                    backdrop = buildImageUrl(credit.backdropPath, "w1280"),
                    description = credit.overview?.takeIf { it.isNotBlank() },
                    releaseInfo = year,
                    rating = credit.voteAverage,
                    votes = credit.voteCount ?: 0,
                    billing = credit.order,
                    role = roleOf(credit.character)
                )
            }

        val crewSeenIds = mutableSetOf<Int>()
        val crewCredits = crew
            .filter { it.mediaType == targetType && it.posterPath != null }
            .sortedByDescending { it.voteAverage ?: 0.0 }
            .mapNotNull { credit ->
                if (!crewSeenIds.add(credit.id)) return@mapNotNull null
                val title = (if (targetType == "tv") credit.name ?: credit.title else credit.title ?: credit.name)
                    ?: return@mapNotNull null
                val year = if (targetType == "tv") credit.firstAirDate?.take(4) else credit.releaseDate?.take(4)
                TmdbMetaPreview(
                    tmdbId = credit.id,
                    type = if (targetType == "tv") "series" else "movie",
                    name = title,
                    poster = buildImageUrl(credit.posterPath, "w500"),
                    backdrop = buildImageUrl(credit.backdropPath, "w1280"),
                    description = credit.overview?.takeIf { it.isNotBlank() },
                    releaseInfo = year,
                    rating = credit.voteAverage,
                    votes = credit.voteCount ?: 0,
                    role = roleOf(credit.job)
                )
            }

        return when {
            preferCrew && crewCredits.isNotEmpty() -> crewCredits
            castCredits.isNotEmpty() -> castCredits
            else -> crewCredits
        }
    }

    private fun buildImageUrl(path: String?, size: String): String? {
        val clean = path?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return "https://image.tmdb.org/t/p/$size$clean"
    }

    private fun normalizeTmdbLanguage(language: String?): String {
        val raw = language?.trim()?.takeIf { it.isNotBlank() }?.replace('_', '-') ?: return "en"
        val normalized = raw.split("-").let { parts ->
            if (parts.size == 2) "${parts[0].lowercase(Locale.US)}-${parts[1].uppercase(Locale.US)}"
            else raw.lowercase(Locale.US)
        }
        return when (normalized) {
            "es-419" -> "es-MX"
            else -> normalized
        }
    }

    private fun selectBestLocalizedImagePath(images: List<TmdbImage>, normalizedLanguage: String): String? {
        if (images.isEmpty()) return null
        val languageCode = normalizedLanguage.substringBefore("-")
        val regionCode = normalizedLanguage.substringAfter("-", "").uppercase(Locale.US).takeIf { it.length == 2 }
            ?: DEFAULT_LANGUAGE_REGIONS[languageCode]
        return images.sortedWith(
            compareByDescending<TmdbImage> { it.iso6391 == languageCode && it.iso31661 == regionCode }
                .thenByDescending { it.iso6391 == languageCode && it.iso31661 == null }
                .thenByDescending { it.iso6391 == languageCode }
                .thenByDescending { it.iso6391 == "en" }
                .thenByDescending { it.iso6391 == null }
        ).firstOrNull()?.filePath
    }

    private fun preferredRegions(normalizedLanguage: String): List<String> {
        val fromLanguage = normalizedLanguage.substringAfter("-", "").uppercase(Locale.US).takeIf { it.length == 2 }
        return buildList {
            if (!fromLanguage.isNullOrBlank()) add(fromLanguage)
            add("US")
            add("GB")
        }.distinct()
    }

    private fun selectMovieAgeRating(countries: List<TmdbMovieReleaseDateCountry>, normalizedLanguage: String): String? {
        val preferred = preferredRegions(normalizedLanguage)
        val byRegion = countries.associateBy { it.iso31661?.uppercase(Locale.US) }
        preferred.forEach { region ->
            val rating = byRegion[region]?.releaseDates.orEmpty()
                .mapNotNull { it.certification?.trim() }
                .firstOrNull { it.isNotBlank() && !osUnrated(it) }
            if (!rating.isNullOrBlank()) return rating
        }
        return countries.asSequence()
            .flatMap { it.releaseDates.orEmpty().asSequence() }
            .mapNotNull { it.certification?.trim() }
            .firstOrNull { it.isNotBlank() && !osUnrated(it) }
    }

    // Neon Tokyo OS: "NR" (not rated yet) is no rating: beside "In cinemas 8 Jan" its box read as
    // a verdict, critic film round 44; left out as the IMDb badge is
    private fun osUnrated(rating: String): Boolean =
        com.lumera.app.os.NeonOs.active && rating.uppercase(Locale.US) in setOf("NR", "UR", "NOT RATED", "UNRATED")

    private fun selectTvAgeRating(ratings: List<TmdbTvContentRatingItem>, normalizedLanguage: String): String? {
        val preferred = preferredRegions(normalizedLanguage)
        val byRegion = ratings.associateBy { it.iso31661?.uppercase(Locale.US) }
        preferred.forEach { region ->
            val rating = byRegion[region]?.rating?.trim()
            if (!rating.isNullOrBlank() && !osUnrated(rating)) return rating
        }
        return ratings.mapNotNull { it.rating?.trim() }.firstOrNull { it.isNotBlank() && !osUnrated(it) }
    }

    companion object {
        /** [fetchDiscover]'s number of pages when TMDB gave no answer. */
        const val NO_ANSWER = -1
        private val DEFAULT_LANGUAGE_REGIONS = mapOf("pt" to "PT", "es" to "ES")
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
