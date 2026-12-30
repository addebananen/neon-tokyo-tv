package com.lumera.app.ui.player

import com.lumera.app.data.model.stremio.Stream
import com.lumera.app.domain.AddonSubtitle
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAhead
import com.lumera.app.os.OsRested
import kotlinx.coroutines.CoroutineScope

/**
 * Neon Tokyo OS: an episode's sources and subtitles, looked up before it is started (the speed
 * critic, round 25: every step to the next episode stood on a ring until the slowest add-on had
 * answered). The next one is asked for as this one nears its end, and one in the player's own
 * list while the focus rests on it. The Google TV app asks at the press, as before.
 */
class EpisodeAhead(
    scope: CoroutineScope,
    private val askSources: suspend (String) -> List<Stream>,
    private val askSubtitles: suspend (String) -> List<AddonSubtitle>
) {
    // (a source's link may be good for an hour only: not kept longer than an episode's last part)
    private val sources = OsAhead<String, List<Stream>>(scope, most = 4, forMs = 15 * 60_000L) { id -> askSources(id).takeIf { it.isNotEmpty() } }
    private val subtitles = OsAhead<String, List<AddonSubtitle>>(scope, most = 4, forMs = 15 * 60_000L) { id -> askSubtitles(id).takeIf { it.isNotEmpty() } }
    private val rested = OsRested(scope, 500L)

    /** The episode [streamId] follows on soon. */
    fun want(streamId: String) {
        if (!NeonOs.active) return
        if (sources.ready(streamId) == null) android.util.Log.i("NeonAhead", "episode: $streamId")
        sources.want(streamId)
        subtitles.want(streamId)
    }

    /** The focus is on the episode [streamId] in the player's list. */
    fun on(streamId: String?) {
        if (NeonOs.active) rested.on(streamId) { streamId?.let(::want) }
    }

    suspend fun sourcesOf(streamId: String): List<Stream> =
        if (NeonOs.active) sources.get(streamId).orEmpty() else quiet { askSources(streamId) }

    suspend fun subtitlesOf(streamId: String): List<AddonSubtitle> =
        if (NeonOs.active) subtitles.get(streamId).orEmpty() else quiet { askSubtitles(streamId) }

    private inline fun <T> quiet(ask: () -> List<T>): List<T> =
        try { ask() } catch (stop: kotlinx.coroutines.CancellationException) { throw stop } catch (_: Exception) { emptyList() }
}
