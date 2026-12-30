package com.lumera.app.ui.studio

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lumera.app.data.tmdb.TmdbDiscoverRail
import com.lumera.app.data.tmdb.TmdbEntityDetail
import com.lumera.app.data.tmdb.TmdbMetadataService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

sealed class StudioDetailState {
    data object Loading : StudioDetailState()
    data class Success(
        val entity: TmdbEntityDetail,
        val rails: List<TmdbDiscoverRail>
    ) : StudioDetailState()
    data class Error(val message: String) : StudioDetailState()
}

@HiltViewModel
class StudioDetailViewModel @Inject constructor(
    private val tmdbMetadataService: TmdbMetadataService,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    val entityId: Int = (savedStateHandle.get<String>("entityId") ?: "0").toIntOrNull() ?: 0
    val entityKind: String = savedStateHandle.get<String>("entityKind") ?: "company"
    val entityName: String = java.net.URLDecoder.decode(
        savedStateHandle.get<String>("entityName") ?: "", "UTF-8"
    )
    val sourceType: String = savedStateHandle.get<String>("sourceType") ?: "movie"

    private val _state = MutableStateFlow<StudioDetailState>(StudioDetailState.Loading)
    val state: StateFlow<StudioDetailState> = _state

    private val inFlightLoads = mutableSetOf<String>()

    init {
        loadDetail()
    }

    fun retry() = loadDetail()

    fun loadMoreRail(mediaType: String, railType: String) {
        val currentState = _state.value as? StudioDetailState.Success ?: return
        val rail = currentState.rails.find { it.mediaType == mediaType && it.railType == railType } ?: return
        if (!rail.hasMore || rail.currentPage >= 3) return

        val loadKey = "$mediaType:$railType"
        if (!inFlightLoads.add(loadKey)) return

        viewModelScope.launch {
            val nextPage = rail.currentPage + 1
            val sortBy = when (railType) {
                "top_rated" -> if (mediaType == "movie") "vote_average.desc" else "vote_average.desc"
                "recent" -> if (mediaType == "movie") "primary_release_date.desc" else "first_air_date.desc"
                else -> "popularity.desc"
            }
            val (items, totalPages) = tmdbMetadataService.fetchDiscover(
                entityId = entityId, kind = entityKind, mediaType = mediaType,
                sortBy = sortBy, page = nextPage,
                voteCountGte = if (railType == "top_rated") 200 else null,
                dateLte = if (railType == "recent") LocalDate.now().toString() else null
            )
            // (one page that didn't come is asked for again as the row reaches its end: it ended the
            // row for good before)
            if (totalPages == TmdbMetadataService.NO_ANSWER) { inFlightLoads.remove(loadKey); return@launch }
            // (put into the rails as they are now: two rails growing at once each wrote back the page
            // as it was when they asked, and the later answer took the other's new titles away)
            _state.update { now ->
                if (now !is StudioDetailState.Success) return@update now
                now.copy(rails = now.rails.map {
                    if (it.mediaType != mediaType || it.railType != railType) return@map it
                    val existingIds = it.items.map { t -> t.tmdbId }.toSet()
                    it.copy(
                        items = it.items + items.filter { t -> t.tmdbId !in existingIds },
                        currentPage = nextPage,
                        hasMore = nextPage < totalPages
                    )
                })
            }
            inFlightLoads.remove(loadKey)
        }
    }

    private fun loadDetail() {
        _state.value = StudioDetailState.Loading
        viewModelScope.launch {
            val entity = tmdbMetadataService.fetchEntityDetail(entityId, entityKind)
            if (entity == null) {
                _state.value = StudioDetailState.Error("Failed to load details")
                return@launch
            }

            val railConfigs = buildList {
                val primaryType = if (sourceType == "series") "tv" else "movie"
                val secondaryType = if (primaryType == "movie") "tv" else "movie"
                // Networks don't have movies
                val types = if (entityKind == "network") listOf("tv") else listOf(primaryType, secondaryType)
                for (type in types) {
                    add(Triple(type, "popular", "popularity.desc"))
                    add(Triple(type, "top_rated", if (type == "movie") "vote_average.desc" else "vote_average.desc"))
                    add(Triple(type, "recent", if (type == "movie") "primary_release_date.desc" else "first_air_date.desc"))
                }
            }

            val results = railConfigs.map { (mediaType, railType, sortBy) ->
                viewModelScope.async {
                    val (items, totalPages) = tmdbMetadataService.fetchDiscover(
                        entityId = entityId, kind = entityKind, mediaType = mediaType,
                        sortBy = sortBy, page = 1,
                        voteCountGte = if (railType == "top_rated") 200 else null,
                        dateLte = if (railType == "recent") LocalDate.now().toString() else null
                    )
                    TmdbDiscoverRail(
                        mediaType = mediaType, railType = railType,
                        items = items, currentPage = 1, hasMore = totalPages > 1
                    )
                }
            }

            // Neon Tokyo OS: the page stands with its first row, and each of the others takes its
            // place under it as it and those over it are there, so nothing on the page moves (the
            // speed critic, round 25: the whole page waited for the slowest of six lists)
            if (com.lumera.app.os.NeonOs.active) {
                for (coming in results) {
                    val rail = coming.await()
                    if (rail.items.isEmpty()) continue
                    _state.update { now ->
                        if (now is StudioDetailState.Success) now.copy(rails = now.rails + rail)
                        else StudioDetailState.Success(entity = entity, rails = listOf(rail))
                    }
                }
                _state.update { if (it is StudioDetailState.Success) it else StudioDetailState.Success(entity = entity, rails = emptyList()) }
                return@launch
            }

            val rails = results.awaitAll().filter { it.items.isNotEmpty() }
            _state.value = StudioDetailState.Success(entity = entity, rails = rails)
        }
    }
}
