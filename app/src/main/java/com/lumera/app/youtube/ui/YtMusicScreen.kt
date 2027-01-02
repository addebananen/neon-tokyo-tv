package com.lumera.app.youtube.ui

import com.lumera.app.ui.motion.osBottomFade
import com.lumera.app.ui.motion.osTopFade
import androidx.compose.foundation.border
import com.lumera.app.os.NeonOs
import com.lumera.app.os.osEn
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.runtime.State
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.isActive
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtParty
import com.lumera.app.youtube.YtPlayback
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.launch

/** Neon Tokyo OS test hook (YouTubeActivity's `lyrics` extra): Now Playing turns to the song's words. */
internal val lyricsAsked = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** Neon Tokyo OS test hook: Now Playing's pane on Related (the CI's shot of it). */
internal val relatedAsked = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)
/** Neon Tokyo OS test hook: Now Playing goes to rest at once (the CI's shot of it). */
internal val restAsked = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

/** Neon Tokyo OS: how long Now Playing waits for a key before the song takes the screen. */
private const val REST_AFTER_MS = 45_000L

/**
 * The music player. An 80s city-pop night: a striped neon sun sets behind the cover while a
 * synthwave floor rolls towards you, and the record slides out of its sleeve and spins while the
 * song plays. The queue sits on the right; party mode puts a code there for friends' phones.
 *
 * The moving parts (record, floor) only run while music plays and are drawn in their own layers,
 * so the rest of the screen is never redrawn by them.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun YtMusicScreen(
    active: Boolean = true, onBack: () -> Unit, onSearch: () -> Unit, onShowVideo: () -> Unit, onPartyOptions: () -> Unit = {},
    /** Neon Tokyo OS: a song of the record (or the artist's) beside one with no words, and all of them */
    onRecord: (YtVideo, com.lumera.app.youtube.YtRow) -> Unit = { _, _ -> },
    /** Neon Tokyo OS: the page of who sings, or of the record, from their names under the title */
    onPage: (com.lumera.app.youtube.YtScreen) -> Unit = {},
    onOpen: (YtVideo) -> Unit = {}
) {
    val context = LocalContext.current
    val player = remember { YtPlayback.player(context) }
    val now by YtPlayback.state.collectAsState()
    val party by YtParty.info.collectAsState()
    var playing by remember { mutableStateOf(player.isPlaying) }
    // (Neon Tokyo OS: what the button says: Pause already while the song is on its way, as a press
    // then keeps it from starting; code critic, 25 Dec)
    var going by remember { mutableStateOf(YtPlayback.isPlaying()) }
    LaunchedEffect(now.loading, now.video?.id, now.problem) { going = YtPlayback.isPlaying() }
    // (on its way down to a pause it says Play already: critic round 72)
    val pausing by YtPlayback.pausing.collectAsState()
    // Read only by the progress bar and its times, so the clock never recomposes the whole screen
    val pos = remember { mutableLongStateOf(0L) }
    val dur = remember { mutableLongStateOf(0L) }
    // (Neon Tokyo OS: where the bar is being wound to: the presses add up, and the song jumps once)
    val seekScope = rememberCoroutineScope()
    val seekTo = remember { longArrayOf(-1L) }
    val seekJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    // (left within the third of a second it waits: the song jumps all the same)
    val seekFor = remember { arrayOfNulls<String>(1) }
    DisposableEffect(player) { onDispose { if (seekTo[0] >= 0 && seekFor[0] == YtPlayback.state.value.video?.id) player.seekTo(seekTo[0]) } }
    val playRequester = remember { FocusRequester() }
    // Neon Tokyo OS: More, and where the focus goes back to when its menu closes
    val moreRequester = remember { FocusRequester() }
    // Neon Tokyo OS: the sleep timer's own button from ten at night, and while one runs, and its
    // choices in the buttons' place ([SleepLine])
    val moonRequester = remember { FocusRequester() }
    var sleepOn by remember { mutableStateOf(false) }
    val sleepNow by YtPlayback.sleep.collectAsState()
    var deckHeight by remember { mutableIntStateOf(0) }
    // Neon Tokyo OS: the queue opened upwards on what has been played ([PlayedLine])
    var pastOpen by remember { mutableStateOf(false) }
    val pastRequester = remember { FocusRequester() }
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
    // Neon Tokyo OS: the name gone through to its page, and the song it stood under: Back from there
    // stands on it again (it stood on Pause, and an OK stopped the music; critic of an evening with music, round 5)
    val doors = remember { mapOf("artist" to FocusRequester(), "record" to FocusRequester()) }
    // (kept outside: this screen is let go of whole while a page stands over it)
    val throughNow = remember { mutableStateOf(through.takeIf { it.isNotEmpty() && it.substringAfter(' ') == YtPlayback.state.value.video?.id }?.substringBefore(' ')).also { through = "" } }
    // Neon Tokyo OS: the pane's row last in focus, in Related and beside a song with no words: what a
    // sheet or a menu opened from it gives the focus back to (it went to the tab, and the next song to
    // queue was six presses down again; critics of an evening with music, rounds 2 to 4)
    val paneRow = remember { arrayOfNulls<FocusRequester>(1) }
    val firstRowRequester = remember { FocusRequester() }
    val tabRequester = remember { FocusRequester() }
    // The right pane shows the queue or the song's words; the choice stays for the next songs
    var lyricsOn by remember { mutableStateOf(com.lumera.app.youtube.YtSettings.get(context).showLyrics) }
    // Neon Tokyo OS: or the song's Related, as YouTube Music's third tab (critic round 4 missed it):
    // for this visit only, the next time the pane opens on the queue or the words again
    var relatedOn by remember { mutableStateOf(false) }
    fun showLyrics(on: Boolean) { relatedOn = false; pastOpen = false; lyricsOn = on; com.lumera.app.youtube.YtSettings.get(context).showLyrics = on }
    // Neon Tokyo OS test hook: the CI's lyrics shot asks for the words on a screen already open
    LaunchedEffect(Unit) { if (NeonOs.active) lyricsAsked.collect { showLyrics(true); delay(120); runCatching { tabRequester.requestFocus() } } }
    // (the focus goes with it onto the Related tab, as picking it there does: run 395's shot had the
    // pane on Related with the focus still on Lyrics)
    LaunchedEffect(Unit) { if (NeonOs.active) relatedAsked.collect { relatedOn = true; android.util.Log.i("NeonYouTube", "now playing: Related shown"); delay(120); runCatching { tabRequester.requestFocus() } } }
    // Neon Tokyo OS: at rest after a while with no key while a song plays (MusicAmbient); the
    // first key only wakes the screen
    var keyAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var resting by remember { mutableStateOf(false) }
    var wakingKey by remember { mutableStateOf(false) }
    LaunchedEffect(keyAt, playing, active) {
        if (!NeonOs.active || !playing || !active || resting) return@LaunchedEffect
        // (at a party it comes by itself once the room has let the remote be: the wall then, not
        // another 45 seconds of buttons; party critic, 26 Dec)
        delay(if (YtParty.info.value?.people?.isNotEmpty() == true) (REST_AFTER_MS - com.lumera.app.youtube.YtNight.handsOff()).coerceIn(2_500L, REST_AFTER_MS) else REST_AFTER_MS)
        // (a bass being played to the song is somebody here too: not in the middle of a phrase)
        while (NeonOs.box && com.lumera.app.jam.JamRoots.playedAt.let { it > 0 && android.os.SystemClock.uptimeMillis() - it < 8_000L }) delay(1_000)
        resting = true
        android.util.Log.i("NeonYouTube", "now playing at rest")
    }
    // Neon Tokyo OS: how it looks then is chosen on it, the song in it ([RestLook])
    LaunchedEffect(Unit) { if (NeonOs.active) restLookAsked.collect { if (YtParty.info.value != null) return@collect; YtRestLook.init(context); resting = true; YtRestLook.choose(); android.util.Log.i("NeonYouTube", "rest look: chosen among, on ${YtRestLook.now.key}") } }
    LaunchedEffect(resting) { if (!resting) YtRestLook.leave() }
    DisposableEffect(Unit) { onDispose { YtRestLook.leave() } }
    LaunchedEffect(Unit) { if (NeonOs.active) restAsked.collect { resting = true; android.util.Log.i("NeonYouTube", "now playing at rest") } }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onEvents(player: Player, events: Player.Events) { going = YtPlayback.isPlaying() }
            // the clock loop rests while paused: a new song or a jump still shows on the bar
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                pos.longValue = player.currentPosition.coerceAtLeast(0)
                dur.longValue = player.duration.takeIf { it > 0 } ?: YtPlayback.state.value.video?.durationMs ?: 0
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // (Neon Tokyo OS: the screen kept awake while the music plays here, so no system screensaver
    // covers Now Playing, its rest or a party's join code; paused, it may sleep: function critic
    // round 17)
    val screenView = androidx.compose.ui.platform.LocalView.current
    val awake = NeonOs.active && playing && active
    DisposableEffect(screenView, awake) {
        if (awake) screenView.keepScreenOn = true
        onDispose { if (awake) screenView.keepScreenOn = false }
    }
    // Focus never leaves this screen while it shows. It lands on Play when the screen opens, and
    // comes back on its own when the thing that had it goes away: the song you picked (or the one
    // that just ended) leaves the queue, and its row with it. Back in the pane it goes to the queue's
    // new first song, otherwise to Play. Without this the remote had nothing to move, and the next
    // press went into the hidden feed underneath.
    var inside by remember { mutableStateOf(false) }
    var inPane by remember { mutableStateOf(false) }
    // (the song turned while the focus stood on its artist's name: it goes to the bar under it, not to
    // Play, where the OK meant for the name paused the music)
    val barRequester = remember { FocusRequester() }
    val namesLeft = remember { longArrayOf(0L) }
    val pastSongs = if (NeonOs.active) remember(now.history, now.upNext, now.video?.id) { playedBefore(now) } else emptyList()
    val queueList = rememberLazyListState(pastSongs.size.coerceAtMost(1))
    // (where the queue's own first song stands in its list)
    val pastCount by androidx.compose.runtime.rememberUpdatedState(pastSongs.size)
    fun queueTop(): Int = if (pastOpen) pastCount else pastCount.coerceAtMost(1)
    LaunchedEffect(Unit) { if (NeonOs.active) sleepAsked.collect { sleepOn = true } }
    LaunchedEffect(Unit) { if (NeonOs.active) playedAsked.collect { showLyrics(false); delay(200); returnTo = pastRequester; pastOpen = true } }
    // (folded again once the pane is left)
    LaunchedEffect(inPane, inside) { if (pastOpen && inside && !inPane) { delay(500); pastOpen = false } }
    // Neon Tokyo OS: More's menu closed: the focus goes back on More, whatever took it meanwhile
    // (runs 326 and 339: it came back on Play, so Right went to Next and a held OK skipped the song)
    LaunchedEffect(Unit) {
        if (NeonOs.active) YtCardMenu.closedFrom.collect { from ->
            if (from != YtCardMenu.Place.Playing) return@collect
            repeat(4) { delay(70); if (runCatching { moreRequester.requestFocus() }.isSuccess) return@collect }
        }
    }
    LaunchedEffect(lyricsOn, relatedOn, now.video?.id) { paneRow[0] = null }
    LaunchedEffect(inside, active) {
        // (back in, the way back from a menu is spent)
        if (inside) returnTo = null
        if (inside && throughNow.value != null) { delay(200); throughNow.value = null }
        if (inside || !active) return@LaunchedEffect
        delay(80)
        // a few tries: the screen may still be coming in, or the queue still settling
        repeat(12) { attempt ->
            if (inside) return@LaunchedEffect
            val target = when {
                returnTo != null && attempt < 4 -> returnTo!!
                throughNow.value != null && attempt < 6 -> doors.getValue(throughNow.value!!)
                attempt < 2 && namesLeft[0] > 0L && android.os.SystemClock.uptimeMillis() - namesLeft[0] < 700L -> barRequester
                attempt >= 4 -> playRequester
                inPane && attempt < 2 && paneRow[0] != null -> paneRow[0]!!
                inPane && !lyricsOn && !relatedOn && YtPlayback.state.value.upNext.isNotEmpty() -> {
                    // the first song may be scrolled away: bring it back so it can take focus
                    if (queueList.firstVisibleItemIndex != queueTop()) runCatching { queueList.scrollToItem(queueTop()) }
                    firstRowRequester
                }
                inPane -> tabRequester
                else -> playRequester
            }
            runCatching { target.requestFocus() }
            delay(120)
        }
    }
    // The clock moves only while the song plays and the screen shows: read once more on a pause
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(playing, lifecycle, lyricsOn, resting) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            do {
                pos.longValue = if (seekTo[0] >= 0) seekTo[0] else player.currentPosition.coerceAtLeast(0)
                dur.longValue = player.duration.takeIf { it > 0 } ?: YtPlayback.state.value.video?.durationMs ?: 0
                // timed words follow the song closely; the bar alone needs less
                delay(if (lyricsOn || (NeonOs.active && resting)) 200 else 500)
            } while (playing)
        }
    }

    val video = now.video
    // The album's own cover when it can be found; otherwise the middle of the video's picture
    val realCover by androidx.compose.runtime.produceState(video?.let { com.lumera.app.youtube.CoverArt.known(it) }, video?.id) {
        val v = video
        // (the new song's own picture at once, its known cover or its video's still, while its
        // cover is looked for: the last song's cover stood over the next one's name (run 493's
        // m-127); function critic round 9)
        value = v?.let { com.lumera.app.youtube.CoverArt.known(it) }
        if (v != null && value == null) value = com.lumera.app.youtube.CoverArt.find(v)
        // (Neon Tokyo OS: none found, the square cover of the video's own record on YouTube Music,
        // not the video's still with its burned-in marks: looks critic round 27, m-140)
        if (NeonOs.active && v != null && value == null) value = com.lumera.app.youtube.YtMusicApi.recordCover(v)
    }
    val cover = realCover ?: video?.let { "https://i.ytimg.com/vi/${it.id}/hqdefault.jpg" }
    // (Neon Tokyo OS: the next song's sleeve looked up and read ahead, so it comes in as itself
    // when the song turns, never as an empty plate or its video's still first)
    val nextSong = now.upNext.firstOrNull()?.takeIf { NeonOs.active && active }
    LaunchedEffect(nextSong?.id) {
        val n = nextSong ?: return@LaunchedEffect
        delay(2_500)
        val url = (com.lumera.app.youtube.CoverArt.known(n) ?: runCatching { com.lumera.app.youtube.CoverArt.find(n) }.getOrNull()) ?: return@LaunchedEffect
        coil.Coil.imageLoader(context.applicationContext).enqueue(ImageRequest.Builder(context.applicationContext).data(url).size(720).build())
    }
    // Neon Tokyo OS: the network away: how many songs go on from the disk, counted as they change
    val away by YtPlayback.netAway.collectAsState()
    LaunchedEffect(away != null, video?.id, now.upNext.size) {
        if (away == null) return@LaunchedEffect
        delay(400)
        // (back while this screen was away and nothing heard of it)
        if (YtPlayback.onlineNow()) { YtPlayback.netAway(null); return@LaunchedEffect }
        val n = YtPlayback.readyAhead()
        if (n >= 0 && YtPlayback.netAway.value != null) YtPlayback.netAway(n)
    }
    // Neon Tokyo OS: the cover's own colour, washed softly over the night behind everything
    val tone = if (NeonOs.active) rememberArtTone(cover) else null

    Box(
        Modifier
            .fillMaxSize()
            .background(Yt.Deep)
            .onPreviewKeyEvent { e ->
                if (NeonOs.active) {
                    // (the volume is turned with the resting screen left as it is: a party's wall gave way
                    // to the buttons every time someone turned it up; party critic, 26 Dec)
                    if (resting && (e.key == Key.VolumeUp || e.key == Key.VolumeDown || e.key == Key.VolumeMute)) return@onPreviewKeyEvent false
                    keyAt = System.currentTimeMillis()
                    // (its look being chosen: Left and Right turn it over, OK keeps it and the music has the
                    // screen, Back leaves it as it was)
                    if (resting && YtRestLook.choosing) {
                        val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                        val way = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                        if (way != 0 || ok || e.key == Key.DirectionUp || e.key == Key.DirectionDown) {
                            if (e.type == KeyEventType.KeyDown && way != 0) YtRestLook.turn(way)
                            // (one's own wall hangs three ways: Up and Down go through them)
                            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && (e.key == Key.DirectionUp || e.key == Key.DirectionDown)) YtRestLook.hangAnew(if (e.key == Key.DirectionDown) 1 else -1)
                            // (on the lift, which would wake the screen it is kept for)
                            if (e.type == KeyEventType.KeyUp && ok) YtRestLook.keep(context)
                            return@onPreviewKeyEvent true
                        }
                    }
                    // (the key that wakes the screen from rest does nothing else, its lift included)
                    // (a media key wakes it and does its own job too: the remote's Pause did nothing on
                    // the first press after the rest came, when it is most wanted; function critic round 35)
                    val mediaKey = e.key == Key.MediaPlayPause || e.key == Key.MediaPlay || e.key == Key.MediaPause || e.key == Key.MediaNext ||
                        e.key == Key.MediaPrevious || e.key == Key.MediaFastForward || e.key == Key.MediaRewind
                    if (resting && e.type == KeyEventType.KeyDown) android.util.Log.i("NeonYouTube", "rest: woken")
                    if (resting && e.type == KeyEventType.KeyDown && mediaKey) resting = false
                    if (resting && e.type == KeyEventType.KeyDown) { resting = false; wakingKey = true; return@onPreviewKeyEvent true }
                    if (wakingKey) { if (e.type == KeyEventType.KeyUp) wakingKey = false; return@onPreviewKeyEvent true }
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    // (through the player's own toggle: after a song ended or stopped, flipping playWhenReady did nothing)
                    // (Neon Tokyo OS: a remote's own Play plays and its Pause pauses; only Play/Pause
                    // toggles: function critic round 34 found Play pausing a playing song)
                    Key.MediaPlay -> { if (NeonOs.active) YtPlayback.resume() else player.playWhenReady = !player.playWhenReady; true }
                    Key.MediaPause -> { if (NeonOs.active) YtPlayback.hold() else player.playWhenReady = !player.playWhenReady; true }
                    Key.MediaPlayPause -> { if (NeonOs.active) YtPlayback.togglePause(byHand = true) else player.playWhenReady = !player.playWhenReady; true }
                    Key.MediaNext -> { YtPlayback.next(context); true }
                    Key.MediaPrevious -> { YtPlayback.previous(context); true }
                    Key.MediaFastForward -> { val t = player.currentPosition + 10_000; player.seekTo(t); pos.longValue = t; true }
                    Key.MediaRewind -> { val t = (player.currentPosition - 10_000).coerceAtLeast(0); player.seekTo(t); pos.longValue = t; true }
                    else -> false
                }
            }
            .onFocusChanged { inside = it.hasFocus }
            .focusGroup()
    ) {
        CityPopSky(cover, playing)
        if (tone != null) ArtWash { tone.value }
        // Neon Tokyo OS: the artist's own wide picture behind the cover, out into the empty third
        // beside it (looks critic round 44); a video's own wide picture fills that room itself
        if (NeonOs.active) ArtistBehind((video?.channelId ?: now.channelId)?.takeIf { now.music }, if (now.music) now.channel.ifBlank { video?.channel.orEmpty() } else "", active, shown = cover?.contains("ytimg") != true, tone = { tone?.value ?: Color(0xFF20242E) })

        // Neon Tokyo OS: on the OS's own keylines (75 and 1205 of a 1280 frame) as every other
        // screen; the queue's panel gives up a little width so the song's eight buttons keep room
        // (round 37: the sleeve stood 11 px and the panel 21 px past them)
        Row(
            Modifier.fillMaxSize().padding(
                start = if (NeonOs.active) 56.dp else 72.dp,
                end = if (NeonOs.active) 56.dp else 48.dp,
                top = if (NeonOs.active) 32.dp else 40.dp,
                bottom = if (NeonOs.active) 36.dp else 32.dp
            )
        ) {
            // Left: the record and the song. The sleeve takes what the title, the bar and the buttons
            // leave, so the buttons always stay on the screen (a 260 dp sleeve pushed them off it)
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (it.hasFocus) inPane = false }) {
            if (NeonOs.active) {
                // Neon Tokyo OS: Now Playing as a TV music app has it. The artwork large, rounded
                // and on a soft shadow, the song and who sings it under it, then the bar and the
                // buttons, the whole of it centred in the height with no hole in the middle. The
                // artwork takes what the rest leaves, up to 300 dp.
                //
                // The buttons come in two groups, the music's (shuffle, back, play, next) and the
                // song's (like, search & queue, video, party): 20 dp apart inside a group and 40
                // between them where the column has room for it. On a narrower column the gaps
                // shrink together, one to two, so all eight fit; the eighth used to be squeezed
                // to a sliver past the video button. Each button keeps a slot of its own size,
                // its focus label hanging free under it, so a long label no longer widens the
                // gaps round its button while a short one lets Play's halo touch its neighbours.
                // (step 4: nine buttons, the music's five with repeat, the song's four with More,
                // where the party, radio, dislike, playlists and the artist went; the discs 44 dp
                // so the gaps keep 10 dp or more on a 496 dp column)
                // (the sleep timer's among them all day: it came at ten at night, and every other one
                // shrank and moved for it; looks critic round 66, m-201)
                val moon = NeonOs.active
                val disc = if (moon) 40.dp else 44.dp
                val around = if (moon) 9 else 8
                val discs = disc * around + 56.dp
                val spare = (maxWidth - discs).coerceAtLeast(0.dp)
                // (the gap between the groups 24 dp at least, so the two groups read apart on the
                // narrow column too: looks critic round 34 found them one even row there)
                val inner = if (spare >= 170.dp) 20.dp else if (com.lumera.app.os.NeonOs.active) ((spare - minOf(24.dp, spare / 3)) / (around - 1)) else spare / 8.5f
                val between = if (spare >= 170.dp || !com.lumera.app.os.NeonOs.active) inner * 1.5f else minOf(24.dp, spare / 3)
                val rowWidth = discs + inner * (around - 1) + between
                val title = now.title.ifBlank { video?.title.orEmpty() }.ifBlank { if (now.loading) "Loading…" else "Now playing" }
                // (the names under the title take the focus from the bar alone: from the queue it goes to
                // the buttons, as before)
                var onBar by remember { mutableStateOf(false) }
                var onNames by remember { mutableStateOf(false) }
                // (the artist's name takes Up from the bar, whichever name stands nearer its middle)
                val artistDoor = doors.getValue("artist")
                var artistOpen by remember { mutableStateOf(false) }
                // (a song that can't play says so where the artist stands, and the next one comes by itself)
                val artist = now.problem?.let { p -> if (now.upNext.isNotEmpty()) "Can't play this song · the next one is coming" else p }
                    ?: now.channel.ifBlank { video?.channel.orEmpty() }.ifBlank { "YouTube Music" }
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    // (a song with no square sleeve shows its video's picture whole, 16:9, not cut
                    // to a square: round 43 found a music video's faces cropped in half)
                    // (the old sleeve goes as the new one comes, the way the music went: [songTurn])
                    val step = songStep()
                    AnimatedContent(
                        SongFace(video?.id, cover), contentKey = { it.id }, contentAlignment = Alignment.CenterStart,
                        transitionSpec = { songTurn(step) }, label = "sleeve", modifier = Modifier.weight(1f, fill = false)
                    ) { face ->
                        val wide = face.cover?.contains("ytimg") == true
                        val current = face.id == video?.id
                        OsArtwork(
                            face.cover, now.loading && current, { tone?.value ?: Yt.GlowDeep },
                            (if (current) Modifier.ytDoorway(face.id, 18.dp, song = true) else Modifier).sizeIn(maxWidth = if (wide) 520.dp else 340.dp, maxHeight = 340.dp).aspectRatio(if (wide) 16f / 9f else 1f),
                            home = current
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    AnimatedContent(
                        SongFace(video?.id, null, title, artist, of = video, guest = video?.id?.let { now.addedBy[it] }), contentKey = { it.id },
                        transitionSpec = { songTurn(step, behind = 80, deep = false) }, label = "song"
                    ) { face ->
                        val title = face.title
                        val artist = face.by
                        val video = face.of
                        // Still waiting for the song's name: quiet shapes where the words will stand, so the
                        // sleeve's own ring is the only thing that says it is loading
                        val waiting = face.id == now.video?.id && now.loading && now.title.isBlank() && video?.title.isNullOrBlank() && now.problem == null
                        if (waiting) {
                            val breath = loadingBreath()
                            Column(Modifier.graphicsLayer { alpha = breath.value }) {
                                Box(Modifier.padding(top = 6.dp).width(260.dp).height(24.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.09f)))
                                Box(Modifier.padding(top = 12.dp, bottom = 4.dp).width(150.dp).height(14.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.07f)))
                            }
                            return@AnimatedContent
                        }
                        Column {
                            rememberWhy(face.id)?.let { Text(it, style = Yt.body(13.sp, Color.White.copy(alpha = 0.55f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 2.dp)) }
                            CutText(title, style = Yt.body(26.sp, Color.White, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp).onFocusChanged { if (onNames && !it.hasFocus) namesLeft[0] = android.os.SystemClock.uptimeMillis(); onNames = it.hasFocus }) {
                                // (the names lead to their pages, one step up from the bar: More was the only
                                // way, some fourteen presses; critic of an evening with music, round 4)
                                val whose = video?.takeIf { face.id == now.video?.id && now.problem == null }?.let { v -> artistOf(v)?.let { (id, name) ->
                                    if (v.raw == null && v.kind == YtVideo.Kind.Music) com.lumera.app.youtube.YtScreen.MusicPage(id, name) else com.lumera.app.youtube.YtScreen.Channel(id, name)
                                } }
                                if (face.id == now.video?.id) androidx.compose.runtime.SideEffect { artistOpen = NeonOs.active && whose != null }
                                NameDoor(artist, Color.White.copy(alpha = 0.7f), Modifier.weight(1f, fill = false), "artist", open = { onBar || onNames || throughNow.value != null }, requester = artistDoor, onClick = whose?.let { { through = "artist ${now.video?.id}"; onPage(it) } })
                                // (the record it is on, quieter, where YouTube Music names it and the
                                // line has the room; looks critic round 44)
                                val albumNews by com.lumera.app.youtube.YtMusicApi.albumNews.collectAsState()
                                LaunchedEffect(video?.id) { video?.let { delay(1_500); com.lumera.app.youtube.YtMusicApi.findAlbum(it.copy(title = it.title.ifBlank { title }, channel = it.channel.ifBlank { artist })) } }
                                val record = remember(video?.id, title, now.upNext.size, albumNews) { video?.id?.let { id -> com.lumera.app.youtube.YtMusicParse.recordLine(com.lumera.app.youtube.YtMusicApi.albumLine(id), title, yearAlone = !com.lumera.app.os.NeonOs.active) } }
                                // (and where in it one is, while the record itself plays: critic of an
                                // evening with music, 26 Dec)
                                val nth by androidx.compose.runtime.produceState<String?>(null, video?.id, now.upNext.firstOrNull()?.id, albumNews) {
                                    val v = video?.takeIf { NeonOs.active && active && it.id == now.video?.id && com.lumera.app.youtube.YtRecord.playing(now) } ?: run { value = null; return@produceState }
                                    val on = (com.lumera.app.youtube.YtRecord.known(v) ?: run { delay(1_200); com.lumera.app.youtube.YtRecord.find(v) })?.takeIf { it.at > 0 && it.songs > 1 }
                                    val said = on?.let { "${it.at} of ${it.songs}" }
                                    if (on != null && said != value) android.util.Log.i("NeonYouTube", "record of ${v.id}: ${on.id}, song $said")
                                    value = said
                                }
                                // (a long album name is cut, its year first, rather than left out: critic
                                // of an evening with music, round 2)
                                val named = record?.let { r ->
                                    val room = 48 - artist.length
                                    val bare = r.substringBeforeLast("  \u00B7  ")
                                    if (r.length <= room) r else if (bare.length <= room) bare else if (room >= 14) bare.take(room - 1).trimEnd(' ', ',', '(', '-', ':') + "\u2026" else null
                                }
                                val said = listOfNotNull(named, nth?.takeIf { artist.length + (named?.length ?: 0) <= 50 }).joinToString("  \u00B7  ")
                                if (said.isNotEmpty() && now.problem == null && face.guest == null)
                                {
                                    Text("  \u00B7  ", style = Yt.body(16.sp, Color.White.copy(alpha = 0.5f), FontWeight.Medium), maxLines = 1)
                                    val on = video?.id?.takeIf { it == now.video?.id }?.let { com.lumera.app.youtube.YtMusicApi.albumOf(it) }
                                    NameDoor(said, Color.White.copy(alpha = 0.5f), Modifier, "record", open = { onBar || onNames || throughNow.value != null }, requester = doors.getValue("record"), onClick = on?.let { { through = "record ${now.video?.id}"; onPage(video?.let { v -> com.lumera.app.youtube.YtMusicApi.albumDoor(v) } ?: com.lumera.app.youtube.YtScreen.MusicPage(it, "")) } })
                                }
                                face.guest?.let { by ->
                                    // (Neon Tokyo OS: who picked it in the party's amber words, as the
                                    // queue's rows say it, not a filled chip here alone: looks critic round 16)
                                    // (after the same " · " the queue and the phones put there: looks critic round 18, m-135)
                                    if (NeonOs.active) {
                                        Text("  \u00B7  ", style = Yt.body(16.sp, Color.White.copy(alpha = 0.5f), FontWeight.Medium), maxLines = 1)
                                        Text("♪ $by", style = Yt.body(16.sp, Yt.Sun, FontWeight.Medium), maxLines = 1)
                                    } else {
                                        Spacer(Modifier.width(12.dp))
                                        Pill("♪ $by", Yt.Sun, dark = true)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Box(Modifier.width(rowWidth).onFocusChanged { onBar = it.hasFocus }) {
                        MusicProgress({ pos.longValue }, { dur.longValue }, downTo = playRequester, upTo = if (artistOpen) artistDoor else null, self = barRequester, rest = resting || !active, onSeekBy = { d ->
                            val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                            if (NeonOs.active) {
                                // (the place moves with the press, the song once the presses rest, as the
                                // video player's: every step held was a seek, heard as a stutter; critic round 72)
                                val t = ((if (seekTo[0] >= 0) seekTo[0] else player.currentPosition) + d).coerceIn(0, end)
                                seekTo[0] = t
                                pos.longValue = t
                                val on = now.video?.id
                                seekFor[0] = on
                                seekJob[0]?.cancel()
                                seekJob[0] = seekScope.launch {
                                    delay(320)
                                    if (YtPlayback.state.value.video?.id == on) player.seekTo(seekTo[0])
                                    seekTo[0] = -1L
                                }
                            } else {
                                val t = (player.currentPosition + d).coerceIn(0, end)
                                player.seekTo(t)
                                pos.longValue = t
                            }
                        })
                    }
                    Spacer(Modifier.height(10.dp))
                    if (sleepOn) SleepLine(
                        album = video?.let { com.lumera.app.youtube.YtMusicApi.albumOf(it.id) } != null && com.lumera.app.youtube.YtRecord.playing(now),
                        height = with(androidx.compose.ui.platform.LocalDensity.current) { deckHeight.toDp() },
                        onLeft = { sleepOn = false },
                        onDone = {
                            returnTo = moonRequester
                            sleepOn = false
                        }
                    )
                    else Row(Modifier.onSizeChanged { deckHeight = it.height }, verticalAlignment = Alignment.CenterVertically) {
                        DeckSlot(disc) { DeckButton(Icons.Rounded.Shuffle, if (now.shuffled) "Shuffle on" else "Shuffle", lit = now.shuffled, compact = true, tight = true, disc = disc, labelStart = true) { YtPlayback.toggleShuffle() } }
                        Spacer(Modifier.width(inner))
                        DeckSlot(disc) { DeckButton(Icons.Rounded.SkipPrevious, "Previous", compact = true, tight = true, disc = disc) { YtPlayback.previous(context) } }
                        Spacer(Modifier.width(inner))
                        DeckSlot(56.dp) {
                            val pauses = if (NeonOs.active) going && !pausing else playing
                            DeckButton(if (pauses) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (pauses) "Pause" else "Play", big = true, requester = playRequester, compact = true, tight = true, disc = 56.dp) {
                                YtPlayback.togglePause(byHand = true)
                            }
                        }
                        Spacer(Modifier.width(inner))
                        DeckSlot(disc) { DeckButton(Icons.Rounded.SkipNext, "Next", compact = true, tight = true, disc = disc) { YtPlayback.next(context) } }
                        Spacer(Modifier.width(inner))
                        DeckSlot(disc) {
                            val (icon, label) = when (now.repeat) {
                                com.lumera.app.youtube.YtRepeat.Off -> Icons.Rounded.Repeat to "Repeat off"
                                com.lumera.app.youtube.YtRepeat.All -> Icons.Rounded.Repeat to "Repeat all"
                                com.lumera.app.youtube.YtRepeat.One -> Icons.Rounded.RepeatOne to "Repeat one"
                            }
                            DeckButton(icon, label, lit = now.repeat != com.lumera.app.youtube.YtRepeat.Off, compact = true, tight = true, disc = disc) { YtPlayback.cycleRepeat() }
                        }
                        Spacer(Modifier.width(between))
                        DeckSlot(disc) { DeckButton(if (now.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (now.liked) "Liked" else "Like", lit = now.liked, compact = true, tight = true, disc = disc) { YtPlayback.toggleLike() } }
                        Spacer(Modifier.width(inner))
                        // (a list with a glass on it: a list with a plus is Save to a playlist everywhere else)
                        DeckSlot(disc) { DeckButton(Icons.AutoMirrored.Rounded.ManageSearch, "Search & queue", compact = true, tight = true, disc = disc, onClick = onSearch) }
                        Spacer(Modifier.width(inner))
                        DeckSlot(disc) {
                            // (dimmed where the record is known to have none: OK there only said so)
                            val none = video?.id?.let { com.lumera.app.youtube.YtMusicApi.soundOnly(it) } == true
                            Box(Modifier.graphicsLayer { alpha = if (none) 0.38f else 1f }) { DeckButton(Icons.Rounded.SmartDisplay, if (none) "No video" else "Show video", compact = true, tight = true, disc = disc) { onShowVideo() } }
                        }
                        Spacer(Modifier.width(inner))
                        if (moon) {
                            DeckSlot(disc) { DeckButton(Icons.Rounded.Bedtime, sleepLabel(sleepNow).replace(": ", "  \u00B7  "), lit = sleepNow != null, requester = moonRequester, compact = true, tight = true, disc = disc) { sleepOn = true } }
                            Spacer(Modifier.width(inner))
                        }
                        DeckSlot(disc) {
                            // (the party lives here now: lit while one is on, its options a row of the menu)
                            // (Neon Tokyo OS: where it stands, so its menu opens above it, not over it:
                            // whole-OS critic round 54 found the menu covering its own button)
                            // (Right from the last button lands on the first song to come, not on
                            // whichever row stands level with it: function critic round 15)
                            val paneScope = androidx.compose.runtime.rememberCoroutineScope()
                            Box(Modifier.onGloballyPositioned { YtCardMenu.playingButton = it.boundsInRoot() }
                                .onPreviewKeyEvent { e ->
                                    if (e.key != Key.DirectionRight || lyricsOn || relatedOn || now.upNext.isEmpty()) return@onPreviewKeyEvent false
                                    if (e.type == KeyEventType.KeyDown) paneScope.launch {
                                        if (queueList.firstVisibleItemIndex != queueTop()) runCatching { queueList.scrollToItem(queueTop()) }
                                        if (runCatching { firstRowRequester.requestFocus() }.isFailure) runCatching { tabRequester.requestFocus() }
                                    }
                                    true
                                }) {
                            DeckButton(Icons.Rounded.MoreHoriz, if (party != null) "More · party on" else "More", lit = party != null && !NeonOs.active /* (OS: the party card in the pane says it; a dot under More did not: looks critic round 6) */, requester = moreRequester, compact = true, tight = true, disc = disc) {
                                returnTo = moreRequester
                                now.video?.let { YtCardMenu.ask(it, YtCardMenu.Place.Playing) }
                            }
                            }
                        }
                    }
                }
            } else {
            val sleeve = (maxHeight - 300.dp).coerceIn(150.dp, 260.dp)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                Record(cover, playing, now.loading, sleeve)
                Spacer(Modifier.height(20.dp))
                AnimatedContent(
                    video?.id,
                    transitionSpec = { (fadeIn(tween(300, 120)) + slideInHorizontally(tween(420)) { it / 8 }) togetherWith (fadeOut(tween(160)) + slideOutHorizontally(tween(240)) { -it / 10 }) },
                    label = "song"
                ) { _ ->
                    Column {
                        CutText(if (NeonOs.active) com.lumera.app.launcher.keepLastWord(now.title) else now.title, style = YtType.display(30.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                            CutText(now.channel, style = Yt.body(19.sp, Yt.Muted, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (NeonOs.active) Modifier.weight(1f, fill = false) else Modifier)
                            now.video?.let { v -> now.addedBy[v.id] }?.let { by ->
                                if (NeonOs.active) {
                                    Text("  \u00B7  ", style = Yt.body(19.sp, Yt.Muted, FontWeight.Medium), maxLines = 1)
                                    Text("♪ $by", style = Yt.body(19.sp, Yt.Sun, FontWeight.Medium), maxLines = 1)
                                } else {
                                    Spacer(Modifier.width(12.dp))
                                    Pill("♪ $by", Yt.Sun, dark = true)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                MusicProgress({ pos.longValue }, { dur.longValue }, downTo = playRequester, onSeekBy = { d ->
                    // From the player's own place (it already counts a seek just made), so held
                    // presses add up instead of all starting from the last clock read
                    val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                    val t = (player.currentPosition + d).coerceIn(0, end)
                    player.seekTo(t)
                    pos.longValue = t
                })
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                    DeckButton(Icons.Rounded.Shuffle, osEn("Blanda", "Shuffle"), compact = true) { YtPlayback.shuffle() }
                    DeckButton(Icons.Rounded.SkipPrevious, osEn("Föregående", "Previous"), compact = true) { YtPlayback.previous(context) }
                    DeckButton(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) osEn("Pausa", "Pause") else osEn("Spela", "Play"), big = true, requester = playRequester, compact = true) {
                        if (player.isPlaying) player.pause() else player.play()
                    }
                    DeckButton(Icons.Rounded.SkipNext, osEn("Nästa", "Next"), compact = true) { YtPlayback.next(context) }
                    DeckButton(if (now.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp, if (now.liked) osEn("Gillad", "Liked") else osEn("Gilla", "Like"), lit = now.liked, compact = true) { YtPlayback.toggleLike() }
                    DeckButton(if (com.lumera.app.os.NeonOs.active) Icons.AutoMirrored.Rounded.PlaylistAdd else Icons.Rounded.Search, osEn("Sök & köa", "Search & queue"), compact = true, onClick = onSearch)
                    DeckButton(if (com.lumera.app.os.NeonOs.active) Icons.Rounded.SmartDisplay else Icons.Rounded.Tv, osEn("Visa video", "Show video"), compact = true) { onShowVideo() }
                    DeckButton(if (com.lumera.app.os.NeonOs.active) Icons.Rounded.Groups else Icons.Rounded.Celebration, if (party != null) osEn("Party på", "Party on") else "Party", lit = party != null, compact = true) {
                        if (party == null) YtParty.start(context) else YtParty.stop()
                    }
                }
            }
            }
            }
            Spacer(Modifier.width(if (NeonOs.active) 24.dp else 36.dp))
            // Right: party code and queue
            // A dark pane, so the cover behind never runs through the song names
            Column(
                Modifier.width(if (NeonOs.active) 328.dp else 356.dp).fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    // Neon Tokyo OS: the lighter night glass of the OS's own panels, the cover's
                    // colour coming through it, rather than a black slab
                    // (round 44: at 0.3 a pale sleeve's wash turned it grey: deeper)
                    .background(if (NeonOs.active) Yt.Top.copy(alpha = 0.58f) else Color.Black.copy(alpha = 0.42f))
                    .border(1.dp, if (NeonOs.active) Color.White.copy(alpha = 0.12f) else Yt.Glow.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                    .onFocusChanged { if (it.hasFocus) inPane = true }
                    .then(if (NeonOs.active) Modifier.onGloballyPositioned { YtCardMenu.queuePane = it.boundsInRoot() } else Modifier)
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            ) {
                // (Neon Tokyo OS: Up from the songs lands on the tab that is open. The nearest one took
                // the focus, and a tab in focus opens: Up from the queue brought the words, and kept
                // them as the choice: the speed critic, round 15)
                val tabs = if (NeonOs.active) Modifier.focusProperties { enter = { tabRequester } }.focusGroup() else Modifier
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp).then(tabs)) {
                    val queueOn = !lyricsOn && !relatedOn
                    // (three tabs in the OS: a little closer, so they and the count still fit the pane)
                    val tabPad = if (NeonOs.active) 12.dp else 16.dp
                    // (Neon Tokyo OS: how many you queued, in the tab that lists them: a count chip
                    // apart at the pane's end read as a fourth, unnamed tab; looks critic round 8)
                    // (and one name, whatever is in it: "Your queue" and "Up next" took turns and moved the
                    // other two tabs; looks critic round 66)
                    PaneTab(if (now.queued > 0 && !NeonOs.active) osEn("Din kö", "Your queue") else osEn("Härnäst", "Up next"), queueOn, if (queueOn) tabRequester else null, tabPad,
                        count = if (NeonOs.active) now.queued else 0) { showLyrics(false) }
                    PaneTab(osEn("Låttext", "Lyrics"), lyricsOn && !relatedOn, if (lyricsOn && !relatedOn) tabRequester else null, tabPad) { showLyrics(true) }
                    if (NeonOs.active) PaneTab("Related", relatedOn, if (relatedOn) tabRequester else null, tabPad) { pastOpen = false; relatedOn = true }
                }
                // (Neon Tokyo OS: what scrolls under the tabs fades into them rather than being cut
                // through a row: looks critic round 5 saw a sliced "a-ha" and a sliced lyric line)
                val paneFade = if (NeonOs.active) Modifier
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // (the words fade on their own list: LyricsLines)
                        // (with the played songs above it, only while a row is really cut there)
                        val fade = !relatedOn && !lyricsOn && queueCut(queueList, queueTop() > 0)
                        if (fade) drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = 28.dp.toPx()),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    } else Modifier
                AnimatedContent(if (relatedOn) 2 else if (lyricsOn) 1 else 0, modifier = paneFade, transitionSpec = { if (NeonOs.active) (fadeIn(tween(160)) + androidx.compose.animation.slideInHorizontally(tween(160)) { (if (targetState > initialState) 1 else -1) * it / 26 }) togetherWith fadeOut(tween(90)) else fadeIn(tween(220, 60)) togetherWith fadeOut(tween(140)) }, label = "pane") { pane ->
                    if (pane == 2) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalPaneRow provides paneRow) { RelatedPane(now.video, onOpen) }
                    } else if (pane == 1) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalPaneRow provides paneRow) { LyricsPane(now, { pos.longValue }, onRecord) { t -> player.seekTo(t); pos.longValue = t } }
                    } else Column {
                        AnimatedVisibility(party != null, enter = fadeIn(tween(240)) + scaleIn(spring(dampingRatio = 0.7f), initialScale = 0.9f), exit = fadeOut(tween(200))) {
                            // (Neon Tokyo OS: once guests are in, one short band, the code still on it
                            // for one who comes late, so the queue keeps its rows: the full card took
                            // 40 % of the pane; looks critic round 35, m-138)
                            party?.let { PartyCard(it, compact = NeonOs.active && it.guests.isNotEmpty(), onOpen = onPartyOptions) }
                        }
                        // (a song's menu closed goes back to the song it was about: it went to the first, and
                        // "Move it" moved the focus instead of the song; code critic round 68)
                        androidx.compose.runtime.CompositionLocalProvider(LocalPaneRow provides paneRow) { QueueList(now, firstRowRequester, queueList, away, onSearch, pastSongs, pastOpen, pastRequester,
                            onPast = { returnTo = pastRequester; pastOpen = true }, onFold = { pastOpen = false },
                            onAgain = { v -> pastOpen = false; YtPlayback.playAgain(context, v) }) { v ->
                            if (NeonOs.active) { YtPlayback.pickFromQueue(context, v); return@QueueList }
                            val at = now.upNext.indexOf(v)
                            // Picked from your own queue: it plays from there on. Picked from the
                            // radio after it: your queue stays and comes next (it used to be wiped)
                            val keep = if (at < now.queued) now.upNext.drop(at + 1).take((now.queued - at - 1).coerceAtLeast(0))
                                else if (NeonOs.active) now.upNext.take(now.queued) else emptyList()
                            YtPlayback.play(context, v, keep, true)
                        } }
                    }
                }
            }
        }
        // (Neon Tokyo OS: in the toasts' own slot over the song, never on the pane's tabs: looks critic round 5)
        // (Neon Tokyo OS: in the gap between the cover and the queue, short words: run 395's
        // sentence lay over the cover's corner; a wide video still fills that gap, so there it
        // sits on the still's own corner as a badge)
        // (Neon Tokyo OS: said on the time line instead, where the sleep timer's words sit: looks
        // critic round 17 found it floating between the cover and the pane, m-130)
        if (!NeonOs.active) SkipToast(now, Modifier.align(Alignment.TopEnd).padding(28.dp))
        if (NeonOs.active) MusicAmbient(resting && active, now, cover, { tone?.value ?: Yt.GlowDeep }, { pos.longValue }, { dur.longValue }, playing)
    }
}

/**
 * Behind everything: the song's cover, filling the screen softly out of focus, as Apple Music
 * and YouTube Music do on a TV. The blur is made once per cover ([SoftFocus]) and kept with the
 * picture, so nothing is blurred each frame and nothing moves behind the music.
 */
@Composable
private fun CityPopSky(cover: String?, @Suppress("UNUSED_PARAMETER") playing: Boolean) {
    val context = LocalContext.current
    // Neon Tokyo OS: the look's own night, the sleeve's colour pooled over it by [ArtWash] alone
    // (round 44 and 45: a pale sleeve blurred across the screen read as khaki and brown)
    if (NeonOs.active) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Yt.Top, Yt.Night, Yt.Night))))
        return
    }
    Box(Modifier.fillMaxSize()) {
        // The next cover fades in over the last one, alpha per draw (no offscreen buffers)
        com.lumera.app.ui.motion.LayeredFade(cover, Modifier.fillMaxSize(), durationMs = 900) { c, alpha ->
            AsyncImage(
                model = remember(c) { ImageRequest.Builder(context).data(c).size(48, 48).transformations(SoftFocus).build() },
                contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    this.alpha = 0.55f * alpha(); scaleX = 1.2f; scaleY = 1.2f
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                }
            )
        }
        // Dark enough for white type anywhere, darkest at the left where the song's name is
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.72f), 0.6f to Color.Black.copy(alpha = 0.45f), 1f to Color.Black.copy(alpha = 0.6f))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))))
    }
}

/**
 * Neon Tokyo OS: the cover's own colour (read once per cover by [com.lumera.app.ui.details.PosterColor],
 * the film pages' helper), easing from one song's to the next. A grey cover, or none, keeps the
 * OS's own deep blue.
 */
@Composable
private fun rememberArtTone(cover: String?): State<Color> {
    val context = LocalContext.current
    val found by androidx.compose.runtime.produceState(com.lumera.app.ui.details.PosterColor.cached(cover), cover) {
        val c = runCatching { com.lumera.app.ui.details.PosterColor.of(context.applicationContext, cover) }.getOrNull()
        if (isActive) value = c
    }
    return animateColorAsState(found?.let { Color(it) } ?: Yt.GlowDeep, tween(900), label = "artTone")
}

/**
 * Neon Tokyo OS: a soft wash of the cover's colour over the night, pooled behind the artwork and
 * faint everywhere else, so the white type stays easy to read. The colour is read while drawing.
 */
@Composable
private fun ArtWash(tone: () -> Color) {
    Box(
        Modifier.fillMaxSize().drawBehind {
            val c = washOf(tone())
            drawRect(
                Brush.radialGradient(
                    listOf(c.copy(alpha = 0.2f), c.copy(alpha = 0.07f), Color.Transparent),
                    center = Offset(size.width * 0.22f, size.height * 0.42f),
                    radius = size.width * 0.62f
                )
            )
            drawRect(Brush.verticalGradient(listOf(c.copy(alpha = 0.10f), Color.Transparent)))
        }
    )
}

/**
 * The cover's colour as it may light the night: one floor for every wash of a picture's colour
 * ([com.lumera.app.os.OsGlow]): a grey or white sleeve gives way to the look's own glow, and an
 * orange or yellow one is steered to coral, so the night never goes khaki or brown (rounds 45-46).
 */
private fun washOf(c: Color): Color = com.lumera.app.os.glowOf(c, Yt.GlowDeep)

/**
 * Neon Tokyo OS: the song's artwork, large, on rounded corners and a soft shadow that takes the
 * cover's colour. As on the sleeve, the last cover stays up while the next one comes in over it,
 * and a video's picture is zoomed past its black bars.
 */
@Composable
private fun OsArtwork(cover: String?, loading: Boolean, tone: () -> Color, modifier: Modifier, home: Boolean = false) {
    // (a video's still without the black bars drawn into it, and only a hair larger than its frame: a
    // set zoom of 1.12 cut the marks in the corners of the ones that have no bars; looks critic round 66)
    val zoom by animateFloatAsState(if (cover?.contains("ytimg") == true) 1.02f else 1f, tween(500), label = "artZoom")
    val ctx = LocalContext.current
    val shown = remember { arrayOf<String?>(null) }
    val request = remember(cover) {
        ImageRequest.Builder(ctx).data(cover)
            .artOf(cover)
            .apply { shown[0]?.takeIf { it != artKey(cover) }?.let { placeholderMemoryCacheKey(it) } }
            .crossfade(250)
            .build()
    }
    androidx.compose.runtime.SideEffect { shown[0] = artKey(cover) }
    Box(
        modifier
            // (where it stands, for the resting screen, which takes this very sleeve: [RestSleeve])
            .then(if (home) Modifier.onGloballyPositioned { c -> c.boundsInRoot().let { r -> if (r.width > 1f && r != RestSleeve.home) RestSleeve.home = r } } else Modifier)
            .graphicsLayer {
                alpha = if (RestSleeve.away) 0f else 1f
                shadowElevation = 28.dp.toPx()
                shape = RoundedCornerShape(18.dp)
                clip = true
                ambientShadowColor = Color.Black
                // (the cover's colour taken toward black, so it stays a shadow, never an amber halo:
                // round 45)
                spotShadowColor = androidx.compose.ui.graphics.lerp(washOf(tone()), Color.Black, 0.5f)
            }
            .background(Yt.Raised)
    ) {
        // (under the picture, so a song with no cover at all shows a note, not a blank square:
        // looks critic round 12, m-125; a real cover lands over it)
        if (!loading) androidx.compose.material3.Icon(
            Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.34f),
            modifier = Modifier.align(Alignment.Center).fillMaxSize(0.34f)
        )
        AsyncImage(request, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom })
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Transparent))))
        // (a wait that lasts: the thread along the sleeve's foot, never a ring over the picture; looks critic round 73)
        if (com.lumera.app.os.rememberOsWait(loading, after = 900)) OpeningLine(Modifier.align(Alignment.BottomCenter).padding(start = 20.dp, end = 20.dp, bottom = 14.dp).fillMaxWidth().height(THREAD))
    }
}

/** Neon Tokyo OS: where [cover] is kept as Now Playing and the rest screen show it: a video's still without its bars has a place of its own. */
internal fun artKey(cover: String?): String? = if (cover?.contains("ytimg") == true) "$cover#art" else cover

/** ... and asked for so: [NoBars] on a video's still. */
internal fun coil.request.ImageRequest.Builder.artOf(cover: String?) = apply { if (cover?.contains("ytimg") == true) { noBars(); memoryCacheKey(artKey(cover)) } }

/**
 * Neon Tokyo OS: a transport button in a slot exactly as wide as its disc. The label under it,
 * shown in focus, hangs free to either side, so it never pushes the buttons apart.
 */
@Composable
private fun DeckSlot(disc: Dp, content: @Composable () -> Unit) {
    Box(Modifier.width(disc).wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)) { content() }
}

/**
 * A cheap, smooth blur made once: the cover shrunk to a few pixels and grown back in steps, each
 * step filtered, which reads as soft focus without the blocky grid a single big stretch shows.
 */
private object SoftFocus : coil.transform.Transformation {
    override val cacheKey = "soft-focus-v1"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        var b = android.graphics.Bitmap.createScaledBitmap(input, 12, 12, true)
        var n = 12
        while (n < 192) {
            n *= 2
            b = android.graphics.Bitmap.createScaledBitmap(b, n, n, true)
        }
        return b
    }
}

/** The sleeve and its record: the record slides out when the song starts and spins while it plays. */
@Composable
private fun Record(cover: String?, playing: Boolean, loading: Boolean, sleeve: androidx.compose.ui.unit.Dp = 260.dp) {
    val out by animateFloatAsState(if (playing) 1f else 0.25f, spring(dampingRatio = 0.75f, stiffness = 90f), label = "out")
    val spin = remember { Animatable(0f) }
    LaunchedEffect(playing) {
        if (playing) while (true) {
            spin.animateTo(spin.value + 360f, tween(1800, easing = LinearEasing))
            if (spin.value > 3600f) spin.snapTo(spin.value % 360f)
        }
    }
    Box(Modifier.width(sleeve + sleeve * 0.58f).height(sleeve)) {
        // Record
        Canvas(
            Modifier
                .size(sleeve - 12.dp)
                .align(Alignment.CenterStart)
                .offset(x = 6.dp)
                .graphicsLayer { translationX = sleeve.toPx() * 0.54f * out; rotationZ = spin.value }
        ) {
            val r = size.minDimension / 2
            drawCircle(Color(0xFF0B0B10), r)
            for (i in 1..14) drawCircle(Color.White.copy(alpha = 0.035f), r * (0.42f + i * 0.04f), style = Stroke(1f))
            // A sheen that turns with the record
            drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.10f), Color.Transparent)), 0f, 360f, true)
            drawCircle(Color(0xFF2B2B2B), r * 0.34f)
            drawCircle(Color.White.copy(alpha = 0.16f), r * 0.34f, style = Stroke(1.5f))
            drawCircle(Color(0xFF0B0B10), r * 0.04f)
        }
        // Sleeve with the cover
        Box(
            Modifier
                .size(sleeve)
                .graphicsLayer { shadowElevation = 30.dp.toPx(); shape = RoundedCornerShape(10.dp); clip = true }
                .background(Yt.Raised)
        ) {
            // A video's picture has black bars round the cover: zoom past them; a real cover fills as it is
            val zoom by animateFloatAsState(if (cover?.contains("ytimg") == true) 1.34f else 1f, tween(500), label = "sleeveZoom")
            // The last picture stays up while the next comes in over it, so the sleeve never blinks empty
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val shown = remember { arrayOf<String?>(null) }
            val request = remember(cover) {
                coil.request.ImageRequest.Builder(ctx).data(cover)
                    .apply { shown[0]?.takeIf { it != cover }?.let { placeholderMemoryCacheKey(it) } }
                    .crossfade(250)
                    .build()
            }
            androidx.compose.runtime.SideEffect { shown[0] = cover }
            AsyncImage(request, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom })
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f), Color.Transparent, Color.Transparent))))
            if (loading) NeonSpinner(Modifier.align(Alignment.Center))
        }
    }
}

/** A party's news that a song came in (the rest: a skip, a removal, a guest coming or going). */
internal fun partyAdds(news: String): Boolean = !NeonOs.active || news.contains(" added ") || news.contains(" la till ")

/** A party's news as its line says it, the note before a song alone: "Erik skipped" wore it too (looks critic round 44). */
internal fun partyNews(news: String): String = if (partyAdds(news)) "\u266A $news" else news

/** The network away, on the time line for as long as it is: how far the music goes by itself. */
internal fun offlineLine(songs: Int): String = when {
    songs <= 0 -> "Offline  \u00B7  this song plays on"
    // (of what waits here, not of all the TV keeps: beside "18 songs" it said "3 more"; looks critic round 69)
    songs == 1 -> "Offline  \u00B7  the next song is on this TV"
    else -> "Offline  \u00B7  the next $songs songs are on this TV"
}

/** "Pauses in 14 min", "Pauses after this song": the sleep timer, under Now Playing's bar. */
private fun sleepLeft(s: com.lumera.app.youtube.YtPlayback.Sleep): String =
    if (s.endOfSong) "Pauses after this song" else if (s.endOfAlbum) "Pauses after this album" else "Pauses in ${((s.at - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L} min"

@Composable
private fun MusicProgress(pos: () -> Long, dur: () -> Long, downTo: FocusRequester, upTo: FocusRequester? = null, self: FocusRequester? = null, rest: Boolean = false, onSeekBy: (Long) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "mp")
    Column(Modifier.width(560.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(18.dp)
                // Down lands on Play, the middle of the row, not on whichever end is nearest
                .focusProperties { down = downTo; if (upTo != null) up = upTo }
                .then(if (self != null) Modifier.focusRequester(self) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val step = if (e.nativeKeyEvent.repeatCount > 6) 15_000L else 5_000L
                    when (e.key) {
                        Key.DirectionLeft -> { onSeekBy(-step); true }
                        Key.DirectionRight -> { onSeekBy(step); true }
                        else -> false
                    }
                }
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
        ) {
            val h = (4 + 3 * lit).dp.toPx()
            val y = size.height / 2 - h / 2
            val d = dur()
            val p = if (d > 0) (pos().toFloat() / d).coerceIn(0f, 1f) else 0f
            drawRoundRect(Color.White.copy(alpha = 0.18f), Offset(0f, y), Size(size.width, h), CornerRadius(h))
            drawRoundRect(Yt.RedGlow, Offset(0f, y - h), Size(size.width * p, h * 3f), CornerRadius(h * 1.5f), alpha = 0.16f)
            drawRoundRect(Yt.RedGlow, Offset(0f, y), Size(size.width * p, h), CornerRadius(h))
            drawCircle(Color.White, (5 + 4 * lit).dp.toPx(), Offset(size.width * p, size.height / 2))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            // Whole seconds only: the text changes once a second, not on every clock read
            val shownPos by remember { derivedStateOf { formatDuration(pos().coerceAtLeast(1)) } }
            // Neon Tokyo OS: the length shows as --:-- until it is known, as in the YouTube player
            val shownDur by remember { derivedStateOf { if (NeonOs.active && dur() <= 0) "--:--" else formatDuration(dur()) } }
            // (on the OS the times are white at 0.8, as the YouTube player's: round 49 read grey
            // times here against white ones there)
            val timeColor = if (NeonOs.active) Color.White.copy(alpha = 0.8f) else Yt.Muted
            Text(shownPos, style = Yt.body(13.sp, timeColor))
            Spacer(Modifier.weight(1f))
            // (Neon Tokyo OS: the sleep timer, while it runs, between the times; a part just skipped
            // said there for a moment first)
            if (NeonOs.active) {
                val away by YtPlayback.netAway.collectAsState()
                val playing = YtPlayback.state.collectAsState()
                val stopped by remember { androidx.compose.runtime.derivedStateOf { playing.value.problem != null } }
                val sleep by com.lumera.app.youtube.YtPlayback.sleep.collectAsState()
                val skipped by remember { com.lumera.app.youtube.YtPlayback.state.map { it.skipped }.distinctUntilChanged() }.collectAsState(null)
                var skipSaid by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(skipped) {
                    val sk = skipped ?: return@LaunchedEffect
                    if (System.currentTimeMillis() - sk.second > 3000) return@LaunchedEffect
                    // (one notice at a time: a party's news just said, "Erik skipped ...", has its
                    // moment first; looks critic round 23 read both at once, m-136)
                    // (and waits until the party's line has gone, PARTY_NEWS_MS: function critic round 24
                    // still read both together; never left out, the party's line tells of guests, not
                    // of a part skipped: function critic round 25)
                    // (and asked again after the wait: newer news may have come meanwhile; at most
                    // three waits: function critic round 26)
                    repeat(3) {
                        val partyAt = YtParty.info.value?.lastEventAt ?: 0L
                        val wait = if (partyAt > 0) PARTY_NEWS_MS + 300L - (android.os.SystemClock.uptimeMillis() - partyAt) else 0L
                        if (wait <= 0) return@repeat
                        delay(minOf(wait, PARTY_NEWS_MS + 300L))
                    }
                    skipSaid = osSkipped(sk.first)
                    delay(2600)
                    skipSaid = null
                }
                val s = sleep
                val said = skipSaid
                if (said != null) {
                    Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(15.dp).align(Alignment.CenterVertically))
                    Spacer(Modifier.width(6.dp))
                    Text(said, style = Yt.body(13.sp, Color.White, FontWeight.SemiBold), maxLines = 1)
                    Spacer(Modifier.weight(1f))
                } else if (s != null) {
                    val left by androidx.compose.runtime.produceState(sleepLeft(s), s) { while (true) { value = sleepLeft(s); com.lumera.app.youtube.delayInFront(10_000) } }
                    Text("\u263E  $left" + if (away != null) "  \u00B7  Offline" else "", style = Yt.body(13.sp, timeColor, FontWeight.Medium), maxLines = 1)
                    Spacer(Modifier.weight(1f))
                } else away?.let { n ->
                    Icon(Icons.Rounded.CloudOff, null, tint = Yt.Sun, modifier = Modifier.size(15.dp).align(Alignment.CenterVertically))
                    Spacer(Modifier.width(7.dp))
                    // (the song that needs the network says so itself, over this: nothing goes on then)
                    Text(if (stopped) "Offline" else offlineLine(n), style = Yt.body(13.sp, Color.White, FontWeight.Medium), maxLines = 1)
                    Spacer(Modifier.weight(1f))
                }
            }
            Text(shownDur, style = Yt.body(13.sp, timeColor))
        }
        // (with the bass in, the song's roots on their way along its two low strings: the page is played from)
        if (NeonOs.box) com.lumera.app.jam.RootsScore(Modifier.fillMaxWidth(), awake = !rest)
    }
}

/**
 * "Listen together" from the music tab: the party opens and this card shows its code and QR over
 * the tabs, so guests can join before any song plays. Their songs play here in turn.
 */
@Composable
fun PartySheet(visible: Boolean, onClose: () -> Unit, onKeep: (List<YtVideo>) -> Boolean = { false }) {
    // Neon Tokyo OS: the host's own sheet, with the night's rules and the guests
    if (NeonOs.active) { OsPartySheet(visible, onClose, onKeep); return }
    val party by YtParty.info.collectAsState()
    AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(160))) {
        val done = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { delay(80); done.requestFocus() } }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
            val pop = remember { Animatable(0.92f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f)) }
            Column(
                Modifier
                    .width(520.dp)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xF2141416))
                    .border(1.dp, Yt.Glow.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
                    .padding(24.dp)
            ) {
                Text(osEn("Lyssna tillsammans", "Listen together"), style = YtType.headline(26.sp))
                Text(
                    osEn("Alla med koden lägger till låtar från mobilen, även Spotify-länkar. De spelas här i tur och ordning.", "Anyone with the code adds songs from their phone, Spotify links too. They play here in turn."),
                    style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
                )
                party?.let { PartyCard(it) } ?: Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) { NeonSpinner(size = 40.dp) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.focusRequester(done)) { TextChip(osEn("Klar", "Done"), lit = true, onClick = onClose) }
                    if (party != null) TextChip(osEn("Avsluta party", "End party")) { YtParty.stop(); onClose() }
                }
            }
        }
    }
}

@Composable
private fun PartyCard(info: YtParty.Info, compact: Boolean = false, onOpen: () -> Unit = {}) {
    if (compact) { PartyBand(info, onOpen); return }
    val qr = remember(info.url) { com.lumera.app.ui.profiles.qrCode(info.url, 300) }
    // (Neon Tokyo OS: it takes the focus too, OK opening the party's sheet, as the band does once
    // guests are in: function critic round 37; a thin white rim, the plate would hide the QR's quiet zone)
    var cardFocused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 18.dp)
            .then(if (NeonOs.active) Modifier.onFocusChanged { cardFocused = it.isFocused }.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpen) else Modifier)
            .then(if (cardFocused) Modifier.border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(22.dp)) else Modifier)
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = if (cardFocused) 0.12f else 0.07f))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Green while the TV reaches the internet relay, amber while it reconnects
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (info.online) (if (com.lumera.app.os.NeonOs.active) Color(0xFF3EF0FF) else Color(0xFF3DFFA8)) else Yt.Sun))
                    Spacer(Modifier.width(8.dp))
                    Text(if (NeonOs.active) partyWord(info) else if (info.online) osEn("PARTY · ÖPPET", "PARTY · OPEN") else osEn("PARTY · ANSLUTER", "PARTY · CONNECTING"), style = YtType.eyebrow(11.sp, Yt.Sun))
                }
                Spacer(Modifier.height(6.dp))
                // (Neon Tokyo OS: sized to its column, so the code's last letter never goes under
                // the QR: looks critic round 5 read "DNX-HJ")
                Text(info.pretty, style = YtType.display(if (NeonOs.active) 34.sp else 44.sp, Yt.Text), maxLines = 1, softWrap = false)
                // (Neon Tokyo OS: the whole address, on two lines where it needs them: never cut;
                // looks critic round 6 found it ending in "…")
                // (quiet, broken after the host's name: looks critic round 17, m-130)
                CutText(if (NeonOs.active) info.shortUrl.replaceFirst(".io/", ".io/\u200B") else info.shortUrl, style = Yt.body(if (NeonOs.active) 13.sp else 14.sp, if (NeonOs.active) Yt.Muted else Yt.Text, if (NeonOs.active) FontWeight.Normal else FontWeight.Medium), maxLines = if (NeonOs.active) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
            if (NeonOs.active) Spacer(Modifier.width(12.dp))
            if (qr != null) Image(qr.asImageBitmap(), null, Modifier.size(if (NeonOs.active) 84.dp else 96.dp).clip(RoundedCornerShape(10.dp)))
        }
        Spacer(Modifier.height(10.dp))
        val g = info.guests
        Text(
            if (g.isEmpty()) osEn("Öppna adressen i mobilen och skriv koden, eller skanna. Funkar på 4G också.", "Open the address on your phone and enter the code, or scan. Works on 4G too.")
            else osEn("${g.size} med: ", "${g.size} here: ") + g.take(5).joinToString(", ") + if (g.size > 5) " +${g.size - 5}" else "",
            style = Yt.body(13.sp, Yt.Muted), maxLines = 2
        )
        // (Neon Tokyo OS: the party's news for a moment, PARTY_NEWS_MS, not for good: one notice at a
        // time with the skip note on the time line; function critic round 24, m-137)
        val newsAt = info.lastEventAt
        val newsOn by androidx.compose.runtime.produceState(true, newsAt) {
            value = true
            if (!NeonOs.active || newsAt <= 0L) return@produceState
            val left = PARTY_NEWS_MS - (android.os.SystemClock.uptimeMillis() - newsAt)
            if (left > 0) delay(left)
            value = false
        }
        // (Neon Tokyo OS: its line keeps its room, so the card holds its height as news comes and
        // goes: function critic round 25 saw the card jump)
        AnimatedContent(info.lastEvent?.takeIf { newsOn }, transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 2 }) togetherWith fadeOut(tween(150)) }, label = "partyEvent",
            modifier = if (NeonOs.active) Modifier.height(22.dp) else Modifier) { e ->
            if (e != null) CutText(partyNews(e), style = Yt.body(13.sp, if (partyAdds(e)) Yt.Sun else Yt.Text, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * Neon Tokyo OS: the party card folded to a band in the queue pane once guests are in: one line, the
 * open dot and the code, and the guests' own letters at its end; the party's news has the line for
 * its seconds (looks critic round 69: two lines of small words). It takes the focus, OK opening the
 * party's own sheet, on the queue rows' own white plate (function critic 36, looks critic 37).
 */
@Composable
private fun PartyBand(info: YtParty.Info, onOpen: () -> Unit = {}) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "band")
    Row(
        Modifier
            .fillMaxWidth()
            // (10 dp under the tab's dot, as the queue's first row keeps: looks critic round 38, m-138)
            .padding(top = 10.dp, bottom = 14.dp)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .drawBehind { drawRect(Color(0xFFF5F5F7), alpha = f) }
            .height(48.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(androidx.compose.ui.graphics.lerp(if (info.online) Color(0xFF3EF0FF) else Yt.Sun, if (info.online) Color(0xFF00838F) else Color(0xFF7A4E00), f)))
        Spacer(Modifier.width(10.dp))
        val newsAt = info.lastEventAt
        val newsOn by androidx.compose.runtime.produceState(true, newsAt) {
            value = true
            if (newsAt <= 0L) return@produceState
            val left = PARTY_NEWS_MS - (android.os.SystemClock.uptimeMillis() - newsAt)
            if (left > 0) delay(left)
            value = false
        }
        val news = info.lastEvent?.takeIf { newsOn }
        AnimatedContent(news, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "bandLine", modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { n ->
            if (n != null) CutText(partyNews(n), style = Yt.body(14.sp, androidx.compose.ui.graphics.lerp(if (partyAdds(n)) Yt.Sun else Yt.Text, if (partyAdds(n)) Color(0xFF7A4E00) else Color.Black, f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
            else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(info.pretty, style = YtType.display(20.sp, plateInk(Yt.Text, f)), maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                if (!info.online) Text("Connecting\u2026", style = Yt.body(13.sp, plateInk(Yt.Muted, f), FontWeight.Medium), maxLines = 1)
                else {
                    val here = info.people
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        here.take(5).forEach { InitialDisc(it.name, 26.dp, Modifier.border(1.5.dp, androidx.compose.ui.graphics.lerp(Yt.Night, Color(0xFFF5F5F7), f), CircleShape)) }
                    }
                    if (here.size > 5) Text("+${here.size - 5}", style = Yt.body(13.sp, plateInk(Yt.Muted, f), FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/** Neon Tokyo OS: how long a party's news stays on Now Playing's party card. */
internal const val PARTY_NEWS_MS = 8_000L

/** One of the right pane's two tabs: the queue or the words. Lit when chosen, white-hot in focus. */
@Composable
private fun PaneTab(label: String, selected: Boolean, requester: FocusRequester? = null, pad: Dp = 16.dp, count: Int = 0, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "tab")
    // (the number a white digit in a small red disc after the tab's name: a red digit on the grey
    // tab read too faint, and dimmed as a stray red mark; looks critic round 9, m-116/m-120)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .graphicsLayer { val s = 1f + 0.05f * f; scaleX = s; scaleY = s }
            .drawBehind {
                val r = CornerRadius(size.height / 2f)
                if (f > 0.01f) drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * f, style = Stroke(5.dp.toPx()))
                // (Neon Tokyo OS: the tab shown as every chosen chip is, a light plate with a dot under
                // it: looks critic round 18 found the tabs alone without, m-121)
                drawRoundRect(androidx.compose.ui.graphics.lerp(if (selected && NeonOs.active) Color(0x4DFFFFFF) else if (selected) Yt.Glow.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.07f), Yt.GlowCore, f), cornerRadius = r)
                if (selected && NeonOs.active) drawCircle(Color.White, 2.5.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width / 2f, size.height + 6.dp.toPx()), alpha = 1f - 0.4f * f)
            }
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            // (Neon Tokyo OS: the tab in focus is the one shown, as on tvOS: looks critic round 7
            // found the focus on Related over the words)
            .onFocusChanged { focused = it.isFocused; if (NeonOs.active && it.isFocused && !selected) onClick() }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = pad, vertical = 8.dp)
    ) {
        Text(label, style = Yt.body(14.sp, androidx.compose.ui.graphics.lerp(if (selected) Yt.Text else Yt.Muted, Color.Black, f), if (selected) FontWeight.Bold else FontWeight.Medium))
        if (count > 0) {
            Spacer(Modifier.width(7.dp))
            // (Neon Tokyo OS: in the tab's own quiet light: solid red read as an alert; looks critic round 44)
            val quiet = NeonOs.active
            Box(Modifier.size(19.dp).background(if (quiet) androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.2f), Color.Black.copy(alpha = 0.14f), f) else Yt.Red, CircleShape), contentAlignment = Alignment.Center) {
                Text(if (count > 99) "99" else "$count", style = Yt.body(11.sp, if (quiet) androidx.compose.ui.graphics.lerp(Color.White, Color.Black, f) else Color.White, FontWeight.SemiBold), maxLines = 1)
            }
        }
    }
}

/**
 * Neon Tokyo OS: the song's Related from YouTube Music: songs you might also like, playlists
 * and albums with it, artists like this one, each under its shelf's name. OK on a song asks
 * where it goes (play now or queue it), on anything else opens its page.
 */
@Composable
private fun RelatedPane(video: YtVideo?, onOpen: (YtVideo) -> Unit) {
    // Neon Tokyo OS: first the record the song is on, one press from its page, where the song is
    // marked and any other plays from there (critic of an evening with music, 26 Dec)
    val albumNews by com.lumera.app.youtube.YtMusicApi.albumNews.collectAsState()
    val record by androidx.compose.runtime.produceState(video?.takeIf { NeonOs.active }?.let { com.lumera.app.youtube.YtRecord.known(it) }, video?.id, albumNews) {
        val v = video?.takeIf { NeonOs.active } ?: run { value = null; return@produceState }
        value = com.lumera.app.youtube.YtRecord.known(v) ?: run { value = null; delay(400); com.lumera.app.youtube.YtRecord.find(v) }
    }
    // (Neon Tokyo OS: no answer is tried once more by itself, then offers Try again rather than
    // saying there is nothing: function critic round 5)
    var tries by remember(video?.id) { mutableIntStateOf(0) }
    var failed by remember(video?.id) { mutableStateOf(false) }
    // (Neon Tokyo OS: with no answer, or none, the songs this TV knows in Related's place, the same
    // artist's first, under a line saying where they're from: function and looks critics round 28
    // found a spinner that never went, m-139)
    var fromTv by remember(video?.id) { mutableStateOf(false) }
    // (the artist whose songs YouTube Music's search gave in Related's place, null when none)
    var searchedFor by remember(video?.id) { mutableStateOf<String?>(null) }
    // (the stand-in rows shown while Related is still being asked: function critic round 37)
    var stillAsking by remember(video?.id) { mutableStateOf(false) }
    val rows by androidx.compose.runtime.produceState<List<com.lumera.app.youtube.YtRow>?>(null, video?.id, tries) {
        value = null
        failed = false
        fromTv = false
        searchedFor = null
        stillAsking = false
        val v = video ?: run { value = emptyList(); return@produceState }
        // (the tab shows as the focus passes over it: asked for once it is rested on, unless it is known; critic round 74)
        if (NeonOs.active && tries == 0 && !com.lumera.app.youtube.YtMusicApi.relatedKnown(v.id)) delay(350)
        // (12 s at most for an answer: a refused ask that hangs must not hold the spinner for good)
        suspend fun ask() = kotlinx.coroutines.withTimeoutOrNull(12_000) { runCatching { com.lumera.app.youtube.YtMusicApi.related(v.id) } } ?: Result.failure(java.io.IOException("no answer in 12 s"))
        // (Neon Tokyo OS: no other take of the song playing among them, "(1985 Single Version)" and
        // the like: looks critic round 30, m-139)
        fun bare(t: String) = t.lowercase().replace(Regex("[(\\[].*?[)\\]]"), " ").filter { it.isLetterOrDigit() }
        val playing = bare(v.title)
        // (Neon Tokyo OS: the first artist in words, never "RickAstleyVEVO": function critic round 38)
        val artist = if (NeonOs.active) com.lumera.app.youtube.MusicListens.leadArtist(v.channel) else v.channel.substringBefore(" - Topic").trim()
        // (Neon Tokyo OS: YouTube Music's Songs search for the artist asked at once, beside Related,
        // so a refused Related has its stand-in rows in seconds: function critic round 36 counted
        // 34 s of waiting, the search asked only after both tries)
        val searchAsk = if (NeonOs.active && artist.isNotBlank()) async {
            kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { com.lumera.app.youtube.YtMusicApi.searchKind(artist, -1) }.getOrNull() }.orEmpty().flatMap { it.items }
        } else null
        // (Neon Tokyo OS: and the songs of artists like this one, from the artist page's "Fans might
        // also like", asked beside them: the stand-in was one artist alone; function critic round 40)
        val similarAsk: kotlinx.coroutines.Deferred<List<YtVideo>>? = if (NeonOs.active && artist.isNotBlank()) async {
            kotlinx.coroutines.withTimeoutOrNull(20_000) { runCatching { com.lumera.app.youtube.YtMusicApi.similarSongs(artist, v.channelId) }.getOrNull() }.orEmpty()
        } else null
        // (with no answer, or none: more by the artist from that search, then the songs this TV knows)
        suspend fun standIn(wait: Boolean = true): List<com.lumera.app.youtube.YtRow> {
            val nope = com.lumera.app.youtube.MusicListens.disliked()
            val known = (com.lumera.app.youtube.MusicListens.liked() + com.lumera.app.youtube.MusicListens.all())
                .filter { it.playable && it.id != v.id && it.id !in nope && it.kind != YtVideo.Kind.Playlist && it.kind != YtVideo.Kind.Channel }.distinctBy { it.id }
            val key = com.lumera.app.youtube.MusicListens.artistKeyOf(v.channel)
            val heardSame = if (artist.isBlank()) emptyList() else known.filter { com.lumera.app.youtube.MusicListens.artistKeyOf(it.channel) == key || com.lumera.app.youtube.MusicListens.sameArtist(v.channel, it.channel) }
            // (the artist's own songs only, never another take of the one playing: function critic round 36)
            // (without waiting for a slow search when asked so: the TV's own songs at 3 s, the
            // search's merged in when it lands; function critic round 39)
            // (a search called off, read as none: its await threw)
            val searched = (if (wait || searchAsk?.isCompleted == true) searchAsk?.takeUnless { it.isCancelled }?.let { a -> runCatching { a.await() }.getOrNull() } else null).orEmpty()
                .filter { it.playable && it.kind == YtVideo.Kind.Music && !it.isLive && it.id != v.id && it.id !in nope && bare(it.title) != playing }
                .filter { com.lumera.app.youtube.MusicListens.sameArtist(v.channel, it.channel) }
                .filterNot { com.lumera.app.youtube.SongMatch.same(v.title, listOf(v.channel), it.title) }
            searchedFor = if (searched.isNotEmpty()) artist else null
            val same = (searched + heardSame).distinctBy { it.id }
            // (only once come: never held for)
            val similar = (if (similarAsk?.isCompleted == true) similarAsk.await() else null).orEmpty()
                .filter { it.playable && it.id != v.id && it.id !in nope && same.none { s -> s.id == it.id } && !com.lumera.app.youtube.YtLocalLists.channelTurnedDown(it) }
            val rest = known.filter { it !in heardSame && similar.none { s -> s.id == it.id } }
            return listOfNotNull(
                same.takeIf { it.isNotEmpty() }?.let { com.lumera.app.youtube.YtRow("More by $artist", it.take(12), null, 0) },
                similar.takeIf { it.isNotEmpty() }?.let { com.lumera.app.youtube.YtRow("You might also like", it.take(12), null, 0) },
                rest.takeIf { it.isNotEmpty() }?.let { com.lumera.app.youtube.YtRow("Heard on this TV", it.take(20), null, 0) }
            )
        }
        // (Neon Tokyo OS: Related slow to answer, the artist's songs from the search shown after 3 s
        // under a line saying Related is still asked, and swapped for it when it comes: function
        // critic round 37 found them held back until Related's first ask failed, up to 12 s)
        val early = if (NeonOs.active && searchAsk != null) launch {
            delay(3_000)
            val searchDone = searchAsk.isCompleted
            val local = standIn(wait = false)
            // (the songs this TV knows too when the search found none: function critic round 38)
            if (value == null && local.isNotEmpty()) {
                android.util.Log.i("NeonYouTube", "related for ${v.id}: ${local.sumOf { it.items.size }} songs by the artist while Related is still asked")
                stillAsking = true
                fromTv = true
                value = local
            }
            if (!searchDone) {
                val fuller = standIn()
                if ((value == null || stillAsking) && fuller.isNotEmpty()) {
                    android.util.Log.i("NeonYouTube", "related for ${v.id}: ${fuller.sumOf { it.items.size }} songs with the search's while Related is still asked")
                    stillAsking = true
                    fromTv = true
                    value = fuller
                }
            }
            // (and once the artists like it come, while the stand-ins still stand: their row added)
            if (similarAsk != null && similarAsk.await().isNotEmpty() && stillAsking && fromTv) {
                val withLikes = standIn(wait = false)
                if (withLikes.any { it.title == "You might also like" }) {
                    android.util.Log.i("NeonYouTube", "related for ${v.id}: songs by artists like it added while Related is still asked")
                    value = withLikes
                }
            }
        } else null
        var got = ask()
        early?.cancel()
        if (got.isSuccess && got.getOrNull().orEmpty().isNotEmpty()) { fromTv = false; searchedFor = null }
        stillAsking = false
        // (whether YouTube Music itself refused, not whether stand-ins stand: a second ask that
        // answered with nothing said "didn't answer"; function critic round 37)
        var refused = got.isFailure
        var refusedWhy = got.exceptionOrNull()?.message
        if (got.isFailure && NeonOs.active) {
            // (the stand-in rows shown at once, Related asked once more behind them)
            val local = standIn()
            if (local.isNotEmpty()) {
                android.util.Log.i("NeonYouTube", "related for ${v.id}: ${local.sumOf { it.items.size }} songs from this TV in its place while it is asked again")
                failed = true
                fromTv = true
                value = local
            }
            delay(2_500)
            got = ask()
            refused = got.isFailure
            refusedWhy = got.exceptionOrNull()?.message
            if (got.isSuccess && got.getOrNull().orEmpty().isNotEmpty()) { failed = false; fromTv = false; searchedFor = null }
            else if (local.isNotEmpty()) {
                got = Result.success(emptyList())
                // (made again now the artists like it may have come)
                standIn().takeIf { a -> a.sumOf { it.items.size } > local.sumOf { it.items.size } }?.let { value = it }
            }
        }
        if (refused) android.util.Log.w("NeonYouTube", "related for ${v.id}: no answer ($refusedWhy)")
        failed = refused && NeonOs.active
        if (!fromTv || got.getOrNull().orEmpty().isNotEmpty()) value = got.getOrNull().orEmpty().let { rows ->
            if (!NeonOs.active || playing.length < 3) rows
            else rows.map { r -> r.copy(items = r.items.filterNot { it.kind != YtVideo.Kind.Playlist && it.kind != YtVideo.Kind.Channel && bare(it.title) == playing }) }.filter { it.items.isNotEmpty() }
        }
        if (NeonOs.active && value.orEmpty().isEmpty()) {
            val local = standIn()
            if (local.isNotEmpty()) {
                android.util.Log.i("NeonYouTube", "related for ${v.id}: ${local.sumOf { it.items.size }} songs from this TV in its place")
                fromTv = true
                value = local
            }
        }
        searchAsk?.cancel()
        // (Neon Tokyo OS: the songs' lengths asked after, as the queue's are, so the column on the
        // right is never empty: looks critic round 17 found Related without any, m-132)
        val shown = value.orEmpty()
        if (NeonOs.active && shown.isNotEmpty()) {
            val need = shown.flatMap { it.items }.filter { it.playable && it.durationMs <= 0 && it.kind != YtVideo.Kind.Playlist && it.kind != YtVideo.Kind.Channel }
                .map { it.id }.distinct().take(60)
            if (need.isNotEmpty()) {
                val lens = runCatching { com.lumera.app.youtube.YtMusicApi.lengths(need) }.getOrDefault(emptyMap())
                if (lens.isNotEmpty()) value = shown.map { r -> r.copy(items = r.items.map { v -> lens[v.id]?.let { v.copy(durationMs = it) } ?: v }) }
            }
        }
        // (Neon Tokyo OS: the artists like it still coming once Related refused, quickly: their row
        // added when they land, the wait above having been called off with Related's answer;
        // function critic round 41)
        if (NeonOs.active && fromTv && similarAsk != null && !similarAsk.isCompleted) {
            val likes = runCatching { similarAsk.await() }.getOrDefault(emptyList())
            if (likes.isNotEmpty() && fromTv && value.orEmpty().none { it.title == "You might also like" }) {
                val withLikes = standIn(wait = false)
                if (withLikes.any { it.title == "You might also like" }) {
                    android.util.Log.i("NeonYouTube", "related for ${v.id}: songs by artists like it added to the stand-ins")
                    val lens = value.orEmpty().flatMap { it.items }.filter { it.durationMs > 0 }.associate { it.id to it.durationMs }
                    value = withLikes.map { r -> r.copy(items = r.items.map { s -> lens[s.id]?.let { s.copy(durationMs = it) } ?: s }) }
                }
            }
        }
    }
    val list = rows
    when {
        // (Neon Tokyo OS: the rows to come as quiet shapes, breathing, where they will stand, the
        // heading's place too, and the words under them: looks critic round 35 asked for the
        // shapes of the list rather than a spinner in the middle of the pane)
        list == null -> if (NeonOs.active) Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp)) {
            val breath = loadingBreath()
            Column(Modifier.graphicsLayer { alpha = breath.value }) {
                Box(Modifier.padding(start = 8.dp, top = 3.dp, bottom = 9.dp).width(132.dp).height(9.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.08f)))
                listOf(0.74f, 0.58f, 0.66f, 0.5f, 0.7f).forEachIndexed { i, w ->
                    Row(Modifier.fillMaxWidth().padding(8.dp).padding(top = if (i == 0) 0.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.07f)))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth(w).height(12.dp).clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = 0.08f)))
                            Box(Modifier.padding(top = 8.dp).fillMaxWidth(w * 0.55f).height(9.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.06f)))
                        }
                    }
                }
            }
        } else Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { NeonSpinner(size = 32.dp) }
        // (centred where the spinner stood, as the lyrics pane's own notes are: looks critic round 29)
        failed && !fromTv -> Column(Modifier.fillMaxWidth().padding(top = if (NeonOs.active) 40.dp else 8.dp, start = 8.dp, end = 8.dp), horizontalAlignment = if (NeonOs.active) Alignment.CenterHorizontally else Alignment.Start) {
            Text("Couldn\u2019t reach YouTube Music", style = Yt.body(14.sp, Yt.Muted))
            Spacer(Modifier.height(12.dp))
            TextChip("Try again") { tries++ }
        }
        list.isEmpty() -> if (NeonOs.active) Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
            Text("Nothing related for this song", style = Yt.body(14.sp, Yt.Muted))
        } else Text("Nothing related for this song", style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(8.dp))
        else -> {
            // (Neon Tokyo OS: a section with more than eight opens whole in place, the focus on its
            // ninth: function critic round 6 found the rest of "You might also like" out of reach)
            // (keyed on the songs, not the list: the lengths filled in a second later are the same
            // songs, and an opened Show all closed and the focus went to the first row then;
            // function critic round 39)
            val songIds = list.flatMap { r -> r.items.map { it.id } }
            var whole by remember(songIds) { mutableStateOf(emptySet<Int>()) }
            val ninth = remember { FocusRequester() }
            var opened by remember { mutableStateOf(-1) }
            // (Neon Tokyo OS: on the queue's own inset, its shelves' names as the pane's other
            // headings, tracked capitals: looks critic round 16 set Related beside Up next, m-132/m-121)
            // (Neon Tokyo OS: its rows past the pane's foot melt away as the queue's do, never cut
            // hard: looks critic round 26, m-139)
            val relatedList = androidx.compose.foundation.lazy.rememberLazyListState()
            // (Neon Tokyo OS: the rows swapped while the remote is in them, stand-ins for Related,
            // hand the focus to the new first row instead of dropping it out of the pane: function
            // critic round 38)
            val firstRow = remember { FocusRequester() }
            val inside = remember { longArrayOf(0L, 0L) } // [0] = 1 while inside, [1] = when it left
            // (the song in focus: kept there when the new rows still hold it, the first row only
            // when it went; function critic round 39)
            val focusedKey = remember { arrayOfNulls<String>(1) }
            // Neon Tokyo OS: what this TV has lived through with the song, over what goes with it ([com.lumera.app.youtube.MusicDiary.story])
            val story by androidx.compose.runtime.produceState<Pair<String, String>?>(null, video?.id) {
                value = null
                if (NeonOs.active && video != null && YtParty.info.value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicDiary.story(YtPlayback.songId() ?: video.id, System.currentTimeMillis()) }
                    ?.also { android.util.Log.i("NeonYouTube", "related for ${video.id}: ${it.first}") }
            }
            // (it comes a moment after the rows, over them: the list held on to its first row and it stood out of sight)
            LaunchedEffect(story != null) { if (story != null && relatedList.firstVisibleItemIndex <= 1) relatedList.scrollToItem(0) }
            LaunchedEffect(songIds) {
                if (!NeonOs.active) return@LaunchedEffect
                kotlinx.coroutines.delay(60)
                val stays = focusedKey[0]?.let { k -> k == record?.let { YtVideo.bare(it.id).copy(kind = YtVideo.Kind.Playlist).key } || list.any { r -> r.items.any { it.key == k } } } == true
                if (!stays && (inside[0] == 1L || android.os.SystemClock.uptimeMillis() - inside[1] < 600)) runCatching { firstRow.requestFocus() }
            }
            LazyColumn(
                state = relatedList,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = if (NeonOs.active) PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 40.dp) else PaddingValues(0.dp),
                modifier = Modifier.osBottomFade(56.dp) {
                    val info = relatedList.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()
                    relatedList.canScrollForward && last != null && last.offset + last.size > info.viewportEndOffset - info.afterContentPadding
                }.osTopFade(36.dp, clear = 0.55f) { relatedList.canScrollBackward }
                    .onFocusChanged { if (it.hasFocus) inside[0] = 1L else if (inside[0] == 1L) { inside[0] = 0L; inside[1] = android.os.SystemClock.uptimeMillis() } }
            ) {
                if (fromTv) item(key = "fromTv") {
                    Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 14.dp)) {
                        // (the artists like it named too once their row stands: function critic round 40)
                        val likes = list.any { it.title == "You might also like" }
                        Text(
                            // (one short quiet line, what these are, the reason in a word: the long
                            // apology read as an error page; looks critic round 41)
                            run {
                                val what = searchedFor?.let { a -> if (likes) "More by $a and artists like them" else "More by $a" } ?: if (likes) "Songs by artists like this one" else "Songs this TV knows"
                                when {
                                    stillAsking -> "$what, while Related loads."
                                    failed -> "$what. Couldn\u2019t load related songs."
                                    else -> "$what. Nothing related on YouTube Music."
                                }
                            },
                            style = Yt.body(14.sp, Yt.Muted)
                        )
                        if (failed) { Spacer(Modifier.height(10.dp)); TextChip("Try again") { tries++ } }
                    }
                }
                story?.let { (heard, began) ->
                    item(key = "story") {
                        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 16.dp)) {
                            Text(heard, style = Yt.body(15.sp, Color.White.copy(alpha = 0.92f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(began, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                record?.let { rec ->
                    item(key = "record") {
                        Column {
                            Text("THE ALBUM IT\u2019S ON", style = YtType.eyebrow(11.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                            val card = remember(rec.id, rec.at) {
                                YtVideo.bare(rec.id).copy(
                                    kind = YtVideo.Kind.Playlist, title = rec.page.title, thumb = rec.page.thumb,
                                    channel = listOfNotNull(if (rec.at > 0) "${rec.at} of ${rec.songs}" else "${rec.songs} songs", rec.page.subtitle.let { Regex("\\b(19|20)\\d{2}\\b").find(it)?.value }).joinToString("  \u00B7  ")
                                )
                            }
                            Box(Modifier.onFocusChanged { if (it.hasFocus) focusedKey[0] = card.key }) { RelatedRow(card, onOpen) }
                        }
                    }
                }
                list.forEachIndexed { r, row ->
                    item(key = "h$r") {
                        if (NeonOs.active) CutText(
                            row.title.uppercase(), style = YtType.eyebrow(11.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp, top = if (r == 0 && record == null) 0.dp else 14.dp, bottom = 4.dp)
                        )
                        else CutText(
                            row.title, style = Yt.body(12.sp, Color.White.copy(alpha = 0.62f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp, top = if (r == 0) 0.dp else 14.dp, bottom = 4.dp)
                        )
                    }
                    val all = NeonOs.active && r in whole
                    // (keyed by the song, not its place, so a song that stays keeps its row and the focus)
                    itemsIndexed(row.items.take(if (all) 40 else 8).let { l -> if (NeonOs.active) l.distinctBy { it.key } else l }, key = { i, v -> if (NeonOs.active) "r$r-${v.key}" else "r$r-$i-${v.key}" }) { i, v ->
                        Box((if (all && i == 8 && opened == r) Modifier.focusRequester(ninth) else Modifier).then(if (r == 0 && i == 0) Modifier.focusRequester(firstRow) else Modifier)
                            .onFocusChanged { if (it.hasFocus) focusedKey[0] = v.key }) { RelatedRow(v, onOpen) }
                    }
                    if (NeonOs.active && !all && row.items.size > 8) item(key = "all$r") {
                        Box(Modifier.padding(start = 4.dp, top = 6.dp)) {
                            TextChip(if (row.items.size <= 40) "Show all ${row.items.size}" else "Show ${40 - 8} more") {
                                opened = r
                                whole = whole + r
                                android.util.Log.i("YtPlayer", "related: ${row.title} shown whole")
                            }
                        }
                    }
                }
            }
            LaunchedEffect(opened, whole) { if (opened >= 0 && opened in whole) { kotlinx.coroutines.delay(60); runCatching { ninth.requestFocus() } } }
        }
    }
}

/** Neon Tokyo OS: the pane's row last in focus ([YtMusicScreen]). */
private val LocalPaneRow = androidx.compose.runtime.staticCompositionLocalOf<Array<FocusRequester?>?> { null }

/** The row this is on, remembered as the one in focus. */
@Composable
private fun Modifier.paneRow(focused: Boolean): Modifier {
    val last = LocalPaneRow.current ?: return this
    val me = remember { FocusRequester() }
    androidx.compose.runtime.SideEffect { if (focused) last[0] = me }
    return this.focusRequester(me)
}

/** Neon Tokyo OS: who sings and which record, under the title: plain words until the focus comes, and a way to their page. */
@Composable
private fun NameDoor(words: String, ink: Color, modifier: Modifier, whose: String, open: () -> Boolean, requester: FocusRequester? = null, onClick: (() -> Unit)?) {
    if (!NeonOs.active || onClick == null) {
        CutText(words, style = Yt.body(16.sp, ink, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "name")
    CutText(
        words, style = Yt.body(16.sp, plateInk(ink, f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .drawBehind {
                if (f > 0.01f) {
                    val by = 9.dp.toPx(); val up = 3.dp.toPx()
                    drawRoundRect(Color(0xFFF5F5F7), topLeft = Offset(-by, -up), size = Size(size.width + by * 2, size.height + up * 2), cornerRadius = CornerRadius((size.height + up * 2) / 2), alpha = f)
                }
            }
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .onFocusChanged { if (it.isFocused && !focused) android.util.Log.i("NeonYouTube", "now playing: on the $whose's name"); focused = it.isFocused }
            .focusProperties { canFocus = open() }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    )
}

/**
 * Neon Tokyo OS: why the song [id] plays, when nobody chose it: what dealt it, and whether it is new here
 * or was heard long ago. Null: it was picked, or there is nothing to say (critic of an evening with
 * music, round 4: what is dealt is trusted when it says where it came from).
 */
@Composable
internal fun rememberWhy(id: String?): String? {
    val dealt = remember(id) { if (id != null && id == YtPlayback.state.value.video?.id) YtPlayback.dealer() else null } ?: return null
    val life by androidx.compose.runtime.produceState<String?>(null, id) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicDiary.lifeOf(id!!, System.currentTimeMillis()) }
    }
    return listOfNotNull(dealt, life).joinToString("  \u00B7  ")
}

@Composable
private fun RelatedRow(v: YtVideo, onOpen: (YtVideo) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "rel")
    val artist = v.kind == YtVideo.Kind.Channel
    Row(
        Modifier
            .fillMaxWidth()
            // (Neon Tokyo OS: one height for every row, room for a two-line title, so the list keeps
            // its beat: looks critic round 40 found one two-line row breaking it, m-140)
            .then(if (NeonOs.active) Modifier.height(76.dp) else Modifier)
            .graphicsLayer { val s = 1f + 0.03f * f; scaleX = s; scaleY = s }
            .drawBehind {
                if (f > 0.01f) {
                    val r = CornerRadius(12.dp.toPx())
                    // (Neon Tokyo OS: the white plate with dark words of the album's rows and the
                    // menus: a grey plate in a rim here was a focus of its own; looks critic round 13, m-126)
                    if (NeonOs.active) drawRoundRect(Color(0xFFF5F5F7), cornerRadius = r, alpha = f)
                    else {
                        drawRoundRect(Color.White, cornerRadius = r, alpha = 0.16f * f)
                        drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.75f * f, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            // (Neon Tokyo OS: OK held opens the song's menu, as on every card: Play next, Add to
            // queue, Start radio, Go to the artist; function critic round 7 found Related with none)
            .then(if (NeonOs.active) Modifier.holdForMenu(onPress = { if (v.playable) YtPlayback.warm(v) else com.lumera.app.youtube.YtPagesKept.warm(v) }) { YtCardMenu.ask(v) }.ytFocusSpot(focused).paneRow(focused) else Modifier)
            .clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(v) }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (Neon Tokyo OS: on a soft square of its own, a song's picture that doesn't come gives way to
        // its video's still: looks critic round 27 found two of Related's rows with an empty hole, m-139)
        if (NeonOs.active) {
            val playable = v.kind == YtVideo.Kind.Music || v.kind == YtVideo.Kind.Video
            var failed by remember(v.key) { mutableStateOf(false) }
            val pic = if ((failed || v.thumb.isNullOrBlank()) && playable) "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg" else v.thumb
            Box(Modifier.size(48.dp).clip(if (artist) CircleShape else RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
                if (pic == null || (failed && !playable)) Icon(if (artist) Icons.Rounded.Person else Icons.Rounded.MusicNote, null, tint = Yt.Muted, modifier = Modifier.size(22.dp))
                else AsyncImage(pic, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().then(if (failed) Modifier.graphicsLayer { val z = barsZoom(pic); scaleX = z; scaleY = z } else Modifier),
                    onError = { if (!failed) failed = true })
            }
        } else AsyncImage(v.thumb, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(if (artist) CircleShape else RoundedCornerShape(6.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // (the title cleaned as the player's is, "(Official Video)" and the like left off, so a
            // cut keeps the song's own words: looks critic round 38, m-140)
            // (on two balanced lines when one won't hold it, so a title in the narrow pane is read
            // whole: looks critic round 39 found it cut with 150 px to spare, m-140)
            CutText(com.lumera.app.launcher.keepLastWord(if (NeonOs.active && v.kind != YtVideo.Kind.Playlist && v.kind != YtVideo.Kind.Channel) playerTitle(v.title) else v.title),
                style = Yt.body(14.sp, plateInk(Yt.Text, f), FontWeight.Medium).let { if (NeonOs.active) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else it },
                maxLines = if (NeonOs.active) 2 else 1)
            val second = when (v.kind) {
                YtVideo.Kind.Channel -> "Artist"
                YtVideo.Kind.Playlist -> listOfNotNull(playlistWord(v).lowercase().replaceFirstChar { it.uppercase() }, v.channel.ifBlank { null }).joinToString("  \u00b7  ")
                else -> v.channel
            }
            if (second.isNotBlank()) CutText(second, style = Yt.body(12.sp, plateInk(Color.White.copy(alpha = 0.6f), f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        // (a song's length at the row's end, as the queue's rows have it: looks critic round 16)
        // (as wide as the length itself, the title running to 12 dp short of it: a 56 dp column cut
        // titles with room to spare, looks critic round 18, m-132)
        if (NeonOs.active && v.durationMs > 0) {
            Spacer(Modifier.width(12.dp))
            Text(formatDuration(v.durationMs), style = Yt.body(12.sp, plateInk(Yt.Muted, f)).copy(fontFeatureSettings = "tnum"), textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.widthIn(min = 34.dp))
        }
    }
}

private sealed interface LyricsLoad {
    data object Looking : LyricsLoad
    data object Missing : LyricsLoad
    data class Found(val lyrics: com.lumera.app.youtube.YtLyrics) : LyricsLoad
}

/**
 * The song's words. Timed words follow the music: the line being sung lights up white and rests a
 * third of the way down while the rest drift by dimmed, as on Apple Music. Up and Down scroll by
 * hand (the words catch up again a few seconds later); OK on a timed line jumps the song there.
 * Plain words simply scroll. Only the line's brightness moves, read while drawing.
 */
@Composable
private fun LyricsPane(now: YtNowPlaying, pos: () -> Long, onRecord: (YtVideo, com.lumera.app.youtube.YtRow) -> Unit, onSeek: (Long) -> Unit) {
    val video = now.video
    // (Neon Tokyo OS: when neither place answered, Try again rather than "no lyrics": function
    // critic round 5)
    var tries by remember(video?.id) { mutableIntStateOf(0) }
    var unreached by remember(video?.id) { mutableStateOf(false) }
    // (words read ahead stand there with the pane, no look for them first)
    val ready = remember(video?.id) { if (NeonOs.active) video?.id?.let { com.lumera.app.youtube.LyricsFinder.ready(it) } else null }
    val load by androidx.compose.runtime.produceState<LyricsLoad>(ready?.let { LyricsLoad.Found(it) } ?: LyricsLoad.Looking, video?.id, tries) {
        value = ready?.let { LyricsLoad.Found(it) } ?: LyricsLoad.Looking
        if (ready != null) return@produceState
        unreached = false
        val v = video ?: run { value = LyricsLoad.Missing; return@produceState }
        value = com.lumera.app.youtube.LyricsFinder.find(v, now.title, now.channel)?.let { LyricsLoad.Found(it) } ?: LyricsLoad.Missing
        unreached = NeonOs.active && value == LyricsLoad.Missing && com.lumera.app.youtube.LyricsFinder.lastUnreached == v.id
    }
    val looking = com.lumera.app.os.rememberOsWait(load == LyricsLoad.Looking)
    when (val l = if (NeonOs.active && looking) LyricsLoad.Looking else load) {
        LyricsLoad.Looking -> if (NeonOs.active) { if (looking) WordsComing() } else Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            NeonSpinner(size = 34.dp)
            Text(osEn("Letar efter texten…", "Looking for lyrics…"), style = Yt.body(14.sp, Yt.Muted), modifier = Modifier.padding(top = 14.dp))
        }
        LyricsLoad.Missing -> if (unreached) Column(Modifier.padding(top = 24.dp, start = 4.dp)) {
            Text("Couldn\u2019t reach the lyrics", style = Yt.body(15.sp, Yt.Muted))
            Spacer(Modifier.height(12.dp))
            TextChip("Try again") { tries++ }
        } else Column {
            Text(
                if (NeonOs.active && com.lumera.app.youtube.LyricsFinder.instrumental(video?.id)) "Instrumental: this one has no words" else osEn("Ingen text hittades till den här låten", "No lyrics found for this song"),
                style = Yt.body(15.sp, Yt.Muted), modifier = Modifier.padding(top = if (NeonOs.active) 10.dp else 24.dp, start = if (NeonOs.active) 8.dp else 4.dp)
            )
            if (NeonOs.active && video != null) androidx.compose.runtime.key(video.id) { RecordSongs(video, now.channelId, onRecord) }
        }
        is LyricsLoad.Found -> LyricsLines(l.lyrics, pos, onSeek)
    }
}

/** Neon Tokyo OS: words on their way: lines where the words will stand, as large as they will be, rather than a ring in the middle. */
@Composable
private fun WordsComing() {
    val breath = com.lumera.app.os.rememberOsBreath()
    Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 22.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        listOf(212.dp, 164.dp, 236.dp, 132.dp, 196.dp, 150.dp, 220.dp).forEach { w -> com.lumera.app.os.OsGhostLine(breath, w, 15.dp) }
    }
}

/** Neon Tokyo OS: where a song has no words, the songs of the record it is on: the pane was one grey line over empty glass (critic of an evening with music, round 3). */
@Composable
private fun RecordSongs(video: YtVideo, channelId: String?, onRecord: (YtVideo, com.lumera.app.youtube.YtRow) -> Unit) {
    val context = LocalContext.current
    val albumNews by com.lumera.app.youtube.YtMusicApi.albumNews.collectAsState()
    // (a single's record is the song itself: what its artist is best known for then; round 4)
    val beside by androidx.compose.runtime.produceState(com.lumera.app.youtube.YtRecord.known(video)?.takeIf { it.songs > 2 }?.let { Beside(it.page.title, it.page.songs, it.at, it.page.artist, true, it.page.id) }, video.id, channelId, albumNews) {
        val record = com.lumera.app.youtube.YtRecord.find(video)
        value = if (record != null && record.songs > 2) Beside(record.page.title, record.page.songs, record.at, record.page.artist, true, record.page.id)
            else (video.channelId ?: channelId)?.takeIf { it.startsWith("UC") }
                ?.let { id -> (com.lumera.app.youtube.YtPagesKept.musicPage(id)?.page as? com.lumera.app.youtube.YtMusicApi.MusicPage) ?: com.lumera.app.youtube.YtPagesKept.read(id) }
                ?.takeIf { it.songs.size > 1 }?.let { a -> Beside("Top songs", a.songs, a.songs.indexOfFirst { it.id == video.id } + 1, a.title, false, a.id) }
                // (and with nothing known of either, what comes after it: one line stood alone in an empty pane; looks critic round 75)
                ?: YtPlayback.state.value.upNext.distinctBy { it.id }.take(20).takeIf { it.isNotEmpty() }?.let { Beside("Up next", it, 0, "", false, "") }
    }
    val rec = beside ?: return
    val list = androidx.compose.foundation.lazy.rememberLazyListState((rec.at - 2).coerceAtLeast(0))
    Text(rec.title.uppercase(), style = YtType.eyebrow(11.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, top = 18.dp, bottom = 4.dp))
    LazyColumn(
        state = list, verticalArrangement = Arrangement.spacedBy(2.dp),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 2.dp, bottom = 40.dp),
        modifier = Modifier.osBottomFade(56.dp) { list.canScrollForward }.osTopFade(28.dp, clear = 0.2f) { list.canScrollBackward }
    ) {
        itemsIndexed(rec.songs, key = { i, v -> "$i-${v.id}" }) { i, v ->
            QueueRow(v, null, i, null, nr = if (rec.record) i + 1 else 0, on = i + 1 == rec.at, artist = if (rec.record) rec.artist else "", place = YtCardMenu.Place.Card, onPick = {
                // (still to come in what plays, it plays from there; else the record goes on from it:
                // picked alone, the rest of the album was gone; round 4)
                val s = YtPlayback.state.value
                if (s.upNext.take(s.queued).any { it.id == v.id }) YtPlayback.pickFromQueue(context, v)
                else onRecord(v, com.lumera.app.youtube.YtRow(rec.title, rec.songs, null, com.lumera.app.youtube.YtRow.WHOLE, page = rec.page))
            })
        }
    }
}

/** The name under the title gone through to its page, and the song it stood under: "artist <id>" ([NameDoor]). */
private var through = ""

/** What stands beside a song with no words: its record's songs, or its artist's best known. */
private class Beside(val title: String, val songs: List<YtVideo>, val at: Int, val artist: String, val record: Boolean, val page: String)

@Composable
private fun LyricsLines(lyrics: com.lumera.app.youtube.YtLyrics, pos: () -> Long, onSeek: (Long) -> Unit) {
    val lines = lyrics.lines
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // the line being sung (a quarter second early, so it lights as the singer starts)
    val current by remember(lyrics) { derivedStateOf { if (!lyrics.synced) -1 else lines.indexOfLast { it.atMs <= pos() + 250 } } }
    var handAt by remember { mutableLongStateOf(0L) }
    var focused by remember { mutableStateOf(false) }
    // (Neon Tokyo OS: a new song's words start from their top: after a gapless change run 395's
    // list stayed where the last song's had been)
    if (NeonOs.active) LaunchedEffect(lyrics) { list.scrollToItem(0) }
    // (Neon Tokyo OS: before the first timed line, three dots breathe in the sung line's place, as
    // the music's own lyrics show an intro: looks critic round 10 found an empty band over the first
    // line, m-123/m-127; the dots are the list's first item, so the lines count from 1)
    val intro = NeonOs.active && lyrics.synced
    val off = if (intro) 1 else 0
    // (Neon Tokyo OS: Up and Down go from line to line, the one stood on lit with its time under the
    // words, and OK plays from it; four seconds later the words follow the song again. They scrolled
    // past by the screenful, and OK jumped to whichever line happened to lie at the top; critic of an
    // evening with music, round 2)
    var hand by remember(lyrics) { mutableStateOf<Int?>(null) }
    fun step(by: Int): Boolean {
        // (up from the words that follow the song is up to the tabs, however far in it is: it was a press
        // for every line sung so far; Down begins the picking; critic of an evening with music, round 4)
        if (hand == null && by < 0) { handAt = 0L; return false }
        var to = (hand ?: current) + by
        while (to in lines.indices && lyricGap(lines[to].text)) to += by
        // (up from the first line is up to the tabs)
        if (to < 0) { hand = null; handAt = 0L; return false }
        handAt = System.currentTimeMillis()
        if (to <= lines.lastIndex) { hand = to; android.util.Log.i("NeonYouTube", "words: on line ${to + 1} of ${lines.size}") }
        return true
    }
    LaunchedEffect(current, handAt, hand) {
        val on = hand
        if (on != null) list.animateScrollToItem(on + off)
        else if (current < 0) { if (intro) list.animateScrollToItem(0); return@LaunchedEffect }
        val wait = handAt + 4_000 - System.currentTimeMillis()
        if (wait > 0) delay(wait)
        if (on != null) hand = null else list.animateScrollToItem(current + off)
    }
    val ring by animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "ring")
    // (a line stepped to before the singing rests where a sung one does, clear of the fade under the tabs)
    val introTop by androidx.compose.animation.core.animateDpAsState(if (intro && current < 0 && hand == null) 12.dp else 96.dp, tween(700), label = "introTop")
    if (NeonOs.active) androidx.activity.compose.BackHandler(enabled = focused && hand != null) { hand = null; handAt = 0L }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            // the sung line rests below the top, with room after the last one
            // (Neon Tokyo OS: until the first line is sung the words start at the pane's top, and
            // glide down to the sung line's place as it lights: 96 dp of empty pane stood under the
            // tabs over the intro's dots; looks critic round 37, m-139)
            contentPadding = PaddingValues(top = if (lyrics.synced) introTop else 4.dp, bottom = 220.dp),
            userScrollEnabled = false,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // (Neon Tokyo OS: lines scrolled up fade under the tabs, not cut through)
                .then(if (NeonOs.active) Modifier
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        // (gone at the very top and over a longer stretch: looks critic round 8 found
                        // the top line cut at half strength under the tabs)
                        if (list.canScrollBackward) drawRect(
                            // (and longer again: looks critic round 12 still met a half line under the tabs, m-126/129)
                            Brush.verticalGradient(0f to Color.Transparent, 0.32f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = 84.dp.toPx()),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                        // (and lines still to come fade out above the credit, not cut hard on it:
                        // looks critic round 9, m-124)
                        if (list.canScrollForward) drawRect(
                            Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height - 48.dp.toPx(), endY = size.height),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 48.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(size.width, 48.dp.toPx()),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    } else Modifier)
                .drawBehind {
                    // (a line picked out has the focus itself: the pane's ring, faded with the words at
                    // both ends, stood as two loose lines beside it; looks critic round 66, m-213)
                    if (ring > 0.01f && !(NeonOs.active && hand != null)) drawRoundRect(Yt.Glow, cornerRadius = CornerRadius(18.dp.toPx()), alpha = 0.35f * ring, style = Stroke(1.5.dp.toPx()))
                }
                .onFocusChanged { focused = it.isFocused; if (!it.isFocused) hand = null }
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        Key.DirectionDown, Key.DirectionUp -> {
                            val down = e.key == Key.DirectionDown
                            if (intro) return@onPreviewKeyEvent step(if (down) 1 else -1)
                            // at the top, Up goes back to the tabs
                            if (!down && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) return@onPreviewKeyEvent false
                            handAt = System.currentTimeMillis()
                            scope.launch { list.animateScrollBy(if (down) 140f * 2 else -140f * 2) }
                            true
                        }
                        Key.DirectionCenter, Key.Enter -> {
                            if (!lyrics.synced) return@onPreviewKeyEvent false
                            if (intro) {
                                // (with none stood on, the line being sung is: what OK does shows before it does it)
                                val on = hand
                                if (on == null) step(if (current < 0 || lyricGap(lines[current].text)) 1 else 0)
                                else { android.util.Log.i("NeonYouTube", "words: plays from line ${on + 1}"); onSeek(lines[on].atMs); hand = null; handAt = 0L }
                                return@onPreviewKeyEvent true
                            }
                            // the first line fully in view: what the eye is on after scrolling by hand
                            val i = list.layoutInfo.visibleItemsInfo.firstOrNull { it.offset >= 0 }?.index ?: return@onPreviewKeyEvent false
                            lines.getOrNull(i - off)?.let { onSeek(it.atMs); handAt = 0L }
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                // (Neon Tokyo OS: on the line the queue's and Related's words start on: they stood
                // 13 px further left; looks critic round 21, m-133)
                .padding(horizontal = if (NeonOs.active) 16.dp else 6.dp)
        ) {
            if (intro) item(key = "intro") { LyricsIntro(waiting = current < 0) }
            itemsIndexed(lines) { i, line ->
                // (Neon Tokyo OS: before the first timed line, every line waits dimmed, as lines to
                // come do: run 395 lit them all at once)
                // (and the first line a step brighter while the dots breathe, so the words read in
                // order, never one flat grey: whole-OS critic round 55, m-124/127/128)
                LyricLine(line.text, lyrics.synced, marked = { hand == i }, light = {
                    // (the line stood on is the lit one, the one being sung a step behind it)
                    if (hand != null) (if (i == hand) 1f else if (i == current) 0.6f else 0.3f) else
                    // (Neon Tokyo OS: before the first sung line the dots are the lit line, the first
                    // words only a step ahead of the rest: looks critic round 31 found the dots grey
                    // while the next line glowed, m-143)
                    if (current < 0) (if (NeonOs.active && lyrics.synced) (if (i == 0) 0.55f else 0.4f) else 1f)
                    // (the lines around it further back, so the sung one stands out from across the
                    // room: looks critic round 13 read 55 % against 100 % as nearly the same, m-127)
                    else if (i == current) 1f else if (i < current) (if (NeonOs.active) 0.26f else 0.32f) else if (NeonOs.active) 0.36f else 0.55f
                })
            }
        }
        // (Neon Tokyo OS: the credit apart from the words, a hairline over it, so the last line's
        // fade ends before it: looks critic round 25 read the two run together)
        if (NeonOs.active) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
        // (and what the remote does with them, while it is on them)
        val said = if (!intro || !focused) "" else hand?.let { "OK plays from ${formatDuration(lines[it].atMs.coerceAtLeast(1_000L))}" } ?: "Down picks a line to play from"
        Text(if (said.isNotEmpty()) said else osEn("Text: ${lyrics.source}", "Lyrics: ${lyrics.source}"), style = Yt.body(if (said.isNotEmpty()) 12.sp else 11.sp, if (hand != null && said.isNotEmpty()) Yt.Text else Yt.Muted), modifier = Modifier.padding(top = if (NeonOs.active) 8.dp else 6.dp, start = if (NeonOs.active) 16.dp else 6.dp))
    }
}

/** Neon Tokyo OS: the dots that breathe before a song's first sung line; gone once it is sung. */
@Composable
private fun LyricsIntro(waiting: Boolean) {
    val pulse = remember { androidx.compose.animation.core.Animatable(0.4f) }
    LaunchedEffect(waiting) {
        if (!waiting) { pulse.animateTo(0f, tween(300)); return@LaunchedEffect }
        // (Neon Tokyo OS: breathing between lit and nearly lit, never as grey as the lines to come)
        // (by their size more than their light, held near white: looks critic round 32 still read
        // them as grey caught mid-breath, m-143)
        val low = if (NeonOs.active) 0.85f else 0.4f
        while (true) {
            pulse.animateTo(if (NeonOs.active) 1f else 0.95f, tween(800))
            pulse.animateTo(low, tween(800))
        }
    }
    // (the dots of every gap at one size: looks critic round 17 found 26 here and 22 between lines)
    Text("•  •  •", style = Yt.body(if (NeonOs.active) 22.sp else 26.sp, Yt.Text, FontWeight.Bold), modifier = Modifier.padding(vertical = 8.dp).graphicsLayer {
        alpha = pulse.value
        if (NeonOs.active && waiting) {
            val sc = 0.86f + 0.14f * ((pulse.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
            scaleX = sc; scaleY = sc
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
        }
    })
}

/**
 * Neon Tokyo OS: a line of the words that is only a pause: empty, or only notes and dots ("♪",
 * "…"), which some lyrics send for the instrumental parts (looks critic round 17 found a ♪ line
 * among the words, m-135).
 */
internal fun lyricGap(text: String): Boolean =
    text.isBlank() || (NeonOs.active && text.all { it.isWhitespace() || it in "\u266A\u266B\u266C\u2669\u2026.\u00B7" })

@Composable
private fun LyricLine(text: String, synced: Boolean, marked: () -> Boolean = { false }, light: () -> Float) {
    val here = marked()
    val shown by animateFloatAsState(light(), tween(if (here) 140 else 360), label = "line")
    val plate by animateFloatAsState(if (here) 1f else 0f, tween(140), label = "plate")
    if (lyricGap(text)) {
        // a pause in the singing
        // (Neon Tokyo OS: white, so a pause being sung lights as a line does: run 527's current
        // line was a pause, grey at full strength, and the words read as never lit, m-125)
        // (and the same three dots as before the first line, one mark for every gap: looks
        // critic round 16 found a note here and dots there)
        // (and breathing while the pause is the sung line, as the dots before the first line do,
        // so a lit pause reads as the song going on: looks critic round 31, m-143)
        val lit = NeonOs.active && synced && light() >= 0.99f
        val breathe = remember { androidx.compose.animation.core.Animatable(1f) }
        LaunchedEffect(lit) {
            if (!lit) { breathe.animateTo(1f, tween(300)); return@LaunchedEffect }
            while (true) {
                breathe.animateTo(0.85f, tween(800))
                breathe.animateTo(1f, tween(800))
            }
        }
        if (NeonOs.active) Text("•  •  •", style = Yt.body(22.sp, Yt.Text, FontWeight.Bold), modifier = Modifier.padding(vertical = 8.dp).graphicsLayer {
            alpha = shown * breathe.value
            if (lit) {
                val sc = 0.86f + 0.14f * ((breathe.value - 0.85f) / 0.15f).coerceIn(0f, 1f)
                scaleX = sc; scaleY = sc
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
        })
        else Text("♪", style = Yt.body(18.sp, Yt.Muted), modifier = Modifier.padding(vertical = 8.dp).graphicsLayer { alpha = shown })
        return
    }
    // (Neon Tokyo OS: a long line breaks into even halves, no single word left on a line of its
    // own: looks critic round 11)
    // (the line the remote stands on: the white plate and dark words of every row in the pane; looks critics 66 and 69)
    val ink = plateInk(Yt.Text, plate)
    val style = if (synced) Yt.body(21.sp, ink, FontWeight.Bold) else Yt.body(17.sp, ink, FontWeight.Medium)
    Text(
        text,
        style = if (NeonOs.active) style.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else style,
        modifier = Modifier
            .fillMaxWidth()
            // (the plate reaches out into the pane's own margin)
            .drawBehind {
                if (plate > 0.01f) drawRoundRect(Color(0xFFF5F5F7), androidx.compose.ui.geometry.Offset(-12.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(size.width + 24.dp.toPx(), size.height), CornerRadius(12.dp.toPx()), alpha = plate)
            }
            .padding(vertical = if (synced) 7.dp else 3.dp)
            .graphicsLayer {
                alpha = maxOf(shown, plate)
                // the sung line leans in a little, from its left edge
                // (Neon Tokyo OS: 7 % larger than the lines round it, not 4 %: looks critic round 13)
                val s = if (!synced) 1f else if (NeonOs.active) 0.93f + 0.07f * ((shown - 0.36f) / 0.64f).coerceIn(0f, 1f) else 0.96f + 0.04f * ((shown - 0.55f) / 0.45f).coerceIn(0f, 1f)
                scaleX = s; scaleY = s
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
    )
}

/** Whether a row stands cut at the queue's head: with the played songs above it ([past]), only when one is partly up. */
private fun queueCut(list: androidx.compose.foundation.lazy.LazyListState, past: Boolean): Boolean =
    if (past) list.canScrollBackward && list.firstVisibleItemScrollOffset > 0 else list.canScrollBackward

@Composable
private fun QueueList(
    now: YtNowPlaying, first: FocusRequester, list: androidx.compose.foundation.lazy.LazyListState, away: Int?, onSearch: () -> Unit,
    /** Neon Tokyo OS: the songs played, whether they stand open above the queue, the latest of them, and what opens them and plays one */
    past: List<YtVideo>, pastOpen: Boolean, newest: FocusRequester, onPast: () -> Unit, onFold: () -> Unit, onAgain: (YtVideo) -> Unit,
    onPick: (YtVideo) -> Unit
) {
    // Neon Tokyo OS: no heading here, the tab over the list already says what it is
    if (!NeonOs.active) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        Text(if (now.queued > 0) osEn("I kön", "In queue") else osEn("Härnäst", "Up next"), style = Yt.body(13.sp, Yt.Muted, FontWeight.Medium))
        Spacer(Modifier.width(10.dp))
        QueueBadge(now.queued)
    }
    if (now.upNext.isEmpty()) {
        // Neon Tokyo OS: the note at the top where the songs will stand, and under it the way to put
        // your own there, a button the focus can reach (round 24: the note and a loading list's
        // ghost rows together read as both empty and loading; round 18: a note alone in the middle
        // read as mostly empty glass)
        // (round 31: centred in the pane, as one composed empty state with its mark, its words and
        // the way out under them, the way tvOS draws an empty list)
        if (NeonOs.active) Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier.size(64.dp).drawBehind { drawCircle(Color.White.copy(alpha = 0.08f)) },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(16.dp))
            CutText(
                "YouTube picks the next song for you", style = Yt.body(16.sp, Color.White.copy(alpha = 0.9f), FontWeight.Medium),
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            CutText(
                "Or choose them yourself while this one plays", style = Yt.body(12.5.sp, Yt.Muted),
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
            )
            var focused by remember { mutableStateOf(false) }
            val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "queueSearch")
            Row(
                Modifier
                    .graphicsLayer { val k = 1f + 0.05f * f; scaleX = k; scaleY = k }
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        if (f > 0.01f) drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.22f * f, style = Stroke(5.dp.toPx()))
                        drawRoundRect(androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.1f), Yt.GlowCore, f), cornerRadius = r)
                    }
                    .focusRequester(first)
                    .onFocusChanged { focused = it.isFocused }
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onSearch)
                    .padding(start = 14.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ink = androidx.compose.ui.graphics.lerp(Color.White, Color.Black, f)
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Search & queue", style = Yt.body(14.sp, ink, FontWeight.SemiBold))
            }
        } else Text(osEn("YouTube väljer nästa låt åt dig", "YouTube picks the next song for you"), style = Yt.body(14.sp, Yt.Muted))
        return
    }
    // Neon Tokyo OS: a party's last round: what is queued is all that comes, and then it is over
    val round = NeonOs.active && YtParty.info.collectAsState().value?.last == true
    if (now.queued == 0) {
        // OS: one short line, which the pane's width never breaks
        // (the last song of a record says what comes: critic of an evening with music, 26 Dec)
        val news by com.lumera.app.youtube.YtMusicApi.albumNews.collectAsState()
        val ends = NeonOs.active && !round && remember(now.video?.id, now.upNext.size, news) { now.video?.let { com.lumera.app.youtube.YtRecord.known(it) }?.last == true && com.lumera.app.youtube.YtRecord.playing(now) }
        if (NeonOs.active) CutText(if (round) "Last round: one more song each" else if (ends) "The album ends here, then a radio from it" else YtPlayback.radioName() ?: "YouTube picks what comes next", style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp))
        else Text(osEn("Tryck på Sök & köa för att lägga till låtar medan musiken spelar", "Press Search & queue to add songs while the music plays"), style = Yt.body(13.sp, Yt.Muted), modifier = Modifier.padding(bottom = 8.dp))
    }
    // (Neon Tokyo OS: with Repeat all, the songs queued go round and YouTube's never come: they
    // are not listed under "Then YouTube plays"; function critic round 18, m-123)
    val looping = NeonOs.active && !round && now.repeat == com.lumera.app.youtube.YtRepeat.All && now.queued > 0
    val ends = round && now.queued > 0
    // (a long playlist is listed as far as it goes: Down stopped dead at the sixtieth; critic round 75)
    val shown = (if (looping || ends) now.upNext.take(now.queued) else now.upNext).take(if (NeonOs.active) maxOf(60, now.queued + 40) else 60).distinctBy { it.id }
    val came = remember { QueueCame() }.also { it.now(shown) }
    val has by YtPlayback.awayHas.collectAsState()
    // Neon Tokyo OS: while a record plays, its songs stand here as on the back of its sleeve, each by
    // its number, not five times over under the same small cover (both critics, 26 Dec)
    val recordNews by com.lumera.app.youtube.YtMusicApi.albumNews.collectAsState()
    val record = if (NeonOs.active && !round && now.queued > 0) remember(now.video?.id, now.upNext.firstOrNull()?.id, recordNews) { now.video?.takeIf { com.lumera.app.youtube.YtRecord.playing(now) }?.let { com.lumera.app.youtube.YtRecord.known(it) } } else null
    val numbers = remember(record) { HashMap<String, Int>().apply { record?.page?.songs.orEmpty().forEachIndexed { i, s -> putIfAbsent(s.id, i + 1) } } }
    // (as far as the queue goes: one of its songs dealt later by the radio is one of the radio's)
    val radioOf = remember(now.video?.id, now.upNext.size, now.queued) { YtPlayback.radioName() }
    val then = if (shown.getOrNull(now.queued - 1)?.let { it.id in numbers } == true) "AFTER THE ALBUM" else if (NeonOs.active && radioOf != null) "THEN " + radioOf.uppercase() else osEn("Sen spelar YouTube", "THEN YOUTUBE PLAYS")
    // (and which of its songs were never heard here)
    val heardOnce by androidx.compose.runtime.produceState<Set<String>?>(null, now.video?.id, now.upNext.size) {
        if (!NeonOs.active || YtParty.info.value != null) { value = null; return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicDiary.known().takeIf { it.size >= 60 }?.mapTo(HashSet()) { it.song.id } }
    }
    // Neon Tokyo OS: what has been played stands above the queue: one line, or its songs
    val top = if (pastOpen) past.size else past.size.coerceAtMost(1)
    // (Back folds them again, the queue's first song next in line for the focus: [NowPlaying]'s own watch)
    if (pastOpen) androidx.activity.compose.BackHandler(onBack = onFold)
    var topWas by remember { mutableIntStateOf(top) }
    LaunchedEffect(pastOpen) {
        if (!pastOpen || past.isEmpty()) return@LaunchedEffect
        android.util.Log.i("NeonYouTube", "queue: ${past.size} songs played before this")
        repeat(10) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { list.scrollToItem((past.size - 3).coerceAtLeast(0)) }
            if (runCatching { newest.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    if (NeonOs.active) {
        // Neon Tokyo OS: a list that showed its top shows the new top after a shuffle or a move
        // (keyed rows would follow the old first song down the list and leave the view there)
        val head = shown.firstOrNull()?.id
        var lastHead by remember { mutableStateOf(head) }
        LaunchedEffect(head, top) {
            val was = lastHead
            lastHead = head
            // (resting on its first song, it goes on resting there as the songs played grow above it)
            val above = topWas
            topWas = top
            if (above != top || top > 0) {
                // (up on the line itself, or among the songs opened, it is left where one is)
                val rested = if (above > 1) list.firstVisibleItemIndex <= above else list.firstVisibleItemIndex == above
                androidx.compose.runtime.withFrameNanos { }
                val followed = was != null && head != was && list.firstVisibleItemIndex == top + shown.indexOfFirst { it.id == was }.let { if (it < 0) -9 else it }
                if ((rested && !pastOpen) || followed) list.scrollToItem(top)
                return@LaunchedEffect
            }
            // (after the list has laid the new order out, which is when it has followed the old song)
            androidx.compose.runtime.withFrameNanos { }
            if (was != null && head != was && list.firstVisibleItemIndex > 0 && shown.indexOfFirst { it.id == was } == list.firstVisibleItemIndex) list.scrollToItem(0)
        }
    }
    LazyColumn(
        state = list,
        // (Neon Tokyo OS: 2 dp, as Related's rows, one pitch in both lists: looks critic round 42)
        verticalArrangement = Arrangement.spacedBy(if (NeonOs.active) 2.dp else 4.dp),
        // (Neon Tokyo OS: room either side for a row's rim as it grows in focus: run 395's rim was
        // cut off at both sides of the pane)
        contentPadding = PaddingValues(bottom = 40.dp, start = if (NeonOs.active) 8.dp else 0.dp, end = if (NeonOs.active) 8.dp else 0.dp, top = if (NeonOs.active) (if (past.isEmpty()) 4.dp else 2.dp) else 0.dp),
        // OS: the rows past the foot of the pane melt away rather than stop at a hard line
        // (and the rows scrolled up melt under the tabs, not cut through: looks critic round 8)
        // (only while a row is cut at the foot: the list's own bottom room kept it "scrollable", and
        // the last row, whole on screen, was dimmed: looks critic round 19, m-132)
        modifier = Modifier.osBottomFade(56.dp) {
            val info = list.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            // (and only when the last row shown really runs past the list's foot: one whole on
            // screen with the next out of sight was dimmed too; looks critic round 20, m-132)
            list.canScrollForward && last != null && last.offset + last.size > info.viewportEndOffset - info.afterContentPadding
        // (a row's facts stood as a ghost under the tabs: wholly gone there; looks critic round 69)
        }.osTopFade(36.dp, clear = 0.55f) { queueCut(list, past.isNotEmpty()) }
    ) {
        if (past.isNotEmpty() && !pastOpen) item(key = "played") { PlayedLine(past.size, onPast) }
        if (pastOpen) itemsIndexed(past, key = { _, v -> "p-" + v.id }) { i, v -> Column {
            QueueRow(v, now.addedBy[v.id], 0, if (i == past.size - 1) newest else null, dim = true, dimTo = 0.6f, nr = if (now.addedBy[v.id] != null) 0 else numbers[v.id] ?: 0, artist = record?.page?.artist.orEmpty(), onPick = onAgain)
            // (between the songs played and those to come, the one that plays: the two ran together; looks critic round 48)
            if (i == past.size - 1) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)) {
                Text("NOW PLAYING", style = YtType.eyebrow(11.sp, Yt.Muted), maxLines = 1)
                Spacer(Modifier.width(10.dp))
                Text(now.title.ifBlank { now.video?.title.orEmpty() }, style = Yt.body(13.sp, Color.White.copy(alpha = 0.85f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        } }
        // Keyed by song, so a new song slides the others down with a spring instead of redrawing all
        itemsIndexed(shown, key = { _, v -> v.id }) { i, v ->
            Column(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(160), placementSpec = spring(dampingRatio = 0.72f, stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold))) {
                if (i == now.queued && now.queued > 0) {
                    Text(then, style = YtType.eyebrow(if (NeonOs.active) 11.sp else 10.sp, Yt.Muted), modifier = Modifier.padding(start = if (NeonOs.active) 8.dp else 0.dp, top = 12.dp, bottom = 4.dp)) // (on the covers' line, as Related's headings: looks critic round 17, m-121)
                }
                // (the network away: the songs not on this TV's disk stand dimmed)
                QueueRow(v, now.addedBy[v.id], i, if (i == 0) first else null, enters = !NeonOs.active || came.enters(v.id), dim = away != null && v.id !in has, moves = NeonOs.active && i < now.queued, nr = if (now.addedBy[v.id] != null || i >= now.queued) 0 else numbers[v.id] ?: 0, unheard = i >= now.queued && now.addedBy[v.id] == null && heardOnce?.let { v.id !in it } == true, artist = record?.page?.artist.orEmpty(), onPick = onPick)
            }
        }
        // (Neon Tokyo OS: with nothing yet after the queue, what will come after it said under it,
        // not empty glass: the phone says "Then YouTube plays"; looks critic round 40, m-129/m-131)
        if (ends) item(key = "round") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp)) {
                Icon(Icons.Rounded.Celebration, null, tint = Yt.Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Last round: the party ends after these", style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (NeonOs.active && !looping && !ends && now.queued > 0 && now.upNext.size <= now.queued) item(key = "then") {
            Column(Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp)) {
                Text(then, style = YtType.eyebrow(11.sp, Yt.Muted))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Rounded.Radio, null, tint = Yt.Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    // (as the radio is made: from the song playing as the queue runs short, never
                    // promised from the queue's last song; function critic round 41)
                    val leans by com.lumera.app.youtube.YtPlayback.radioLeans.collectAsState()
                    Text("A radio like what\u2019s playing" + if (YtParty.info.collectAsState().value != null) "" else leans.said, style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // (a quiet note with the repeat mark, not a heading over nothing: looks critic round 33, m-131)
        if (looping) item(key = "again") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 4.dp)) {
                Icon(Icons.Rounded.Repeat, null, tint = Yt.Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Repeat all: your queue starts over", style = Yt.body(13.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Neon Tokyo OS: the song of the queue being carried: taken up from its menu ("Move it"), the arrows
 * take it up and down with the list opening round it, OK puts it down and Back puts it where it was.
 */
/** Which songs of the queue come in from the side: those there as its pane opens, for a moment, and any queued after. */
private class QueueCame {
    private val opened = android.os.SystemClock.uptimeMillis()
    private val since = HashMap<String, Long>()
    fun now(songs: List<YtVideo>) { val t = android.os.SystemClock.uptimeMillis(); songs.forEach { since.putIfAbsent(it.id, t) } }
    fun enters(id: String): Boolean { val t = android.os.SystemClock.uptimeMillis(); return t - opened < 500L || t - (since[id] ?: 0L) < 300L }
}

internal object QueueCarry {
    var id by mutableStateOf<String?>(null)
        private set
    /** The song it stood before when it was taken up (null: it was the last). */
    private var before: String? = null

    private fun line() = YtPlayback.state.value.let { it.upNext.take(it.queued) }

    fun take(song: String) {
        val l = line()
        val at = l.indexOfFirst { it.id == song }
        if (at < 0 || l.size < 2) return
        before = l.getOrNull(at + 1)?.id
        id = song
        android.util.Log.i("NeonYouTube", "queue: $song taken up, ${at + 1} of ${l.size}")
    }

    fun step(by: Int) { id?.let { YtPlayback.moveInQueue(it, by) } }

    fun putDown(kept: Boolean) {
        val song = id ?: return
        id = null
        val l = line()
        val at = l.indexOfFirst { it.id == song }
        // (back before the song it stood before: the ones ahead may have played meanwhile)
        if (!kept && at >= 0) {
            val rest = l.filterNot { it.id == song }
            val to = before?.let { b -> rest.indexOfFirst { it.id == b }.takeIf { it >= 0 } } ?: if (before == null) rest.size else at
            if (to != at) YtPlayback.moveInQueue(song, to - at)
        }
        android.util.Log.i("NeonYouTube", "queue: $song put ${if (kept) "down" else "back"}, ${line().indexOfFirst { it.id == song } + 1} of ${l.size}")
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QueueRow(
    v: YtVideo, by: String?, index: Int, requester: FocusRequester?, dim: Boolean = false, dimTo: Float = 0.42f,
    /** Neon Tokyo OS: one of the songs queued, which its menu can take up and the arrows carry ([QueueCarry]). */
    moves: Boolean = false,
    /** Neon Tokyo OS: its number on the record that plays (0: it is a song on its own, with its cover), whether it is the one playing, and whose record it is. */
    nr: Int = 0, on: Boolean = false, artist: String = "",
    /** Neon Tokyo OS: a song the radio dealt that was never heard on this TV: said so beside who sings it. */
    unheard: Boolean = false,
    place: YtCardMenu.Place = YtCardMenu.Place.Queue,
    /** Neon Tokyo OS: it comes in from the side: as the pane opens, or as it is queued */ enters: Boolean = true, onPick: (YtVideo) -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (dim && !focused) dimTo else 1f, tween(300), label = "qDim")
    // (Neon Tokyo OS: the words turn dark with the press and the plate comes under them in the draw alone: two
    // or three rows were made again for every frame of a held arrow; critic round 75)
    val plate = animateFloatAsState(if (focused) 1f else 0f, if (NeonOs.active) tween(if (focused) 50 else 80) else Yt.focusSpring, label = "q")
    val f = if (NeonOs.active) (if (focused) 1f else 0f) else plate.value
    val enter = rememberQueueEntrance(index, enters)
    val carried = moves && QueueCarry.id == v.id
    val lift by animateFloatAsState(if (carried) 1f else 0f, Yt.focusSpring, label = "qLift")
    val seen = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val okDown = remember { booleanArrayOf(false) }
    if (carried) {
        androidx.activity.compose.BackHandler { QueueCarry.putDown(kept = false) }
        // (the list follows it past its edge, once it is laid out in its new place)
        LaunchedEffect(index) { repeat(2) { androidx.compose.runtime.withFrameNanos { } }; runCatching { seen.bringIntoView() } }
        // (the menu it was taken up from gives the focus back in a moment; lost for longer, it is put down where it is)
        LaunchedEffect(focused) { if (!focused) { delay(2_500); QueueCarry.putDown(kept = true) } }
        // (it starts to play, or its list goes: let go of, or it was still "in the hand" the next time it queued)
        androidx.compose.runtime.DisposableEffect(v.id) { onDispose { okDown[0] = false; if (QueueCarry.id == v.id) QueueCarry.putDown(kept = true) } }
    }
    Row(
        Modifier
            .fillMaxWidth()
            // (Neon Tokyo OS: Related's one row height, so the pane's two tabs keep one beat: looks
            // critic round 41 found 68 dp rows here beside Related's 76)
            // (a record's songs closer, as they are printed on its sleeve)
            .then(if (NeonOs.active) Modifier.height(if (nr > 0) 52.dp else 76.dp) else Modifier)
            .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) * lit; translationX = 28.dp.toPx() * (1 - enter.value); val s = 1f + 0.03f * plate.value * (1f - lift.coerceIn(0f, 1f)); scaleX = s; scaleY = s }
            .then(if (moves) Modifier.bringIntoViewRequester(seen).onPreviewKeyEvent { e ->
                val down = e.type == KeyEventType.KeyDown
                if (!carried) false
                else when (e.key) {
                    Key.DirectionUp -> { if (down) QueueCarry.step(-1); true }
                    Key.DirectionDown -> { if (down) QueueCarry.step(1); true }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    // (the OK that chose "Move it" may be let go of here: only one pressed here puts it down)
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (down) okDown[0] = true else if (okDown[0]) { okDown[0] = false; QueueCarry.putDown(kept = true) }; true }
                    else -> false
                }
            } else Modifier)
            // In focus the row lights up like the buttons: a bright glass plate in a neon rim
            .drawBehind {
                val f = plate.value
                if (f > 0.01f) {
                    val r = CornerRadius(12.dp.toPx())
                    // (Neon Tokyo OS: the white plate with dark words of the album's rows and the
                    // menus: a grey plate in a rim here was a focus of its own; looks critic round 13, m-126)
                    if (NeonOs.active) drawRoundRect(Color(0xFFF5F5F7), cornerRadius = r, alpha = f)
                    else {
                        drawRoundRect(Color.White, cornerRadius = r, alpha = 0.16f * f)
                        drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.75f * f, style = Stroke(2.dp.toPx()))
                    }
                }
                // (in the hand: YouTube's red round it, inside the row, where the pane's edges don't cut it;
                // looks critic round 69)
                if (lift > 0.01f) { val w = 3.dp.toPx(); drawRoundRect(Yt.Red, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), cornerRadius = CornerRadius(12.dp.toPx() - w / 2), alpha = lift.coerceIn(0f, 1f), style = Stroke(w)) }
            }
            .clip(RoundedCornerShape(12.dp))
            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            // Neon Tokyo OS: OK held on a song: play it now, move it, take it out, a radio from it
            .then(if (NeonOs.active) Modifier.holdForMenu(onPress = { if (v.playable) YtPlayback.warm(v) }) { YtCardMenu.ask(v, place) }.then(if (place == YtCardMenu.Place.Card) Modifier.ytFocusSpot(focused) else Modifier).paneRow(focused) else Modifier)
            .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(v) }
            .padding(horizontal = 8.dp, vertical = if (nr > 0) 4.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (Neon Tokyo OS: a picture that doesn't come gives way to the next, the video's own still
        // last, on a soft square meanwhile: run 395's guests' songs stood as empty squares)
        // (round 7: still empty, a cover found for the song that never loaded held the square:
        // the video's own still now lies under it, and the square cover lays over it once it comes)
        if (nr > 0) Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterEnd) {
            if (on) Icon(Icons.Rounded.MusicNote, "Playing now", tint = plateInk(Yt.Text, f), modifier = Modifier.size(18.dp))
            else Text("$nr", style = Yt.body(14.sp, plateInk(Yt.Muted, f), FontWeight.Medium).copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
        }
        else if (NeonOs.active) SongSquare(v, 48.dp) else AsyncImage(com.lumera.app.youtube.CoverArt.known(v) ?: v.thumb ?: "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg", null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
        Spacer(Modifier.width(12.dp))
        // Neon Tokyo OS: the song and who sings it, as a music app names them, not the upload's
        // title and channel ("Queen – Bohemian Rhapsody (Official Video)" by "Queen Official":
        // Bohemian Rhapsody, Queen; round 22 saw the raw titles in the queue)
        // (a song YouTube Music ties to a record is called what it calls it, whole, its take too)
        val song = if (NeonOs.active) remember(v.id, v.title, v.channel) {
            if (v.raw == null && v.channel.isNotBlank() && com.lumera.app.youtube.YtMusicApi.albumOf(v.id) != null) v.channel to v.title
            else com.lumera.app.youtube.CoverRules.query(v.title, v.channel)
        } else null
        Column(Modifier.weight(1f)) {
            // Neon Tokyo OS: who sings it, quieter, on a line of its own only when it is known; a
            // title with no such line may take two (round 43: titles cut in the queue)
            // (on a record, whose it is is on its sleeve: only another singer's name is said)
            val hers = nr > 0 && artist.isNotBlank() && com.lumera.app.youtube.CoverRules.norm(song?.first ?: v.channel) == com.lumera.app.youtube.CoverRules.norm(artist)
            val second = if (hers) "" else if (NeonOs.active) listOfNotNull(song?.first ?: v.channel.ifBlank { null }, by?.let { "♪ $it" }).joinToString("  ·  ") else ""
            // (a short last word is kept with the one before it: round 45 saw "Vol." end a line, "9" alone under it)
            val name = song?.second ?: v.title
            CutText(if (NeonOs.active) com.lumera.app.launcher.keepLastWord(name) else name, style = Yt.body(14.sp, plateInk(Yt.Text, f), FontWeight.Medium), maxLines = if (NeonOs.active && second.isEmpty() && nr == 0 && !carried) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (carried) CutText("OK puts it here", style = Yt.body(12.sp, plateInk(Color.White.copy(alpha = 0.7f), f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            else if (NeonOs.active) {
                // (only the guest's name in the party's amber, the singer as on every row: critic round 6)
                if (second.isNotEmpty()) Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        val singer = song?.first ?: v.channel.ifBlank { null }
                        if (singer != null) append(singer)
                        if (unheard) append(if (singer != null) "  \u00B7  New here" else "New here")
                        if (by != null) {
                            if (singer != null) append("  ·  ")
                            // (darker on the white plate and there early in its lift, in a firmer weight:
                            // the light amber read faintly on it; looks critic round 42, m-138)
                            withStyle(androidx.compose.ui.text.SpanStyle(color = androidx.compose.ui.graphics.lerp(Yt.Sun, Color(0xFF5E3B00), (f * 1.6f).coerceAtMost(1f)), fontWeight = FontWeight.Medium)) { append("♪ $by") }
                        }
                    },
                    style = Yt.body(12.sp, plateInk(Color.White.copy(alpha = 0.6f), f)),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                )
            } else Text(listOfNotNull(v.channel.ifBlank { null }, by?.let { "♪ $it" }).joinToString("  ·  "), style = Yt.body(12.sp, if (by != null) Yt.Sun else Yt.Muted), maxLines = 1)
        }
        if (NeonOs.active) {
            // Neon Tokyo OS: the time in a column of its own, right-aligned, clear of the title,
            // kept for every row so all titles end on one line (round 43: rows with and without a
            // time ended at different places)
            // (48 dp, an hour's "1:01:18" still whole: at 56 and a 16 dp gap, titles were cut a word
            // short of the time, run 638's "We Are the Champi…")
            Spacer(Modifier.width(12.dp))
            if (carried) Box(Modifier.width(48.dp), contentAlignment = Alignment.CenterEnd) { Icon(Icons.Rounded.UnfoldMore, null, tint = plateInk(Yt.Text, f), modifier = Modifier.size(22.dp)) }
            else Text(if (v.durationMs > 0) formatDuration(v.durationMs) else "", style = Yt.body(12.sp, plateInk(Yt.Muted, f)).copy(fontFeatureSettings = "tnum") /* (even digits down the column: looks critic round 19) */, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(48.dp))
        } else if (!NeonOs.active && v.durationMs > 0) Text(formatDuration(v.durationMs), style = Yt.body(12.sp, Yt.Muted))
    }
}

/** Neon Tokyo OS: a song's square cover in a list, looked up while it is on the screen, the video's own still under it. */
@Composable
internal fun SongSquare(v: YtVideo, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.07f))) {
        // (and a still that doesn't come gives way to YouTube's own: the comment promised one, and
        // the square stayed empty; function critic round 27)
        var stillFailed by remember(v.id) { mutableStateOf(false) }
        val still = v.thumb?.takeIf { it.isNotBlank() && !stillFailed } ?: "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg"
        AsyncImage(still, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { val z = barsZoom(still); scaleX = z; scaleY = z },
            onError = { if (!stillFailed && !still.contains("i.ytimg.com")) stillFailed = true })
        // (a song whose cover isn't known yet is looked up while its row is on screen, as a
        // card's is: function critic round 22 found the queue showing video stills only)
        val square by androidx.compose.runtime.produceState(com.lumera.app.youtube.CoverArt.known(v), v.id) {
            if (value == null) value = com.lumera.app.youtube.CoverArt.find(v)
            // (none found, the square cover of its record on YouTube Music, as Now Playing
            // shows it: looks critic round 42 found one song with two pictures)
            if (value == null) value = com.lumera.app.youtube.YtMusicApi.recordCover(v)
        }
        square?.takeIf { it != still }?.let { cover ->
            AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** Neon Tokyo OS: a row's words going dark as its white focus plate comes up ([f] 0..1); as they were elsewhere. */
internal fun plateInk(rest: Color, f: Float): Color =
    if (!NeonOs.active || f <= 0f) rest
    else androidx.compose.ui.graphics.lerp(rest, Color(0xFF111114).copy(alpha = 0.55f + 0.45f * rest.alpha), f)
