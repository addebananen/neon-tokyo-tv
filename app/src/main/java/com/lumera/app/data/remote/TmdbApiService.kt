package com.lumera.app.data.remote

import com.lumera.app.data.model.tmdb.*
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface TmdbApiService {

    // ── ID Lookups ──

    @GET("find/{external_id}")
    suspend fun findByExternalId(
        @Path("external_id") externalId: String,
        @Query("api_key") apiKey: String,
        @Query("external_source") externalSource: String = "imdb_id"
    ): Response<TmdbFindResponse>

    @GET("movie/{movie_id}/external_ids")
    suspend fun getMovieExternalIds(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbExternalIdsResponse>

    @GET("tv/{tv_id}/external_ids")
    suspend fun getTvExternalIds(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbExternalIdsResponse>

    // ── Content Details ──

    @GET("movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbDetailsResponse>

    @GET("tv/{tv_id}")
    suspend fun getTvDetails(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbDetailsResponse>

    // ── Credits ──

    @GET("movie/{movie_id}/credits")
    suspend fun getMovieCredits(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbCreditsResponse>

    @GET("tv/{tv_id}/credits")
    suspend fun getTvCredits(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbCreditsResponse>

    // ── Images ──

    @GET("movie/{movie_id}/images")
    suspend fun getMovieImages(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("include_image_language") includeImageLanguage: String = "en,null"
    ): Response<TmdbImagesResponse>

    @GET("tv/{tv_id}/images")
    suspend fun getTvImages(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("include_image_language") includeImageLanguage: String = "en,null"
    ): Response<TmdbImagesResponse>

    // ── Videos ──

    @GET("movie/{movie_id}/videos")
    suspend fun getMovieVideos(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "en-US"
    ): Response<TmdbVideosResponse>

    @GET("tv/{tv_id}/videos")
    suspend fun getTvVideos(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String = "en-US"
    ): Response<TmdbVideosResponse>

    // ── Age Ratings ──

    @GET("movie/{movie_id}/release_dates")
    suspend fun getMovieReleaseDates(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbMovieReleaseDatesResponse>

    @GET("tv/{tv_id}/content_ratings")
    suspend fun getTvContentRatings(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbTvContentRatingsResponse>

    // ── Where to watch (JustWatch's data, by country) ──

    // ── A film's keywords (Neon Tokyo OS: "aftercreditsstinger", a scene after the credits) ──

    @GET("movie/{movie_id}/keywords")
    suspend fun getMovieKeywords(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String
    ): Response<com.lumera.app.data.model.tmdb.TmdbKeywordsResponse>

    @GET("movie/{movie_id}/watch/providers")
    suspend fun getMovieWatchProviders(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbWatchProvidersResponse>

    @GET("tv/{tv_id}/watch/providers")
    suspend fun getTvWatchProviders(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbWatchProvidersResponse>

    // ── Recommendations ──

    @GET("movie/{movie_id}/recommendations")
    suspend fun getMovieRecommendations(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null,
        @Query("page") page: Int = 1
    ): Response<TmdbRecommendationsResponse>

    @GET("tv/{tv_id}/recommendations")
    suspend fun getTvRecommendations(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null,
        @Query("page") page: Int = 1
    ): Response<TmdbRecommendationsResponse>

    // Neon Tokyo OS: titles TMDB finds like this one by their keywords and genres, for More like this
    @GET("movie/{movie_id}/similar")
    suspend fun getMovieSimilar(
        @Path("movie_id") movieId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null,
        @Query("page") page: Int = 1
    ): Response<TmdbRecommendationsResponse>

    @GET("tv/{tv_id}/similar")
    suspend fun getTvSimilar(
        @Path("tv_id") tvId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null,
        @Query("page") page: Int = 1
    ): Response<TmdbRecommendationsResponse>

    // ── Collections ──

    @GET("collection/{collection_id}")
    suspend fun getCollectionDetails(
        @Path("collection_id") collectionId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbCollectionResponse>

    // ── Seasons ──

    @GET("tv/{tv_id}/season/{season_number}")
    suspend fun getTvSeasonDetails(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbSeasonResponse>

    // ── Person ──

    @GET("person/{person_id}")
    suspend fun getPersonDetails(
        @Path("person_id") personId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbPersonResponse>

    @GET("person/{person_id}/combined_credits")
    suspend fun getPersonCombinedCredits(
        @Path("person_id") personId: Int,
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null
    ): Response<TmdbPersonCreditsResponse>

    /** search/multi: films, series and people by a name, for a guide programme's own page. */
    @GET("search/multi")
    suspend fun searchMulti(
        @Query("api_key") apiKey: String,
        @Query("query") query: String,
        @Query("language") language: String? = null,
        @Query("include_adult") includeAdult: Boolean = false
    ): Response<com.lumera.app.data.model.tmdb.TmdbMultiSearchResponse>

    @GET("search/person")
    suspend fun searchPerson(
        @Query("api_key") apiKey: String,
        @Query("query") query: String,
        @Query("language") language: String? = null,
        @Query("include_adult") includeAdult: Boolean = false
    ): Response<TmdbPersonSearchResponse>

    // ── Company / Network ──

    @GET("company/{company_id}")
    suspend fun getCompanyDetails(
        @Path("company_id") companyId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbCompanyDetailsResponse>

    @GET("network/{network_id}")
    suspend fun getNetworkDetails(
        @Path("network_id") networkId: Int,
        @Query("api_key") apiKey: String
    ): Response<TmdbNetworkDetailsResponse>

    // ── Discover ──

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null,
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String? = null,
        @Query("with_companies") withCompanies: String? = null,
        @Query("release_date.lte") releaseDateLte: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null
    ): Response<TmdbDiscoverResponse>

    /** Neon Tokyo OS: films still to come out, most awaited first (Home's "Coming soon" row). */
    @GET("discover/movie")
    suspend fun discoverComing(
        @Query("api_key") apiKey: String,
        @Query("primary_release_date.gte") from: String,
        @Query("primary_release_date.lte") to: String,
        @Query("language") language: String? = "en-US",
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): Response<TmdbDiscoverResponse>

    /** Neon Tokyo OS: the best known films of some genres, years and length (a search said as a wish). */
    @GET("discover/movie")
    suspend fun discoverWishMovies(
        @Query("api_key") apiKey: String,
        @Query("with_genres") genres: String?,
        @Query("primary_release_date.gte") from: String?,
        @Query("primary_release_date.lte") to: String?,
        @Query("with_runtime.lte") maxMinutes: Int?,
        @Query("with_runtime.gte") minMinutes: Int?,
        @Query("vote_count.gte") minVotes: Int = 300,
        @Query("sort_by") sortBy: String = "vote_count.desc",
        @Query("language") language: String = "en-US",
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): Response<TmdbDiscoverResponse>

    /** Neon Tokyo OS: the best known series of some genres and years (a search said as a wish). */
    @GET("discover/tv")
    suspend fun discoverWishTv(
        @Query("api_key") apiKey: String,
        @Query("with_genres") genres: String?,
        @Query("first_air_date.gte") from: String?,
        @Query("first_air_date.lte") to: String?,
        @Query("vote_count.gte") minVotes: Int = 150,
        @Query("sort_by") sortBy: String = "vote_count.desc",
        @Query("language") language: String = "en-US",
        @Query("page") page: Int = 1
    ): Response<TmdbDiscoverResponse>

    @GET("discover/tv")
    suspend fun discoverTv(
        @Query("api_key") apiKey: String,
        @Query("language") language: String? = null,
        @Query("page") page: Int = 1,
        @Query("sort_by") sortBy: String? = null,
        @Query("with_companies") withCompanies: String? = null,
        @Query("with_networks") withNetworks: String? = null,
        @Query("first_air_date.lte") firstAirDateLte: String? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null
    ): Response<TmdbDiscoverResponse>
}
