package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lumera.app.MainActivity
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.ProfileEntity
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.domain.continueWatching
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** The app's database, for the home screen, which Hilt does not build. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface HomeWatchingEntryPoint {
    fun dao(): AddonDao
}

/** What one Neon Tokyo profile has left to watch, for the home profile of the same name. */
data class HomeWatching(
    val profileId: Int,
    val entries: List<ContinueEntry>,
    /** Neon Tokyo OS: what it put on its watchlist last, for an evening with nothing begun. */
    val saved: List<ContinueEntry> = emptyList()
)

internal object HomeWatchingSource {
    /** How many titles the row shows: as many as the apps above it. */
    const val SHOWN = 4

    /** The Neon Tokyo profile a home profile goes with: the one with the same name. */
    fun match(homeName: String, profiles: List<ProfileEntity>): ProfileEntity? {
        val name = homeName.trim()
        if (name.isEmpty()) return null
        return profiles.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun watching(dao: AddonDao, homeName: String): Flow<HomeWatching?> =
        dao.getProfiles()
            .map { match(homeName, it)?.id }
            .distinctUntilChanged()
            .flatMapLatest { id ->
                if (id == null) {
                    flowOf(null)
                } else {
                    val saved = if (com.lumera.app.os.NeonOs.active) dao.getSavedFlowOf(id) else flowOf(emptyList())
                    combine(dao.getUnfinishedHistoryFlowOf(id), dao.getActiveSeriesNextUpFlowOf(id), saved) { history, nextUp, list ->
                        val going = continueWatching(history, nextUp).take(SHOWN)
                        HomeWatching(id, going, list.filter { w -> going.none { it.id == w.id } }.map {
                            ContinueEntry(it.id, it.type, it.title, it.poster, null, null, 0f, false, null, null, it.addedAt)
                        })
                    }
                }
            }
            // The player saves where it is every ten seconds, and each save runs this again: off
            // the main thread, and a row that comes out the same changes nothing on screen
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    /** Opens [entry] in Neon Tokyo, logged in as [profileId], on its details page. */
    fun open(context: Context, profileId: Int, entry: ContinueEntry) {
        // (Neon Tokyo OS: the title's own picture comes up at the press and its page stands under it: a
        // bare violet window grew out of the card before; speed critic, round 32)
        com.lumera.app.overlay.OpeningHold.open(context, "page ${entry.id}", picturesOf(entry), MainActivity::class.java) { HomeApps.start(context, openIntent(context, profileId, entry)) }
    }

    /** What the page of [entry] opens on, then what Home shows of it. */
    private fun picturesOf(entry: ContinueEntry): List<String?> =
        listOf(com.lumera.app.ui.components.DetailsHint.get("${entry.type}:${entry.id}")?.first, entry.background)

    /**
     * Neon Tokyo OS: plays [entry] at once from where it was left, the episode it is on for a
     * series (the Top Shelf's play key, as tvOS's Top Shelf plays what it shows); the details page
     * comes up under the player, as a hand-off from the phone opens it.
     */
    fun play(context: Context, profileId: Int, entry: ContinueEntry) {
        val intent = openIntent(context, profileId, entry)
            .putExtra(MainActivity.EXTRA_OPEN_VIDEO, videoOf(entry))
            .putExtra(MainActivity.EXTRA_OPEN_AUTOPLAY, true)
        // (the film's picture stays on the glass until the player stands under it, or its page where it can't play by itself)
        com.lumera.app.overlay.OpeningHold.open(context, "play ${entry.id}", listOf(entry.background) + picturesOf(entry), MainActivity::class.java, say = "Picking up where you left off") { HomeApps.start(context, intent) }
    }

    /** The video to play for [entry]: a series' episode as Stremio names it ("tt…:2:5"), else the title. */
    fun videoOf(entry: ContinueEntry): String =
        if (entry.type == "series" && entry.season != null && entry.episode != null) "${entry.id}:${entry.season}:${entry.episode}" else entry.id

    private fun openIntent(context: Context, profileId: Int, entry: ContinueEntry): Intent =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_OPEN_PROFILE, profileId)
            .putExtra(MainActivity.EXTRA_OPEN_TYPE, entry.type)
            .putExtra(MainActivity.EXTRA_OPEN_ID, entry.id)
            .putExtra(MainActivity.EXTRA_OPEN_NAME, entry.name)
            .putExtra(MainActivity.EXTRA_OPEN_POSTER, entry.poster ?: "")
            .putExtra(MainActivity.EXTRA_OPEN_BACKGROUND, entry.background ?: "")
            .putExtra(MainActivity.EXTRA_OPEN_LOGO, entry.logo ?: "")
}

/**
 * What the Neon Tokyo profile with the same name as the home profile [homeName] has left to
 * watch, kept up to date as it watches. Null when no Neon Tokyo profile has that name.
 */
@Composable
internal fun rememberHomeWatching(context: Context, homeName: String): HomeWatching? {
    val flow = remember(homeName) {
        val dao = EntryPointAccessors.fromApplication(context.applicationContext, HomeWatchingEntryPoint::class.java).dao()
        HomeWatchingSource.watching(dao, homeName)
    }
    // Only while Home is in front: watching a film in Neon Tokyo writes the history all the time,
    // and Home, out of sight, need not follow along until it comes back
    val watching by flow.collectAsStateWithLifecycle(initialValue = null)
    return watching
}

/** "S2 · E5" for an episode, or null for a film. */
internal fun episodeLabel(entry: ContinueEntry): String? {
    val season = entry.season ?: return null
    val episode = entry.episode ?: return null
    return "S$season · E$episode"
}
