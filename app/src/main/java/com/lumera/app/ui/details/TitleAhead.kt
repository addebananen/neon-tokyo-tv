package com.lumera.app.ui.details

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.profile.ProfileConfigurationManager
import com.lumera.app.data.repository.AddonRepository
import com.lumera.app.data.tmdb.TmdbMetadataService
import com.lumera.app.data.tmdb.TmdbService
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsRested
import com.lumera.app.ui.components.DetailsHint
import com.lumera.app.ui.components.backdropRequest
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: a title's, a person's or a studio's page read while its card has the focus, so
 * OK opens it whole (Adrian, 30 December: perceived latency). Everything goes into the keepers the
 * page itself reads from ([AddonRepository.resolveMetaDetails], [TmdbMetadataService]'s), so the
 * page has no other path when it was not read ahead, and a page opened while its card's reading
 * is under way waits for that one. Only what the focus rests on is read ([OsRested]).
 *
 * The picture and the name are handed over at once ([DetailsHint]): the page opens on them.
 */
@Singleton
class TitleAhead @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: AddonDao,
    private val profiles: ProfileConfigurationManager,
    private val repository: AddonRepository,
    private val tmdb: TmdbService,
    private val metadata: TmdbMetadataService
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO +
        CoroutineExceptionHandler { _, e -> Log.w("NeonAhead", "not read ahead: ${e.message}") })
    private val rested = OsRested(scope, afterMs = if (NeonOs.lite) 700L else 300L)

    /** The focus is on this title's card. Called on the main thread, as often as the card likes. */
    fun title(type: String, id: String, addonBaseUrl: String? = null, name: String? = null, background: String? = null, poster: String? = null, profileId: Int? = null, card: com.lumera.app.data.model.stremio.MetaItem? = null) {
        if (!NeonOs.active || id.isBlank() || type == "tv" || type == "channel") return
        val key = "$type:$id"
        if (DetailsHint.get(key)?.first == null) DetailsHint.put(key, background?.ifBlank { null }, poster?.ifBlank { null }, name)
        card?.let { DetailsHint.card(key, it) }
        rested.on(key) {
            val began = android.os.SystemClock.elapsedRealtime()
            // (whether nobody had it last time: the page's button opens on that word)
            runCatching { OsSourceNews.noneLast(context, key) }
            // (and the poster's light, for the curtain a press draws from it)
            poster?.takeIf { it.isNotBlank() }?.let { coil.Coil.imageLoader(context).enqueue(com.lumera.app.ui.components.PosterFlight.lightRequest(context, it)) }
            // ([profileId]: the profile the card opens the film app in, where it isn't the one there now)
            val profile = (profileId ?: profiles.getLastActiveProfileId())?.let { dao.getProfileById(it) }
            val tmdbOn = profile?.tmdbEnabled == true
            // (the page's own steps, in its own order: DetailsViewModel.loadDetails)
            val pageId = if (tmdbOn && id.startsWith("tmdb:", ignoreCase = true)) {
                id.substringAfter(':').substringBefore(':').toIntOrNull()
                    ?.let { tmdb.tmdbToImdb(it, tmdb.normalizeMediaType(type)) } ?: id
            } else id
            val meta = repository.resolveMetaDetails(type, pageId, addonBaseUrl)
            var picture = meta?.background?.ifBlank { null }
            if (tmdbOn) {
                val mediaType = tmdb.normalizeMediaType(meta?.type ?: type)
                val language = profile?.tmdbLanguage?.ifBlank { null } ?: "en"
                val known = tmdb.ensureTmdbId(meta?.id?.takeIf { it.startsWith("tt") } ?: pageId, mediaType)
                if (known != null) coroutineScope {
                    // (the TCL reads what the page opens on, and the rest as the page is there)
                    if (!NeonOs.lite) {
                        launch { metadata.fetchRecommendations(known, mediaType, language) }
                        launch { metadata.fetchBestTrailerKey(known, mediaType, language) }
                        launch { metadata.fetchVideos(known, mediaType, language) }
                    }
                    val read = metadata.fetchEnrichment(known, mediaType, language)
                    read?.backdrop?.let { picture = it }
                    if (meta != null && read != null) DetailsHint.card(key, overlaid(meta, read), better = true)
                    if (!NeonOs.lite) read?.collectionId?.let { launch { metadata.fetchCollection(it, language) } }
                }
            }
            // The page's own first picture, in the size it draws it
            picture?.let { url ->
                DetailsHint.put(key, url, poster?.ifBlank { null } ?: meta?.poster, name ?: meta?.name)
                backdropRequest(context, url, null)?.let { coil.Coil.imageLoader(context).enqueue(it.request) }
                // (and whether somebody's face stands where the words will)
                OsFaceRoom.look(context, url)
            }
            Log.i("NeonAhead", "$key read ahead in ${android.os.SystemClock.elapsedRealtime() - began} ms")
        }
    }

    /** The focus is on this person's face or name. */
    fun person(tmdbId: Int?) {
        if (!NeonOs.active || tmdbId == null) return
        rested.on("person:$tmdbId") {
            val photo = metadata.fetchPersonDetail(tmdbId)?.profilePhoto ?: return@on
            coil.Coil.imageLoader(context).enqueue(coil.request.ImageRequest.Builder(context).data(photo).build())
        }
    }

    /** The focus is on this studio's or network's logo ([kind] "company" or "network") on the page of a [from]. */
    fun studio(tmdbId: Int?, kind: String, from: String) {
        if (!NeonOs.active || tmdbId == null) return
        rested.on("$kind:$tmdbId") {
            coroutineScope {
                // (its first row, as its page asks for it: StudioDetailViewModel)
                launch { metadata.fetchDiscover(tmdbId, kind, if (kind == "network" || from == "series") "tv" else "movie", "popularity.desc") }
                metadata.fetchEntityDetail(tmdbId, kind)
            }
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Door {
        fun titleAhead(): TitleAhead
    }

    companion object {
        fun from(context: Context): TitleAhead =
            EntryPointAccessors.fromApplication(context.applicationContext, Door::class.java).titleAhead()
    }
}

/** Neon Tokyo OS: the reader ahead, for a row that says itself which of its titles has the focus; null on Google TV. */
@Composable
fun rememberTitleAhead(): TitleAhead? {
    if (!NeonOs.active) return null
    val context = LocalContext.current
    return remember { TitleAhead.from(context) }
}

/** Neon Tokyo OS: reads ahead what this card opens, while it has the focus. */
@Composable
fun Modifier.osAhead(read: TitleAhead.() -> Unit): Modifier {
    if (!NeonOs.active) return this
    val context = LocalContext.current
    val ahead = remember { TitleAhead.from(context) }
    return onFocusChanged { if (it.hasFocus) ahead.read() }
}

/** What the add-on said of a title with TMDB's own words and pictures laid over it. */
internal fun overlaid(meta: com.lumera.app.data.model.stremio.MetaItem, enrichment: com.lumera.app.data.tmdb.TmdbEnrichment): com.lumera.app.data.model.stremio.MetaItem = meta.copy(
    // Localized title
    name = enrichment.localizedTitle ?: meta.name,
    // Localized description
    description = enrichment.description ?: meta.description,
    // Better images
    logo = enrichment.logo ?: meta.logo,
    background = enrichment.backdrop ?: meta.background,
    poster = enrichment.poster ?: meta.poster,
    // Localized genres
    genres = enrichment.genres.ifEmpty { meta.genres },
    // Release info
    releaseInfo = enrichment.releaseInfo ?: meta.releaseInfo,
    // Rating from TMDB (never in the OS: it stands beside IMDb's badge there, and is another
    // crowd's score: Elf said 6.7 on its page and 7.1 in the watch room, whole-OS critic round 66)
    imdbRating = if (NeonOs.active) meta.imdbRating else enrichment.rating?.let {
        String.format(java.util.Locale.US, "%.1f", it)
    } ?: meta.imdbRating,
    // Runtime
    runtime = enrichment.runtimeMinutes?.let { "${it}m" } ?: meta.runtime
)
