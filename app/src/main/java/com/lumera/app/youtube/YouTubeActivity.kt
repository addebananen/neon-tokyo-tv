package com.lumera.app.youtube

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.lifecycleScope
import com.lumera.app.youtube.ui.LocalFocusSink
import com.lumera.app.youtube.ui.OpenCard
import com.lumera.app.youtube.ui.YtChannelScreen
import com.lumera.app.youtube.ui.YtGridScreen
import com.lumera.app.youtube.ui.YtMusicScreen
import com.lumera.app.youtube.ui.YtPlayerScreen
import com.lumera.app.youtube.ui.YtSignInScreen
import com.lumera.app.youtube.ui.YtTabs
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.lumera.app.youtube.ui.AddToQueueSheet
import com.lumera.app.youtube.ui.QueueChoice
import com.lumera.app.youtube.ui.QueueToast
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Neon Tokyo's YouTube: the tabs, and on top of them the player, the music screen, channels and
 * playlists. Opened from Neon Home's YouTube and YT Music tiles (the latter straight into Music).
 */
class YouTubeActivity : ComponentActivity() {
    private lateinit var model: YtModel
    private var shownEmail: String? = UNSET
    private var pendingAsMusic = true

    override fun onCreate(savedInstanceState: Bundle?) {
        val created = android.os.SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(EXTRA_WATCH_MAIN, false) == true) MainWatch.start()
        if (intent?.getBooleanExtra("demo_quality", false) == true) YtPlayback.demoQualities = true
        YtPlayback.screens++
        YtEngine.init(this)
        YtPlayback.warm()
        CoverArt.init(this)
        model = YtModel(lifecycleScope)
        applyIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (model.pendingAdd.value != null) { closeAddSheet(); return }
                if (model.partySheet.value) { model.partySheet.value = false; return }
                val top = model.stack.value.lastOrNull()
                if (top == YtScreen.Player) {
                    val s = YtPlayback.state.value
                    // A song's video, opened from the music screen: back to listening, not a stop
                    if (s.startedAsMusic && s.video != null && s.problem == null) {
                        listen()
                        return
                    }
                    // Leaving a video stops it; leaving the music screen keeps the music going
                    if (!s.music) YtPlayback.leaveVideo()
                    model.refreshResume()
                }
                if (model.pop()) {
                    lifecycleScope.launch { delay(60); runCatching { model.lastFocus?.requestFocus() } }
                    return
                }
                if (model.tab.value != YtTab.Home) { model.tab.value = YtTab.Home; return }
                finish()
            }
        })

        lifecycleScope.launch {
            // Feeds wait for the account, so the first one fetched is already the right one
            YtEngine.refreshAccount()
            shownEmail = YtEngine.account.value?.email
            model.accountSeen(shownEmail)
            model.ready = true
            model.ensure(model.tab.value)
        }

        setContent { com.lumera.app.ui.motion.GlideScroll {
            val account by YtEngine.account.collectAsState()
            val stack by model.stack.collectAsState()
            val top = stack.lastOrNull()
            LaunchedEffect(account?.email) {
                // A different account (or signing in) means a different feed
                if (shownEmail != UNSET && shownEmail != account?.email) model.resetAll()
                shownEmail = account?.email
                if (shownEmail != UNSET) model.accountSeen(account?.email)
            }

            val open: OpenCard = { video, row, music -> openCard(video, row, music) }

            CompositionLocalProvider(LocalFocusSink provides { model.lastFocus = it }, com.lumera.app.youtube.ui.LocalTabsShown provides (top == null)) {
                Box(Modifier.fillMaxSize()) {
                    // The tabs stay underneath so going back lands where you were; hidden, they cost nothing to draw
                    // The tabs ease out under a screen opening on top and back in when it closes, instead
                    // of vanishing in one frame (which flashed black behind the fading screen). Alpha per
                    // draw, no offscreen copy of the whole page; at 0 they are not drawn at all.
                    val tabsShown by androidx.compose.animation.core.animateFloatAsState(
                        if (top == null) 1f else 0f,
                        tween(if (top == null) 240 else 200, delayMillis = if (top == null) 0 else 80),
                        label = "tabs"
                    )
                    YtTabs(model, account, open, Modifier
                        .graphicsLayer {
                            alpha = tabsShown
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        }
                        // Covered by a screen, the tabs take no focus and no keys: the arrows used to
                        // wander into the hidden feed under the music screen, and OK then played
                        // whatever card sat there. Read live, so a pop opens them at once.
                        .onPreviewKeyEvent { e -> model.stack.value.isNotEmpty() && e.key in COVERED_KEYS }
                        .focusProperties { enter = { if (model.stack.value.isNotEmpty()) FocusRequester.Cancel else FocusRequester.Default } }
                        .focusGroup()
                    )
                    AnimatedContent(
                        top,
                        transitionSpec = {
                            // The video player only fades: scaling it scaled the video's surface on every
                            // frame of the change, a stutter going into and out of a video
                            if (targetState == YtScreen.Player || initialState == YtScreen.Player) {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            } else {
                                (fadeIn(tween(220)) + scaleIn(tween(320), initialScale = 0.96f)) togetherWith
                                    (fadeOut(tween(160)) + scaleOut(tween(220), targetScale = 1.02f))
                            }
                        },
                        contentKey = { it?.javaClass to (it as? YtScreen.Grid)?.title + (it as? YtScreen.Channel)?.channelId },
                        label = "screen"
                    ) { screen ->
                        // Only the screen coming in keeps focus; one fading out lets it go
                        val arriving = transition.targetState == androidx.compose.animation.EnterExitState.Visible
                        when (screen) {
                            null -> Box(Modifier)
                            is YtScreen.Grid -> YtGridScreen(model, screen, open)
                            is YtScreen.Channel -> YtChannelScreen(model, screen, open)
                            YtScreen.Player -> YtPlayerScreen(
                                onBack = { onBackPressedDispatcher.onBackPressed() },
                                onListen = { listen() },
                                onChannel = { id, name -> model.push(YtScreen.Channel(id, name)) }
                            )
                            YtScreen.NowPlaying -> YtMusicScreen(
                                active = arriving,
                                onBack = { onBackPressedDispatcher.onBackPressed() },
                                onSearch = { model.popTo { it == YtScreen.NowPlaying }; model.tab.value = YtTab.Search },
                                onShowVideo = { watch() }
                            )
                            YtScreen.SignIn -> YtSignInScreen(onDone = { model.pop(); model.tab.value = YtTab.Home; model.resetAll() })
                        }
                    }
                    val pending by model.pendingAdd.collectAsState()
                    val queued by remember { derivedQueued() }.collectAsState(0)
                    AddToQueueSheet(pending?.first, queued, onChoice = { c -> choose(c) }, onDismiss = { closeAddSheet() })
                    val partyOpen by model.partySheet.collectAsState()
                    LaunchedEffect(partyOpen) { if (partyOpen && YtParty.info.value == null) YtParty.start(this@YouTubeActivity) }
                    com.lumera.app.youtube.ui.PartySheet(partyOpen, onClose = {
                        model.partySheet.value = false
                        lifecycleScope.launch { delay(60); runCatching { model.lastFocus?.requestFocus() } }
                    })
                    val toast by model.toast.collectAsState()
                    QueueToast(toast, Modifier.align(Alignment.TopCenter).padding(top = 28.dp))
                }
            }
        }}
        android.util.Log.i("NeonLag", "onCreate took ${android.os.SystemClock.uptimeMillis() - created} ms")
    }

    // The remote's play/pause button pauses the music on any screen; the player screens handle it themselves first
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val media = keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
        if (media && YtPlayback.state.value.video != null) {
            val playing = YtPlayback.playerOrNull?.isPlaying == true
            if (keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                (keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE) == playing) YtPlayback.togglePause()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    /** What plays goes on as music, on the music screen (from a video's "Lyssna", or Back from a song's video). */
    private fun listen() {
        YtPlayback.listen()
        model.popTo { it == YtScreen.Player }
        model.push(YtScreen.NowPlaying)
    }

    /** The picture of what plays, from the music screen: Back from it returns to listening for a song. */
    private fun watch() {
        YtPlayback.watch()
        model.popTo { it == YtScreen.NowPlaying }
        model.push(YtScreen.Player)
    }

    private fun derivedQueued() = YtPlayback.state.map { it.queued }.distinctUntilChanged()

    private fun closeAddSheet() {
        model.pendingAdd.value = null
        lifecycleScope.launch { delay(60); runCatching { model.lastFocus?.requestFocus() } }
    }

    private fun choose(choice: QueueChoice) {
        val (video, row) = model.pendingAdd.value ?: return
        when (choice) {
            QueueChoice.Last -> {
                YtPlayback.enqueue(this, video, next = false)
                model.toast("Tillagd i kön  ·  nr ${YtPlayback.state.value.queued}")
            }
            QueueChoice.Next -> {
                YtPlayback.enqueue(this, video, next = true)
                model.toast("Spelas härnäst")
            }
            QueueChoice.Now -> {
                model.pendingAdd.value = null
                playNow(video, row, pendingAsMusic)
                return
            }
        }
        closeAddSheet()
    }

    private fun openCard(video: YtVideo, row: YtRow?, music: Boolean) {
        when (video.kind) {
            YtVideo.Kind.Channel -> model.push(YtScreen.Channel(video.channelId ?: video.id, video.title))
            YtVideo.Kind.Playlist -> model.push(YtScreen.Grid(video.title, "SPELLISTA") { YtEngine.open(video) })
            else -> {
                if (!video.playable) {
                    model.push(YtScreen.Grid(video.title, null) { YtEngine.open(video) })
                    return
                }
                val asMusic = music || video.kind == YtVideo.Kind.Music
                // Music already playing: a song never cuts it off, it asks where in the queue it goes
                val s = YtPlayback.state.value
                // What already plays, picked again: back to it where it is, not from the start.
                // A song opens the music screen; a video card (a video put to Lyssna) brings its picture back.
                if (s.music && s.video?.id == video.id && s.problem == null) {
                    if (asMusic) { if (model.stack.value.lastOrNull() != YtScreen.NowPlaying) model.push(YtScreen.NowPlaying) }
                    else watch()
                    return
                }
                // (any song or video you could listen to: most search hits are plain videos)
                if (s.music && s.video != null && s.video.id != video.id && !video.isLive && model.stack.value.lastOrNull() != YtScreen.NowPlaying) {
                    pendingAsMusic = asMusic
                    model.pendingAdd.value = video to row
                    return
                }
                playNow(video, row, asMusic)
            }
        }
    }

    private fun playNow(video: YtVideo, row: YtRow?, asMusic: Boolean) {
        // Music plays on through the rest of its row (an album, a playlist, your liked songs)
        // ...and so does a video playlist opened on its own page
        val fromList = model.stack.value.lastOrNull() is YtScreen.Grid
        val queue = if ((asMusic || fromList) && row != null) row.items.dropWhile { it.key != video.key }.drop(1).filter { it.playable } else emptyList()
        YtPlayback.play(this, video, queue, asMusic)
        model.push(if (asMusic) YtScreen.NowPlaying else YtScreen.Player)
    }

    private fun applyIntent(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_TAB)) {
            "music" -> model.tab.value = YtTab.Music
            "search" -> model.tab.value = YtTab.Search
        }
        if (intent?.getBooleanExtra(EXTRA_SIGN_IN, false) == true) model.push(YtScreen.SignIn)
        intent?.getStringExtra(EXTRA_VIDEO)?.let { id ->
            YtPlayback.play(this, YtVideo.bare(id), emptyList(), music = false)
            model.push(YtScreen.Player)
        }
    }

    // A held arrow moves at a steady pace instead of 20 cards a second (see KeyPace)
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        com.lumera.app.ui.motion.KeyPace.drop(event) || super.dispatchKeyEvent(event)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyIntent(intent)
    }

    /** Lifecycle steps' own time on the main thread, for the perf run's log. */
    private inline fun <T> timed(what: String, block: () -> T): T {
        val t = android.os.SystemClock.uptimeMillis()
        return block().also { android.util.Log.i("NeonLag", "$what took ${android.os.SystemClock.uptimeMillis() - t} ms") }
    }

    override fun onStart() = timed("onStart") {
        super.onStart()
        // (The media session is bound by YtPlayback once something plays, which keeps music alive
        // behind other apps. Binding it here as well started the service, and made a player and a
        // session, on the main thread on every opening, before the first picture.)
        if (YtPlayback.state.value.songMode && model.stack.value.lastOrNull() == YtScreen.Player) YtPlayback.setVideoShown(true)
        YtPlayback.resumeFromBackground()
    }

    override fun onStop() = timed("onStop") {
        super.onStop()
        val s = YtPlayback.state.value
        val player = YtPlayback.playerOrNull
        if (player != null) {
            // playWhenReady, not isPlaying: music between two songs or buffering is still playing
            if (player.playWhenReady && s.songMode && YtSettings.get(this).musicInBackground) YtPlayback.setVideoShown(false)
            else YtPlayback.suspendForBackground()
        }
    }

    override fun onDestroy() = timed("onDestroy") {
        super.onDestroy()
        // A party ends only from its own button (or after hours of silence), never because the host
        // paused and went Home; the player lets go of the decoder only when nothing plays or waits.
        // Seconds later, not now: Neon Home shares this thread and is drawing its first frames.
        YtPlayback.screens--
        YtPlayback.releaseIfIdleSoon()
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_SIGN_IN = "signin"
        /** The CI performance run's lag finder ([MainWatch]). */
        const val EXTRA_WATCH_MAIN = "watch_main"
        private const val UNSET = "\u0000"

        fun open(context: Context, tab: String? = null) {
            context.startActivity(
                Intent(context, YouTubeActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .apply { if (tab != null) putExtra(EXTRA_TAB, tab) }
            )
        }
    }
}

/** The keys that would move or press something in the tabs; Back and the media keys still pass. */
private val COVERED_KEYS = setOf(
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight,
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter
)
