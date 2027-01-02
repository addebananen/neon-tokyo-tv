package com.lumera.app.youtube.ui

import com.lumera.app.os.wordPool
import com.lumera.app.ui.motion.osTrailingFade
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import com.lumera.app.os.osEn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.border
import com.lumera.app.youtube.YtCaption
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtChapter
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtSegment
import com.lumera.app.youtube.YtSettings
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** How long the controls stay up after the last button while the video plays (YouTube's TV app: a few seconds). */
private const val CONTROLS_HIDE_MS = 5_000L
/** Neon Tokyo OS: how long a video's name stays over it once its picture came. */
private const val OPENING_WORDS_MS = 2_800L
/** CI hook: the opening's words stay this long, for an emulator that takes seconds a shot. */
@Volatile internal var openingHoldForTest = 0L

/**
 * Neon Tokyo OS test hook (`--ei controls_hold <s>`, the CI only): the controls stay up this long
 * after a key instead. The CI's emulator takes up to nine seconds a key, so the controls went
 * between the presses of one step (run 407: the scrub, the settings and the browse steps).
 */
@Volatile internal var controlsHoldForTest = 0L
private fun controlsHideMs() = maxOf(CONTROLS_HIDE_MS, controlsHoldForTest)

/**
 * The player's side panels, as in YouTube's TV app: the gear opens [Settings], whose rows open
 * [Quality], [Speed] and [Captions]; the CC button opens [Captions] straight away.
 */
private enum class Menu { Settings, Quality, Speed, Captions, Audio, Stats, More, Playlists, Description, Chapters, Comments, Share }

/** The player's list sheets, 440 dp at the right, beside which a Short steps aside. */
private val SHORT_ASIDE_MENUS = setOf(Menu.Settings, Menu.Quality, Menu.Speed, Menu.Captions, Menu.Audio, Menu.More)

/** The More panel's switches (not lists): kept apart from the panels' own keys. */
private const val MORE_DISLIKE = 100
private const val MORE_WATCH_LATER = 101
private const val MORE_CHAT = 102
private const val MORE_CHAT_PLACE = 109
private const val MORE_NO_COMMENTS = 104
private const val MORE_NOT_INTERESTED = 106
private const val MORE_NOT_CHANNEL = 107
private const val MORE_FROM_FIRST = 110
/** Neon Tokyo OS: the page of the show the video is an episode of ([com.lumera.app.youtube.YtShows]). */
private const val MORE_SHOW = 120
private const val MORE_SHORTS_FLOW = 111
/** Neon Tokyo OS: the frame that stands on the screen, kept ([com.lumera.app.youtube.YtFrames]). */
private const val MORE_KEEP_FRAME = 112
/** Neon Tokyo OS: the settings' Autoplay switch (a key past the menus', as the More sheet's switches are). */
private const val SET_AUTOPLAY = 103
/** Neon Tokyo OS: the settings' sleep timer row, OK stepping through its times (function critic round 15). */
private const val SET_SLEEP = 105

/** Neon Tokyo OS: YouTube's "stats for nerds" over the video (the gear's settings turn it on). */
internal val statsForNerds = androidx.compose.runtime.mutableStateOf(false)

/**
 * Neon Tokyo OS test hooks (the CI): the deck put away so the stats show ("deck"), or a panel
 * opened as its button would ("more"). Run 375's key walk to More landed on Next instead.
 */
internal val playerHookForTest = androidx.compose.runtime.mutableStateOf<String?>(null)

/** How the player's position looks to the screen, read four times a second while controls show. */
private data class Clock(val pos: Long = 0, val dur: Long = 0, val buffered: Long = 0, val playing: Boolean = false, val buffering: Boolean = false, val behindLive: Long = 0)

/**
 * The video player: full-screen picture, and over it on any key a neon control deck: title, a
 * seek bar with chapters and SponsorBlock's segments drawn on it, buttons and what plays next.
 */
@OptIn(UnstableApi::class)
@Composable
fun YtPlayerScreen(
    onBack: () -> Unit,
    onListen: () -> Unit,
    onChannel: (String, String) -> Unit,
    homeRows: () -> List<com.lumera.app.youtube.YtRow> = { emptyList() },
    /** Neon Tokyo OS: the screen in front (false while it fades out under the next one) */
    active: Boolean = true,
    /** Neon Tokyo OS: a sheet of the app's own over the player holds the remote (a card's menu, the party) */
    covered: () -> Boolean = { false },
    /** Neon Tokyo OS: the page of all the episodes of what is playing asked for from More */
    onShow: () -> Unit = {},
    /** Neon Tokyo OS: the sign-in, asked for by a video that needs an account */
    onSignIn: () -> Unit = {}
) {
    com.lumera.app.ui.motion.FreeKeys()
    val context = LocalContext.current
    // Neon Tokyo OS: the subtitles' size, picked under Captions (kept for the next videos)
    var capScale by remember { androidx.compose.runtime.mutableFloatStateOf(if (com.lumera.app.os.NeonOs.active) YtSettings.get(context).captionScale else 1f) }
    /** Neon Tokyo OS: the captions' own sheet's height with its margin, in px (0: not laid out yet). */
    var captionSheetH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    /** Neon Tokyo OS: the captions' sheet's top in the window, in px (its visible plate, not its box). */
    var captionSheetTop by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val capApplied = remember { floatArrayOf(0f) }
    /** Neon Tokyo OS: when the captions' size was last stepped (a sample line shows it if no words are on screen). */
    var capSteppedAt by remember { mutableLongStateOf(0L) }
    val player = remember { YtPlayback.player(context) }
    val now by YtPlayback.state.collectAsState()
    // (the Share panel's switch, kept per video while the panel comes and goes)
    val shareHold = remember(now.video?.id) { ShareHold() }
    // Neon Tokyo OS: the next video's pictures fetched ahead, so the up-next card shows its still
    // at once (run 395's card stood black on the emulator's slow line)
    val nextUp = now.upNext.firstOrNull()
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(nextUp?.id) {
        val v = nextUp ?: return@LaunchedEffect
        // (a Short can be left at once, and its still is what the band brings in; the one after it too)
        if (now.shorts) {
            delay(250)
            now.upNext.take(3).mapNotNull { it.thumb?.takeIf { t -> t.isNotBlank() } }.forEach { url ->
                coil.Coil.imageLoader(context.applicationContext).enqueue(coil.request.ImageRequest.Builder(context.applicationContext).data(url).build())
            }
            return@LaunchedEffect
        }
        delay(1_500)
        val loader = coil.Coil.imageLoader(context.applicationContext)
        listOfNotNull(v.wideThumb, v.thumb, "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg").filter { it.isNotBlank() }.distinct().take(3).forEach { url ->
            loader.enqueue(coil.request.ImageRequest.Builder(context).data(url).build())
        }
    }

    // (Neon Tokyo OS: a Short opens with its own words beside it rather than the controls over it)
    // (and a video just picked opens as itself, its name over it for a moment, not under a panel of
    // buttons; one that plays already, back from the corner or from its song, opens with its deck:
    // gap critic, 25 Dec)
    var controls by remember { mutableStateOf(!(com.lumera.app.os.NeonOs.active && (YtPlayback.state.value.shorts || YtPlayback.state.value.loading))) }
    var upNext by remember { mutableStateOf(false) }
    // Neon Tokyo OS: more videos to browse while this one plays on in a frame ([WatchMore])
    val os = com.lumera.app.os.NeonOs.active
    var browse by remember { mutableStateOf(false) }
    // Neon Tokyo OS: a run of Shorts starts on the Short itself, never under rows left open
    LaunchedEffect(now.shorts) {
        if (now.shorts && browse) { browse = false; android.util.Log.i("YtPlayer", "browse: closed for Shorts") }
        // (and with the deck away: the Short's own words stand beside it; run 326 opened a run of
        // Shorts from a video with its deck up, over the Short)
        if (com.lumera.app.os.NeonOs.active && now.shorts) controls = false
    }
    var browseDeep by remember { mutableStateOf(false) }
    val browseIn = remember { androidx.compose.animation.core.Animatable(0f) }
    val deepIn = remember { androidx.compose.animation.core.Animatable(0f) }
    val browseShown by remember { derivedStateOf { browse || browseIn.value > 0f } }
    // Neon Tokyo OS: a video opening: its still until its own first frame, its name and channel over
    // it until a moment after ([OpeningStill], [PlayerHead])
    val firstFrame by YtPlayback.firstFrame.collectAsState()
    val switching by YtPlayback.switching.collectAsState()
    val framed = !os || !now.showVideo || firstFrame == now.video?.id && switching != now.video?.id
    var opening by remember { mutableStateOf(os && !controls && !now.shorts) }
    LaunchedEffect(now.video?.id, now.loading) { if (os && now.loading && !now.shorts && !controls && !browse) opening = true }
    // The panel open over the video, and whether it was reached through the gear's settings
    // (Back then steps up to them) or straight from a button (Back goes to the controls)
    var menu by remember { mutableStateOf<Menu?>(null) }
    /** "Intro skipped" stands at the foot. */
    // (Neon Tokyo OS: a page saying the video can't play closes what was open over the video: run
    // 548's captions panel stood through it, looks critic round 12)
    val problemNow = now.problem != null
    if (os) LaunchedEffect(problemNow) { if (problemNow && menu != null) { android.util.Log.i("YtPlayer", "problem page: the open panel closes"); menu = null } }
    var viaSettings by remember { mutableStateOf(false) }
    // Neon Tokyo OS: the panel a sub-panel came from (the gear's settings or the More panel)
    var parentMenu by remember { mutableStateOf(Menu.Settings) }
    val moreButton = remember { FocusRequester() }
    // The settings row the last sub-panel came from, so Back lands on it again
    var settingsRow by remember { mutableStateOf(Menu.Quality) }
    var autoplayOn by remember { mutableStateOf(YtSettings.get(context).autoplay) }
    // Every key press: read only by the auto-hide below, never by the screen, so pressing keys
    // does not recompose the whole player
    val poke = remember { mutableLongStateOf(System.currentTimeMillis()) }
    var clock by remember { mutableStateOf(Clock()) }
    // The clock changes four times a second; the screen itself only cares when these flip
    val playing by remember { derivedStateOf { clock.playing } }
    val buffering by remember { derivedStateOf { clock.buffering } }
    val startBuffering by remember { derivedStateOf { clock.buffering && clock.pos < 1000 } }
    var seekBubble by remember { mutableStateOf<Long?>(null) }
    var seekAt by remember { mutableLongStateOf(0L) }
    val root = remember { FocusRequester() }
    /** The focus is on the picture itself, on no button over it. */
    val atRoot = remember { booleanArrayOf(false) }
    // Neon Tokyo OS: a Short's own few buttons beside it (Like, Dislike, Comments, Channel), shown
    // by a key in place of the long video's deck; they go on the next Short and after a quiet while
    var shortsActs by remember { mutableStateOf(false) }
    val shortsFirst = remember { FocusRequester() }
    LaunchedEffect(now.video?.id, now.shorts) { if (shortsActs) { shortsActs = false; runCatching { root.requestFocus() } } }
    LaunchedEffect(shortsActs) {
        if (shortsActs) {
            delay(60); runCatching { shortsFirst.requestFocus() }
            androidx.compose.runtime.snapshotFlow { poke.longValue }.collectLatest {
                delay(controlsHideMs() * 2)
                if (menu == null) { shortsActs = false; runCatching { root.requestFocus() } }
            }
        }
    }
    // (Shorts going on by themselves wait while one's own buttons or a sheet are in use)
    val shortsBusy = shortsActs || menu != null
    androidx.compose.runtime.SideEffect { YtPlayback.shortsHeld = shortsBusy }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { YtPlayback.shortsHeld = false } }
    val playButton = remember { FocusRequester() }
    // Neon Tokyo OS: "Skip intro" while an offered SponsorBlock segment plays; the deck opens on it
    val skipChip = remember { FocusRequester() }
    val bar = remember { FocusRequester() }
    val ccButton = remember { FocusRequester() }
    val gearButton = remember { FocusRequester() }
    // Where focus lands when the controls come up: the bar after a seek, the button whose panel
    // just closed, else the play button
    val toBar = remember { booleanArrayOf(false) }
    // (Neon Tokyo OS: what the end card's chip in focus does, for the remote's Play: function critic round 36)
    val endCardLit = remember(now.video?.id) { arrayOfNulls<(() -> Unit)>(1) }
    // (whether the end page's cards have the focus: Up then goes back to its buttons)
    val endInRow = remember { BooleanArray(1) }
    val returnTo = remember { arrayOfNulls<FocusRequester>(1) }
    var deckFocus by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    // While Left/Right are pressed the place moves here first and the player seeks once they
    // rest, as on an Apple TV: twenty seeks a second each flushed the decoder and asked YouTube
    // for a new piece, which stalled the picture and the remote alike
    val seekScope = androidx.compose.runtime.rememberCoroutineScope()
    val pendingSeek = remember { longArrayOf(-1L) }
    val seekCommit = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }

    fun readClock() {
        clock = Clock(
            (if (pendingSeek[0] >= 0) pendingSeek[0] else player.currentPosition).coerceAtLeast(0),
            player.duration.takeIf { it > 0 } ?: now.video?.durationMs ?: 0,
            player.bufferedPosition,
            // (Neon Tokyo OS: a video loading on its way to play counts as playing: Pause on the deck,
            // the ring round it; looks critic round 7 read Play over a loading video as paused)
            // (and one whose streams are still being fetched)
            // (and none on its way down to a pause: the button turned once the sound had fallen; critic round 72)
            if (os && YtPlayback.pausing.value) false else player.isPlaying || (os && player.playWhenReady && (player.playbackState == Player.STATE_BUFFERING || (player.playbackState == Player.STATE_IDLE && now.loading && now.problem == null))),
            player.playbackState == Player.STATE_BUFFERING,
            // (Neon Tokyo OS: how far behind a live video's edge it plays, 0 at the edge or not live)
            if (player.isCurrentMediaItemLive) player.currentLiveOffset.takeIf { it != androidx.media3.common.C.TIME_UNSET }?.coerceAtLeast(0) ?: 0 else 0
        )
    }

    // Neon Tokyo OS: the opening's words go a moment after the picture came, and at once for the
    // deck (which brings the same words with it), a panel, the rows or a page saying it can't play
    if (os) {
        val overOpening = controls || browse || menu != null || upNext || now.problem != null || now.shorts || now.countdown != null || now.endedAlone
        // (the first frame is the beginning, not the second of film that is to lie ready behind it; critic round 77)
        val began = if (now.showVideo) framed else !now.loading
        LaunchedEffect(opening, overOpening, began) {
            if (!opening) return@LaunchedEffect
            if (overOpening) { opening = false; return@LaunchedEffect }
            if (began) {
                android.util.Log.i("YtPlayer", "opening: ${now.video?.id} with its name over it")
                delay(maxOf(OPENING_WORDS_MS, openingHoldForTest))
                opening = false
                // (paused as it opened, Home pressed meanwhile: the deck says so, never a still picture alone)
                if (!player.playWhenReady && now.problem == null) controls = true
            }
        }
    }

    // The clock only ticks while something on screen shows it
    LaunchedEffect(controls, upNext, seekBubble != null, opening) {
        readClock()
        while (controls || upNext || seekBubble != null || opening) { delay(250); readClock() }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { readClock() }
            override fun onPlaybackStateChanged(playbackState: Int) { readClock() }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    if (os) LaunchedEffect(player) { YtPlayback.pausing.collect { readClock() } }
    // Controls fade away a few quiet seconds after the last button while playing; paused, or with
    // a panel open, they stay until Back or a choice
    // (Neon Tokyo OS: buffering counts as playing, so a stream that rebuffers doesn't hold the
    // deck up for good: run 375's subtitles shot still had it after seven seconds)
    val goingOn by remember { derivedStateOf { clock.playing || (os && clock.buffering) } }
    // (and over the end card, so the card comes back after Up showed the bar: function critic round 31)
    val overEndCard = os && now.endedAlone && now.countdown == null
    LaunchedEffect(controls, goingOn, upNext, menu, overEndCard) {
        if (controls && (goingOn || overEndCard) && !upNext && menu == null) {
            androidx.compose.runtime.snapshotFlow { poke.longValue }.collectLatest {
                delay(controlsHideMs()); controls = false; runCatching { root.requestFocus() }
            }
        }
    }
    LaunchedEffect(seekAt) { if (seekAt > 0) { delay(1100); seekBubble = null } }
    // Neon Tokyo OS: the end's countdown takes the deck's place (run 326: its card lay over the
    // deck's buttons, both lit); Back from it brings the deck back
    // (a count over a video still playing its last seconds takes nothing: the remote stays the
    // player's, any key shows the deck as always, Back alone puts the count away)
    LaunchedEffect(now.countdown != null) { if (os && now.countdown != null && now.countdown?.early != true && !browse) { controls = false; upNext = false } }
    // (and the end card the same: with the deck up as the video ended, after a seek near its end,
    // the card never came, the deck hiding only while a video plays; function critic round 30)
    LaunchedEffect(now.endedAlone) { if (os && now.endedAlone && !browse && menu == null) { controls = false; upNext = false } }
    LaunchedEffect(Unit) { runCatching { root.requestFocus() } }
    // Neon Tokyo OS: the player keeps the remote while it is the screen in front. Runs 422 and 435
    // lost it for two minutes: the video played on, every arrow and OK went to the hidden feed
    // under it (which swallows them) and only Back still worked. Whatever took the focus, it
    // comes back here within half a second (never from a sheet of the app's own over it)
    val holdsFocus = remember { booleanArrayOf(false) }
    if (os) LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        delay(800)
        while (true) {
            com.lumera.app.youtube.delayInFront(500)
            if (!holdsFocus[0] && !covered()) {
                val took = runCatching { root.requestFocus() }.isSuccess
                android.util.Log.w("YtPlayer", "focus: the player had lost the remote, taken back (${if (took) "done" else "refused"})")
                delay(1_500)
            }
        }
    }
    LaunchedEffect(browse) {
        if (!browse) browseDeep = false
        // (the screen holds the keys while the deck's buttons go and the rows' cards come, and
        // again when a card that had them goes)
        if (os) runCatching { root.requestFocus() }
        val to = if (browse) 1f else 0f
        if (com.lumera.app.os.OsAccess.still) browseIn.snapTo(to)
        else browseIn.animateTo(to, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 260f))
    }
    LaunchedEffect(browseDeep) {
        val to = if (browseDeep) 1f else 0f
        if (com.lumera.app.os.OsAccess.still) deepIn.snapTo(to)
        else deepIn.animateTo(to, androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 300f))
    }
    // (the button that is to have the focus wears its white from the deck's first frame; critic round 76)
    val leadTo = remember(controls) { if (os && controls) returnTo[0] ?: if (toBar[0]) bar else if (YtPlayback.state.value.asking != null) null else playButton else null }
    LaunchedEffect(controls) {
        // tried again until it lands: a sheet closing or the deck sliding in can swallow the first ask
        if (controls) {
            val target = returnTo[0] ?: if (toBar[0]) bar else if (os && YtPlayback.state.value.asking != null) skipChip else playButton
            // (in the first frame the deck stands: its white came last; looks critic round 74)
            if (os) com.lumera.app.os.OsFocus.whenThere(target, 12)
            repeat(15) {
                delay(40)
                if (deckFocus) return@repeat
                runCatching { target.requestFocus() }
            }
        }
        toBar[0] = false
        returnTo[0] = null
    }
    // (the deck up and the focus on none of it: put away and called up within one frame the asking above never
    // began again, and the arrows wound a line that was not lit; seen in run 1163)
    if (os) LaunchedEffect(controls, deckFocus, menu, upNext, browse, now.problem) {
        if (!controls || deckFocus || menu != null || upNext || browse || now.problem != null) return@LaunchedEffect
        delay(900)
        repeat(4) {
            if (covered()) return@LaunchedEffect
            val onLine = seekBubble != null
            runCatching { (if (onLine) bar else playButton).requestFocus() }
            android.util.Log.i("YtPlayer", "focus: the deck stood without it, given to ${if (onLine) "the line" else "Play"}")
            delay(700)
        }
    }

    // (Neon Tokyo OS: a panel opened with OK held down: that press's repeats and its lift are not for its rows)
    val okHeld = remember { booleanArrayOf(false) }
    // (Neon Tokyo OS: the frame that stands there, kept: OK held on Play; critic round 79)
    val keeper = remember { FrameKeeper() }
    val keeping = androidx.compose.runtime.rememberCoroutineScope()
    val keepFrame: () -> Unit = {
        val s = YtPlayback.state.value
        s.video?.let { v -> keeping.launch { keeper.press(v, s.title, s.channel, player.currentPosition) } }
    }
    // (the remote's own subtitle key does as the deck's button: a press turns them on or off, held
    // it opens the list; function critic round 46)
    val ccDown = remember { booleanArrayOf(false) }
    fun openMenu(m: Menu, fromSettings: Boolean = false) {
        if (m == Menu.Settings || m == Menu.More) { viaSettings = false; parentMenu = m }
        if (fromSettings) { viaSettings = true; settingsRow = m }
        menu = m
        controls = false
    }
    /** Closes every panel and brings the controls back, focus on the button that opened them. */
    fun closeMenu() {
        returnTo[0] = if (menu == Menu.Captions && !viaSettings) ccButton else if (menu == Menu.More || (viaSettings && parentMenu == Menu.More)) moreButton else gearButton
        menu = null
        viaSettings = false
        // Neon Tokyo OS: on a Short, its own buttons come back, never the long video's deck
        // (critic round 4: Back from a Short's comments laid the deck over it, the focus on the gear)
        if (os && now.shorts) shortsActs = true else controls = true
    }
    LaunchedEffect(playerHookForTest.value) {
        val hook = playerHookForTest.value ?: return@LaunchedEffect
        playerHookForTest.value = null
        when (hook) {
            "deck" -> if (menu == null) { controls = false; runCatching { root.requestFocus() } }
            "more" -> openMenu(Menu.More)
            // (Share as from More's row: Back goes to More)
            "share" -> { openMenu(Menu.More); openMenu(Menu.Share, fromSettings = true) }
        }
        android.util.Log.i("YtPlayer", "test hook: $hook")
    }

    fun seekBy(delta: Long) {
        // (nothing to seek in while it opens: the place read was the last video's, and the seek could
        // land on this one's start point)
        if (os && YtPlayback.state.value.loading) return
        val dur = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val from = if (pendingSeek[0] >= 0) pendingSeek[0] else player.currentPosition
        val target = (from + delta).coerceIn(0, dur)
        pendingSeek[0] = target
        seekCommit[0]?.cancel()
        seekCommit[0] = seekScope.launch {
            delay(320)
            player.seekTo(pendingSeek[0])
            pendingSeek[0] = -1L
        }
        seekBubble = (seekBubble ?: 0) + delta
        seekAt = System.currentTimeMillis()
        readClock()
    }

    Box(
        Modifier
            .fillMaxSize()
            // (under the card's picture on its way: in over the last third of it, never a black page around it)
            .then(if (os) Modifier.graphicsLayer { alpha = if (YtFlight.flight == null) 1f else ((YtFlight.at.floatValue - 0.65f) / 0.35f).coerceIn(0f, 1f) } else Modifier)
            .background(Color.Black)
            .focusRequester(root)
            .onFocusChanged { holdsFocus[0] = it.hasFocus }
            .onPreviewKeyEvent { e ->
                poke.longValue = System.currentTimeMillis()
                if (okHeld[0] && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                    if (e.type == KeyEventType.KeyUp) { okHeld[0] = false; return@onPreviewKeyEvent true }
                    if (e.nativeKeyEvent.repeatCount > 0) return@onPreviewKeyEvent true
                    okHeld[0] = false
                }
                if (os && e.type == KeyEventType.KeyUp && e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_CAPTIONS) {
                    if (ccDown[0]) {
                        ccDown[0] = false
                        if (menu == Menu.Captions) closeMenu()
                        else if (menu == null && now.problem == null && now.captions.isNotEmpty()) { if (!YtPlayback.toggleCaptions(context)) openMenu(Menu.Captions) }
                        else if (!upNext && menu == null && !browse && !controls) { toBar[0] = false; controls = true }
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val repeat = e.nativeKeyEvent.repeatCount
                // Any button first shows how far the video has come (the bar and the controls);
                // Down from the controls opens Härnäst, and Up from Härnäst comes back to them.
                // (Home is never ours: it always goes to the home screen.)
                // Neon Tokyo OS: a video that ended counts down to the next: Back stays on it, the
                // card's own buttons take the rest
                // (while more videos are browsed the countdown is out of sight: Back puts the rows
                // away first and the countdown shows alone, as when a video ends with nothing over
                // it; it used to cancel the unseen countdown and lay the deck over the rows)
                val early = now.countdown?.early == true
                if (now.countdown != null && !early && browse && (e.key == Key.Back || e.key == Key.Escape)) {
                    if (repeat == 0) { browse = false; controls = false; android.util.Log.i("YtPlayer", "browse: back to the video (it ended)") }
                    return@onPreviewKeyEvent true
                }
                if (now.countdown != null && !browse && (e.key == Key.Back || e.key == Key.Escape) && (!early || (!controls && !upNext && menu == null))) {
                    // (Neon Tokyo OS: over an ended video the end card takes the countdown's place, so
                    // the deck isn't laid over it)
                    if (repeat == 0) { YtPlayback.cancelCountdown(); if (!early && !os) controls = true }
                    return@onPreviewKeyEvent true
                }
                if (now.countdown != null && !early && !browse) {
                    // (the remote's Play presses the end page's button in focus while it counts too)
                    if (os && (e.key == Key.MediaPlay || e.key == Key.MediaPlayPause)) endCardLit[0]?.let { lit ->
                        if (repeat == 0) { android.util.Log.i("NeonYouTube", "end card: Play pressed the chip in focus"); lit() }
                        return@onPreviewKeyEvent true
                    }
                    // (Up stops the count and shows the bar, as it does when nothing counts: function critic round 44)
                    if (os && e.key == Key.DirectionUp && !endInRow[0]) {
                        if (repeat == 0) { YtPlayback.cancelCountdown(); toBar[0] = true; controls = true }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                // Neon Tokyo OS: the end card's own buttons take the keys, as the countdown card's do;
                // Back puts it away and leaves as Back does (the first key showed the deck and hid the
                // card, so it could never be pressed: both critics, round 29)
                if (os && now.endedAlone && now.countdown == null && now.problem == null && !browse && !controls && !upNext && menu == null) {
                    // (any key on the card: a next video found late then waits on it, not counted down
                    // under a key meant for Play again; function critic round 33)
                    YtPlayback.touchEndCard()
                    when (e.key) {
                        Key.Back, Key.Escape -> YtPlayback.endCardAway()
                        // (the remote's Play plays it again, as the card's first button does: function
                        // critic round 30 found two presses changing nothing at the end)
                        // (a stream that ended can't play again: Play goes on to what is next, when
                        // something is; function critic round 31)
                        Key.MediaPlayPause, Key.MediaPlay -> {
                            // (and with nothing next, its replay from the start when YouTube sends one, else
                            // more videos: Play did nothing there; function critic round 32)
                            // (a stream: its replay first, then what is next: function critic round 33)
                            // (the chip in focus first, as OK would press it: Play on "Play now" played
                            // the video again; function critic round 36)
                            val lit = endCardLit[0]
                            if (repeat == 0 && lit != null) { android.util.Log.i("NeonYouTube", "end card: Play pressed the chip in focus"); lit() }
                            else if (repeat == 0) {
                                if (now.video?.isLive != true) YtPlayback.playAgain()
                                // (what is next first, then the replay: the card's own first, lit chip,
                                // Play now, since round 34; function critic round 35)
                                else if (now.upNext.isNotEmpty()) YtPlayback.playEndNext(context)
                                else if (YtPlayback.liveReplay == now.video?.id) YtPlayback.watchReplay(context)
                                else { browse = true; controls = false }
                            }
                            return@onPreviewKeyEvent true
                        }
                        // (Up shows the bar, the card kept, to seek back into the video; it comes again
                        // when the bar goes: function critic round 30 found no way back into the video)
                        // (from the cards under it Up goes back to the page's buttons first)
                        Key.DirectionUp -> if (endInRow[0]) return@onPreviewKeyEvent false else { if (repeat == 0) { toBar[0] = true; controls = true }; return@onPreviewKeyEvent true }
                        else -> return@onPreviewKeyEvent false
                    }
                }
                val sheet = upNext || menu != null || browse
                val canShow = now.problem == null
                fun show(onBar: Boolean = false) { if (!controls) { toBar[0] = onBar; controls = true } }
                // Neon Tokyo OS: a Short never gets the long video's deck: a key shows its own few
                // buttons beside it, Up and Down still go to the Short before or after (critic
                // round 4: OK laid the 20-second clip under Previous/Next, 4K and Up next)
                // (the Short is still on its way: nothing to stop, wind or like; Back leaves)
                if (os && now.shorts && now.video == null && e.key != Key.Back && e.key != Key.Escape) return@onPreviewKeyEvent canShow
                if (os && now.shorts && canShow && !sheet && !controls) {
                    val k = e.key
                    val media = k == Key.MediaPlayPause || k == Key.MediaPlay || k == Key.MediaPause || k == Key.MediaNext ||
                        k == Key.MediaPrevious || k == Key.MediaFastForward || k == Key.MediaRewind
                    val back = k == Key.Back || k == Key.Escape
                    when {
                        // (media keys act at once, with no deck: play/pause, the Short before or
                        // after, and ten seconds either way)
                        media -> {
                            if (repeat == 0) when (k) {
                                Key.MediaNext -> YtPlayback.nextShort(context)
                                Key.MediaPrevious -> YtPlayback.previousShort(context)
                                Key.MediaFastForward -> seekBy(10_000)
                                Key.MediaRewind -> seekBy(-10_000)
                                // (a remote's own Play plays and its Pause pauses; only Play/Pause
                                // toggles: function critic round 34)
                                Key.MediaPlay -> YtPlayback.resume()
                                Key.MediaPause -> YtPlayback.hold()
                                // (through the player's own toggle, which tries a failed Short again:
                                // flipping playWhenReady left it on its problem; function critic round 36)
                                else -> { if (os) YtPlayback.togglePause(byHand = true) else player.playWhenReady = !player.playWhenReady }
                            }
                            return@onPreviewKeyEvent true
                        }
                        k == Key.DirectionUp || k == Key.DirectionDown -> if (shortsActs) { shortsActs = false; runCatching { root.requestFocus() } }
                        back && shortsActs -> { if (repeat == 0) { shortsActs = false; runCatching { root.requestFocus() } }; return@onPreviewKeyEvent true }
                        back -> Unit
                        // (the buttons take OK, Left and Right themselves)
                        shortsActs -> return@onPreviewKeyEvent false
                        else -> {
                            if (repeat == 0) { shortsActs = true; android.util.Log.i("YtPlayer", "shorts: own buttons shown") }
                            return@onPreviewKeyEvent true
                        }
                    }
                }
                // (a Play or Next held counts once: each repeat played and paused, or ran through the queue)
                if (repeat > 0 && (e.key == Key.MediaPlayPause || e.key == Key.MediaPlay || e.key == Key.MediaPause ||
                        e.key == Key.MediaNext || e.key == Key.MediaPrevious)) return@onPreviewKeyEvent true
                when (e.key) {
                    // (Neon Tokyo OS: at the video's end, Play plays it again: flipping playWhenReady
                    // there does nothing; function critic round 30)
                    Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                        // (a stream stopped by its end counts as ended too: Play did nothing there;
                        // function critic round 33)
                        if (os && YtPlayback.hasEnded() && e.key != Key.MediaPause) {
                            if (!YtPlayback.playAtEnd(context) && now.video?.isLive == true) { browse = true; controls = false }
                        }
                        // (a remote's own Play plays and its Pause pauses, as HDMI-CEC remotes send
                        // them apart; only Play/Pause toggles: function critic round 34)
                        else if (os && e.key == Key.MediaPlay) YtPlayback.resume()
                        else if (os && e.key == Key.MediaPause) YtPlayback.hold()
                        // (Play/Pause, the one play key most remotes have, through the player's own
                        // toggle: on a video that failed it tries again, where flipping
                        // playWhenReady did nothing; function critic round 36)
                        else if (os) YtPlayback.togglePause(byHand = true)
                        else player.playWhenReady = !player.playWhenReady
                        if (!sheet && !(os && now.problem != null)) show(); true
                    }
                    Key.MediaNext -> { YtPlayback.nextOnScreen(context); true }
                    Key.MediaPrevious -> { YtPlayback.previousOnScreen(context); true }
                    Key.MediaFastForward -> { seekBy(10_000); if (!sheet) show(onBar = true); true }
                    Key.MediaRewind -> { seekBy(-10_000); if (!sheet) show(onBar = true); true }
                    // Back takes away the top layer, one per press, as in YouTube's TV app: a
                    // settings sub-panel steps up to the settings, a panel or Härnäst goes back to
                    // the controls, the controls go away (the video plays on), and only with
                    // nothing over the video does Back leave it. A held Back never runs through them.
                    Key.Back, Key.Escape -> when {
                        menu != null -> {
                            // (Neon Tokyo OS: from a comment's replies, back to the comments first)
                            if (repeat == 0) {
                                if (os && menu == Menu.Comments && commentThread.value != null) { commentThread.value = null; android.util.Log.i("YtPlayer", "comment replies: back to the comments") }
                                else if (viaSettings && menu != parentMenu) menu = parentMenu else closeMenu()
                            }
                            true
                        }
                        upNext -> { if (repeat == 0) { upNext = false; controls = true }; true }
                        // (over the end card, back to the card itself, not a deck over the last frame:
                        // function critic round 31)
                        browse -> { if (repeat == 0) { browse = false; controls = !(os && now.endedAlone); android.util.Log.i("YtPlayer", "browse: back to the video") }; true }
                        // (still loading, Back leaves at once: nothing there yet to put away)
                        controls && canShow && !now.loading -> { if (repeat == 0) { controls = false; runCatching { root.requestFocus() } }; true }
                        seekBubble != null -> { if (repeat == 0) seekBubble = null; true }
                        repeat > 0 -> true
                        else -> false
                    }
                    // The remote's subtitle button opens the subtitles straight away
                    Key(android.view.KeyEvent.KEYCODE_CAPTIONS) -> {
                        if (os) {
                            if (repeat == 0) ccDown[0] = true
                            else if (ccDown[0] && menu == null && canShow && now.captions.isNotEmpty()) { ccDown[0] = false; openMenu(Menu.Captions) }
                        }
                        else if (now.captions.isNotEmpty() && canShow && menu == null) openMenu(Menu.Captions) else if (!sheet) show()
                        true
                    }
                    Key.DirectionUp -> when {
                        // Neon Tokyo OS: Shorts go by Up and Down, as on YouTube's TV app (the one
                        // place a key acts at once: the Short's own words stand beside it already)
                        os && now.shorts && !sheet && !controls && canShow -> { if (repeat == 0) YtPlayback.previousShort(context); true }
                        upNext -> { upNext = false; controls = true; true }
                        // from the first row of more videos, the video is the whole screen again
                        browse -> {
                            if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)) {
                                browse = false; controls = true
                                android.util.Log.i("YtPlayer", "browse: back to the video")
                            }
                            true
                        }
                        !controls && !sheet && canShow -> { show(); true }
                        else -> false
                    }
                    Key.DirectionDown -> when {
                        sheet -> false
                        os && now.shorts && !controls && canShow -> { if (repeat == 0) YtPlayback.nextShort(context); true }
                        // Neon Tokyo OS: on a video that can't play, Down past its buttons goes on to
                        // more videos to pick another (the controls aren't there to show; Down did
                        // nothing at all on the problem page)
                        os && !canShow -> {
                            if (!focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down)) {
                                browse = true; controls = false
                                android.util.Log.i("YtPlayer", "browse: more videos while it plays (from the problem page)")
                            }
                            true
                        }
                        !controls -> { show(); true }
                        // controls up but focus lost somewhere: back on the play button first
                        !deckFocus -> { runCatching { playButton.requestFocus() }; true }
                        // from the bottom row of the controls, Härnäst
                        !focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) -> {
                            if (os) { browse = true; controls = false; android.util.Log.i("YtPlayer", "browse: more videos while it plays") }
                            else if (now.upNext.isNotEmpty()) { upNext = true; controls = false }
                            true
                        }
                        else -> true
                    }
                    // (Neon Tokyo OS: on a page that says the video can't play or is still to come,
                    // the keys are its buttons': the first OK went to a deck that can't show there,
                    // and Check now took a second press; run 527's upcoming card never checked)
                    else -> if (os && !canShow && !sheet) false
                    else if (!controls && !sheet) {
                        when (e.key) {
                            // a seek shows the bar too, with focus on it so the next presses keep seeking
                            Key.DirectionLeft -> { seekBy(-(if (repeat > 8) 30_000L else 10_000L)); show(onBar = true); true }
                            Key.DirectionRight -> { seekBy(if (repeat > 8) 30_000L else 10_000L); show(onBar = true); true }
                            else -> { show(); true }
                        }
                    }
                    // (Neon Tokyo OS: the bar is called up and hasn't got the focus yet, a frame or two:
                    // a second Right fell through to nobody and was lost; speed critic round 28)
                    else if (os && controls && !deckFocus && !sheet && atRoot[0]) when (e.key) {
                        Key.DirectionLeft -> { seekBy(-(if (repeat > 8) 30_000L else 10_000L)); runCatching { bar.requestFocus() }; true }
                        Key.DirectionRight -> { seekBy(if (repeat > 8) 30_000L else 10_000L); runCatching { bar.requestFocus() }; true }
                        Key.DirectionCenter, Key.Enter -> { runCatching { playButton.requestFocus() }; true }
                        else -> false
                    }
                    else false
                }
            }
            .onFocusChanged { atRoot[0] = it.isFocused }
            .focusable()
    ) {
        // Neon Tokyo OS: a subtitle too long for one line breaks near its middle, two even lines,
        // never a long line over one lone word (looks critic round 8). This listener hands the words
        // over as they come, and once more re-broken.
        // (only words that come as one line: two lines as sent stay as they are, as auto-captions
        // roll a line up at a time)
        // Neon Tokyo OS: a Short steps left from under a list sheet at the right, so the sheet stands
        // beside it, not over half of it (looks critic round 31, m-114); the wide reading panels
        // leave no room beside an upright video, so under those it stays put
        val detailsCame by com.lumera.app.youtube.YtPlayback.detailsOf.collectAsState()
        /** The ended stream YouTube now sends as a replay (its end card and countdown offer it). */
        val replayFor by com.lumera.app.youtube.YtPlayback.liveReplayOf.collectAsState()
        // (once the asks ran out, the waiting panel says so for 8 s and goes, the picture whole again;
        // the description keeps saying it: function critic round 32)
        // (and 8 s after the first three asks failed already: the asks every 30 s go on unseen and
        // the chat comes in its place when they bring it; the panel stood over the picture for ten
        // minutes and more, function critic round 33)
        val asksOverFor by com.lumera.app.youtube.YtPlayback.liveAsksOver.collectAsState()
        val failedFor by com.lumera.app.youtube.YtPlayback.detailsFailed.collectAsState()
        val chatGone by androidx.compose.runtime.produceState(false, asksOverFor, failedFor, now.video?.id) {
            value = false
            val id = now.video?.id
            if (id != null && (asksOverFor == id || failedFor == id)) { delay(8_000); value = true }
        }
        val chatWaiting = os && now.chatKey == null && now.video?.isLive == true && liveChatOn.value && detailsCame != now.video?.id && !chatGone
        // Neon Tokyo OS: a live video steps back to the left for its chat's own column ([YtChatBeside]),
        // whole again for the end's card, a problem's page and a Short
        // (and not while the card's picture is on its way: it lands whole, then steps back)
        val chatAside = os && YtFlight.flight == null && chatBesideOn.value && !now.shorts && now.problem == null && now.countdown == null && !now.endedAlone && ((now.chatKey != null && chatShown(now)) || chatWaiting)
        val asideIn = animateFloatAsState(if (chatAside) 1f else 0f, tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "chatAside")
        // (lower while the controls are away, up and clear of the deck while they show)
        val lowIn = animateFloatAsState(if (chatAside && !controls && menu == null) 1f else 0f, tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "chatLow")
        val asideShown by remember { derivedStateOf { asideIn.value > 0f } }
        if (os) LaunchedEffect(chatAside) { if (chatAside) android.util.Log.i("YtPlayer", "chat: beside the picture") }
        // (Neon Tokyo OS: the video's own colours round its frame while browsing, and beside its chat)
        if (os && (browseShown || asideShown)) WatchMoreBackdrop(now.video) { maxOf(browseIn.value, asideIn.value) }
        // (the end page's pictures in memory by the time it stands there: [warmEndPage])
        if (os) {
            val warmCtx = LocalContext.current
            LaunchedEffect(now.video?.id, now.upNext.firstOrNull()?.id, now.countdown?.next?.id) {
                if (now.video == null || now.music || now.shorts || now.upNext.isEmpty()) return@LaunchedEffect
                while (true) {
                    val dur = player.duration
                    if (dur > 0 && dur - player.currentPosition in 0..40_000L) { warmEndPage(warmCtx, now.countdown?.next, now.upNext); (now.countdown?.next ?: now.upNext.firstOrNull())?.let { frameOf(warmCtx.applicationContext, it.id, large = true) }; break }
                    com.lumera.app.youtube.delayInFront(5_000)
                }
            }
        }
        val shortAside by animateFloatAsState(
            if (os && now.shorts && !browseShown && menu in SHORT_ASIDE_MENUS) 1f else 0f,
            tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "shortAside"
        )
        val subRef = remember { arrayOfNulls<androidx.media3.ui.SubtitleView>(1) }
        // Neon Tokyo OS: Shorts on one long band: each leaves with its last picture as the next comes in
        val bandScope = androidx.compose.runtime.rememberCoroutineScope()
        val band = remember { ShortsBand(bandScope) }
        if (os) androidx.compose.runtime.DisposableEffect(band) {
            val turn: (Int, YtVideo, () -> Unit) -> Unit = { way, to, go -> band.turn(way, YtPlayback.state.value.video, to, YtPicture.surface, go) }
            YtPlayback.shortsTurn = turn
            onDispose { if (YtPlayback.shortsTurn === turn) YtPlayback.shortsTurn = null }
        }
        // (and videos on one that runs sideways: Next and Previous. Not while the video stands small over the
        // rows, or the card's picture is on its way)
        val reel = remember { ShortsBand(bandScope, wide = true) }
        val reelFits = androidx.compose.runtime.rememberUpdatedState(!browseShown && !now.shorts && now.problem == null)
        if (os) androidx.compose.runtime.DisposableEffect(reel) {
            val turn: (Int, YtVideo, () -> Unit) -> Unit = { way, to, go -> if (reelFits.value && YtFlight.flight == null) reel.turn(way, YtPlayback.state.value.video, to, YtPicture.surface, go) else go() }
            YtPlayback.reelTurn = turn
            onDispose { if (YtPlayback.reelTurn === turn) YtPlayback.reelTurn = null }
        }
        // (the next one's still in memory once the controls are up)
        // (and a frame out of it, for it to come in with: [OpeningStill])
        if (os && !now.shorts && !now.music) {
            val frameCtx = LocalContext.current.applicationContext
            val soon = now.upNext.firstOrNull()?.id
            LaunchedEffect(soon, now.loading) { if (soon != null && !now.loading) { delay(2_500); frameOf(frameCtx, soon) } }
        }
        if (os && !now.shorts && controls) {
            val nextCtx = LocalContext.current
            val soon = now.upNext.firstOrNull()?.id
            LaunchedEffect(soon) { if (soon != null) { delay(500); coil.Coil.imageLoader(nextCtx).enqueue(coil.request.ImageRequest.Builder(nextCtx).data("https://i.ytimg.com/vi/$soon/hq720.jpg").build()) } }
        }
        // (what the band brings in, the next Short's own still, in memory before Down is pressed, and
        // the still of the one playing, for a TV too slow to take its last picture)
        if (os && now.shorts) {
            val stillCtx = LocalContext.current
            val near = listOfNotNull(now.video, now.upNext.firstOrNull())
            LaunchedEffect(near.map { it.id }) {
                delay(300)
                for (s in near) {
                    val of = s.thumb?.takeIf { it.isNotBlank() } ?: "https://i.ytimg.com/vi/${s.id}/hqdefault.jpg"
                    coil.Coil.imageLoader(stillCtx).enqueue(underStill(stillCtx, s.id))
                    coil.Coil.imageLoader(stillCtx).enqueue(coil.request.ImageRequest.Builder(stillCtx).data(of).build())
                }
            }
        }
        // (the words as sent, kept, so a panel that narrows their room breaks them again at once:
        // looks critic round 13 found "sideways." alone on a second line beside a panel, m-82)
        val cuesSent = remember { arrayOfNulls<List<androidx.media3.common.text.Cue>>(1) }
        val capPaint = remember { android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
        // (where the words stand, and where they are going while they are away for it: [CaptionPlace])
        val capPlace = remember { CaptionPlace() }
        fun rebalance(sv: androidx.media3.ui.SubtitleView, sent: List<androidx.media3.common.text.Cue>, always: Boolean) {
            val room = sv.width - sv.paddingLeft - sv.paddingRight
            val px = androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.05f * (capApplied[0].takeIf { it > 0f } ?: 1f) * sv.height
            if (room <= 0 || px <= 0f || sent.isEmpty()) return
            // (measured in the words' own letters, less what media3 keeps at the text's sides: a guess
            // by the letter's mean width let the view break a line itself; looks critic round 44, m-108)
            capPaint.textSize = px
            capPaint.typeface = captionFace(sv.context)
            var changed = false
            val cues = sent.map { c ->
                val t = c.text?.toString() ?: return@map c
                // (each line with a narrow no-break space at both ends, so the words' dark box keeps
                // some room at its sides as at its top and foot: looks critic round 38, m-78)
                val wide = room * (c.size.takeIf { it > 0f && it != androidx.media3.common.text.Cue.DIMEN_UNSET } ?: 1f) - 0.27f * px - 4f
                val b = captionLines(t.replace("\u202F\u202F", "")) { l -> capPaint.measureText("\u202F\u202F$l\u202F\u202F") <= wide }
                    .split('\n').joinToString("\n") { line -> if (line.isBlank()) line else "\u202F\u202F" + line + "\u202F\u202F" }
                if (b == t) c else { changed = true; c.buildUpon().setText(b).build() }
            }
            if (changed || always) sv.setCues(cues)
        }
        if (os) androidx.compose.runtime.DisposableEffect(player) {
            val l = object : androidx.media3.common.Player.Listener {
                override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                    val sv = subRef[0] ?: return
                    cuesSent[0] = cueGroup.cues
                    sv.setCues(cueGroup.cues)
                    rebalance(sv, cueGroup.cues, always = false)
                }
            }
            player.addListener(l)
            onDispose { player.removeListener(l) }
        }
        val nightAsks = os && com.lumera.app.youtube.YtNight.card.collectAsState().value != null
        // Neon Tokyo OS: the picture itself lies at the back of the window, one and the same here and in
        // the corner ([YtPicture]); this is the window to it, where the player's own frame stood
        fun androidx.compose.ui.graphics.GraphicsLayerScope.frame() {
            intoPlace(asideIn.value, browseIn.value, deepIn.value, lowIn.value)
            if (shortAside > 0f) translationX -= shortAside * shortAsidePx(size.width, size.height, density)
        }
        // Subtitles as on YouTube's TV app: white on a soft dark box, in the mode's own type
        fun dressWords(sv: androidx.media3.ui.SubtitleView) {
            sv.setStyle(androidx.media3.ui.CaptionStyleCompat(
                android.graphics.Color.WHITE, 0xB3000000.toInt(), android.graphics.Color.TRANSPARENT,
                androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE, android.graphics.Color.WHITE, captionFace(sv.context)
            ))
            sv.setApplyEmbeddedStyles(false)
            sv.setApplyEmbeddedFontSizes(false)
            sv.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.05f)
            sv.setBottomPaddingFraction(0.07f)
        }
        if (os) {
            // (come here with another video on its way: never over the last one's picture, not for a frame)
            remember { if (YtPlayback.firstFrame.value == null) YtPicture.drawn = false; true }
            ShowsPicture { frame() }
            Box(Modifier.fillMaxSize().graphicsLayer { frame() }.pictureWindow())
            AndroidView(
                factory = { ctx ->
                    androidx.media3.ui.SubtitleView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        dressWords(this)
                        subRef[0] = this
                        cuesSent[0] = player.currentCues.cues
                        setCues(player.currentCues.cues)
                    }
                },
                // Neon Tokyo OS: with the deck up the subtitles stand over its buttons, white and clear
                // of the bar, as YouTube's TV app lifts them (critic round 4: they sank under the Up next
                // hint at the frame's very edge, greyed by the bar's shade)
                // (run 375: a bottom padding did nothing for subtitles that carry their own place, as
                // YouTube's do: the subtitles' layer itself is lifted)
                update = { sv ->
                    val short = now.shorts
                    // (a Short's words sized to its narrow upright picture: looks critic round 6 found
                    // three lines of the full size covering most of it)
                    // (and larger in a picture that stepped back for its chat, so they read as before)
                    val size = capScale * (if (short) 0.62f else if (chatAside) 1.22f else 1f)
                    if (capApplied[0] != size) {
                        capApplied[0] = size
                        sv.setFractionalTextSize(androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.05f * size)
                    }
                    // (the screen's own height before the view is laid out: right after the corner
                    // video grew, both were 0 and the words sat at the frame's foot, on the Up next
                    // chip; looks critic round 8)
                    val h = sv.height.takeIf { it > 0 } ?: sv.resources.displayMetrics.heightPixels
                    // (on a Short the words stay over the upright video, clear of its line at the
                    // foot: run 381's ran out over the dark either side and over the line)
                    val side = if (short && sv.width > 0 && sv.height > 0) ((sv.width - sv.height * 9f / 16f) / 2f).toInt().coerceAtLeast(0) + sv.height / 40 else 0
                    // (with a panel or the up-next card at the right, the words stand in the picture
                    // left of it; under a tall panel, the description or the comments, they rest:
                    // run 395's ran on under the panels and the card, cut off)
                    val dp = sv.resources.displayMetrics.density
                    val tall = menu == Menu.Description || menu == Menu.Comments || menu == Menu.Share
                    // (Neon Tokyo OS: with the captions' own sheet open the words stand over it, across
                    // the picture's width, their lines as sent, so the size being picked is seen as it
                    // will be: beside the sheet large words broke on three lines; looks critic rounds
                    // 24 and 26, m-79. Not over a sheet so tall it would push them to the top.)
                    val overSheet = os && !short && menu == Menu.Captions && captionSheetH > 0 && captionSheetH < 0.62f * h
                    val panelW = when {
                        // (beside its chat the picture has its words to itself; a sheet stands over the chat)
                        chatAside && !browseShown -> 0f
                        // (a Short that stepped aside from a list sheet keeps its words on itself: the
                        // sheet's width as well as the Short's own sides left them no room, and none
                        // were drawn; function critic round 32, m-114)
                        os && short && menu in SHORT_ASIDE_MENUS -> 0f
                        menu != null && menu != Menu.Stats && !tall && !overSheet -> if (os) 476f else 436f
                        // (only while the card shows: put away under the deck, it left the words
                        // standing left over an empty right; whole-OS critic round 54, m-93)
                        now.countdown != null && !browseShown && !(now.countdown?.early == true && (controls || upNext || menu != null)) ->
                            if (now.countdown?.early == true) 386f else if (os) 460f + 55f else 476f
                        // (a live video's chat at the right is a panel too: looks critic round 8
                        // found the words running under its last messages)
                        // (Neon Tokyo OS: its own 340 dp and 55 dp margin, and the panel that waits for the
                        // chat too: run 697's words ran under the waiting panel, m-103)
                        now.chatKey != null && chatShown(now) && !browseShown -> if (os) 440f + 55f else 320f + 40f
                        chatWaiting && !browseShown -> 440f + 55f
                        else -> 0f
                    }
                    // (and never nearer the screen's edges than the OS's keylines: run 414's words,
                    // moved left of the quality panel, ran from the very edge of the screen)
                    val keyline = if (short) 0 else (56f * dp).toInt()
                    // (Neon Tokyo OS: with the deck up and a chip of the moment at the left of its row
                    // (Skip intro, Undo skip, Start over, Play next now), the words keep their place
                    // but stay clear of the chip at both sides, wrapping sooner: lifted over the row
                    // they stood on the picture's middle; looks critic round 23, m-87)
                    val momentChip = os && controls && !browseShown && (now.asking != null || now.skippedFrom >= 0 || now.resumedFrom > 0 || now.countdown?.early == true)
                    // (the same room from the chip's first moment to its last, whether the deck is up or not: the words
                    // went out and came back broken anew each time the deck rose; looks critic round 78)
                    val momentRoom = os && !browseShown && menu == null && !short && (now.asking != null || now.skippedFrom >= 0 || now.resumedFrom > 0 || now.countdown?.early == true)
                    // (and with the deck away, the "Skip intro" pill at the foot: the words stay on
                    // their own line, kept clear of the pill at both sides, not lifted over it;
                    // looks critic round 24, m-86)
                    // (and "Intro skipped", which stands on the same line at the left: critics, round 47, m-131)
                    val pillAtFoot = os && now.asking != null && !controls && menu == null && !browseShown
                    // (214 dp beside a chip of the moment, the chip's 190 and 24 of air: Large words
                    // ended 10 px from "Play next now"; looks critic round 39, m-97/m-88)
                    val chipSide = if (panelW != 0f) 0 else if (momentRoom) (214f * dp).toInt() else if (pillAtFoot) (205f * dp).toInt() else 0
                    val left = side + maxOf(keyline, chipSide)
                    // (beside a panel, the gap to it is the panel's own margin and a little: the
                    // whole keyline there too made a narrow column, large words on three lines;
                    // looks critic round 24, m-79)
                    val nearPanel = if (os && panelW > 0f) (36f * dp).toInt() else keyline
                    val right = side + maxOf(nearPanel, chipSide) + (panelW * dp).toInt()
                    // (and never over a page that says the video can't play or is still to come:
                    // run 527's stand-in words ran through the upcoming card, m-88/m-95)
                    // (nor under the waiting picture, where they showed through it as a ghost:
                    // looks critic round 15, m-110)
                    // (nor in the small frame of the watch page, where they shrank to a few pixels
                    // high: looks critic round 19, m-95)
                    // (nor beside the night's question, which stands where they do: run 744 had it cut them)
                    val seen = if (tall || nightAsks || now.problem != null || now.loading || startBuffering || browseShown) 0f else 1f
                    // (at rest too, a little off the screen's edge, inside the title-safe line: looks
                    // critic round 5 found them flush on the bottom edge)
                    // (and over the "Skip intro" pill at the foot while it shows: looks critic round 9
                    // found the pill on the words' line, m-85)
                    val pill = now.asking != null && !controls && menu == null && !browseShown
                    // (0.20: at 0.14 the words still touched the pill's top corner, looks critic round 10, m-85)
                    // (Neon Tokyo OS: a video with chapters carries the chapter's name over the line,
                    // which lifts the deck by its height: run 570's words sat on Previous and Pause, m-98)
                    val chapterLine = if (os && controls && now.chapters.isNotEmpty()) 30f * dp else 0f
                    // (Neon Tokyo OS: 0.42 of the height over the deck, clear of a focused button's
                    // glow, and 0.44 beside a chip of the moment, the words' foot on the chip's: looks
                    // critic round 24 found them 14 px over the buttons and lower than the chip, m-87/m-96)
                    val deckLift = if (!os) 0.40f else if (momentChip) 0.44f else 0.42f
                    // (a Short's captions clear its progress line, now inside the frame's foot, by a
                    // clear gap: looks critic round 28 found them 6 px over it, m-100/m-111)
                    // (over the sheet by the sheet's own top in the window and the words' own foot in it:
                    // a height taken from the box left Large words running under the sheet; looks
                    // critic round 29, m-79)
                    // (a cue that carries its own line, as every WebVTT cue does once media3 has
                    // stacked them (line -1) and YouTube's do, stands on the view's foot itself, not
                    // 7 % over it: run 679's Large words still ran 30 px under the sheet)
                    val sheetLift = if (overSheet && captionSheetTop > 0f) {
                        val at = IntArray(2).also { sv.getLocationInWindow(it) }
                        val top = at[1] - sv.translationY + sv.paddingTop
                        val bottom = at[1] - sv.translationY + sv.height - sv.paddingBottom
                        val inner = bottom - top
                        val cues = cuesSent[0].orEmpty()
                        val foot = if (cues.isEmpty()) bottom else cues.maxOf { c ->
                            when {
                                c.line == androidx.media3.common.text.Cue.DIMEN_UNSET -> bottom - 0.07f * inner
                                c.lineType == androidx.media3.common.text.Cue.LINE_TYPE_FRACTION -> top + c.line.coerceIn(0f, 1f) * inner
                                else -> bottom
                            }
                        }
                        captionSheetTop - 18f * dp - foot
                    } else -captionSheetH - 14f * dp
                    // (Neon Tokyo OS: at rest the words' foot on the OS's 36 dp line, the panels' and
                    // the Skip intro pill's: three foot lines stood in one frame; looks critic round 31,
                    // m-76/m-82/m-86)
                    val lift = if (chatAside && !browseShown) (if (controls) -64f else -30f) * dp else if (overSheet) sheetLift else if (controls && !browseShown) -deckLift * h - chapterLine else if (pill && !pillAtFoot) -0.20f * h else if (short) (if (os) -0.09f * h else -0.06f * h) else if (os) -36f * dp else -0.05f * h
                    capPlace.move(sv, left, right, lift, seen, glide = cuesSent[0].orEmpty().isNotEmpty()) { cuesSent[0]?.let { rebalance(sv, it, always = true) } }
                },
                modifier = Modifier.fillMaxSize().graphicsLayer { frame() }
            )
        } else AndroidView(
            factory = { ctx ->
                // From a layout with only the picture and the subtitles: building media3's own
                // controls (never shown here) cost a good part of every video's opening
                (android.view.LayoutInflater.from(ctx).inflate(com.lumera.app.R.layout.yt_player_view, null) as PlayerView).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    subtitleView?.let { dressWords(it) }
                    this.player = player
                    screenOnWhilePlaying(player)
                }
            },
            onRelease = { screenOnReleased(it); it.player = null },
            modifier = Modifier.fillMaxSize()
        )

        if (os && now.showVideo && !now.shorts) ReturnStill(player, now.video?.id, Modifier.fillMaxSize().graphicsLayer { intoPlace(asideIn.value, browseIn.value, deepIn.value, lowIn.value) })

        // Loading: the video's own picture, dim, with the neon ring running over it
        // (Neon Tokyo OS: until its first frame is on the screen, not only until it could be: the
        // still gave way to a black screen in between)
        // (and once it has been there the still doesn't come back over it: a refill at its start, or another
        // quality, drew the poster over the film; critic round 76. The ring says a wait that lasts)
        val wasThere = remember(now.video?.id) { mutableStateOf(false) }
        val there = if (now.showVideo) framed else !now.loading
        if (os) LaunchedEffect(now.video?.id, there) { if (there) wasThere.value = true }
        val waiting = if (os) !wasThere.value && !there else now.loading || startBuffering || !framed
        AnimatedVisibility(waiting && now.problem == null, enter = fadeIn(tween(120)), exit = fadeOut(tween(if (os) 240 else 420))) {
            // (Neon Tokyo OS: on the video's own frame when the page below has drawn it in, so the
            // ring stands in the video's middle, not the screen's: looks critic round 10, m-91)
            Box(Modifier.fillMaxSize().then(if (os) Modifier.graphicsLayer { intoPlace(asideIn.value, browseIn.value, deepIn.value, lowIn.value) } else Modifier), contentAlignment = Alignment.Center) {
                // (Neon Tokyo OS: the video's own picture, whole and clear: it is what the card grew
                // into and what the first frame takes the place of; the head's and the deck's own
                // shades carry the words. Nothing here while the card's picture is still on its way)
                if (os) {
                    val v = now.video
                    if (v != null) Box(
                        (if (now.shorts) Modifier.fillMaxHeight().aspectRatio(9f / 16f) else Modifier.fillMaxSize())
                            .graphicsLayer { alpha = if (YtFlight.flight != null) 0f else 1f }
                    ) { OpeningStill(v.id, upright = now.shorts, thumb = v.thumb) }
                    else if (now.shorts) ShortComing(null)
                    // (a light along the place of the seek line once the wait is one; with the deck up
                    // the ring goes round Play)
                    val slow by androidx.compose.runtime.produceState(false, v?.id) { value = false; delay(700); value = true }
                    // (the red thread from under the card has just landed here: it stands from the first moment,
                    // the light runs in it once the wait is one)
                    androidx.compose.animation.AnimatedVisibility(YtFlight.flight == null && !controls && !browseShown && !now.shorts, enter = fadeIn(tween(if (YtFlight.last?.id == v?.id) 0 else 240)), exit = fadeOut(tween(160)), modifier = Modifier.align(Alignment.BottomCenter)) {
                        OpeningLine(Modifier.padding(start = 56.dp, end = 56.dp, bottom = THREAD_FOOT).fillMaxWidth().height(THREAD), going = slow)
                    }
                    // (a Short, and the small frame over the rows, wait with the ring)
                    val long by androidx.compose.runtime.produceState(false, v?.id) { value = false; delay(1_200); value = true }
                    if (long && v != null && (now.shorts || browseShown) && !controls) NeonSpinner(size = 56.dp + 44.dp * browseIn.value)
                } else {
                    val osWait = com.lumera.app.ui.motion.NeonMotion.enabled
                    now.video?.let { v ->
                        AsyncImage(v.wideThumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (osWait) 0.78f else 0.35f })
                    }
                    Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Transparent, if (osWait) Color(0x73000000) else Color(0xCC000000)))))
                    // OS: with the controls up the ring goes round Play, never a second one in the middle
                    if (!(controls && com.lumera.app.ui.motion.NeonMotion.enabled)) NeonSpinner(size = 72.dp)
                }
            }
        }
        if (os && !now.shorts) ShortsBandLayer(reel)
        // Neon Tokyo OS: with the controls up, the ring goes round Play instead of over it
        // (and only for a stall that lasts: a moment's refill no longer flashes a ring over a
        // video that plays on, looks critic round 12 found one over a playing Short, m-98/99)
        // (counted from when the picture was there, never over a still or the reel: it was ripe as the
        // first frame landed; looks critic round 73)
        // (a video whose streams are fetched anew in the middle waits too, with nothing in the player; critic round 77)
        val stands = buffering || os && now.loading && now.problem == null
        val stalled by androidx.compose.runtime.produceState(false, stands && (!os || !waiting)) {
            value = false
            if (stands && (!os || !waiting)) { delay(if (os) 1_200L else 0L); value = true }
        }
        val reelUp by remember(reel) { derivedStateOf { reel.cover > 0f } }
        if (!waiting && stalled && !(controls && com.lumera.app.ui.motion.NeonMotion.enabled)) {
            // (a wide video on the whole screen waits as it opened: the light along its line)
            if (os && reelUp) Unit
            else if (os && !now.shorts && !browseShown) OpeningLine(Modifier.align(Alignment.BottomCenter).padding(start = 56.dp, end = 56.dp, bottom = THREAD_FOOT).fillMaxWidth().height(THREAD))
            else if (os) Box(Modifier.fillMaxSize().graphicsLayer { intoPlace(asideIn.value, browseIn.value, deepIn.value, lowIn.value) }, contentAlignment = Alignment.Center) {
                // (drawn larger as the frame shrinks it, so it lands near its full-screen size)
                NeonSpinner(size = 56.dp + 44.dp * browseIn.value)
            }
            else NeonSpinner(Modifier.align(Alignment.Center), size = 56.dp)
        }

        // Seek bubble when skipping with the D-pad and no controls showing
        AnimatedVisibility(
            seekBubble != null && !controls, enter = fadeIn(tween(90)), exit = fadeOut(tween(260)),
            // (in the middle of the picture, also when it stepped back for its chat)
            modifier = Modifier.align(Alignment.Center).then(if (chatAside && !browseShown) Modifier.offset(x = (-171).dp, y = (-91).dp) else Modifier)
        ) {
            val d = seekBubble ?: 0
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text((if (d >= 0) "+" else "−") + "${kotlin.math.abs(d) / 1000} s", style = YtType.display(44.sp))
                Text(formatDuration(clock.pos.coerceAtLeast(1)), style = Yt.body(18.sp, Yt.Text))
            }
        }

        // (Neon Tokyo OS: under the clock while the deck shows; m-85 had it over the time)
        // (Neon Tokyo OS: at the left, where the ask and the deck's Undo skip stand, in the same two
        // words as Now Playing's; away while the deck, which has Undo skip, or a panel shows: looks
        // critic round 8 found it top right with the deck's chip bottom left, and over the comments)
        // (and kept away while the end's card shows, never beside it: looks critic round 17, m-99)
        // (and since the notes of the whole OS have one place, there: [OsNote.TOP]; from the themes thread, 31 Dec)
        if (os) SkipToast(now, Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 55.dp), hidden = controls || menu != null || browseShown || now.countdown != null || now.shorts, shortWords = true, fromTop = true)
        else SkipToast(now, Modifier.align(Alignment.TopEnd).padding(start = 36.dp, end = 36.dp, bottom = 36.dp, top = 36.dp))
        // Neon Tokyo OS: an intro, recap or credits offered for skipping (a key shows the deck, its
        // "Skip intro" first in focus; OK there skips it)
        // (at the left, where the deck's own "Skip intro" chip stands once a key shows it, so the
        // offer stays in one place: looks critic round 7 found it at the right, then at the left)
        if (os) AskPill(now.asking.takeIf { !controls && menu == null && !browseShown }, { player.currentPosition }, Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 36.dp))
        // (Neon Tokyo OS: where it went on from, said for a few seconds; Start over is in the controls)
        if (os) ResumedNote(now.resumedFrom.takeIf { now.asking == null && !controls && menu == null && !browseShown && now.problem == null }, Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 36.dp))

        // Neon Tokyo OS: a live video's chat at the right, above where the deck comes
        // (in a column of its own beside the picture, clear of the clock and the deck while they show)
        val chat = now.chatKey
        val column = Modifier.align(Alignment.TopEnd).padding(end = BESIDE_RIGHT, top = BESIDE_TOP, bottom = if (controls) BESIDE_FOOT else 36.dp).fillMaxHeight()
        if (os) BesideTitle(now, chatAside && !controls && !browseShown && menu == null)
        if (os && chat != null && chatShown(now) && !browseShown && menu == null) {
            LiveChat(chat, if (chatAside) column else Modifier.align(Alignment.BottomEnd).padding(end = if (os) 55.dp else 40.dp, bottom = if (controls) 210.dp else if (os) 36.dp else 48.dp), compact = controls && !chatAside, watching = if (chatAside) "" else now.views,
                replayAt = if (chatIsReplay(now)) ({ player.currentPosition }) else null,
                // (the player's sheets' own 440 dp: looks critic round 40 counted four panel widths)
                // (the time in the chat's own heading while the controls show, so its top stands still)
                width = if (chatAside) BESIDE_CHAT else 440.dp, tall = chatAside, clock = chatAside && controls)
        }
        // (a live video with its chat on whose details haven't come: the chat's place says so, as the
        // description does, never a bare picture; looks critic round 28, m-102)
        // (only while the details haven't come or were refused: a stream whose details came without a
        // chat has none, and the panel stayed with no way to turn it off; function critic round 29)
        // (the chat panel's own glass, width and LIVE chip, so it doesn't change when the chat comes:
        // looks critic round 29)
        else if (chatWaiting && !browseShown && menu == null) {
            val failed = com.lumera.app.youtube.YtPlayback.detailsFailed.collectAsState().value == now.video?.id
            val asksOver = com.lumera.app.youtube.YtPlayback.liveAsksOver.collectAsState().value == now.video?.id
            Column(
                // (on the foot line every panel at the lower right keeps, 36 dp: looks critic round 29)
                (if (chatAside) column.width(BESIDE_CHAT) else Modifier.align(Alignment.BottomEnd).padding(end = 55.dp, bottom = if (controls) 210.dp else 36.dp).width(440.dp))
                    .clip(RoundedCornerShape(24.dp)).background(Yt.Panel.copy(alpha = 0.985f))
                    .border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp)).padding(horizontal = 22.dp, vertical = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    LiveChatHead(watching = if (chatAside) "" else now.views)
                    if (chatAside && controls) { Spacer(Modifier.weight(1f)); WallClock(16.sp) }
                }
                Spacer(Modifier.height(2.dp))
                // (while it is still coming: the messages to come as quiet shapes, breathing where
                // they will stand, as Related's rows wait; a lone line in a panel read as an empty
                // box: looks critic round 40 scored Live lowest, m-103)
                if (!failed) {
                    val breath = loadingBreath()
                    // (in the column the messages come in at its foot, so the three to come wait there, the
                    // older the fainter: seven grey rows hung from its top; whole-OS round 66, m-13)
                    if (chatAside) Spacer(Modifier.weight(1f))
                    Column(Modifier.padding(top = 4.dp, bottom = 12.dp).graphicsLayer { alpha = breath.value }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        (if (controls && !chatAside) listOf(0.62f, 0.8f) else listOf(0.62f, 0.8f, 0.48f)).forEachIndexed { at, w ->
                            Row(Modifier.graphicsLayer { alpha = if (chatAside) 0.3f + 0.35f * at else 1f },verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(24.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)))
                                Spacer(Modifier.width(10.dp))
                                Box(Modifier.width(72.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.09f)))
                                Spacer(Modifier.width(10.dp))
                                Box(Modifier.fillMaxWidth(w).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.06f)))
                            }
                        }
                    }
                }
                Text(
                    // (once the asks ran out, no promise of another: function critic round 31)
                    if (failed && asksOver) "The chat didn\u2019t load." else if (failed) "Chat isn\u2019t loading. Still trying." else "Waiting for the chat\u2026",
                    style = Yt.body(15.sp, Yt.Text).copy(lineHeight = 21.sp)
                )
            }
        }

        // Neon Tokyo OS: a Short's own words beside it while the controls are away
        // (and under a sheet from its More too, its colour and words kept at half under it: the
        // surround went black and the words left; looks critic round 20, m-113)
        val shortsUnder by animateFloatAsState(if (menu == null) 1f else 0.5f, tween(200), label = "shortsUnder")
        val shortsWords by animateFloatAsState(if (menu == null) 1f else 0f, tween(160), label = "shortsWords")
        if (os && now.shorts && !controls && !browseShown && now.problem == null && now.countdown == null) ShortsSurround(
            now, player, aside = { shortAside }, lit = { 0.3f + 0.7f * shortsUnder }
        )
        if (os && now.shorts && now.video != null && !controls && !browseShown && now.problem == null && now.countdown == null) ShortsInfo(
            now, player, modifier = Modifier.graphicsLayer { alpha = shortsUnder; translationX = -shortAside * shortAsidePx(size.width, size.height, density) }, words = { shortsWords },
            acts = if (!shortsActs || menu != null) null else ShortsActs(
                shortsFirst,
                onComments = if (now.commentsKey != null) ({ shortsActs = false; openMenu(Menu.Comments) }) else null,
                onChannel = now.channelId?.let { id -> { onChannel(id, now.channel) } },
                onMore = { shortsActs = false; openMenu(Menu.More) }
            ),
            way = { band.way }
        )
        if (os && now.shorts) ShortsBandLayer(band)
        if (os) FrameKept(keeper)

        // Neon Tokyo OS: the stats sit at the top left while the controls are away (the title is there with them)
        AnimatedVisibility(
            os && statsForNerds.value && !controls && !opening && !browseShown && menu == null,
            enter = fadeIn(tween(160)), exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.TopStart)
        ) { StatsForNerds() }

        // Neon Tokyo OS: who and what plays: over the video as it opens, and with the deck, which
        // comes up under the same words
        // (a picture that stepped back for its chat has its name under it: only the deck brings this)
        if (os) AnimatedVisibility(
            // (and not over the still a video waits behind, whose own lettering it ran into: with the first
            // frame; whole-OS critic round 65, 4k-137)
            (controls || opening && !chatAside && !browseShown && YtFlight.flight == null && (there || OpeningBare.value || (!now.shorts && YtFlight.last?.id != now.video?.id))) && now.problem == null,
            // (out of the way before a picture with its own lettering lands under it; looks critic round 77)
            enter = fadeIn(tween(200, if (there) 80 else 0)), exit = fadeOut(tween(if (there || controls) 320 else 80))
            // (and never across two films: the one coming in brings its name once it is most of the way in; critic round 76)
        ) { Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (reel.cover > 0f) ((reel.come - 0.7f) / 0.3f).coerceIn(0f, 1f) else 1f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }) { PlayerHead(now, besideChat = chatAside && !browseShown) { clock } } }
        // Neon Tokyo OS: the bass mode's chord card (top left) steps aside while the title,
        // the controls or a menu are up there
        if (os) {
            val covered = controls || browseShown || menu != null
            LaunchedEffect(covered) { com.lumera.app.jam.JamSongHud.covered = covered }
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.lumera.app.jam.JamSongHud.covered = false } }
        }

        AnimatedVisibility(
            controls && now.problem == null,
            enter = fadeIn(tween(160)) + slideInVertically(tween(260)) { it / 10 },
            exit = fadeOut(tween(260)) + slideOutVertically(tween(320)) { it / 12 },
            modifier = Modifier.onFocusChanged { deckFocus = it.hasFocus }
        ) {
            androidx.compose.runtime.CompositionLocalProvider(LocalDeckLead provides leadTo) { ControlDeck(
                now, { clock }, playing, playButton, bar, ccButton, gearButton, skipChip = skipChip,
                buffering = stands || (waiting && now.problem == null),
                // (Neon Tokyo OS: on a video that has ended, Play plays it again from its start: play()
                // alone did nothing there; function critic round 29)
                onPlayPause = {
                    if (os && YtPlayback.hasEnded()) { if (!YtPlayback.playAtEnd(context) && now.video?.isLive == true) { browse = true; controls = false } }
                    // (as every other way to pause: the sound falls, never cuts)
                    else if (os) YtPlayback.togglePause(byHand = true)
                    else if (player.isPlaying) player.pause() else player.play()
                    poke.longValue = System.currentTimeMillis()
                },
                onKeep = if (os && !now.music && com.lumera.app.youtube.YtFrames.fits(now.video)) ({ okHeld[0] = true; keepFrame() }) else null,
                onSeek = { seekBy(it) },
                onListen = onListen,
                onChannel = { now.channelId?.let { id -> onChannel(id, now.channel) } },
                onUpNext = { if (os) browse = true else upNext = true; controls = false },
                // (Neon Tokyo OS: on and off at one press, in the language last shown, as a TV remote's
                // own subtitles key; held, their languages and size: gap critic 2, 25 Dec)
                onCaptions = { if (!os || !YtPlayback.toggleCaptions(context)) openMenu(Menu.Captions) },
                onCaptionsHeld = if (os) { { okHeld[0] = true; openMenu(Menu.Captions) } } else null,
                onSettings = { openMenu(Menu.Settings) },
                moreButton = moreButton,
                onMore = { openMenu(Menu.More) }
            ) }
        }

        // The side panels slide in from the right; a sub-panel replaces the settings in place
        val menuWas = remember { arrayOfNulls<Menu>(1) }
        val swaps = remember(menu) { (menuWas[0] != null && menu != null).also { menuWas[0] = menu } }
        SidePanel(menu == Menu.Settings, swaps) {
            SettingsSheet(now, active = menu == Menu.Settings, current = settingsRow, autoplay = autoplayOn) { key ->
                // (Neon Tokyo OS: Autoplay is a switch that stays open, as YouTube's TV app has it in
                // the player: function critic round 8 found it only in the app's own settings; off,
                // a next video already counting down is called off with it)
                if (key == SET_AUTOPLAY) {
                    autoplayOn = !autoplayOn
                    YtSettings.get(context).autoplay = autoplayOn
                    android.util.Log.i("YtPlayer", "settings: autoplay ${if (autoplayOn) "on" else "off"}")
                    if (!autoplayOn) YtPlayback.cancelCountdown()
                    return@SettingsSheet
                }
                // (the sleep timer Now Playing has, for a video too: it stays open as OK steps on)
                if (key == SET_SLEEP) { YtPlayback.sleepNext(); return@SettingsSheet }
                val m = Menu.values()[key]
                // (the stats are a switch, not a list: on or off, and back to the video)
                if (m == Menu.Stats) { statsForNerds.value = !statsForNerds.value; settingsRow = Menu.Stats; closeMenu() }
                else openMenu(m, fromSettings = true)
            }
        }
        SidePanel(menu == Menu.More, swaps) {
            MoreSheet(now, active = menu == Menu.More, current = settingsRow) { key ->
                when (key) {
                    MORE_KEEP_FRAME -> { closeMenu(); keepFrame() }
                    MORE_DISLIKE -> YtPlayback.toggleDislike()
                    MORE_WATCH_LATER -> YtPlayback.toggleWatchLater()
                    // (a switch: on or off, and back to the video, as the stats are)
                    MORE_CHAT -> { toggleChat(context, now); closeMenu() }
                    MORE_CHAT_PLACE -> {
                        chatBesideOn.value = !chatBesideOn.value
                        com.lumera.app.youtube.YtSettings.get(context).chatBeside = chatBesideOn.value
                        closeMenu()
                    }
                    MORE_NO_COMMENTS -> if (YtPlayback.detailsOf.value != now.video?.id) YtPlayback.refreshDetails()
                    MORE_NOT_INTERESTED -> { YtPlayback.notInterested(); closeMenu() }
                    MORE_NOT_CHANNEL -> { YtPlayback.notChannel(); closeMenu() }
                    MORE_FROM_FIRST -> { YtPlayback.fromFirst(context); closeMenu() }
                    MORE_SHOW -> { closeMenu(); onShow() }
                    // (it stays open, as Autoplay's switch in Settings does)
                    MORE_SHORTS_FLOW -> { shortsFlowOn.value = !shortsFlowOn.value; YtPlayback.shortsFlow(context, shortsFlowOn.value) }
                    else -> openMenu(Menu.values()[key], fromSettings = true)
                }
            }
        }
        // (Neon Tokyo OS: More opened, or a Short's own buttons: the first comments are asked for)
        val commentsSoon = os && now.commentsKey != null && (menu == Menu.More || shortsActs)
        LaunchedEffect(commentsSoon, now.commentsKey) { if (commentsSoon) { delay(200); now.commentsKey?.let { CommentsAhead.want(it) } } }
        SidePanel(menu == Menu.Playlists && now.video != null, swaps) {
            now.video?.let { v -> PlaylistsSheet(v.id, active = menu == Menu.Playlists, back = viaSettings, video = v) { id, on -> if (id == "WL") YtPlayback.markWatchLater(on) } }
        }
        SidePanel(menu == Menu.Description, swaps) {
            DescriptionPanel(now, active = menu == Menu.Description, back = viaSettings)
        }
        SidePanel(menu == Menu.Chapters && now.chapters.isNotEmpty(), swaps) {
            ChaptersSheet(now, { player.currentPosition }, active = menu == Menu.Chapters, back = viaSettings) { ms -> player.seekTo(ms); closeMenu() }
        }
        SidePanel(menu == Menu.Share && now.video != null, swaps) {
            SharePanel(now, { player.currentPosition }, active = menu == Menu.Share, back = viaSettings, hold = shareHold)
        }
        SidePanel(menu == Menu.Comments && (now.commentsKey != null || os), swaps) {
            now.commentsKey?.let { k -> CommentsPanel(k, active = menu == Menu.Comments, back = viaSettings) }
                ?: if (os) CommentsSoon(now.video?.id, back = viaSettings) else Unit
        }
        SidePanel(menu == Menu.Audio && now.audioTracks.size > 1, swaps) {
            AudioSheet(now, active = menu == Menu.Audio, back = viaSettings) { tag -> YtPlayback.pickAudio(tag); closeMenu() }
        }
        SidePanel(menu == Menu.Quality && now.qualities.isNotEmpty(), swaps) {
            QualitySheet(now, active = menu == Menu.Quality, back = viaSettings) { h -> YtPlayback.pickQuality(h); closeMenu() }
        }
        SidePanel(menu == Menu.Speed, swaps) {
            SpeedSheet(now.speed, active = menu == Menu.Speed, back = viaSettings) { v -> YtPlayback.setSpeed(v); closeMenu() }
        }
        SidePanel(menu == Menu.Captions && now.captions.isNotEmpty()) {
            Box(Modifier.onSizeChanged { captionSheetH = it.height }.onGloballyPositioned { c -> if (c.size.height > 0) captionSheetTop = c.positionInWindow().y }) { CaptionSheet(now.captions, now.caption, active = menu == Menu.Captions, back = viaSettings, scale = capScale) { i ->
                // (Neon Tokyo OS: the size row steps through the sizes and leaves the panel open, so
                // the words behind it show each size as it is picked)
                if (i == CAPTION_SIZE_KEY) {
                    capScale = CAPTION_SCALES.getOrElse(CAPTION_SCALES.indexOfFirst { it.first == capScale } + 1) { CAPTION_SCALES.first() }.first
                    YtSettings.get(context).captionScale = capScale
                    capSteppedAt = System.currentTimeMillis()
                    android.util.Log.i("NeonYouTube", "caption size ${captionScaleLabel(capScale)}")
                } else { YtPlayback.selectCaption(context, i); closeMenu() }
            } }
        }
        // (Neon Tokyo OS: a size stepped while no words are on screen, between two lines or before
        // the first, shows a sample line where the words will stand, at that size, for a few seconds;
        // the size could only be judged when the video happened to speak: looks critic round 32, m-79)
        if (os && !now.shorts) {
            val sampleOn by androidx.compose.runtime.produceState(false, capSteppedAt) {
                if (capSteppedAt == 0L) return@produceState
                value = player.currentCues.cues.isEmpty()
                android.util.Log.i("NeonYouTube", "caption size sample ${if (value) "shown" else "not needed, words on screen"}")
                // (gone the moment real words come, never the two at once: both critics, round 33)
                // (in the very frame they come: for a tenth of a second and its own fade both stood there; critic round 76)
                val words = kotlinx.coroutines.CompletableDeferred<Unit>()
                val l = object : Player.Listener { override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) { if (cueGroup.cues.isNotEmpty()) words.complete(Unit) } }
                player.addListener(l)
                try { if (value) kotlinx.coroutines.withTimeoutOrNull(4_000) { words.await() } } finally { player.removeListener(l) }
                value = false
            }
            val density = androidx.compose.ui.platform.LocalDensity.current
            val screenH = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * density.density
            AnimatedVisibility(
                sampleOn && menu == Menu.Captions && captionSheetTop > 0f && captionSheetH < 0.62f * screenH,
                enter = fadeIn(tween(140)), exit = fadeOut(androidx.compose.animation.core.snap()),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                var sampleH by remember { mutableIntStateOf(0) }
                val face = remember { captionFace(context) }
                val fs = with(density) { (androidx.media3.ui.SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * 1.05f * capScale * screenH).toSp() }
                Text(
                    // (and said when captions are off, so a size picked first isn't taken for one
                    // already on screen: function critic round 34)
                    "${captionScaleLabel(capScale)}: captions look like this" + if (now.caption < 0) " \u00B7 captions are off" else "",
                    style = androidx.compose.ui.text.TextStyle(
                        color = Color.White, fontSize = fs,
                        fontFamily = face?.let { androidx.compose.ui.text.font.FontFamily(it) }
                    ),
                    modifier = Modifier
                        // (on the words' own line over the sheet, 18 dp: looks critic round 33)
                        .offset { androidx.compose.ui.unit.IntOffset(0, (captionSheetTop - sampleH - 18.dp.toPx()).toInt().coerceAtLeast(0)) }
                        .onSizeChanged { sampleH = it.height }
                        .background(Color(0xB3000000))
                        .padding(horizontal = 6.dp)
                )
            }
        }

        AnimatedVisibility(
            upNext && now.upNext.isNotEmpty(),
            enter = fadeIn(tween(160)) + slideInVertically(tween(320)) { it / 3 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomStart)
        ) {
            UpNextShelf(now.upNext) { v ->
                upNext = false
                // (OS: only the songs queued by hand after it stay queued; YouTube's own suggestions come again with it)
                if (now.songMode) YtPlayback.playInMode(context, v, if (os) now.upNext.take(now.queued).drop(now.upNext.indexOf(v) + 1) else now.upNext.dropWhile { it != v }.drop(1))
                else YtPlayback.play(context, v, emptyList(), false)
            }
        }

        if (os && browseShown) {
            WatchMore(
                now, homeRows,
                pos = { player.currentPosition },
                dur = { player.duration.takeIf { it > 0 } ?: 0L },
                shown = { browseIn.value },
                deep = deepIn,
                onDeep = { browseDeep = it },
                onPick = { v, rest ->
                    browse = false
                    controls = false
                    android.util.Log.i("YtPlayer", "browse: picked ${v.id}")
                    if (now.songMode) YtPlayback.playInMode(context, v, rest)
                    // (the videos queued by hand kept after it: function critic round 40)
                    else if (os) YtPlayback.pickVideo(context, v)
                    else YtPlayback.play(context, v, emptyList(), false)
                }
            )
        }

        // Neon Tokyo OS: the video ended; what comes next counts down at the bottom right
        now.countdown?.let { c ->
            // (over a video still playing, the count steps aside while the deck or a panel is up)
            // (and while Skip intro or the like is offered: two cards at once, looks critic round 14, m-86)
            if (os && c.early && !browseShown && !(controls || upNext || menu != null || now.asking != null)) UpNextCountdown(c, onPlay = { YtPlayback.playCountdown() }, onCancel = { YtPlayback.cancelCountdown(); controls = true }, modifier = Modifier.align(Alignment.BottomEnd))
        }

        // Neon Tokyo OS: a video that ended, as a page of its own: the next one large, counting down
        // or waiting for Play now, five more under it (or Play again and more videos with none)
        val endCount = now.countdown?.takeIf { os && !it.early }
        // (its pictures fetched in the video's last seconds, so the page comes whole: the next one's
        // still and the cards came in one by one; looks critic round 44, m-100)
        if (os) LaunchedEffect(now.video?.id) {
            while (true) {
                com.lumera.app.youtube.delayInFront(2_000)
                val d = player.duration
                if (d > 30_000 && !now.shorts && d - player.currentPosition < 16_000) break
            }
            val s = YtPlayback.state.value
            val (next, cards) = endPicks(s.countdown?.next, s.upNext)
            val loader = coil.Coil.imageLoader(context)
            (listOfNotNull(next?.let { "https://i.ytimg.com/vi/${it.id}/maxresdefault.jpg" }) + cards.mapNotNull { it.thumb?.takeIf { t -> t.isNotBlank() } }).forEach { url ->
                loader.enqueue(coil.request.ImageRequest.Builder(context).data(url).memoryCachePolicy(coil.request.CachePolicy.DISABLED).build())
            }
        }
        if (os && !browseShown && now.problem == null && (endCount != null || (now.endedAlone && now.countdown == null && !controls && menu == null)))
            YtEndPage(
                now, endCount, autoplayOff = !com.lumera.app.youtube.YtSettings.get(context).autoplay,
                onNext = { if (YtPlayback.state.value.countdown != null) YtPlayback.playCountdown() else YtPlayback.playEndNext(context) },
                onAgain = { YtPlayback.playAgain() },
                // (a stream that ended with a replay: from its start, beside what comes next; the
                // countdown hid it: function critic round 33)
                onReplay = if (now.video?.isLive == true && replayFor == now.video?.id) ({ YtPlayback.watchReplay(context) }) else null,
                onCancel = { YtPlayback.cancelCountdown() },
                // (down among the cards nothing starts by itself any more)
                onHold = { YtPlayback.touchEndCard(); if (YtPlayback.state.value.countdown?.early == false) YtPlayback.cancelCountdown() },
                onPick = { v ->
                    android.util.Log.i("NeonYouTube", "end card: picked ${v.id}")
                    YtPlayback.touchEndCard()
                    if (now.songMode) YtPlayback.playInMode(context, v, now.upNext.take(now.queued).filter { it.id != v.id }) else YtPlayback.pickVideo(context, v)
                },
                onMore = { YtPlayback.touchEndCard(); if (YtPlayback.state.value.countdown?.early == false) YtPlayback.cancelCountdown(); browse = true; controls = false },
                lit = endCardLit, inRow = endInRow
            )

        // (Neon Tokyo OS: put away while more videos are shown over it, back when they go)
        if (os && now.shorts && now.video == null && now.problem != null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ShortComing(now.problem) }
        else if (!(os && browseShown)) now.problem?.let { why -> ProblemPanel(why, now.video, upcomingAt = now.upcomingAt, onRetry = { if (os) YtPlayback.retry(context) else now.video?.let { YtPlayback.playInMode(context, it, now.upNext) } }, onNext = { YtPlayback.next(context) },
            title = now.title, channel = now.channel, onSignIn = onSignIn, onPick = { v -> YtPlayback.pickVideo(context, v) }) }
    }
}

/** How tall the side panel that shows is, for the next to begin from. */
private val panelTall = intArrayOf(0)

/** One of the player's side panels at the bottom right, sliding in from the right edge. */
@Composable
private fun BoxScope.SidePanel(visible: Boolean, swaps: Boolean = false, content: @Composable () -> Unit) {
    // (Neon Tokyo OS: one panel giving way to another is one panel that changes: the new one from the old
    // one's height, from its foot, the old rows gone first; its top hopped and the light came late; looks critic round 73)
    val os = com.lumera.app.os.NeonOs.active
    if (os) {
        AnimatedVisibility(
            visible,
            enter = if (swaps) androidx.compose.animation.expandVertically(tween(220), Alignment.Bottom) { panelTall[0].coerceIn(1, it.coerceAtLeast(1)) } else fadeIn(tween(120)) + slideInHorizontally(tween(220, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f))) { it / 12 },
            exit = if (swaps) fadeOut(tween(1)) else fadeOut(tween(120)) + slideOutHorizontally(tween(120)) { it / 16 },
            modifier = Modifier.align(Alignment.BottomEnd)
        ) {
            // (the new plate whole from the first frame, the old one gone at once: two half-clear plates let
            // the film flash through between them; looks critic round 74)
            Box(Modifier.onSizeChanged { if (visible) panelTall[0] = it.height }) { content() }
        }
        return
    }
    AnimatedVisibility(
        visible,
        enter = fadeIn(tween(160)) + slideInHorizontally(tween(300)) { it / 6 },
        exit = fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { it / 8 },
        modifier = Modifier.align(Alignment.BottomEnd)
    ) { content() }
}

/**
 * Who and what plays, at the top left, and the clock at the right: the channel's picture, the title
 * and the channel's line. On Neon Tokyo OS over the video while it opens, and with the deck.
 */
@Composable
private fun PlayerHead(now: YtNowPlaying, /** Neon Tokyo OS: the live chat has its column beside the picture, or is on its way there */ besideChat: Boolean = false, clock: () -> Clock) {
    val bareNow = animateFloatAsState(if (com.lumera.app.os.NeonOs.active && OpeningBare.value) 1f else 0f, if (OpeningBare.value) tween(200) else androidx.compose.animation.core.snap(), label = "bare")
    val bare = { bareNow.value }
    // A little night along the top, deeper in a soft pool right under the words, so they hold over
    // a bright picture and the picture's middle stays clear
    if (com.lumera.app.os.NeonOs.active) {
        // (over a picture only: on the plain night a video opens in, the pools read as a black box with an
        // edge of its own; whole-OS critic round 63)
        Box(Modifier.fillMaxWidth().height(170.dp).graphicsLayer { alpha = 1f - bare() }.background(Brush.verticalGradient(0f to Color(0x6B000000), 0.5f to Color(0x2E000000), 1f to Color.Transparent)))
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - bare() }.drawBehind {
            val c1 = androidx.compose.ui.geometry.Offset(size.width * 0.2f, size.height * 0.07f)
            // (round 40: still too light, "RICK" read through the channel line: deeper where the
            // words are, the picture's middle as clear as before)
            // (round 41: the lettering still read through: deeper where the words are, and flat, an
            // ellipse along the lines of words rather than a disc, so the picture under it shows)
            val r1 = size.width * 0.4f
            scale(1f, 0.5f, pivot = c1) {
                // (round 47: lighter, the words' own pool now carries them)
                drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.5f), 0.45f to Color.Black.copy(alpha = 0.3f), 0.78f to Color.Black.copy(alpha = 0.08f), 1f to Color.Transparent, center = c1, radius = r1), r1, c1)
            }
            // (and the time, at the other corner)
            val c5 = androidx.compose.ui.geometry.Offset(size.width - 84.dp.toPx(), 58.dp.toPx())
            val r5 = 90.dp.toPx()
            drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.45f), 0.5f to Color.Black.copy(alpha = 0.26f), 1f to Color.Transparent, center = c5, radius = r5), r5, c5)
            // (tighter and deeper while the still waits: a poster's own lettering read through)
            if (now.loading || clock().pos < 1000) {
                val c4 = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.13f)
                val r4 = size.width * 0.2f
                scale(1f, 0.55f, pivot = c4) {
                    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.7f), 0.5f to Color.Black.copy(alpha = 0.38f), 1f to Color.Transparent, center = c4, radius = r4), r4, c4)
                }
            }
        })
    }
    val edge = if (com.lumera.app.os.NeonOs.active) 56.dp else Yt.Gutter
    // (beside its chat the words stand inside the picture, 16 dp in from its corner: the channel's
    // round picture lay on the corner itself; looks critic round 45, m-107)
    val inPicture = if (besideChat) Modifier.offset(x = 16.dp, y = 10.dp) else Modifier
    Row(Modifier.padding(start = edge, top = 40.dp, end = edge), verticalAlignment = Alignment.CenterVertically) {
        val os = com.lumera.app.ui.motion.NeonMotion.enabled
        if (now.channelAvatar != null && !(os && com.lumera.app.os.NeonOs.active)) {
            AsyncImage(now.channelAvatar, null, Modifier.size(48.dp).clip(CircleShape))
            Spacer(Modifier.width(16.dp))
        } else if (os) {
            // Neon Tokyo OS: while the video's page loads, quiet shapes stand where its words will
            // be; the channel's picture keeps its place until it comes, so the title never
            // jumps over when it does (round 22: 85 px)
            val breath = loadingBreath()
            // Once the channel's name is there, its initial on its colour holds the place, so the
            // disc never reads as a hole (round 23: an empty dark disc)
            val who = now.channel.trim()
            Box(
                inPicture.size(48.dp).graphicsLayer { alpha = if (now.title.isBlank()) breath.value else 1f }.clip(CircleShape)
                    .background(
                        if (who.isEmpty()) Color.White.copy(alpha = 0.08f)
                        else androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(who), Color(0xFF0A1222), 0.45f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                // (Neon Tokyo OS: the initial only once no picture is coming, an empty dark disc
                // while one is asked or loading, so a letter never gives way to a face: looks
                // critic round 39, m-72/m-74)
                // (and at once when no face is kept: an empty disc read as a button; the face fades in over it; looks critic round 74)
                var letterOk by remember(now.video?.id, who) { mutableStateOf(!com.lumera.app.os.NeonOs.active || (now.channelAvatar == null && now.channelId?.let { ChannelPictures.of(it) } == null)) }
                if (who.isNotEmpty()) { if (letterOk) Text(who.take(1).uppercase(), style = Yt.body(20.sp, Color.White, FontWeight.SemiBold)) }
                // (the title there and no channel: YouTube's mark, not an empty disc; looks critic round 10)
                else if (now.title.isNotBlank() && !com.lumera.app.os.NeonOs.active) Icon(Icons.Rounded.PlayArrow, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(24.dp))
                // (Neon Tokyo OS: the channel's picture over its initial, so a picture slow to
                // come, or never coming, leaves the initial rather than an empty spot: looks
                // critic round 20, m-72)
                // (and with the video's details refused, the picture its channel's page already
                // found, else the artist's round picture from YouTube Music's Artists search, as
                // the channel's page has it: looks critic round 32 found a letter here while the
                // same channel's face showed on its page, m-72/m-104)
                // (a moment's empty disc, not seconds of one: the picture fades in over the letter when it comes; looks critic round 73)
                LaunchedEffect(now.video?.id, who) { delay(600); letterOk = true }
                val pic by androidx.compose.runtime.produceState<String?>(null, now.video?.id, now.channelAvatar, who) {
                    value = now.channelAvatar ?: now.channelId?.let { ChannelPictures.of(it) }
                    if (value != null) return@produceState
                    if (who.isBlank() || !com.lumera.app.os.NeonOs.active) { letterOk = true; return@produceState }
                    // (asked at once, not after 1.5 s: the details' own picture, when it comes,
                    // starts this again and wins; looks critic round 34 found the letter there
                    // for seconds)
                    // (the channel's own page asked beside the artist search, not after it, and a
                    // channel that is no artist's waits for it alone: a creator's face took 10 to
                    // 20 s; function critic round 43)
                    val ownPage: kotlinx.coroutines.Deferred<String?>? = now.channelId?.takeIf { it.startsWith("UC") }?.let { id ->
                        async { kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { com.lumera.app.youtube.YtMusicApi.channelAvatar(id) }.getOrNull() } }
                    }
                    val bare = who.substringBefore(" - Topic").trim()
                    val artistKind = who.endsWith(" - Topic") || now.music || now.songMode || now.video?.kind == com.lumera.app.youtube.YtVideo.Kind.Music
                    if (!artistKind && ownPage != null) ownPage.await()?.let { url ->
                        value = url
                        now.channelId?.let { ChannelPictures.keep(it, url) }
                        android.util.Log.i("NeonYouTube", "player: channel picture for $bare from its own page")
                        return@produceState
                    }
                    delay(250)
                    val artists = kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { com.lumera.app.youtube.YtMusicApi.searchKind(who, -4) }.getOrNull() }.orEmpty().flatMap { it.items }
                    // (by its id, or by its name only where the channel is an artist's (a Topic
                    // channel, a song): a creator sharing an artist's name got the artist's face,
                    // kept for the channel page and search too; function critic round 33)
                    val byId = artists.firstOrNull { it.id == now.channelId }
                    val artistLike = who.endsWith(" - Topic") || now.music || now.songMode || now.video?.kind == com.lumera.app.youtube.YtVideo.Kind.Music
                    val same = byId ?: artists.firstOrNull { artistLike && it.title.trim().equals(bare, ignoreCase = true) }
                    same?.thumb?.takeIf { it.isNotBlank() }?.replace(Regex("""=w\d+-h\d+"""), "=w240-h240")?.let { url ->
                        value = url
                        if (byId != null) now.channelId?.let { ChannelPictures.keep(it, url) }
                        android.util.Log.i("NeonYouTube", "player: channel picture for $bare from YouTube Music's artist")
                    }
                    // (and else YouTube's own search for the channel, its channel card of that very
                    // name: a creator, not an artist, kept its letter all session though its page
                    // had its face; looks critic round 40, m-72/m-104)
                    // (signed out only: a search asked for the account would stand in its YouTube
                    // search history; function critic round 41)
                    // (the channel's own page read signed out, its round picture with its banner,
                    // before any search: signed in, a search would stand in the account's history;
                    // function critic round 42)
                    if (value == null) now.channelId?.let { id ->
                        ownPage?.await()?.let { url ->
                            value = url
                            ChannelPictures.keep(id, url)
                            android.util.Log.i("NeonYouTube", "player: channel picture for $bare from its own page")
                        }
                    }
                    if (value == null && com.lumera.app.youtube.YtEngine.account.value == null) {
                        val found = kotlinx.coroutines.withTimeoutOrNull(8_000) { runCatching { com.lumera.app.youtube.YtEngine.search(bare).first() }.getOrNull() }.orEmpty().flatMap { it.items }
                        val chan = found.firstOrNull { it.kind == com.lumera.app.youtube.YtVideo.Kind.Channel && (it.id == now.channelId || it.channelId == now.channelId && now.channelId != null || it.title.trim().equals(bare, ignoreCase = true)) }
                        chan?.thumb?.takeIf { it.isNotBlank() }?.let { url ->
                            value = if (url.startsWith("//")) "https:$url" else url
                            // (kept for the channel only when the found card is that channel by its id:
                            // a match by name alone shows now, never saved under another's id; function
                            // critic round 41)
                            val sure = now.channelId != null && (chan.id == now.channelId || chan.channelId == now.channelId)
                            if (sure) ChannelPictures.keep(now.channelId!!, value!!)
                            android.util.Log.i("NeonYouTube", "player: channel picture for $bare from YouTube's search")
                        }
                    }
                    if (value == null) letterOk = true
                }
                // (faded in over the letter, not swapped: looks critic round 33, m-72/m-74)
                if (pic != null && com.lumera.app.os.NeonOs.active) AsyncImage(
                    coil.request.ImageRequest.Builder(LocalContext.current).data(pic).crossfade(200).build(), null,
                    Modifier.matchParentSize().clip(CircleShape), onError = { letterOk = true }
                )
            }
            Spacer(Modifier.width(16.dp))
        }
        // Neon Tokyo OS: one line for the title, and the words fade in as they arrive instead of popping
        val metaIn by animateFloatAsState(if (!os || now.views.isNotBlank() || now.published.isNotBlank()) 1f else 0f, tween(if (os) 360 else 200), label = "metaIn")
        Box(Modifier.weight(1f).then(inPicture)) {
            val titleIn by animateFloatAsState(if (!os || now.title.isNotBlank()) 1f else 0f, tween(200), label = "titleIn")
            if (os && titleIn < 1f) {
                val breath = loadingBreath()
                Column(Modifier.graphicsLayer { alpha = (1f - titleIn) * breath.value }) {
                    Box(Modifier.padding(top = 6.dp).width(420.dp).height(22.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.09f)))
                    Box(Modifier.padding(top = 12.dp).width(240.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.07f)))
                }
            }
            // (Neon Tokyo OS, round 47: the title's end stood on the poster's own lettering
            // before the video played, m-71: a pool shaped to the words, as deep at the last
            // word as at the first, reaching back under the channel's picture; deeper only
            // while the still waits, lighter once the video itself plays)
            val pool = if (com.lumera.app.os.NeonOs.active) Modifier.wordPool(
                // (round 49: deeper while the poster is up, until the video has played its
                // first second, a failed one too: "RICK" still read under the title)
                alpha = { (if (now.loading || clock().pos < 1000) 0.74f else 0.4f) * (1f - bare()) },
                // (critic round 4: the right and lower edges still read as a box's: a longer
                // feather there, out to nothing well past the last word)
                padStart = 96.dp, padEnd = 132.dp, padY = 36.dp
            ) else Modifier
            // (beside its chat the words end inside the picture they stand on, as far from its right
            // edge as they begin from its left; run 748, m-107)
            if (!os || titleIn > 0f) Column((if (besideChat) Modifier.widthIn(max = BESIDE_WIDTH - 96.dp) else Modifier).then(pool)) {
                // (dealt by Home's "Play something": which of the evening's it is; looks critic
                // round 44 found nothing saying it was picked, m-120)
                val dealt = if (os) remember(now.video?.id) { com.lumera.app.youtube.YtPlayback.eveningPlace(now.video?.id) } else null
                if (dealt != null) Text(dealt.uppercase(), style = YtType.eyebrow(11.sp, Color.White.copy(alpha = 0.78f)), maxLines = 1, modifier = Modifier.padding(bottom = 3.dp))
                CutText(if (os) playerTitle(now.title) else now.title, style = YtType.headline(if (besideChat) 22.sp else 26.sp).let { if (os) it.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 18f)) else it }, maxLines = if (os) 1 else 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = titleIn })
                val meta = listOf(now.channel, now.views, if (os) osDate(now.published) else now.published).map { if (os) it.trim() else it }.filter { it.isNotBlank() }.joinToString(if (os) "  ·  " else "  •  ")
                // the channel alone is already worth reading: dimmed only a little until the views and date come
                val metaStyle = Yt.body(15.sp, if (os) Color.White.copy(alpha = 0.92f) else Yt.Muted).let { if (os) it.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), androidx.compose.ui.geometry.Offset(0f, 1f), 12f)) else it }
                // (Neon Tokyo OS: the views and the date fade in after the channel's name, which
                // stays where it stands, never the line set again: looks critic round 36, m-72/m-74)
                if (os && now.channel.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(now.channel.trim(), style = metaStyle, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 420.dp))
                    // (and where it went on from, for the minute the deck offers Start over)
                    val from = if (now.resumedFrom > 0) "Resumed at ${formatDuration(now.resumedFrom)}" else ""
                    val facts = listOf(from, now.views, osDate(now.published)).map { it.trim() }.filter { it.isNotBlank() }.joinToString("  ·  ")
                    if (facts.isNotEmpty()) CutText("  ·  $facts", style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).graphicsLayer { alpha = if (from.isNotEmpty()) 1f else metaIn })
                }
                else CutText(meta, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = if (os) 0.8f + 0.2f * metaIn else 1f })
            }
        }
        // Neon Tokyo OS: the title ends well clear of the clock
        if (os) Spacer(Modifier.width(32.dp))
        if (!besideChat) WallClock()
    }
}

@Composable
private fun ControlDeck(
    now: YtNowPlaying,
    clock: () -> Clock,
    playing: Boolean,
    playButton: FocusRequester,
    bar: FocusRequester,
    ccButton: FocusRequester,
    gearButton: FocusRequester,
    buffering: Boolean = false,
    onPlayPause: () -> Unit,
    /** Neon Tokyo OS: OK held on Play: the frame that stands there is kept ([com.lumera.app.youtube.YtFrames]) */
    onKeep: (() -> Unit)? = null,
    onSeek: (Long) -> Unit,
    onListen: () -> Unit,
    onChannel: () -> Unit,
    onUpNext: () -> Unit,
    onCaptions: () -> Unit,
    /** Neon Tokyo OS: OK held on the subtitles' button */
    onCaptionsHeld: (() -> Unit)? = null,
    onSettings: () -> Unit,
    moreButton: FocusRequester? = null,
    onMore: (() -> Unit)? = null,
    skipChip: FocusRequester? = null
) {
    val context = LocalContext.current
    // (Neon Tokyo OS: Skip pressed, the focus goes to Undo skip, which takes the same place, and
    // back to Play when Undo skip leaves: nothing had the focus after a skip; looks critic round 19, m-88)
    val chipScope = androidx.compose.runtime.rememberCoroutineScope()
    var undoFocused by remember { mutableStateOf(false) }
    LaunchedEffect(now.skippedFrom >= 0) {
        if (now.skippedFrom < 0 && undoFocused) { undoFocused = false; delay(60); runCatching { playButton.requestFocus() } }
    }
    Box(Modifier.fillMaxSize()) {
        // OS: a deeper night under the title, so its grey line reads over a bright picture too
        // (round 22: still faint over a light picture; deeper for longer, in Neon Tokyo OS)
        // (round 27: the two nights met in the middle and the picture sat under ~85 % black; now the
        // top is at most 0.62, the middle of the picture 0.15 or less, the night deepest at the foot)
        // (round 35: the title sat on a video's own big lettering: a little deeper under the words
        // themselves, still clear by the picture's middle)
        // (deeper in the OS since round 37: the title's line stood at luma 105 over a bright video)
        // (lighter again in the OS, 2026-12-19: Adrian found the player too dark and wanted more
        // of the video seen; the words carry their own soft shadow instead)
        // (Neon Tokyo OS: the top's own shade came with the words: [PlayerHead])
        if (com.lumera.app.os.NeonOs.active) {}
        else if (com.lumera.app.ui.motion.NeonMotion.enabled) Box(Modifier.fillMaxWidth().height(260.dp).background(Brush.verticalGradient(0f to Color(0xEB000000), 0.45f to Color(0xB3000000), 1f to Color.Transparent)))
        else Box(Modifier.fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(Color(0xD9000000), Color.Transparent))))
        // (OS: the night reaches the buttons' row, so they and the times hold over a bright picture,
        // round 18's m-37)
        // (round 37: Subscribe and the buttons stood on video of luma 108: the night reaches higher)
        // (deeper while the still waits, bright and with letters of its own, than over the film: looks critic round 75)
        val still = animateFloatAsState(if (now.loading) 1f else 0f, tween(300), label = "stillShade")
        if (com.lumera.app.os.NeonOs.active) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(230.dp).drawBehind { drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.4f to Color.Black.copy(alpha = 0.14f + 0.1f * still.value), 1f to Color.Black.copy(alpha = 0.55f + 0.15f * still.value))) })
        else Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(340.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
        // Neon Tokyo OS: a soft pool of night only where the words are, under the title and channel
        // at the top left and the time at the foot, so the middle of the picture stays clear
        // (round 39: the channel's line sat on the video's own grey lettering)
        if (com.lumera.app.os.NeonOs.active) Box(Modifier.fillMaxSize().drawBehind {
            // (round 48: "0:00" and the line's dot stood on the poster's "4K" before the video
            // played: wider along the line and deeper while the still waits)
            val waitingNow = now.loading || clock().pos < 1000
            val c2 = androidx.compose.ui.geometry.Offset(size.width * 0.1f, size.height * 0.92f)
            val r2 = size.width * (if (waitingNow) 0.3f else 0.22f)
            val k2 = if (waitingNow) 0.84f else 0.66f
            scale(1f, if (waitingNow) 0.42f else 0.55f, pivot = c2) {
                drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = k2), 0.5f to Color.Black.copy(alpha = k2 * 0.48f), 1f to Color.Transparent, center = c2, radius = r2), r2, c2)
            }
            // (round 50: while the still waits a poster's lettering still read through the
            // channel's picture, its name and "0:00": a tighter pool right under each, gone once
            // the video itself plays, so the playing picture is as clear as before)
            if (waitingNow) {
                val c3 = androidx.compose.ui.geometry.Offset(size.width * 0.07f, size.height * 0.875f)
                val r3 = size.width * 0.13f
                scale(1f, 0.6f, pivot = c3) {
                    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.72f), 0.5f to Color.Black.copy(alpha = 0.4f), 1f to Color.Transparent, center = c3, radius = r3), r3, c3)
                }
            }
        })

        // Top: who and what (in a layer of its own: the glowing title is blurred once, not on
        // every frame the seek bar moves)
        // (Neon Tokyo OS: the title, its mark and the clock on the OS's keylines, as the deck below
        // is; round 37 found them 22 px outside the seek line at both ends)
        // (Neon Tokyo OS: a piece of its own, [PlayerHead]: a video opens with it alone, and the deck
        // comes up under the same words without moving them)
        if (!com.lumera.app.os.NeonOs.active) PlayerHead(now, clock = clock)

        // (Neon Tokyo OS: the same 60 dp margins as the film player's controls, round 19 measured 40 here)
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = if (com.lumera.app.os.NeonOs.active) 56.dp else Yt.Gutter, vertical = 40.dp)) {
            val osDeck = com.lumera.app.ui.motion.NeonMotion.enabled
            // (Neon Tokyo OS: while the scrub picture shows, the buttons under it fade away: looks
            // critic round 5 saw the picture over Subscribe and Play)
            var scrubShown by remember { mutableStateOf(false) }
            val deckAway by animateFloatAsState(if (scrubShown && osDeck) 0f else 1f, tween(160), label = "deckAway")
            // Three groups as in YouTube's TV player (Neon Tokyo OS: above the line, as in the OS player, so
            // the line and its times sit low on the picture): the channel at the left, play in the middle,
            // what you do with the video (and its settings) at the right
            // (OS: the focused button's name is the only thing between the buttons and the line, so
            // the deck sits just over it: round 33 found it floating mid-picture, a band under it)
            val deck: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().graphicsLayer { alpha = deckAway }.padding(top = if (osDeck) 0.dp else 18.dp, bottom = if (osDeck) 6.dp else 0.dp)) {
                // Neon Tokyo OS: the channel's chips fade in when the channel is known instead of popping
                val chipsIn by animateFloatAsState(if (!osDeck || now.channelId != null) 1f else 0f, tween(200), label = "chipsIn")
                // (Neon Tokyo OS: Channel and Follow keep their places on the deck's centre line, and
                // a chip of the moment (Skip intro, Undo skip, Go live, Start over, Play next now)
                // stands in its own row just over them: it took Follow's place while the part ran,
                // so the buttons changed under the thumb, and the pills sat 7 px under the discs'
                // centre; looks critic round 21, m-74/m-87/m-88)
                val behindLive by remember { derivedStateOf { clock().behindLive > 20_000 } }
                val early = osDeck && now.countdown?.early == true
                val moments: @Composable () -> Unit = {
                    // Neon Tokyo OS: a video that went on from where it was left, from its start
                    // (for the first minute; function critic round 13)
                    // (each with its own small mark, as Skip intro has: looks critic round 40 found the
                    // marks on one chip of the moment only, m-86/m-88/m-97)
                    if (osDeck && now.resumedFrom > 0) TextChip("Start over", icon = Icons.Rounded.Replay) { YtPlayback.startOver() }
                    // Neon Tokyo OS: a SponsorBlock skip taken back, for a while after it
                    if (osDeck && now.skippedFrom >= 0) TextChip(
                        "Undo skip", icon = Icons.AutoMirrored.Rounded.Undo,
                        modifier = (if (skipChip != null && now.asking == null) Modifier.focusRequester(skipChip) else Modifier).onFocusChanged { undoFocused = it.isFocused }
                    ) { YtPlayback.undoSkip() }
                    // Neon Tokyo OS: an offered segment playing now
                    // (with the pill's own mark: the two read as different things; looks critic round 23, m-86/m-87)
                    now.asking?.let { a -> if (osDeck) TextChip("Skip " + askName(a.category), lit = true, icon = Icons.Rounded.SkipNext, modifier = if (skipChip != null) Modifier.focusRequester(skipChip) else Modifier) {
                        YtPlayback.skipAsked()
                        // (asked again until Undo skip has it: the one ask at 90 ms could come before
                        // the chip took the requester, and the white focus was gone; looks critic round 26, m-88)
                        if (skipChip != null) chipScope.launch { repeat(8) { delay(if (it == 0) 90L else 70L); if (undoFocused) return@launch; runCatching { skipChip.requestFocus() } } }
                    } }
                    // Neon Tokyo OS: a live video watched from behind its edge goes back to it
                    if (osDeck && now.video?.isLive == true && behindLive) TextChip("Go live", lit = true, icon = Icons.Rounded.FiberManualRecord) { YtPlayback.goLive() }
                    // Neon Tokyo OS: the next video counting down over this one's end, played now
                    // from the deck too (its card steps aside while the deck shows; function critic
                    // round 11 found no way to it but Next)
                    // (the one notice of it: what comes, and when; the line under the times said it again; looks critic round 75)
                    if (early) {
                        val cd = now.countdown
                        val left by remember(cd) { derivedStateOf { clock().pos; if (cd == null) 0L else kotlin.math.ceil((cd.at - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L) / 1000.0).toLong().coerceAtLeast(1L) } }
                        val name = cd?.next?.title?.let { playerTitle(it) }.orEmpty().let { if (it.length > 30) it.take(29).trimEnd() + "\u2026" else it }
                        TextChip((if (name.isBlank()) "Play next now" else "Play next: $name") + "  \u00B7  $left s", lit = true, icon = Icons.Rounded.PlayArrow) { YtPlayback.playCountdown() }
                    }
                }
                val apart = com.lumera.app.os.NeonOs.active && osDeck
                // (the chips of the moment are never held back for the channel: with no channel known
                // they were drawn unseen yet took the focus, so OK skipped a part no one saw;
                // function critic round 28)
                if (apart) Row(
                    Modifier.align(Alignment.TopStart).layout { m, c ->
                        val p = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                        layout(p.width, 0) { p.place(0, -p.height - 14.dp.roundToPx()) }
                    },
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) { moments() }
                Row(Modifier.align(Alignment.CenterStart).then(if (apart) Modifier.offset(y = (-5).dp) else Modifier).graphicsLayer { alpha = chipsIn }, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Neon Tokyo OS: while a chip of the moment shows (Skip intro, Undo skip, Go live) the
                    // Subscribe chip steps aside: three chips ran into Previous (run 352's m-84)
                    val extras = if (!osDeck || apart) 0 else listOf(now.skippedFrom >= 0, now.asking != null, now.video?.isLive == true && behindLive, early, now.resumedFrom > 0).count { it }
                    // (Neon Tokyo OS: a live video's chat on the deck itself, in Subscribe's place, the
                    // stream's own thing to turn on: it was two steps away in More; the channel's page
                    // still subscribes)
                    // (and kept beside one other chip, Go live, in Channel's place then: function critic
                    // round 17 found it gone as soon as the viewer fell behind the edge)
                    // (a finished stream's replay too: function critic round 22 found its chat with no chip)
                    val chatChip = osDeck && (now.video?.isLive == true || chatIsReplay(now)) && now.chatKey != null
                    if (now.channelId != null && extras < 2 && !(chatChip && extras == 1)) TextChip(osEn("Kanal", "Channel")) { onChannel() }
                    if (chatChip && extras < 2) TextChip(if (chatShown(now)) "Hide chat" else "Show chat") {
                        toggleChat(context, now)
                        android.util.Log.i("YtPlayer", "${if (chatIsReplay(now)) "chat replay" else "live chat"} ${if (chatShown(now)) "on" else "off"} from the deck")
                    }
                    else if (now.channelId != null && extras == 0) TextChip(if (osDeck && com.lumera.app.youtube.YtEngine.account.value == null) (if (now.subscribed) "Following" else "Follow") else if (now.subscribed) osEn("Prenumererar", "Subscribed") else osEn("Prenumerera", "Subscribe"), lit = !now.subscribed && !osDeck) { YtPlayback.toggleSubscribe() }
                    if (!apart) moments()
                }
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(if (osDeck) 24.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    val onNext = remember { mutableStateOf(false) }
                    DeckButton(Icons.Rounded.SkipPrevious, osEn("Föregående", "Previous")) { YtPlayback.previousOnScreen(context) }
                    // (stood paused a while, which is when one looks at the picture: what holding it does, the first times)
                    val settings = remember { com.lumera.app.youtube.YtSettings.get(context) }
                    var telling by remember { mutableStateOf(false) }
                    var onPlay by remember { mutableStateOf(false) }
                    if (onKeep != null) LaunchedEffect(playing, onPlay) {
                        telling = false
                        if (playing || !onPlay || settings.frameHints >= FrameKeeper.TOLD || com.lumera.app.youtube.YtFrames.now().isNotEmpty()) return@LaunchedEffect
                        delay(1_500)
                        telling = true
                        settings.frameHints++
                    }
                    DeckButton(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (playing) osEn("Pausa", "Pause") else if (telling) "Play  \u00B7  hold to keep this frame" else osEn("Spela", "Play"), big = true, requester = playButton, busy = buffering && osDeck,
                        // (held: what it says it does is done, and held once more lets it go; looks critic round 80)
                        onHold = onKeep?.let { k -> { telling = false; k() } }, onLit = if (onKeep != null) ({ onPlay = it }) else null, onClick = onPlayPause
                    )
                    // (rested on, its streams are asked for: a press on it mid-video began from nothing; critic round 77)
                    DeckButton(Icons.Rounded.SkipNext, osEn("Nästa", "Next"), onLit = { onNext.value = it }) { YtPlayback.nextOnScreen(context) }
                    val nextId = now.upNext.firstOrNull()
                    if (com.lumera.app.os.NeonOs.active && onNext.value && nextId != null) LaunchedEffect(nextId.id) { restThenWarm(nextId, rest = 120) }
                }
                // (Neon Tokyo OS: what you do with the video on slightly smaller discs, so a clear gap
                // keeps them apart from Previous/Play/Next: run 375 had Like 12 px from Next)
                val side: androidx.compose.ui.unit.Dp? = if (osDeck) 46.dp else null
                // Neon Tokyo OS: after ten in the evening (and while it runs) the sleep timer beside
                // Previous, one press from the picture: OK steps through 15, 30, 45, 60 min and the end
                // (gap critic, 25 Dec: it stood three presses down in the settings; a sixth disc at the
                // right stood on top of Next, run 748)
                if (osDeck && !now.shorts) {
                    val sleep by YtPlayback.sleep.collectAsState()
                    if (sleep != null || remember { com.lumera.app.youtube.YtNight.bedtime() }) Box(Modifier.align(Alignment.Center).offset(x = (-155).dp)) {
                        DeckButton(Icons.Rounded.Bedtime, sleepLabel(sleep).replace(": ", "  \u00B7  "), lit = sleep != null, disc = side) { YtPlayback.sleepNext() }
                    }
                }
                Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(if (osDeck) 12.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    DeckButton(if (now.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (now.liked) osEn("Gillad", "Liked") else osEn("Gilla", "Like"), lit = now.liked, disc = side) { YtPlayback.toggleLike() }
                    // (what it does in its own words: "Listen" alone was never pressed; gap critic, 25 Dec)
                    DeckButton(Icons.Rounded.Headphones, osEn("Lyssna", "Sound only"), disc = side, onClick = onListen)
                    // Neon Tokyo OS: the subtitles button's place is held from the first frame, so the
                    // buttons beside it never shift when the video's subtitles become known
                    val ccIn by animateFloatAsState(if (now.captions.isNotEmpty()) 1f else 0f, tween(200), label = "ccIn")
                    // With no subtitles yet the button shows, quiet and out of reach, so the row has no hole
                    // (laid out as the buttons are, its unseen name under it, so it sits on their line)
                    if (osDeck && now.captions.isEmpty()) Column(Modifier.width(46.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        // (the buttons' own dark disc and fine edge, only fainter: round 38 read a
                        // grey wash disc as a button of another kind)
                        Box(
                            Modifier.size(46.dp).graphicsLayer { alpha = 0.5f }.clip(CircleShape).drawBehind {
                                drawCircle(Color(0x99101318))
                                drawCircle(Color.White.copy(alpha = 0.18f), size.minDimension / 2f - 0.5.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.ClosedCaptionOff, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(26.dp))
                        }
                        Text(
                            osEn("Undertexter", "Captions"),
                            style = Yt.body(if (com.lumera.app.ui.motion.NeonMotion.enabled) 13.sp else 11.sp, Yt.Text), maxLines = 1, softWrap = false,
                            modifier = Modifier.wrapContentWidth(Alignment.CenterHorizontally, unbounded = true).padding(top = if (com.lumera.app.ui.motion.NeonMotion.enabled) 12.dp else 6.dp).graphicsLayer { alpha = 0f }
                        )
                    }
                    if (now.captions.isNotEmpty()) Box(Modifier.graphicsLayer { alpha = if (osDeck) ccIn else 1f }) {
                        DeckButton(
                            if (now.caption >= 0) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                            if (now.caption >= 0) osEn("Undertexter på", "Captions on") else osEn("Undertexter", "Captions"), lit = now.caption >= 0, requester = ccButton, disc = side, onHold = onCaptionsHeld, onClick = onCaptions
                        )
                    }
                    // the gear, as on YouTube: quality, speed and subtitles; what plays now on a small badge
                    DeckButton(
                        Icons.Rounded.Settings, osEn("Inställningar", "Settings"), lit = now.qualityPick > 0 || now.speed != 1f, requester = gearButton, disc = side,
                        // (what quality it is stands in the sheet: a number nobody can press here; critic round 76)
                        badge = if (now.speed != 1f) speedLabel(now.speed) else if (osDeck) null else now.playingQuality?.let { if (it.height >= 2160) it.label.removeSuffix("60").removeSuffix(" HDR").removeSuffix("60") else "${it.height}" },
                        onClick = onSettings
                    )
                    // Neon Tokyo OS: what else you do with the video, as YouTube's "More": thumbs
                    // down, save, description, chapters, comments
                    if (osDeck && onMore != null) DeckButton(Icons.Rounded.MoreHoriz, "More", lit = false /* (a lit dot under More said nothing it could explain: looks critic round 6; the menu shows what is on) */, requester = moreButton, disc = side, onClick = onMore)
                }
            } }
            if (osDeck) deck()
            val chapter by remember(now.chapters) { derivedStateOf { now.chapters.lastOrNull { it.startMs <= clock().pos } } }
            // Neon Tokyo OS: the chapter line keeps its place (empty) so the bar never moves when it arrives
            // (white, semibold, on a soft shadow: muted lavender over bright water could not be
            // read; looks critic round 14, m-98)
            if (osDeck && now.chapters.isNotEmpty()) CutText(
                chapter?.title ?: "",
                style = Yt.body(15.sp, Color.White.copy(alpha = 0.88f), FontWeight.SemiBold).copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.7f), androidx.compose.ui.geometry.Offset(0f, 1f), 14f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 8.dp)
            )
            else chapter?.let { chapter -> Text(chapter.title, style = Yt.body(15.sp, Yt.Muted, FontWeight.Medium), modifier = Modifier.padding(bottom = 8.dp)) }
            SeekBar(clock, now.chapters, now.segments, bar, playButton, onSeek, onPlayPause, now.storyboard) { scrubShown = it }
            // Down from the buttons opens Härnäst: a quiet hint of it under them, tappable on a phone remote
            // Neon Tokyo OS: the hint's line is held from the first frame and fades in, so nothing above it jumps
            val hintIn by animateFloatAsState(if (now.upNext.isNotEmpty()) 1f else 0f, tween(200), label = "hintIn")
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // Whole seconds: the text changes once a second, not on every clock read
                // (Neon Tokyo OS: while scrubbing, the time where it will land, as the knob and the
                // picture over it show: looks critic round 8 found 1:21 under a picture at 1:31)
                // (but with the picture's bubble over the knob saying the target, the foot keeps the
                // time the video is at, as YouTube's TV app does: blanked, the slot read as missing;
                // looks critic round 30, m-74)
                val bubbleUp = androidx.compose.runtime.rememberUpdatedState(osDeck && scrubShown)
                val shownPos by remember { derivedStateOf { formatDuration((scrubTarget.longValue.takeIf { it >= 0 && !bubbleUp.value } ?: clock().pos).coerceAtLeast(1)) } }
                // Neon Tokyo OS: the length's place is held ("--:--") until the video tells it
                val shownDur by remember { derivedStateOf { clock().dur.let { if (it <= 0 && osDeck) "--:--" else formatDuration(it) } } }
                // (Neon Tokyo OS: while the picture over the knob shows, its bubble says the time:
                // this one rests, so the time isn't said twice; looks critic round 16, m-74)
                val timeAlpha by animateFloatAsState(if (bubbleUp.value) 0.35f else 1f, tween(80), label = "timeAlpha")
                // (how wide the two times are, so Up next stands on the screen's middle whatever they
                // say: between "0:19" and "1:02:33" it stood off it; looks critic round 45, m-120)
                val timeW = remember { androidx.compose.runtime.mutableIntStateOf(0) }
                val lengthW = remember { androidx.compose.runtime.mutableIntStateOf(0) }
                Text(shownPos, style = Yt.body(14.sp, Yt.Text).let { if (osDeck) it.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 12f)) else it }, modifier = Modifier.onSizeChanged { timeW.intValue = it.width }.graphicsLayer { alpha = timeAlpha })
                // (Neon Tokyo OS: the green under the bar named, the part still to come or playing:
                // whole-OS critic round 55 found the band with no word for it, m-86)
                val bandName by remember(now.segments) {
                    // (only the part playing, or one starting within ten seconds, and only a part the
                    // bar draws: looks critic round 18 found a part named far off, or not drawn, m-76/m-96)
                    derivedStateOf {
                        val p = clock().pos
                        val d = clock().dur
                        now.segments.firstOrNull { s ->
                            s.endMs > p && s.startMs <= p + 10_000L && s.endMs - s.startMs >= 1_000L &&
                                (d <= 0L || (s.endMs - s.startMs) * 1_000L / d >= 3L)
                        }?.let { askName(it.category).replaceFirstChar { c -> c.uppercase() } }
                    }
                }
                // (laid out at no width of its own: Up next stays in the middle of the line, run 557
                // had it pushed half the label's width to the right, m-86)
                if (osDeck) bandName?.let { name ->
                    Row(
                        Modifier.layout { m, c ->
                            val p = m.measure(c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
                            layout(0, p.height) { p.place(0, 0) }
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(Modifier.width(14.dp))
                        Box(Modifier.size(width = 12.dp, height = 3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.55f)))
                        Spacer(Modifier.width(6.dp))
                        // (white and semibold, the band's own name: looks critic round 15)
                        Text(name, style = Yt.body(13.sp, Yt.Text, FontWeight.SemiBold).copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 12f)), maxLines = 1)
                    }
                }
                Spacer(Modifier.weight(1f))
                // Neon Tokyo OS: Up next between the times, on their line, so the buttons and the line
                // sit as low as the film player's (critic round 32: the deck floated mid-picture over
                // faces with a dead band under it)
                // (the next video counting down over this one's end keeps counting here while the
                // deck hides its card: critic round 4)
                val earlyLeft by remember(now.countdown) {
                    // (from the countdown's own end and rounded up, as the card counts: the chip read
                    // one second under the card beside it; looks critic round 34. The clock read
                    // keeps it ticking.)
                    derivedStateOf {
                        val cd = now.countdown
                        if (cd?.early == true) { clock().pos; kotlin.math.ceil((cd.at - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L) / 1000.0).toLong().coerceAtLeast(1L) } else -1L
                    }
                }
                // (Neon Tokyo OS: counting down, the next video's own picture leads the line, so what
                // comes is seen and not only read while the deck hides the card: looks critic round 14)
                val nextThumb = now.countdown?.next?.thumb?.takeIf { earlyLeft >= 0 && it.isNotBlank() }
                if (osDeck) Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // (8 dp lower, clear of the scrub thumb's halo over the line: looks critic round 19, m-74)
                    modifier = Modifier.padding(top = 8.dp).widthIn(max = 500.dp)
                        .graphicsLayer { alpha = if (earlyLeft >= 0) 0f else hintIn; translationX = (lengthW.intValue - timeW.intValue) / 2f }
                        // (the dark glass of the deck's Channel and Follow pills, rimmed, the words in
                        // full white: pale white at 10 % was the deck's least readable words over
                        // bright water; looks critic round 39, m-96)
                        .clip(RoundedCornerShape(50)).background(Color(0x99101318))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(50))
                        // (one height with or without the next video's picture, so the deck doesn't
                        // jump as the count begins: looks critic round 15)
                        .height(30.dp)
                        .padding(start = if (nextThumb != null) 4.dp else 16.dp, end = 16.dp)
                        .focusProperties { canFocus = false }
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = now.upNext.isNotEmpty(), onClick = onUpNext)
                ) {
                    if (nextThumb != null) {
                        AsyncImage(nextThumb, null, contentScale = ContentScale.Crop, modifier = Modifier.size(width = 40.dp, height = 23.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.08f)))
                        Spacer(Modifier.width(10.dp))
                    }
                    CutText(
                        // (and names what comes: critic round 4 read a count to nothing)
                        if (earlyLeft >= 0) "▾  ${nextWord(now.countdown?.next)} in $earlyLeft s" + (now.countdown?.next?.title?.let { playerTitle(it) }?.takeIf { it.isNotBlank() }?.let { "  \u00b7  $it" } ?: "") else osEn("▾  Härnäst", "▾  Up next"),
                        style = Yt.body(15.sp, Color.White, FontWeight.Medium)
                    )
                }
                if (osDeck) Spacer(Modifier.weight(1f))
                // (Neon Tokyo OS: the length as white as the time beside it, a little quieter;
                // round 48 read a grey "--:--" as greyed out)
                // (Neon Tokyo OS: behind a live video's edge, by how much; whole seconds, so the
                // words change once a second rather than at every clock read)
                val liveLabel by remember { derivedStateOf { clock().behindLive.takeIf { it > 20_000 }?.let { "LIVE  ·  −${formatDuration(it)}" } ?: "LIVE" } }
                // (the badge every other LIVE is, not red words on the night, which read at 3:1; how far
                // behind it stands beside, the badge grey then; looks critic round 66, m-118)
                if (osDeck && now.video?.isLive == true) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.onSizeChanged { lengthW.intValue = it.width }) {
                    val behind = liveLabel.substringAfter("·  ", "")
                    if (behind.isNotEmpty()) Text(behind, style = Yt.body(14.sp, Color.White.copy(alpha = 0.86f)).copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 12f)), modifier = Modifier.padding(end = 10.dp))
                    Text("LIVE", style = YtType.eyebrow(11.sp, Color.White), modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (behind.isEmpty()) Yt.Red else Color(0xCC3A3D48)).padding(horizontal = 7.dp, vertical = 2.dp))
                }
                else Text(if (now.video?.isLive == true) liveLabel else shownDur, style = Yt.body(14.sp, if (now.video?.isLive == true) Yt.Red else if (osDeck) Color.White.copy(alpha = 0.8f) else Yt.Muted).let { if (osDeck) it.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 1f), 12f)) else it }, modifier = Modifier.onSizeChanged { lengthW.intValue = it.width })
            }
            if (!osDeck) deck()
            if (now.upNext.isNotEmpty() && !osDeck) {
                Text(
                    osEn("▾  Härnäst", "▾  Up next"),
                    style = if (osDeck) Yt.body(16.sp, Color.White.copy(alpha = 0.86f), FontWeight.Medium) else Yt.body(13.sp, Yt.Muted, FontWeight.Medium),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        // the capsule and its words fade in together (the glass alone showed as an empty pill)
                        .graphicsLayer { alpha = if (osDeck) hintIn else 1f }
                        // clear of the focused button's name above it (outside the capsule, which hugs its words)
                        .padding(top = if (osDeck) 18.dp else 14.dp)
                        // OS: a small glass capsule, so it reads as a way on and not a caption
                        .then(if (osDeck) Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 16.dp, vertical = 5.dp) else Modifier)
                        .focusProperties { canFocus = false }
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = now.upNext.isNotEmpty(), onClick = onUpNext)
                )
            }
        }
    }
}

@Composable
internal fun WallClock(size: androidx.compose.ui.unit.TextUnit = 22.sp) {
    var time by remember { mutableStateOf("") }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        // Neon Tokyo OS: the clock as Home shows it
        val f = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (true) { time = if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.osClock(context) else f.format(Date()); com.lumera.app.youtube.delayInFront(15_000) }
    }
    Text(time, style = YtType.headline(size))
}

/**
 * The seek bar. Chapters cut small gaps in it, SponsorBlock's segments glow green, and while it has
 * focus Left and Right scrub, faster the longer they are held.
 */
@Composable
private fun SeekBar(
    clock: () -> Clock,
    chapters: List<YtChapter>,
    segments: List<YtSegment>,
    requester: FocusRequester,
    playButton: FocusRequester,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    storyboard: com.lumera.app.youtube.YtStoryboard? = null,
    onPreview: (Boolean) -> Unit = {}
) {
    // (the line the deck opens on, by an arrow over the film, is lit from its first frame; looks critic round 77)
    val lead = LocalDeckLead.current === requester
    var focused by remember { mutableStateOf(lead) }
    val had = remember { booleanArrayOf(false) }
    if (lead) LaunchedEffect(Unit) { delay(600); if (!had[0]) focused = false }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "bar")
    // Neon Tokyo OS: while scrubbing, the picture at the place it will land, over the knob, from
    // YouTube's own thumbnails along the video; it goes a moment after the last press
    var previewAt by remember { mutableLongStateOf(-1L) }
    var previewKey by remember { mutableIntStateOf(0) }
    var barWidth by remember { mutableIntStateOf(0) }
    LaunchedEffect(previewKey) {
        if (previewKey == 0) return@LaunchedEffect
        // (longer on a CI box holding the controls: its slow screen grab came after the picture had
        // gone, runs 493 and 517)
        delay(if (controlsHoldForTest > 0) 8_000 else 2_000)
        previewAt = -1L
        if (com.lumera.app.os.NeonOs.active) android.util.Log.i("YtPlayer", "scrub: picture gone after the last press")
    }
    LaunchedEffect(focused) {
        if (!focused && previewAt >= 0) {
            previewAt = -1L
            // (run 548's shot had neither the picture nor its time a second after the press: say when the bar lost the focus)
            if (com.lumera.app.os.NeonOs.active) android.util.Log.i("YtPlayer", "scrub: picture gone, the bar lost the focus")
        }
    }
    // (Neon Tokyo OS: the time under the bar follows it too)
    LaunchedEffect(previewAt) { if (com.lumera.app.os.NeonOs.active) scrubTarget.longValue = previewAt }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { scrubTarget.longValue = -1L } }
    // (the buttons give way to the picture once there is one: they went at the press, and for five frames
    // nothing at all stood over the line; looks critic round 79)
    var pictured by remember { mutableStateOf(!com.lumera.app.os.NeonOs.active) }
    if (previewAt < 0 && com.lumera.app.os.NeonOs.active) SideEffect { pictured = false }
    val previewing = previewAt >= 0 && (pictured || storyboard == null)
    LaunchedEffect(previewing) { onPreview(previewing) }
    // (and the pictures round where it is are fetched as the line gets the focus)
    if (com.lumera.app.os.NeonOs.active && storyboard != null) {
        val ahead = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(focused, storyboard) {
            if (!focused) return@LaunchedEffect
            delay(120)
            val here = clock().pos
            listOf(here + 10_000L, here + 90_000L, here - 60_000L).filter { it >= 0 }.mapNotNull { storyboard.at(it)?.url }.distinct().take(2).forEach { u ->
                coil.Coil.imageLoader(ahead).enqueue(coil.request.ImageRequest.Builder(ahead).data(u).allowHardware(false).build())
            }
        }
    }
    fun scrub(by: Long) {
        // (read before the seek, which moves the clock itself: the first step told ten seconds too many; looks critic round 80)
        val was = clock().pos
        onSeek(by)
        if (storyboard == null) {
            // (run 395's scrub shot had no picture over the bar: say why when there is none)
            if (!com.lumera.app.os.NeonOs.active) return
            android.util.Log.i("YtPlayer", "scrub: no storyboard, the time alone over the knob")
        }
        val c = clock()
        val from = if (previewAt >= 0) previewAt else if (com.lumera.app.os.NeonOs.active) was else c.pos
        previewAt = (from + by).coerceIn(0L, c.dur.coerceAtLeast(0L))
        previewKey++
        if (com.lumera.app.os.NeonOs.active && storyboard != null) android.util.Log.i("YtPlayer", "scrub: picture at ${previewAt / 1000} s of ${c.dur / 1000} s, ${storyboard.at(previewAt)?.url?.let { "sheet ready" } ?: "no sheet for it"}")
    }
    Box(Modifier.fillMaxWidth().onSizeChanged { barWidth = it.width }) {
    val at = previewAt
    if (storyboard != null && at >= 0 && barWidth > 0) {
        val dur = clock().dur.coerceAtLeast(1)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val pw = with(density) { ScrubW.roundToPx() }
        val x = ((barWidth * (at.toFloat() / dur)).toInt() - pw / 2).coerceIn(0, (barWidth - pw).coerceAtLeast(0))
        // (laid out at no size of its own: the bar never moves when it comes)
        ScrubPreview(storyboard, at, onPicture = { pictured = true }, modifier = Modifier.layout { m, _ ->
            val p = m.measure(androidx.compose.ui.unit.Constraints())
            layout(0, 0) { p.place(x, -p.height - 14.dp.roundToPx()) }
        })
    }
    // (Neon Tokyo OS: a video with no thumbnails along it still says, over the knob, where the
    // scrub will land: looks critic round 12 wanted the time by the knob, not only at the bar's end)
    else if (storyboard == null && at >= 0 && barWidth > 0) {
        val dur = clock().dur.coerceAtLeast(1)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val bw = with(density) { 84.dp.roundToPx() }
        val x = ((barWidth * (at.toFloat() / dur)).toInt() - bw / 2).coerceIn(0, (barWidth - bw).coerceAtLeast(0))
        Box(
            Modifier.layout { m, _ ->
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixedWidth(bw))
                layout(0, 0) { p.place(x, -p.height - 12.dp.roundToPx()) }
            }.clip(RoundedCornerShape(10.dp)).background(Color(0xE616161C)).border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp)).padding(vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) { Text(formatDuration(at.coerceAtLeast(1)), style = Yt.body(15.sp, Yt.Text, FontWeight.Medium)) }
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(22.dp)
            .focusRequester(requester)
            .onFocusChanged { if (it.isFocused) had[0] = true; if (it.isFocused || had[0] || !lead) focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val r = e.nativeKeyEvent.repeatCount
                val step = when { r > 20 -> 60_000L; r > 8 -> 30_000L; else -> 10_000L }
                when (e.key) {
                    Key.DirectionLeft -> { scrub(-step); true }
                    Key.DirectionRight -> { scrub(step); true }
                    Key.DirectionCenter, Key.Enter -> { onPlayPause(); true }
                    else -> false
                }
            }
            // straight to play in the middle, not to whichever button sits closest (down; in Neon
            // Tokyo OS the buttons sit above the line, so up, and down goes on to Up next)
            .focusProperties { if (com.lumera.app.ui.motion.NeonMotion.enabled) up = playButton else down = playButton }
            .focusable()
    ) {
        // The clock is read while drawing: the bar moves without recomposing anything
        val c = clock()
        val dur = c.dur.coerceAtLeast(1)
        val h = (4 + 4 * lit).dp.toPx()
        val y = size.height / 2 - h / 2
        val r = CornerRadius(h / 2)
        drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, h), r)
        drawRoundRect(Color.White.copy(alpha = 0.32f), Offset(0f, y), Size(size.width * (c.buffered.toFloat() / dur).coerceIn(0f, 1f), h), r)
        // (Neon Tokyo OS: while scrubbing, the knob stands where the picture over it is, not where
        // the player has got to yet)
        val shownAt = if (com.lumera.app.os.NeonOs.active && previewAt >= 0) previewAt else c.pos
        val played = size.width * (shownAt.toFloat() / dur).coerceIn(0f, 1f)
        // what has played glows like neon, deep red at the start, brighter where it is now
        drawRoundRect(Yt.RedGlow, Offset(0f, y - h * 0.6f), Size(played, h * 2.2f), CornerRadius(h * 1.1f), alpha = 0.16f)
        drawRoundRect(Brush.horizontalGradient(listOf(Yt.RedDeep, Yt.RedGlow), endX = played.coerceAtLeast(1f)), Offset(0f, y), Size(played, h), r)
        // (on the track only: SponsorBlock's times can run past the video's end, and run 395's green
        // ran out past the bar to the screen's edge)
        segments.forEach { s ->
            if (s.startMs >= dur) return@forEach
            val x0 = (size.width * (s.startMs.toFloat() / dur)).coerceIn(0f, size.width)
            val x1 = (size.width * (s.endMs.toFloat() / dur)).coerceIn(0f, size.width)
            // (Neon Tokyo OS: a part under a second, or too narrow to read, not drawn: looks critic
            // round 17 found a stray 2 px green tick at the bar's start, m-87/88/95)
            if (com.lumera.app.os.NeonOs.active && (s.endMs - s.startMs < 1_000L || x1 - x0 < 4.dp.toPx())) return@forEach
            if (com.lumera.app.os.NeonOs.active) {
                // Neon Tokyo OS: a skipped part is a thin green band under the line, and a tint on
                // the line only where it is still to play: the played part stays YouTube's red
                // (looks critic round 8 found the green repainting the played bar)
                // (the band alone: a tint on the line as well drew the part twice; looks critic round 15, m-87)
                // (the part on the track itself, a light tint where it is still to play, cut off by
                // a fine gap at each end: green appeared nowhere else, and a second line under the
                // bar read as another bar; looks critic round 20, m-87)
                // (striped, not a flat tint, so it never reads as the buffer's lighter grey, and
                // its end gaps only where it is still to play: once played they were dark notches in
                // the red; looks critic round 21, m-87/m-88)
                val from = maxOf(x0, played)
                if (x1 > from) clipRect(from, y, x1, y + h) {
                    drawRect(Color.White.copy(alpha = 0.22f), Offset(from, y), Size(x1 - from, h))
                    val step = 4.dp.toPx()
                    var sx = from - h
                    while (sx < x1) {
                        drawLine(Color.White.copy(alpha = 0.8f), Offset(sx, y + h), Offset(sx + h, y), strokeWidth = 1.5.dp.toPx())
                        sx += step
                    }
                }
                val gap = 2.dp.toPx()
                if (x0 > played) drawRect(Color(0xFF07080C), Offset(x0 - gap / 2, y - 1f), Size(gap, h + 2f))
                if (x1 > played) drawRect(Color(0xFF07080C), Offset(x1 - gap / 2, y - 1f), Size(gap, h + 2f))
            } else drawRect(Yt.Sponsor.copy(alpha = 0.9f), Offset(x0, y), Size((x1 - x0).coerceAtLeast(2f).coerceAtMost(size.width - x0), h))
        }
        chapters.drop(1).forEach { c ->
            // (none past the line's end: a chapter list longer than the video it came with)
            if (c.startMs >= dur) return@forEach
            val x = size.width * (c.startMs.toFloat() / dur)
            drawRect(Color.Black, Offset(x - 1.5f, y - 1f), Size(3f, h + 2f))
        }
        val knob = (6 + 5 * lit).dp.toPx()
        drawCircle(Yt.RedGlow, knob * 2.1f, Offset(played, size.height / 2), alpha = 0.18f + 0.12f * lit)
        drawCircle(Yt.GlowCore, knob, Offset(played, size.height / 2))
    }
    }
}

/**
 * Neon Tokyo OS: one subtitle line too long for [fits] characters, broken at the space nearest its
 * middle (two even lines), or as it was: lines as sent, ones that fit, and ones longer than two.
 * Near the middle, a break after a comma or a full stop, or before "and", "but", "that", wins over
 * the exact middle, and a line never ends on "the", "a", "to" and their kind, as subtitlers break
 * (looks critic round 39 found a caption cut between a word and its article).
 */
internal fun balancedLine(text: String, fits: Int): String {
    if (fits < 12 || '\n' in text) return text
    val flat = text.trim()
    if (flat.length <= fits || flat.length > fits * 3) return text
    return evenLines(flat) { it.length <= fits } ?: text
}

/** [flat] on two even lines, or three, each of which [holds]; null when no break does it. */
private fun evenLines(flat: String, holds: (String) -> Boolean): String? {
    val spaces = flat.indices.filter { flat[it] == ' ' }
    val n = flat.length
    spaces.filter { holds(flat.substring(0, it)) && holds(flat.substring(it + 1)) }
        .minByOrNull { breakCost(flat, it, n / 2) }?.let { return flat.substring(0, it) + "\n" + flat.substring(it + 1) }
    // (Neon Tokyo OS: past two lines' worth, three even lines, never two long ones over a short
    // third: looks critic round 15 found the large captions so)
    for (c0 in spaces.filter { holds(flat.substring(0, it)) }.sortedBy { breakCost(flat, it, n / 3) }) {
        val c1 = spaces.filter { it > c0 + 1 && holds(flat.substring(c0 + 1, it)) && holds(flat.substring(it + 1)) }
            .minByOrNull { breakCost(flat, it, n * 2 / 3) } ?: continue
        val lines = listOf(flat.substring(0, c0), flat.substring(c0 + 1, c1), flat.substring(c1 + 1))
        if (lines.none { it.isBlank() }) return lines.joinToString("\n")
    }
    return null
}

/**
 * Neon Tokyo OS: the lines a caption stands in, each one measured in the caption's own letters
 * ([holds]): as sent while they all fit, else broken evenly ([evenLines]), and where no even break
 * does it filled line by line, so the view never wraps one itself: its own break had no room at the
 * box's edges (looks critic round 44, m-108).
 */
internal fun captionLines(text: String, holds: (String) -> Boolean): String {
    val sent = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    if (sent.isEmpty() || sent.all(holds)) return sent.joinToString("\n")
    // (two people's lines, each on its dash, stay apart; one sentence sent on several is broken anew)
    val talk = sent.size > 1 && sent.count { it.first() in "-\u2013\u2014" } >= 2
    return (if (talk) sent else listOf(sent.joinToString(" "))).joinToString("\n") { flat -> if (holds(flat)) flat else evenLines(flat, holds) ?: filled(flat, holds) }
}

private fun filled(flat: String, holds: (String) -> Boolean): String {
    val out = ArrayList<String>()
    for (w in flat.split(' ').filter { it.isNotEmpty() }) {
        val on = out.lastOrNull()?.let { "$it $w" }
        if (on != null && holds(on)) out[out.lastIndex] = on else out += w
    }
    return out.joinToString("\n")
}

/** What ends a phrase: a line may end on it. */
private const val PHRASE_ENDS = ",.;:!?\u2026)]\u201D\u3001\u3002\uFF0C"
/** Words a new line may start with: a phrase starts there (English and Swedish). */
private val BREAK_BEFORE = setOf(
    "and", "but", "or", "so", "because", "that", "which", "who", "when", "while", "if", "then", "until", "where",
    "och", "men", "eller", "så", "att", "som", "när", "om", "medan", "tills", "där"
)
/** Words a line never ends on: they belong to the word after them (English and Swedish). */
private val HOLD_AFTER = setOf(
    "a", "an", "the", "to", "of", "in", "on", "at", "for", "with", "from", "by", "my", "your", "his", "her", "our", "their", "its", "i",
    "en", "ett", "den", "det", "de", "på", "av", "till", "med", "för", "från", "min", "din", "sin", "vår", "er"
)

/** How far a break at space [i] is from a good one, aimed at [aim]: lower is better. */
private fun breakCost(flat: String, i: Int, aim: Int): Double {
    val n = flat.length
    var cost = kotlin.math.abs(i - aim).toDouble()
    val before = flat.substring(0, i).trimEnd()
    if (before.isNotEmpty() && before.last() in PHRASE_ENDS) cost -= 2 + n * 0.10
    val prev = before.substringAfterLast(' ').lowercase().trim('"', '\'', '(', '\u201C', '\u2018')
    val next = flat.substring(i + 1).trimStart().substringBefore(' ').lowercase().trim('"', '\'', '(', '\u201C', '\u2018').trimEnd(',', '.', '!', '?', ';', ':')
    if (next in BREAK_BEFORE) cost -= 1 + n * 0.06
    if (prev in HOLD_AFTER) cost += 2 + n * 0.12
    return cost
}

/** Neon Tokyo OS: where a scrub will land while its picture shows (-1: none), for the time under the bar. */
private val scrubTarget = androidx.compose.runtime.mutableLongStateOf(-1L)

private val ScrubW = 256.dp
private val ScrubH = 144.dp

/**
 * The picture at [atMs] from YouTube's storyboard, in a small frame with the time under it, as
 * YouTube's own seek bar shows it. A sheet still on its way keeps the last picture up.
 */
@Composable
private fun ScrubPreview(board: com.lumera.app.youtube.YtStoryboard, atMs: Long, modifier: Modifier, onPicture: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val spot = remember(atMs) { board.at(atMs) }
    var sheet by remember { mutableStateOf<Pair<String, androidx.compose.ui.graphics.ImageBitmap>?>(null) }
    // (the last picture drawn, kept outside the state so drawing it never asks for another pass)
    val last = remember { arrayOfNulls<Pair<androidx.compose.ui.graphics.ImageBitmap, com.lumera.app.youtube.YtStoryboard.Spot>>(1) }
    LaunchedEffect(spot?.url) {
        val url = spot?.url ?: return@LaunchedEffect
        if (sheet?.first == url) return@LaunchedEffect
        val result = runCatching {
            coil.Coil.imageLoader(context).execute(coil.request.ImageRequest.Builder(context).data(url).allowHardware(false).build())
        }.getOrNull()
        val bitmap = (result?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@LaunchedEffect
        sheet = url to bitmap.asImageBitmap()
    }
    val s = sheet
    val pic = if (spot != null && s != null && s.first == spot.url && spot.x + spot.w <= s.second.width && spot.y + spot.h <= s.second.height) {
        (s.second to spot).also { last[0] = it }
    } else last[0]
    LaunchedEffect(pic != null) { if (pic != null) onPicture() }
    Column(modifier.width(ScrubW), horizontalAlignment = Alignment.CenterHorizontally) {
        // (Neon Tokyo OS: no frame before there is a picture for it: a black box lay over the buttons.
        // It grows up from the line then, in a quiet rim, white being the focus's; looks critic round 72)
        val calm = com.lumera.app.os.NeonOs.active
        val came by animateFloatAsState(if (pic != null || !calm) 1f else 0f, tween(140), label = "scrubPic")
        Box(
            Modifier.size(ScrubW, ScrubH)
                .graphicsLayer { alpha = came; scaleX = 0.9f + 0.1f * came; scaleY = scaleX; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .border(if (calm) 1.dp else 2.dp, Color.White.copy(alpha = if (calm) 0.25f else 0.92f), RoundedCornerShape(10.dp))
        ) {
            if (pic != null) Canvas(Modifier.fillMaxSize().padding(if (calm) 0.dp else 2.dp)) {
                drawImage(
                    pic.first,
                    srcOffset = androidx.compose.ui.unit.IntOffset(pic.second.x, pic.second.y),
                    srcSize = androidx.compose.ui.unit.IntSize(pic.second.w, pic.second.h),
                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(formatDuration(atMs.coerceAtLeast(1)), style = Yt.body(15.sp, Yt.Text, FontWeight.Medium))
    }
}

/** Neon Tokyo OS: the deck's button that is about to get the focus, as the deck comes up. */
private val LocalDeckLead = androidx.compose.runtime.compositionLocalOf<FocusRequester?> { null }

@Composable
fun DeckButton(
    icon: ImageVector,
    label: String,
    big: Boolean = false,
    lit: Boolean = false,
    requester: FocusRequester? = null,
    compact: Boolean = false,
    badge: String? = null,
    busy: Boolean = false,
    /** The disc's own size, where a row sets it (Now Playing's nine buttons). */
    disc: androidx.compose.ui.unit.Dp? = null,
    /** Neon Tokyo OS: the name always shown under the disc, small (a Short's row of buttons) */
    named: Boolean = false,
    /** Neon Tokyo OS: the disc's own colour at rest (Subscribe red while not subscribed) */
    rest: Color? = null,
    /** Neon Tokyo OS: the icon's own colour at rest, on the dark disc the other buttons have. */
    iconRest: Color? = null,
    /** Neon Tokyo OS: the focused name starts at the disc's left edge (a row's first button, on the keyline). */
    labelStart: Boolean = false,
    /** Neon Tokyo OS: a tight row (Now Playing's nine): a smaller lift and halo in focus. */
    tight: Boolean = false,
    /** Neon Tokyo OS: what OK held on it does */
    onHold: (() -> Unit)? = null,
    /** Neon Tokyo OS: the focus came to it, or left */
    onLit: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit
) {
    val lead = requester != null && LocalDeckLead.current === requester
    var focused by remember { mutableStateOf(lead) }
    val had = remember { booleanArrayOf(false) }
    if (lead) LaunchedEffect(Unit) { delay(420); if (!had[0]) focused = false }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "btn")
    // (the white leads the size, and leaves faster than it comes, so two buttons are never half lit: they
    // went by way of grey, the icon gone in it; critic round 76)
    val w = focusWhite(focused, f)
    val size = disc ?: if (compact) (if (big) 58.dp else 46.dp) else if (big) 64.dp else 52.dp
    // Neon Tokyo OS: the button is as wide as its disc; its name (seen only while focused) hangs
    // under it without widening it, so the deck keeps one even pitch (critic round 4: names as wide
    // as "Captions on" spread the right group unevenly until Like ran into Next)
    val os = com.lumera.app.os.NeonOs.active
    Column(if (os) Modifier.width(size) else Modifier, horizontalAlignment = Alignment.CenterHorizontally) {
      Box {
        Box(
            Modifier
                .size(size)
                // (Neon Tokyo OS: on a row that sets its discs' size, Now Playing's tight nine, a
                // smaller lift and halo, so the focused one keeps clear of its neighbours: looks
                // critic round 37 found Pause's glow 7 px from Previous and Next, m-129)
                .graphicsLayer { val s = 1f + (if (os && tight) 0.07f else 0.12f) * f; scaleX = s; scaleY = s }
                // Focus lights the button like neon: white-hot with a red halo; at rest a faint disc
                .drawBehind {
                    if (f > 0.01f) {
                        val small = os && tight
                        drawCircle(Yt.GlowDeep, this.size.minDimension / 2f + (if (small) 6.dp else 9.dp).toPx(), alpha = 0.10f * f)
                        drawCircle(Yt.Glow, this.size.minDimension / 2f + (if (small) 3.dp else 4.dp).toPx(), alpha = 0.24f * f)
                    }
                }
                .clip(CircleShape)
                .drawBehind {
                    // (in the OS a dark disc with a fine light edge at rest, so it stands out on a
                    // bright video as well as on a dark one: round 37 lost the faint white one)
                    // (a button that is on sits on a light plate in a bright rim, readable across the
                    // room; the dot alone under it was not: looks critic round 13, m-119)
                    if (com.lumera.app.os.NeonOs.active) {
                        // (on: the dark disc the others have, its icon in the look's glow and the dot
                        // under it; a lighter disc read as a second focus beside the white one:
                        // looks critic round 20, m-87/88/96/123)
                        drawCircle(androidx.compose.ui.graphics.lerp(rest ?: Color(0x99101318), Yt.GlowCore, w))
                        // (on: the light plate and the dot under it, the white rim left to the focus
                        // that rims cards and chips; looks critic round 16 read a lit CC as focused)
                        if (w < 0.99f) drawCircle(Color.White.copy(alpha = (if (lit) 0.26f else 0.18f) * (1f - w)), this.size.minDimension / 2f - 0.5f.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1f.dp.toPx()))
                        // (on: the red icon and the dot under it say it; a red pool behind was a third; looks critic round 73)
                    } else drawCircle(androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.12f), Yt.GlowCore, f))
                }
                .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                .onFocusChanged { if (it.isFocused) had[0] = true; if (it.isFocused || had[0] || !lead) focused = it.isFocused; onLit?.invoke(it.isFocused) }
                .then(if (onHold != null) Modifier.holdForMenu(onHold = onHold) else Modifier)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            // (Neon Tokyo OS: on, the icon in YouTube's red, not the look's pale glow, which sat
            // dimmer than the off icons; looks critic round 21, m-87/m-123/m-126)
            // (and on in focus too, a deep red on the white disc: in black, with its dot gone under
            // the focus, a lit Shuffle read as off beside its own "Shuffle on"; looks critic round 23, m-130)
            Icon(icon, label, tint = androidx.compose.ui.graphics.lerp(if (lit) (if (os) LitRed else Yt.Glow) else iconRest ?: Color.White, if (lit && os) Color(0xFFC8102E) else Color.Black, if (os) (if (w > 0.5f) 1f else 0f) else f), modifier = Modifier.size(if (big) (if (compact) 30.dp else 34.dp) else if (compact) 23.dp else 26.dp))
        }
        // Neon Tokyo OS: a button that is on (Shuffle, Repeat, Captions, Liked) keeps a small lit
        // dot under it while the focus is elsewhere (critic round 4: on and off looked the same)
        if (os && lit) Box(
            Modifier.align(Alignment.BottomCenter).offset(y = 9.dp).size(5.dp)
                .graphicsLayer { alpha = 1f - f }.clip(CircleShape).background(LitRed)
        )
        // Still loading: a ring round the button rather than one over the picture
        // (Neon Tokyo OS: only a wait that lasts: the short one after a skip or a seek drew a ring
        // round Pause that read as a timer; looks critic round 22, m-88/m-96)
        val busyShown by androidx.compose.runtime.produceState(false, busy) {
            if (busy && com.lumera.app.os.NeonOs.active) { delay(800); value = true } else value = busy
        }
        if (busyShown) NeonSpinner(Modifier.align(Alignment.Center).graphicsLayer { scaleX = 1.32f; scaleY = 1.32f }, size = size)
        if (badge != null) {
            // the badge rides on the button's top right edge, outside its clip
            Text(
                badge,
                style = Yt.body(9.sp, Color.White, FontWeight.Bold),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 6.dp, y = (-3).dp)
                    .graphicsLayer { val s = 1f + 0.12f * f; scaleX = s; scaleY = s }
                    .clip(RoundedCornerShape(5.dp))
                    .background(Yt.Red)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
      }
        if (os && named) Text(
            // (looks critic round 8: a Short's five round buttons stood unnamed, Subscribe read as
            // Subscriptions; named small, always, at one size so the names never run together)
            // (a step larger, with the row's discs a little further apart: looks critic round 9
            // read the names at about 11 px, m-108)
            label, style = Yt.body(11.sp, androidx.compose.ui.graphics.lerp(Yt.Muted, Yt.Text, f), if (focused) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1, softWrap = false,
            modifier = Modifier.wrapContentWidth(Alignment.CenterHorizontally, unbounded = true).padding(top = 10.dp)
        ) else Text(
            // (Neon Tokyo OS: on a soft pool of shade, read on a pale picture too: whole-OS critic
            // round 55 found "Pause" white on a pale video, m-90/m-93)
            label, style = Yt.body(if (com.lumera.app.ui.motion.NeonMotion.enabled) 13.sp else 11.sp, Yt.Text).let { st ->
                if (os) st.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.85f), androidx.compose.ui.geometry.Offset(0f, 1f), 10f)) else st
            }, maxLines = 1, softWrap = !os,
            // (Neon Tokyo OS: Play's larger disc hangs 6 dp lower in its row of centred discs: its name
            // that much higher, so every focused name stands on one line; looks critic round 24 read
            // "Pause" 8 px under "Repeat all", m-128/m-130)
            // (a row's first button's name starts on its disc's left edge, the page's keyline, not
            // hanging out past it: looks critic round 32 read "Shuffle on" left of the cover, m-132)
            modifier = (if (os) Modifier.wrapContentWidth(if (labelStart) Alignment.Start else Alignment.CenterHorizontally, unbounded = true) else Modifier)
                // (drawn higher, not laid out higher: the row's discs stay centred on one another)
                .padding(top = if (com.lumera.app.ui.motion.NeonMotion.enabled) 12.dp else 6.dp).offset(y = if (os && big) (-6).dp else 0.dp).graphicsLayer { alpha = f }
        )
    }
}

/** Neon Tokyo OS: a deck button that is on: YouTube's red, a touch lighter for the dark disc. */
internal val LitRed = Color(0xFFFF4D63)

@Composable
fun TextChip(
    text: String, lit: Boolean = false, modifier: Modifier = Modifier, chosen: Boolean = false,
    /** Neon Tokyo OS: a small mark before the words (Skip intro's, as the pill it grew from has) */
    icon: ImageVector? = null,
    /** Neon Tokyo OS: a move that drops something for good (End party): its words in red */
    danger: Boolean = false,
    /** Neon Tokyo OS: a chip that opens to its words in focus: true, its [icon] alone now; null: always open */
    folded: Boolean? = null,
    /** Neon Tokyo OS: one of a line of choices over a list (a mood, an order, a season), lower and with no edge: what does something keeps its rim (looks critic round 69) */
    filter: Boolean = false,
    onClick: () -> Unit
) {
    // (Neon Tokyo OS: pressed, it stays white until what it opened has taken over, 300 ms at the most: it went
    // dark while the page still stood there, as if the press had been let go; looks critic round 75)
    var here by remember { mutableStateOf(false) }
    var kept by remember { mutableStateOf(false) }
    val pressedAt = remember { longArrayOf(0L) }
    if (kept) LaunchedEffect(Unit) { delay(300); kept = false }
    val focused = here || kept
    PlaysOnPlay(here, icon != null || text == "Shuffle" || text == "Radio" || text.startsWith("Start from"))
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "chip")
    val os = com.lumera.app.os.NeonOs.active
    // (Neon Tokyo OS: a chosen chip (a sort, a mood) as a button that is on: a light plate, bold
    // words and a dot under it, the bright rim left to the focus alone; the lit chip of the moment
    // keeps its dark glass with a fine edge: looks critic round 17 read a rim at rest as focus, m-103)
    val picked = os && chosen
    val low = os && filter
    val ink = if (os && danger) (if (focused) Color(0xFFB3261E) else Color(0xFFFF7A7A)) else if (focused) Yt.Night else Yt.Text
    Text(
        if (icon != null) androidx.compose.ui.text.buildAnnotatedString { appendInlineContent("mark", "\u25B8"); if (folded != true) { append("  "); append(text) } } else androidx.compose.ui.text.AnnotatedString(text),
        inlineContent = if (icon != null) mapOf("mark" to androidx.compose.foundation.text.InlineTextContent(
            androidx.compose.ui.text.Placeholder(17.sp, 17.sp, androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter)
        ) { Icon(icon, null, tint = ink, modifier = Modifier.fillMaxSize()) }) else emptyMap(),
        style = Yt.body(if (low) 14.sp else 15.sp, ink, if (picked) FontWeight.Bold else if (lit && os) FontWeight.SemiBold else FontWeight.Medium),
        // (one line always: a chip squeezed by its row wrapped into a two-line pill; looks critic round 35)
        maxLines = 1, softWrap = !os,
        modifier = modifier
            .keepsPlace("chip $text")
            .then(if (picked) Modifier.drawBehind {
                drawCircle(Color.White, 2.5.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width / 2f, size.height - 18.dp.toPx() + 8.dp.toPx()), alpha = 1f - 0.4f * f)
            } else Modifier)
            .padding(bottom = 18.dp)
            .graphicsLayer { val s = 1f + 0.06f * f; scaleX = s; scaleY = s }
            .then(if (folded == null) Modifier else Modifier.animateContentSize(androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 500f)))
            .clip(RoundedCornerShape(26.dp))
            // (Neon Tokyo OS: a chip of the moment ("Play next now", "Skip intro") on the same dark
            // glass as the others, set apart by a brighter rim and bolder words: a pale see-through
            // fill was the weakest thing in the deck over a bright picture; looks critic round 14, m-97)
            .background(if (focused) Yt.GlowCore else if (picked) Color(0x4DFFFFFF) else if (low) Color.White.copy(alpha = 0.08f) else if (os) Yt.Panel.copy(alpha = if (lit) 0.72f else 0.62f) else if (lit) Yt.Glow.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.12f))
            // (in the OS a fine light edge at rest, as the buttons have; a lit one a little brighter,
            // never the focus's bright rim)
            .then(if (os && !focused && !low) Modifier.border(1.dp, Color.White.copy(alpha = if (picked) 0.26f else if (lit) 0.34f else 0.18f), RoundedCornerShape(26.dp)) else Modifier)
            .onFocusChanged { if (os && here && !it.isFocused && android.os.SystemClock.uptimeMillis() - pressedAt[0] < 120L) kept = true; here = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null) { pressedAt[0] = android.os.SystemClock.uptimeMillis(); onClick() }
            .then(if (low) Modifier.height(FILTER_H).padding(horizontal = 16.dp).wrapContentHeight(Alignment.CenterVertically) else Modifier.padding(horizontal = if (folded == true) 13.5.dp else 20.dp, vertical = 12.dp))
    )
}

/** Neon Tokyo OS: how high a line's choices stand, here, in the search and in the music's pane. */
internal val FILTER_H = 36.dp

/** Neon Tokyo OS: how an offered segment is named on its chip: "Skip intro", "Skip credits". */
internal fun askName(category: String): String = when (category) {
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_INTRO -> "intro"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_OUTRO -> "credits"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_PREVIEW_RECAP -> "recap"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_FILLER -> "filler"
    else -> (YtSettings.CATEGORIES[category] ?: category).lowercase()
}

/**
 * Neon Tokyo OS: the offered segment's pill on the picture while the deck is hidden, the film
 * player's pill at rest (its glass, its height, its words), lit from the left as the part plays
 * (whole-OS critic round 55 found a dark pill here beside the film player's, m-85/m-66).
 */
@Composable
private fun AskPill(asking: com.lumera.app.youtube.YtSegment?, at: () -> Long, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf(asking) }
    if (asking != null) last = asking
    // (its own quarter-second read while it shows: the screen's clock rests with the deck away)
    var played by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(asking) {
        val a = asking ?: return@LaunchedEffect
        while (true) {
            played = if (a.endMs > a.startMs) ((at() - a.startMs).toFloat() / (a.endMs - a.startMs)).coerceIn(0f, 1f) else 0f
            com.lumera.app.youtube.delayInFront(250)
        }
    }
    AnimatedVisibility(
        asking != null, modifier = modifier,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(320)) { -it / 3 },
        exit = fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 3 }
    ) {
        val a = last ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(50)
        Row(
            Modifier
                .height(44.dp)
                .clip(shape)
                // (a dark plate with a white rim, how far the part has played a fine line along its
                // foot: a grey sweep through the pill read as a stuck fill; looks critic round 15)
                .background(Color(0xE0101318))
                .drawBehind {
                    if (played > 0f) {
                        val inset = size.height / 2f
                        val y = size.height - 5.dp.toPx()
                        drawLine(Color.White.copy(alpha = 0.18f), androidx.compose.ui.geometry.Offset(inset, y), androidx.compose.ui.geometry.Offset(size.width - inset, y), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                        drawLine(Color.White, androidx.compose.ui.geometry.Offset(inset, y), androidx.compose.ui.geometry.Offset(inset + (size.width - 2 * inset) * played, y), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
                .border(1.5.dp, Color.White.copy(alpha = 0.55f), shape)
                .padding(start = 16.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Skip " + askName(a.category), style = Yt.body(15.sp, Color.White, FontWeight.SemiBold), maxLines = 1)
        }
    }
}

/**
 * Neon Tokyo OS: "Resumed at 12:34" for five seconds after a video goes on from where it was left,
 * with the way to its start (any key shows the controls, where Start over waits).
 */
@Composable
private fun ResumedNote(from: Long?, modifier: Modifier = Modifier) {
    var shown by remember { mutableStateOf<Long?>(null) }
    var said by remember { mutableStateOf(-1L) }
    LaunchedEffect(from) {
        val f = from?.takeIf { it > 0 && it != said } ?: run { if (from == null || from <= 0) shown = null; return@LaunchedEffect }
        said = f
        shown = f
        delay(5_000)
        shown = null
    }
    AnimatedVisibility(
        shown != null, modifier = modifier,
        enter = fadeIn(tween(200)) + slideInHorizontally(tween(320)) { -it / 3 },
        exit = fadeOut(tween(220)) + slideOutHorizontally(tween(300)) { -it / 3 }
    ) {
        var last by remember { mutableStateOf(0L) }
        shown?.let { last = it }
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.height(44.dp).clip(shape).background(Color(0xCC16161C)).border(1.dp, Color(0x24FFFFFF), shape).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Resumed at ${formatDuration(last)}", style = Yt.body(15.sp, Color.White, FontWeight.SemiBold), maxLines = 1)
            Text("  \u00B7  Start over in the controls", style = Yt.body(14.sp, Color.White.copy(alpha = 0.7f)), maxLines = 1)
        }
    }
}

/** SponsorBlock's "skipped" note: slides in, says what was skipped, slides out. */
@Composable
fun SkipToast(
    now: YtNowPlaying,
    modifier: Modifier = Modifier,
    /** Neon Tokyo OS: the short words and a smaller pill, for the gap beside Now Playing's cover */
    compact: Boolean = false,
    /** Neon Tokyo OS: kept away for now (the deck says it with its own Undo skip) */
    hidden: Boolean = false,
    /** Neon Tokyo OS: the two words ("Intro skipped") at the full size */
    shortWords: Boolean = compact,
    /** Neon Tokyo OS: comes down a little into its place at the top, as every note of the OS */
    fromTop: Boolean = false
) {
    var shown by remember { mutableStateOf<String?>(null) }
    // (the words kept while it slides away: run 585 caught a pill of the mark alone as it went, m-97)
    var said by remember { mutableStateOf("") }
    LaunchedEffect(now.skipped) {
        val s = now.skipped ?: return@LaunchedEffect
        if (System.currentTimeMillis() - s.second > 3000) return@LaunchedEffect
        shown = if (com.lumera.app.os.NeonOs.active) (if (shortWords) osSkippedShort(s.first) else osSkipped(s.first)) else osEn("Hoppade över ", "Skipped ") + (YtSettings.CATEGORIES[s.first] ?: s.first)
        delay(2600)
        shown = null
    }
    AnimatedVisibility(
        shown != null && !hidden, modifier = modifier,
        enter = if (fromTop) fadeIn(tween(160)) + androidx.compose.animation.slideInVertically(tween(200)) { -it / 5 } else fadeIn(tween(160)) + slideInHorizontally(tween(320)) { it / 2 },
        exit = if (fromTop) fadeOut(tween(170)) else fadeOut(tween(260)) + slideOutHorizontally(tween(320)) { it / 2 }
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(28.dp))
                // (Neon Tokyo OS: the night's own dark, not a green one, beside the white mark)
                .background(if (com.lumera.app.os.NeonOs.active) Yt.Panel.copy(alpha = 0.97f) else Color(0xE6071A12))
                .then(if (fromTop) Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(28.dp)) else Modifier)
                .padding(horizontal = if (compact) 16.dp else 20.dp, vertical = if (compact) 9.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (Neon Tokyo OS: a white skip mark, not a green dot: the OS's status dots are cyan, and
            // green here read as one; looks critic round 10, m-122)
            if (com.lumera.app.os.NeonOs.active) Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
            else Box(Modifier.size(if (compact) 8.dp else 10.dp).background(Yt.Sponsor, CircleShape))
            Spacer(Modifier.width(if (compact) 10.dp else 12.dp))
            shown?.let { said = it }
            Text(shown ?: said, style = Yt.body(if (compact) 14.sp else 16.sp, Color.White, FontWeight.Medium), maxLines = 1)
        }
    }
}

/** Neon Tokyo OS: what a skip says, as a sentence ("Skipped Talk in music videos" read like a song's name). */
internal fun osSkipped(category: String): String = when (category) {
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_SPONSOR -> "Skipped a sponsor"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_SELF_PROMO -> "Skipped self-promotion"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_INTERACTION -> "Skipped a like-and-subscribe"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_INTRO -> "Skipped the intro"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_OUTRO -> "Skipped the end credits"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_PREVIEW_RECAP -> "Skipped a recap"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_FILLER -> "Skipped filler"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_MUSIC_OFF_TOPIC -> "Skipped a non-music part"
    else -> "Skipped a part"
}

/** Neon Tokyo OS: the same, in two words, for Now Playing (beside the cover, where a sentence won't fit). */
internal fun osSkippedShort(category: String): String = when (category) {
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_SPONSOR -> "Sponsor skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_SELF_PROMO -> "Promo skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_INTERACTION -> "Like-and-subscribe skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_INTRO -> "Intro skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_OUTRO -> "Credits skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_PREVIEW_RECAP -> "Recap skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_FILLER -> "Filler skipped"
    com.liskovsoft.mediaserviceinterfaces.data.SponsorSegment.CATEGORY_MUSIC_OFF_TOPIC -> "Non-music part skipped" // ("Non-music skipped" beside a party's "♪ Erik skipped" read as one event: looks critic round 10)
    else -> "Part skipped"
}

/** The subtitles' type, read from the app once (a font file read on every opening otherwise). */
private var captionTypeface: android.graphics.Typeface? = null
private fun captionFace(ctx: android.content.Context): android.graphics.Typeface? = captionTypeface
    ?: runCatching { androidx.core.content.res.ResourcesCompat.getFont(ctx, com.lumera.app.R.font.outfit_medium) }.getOrNull()?.also { captionTypeface = it }

/** What the quality chip says: Auto and what plays now, or the quality picked by hand. */
private fun qualityChip(now: com.lumera.app.youtube.YtNowPlaying): String {
    val playing = now.playingQuality?.label
    return if (now.qualityPick > 0) now.qualities.firstOrNull { it.height <= now.qualityPick }?.label ?: "${now.qualityPick}p"
    else "Auto" + (playing?.let { " · $it" } ?: "")
}

/** One choice in a side panel: [key] is handed back when picked, [note] sits muted at the right. */
internal data class PickItem(val key: Int, val label: String, val note: String? = null, val toggle: Boolean = false, val cycles: Boolean = false)

/** Neon Tokyo OS: the subtitles' sizes, times the standard one, and their names. */
private val CAPTION_SCALES = listOf(0.8f to "Small", 1f to "Standard", 1.25f to "Large", 1.5f to "Largest")
private const val CAPTION_SIZE_KEY = -10
private fun captionScaleLabel(scale: Float) = CAPTION_SCALES.firstOrNull { it.first == scale }?.second ?: "Standard"

/** Neon Tokyo OS: the sleep timer's note in the player's settings: "Off", "30 min", "End of video". */
private fun sleepNote(s: YtPlayback.Sleep?, music: Boolean): String = when {
    s == null -> "Off"
    s.endOfSong -> if (music) "End of song" else "End of video"
    s.endOfAlbum -> "End of album"
    else -> "${((s.at - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L} min"
}

/** The speeds YouTube offers, in hundredths, and how each is named. */
private val SPEEDS = listOf(25, 50, 75, 100, 125, 150, 175, 200)
private fun speedLabel(speed: Float): String =
    if (speed == 1f) "Normal" else ("%.2f".format(Locale.US, speed).trimEnd('0').trimEnd('.') + "×")

/**
 * The gear's settings, as in YouTube's TV app: one row per setting with what it is set to now,
 * each opening its own list. Back from a list comes back here, on the row it came from.
 */
@Composable
private fun SettingsSheet(now: YtNowPlaying, active: Boolean, current: Menu, autoplay: Boolean, onOpen: (Int) -> Unit) {
    val sleepNow by YtPlayback.sleep.collectAsState()
    // (what is left, counted down while the sheet is open)
    var sleepTick by remember { mutableStateOf(0) }
    if (com.lumera.app.os.NeonOs.active && sleepNow != null) LaunchedEffect(sleepNow) { while (true) { delay(15_000); sleepTick++ } }
    val rows = buildList {
        if (now.qualities.isNotEmpty()) add(PickItem(Menu.Quality.ordinal, osEn("Kvalitet", "Quality"), qualityChip(now)))
        add(PickItem(Menu.Speed.ordinal, osEn("Hastighet", "Speed"), speedLabel(now.speed)))
        if (now.captions.isNotEmpty()) add(PickItem(Menu.Captions.ordinal, osEn("Undertexter", "Captions"), now.captions.getOrNull(now.caption)?.label ?: osEn("Av", "Off")))
        // Neon Tokyo OS: YouTube's dubs (the original plays first), and the stats for nerds
        if (now.audioTracks.size > 1) add(PickItem(Menu.Audio.ordinal, "Audio track", now.audioTracks.firstOrNull { it.tag == now.audioTrack }?.label ?: "Auto"))
        // (videos only: songs go on by themselves, as YouTube Music's do)
        if (com.lumera.app.os.NeonOs.active && !now.music) add(PickItem(SET_AUTOPLAY, "Autoplay", if (autoplay) "On" else "Off", toggle = true))
        // (a switch like Autoplay, so both read alike, with no ›: looks critic round 10 found one
        // with the mark and one without)
        if (com.lumera.app.os.NeonOs.active) add(PickItem(Menu.Stats.ordinal, "Stats for nerds", if (statsForNerds.value) "On" else "Off", toggle = true))
        // (Neon Tokyo OS: the sleep timer, as in Now Playing's More: function critic round 15)
        if (com.lumera.app.os.NeonOs.active) add(PickItem(SET_SLEEP, "Sleep timer", sleepNote(sleepNow, now.music).also { sleepTick }))
    }
    val start = rows.firstOrNull { it.key == current.ordinal }?.key ?: rows.first().key
    PickSheet(osEn("INSTÄLLNINGAR", "SETTINGS"), rows, start, active, dots = false, more = true) { onOpen(it) }
}

/**
 * Neon Tokyo OS: YouTube's "More" for the video: thumbs down (with Return YouTube Dislike's count),
 * Watch later, a playlist, the description, the chapters and the comments.
 */
@Composable
private fun MoreSheet(now: YtNowPlaying, active: Boolean, current: Menu, onPick: (Int) -> Unit) {
    val signedIn = com.lumera.app.youtube.YtEngine.account.collectAsState().value != null
    // (whose details came, and whose were asked for and never sent: the Comments row says which)
    val detailsFor = com.lumera.app.youtube.YtPlayback.detailsOf.collectAsState().value
    val failedFor = com.lumera.app.youtube.YtPlayback.detailsFailed.collectAsState().value
    // (what opens first, what switches after: looks critic round 5 found Dislike, a switch, at the top)
    val rows = buildList {
        add(PickItem(Menu.Description.ordinal, "Description", listOf(now.views, osDate(now.published)).filter { it.isNotBlank() }.joinToString("  ·  ").ifBlank { null }))
        if (now.chapters.isNotEmpty()) add(PickItem(Menu.Chapters.ordinal, "Chapters", "${now.chapters.size}"))
        // (Shorts hands free, as YouTube's own "Auto-scroll" on a phone)
        if (com.lumera.app.os.NeonOs.active && now.shorts) add(PickItem(MORE_SHORTS_FLOW, "Play one after another", if (shortsFlowOn.value) "On" else "Off", toggle = true))
        // (an episode met in the middle of its show: gap critic, 25 Dec)
        val counted = now.video?.title?.takeIf { com.lumera.app.youtube.YtSeries.hasFirst(it) } ?: now.title
        if (com.lumera.app.os.NeonOs.active && !now.music && !now.shorts && now.video?.isLive == false && com.lumera.app.youtube.YtSeries.hasFirst(counted))
            add(PickItem(MORE_FROM_FIRST, com.lumera.app.youtube.YtSeries.firstWord(counted), toggle = true))
        val shown = now.video?.title?.takeIf { com.lumera.app.youtube.YtShows.hasPage(it) } ?: now.title
        if (com.lumera.app.os.NeonOs.active && !now.music && !now.shorts && now.video?.isLive == false && com.lumera.app.youtube.YtShows.hasPage(shown))
            add(PickItem(MORE_SHOW, com.lumera.app.youtube.YtSeries.allWord(shown)))
        if (now.commentsKey != null) add(PickItem(Menu.Comments.ordinal, "Comments"))
        // (always named, saying why when there are none to open: looks critic round 13 found More
        // two rows long, the comments gone without a word)
        // (a Short's More too: looks critic round 40 found it without Comments while a video's had them)
        // (still being asked for: the panel opens all the same, their shapes in it; whole-OS critic round 63)
        else if (com.lumera.app.os.NeonOs.active && now.video?.isLive != true && now.video?.id != detailsFor && now.video?.id != failedFor) add(PickItem(Menu.Comments.ordinal, "Comments"))
        else if (now.video?.isLive != true) add(PickItem(MORE_NO_COMMENTS, "Comments", when (now.video?.id) {
            detailsFor -> "Turned off"
            // (asked and not sent: OK asks again, function critic round 14)
            // (one wording for the wait and one for the failure, each with a chevron, as both open
            // something: looks critic round 28 read two forms of one state, m-82/m-84)
            failedFor -> "Didn\u2019t load · OK retries"
            // ("Loading…" while it is being asked, after OK too: "Not loaded yet" read as if the
            // retry did nothing; looks critic round 35, m-82/m-84)
            else -> "Loading\u2026"
        }, toggle = true, cycles = now.video?.id != detailsFor))
        if (now.chatKey != null) add(PickItem(MORE_CHAT, if (chatIsReplay(now)) "Chat replay" else "Live chat", if (chatShown(now)) "On" else "Off", toggle = true))
        if (com.lumera.app.os.NeonOs.active && now.chatKey != null && chatShown(now)) add(PickItem(MORE_CHAT_PLACE, "Chat\u2019s place", if (chatBesideOn.value) "Beside the picture" else "Over the picture", toggle = true))
        // (the link as a QR for a phone, as YouTube's own Share)
        if (now.video != null) add(PickItem(Menu.Share.ordinal, "Share"))
        if (com.lumera.app.os.NeonOs.active && !now.music && com.lumera.app.youtube.YtFrames.fits(now.video)) add(PickItem(MORE_KEEP_FRAME, "Keep this frame", "Or hold Play", toggle = true))
        if (signedIn) add(PickItem(Menu.Playlists.ordinal, "Save to playlist"))
        // (Neon Tokyo OS: signed out, this TV's own playlists: function critic round 19)
        else if (com.lumera.app.os.NeonOs.active && now.video?.isLive != true) add(PickItem(Menu.Playlists.ordinal, "Save to a playlist on this TV"))
        // (Neon Tokyo OS: signed out too, kept on this TV: function critic round 18)
        if (signedIn || (com.lumera.app.os.NeonOs.active && now.video?.isLive != true)) add(PickItem(MORE_WATCH_LATER, if (now.inWatchLater == true) "In Watch later" else "Save to Watch later", if (now.inWatchLater == true) "✓" else null, toggle = true))
        add(PickItem(MORE_DISLIKE, if (now.disliked) "Disliked" else "Dislike", now.dislikeCount.takeIf { it.isNotBlank() }?.let { if (com.lumera.app.os.NeonOs.active) "\u2248$it dislikes" else "$it dislikes" }, toggle = true))
        // (fewer like this, as a card's menu says it: function critic round 16 found a Short without it)
        // (signed out too, kept off this TV's rows: function critic round 21)
        if (com.lumera.app.os.NeonOs.active && (now.video?.raw?.feedbackToken != null || (!signedIn && now.video != null && !now.music))) add(PickItem(MORE_NOT_INTERESTED, "Not interested", toggle = true))
        // (and the channel turned down, as a card's menu and YouTube's own Shorts menu have it:
        // function critic round 42)
        val playingNow = now.video
        if (com.lumera.app.os.NeonOs.active && playingNow != null && !now.music && !playingNow.isLive && (now.channelId != null || now.channel.isNotBlank())) {
            val who = com.lumera.app.youtube.ui.channelName(playingNow.copy(channel = playingNow.channel.ifBlank { now.channel })).ifBlank { now.channel }
            // (acts at once, so no chevron; once turned down, the row lets it back: function and looks
            // critics round 43)
            val down = com.lumera.app.youtube.YtLocalLists.channelIsTurnedDown(playingNow.copy(channel = playingNow.channel.ifBlank { now.channel }, channelId = playingNow.channelId ?: now.channelId))
            add(PickItem(MORE_NOT_CHANNEL, if (down) "Recommend channel again" else "Don\u2019t recommend channel", com.lumera.app.youtube.ui.nameCut(who).ifBlank { null }, toggle = true))
        }
    }
    val start = rows.firstOrNull { it.key == current.ordinal }?.key ?: rows.first().key
    PickSheet("MORE", rows, start, active, dots = false, more = true, onPick = onPick)
}

/**
 * Neon Tokyo OS: the video's sound tracks (YouTube's dubs), the original first and marked, as
 * YouTube's own "Audio track" list has them.
 */
@Composable
private fun AudioSheet(now: YtNowPlaying, active: Boolean, back: Boolean, onPick: (String) -> Unit) {
    val tracks = now.audioTracks
    val items = tracks.mapIndexed { i, t -> PickItem(i, t.label, t.note) }
    PickSheet("AUDIO TRACK", items, tracks.indexOfFirst { it.tag == now.audioTrack }.coerceAtLeast(0), active, back = back) { i -> tracks.getOrNull(i)?.let { onPick(it.tag) } }
}

/**
 * Neon Tokyo OS: "stats for nerds", as on YouTube: what plays and how, twice a second, in a small
 * dark box at the top left (only under its words: the video stays bright round it).
 */
@Composable
private fun StatsForNerds() {
    val context = LocalContext.current
    var lines by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    LaunchedEffect(Unit) { while (true) { lines = YtPlayback.stats(context); com.lumera.app.youtube.delayInFront(500) } }
    if (lines.isEmpty()) return
    Column(
        Modifier
            // (Neon Tokyo OS: on the player's own panels' night glass and keyline, a fine light
            // edge round it: a grey see-through slab stood apart from every other panel; looks
            // critic round 15)
            .padding(start = if (com.lumera.app.os.NeonOs.active) 56.dp else 48.dp, top = 40.dp)
            // (Neon Tokyo OS: the reading panels' 600 dp: looks critic round 40 counted four widths)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.width(600.dp) else Modifier.widthIn(max = 760.dp))
            // (the sheets' own corner, glow edge and eyebrow heading: it stood apart from every
            // other panel with neither; looks critic round 20, m-81)
            .clip(RoundedCornerShape(if (com.lumera.app.os.NeonOs.active) 24.dp else 16.dp))
            .background(if (com.lumera.app.os.NeonOs.active) Yt.Panel.copy(alpha = 0.985f) else Color(0xB3000000))
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp)) else Modifier)
            .padding(horizontal = 22.dp, vertical = 16.dp)
    ) {
        if (com.lumera.app.os.NeonOs.active) Text("STATS FOR NERDS", style = YtType.eyebrow(12.sp), modifier = Modifier.padding(bottom = 10.dp))
        lines.forEach { (name, value) ->
            Row(Modifier.padding(vertical = 1.dp)) {
                Text(name, style = Yt.body(13.sp, Yt.Muted, FontWeight.Medium), modifier = Modifier.width(112.dp))
                CutText(value, style = Yt.body(13.sp, Yt.Text), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The playback speed: 0.25× to 2×, Normal in the middle. */
@Composable
private fun SpeedSheet(speed: Float, active: Boolean, back: Boolean, onPick: (Float) -> Unit) {
    val items = SPEEDS.map { PickItem(it, speedLabel(it / 100f)) }
    PickSheet(osEn("HASTIGHET", "SPEED"), items, kotlin.math.round(speed * 100).toInt(), active, back = back) { onPick(it / 100f) }
}

/**
 * The subtitles: "Av" first and then the video's tracks, YouTube's automatic ones marked.
 */
@Composable
private fun CaptionSheet(captions: List<YtCaption>, current: Int, active: Boolean, back: Boolean, scale: Float = 1f, onPick: (Int) -> Unit) {
    // made tracks before automatic ones, each group by name; the keys stay the player's indexes
    val items = remember(captions, scale) {
        if (!com.lumera.app.os.NeonOs.active) return@remember listOf(PickItem(-1, osEn("Av", "Off"))) +
            captions.indices.sortedWith(compareBy({ captions[it].auto }, { captions[it].label })).map { PickItem(it, captions[it].label) }
        // Neon Tokyo OS: the video's own tracks, then the words' size (as YouTube's TV app has under
        // its captions' options), then YouTube's translations, the box's languages first: the size
        // stood after a hundred translated languages (function critic round 7)
        val own = captions.indices.filter { !captions[it].translated }.sortedWith(compareBy({ captions[it].auto }, { captions[it].label }))
        val near = setOf(java.util.Locale.getDefault().language, "sv", "en")
        val translations = captions.indices.filter { captions[it].translated }
            .sortedWith(compareBy({ if (captions[it].lang.substringBefore('-') in near) 0 else 1 }, { captions[it].label }))
        listOf(PickItem(-1, "Off")) + own.map { PickItem(it, captions[it].label) } +
            PickItem(CAPTION_SIZE_KEY, "Text size", captionScaleLabel(scale), toggle = true, cycles = true) +
            translations.map { PickItem(it, captions[it].label, "Auto-translated") }
    }
    PickSheet(osEn("UNDERTEXTER", "CAPTIONS"), items, if (current in captions.indices) current else -1, active, back = back, onPick = onPick)
}

/**
 * The picture quality: Auto (the best the line carries, what it plays now beside it) and then
 * every quality the video has on this TV, best first, with YouTube's names.
 */
@Composable
private fun QualitySheet(now: com.lumera.app.youtube.YtNowPlaying, active: Boolean, back: Boolean, onPick: (Int) -> Unit) {
    // (Neon Tokyo OS: what Auto plays now, plainly: looks critic round 16 read "Best your network handles · now 4K60" as one clumsy line)
    val items = listOf(PickItem(0, "Auto", if (com.lumera.app.os.NeonOs.active) now.playingQuality?.let { "Playing ${it.label}" } ?: "Picks for your network" else osEn("Bästa nätet klarar", "Best your network handles") + (now.playingQuality?.let { osEn(" · nu ${it.label}", " · now ${it.label}") } ?: ""))) +
        now.qualities.map { PickItem(it.height, it.label, it.note) }
    val current = if (now.qualityPick > 0) now.qualities.firstOrNull { it.height <= now.qualityPick }?.height ?: 0 else 0
    PickSheet(osEn("VIDEOKVALITET", "VIDEO QUALITY"), items, current, active, back = back, onPick = onPick)
}

/**
 * A glass panel at the bottom right with one choice per row. The one in use has a red dot and
 * focus starts on it. [active] is false while it slides away, so it lets go of the focus; [back]
 * puts a "‹" before the title (Back returns to the settings), [more] a "›" on every row.
 */
@Composable
internal fun PickSheet(
    title: String,
    items: List<PickItem>,
    current: Int,
    active: Boolean = true,
    back: Boolean = false,
    dots: Boolean = true,
    more: Boolean = false,
    onPick: (Int) -> Unit
) {
    val start = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    // Focus into the sheet as it opens, and back into it whenever it has none: the list may not
    // be laid out yet, and after a touch (a phone remote) rows take focus only once a key is pressed.
    // Only while it is the panel in use: one sliding away must not pull the focus back to itself.
    LaunchedEffect(active) {
        // (Neon Tokyo OS: in the first frame it stands: a panel opened with nothing lit; critic round 72)
        if (active && com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsFocus.whenThere(start, 5)
        while (active) { delay(if (inside) 400 else 80); if (!inside) runCatching { start.requestFocus() } }
    }
    Column(
        Modifier
            .onFocusChanged { inside = it.hasFocus }
            .padding(end = if (com.lumera.app.os.NeonOs.active) 55.dp else 36.dp, bottom = 36.dp)
            // (Neon Tokyo OS: as wide as the card menu, so the player's list panels are one width:
            // looks critic round 13 found 400 beside 440)
            .width(if (com.lumera.app.os.NeonOs.active) 440.dp else 400.dp)
            .heightIn(max = 470.dp)
            .clip(RoundedCornerShape(24.dp))
            .background((if (com.lumera.app.os.NeonOs.active) Yt.Panel.copy(alpha = 0.985f) else Color(0xF0141416)))
            .border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(vertical = 14.dp)
    ) {
        // (Neon Tokyo OS: the heading on its rows' words' line, the back mark hanging left of it:
        // looks critic round 19 found the heading 24 dp left of the rows, m-76)
        Text((if (back) "‹  " else "") + title, style = YtType.eyebrow(12.sp), modifier = Modifier.padding(start = if (com.lumera.app.os.NeonOs.active) (if (back) 32.dp else 46.dp) else 22.dp, bottom = 8.dp))
        // opens scrolled to the choice in use, so focus can land on it
        val list = rememberLazyListState(initialFirstVisibleItemIndex = items.indexOfFirst { it.key == current }.coerceAtLeast(0))
        LazyColumn(state = list, contentPadding = PaddingValues(horizontal = 10.dp)) {
            items(items, key = { "pick${it.key}" }) { item ->
                PickRow(item, dots && item.key == current, more, if (item.key == current) Modifier.focusRequester(start) else Modifier, lead = active && item.key == current) { if (active) onPick(item.key) }
            }
        }
    }
}

@Composable
internal fun PickRow(item: PickItem, on: Boolean, more: Boolean, modifier: Modifier, dot: Boolean = true,
    /** Neon Tokyo OS: the row the focus is on its way to as its list opens: lit from the first frame (looks critic round 74) */
    lead: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(lead && com.lumera.app.os.NeonOs.active) }
    val had = remember { booleanArrayOf(false) }
    if (com.lumera.app.os.NeonOs.active && lead) LaunchedEffect(Unit) { delay(300); if (!had[0]) focused = false }
    // (white at once, and gone in a moment: on springs two rows stood half white at every step; looks critic round 77)
    val f by animateFloatAsState(if (focused) 1f else 0f, if (!com.lumera.app.os.NeonOs.active) Yt.focusSpring else /* (and gone as fast: two rows of a held run were white at once; looks critic round 79) */ androidx.compose.animation.core.snap(), label = "pick")
    Row(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .drawBehind {
                if (f > 0.01f) {
                    val r = CornerRadius(size.height / 2f)
                    drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * f, style = androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
                    drawRoundRect(Yt.GlowCore, cornerRadius = r, alpha = f)
                }
            }
            .onFocusChanged { if (it.isFocused) had[0] = true; if (it.isFocused || had[0] || !lead) focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (the chosen one's dot goes dark on the white focus plate, where its pale glow vanished:
        // looks critic round 9, m-75/m-77)
        // (a list that never marks one, the party's rules, has no room kept for the mark: its names
        // stand on the line of their heading; looks critic round 14, m-127)
        if (dot) {
            Box(Modifier.size(8.dp).background(if (on) androidx.compose.ui.graphics.lerp(Yt.Glow, Color(0xFF15171C), f) else Color.Transparent, CircleShape))
            Spacer(Modifier.width(12.dp))
        }
        CutText(
            item.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            style = Yt.body(16.sp, androidx.compose.ui.graphics.lerp(Yt.Text, Color.Black, f), if (on) FontWeight.Bold else FontWeight.Medium)
        )
        // (Neon Tokyo OS: a row that is a switch, On or Off, shows a switch, not the word: looks
        // critic round 14 read Share's "Start at" as a row of text, m-85)
        // (a row that cycles through values says its value in words, "Off" too, never as a switch:
        // run 669 drew "Fade between songs" at Off as a switch beside its chevron)
        val switchOn = if (com.lumera.app.os.NeonOs.active && item.toggle && !item.cycles) when (item.note) { "On" -> true; "Off" -> false; else -> null } else null
        if (switchOn != null) {
            Spacer(Modifier.width(12.dp))
            val knob by animateFloatAsState(if (switchOn) 1f else 0f, Yt.focusSpring, label = "switch")
            Box(
                Modifier.size(40.dp, 22.dp).drawBehind {
                    val r = CornerRadius(size.height / 2f)
                    // (off, on the white focus plate, a solid slate track and a white knob: at 16 %
                    // black the switch all but vanished there; looks critic round 15)
                    // (a dark track there, not mid grey: grey on white read as a switch that can't
                    // be used; looks critic round 20, m-85)
                    val offTrack = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.2f), Color(0xFF30343D), f)
                    drawRoundRect(androidx.compose.ui.graphics.lerp(offTrack, Yt.Red, knob), cornerRadius = r)
                    val d = size.height - 6.dp.toPx()
                    val x = 3.dp.toPx() + (size.width - 6.dp.toPx() - d) * knob
                    drawCircle(androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.lerp(Color(0xFFDADCE3), Color.White, f), Color.White, knob), radius = d / 2f, center = androidx.compose.ui.geometry.Offset(x + d / 2f, size.height / 2f))
                }.semantics { contentDescription = if (switchOn) "On" else "Off" }
            )
        } else item.note?.let {
            Spacer(Modifier.width(12.dp))
            Text(it, maxLines = 1, style = Yt.body(13.sp, androidx.compose.ui.graphics.lerp(Yt.Muted, Color(0xFF555555), f)))
        }
        // (a row that switches something, Dislike, has no way on: no chevron; looks critic round 5)
        // (a row that steps through values, Text size, has one by its value, so the value reads as
        // one to change: looks critic round 26)
        if ((more && !item.toggle) || (com.lumera.app.os.NeonOs.active && item.cycles)) {
            Spacer(Modifier.width(10.dp))
            Text("›", style = Yt.body(20.sp, androidx.compose.ui.graphics.lerp(Yt.Muted, Color.Black, f), FontWeight.Medium))
        }
    }
}

@Composable
private fun UpNextShelf(items: List<YtVideo>, onPick: (YtVideo) -> Unit) {
    val first = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { com.lumera.app.youtube.delayInFront(if (inside) 400 else 80); if (!inside) runCatching { first.requestFocus() } } }
    // Neon Tokyo OS: on the OS's keylines, the night under the row reaching up behind its name
    // (round 37: the cards' lines stood on the bright video's lavender)
    val os = com.lumera.app.os.NeonOs.active
    val gutter = if (os) 56.dp else Yt.Gutter
    Column(
        Modifier
            .onFocusChanged { inside = it.hasFocus }
            .fillMaxWidth()
            .background(
                if (os) Brush.verticalGradient(0f to Color.Transparent, 0.35f to Color(0x40000000), 1f to Color(0x99000000))
                else Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2000000)))
            )
            .padding(top = 60.dp, bottom = 30.dp)
    ) {
        Text(osEn("Härnäst", "Up next"), style = YtType.rowTitle(20.sp).copy(color = Yt.Text), modifier = Modifier.padding(start = gutter, bottom = 6.dp))
        val shelf = androidx.compose.foundation.lazy.rememberLazyListState()
        LazyRow(
            state = shelf,
            contentPadding = PaddingValues(horizontal = gutter, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.osTrailingFade(gutter + 72.dp, clear = 14.dp) { shelf.canScrollForward }
        ) {
            itemsIndexed(items.take(20), key = { i, v -> "${v.key}#$i" }) { i, v ->
                YtCard(v, onClick = { onPick(v) }, onFocused = {}, modifier = if (i == 0) Modifier.focusRequester(first) else Modifier)
            }
        }
    }
}

/** Neon Tokyo OS: "Starts in 42 min", "Starts at 18:00", "Starts tomorrow at 18:00", "Starts 27 Dec at 18:00". */
private fun startsIn(left: Long, at: Long): String {
    if (at == com.lumera.app.youtube.YtPlayback.START_UNKNOWN) return "Starts soon"
    if (left <= 60_000L) return "Starting any moment"
    if (left < 60 * 60_000L) return "Starts in ${(left + 59_999) / 60_000} min"
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(at))
    val day = java.util.Calendar.getInstance().apply { timeInMillis = at }
    val today = java.util.Calendar.getInstance()
    val days = ((java.time.LocalDate.of(day.get(java.util.Calendar.YEAR), day.get(java.util.Calendar.MONTH) + 1, day.get(java.util.Calendar.DAY_OF_MONTH)).toEpochDay()) -
        java.time.LocalDate.of(today.get(java.util.Calendar.YEAR), today.get(java.util.Calendar.MONTH) + 1, today.get(java.util.Calendar.DAY_OF_MONTH)).toEpochDay())
    return when (days) {
        0L -> "Starts at $clock"
        1L -> "Starts tomorrow at $clock"
        else -> "Starts " + java.text.SimpleDateFormat("d MMM", java.util.Locale.UK).format(java.util.Date(at)) + " at $clock"
    }
}

/** Neon Tokyo OS: the wait itself, counted: "Starts in 2 h 12 min" (the big line on the upcoming page). */
private fun startsCount(left: Long, at: Long): String {
    if (at == com.lumera.app.youtube.YtPlayback.START_UNKNOWN) return "Starts soon"
    if (left <= 60_000L) return "Starting any moment"
    val min = (left + 59_999) / 60_000
    if (min < 60) return "Starts in $min min"
    if (min < 24 * 60) return "Starts in ${min / 60} h" + if (min % 60 > 0) " ${min % 60} min" else ""
    val days = min / (24 * 60)
    return if (days == 1L) "Starts in 1 day" else "Starts in $days days"
}

/** Neon Tokyo OS: the day and clock it begins, under the count: "Today at 23:27" (null when YouTube gave no time). */
private fun startsWhen(at: Long): String? {
    if (at == com.lumera.app.youtube.YtPlayback.START_UNKNOWN) return null
    return startsIn(Long.MAX_VALUE, at).removePrefix("Starts ").let { w ->
        when {
            w.startsWith("at ") -> "Today $w"
            w.startsWith("tomorrow") -> w.replaceFirstChar { it.uppercaseChar() }
            else -> w
        }
    }
}

@Composable
private fun ProblemPanel(
    why: String, video: YtVideo?, upcomingAt: Long = 0L, onRetry: () -> Unit, onNext: () -> Unit,
    title: String = "", channel: String = "", onSignIn: () -> Unit = {}, onPick: (YtVideo) -> Unit = {}
) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    // (on the chip itself, and kept there for as long as the page shows: rounds 20 and 21 found
    // the page with no button in focus, the player's controls taking it as they left after it)
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(why) {
        delay(60L)
        while (true) {
            if (!inside) runCatching { first.requestFocus() }
            com.lumera.app.youtube.delayInFront(if (inside) 400L else 120L)
        }
    }
    // Neon Tokyo OS: the OS's own night under it (not black), a plain heading, and every button one
    // glass until the focus lights it white (Try again first)
    val os = com.lumera.app.os.NeonOs.active
    // (a video that needs an account: signing in is the first thing offered, and once it is done the
    // video is asked for again by itself, by the sign-in page as it goes; gap critic, 25 Dec)
    val account by com.lumera.app.youtube.YtEngine.account.collectAsState()
    val guest by com.lumera.app.youtube.YtGuest.on.collectAsState()
    val signIn = os && upcomingAt == 0L && account == null && !guest && YtPlayback.wantsSignIn(why)
    // (and what to watch instead: the same from someone else, or what goes with it)
    var instead by remember(video?.id) { mutableStateOf<List<YtVideo>>(emptyList()) }
    if (os && upcomingAt == 0L && video != null) LaunchedEffect(video.id) {
        // (a list moves on by itself after a moment: nothing is asked for then)
        delay(if (YtPlayback.movesOnFrom(video)) 3_200L else 300L)
        instead = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.YtInstead.find(video, title, channel) }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // Neon Tokyo OS: the video's own picture stays behind, blurred and sunk into the night, so
        // the screen still says which video this was (round 16: a bare black page read as a crash)
        // (a video sent from a phone comes with its id alone: its still is fetched by the id, so
        // that page is not a flat black one either; round 52, 4k-133)
        val thumb = (video?.thumb?.takeIf { it.isNotBlank() } ?: video?.id?.takeIf { it.length == 11 }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" })
            ?.takeIf { os }
        // (on a night of its own: the video's last frame showed through the page, a figure behind its
        // title; looks critic round 36, m-89)
        if (os) Box(Modifier.fillMaxSize().background(Yt.Deep))
        // (its colours alone, never its shapes: on a box without blur the picture's own lettering,
        // "NEVER GONNA GIVE YOU UP", ran into the heading; round 46)
        if (thumb != null) AsyncImage(
            model = coil.request.ImageRequest.Builder(context).data(thumb.replace("mqdefault", "hqdefault")).size(320, 180).transformations(ColoursOnly).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().blur(36.dp).graphicsLayer { alpha = 0.55f }
        )
        Box(
            Modifier.fillMaxSize().background(
                if (os) Brush.radialGradient(listOf(Yt.Night.copy(alpha = if (thumb != null) 0.72f else 0.9f), Yt.Deep.copy(alpha = 0.96f))) else Brush.linearGradient(listOf(Color(0xE6000000), Color(0xE6000000)))
            )
        )
        val buttons: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.onFocusChanged { inside = it.hasFocus }) {
                // (Neon Tokyo OS: a stream still to come can be kept as a reminder: said as it begins,
                // and in the Control Center's notices; function critic round 17)
                // (first, and the focus starts on it: a wait of hours is what the page is for, not a
                // check that can only say "not yet"; looks critic round 25)
                val remindable = os && upcomingAt > System.currentTimeMillis() + 60_000L && video != null
                if (remindable && video != null) {
                    val tick by com.lumera.app.youtube.YtReminders.changes.collectAsState()
                    val set = remember(tick, video.id) { com.lumera.app.youtube.YtReminders.isSet(video.id) }
                    TextChip(if (set) "Reminder set" else "Remind me", lit = set, chosen = set, modifier = Modifier.focusRequester(first)) {
                        val on = com.lumera.app.youtube.YtReminders.toggle(video, upcomingAt)
                        YtPlayback.say(if (on == true) "We\u2019ll say when it begins" else if (on == false) "Reminder taken back" else "${com.lumera.app.youtube.YtReminders.MAX} reminders are set already. Take one back first")
                    }
                }
                if (signIn) TextChip("Sign in", modifier = Modifier.focusRequester(first)) { onSignIn() }
                TextChip(if (os && upcomingAt > 0L) "Check now" else osEn("Försök igen", "Try again"), lit = !os, modifier = if (remindable || signIn) Modifier else Modifier.focusRequester(first), onClick = onRetry)
                // (Neon Tokyo OS: offered only where Google's app is on the box: on one without it the
                // chip did nothing at all)
                val ytApp = remember { runCatching { context.packageManager.getPackageInfo("com.google.android.youtube.tv", 0); true }.getOrDefault(false) }
                if (video != null && (!os || ytApp)) TextChip(osEn("Öppna i YouTube-appen", if (os) "Open in YouTube" else "Open in the YouTube app")) {
                    // The safety net: Google's own app plays anything ours can't
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${video.id}"))
                        .setPackage("com.google.android.youtube.tv").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(intent) }
                }
                TextChip(osEn("Nästa video", "Next video"), onClick = onNext)
            }
        }
        if (os && upcomingAt > 0L) {
            // (Neon Tokyo OS: a stream still to come, as a page of its own: its picture at the left,
            // its name as the headline, when it begins counted down under it, the buttons below, all
            // on one left line; looks critic round 13 found the name the smallest words on an empty
            // centred page, m-88. Function critic round 9 asked for the wait itself)
            val left by androidx.compose.runtime.produceState(upcomingAt - System.currentTimeMillis(), upcomingAt) {
                while (true) { value = upcomingAt - System.currentTimeMillis(); com.lumera.app.youtube.delayInFront(1_000) }
            }
            // (on the 56 dp keyline, the picture's top on the badge's line: looks critic round 19, m-89)
            // (the buttons on a line of their own under the picture and the words, from the
            // picture's edge: squeezed beside the words, "Open in the YouTube app" took two lines
            // and the page's foot stood empty; looks critic round 20, m-89)
            // (a little under the middle: the badge and the bare foot under the buttons made the block
            // read as sitting high; looks critic round 27, m-89)
            Column(Modifier.width(848.dp).offset(y = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(360.dp, 203.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))) {
                    // (the sharp wide still first, and a little larger than its frame so the thin bars
                    // some uploads carry at their sides stay outside it: looks critic round 27 found
                    // black bars inside the frame, m-89)
                    val wides = remember(video?.id, thumb) { listOfNotNull(video?.id?.takeIf { it.length == 11 }?.let { "https://i.ytimg.com/vi/$it/hq720.jpg" }, video?.id?.takeIf { it.length == 11 }?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }, thumb).distinct() }
                    var tried by remember(video?.id) { mutableStateOf(0) }
                    val pic = wides.getOrNull(tried)
                    if (pic != null) AsyncImage(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { val z = maxOf(barsZoom(pic), 1.07f); scaleX = z; scaleY = z },
                        onError = { if (tried < wides.size - 1) tried++ })
                }
                Spacer(Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    CutText(
                        // (near-black on the amber: the eyebrow's own grey stood pale on it, looks critic round 12)
                        "UPCOMING", style = YtType.eyebrow(12.sp).copy(color = Color(0xFF1A1200), fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(bottom = 12.dp).clip(RoundedCornerShape(6.dp)).background(Yt.Sun).padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                    if (!video?.title.isNullOrBlank()) CutText(
                        playerTitle(video!!.title), style = YtType.headline(22.sp), maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    // (the wait counted, large, and when it begins under it: looks critic round 14
                    // found "Starts at 23:27" smaller than the name, m-89)
                    Text(startsCount(left, upcomingAt), style = YtType.display(32.sp), modifier = Modifier.padding(top = 14.dp))
                    startsWhen(upcomingAt)?.let { Text(it, style = Yt.body(17.sp, Yt.Muted, FontWeight.Medium), modifier = Modifier.padding(top = 2.dp)) }
                    Text(
                        "It plays here by itself as it begins. Stay on this page or go on browsing.",
                        style = Yt.body(15.sp, Yt.Muted).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
            buttons()
            }
        } else if (os) {
            // (Neon Tokyo OS: laid out as the end page is, the words and the buttons over a row of what
            // to watch instead, on the player's own left line)
            val rowIn by animateFloatAsState(if (instead.isEmpty()) 0f else 1f, tween(420), label = "instead")
            Column(Modifier.align(Alignment.TopStart).height(296.dp).padding(start = 56.dp).width(640.dp), verticalArrangement = Arrangement.Bottom) {
                // (with no name to put under it the two stood as one broken sentence; whole-OS critic round 68)
                val named = !com.lumera.app.os.NeonOs.active || title.isNotBlank() || !video?.title.isNullOrBlank()
                if (named) Text("CAN\u2019T PLAY", style = YtType.eyebrow(12.sp), maxLines = 1)
                CutText(
                    playerTitle(title.ifBlank { video?.title.orEmpty() }).ifBlank { if (named) "This video" else "This video can\u2019t play" }, style = YtType.headline(30.sp).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp)
                )
                // (one apostrophe on the page, the curly one, as the heading has it)
                Text(why.replace('\'', '\u2019'), style = Yt.body(16.sp, Yt.Muted, FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
                buttons()
            }
            if (instead.isNotEmpty()) Column(
                Modifier.align(Alignment.TopStart).padding(start = 56.dp, top = 316.dp, end = 56.dp).fillMaxWidth()
                    .graphicsLayer { alpha = rowIn; translationY = (1f - rowIn) * 22.dp.toPx(); compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
                    .onFocusChanged { inside = it.hasFocus }
            ) {
                Text("Watch instead", style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1)
                Row(Modifier.padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    instead.forEachIndexed { i, c ->
                        androidx.compose.runtime.key(c.id) {
                            Box(Modifier.width(194.dp)) {
                                YtCard(
                                    c, onClick = { onPick(c) }, onFocused = {}, fill = true,
                                    modifier = Modifier.focusProperties {
                                        up = first
                                        if (i == 0) left = FocusRequester.Cancel
                                        if (i == instead.lastIndex) right = FocusRequester.Cancel
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(620.dp)) {
            Text(osEn("Hoppsan", "Can't play this video"), style = YtType.display(44.sp))
            Text(why, style = Yt.body(17.sp, Yt.Muted), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 10.dp, bottom = 26.dp))
            buttons()
        }
    }
}

/** Neon Tokyo OS: a slow breath for the shapes that stand in for words still loading (0.55 to 1), read in a layer. */
@Composable
internal fun loadingBreath(): androidx.compose.runtime.State<Float> =
    androidx.compose.animation.core.rememberInfiniteTransition(label = "loading").animateFloat(
        0.55f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween<Float>(1100, easing = androidx.compose.animation.core.FastOutSlowInEasing), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "breath"
    )

/**
 * Neon Tokyo OS: the player's title without the tags in brackets that only repeat what the
 * picture shows ("(Official Video) (4K Remaster)"), so the name of the song or film fits one line.
 */
private val bracketTag = Regex("""\s*[\(\[][^\)\]]*(official|video|audio|4k|hd|hq|remaster|lyric|visuali[sz]er|music video|mv)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)

internal fun playerTitle(raw: String): String = raw.replace(bracketTag, "").trim().ifEmpty { raw }
    // (one space between words, as the cards have it: "Rick Astley   Medley" stood in the player; run 771, m-97)
    .let { if (com.lumera.app.os.NeonOs.active) it.replace(manySpaces, " ") else it }
    // (Neon Tokyo OS: " - " keeps to the words on both sides, never at a line's end or start:
    // whole-OS critic round 55, m-91 "...(Part 2) -" over "Rick Astley"; looks critic round 13)
    .let { if (com.lumera.app.os.NeonOs.active) titleBreaks(hangulKeepAll(it)) else it }

private val manySpaces = Regex("[ \\t\\u00A0\\u2000-\\u200A\\u3000]{2,}")

/** Neon Tokyo OS: YouTube's "Published on Oct 25, 2009" as "25 Oct 2009", the way dates read in the OS. */
internal fun osDate(published: String, today: java.time.LocalDate = java.time.LocalDate.now()): String {
    // (a stream still on: since when, short; looks critic round 44, m-107)
    if (published.startsWith("Started streaming ")) {
        val since = osDate(published.removePrefix("Started streaming ").removePrefix("on ").trim(), today)
        val short = com.lumera.app.youtube.HomeRows.shortAge(since).let { if (it != since) "$it ago" else it }
        return if (short == "Today") "Live since today" else if (short.endsWith(" ago")) "Started $short" else "Live since $short"
    }
    val bare = published.removePrefix("Published on ").removePrefix("Premiered ").removePrefix("Streamed live on ").trim()
    val m = Regex("^([A-Z][a-z]{2}) (\\d{1,2}), (\\d{4})$").find(bare) ?: return bare
    // (a date in the last week said the way the cards say it, "1 day ago", so a Short from
    // yesterday doesn't read as a date to work out: looks critic round 26)
    val days = runCatching {
        val month = java.time.Month.values().first { it.name.startsWith(m.groupValues[1].uppercase()) }
        java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.of(m.groupValues[3].toInt(), month, m.groupValues[2].toInt()), today)
    }.getOrNull()
    // (in the cards' own short form, "3d ago": looks critic round 29 found "3 days ago" in the
    // player beside "3d ago" on the cards)
    if (days != null && days in 0..6) return if (days == 0L) "Today" else "${days}d ago"
    return "${m.groupValues[2]} ${m.groupValues[1]} ${m.groupValues[3]}"
}


private val screenOnListeners = java.util.WeakHashMap<PlayerView, Player.Listener>()

/**
 * Neon Tokyo OS: the screen kept awake only while the picture plays or loads; paused, ended or
 * stopped on a problem, the TV's own sleep and screensaver come again (function critic round 16:
 * the layout's keepScreenOn kept a paused video's screen lit for good).
 */
@OptIn(UnstableApi::class)
internal fun PlayerView.screenOnWhilePlaying(player: Player) {
    if (!com.lumera.app.os.NeonOs.active) return
    fun apply(p: Player) {
        val on = p.playWhenReady && (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING)
        if (keepScreenOn != on) keepScreenOn = on
    }
    screenOnListeners.remove(this)?.let { player.removeListener(it) }
    val l = object : Player.Listener { override fun onEvents(p: Player, events: Player.Events) { apply(p) } }
    screenOnListeners[this] = l
    player.addListener(l)
    apply(player)
}

@OptIn(UnstableApi::class)
internal fun screenOnReleased(view: PlayerView) {
    screenOnListeners.remove(view)?.let { l -> view.player?.removeListener(l) }
}
