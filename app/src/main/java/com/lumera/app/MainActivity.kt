package com.lumera.app

import android.content.Intent
import com.lumera.app.os.osEn
import android.net.Uri
import android.util.Log
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.lifecycleScope
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.saveable.rememberSaveable
import com.lumera.app.ui.motion.depthEnter
import com.lumera.app.ui.motion.sinkWithLights
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.hilt.navigation.compose.hiltViewModel
import com.lumera.app.data.update.AppUpdateManager
import com.lumera.app.intro.NeonIntroView
import com.lumera.app.intro.NeonPowerOffView
import com.lumera.app.data.update.UpdateInfo
import com.lumera.app.data.update.UpdateState
import com.lumera.app.data.player.PlaybackTrackSelectionStore
import com.lumera.app.data.torrent.TorrentProgress
import com.lumera.app.data.torrent.TorrentService
import com.lumera.app.data.player.SourceSelectionStore
import com.lumera.app.ui.MainViewModel
import com.lumera.app.ui.components.LumeraBackground
import com.lumera.app.ui.details.DetailsScreen
import com.lumera.app.ui.home.GridViewScreen
import com.lumera.app.ui.home.HomeScreen
import com.lumera.app.ui.watchlist.WatchlistScreen
import com.lumera.app.ui.watchlist.osListIdeas
import com.lumera.app.ui.home.HomeViewModel
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.data.model.stremio.Stream
import com.lumera.app.data.model.stremio.StreamSubtitle
import com.lumera.app.data.model.stremio.MetaVideo
import com.lumera.app.data.repository.AddonRepository
import com.lumera.app.data.repository.IntroRepository
import com.lumera.app.data.repository.SubtitleRepository
import com.lumera.app.data.stream.StreamSortingService
import com.lumera.app.domain.AddonSubtitle
import com.lumera.app.domain.DashboardTab
import com.lumera.app.domain.episodeDisplayTitle
import com.lumera.app.domain.episodePlaybackId
import com.lumera.app.domain.episodeStreamId
import com.lumera.app.domain.findNextEpisode
import com.lumera.app.domain.seriesIdOf
import com.lumera.app.ui.navigation.NavDestination
import com.lumera.app.ui.navigation.NavDrawer
import com.lumera.app.ui.navigation.TopNavigationBar
import com.lumera.app.ui.player.PlayerScreen
import com.lumera.app.ui.player.PlayerSessionResult
import com.lumera.app.ui.player.base.PlayerSourceOption
import com.lumera.app.ui.player.base.NextEpisodeInfo
import com.lumera.app.ui.player.base.PlaybackSettings
import com.lumera.app.ui.player.base.PlayerSubtitleSource
import com.lumera.app.ui.player.base.SkipSegmentInfo
import com.lumera.app.ui.profiles.ProfileScreen
import com.lumera.app.ui.profiles.ProfileViewModel
import com.lumera.app.ui.search.SearchScreen
import com.lumera.app.ui.settings.SettingsScreen
import com.lumera.app.ui.addons.VoidButton
import com.lumera.app.ui.addons.VoidDialog
import com.lumera.app.ui.theme.DefaultThemes
import com.lumera.app.ui.theme.LocalRoundCorners
import com.lumera.app.ui.theme.LocalHubRoundCorners
import com.lumera.app.ui.theme.LumeraTheme
import com.lumera.app.ui.theme.ThemeManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.profile.ProfileConfigurationManager
import kotlinx.coroutines.runBlocking

import java.util.Locale
import javax.inject.Inject

private const val DOUBLE_BACK_EXIT_WINDOW_MS = 700L

// Coming back to the app after this long away plays the intro again, as switching a TV on would
private const val INTRO_AGAIN_AFTER_MS = 2 * 60_000L
private const val SOURCE_SELECTION_COMMIT_MIN_POSITION_MS = 5_000L
private const val SOURCE_SELECTION_FAILURE_RESET_MAX_POSITION_MS = 1_000L

private data class PlayerSubtitlePayload(
    val id: String,
    val url: String,
    val name: String,
    val language: String?
)

/** Neon Tokyo OS: what was picked when a film went into the corner, given back when it comes out. */
private data class MiniSnap(
    val playbackId: String,
    val playbackType: String,
    val playbackTitle: String,
    val playbackPoster: String,
    val videoUrl: String,
    val trailerAudioUrl: String,
    val movieId: String,
    val movieType: String,
    val movieTitle: String,
    val moviePoster: String,
    val movieBackground: String,
    val movieLogo: String,
    val addonBaseUrl: String?
)

private data class PendingSourceSelection(
    val playbackId: String,
    val launchedStream: Stream,
    val candidateStreams: List<Stream>
)

private data class PendingEpisodeSwitch(
    val playbackId: String,
    val playbackTitle: String,
    val streams: List<Stream>?,
    val addonSubs: List<AddonSubtitle>,
    val playerCurrentSourceUrl: String?
)

/** The episode on its way, in the words beside its ring: "S2 E5  ·  The Harbour at Night". */
private fun episodeSwitchLine(episode: MetaVideo): String =
    "S${episode.season} E${episode.episode}" + (episode.title.takeIf { it.isNotBlank() && it != "Episode" }?.let { "  ·  $it" } ?: "")

@Stable
private class PlayerState {
    var selectedPlayerSubtitles by mutableStateOf<List<PlayerSubtitlePayload>>(emptyList())
    var selectedPlayerSources by mutableStateOf<List<PlayerSourceOption>>(emptyList())
    var pendingSourceSelection by mutableStateOf<PendingSourceSelection?>(null)
    var showPlayerChoiceDialog by mutableStateOf(false)
    var currentEpisodeList by mutableStateOf<List<MetaVideo>>(emptyList())
    var currentStream by mutableStateOf<Stream?>(null)
    var pendingEpisodeSwitch by mutableStateOf<PendingEpisodeSwitch?>(null)
    var isEpisodeSwitchLoading by mutableStateOf(false)
    // What is on its way, said beside the ring
    var episodeSwitchName by mutableStateOf<String?>(null)
    // Looking up the sources of the next episode; stopped when the player closes or another switch starts
    var episodeSwitchJob: Job? = null

    /** Neon Tokyo OS: the film pressed on begins under the signs going out, its screen takes it over. */
    fun beginAhead(
        activity: android.app.Activity,
        id: String,
        type: String,
        settings: PlaybackSettings,
        url: String,
        title: String,
        show: String?,
        poster: String?,
        tracks: PlaybackTrackSelectionStore.Selection?,
        history: AddonDao
    ) {
        // (named before it begins, as its screen names it)
        if (com.lumera.app.os.NeonOs.box) com.lumera.app.ui.player.os.FilmSession.describe(id, type, title, show, poster, currentEpisodeList)
        com.lumera.app.ui.player.os.FilmAhead.begin(
            activity, id, settings,
            com.lumera.app.ui.player.base.PlayerLoadRequest(
                mediaUrl = url,
                title = title,
                sources = selectedPlayerSources,
                subtitles = playerSubtitlesOf(selectedPlayerSubtitles),
                preferredAudioTrackId = tracks?.audioTrackId,
                preferredSubtitleTrackId = tracks?.subtitleTrackId
            ),
            startAt = { com.lumera.app.ui.player.os.OsFilmPrints.asked(id) ?: com.lumera.app.ui.player.resumePointOf(history.getHistoryItem(id)).first }
        )
    }
}

private fun resolveSubtitleUrl(rawUrl: String, addonTransportUrl: String?): String? {
    val value = rawUrl.trim()
    if (value.isEmpty()) return null

    val uri = runCatching { Uri.parse(value) }.getOrNull() ?: return null
    if (uri.isAbsolute) {
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        return value
    }
    if (addonTransportUrl.isNullOrBlank()) return null

    val base = addonTransportUrl.trimEnd('/')
    val path = value.trimStart('/')
    if (path.isEmpty()) return null
    return "$base/$path"
}

private fun sanitizeSubtitleSourceName(rawName: String?, fallback: String): String {
    val cleaned = rawName
        ?.replace("[", "")
        ?.replace("]", "")
        ?.trim()
        .orEmpty()
    return cleaned.ifEmpty { fallback }
}

private fun subtitleNameFromUrl(rawUrl: String): String? {
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return null
    val path = uri.path?.substringBefore('?').orEmpty()
    val rawName = path.substringAfterLast('/').ifEmpty { return null }
    val decoded = runCatching { Uri.decode(rawName) }.getOrDefault(rawName)
    val withoutExtension = decoded.substringBeforeLast('.', decoded).trim()
    return withoutExtension.ifEmpty { null }
}

private fun normalizeSubtitleLanguageTag(rawLang: String?): String? {
    val value = rawLang?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return value.replace('_', '-').lowercase(Locale.ROOT)
}

private val TORRENT_TRACKERS = listOf(
    // HTTP trackers (TCP — work even when UDP is blocked)
    "http://tracker.opentrackr.org:1337/announce",
    "http://tracker.openbittorrent.com:80/announce",
    "http://tracker1.bt.moack.co.kr:80/announce",
    "http://tracker.gbitt.info:80/announce",
    // UDP trackers (fallback)
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.openbittorrent.com:6969/announce",
    "udp://exodus.desync.com:6969/announce"
)

private fun resolvePlayableSourceUrl(stream: Stream): String? {
    val directUrl = stream.url?.trim()?.takeIf { it.isNotEmpty() }
    if (directUrl != null) return directUrl

    val infoHash = stream.infoHash?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    // Combine hardcoded trackers with addon-provided tracker URLs
    val addonTrackers = stream.sources
        ?.filter { it.startsWith("tracker:") }
        ?.map { it.removePrefix("tracker:") }
        ?: emptyList()
    val allTrackers = (addonTrackers + TORRENT_TRACKERS).distinct()
    val trackerParams = allTrackers.joinToString("") {
        "&tr=${java.net.URLEncoder.encode(it, "UTF-8")}"
    }
    return "magnet:?xt=urn:btih:${infoHash}&dn=Video${trackerParams}"
}

private fun sourceDisplayLabel(stream: Stream): String {
    val primary = stream.description
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: stream.title
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        ?: stream.name
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        ?: "Source"
    return primary.replace('\n', ' ')
}

/** How [currentProfile] plays its films: one place, as the player begun at the press on Play and its screen must agree. */
private fun playbackSettingsOf(currentProfile: com.lumera.app.data.model.ProfileEntity?) = PlaybackSettings(
    tunnelingEnabled = currentProfile?.tunnelingEnabled ?: false,
    mapDV7ToHevc = currentProfile?.mapDV7ToHevc ?: false,
    decoderPriority = currentProfile?.decoderPriority ?: 1,
    frameRateMatching = currentProfile?.frameRateMatching ?: false,
    autoplayNextEpisode = currentProfile?.autoplayNextEpisode ?: false,
    autoSelectSource = currentProfile?.autoSelectSource ?: false,
    autoplayThresholdMode = currentProfile?.autoplayThresholdMode ?: "percentage",
    autoplayThresholdPercent = currentProfile?.autoplayThresholdPercent ?: 95,
    autoplayThresholdSeconds = currentProfile?.autoplayThresholdSeconds ?: 30,
    preferredAudioLanguage = currentProfile?.preferredAudioLanguage ?: "",
    preferredAudioLanguageSecondary = currentProfile?.preferredAudioLanguageSecondary ?: "",
    preferredSubtitleLanguage = currentProfile?.preferredSubtitleLanguage ?: "",
    preferredSubtitleLanguageSecondary = currentProfile?.preferredSubtitleLanguageSecondary ?: "",
    subtitleSize = currentProfile?.subtitleSize ?: 100,
    subtitleOffset = currentProfile?.subtitleOffset ?: 0,
    subtitleTextColor = currentProfile?.subtitleTextColor?.toInt() ?: 0xFFFFFFFF.toInt(),
    subtitleBackgroundColor = currentProfile?.subtitleBackgroundColor?.toInt() ?: 0x00000000,
    assRendererEnabled = currentProfile?.assRendererEnabled ?: false
)

/** The subtitles of a source as the player takes them. */
private fun playerSubtitlesOf(from: List<PlayerSubtitlePayload>) = from.map { PlayerSubtitleSource(id = it.id, url = it.url, label = it.name, language = it.language) }

private fun launchExternalPlayer(context: android.content.Context, url: String) {
    try {
        val scheme = Uri.parse(url).scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            Toast.makeText(context, "Unsupported URL scheme", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(url), "video/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: android.content.ActivityNotFoundException) {
        Toast.makeText(context, "No external player found", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun PlayerChoiceDialog(
    onInternal: () -> Unit,
    onExternal: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, Color.White.copy(0.1f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Choose Player",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VoidButton(
                        text = "Internal Player",
                        onClick = onInternal,
                        isPrimary = true,
                        modifier = Modifier.weight(1f)
                    )
                    VoidButton(
                        text = "External Player",
                        onClick = onExternal,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    info: UpdateInfo,
    onUpdate: () -> Unit,
    onDismiss: () -> Unit,
    onDontShowAgain: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, Color.White.copy(0.1f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Update Available",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "v${info.versionName}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (info.changelog.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        info.changelog,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(0.7f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VoidButton(
                        text = "Later",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    VoidButton(
                        text = "Update",
                        onClick = onUpdate,
                        isPrimary = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Don't show again",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(0.4f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onDontShowAgain() }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun UpdateDownloadingDialog(progress: Float, downloadedMb: Float, totalMb: Float, onHide: () -> Unit) {
    Dialog(onDismissRequest = onHide) {
        Box(
            modifier = Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, Color.White.copy(0.1f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Downloading Update",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(0.1f),
                    drawStopIndicator = {}
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    if (totalMb > 0f) "%.1f MB / %.1f MB".format(downloadedMb, totalMb)
                    else "${(progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun UpdateErrorDialog(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .width(480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(1.dp, Color.White.copy(0.1f), RoundedCornerShape(16.dp))
                .padding(24.dp)
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Update Failed",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(0.7f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    VoidButton(
                        text = "Dismiss",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    )
                    VoidButton(
                        text = "Retry",
                        onClick = onRetry,
                        isPrimary = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

private fun buildSourcePayload(
    streams: List<Stream>,
    selectedStream: Stream
): List<PlayerSourceOption> {
    val selectedUrl = resolvePlayableSourceUrl(selectedStream)
    return streams.mapNotNull { stream ->
        val url = resolvePlayableSourceUrl(stream) ?: return@mapNotNull null
        PlayerSourceOption(
            id = url,
            url = url,
            label = sourceDisplayLabel(stream),
            name = stream.name,
            title = stream.title,
            description = stream.description,
            fileIdx = stream.fileIdx ?: -1,
            fileName = stream.behaviorHints?.filename ?: "",
            singleConnection = stream.addonTransportUrl == com.lumera.app.livetv.VodLibrary.TRANSPORT
        )
    }
        .distinctBy { it.url }
        .sortedByDescending { option -> option.url == selectedUrl }
}

private fun canonicalSubtitleUrlForId(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return rawUrl

    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
    val noQuery = trimmed.substringBefore('?').substringBefore('#')
    if (!uri.isAbsolute) return noQuery

    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val host = uri.host?.lowercase(Locale.ROOT)
    val path = uri.encodedPath ?: uri.path
    if (scheme.isNullOrBlank() || host.isNullOrBlank() || path.isNullOrBlank()) {
        return noQuery
    }
    val port = if (uri.port != -1) ":${uri.port}" else ""
    return "$scheme://$host$port$path"
}

private fun buildSubtitleFallbackId(
    resolvedUrl: String,
    language: String?,
    name: String
): String {
    val canonicalUrl = canonicalSubtitleUrlForId(resolvedUrl)
    val canonicalLanguage = language.orEmpty().trim().lowercase(Locale.ROOT)
    val canonicalName = name.trim().lowercase(Locale.ROOT)
    return "lumera-sub:$canonicalLanguage|$canonicalName|$canonicalUrl"
}

private fun buildEmbeddedSubtitlePayload(stream: Stream): List<PlayerSubtitlePayload> {
    return stream.subtitles
        .orEmpty()
        .mapNotNull { subtitle ->
            buildEmbeddedSubtitlePayloadItem(stream, subtitle)
        }
}

private fun buildEmbeddedSubtitlePayloadItem(
    stream: Stream,
    subtitle: StreamSubtitle
): PlayerSubtitlePayload? {
    val rawUrl = subtitle.url?.trim().orEmpty()
    if (rawUrl.isEmpty()) return null

    val resolvedUrl = resolveSubtitleUrl(
        rawUrl = rawUrl,
        addonTransportUrl = subtitle.transportUrl ?: stream.addonTransportUrl
    ) ?: return null

    val fallbackName = subtitleNameFromUrl(resolvedUrl) ?: "Embedded subtitle"
    val name = sanitizeSubtitleSourceName(subtitle.name, fallbackName)
    val language = normalizeSubtitleLanguageTag(subtitle.lang)
    val subtitleId = subtitle.id
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: buildSubtitleFallbackId(
            resolvedUrl = resolvedUrl,
            language = language,
            name = name
        )
    return PlayerSubtitlePayload(
        id = subtitleId,
        url = resolvedUrl,
        name = name,
        language = language
    )
}

private fun buildAddonSubtitlePayload(addonSubtitles: List<AddonSubtitle>): List<PlayerSubtitlePayload> {
    return addonSubtitles.mapNotNull { subtitle ->
        val resolvedUrl = resolveSubtitleUrl(subtitle.url, addonTransportUrl = null) ?: return@mapNotNull null
        val name = sanitizeSubtitleSourceName(subtitle.addonName, "Addon subtitle")
        val language = normalizeSubtitleLanguageTag(subtitle.lang)
        val subtitleId = subtitle.id
            .trim()
            .takeIf { it.isNotEmpty() }
            ?: buildSubtitleFallbackId(
                resolvedUrl = resolvedUrl,
                language = language,
                name = name
            )
        PlayerSubtitlePayload(
            id = subtitleId,
            url = resolvedUrl,
            name = name,
            language = language
        )
    }
}

private fun buildSubtitlePayload(stream: Stream, addonSubtitles: List<AddonSubtitle>): List<PlayerSubtitlePayload> {
    return (buildEmbeddedSubtitlePayload(stream) + buildAddonSubtitlePayload(addonSubtitles))
        .distinctBy { payload ->
            val url = payload.url.lowercase(Locale.ROOT)
            val lang = payload.language.orEmpty().lowercase(Locale.ROOT)
            "$url|$lang"
        }
}

private fun handlePlayerSessionEnd(
    sessionResult: PlayerSessionResult,
    selectedPlaybackId: String,
    playbackTrackSelectionStore: PlaybackTrackSelectionStore,
    sourceSelectionStore: SourceSelectionStore,
    pendingSourceSelection: PendingSourceSelection?,
    onConsumePendingSelection: () -> Unit,
    onResumeHintResolved: (String?) -> Unit,
    rememberSourceSelection: Boolean = true,
    // Left for another episode on purpose: the source worked, so it isn't forgotten as a failed one
    switchedAway: Boolean = false
) {
    val playbackId = selectedPlaybackId.trim()
    if (playbackId.isBlank()) {
        onConsumePendingSelection()
        onResumeHintResolved(null)
        return
    }

    onResumeHintResolved(
        if (!sessionResult.isCompleted && sessionResult.positionMs >= SOURCE_SELECTION_COMMIT_MIN_POSITION_MS) {
            playbackId
        } else {
            null
        }
    )

    val hasAudioTrackSelection = !sessionResult.selectedAudioTrackId.isNullOrBlank()
    val hasSubtitleTrackSelection = !sessionResult.selectedSubtitleTrackId.isNullOrBlank()
    val hasSubtitleDelayChange = sessionResult.subtitleDelayMs != 0L
    if (hasAudioTrackSelection || hasSubtitleTrackSelection || hasSubtitleDelayChange) {
        playbackTrackSelectionStore.updateSelection(
            playbackId = playbackId,
            audioTrackId = sessionResult.selectedAudioTrackId,
            subtitleTrackId = sessionResult.selectedSubtitleTrackId,
            subtitleDelayMs = sessionResult.subtitleDelayMs,
            updateAudio = hasAudioTrackSelection,
            updateSubtitle = hasSubtitleTrackSelection,
            updateSubtitleDelay = true
        )
    }

    pendingSourceSelection?.let { pendingSelection ->
        val pendingPlaybackId = pendingSelection.playbackId.trim()
        if (pendingPlaybackId.isNotEmpty()) {
            val selectedStream = sessionResult.selectedSourceUrl
                ?.let { selectedSourceUrl ->
                    pendingSelection.candidateStreams.firstOrNull { candidate ->
                        resolvePlayableSourceUrl(candidate) == selectedSourceUrl
                    }
                }
                ?: pendingSelection.launchedStream

            val shouldCommitSource = rememberSourceSelection && (sessionResult.isCompleted ||
                sessionResult.positionMs >= SOURCE_SELECTION_COMMIT_MIN_POSITION_MS)
            if (shouldCommitSource) {
                sourceSelectionStore.rememberSelection(pendingPlaybackId, selectedStream)
            } else if (!switchedAway && sessionResult.positionMs <= SOURCE_SELECTION_FAILURE_RESET_MAX_POSITION_MS) {
                val wasPreferred = sourceSelectionStore.findPreferredStream(
                    playbackId = pendingPlaybackId,
                    streams = listOf(selectedStream)
                ) != null
                if (wasPreferred) {
                    sourceSelectionStore.clearSelection(pendingPlaybackId)
                }
            }
        }
    }

    onConsumePendingSelection()
}

private class GridRestoreState {
    var focusedIndex: Int? = null
    var scrollIndex: Int = 0
    var scrollOffset: Int = 0
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var sourceSelectionStore: SourceSelectionStore
    @Inject
    lateinit var playbackTrackSelectionStore: PlaybackTrackSelectionStore
    @Inject
    lateinit var addonRepository: AddonRepository
    @Inject
    lateinit var subtitleRepository: SubtitleRepository
    @Inject
    lateinit var introRepository: IntroRepository
    @Inject
    lateinit var profileConfigurationManager: ProfileConfigurationManager
    @Inject
    lateinit var appUpdateManager: AppUpdateManager
    @Inject
    lateinit var addonDao: AddonDao
    @Inject
    lateinit var streamSortingService: StreamSortingService

    private var splashOverlay: NeonIntroView? = null
    private val _splashFinished = mutableStateOf(false)
    private var poweringOff = false
    // A title Neon Home asked to open, until the right profile is logged in and its page shows
    private val pendingOpen = mutableStateOf<OpenRequest?>(null)
    /** Neon Tokyo OS test files: a file to play in Neon's own player (sk3-measure.ps1), OS app only. */
    private val ntPlay = mutableStateOf<String?>(null)
    /** The name a sent video goes by in the player (EXTRA_PLAY_TITLE), taken with [ntPlay]. */
    private var ntPlayTitle: String? = null
    /** With [ntPlay]: play the file as this episode ("S2:E4 - Name") of a series named as the file. */
    private var ntEpisode: String? = null
    /**
     * With [ntPlay], for CI: the test file kept under this id ("ci:…") in the history, as a title of
     * the catalog is. A loose file has no id and is never kept (the speed critic, round 20), so the
     * Watchlist's "Watched lately" had nothing to show in the walk.
     */
    private var ntPlayId: String? = null
    private fun takeNtPlay(intent: Intent?) {
        if (!com.lumera.app.os.NeonOs.active) return
        intent?.getStringExtra("nt_play")?.takeIf { it.isNotBlank() }?.let {
            ntEpisode = intent.getStringExtra("nt_episode")?.takeIf { e -> e.isNotBlank() }
            ntPlayId = intent.getStringExtra("nt_play_id")?.takeIf { id -> id.startsWith("ci:") }
            ntPlay.value = it
            com.lumera.app.os.OsPlayerPreview.testFile = it
        }
        // A video file or stream sent from the phone (a link to a .mp4 or .m3u8): the same player, not a test file
        intent?.getStringExtra(EXTRA_PLAY_URL)?.takeIf { it.isNotBlank() }?.let {
            ntEpisode = null
            ntPlayId = null
            ntPlay.value = it
            ntPlayTitle = intent?.getStringExtra(EXTRA_PLAY_TITLE)
            com.lumera.app.os.WakeTv.forPhone(this, "a video from a phone")
        }
        intent?.removeExtra(EXTRA_PLAY_URL)
        com.lumera.app.os.OsPlayerPreview.on = intent?.getBooleanExtra("nt_preview", false) == true
        com.lumera.app.os.OsPlayerPreview.resumeAtMs = intent?.getLongExtra("nt_resume_at", 0L) ?: 0L
        com.lumera.app.os.OsPlayerPreview.runUp = intent?.getBooleanExtra("nt_runup", false) == true
        com.lumera.app.os.OsPlayerPreview.stillWatching = intent?.getBooleanExtra("nt_still", false) == true
        com.lumera.app.os.OsPlayerPreview.intervalMs = intent?.getLongExtra("nt_interval", 0L) ?: 0L
        // How many minutes ahead a Live TV reminder comes up (the CI's OS pass, so a programme
        // still a while off can be seen coming up); a minute otherwise
        com.lumera.app.livetv.LiveReminders.leadMs = (intent?.getIntExtra("nt_remind_lead", 0) ?: 0).takeIf { it > 0 }?.let { it * 60_000L } ?: 60_000L
        intent?.removeExtra("nt_play")
        // A made-up SHL game on now for Live TV's score (the CI's OS pass: "Luleå 2–1 Frölunda")
        intent?.getStringExtra("nt_score")?.let { com.lumera.app.livetv.OsLiveScore.fake = it.takeIf(String::isNotBlank) }
        intent?.removeExtra("nt_score")
        // A search to open the Search page on (the CI's OS pass), as the phone remote's search does
        intent?.getStringExtra("nt_search")?.takeIf { it.isNotBlank() }?.let { com.lumera.app.remote_input.phone.RemoteSearch.want(it) }
        intent?.removeExtra("nt_search")
        // A tab to open (the CI's OS pass: "watchlist" for its Watched lately row)
        intent?.getStringExtra("nt_tab")?.takeIf { it.isNotBlank() }?.let { NtTab.wanted.value = it }
        if (intent?.getBooleanExtra("nt_tickets", false) == true) NtTab.tickets = true
        if (intent?.getBooleanExtra("nt_folds", false) == true) NtTab.folds = true
        intent?.removeExtra("nt_folds")
        intent?.removeExtra("nt_tab")
        intent?.removeExtra("nt_tickets")
        if (intent?.getBooleanExtra("nt_stub", false) == true) com.lumera.app.ui.watchlist.OsMorningStub.demo = true
        intent?.removeExtra("nt_stub")
        if (intent?.getBooleanExtra("nt_here", false) == true) { com.lumera.app.ui.watchlist.OsTellHere.now = true; com.lumera.app.ui.watchlist.OsTellHere.slow = true }
        intent?.removeExtra("nt_here")
        // A playlist and guide to open Live TV on (the CI's OS pass serves made-up channels)
        intent?.getStringExtra("nt_iptv")?.takeIf { it.isNotBlank() }?.let { url ->
            val epg = intent.getStringExtra("nt_epg").orEmpty()
            val app = applicationContext
            lifecycleScope.launch {
                val problem = com.lumera.app.livetv.LiveTv.connect(app, com.lumera.app.livetv.IptvSource.M3u(url, epg))
                android.util.Log.i("NeonGuide", "connect ${problem ?: "ok"}")
                if (problem == null) {
                    com.lumera.app.livetv.LiveTv.load(app, force = true)
                    com.lumera.app.livetv.LiveTv.want(com.lumera.app.livetv.LiveTv.GUIDE)
                }
            }
        }
        intent?.removeExtra("nt_iptv")
        // A sources addon to install (the CI's OS pass serves a made-up one whose sources are its
        // test film), so a title's page shows its best source and the held Play its list. Only
        // one on this box itself: no other app can slip one in from afar
        intent?.getStringExtra("nt_addon")?.takeIf { it.startsWith("http://localhost:") || it.startsWith("http://127.0.0.1:") }?.let { url ->
            lifecycleScope.launch {
                val done = runCatching { addonRepository.installAddon(url) }
                android.util.Log.i("NeonTokyoCI", if (done.isSuccess) "addon installed" else "addon failed: ${done.exceptionOrNull()?.javaClass?.simpleName}")
            }
        }
        intent?.removeExtra("nt_addon")
        // A look for the film app, box-wide (the CI's OS pass photographs each)
        intent?.getStringExtra("nt_filmlook")?.let { com.lumera.app.os.OsAppLooks.chooseFilm(this, it) }
        intent?.removeExtra("nt_filmlook")
    }
    // When the app last went out of sight, by the clock that keeps counting while the TV sleeps
    private var stoppedAt = 0L

    override fun onDestroy() {
        dismissSplash()
        com.lumera.app.ui.player.os.FilmAhead.goodbye(this)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PROCESS, PROCESS)
        if (splashOverlay == null) {
            outState.putBoolean(KEY_SPLASH_SHOWN, true)
            outState.putLong(KEY_SPLASH_SHOWN_AT, SystemClock.elapsedRealtime())
        }
    }

    // Neon Tokyo itself is one of the apps the app switcher (Home twice) goes back to
    override fun onPause() {
        super.onPause()
        if (!isFinishing) com.lumera.app.launcher.RecentApps.seen(this, packageName)
        if (!isFinishing) keepOwnPicture()
    }

    /**
     * Neon Tokyo OS: the switcher's card for the films gets a picture of this window the first time
     * the app is left, if the box hasn't one yet (round 29: a card with only the icon, as no Home
     * press had been seen over the films). The window's own drawing only: a playing film's surface
     * isn't in it, so a picture taken as Home is pressed (the overlay's, film and all) is never replaced.
     */
    private fun keepOwnPicture() {
        if (!com.lumera.app.os.NeonOs.active || android.os.Build.VERSION.SDK_INT < 26) return
        if (ownPictureAt == com.lumera.app.launcher.RecentApps.shotsDropped) return
        val app = applicationContext
        val pkg = packageName
        val decor = window?.decorView ?: return
        if (decor.width <= 0 || decor.height <= 0) return
        val w = 1280
        val h = (w * decor.height / decor.width).coerceAtLeast(1)
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        // (the look at the disk and the picture's 3.7 MB made off the main thread, which every
        // pause held for both: 30 disk reads a CI run, the speed critic, round 7; once one is
        // there, looked for again only after the switcher let one go, round 8; on one worker of the
        // process, not a new thread per pause and per copy, round 9)
        ownPictureWork.execute {
            val epoch = com.lumera.app.launcher.RecentApps.shotsDropped
            if (com.lumera.app.launcher.RecentApps.hasShot(app, pkg)) {
                ownPictureAt = epoch
                return@execute
            }
            val bitmap = runCatching { android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888) }.getOrNull() ?: return@execute
            main.post {
                val win = window
                if (win == null || isDestroyed) {
                    bitmap.recycle()
                    return@post
                }
                runCatching {
                    android.view.PixelCopy.request(win, bitmap, { result ->
                        if (result != android.view.PixelCopy.SUCCESS) { bitmap.recycle(); return@request }
                        ownPictureWork.execute {
                            // (unless the overlay's picture, taken as Home was pressed, came in the meantime)
                            if (!com.lumera.app.launcher.RecentApps.hasShot(app, pkg)) {
                                runCatching { com.lumera.app.launcher.RecentApps.keepShot(app, pkg, bitmap) }
                                android.util.Log.i("NeonFilms", "own picture kept for the switcher")
                            }
                            ownPictureAt = epoch
                            bitmap.recycle()
                        }
                    }, main)
                }.onFailure { bitmap.recycle() }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        com.lumera.app.remote_input.phone.RemoteSearch.leftAlone()
        if (!isFinishing) {
            stoppedAt = SystemClock.elapsedRealtime()
            // Looked up while away, so coming back does not wait on the database
            lifecycleScope.launch(Dispatchers.IO) { splashOnReturn = splashEnabled() }
        }
    }

    @Volatile
    private var splashOnReturn = true

    /** This screen was rebuilt from a saved state (see the player's note in [onCreate]'s content). */
    private var restoredFromState = false

    // Back after a while away (Home pressed, the TV asleep), the app switches on with its intro
    override fun onRestart() {
        super.onRestart()
        // A look chosen on Home's theme picker while away
        com.lumera.app.os.OsAppLooks.load(this)
        val away = SystemClock.elapsedRealtime() - stoppedAt
        if (stoppedAt == 0L || away < INTRO_AGAIN_AFTER_MS || splashOverlay != null || poweringOff) return
        if (!NeonIntroView.animationsOn(this) || !splashOnReturn) return
        attachSplashOverlay()
        // Everything under it is already there, so it leaves as soon as it has played
        onSplashAppReady()
    }

    private fun splashEnabled(): Boolean =
        (profileConfigurationManager.getLastActiveProfileId()?.let { id ->
            runBlocking(Dispatchers.IO) { addonDao.getProfileById(id) }
        }?.splashEnabled ?: true).also {
            getSharedPreferences("ui_look", MODE_PRIVATE).edit().putBoolean(KEY_SPLASH_ON, it).apply()
        }

    /**
     * Whether the intro plays, at launch. The answer from the last time the app was put away
     * is kept, so a cold start does not wait for the database to open; it is looked up afresh
     * behind the intro. Only the very first launch asks the database while starting.
     */
    private fun splashEnabledAtLaunch(): Boolean {
        // (the application's own: an activity's context looks for the settings folder on flash first)
        val prefs = applicationContext.getSharedPreferences("ui_look", MODE_PRIVATE)
        if (!prefs.contains(KEY_SPLASH_ON)) return splashEnabled()
        lifecycleScope.launch(Dispatchers.IO) { splashEnabled() }
        return prefs.getBoolean(KEY_SPLASH_ON, true)
    }

    /** The first screen has something to show: the intro leaves as soon as it has played. */
    private fun onSplashAppReady() {
        splashOverlay?.appReady()
    }

    private fun dismissSplash() {
        splashOverlay?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        splashOverlay = null
        _splashFinished.value = true
    }

    private fun attachSplashOverlay() {
        // The emulator test holds the intro still for a moment to photograph it
        val holdAt = intent?.getFloatExtra("nt_intro_hold", -1f) ?: -1f
        val intro = NeonIntroView(this, holdAt.toDouble()) { dismissSplash() }
        addContentView(intro, android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        splashOverlay = intro
    }

    /**
     * Leaves the app the way an old TV switches off: the picture folds into a neon line, which
     * runs back into a dot that goes out. Keys are ignored meanwhile.
     */
    private fun powerOff() {
        if (poweringOff || isFinishing) return
        poweringOff = true
        // An intro still playing just goes; the update popup it holds back stays away too
        splashOverlay?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        splashOverlay = null
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        if (content == null || content.width == 0 || !NeonIntroView.animationsOn(this)) {
            closeApp()
            return
        }
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK))
        val powerOff = NeonPowerOffView(this, content) { closeApp() }
        (window.decorView as android.view.ViewGroup).addView(powerOff, android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        ))
        powerOff.start()
    }

    /** Closes the app, with the black it ends on fading into the home screen. */
    private fun closeApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, android.R.anim.fade_out)
            finishAffinity()
        } else {
            finishAffinity()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, android.R.anim.fade_out)
        }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        poweringOff || com.lumera.app.os.OneBack.begins(this, event) || com.lumera.app.ui.player.os.OsMini.key(event) || com.lumera.app.ui.motion.KeyPace.drop(event) || com.lumera.app.os.OsSounds.around(event) { com.lumera.app.os.OsFocus.key { super.dispatchKeyEvent(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        com.lumera.app.os.OsSounds.init(this)
        // (the tickets' words and company, read before the page that shows them asks on the main thread)
        if (com.lumera.app.os.NeonOs.box) lifecycleScope.launch(Dispatchers.IO) {
            listOf("os_tickets_word", "os_tickets_with", "os_year_seen").forEach { applicationContext.getSharedPreferences(it, MODE_PRIVATE).all }
        }
        com.lumera.app.os.OsAppLooks.load(this)
        // Sanitize saved state: R8 can obfuscate Parcelable class names, causing
        // BadParcelableException on process-death restore. Clear the bundle if corrupt.
        val safeState = savedInstanceState?.let { bundle ->
            try {
                bundle.keySet() // forces unparcel — throws if any class is missing
                bundle
            } catch (_: android.os.BadParcelableException) {
                null
            }
        }
        super.onCreate(safeState)
        restoredFromState = safeState != null
        com.lumera.app.os.NeonOs.fullScreen(this)
        // (as it is really started, not as Android opens it again after its process was put away: the
        // intent is then still the one that first started it, and the film or link sent from the
        // phone days ago began by itself; the speed critic, round 18)
        if (savedInstanceState == null) {
            OpenRequest.from(intent)?.let { pendingOpen.value = it; wakeFor(it) }
            takeNtPlay(intent)
        }
        window.setFormat(android.graphics.PixelFormat.RGBA_8888)

        // Fix sideload launch bug: pressing Home and returning re-creates the activity
        // instead of resuming it when the APK was installed via adb/sideload.
        if (!isTaskRoot && intent.hasCategory(Intent.CATEGORY_LAUNCHER)
            && Intent.ACTION_MAIN == intent.action) {
            finish()
            return
        }

        val splashEnabledInProfile = splashEnabledAtLaunch()
        // Brought back after the TV slept and the app was put away: the intro plays again when
        // it has been a while, not when the screen was only turned or rebuilt a moment ago
        val shownAgo = safeState?.getLong(KEY_SPLASH_SHOWN_AT, 0L)?.takeIf { it > 0L }?.let { SystemClock.elapsedRealtime() - it }
        val shownLately = safeState?.getBoolean(KEY_SPLASH_SHOWN) == true && (shownAgo == null || shownAgo in 0 until INTRO_AGAIN_AFTER_MS)
        // No intro when the system's animations are switched off
        val showSplash = splashEnabledInProfile && !shownLately && NeonIntroView.animationsOn(this)
        if (!showSplash) _splashFinished.value = true

        setContent { com.lumera.app.ui.motion.GlideScroll {

            val mainViewModel = hiltViewModel<MainViewModel>()
            val themeManager = hiltViewModel<ThemeManager>()
            val currentProfile by mainViewModel.activeProfile.collectAsState()
            // Back in front: progress made on the phone meanwhile comes in (Stremio Continue watching)
            androidx.compose.runtime.DisposableEffect(mainViewModel) {
                val resumeObserver = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) mainViewModel.onResumed()
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) { mainViewModel.onStopped(); com.lumera.app.ui.AppAway.left() }
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_START) com.lumera.app.ui.AppAway.back()
                }
                this@MainActivity.lifecycle.addObserver(resumeObserver)
                onDispose { this@MainActivity.lifecycle.removeObserver(resumeObserver) }
            }
            var sessionProfileId by rememberSaveable { mutableStateOf<Int?>(null) }
            // (Neon Tokyo OS: another profile was asked for by hand, so who is watching is asked; else the
            // one whose Home it is watches, OsHousehold)
            var askWho by rememberSaveable { mutableStateOf(!com.lumera.app.os.NeonOs.box) }
            var sessionRestoreAttemptedProfileId by rememberSaveable { mutableStateOf<Int?>(null) }
            var activeView by rememberSaveable { mutableStateOf("menu") }
            var selectedMovieId by rememberSaveable { mutableStateOf("") }
            var selectedMovieType by rememberSaveable { mutableStateOf("movie") }
            var selectedVideoUrl by rememberSaveable { mutableStateOf("") }
            var selectedTrailerAudioUrl by rememberSaveable { mutableStateOf("") }
            var torrentProgress by remember { mutableStateOf<TorrentProgress?>(null) }
            var selectedMovieTitle by rememberSaveable { mutableStateOf("") }
            var selectedMoviePoster by rememberSaveable { mutableStateOf("") }
            var selectedMovieBackground by rememberSaveable { mutableStateOf("") }
            var selectedMovieLogo by rememberSaveable { mutableStateOf("") }
            var selectedAddonBaseUrl by rememberSaveable { mutableStateOf<String?>(null) }
            var detailsResumePlaybackHint by rememberSaveable { mutableStateOf<String?>(null) }
            // "Fortsätt på TV:n": the details page plays this title as soon as it is open
            var handoffAutoPlayId by remember { mutableStateOf<String?>(null) }
            var handoffNavToken by remember { mutableStateOf(0) }
            var trailerReturnToken by rememberSaveable { mutableStateOf(0) }
            var isTrailerLoading by remember { mutableStateOf(false) }
            var showTrailerError by remember { mutableStateOf(false) }
            var selectedPlaybackId by rememberSaveable { mutableStateOf("") }
            var selectedPlaybackType by rememberSaveable { mutableStateOf("movie") }
            var selectedPlaybackTitle by rememberSaveable { mutableStateOf("") }
            var selectedPlaybackPoster by rememberSaveable { mutableStateOf("") }
            var previousView by rememberSaveable { mutableStateOf("menu") }
            val playerState = remember { PlayerState() }
            // Opened again from a saved state (the TV rebuilt the app while it was away, or dropped
            // it mid-film and started it anew): the player is never rebuilt from that state. Its
            // sources and stream are gone with the old screen (a torrent's local stream with the old
            // process), and it came back as a black screen after Who's watching (Adrian, 26 Dec).
            // Back on the film's page instead, where Play resumes from where it was.
            remember {
                if (restoredFromState && activeView == "player") {
                    android.util.Log.i("NeonFilms", "back from a saved state: the film's page, not the player")
                    activeView = if (selectedMovieId.isNotBlank()) "details" else "menu"
                }
                0
            }
            // (what the player was given, its sources and episodes, went with the old process)
            remember {
                if (safeState != null && safeState.getString(KEY_PROCESS) != PROCESS) {
                    activeView = com.lumera.app.domain.viewInNewProcess(activeView, selectedMovieId)
                }
                true
            }
            // Neon Tokyo OS: a film in the corner. The page it came from comes back under it; what
            // was picked then is held, so pages opened meanwhile never change what plays, and given
            // back when it comes out full screen
            var viewBeforePlayer by remember { mutableStateOf("menu") }
            LaunchedEffect(activeView) { if (activeView != "player") viewBeforePlayer = activeView }
            var miniSnap by remember { mutableStateOf<MiniSnap?>(null) }
            val osMini = com.lumera.app.ui.player.os.OsMini
            SideEffect {
                osMini.full = {
                    miniSnap?.let { m ->
                        selectedPlaybackId = m.playbackId
                        selectedPlaybackType = m.playbackType
                        selectedPlaybackTitle = m.playbackTitle
                        selectedPlaybackPoster = m.playbackPoster
                        selectedVideoUrl = m.videoUrl
                        selectedTrailerAudioUrl = m.trailerAudioUrl
                        selectedMovieId = m.movieId
                        selectedMovieType = m.movieType
                        selectedMovieTitle = m.movieTitle
                        selectedMoviePoster = m.moviePoster
                        selectedMovieBackground = m.movieBackground
                        selectedMovieLogo = m.movieLogo
                        selectedAddonBaseUrl = m.addonBaseUrl
                    }
                    miniSnap = null
                    osMini.on = false
                    activeView = "player"
                }
            }
            val goMini: () -> Unit = {
                miniSnap = MiniSnap(
                    selectedPlaybackId, selectedPlaybackType, selectedPlaybackTitle, selectedPlaybackPoster,
                    selectedVideoUrl, selectedTrailerAudioUrl, selectedMovieId, selectedMovieType,
                    selectedMovieTitle, selectedMoviePoster, selectedMovieBackground, selectedMovieLogo,
                    selectedAddonBaseUrl
                )
                osMini.on = true
                // (a loose file started from nowhere has no page of its own: the film app's home)
                activeView = viewBeforePlayer.takeIf { it != "player" && (it != "details" || selectedMovieId.isNotBlank()) } ?: "menu"
            }


            LaunchedEffect(currentProfile?.id) {
                val profileId = currentProfile?.id
                if (profileId != null) {
                    sessionProfileId = profileId
                    sessionRestoreAttemptedProfileId = null
                }
            }

            // Neon Tokyo OS: Home changed hands while the film app stood behind it: the one whose Home it
            // is now watches. A film under way is not taken from anyone
            if (com.lumera.app.os.NeonOs.box) {
                val householdModel = hiltViewModel<ProfileViewModel>()
                val homeIsOf by com.lumera.app.launcher.HomeProfiles.get(this@MainActivity).activeId.collectAsState()
                var homeWasOf by remember { mutableStateOf(homeIsOf) }
                LaunchedEffect(homeIsOf, activeView == "player") {
                    if (homeIsOf == homeWasOf || activeView == "player") return@LaunchedEffect
                    homeWasOf = homeIsOf
                    val from = currentProfile?.id ?: return@LaunchedEffect
                    val who = householdModel.ofTheHousehold() ?: return@LaunchedEffect
                    if (who == from) return@LaunchedEffect
                    android.util.Log.i("NeonProfiles", "Home changed hands: profile $who watches")
                    osMini.close("another profile")
                    activeView = "menu"
                    sessionProfileId = who
                    sessionRestoreAttemptedProfileId = who
                    mainViewModel.login(who)
                }
            }

            // What a player leaves behind, put away when it closes and when something asked for from
            // outside (Home, a phone, a search) takes its place: a next episode still being looked up
            // started over the new page, and the old series' source list stood over the next film
            // (the speed critic, round 20)
            val leavePlayer = {
                playerState.episodeSwitchJob?.cancel()
                playerState.episodeSwitchJob = null
                playerState.isEpisodeSwitchLoading = false
                playerState.pendingEpisodeSwitch = null
                playerState.pendingSourceSelection = null
                playerState.showPlayerChoiceDialog = false
                if (activeView == "player" || torrentProgress != null) stopService(Intent(this@MainActivity, TorrentService::class.java))
                torrentProgress = null
            }

            // Continue watching on Neon Home: log in as the profile whose row it was, then open the title
            val openRequest by pendingOpen
            LaunchedEffect(openRequest, currentProfile?.id) {
                val open = openRequest ?: return@LaunchedEffect
                if (open.profileId == OPEN_ANY_PROFILE && currentProfile == null) {
                    // (sent before the box had a profile: shown for the first one made or chosen)
                    android.util.Log.i("HandoffOpen", "page of ${open.id} waits for a profile (none in use yet)")
                    com.lumera.app.overlay.OpeningHold.under(this@MainActivity)
                    return@LaunchedEffect
                }
                if (open.profileId != OPEN_ANY_PROFILE && currentProfile?.id != open.profileId) {
                    android.util.Log.i("HandoffOpen", "page of ${open.id} waits for profile ${open.profileId} (now ${currentProfile?.id})")
                    if (sessionProfileId != open.profileId || sessionRestoreAttemptedProfileId != open.profileId) {
                        activeView = "menu"
                        sessionProfileId = open.profileId
                        sessionRestoreAttemptedProfileId = open.profileId
                        mainViewModel.login(open.profileId)
                    }
                    // (a log-in that stands still is seen, not a picture held over it for eight seconds)
                    delay(1_500)
                    com.lumera.app.overlay.OpeningHold.under(this@MainActivity)
                    return@LaunchedEffect
                }
                if (open.type == com.lumera.app.livetv.LiveTv.OPEN_TYPE) {
                    // A channel from Neon Home's Live TV row: the Live TV tab plays it
                    com.lumera.app.livetv.LiveTv.want(open.id)
                    // (a film in the corner has nothing open on the screen to leave)
                    if (!osMini.on) leavePlayer()
                    activeView = "menu"
                    pendingOpen.value = null
                    return@LaunchedEffect
                }
                leavePlayer()
                val wasOnDetails = activeView == "details"
                // (the art the opener already knows stands in on the page while it loads, as when a
                // poster in the app opens it: from "What should we watch?" the page came up as a dark
                // blank, whole-OS critic round 53)
                com.lumera.app.ui.components.DetailsHint.put("${open.type}:${open.id}", open.background.ifBlank { null }, open.poster.ifBlank { null }, open.name)
                if (com.lumera.app.os.NeonOs.active && open.name.isNotBlank()) com.lumera.app.ui.components.DetailsHint.card("${open.type}:${open.id}", open.card)
                selectedMovieId = open.id
                selectedMovieType = open.type
                selectedMovieTitle = open.name
                selectedMoviePoster = open.poster
                selectedMovieBackground = open.background
                selectedMovieLogo = open.logo
                selectedAddonBaseUrl = null
                // A hand-off names the episode to pick up; the page plays it when it is open
                detailsResumePlaybackHint = open.video.takeIf { open.autoPlay && open.type == "series" && it.isNotBlank() && it != open.id }
                handoffAutoPlayId = if (open.autoPlay) open.id else null
                // (every title asked for from outside, not only a hand-off: with another title's page still
                // open here, one chosen on Home showed that old page; run 784 of the OS)
                handoffNavToken++
                if (open.autoPlay) {
                    android.widget.Toast.makeText(
                        this@MainActivity,
                        if (open.from.isNotBlank()) osEn("Fortsätter från ${open.from}", "Continuing from ${open.from}") else osEn("Fortsätter där du slutade", "Picking up where you left off"),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
                selectedPlaybackId = open.video.ifBlank { open.id }
                selectedPlaybackType = open.type
                selectedPlaybackTitle = open.name
                selectedPlaybackPoster = open.poster
                if (!wasOnDetails) previousView = "menu"
                activeView = "details"
                pendingOpen.value = null
                // (one that plays by itself keeps the picture until the player stands: the page showed
                // itself for a moment between; DetailsScreen lifts it where nothing came to play)
                if (!open.autoPlay) com.lumera.app.overlay.OpeningHold.under(this@MainActivity)
                android.util.Log.i("HandoffOpen", "page of ${open.id} shown (was ${if (wasOnDetails) "details" else "menu"})")
            }

            // (the player, or the question which one plays it, stands under Home's held picture)
            LaunchedEffect(activeView == "player", playerState.showPlayerChoiceDialog) {
                if (activeView == "player" || playerState.showPlayerChoiceDialog) com.lumera.app.overlay.OpeningHold.under(this@MainActivity)
            }

            LaunchedEffect(currentProfile, sessionProfileId, sessionRestoreAttemptedProfileId) {
                if (currentProfile != null) return@LaunchedEffect
                val profileIdToRestore = sessionProfileId ?: return@LaunchedEffect
                if (sessionRestoreAttemptedProfileId == profileIdToRestore) return@LaunchedEffect

                sessionRestoreAttemptedProfileId = profileIdToRestore
                mainViewModel.login(profileIdToRestore)
            }

            // Resolve theme from profile's themeId
            val currentTheme by themeManager.currentTheme.collectAsState()

            // Who's watching? comes in the house neon, or in the glass theme the last one to
            // watch had, so leaving a calm profile doesn't flash back to neon
            val uiPrefs = remember { getSharedPreferences("ui_look", MODE_PRIVATE) }
            var pickerThemeId by remember { mutableStateOf(uiPrefs.getString("picker_theme", null) ?: com.lumera.app.os.NeonOs.baseThemeId) }
            // From the profile itself, not the theme in use: that one goes back to neon on the way out
            // (on Neon Tokyo OS a look chosen for the whole box comes before the profile's own)
            val boxFilm = com.lumera.app.os.OsAppLooks.filmNow()
            val profileThemeId = boxFilm.ifEmpty { currentProfile?.themeId }
            LaunchedEffect(profileThemeId) {
                val themeId = profileThemeId ?: return@LaunchedEffect
                val wanted = if (com.lumera.app.ui.theme.UiStyle.of(themeId) == com.lumera.app.ui.theme.UiStyle.Glass) themeId else DefaultThemes.NEON_TOKYO.id
                if (wanted != pickerThemeId) {
                    pickerThemeId = wanted
                    uiPrefs.edit().putString("picker_theme", wanted).apply()
                }
            }

            // Get round corners setting from profile (default true)
            val roundCorners = currentProfile?.roundCorners ?: true
            val hubRoundCorners = currentProfile?.hubRoundCorners ?: true
            
            // Update theme when profile changes
            LaunchedEffect(currentProfile, boxFilm) {
                currentProfile?.let { profile ->
                    themeManager.setCurrentProfile(profile.id, boxFilm.ifEmpty { profile.themeId })
                }
            }

            // Auto-check for updates on launch
            val updateState by appUpdateManager.state.collectAsState()
            var updateDismissed by rememberSaveable { mutableStateOf(false) }
            val updateScope = rememberCoroutineScope()
            // The emulator test passes nt_ci so the popup does not cover the screens under test
            val ciRun = remember { intent?.getBooleanExtra("nt_ci", false) == true }
            var updateDownloadStarted by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(Unit) { if (!ciRun) appUpdateManager.checkForUpdate() }
            // Neon Tokyo OS test files: `--es nt_play <url>` plays one file in Neon's own player once a
            // profile is in (tools/sk3/testfiles/sk3-measure.ps1). The Google TV app never sets it.
            val ntPlayUrl = ntPlay.value
            LaunchedEffect(currentProfile?.id, ntPlayUrl) {
                val url = ntPlayUrl ?: return@LaunchedEffect
                if (currentProfile == null) {
                    android.util.Log.i("NeonSignal", "waiting for a profile to play $url")
                    return@LaunchedEffect
                }
                ntPlay.value = null
                android.util.Log.i("NeonSignal", "play $url")
                osMini.close("another film")
                leavePlayer()
                // (its sources, subtitles and episodes are the last film's)
                playerState.selectedPlayerSources = emptyList()
                playerState.selectedPlayerSubtitles = emptyList()
                playerState.currentEpisodeList = emptyList()
                playerState.currentStream = null
                selectedPlaybackId = ntPlayId.orEmpty()
                ntPlayId = null
                // (a video sent from the phone goes by its own name; a test file by the file's)
                val fileName = ntPlayTitle?.takeIf { it.isNotBlank() }
                    ?: android.net.Uri.decode(url.substringAfterLast('/')).substringBeforeLast('.')
                ntPlayTitle = null
                // (`--es nt_episode "S2:E4 - Name"`: played as an episode of a series named as the
                // file, so the player's episode line can be seen in CI)
                val episode = ntEpisode
                ntEpisode = null
                selectedPlaybackType = if (episode != null) "series" else "movie"
                selectedPlaybackTitle = episode ?: fileName
                // A loose file: nothing of the last film opened (its logo, name, poster) goes with it
                selectedMovieTitle = if (episode != null) fileName else ""
                selectedMovieLogo = ""
                selectedPlaybackPoster = ""
                selectedTrailerAudioUrl = ""
                selectedVideoUrl = url
                activeView = "player"
            }

            val playKept: ((String) -> Unit)? = remember { if (com.lumera.app.BuildConfig.NEON_OS) { uri: String -> ntPlay.value = uri } else null }
            LumeraTheme(theme = currentTheme) {
                CompositionLocalProvider(
                    LocalRoundCorners provides roundCorners,
                    LocalHubRoundCorners provides hubRoundCorners,
                    com.lumera.app.ui.details.LocalOsPlayKept provides playKept
                ) {
                LumeraBackground {
                    // (Neon Tokyo OS: a title asked for stands there while the film app makes ready)
                    val onItsWay = openRequest?.takeIf { com.lumera.app.os.NeonOs.active && currentProfile == null && it.name.isNotBlank() && it.type != com.lumera.app.livetv.LiveTv.OPEN_TYPE }
                    if (currentProfile == null) {
                        // Double-back-to-exit on profile selection
                        var lastBackPressMs by remember { mutableStateOf(0L) }
                        BackHandler {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastBackPressMs < DOUBLE_BACK_EXIT_WINDOW_MS) {
                                powerOff()
                            } else {
                                lastBackPressMs = now
                            }
                        }

                        val isRestoringSession = sessionProfileId != null
                        if (!isRestoringSession) {
                            // PROFILE SELECTION / CREATION
                            // Profile selection always uses the house Neon Tokyo look
                            LumeraTheme(theme = DefaultThemes.getById(pickerThemeId)) {
                                val profileViewModel = hiltViewModel<ProfileViewModel>()
                                val profiles by profileViewModel.profiles.collectAsState()
                                // The intro fades into the profiles, so it waits for them to be there
                                val profilesLoading by profileViewModel.isLoading.collectAsState()
                                LaunchedEffect(profilesLoading, askWho) {
                                    if (profilesLoading) return@LaunchedEffect
                                    if (!askWho) {
                                        val who = profileViewModel.ofTheHousehold()
                                        if (who != null) {
                                            if (sessionProfileId == null) {
                                                sessionProfileId = who
                                                sessionRestoreAttemptedProfileId = who
                                                mainViewModel.login(who)
                                            }
                                            return@LaunchedEffect
                                        }
                                        askWho = true
                                    }
                                    onSplashAppReady()
                                }

                                // (the first time, the rows' catalogs are fetched: a second or two of the deep
                                // blue the rows open on, and words only if it takes longer)
                                if (!askWho) {
                                    if (onItsWay != null) com.lumera.app.ui.details.OsPageOnItsWay(onItsWay.card)
                                    else {
                                        com.lumera.app.ui.components.DeepBlueBackdrop()
                                        com.lumera.app.ui.profiles.OsHouseholdWait()
                                    }
                                } else {
                                    // (who is watching is asked first: seen at once, not under the picture of what was asked for)
                                    LaunchedEffect(Unit) { com.lumera.app.overlay.OpeningHold.under(this@MainActivity) }
                                    ProfileScreen(
                                    profiles = profiles,
                                    onProfileSelected = {
                                        askWho = !com.lumera.app.os.NeonOs.box
                                        sessionProfileId = it.id
                                        sessionRestoreAttemptedProfileId = null
                                        mainViewModel.login(it.id)
                                    }
                                )
                                }
                            }
                        } else if (onItsWay != null) com.lumera.app.ui.details.OsPageOnItsWay(onItsWay.card)
                    } else {
                        // MAIN APP CONTENT
                        LaunchedEffect(Unit) { onSplashAppReady() }
                        var currentNav by remember { mutableStateOf(NavDestination.Home) }
                        // (Live TV plays its own picture: the corner film stops there, its place kept)
                        LaunchedEffect(currentNav) { if (currentNav == NavDestination.LiveTv) osMini.close("Live TV") }
                        val wantedChannel by com.lumera.app.livetv.LiveTv.wanted.collectAsState()
                        LaunchedEffect(wantedChannel) {
                            if (wantedChannel != null) {
                                // (asked for with a film or a title's page still up here: "Watch now" on a
                                // match opened that page, and the channel came once it was backed out of;
                                // "On TV now" on a title page tunes the channel, so the page gives way.
                                // A film in the corner keeps what it plays with)
                                if (activeView != "menu") {
                                    if (!osMini.on) leavePlayer()
                                    activeView = "menu"
                                }
                                currentNav = NavDestination.LiveTv
                            }
                        }
                        // A search typed or said on the phone remote: the Search tab takes it
                        val ntTab by NtTab.wanted.collectAsState()
                        LaunchedEffect(ntTab) {
                            if (ntTab == "watchlist") {
                                activeView = "menu"
                                currentNav = NavDestination.Watchlist
                                NtTab.wanted.value = null
                            } else if (ntTab == "home" && com.lumera.app.os.NeonOs.active) {
                                // (OS test hook: the film app's home, as the corner film's test starts from it)
                                activeView = "menu"
                                currentNav = NavDestination.Home
                                NtTab.wanted.value = null
                            }
                        }
                        val remoteSearch by com.lumera.app.remote_input.phone.RemoteSearch.wanted.collectAsState()
                        LaunchedEffect(remoteSearch) {
                            if (remoteSearch != null) {
                                if (!osMini.on) leavePlayer()
                                activeView = "menu"
                                currentNav = NavDestination.Search
                            }
                        }
                        
                        // Grid view state
                        var gridViewTitle by rememberSaveable { mutableStateOf("") }
                        var gridViewItems by remember { mutableStateOf<List<MetaItem>>(emptyList()) }
                        var gridViewConfigId by rememberSaveable { mutableStateOf("") }
                        // (the tab whose rows the grid's page came from)
                        var rowsTab by rememberSaveable { mutableStateOf("home") }
                        val gridRestoreState = remember { GridRestoreState() }

                        // Search focus restoration
                        val searchMoviesViewMoreRequester = remember { FocusRequester() }
                        val searchSeriesViewMoreRequester = remember { FocusRequester() }
                        val searchResultsRequester = remember { FocusRequester() }
                        val searchDiscoverRequester = remember { FocusRequester() }
                        var searchFocusTarget by remember { mutableStateOf<String?>(null) }
                        var searchLastFocusedId by remember { mutableStateOf<String?>(null) }

                        // Track where we came from for proper back navigation
                        val uiScope = rememberCoroutineScope()
                        val episodeAhead = remember(playerState, uiScope) {
                            com.lumera.app.ui.player.EpisodeAhead(
                                uiScope,
                                askSources = { id -> addonRepository.getStreams("series", id, patienceMs = if (com.lumera.app.os.NeonOs.active) 5_000L else null, waitFor = playerState.currentStream?.addonTransportUrl,
                                    // (picked by itself, it is picked from the add-on being watched: once that one has answered the rest get a moment)
                                    graceMs = if (com.lumera.app.os.NeonOs.active && (currentProfile?.autoplayNextEpisode == true || currentProfile?.autoSelectSource == true)) 700L else null) },
                                askSubtitles = { id -> subtitleRepository.getSubtitles("series", id) }
                            )
                        }

                        // Focus Traffic Control
                        val drawerRequesters = remember { NavDestination.values().associateWith { FocusRequester() } }
                        val homeEntryRequester = remember { FocusRequester() }
                        val searchEntryRequester = remember { FocusRequester() }
                        val settingsEntryRequester = remember { FocusRequester() }
                        val watchlistEntryRequester = remember { FocusRequester() }
                        val liveTvEntryRequester = remember { FocusRequester() }

                        // (Neon Tokyo OS: a tab the focus rests on in the menu has its rows ready before OK)
                        if (com.lumera.app.os.NeonOs.active) {
                            val rows = mapOf(NavDestination.Home to rowsOf("home"), NavDestination.Movies to rowsOf("movies"), NavDestination.Series to rowsOf("series"))
                            DisposableEffect(currentProfile) {
                                val ahead: (NavDestination) -> Unit = { to -> rows[to]?.loadScreen(if (to == NavDestination.Home) "home" else if (to == NavDestination.Movies) "movies" else "series", currentProfile, returned = true) }
                                OsTabAhead.rested = ahead
                                onDispose { if (OsTabAhead.rested === ahead) OsTabAhead.rested = null }
                            }
                        }

                        // STATE CHANGE TRIGGER:
                        LaunchedEffect(currentNav, activeView) {
                            if (activeView != "menu") return@LaunchedEffect
                            when(currentNav) {
                                // HomeScreen requests focus itself once data is ready.
                                // Avoid requesting early into the loading placeholder, which can
                                // cause a brief nav -> content -> nav -> content flicker.
                                NavDestination.Home, NavDestination.Movies, NavDestination.Series -> Unit
                                NavDestination.Search -> {
                                    if (com.lumera.app.os.NeonOs.active) {
                                        // (the OS: the focus is on the page in its first frame)
                                        val to = when (searchFocusTarget) {
                                            "movies" -> searchMoviesViewMoreRequester
                                            "series" -> searchSeriesViewMoreRequester
                                            "poster" -> searchResultsRequester
                                            "discover" -> searchDiscoverRequester
                                            else -> searchEntryRequester
                                        }
                                        searchFocusTarget = null
                                        if (!com.lumera.app.os.OsFocus.whenThere(to) && to !== searchEntryRequester) com.lumera.app.os.OsFocus.whenThere(searchEntryRequester)
                                        return@LaunchedEffect
                                    }
                                    delay(200) // Increased for stability
                                    val target = searchFocusTarget
                                    if (target != null) {
                                        searchFocusTarget = null
                                        when (target) {
                                            "movies" -> searchMoviesViewMoreRequester.requestFocus()
                                            "series" -> searchSeriesViewMoreRequester.requestFocus()
                                            "poster" -> searchResultsRequester.requestFocus()
                                            "discover" -> searchDiscoverRequester.requestFocus()
                                        }
                                    } else {
                                        searchEntryRequester.requestFocus()
                                    }
                                }
                                NavDestination.Settings -> {
                                    if (com.lumera.app.os.NeonOs.active) { com.lumera.app.os.OsFocus.whenThere(settingsEntryRequester); return@LaunchedEffect }
                                    delay(200) // Increased for stability
                                    settingsEntryRequester.requestFocus()
                                }
                                NavDestination.Watchlist -> {
                                    if (com.lumera.app.os.NeonOs.active) { com.lumera.app.os.OsFocus.whenThere(watchlistEntryRequester); return@LaunchedEffect }
                                    delay(200)
                                    watchlistEntryRequester.requestFocus()
                                }
                                NavDestination.LiveTv -> {
                                    if (com.lumera.app.os.NeonOs.active) { com.lumera.app.os.OsFocus.whenThere(liveTvEntryRequester); return@LaunchedEffect }
                                    delay(200)
                                    runCatching { liveTvEntryRequester.requestFocus() }
                                }
                                else -> Unit
                            }
                        }

                        // Neon Tokyo OS: a film gone to the corner lets go of the focus a moment after the
                        // page came back under it, and it fell to the first thing there, the profile, with
                        // the menu open: the page takes it back (critic film round 67)
                        if (com.lumera.app.os.NeonOs.active) LaunchedEffect(osMini.on) {
                            if (!osMini.on || activeView != "menu") return@LaunchedEffect
                            repeat(4) { androidx.compose.runtime.withFrameNanos { } }
                            val got = com.lumera.app.os.OsFocus.whenThere(when (currentNav) {
                                NavDestination.Search -> searchEntryRequester
                                NavDestination.Settings -> settingsEntryRequester
                                NavDestination.Watchlist -> watchlistEntryRequester
                                NavDestination.LiveTv -> liveTvEntryRequester
                                else -> homeEntryRequester
                            })
                            android.util.Log.i("NeonMoments", if (got) "corner film: the page has the focus" else "corner film: nothing on the page took the focus")
                        }

                        // Focus restoration after navPosition change (Crossfade animation)
                        val navPosition = currentProfile?.navPosition ?: "left"
                        LaunchedEffect(navPosition) {
                            if (activeView == "menu" && currentNav == NavDestination.Settings) {
                                delay(450) // Wait for Crossfade (400ms) + buffer
                                settingsEntryRequester.requestFocus()
                            }
                        }


                            // CONDITIONAL NAVIGATION RENDERING (no animation)
                            val view = activeView
                            Box(Modifier.fillMaxSize().depthEnter(view).sinkWithLights()) {
                            if (view == "menu") {
                                // Double-back-to-exit: two rapid back presses exit the app
                                var lastBackPressMs by remember { mutableStateOf(0L) }
                                var settingsContentFocused by remember { mutableStateOf(false) }

                                // Shared content composable
                                // Shared navigation handler
                                val handleNavigate: (NavDestination) -> Unit = { destination ->
                                    if (destination == NavDestination.Exit) {
                                        powerOff()
                                    } else if (currentNav == destination) {
                                        // Already here - just focus content
                                        when(destination) {
                                            NavDestination.Home, NavDestination.Movies, NavDestination.Series -> homeEntryRequester.requestFocus()
                                            NavDestination.Search -> searchEntryRequester.requestFocus()
                                            NavDestination.Settings -> settingsEntryRequester.requestFocus()
                                            NavDestination.Watchlist -> watchlistEntryRequester.requestFocus()
                                            NavDestination.LiveTv -> { runCatching { liveTvEntryRequester.requestFocus() } }
                                            else -> {}
                                        }
                                    } else {
                                        if (currentNav == NavDestination.Search) searchFocusTarget = null
                                        if (currentNav == NavDestination.Settings) settingsContentFocused = false
                                        currentNav = destination
                                    }
                                }

                                // Shared enter content handler
                                val handleEnterContent: () -> Unit = {
                                    // (OS: Right pressed while the page is still on its way was lost, and the OK
                                    // after it met the profile: the page takes the focus as soon as it stands)
                                    if (com.lumera.app.os.NeonOs.active) uiScope.launch {
                                        com.lumera.app.os.OsFocus.whenThere(when (currentNav) {
                                            NavDestination.Search -> searchEntryRequester
                                            NavDestination.Settings -> settingsEntryRequester
                                            NavDestination.Watchlist -> watchlistEntryRequester
                                            NavDestination.LiveTv -> liveTvEntryRequester
                                            else -> homeEntryRequester
                                        }, now = true, most = 180)
                                    } else when(currentNav) {
                                        NavDestination.Home, NavDestination.Movies, NavDestination.Series -> homeEntryRequester.requestFocus()
                                        NavDestination.Search -> searchEntryRequester.requestFocus()
                                        NavDestination.Settings -> settingsEntryRequester.requestFocus()
                                        NavDestination.Watchlist -> watchlistEntryRequester.requestFocus()
                                        NavDestination.LiveTv -> { runCatching { liveTvEntryRequester.requestFocus() } }
                                        else -> {}
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onPreviewKeyEvent { event ->
                                            if (settingsContentFocused) return@onPreviewKeyEvent false
                                            if (event.key == Key.Back && event.type == KeyEventType.KeyDown) {
                                                // When the key was pressed rather than when it got here, so a slow
                                                // frame between two quick presses can't split them
                                                val now = event.nativeKeyEvent.eventTime
                                                if (now - lastBackPressMs < DOUBLE_BACK_EXIT_WINDOW_MS) {
                                                    // (with a film in the corner, Back twice brings it back full
                                                    // screen rather than leaving the app)
                                                    if (!osMini.toFull()) powerOff()
                                                    lastBackPressMs = 0L
                                                    true
                                                } else {
                                                    lastBackPressMs = now
                                                    false
                                                }
                                            } else {
                                                false
                                            }
                                        }
                                ) {
                                Crossfade(targetState = navPosition, animationSpec = tween(400), label = "NavSwitcher") { position ->
                                if (position == "top") {
                                    TopNavigationBar(
                                        currentDestination = currentNav,
                                        currentProfile = currentProfile,
                                        topNavRequesters = drawerRequesters,
                                        onNavigate = handleNavigate,
                                        onEnterContent = handleEnterContent,
                                        onLogout = {
                                            sessionProfileId = null
                                            sessionRestoreAttemptedProfileId = null
                                            // (it is that profile's film: its place is kept to them)
                                            osMini.close("another profile")
                                            activeView = "menu"
                                            themeManager.resetTheme()
                                            askWho = true
                                            mainViewModel.logout()
                                        },
                                        onExit = { powerOff() },
                                        content = {
                                            when (currentNav) {
                                                NavDestination.Home, NavDestination.Movies, NavDestination.Series -> {
                                                    val tab = if(currentNav == NavDestination.Home) "home" else if(currentNav == NavDestination.Movies) "movies" else "series"
                                                    val vm = rowsOf(tab)
                                                    androidx.compose.runtime.SideEffect { if (rowsTab != tab) rowsTab = tab }
                                                    val dashboardTab = DashboardTab.fromString(tab)

                                                    key(tab) {
                                                        LaunchedEffect(tab, currentProfile?.id) { vm.loadScreen(tab, currentProfile) }
                                                        val returnsBefore = remember { com.lumera.app.ui.AppAway.returns }
                                                        LaunchedEffect(com.lumera.app.ui.AppAway.returns) { if (com.lumera.app.ui.AppAway.returns != returnsBefore) vm.cameBack(tab, currentProfile) }
                                                        HomeScreen(
                                                            tab = dashboardTab,
                                                            viewModel = vm,
                                                            currentProfile = currentProfile,
                                                            entryRequester = homeEntryRequester,
                                                            drawerRequester = drawerRequesters[currentNav]!!,
                                                            onMovieClick = { movie ->
                                                                // Neon Tokyo OS: the title's page opens on the picture Home showed for it
                                                                if (com.lumera.app.ui.motion.NeonMotion.enabled) com.lumera.app.ui.components.DetailsHint.put("${movie.type}:${movie.id}", movie.background, movie.poster)
                                                                com.lumera.app.ui.components.DetailsHint.card("${movie.type}:${movie.id}", movie)
                                                                selectedMovieId = movie.id
                                                                selectedMovieType = movie.type
                                                                selectedMovieTitle = movie.name
                                                                selectedMoviePoster = movie.poster ?: ""
                                                                selectedMovieBackground = movie.background ?: ""
                                                                selectedMovieLogo = movie.logo ?: ""
                                                                selectedAddonBaseUrl = movie.addonBaseUrl
                                                                detailsResumePlaybackHint = null
                                                                selectedPlaybackId = movie.id
                                                                selectedPlaybackType = movie.type
                                                                selectedPlaybackTitle = movie.name
                                                                selectedPlaybackPoster = movie.poster ?: ""
                                                                previousView = "menu"
                                                                activeView = "details"
                                                            },
                                                            onViewMore = { title, items, configId ->
                                                                gridViewTitle = title
                                                                gridViewItems = items
                                                                gridViewConfigId = configId
                                                                activeView = "grid"
                                                            }
                                                        )
                                                    }
                                                }
                                                NavDestination.Search -> {
                                                    val searchHomeVm = rowsOf(rowsTab)
                                                    SearchScreen(
                                                        currentProfile = currentProfile,
                                                        watchedIds = searchHomeVm.state.collectAsState().value.watchedIds,
                                                        // (Neon Tokyo OS: a person the search found opens their page, Back comes back here)
                                                        onPersonClick = { personId, personName ->
                                                            android.util.Log.i("OsSearch", "page of person $personName")
                                                            selectedMovieId = "person:$personId"
                                                            selectedMovieType = "person"
                                                            selectedMovieTitle = personName
                                                            selectedMoviePoster = ""
                                                            selectedMovieBackground = ""
                                                            selectedMovieLogo = ""
                                                            selectedAddonBaseUrl = null
                                                            detailsResumePlaybackHint = null
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        },
                                                        onMovieClick = { movie ->
                                                            selectedMovieId = movie.id
                                                            selectedMovieType = movie.type
                                                            selectedMovieTitle = movie.name
                                                            selectedMoviePoster = movie.poster ?: ""
                                                            selectedMovieBackground = movie.background ?: ""
                                                            selectedMovieLogo = movie.logo ?: ""
                                                            selectedAddonBaseUrl = movie.addonBaseUrl
                                                            detailsResumePlaybackHint = null
                                                            selectedPlaybackId = movie.id
                                                            selectedPlaybackType = movie.type
                                                            selectedPlaybackTitle = movie.name
                                                            selectedPlaybackPoster = movie.poster ?: ""
                                                            searchFocusTarget = "poster"
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        },
                                                        onViewMore = { title, items ->
                                                            searchFocusTarget = if (title == "Movies") "movies" else "series"
                                                            gridViewTitle = title
                                                            gridViewItems = items
                                                            gridViewConfigId = ""
                                                            activeView = "grid"
                                                        },
                                                        moviesViewMoreRequester = searchMoviesViewMoreRequester,
                                                        seriesViewMoreRequester = searchSeriesViewMoreRequester,
                                                        resultsRequester = searchResultsRequester,
                                                        discoverRequester = searchDiscoverRequester,
                                                        lastFocusedId = searchLastFocusedId,
                                                        onFocusedIdChange = { searchLastFocusedId = it },
                                                        onDiscoverClick = { movie ->
                                                            selectedMovieId = movie.id
                                                            selectedMovieType = movie.type
                                                            selectedMovieTitle = movie.name
                                                            selectedMoviePoster = movie.poster ?: ""
                                                            selectedMovieBackground = movie.background ?: ""
                                                            selectedMovieLogo = movie.logo ?: ""
                                                            selectedAddonBaseUrl = movie.addonBaseUrl
                                                            detailsResumePlaybackHint = null
                                                            selectedPlaybackId = movie.id
                                                            selectedPlaybackType = movie.type
                                                            selectedPlaybackTitle = movie.name
                                                            selectedPlaybackPoster = movie.poster ?: ""
                                                            searchFocusTarget = "discover"
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        },
                                                        entryRequester = searchEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.Search]!!
                                                    )
                                                }
                                                NavDestination.Profile -> {
                                                    sessionProfileId = null
                                                    sessionRestoreAttemptedProfileId = null
                                                    osMini.close("another profile")
                                                    activeView = "menu"
                                                    themeManager.resetTheme()
                                                    askWho = true
                                                    mainViewModel.logout()
                                                }
                                                NavDestination.LiveTv -> {
                                                    com.lumera.app.livetv.LiveTvScreen(
                                                        currentProfile = currentProfile,
                                                        entryRequester = liveTvEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.LiveTv]!!,
                                                        // (the box's recordings play in Neon's own film player, as a file)
                                                        onPlayRecording = if (com.lumera.app.BuildConfig.NEON_OS) { uri -> ntPlay.value = uri } else null,
                                                        // (OS: a programme's own film or series page, from the channel menu)
                                                        onOpenTitle = if (com.lumera.app.os.NeonOs.active) { hit ->
                                                            pendingOpen.value = OpenRequest(
                                                                profileId = OPEN_ANY_PROFILE,
                                                                type = hit.type,
                                                                id = "tmdb:${hit.tmdbId}",
                                                                name = hit.name,
                                                                poster = hit.poster.orEmpty(),
                                                                background = hit.background.orEmpty(),
                                                                logo = ""
                                                            )
                                                        } else null
                                                    )
                                                }
                                                NavDestination.Watchlist -> {
                                                    val watchlistHomeVm = rowsOf(rowsTab)
                                                    WatchlistScreen(
                                                        currentProfile = currentProfile,
                                                        entryRequester = watchlistEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.Watchlist]!!,
                                                        watchedIds = watchlistHomeVm.state.collectAsState().value.watchedIds,
                                                        ideas = watchlistHomeVm.state.collectAsState().value.let { s -> remember(s.mixedRows, s.watchedIds) { osListIdeas(s.mixedRows, s.watchedIds) } },
                                                        onKeep = watchlistHomeVm::setInMyList,
                                                        onBrowse = {
                                                            currentNav = NavDestination.Movies
                                                            drawerRequesters[NavDestination.Movies]?.requestFocus()
                                                        },
                                                        onMovieClick = { movie ->
                                                            selectedMovieId = movie.id
                                                            selectedMovieType = movie.type
                                                            selectedMovieTitle = movie.name
                                                            selectedMoviePoster = movie.poster ?: ""
                                                            selectedMovieBackground = movie.background ?: ""
                                                            selectedMovieLogo = movie.logo ?: ""
                                                            selectedAddonBaseUrl = movie.addonBaseUrl
                                                            detailsResumePlaybackHint = null
                                                            selectedPlaybackId = movie.id
                                                            selectedPlaybackType = movie.type
                                                            selectedPlaybackTitle = movie.name
                                                            selectedPlaybackPoster = movie.poster ?: ""
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        }
                                                    )
                                                }
                                                NavDestination.Settings -> {
                                                    val homeVms = if (com.lumera.app.os.NeonOs.active) listOf(rowsOf("home"), rowsOf("movies"), rowsOf("series")) else listOf(rowsOf("home"))
                                                    SettingsScreen(
                                                        currentProfile = currentProfile,
                                                        onBack = {
                                                            currentNav = NavDestination.Home
                                                            drawerRequesters[NavDestination.Home]?.requestFocus()
                                                        },
                                                        entryRequester = settingsEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.Settings]!!,
                                                        onDashboardChanged = { homeVms.forEach { it.invalidate() } },
                                                        onContentFocusChanged = { settingsContentFocused = it }
                                                    )
                                                }
                                                NavDestination.Exit -> { /* App closes */ }
                                            }
                                        }
                                    )
                                } else { // position == "left"
                                    // Neon Tokyo OS: a search asked from Home stands alone, as the
                                    // box's own search, without the film app's menu (round 37)
                                    LaunchedEffect(currentNav) {
                                        if (currentNav != NavDestination.Search) com.lumera.app.remote_input.phone.RemoteSearch.leftAlone(now = true)
                                    }
                                    NavDrawer(
                                        currentDestination = currentNav,
                                        currentProfile = currentProfile,
                                        drawerRequesters = drawerRequesters,
                                        onNavigate = handleNavigate,
                                        onClose = handleEnterContent,
                                        hidden = com.lumera.app.os.NeonOs.active && currentNav == NavDestination.Search && com.lumera.app.remote_input.phone.RemoteSearch.alone,
                                        content = {
                                            when (currentNav) {
                                                NavDestination.Home, NavDestination.Movies, NavDestination.Series -> {
                                                    val tab = if(currentNav == NavDestination.Home) "home" else if(currentNav == NavDestination.Movies) "movies" else "series"
                                                    val vm = rowsOf(tab)
                                                    androidx.compose.runtime.SideEffect { if (rowsTab != tab) rowsTab = tab }
                                                    val dashboardTab = DashboardTab.fromString(tab)

                                                    key(tab) {
                                                        LaunchedEffect(tab, currentProfile?.id) { vm.loadScreen(tab, currentProfile) }
                                                        val returnsBefore = remember { com.lumera.app.ui.AppAway.returns }
                                                        LaunchedEffect(com.lumera.app.ui.AppAway.returns) { if (com.lumera.app.ui.AppAway.returns != returnsBefore) vm.cameBack(tab, currentProfile) }
                                                        HomeScreen(
                                                            tab = dashboardTab,
                                                            viewModel = vm,
                                                            currentProfile = currentProfile,
                                                            entryRequester = homeEntryRequester,
                                                            drawerRequester = drawerRequesters[currentNav]!!,
                                                            onMovieClick = { movie ->
                                                                if (com.lumera.app.ui.motion.NeonMotion.enabled) com.lumera.app.ui.components.DetailsHint.put("${movie.type}:${movie.id}", movie.background, movie.poster)
                                                                com.lumera.app.ui.components.DetailsHint.card("${movie.type}:${movie.id}", movie)
                                                                selectedMovieId = movie.id
                                                                selectedMovieType = movie.type
                                                                selectedMovieTitle = movie.name
                                                                selectedMoviePoster = movie.poster ?: ""
                                                                selectedMovieBackground = movie.background ?: ""
                                                                selectedMovieLogo = movie.logo ?: ""
                                                                selectedAddonBaseUrl = movie.addonBaseUrl
                                                                detailsResumePlaybackHint = null
                                                                selectedPlaybackId = movie.id
                                                                selectedPlaybackType = movie.type
                                                                selectedPlaybackTitle = movie.name
                                                                selectedPlaybackPoster = movie.poster ?: ""
                                                                previousView = "menu"
                                                                activeView = "details"
                                                            },
                                                            onViewMore = { title, items, configId ->
                                                                gridViewTitle = title
                                                                gridViewItems = items
                                                                gridViewConfigId = configId
                                                                activeView = "grid"
                                                            }
                                                        )
                                                    }
                                                }
                                                NavDestination.Search -> {
                                                    val searchHomeVm = rowsOf(rowsTab)
                                                    SearchScreen(
                                                        currentProfile = currentProfile,
                                                        watchedIds = searchHomeVm.state.collectAsState().value.watchedIds,
                                                        // (Neon Tokyo OS: a person the search found opens their page, Back comes back here)
                                                        onPersonClick = { personId, personName ->
                                                            android.util.Log.i("OsSearch", "page of person $personName")
                                                            selectedMovieId = "person:$personId"
                                                            selectedMovieType = "person"
                                                            selectedMovieTitle = personName
                                                            selectedMoviePoster = ""
                                                            selectedMovieBackground = ""
                                                            selectedMovieLogo = ""
                                                            selectedAddonBaseUrl = null
                                                            detailsResumePlaybackHint = null
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        },
                                                        onMovieClick = { movie ->
                                                            selectedMovieId = movie.id
                                                            selectedMovieType = movie.type
                                                            selectedMovieTitle = movie.name
                                                            selectedMoviePoster = movie.poster ?: ""
                                                            selectedMovieBackground = movie.background ?: ""
                                                            selectedMovieLogo = movie.logo ?: ""
                                                            selectedAddonBaseUrl = movie.addonBaseUrl
                                                            detailsResumePlaybackHint = null
                                                            selectedPlaybackId = movie.id
                                                            selectedPlaybackType = movie.type
                                                            selectedPlaybackTitle = movie.name
                                                            selectedPlaybackPoster = movie.poster ?: ""
                                                            searchFocusTarget = "poster"
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        },
                                                        onViewMore = { title, items ->
                                                            searchFocusTarget = if (title == "Movies") "movies" else "series"
                                                            gridViewTitle = title
                                                            gridViewItems = items
                                                            gridViewConfigId = ""
                                                            activeView = "grid"
                                                        },
                                                        moviesViewMoreRequester = searchMoviesViewMoreRequester,
                                                        seriesViewMoreRequester = searchSeriesViewMoreRequester,
                                                        resultsRequester = searchResultsRequester,
                                                        discoverRequester = searchDiscoverRequester,
                                                        lastFocusedId = searchLastFocusedId,
                                                        onFocusedIdChange = { searchLastFocusedId = it },
                                                        onDiscoverClick = { movie ->
                                                            selectedMovieId = movie.id
                                                            selectedMovieType = movie.type
                                                            selectedMovieTitle = movie.name
                                                            selectedMoviePoster = movie.poster ?: ""
                                                            selectedMovieBackground = movie.background ?: ""
                                                            selectedMovieLogo = movie.logo ?: ""
                                                            selectedAddonBaseUrl = movie.addonBaseUrl
                                                            detailsResumePlaybackHint = null
                                                            selectedPlaybackId = movie.id
                                                            selectedPlaybackType = movie.type
                                                            selectedPlaybackTitle = movie.name
                                                            selectedPlaybackPoster = movie.poster ?: ""
                                                            searchFocusTarget = "discover"
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        },
                                                        entryRequester = searchEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.Search]!!
                                                    )
                                                }
                                                NavDestination.Profile -> {
                                                    sessionProfileId = null
                                                    sessionRestoreAttemptedProfileId = null
                                                    osMini.close("another profile")
                                                    activeView = "menu"
                                                    themeManager.resetTheme()
                                                    askWho = true
                                                    mainViewModel.logout()
                                                }
                                                NavDestination.LiveTv -> {
                                                    com.lumera.app.livetv.LiveTvScreen(
                                                        currentProfile = currentProfile,
                                                        entryRequester = liveTvEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.LiveTv]!!,
                                                        // (the box's recordings play in Neon's own film player, as a file)
                                                        onPlayRecording = if (com.lumera.app.BuildConfig.NEON_OS) { uri -> ntPlay.value = uri } else null,
                                                        // (OS: a programme's own film or series page, from the channel menu)
                                                        onOpenTitle = if (com.lumera.app.os.NeonOs.active) { hit ->
                                                            pendingOpen.value = OpenRequest(
                                                                profileId = OPEN_ANY_PROFILE,
                                                                type = hit.type,
                                                                id = "tmdb:${hit.tmdbId}",
                                                                name = hit.name,
                                                                poster = hit.poster.orEmpty(),
                                                                background = hit.background.orEmpty(),
                                                                logo = ""
                                                            )
                                                        } else null
                                                    )
                                                }
                                                NavDestination.Watchlist -> {
                                                    val watchlistHomeVm = rowsOf(rowsTab)
                                                    WatchlistScreen(
                                                        currentProfile = currentProfile,
                                                        entryRequester = watchlistEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.Watchlist]!!,
                                                        watchedIds = watchlistHomeVm.state.collectAsState().value.watchedIds,
                                                        ideas = watchlistHomeVm.state.collectAsState().value.let { s -> remember(s.mixedRows, s.watchedIds) { osListIdeas(s.mixedRows, s.watchedIds) } },
                                                        onKeep = watchlistHomeVm::setInMyList,
                                                        onBrowse = {
                                                            currentNav = NavDestination.Movies
                                                            drawerRequesters[NavDestination.Movies]?.requestFocus()
                                                        },
                                                        onMovieClick = { movie ->
                                                            selectedMovieId = movie.id
                                                            selectedMovieType = movie.type
                                                            selectedMovieTitle = movie.name
                                                            selectedMoviePoster = movie.poster ?: ""
                                                            selectedMovieBackground = movie.background ?: ""
                                                            selectedMovieLogo = movie.logo ?: ""
                                                            selectedAddonBaseUrl = movie.addonBaseUrl
                                                            detailsResumePlaybackHint = null
                                                            selectedPlaybackId = movie.id
                                                            selectedPlaybackType = movie.type
                                                            selectedPlaybackTitle = movie.name
                                                            selectedPlaybackPoster = movie.poster ?: ""
                                                            previousView = "menu"
                                                            activeView = "details"
                                                        }
                                                    )
                                                }
                                                NavDestination.Settings -> {
                                                    val homeVms = if (com.lumera.app.os.NeonOs.active) listOf(rowsOf("home"), rowsOf("movies"), rowsOf("series")) else listOf(rowsOf("home"))
                                                    SettingsScreen(
                                                        currentProfile = currentProfile,
                                                        onBack = {
                                                            currentNav = NavDestination.Home
                                                            drawerRequesters[NavDestination.Home]?.requestFocus()
                                                        },
                                                        entryRequester = settingsEntryRequester,
                                                        drawerRequester = drawerRequesters[NavDestination.Settings]!!,
                                                        onDashboardChanged = { homeVms.forEach { it.invalidate() } },
                                                        onContentFocusChanged = { settingsContentFocused = it }
                                                    )
                                                }
                                                NavDestination.Exit -> { /* App closes */ }
                                            }
                                        }
                                    )
                                }
                                } // Crossfade end
                                } // Double-back Box end
                        } else if (view == "grid") {
                            val gridVm = rowsOf(rowsTab)
                            val gridRows by gridVm.state.collectAsState()
                            // Neon Tokyo OS: a service's page opens at the press, its titles come into it (critic round 25)
                            val gridComing = com.lumera.app.os.NeonOs.active && gridViewItems.isEmpty() && gridViewConfigId.isNotEmpty()
                            val gridHeld = com.lumera.app.os.rememberOsWait(gridComing)
                            if (gridComing) LaunchedEffect(gridViewConfigId) { gridVm.bringHub(gridViewConfigId, gridViewTitle) }
                            GridViewScreen(
                                title = gridViewTitle,
                                items = if (gridHeld) emptyList() else gridViewItems,
                                coming = gridComing || gridHeld,
                                ghosts = gridHeld,
                                failed = gridComing && gridRows.hubFailed == gridViewConfigId,
                                onRetry = { gridVm.bringHub(gridViewConfigId, gridViewTitle) },
                                sortKey = gridViewConfigId.ifEmpty { "grid" },
                                lastFocusedIndex = gridRestoreState.focusedIndex,
                                onFocusChange = { gridRestoreState.focusedIndex = it },
                                onMovieClick = { movie ->
                                    selectedMovieId = movie.id
                                    selectedMovieType = movie.type
                                    selectedMovieTitle = movie.name
                                    selectedMoviePoster = movie.poster ?: ""
                                    selectedMovieBackground = movie.background ?: ""
                                    selectedMovieLogo = movie.logo ?: ""
                                    selectedAddonBaseUrl = movie.addonBaseUrl
                                    detailsResumePlaybackHint = null
                                    selectedPlaybackId = movie.id
                                    selectedPlaybackType = movie.type
                                    selectedPlaybackTitle = movie.name
                                    selectedPlaybackPoster = movie.poster ?: ""
                                    previousView = "grid"
                                    activeView = "details"
                                },
                                onBack = { 
                                    gridRestoreState.focusedIndex = null  // Reset for next time
                                    gridRestoreState.scrollIndex = 0  // Reset scroll position
                                    gridRestoreState.scrollOffset = 0
                                    activeView = "menu"
                                },
                                onLoadMore = {
                                    if (gridViewConfigId.isNotEmpty()) {
                                        gridVm.loadMoreItems(gridViewConfigId)
                                    }
                                },
                                initialScrollIndex = gridRestoreState.scrollIndex,
                                initialScrollOffset = gridRestoreState.scrollOffset,
                                onScrollPositionChange = { index, offset ->
                                    gridRestoreState.scrollIndex = index
                                    gridRestoreState.scrollOffset = offset
                                },
                                watchedIds = gridVm.state.collectAsState().value.watchedIds
                            )
                            // Sync gridViewItems when ViewModel state updates (after loadMoreItems)
                            val vmState by gridVm.state.collectAsState()
                            LaunchedEffect(vmState.rows) {
                                if (gridViewConfigId.isNotEmpty()) {
                                    val updatedRow = vmState.rows.find { it.configId == gridViewConfigId }
                                    if (updatedRow != null && updatedRow.items.size > gridViewItems.size) {
                                        gridViewItems = updatedRow.items
                                    }
                                }
                            }
                        } else if (view == "details" || (view == "player" && selectedPlaybackId.startsWith("trailer_"))) {
                            val detailsNavController = rememberNavController()
                            // (a person found by the OS search opens on their own page)
                            val personStart = selectedMovieType == "person" && selectedMovieId.startsWith("person:")
                            val startRoute = if (personStart) "cast_detail/${selectedMovieId.removePrefix("person:")}/${java.net.URLEncoder.encode(selectedMovieTitle, "UTF-8")}"
                            else "detail/${java.net.URLEncoder.encode(selectedMovieType, "UTF-8")}/${java.net.URLEncoder.encode(selectedMovieId, "UTF-8")}?addon=${java.net.URLEncoder.encode(selectedAddonBaseUrl ?: "", "UTF-8")}&resume=${java.net.URLEncoder.encode(detailsResumePlaybackHint ?: "", "UTF-8")}"

                            // Navigate to initial details when first entering
                            LaunchedEffect(selectedMovieType, selectedMovieId) {
                                val currentRoute = detailsNavController.currentBackStackEntry?.destination?.route
                                if (currentRoute == null || currentRoute == "detail_start") {
                                    detailsNavController.navigate(startRoute) {
                                        popUpTo("detail_start") { inclusive = true }
                                    }
                                }
                            }
                            // A title sent here (from Home, a phone, a hand-off) while another one's page is
                            // open: that one's page takes its place, so Back goes where it goes from a page
                            // opened alone, and an evening of them doesn't pile up behind it
                            LaunchedEffect(handoffNavToken) {
                                if (handoffNavToken == 0) return@LaunchedEffect
                                val entry = detailsNavController.currentBackStackEntry
                                val shownId = entry?.arguments?.getString("id")?.let { java.net.URLDecoder.decode(it, "UTF-8") }
                                    ?: entry?.arguments?.getString("personId")?.let { "person:$it" }
                                // (the same series' page too, when another episode than the one it was opened for is asked for)
                                val otherEpisode = !openedFor(entry?.arguments?.getString("resume"), detailsResumePlaybackHint)
                                if (entry != null && entry.destination.route != "detail_start" && (shownId != selectedMovieId || otherEpisode)) {
                                    detailsNavController.navigate(startRoute) {
                                        popUpTo(detailsNavController.graph.id) { inclusive = true }
                                    }
                                }
                                // (done with: a page entered later from the rows is not taken for one sent here)
                                handoffNavToken = 0
                            }

                            BackHandler {
                                if (!detailsNavController.popBackStack()) {
                                    activeView = previousView
                                }
                            }

                            // Shared onPlayClick lambda for all detail screens
                            val onPlayClick: (String, String, String, String, String, String, com.lumera.app.data.model.stremio.Stream, List<com.lumera.app.domain.AddonSubtitle>, List<com.lumera.app.data.model.stremio.Stream>, List<com.lumera.app.data.model.stremio.MetaVideo>) -> Unit = play@{ url, playbackId, playbackType, playbackTitle, seriesTitle, logo, stream, addonSubtitles, availableStreams, episodes ->
                                // (Neon Tokyo OS: Play on the page of the film in the corner brings it
                                // back full screen; anything else stops it first, its place kept)
                                if (osMini.on) {
                                    val m = miniSnap
                                    if (m != null && m.playbackId == playbackId && m.videoUrl == url && osMini.toFull()) return@play
                                    osMini.close("another film")
                                }
                                val resolvedPlaybackTitle = playbackTitle.ifBlank { selectedMovieTitle }
                                val resolvedSeriesTitle = seriesTitle.ifBlank { selectedMovieTitle }
                                val isSeriesPlayback = playbackType.equals("series", ignoreCase = true) ||
                                    playbackType.equals("tv", ignoreCase = true)
                                if (isSeriesPlayback && resolvedSeriesTitle.isNotBlank()) {
                                    selectedMovieTitle = resolvedSeriesTitle
                                }
                                // (a page opened from another title's: the next episode, and the page the
                                // player goes back to, are this one's; they were the first one's, so a
                                // series went on as another; the speed critic, round 19)
                                detailsNavController.currentBackStackEntry
                                    ?.takeIf { it.destination.route?.startsWith("detail/") == true }?.arguments
                                    ?.let { page ->
                                        val pageId = java.net.URLDecoder.decode(page.getString("id").orEmpty(), "UTF-8")
                                        if (pageId.isNotBlank() && pageId != selectedMovieId) {
                                            selectedMovieId = pageId
                                            selectedMovieType = java.net.URLDecoder.decode(page.getString("type") ?: "movie", "UTF-8")
                                            selectedAddonBaseUrl = page.getString("addon")?.takeIf { it.isNotEmpty() }
                                            detailsResumePlaybackHint = null
                                            selectedMovieLogo = ""
                                            selectedMovieBackground = ""
                                        }
                                    }
                                if (logo.isNotBlank()) selectedMovieLogo = logo
                                playerState.currentEpisodeList = episodes
                                playerState.currentStream = stream
                                val subtitlePayload = buildSubtitlePayload(stream, addonSubtitles)
                                val sourcePayloadInput = if (availableStreams.isNotEmpty()) availableStreams else listOf(stream)
                                val sourcePayload = buildSourcePayload(streams = sourcePayloadInput, selectedStream = stream)
                                playerState.pendingSourceSelection = PendingSourceSelection(
                                    playbackId = playbackId,
                                    launchedStream = stream,
                                    candidateStreams = sourcePayloadInput
                                )
                                if (url.startsWith("magnet:")) {
                                    uiScope.launch {
                                        selectedPlaybackId = playbackId
                                        selectedPlaybackType = playbackType
                                        selectedPlaybackTitle = resolvedPlaybackTitle
                                        selectedPlaybackPoster = selectedMoviePoster
                                        selectedTrailerAudioUrl = ""
                                        playerState.selectedPlayerSubtitles = subtitlePayload
                                        playerState.selectedPlayerSources = sourcePayload
                                        selectedVideoUrl = ""
                                        torrentProgress = TorrentProgress("Connecting to peers...")
                                        activeView = "player"
                                        TorrentService.onStreamReady = { localUrl ->
                                            torrentProgress = null
                                            selectedVideoUrl = localUrl
                                        }
                                        TorrentService.onStreamError = { error ->
                                            torrentProgress = null
                                            if (BuildConfig.DEBUG) Log.e("LumeraTorrent", "Stream error: $error")
                                        }
                                        TorrentService.onStreamProgress = { progress ->
                                            torrentProgress = progress
                                        }
                                        val intent = Intent(this@MainActivity, TorrentService::class.java).apply {
                                            putExtra("MAGNET_LINK", url)
                                            putExtra("FILE_IDX", stream.fileIdx ?: -1)
                                            putExtra("FILE_NAME", stream.behaviorHints?.filename ?: "")
                                        }
                                        startService(intent)
                                    }
                                } else {
                                    stopService(Intent(this@MainActivity, TorrentService::class.java))
                                    uiScope.launch {
                                        selectedPlaybackId = playbackId
                                        selectedPlaybackType = playbackType
                                        selectedPlaybackTitle = resolvedPlaybackTitle
                                        selectedPlaybackPoster = selectedMoviePoster
                                        selectedTrailerAudioUrl = ""
                                        playerState.selectedPlayerSubtitles = subtitlePayload
                                        playerState.selectedPlayerSources = sourcePayload
                                        selectedVideoUrl = url
                                        when (currentProfile?.playerPreference) {
                                            "external" -> launchExternalPlayer(this@MainActivity, url)
                                            "ask" -> playerState.showPlayerChoiceDialog = true
                                            else -> {
                                                // (Neon Tokyo OS: the film begins here, under the signs going out)
                                                playerState.beginAhead(this@MainActivity, playbackId, playbackType, playbackSettingsOf(currentProfile), url, resolvedPlaybackTitle.ifBlank { selectedMovieTitle }, selectedMovieTitle.takeIf { playbackType.equals("series", true) }, selectedMoviePoster, playbackTrackSelectionStore.getSelection(playbackId), addonDao)
                                                com.lumera.app.ui.player.os.NeonStartAhead.light(this@MainActivity, uiScope, playbackId, selectedMovieTitle.takeIf { playbackType.equals("series", true) }, resolvedPlaybackTitle.ifBlank { selectedMovieTitle })
                                                com.lumera.app.ui.motion.NeonMotion.lightsOut { activeView = "player" }
                                            }
                                        }
                                    }
                                }
                            }

                            NavHost(
                                navController = detailsNavController,
                                startDestination = "detail_start",
                            ) {
                                composable("detail_start") { }
                                composable(
                                    "detail/{type}/{id}?addon={addon}&resume={resume}",
                                    arguments = listOf(
                                        navArgument("type") { type = NavType.StringType },
                                        navArgument("id") { type = NavType.StringType },
                                        navArgument("addon") { type = NavType.StringType; defaultValue = "" },
                                        navArgument("resume") { type = NavType.StringType; defaultValue = "" }
                                    )
                                ) { backStackEntry ->
                                    val detailType = java.net.URLDecoder.decode(backStackEntry.arguments?.getString("type") ?: "movie", "UTF-8")
                                    val detailId = java.net.URLDecoder.decode(backStackEntry.arguments?.getString("id") ?: "", "UTF-8")
                                    val detailAddon = backStackEntry.arguments?.getString("addon")?.takeIf { it.isNotEmpty() }
                                    val detailResume = backStackEntry.arguments?.getString("resume")?.takeIf { it.isNotEmpty() }
                                    // (a Play that was asked for and never came, the page left before it had
                                    // loaded, is forgotten: the title started by itself the next time)
                                    androidx.compose.runtime.DisposableEffect(detailId) {
                                        onDispose {
                                            if (com.lumera.app.ui.home.OsTitleMenu.playNow == detailId) com.lumera.app.ui.home.OsTitleMenu.playNow = null
                                            if (handoffAutoPlayId == detailId && openedFor(detailResume, detailsResumePlaybackHint)) handoffAutoPlayId = null
                                        }
                                    }

                                    DetailsScreen(
                                        type = detailType,
                                        id = detailId,
                                        addonBaseUrl = detailAddon,
                                        resumePlaybackHint = detailResume,
                                        // (Neon Tokyo OS: Play in the film home's title menu plays the page at once too)
                                        // (only the page opened for the episode asked for: the one it takes the
                                        // place of is still here for a moment and would play its own)
                                        autoPlay = (handoffAutoPlayId != null && handoffAutoPlayId == detailId && openedFor(detailResume, detailsResumePlaybackHint)) ||
                                            (com.lumera.app.os.NeonOs.active && com.lumera.app.ui.home.OsTitleMenu.playNow == detailId),
                                        onAutoPlayStarted = { handoffAutoPlayId = null; com.lumera.app.ui.home.OsTitleMenu.playNow = null },
                                        autoSelectSource = currentProfile?.autoSelectSource ?: false,
                                        rememberSourceSelection = currentProfile?.rememberSourceSelection ?: true,
                                        onPosterResolved = { selectedMoviePoster = it },
                                        onPlayClick = onPlayClick,
                                        onNavigateToDetails = { navType, navId ->
                                            val route = "detail/${java.net.URLEncoder.encode(navType, "UTF-8")}/${java.net.URLEncoder.encode(navId, "UTF-8")}"
                                            detailsNavController.navigate(route)
                                        },
                                        onNavigateToCastDetail = { castPersonId, castPersonName ->
                                            val route = "cast_detail/$castPersonId/${java.net.URLEncoder.encode(castPersonName, "UTF-8")}"
                                            detailsNavController.navigate(route)
                                        },
                                        onNavigateToStudioDetail = { entityId, entityKind, entityName, sourceType ->
                                            val route = "studio_detail/$entityId/$entityKind/${java.net.URLEncoder.encode(entityName, "UTF-8")}/$sourceType"
                                            detailsNavController.navigate(route)
                                        },
                                        trailerReturnToken = trailerReturnToken,
                                        isTrailerLoading = isTrailerLoading,
                                        onTrailerClick = { youtubeKey, trailerName ->
                                            // The YouTube app plays it; taking the video out of YouTube's pages is the
                                            // stand-in for a TV without YouTube
                                            if (!com.lumera.app.data.trailer.TrailerLauncher.open(this@MainActivity, youtubeKey)) {
                                                isTrailerLoading = true
                                                uiScope.launch {
                                                    val extractor = com.lumera.app.data.trailer.YouTubeExtractor()
                                                    val source = extractor.extractPlaybackSource(youtubeKey)
                                                    isTrailerLoading = false
                                                    if (source != null) {
                                                        osMini.close("a trailer")
                                                        selectedVideoUrl = source.videoUrl
                                                        selectedTrailerAudioUrl = source.audioUrl ?: ""
                                                        selectedPlaybackId = "trailer_$youtubeKey"
                                                        selectedPlaybackType = selectedMovieType
                                                        selectedPlaybackTitle = trailerName
                                                        selectedPlaybackPoster = selectedMoviePoster
                                                        playerState.selectedPlayerSubtitles = emptyList()
                                                        playerState.selectedPlayerSources = emptyList()
                                                        activeView = "player"
                                                    } else {
                                                        showTrailerError = true
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                                composable(
                                    "cast_detail/{personId}/{personName}",
                                    arguments = listOf(
                                        navArgument("personId") { type = NavType.StringType },
                                        navArgument("personName") { type = NavType.StringType }
                                    )
                                ) { backStackEntry ->
                                    val castPersonId = (backStackEntry.arguments?.getString("personId") ?: "0").toIntOrNull() ?: 0
                                    val castPersonName = java.net.URLDecoder.decode(backStackEntry.arguments?.getString("personName") ?: "", "UTF-8")

                                    com.lumera.app.ui.cast.CastDetailScreen(
                                        personId = castPersonId,
                                        personName = castPersonName,
                                        // (opened straight from the search, the page is the first one: Back goes back there)
                                        onBackPress = { if (!detailsNavController.popBackStack()) activeView = previousView },
                                        onNavigateToDetails = { navType, navId ->
                                            val route = "detail/${java.net.URLEncoder.encode(navType, "UTF-8")}/${java.net.URLEncoder.encode(navId, "UTF-8")}"
                                            detailsNavController.navigate(route)
                                        }
                                    )
                                }
                                composable(
                                    "studio_detail/{entityId}/{entityKind}/{entityName}/{sourceType}",
                                    arguments = listOf(
                                        navArgument("entityId") { type = NavType.StringType },
                                        navArgument("entityKind") { type = NavType.StringType },
                                        navArgument("entityName") { type = NavType.StringType },
                                        navArgument("sourceType") { type = NavType.StringType }
                                    )
                                ) { backStackEntry ->
                                    val studioEntityId = (backStackEntry.arguments?.getString("entityId") ?: "0").toIntOrNull() ?: 0
                                    val studioEntityKind = backStackEntry.arguments?.getString("entityKind") ?: "company"
                                    val studioEntityName = java.net.URLDecoder.decode(backStackEntry.arguments?.getString("entityName") ?: "", "UTF-8")
                                    val studioSourceType = backStackEntry.arguments?.getString("sourceType") ?: "movie"

                                    com.lumera.app.ui.studio.StudioDetailScreen(
                                        entityId = studioEntityId,
                                        entityKind = studioEntityKind,
                                        entityName = studioEntityName,
                                        sourceType = studioSourceType,
                                        onBackPress = { detailsNavController.popBackStack() },
                                        onNavigateToDetails = { navType, navId ->
                                            val route = "detail/${java.net.URLEncoder.encode(navType, "UTF-8")}/${java.net.URLEncoder.encode(navId, "UTF-8")}"
                                            detailsNavController.navigate(route)
                                        }
                                    )
                                }
                            }
                        }
                        }
                        // Who is watching stays in the top left corner, where the side menu has it
                        // (Neon Tokyo OS: also over a search asked from Home, which stands without the
                        // menu that otherwise carries it, critic film rounds 14 and 15)
                        val searchAlone = com.lumera.app.os.NeonOs.active && view == "menu" &&
                            currentNav == NavDestination.Search && com.lumera.app.remote_input.phone.RemoteSearch.alone
                        if (view == "grid" || view == "details" || searchAlone) {
                            // (Neon Tokyo OS: it steps aside while a title's page is scrolled up)
                            val badgeAway = view == "details" && com.lumera.app.os.NeonOs.active && (com.lumera.app.ui.details.OsPageTop.scrolled || com.lumera.app.ui.details.OsPageTop.person || com.lumera.app.ui.details.OsPageTop.dark)
                            val badge by androidx.compose.animation.core.animateFloatAsState(if (badgeAway) 0f else 1f, androidx.compose.animation.core.tween(if (com.lumera.app.ui.details.OsPageTop.dark) 120 else 220), label = "profileBadge")
                            com.lumera.app.ui.navigation.ProfileBadge(currentProfile, Modifier.graphicsLayer { alpha = badge })
                        }
                        // (Neon Tokyo OS: a title's page whose corner someone at home folded)
                        if (view == "details" && com.lumera.app.os.NeonOs.box) com.lumera.app.ui.details.OsPageTop.title?.let { t ->
                            com.lumera.app.ui.home.OsPageFold(
                                currentProfile?.id, t, ready = true,
                                away = com.lumera.app.ui.details.OsPageTop.scrolled || com.lumera.app.ui.details.OsPageTop.person || com.lumera.app.ui.details.OsPageTop.dark || com.lumera.app.ui.player.os.OsMini.on
                            )
                        }
                        // A picked poster flies into its page, above everything for half a second
                        com.lumera.app.ui.components.PosterFlightLayer()
                        // Neon Tokyo OS: the lights go down before a film
                        com.lumera.app.ui.motion.LightsOutLayer()
                        // (and where a corner film stopped by Back held stood, for 4 s)
                        if (com.lumera.app.os.NeonOs.active) com.lumera.app.ui.player.os.OsMiniStopped()
                        if (view == "player" || osMini.on) {
                            if (!osMini.on) com.lumera.app.ui.motion.FreeKeys()
                            if (selectedVideoUrl.isBlank() && torrentProgress == null) {
                                LaunchedEffect(Unit) { activeView = "details" }
                            } else {
                            val rememberedTrackSelection = remember(selectedPlaybackId) {
                                playbackTrackSelectionStore.getSelection(selectedPlaybackId)
                            }
                            val playerSources = remember(playerState.selectedPlayerSources) { playerState.selectedPlayerSources }
                            val playerSubtitles = remember(playerState.selectedPlayerSubtitles) {
                                playerSubtitlesOf(playerState.selectedPlayerSubtitles)
                            }

                            // Compute next episode
                            val isSeries = selectedPlaybackType.equals("series", ignoreCase = true)
                            val shouldAutoplay = currentProfile?.autoplayNextEpisode == true && isSeries
                            val nextEpisode = remember(selectedPlaybackId, selectedMovieId, playerState.currentEpisodeList, isSeries) {
                                if (isSeries && playerState.currentEpisodeList.isNotEmpty()) {
                                    findNextEpisode(seriesIdOf(selectedPlaybackId, selectedMovieId), selectedPlaybackId, playerState.currentEpisodeList)
                                } else null
                            }
                            val nextEpisodeInfo = remember(nextEpisode) {
                                nextEpisode?.let { ep ->
                                    NextEpisodeInfo(
                                        title = episodeDisplayTitle(ep),
                                        thumbnail = ep.thumbnail,
                                        seasonNumber = ep.season,
                                        episodeNumber = ep.episode,
                                        overview = ep.overview
                                    )
                                }
                            }

                            // Fetch skip intro/outro segments from IntroDB
                            val skipIntroEnabled = currentProfile?.skipIntro == true
                            val autoplayEnabled = currentProfile?.autoplayNextEpisode == true
                            val needIntroDB = skipIntroEnabled || autoplayEnabled
                            var skipSegmentInfo by remember { mutableStateOf<SkipSegmentInfo?>(null) }
                            LaunchedEffect(selectedPlaybackId, needIntroDB, skipIntroEnabled) {
                                skipSegmentInfo = null
                                if (!needIntroDB) return@LaunchedEffect
                                if (!isSeries || selectedPlaybackId.isBlank()) return@LaunchedEffect
                                val parts = selectedPlaybackId.split(":")
                                if (parts.size < 3) return@LaunchedEffect
                                val imdbId = parts.dropLast(2).joinToString(":")
                                val season = parts[parts.lastIndex - 1].toIntOrNull() ?: return@LaunchedEffect
                                val episode = parts.last().toIntOrNull() ?: return@LaunchedEffect
                                val response = introRepository.getSegments(imdbId, season, episode)
                                if (response != null) {
                                    skipSegmentInfo = SkipSegmentInfo(
                                        introStartMs = if (skipIntroEnabled) response.intro?.start_ms else null,
                                        introEndMs = if (skipIntroEnabled) response.intro?.end_ms else null,
                                        outroStartMs = response.outro?.start_ms,
                                        outroEndMs = response.outro?.end_ms,
                                        recapStartMs = if (skipIntroEnabled) response.recap?.start_ms?.takeIf { response.recap.end_ms > it } else null,
                                        recapEndMs = if (skipIntroEnabled) response.recap?.end_ms?.takeIf { it > (response.recap.start_ms) } else null
                                    )
                                }
                            }

                            PlayerScreen(
                                videoUrl = selectedVideoUrl,
                                trailerAudioUrl = selectedTrailerAudioUrl.takeIf { it.isNotBlank() },
                                title = selectedPlaybackTitle.ifBlank { selectedMovieTitle },
                                seriesTitle = selectedMovieTitle.takeIf {
                                    selectedPlaybackType.equals("series", ignoreCase = true)
                                },
                                logoUrl = selectedMovieLogo.takeIf { it.isNotBlank() },
                                poster = selectedPlaybackPoster,
                                movieId = selectedPlaybackId,
                                mediaType = selectedPlaybackType,
                                sources = playerSources,
                                subtitles = playerSubtitles,
                                preferredAudioTrackId = rememberedTrackSelection?.audioTrackId,
                                preferredSubtitleTrackId = rememberedTrackSelection?.subtitleTrackId,
                                initialSubtitleDelayMs = rememberedTrackSelection?.subtitleDelayMs ?: 0L,
                                playbackSettings = playbackSettingsOf(currentProfile),
                                skipSegmentInfo = skipSegmentInfo,
                                nextEpisodeInfo = if (nextEpisode != null) nextEpisodeInfo else null,
                                onAutoplayNextEpisode = if (nextEpisode != null) {
                                    { playerCurrentSourceUrl ->
                                        // Mark current episode as completed
                                        handlePlayerSessionEnd(
                                            sessionResult = PlayerSessionResult(
                                                positionMs = 0L,
                                                durationMs = null,
                                                isCompleted = true,
                                                selectedSourceUrl = playerCurrentSourceUrl ?: selectedVideoUrl,
                                                selectedAudioTrackId = null,
                                                selectedSubtitleTrackId = null
                                            ),
                                            selectedPlaybackId = selectedPlaybackId,
                                            playbackTrackSelectionStore = playbackTrackSelectionStore,
                                            sourceSelectionStore = sourceSelectionStore,
                                            pendingSourceSelection = playerState.pendingSourceSelection,
                                            onConsumePendingSelection = { playerState.pendingSourceSelection = null },
                                            onResumeHintResolved = { detailsResumePlaybackHint = it },
                                            rememberSourceSelection = currentProfile?.rememberSourceSelection ?: true
                                        )

                                        val seriesId = seriesIdOf(selectedPlaybackId, selectedMovieId)
                                        val nextPlaybackId = episodePlaybackId(seriesId, nextEpisode)
                                        val nextStreamId = episodeStreamId(seriesId, nextEpisode)
                                        val nextPlaybackTitle = episodeDisplayTitle(nextEpisode)

                                        playerState.episodeSwitchJob?.cancel()
                                        playerState.episodeSwitchJob = uiScope.launch {
                                            // Show loading feedback immediately
                                            val autoplay = currentProfile?.autoplayNextEpisode == true
                                            val autoSelect = currentProfile?.autoSelectSource == true
                                            val willAutoResolve = autoplay || autoSelect

                                            if (willAutoResolve) {
                                                playerState.isEpisodeSwitchLoading = true
                                                playerState.episodeSwitchName = episodeSwitchLine(nextEpisode)
                                            } else {
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = nextPlaybackId,
                                                    playbackTitle = nextPlaybackTitle,
                                                    streams = null,
                                                    addonSubs = emptyList(),
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                            }

                                            val streamsDeferred = async { episodeAhead.sourcesOf(nextStreamId) }
                                            val subtitlesDeferred = async { episodeAhead.subtitlesOf(nextStreamId) }

                                            val rawStreams = streamsDeferred.await()
                                            // (subtitles are extra: one that hangs held the episode back for up to 14 s)
                                            val addonSubs = if (com.lumera.app.os.NeonOs.active) kotlinx.coroutines.withTimeoutOrNull(2_000L) { subtitlesDeferred.await() }.orEmpty()
                                            else subtitlesDeferred.await()

                                            val streams = if (currentProfile?.sourceSortingEnabled == true) {
                                                val enabledQ = StreamSortingService.parseEnabledQualities(currentProfile?.sourceEnabledQualities ?: "4k,1080p,720p,unknown")
                                                val excludeP = StreamSortingService.parseExcludePhrases(currentProfile?.sourceExcludePhrases ?: "")
                                                val addonOrders = addonRepository.getAddonSortOrders()
                                                val excludedF = StreamSortingService.parseExcludedFormats(currentProfile?.sourceExcludedFormats ?: "")
                                                streamSortingService.sortAndFilter(rawStreams, enabledQ, excludeP, addonOrders, currentProfile?.sourceSortPrimary ?: StreamSortingService.SORT_SMART, currentProfile?.sourceMaxSizeGb ?: 0, excludedF, isEpisode = true, anime = com.lumera.app.data.stream.SourceRanker.looksAnime(nextStreamId))
                                            } else rawStreams

                                            if (streams.isEmpty()) {
                                                playerState.isEpisodeSwitchLoading = false
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = nextPlaybackId,
                                                    playbackTitle = nextPlaybackTitle,
                                                    streams = emptyList(),
                                                    addonSubs = emptyList(),
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                                return@launch
                                            }

                                            // Resolve the actual stream the user was watching (may differ from initial if they switched sources)
                                            val actualStream = if (playerCurrentSourceUrl != null) {
                                                playerState.pendingSourceSelection?.candidateStreams?.firstOrNull { candidate ->
                                                    resolvePlayableSourceUrl(candidate) == playerCurrentSourceUrl
                                                } ?: playerState.currentStream
                                            } else playerState.currentStream

                                            // Priority 1: Same bingeGroup + same addon as current stream (when autoplay or autoselect is on)
                                            val currentBingeGroup = actualStream?.behaviorHints?.bingeGroup
                                            val currentAddonUrl = actualStream?.addonTransportUrl
                                            val bingeMatch = if ((autoplay || autoSelect) && !currentBingeGroup.isNullOrBlank()) {
                                                streams.firstOrNull {
                                                    it.behaviorHints?.bingeGroup == currentBingeGroup &&
                                                        it.addonTransportUrl == currentAddonUrl &&
                                                        (!it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank())
                                                }
                                            } else null
                                            // Priority 2: Remembered source
                                            val rememberSource = currentProfile?.rememberSourceSelection ?: true
                                            val preferred = if (rememberSource) sourceSelectionStore.findPreferredStream(nextPlaybackId, streams) else null
                                            // Priority 3: First playable (only when autoSelectSource is on)
                                            val streamToPlay = bingeMatch
                                                ?: preferred
                                                ?: if (autoSelect) streams.firstOrNull { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() } else null

                                            if (streamToPlay == null) {
                                                playerState.isEpisodeSwitchLoading = false
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = nextPlaybackId,
                                                    playbackTitle = nextPlaybackTitle,
                                                    streams = streams,
                                                    addonSubs = addonSubs,
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                                return@launch
                                            }

                                            val nextUrl = resolvePlayableSourceUrl(streamToPlay)
                                            if (nextUrl == null) {
                                                playerState.isEpisodeSwitchLoading = false
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = nextPlaybackId,
                                                    playbackTitle = nextPlaybackTitle,
                                                    streams = streams,
                                                    addonSubs = addonSubs,
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                                return@launch
                                            }

                                            // Auto-resolved: clear loading + switch
                                            playerState.isEpisodeSwitchLoading = false
                                            playerState.pendingEpisodeSwitch = null

                                            val subtitlePayload = buildSubtitlePayload(streamToPlay, addonSubs)
                                            val sourcePayload = buildSourcePayload(streams, streamToPlay)

                                            playerState.pendingSourceSelection = PendingSourceSelection(
                                                playbackId = nextPlaybackId,
                                                launchedStream = streamToPlay,
                                                candidateStreams = streams
                                            )
                                            playerState.currentStream = streamToPlay

                                            if (nextUrl.startsWith("magnet:")) {
                                                selectedPlaybackId = nextPlaybackId
                                                selectedPlaybackType = "series"
                                                selectedPlaybackTitle = nextPlaybackTitle
                                                playerState.selectedPlayerSubtitles = subtitlePayload
                                                playerState.selectedPlayerSources = sourcePayload
                                                torrentProgress = TorrentProgress("Connecting to peers...")
                                                TorrentService.onStreamReady = { localUrl ->
                                                    torrentProgress = null
                                                    selectedVideoUrl = localUrl
                                                }
                                                TorrentService.onStreamError = { error ->
                                                    torrentProgress = null
                                                    if (BuildConfig.DEBUG) Log.e("LumeraTorrent", "Stream error: $error")
                                                }
                                                TorrentService.onStreamProgress = { progress ->
                                                    torrentProgress = progress
                                                }
                                                val intent = Intent(this@MainActivity, TorrentService::class.java).apply {
                                                    putExtra("MAGNET_LINK", nextUrl)
                                                    putExtra("FILE_IDX", streamToPlay.fileIdx ?: -1)
                                                    putExtra("FILE_NAME", streamToPlay.behaviorHints?.filename ?: "")
                                                }
                                                startService(intent)
                                            } else {
                                                stopService(Intent(this@MainActivity, TorrentService::class.java))
                                                selectedPlaybackId = nextPlaybackId
                                                selectedPlaybackType = "series"
                                                selectedPlaybackTitle = nextPlaybackTitle
                                                playerState.selectedPlayerSubtitles = subtitlePayload
                                                playerState.selectedPlayerSources = sourcePayload
                                                selectedVideoUrl = nextUrl
                                                // PlayerScreen will recompose due to movieId/videoUrl key change
                                            }
                                        }
                                    }
                                } else null,
                                onNextEpisodeNear = nextEpisode?.takeIf { com.lumera.app.os.NeonOs.active }?.let { next ->
                                    { episodeAhead.want(episodeStreamId(seriesIdOf(selectedPlaybackId, selectedMovieId), next)) }
                                },
                                // (the box: on the TCL every add-on asked beside a 4K film is felt; the next one is still read near the end)
                                onEpisodeRested = if (com.lumera.app.os.NeonOs.box) {
                                    { episode -> episodeAhead.on(episode?.let { episodeStreamId(seriesIdOf(selectedPlaybackId, selectedMovieId), it) }) }
                                } else null,
                                episodes = playerState.currentEpisodeList,
                                currentPlaybackId = selectedPlaybackId,
                                onEpisodeSelected = if (playerState.currentEpisodeList.isNotEmpty()) {
                                    { episode, playerCurrentSourceUrl ->
                                        val seriesId = seriesIdOf(selectedPlaybackId, selectedMovieId)
                                        val epPlaybackId = episodePlaybackId(seriesId, episode)
                                        val epStreamId = episodeStreamId(seriesId, episode)
                                        val epTitle = episodeDisplayTitle(episode)

                                        playerState.episodeSwitchJob?.cancel()
                                        playerState.episodeSwitchJob = uiScope.launch {
                                            // Show loading feedback immediately
                                            val autoplay = currentProfile?.autoplayNextEpisode == true
                                            val autoSelect = currentProfile?.autoSelectSource == true
                                            val willAutoResolve = autoplay || autoSelect

                                            if (willAutoResolve) {
                                                playerState.isEpisodeSwitchLoading = true
                                                playerState.episodeSwitchName = episodeSwitchLine(episode)
                                            } else {
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = epPlaybackId,
                                                    playbackTitle = epTitle,
                                                    streams = null,
                                                    addonSubs = emptyList(),
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                            }

                                            val streamsDeferred = async { episodeAhead.sourcesOf(epStreamId) }
                                            val subtitlesDeferred = async { episodeAhead.subtitlesOf(epStreamId) }

                                            val rawStreams2 = streamsDeferred.await()
                                            // (subtitles are extra: one that hangs held the episode back for up to 14 s)
                                            val addonSubs = if (com.lumera.app.os.NeonOs.active) kotlinx.coroutines.withTimeoutOrNull(2_000L) { subtitlesDeferred.await() }.orEmpty()
                                            else subtitlesDeferred.await()

                                            val streams = if (currentProfile?.sourceSortingEnabled == true) {
                                                val enabledQ = StreamSortingService.parseEnabledQualities(currentProfile?.sourceEnabledQualities ?: "4k,1080p,720p,unknown")
                                                val excludeP = StreamSortingService.parseExcludePhrases(currentProfile?.sourceExcludePhrases ?: "")
                                                val addonOrders = addonRepository.getAddonSortOrders()
                                                val excludedF = StreamSortingService.parseExcludedFormats(currentProfile?.sourceExcludedFormats ?: "")
                                                streamSortingService.sortAndFilter(rawStreams2, enabledQ, excludeP, addonOrders, currentProfile?.sourceSortPrimary ?: StreamSortingService.SORT_SMART, currentProfile?.sourceMaxSizeGb ?: 0, excludedF, isEpisode = true, anime = com.lumera.app.data.stream.SourceRanker.looksAnime(epStreamId))
                                            } else rawStreams2

                                            if (streams.isEmpty()) {
                                                playerState.isEpisodeSwitchLoading = false
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = epPlaybackId,
                                                    playbackTitle = epTitle,
                                                    streams = emptyList(),
                                                    addonSubs = emptyList(),
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                                return@launch
                                            }

                                            // Resolve the actual stream the user was watching
                                            val actualStream = if (playerCurrentSourceUrl != null) {
                                                playerState.pendingSourceSelection?.candidateStreams?.firstOrNull { candidate ->
                                                    resolvePlayableSourceUrl(candidate) == playerCurrentSourceUrl
                                                } ?: playerState.currentStream
                                            } else playerState.currentStream

                                            // Priority 1: Same bingeGroup + same addon as current stream (when autoplay or autoselect is on)
                                            val currentBingeGroup = actualStream?.behaviorHints?.bingeGroup
                                            val currentAddonUrl = actualStream?.addonTransportUrl
                                            val bingeMatch = if ((autoplay || autoSelect) && !currentBingeGroup.isNullOrBlank()) {
                                                streams.firstOrNull {
                                                    it.behaviorHints?.bingeGroup == currentBingeGroup &&
                                                        it.addonTransportUrl == currentAddonUrl &&
                                                        (!it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank())
                                                }
                                            } else null

                                            // Priority 2: Auto-select first available (only when autoSelectSource is on)
                                            val streamToPlay = bingeMatch
                                                ?: if (autoSelect) streams.firstOrNull { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() } else null

                                            if (streamToPlay == null) {
                                                playerState.isEpisodeSwitchLoading = false
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = epPlaybackId,
                                                    playbackTitle = epTitle,
                                                    streams = streams,
                                                    addonSubs = addonSubs,
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                                return@launch
                                            }

                                            val epUrl = resolvePlayableSourceUrl(streamToPlay)
                                            if (epUrl == null) {
                                                playerState.isEpisodeSwitchLoading = false
                                                playerState.pendingEpisodeSwitch = PendingEpisodeSwitch(
                                                    playbackId = epPlaybackId,
                                                    playbackTitle = epTitle,
                                                    streams = streams,
                                                    addonSubs = addonSubs,
                                                    playerCurrentSourceUrl = playerCurrentSourceUrl
                                                )
                                                return@launch
                                            }

                                            // Auto-resolved: clear loading + switch
                                            playerState.isEpisodeSwitchLoading = false
                                            playerState.pendingEpisodeSwitch = null
                                            handlePlayerSessionEnd(
                                                sessionResult = PlayerSessionResult(
                                                    positionMs = 0L,
                                                    durationMs = null,
                                                    isCompleted = false,
                                                    selectedSourceUrl = playerCurrentSourceUrl ?: selectedVideoUrl,
                                                    selectedAudioTrackId = null,
                                                    selectedSubtitleTrackId = null
                                                ),
                                                selectedPlaybackId = selectedPlaybackId,
                                                playbackTrackSelectionStore = playbackTrackSelectionStore,
                                                sourceSelectionStore = sourceSelectionStore,
                                                pendingSourceSelection = playerState.pendingSourceSelection,
                                                onConsumePendingSelection = { playerState.pendingSourceSelection = null },
                                                onResumeHintResolved = { detailsResumePlaybackHint = it },
                                                rememberSourceSelection = currentProfile?.rememberSourceSelection ?: true,
                                                switchedAway = true
                                            )

                                            val subtitlePayload = buildSubtitlePayload(streamToPlay, addonSubs)
                                            val sourcePayload = buildSourcePayload(streams, streamToPlay)

                                            playerState.pendingSourceSelection = PendingSourceSelection(
                                                playbackId = epPlaybackId,
                                                launchedStream = streamToPlay,
                                                candidateStreams = streams
                                            )
                                            playerState.currentStream = streamToPlay

                                            if (epUrl.startsWith("magnet:")) {
                                                selectedPlaybackId = epPlaybackId
                                                selectedPlaybackType = "series"
                                                selectedPlaybackTitle = epTitle
                                                playerState.selectedPlayerSubtitles = subtitlePayload
                                                playerState.selectedPlayerSources = sourcePayload
                                                torrentProgress = TorrentProgress("Connecting to peers...")
                                                TorrentService.onStreamReady = { localUrl ->
                                                    torrentProgress = null
                                                    selectedVideoUrl = localUrl
                                                }
                                                TorrentService.onStreamError = { error ->
                                                    torrentProgress = null
                                                    if (BuildConfig.DEBUG) Log.e("LumeraTorrent", "Stream error: $error")
                                                }
                                                TorrentService.onStreamProgress = { progress ->
                                                    torrentProgress = progress
                                                }
                                                val intent = Intent(this@MainActivity, TorrentService::class.java).apply {
                                                    putExtra("MAGNET_LINK", epUrl)
                                                    putExtra("FILE_IDX", streamToPlay.fileIdx ?: -1)
                                                    putExtra("FILE_NAME", streamToPlay.behaviorHints?.filename ?: "")
                                                }
                                                startService(intent)
                                            } else {
                                                stopService(Intent(this@MainActivity, TorrentService::class.java))
                                                selectedPlaybackId = epPlaybackId
                                                selectedPlaybackType = "series"
                                                selectedPlaybackTitle = epTitle
                                                playerState.selectedPlayerSubtitles = subtitlePayload
                                                playerState.selectedPlayerSources = sourcePayload
                                                selectedVideoUrl = epUrl
                                            }
                                        }
                                    }
                                } else null,
                                episodeSwitchSources = playerState.pendingEpisodeSwitch?.let { pending ->
                                    pending.streams?.mapNotNull { stream ->
                                        val url = resolvePlayableSourceUrl(stream) ?: return@mapNotNull null
                                        PlayerSourceOption(
                                            id = url,
                                            url = url,
                                            label = sourceDisplayLabel(stream),
                                            name = stream.name,
                                            title = stream.title,
                                            description = stream.description,
                                            fileIdx = stream.fileIdx ?: -1,
                                            fileName = stream.behaviorHints?.filename ?: "",
                                            singleConnection = stream.addonTransportUrl == com.lumera.app.livetv.VodLibrary.TRANSPORT
                                        )
                                    }?.distinctBy { it.url }
                                },
                                isEpisodeSwitchLoading = playerState.isEpisodeSwitchLoading,
                                episodeSwitchTitle = playerState.pendingEpisodeSwitch?.playbackTitle ?: playerState.episodeSwitchName,
                                onEpisodeSwitchSourceSelected = playerState.pendingEpisodeSwitch?.let { pending ->
                                    { sourceUrl: String ->
                                        val streamToPlay = pending.streams?.firstOrNull { resolvePlayableSourceUrl(it) == sourceUrl }
                                        if (streamToPlay == null) {
                                            playerState.pendingEpisodeSwitch = null
                                            return@let
                                        }

                                        // Now save progress for current episode
                                        handlePlayerSessionEnd(
                                            sessionResult = PlayerSessionResult(
                                                positionMs = 0L,
                                                durationMs = null,
                                                isCompleted = false,
                                                selectedSourceUrl = pending.playerCurrentSourceUrl ?: selectedVideoUrl,
                                                selectedAudioTrackId = null,
                                                selectedSubtitleTrackId = null
                                            ),
                                            selectedPlaybackId = selectedPlaybackId,
                                            playbackTrackSelectionStore = playbackTrackSelectionStore,
                                            sourceSelectionStore = sourceSelectionStore,
                                            pendingSourceSelection = playerState.pendingSourceSelection,
                                            onConsumePendingSelection = { playerState.pendingSourceSelection = null },
                                            onResumeHintResolved = { detailsResumePlaybackHint = it },
                                            rememberSourceSelection = currentProfile?.rememberSourceSelection ?: true,
                                            switchedAway = true
                                        )

                                        val subtitlePayload = buildSubtitlePayload(streamToPlay, pending.addonSubs)
                                        val sourcePayload = buildSourcePayload(pending.streams, streamToPlay)

                                        playerState.pendingSourceSelection = PendingSourceSelection(
                                            playbackId = pending.playbackId,
                                            launchedStream = streamToPlay,
                                            candidateStreams = pending.streams
                                        )
                                        playerState.currentStream = streamToPlay
                                        playerState.pendingEpisodeSwitch = null

                                        if (sourceUrl.startsWith("magnet:")) {
                                            selectedPlaybackId = pending.playbackId
                                            selectedPlaybackType = "series"
                                            selectedPlaybackTitle = pending.playbackTitle
                                            playerState.selectedPlayerSubtitles = subtitlePayload
                                            playerState.selectedPlayerSources = sourcePayload
                                            torrentProgress = TorrentProgress("Connecting to peers...")
                                            TorrentService.onStreamReady = { localUrl ->
                                                torrentProgress = null
                                                selectedVideoUrl = localUrl
                                            }
                                            TorrentService.onStreamError = { error ->
                                                torrentProgress = null
                                                if (BuildConfig.DEBUG) Log.e("LumeraTorrent", "Stream error: $error")
                                            }
                                            TorrentService.onStreamProgress = { progress ->
                                                torrentProgress = progress
                                            }
                                            val intent = Intent(this@MainActivity, TorrentService::class.java).apply {
                                                putExtra("MAGNET_LINK", sourceUrl)
                                                putExtra("FILE_IDX", streamToPlay.fileIdx ?: -1)
                                                putExtra("FILE_NAME", streamToPlay.behaviorHints?.filename ?: "")
                                            }
                                            startService(intent)
                                        } else {
                                            stopService(Intent(this@MainActivity, TorrentService::class.java))
                                            selectedPlaybackId = pending.playbackId
                                            selectedPlaybackType = "series"
                                            selectedPlaybackTitle = pending.playbackTitle
                                            playerState.selectedPlayerSubtitles = subtitlePayload
                                            playerState.selectedPlayerSources = sourcePayload
                                            selectedVideoUrl = sourceUrl
                                        }
                                    }
                                },
                                onEpisodeSwitchDismissed = { playerState.pendingEpisodeSwitch = null; playerState.isEpisodeSwitchLoading = false },
                                onMagnetSourceSelected = { magnetUrl, sourceFileIdx, sourceFileName, onReady ->
                                    torrentProgress = TorrentProgress("Connecting to peers...")
                                    TorrentService.onStreamReady = { localUrl ->
                                        torrentProgress = null
                                        onReady(localUrl)
                                    }
                                    TorrentService.onStreamError = { error ->
                                        torrentProgress = null
                                        if (BuildConfig.DEBUG) Log.e("LumeraTorrent", "Source switch error: $error")
                                    }
                                    TorrentService.onStreamProgress = { progress ->
                                        torrentProgress = progress
                                    }
                                    val intent = Intent(this@MainActivity, TorrentService::class.java).apply {
                                        putExtra("MAGNET_LINK", magnetUrl)
                                        putExtra("FILE_IDX", sourceFileIdx)
                                        putExtra("FILE_NAME", sourceFileName)
                                    }
                                    startService(intent)
                                },
                                torrentProgress = torrentProgress,
                                profileId = currentProfile?.id,
                                // Neon Tokyo OS: "More like this" as a film's credits roll opens
                                // that title's page when the player has closed (onBack runs first,
                                // so the film's own progress is saved under its own id)
                                onOpenTitle = if (!com.lumera.app.os.NeonOs.active) null else { type, id, name, poster, backdrop ->
                                    selectedMovieId = id
                                    selectedMovieType = type
                                    selectedMovieTitle = name
                                    selectedMoviePoster = poster.orEmpty()
                                    selectedMovieBackground = backdrop.orEmpty()
                                    selectedMovieLogo = ""
                                    selectedAddonBaseUrl = null
                                    detailsResumePlaybackHint = null
                                    android.util.Log.i("NeonMoments", "film end: page of $type $id")
                                },
                                // Neon Tokyo OS: the film plays on in the corner while the viewer looks round
                                mini = osMini.on,
                                onMini = if (com.lumera.app.os.NeonOs.osPlayer) goMini else null,
                                onBack = { sessionResult ->
                                    // (stopped in the corner: what it was started with, the page shown stays)
                                    val snap = miniSnap.takeIf { osMini.on }
                                    miniSnap = null
                                    if (snap != null) osMini.saidStopped(sessionResult.positionMs, sessionResult.isCompleted)
                                    val endedUrl = snap?.videoUrl ?: selectedVideoUrl
                                    val endedId = snap?.playbackId ?: selectedPlaybackId
                                    // (a kept Live TV recording remembers where it was left)
                                    if (com.lumera.app.BuildConfig.NEON_OS && endedUrl.startsWith("file:")) {
                                        com.lumera.app.livetv.LiveRecordings.watched(endedUrl, sessionResult.positionMs, sessionResult.durationMs, sessionResult.isCompleted)
                                    }
                                    handlePlayerSessionEnd(
                                        sessionResult = sessionResult,
                                        selectedPlaybackId = endedId,
                                        playbackTrackSelectionStore = playbackTrackSelectionStore,
                                        sourceSelectionStore = sourceSelectionStore,
                                        pendingSourceSelection = playerState.pendingSourceSelection,
                                        onConsumePendingSelection = { playerState.pendingSourceSelection = null },
                                        // (the page under a corner film may be another title's)
                                        onResumeHintResolved = { if (snap == null || snap.movieId == selectedMovieId) detailsResumePlaybackHint = it },
                                        rememberSourceSelection = currentProfile?.rememberSourceSelection ?: true
                                    )
                                    leavePlayer()
                                    if (endedId.startsWith("trailer_")) {
                                        trailerReturnToken++
                                    }
                                    // (a video sent from a phone has no page: Back showed the last film's)
                                    if (snap == null) activeView = if (endedId.isBlank()) "menu" else "details"
                                }
                            )
                            }
                        }
                    // ViewSwitcher end
                    }

                    // Player choice dialog (shown when playerPreference == "ask")
                    if (playerState.showPlayerChoiceDialog && selectedVideoUrl.isNotBlank()) {
                        PlayerChoiceDialog(
                            onInternal = {
                                playerState.showPlayerChoiceDialog = false
                                com.lumera.app.ui.player.os.NeonStartAhead.light(this@MainActivity, updateScope, selectedPlaybackId, selectedMovieTitle.takeIf { selectedPlaybackType.equals("series", true) }, selectedPlaybackTitle.ifBlank { selectedMovieTitle })
                                playerState.beginAhead(this@MainActivity, selectedPlaybackId, selectedPlaybackType, playbackSettingsOf(currentProfile), selectedVideoUrl, selectedPlaybackTitle.ifBlank { selectedMovieTitle }, selectedMovieTitle.takeIf { selectedPlaybackType.equals("series", true) }, selectedPlaybackPoster, playbackTrackSelectionStore.getSelection(selectedPlaybackId), addonDao)
                                com.lumera.app.ui.motion.NeonMotion.lightsOut { activeView = "player" }
                            },
                            onExternal = {
                                playerState.showPlayerChoiceDialog = false
                                launchExternalPlayer(this@MainActivity, selectedVideoUrl)
                            },
                            onDismiss = {
                                playerState.showPlayerChoiceDialog = false
                            }
                        )
                    }

                    if (showTrailerError) {
                        Dialog(onDismissRequest = { showTrailerError = false }) {
                            Box(
                                modifier = Modifier
                                    .width(380.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.background)
                                    .border(1.dp, Color.White.copy(0.1f), RoundedCornerShape(16.dp))
                                    .padding(24.dp)
                            ) {
                                androidx.compose.foundation.layout.Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "Trailer Unavailable",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(24.dp))
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        VoidButton(
                                            text = "Dismiss",
                                            onClick = { showTrailerError = false },
                                            isPrimary = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Update dialogs (auto-shown after splash)
                    if (_splashFinished.value && !updateDismissed && appUpdateManager.isPopupEnabled) {
                        when (val state = updateState) {
                            // (one that was tried and left for an earlier version isn't put forward again)
                            is UpdateState.UpdateAvailable -> if (!com.lumera.app.os.OsVersions.wasLeft(this@MainActivity, state.info.versionName)) {
                                UpdateAvailableDialog(
                                    info = state.info,
                                    onUpdate = {
                                        updateDownloadStarted = true
                                        appUpdateManager.downloadAndInstall(state.info.apkUrl)
                                    },
                                    onDismiss = { updateDismissed = true },
                                    onDontShowAgain = {
                                        appUpdateManager.setPopupEnabled(false)
                                        updateDismissed = true
                                    }
                                )
                            }
                            // (one begun on Home or in Settings goes on by itself there: this page
                            // stood over the film app until it was done, and Back did nothing)
                            is UpdateState.Downloading -> if (updateDownloadStarted) {
                                UpdateDownloadingDialog(
                                    progress = state.progress,
                                    downloadedMb = state.downloadedMb,
                                    totalMb = state.totalMb,
                                    onHide = { updateDismissed = true }
                                )
                            }
                            // A failed background check (TV still joining Wi-Fi, GitHub down) stays silent;
                            // only a download the user started reports its error
                            is UpdateState.Error -> if (updateDownloadStarted) {
                                UpdateErrorDialog(
                                    message = state.message,
                                    onRetry = {
                                        appUpdateManager.resetState()
                                        updateScope.launch { appUpdateManager.checkForUpdate() }
                                    },
                                    onDismiss = {
                                        appUpdateManager.resetState()
                                        updateDismissed = true
                                    }
                                )
                            }
                            else -> {}
                        }
                    }

                }
                }
            }
        }}

        // Attach native splash overlay on top of Compose content — renders immediately
        if (showSplash) {
            attachSplashOverlay()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        OpenRequest.from(intent)?.let { pendingOpen.value = it; wakeFor(it) }
        takeNtPlay(intent)
    }

    /** Whether a series' page opened with [shown] as its episode is the one for [asked] (none asked for: any page). */
    private fun openedFor(shown: String?, asked: String?): Boolean =
        asked == null || shown?.replace('+', ' ') == asked.replace('+', ' ')

    /** A title sent from a phone (a link, a hand-off, the room's match) wakes the box and the TV (OS only). */
    private fun wakeFor(open: OpenRequest) = com.lumera.app.os.WakeTv.forPhone(this, "the page of ${open.id}")

    /** A title Neon Home asked to open: whose, and which, as its Continue watching row showed it. */
    data class OpenRequest(
        val profileId: Int,
        val type: String,
        val id: String,
        val name: String,
        val poster: String,
        val background: String,
        val logo: String,
        /** What to play: an episode's id for a series; blank opens the details page only. */
        val video: String = "",
        /** Play right away (a hand-off from another device), not just open the page. */
        val autoPlay: Boolean = false,
        /** The device it came from, for the "Fortsätter från …" note. */
        val from: String = ""
    ) {
        /** What is known of it, as a card's title is. */
        val card get() = com.lumera.app.data.model.stremio.MetaItem(
            id = id, type = type, name = name, poster = poster.ifBlank { null }, background = background.ifBlank { null }, logo = logo.ifBlank { null }
        )

        companion object {
            fun from(intent: Intent?): OpenRequest? {
                intent ?: return null
                val profileId = intent.getIntExtra(EXTRA_OPEN_PROFILE, -1).takeIf { it >= 0 } ?: return null
                val id = intent.getStringExtra(EXTRA_OPEN_ID)?.takeIf { it.isNotBlank() } ?: return null
                // Taken once, so turning the TV or coming back later does not open it again
                intent.removeExtra(EXTRA_OPEN_PROFILE)
                return OpenRequest(
                    profileId = profileId,
                    type = intent.getStringExtra(EXTRA_OPEN_TYPE) ?: "movie",
                    id = id,
                    name = intent.getStringExtra(EXTRA_OPEN_NAME) ?: "",
                    poster = intent.getStringExtra(EXTRA_OPEN_POSTER) ?: "",
                    background = intent.getStringExtra(EXTRA_OPEN_BACKGROUND) ?: "",
                    logo = intent.getStringExtra(EXTRA_OPEN_LOGO) ?: "",
                    video = intent.getStringExtra(EXTRA_OPEN_VIDEO) ?: "",
                    autoPlay = intent.getBooleanExtra(EXTRA_OPEN_AUTOPLAY, false).also { intent.removeExtra(EXTRA_OPEN_AUTOPLAY) },
                    from = intent.getStringExtra(EXTRA_OPEN_FROM) ?: ""
                )
            }
        }
    }

    companion object {
        /**
         * Neon Tokyo OS: the switcher has the films' own picture, as of this count of pictures let
         * go ([com.lumera.app.launcher.RecentApps.shotsDropped]); -1 until it is known. Looked for
         * once, and again only after the switcher has let a picture go.
         */
        @Volatile private var ownPictureAt = -1

        /** Neon Tokyo OS: the one worker the switcher picture's disk look and write run on. */
        private val ownPictureWork by lazy {
            java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "films-own-picture").apply { isDaemon = true } }
        }

        /** This process, to tell a screen only rebuilt from an app Android ended and started again. */
        private val PROCESS = java.util.UUID.randomUUID().toString()
        private const val KEY_PROCESS = "process"
        private const val KEY_SPLASH_SHOWN = "splash_shown"
        private const val KEY_SPLASH_SHOWN_AT = "splash_shown_at"
        private const val KEY_SPLASH_ON = "splash_on"

        /** Neon Home's Continue watching: the profile to log in as and the title to open. */
        /** A video file or stream to play in the film player (a link sent from the phone); OS only. */
        const val EXTRA_PLAY_URL = "nt_play_url"
        /** Its name in the player, with [EXTRA_PLAY_URL]. */
        const val EXTRA_PLAY_TITLE = "nt_play_title"
        const val EXTRA_OPEN_PROFILE = "nt_open_profile"
        /** For [EXTRA_OPEN_PROFILE]: whichever profile is in use, once there is one (a new box has none). */
        const val OPEN_ANY_PROFILE = Int.MAX_VALUE
        const val EXTRA_OPEN_TYPE = "nt_open_type"
        const val EXTRA_OPEN_ID = "nt_open_id"
        const val EXTRA_OPEN_NAME = "nt_open_name"
        const val EXTRA_OPEN_POSTER = "nt_open_poster"
        const val EXTRA_OPEN_BACKGROUND = "nt_open_background"
        const val EXTRA_OPEN_LOGO = "nt_open_logo"
        /** "Fortsätt på TV:n" (see handoff/HandoffOpen): the episode or film to play, and play it now. */
        const val EXTRA_OPEN_VIDEO = "nt_open_video"
        const val EXTRA_OPEN_AUTOPLAY = "nt_open_autoplay"
        const val EXTRA_OPEN_FROM = "nt_open_from"
    }
}

/**
 * The rows of one of the film app's tabs. In Neon Tokyo OS each tab keeps its own: the one left a
 * second ago stands there again at once, with its rows, its place and its focus, where one set of
 * rows shared by all three was emptied and fetched anew at every change (critic round 25).
 */
@Composable
private fun rowsOf(tab: String): HomeViewModel = hiltViewModel(key = if (com.lumera.app.os.NeonOs.active) "rows:$tab" else null)

/** Neon Tokyo OS: the focus rests on a tab in the menu; its rows are fetched before OK. */
internal object OsTabAhead {
    var rested: ((NavDestination) -> Unit)? = null
}

/** A tab the CI's OS pass asked for by intent ("nt_tab"), taken by the app's navigation once. */
internal object NtTab {
    val wanted = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** "nt_tickets" with it: the Watchlist puts a few titles in the history first, for its tickets. */
    @Volatile var tickets = false
    /** "nt_folds": another at home has folded the corners of two titles (the CI's OS pass has one profile). */
    @Volatile var folds = false
}
