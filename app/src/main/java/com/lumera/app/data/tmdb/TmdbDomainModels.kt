package com.lumera.app.data.tmdb

/**
 * Enriched metadata from TMDB for a movie or TV show.
 */
data class TmdbEnrichment(
    val localizedTitle: String?,
    val description: String?,
    val genres: List<String>,
    val backdrop: String?,
    val logo: String?,
    val poster: String?,
    val directorMembers: List<TmdbCastInfo>,
    val writerMembers: List<TmdbCastInfo>,
    val castMembers: List<TmdbCastInfo>,
    val releaseInfo: String?,
    val rating: Double?,
    val runtimeMinutes: Int?,
    val productionCompanies: List<TmdbCompanyInfo>,
    val networks: List<TmdbCompanyInfo>,
    val ageRating: String?,
    val status: String?,
    val countries: List<String>?,
    val language: String?,
    val collectionId: Int?,
    val collectionName: String?,
    /** A series' seasons as TMDB counts them; null for a film. */
    val seasons: Int? = null,
    /** Neon Tokyo OS: more of the title's wide pictures, the ones with no words on them first. */
    val stills: List<String> = emptyList()
)

/**
 * Episode-level enrichment from TMDB.
 */
data class TmdbEpisodeEnrichment(
    val title: String?,
    val overview: String?,
    val thumbnail: String?,
    val airDate: String?,
    val runtimeMinutes: Int?
)

/**
 * Cast/crew member info.
 */
data class TmdbCastInfo(
    val name: String,
    val character: String?,
    val photo: String?,
    val tmdbId: Int?
)

/**
 * Production company or network info.
 */
data class TmdbCompanyInfo(
    val name: String,
    val logo: String?,
    val tmdbId: Int?
)

/**
 * Minimal preview for recommendations, collections, and filmographies.
 */
data class TmdbMetaPreview(
    val tmdbId: Int,
    val type: String,
    val name: String,
    val poster: String?,
    val backdrop: String?,
    val description: String?,
    val releaseInfo: String?,
    val rating: Double?,
    /** How many have rated it (a person's best-known work first on their page); 0 when unknown. */
    val votes: Int = 0,
    /** On a person's page: their place in its cast, 0 the lead; null when not said. */
    val billing: Int? = null,
    /** On a person's page: who they played in it, or their job on it ("Paul Atreides", "Director"). */
    val role: String? = null,
    /** Its whole first day ("2026-12-18"), where the row needs to know if it is out yet. */
    val releaseDate: String? = null
)

/**
 * Person detail with filmography.
 */
data class TmdbPersonDetail(
    val tmdbId: Int,
    val name: String,
    val biography: String?,
    val birthday: String?,
    val deathday: String?,
    val placeOfBirth: String?,
    val profilePhoto: String?,
    val knownFor: String?,
    val movieCredits: List<TmdbMetaPreview>,
    val tvCredits: List<TmdbMetaPreview>
)

/** A person a search found: their face, what they do and what they are best known for. */
data class TmdbPersonHit(
    val tmdbId: Int,
    val name: String,
    val photo: String?,
    val department: String?,
    val knownFor: String?,
    /** Up to three of their best known titles, short ("Spider-Man", not its subtitle). */
    val knownForTitles: List<String> = emptyList()
)

/**
 * Company/Network detail with discover rails.
 */
data class TmdbEntityDetail(
    val tmdbId: Int,
    val kind: String, // "company" or "network"
    val name: String,
    val logo: String?,
    val originCountry: String?,
    val headquarters: String?,
    val description: String?
)

data class TmdbDiscoverRail(
    val mediaType: String, // "movie" or "tv"
    val railType: String, // "popular", "top_rated", "recent"
    val items: List<TmdbMetaPreview>,
    val currentPage: Int = 1,
    val hasMore: Boolean = false
)

/**
 * Video/trailer info.
 */
data class TmdbVideoInfo(
    val name: String,
    val key: String,
    val type: String,
    val thumbnail: String,
    /** When it came out, as TMDB has it ("2024-02-15T17:00:13.000Z"), for the card's second line. */
    val publishedAt: String? = null,
    /** Put out by the studio itself. */
    val official: Boolean = false
)

/** A guide programme found as a film or series: what its page opens with. */
data class TmdbTitleHit(
    val tmdbId: Int,
    /** "movie" or "series", as the app's pages take it. */
    val type: String,
    val name: String,
    val poster: String?,
    val background: String?
)
