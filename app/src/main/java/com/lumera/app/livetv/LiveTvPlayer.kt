package com.lumera.app.livetv

import com.lumera.app.ui.player.base.letGo
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.components.NeonText
import com.lumera.app.ui.components.NeonType
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val BANNER_MS = 5_000L
/** OS: how long a channel gone past to stands before its stream is asked for. */
private const val ZAP_REST_MS = 250L
/** OS: two steps closer than this are going past, not choosing. */
private const val ZAP_QUICK_MS = 400L
/** OS: a held channel key's pace, as the arrows' ([com.lumera.app.ui.motion.KeyPace]). */
private const val ZAP_PACE_MS = 115L
/** OS instant replay: one press of rewind or fast-forward, along the channel's past. */
private const val REPLAY_STEP_MS = 30_000L
/** Stepped on to within this of now, the channel is simply live again. */
private const val REPLAY_LIVE_EDGE_MS = 20_000L
/** How long a held Rewind rests at a goal. */
private const val GOAL_REST_MS = 900L

/** How fast catch-up plays (a quarter on: voices still natural, a minute made up in four). */
private const val CATCH_UP_SPEED = 1.25f

/** How far behind live catch-up is offered (less is quicker done with Right). */
private const val CATCH_UP_FROM_MS = 45_000L
private const val RETRIES = 3

internal val streamHttp by lazy {
    com.lumera.app.os.OsNet.builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}

/**
 * A channel on the whole screen. Up and down (and CH+/CH-) zap through the list it was opened
 * from, OK shows what is on, holding OK makes the channel a favourite, Back goes back to the list.
 * It keeps the screen on, so the screensaver never starts in the middle of a match.
 */
@OptIn(UnstableApi::class)
@Composable
fun LiveTvPlayer(
    channels: List<IptvChannel>,
    startIndex: Int,
    guide: Map<String, List<Programme>>,
    isFavourite: (IptvChannel) -> Boolean,
    onToggleFavourite: (IptvChannel) -> Boolean,
    onChannel: (IptvChannel) -> Unit,
    onClose: () -> Unit,
    /** OS: play what is on the first channel from its start, off the provider's archive. */
    startOver: Boolean = false,
    /** OS: the start of a programme the first channel showed earlier, played off its archive (0: none). */
    replayFrom: Long = 0L,
    /** ...and from this moment of it on (a match left midway), rather than its start. */
    replayTo: Long = 0L,
    /** OS: closed onto a guide whose window goes on with the channel as it plays ([LiveHandOver]). */
    handBack: Boolean = false,
    /** OS: whose evening it is: a match of the household's team leaves this profile a ticket ([OsMatchTickets]). */
    profileId: Int = 0
) {
    if (channels.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    LiveOnScreen.Counted()
    val context = LocalContext.current
    val lifecycleNow = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, (channels.size - 1).coerceAtLeast(0))) }
    var banner by remember { mutableStateOf(true) }
    var poke by remember { mutableLongStateOf(0L) }
    var buffering by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    // Neon Tokyo OS: the channel list over the picture (Left), the row its plate is on, and the key
    // whose release the list already answered (so it never reaches the player or the dialog)
    var listOpen by remember { mutableStateOf(false) }
    var listAt by remember { mutableIntStateOf(0) }
    var eatUp by remember { mutableIntStateOf(-1) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Neon Tokyo OS: a programme the viewer asked to be reminded of, about to start
    var clock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(5_000)
            clock = System.currentTimeMillis()
        }
    }
    val due = if (com.lumera.app.os.NeonOs.active) LiveReminders.due(clock) else null
    LaunchedEffect(due) { if (due != null) Log.i("NeonLive", "reminder due: ${due.title}") }
    val focus = remember { FocusRequester() }
    val channel = channels[index.coerceIn(0, channels.size - 1)]

    // How many times this channel has been retried, and whether it was tried as HLS
    val attempt = remember { intArrayOf(0) }
    val triedHls = remember { booleanArrayOf(false) }
    val refusedOnce = remember { booleanArrayOf(false) }

    // Neon Tokyo OS: the channel already playing in the guide's window goes on here as it is
    val handed = remember { booleanArrayOf(false) }
    val player = remember {
        if (com.lumera.app.os.NeonOs.box && !startOver && replayFrom == 0L) channels.getOrNull(startIndex)?.let { LiveHandOver.take(it.url) }?.let { p ->
            com.lumera.app.youtube.YtPlayback.pauseForOther()
            p.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            p.setHandleAudioBecomingNoisy(true)
            p.setWakeMode(C.WAKE_MODE_NETWORK)
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().clearVideoSizeConstraints().build()
            p.volume = 1f
            com.lumera.app.os.ModeSwitchSound.playOn(p)
            handed[0] = true
            buffering = false
            return@remember p
        }
        val renderers = object : DefaultRenderersFactory(context) {
            // (Neon Tokyo OS: a channel's sound can go along with a phone, PhoneSound)
            override fun buildAudioSink(context: android.content.Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): androidx.media3.exoplayer.audio.AudioSink? =
                if (com.lumera.app.os.NeonOs.box) com.lumera.app.remote_input.phone.PhoneEar.sink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
                else super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams)
        }
            // Broadcast audio (MP2, AC-3) plays through FFmpeg where the TV has no decoder for it
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)
        val sources = DefaultMediaSourceFactory(OkHttpDataSource.Factory(streamHttp).setUserAgent("NeonTokyoTV"))
        // Takes audio focus, so music in other apps pauses, and stops Neon Tokyo's own YouTube music
        com.lumera.app.youtube.YtPlayback.pauseForOther()
        // Zapping like a TV: a channel starts once a second of it is in rather than the default
        // two and a half, and a live stream keeps at most 32 MB (the default lets video reach
        // ~130 MB, which a 2.4 GB TV has no room for behind a live picture)
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 30_000, 1_000, 2_500)
            .setTargetBufferBytes(32 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        ExoPlayer.Builder(context, renderers)
            .setLoadControl(load)
            .setMediaSourceFactory(sources)
            .setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            // Neon Tokyo OS: headphones that go pause the channel, as they do a film, rather than
            // put it on the TV's speakers
            .setHandleAudioBecomingNoisy(com.lumera.app.os.NeonOs.active)
            .build()
            .apply {
                setWakeMode(C.WAKE_MODE_NETWORK)
                playWhenReady = true
                com.lumera.app.os.ModeSwitchSound.playOn(this)
            }
    }

    // Neon Tokyo OS: Play/Pause holds the channel where it is (as much as the player keeps in hand,
    // about half a minute ahead, and on as long as the provider keeps the line open); playing on,
    // it runs behind live until Right (or another channel) brings it back to now
    var pausedSince by remember { mutableLongStateOf(0L) }
    var behindMs by remember { mutableLongStateOf(0L) }
    // Neon Tokyo OS: a channel whose stream ended by itself, asked for again after a wait
    val again = remember { LiveAgain() }
    var ended by remember { mutableIntStateOf(0) }
    // Neon Tokyo OS: the start of the programme playing from the provider's archive ("Start
    // over"; 0 while live). It plays on behind live, as after a pause, until Right or its end
    var fromStart by remember { mutableLongStateOf(0L) }
    var startOverAsked by remember { mutableStateOf(startOver) }
    // Neon Tokyo OS: instant replay. Rewind steps 30 s back along the channel's past (off the
    // provider's archive), fast-forward 30 s on, a held key going on in steps; the stream is asked
    // for once, when the key is let go ([stepMs]: the steps pressed meanwhile). Stepped on to now,
    // it is live again ([replaying]: in the past by steps, not from a programme's start)
    var stepMs by remember { mutableLongStateOf(0L) }
    // (in a match the steps stop at its goals, just before each: whose it is stands on the pill, a held
    // key rests there a moment, and the picture plays on from it. Never one still to come: [seenTo])
    var stepGoal by remember { mutableStateOf<OsLiveScore.Goal?>(null) }
    // (when the archive was last asked)
    val askedAt = remember { longArrayOf(0L) }
    val goalRest = remember { longArrayOf(0L) }
    val seenTo = remember { longArrayOf(0L) }
    var replaying by remember { mutableStateOf(false) }
    var replayAsked by remember { mutableLongStateOf(replayFrom) }
    // Neon Tokyo OS: catch-up. Behind live off the archive, OK with the banner up plays on at
    // 1.25x until it meets live, then live again (critic film round 29: joining a match late,
    // YouTube TV and Sky catch up rather than skip what was missed)
    var catching by remember { mutableStateOf(false) }
    // Neon Tokyo OS: Right on the banner looks ahead along the channel's programmes (1 next, 2 the
    // one after...); OK there sets a reminder; Left steps back, and from now opens the list
    var ahead by remember { mutableIntStateOf(0) }
    LaunchedEffect(banner) { if (!banner) ahead = 0 }
    val startOverNow = remember(channel, guide, now) { Catchup.canStartOver(channel, guide[channel.epgId]?.firstOrNull { it.isOn(now) }, now) }
    val startOverHere = com.lumera.app.os.NeonOs.active && fromStart == 0L && startOverNow
    val catchUpHere = com.lumera.app.os.NeonOs.active && fromStart != 0L && pausedSince == 0L && behindMs >= CATCH_UP_FROM_MS
    // Neon Tokyo OS: an SHL match on now has its score beside its name on the banner, asked for
    // again each minute while the channel plays; a goal while watching says so along the top. Not
    // behind live (from the start, rewound, paused): the score would tell what is still to come
    val matchOn = remember(channel, guide, now / 60_000L) {
        if (!com.lumera.app.os.NeonOs.active) null
        else guide[channel.epgId]?.firstOrNull { it.isOn(now) }?.takeIf { OsTeams.teamsOf(it.title).size == 2 }
    }
    var hockey by remember { mutableStateOf<List<com.lumera.app.launcher.HockeyGame>>(emptyList()) }
    LaunchedEffect(matchOn?.title, matchOn?.start) {
        if (matchOn == null) return@LaunchedEffect
        while (true) {
            OsLiveScore.games(context)?.let { hockey = it }
            delay(OsLiveScore.everyMs)
        }
    }
    val liveHere = fromStart == 0L && !replaying && pausedSince == 0L && behindMs == 0L
    val scoreNow = remember(matchOn, hockey, now / 30_000L) {
        matchOn?.let { OsLiveScore.of(it.title, hockey, System.currentTimeMillis(), it.start, it.stop) }
    }
    val score = scoreNow?.takeIf { liveHere }
    val scoreSeen = androidx.compose.runtime.rememberUpdatedState(score)
    val plays = androidx.compose.runtime.rememberUpdatedState(pausedSince == 0L && !buffering && problem == null)
    // (the match on the picture, not the one the channel has come to: a replayed one gave its minutes to
    // whatever was on by then)
    val matchSeen = remember(channel, guide, now / 60_000L, behindMs / 60_000L, fromStart) {
        if (!com.lumera.app.os.NeonOs.box) null
        else (now - behindMs).let { at -> guide[channel.epgId]?.firstOrNull { it.isOn(at) } ?: OsMatchTickets.airing(channel.id, at) }?.takeIf { OsTeams.teamsOf(it.title).size == 2 }
    }
    val behindSeen = androidx.compose.runtime.rememberUpdatedState(behindMs)
    if (matchSeen != null) LaunchedEffect(matchSeen.title, matchSeen.start, channel.id) {
        val mine = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { OsMyTeam.mine(context) }
        if (!mine.plays(matchSeen.title)) return@LaunchedEffect
        val every = if (OsLiveScore.fake != null) 1_000L else 20_000L
        while (true) {
            delay(every)
            if (plays.value && lifecycleNow.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { OsMatchTickets.seen(context, profileId, matchSeen, channel, every, scoreSeen.value, System.currentTimeMillis() - behindSeen.value) }
        }
    }
    // (the score last seen, and of which match: another channel's match is no goal)
    var scoreWas by remember { mutableStateOf<Pair<String, OsLiveScore.Score>?>(null) }
    // (who scored the goal just seen: the banner's chip says it for 8 s)
    var goalBy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(goalBy) {
        if (goalBy == null) return@LaunchedEffect
        delay(8_000)
        goalBy = null
    }
    LaunchedEffect(stepGoal, stepMs != 0L) {
        if (stepGoal == null || stepMs != 0L) return@LaunchedEffect
        // (until it has fallen)
        delay(OsLiveScore.goalLeadMs + 10_000L)
        stepGoal = null
    }
    LaunchedEffect(score, matchOn?.title) {
        val title = matchOn?.title
        val was = scoreWas?.takeIf { it.first == title }?.second
        // (scores hidden: a goal says nothing either)
        if (title != null && score != null && !OsLiveScore.hidden) {
            OsLiveScore.goal(title, was, score)?.let {
                goalBy = OsLiveScore.scorer(it)
                // (the notice only while the banner can't say it, with the channel list open)
                if (listOpen || goalBy == null) toast = it
                // (the banner up with the new score by the match's name, as a score bug would)
                if (!listOpen) { banner = true; poke = System.currentTimeMillis() }
                android.util.Log.i("NeonLive", "score: $it on ${channel.name}")
            }
            if (was == null) android.util.Log.i("NeonLive", "score: $title ${score.words}${if (score.live) " live" else " final"}")
        }
        scoreWas = if (title != null && score != null) title to score else null
    }
    // Neon Tokyo OS: a channel's number typed on the remote's digits tunes it once the typing
    // stops ("2_" in the corner meanwhile); Last channel (or 0 alone) goes back to the one before
    var typed by remember { mutableStateOf("") }
    var shownIndex by remember { mutableIntStateOf(-1) }
    var lastIndex by remember { mutableIntStateOf(-1) }
    // Neon Tokyo OS: when the last channel step was, and whether the steps come so close that
    // the channels are only being gone past
    val zapAt = remember { longArrayOf(0L) }
    val zapQuick = remember { booleanArrayOf(false) }
    // (its numbers are its own: a channel's number, 0 for the last one)
    if (com.lumera.app.os.NeonOs.active) com.lumera.app.overlay.KeepDigits()

    fun tune(target: IptvChannel, asHls: Boolean = false) {
        catching = false
        pausedSince = 0L
        behindMs = 0L
        fromStart = 0L
        replaying = false
        stepMs = 0L
        stepGoal = null
        problem = null
        buffering = true
        val item = MediaItem.Builder().setUri(target.url).apply { if (asHls) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
        player.setMediaItem(item)
        player.prepare()
        player.play()
    }

    // OS: what is on [target] now, played from its start off the archive (the "N min behind
    // live" mark tells how far back; Right, or the programme's end, goes back to now)
    // ([at]: the start of a programme over already, from "Earlier on" in the guide's menu)
    fun playFromStart(target: IptvChannel, at: Long = 0L): Boolean {
        val t = System.currentTimeMillis()
        stepGoal = null
        // (a match off its ticket may be older than the guide reaches back)
        val kept = { OsMatchTickets.airing(target.id, at) }
        val on = if (at != 0L) (guide[target.epgId]?.firstOrNull { it.start == at } ?: kept())?.takeIf { Catchup.canReplay(target, it, t) }
            else guide[target.epgId]?.firstOrNull { it.isOn(t) }?.takeIf { Catchup.canStartOver(target, it, t) }
        if (on == null) return false
        val url = Catchup.url(target, on, t) ?: return false
        catching = false
        pausedSince = 0L
        problem = null
        buffering = true
        fromStart = on.start
        behindMs = t - on.start
        replaying = false
        askedAt[0] = t
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        player.play()
        // (the name and the time only, never the address: it holds the login)
        Log.i("NeonLive", "${if (at != 0L) "replay" else "start over"}: ${target.name} from ${hhmm(on.start)} (${behindMs / 60_000} min back)")
        return true
    }

    // OS instant replay: [by] further behind live (less, when negative), off [target]'s archive
    // from that moment on; at the live edge, live again. False when the archive doesn't reach
    fun stepBy(target: IptvChannel, by: Long): Boolean {
        val t = System.currentTimeMillis()
        val behind = behindMs + if (pausedSince != 0L) (t - pausedSince).coerceAtLeast(0L) else 0L
        val want = behind + by
        if (want < REPLAY_LIVE_EDGE_MS) {
            if (behind > 0L || fromStart != 0L) {
                Log.i("NeonLive", "replay: caught up, back to live ${target.name}")
                tune(target, triedHls[0])
            }
            return true
        }
        val at = t - want
        val template = target.catchup?.takeIf { it.isNotBlank() } ?: return false
        val on = (guide[target.epgId]?.firstOrNull { it.start <= at && at < it.stop } ?: OsMatchTickets.airing(target.id, at))?.takeIf { Catchup.canReplay(target, it, t) } ?: return false
        catching = false
        pausedSince = 0L
        problem = null
        buffering = true
        fromStart = on.start
        behindMs = want
        replaying = true
        askedAt[0] = t
        player.setMediaItem(MediaItem.fromUri(Catchup.fill(template, at, on.stop, t, target.catchupZone)))
        player.prepare()
        player.play()
        // (how far only, never the address: it holds the login)
        Log.i("NeonLive", "replay: ${target.name} ${want / 1000} s behind live")
        return true
    }

    // (catching up: the picture runs a quarter faster than the clock, so the way behind live
    // shrinks by a quarter of a second each second; at the live edge, live again)
    LaunchedEffect(catching) {
        if (!catching) {
            if (player.playbackParameters.speed != 1f) player.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
            return@LaunchedEffect
        }
        player.playbackParameters = androidx.media3.common.PlaybackParameters(CATCH_UP_SPEED)
        var last = System.currentTimeMillis()
        while (catching) {
            delay(1_000)
            val t = System.currentTimeMillis()
            if (pausedSince == 0L && !buffering) behindMs = (behindMs - ((t - last) * (CATCH_UP_SPEED - 1f)).toLong()).coerceAtLeast(0L)
            last = t
            if (behindMs < REPLAY_LIVE_EDGE_MS) {
                Log.i("NeonLive", "catch up: met live on ${channel.name}")
                tune(channel, triedHls[0])
                toast = "Live again"
            }
        }
    }

    // (OS: looking ahead, OK held opens Record or Remind for that programme, as the title page's
    // On TV button does: recording the next programme meant opening the guide, critic film round 49)
    var aheadMenu by remember { mutableStateOf<Programme?>(null) }
    // OS: the goals of the match on now that the box has seen, for OK held: joined late, one goes to them
    // (none while scores are hidden, nor on a channel that keeps no past)
    var goalsMenu by remember { mutableStateOf(false) }
    val goalsHere = remember(matchOn, channel, OsLiveScore.goals, OsLiveScore.hidden) {
        if (!com.lumera.app.os.NeonOs.active || channel.catchup.isNullOrBlank() || channel.archiveDays <= 0) emptyList()
        else matchOn?.let { OsLiveScore.marks(it.title, it.start, it.stop) }.orEmpty()
    }
    // The programme [ahead] steps along to, from the same "now" the banner shows
    fun aheadOf(steps: Int): Programme? =
        if (steps <= 0) null else guide[channel.epgId].orEmpty().filter { it.start > now }.sortedBy { it.start }.getOrNull(steps - 1)

    val handsBack = androidx.compose.runtime.rememberUpdatedState(handBack)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) { attempt[0] = 0; refusedOnce[0] = false; again.plays() }
                // The programme played from its start has caught up with its end: on live
                if (state == Player.STATE_ENDED && fromStart != 0L) {
                    channels.getOrNull(index)?.let {
                        val t = System.currentTimeMillis()
                        val at = t - behindMs
                        val on = guide[it.epgId]?.firstOrNull { p -> p.start == fromStart }
                        // (the archive gave less than the programme: on from where it stopped. Live instead,
                        // with its score, gave a match away. Not for one that ends as soon as it is asked)
                        val more = com.lumera.app.os.NeonOs.active && on != null && at < on.stop - 30_000L && behindMs > REPLAY_LIVE_EDGE_MS && t - askedAt[0] > 20_000L
                        if (more && stepBy(it, 0L)) Log.i("NeonLive", "start over: the archive stopped short, asked on from ${hhmm(at)}")
                        else {
                            Log.i("NeonLive", "start over: ended, back to live ${it.name}")
                            tune(it)
                        }
                    }
                } else if (state == Player.STATE_ENDED && com.lumera.app.os.NeonOs.active) ended++
            }

            // Neon Tokyo OS: paused by something else (another app took the sound, the headphones
            // went) is a pause like the remote's: it says so, and Play plays on. (The keys put
            // their own state right first, so this only hears what they didn't do.)
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!com.lumera.app.os.NeonOs.active) return
                val t = System.currentTimeMillis()
                if (!playWhenReady && pausedSince == 0L) {
                    pausedSince = t
                    Log.i("NeonLive", "paused by the box ($reason)")
                } else if (playWhenReady && pausedSince != 0L) {
                    // (a blink is no pause: the channel stays live)
                    if (t - pausedSince > 2_000L) behindMs += t - pausedSince
                    pausedSince = 0L
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val current = channels.getOrNull(index) ?: return
                when {
                    // The provider's archive would not play it: live again, and a word why
                    fromStart != 0L -> {
                        Log.i("NeonLive", "start over: refused (${error.errorCodeName}), back to live")
                        toast = if (replaying) "The channel\u2019s past can\u2019t be played from there" else "This programme can\u2019t be played from the start"
                        tune(current, triedHls[0])
                    }
                    // Fell behind what the live stream still has: jump back to the live edge
                    error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                        player.seekToDefaultPosition()
                        player.prepare()
                    }
                    // A playlist link with nothing in its name to say it is HLS
                    !triedHls[0] && generateSequence<Throwable>(error) { it.cause }.any { it is UnrecognizedInputFormatException } -> {
                        triedHls[0] = true
                        tune(current, asHls = true)
                    }
                    // The provider said no: asked once more a moment later, as a plan with one connection
                    // says no while the last channel (or the guide's preview) is still counted
                    refusal(error) != null && !refusedOnce[0] -> {
                        refusedOnce[0] = true
                        buffering = false
                        problem = PROVIDER_BUSY
                        banner = true
                    }
                    // ...and again: a channel not in the package, a login used up; retrying will not help
                    refusal(error) != null -> {
                        buffering = false
                        problem = "Your provider refused this channel (${refusal(error)})"
                        banner = true
                    }
                    attempt[0] < RETRIES -> {
                        attempt[0]++
                        problem = null
                        buffering = true
                        player.prepare()
                    }
                    else -> {
                        buffering = false
                        problem = "This channel is not playing right now"
                        banner = true
                    }
                }
            }
        }
        player.addListener(listener)
        // (one taken over from the guide's window whose stream ran out in the frames between)
        if (com.lumera.app.os.NeonOs.box && player.playbackState == Player.STATE_ENDED) ended++
        onDispose {
            player.removeListener(listener)
            val on = channels.getOrNull(index)
            val asItPlays = com.lumera.app.os.NeonOs.box && handsBack.value && on != null && problem == null &&
                fromStart == 0L && !replaying && !catching && pausedSince == 0L && behindMs == 0L && stepMs == 0L &&
                (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) && player.playWhenReady &&
                player.currentMediaItem?.localConfiguration?.uri?.toString() == on.url
            if (asItPlays) LiveHandOver.giveBack(on!!.url, player) else player.letGo()
            if (com.lumera.app.os.NeonOs.box && !asItPlays) android.util.Log.i(
                "NeonLive", "not handed back: asked ${handsBack.value}, state ${player.playbackState}, behind $behindMs/$stepMs, held ${pausedSince != 0L}, replay ${fromStart != 0L || replaying || catching}, problem ${problem != null}"
            )
        }
    }

    // Home pressed: the channel stops and gives its decoder back (it kept playing behind Neon
    // Home and Google's home, holding the TV's video decoder); back again, it tunes in live
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        var stoppedAt = 0L
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    stoppedAt = System.currentTimeMillis()
                    player.stop()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    if (com.lumera.app.os.NeonOs.active && fromStart != 0L) {
                        // Neon Tokyo OS: a programme played from its start goes on where it was
                        // left (a paused one stays paused), further behind live by the time away
                        if (pausedSince == 0L && stoppedAt != 0L) behindMs += (System.currentTimeMillis() - stoppedAt).coerceAtLeast(0L)
                        player.prepare()
                    } else {
                        // (live again: a pause from before the box slept is over)
                        pausedSince = 0L
                        behindMs = 0L
                        player.seekToDefaultPosition()
                        player.prepare()
                        player.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Neon Tokyo OS: the provider closed the line (it does after a long pause, or when it starts
    // over itself), which is no error to the player: the last picture stood for good, and nothing
    // but another channel helped (the speed critic, round 17)
    LaunchedEffect(ended) {
        if (ended == 0) return@LaunchedEffect
        val wait = again.waitMs()
        Log.i("NeonLive", "${channel.name}: the stream ended, asked for again in ${wait / 1000} s")
        buffering = true
        delay(wait)
        // (paused meanwhile: when it is played on)
        while (!player.playWhenReady) delay(500)
        // (another channel, or the box asleep, has moved it on already)
        if (player.playbackState == Player.STATE_ENDED) channels.getOrNull(index)?.let { tune(it, triedHls[0]) }
    }

    LaunchedEffect(index) {
        again.fresh()
        seenTo[0] = 0L
        ahead = 0
        val passing = zapQuick[0]
        zapQuick[0] = false
        if (passing) {
            // (going past: the banner at once, the stream once the channel rests; every channel
            // passed was asked for and dropped again, 8 a second, and a provider that allows one
            // stream at a time then refused the one stopped at: the speed critic, round 24)
            banner = true
            poke = System.currentTimeMillis()
            delay(ZAP_REST_MS)
        }
        if (shownIndex != -1 && shownIndex != index) lastIndex = shownIndex
        shownIndex = index
        attempt[0] = 0
        refusedOnce[0] = false
        triedHls[0] = false
        if (handed[0]) handed[0] = false else tune(channel)
        onChannel(channel)
        // The name only, never the stream address: the smoke test reads this to see a zap land
        Log.i("LiveTvPlayer", "tuned to ${channel.name}")
        banner = true
        poke = System.currentTimeMillis()
        if (replayAsked != 0L) {
            val at = replayAsked
            replayAsked = 0L
            startOverAsked = false
            // (from where a match was left: [stepBy] counts from live)
            val onFrom = replayTo != 0L && replayTo > at && stepBy(channel, System.currentTimeMillis() - replayTo)
            if (onFrom) Log.i("NeonLive", "replay: ${channel.name} on from ${hhmm(replayTo)}")
            else if (!playFromStart(channel, at)) toast = "This programme can\u2019t be played again"
        } else if (startOverAsked) {
            startOverAsked = false
            if (!playFromStart(channel)) toast = "This programme can\u2019t be played from the start"
        }
    }
    // A pause that outlasts a few seconds of the stream is retried quietly
    LaunchedEffect(index, problem) {
        if (problem == null) return@LaunchedEffect
        delay(if (problem == PROVIDER_BUSY) 4_000 else 8_000)
        // Never behind the home screen: that would take the TV's decoder back while away
        val inFront = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (inFront && problem != null && problem?.startsWith("Your provider refused") != true) { attempt[0] = 0; tune(channel, triedHls[0]) }
    }
    // (OS: nor does it go while the picture is still on its way: a screen with a line and no words)
    val unseen = com.lumera.app.os.NeonOs.active && buffering
    LaunchedEffect(banner, poke, aheadMenu, goalsMenu, unseen) {
        if (!banner || aheadMenu != null || goalsMenu || unseen) return@LaunchedEffect
        // (a little longer while looking ahead: a later programme's name, day, time and story
        // are read, not glanced at)
        delay(if (ahead > 0) BANNER_MS + 3_000L else BANNER_MS)
        if (problem == null) banner = false
    }
    // (the typed number tunes once the typing stops, or at once on OK, critic film round 8: OK
    // said "Start over" on the banner while a number waited)
    fun goTyped() {
        if (typed.isEmpty()) return
        val n = typed.toIntOrNull()
        val at = if (n == null) -1 else channels.indexOfFirst { it.number == n }
        Log.i("NeonLive", "digits: $typed -> ${channels.getOrNull(at)?.name ?: "none"}")
        if (at >= 0) {
            if (at != index) index = at else { banner = true; poke = System.currentTimeMillis() }
        } else toast = "No channel $typed"
        typed = ""
    }
    // (it waits for a next digit only where a longer number could still match: "4_" waited a
    // second and a half in a line-up of ten with no 40 to 49, critic film round 31)
    // (by the numbers themselves, once for each digit: a word was made of every channel's at every redraw)
    val typedWait = remember(typed, channels) {
        val n = typed.toIntOrNull()
        fun longer(c: Int): Boolean { var x = c / 10; while (x >= (n ?: 0).coerceAtLeast(1)) { if (x == n) return true; x /= 10 }; return false }
        if (n == null || typed.startsWith("0") || channels.any { longer(it.number) }) 1_500 else 800
    }
    LaunchedEffect(typed) {
        if (typed.isEmpty()) return@LaunchedEffect
        delay(typedWait.toLong())
        goTyped()
    }
    LaunchedEffect(toast) {
        if (toast == null) return@LaunchedEffect
        delay(2_000)
        toast = null
    }
    LaunchedEffect(Unit) {
        while (true) {
            // (to the minute's turn, so "min left" steps when the clock does)
            delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
            now = System.currentTimeMillis()
        }
    }

    fun zap(step: Int, repeat: Int) {
        if (channels.size < 2) return
        if (com.lumera.app.os.NeonOs.active) {
            val t = android.os.SystemClock.uptimeMillis()
            // (the channel keys held keep the arrows' pace: KeyPace knows only the arrows)
            if (repeat > 0 && t - zapAt[0] < ZAP_PACE_MS) return
            zapQuick[0] = repeat > 0 || t - zapAt[0] < ZAP_QUICK_MS
            zapAt[0] = t
        }
        index = (index + step + channels.size) % channels.size
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(focus)
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    if (e.type == KeyEventType.KeyUp && code == eatUp) {
                        eatUp = -1
                        return@onPreviewKeyEvent true
                    }
                    if (listOpen) {
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent true
                        val n = channels.size
                        when (code) {
                            AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_CHANNEL_UP -> listAt = (listAt - 1 + n) % n
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN, AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> listAt = (listAt + 1) % n
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                if (e.nativeKeyEvent.repeatCount == 0) {
                                    Log.i("NeonLive", "list: tune ${channels[listAt].name}")
                                    index = listAt
                                    listOpen = false
                                    banner = true
                                    poke = System.currentTimeMillis()
                                    eatUp = code
                                }
                            }
                            AndroidKeyEvent.KEYCODE_BACK, AndroidKeyEvent.KEYCODE_ESCAPE,
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                listOpen = false
                                eatUp = code
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    // A reminder up: OK tunes to its channel, Back puts it away
                    if (due != null && e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 &&
                        (code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER ||
                            code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER || code == AndroidKeyEvent.KEYCODE_BACK)) {
                        val at = channels.indexOfFirst { it.id == due.channelId }
                        if (code != AndroidKeyEvent.KEYCODE_BACK && at >= 0) {
                            Log.i("NeonLive", "reminder: tune ${channels[at].name}")
                            index = at
                            banner = true
                            poke = System.currentTimeMillis()
                        }
                        LiveReminders.dismiss(due)
                        eatUp = code
                        return@onPreviewKeyEvent true
                    }
                    // (the release of a play/pause the channel answered goes nowhere else either)
                    if (e.type == KeyEventType.KeyUp && com.lumera.app.os.NeonOs.active && (code == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                            code == AndroidKeyEvent.KEYCODE_MEDIA_PAUSE || code == AndroidKeyEvent.KEYCODE_MEDIA_PLAY)) return@onPreviewKeyEvent true
                    val replayKey = code == AndroidKeyEvent.KEYCODE_MEDIA_REWIND || code == AndroidKeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD ||
                        code == AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD || code == AndroidKeyEvent.KEYCODE_MEDIA_SKIP_FORWARD
                    // (instant replay: the steps pressed go off when the key is let go)
                    if (e.type == KeyEventType.KeyUp && com.lumera.app.os.NeonOs.active && replayKey) {
                        val by = stepMs
                        stepMs = 0L
                        if (by != 0L && !stepBy(channel, by)) toast = if (by > 0L) "That\u2019s as far back as the channel keeps" else "Right goes back to live"
                        banner = true
                        poke = System.currentTimeMillis()
                        return@onPreviewKeyEvent true
                    }
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // A number being typed: OK tunes it now
                    if (typed.isNotEmpty() && e.nativeKeyEvent.repeatCount == 0 && (code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                            code == AndroidKeyEvent.KEYCODE_ENTER || code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER)) {
                        Log.i("NeonLive", "digits: OK on $typed")
                        goTyped()
                        eatUp = code
                        return@onPreviewKeyEvent true
                    }
                    // Looking ahead on the banner: Right on along the programmes, Left back
                    if (com.lumera.app.os.NeonOs.active && banner && problem == null && fromStart == 0L && pausedSince == 0L && behindMs == 0L) {
                        if (code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT || (code == AndroidKeyEvent.KEYCODE_DPAD_LEFT && ahead > 0)) {
                            val step = if (code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                            val to = (ahead + step).coerceAtLeast(0)
                            if (to == 0 || aheadOf(to) != null) {
                                ahead = to
                                aheadOf(to)?.let { Log.i("NeonLive", "ahead $to: ${hhmm(it.start)} ${it.title}") }
                            }
                            poke = System.currentTimeMillis()
                            return@onPreviewKeyEvent true
                        }
                    }
                    if (code == AndroidKeyEvent.KEYCODE_DPAD_LEFT && com.lumera.app.os.NeonOs.active && channels.size > 1) {
                        Log.i("NeonLive", "list: open at ${channel.name}")
                        listAt = index
                        listOpen = true
                        banner = false
                        return@onPreviewKeyEvent true
                    }
                    val osLive = com.lumera.app.os.NeonOs.active
                    if (osLive && (code == AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == AndroidKeyEvent.KEYCODE_MEDIA_PAUSE ||
                            code == AndroidKeyEvent.KEYCODE_MEDIA_PLAY)) {
                        if (e.nativeKeyEvent.repeatCount == 0) {
                            val t = System.currentTimeMillis()
                            if (pausedSince == 0L && code != AndroidKeyEvent.KEYCODE_MEDIA_PLAY) {
                                pausedSince = t
                                player.pause()
                                Log.i("NeonLive", "pause ${channel.name}")
                            } else if (pausedSince != 0L && code != AndroidKeyEvent.KEYCODE_MEDIA_PAUSE) {
                                behindMs += t - pausedSince
                                pausedSince = 0L
                                player.play()
                                Log.i("NeonLive", "play on, ${behindMs / 1000} s behind live")
                            }
                            banner = true
                            poke = t
                        }
                        return@onPreviewKeyEvent true
                    }
                    // Instant replay: rewind 30 s back along the channel's past, fast-forward 30 s
                    // on, held on in steps (a step each third repeat, about four a second); live,
                    // fast-forward has nothing ahead of it
                    if (osLive && replayKey) {
                        // (the past, not what comes: the banner went on telling of the programme looked ahead to)
                        ahead = 0
                        val back = code == AndroidKeyEvent.KEYCODE_MEDIA_REWIND || code == AndroidKeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD
                        val behindNow = fromStart != 0L || behindMs > 0L || pausedSince != 0L
                        val r = e.nativeKeyEvent.repeatCount
                        when {
                            !back && !behindNow -> Unit
                            channel.catchup.isNullOrBlank() || channel.archiveDays <= 0 -> {
                                if (r == 0) toast = if (back) "This channel keeps no past to go back to" else "Right goes back to live"
                            }
                            r > 0 && android.os.SystemClock.uptimeMillis() < goalRest[0] -> Unit
                            r == 0 || r % 3 == 0 -> {
                                val t = System.currentTimeMillis()
                                val held = behindMs + if (pausedSince != 0L) (t - pausedSince).coerceAtLeast(0L) else 0L
                                val from = held + stepMs
                                if (r == 0 && stepMs == 0L) seenTo[0] = maxOf(seenTo[0], t - held)
                                val to = (from + if (back) REPLAY_STEP_MS else -REPLAY_STEP_MS).coerceAtLeast(0L)
                                val there = guide[channel.epgId]?.firstOrNull { t - from in it.start until it.stop }
                                val goal = there?.let { OsLiveScore.goalOnTheWay(OsLiveScore.marks(it.title, it.start, it.stop), from, to, t, seenTo[0]) }
                                stepGoal = goal?.first
                                if (goal != null) {
                                    goalRest[0] = android.os.SystemClock.uptimeMillis() + GOAL_REST_MS
                                    com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Edge)
                                    Log.i("NeonLive", "replay: stops before ${goal.first.by?.short ?: "a"}'s goal, ${goal.second / 1000} s behind live")
                                }
                                stepMs = (goal?.second ?: to) - held
                            }
                        }
                        banner = true
                        poke = System.currentTimeMillis()
                        return@onPreviewKeyEvent true
                    }
                    // Start over: the remote's previous key, or OK while the banner offers it,
                    // plays what is on from its start off the provider's archive
                    if (osLive && e.nativeKeyEvent.repeatCount == 0 && fromStart == 0L && code == AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS) {
                        if (!playFromStart(channel)) toast = "This programme can\u2019t be played from the start"
                        banner = true
                        poke = System.currentTimeMillis()
                        eatUp = code
                        return@onPreviewKeyEvent true
                    }
                    // Behind live (or paused), Right goes back to now
                    if (osLive && code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT && (behindMs > 0L || pausedSince != 0L)) {
                        Log.i("NeonLive", "back to live ${channel.name}")
                        tune(channel, triedHls[0])
                        banner = true
                        poke = System.currentTimeMillis()
                        return@onPreviewKeyEvent true
                    }
                    if (osLive && e.nativeKeyEvent.repeatCount == 0) {
                        val digit = when (code) {
                            in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> code - AndroidKeyEvent.KEYCODE_0
                            in AndroidKeyEvent.KEYCODE_NUMPAD_0..AndroidKeyEvent.KEYCODE_NUMPAD_9 -> code - AndroidKeyEvent.KEYCODE_NUMPAD_0
                            else -> -1
                        }
                        val back = code == AndroidKeyEvent.KEYCODE_LAST_CHANNEL || (digit == 0 && typed.isEmpty())
                        if (back) {
                            if (lastIndex in channels.indices && lastIndex != index) {
                                Log.i("NeonLive", "last channel: ${channels[lastIndex].name}")
                                index = lastIndex
                            } else toast = "No channel before this one yet"
                            return@onPreviewKeyEvent true
                        }
                        if (digit >= 0) {
                            typed = (typed + digit).takeLast(4)
                            return@onPreviewKeyEvent true
                        }
                    }
                    when (code) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> { zap(-1, e.nativeKeyEvent.repeatCount); true }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN, AndroidKeyEvent.KEYCODE_CHANNEL_UP -> { zap(1, e.nativeKeyEvent.repeatCount); true }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT, AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_INFO -> {
                            // (Info asks what is on: back from a programme looked ahead to)
                            if (code == AndroidKeyEvent.KEYCODE_INFO) ahead = 0
                            banner = true
                            poke = System.currentTimeMillis()
                            true
                        }
                        else -> false
                    }
                }
                .okPress(
                    onClick = {
                        // (OS: looking ahead, OK sets a reminder for that programme, or takes it off)
                        val later = if (banner && problem == null) aheadOf(ahead) else null
                        if (later != null) {
                            val on = LiveReminders.toggle(LiveReminders.Reminder(channel.id, channel.name, later.title, later.start))
                            toast = if (on) "Reminder set  ·  ${hhmm(later.start)} ${later.title}" else "Reminder cancelled"
                        // (OS: behind live off the archive, OK catches up at 1.25x, or back to
                        // the normal speed)
                        } else if (banner && problem == null && (catching || catchUpHere)) {
                            catching = !catching
                            Log.i("NeonLive", if (catching) "catch up: ${CATCH_UP_SPEED}x on ${channel.name}, ${behindMs / 1000} s behind live" else "catch up: normal speed")
                            toast = if (catching) "Catching up at 1.25\u00D7" else "Normal speed"
                        // (OS: with the banner up offering it, OK plays the programme from its start)
                        } else if (banner && problem == null && startOverHere) {
                            if (!playFromStart(channel)) toast = "This programme can\u2019t be played from the start"
                            banner = true
                        } else banner = !banner
                        poke = System.currentTimeMillis()
                    },
                    onHold = hold@{
                        val later = if (com.lumera.app.os.NeonOs.box && banner && problem == null) aheadOf(ahead) else null
                        if (later != null) {
                            Log.i("NeonLive", "ahead menu: ${later.title}")
                            aheadMenu = later
                            poke = System.currentTimeMillis()
                            return@hold
                        }
                        // (OS: a match with goals in it: the goals so far, its start, and now)
                        if (goalsHere.isNotEmpty()) {
                            val t = System.currentTimeMillis()
                            seenTo[0] = maxOf(seenTo[0], t - behindMs - if (pausedSince != 0L) (t - pausedSince).coerceAtLeast(0L) else 0L)
                            Log.i("NeonLive", "goals so far: ${goalsHere.size} on ${channel.name}")
                            goalsMenu = true
                            return@hold
                        }
                        val on = onToggleFavourite(channel)
                        toast = if (on) "★  Added to favourites" else "Removed from favourites"
                        banner = true
                        poke = System.currentTimeMillis()
                    }
                )
                .focusable()
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        keepScreenOn = true
                        this.player = player
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            val os = com.lumera.app.os.NeonOs.active
            // (the OS: a channel that comes at once shows no ring at all; its banner is there from the press)
            val waiting = buffering && problem == null
            if (if (os) com.lumera.app.os.rememberOsWait(waiting, after = 350L, least = 0L) else waiting) {
                // Neon Tokyo OS: the thin white ring of the film player, not the app's magenta one
                if (os) com.lumera.app.ui.details.OsTube(Modifier.align(Alignment.Center), length = 160.dp)
                else CircularProgressIndicator(
                    color = if (os) Color.White.copy(alpha = 0.85f) else NeonPalette.Magenta,
                    strokeWidth = if (os) 2.5.dp else 4.dp,
                    modifier = Modifier.align(Alignment.Center).size(if (os) 40.dp else 48.dp)
                )
            }

            // Paused, or playing on behind live: how far, and how back to now
            if (os && (pausedSince != 0L || behindMs > 0L || stepMs != 0L)) {
                var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(pausedSince) {
                    while (pausedSince != 0L) { tick = System.currentTimeMillis(); delay(1_000) }
                }
                // (the steps pressed and not yet let go count already, so a held rewind counts up)
                val behind = (behindMs + stepMs + if (pausedSince != 0L) (tick - pausedSince).coerceAtLeast(0L) else 0L).coerceAtLeast(0L)
                // (played on behind live with the banner up, the banner's bar says how far; the
                // pill stands back till it goes, critic film round 10; paused, it stays)
                androidx.compose.animation.AnimatedVisibility(
                    // (a reminder come due has that corner: the two lay over each other)
                    visible = (due == null || typed.isNotEmpty()) && (pausedSince != 0L || !banner || stepMs != 0L || stepGoal != null),
                    enter = fadeIn(androidx.compose.animation.core.tween(220, delayMillis = 300)),
                    exit = fadeOut(androidx.compose.animation.core.tween(150)),
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 56.dp)
                ) {
                    OsLiveBehind(paused = pausedSince != 0L, behindMs = behind, key = !banner, catching = catching, goal = stepGoal, match = matchOn?.title.orEmpty())
                }
            }
            if (os && typed.isNotEmpty()) {
                val dialled = remember(typed, channels) { typed.toIntOrNull()?.let { n -> channels.firstOrNull { it.number == n } } }
                val onAt = dialled?.let { c -> guide[c.epgId]?.firstOrNull { it.isOn(System.currentTimeMillis()) } }
                // (the channel already on: the banner under it says the rest, so the box only
                // says it is the one playing, critic film round 38: the two said the same twice)
                val here = dialled != null && dialled.id == channel.id
                OsLiveDigits(
                    typed, if (here) "Watching it now" else dialled?.name, Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 56.dp),
                    on = if (here) null else onAt?.let { "${it.title}  ·  ${leftOf(it.stop - now)}" },
                    waitMs = typedWait,
                    final = typedWait < 1_500
                )
            }
            if (due != null && typed.isEmpty()) OsLiveReminder(
                due, clock, canWatch = channels.any { it.id == due.channelId },
                Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 56.dp)
            )
            if (goalsMenu) {
                val t = remember { System.currentTimeMillis() }
                val shown = remember { goalsHere.filter { it.at <= seenTo[0] }.sortedByDescending { it.at }.take(5) }
                val match = matchOn?.title.orEmpty()
                fun goTo(at: Long, goal: OsLiveScore.Goal?) {
                    val now0 = System.currentTimeMillis()
                    val held = behindMs + if (pausedSince != 0L) (now0 - pausedSince).coerceAtLeast(0L) else 0L
                    if (stepBy(channel, now0 - at - held)) { stepGoal = goal; Log.i("NeonLive", "goals so far: on from ${hhmm(at)}") }
                    else toast = "This channel keeps no past to go back to"
                }
                ChoiceDialog(
                    title = match,
                    // (the box lists the goals it saw fall itself: "One goal so far" stood in a match at 3 – 1, critic film round 74)
                    subtitle = if (shown.isEmpty()) null else {
                        val all = score?.takeIf { it.live && behindMs <= 1_000L && !OsLiveScore.hidden }
                        val fell = all?.let { it.first + it.second } ?: shown.size
                        if (all != null && fell > shown.size) "${all.words}  \u00B7  ${if (shown.size == 1) "One goal" else "${shown.size} goals"} to see again, the ones before from the start"
                        else if (shown.size == 1) "One goal so far" else "The goals so far, the last one first"
                    },
                    logo = channel.logo,
                    logoName = channel.name,
                    choices = buildList<Pair<String, () -> Unit>> {
                        shown.forEach { g ->
                            add(((g.by?.let { "${OsLiveScore.spelt(it, match)}\u2019s goal" } ?: "A goal") + "  \u00B7  ${hhmm(g.at)}") to { goTo(g.at - OsLiveScore.goalLeadMs, g) })
                        }
                        if (startOverHere || fromStart != 0L) add("Play from the start" to { if (!playFromStart(channel)) toast = "This programme can\u2019t be played from the start" })
                        if (behindMs > 0L || pausedSince != 0L) add("Back to live" to { tune(channel, triedHls[0]) })
                        add((if (isFavourite(channel)) "Remove from favourites" else "Add to favourites") to {
                            toast = if (onToggleFavourite(channel)) "★  Added to favourites" else "Removed from favourites"
                        })
                    },
                    onDismiss = {
                        goalsMenu = false
                        banner = true
                        poke = System.currentTimeMillis()
                    }
                )
            }
            aheadMenu?.let { p ->
                val recSet = LiveRecordings.has(channel.id, p.start)
                val reminded = LiveReminders.has(channel.id, p.start)
                // (its airing said as the title page's menu says it, "Today 09:45 – 11:15 · Hockey
                // Live": without the day the two menus read as two forms, critic film round 50)
                val time = osAiringWhen(p.start, System.currentTimeMillis())
                val evening = java.util.Calendar.getInstance().apply { timeInMillis = p.start }.get(java.util.Calendar.HOUR_OF_DAY) >= 17
                val whenWords = if (time.firstOrNull()?.isDigit() == true) "${if (evening) "Tonight" else osTodayWord(p.start, now)} $time" else time
                ChoiceDialog(
                    title = p.title,
                    subtitle = "$whenWords \u2013 ${hhmm(p.stop)}  \u00B7  ${channel.name}" + (osStartsInHalf(p.start, now)?.let { "  \u00B7  $it" } ?: ""),
                    // (the channel's tile, its letters with no logo, as every Live TV menu's head has it:
                    // none here and in the other Record/Remind menu, critic film round 55)
                    logo = channel.logo,
                    logoName = channel.name,
                    choices = buildList<Pair<String, () -> Unit>> {
                        if (recSet) add("Cancel recording" to {
                            LiveRecordings.cancel(LiveRecordings.idOf(channel.id, p.start))
                            toast = "Recording cancelled"
                        }) else add("Record" to {
                            val ok = LiveRecordings.record(context, channel, p)
                            Log.i("NeonLive", "ahead menu: ${if (ok) "recording" else "could not record"} ${p.title}")
                            toast = if (ok) "Will record  \u00B7  ${hhmm(p.start)} ${p.title}" else "Couldn\u2019t set the recording"
                        })
                        // (and every airing, as the guide's menu offers it: Record, Record every,
                        // Remind me, one order in every menu, critic film round 50)
                        if (LiveRecordings.follows(channel.id, p.title)) add("Stop recording every \u201C${p.title}\u201D" to {
                            LiveRecordings.unfollow(channel.id, p.title)
                            toast = "No longer recording every \u201C${p.title}\u201D"
                        }) else add("Record every \u201C${p.title}\u201D" to {
                            LiveRecordings.follow(context, channel, p.title, guide[channel.epgId])
                            toast = "Will record every \u201C${p.title}\u201D"
                        })
                        add((if (reminded) "Cancel reminder" else "Remind me") to {
                            val on = LiveReminders.toggle(LiveReminders.Reminder(channel.id, channel.name, p.title, p.start))
                            toast = if (on) "Reminder set  \u00B7  ${hhmm(p.start)} ${p.title}" else "Reminder cancelled"
                        })
                    },
                    onDismiss = {
                        aheadMenu = null
                        banner = true
                        poke = System.currentTimeMillis()
                    }
                )
            }
            if (os) toast?.let { OsLiveToast(it, Modifier.align(Alignment.TopCenter).padding(top = com.lumera.app.os.OsNote.TOP.dp)) }
            else toast?.let {
                Text(
                    it,
                    color = NeonPalette.Text,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(NeonPalette.Night.copy(alpha = 0.85f))
                        .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }

            // (a goal: once round the screen's edge in the side's own colour)
            if (os) OsGoalRim(goalBy?.takeIf { by -> matchOn?.title?.let { goalLights(it, by) } != false })

            // (whose goal it was, while the light still runs and the match's lines have gone: a light
            // round the screen alone said nothing, critic film round 68)
            var goalLit by remember { mutableStateOf(false) }
            LaunchedEffect(goalBy) { goalLit = goalBy != null; if (goalLit) { delay(2_600); goalLit = false } }
            AnimatedVisibility(
                visible = os && goalLit && !banner && !listOpen && score != null && goalBy != null,
                // (once the banner's own has gone with it: two GOALs at once, critic film round 69)
                enter = fadeIn(androidx.compose.animation.core.tween(160, delayMillis = 300)),
                exit = fadeOut(androidx.compose.animation.core.tween(260)),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 44.dp)
            ) { score?.let { OsScoreChip(it, goalBy = goalBy) } }
            // (the banner up with another programme, looking ahead: the light went round and nothing said whose
            // goal it was, critic film round 74)
            AnimatedVisibility(
                visible = os && goalBy != null && score != null && !goalsMenu && ((banner && ahead > 0) || listOpen),
                enter = fadeIn(androidx.compose.animation.core.tween(160)), exit = fadeOut(androidx.compose.animation.core.tween(260)),
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 56.dp)
            ) {
                // (its words while it goes: the name is gone before it)
                val said = remember { goalBy to score }
                said.second?.let { OsScoreChip(it, goalBy = said.first) }
            }

            AnimatedVisibility(
                // (the goals so far lay over the match's own name and score)
                visible = banner && !goalsMenu,
                enter = fadeIn() + slideInVertically { it / 3 },
                exit = fadeOut() + slideOutVertically { it / 3 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                if (os) OsLiveBanner(
                    channel, guide[channel.epgId], now, isFavourite(channel), problem, index + 1, channels.size,
                    startOver = startOverHere, fromStart = fromStart, typed = typed,
                    catchUp = if (catching) 2 else if (catchUpHere) 1 else 0,
                    replay = replaying, replayable = !channel.catchup.isNullOrBlank() && channel.archiveDays > 0,
                    ahead = ahead, reminded = { p -> LiveReminders.has(channel.id, p.start) },
                    score = score,
                    scoreHeld = scoreNow != null && !liveHere,
                    goalBy = goalBy, before = stepGoal, goalsSeen = goalsHere.isNotEmpty(),
                    behindMs = if (fromStart != 0L) behindMs + (if (pausedSince != 0L) (System.currentTimeMillis() - pausedSince).coerceAtLeast(0L) else 0L) else 0L
                )
                else Banner(channel, guide[channel.epgId], now, isFavourite(channel), problem, index + 1, channels.size)
            }

            AnimatedVisibility(
                visible = os && listOpen,
                enter = fadeIn(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(220)) { -it / 12 },
                exit = fadeOut(androidx.compose.animation.core.tween(160)) + androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(180)) { -it / 12 }
            ) {
                OsChannelList(channels, listAt, index, guide, now, isFavourite)
            }
        }
    }

    LaunchedEffect(Unit) {
        delay(60)
        runCatching { focus.requestFocus() }
    }
}

@Composable
private fun Banner(
    channel: IptvChannel,
    programmes: List<Programme>?,
    now: Long,
    favourite: Boolean,
    problem: String?,
    position: Int,
    count: Int
) {
    val nowNext = remember(programmes, now) { programmes?.nowNext(now) }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, NeonPalette.Night.copy(alpha = 0.92f))))
            .padding(start = 64.dp, end = 64.dp, top = 80.dp, bottom = 44.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(width = 150.dp, height = 84.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, NeonPalette.Magenta.copy(alpha = 0.5f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (channel.logo.isNotBlank()) {
                    AsyncImage(channel.logo, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
                } else {
                    Text(channel.name.take(3).uppercase(), color = NeonPalette.Lilac, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${channel.number}", color = NeonPalette.Cyan, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(12.dp))
                    NeonText(channel.name, style = NeonType.headline(30.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (favourite) Text("  ★", color = NeonPalette.Sun, fontSize = 22.sp)
                }
                if (problem != null) {
                    Text(problem, color = Color(0xFFFF8FB8), fontSize = 16.sp)
                } else {
                    val on = nowNext?.now
                    if (on != null) {
                        Text(
                            "${hhmm(on.start)} – ${hhmm(on.stop)}   ${on.title}",
                            color = NeonPalette.Text, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Progress(on.progress(now), Modifier.width(520.dp).padding(vertical = 4.dp))
                        if (on.description.isNotBlank()) {
                            Text(on.description, color = NeonPalette.Lilac, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text(channel.group, color = NeonPalette.Lilac, fontSize = 16.sp)
                    }
                    nowNext?.next?.let { next ->
                        Text("NEXT ${hhmm(next.start)}  ${next.title}", color = NeonPalette.Cyan.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("$position / $count", color = NeonPalette.Lilac, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text("▲ ▼  change channel", color = NeonPalette.Lilac.copy(alpha = 0.7f), fontSize = 12.sp)
                Text("hold OK  favourite", color = NeonPalette.Lilac.copy(alpha = 0.7f), fontSize = 12.sp)
            }
        }
    }
}

/** Said while a refusal is asked about once more, 4 s later. */
private const val PROVIDER_BUSY = "Your provider is busy, trying once more"

/** The HTTP status when the provider refused the stream outright (4xx), else null. */
private fun refusal(error: PlaybackException): Int? =
    generateSequence<Throwable>(error) { it.cause }
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()
        ?.responseCode
        ?.takeIf { it in 400..499 }
