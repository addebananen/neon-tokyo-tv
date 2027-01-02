package com.lumera.app.youtube

import android.content.Context
import com.lumera.app.os.osEn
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lumera.app.os.NeonOs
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
import com.lumera.app.youtube.ui.pictureWindow
import com.lumera.app.youtube.ui.QueueToast
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

/**
 * Neon Tokyo's YouTube: the tabs, and on top of them the player, the music screen, channels and
 * playlists. Opened from Neon Home's YouTube and YT Music tiles (the latter straight into Music).
 */
class YouTubeActivity : ComponentActivity() {
    private lateinit var model: YtModel
    private var shownEmail: String? = UNSET
    private var pendingAsMusic = true
    /** Neon Tokyo OS: the live chat's saved choice has been read (once a visit). */
    private var chatRead = false

    /** Neon Tokyo OS: the video plays on in the corner while you browse ([YtMiniPlayer]). */
    private val mini = androidx.compose.runtime.mutableStateOf(false)
    /** The corner video growing back to the whole screen, before the full player takes over. */
    private val miniGrowing = androidx.compose.runtime.mutableStateOf(false)
    /** The corner video has just grown to the whole screen, and the player is coming in. */
    private val miniLanded = androidx.compose.runtime.mutableStateOf(false)

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        YtGuest.wake(this)
        com.lumera.app.os.OsSounds.init(this)
        com.lumera.app.os.OsAppLooks.load(this)
        MusicListens.init(this)
        MusicDiary.init(this)
        YtDropped.init(this)
        YtHabits.init(this)
        YtPassed.init(this)
        YtShelves.init(this)
        YtFollows.init(this)
        YtLooked.init(this)
        YtNewMusic.init(this)
        YtMarks.init(this)
        YtMine.init(this)
        YtFrames.init(this)
        YtLastFrame.init(this)
        // (what Home itself has, for a video with nothing said to come after it; critic round 77)
        // (both let go of in onDestroy: run 1105's health found every YouTube screen closed still held by them)
        if (NeonOs.active) com.lumera.app.youtube.ui.YtCardMenu.ledBy = ledBy
        if (NeonOs.active) YtPlayback.atHand = atHand
        YtReminders.init(this)
        YtLocalLists.init(this)
        LocalResume.init(this)
        com.lumera.app.youtube.ui.ChannelPictures.init(this)
        val created = android.os.SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        com.lumera.app.os.NeonOs.fullScreen(this)
        openOnPicture(savedInstanceState != null)
        // (opened again by Android after its process was put away: the intent is still the one that
        // first started it, and an old video or a phone's cast began by itself, waking the TV; the
        // speed critic, round 18. Only the tab it stood on is taken from it then)
        val again = savedInstanceState != null
        // (a video cast from a phone's YouTube app wakes the box and, over HDMI-CEC, the TV)
        if (!again && intent?.getBooleanExtra("fromPhone", false) == true) com.lumera.app.os.WakeTv.forPhone(this, "a video from a phone")
        if (intent?.getBooleanExtra(EXTRA_WATCH_MAIN, false) == true) MainWatch.start()
        if (intent?.getBooleanExtra("demo_quality", false) == true) YtPlayback.demoQualities = true
        YtPlayback.screens++
        YtEngine.init(this)
        com.lumera.app.os.emoji.OsEmoji.now()
        YtPlayback.warm()
        CoverArt.init(this)
        KeptPages.init(this)
        LyricsFinder.init(this)
        YtSeries.init(this)
        YtShows.init(this)
        YtShortsSeen.init(this)
        YtLetGo.init(this)
        if (NeonOs.active) { YtSession.init(this); YtEvening.init(this) }
        YtPlayback.know(this)
        model = YtModel(lifecycleScope)
        // (Neon Tokyo OS: a phone that stops casting closes the video it sent: back to the page
        // that was open, or out of YouTube if the cast opened it; the phone function critic)
        openedByCast = !again && intent?.getBooleanExtra("fromPhone", false) == true && intent?.hasExtra(EXTRA_VIDEO) == true
        applyIntent(if (again) intent?.getStringExtra(EXTRA_TAB)?.let { Intent().putExtra(EXTRA_TAB, it) } else intent)
        // (made anew with a video on, as after a change of text size: back on its own page)
        if (again) YtPlayback.state.value.let { s -> if (s.video != null && !s.songMode) model.push(YtScreen.Player) }
        if (NeonOs.active) watchNetwork()
        if (NeonOs.active) lifecycleScope.launch { YtCast.stopped.collect { id -> castStopped(id) } }
        if (NeonOs.active) lifecycleScope.launch { YtMoveIn.said.collect { model.toast(it) } }
        if (NeonOs.active) lifecycleScope.launch { YtGuest.on.collect { if (model.ready && model.guestTurned()) guestTurned(it) } }
        // (Neon Tokyo OS: a premiere asked to be reminded of says so as it begins, here and in the
        // Control Center's notices: function critic round 17)
        // (the look itself runs for as long as the box's app does: function critic round 18)
        if (NeonOs.active) {
            YtReminders.watch(this)
            lifecycleScope.launch {
                YtReminders.fired.collect { f ->
                    // (over a film, a card with the way to it; anywhere else in YouTube, a word: the keys
                    // are busy there)
                    if (model.stack.value.lastOrNull() == YtScreen.Player && YtPlayback.state.value.video?.id != f.reminder.id) {
                        val stream = YtVideo.bare(f.reminder.id, f.reminder.title).copy(channel = f.reminder.channel, isLive = true)
                        if (YtNight.live(stream, if (f.live) "${f.reminder.channel.take(28)} is live" else if (f.agoMin >= 3) "Began ${YtReminders.agoWord(f.agoMin)}" else "Starting now")) return@collect
                    }
                    if (f.live) { model.toast("${f.reminder.channel.take(40)} is live now: ${f.reminder.title.take(60)}"); return@collect }
                    model.toast(if (f.agoMin >= 3) "Began ${YtReminders.agoWord(f.agoMin)}: ${f.reminder.title.take(60)}" else "Starting now: ${f.reminder.title.take(60)}")
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (model.pendingAdd.value != null) { closeAddSheet(); return }
                if (NeonOs.active && com.lumera.app.youtube.ui.YtCardMenu.shown.value != null && com.lumera.app.youtube.ui.YtCardMenu.sharing.value) { com.lumera.app.youtube.ui.YtCardMenu.sharing.value = false; android.util.Log.i("NeonYouTube", "card menu: back to its rows"); return }
                if (com.lumera.app.youtube.ui.YtCardMenu.shown.value != null) { closeCardMenu(); android.util.Log.i("NeonYouTube", "card menu: closed by Back"); return }
                if (model.partySheet.value) { model.partySheet.value = false; if (NeonOs.active) focusBack(); android.util.Log.i("NeonYouTube", "party sheet: closed by Back"); return }
                val top = model.stack.value.lastOrNull()
                if (top == YtScreen.Player) {
                    // (a card's picture still on its way in goes no further)
                    com.lumera.app.youtube.ui.YtFlight.flight?.let { com.lumera.app.youtube.ui.YtFlight.land(it) }
                    val s = YtPlayback.state.value
                    // A song's video, opened from the music screen: back to listening, not a stop
                    if (s.startedAsMusic && s.video != null && s.problem == null) {
                        listen()
                        return
                    }
                    // Leaving a video stops it; leaving the music screen keeps the music going.
                    // Neon Tokyo OS: a video that plays shrinks into the corner and plays on.
                    if (!s.music) {
                        // (a Short is let go of, as YouTube's TV app does: in the corner it looped on
                        // for ever, one Short over and over; function critic round 9, m-98)
                        // (and a live stream still to come waits there, its wait going on: Back
                        // stopped it; function critic round 10)
                        if (NeonOs.active && s.video != null && (s.problem == null || s.upcomingAt > 0L) && !s.shorts) mini.value = true
                        else YtPlayback.leaveVideo()
                    }
                    model.refreshResume()
                }
                if (model.pop()) {
                    focusBack()
                    return
                }
                if (model.tab.value != YtTab.Home) { model.goTab(YtTab.Home); return }
                // Back on the Home tab closes the corner video first, then the app
                if (mini.value) { closeMini(); return }
                finish()
            }
        })

        // Neon Tokyo OS: hours with no key pressed, asked about while YouTube is in front ([YtNight])
        if (NeonOs.active) lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                YtNight.front = true
                // (someone turning the sound up or down is awake, though the key itself goes to the TV)
                val sound = object : android.content.BroadcastReceiver() { override fun onReceive(c: android.content.Context?, i: Intent?) { YtNight.volume() } }
                androidx.core.content.ContextCompat.registerReceiver(this@YouTubeActivity, sound, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"), androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
                try { while (true) { delay(5_000); YtNight.tick(); idleToMusic() } } finally {
                    runCatching { unregisterReceiver(sound) }
                    YtNight.left(awake = getSystemService(android.os.PowerManager::class.java)?.isInteractive != false)
                }
            }
        }
        if (NeonOs.active) lifecycleScope.launch { YtNight.wanted.collect { openCard(it, null, false) } }

        // Neon Tokyo OS: the page in front is asked for again as its rows age: back in YouTube, back
        // from a video, and while someone browses ([YtModel.fresher])
        if (NeonOs.active) lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                launch { model.stack.map { it.isEmpty() }.distinctUntilChanged().collect { if (it) { delay(400); model.fresher() } } }
                while (true) { delay(30_000); model.fresher() }
            }
        }

        // Neon Tokyo OS on the SK3: the TV's mode follows the video's own frame rate (HdmiModeOwner),
        // while YouTube is in front (the TCL's own panel has the one mode)
        if (NeonOs.box) lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                YtPlayback.picture.collect { matchPicture(it) }
            }
        }

        lifecycleScope.launch {
            // Feeds wait for the account, so the first one fetched is already the right one
            if (NeonOs.active) YtGuest.settled()
            YtEngine.refreshAccount()
            // (Neon Tokyo OS: the tabs as they last looked first: the fresh answers take their places)
            model.fromDisk?.join()
            shownEmail = YtEngine.account.value?.ident
            // (a guest's evening that ended as the app started: the owner's pages, read again)
            if (model.guestTurned()) model.resetAll()
            model.accountSeen(shownEmail)
            model.ready = true
            model.ensure(model.tab.value)
        }

        setContent { com.lumera.app.ui.motion.GlideScroll {
            val account by YtEngine.account.collectAsState()
            val stack by model.stack.collectAsState()
            val top = stack.lastOrNull()
            LaunchedEffect(account?.ident) {
                // (a guest coming or going is taken care of whole, once both the account and what
                // is kept have changed over)
                if (NeonOs.active && (YtGuest.turning || model.guestTurned())) return@LaunchedEffect
                // A different account (or signing in) means a different feed
                if (shownEmail != UNSET && shownEmail != account?.ident) model.resetAll()
                shownEmail = account?.ident
                if (shownEmail != UNSET) model.accountSeen(account?.ident)
            }

            // (Neon Tokyo OS: Google took the box's sign-in back: said once, with where to put it right)
            val lost by YtEngine.lost.collectAsState()
            if (NeonOs.active) LaunchedEffect(lost?.key) {
                val who = lost ?: return@LaunchedEffect
                if (lostSaid == who.key || YtGuest.on.value) return@LaunchedEffect
                delay(3_000)
                lostSaid = who.key
                // (a tab says it by its own name, with the way back in: said here only over a page or a video; whole-OS critic round 63)
                if (model.stack.value.isEmpty()) return@LaunchedEffect
                model.toast("${who.name.ifBlank { who.email }.take(40)} is signed out. Sign in again under Account")
            }

            val open: OpenCard = { video, row, music -> openCard(video, row, music, plain = true) }

            CompositionLocalProvider(LocalFocusSink provides { model.lastFocus = it; if (model.stack.value.isEmpty()) model.tabFocus = it }, com.lumera.app.youtube.ui.LocalTabsShown provides (top == null), com.lumera.app.youtube.ui.LocalCardMove provides ::cardAction) {
                Box(Modifier.fillMaxSize()) {
                    // Neon Tokyo OS: the video's one picture, under every page; the player and the corner are windows to it
                    if (NeonOs.active) com.lumera.app.youtube.ui.YtPictureLayer()
                    // The tabs stay underneath so going back lands where you were; hidden, they cost nothing to draw
                    // The tabs ease out under a screen opening on top and back in when it closes, instead
                    // of vanishing in one frame (which flashed black behind the fading screen). Alpha per
                    // draw, no offscreen copy of the whole page; at 0 they are not drawn at all.
                    val tabsShown by androidx.compose.animation.core.animateFloatAsState(
                        // (Neon Tokyo OS: the page stays, dimmed by how far the picture has come, until that has landed; whole-OS critic round 64)
                        if (top == null || (NeonOs.active && top == YtScreen.Player && com.lumera.app.youtube.ui.YtFlight.flight != null)) 1f else 0f,
                        // (Neon Tokyo OS: under a card's picture on its way the page stays until the picture
                        // covers it: it grew over plain black; looks critic round 46, m-127)
                        tween(if (top == null) 240 else if (com.lumera.app.youtube.ui.YtFlight.flight != null) 110 else if (NeonOs.active && top != YtScreen.Player) 90 else 200, delayMillis = if (top == null) 0 else if (com.lumera.app.youtube.ui.YtFlight.flight != null) 250 else if (NeonOs.active && top != YtScreen.Player) 0 else 80),
                        label = "tabs"
                    )
                    // (and a tab in front never stands with nothing in focus, as no page does: [YtKeepsPlace])
                    if (NeonOs.active) LaunchedEffect(Unit) {
                        var none = 0
                        delay(4_000)
                        while (true) {
                            delayInFront(500)
                            if (model.held || model.stack.value.isNotEmpty() || !pageAlone()) { none = 0; continue }
                            if (++none < 2) continue
                            none = 0
                            model.focusLost.tryEmit(Unit)
                            delay(400)
                            if (model.pageHeld) android.util.Log.w("NeonYouTube", "focus: nothing had it on the ${model.tab.value} tab, its first card now does")
                        }
                    }
                    YtTabs(model, account, open, onDoor = ::openDoor, modifier = Modifier
                        .graphicsLayer {
                            alpha = if (NeonOs.active && com.lumera.app.youtube.ui.YtFlight.flight != null) tabsShown * (1f - 0.68f * com.lumera.app.youtube.ui.YtFlight.at.floatValue) else tabsShown
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        }
                        // Covered by a screen, the tabs take no focus and no keys: the arrows used to
                        // wander into the hidden feed under the music screen, and OK then played
                        // whatever card sat there. Read live, so a pop opens them at once.
                        .onPreviewKeyEvent { e -> (model.stack.value.isNotEmpty() && e.key in COVERED_KEYS).also { if (it && NeonOs.active) keyUnderScreen(e.key.toString()) } }
                        .focusProperties { enter = { if (model.stack.value.isNotEmpty()) FocusRequester.Cancel else FocusRequester.Default } }
                        .focusGroup(),
                        onShorts = { v, row -> playNow(v, row, false) }
                    )
                    if (NeonOs.active) MiniLanding()
                    // Neon Tokyo OS: a page under another keeps its place, the card one left it from too
                    val places = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                    if (NeonOs.active) com.lumera.app.youtube.ui.YtPlacesOf(places, stack)
                    AnimatedContent(
                        top,
                        transitionSpec = {
                            // The video player only fades: scaling it scaled the video's surface on every
                            // frame of the change, a stutter going into and out of a video
                            if (targetState == YtScreen.Player || initialState == YtScreen.Player) {
                                // (Neon Tokyo OS: under a card's picture on its way in, the night closes round it quickly)
                                // (and the page the corner video grew over goes at once: the picture covers it already)
                                // (the player comes in once the picture has grown over most of the page, not before)
                                val flies = com.lumera.app.youtube.ui.YtFlight.flight != null
                                fadeIn(if (flies) (if (NeonOs.active) androidx.compose.animation.core.snap() else tween(110, delayMillis = 160)) else tween(180)) togetherWith
                                    fadeOut(if (NeonOs.active && miniLanded.value) androidx.compose.animation.core.snap() else if (flies) tween(100, delayMillis = 190) else tween(140)) using (if (NeonOs.active) null else androidx.compose.animation.SizeTransform())
                            } else if (NeonOs.active) {
                                // (the old page out of the way first, and the new one in its own place from the
                                // start: with the change's own sizing it was wiped open from the corner, and two
                                // pages of words stood over each other; looks critic round 73)
                                ((fadeIn(tween(180, delayMillis = 60)) + scaleIn(tween(240, delayMillis = 60), initialScale = 0.98f)) togetherWith
                                    fadeOut(tween(90))) using null
                            } else {
                                (fadeIn(tween(220)) + scaleIn(tween(320), initialScale = 0.96f)) togetherWith
                                    (fadeOut(tween(160)) + scaleOut(tween(220), targetScale = 1.02f))
                            }
                        },
                        contentKey = { it?.javaClass to (it as? YtScreen.Grid)?.title + (it as? YtScreen.Channel)?.channelId + (it as? YtScreen.Show)?.show?.id + (it as? YtScreen.SubjectPage)?.name + (it as? YtScreen.MusicPage)?.id + (it as? YtScreen.ChannelSearch)?.channelId },
                        label = "screen"
                    ) { screen ->
                        // Only the screen coming in keeps focus; one fading out lets it go
                        val arriving = screen == top
                        com.lumera.app.youtube.ui.YtKeepsPlace(places, screen.takeIf { NeonOs.active }, front = { screen == model.stack.value.lastOrNull() && pageAlone() }) {
                        when (screen) {
                            null -> Box(if (NeonOs.active) Modifier.fillMaxSize() else Modifier)
                            is YtScreen.Grid -> YtGridScreen(model, screen, open, onPlayList = { row, shuffle -> playList(row, shuffle) }, onDropList = { id, title, own -> dropAccountList(id, title, own) })
                            is YtScreen.SubjectPage -> com.lumera.app.youtube.ui.YtSubjectScreen(model, screen, open)
                            is YtScreen.Show -> com.lumera.app.youtube.ui.YtShowScreen(model, screen, open, play = { v, row, music -> openCard(v, row, music) })
                            is YtScreen.Channel -> YtChannelScreen(model, screen, open, onPlayAll = { videos, shuffle -> playVideos(videos, shuffle) })
                            YtScreen.Player -> YtPlayerScreen(
                                onBack = { onBackPressedDispatcher.onBackPressed() },
                                onListen = { listen() },
                                onChannel = { id, name -> model.push(YtScreen.Channel(id, name)) },
                                homeRows = { model.homeLaid() },
                                active = arriving,
                                covered = { com.lumera.app.youtube.ui.YtCardMenu.shown.value != null || model.partySheet.value || model.pendingAdd.value != null },
                                onShow = { showOfPlaying() },
                                onSignIn = { model.push(YtScreen.SignIn) }
                            )
                            YtScreen.NowPlaying -> YtMusicScreen(
                                // (Neon Tokyo OS: a menu or the party's card over it keeps the focus: the
                                // screen stops calling it back to Play until they close)
                                active = arriving && !(NeonOs.active && (com.lumera.app.youtube.ui.YtCardMenu.shown.collectAsState().value != null || model.partySheet.collectAsState().value || model.pendingAdd.collectAsState().value != null)),
                                onBack = { onBackPressedDispatcher.onBackPressed() },
                                onSearch = { model.popTo { it == YtScreen.NowPlaying }; model.openSearch(music = true) },
                                // (Neon Tokyo OS: a record YouTube Music has no video of: its sleeve would
                                // stand there still, called a video; critic of an evening with music, 26 Dec)
                                onShowVideo = {
                                    if (NeonOs.active && YtPlayback.state.value.video?.id?.let { YtMusicApi.soundOnly(it) } == true) model.toast("This song has no video")
                                    else watch()
                                },
                                onPartyOptions = { model.partySheet.value = true },
                                // (Neon Tokyo OS: a song from Related asks where it goes, as its pane says:
                                // played at once it took the place of everything queued; critic round 6)
                                // (a song of the record beside one with no words: the record goes on from it)
                                onRecord = { v, row ->
                                    if (YtPlayback.state.value.video?.id != v.id) placePick(v, row, asMusic = true, plain = true)
                                },
                                onPage = { model.push(it) },
                                onOpen = { v ->
                                    val s = YtPlayback.state.value
                                    if (NeonOs.active && v.playable && !v.isLive && YtMusicApi.pageOf(v) == null && v.kind != YtVideo.Kind.Channel &&
                                        v.kind != YtVideo.Kind.Playlist && s.video != null && s.video.id != v.id) {
                                        placePick(v, null, asMusic = true, plain = true)
                                    } else openCard(v, null, true)
                                }
                            )
                            YtScreen.SignIn -> YtSignInScreen(onDone = {
                                // (Neon Tokyo OS: back to the page that asked, not to Home, with a word on who
                                // it is now; critic of the signed-in evening)
                                model.pop()
                                if (!NeonOs.active) model.tab.value = YtTab.Home
                                model.resetAll()
                                if (NeonOs.active) focusBack()
                                if (NeonOs.active) YtEngine.account.value?.let { model.toast("Signed in as ${it.name.ifBlank { it.email }.take(40)}") }
                                // (and what was saved on this TV before is asked about, never over what
                                // plays: it stands under Account too)
                                if (NeonOs.active) lifecycleScope.launch {
                                    val at = model.stack.value
                                    YtMoveIn.settle()
                                    if (model.stack.value == at && at.lastOrNull().let { it != YtScreen.Player && it != YtScreen.NowPlaying } && YtMoveIn.asks(this@YouTubeActivity)) model.push(YtScreen.MoveIn)
                                }
                                // (Neon Tokyo OS: the video that asked for an account is asked for again)
                                if (NeonOs.active && YtPlayback.state.value.problem?.let { YtPlayback.wantsSignIn(it) } == true) YtPlayback.retry(this@YouTubeActivity)
                            })
                            YtScreen.LinkPhone -> com.lumera.app.youtube.ui.YtLinkPhoneScreen()
                            YtScreen.Frames -> com.lumera.app.youtube.ui.YtFramesPage(model, open)
                            YtScreen.MoveIn -> com.lumera.app.youtube.ui.YtMoveInPage(
                                onMove = {
                                    YtMoveIn.start()
                                    model.pop()
                                    focusBack()
                                    if (YtMoveIn.at.value != null) model.toast("Moving it to your account. You can go on watching")
                                },
                                onKeep = {
                                    YtMoveIn.keepsHere(this@YouTubeActivity)
                                    model.pop()
                                    focusBack()
                                    model.toast("It stays on this TV. Move it any time under Account")
                                }
                            )
                            // (on the night the channel's page stands on, not the window's bare purple:
                            // looks critic round 10, m-101)
                            YtScreen.Hand -> com.lumera.app.youtube.ui.YtHandScreen(model) { v ->
                                // (from these three on, those dealt away before them last)
                                val run = model.hand.value?.let { h -> h.run.drop(h.from) + h.run.take(h.from) }.orEmpty()
                                android.util.Log.i("NeonYouTube", "play something: ${v.id} picked, ${run.size} in the evening")
                                model.hand.value?.why?.get(v.id)?.let { YtShelves.opened(it, v.id) }
                                playEvening(listOf(v) + run.filterNot { it.id == v.id })
                            }
                            is YtScreen.ChannelSearch -> Box(Modifier.fillMaxSize()) {
                                com.lumera.app.youtube.ui.YtBackground()
                                com.lumera.app.youtube.ui.YtSearch(model, open, channel = screen)
                            }
                            is YtScreen.MusicPage -> com.lumera.app.youtube.ui.YtMusicPageScreen(
                                model, screen, open,
                                onPlay = { songs, shuffle -> playAll(songs, shuffle) },
                                onRadio = { v -> YtPlayback.startRadio(this@YouTubeActivity, v); model.push(YtScreen.NowPlaying) },
                                onRadioList = { songs -> mini.value = false; miniGrowing.value = false; YtPlayback.playRadioList(this@YouTubeActivity, songs, by = "Radio from ${(YtPagesKept.musicPage(screen.id)?.page as? YtMusicApi.MusicPage)?.title ?: screen.title}"); model.push(YtScreen.NowPlaying) }
                            )
                        }
                        }
                    }
                    // Neon Tokyo OS: the picked card's picture on its way to the whole screen
                    if (NeonOs.active) { com.lumera.app.youtube.ui.YtFlightLayer(); com.lumera.app.youtube.ui.YtDoorLayer() }
                    // Neon Tokyo OS: the video in the corner over the tabs, channels and lists
                    if (NeonOs.active) MiniCorner(top)
                    // Neon Tokyo OS: the bass mode's chord card keeps off YouTube's own pages (its logo
                    // and menu are in that corner); it shows over a video or Now Playing
                    if (NeonOs.active) {
                        val pages = top != YtScreen.Player && top != YtScreen.NowPlaying
                        LaunchedEffect(pages) { hudPages = pages; if (resumed) com.lumera.app.jam.JamSongHud.browsing = pages }
                        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.lumera.app.jam.JamSongHud.browsing = false } }
                    }
                    val pending by model.pendingAdd.collectAsState()
                    // (Neon Tokyo OS: the corner video held small while Play or queue is asked, so its
                    // caption never runs under the sheet: looks critic round 18, m-79)
                    if (NeonOs.active) {
                        val asking = pending != null
                        val me = remember { Any() }
                        androidx.compose.runtime.DisposableEffect(asking) {
                            com.lumera.app.youtube.ui.YtFocusSpot.holdSmall(me, asking)
                            onDispose { com.lumera.app.youtube.ui.YtFocusSpot.holdSmall(me, false) }
                        }
                    }
                    val queued by remember { derivedQueued() }.collectAsState(0)
                    AddToQueueSheet(pending?.first, queued, onChoice = { c -> choose(c) }, onDismiss = { closeAddSheet() })
                    // Neon Tokyo OS: OK held on a card
                    // Neon Tokyo OS: Back with the focus in a menu or the party's sheet closes it from
                    // inside; Compose used the key to step the focus out first and the sheet took the
                    // focus straight back, so Back never got past it (run 369: More's menu over Now
                    // Playing stayed up, and the party's sheet stayed over the music after two Backs)
                    val sheetBack = if (!NeonOs.active) Modifier else Modifier.onPreviewKeyEvent { e ->
                        if (e.key != androidx.compose.ui.input.key.Key.Back && e.key != androidx.compose.ui.input.key.Key.Escape) return@onPreviewKeyEvent false
                        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) onBackPressedDispatcher.onBackPressed()
                        true
                    }
                    if (NeonOs.active) Box(sheetBack) {
                        val asked by com.lumera.app.youtube.ui.YtCardMenu.shown.collectAsState()
                        com.lumera.app.youtube.ui.CardMenuSheet(asked, scrim = top != YtScreen.Player) { v, a -> cardAction(v, a) }
                    }
                    if (NeonOs.active) Box(sheetBack) { com.lumera.app.youtube.ui.RenameOver(model) { focusBack() } }
                    val partyOpen by model.partySheet.collectAsState()
                    val closeParty = {
                        model.partySheet.value = false
                        focusBack()
                        Unit
                    }
                    LaunchedEffect(partyOpen) {
                        if (!partyOpen || YtParty.info.value != null || YtParty.over.value != null) return@LaunchedEffect
                        // (a party still open from before the app was started again, its songs waiting: it
                        // goes on with them; the room came back without its queue; party critic, 26 Dec)
                        val before = if (NeonOs.active && YtPlayback.state.value.video == null) YtSession.now()?.party?.takeIf { YtParty.stillOpen(this@YouTubeActivity, it) } else null
                        if (before != null) YtPlayback.goOn(this@YouTubeActivity)
                        if (YtParty.info.value == null) YtParty.start(this@YouTubeActivity)
                    }
                    if (NeonOs.active) {
                        // (a party that ended by itself, its last round played or ended from the host's
                        // phone: its songs are offered here, the sheet opened for it)
                        // (over a video that fills the screen it waits until that is left, and with the
                        // screen away until it is back: a night nobody ended was gone in the morning;
                        // party critic, 26 Dec, round 3)
                        LaunchedEffect(Unit) {
                            // (its songs in a file of their own, read away from the first frames)
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { YtParty.overBefore(this@YouTubeActivity) }
                            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
                                YtParty.over.collectLatest { o ->
                                    if (o == null || model.partySheet.value) return@collectLatest
                                    delay(600)
                                    model.stack.first { it.lastOrNull() != YtScreen.Player }
                                    model.partySheet.value = true
                                }
                            }
                        }
                        // (ended with too little heard to keep, by its last round or from a phone: said, and
                        // the sheet doesn't stand waiting for a party that is gone; code critic round 57)
                        LaunchedEffect(Unit) {
                            var on = YtParty.info.value != null
                            YtParty.info.map { it != null }.distinctUntilChanged().collect { now ->
                                if (on && !now) {
                                    delay(250)
                                    if (YtParty.info.value == null && YtParty.over.value == null) {
                                        if (model.partySheet.value) closeParty()
                                        model.toast("The party is over")
                                    }
                                }
                                on = now
                            }
                        }
                        // (a guest's song that follows the host's video: the music's own screen, not
                        // the player's with no picture)
                        LaunchedEffect(Unit) {
                            YtPlayback.state.map { s -> s.music && !s.showVideo && s.video != null && s.addedBy[s.video.id] != null }.distinctUntilChanged().collect { song ->
                                if (song && YtParty.info.value != null && model.stack.value.lastOrNull() == YtScreen.Player) {
                                    android.util.Log.i("NeonYouTube", "party: a guest's song after the video, on Now Playing")
                                    model.popTo { it == YtScreen.Player }
                                    model.push(YtScreen.NowPlaying)
                                }
                            }
                        }
                    }
                    Box(sheetBack) {
                        com.lumera.app.youtube.ui.PartySheet(partyOpen, onClose = closeParty, onKeep = { songs -> keepAsPlaylist(songs, "Party", "party", quiet = true, on = YtParty.over.value?.at?.takeIf { it > 0L } ?: System.currentTimeMillis()) })
                    }
                    val toast by model.toast.collectAsState()
                    // Neon Tokyo OS: the player's own few words (a like that needs an account) in the same toast
                    if (NeonOs.active) LaunchedEffect(Unit) {
                        YtPlayback.state.map { it.note }.distinctUntilChanged().collect { n ->
                            // (a note said before this screen opened is old news: it is not said again)
                            if (n != null && System.currentTimeMillis() - n.second < 3_000) model.toast(n.first)
                        }
                    }
                    // (Neon Tokyo OS, on Now Playing: over the song's side, clear of the queue's tabs;
                    // critic round 4 found "Radio from ..." over the pane's Up next tab)
                    val overSong = NeonOs.active && stack.lastOrNull() == YtScreen.NowPlaying
                    if (NeonOs.active) com.lumera.app.youtube.ui.NightOver(Modifier.fillMaxSize())
                    // (over a film, under the line its title stands on: "Liked on this TV" lay across a
                    // long title, run 751's m-130)
                    val overFilm = NeonOs.active && stack.lastOrNull() == YtScreen.Player
                    // (on a tab or a page at the foot of the screen, from where the rows begin: at the top it
                    // lay over the page's own name and its buttons; looks critic round 48)
                    // (since round 73 one place for the whole OS: the top's middle, over the page's name, never
                    // on a list: at the foot it lay on the cards; what is read out up there steps back meanwhile)
                    val upper = NeonOs.active && !overFilm && !overSong && !partyOpen
                    QueueToast(
                        toast,
                        // (where every note of the OS stands: [OsNote.TOP]; from the themes thread, 31 Dec)
                        // (at the right of that line, its end where the page's ends: in the middle it touched the tabs; whole-OS round 66)
                        if (upper) Modifier.align(Alignment.TopEnd).padding(top = 36.dp, end = 55.dp)
                        else Modifier.align(Alignment.TopCenter).padding(top = if (overFilm) 112.dp else if (NeonOs.active) com.lumera.app.os.OsNote.TOP.dp else 28.dp, end = if (overSong) 340.dp else 0.dp)
                    )
                }
            }
        }}
        android.util.Log.i("NeonLag", "onCreate took ${android.os.SystemClock.uptimeMillis() - created} ms")
    }

    /**
     * Neon Tokyo OS: opened with a video whose picture Home has on the screen: the window wears that very
     * picture from its first frame, before anything is composed in it (Play on Home's shelf opened an empty
     * violet screen; whole-OS critic round 63).
     */
    private fun openOnPicture(again: Boolean) {
        if (!NeonOs.active || again || intent?.hasExtra(EXTRA_VIDEO) != true) return
        val url = intent?.getStringExtra("thumb")?.takeIf { it.isNotBlank() } ?: return
        val memory = coil.Coil.imageLoader(this).memoryCache ?: return
        val still = memory.keys.firstOrNull { it.key == url }?.let { memory[it] }?.bitmap ?: return
        android.util.Log.i("NeonYouTube", "opening: the window wears Home's picture, ${still.width}x${still.height}")
        window.setBackgroundDrawable(android.graphics.drawable.BitmapDrawable(resources, still).apply { gravity = android.view.Gravity.FILL; isFilterBitmap = true })
        lifecycleScope.launch { delay(1_500); window.setBackgroundDrawableResource(com.lumera.app.R.color.nt_night) }
    }

    /** Neon Tokyo OS: when the hidden feed last said it swallowed a key (said once in a while). */
    private var keyUnderSaid = 0L

    /** Nothing stands over the page in front: no sheet, no night card, no other window. */
    private fun pageAlone(): Boolean = hasWindowFocus() && model.pendingAdd.value == null && !model.partySheet.value && model.renaming.value == null &&
        com.lumera.app.youtube.ui.YtCardMenu.shown.value == null && YtNight.card.value == null && !YtNight.dark.value

    /** Neon Tokyo OS: a key went to the feed under a screen: the focus was left there (runs 422, 435). */
    private fun keyUnderScreen(key: String) {
        val t = android.os.SystemClock.uptimeMillis()
        if (t - keyUnderSaid < 5_000) return
        keyUnderSaid = t
        android.util.Log.w("NeonYouTube", "focus: $key went to the hidden feed under ${model.stack.value.lastOrNull()?.javaClass?.simpleName}")
    }

    // The remote's play/pause button pauses the music on any screen; the player screens handle it themselves first
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        // (Neon Tokyo OS: an arrow or OK that no screen took while the player shows: nothing held the focus)
        if (NeonOs.active && event.repeatCount == 0 && model.stack.value.lastOrNull() == YtScreen.Player &&
            keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_CENTER) {
            // (the press after one held: the button has the focus and takes the lift)
            if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER && com.lumera.app.youtube.ui.OkHeld.fresh) com.lumera.app.youtube.ui.OkHeld.fresh = false
            else keyUnderScreen("key $keyCode (no screen)")
        }
        // Up that no page used (focus already at the top) brings the corner video back
        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP && event.repeatCount == 0 && mini.value &&
            model.pendingAdd.value == null && !model.partySheet.value && model.renaming.value == null
        ) {
            growMini()
            return true
        }
        val media = keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY || keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
        if (media && YtPlayback.state.value.video != null) {
            if (event.repeatCount > 0) return true
            // (Neon Tokyo OS: Play plays and Pause pauses, buffering too: Play while it buffered
            // went through the toggle and paused; function critic round 35)
            if (NeonOs.active) when (keyCode) {
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> YtPlayback.resume()
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> YtPlayback.hold()
                else -> YtPlayback.togglePause(byHand = true)
            } else {
                val playing = YtPlayback.playerOrNull?.isPlaying == true
                if (keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                    (keyCode == android.view.KeyEvent.KEYCODE_MEDIA_PAUSE) == playing) YtPlayback.togglePause()
            }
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

    /** Neon Tokyo OS: the video a phone cast here (null once anything else was opened). */
    private var castVideo: String? = null
    /** Neon Tokyo OS: this screen was opened by a phone's cast, over whatever the TV showed. */
    private var openedByCast = false

    /** A guest came or went: the pages start over as theirs, or as the owner left them. */
    private fun guestTurned(guest: Boolean) {
        shownEmail = YtEngine.account.value?.ident
        if (!guest) {
            // (what they had open goes with them)
            mini.value = false
            miniGrowing.value = false
            model.partySheet.value = false
            while (model.pop()) Unit
        }
        model.tab.value = YtTab.Home
        model.resetAll()
        focusBack()
        model.toast(if (guest) "Guest mode is on: nothing from now on is remembered" else "Guest mode is over: your own YouTube is back")
    }

    private fun castStopped(id: String) {
        val cast = castVideo
        // (a cast is a session: after the phone's queue has gone on to its next video, Stop still
        // closes what plays, as long as that phone is still linked; function critic round 11)
        if (cast == null || YtPlayback.state.value.video?.id != id) return
        if (cast != id && YtCast.phone.value == null) return
        castVideo = null
        val alone = openedByCast && model.stack.value.all { it == YtScreen.Player }
        android.util.Log.i("NeonYouTube", "cast: the phone stopped $id, the video closes" + if (alone) " and YouTube with it" else "")
        mini.value = false
        miniGrowing.value = false
        YtPlayback.leaveVideo()
        if (alone) { finish(); return }
        model.popTo { it == YtScreen.Player }
        model.refreshResume()
        focusBack()
    }

    /** The corner video, in its own scope so what plays is read only here (OS app only). */
    @androidx.compose.runtime.Composable
    private fun MiniCorner(top: YtScreen?) {
        val now by YtPlayback.state.collectAsState()
        val on = mini.value && now.video != null && !now.music &&
            top != YtScreen.Player && top != YtScreen.NowPlaying && top != YtScreen.SignIn && top != YtScreen.LinkPhone && top != YtScreen.MoveIn
        LaunchedEffect(on) { model.corner.value = on }
        LaunchedEffect(mini.value, now.video == null, now.music) {
            if (mini.value && (now.video == null || now.music)) { mini.value = false; miniGrowing.value = false }
        }
        if (on) {
            com.lumera.app.youtube.ui.YtMiniPlayer(miniGrowing.value, onGrown = {
                mini.value = false
                miniGrowing.value = false
                miniLanded.value = true
                model.push(YtScreen.Player)
            }, preferUp = top is YtScreen.Channel, inRail = top == null)
        }
    }

    /**
     * Neon Tokyo OS: the corner video has grown to the whole screen: its picture stays whole over
     * the tabs, under the player, which comes in with its own words; the page used to show through
     * for a moment. (A video still loading or stopped on a problem has no picture to keep.)
     */
    @androidx.compose.runtime.Composable
    private fun MiniLanding() {
        if (!miniLanded.value) return
        LaunchedEffect(Unit) { delay(240); miniLanded.value = false }
        val now by YtPlayback.state.collectAsState()
        val seen by YtPlayback.firstFrame.collectAsState()
        if (now.problem == null && seen != null && seen == now.video?.id && com.lumera.app.youtube.ui.YtPicture.drawn) Box(Modifier.fillMaxSize().pictureWindow())
    }

    /** The corner video back to the whole screen (Up from the top of a page, or picked again). */
    private fun growMini() {
        if (mini.value && !miniGrowing.value) {
            miniGrowing.value = true
            if (NeonOs.active) android.util.Log.i("YtPlayer", "mini: grows back into the player")
        }
    }

    /** Closes the corner video: it stops, as leaving a video does. */
    private fun closeMini() {
        mini.value = false
        miniGrowing.value = false
        YtPlayback.leaveVideo()
        model.refreshResume()
    }

    private fun derivedQueued() = YtPlayback.state.map { it.queued }.distinctUntilChanged()

    private fun closeCardMenu() {
        com.lumera.app.youtube.ui.YtCardMenu.close()
        // Neon Tokyo OS: Now Playing puts the focus back on what opened its menu (More, a queue
        // row) itself; the feed's last card under it would pull the focus into the hidden feed
        // first (run 326: More's menu closed onto Play, so Right went to Next)
        if (NeonOs.active && model.stack.value.lastOrNull() == YtScreen.NowPlaying) return
        focusBack()
    }

    /** Neon Tokyo OS: what a card's menu does to one's own pages rather than to what the card is of ([YtMine]); false: something else was asked. */
    private fun ownMove(video: YtVideo, action: com.lumera.app.youtube.ui.CardAction): Boolean {
        val menu = com.lumera.app.youtube.ui.YtCardMenu
        val name = YtLists.nameOf(video).take(40)
        when (action) {
            com.lumera.app.youtube.ui.CardAction.CarryRow -> menu.row?.carry?.invoke()
            com.lumera.app.youtube.ui.CardAction.LeaveRowOut -> menu.row?.leave?.invoke()
            com.lumera.app.youtube.ui.CardAction.CarryCard -> menu.row?.card?.invoke(video)
            com.lumera.app.youtube.ui.CardAction.NameRow -> menu.row?.call?.invoke()
            com.lumera.app.youtube.ui.CardAction.LargeRow -> YtMine.setLarge(!YtMine.large())
            com.lumera.app.youtube.ui.CardAction.BringRows -> { menu.row?.back?.invoke(); model.toast("Every row is back") }
            com.lumera.app.youtube.ui.CardAction.Door -> {
                val there = YtMine.byDoor(video.id)
                if (there) YtMine.fromDoor(video.id) else YtMine.toDoor(video)
                model.toast(if (there) "$name is no longer at the top right" else "$name is at the top right, on every tab")
            }
            com.lumera.app.youtube.ui.CardAction.Hang -> {
                val there = YtMine.hangs(video.id)
                val n = YtMine.hang(video, !there)
                model.toast(if (there) "$name is down from your wall" else if (n == 1) "On your wall, which shows while your music plays" else "On your wall, $n hang there now")
            }
            com.lumera.app.youtube.ui.CardAction.OwnName -> { model.renamingMine = true; model.renaming.value = video }
            com.lumera.app.youtube.ui.CardAction.OwnRow -> {
                val there = YtMine.inRow(video.id)
                YtMine.toRow(video, !there)
                model.toast(if (there) "Out of your row" else "In your row, on Home")
            }
            com.lumera.app.youtube.ui.CardAction.LeadHome -> {
                val lets = YtMine.leadsHome()?.id != video.id && YtMine.leadFits(video)
                YtMine.letLead(video.takeIf { lets })
                model.chosenNow()
                model.toast(if (lets && video.id.startsWith(YtFrames.CARD)) "Home opens on that picture" else if (lets) "$name leads Home when there is something new" else "Home chooses what leads again")
            }
            com.lumera.app.youtube.ui.CardAction.ListCover -> menu.listKey?.let { key ->
                val worn = YtMine.coverOf(key) == video.id
                YtLocalLists.wear(key, video.id.takeUnless { worn })
                model.toast(if (worn) "The first one is the cover again" else "That\u2019s the cover now")
            }
            else -> return false
        }
        return true
    }

    /** Neon Tokyo OS: what stands by the door gone in to: a show goes on with its episode, a record left partway with its song, anything else opens. */
    private fun openDoor(video: YtVideo) {
        android.util.Log.i("NeonYouTube", "mine: in by the door, ${video.id}")
        if (video.id.startsWith(YtShows.CARD)) YtShows.now().firstOrNull { it.id == video.id }?.on?.let { openCard(it, null, false); return }
        if (YtMarks.of(video.id) != null && YtMusicApi.pageOf(video) != null) { com.lumera.app.youtube.ui.YtCardMenu.asCard(); cardAction(video, com.lumera.app.youtube.ui.CardAction.PageGoOn); return }
        openCard(video, null, false)
    }

    /** Neon Tokyo OS: a video (not a song) asked into the queue while nothing plays at all. */
    // (and a video that has ended or stopped on a problem, with nothing after it: function critic round 16)
    private fun idleVideo(video: YtVideo): Boolean = NeonOs.active && video.kind != YtVideo.Kind.Music && YtPlayback.state.value.let { s ->
        s.video == null || (!s.songMode && s.upNext.isEmpty() && (s.problem != null || YtPlayback.playerOrNull?.playbackState == androidx.media3.common.Player.STATE_ENDED))
    }

    /** Neon Tokyo OS: what was picked in a card's menu (OK held on it). */
    private fun cardAction(video: YtVideo, action: com.lumera.app.youtube.ui.CardAction) {
        android.util.Log.i("NeonYouTube", "card menu: $action ${video.id}")
        val place = com.lumera.app.youtube.ui.YtCardMenu.place
        // (Neon Tokyo OS: a show taken out of Your series is gone before the focus goes back to it)
        if (NeonOs.active && action == com.lumera.app.youtube.ui.CardAction.Forget && video.id.startsWith(YtShows.CARD)) { YtShows.letGo(video.id); model.showsChanged(video.id) }
        // (a new name typed over the page: the field takes the focus, the card has it back after)
        // (nor is the card of a row left out there to have it: the line in the row's place takes it)
        if (action == com.lumera.app.youtube.ui.CardAction.RenameList || action == com.lumera.app.youtube.ui.CardAction.OwnName || action == com.lumera.app.youtube.ui.CardAction.LeaveRowOut) com.lumera.app.youtube.ui.YtCardMenu.close() else closeCardMenu()
        // Neon Tokyo OS: how the page is arranged, whatever the card is ([YtMine])
        if (NeonOs.active && ownMove(video, action)) return
        // (Neon Tokyo OS: a show followed here, from its card in Your series)
        if (NeonOs.active && video.id.startsWith(YtShows.CARD)) {
            val show = YtShows.now().firstOrNull { it.id == video.id } ?: YtShows.offered[video.id]
            when (action) {
                com.lumera.app.youtube.ui.CardAction.Play -> show?.on?.let { openCard(it, null, false) }
                com.lumera.app.youtube.ui.CardAction.Forget -> model.toast("${video.title.take(40)} is out of Your series until you watch it again")
                else -> show?.let { openShow(it) }
            }
            return
        }
        when (action) {
            // (a song in Up next plays from there, the queue kept as picking it would)
            com.lumera.app.youtube.ui.CardAction.Play -> if (place == com.lumera.app.youtube.ui.YtCardMenu.Place.Queue) YtPlayback.pickFromQueue(this, video)
                // (as OK on the card does, the rest of its list after it: critic, 26 Dec, round 2)
                else com.lumera.app.youtube.ui.YtCardMenu.plays.takeIf { NeonOs.active && place == com.lumera.app.youtube.ui.YtCardMenu.Place.Card }?.invoke() ?: openCard(video, null, false)
            com.lumera.app.youtube.ui.CardAction.Open -> openCard(video, null, false)
            com.lumera.app.youtube.ui.CardAction.Listen -> openCard(video, null, true)
            // (Neon Tokyo OS: a video queued with nothing playing just plays, as a video, not as the
            // sound an idle queue would start: function critic round 15 found no way to queue one then)
            com.lumera.app.youtube.ui.CardAction.PlayNext -> if (idleVideo(video)) openCard(video, null, false) else {
                YtPlayback.enqueue(this, video, next = true)
                // (Neon Tokyo OS: with nothing playing, it starts: said so)
                model.toast(if (NeonOs.active && YtPlayback.state.value.video?.id == video.id) "Playing" else "Plays next")
            }
            com.lumera.app.youtube.ui.CardAction.AddToQueue -> if (idleVideo(video)) openCard(video, null, false) else {
                YtPlayback.enqueue(this, video, next = false)
                model.toast(if (NeonOs.active && YtPlayback.state.value.video?.id == video.id) "Playing" else queuedAs(video))
            }
            // (Neon Tokyo OS, signed out: this TV's own Watch later, in the Library: function critic round 18)
            com.lumera.app.youtube.ui.CardAction.WatchLater -> if (NeonOs.active && YtEngine.account.value == null) {
                val on = YtLocalLists.toggle(YtLocalLists.WATCH_LATER, video)
                if (YtPlayback.state.value.video?.id == video.id) YtPlayback.markWatchLater(on)
                model.toast(if (on) "Saved to Watch later on this TV" else "Taken out of Watch later on this TV")
            } else if (NeonOs.active) {
                val on = !YtLists.has(YtLists.LATER, video.id)
                saidAtOnce(if (on) "Saved to Watch later" else "Removed from Watch later") { YtAtOnce.keepIn(YtLists.LATER, video.id, on) }
            } else lifecycleScope.launch {
                val on = !(NeonOs.active && YtLists.has(YtLists.LATER, video.id))
                val ok = YtEngine.keepIn("WL", video.id, on)
                if (ok && YtPlayback.state.value.video?.id == video.id) YtPlayback.markWatchLater(on)
                model.toast(if (!ok) "YouTube didn't ${if (on) "save it" else "take it"}, try again" else if (on) "Saved to Watch later" else "Removed from Watch later")
            }
            com.lumera.app.youtube.ui.CardAction.ClearWatched -> YtLocalLists.clearWatched().let { n -> if (n > 0) model.toast(if (n == 1) "1 watched video cleared" else "$n watched videos cleared") }
            // (Neon Tokyo OS: a YouTube Music song's singer opens as YouTube Music's artist page)
            com.lumera.app.youtube.ui.CardAction.Channel -> com.lumera.app.youtube.ui.artistOf(video)?.let { (id, name) ->
                if (NeonOs.active && video.raw == null && video.kind == YtVideo.Kind.Music) model.push(YtScreen.MusicPage(id, name))
                else model.push(YtScreen.Channel(id, name))
            }
            com.lumera.app.youtube.ui.CardAction.Album -> YtMusicApi.albumDoor(video)?.let { model.push(it) }
            com.lumera.app.youtube.ui.CardAction.MoreFrom -> {
                val who = com.lumera.app.youtube.ui.channelName(video)
                fun bySearch() {
                    model.searchQuery.value = who
                    model.openSearch(music = video.kind == YtVideo.Kind.Music)
                    model.search(who)
                }
                // (Neon Tokyo OS: a video's channel page from its details; the name searched only
                // when YouTube doesn't say, function critic round 16)
                if (NeonOs.active && video.kind == YtVideo.Kind.Video && video.playable) lifecycleScope.launch {
                    // (said at once, the details can take a few seconds: function critic round 17)
                    if (video.channelId?.startsWith("UC") != true && YtWhose.channel.ready(video.id) == null) model.toast("Opening $who\u2026")
                    // (the page goes up only where the viewer still is: Back or another page while it
                    // was looked up and it is dropped; function critic round 18)
                    val from = model.stack.value
                    val fromTab = model.tab.value
                    val id = video.channelId?.takeIf { it.startsWith("UC") }
                        ?: YtWhose.channel.get(video.id)
                    android.util.Log.i("NeonYouTube", "card menu: channel of ${video.id} ${id ?: "not said, searched by name"}")
                    if (model.stack.value != from || model.tab.value != fromTab) { android.util.Log.i("NeonYouTube", "card menu: channel of ${video.id} dropped, the viewer moved on"); return@launch }
                    if (id != null) model.push(YtScreen.Channel(id, who)) else { model.toast("Searching for $who"); bySearch() }
                }
                // (a song with no artist page of its own: YouTube Music's artist of that very name opens
                // as its page, the search only when none is; function critic round 32)
                else if (NeonOs.active && video.kind == YtVideo.Kind.Music) lifecycleScope.launch {
                    val from = model.stack.value
                    val fromTab = model.tab.value
                    val bare = who.substringBefore(" - Topic").trim()
                    // (looked up since its menu came up: said only when it isn't there yet)
                    val same = YtWhose.artist.ready(bare) ?: run { model.toast("Opening $bare\u2026"); YtWhose.artist.get(bare) }
                    android.util.Log.i("NeonYouTube", "card menu: artist page for $bare ${if (same != null) "found" else "not found, searched by name"}")
                    if (model.stack.value != from || model.tab.value != fromTab) return@launch
                    if (same != null) model.push(YtScreen.MusicPage(same.id, same.title)) else bySearch()
                }
                else bySearch()
            }
            com.lumera.app.youtube.ui.CardAction.NotInterested -> lifecycleScope.launch {
                // (Neon Tokyo OS, signed out, a card YouTube gave no way to turn down: kept on this
                // TV, left out of the rows from now on; function critic round 20)
                // (and signed in, one that carries no word to YouTube)
                if (NeonOs.active && video.raw?.feedbackToken == null) {
                    com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video, true)
                    model.dropCard(video.id)
                    model.toast("Hidden on this TV. Undo in Library")
                    return@launch
                }
                // (signed out, kept out on this TV too, whatever YouTube makes of its token: it
                // came back on the next reload; function critic round 21)
                if (NeonOs.active && YtEngine.account.value == null) com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video, true)
                // (the card goes and it is said at the press, YouTube told behind it: brought back if
                // YouTube says no; perceived latency, 30 Dec)
                if (NeonOs.active && YtEngine.account.value != null) {
                    model.dropCard(video.id)
                    saidAtOnce("Got it: fewer videos like this") {
                        YtEngine.notInterested(video).also { took ->
                            if (took) com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video, true) else model.undropCard(video.id)
                        }
                    }
                    return@launch
                }
                val ok = YtEngine.notInterested(video)
                // (Neon Tokyo OS: and the card goes from its row: function critic round 17)
                if ((ok || (NeonOs.active && YtEngine.account.value == null)) && NeonOs.active) model.dropCard(video.id)
                // (signed in too, in the Library's Turned down, where it can be let back: critic, 26 Dec, round 2)
                if (ok && NeonOs.active && YtEngine.account.value != null) com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video, true)
                model.toast(if (ok) "Got it: fewer videos like this" else if (NeonOs.active && YtEngine.account.value == null) "Got it: it won't show on this TV again" else "YouTube didn't take it, try again")
            }
            com.lumera.app.youtube.ui.CardAction.SaveToLibrary -> if (NeonOs.active && YtEngine.account.value != null) saidAtOnce("Saved to your library") { YtEngine.savePlaylist(video) } else lifecycleScope.launch {
                // (signed out, said at once, before any ask of YouTube that can only fail)
                // (Neon Tokyo OS: signed out, an album or playlist is kept on this TV, in the music
                // tab's "Saved on this TV": function critic round 16)
                model.toast(when {
                    com.lumera.app.os.NeonOs.active && YtEngine.account.value == null && video.kind == YtVideo.Kind.Playlist -> when (MusicListens.toggleSaved(video)) {
                        true -> "Saved on this TV"
                        false -> "Taken out of Saved on this TV"
                        null -> "This list can't be kept on this TV, sign in to save it"
                    }
                    com.lumera.app.os.NeonOs.active && YtEngine.account.value == null -> "Sign in to save to your library"
                    YtEngine.savePlaylist(video) -> "Saved to your library"
                    else -> "YouTube didn't save it, try again"
                })
            }
            // (the menu opens the playlists in its own place)
            com.lumera.app.youtube.ui.CardAction.SaveToPlaylist, com.lumera.app.youtube.ui.CardAction.Share, com.lumera.app.youtube.ui.CardAction.Sleep, com.lumera.app.youtube.ui.CardAction.RestLook, com.lumera.app.youtube.ui.CardAction.SongFade, com.lumera.app.youtube.ui.CardAction.RadioLeans -> {}
            // (a song card listened to starts with nothing queued, so YouTube's radio follows it)
            com.lumera.app.youtube.ui.CardAction.StartRadio -> {
                // (at a party it is asked where it goes as before: a guest's song is never cut off by itself)
                val asked = NeonOs.active && YtParty.info.value == null
                if (place == com.lumera.app.youtube.ui.YtCardMenu.Place.Card && !asked) openCard(video, null, true)
                else YtPlayback.startRadio(this, video)
                // (asked for by its name it is the radio, and starts: as a song picked it asked "Play or
                // queue", and queued there was no radio; critic of an evening with music, round 4)
                if (asked && place == com.lumera.app.youtube.ui.YtCardMenu.Place.Card) {
                    mini.value = false
                    miniGrowing.value = false
                    if (model.stack.value.lastOrNull() != YtScreen.NowPlaying) model.push(YtScreen.NowPlaying)
                }
                model.toast("Radio from ${com.lumera.app.youtube.CoverRules.query(video.title, video.channel)?.second ?: video.title}")
            }
            com.lumera.app.youtube.ui.CardAction.MoveUp -> YtPlayback.moveInQueue(video.id, -1)
            com.lumera.app.youtube.ui.CardAction.MoveDown -> YtPlayback.moveInQueue(video.id, 1)
            com.lumera.app.youtube.ui.CardAction.Carry -> com.lumera.app.youtube.ui.QueueCarry.take(video.id)
            com.lumera.app.youtube.ui.CardAction.LetBack -> { MusicListens.letBack(video.id); model.toast("It can come up in your mixes again") }
            com.lumera.app.youtube.ui.CardAction.Remove -> {
                YtPlayback.weedFromQueue(video.id)
                if (YtParty.info.value != null) YtParty.songGone(video, "takenout", null)
                model.toast("Removed from the queue")
            }
            com.lumera.app.youtube.ui.CardAction.Dislike -> YtPlayback.toggleDislike()
            // (a month's rest from the picks and the radios; their songs go from the rows at once)
            com.lumera.app.youtube.ui.CardAction.LessOf -> {
                val on = !MusicListens.rests(video)
                val name = MusicListens.rest(video, on)
                if (name == null) model.toast("Couldn\u2019t tell whose this is") else {
                    if (on) { model.dropWhere { (it.kind == YtVideo.Kind.Music && MusicListens.rests(it)) || (it.id.startsWith(MusicListens.ARTIST_MIX) && MusicListens.artistMixSeed(it.id)?.let { s -> MusicListens.rests(s) } == true) }; YtPlayback.channelTurnedDown() } else model.channelLetBack()
                    model.toast(if (on) "Less of ${com.lumera.app.youtube.ui.nameCut(name)} for a month. Undo in Library" else "${com.lumera.app.youtube.ui.nameCut(name)} plays as before")
                }
            }
            // (what this TV has gathered of an artist, more of it or all of it let go; critic of an
            // evening with music, 26 Dec: it could be felt in the picks and never seen or answered)
            com.lumera.app.youtube.ui.CardAction.MoreOf -> { MusicListens.moreOf(video); model.toast("More of ${com.lumera.app.youtube.ui.nameCut(video.title)} from now on") }
            com.lumera.app.youtube.ui.CardAction.ForgetArtist -> { MusicListens.forget(video); model.toast("${com.lumera.app.youtube.ui.nameCut(video.title)} starts from nothing on this TV") }
            com.lumera.app.youtube.ui.CardAction.Bell -> model.toast(when (YtBells.toggle(video.channelId ?: video.id, video.title.ifBlank { video.channel })) {
                true -> "You\u2019ll be told when ${video.title.take(40)} goes live"
                false -> "No longer told when ${video.title.take(40)} goes live"
                null -> "${YtBells.MAX} channels have it already: take one off first"
            })
            com.lumera.app.youtube.ui.CardAction.Follow -> lifecycleScope.launch {
                // (a YouTube Music artist's card: the artist's own channel, read from its page, with
                // the page kept, so it shows in "Artists you follow" and Subscriptions reads that
                // channel, not the music page's id: function critic round 20)
                val artist = YtMusicApi.pageOf(video) == YtMusicParse.Type.Artist
                val kept = if (artist) YtFollows.byMusic(video.id) else null
                // (one ask at a time, said while the artist's channel is looked up: a second OK
                // toggled it back; function critic round 21)
                if (followBusy) return@launch
                followBusy = true
                if (artist && kept == null) model.toast("Following ${video.title.take(40)}…")
                // (an artist's page that didn't answer in time: said so, to be asked again, rather
                // than following the music page's own id, whose feed has no uploads; function
                // critic round 22)
                val id = try {
                    when {
                        kept != null -> kept.id
                        artist -> kotlinx.coroutines.withTimeoutOrNull(6_000) { runCatching { YtMusicApi.page(video.id) }.getOrNull() }
                            .let { page -> if (page == null) null else page.channelId ?: video.id }
                        else -> video.channelId ?: video.id
                    }
                } finally { followBusy = false }
                if (id == null) {
                    model.toast("YouTube Music didn\u2019t answer: press Follow again")
                    return@launch
                }
                // (the artist's channel already followed from its YouTube page: the music page is tied
                // to it, not the channel let go; function critic round 21)
                if (artist && kept == null && YtFollows.isFollowed(id)) {
                    YtFollows.attachMusic(id, video.id, video.thumb)
                    model.toast("Following on this TV: new videos show in Subscriptions")
                    return@launch
                }
                model.toast(when (YtFollows.toggle(id, video.title, video.thumb, music = if (artist) video.id else null)) {
                    true -> "Following on this TV: new videos show in Subscriptions"
                    false -> "No longer followed on this TV"
                    null -> YtFollows.refusal()
                })
            }
            // (the list the card was shown in: function critic round 21)
            com.lumera.app.youtube.ui.CardAction.OpenList -> com.lumera.app.youtube.ui.YtCardMenu.listKey?.let { key -> YtLocalLists.listName(key)?.let { name ->
                model.push(YtScreen.Grid(name, "ON THIS TV") { YtLocalLists.listRow(key) })
            } }
            com.lumera.app.youtube.ui.CardAction.LeaveList -> com.lumera.app.youtube.ui.YtCardMenu.listKey?.let { key -> YtLocalLists.listName(key)?.let { name ->
                YtLocalLists.set(key, video, false)
                model.toast("Taken out of “${name.take(40)}”")
            } }
            // (the menu asked once more on the row itself before this came)
            // (from a card of the list itself too, in the Library's row of them: function critic round 23)
            com.lumera.app.youtube.ui.CardAction.PlayList -> YtLocalLists.keyOfCard(video.id)?.let { key -> YtLocalLists.listRow(key)?.let { r ->
                val playable = r.items.filter { it.playable }
                if (playable.isNotEmpty()) openCard(playable.first(), r.copy(items = playable), playable.count { it.kind == YtVideo.Kind.Music } * 2 > playable.size)
            } }
            com.lumera.app.youtube.ui.CardAction.DropList -> (com.lumera.app.youtube.ui.YtCardMenu.listKey ?: YtLocalLists.keyOfCard(video.id))?.let { key -> YtLocalLists.listName(key)?.let { name ->
                YtLocalLists.dropList(key)
                model.toast("“${name.take(40)}” deleted from this TV")
            } }
            com.lumera.app.youtube.ui.CardAction.Forget -> if (NeonOs.active && video.id.startsWith(YtFrames.CARD)) {
                YtFrames.of(video.id)?.let { YtFrames.drop(it.key) }
                if (YtMine.leadsHome()?.id == video.id) { YtMine.letLead(null); model.chosenNow() }
                model.toast("That frame is let go")
            } else if (NeonOs.active && video.id == YtSession.CARD) {
                YtSession.forget()
                model.toast("That music is let go")
            } else {
                LocalResume.remove(video.id)
                model.forgotten(video.id)
                model.toast("Removed from History on this TV")
            }
            com.lumera.app.youtube.ui.CardAction.LetGo -> { model.letGo(video); model.toast("Out of Continue watching until you watch more of it") }
            com.lumera.app.youtube.ui.CardAction.Seen, com.lumera.app.youtube.ui.CardAction.SeenTo -> {
                val run = com.lumera.app.youtube.ui.YtCardMenu.episodes
                val at = run.indexOfFirst { it.id == video.id }
                val upTo = action == com.lumera.app.youtube.ui.CardAction.SeenTo && at >= 0
                // (one behind where the show is at is only ticked: the show doesn't go back to it)
                val behind = !upTo && at >= 0 && run.drop(at + 1).any { LocalResume.whenSeen(it.id) > 0L }
                if (!LocalResume.mark(if (upTo) run.take(at + 1) else listOf(video), here = !behind)) model.toast("History on this TV is paused, so nothing is marked")
                else {
                    if (!behind) YtSeries.finished(video, run.getOrNull(at + 1)?.takeIf { at >= 0 && !LocalResume.done(it.id) })
                    val said = YtSeries.label(video.title)
                    model.toast(if (upTo) "Watched up to ${said ?: "here"}" else "${said ?: "It"} is marked as watched")
                }
            }
            com.lumera.app.youtube.ui.CardAction.NotSeen -> {
                LocalResume.remove(video.id)
                YtSeries.back(video)
                // (the show stands at the one seen before it, when no other says when it was watched)
                val run = com.lumera.app.youtube.ui.YtCardMenu.episodes
                if (run.none { LocalResume.whenSeen(it.id) > 0L }) run.takeWhile { it.id != video.id }.lastOrNull { LocalResume.done(it.id) }?.let {
                    LocalResume.mark(listOf(it))
                    YtSeries.finished(it, video)
                }
                model.toast("Marked as not watched")
            }
            // (signed in, YouTube's own likes; signed out, this TV's)
            com.lumera.app.youtube.ui.CardAction.Like -> if (YtEngine.account.value != null) saidAtOnce("Liked") { YtPlayback.likeFromCard(video, true) } else {
                MusicListens.like(video, true)
                YtPlayback.likedChanged(video.id, true)
                model.toast("Liked on this TV")
            }
            com.lumera.app.youtube.ui.CardAction.Unlike -> if (YtEngine.account.value != null) saidAtOnce("Like removed") { YtPlayback.likeFromCard(video, false) } else {
                if (MusicListens.isLiked(video.id)) MusicListens.like(video, false)
                com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.LIKED, video, false)
                YtPlayback.likedChanged(video.id, false)
                model.toast("Taken out of Liked on this TV")
            }
            com.lumera.app.youtube.ui.CardAction.Party -> if (NeonOs.active || YtParty.info.value != null) model.partySheet.value = true else YtParty.start(this)
            // (Neon Tokyo OS: "Your mix" shuffled, its songs dealt in a fresh order: function critic round 41)
            com.lumera.app.youtube.ui.CardAction.PageShuffle -> if (NeonOs.active && video.id.startsWith(MusicDiary.CARD)) playEvening(video, shuffle = true) else if (NeonOs.active && video.id == MusicListens.MIX_ID) {
                // (shuffle on as the mode, so the deck says so and the radio after the mix plays mixed
                // too; a random first song and the rest in the mix's order for Shuffle off to go back
                // to: function critic round 42)
                val all = MusicListens.mixSongs()
                val first = all.randomOrNull()
                val songs = if (first == null) emptyList() else listOf(first) + all.filter { it.id != first.id }
                if (songs.isEmpty()) model.toast("Your mix needs a few songs played first") else {
                    android.util.Log.i("NeonYouTube", "your mix: ${songs.size} songs shuffled")
                    mini.value = false
                    miniGrowing.value = false
                    YtPlayback.shuffleNext()
                    YtPlayback.playMix(this, songs)
                    model.push(YtScreen.NowPlaying)
                }
            } else playPageFromCard(video, action)
            com.lumera.app.youtube.ui.CardAction.PagePlay, com.lumera.app.youtube.ui.CardAction.PageGoOn,
            com.lumera.app.youtube.ui.CardAction.PagePlayNext, com.lumera.app.youtube.ui.CardAction.PageAddToQueue,
            com.lumera.app.youtube.ui.CardAction.PageRadio -> playPageFromCard(video, action)
            com.lumera.app.youtube.ui.CardAction.ClearQueue -> {
                val gone = YtPlayback.clearQueue()
                model.toast(if (gone == 1) "1 song taken out of the queue" else "Queue cleared, $gone songs")
            }
            com.lumera.app.youtube.ui.CardAction.ListUp, com.lumera.app.youtube.ui.CardAction.ListDown -> com.lumera.app.youtube.ui.YtCardMenu.listKey?.let { key ->
                if (!YtLocalLists.move(key, video.id, if (action == com.lumera.app.youtube.ui.CardAction.ListUp) -1 else 1)) model.toast("It can't move further")
            }
            // (Neon Tokyo OS: the channel turned down here, its cards gone from the rows at once;
            // let back from any card of it: function critic round 39)
            com.lumera.app.youtube.ui.CardAction.NotChannel -> {
                val name = com.lumera.app.youtube.ui.channelName(video)
                if (YtLocalLists.turnDownChannel(video, true)) {
                    model.dropWhere { YtLocalLists.channelTurnedDown(it) }
                    YtPlayback.channelTurnedDown()
                    android.util.Log.i("NeonYouTube", "card menu: channel $name turned down")
                    // (the name cut as the menu cuts it, and the way back said plainly: looks critic round 42)
                    model.toast("Got it: ${com.lumera.app.youtube.ui.nameCut(name)} won't be recommended. Undo in Library")
                    // (signed in, YouTube is told too, so its own feeds leave the channel out on
                    // every screen of the account; function critic round 40)
                    if (YtEngine.account.value != null && video.raw?.feedbackToken2 != null) lifecycleScope.launch {
                        val told = YtEngine.notChannel(video)
                        android.util.Log.i("NeonYouTube", "card menu: YouTube ${if (told) "told" else "refused"} not to recommend $name")
                    }
                } else model.toast("Couldn\u2019t tell whose this is")
            }
            com.lumera.app.youtube.ui.CardAction.RestoreChannel -> {
                val name = if (video.kind == YtVideo.Kind.Channel) video.title else com.lumera.app.youtube.ui.channelName(video)
                YtLocalLists.turnDownChannel(video, false)
                model.channelLetBack()
                android.util.Log.i("NeonYouTube", "card menu: channel $name let back")
                // (signed in, YouTube's own word for the account is not taken back from here: said so;
                // function critic round 41)
                model.toast(if (YtEngine.account.value != null) "$name can be recommended again here. Your YouTube account keeps its own choice" else "$name can be recommended again")
            }
            com.lumera.app.youtube.ui.CardAction.Episodes -> YtShows.around(video)?.let { openShow(it) }
            com.lumera.app.youtube.ui.CardAction.Alike -> {
                android.util.Log.i("NeonYouTube", "more like ${video.id}")
                // (asked for once, and narrowed here by how long one has: critic, 26 Dec, round 3)
                var had: YtRow? = null
                // (less what has been turned down since it was read)
                suspend fun every(): YtRow? = (had ?: YtBecause.alike(video)?.also { had = it })?.let { HomeRows.recommended(it) }
                suspend fun alike(from: Long, to: Long): YtRow? {
                    val all = every() ?: return null
                    return all.copy(items = all.items.filter { v -> !v.isLive && v.durationMs in from until to })
                }
                val min = 60_000L
                model.push(YtScreen.Grid(YtBecause.name(video), "MORE LIKE THIS", kinds = listOf(
                    "All" to suspend { every() },
                    "Under 10 min" to suspend { alike(1L, 10 * min) },
                    "10\u201330 min" to suspend { alike(10 * min, 30 * min) },
                    "Over 30 min" to suspend { alike(30 * min, Long.MAX_VALUE) }
                )) { every() })
            }
            com.lumera.app.youtube.ui.CardAction.CardPlay -> playListCard(video, shuffle = false)
            com.lumera.app.youtube.ui.CardAction.CardShuffle -> playListCard(video, shuffle = true)
            com.lumera.app.youtube.ui.CardAction.Subscribe -> {
                val id = video.channelId ?: video.id
                val on = com.lumera.app.youtube.ui.YtCardMenu.follows != true
                val name = com.lumera.app.youtube.ui.nameCut(video.title)
                saidAtOnce(if (on) "Subscribed to $name" else "No longer subscribed to $name") { YtAtOnce.subscribe(id, on) }
            }
            com.lumera.app.youtube.ui.CardAction.RenameList -> { model.renamingMine = false; model.renaming.value = video }
            com.lumera.app.youtube.ui.CardAction.DropAccount -> com.lumera.app.youtube.YtLists.idOf(video)?.let { id -> dropAccountList(id, video.title, own = id in YtEngine.ownLists) }
            com.lumera.app.youtube.ui.CardAction.LeaveAccount -> com.lumera.app.youtube.ui.YtCardMenu.account?.let { row -> row.list?.let { list ->
                val lists = com.lumera.app.youtube.YtLists
                saidAtOnce(when (list) {
                    lists.HISTORY -> "Removed from your YouTube history"
                    lists.LIKES -> "No longer liked"
                    lists.LATER -> "Removed from Watch later"
                    else -> "Taken out of “${(YtEngine.ownLists[list] ?: row.title).take(40)}”"
                }) {
                    when (list) {
                        lists.HISTORY -> YtAtOnce.forgetWatched(video).also { if (it) { LocalResume.remove(video.id); model.forgotten(video.id) } }
                        lists.LIKES -> YtAtOnce.like(video, false)
                        else -> YtAtOnce.keepIn(list, video.id, false)
                    }
                }
            } }
            com.lumera.app.youtube.ui.CardAction.ClearAccount -> com.lumera.app.youtube.ui.YtCardMenu.account?.let { clearWatched(it) }
            // (done already, in [ownMove])
            com.lumera.app.youtube.ui.CardAction.CarryCard, com.lumera.app.youtube.ui.CardAction.NameRow, com.lumera.app.youtube.ui.CardAction.LargeRow,
            com.lumera.app.youtube.ui.CardAction.CarryRow, com.lumera.app.youtube.ui.CardAction.LeaveRowOut, com.lumera.app.youtube.ui.CardAction.BringRows,
            com.lumera.app.youtube.ui.CardAction.Door, com.lumera.app.youtube.ui.CardAction.Hang, com.lumera.app.youtube.ui.CardAction.ListCover, com.lumera.app.youtube.ui.CardAction.OwnName,
            com.lumera.app.youtube.ui.CardAction.OwnRow, com.lumera.app.youtube.ui.CardAction.LeadHome -> Unit
            // (a copy of it, for the TV's own photos: the wall behind Home, the screensaver's collages)
            com.lumera.app.youtube.ui.CardAction.ToPhotos -> YtFrames.of(video.id)?.let { f ->
                model.toast("It is among your photos")
                lifecycleScope.launch {
                    val added = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val copy = java.io.File(f.file).copyTo(java.io.File(cacheDir, "frame-${f.key}.jpg"), overwrite = true)
                            com.lumera.app.album.AlbumStore.add(applicationContext, copy, copy.name, f.key, from = f.video.title)
                        }.getOrNull()
                    }
                    when (added) {
                        is com.lumera.app.album.AlbumStore.Added.In -> Unit
                        is com.lumera.app.album.AlbumStore.Added.Twice -> model.toast("It was among your photos already")
                        com.lumera.app.album.AlbumStore.Added.Full -> model.toast("Your photos are full, so it stayed here")
                        else -> model.toast("It couldn\u2019t be put among your photos")
                    }
                }
            } ?: Unit
            com.lumera.app.youtube.ui.CardAction.FromFirst -> {
                model.toast("Finding the first one\u2026")
                pageAsk("first ${video.id}") { was ->
                    val first = YtSeries.findFirst(video)
                    if (!was.still() || !was.here()) return@pageAsk
                    if (first != null) openCard(first, null, false) else model.toast("The first one wasn\u2019t found on the channel")
                }
            }
            com.lumera.app.youtube.ui.CardAction.Restore -> {
                com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.NOT_WANTED, video, false)
                com.lumera.app.youtube.YtLocalLists.set(com.lumera.app.youtube.YtLocalLists.DISLIKED, video, false)
                if (video.id in MusicListens.disliked()) MusicListens.dislike(video, false)
                YtPlayback.dislikedChanged(video.id, false)
                model.undropCard(video.id)
                model.toast("Back in the rows on this TV")
            }
            com.lumera.app.youtube.ui.CardAction.SaveQueue -> if (video.id.startsWith(MusicDiary.CARD)) {
                lifecycleScope.launch {
                    val e = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MusicDiary.evening(video.id) }
                    if (e == null) model.toast("That evening is no longer on this TV") else keepAsPlaylist(e.songs, video.title.substringBefore(' ') + " music", "evening", on = e.from)
                }
            } else {
                val s = YtPlayback.state.value
                // (the songs queued, not the radio YouTube plays after them; with nothing queued by
                // hand, the list playing: function critic round 23)
                val songs = listOfNotNull(s.video) + (if (s.queued > 0) s.upNext.take(s.queued) else s.upNext)
                keepAsPlaylist(songs, "Queue", "queue")
            }
        }
    }

    /**
     * Said and shown at the press, YouTube asked behind it, and corrected only when it says no:
     * the word came after YouTube's answer, half a second to several seconds later (perceived
     * latency, 30 Dec). [ask] puts back what it showed itself.
     */
    private fun saidAtOnce(said: String, ask: suspend () -> Boolean) {
        model.toast(said)
        // (on the app's own scope: leaving YouTube meanwhile neither stops it nor loses the putting back)
        // (with this screen gone its toast is gone too: the next one says it; critic round 79)
        saveScope.launch { if (!ask()) "YouTube didn\u2019t take it, try again".let { if (isDestroyed) YtPlayback.say(it) else model.toast(it) } }
    }

    /**
     * Neon Tokyo OS: [songs] kept as a playlist called after [what] and the day: the account's own,
     * private, when signed in, else this TV's. [word] names them in the toasts.
     */
    private fun keepAsPlaylist(songs: List<YtVideo>, what: String, word: String, quiet: Boolean = false, on: Long = System.currentTimeMillis()): Boolean {
        val day = java.text.SimpleDateFormat("d MMM", java.util.Locale.ENGLISH).format(java.util.Date(on))
        // (signed in: a new private playlist of the account's, the first song in it as it is
        // made, the rest added one by one; function critic round 24)
        if (YtEngine.account.value != null) {
            if (saveQueueJob?.isActive == true) { model.toast("One playlist is still being saved"); return false }
            // (the time in its name, and the new one found as the list that wasn't there before:
            // two saves on one day found the first one's list; function critic round 25)
            val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(java.util.Date())
            val name = "$what, $day $time"
            val first = songs.firstOrNull() ?: return false
            // (on the app's own scope, not this screen's: leaving YouTube while 200 songs go in
            // one by one cut the list short; function critic round 27)
            saveQueueJob = saveScope.launch {
                model.toast("Saving the $word to your playlists\u2026")
                // (null when YouTube didn't say: then only the list of that very name is taken,
                // never one that only holds the first song, which may be an old list of the
                // listener's own; function critic round 26)
                val before = runCatching { YtEngine.playlistsOrNull(first.id) }.getOrNull()?.map { it.id }?.toSet()
                if (!YtEngine.newPlaylist(name, first.id)) { model.toast("YouTube didn\u2019t make the playlist, try again"); return@launch }
                var id: String? = null
                // (looked for a little longer: YouTube can take some seconds to list a new one)
                for (wait in longArrayOf(0L, 1_500L, 3_000L, 5_000L, 8_000L)) {
                    if (wait > 0) kotlinx.coroutines.delay(wait)
                    val now = runCatching { YtEngine.playlistsFor(first.id) }.getOrDefault(emptyList())
                    id = (now.firstOrNull { (before == null || it.id !in before) && it.title == name }
                        ?: if (before != null) now.firstOrNull { it.id !in before && it.has } else null)?.id
                    if (id != null) break
                }
                var kept = 1
                if (id != null) for (v in songs.drop(1).distinctBy { it.id }.filter { it.id != first.id }.take(199)) if (YtEngine.keepIn(id, v.id, true)) kept++
                android.util.Log.i("NeonYouTube", "save queue: \"$name\" ${if (id == null) "made, its id not found" else "with $kept of ${songs.size} songs"}")
                model.toast(if (id == null && songs.size > 1) "Saved \u201C$name\u201D with its first song only. Try again for the rest"
                    else "Saved as \u201C$name\u201D in your playlists: ${if (kept == 1) "1 song" else "$kept songs"}")
            }
            return true
        }
        val made = com.lumera.app.youtube.YtLocalLists.newListOf("$what, $day", songs)
        val kept = made?.let { com.lumera.app.youtube.YtLocalLists.items(it.first).size } ?: 0
        // ([quiet]: where it was asked says so itself)
        if (made == null || !quiet) model.toast(when {
            made != null -> "Saved as \u201C${made.second}\u201D on this TV: ${if (kept == 1) "1 song" else "$kept songs"}"
            com.lumera.app.youtube.YtLocalLists.lists().size >= com.lumera.app.youtube.YtLocalLists.MAX_LISTS -> "This TV keeps ${com.lumera.app.youtube.YtLocalLists.MAX_LISTS} playlists: delete one first"
            else -> "Not saved, try again"
        })
        return made != null
    }

    /** Neon Tokyo OS, signed in: the playlist [id], called [title], deleted or let out of the library (asked twice where it was picked). */
    private fun dropAccountList(id: String, title: String, own: Boolean) {
        saidAtOnce(if (own) "“${title.take(40)}” deleted" else "“${title.take(40)}” is out of your library") {
            YtAtOnce.dropList(id, own).also { ok ->
                android.util.Log.i("NeonYouTube", "playlist ${if (own) "deleted" else "let out of the library"}: ${if (ok) "taken" else "refused"}")
            }
        }
    }

    /**
     * Neon Tokyo OS, signed in: what has been seen to its end taken out of the account's Watch later,
     * the pages of it past the ones on screen too. One by one, as YouTube takes them, on the app's own
     * scope: leaving YouTube doesn't stop it halfway.
     */
    private fun clearWatched(row: YtRow) {
        if (clearJob?.isActive == true) { model.toast("The watched ones are being taken out"); return }
        val whose = YtEngine.account.value?.key ?: return
        clearJob = saveScope.launch {
            val gone = LinkedHashMap<String, YtVideo>()
            // (those in sight are out at the press; one YouTube keeps comes back by [YtAtOnce])
            com.lumera.app.youtube.YtLists.watched(row).forEach { YtEngine.changes.tryEmit(com.lumera.app.youtube.YtChange.Listed(com.lumera.app.youtube.YtLists.LATER, it.id, false)) }
            var page: YtRow? = row
            var pages = 0
            while (page != null) {
                com.lumera.app.youtube.YtLists.watched(page).forEach { gone[it.id] = it }
                val now: YtRow = page
                page = if (now.canGrow && pages++ < 10) runCatching { YtEngine.more(now) }.getOrNull() else null
            }
            if (gone.isEmpty()) return@launch
            if (gone.size > 3) model.toast("Taking ${gone.size} watched videos out\u2026")
            var out = 0
            var refused = 0
            for (v in gone.values) {
                // (another account, or a guest, since: what is left is not theirs to have changed)
                if (YtEngine.account.value?.key != whose || YtGuest.has()) return@launch
                if (com.lumera.app.youtube.YtAtOnce.keepIn(com.lumera.app.youtube.YtLists.LATER, v.id, false)) out++ else if (++refused >= 3) break
            }
            android.util.Log.i("NeonYouTube", "watch later: $out of ${gone.size} watched taken out in ${pages + 1} pages")
            model.toast(if (out == 0) "YouTube didn\u2019t take it, try again" else "${if (out == 1) "1 watched video" else "$out watched videos"} out of Watch later${if (refused > 0) ". YouTube kept the rest" else ""}")
        }
    }

    /** Neon Tokyo OS: a TV playlist asked to be deleted, and when: a second ask within 5 s deletes it. */
    private var followBusy = false


    /** Neon Tokyo OS: one card menu's ask for a page's songs at a time (a second OK while it loads does nothing). */
    private var pageJob: kotlinx.coroutines.Job? = null
    private var pageFor: String? = null
    private var asked: Asked? = null

    /** What played and which page was open as a card's songs were asked for. */
    private inner class Asked {
        private val picks = YtPlayback.picks
        private val page = model.stack.value.lastOrNull()
        /** Nothing else was picked since. */
        fun still() = YtPlayback.picks == picks
        /** The page it was asked on is still the one open. */
        fun here() = model.stack.value.lastOrNull() === page
    }

    /**
     * Neon Tokyo OS: [what]'s songs asked for, one ask at a time: the same card once more does
     * nothing, another one's takes its place. An answer can take 8-12 s on a slow line, and one that
     * came after another song was picked replaced it (the speed critic, round 21).
     */
    private fun pageAsk(what: String, block: suspend kotlinx.coroutines.CoroutineScope.(Asked) -> Unit) {
        // (unless something else was picked since: then the first ask is a late one, which plays
        // nothing, and this press is the one meant; the speed critic, round 22)
        if (pageJob?.isActive == true && pageFor == what && asked?.still() == true) return
        pageJob?.cancel()
        pageFor = what
        val was = Asked()
        asked = was
        pageJob = lifecycleScope.launch { block(was) }
    }

    /** What is on its way into the queue: each waits for the one before, none takes another's place. */
    private var queueJob: kotlinx.coroutines.Job? = null
    private val queuing = HashSet<String>()

    /**
     * Neon Tokyo OS: [what]'s songs into the queue, after what was asked in before it. Two albums
     * added one after the other shared [pageAsk]'s one place: the second ask ended the first, and
     * only the last album was in the queue (the speed critic, round 23).
     */
    private fun queueAsk(what: String, block: suspend kotlinx.coroutines.CoroutineScope.(Asked) -> Unit): kotlinx.coroutines.Job? {
        if (!queuing.add(what)) return null
        val before = queueJob
        val was = Asked()
        return lifecycleScope.launch { before?.join(); block(was) }.also { job ->
            queueJob = job
            job.invokeOnCompletion { runOnUiThread { queuing.remove(what) } }
        }
    }

    /**
     * Neon Tokyo OS: a YouTube Music album's, playlist's or artist's songs played, mixed, queued or
     * made a radio from its card's menu, as its page's own buttons would, without opening the page.
     */
    private fun playPageFromCard(video: YtVideo, action: com.lumera.app.youtube.ui.CardAction) {
        // (what was pressed says it is on its way: [YtTopResult])
        com.lumera.app.youtube.ui.YtCardMenu.working.value = video.id
        val plays = action != com.lumera.app.youtube.ui.CardAction.PagePlayNext && action != com.lumera.app.youtube.ui.CardAction.PageAddToQueue
        val work: suspend kotlinx.coroutines.CoroutineScope.(Asked) -> Unit = pageAsk@{ was ->
            // (its page as it was read ahead, when it was rested on)
            val page = (YtPagesKept.musicPage(video.id)?.takeIf { YtPagesKept.fresh(it, back = false, list = video.id.startsWith("VL")) }?.page as? YtMusicApi.MusicPage)
                ?: runCatching { YtPagesKept.read(video.id) }.getOrNull()
            ensureActive()
            val songs = page?.songs.orEmpty().filter { it.playable && it.id.isNotEmpty() }.distinctBy { it.id }
            if (page == null || songs.isEmpty()) {
                android.util.Log.w("NeonYouTube", "card menu: $action ${video.id}: YouTube Music sent no songs")
                model.toast("YouTube Music didn't send its songs, try again")
                return@pageAsk
            }
            // (what only joins the queue does so whatever plays by now)
            if (plays && !was.still()) {
                android.util.Log.i("NeonYouTube", "card menu: $action ${video.id} came after another pick, left")
                return@pageAsk
            }
            android.util.Log.i("NeonYouTube", "card menu: $action ${video.id}, ${songs.size} songs from its page")
            val videoList = MusicListens.isVideoList(video.id)
            // (played whole from its card: kept for Listen again, as from its page; never a YouTube
            // video playlist, which is no music: function critic round 19)
            if (!videoList && (action == com.lumera.app.youtube.ui.CardAction.PagePlay || action == com.lumera.app.youtube.ui.CardAction.PageShuffle || action == com.lumera.app.youtube.ui.CardAction.PageGoOn)) MusicListens.addPage(page)
            // (a YouTube video playlist kept on this TV plays as videos: function critic round 18)
            if (videoList) {
                val list = video.id.removePrefix("VL")
                val vids = songs.mapIndexed { i, v -> v.copy(kind = YtVideo.Kind.Video, playlistId = list, playlistIndex = i) }
                when (action) {
                    com.lumera.app.youtube.ui.CardAction.PagePlay, com.lumera.app.youtube.ui.CardAction.PageShuffle ->
                        playVideos(vids, action == com.lumera.app.youtube.ui.CardAction.PageShuffle, uploadsAfter = false)
                    // (queued as videos too, never as songs: function critic round 19)
                    com.lumera.app.youtube.ui.CardAction.PagePlayNext, com.lumera.app.youtube.ui.CardAction.PageAddToQueue -> {
                        val some = vids.take(WHOLE_PAGE)
                        val s = YtPlayback.state.value
                        val idle = s.video == null || (YtPlayback.playerOrNull?.playbackState == androidx.media3.common.Player.STATE_ENDED && s.upNext.isEmpty())
                        val next = action == com.lumera.app.youtube.ui.CardAction.PagePlayNext && !idle
                        // (with nothing playing, they play in the player, as videos, the rest after:
                        // function critic round 20 found the first start sound-only)
                        if (idle) playVideos(some, false, uploadsAfter = false)
                        else (if (next) some.asReversed() else some).forEach { YtPlayback.enqueue(this@YouTubeActivity, it, next = next) }
                        model.toast(if (idle) "Playing ${page.title.ifBlank { video.title }}" else if (next) "${some.size} videos play next" else "${some.size} videos added to the queue")
                    }
                    else -> model.toast("Radio works from songs, albums and artists")
                }
                return@pageAsk
            }
            when (action) {
                com.lumera.app.youtube.ui.CardAction.PagePlay -> {
                    playAll(songs, false, show = was.here())
                    if (page.type == YtMusicParse.Type.Artist) YtPlayback.goOnWith(songs) { YtMusicApi.allSongs(page) }
                }
                // (what plays already is gone to, in the middle of its song; else on from the song it was left at)
                com.lumera.app.youtube.ui.CardAction.PageGoOn -> if (YtPlayback.plays(songs)) {
                    if (!YtPlayback.isPlaying()) YtPlayback.resume("card")
                    if (was.here()) model.push(YtScreen.NowPlaying)
                } else {
                    val at = YtMarks.of(video.id)?.let { m -> songs.indexOfFirst { it.id == m.song } } ?: -1
                    playAll(songs.drop(at.coerceAtLeast(0)), false, show = was.here())
                }
                com.lumera.app.youtube.ui.CardAction.PageShuffle -> {
                    // (an artist's Shuffle is all their songs, as the page's own is: one of the first at
                    // the press, the rest mixed in behind it; critic round 73)
                    if (page.type == YtMusicParse.Type.Artist || page.comes || page.cut) {
                        playAll(songs, true, show = was.here())
                        YtPlayback.goOnWith(songs) { YtMusicApi.allSongs(page).shuffled() }
                    } else {
                        val all = YtMusicApi.allSongs(page).ifEmpty { songs }
                        ensureActive()
                        if (was.still()) playAll(all, true, show = was.here())
                    }
                }
                com.lumera.app.youtube.ui.CardAction.PagePlayNext -> {
                    val some = songs.take(WHOLE_PAGE)
                    // (with nothing playing the first song would start as the last one put "next":
                    // they go in in order, the first starting; function critic round 8)
                    val s = YtPlayback.state.value
                    val idle = s.video == null || (YtPlayback.playerOrNull?.playbackState == androidx.media3.common.Player.STATE_ENDED && s.upNext.isEmpty())
                    if (idle) some.forEach { YtPlayback.enqueue(this@YouTubeActivity, it, next = false) }
                    else some.asReversed().forEach { YtPlayback.enqueue(this@YouTubeActivity, it, next = true) }
                    // (with nothing playing they start: said so; function critic round 10)
                    model.toast(if (idle) "Playing ${page.title.ifBlank { video.title }}" else "${some.size} songs play next")
                }
                com.lumera.app.youtube.ui.CardAction.PageAddToQueue -> {
                    val some = songs.take(WHOLE_PAGE)
                    val s = YtPlayback.state.value
                    val idle = s.video == null || (YtPlayback.playerOrNull?.playbackState == androidx.media3.common.Player.STATE_ENDED && s.upNext.isEmpty())
                    some.forEach { YtPlayback.enqueue(this@YouTubeActivity, it, next = false) }
                    model.toast(if (idle) "Playing ${page.title.ifBlank { video.title }}" else "${some.size} songs added to the queue")
                }
                else -> {
                    // (a song of it at the press, its radio behind it, as on its page; critic round 73)
                    val nope = MusicListens.disliked()
                    songs.take(5).filter { it.id !in nope }.randomOrNull()?.takeIf { was.still() }?.let { seed ->
                        mini.value = false
                        miniGrowing.value = false
                        YtPlayback.startRadio(this@YouTubeActivity, seed)
                        page.radioId?.let { YtPlayback.radioBehind(seed, it, "Radio from ${page.title.ifBlank { video.title }}") }
                        if (was.here()) model.push(YtScreen.NowPlaying)
                        model.toast("Radio from ${page.title.ifBlank { video.title }.take(40)}")
                        return@pageAsk
                    }
                    val playing = YtPlayback.state.value.video?.id
                    val radio = page.radioId?.let { id -> runCatching { YtMusicApi.watchList(id) }.getOrNull() }.orEmpty()
                    ensureActive()
                    // (something picked while it was on its way: that is what plays)
                    if (!was.still() || (NeonOs.active && YtPlayback.state.value.video?.id != playing)) return@pageAsk
                    mini.value = false
                    miniGrowing.value = false
                    if (radio.size >= 3) YtPlayback.playRadioList(this@YouTubeActivity, radio, by = "Radio from ${page.title.ifBlank { video.title }}") else YtPlayback.startRadio(this@YouTubeActivity, songs.first())
                    if (was.here()) model.push(YtScreen.NowPlaying)
                    model.toast("Radio from ${page.title.ifBlank { video.title }.take(40)}")
                }
            }
        }
        val job = if (plays) { pageAsk("$action ${video.id}", work); pageJob } else queueAsk("$action ${video.id}", work)
        job?.invokeOnCompletion { com.lumera.app.youtube.ui.YtCardMenu.working.compareAndSet(video.id, null) }
    }

    /**
     * The focus back to the card it was on. Neon Tokyo OS: back on a tab, to the tab's own card: the page
     * that closed had told of its cards too, and one of those took the focus while the page faded and let
     * it go as it went, and the menu at the left stood with it (run 1012, a video taken out of a playlist).
     */
    private fun focusBack() {
        lifecycleScope.launch {
            // (as soon as what closed lets it: nothing was lit for a sixth of a second after every menu; critic round 78)
            if (NeonOs.active) {
                delay(16)
                val now = if (model.stack.value.isEmpty()) model.tabFocus ?: model.lastFocus else model.lastFocus
                val took = now != null && runCatching { now.requestFocus() }.isSuccess
                delay(60)
                if (took && (model.held || model.stack.value.isNotEmpty())) return@launch
            } else delay(60)
            val to = if (NeonOs.active && model.stack.value.isEmpty()) model.tabFocus ?: model.lastFocus else model.lastFocus
            if (runCatching { to?.requestFocus() }.isSuccess && (to != null || !NeonOs.active)) return@launch
            // (gone with its row or its page: the card that came into its place takes it by itself, and only
            // then the page's first; both were asked in turn and the page jumped up and back; critic round 76)
            if (NeonOs.active) repeat(4) { delay(60); if (model.held) return@launch }
            model.focusLost.tryEmit(Unit)
        }
    }

    private fun closeAddSheet() {
        model.pendingAdd.value = null
        focusBack()
    }

    /** What is said of [video] put last: its place, which among guests who take turns isn't the last one. */
    private fun queuedAs(video: YtVideo): String = "Added to queue  \u00B7  #${YtPlayback.placeOf(video.id).takeIf { NeonOs.active && it > 0 } ?: YtPlayback.state.value.queued}"

    private fun choose(choice: QueueChoice) {
        val (video, row) = model.pendingAdd.value ?: return
        when (choice) {
            QueueChoice.Last -> {
                YtPlayback.enqueue(this, video, next = false)
                model.toast(osEn("Tillagd i kön  ·  nr ${YtPlayback.state.value.queued}", queuedAs(video)))
            }
            QueueChoice.Next -> {
                YtPlayback.enqueue(this, video, next = true)
                model.toast(osEn("Spelas härnäst", "Plays next"))
            }
            QueueChoice.Now -> {
                model.pendingAdd.value = null
                playNow(video, row, pendingAsMusic)
                return
            }
        }
        closeAddSheet()
    }

    /** Neon Tokyo OS: a show's page, one page a show however it was come to. */
    private fun openShow(show: YtShows.Show) {
        android.util.Log.i("NeonYouTube", "show: page of \"${show.name.take(40)}\", ${show.known.size} known, on ${show.on?.id}")
        model.popTo { (it as? YtScreen.Show)?.show?.id == show.id }
        model.push(YtScreen.Show(show))
    }

    /** ... and of what is playing, from the player's More. */
    private fun showOfPlaying() {
        val s = YtPlayback.state.value
        val v = s.video ?: return
        YtShows.around(v.copy(channel = v.channel.ifBlank { s.channel }, channelId = v.channelId ?: s.channelId), v.title.takeIf { YtShows.hasPage(it) } ?: s.title)
            ?.let { openShow(it) } ?: YtPlayback.say("No other episodes were found")
    }

    /** [plain]: OK on a card, which Account's "Picking while something plays" is about; a menu's Play or a button's always plays. */
    private fun openCard(video: YtVideo, row: YtRow?, music: Boolean, plain: Boolean = false) {
        // (with no network a card that stands back opened a player that could only fail; critic round 79)
        if (NeonOs.active && plain && video.playable && video.id.length == 11 && YtPlayback.offline.value && !YtPlayback.onlineNow() && !YtAhead.ready(video.id) && YtPlayback.state.value.video?.id != video.id) {
            model.toast("No network, and this one isn\u2019t on this TV")
            return
        }
        // Neon Tokyo OS: a frame kept out of a video: that video, at that very second ([YtFrames])
        if (NeonOs.active && video.id.startsWith(YtFrames.CARD)) {
            val f = YtFrames.of(video.id) ?: return
            val s = YtPlayback.state.value
            if (s.video?.id == f.video.id && s.problem == null && !s.music) { openCard(f.video, null, false, plain); YtPlayback.player(this).seekTo(f.atMs) }
            else { YtPlayback.startAt(f.video.id, f.atMs); openCard(f.video, null, false, plain) }
            return
        }
        // (its page begins with the picture and the words the card has: [YtPagesKept])
        if (NeonOs.active && !video.playable) YtPagesKept.saw(video)
        // (which of Home's shelves, or Explore's subjects, one watches from: [YtShelves])
        if (NeonOs.active && !music && video.playable) YtShelves.opened((model.stack.value.lastOrNull() as? YtScreen.SubjectPage)?.name ?: row?.title, video.id)
        if (NeonOs.active && video.id == MusicListens.MIX_SHUFFLED) { cardAction(YtVideo.bare(MusicListens.MIX_ID), com.lumera.app.youtube.ui.CardAction.PageShuffle); return }
        // Neon Tokyo OS: "Your mix" plays the Quick picks through, the radio going on after them
        if (NeonOs.active && video.id == MusicListens.MIX_ID) {
            val songs = MusicListens.mixSongs()
            if (songs.isEmpty()) { model.toast("Your mix needs a few songs played first"); return }
            android.util.Log.i("NeonYouTube", "your mix: ${songs.size} songs from Quick picks, the radio goes on after them")
            // (in its own order, as an album's Play: Shuffle your mix left shuffle on for the next
            // Play; function critic round 43)
            YtPlayback.shuffleOff()
            // (as a radio, never as "Your queue": Clear queue wiped the mix, shuffle stayed off over it
            // and a party's guests waited behind twenty songs; function critic round 40)
            mini.value = false
            miniGrowing.value = false
            YtPlayback.playMix(this, songs)
            model.push(YtScreen.NowPlaying)
            return
        }
        // Neon Tokyo OS: an evening with music here, played once more in its order ([MusicDiary])
        if (NeonOs.active && video.id.startsWith(MusicDiary.CARD)) { playEvening(video, shuffle = false); return }
        // (an artist who rests, whose page isn't known: only let back, from its menu)
        if (NeonOs.active && video.id.startsWith(MusicListens.REST_CARD) && video.channelId == null) { model.toast("Hold OK to play ${video.title} as before"); return }
        // Neon Tokyo OS: with no network, the songs whole on this TV, in order or mixed ([YtAhead])
        if (NeonOs.active && (video.id == YtAhead.CARD || video.id == YtAhead.CARD_SHUFFLED)) {
            lifecycleScope.launch {
                val songs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { YtAhead.songs(applicationContext) }
                if (songs.isEmpty()) model.toast("No network, and no songs on this TV to play without it") else playAll(songs, shuffle = video.id == YtAhead.CARD_SHUFFLED)
            }
            return
        }
        // Neon Tokyo OS: an artist played most here, from the Library: their page, found by name when
        // no song of theirs said where it is
        if (NeonOs.active && video.id.startsWith(MusicListens.ARTIST_CARD)) {
            if (video.channelId != null) model.push(YtScreen.MusicPage(video.channelId, video.title))
            else cardAction(YtVideo.bare("").copy(channel = video.title, kind = YtVideo.Kind.Music), com.lumera.app.youtube.ui.CardAction.MoreFrom)
            return
        }
        // Neon Tokyo OS: a show followed here opens its page of episodes ([YtShows])
        if (NeonOs.active && video.id.startsWith(YtShows.CARD)) {
            (YtShows.now().firstOrNull { it.id == video.id } ?: YtShows.offered[video.id])?.let { openShow(it) } ?: model.toast("That show is no longer in this TV\u2019s history")
            return
        }
        // Neon Tokyo OS: a channel's new videos in one card ([YtWhen.fold])
        if (NeonOs.active && video.id.startsWith(YtWhen.FOLD)) { model.openFold(video); return }
        // Neon Tokyo OS: an evening dealt from Home, one video after another ([HomeLead])
        if (NeonOs.active && video.id == HomeLead.SOMETHING) {
            // (three of it to choose from first: critic, 26 Dec, round 2)
            if (model.deal(anew = true)) { model.push(YtScreen.Hand); return }
            val run = model.something()
            if (run.isEmpty()) model.toast("Nothing new to play just now") else playEvening(run)
            return
        }
        // Neon Tokyo OS: and gone on with, from where it was left ([YtEvening])
        if (NeonOs.active && video.id == YtEvening.CARD) {
            val left = YtEvening.left()
            if (left == null) { model.toast("That evening is over. Play something deals a new one"); return }
            // (without those further on already seen to their end)
            val rest = left.run.drop(left.at).filterIndexed { i, v -> i == 0 || !LocalResume.done(v.id) }
            playVideos(rest, shuffle = false, uploadsAfter = false, kept = keptQueue(rest.first(), asMusic = false))
            YtPlayback.evening(left.run.map { it.id })
            YtPlayback.say("Your evening: ${left.at + 1} of ${left.run.size}")
            return
        }
        // Neon Tokyo OS: the way back to the music as it was left, its queue and its place with it
        if (NeonOs.active && video.id == YtSession.CARD) {
            mini.value = false
            miniGrowing.value = false
            if (YtPlayback.goOn(this)) model.push(YtScreen.NowPlaying) else model.toast("That music is no longer on this TV")
            return
        }
        // Neon Tokyo OS: an artist's mix from "Mixed for you": one of their songs heard here and its
        // radio after it (function critic round 42)
        if (NeonOs.active && video.id.startsWith(MusicListens.ARTIST_MIX)) {
            val seed = MusicListens.artistMixSeed(video.id)
            if (seed == null) { model.toast("This mix's song is no longer on this TV"); return }
            mini.value = false
            miniGrowing.value = false
            // (the artist's own mix, as YouTube Music's artist page plays it from Radio, its songs
            // and artists like them; one song's radio only when the page has none: function critic
            // round 43 found each mix one song's radio, overlapping Start radio)
            // (their song at once, the mix laid behind it as it comes)
            val artistId = seed.channelId?.takeIf { it.startsWith("UC") }
            val start = seed.copy(kind = YtVideo.Kind.Music)
            android.util.Log.i("NeonYouTube", "mixed for you: ${video.title} from ${seed.id}")
            YtPlayback.startRadio(this, start)
            if (artistId != null) pageAsk("mix ${video.id}") { _ ->
                val radio = kotlinx.coroutines.withTimeoutOrNull(12_000) { runCatching { YtMusicApi.page(artistId)?.radioId?.let { r -> YtMusicApi.watchList(r) } }.getOrNull() }.orEmpty()
                ensureActive()
                YtPlayback.dealBehind(start, radio, by = video.title)
            }
            model.push(YtScreen.NowPlaying)
            return
        }
        // Neon Tokyo OS: a card of this TV's own playlist opens its page (function critic round 23)
        YtLocalLists.keyOfCard(video.id)?.let { key ->
            YtLocalLists.listName(key)?.let { name -> model.push(YtScreen.Grid(name, "ON THIS TV") { YtLocalLists.listRow(key) }) }
            return
        }
        // Neon Tokyo OS: an album, playlist or artist from YouTube Music opens its own page
        if (NeonOs.active && YtMusicApi.pageOf(video) != null) {
            com.lumera.app.youtube.ui.YtDoor.open(video.id, song = false)
            model.push(YtScreen.MusicPage(video.id, video.title))
            return
        }
        // (a list kept with no card of YouTube's to open it by, as the music page of its id; never
        // sent to YouTube's grid with nothing to ask by: function critic round 17)
        // (a YouTube video playlist kept on this TV opens as YouTube's page of videos and plays with
        // its picture, not as a sound-only music page: function critic round 18)
        if (NeonOs.active && video.raw == null && video.kind == YtVideo.Kind.Playlist && MusicListens.isVideoList(video.id)) {
            val list = video.id.removePrefix("VL")
            model.push(YtScreen.Grid(video.title, "PLAYLIST") {
                YtMusicApi.page(video.id)?.let { p ->
                    YtRow(p.title.ifBlank { video.title }, p.songs.mapIndexed { i, v -> v.copy(kind = YtVideo.Kind.Video, playlistId = list, playlistIndex = i) }, null, 0)
                }
            })
            return
        }
        if (NeonOs.active && video.raw == null && video.kind == YtVideo.Kind.Playlist && (video.id.startsWith("VL") || video.id.startsWith("MPRE"))) {
            model.push(YtScreen.MusicPage(video.id, video.title))
            return
        }
        when (video.kind) {
            // (Neon Tokyo OS: a channel turned down by its name alone has no page to open: its name
            // searched instead; function critic round 41 found a broken page)
            YtVideo.Kind.Channel -> if (NeonOs.active && video.channelId == null && video.id.startsWith("name:")) {
                model.searchQuery.value = video.title
                model.openSearch(music = false)
                model.search(video.title)
            } else if (NeonOs.active && (video.channelId ?: video.id).isBlank()) openByKey(video)
            else {
                if (NeonOs.active && com.lumera.app.youtube.YtChannelNews.hasNews(video)) {
                    com.lumera.app.youtube.YtChannelNews.opened[video.key] = true
                    // (its new videos seen, as YouTube counts it, by the card's own page: the channel's isn't it)
                    if (video.raw?.reloadPageKey != null) lifecycleScope.launch { runCatching { YtEngine.open(video) } }
                }
                model.push(YtScreen.Channel(video.channelId ?: video.id, video.title, video.thumb))
            }
            YtVideo.Kind.Playlist -> {
                val list = if (NeonOs.active) com.lumera.app.youtube.YtLists.idOf(video) else null
                model.push(YtScreen.Grid(video.title, osEn("SPELLISTA", "PLAYLIST"), keep = (list ?: video.playlistId ?: video.id).takeIf { NeonOs.active && it.isNotBlank() }) { if (NeonOs.active) YtPagesKept.readList(video) else YtEngine.open(video) })
            }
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
                if (mini.value && !s.music && s.video?.id == video.id && s.problem == null) { growMini(); return }
                if (s.music && s.video?.id == video.id && s.problem == null) {
                    if (asMusic) { if (model.stack.value.lastOrNull() != YtScreen.NowPlaying) model.push(YtScreen.NowPlaying) }
                    else watch()
                    return
                }
                // (any song or video you could listen to: most search hits are plain videos)
                // ...and so does a new video while one plays in the corner: Spela nu or Spela härnäst
                val cornerPlays = mini.value && !s.music && s.video != null
                if ((s.music || cornerPlays) && s.video != null && s.video.id != video.id && !video.isLive && !(NeonOs.active && video.isShorts && !asMusic) && model.stack.value.lastOrNull() != YtScreen.NowPlaying) {
                    placePick(video, row, asMusic, plain)
                    return
                }
                playNow(video, row, asMusic)
            }
        }
    }

    /**
     * Neon Tokyo OS: a followed channel's card with no id of its own, only YouTube's key to its
     * videos: its page once those videos say whose they are, else the videos themselves.
     */
    private fun openByKey(card: YtVideo) {
        val at = arrayOfNulls<YtScreen>(1)
        val page = YtScreen.Grid(card.title, "CHANNEL") {
            val row = YtEngine.open(card)
            com.lumera.app.youtube.YtChannelNews.opened[card.key] = true
            val id = row?.items.orEmpty().mapNotNull { v -> v.channelId?.takeIf { it.startsWith("UC") } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val here = at[0]
            if (id == null || here == null) row
            else {
                android.util.Log.i("NeonYouTube", "channel card without an id: its videos say $id")
                model.swap(here, YtScreen.Channel(id, card.title, card.thumb))
                // (this page leaves as it is, its rows never shown for the blink between)
                kotlinx.coroutines.delay(2_000)
                row
            }
        }
        at[0] = page
        model.push(page)
    }

    /**
     * Neon Tokyo OS: a playlist's page or card played from its first or mixed, the rest of a long one
     * read on behind it ([YtPlayback.readOn]): only the part on screen was mixed and played (critic of
     * the signed-in evening, 25 Dec).
     */
    private fun playList(row: YtRow, shuffle: Boolean) {
        val playable = row.items.filter { it.playable }
        if (playable.isEmpty()) return
        val music = playable.count { it.kind == YtVideo.Kind.Music } * 2 > playable.size
        if (music) playAll(playable, shuffle) else playVideos(playable, shuffle, uploadsAfter = false, kept = keptQueue(playable.first(), false))
        YtPlayback.readOn(row, shuffle)
    }

    /** ... from its card's menu, its page never opened. */
    private fun playListCard(card: YtVideo, shuffle: Boolean) {
        pageAsk("list ${card.id} $shuffle") { was ->
            // (as it was read ahead while its card was rested on; else said at the press, not after it; critic round 72)
            val ready = YtPagesKept.listKey(card)?.let { YtPagesKept.list(it) }?.takeIf { YtPagesKept.fresh(it, back = false, list = false) }?.page as? YtRow
            if (ready == null) model.toast("Starting \u201C${card.title.take(40)}\u201D")
            val row = ready ?: runCatching { YtPagesKept.readList(card) }.getOrNull()
            ensureActive()
            // (something else picked while the list was on its way: that is what plays. The next in
            // the queue coming on by itself is no pick)
            if (!was.still()) return@pageAsk
            if (row == null || row.items.none { it.playable }) model.toast(if (row == null) "YouTube didn\u2019t send the playlist, try again" else "Nothing in it can be played")
            else playList(row, shuffle)
        }
    }

    /**
     * [video] picked while something else plays: asked where it goes.
     * (Neon Tokyo OS: unless Account's "Picking while something plays" says so already. With a party
     * on it is always asked, a guest's song is never cut off by itself, and so it is over something
     * paused, where a card that only joined a queue would look like nothing happened.)
     */
    private fun placePick(video: YtVideo, row: YtRow?, asMusic: Boolean, plain: Boolean) {
        val set = if (NeonOs.active && YtParty.info.value == null && YtPlayback.isPlaying()) YtSettings.get(this).onPick else "ask"
        val does = if (set != "ask" && !plain) "now" else set
        if (does != "ask") android.util.Log.i("NeonYouTube", "pick: $does, as set")
        when (does) {
            "now" -> playNow(video, row, asMusic)
            "next" -> { YtPlayback.enqueue(this, video, next = true); model.toast("Plays next  \u00B7  hold OK to play it now") }
            "last" -> { YtPlayback.enqueue(this, video, next = false); model.toast(queuedAs(video)) }
            else -> { pendingAsMusic = asMusic; model.pendingAdd.value = video to row }
        }
    }

    /** Neon Tokyo OS: an album's or artist's Play and Shuffle: its songs, from the first, in place of what played. */
    /** Neon Tokyo OS: the songs of an evening here ([MusicDiary]), in the order they were heard or mixed. */
    private fun playEvening(card: YtVideo, shuffle: Boolean) {
        lifecycleScope.launch {
            val songs = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MusicDiary.evening(card.id) }?.songs.orEmpty()
            android.util.Log.i("NeonYouTube", "evening with music: ${songs.size} songs once more${if (shuffle) ", mixed" else ""}")
            if (songs.isEmpty()) model.toast("That evening is no longer on this TV") else playAll(songs, shuffle)
        }
    }

    private fun playAll(songs: List<YtVideo>, shuffle: Boolean, show: Boolean = true) {
        // Neon Tokyo OS: a random song first and the rest handed over in their own order, for the
        // player to mix: it keeps that order, so Shuffle off puts the album back as it is (critic
        // round 5: mixed here, the mixed order was what Shuffle off went back to)
        val os = NeonOs.active
        // (never starting on a song disliked here: the player leaves the rest of them out, but the
        // first was played as picked; function critic round 18)
        val nope = if (os) MusicListens.disliked() else emptySet()
        val pool = songs.filter { it.id !in nope }.ifEmpty { songs }
        val first = (if (shuffle && os) YtDrawn.take(pool) ?: pool.randomOrNull() else if (shuffle) pool.shuffled().firstOrNull() else pool.firstOrNull()) ?: return
        // (the rest handed over from the song after it round to the one before it: Shuffle off then
        // goes on from the playing song's own place in the album, not from its first track; function
        // critic round 6)
        val at = songs.indexOf(first)
        val list = if (shuffle && !os) listOf(first) + songs.filterNot { it === first }.shuffled() else if (shuffle) listOf(first) + songs.drop(at + 1) + songs.take(at)
            // (in order from the first song not disliked: with track 1 disliked, track 2 was played and
            // then queued again behind itself; function critic round 19)
            else listOf(first) + songs.drop(at + 1)
        mini.value = false
        miniGrowing.value = false
        // Neon Tokyo OS: Shuffle turns shuffle on as the mode, lit on Now Playing (the player
        // mixes the rest and can put them back in order), as YouTube Music's Shuffle does
        if (shuffle && os) YtPlayback.shuffleNext()
        // (and Play plays in order, whatever shuffle was left at: function critic round 7)
        else if (os) YtPlayback.shuffleOff()
        // (songs queued by hand, yours or a party's guests', stay first, as Spotify keeps them:
        // function critic round 6 found Play wiping every guest's song)
        val own = keptQueue(first)
        YtPlayback.play(this, first, (own + list.drop(1)).distinctBy { it.id }, true, own = own.size, whole = true)
        android.util.Log.i("NeonYouTube", "play all: ${list.size} songs${if (shuffle) ", shuffled" else ""}")
        // (songs that took a while to come, another page opened meanwhile: they play, the page stays)
        if (show) model.push(YtScreen.NowPlaying)
    }

    /** Neon Tokyo OS: an evening dealt from Home, one video after another ([HomeLead.something]). */
    private fun playEvening(run: List<YtVideo>) {
        // (what one queued by hand stays, after the first: function critic round 44)
        playVideos(run, shuffle = false, uploadsAfter = false, kept = keptQueue(run.first(), asMusic = false))
        YtPlayback.evening(run.map { it.id })
        YtEvening.begin(run)
        YtPlayback.say(HomeLead.dealt(run))
    }

    /** Neon Tokyo OS: a channel's videos one after another (its Play all and Shuffle). */
    private fun playVideos(videos: List<YtVideo>, shuffle: Boolean, uploadsAfter: Boolean = true, kept: List<YtVideo> = emptyList()) {
        val list = if (shuffle) videos.shuffled() else videos
        val first = list.firstOrNull() ?: return
        YtPlayback.evening(emptyList())
        mini.value = false
        miniGrowing.value = false
        // (in order, the first plays as part of the channel's uploads list, UU…: once the row's
        // videos have played, the channel's older uploads follow rather than YouTube's picks)
        val uploads = first.channelId?.takeIf { uploadsAfter && !shuffle && NeonOs.active && it.startsWith("UC") && it.length > 2 }?.let { "UU" + it.substring(2) }
        YtPlayback.play(this, if (uploads != null) first.copy(playlistId = uploads, playlistIndex = 0) else first, if (kept.isEmpty()) list.drop(1) else (kept + list.drop(1)).distinctBy { it.id }, false, own = kept.size)
        if (NeonOs.active) YtPlayback.playingAsList(list)
        android.util.Log.i("NeonYouTube", "channel play all: ${list.size} videos${if (shuffle) ", shuffled" else ""}${uploads?.let { ", then the uploads $it" } ?: ""}")
        model.push(YtScreen.Player)
    }

    private fun playNow(video: YtVideo, row: YtRow?, asMusic: Boolean) {
        if (NeonOs.active) YtPlayback.restOf?.let { (songs, read) -> YtPlayback.restOf = null; if (row?.items === songs) { playIt(video, row, asMusic); YtPlayback.goOnWith(songs, read); return } }
        playIt(video, row, asMusic)
    }

    private fun playIt(video: YtVideo, row: YtRow?, asMusic: Boolean) {
        // Music plays on through the rest of its row (an album, a playlist, your liked songs)
        // ...and so does a video playlist opened on its own page
        val fromList = model.stack.value.lastOrNull().let { it is YtScreen.Grid || it is YtScreen.Show || it is YtScreen.SubjectPage }
        val queue = if ((asMusic || fromList) && row != null) row.items.dropWhile { it.key != video.key }.drop(1).filter { it.playable } else emptyList()
        mini.value = false
        miniGrowing.value = false
        // Neon Tokyo OS: the card's picture grows into the player
        if (!asMusic) com.lumera.app.youtube.ui.YtFlight.launch(video)
        else if (NeonOs.active && model.stack.value.lastOrNull() != YtScreen.NowPlaying) com.lumera.app.youtube.ui.YtDoor.open(video.id, song = true)
        // Neon Tokyo OS: a Short plays as Shorts do, the rest of its row after it
        if (NeonOs.active && video.isShorts && !asMusic) {
            YtPlayback.playShorts(this, video, row?.items?.dropWhile { it.key != video.key }?.drop(1).orEmpty())
            model.push(YtScreen.Player)
            return
        }
        // (Neon Tokyo OS: a song played now keeps the songs queued by hand, yours and a party's,
        // after it: picked from Related or "Play now", it used to wipe them; critic round 6)
        // (and a video played now keeps the videos queued by hand after it, as the songs are kept:
        // "Add to queue" then another video from Home lost the whole queue; function critic round 40)
        val own = keptQueue(video, asMusic)
        // (one of an album's songs played from its page is the album from there on, in its order, and
        // Listen again keeps the album: critic of an evening with music, round 2)
        // (and from where its songs stand without it, under a search's best answer and beside a song with
        // no words: begun there it left no "Go on from 7"; round 5)
        val of = if (!NeonOs.active || !asMusic) null else (row?.page ?: (model.stack.value.lastOrNull() as? YtScreen.MusicPage)?.id)?.let { YtPagesKept.musicPage(it)?.page as? YtMusicApi.MusicPage }
            ?.takeIf { p -> p.songs.any { it.id == video.id } && row?.items?.size == p.songs.size }
        if (of != null) {
            MusicListens.addPage(of)
            if (of.type == YtMusicParse.Type.Album) YtPlayback.shuffleOff()
        }
        // (picked by itself, it is no longer one of the evening "Play something" dealt)
        YtPlayback.evening(emptyList())
        // (an episode picked from a row or a playlist: the episodes after it follow in their own
        // order, whatever way the row runs, a channel's newest first above all: gap critic, 25 Dec)
        val oneList = row != null && row.items.size > 1 && row.items.all { it.playlistId != null && it.playlistId == video.playlistId }
        if (NeonOs.active && !asMusic && row != null) YtPlayback.followSeries(video, row.items, oneList)
        val episodes = if (NeonOs.active && !asMusic && fromList && queue.isNotEmpty()) YtSeries.after(video, row!!.items, oneList = oneList) else emptyList()
        // (the rest of a record or a playlist, one chose: a row of picks or of hits is not)
        val whole = NeonOs.active && asMusic && row != null && (row.type == YtRow.WHOLE || fromList || model.stack.value.lastOrNull() is YtScreen.MusicPage)
        if (whole && row?.type == YtRow.WHOLE) YtPlayback.shuffleOff()
        // (the cards after it in its row, then those before: what comes next until YouTube says; critic round 77)
        if (NeonOs.active && !asMusic && row != null) row.items.indexOfFirst { it.key == video.key }.let { i -> YtPlayback.around = if (i < 0) row.items.take(20) else row.items.drop(i + 1).take(20) + row.items.take(i).takeLast(10).asReversed() }
        YtPlayback.play(this, video, (own + episodes + queue).distinctBy { it.id }, asMusic, own = own.size, whole = whole)
        // (one of an artist's best known goes on into all of theirs, as Play on their page does: it ended with the fifth)
        if (of?.type == YtMusicParse.Type.Artist) YtPlayback.goOnWith(of.songs) { YtMusicApi.allSongs(of) }
        model.push(if (asMusic) YtScreen.NowPlaying else YtScreen.Player)
    }

    /** Neon Tokyo OS: the songs queued by hand while music plays (yours, a party's guests'), to keep. */
    private fun keptQueue(next: YtVideo, asMusic: Boolean = true): List<YtVideo> {
        if (!NeonOs.active) return emptyList()
        val s = YtPlayback.state.value
        // (songs keep a queue of songs, videos one of videos: never one kind's queue under the other)
        // (but a party's line stands whatever the host puts on: one video threw away every guest's
        // song; party critic, 26 Dec)
        if (s.queued <= 0 || (s.music != asMusic && YtParty.info.value == null)) return emptyList()
        return YtPlayback.queuedByHand().filter { it.id != next.id }.also {
            if (it.isNotEmpty()) android.util.Log.i("NeonYouTube", "play now: ${it.size} queued ${if (asMusic) "songs" else "videos"} kept after it")
        }
    }

    /**
     * Neon Tokyo OS: the CI's test hooks that change what plays or who is at a party answer only on
     * a box the test marked (`adb shell setprop debug.neon.ci 1`, which needs the shell): this
     * screen is exported, and any app could have swapped the streams or joined made-up guests
     * (function critic round 6). Read once, and only when such a hook is asked for.
     */
    private val ciBox by lazy {
        NeonOs.active && runCatching {
            // (read in place, no process started for it)
            @Suppress("PrivateApi")
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java).invoke(null, "debug.neon.ci") as? String == "1"
        }.getOrDefault(false).also {
            if (!it) android.util.Log.w("NeonYouTube", "a test hook was asked for on a box not marked for tests: ignored")
            // (a test box also says when the main thread stops answering, and where it was)
            else MainStallWatch.start()
        }
    }

    private fun applyIntent(intent: Intent?) {
        // Neon Tokyo OS: a look for YouTube, box-wide (the CI's OS pass photographs each)
        // (test boxes only: a box's look is the person's own choice; function critic round 7)
        if (intent?.hasExtra("ytlook") == true && ciBox) intent.getStringExtra("ytlook")?.let { key ->
            com.lumera.app.os.OsAppLooks.chooseYouTube(this, key)
            // (says when the look has been drawn, three frames on, so the CI shoots it then: on the
            // 4K emulator a look took longer than the 4 s the shot waited and every shot showed the
            // look before it, whole-OS round 60)
            val frames = android.view.Choreographer.getInstance()
            frames.postFrameCallback(object : android.view.Choreographer.FrameCallback {
                var n = 0
                override fun doFrame(frameTimeNanos: Long) {
                    if (++n < 3) frames.postFrameCallback(this) else android.util.Log.i("NeonYouTube", "look $key drawn")
                }
            })
        }
        intent?.removeExtra("ytlook")
        // Neon Tokyo OS test hook (the CI): a local film plays in place of YouTube's streams, which
        // YouTube never sends to a cloud address; taken only from this box's own localhost
        if (intent?.hasExtra("standin") == true && ciBox) intent.getStringExtra("standin")?.let { url ->
            fun local(u: String?) = u != null && (u.startsWith("http://localhost:") || u.startsWith("http://127.0.0.1:"))
            if (local(url)) {
                val board = intent?.getStringExtra("standin_board")?.takeIf { local(it) }
                val vtt = intent?.getStringExtra("standin_vtt")?.takeIf { local(it) }
                val short = intent?.getStringExtra("standin_short")?.takeIf { local(it) }
                YtPlayback.standIn = YtPlayback.StandIn(url, board, intent?.getIntExtra("standin_each", 8_000) ?: 8_000, vtt, short,
                    song = intent?.getStringExtra("standin_song")?.takeIf { local(it) })
                android.util.Log.i("NeonYouTube", "stand-in on: $url board=${board != null} subtitles=${vtt != null}")
            }
        }
        // Neon Tokyo OS test hook: the controls held up longer between keys (`--ei controls_hold 40`, 0 = as normal)
        if (intent?.hasExtra("controls_hold") == true && ciBox) {
            com.lumera.app.youtube.ui.controlsHoldForTest = intent.getIntExtra("controls_hold", 0).coerceIn(0, 120) * 1000L
            android.util.Log.i("NeonYouTube", "test hook: controls held ${com.lumera.app.youtube.ui.controlsHoldForTest / 1000} s")
            intent.removeExtra("controls_hold")
        }
        // Neon Tokyo OS test hooks: an opening video's name stays (`--ei opening_hold 20`), the card's
        // picture stops part of the way (`--ei flight_hold 45`, 100 lets it go on), and a card rested
        // on asks for its streams though the stand-in plays in their place
        if (intent?.hasExtra("opening_hold") == true && ciBox) {
            com.lumera.app.youtube.ui.openingHoldForTest = intent.getIntExtra("opening_hold", 0).coerceIn(0, 120) * 1000L
            intent.removeExtra("opening_hold")
        }
        if (intent?.hasExtra("flight_hold") == true && ciBox) {
            com.lumera.app.youtube.ui.YtFlight.holdAt = intent.getIntExtra("flight_hold", 100).coerceIn(1, 100) / 100f
            intent.removeExtra("flight_hold")
        }
        // (a music page is some seconds in coming: `--ei page_hold 8`, 0 as they come)
        if (intent?.hasExtra("page_hold") == true && ciBox) {
            YtPagesKept.holdForTest = intent.getIntExtra("page_hold", 0).coerceIn(0, 30) * 1000L
            intent.removeExtra("page_hold")
        }
        // (and the video stops part of the way to the corner: `--ei corner_hold 40`)
        if (intent?.hasExtra("corner_hold") == true && ciBox) {
            com.lumera.app.youtube.ui.YtPicture.holdAt = intent.getIntExtra("corner_hold", 100).coerceIn(1, 100) / 100f
            intent.removeExtra("corner_hold")
        }
        // (and Shorts' band stops part of the way: `--ei band_hold 45`)
        if (intent?.hasExtra("band_hold") == true && ciBox) {
            // (the videos' reel is held by the same word)
            com.lumera.app.youtube.ui.ShortsBand.holdAt = intent.getIntExtra("band_hold", 100).coerceIn(1, 100) / 100f
            intent.removeExtra("band_hold")
        }
        // Neon Tokyo OS test hook: YouTube answers a search and nothing else (`--ez silent true`; critic round 77)
        if (intent?.hasExtra("silent") == true && ciBox) {
            YtEngine.silentForTest = intent.getBooleanExtra("silent", false)
            intent.removeExtra("silent")
        }
        if (intent?.hasExtra("warm_test") == true && ciBox) {
            YtPlayback.warmForTest = intent.getBooleanExtra("warm_test", false)
            intent.removeExtra("warm_test")
        }
        // Neon Tokyo OS test hook: the stats for nerds over the video (the CI's stats shot)
        if (intent?.hasExtra("stats") == true && ciBox) {
            com.lumera.app.youtube.ui.statsForNerds.value = intent.getBooleanExtra("stats", false)
            if (intent.getBooleanExtra("stats", false) && model.stack.value.lastOrNull() == YtScreen.Player) com.lumera.app.youtube.ui.playerHookForTest.value = "deck"
            intent.removeExtra("stats")
        }
        // Neon Tokyo OS test hook: a player panel opened as its button would (`--es player_menu more`)
        if (intent?.hasExtra("player_menu") == true && ciBox) intent.getStringExtra("player_menu")?.takeIf { it == "more" || it == "share" }?.let {
            // (only to a player in front: run 435's hook waited for one and opened More minutes later)
            // (a video in the corner grows back first, as sb_ask does: run 669's walk had put it in the
            // corner and the Share shot showed Home; function critic round 28)
            val hook = it
            if (model.stack.value.lastOrNull() != YtScreen.Player && YtPlayback.state.value.video != null && mini.value) {
                growMini()
                lifecycleScope.launch {
                    repeat(30) { if (model.stack.value.lastOrNull() == YtScreen.Player && !miniGrowing.value) { delay(300); com.lumera.app.youtube.ui.playerHookForTest.value = hook; return@launch }; delay(100) }
                    android.util.Log.w("NeonYouTube", "test hook: $hook left, the corner video didn't grow back")
                }
            }
            else if (model.stack.value.lastOrNull() == YtScreen.Player) com.lumera.app.youtube.ui.playerHookForTest.value = it
            else android.util.Log.w("NeonYouTube", "test hook: $it left, no player in front (${model.stack.value.lastOrNull()?.javaClass?.simpleName})")
            intent.removeExtra("player_menu")
        }
        // Neon Tokyo OS test hook: a live video's chat on or off (`--ez chat true`)
        // Neon Tokyo OS, for CI: an intro (or another kind) offered for skipping in the video playing
        if (intent?.hasExtra("sb_ask") == true && ciBox) intent.getStringExtra("sb_ask")?.takeIf { it.matches(Regex("[a-z_]{3,20}")) }?.let {
            // (the offer shows in the player: a video in the corner grows back first)
            if (model.stack.value.lastOrNull() != YtScreen.Player && YtPlayback.state.value.video != null) growMini()
            YtPlayback.offerForTest(it)
            // (once: the intent read again on a return offered it again; function critic round 5)
            intent.removeExtra("sb_ask")
        }
        // Neon Tokyo OS: a channel's link sent from a phone opens its page ("UC…|name")
        if (com.lumera.app.os.NeonOs.active && intent?.hasExtra("open_channel") == true) intent.getStringExtra("open_channel")?.split('|', limit = 2)?.takeIf { it.size == 2 && it[0].startsWith("UC") }?.let { (id, name) ->
            // (a link by its id alone comes as "the channel": the page finds the name, a ghost in its place until then)
            model.push(YtScreen.Channel(id, name.takeUnless { it == "the channel" }.orEmpty()))
            intent.removeExtra("open_channel")
        }
        if (intent?.getBooleanExtra("party_heard", false) == true && ciBox) { YtParty.heardForTest(); intent.removeExtra("party_heard") }
        // Neon Tokyo OS, for CI: the video playing shown as an upcoming live stream (`--ei upcoming_in <min>`)
        if (intent?.hasExtra("upcoming_in") == true && ciBox) {
            if (model.stack.value.lastOrNull() != YtScreen.Player && YtPlayback.state.value.video != null) growMini()
            YtPlayback.upcomingForTest(intent.getIntExtra("upcoming_in", 90).coerceIn(1, 60 * 24 * 3))
            intent.removeExtra("upcoming_in")
        }
        // Neon Tokyo OS, for CI: a channel's page ("id|name")
        if (intent?.hasExtra("yt_channel") == true && ciBox) intent.getStringExtra("yt_channel")?.split('|')?.takeIf { it.size == 2 && it[0].startsWith("UC") }?.let { (id, name) ->
            makeWay()
            model.push(YtScreen.Channel(id, name))
            intent.removeExtra("yt_channel")
        }
        // Neon Tokyo OS, for CI: the party's sheet, and phones' messages as if they came over the brokers
        if (intent?.getBooleanExtra("party", false) == true && ciBox) { model.partySheet.value = true; intent.removeExtra("party") }
        if (intent?.getBooleanExtra("party_last", false) == true && ciBox) { YtParty.setAdding(YtParty.Adding.LastRound); intent.removeExtra("party_last") }
        if (intent?.getBooleanExtra("party_due", false) == true && ciBox) { YtParty.roundDueForTest(); intent.removeExtra("party_due") }
        if (intent?.hasExtra("party_guest") == true && ciBox) intent.getStringExtra("party_guest")?.let { said ->
            if (YtParty.info.value == null) YtParty.start(this)
            said.split('\n').filter { it.isNotBlank() }.forEach { YtParty.asIfFromPhone(it) }
            intent.removeExtra("party_guest")
        }
        // Neon Tokyo OS: the live chat as last chosen (on unless turned off)
        if (com.lumera.app.os.NeonOs.active && !chatRead) {
            chatRead = true
            com.lumera.app.youtube.ui.liveChatOn.value = YtSettings.get(this).liveChat
            com.lumera.app.youtube.ui.chatReplayOn.value = YtSettings.get(this).chatReplay
            com.lumera.app.youtube.ui.chatBesideOn.value = YtSettings.get(this).chatBeside
            com.lumera.app.youtube.ui.shortsFlowOn.value = YtSettings.get(this).shortsFlow
        }
        if (intent?.hasExtra("chat") == true && ciBox) {
            com.lumera.app.youtube.ui.liveChatOn.value = intent.getBooleanExtra("chat", false)
            intent.removeExtra("chat")
        }
        // Neon Tokyo OS test hook: the chat over the picture, or beside it again (not kept)
        if (intent?.hasExtra("chat_over") == true && ciBox) {
            com.lumera.app.youtube.ui.chatBesideOn.value = !intent.getBooleanExtra("chat_over", false)
            intent.removeExtra("chat_over")
        }
        // Neon Tokyo OS test hook: Autoplay off or on again (the CI's end card: function critic round 31
        // found no step meeting it)
        if (intent?.hasExtra("autoplay") == true && ciBox) {
            YtSettings.get(this).autoplay = intent.getBooleanExtra("autoplay", true)
            android.util.Log.i("NeonYouTube", "autoplay ${if (YtSettings.get(this).autoplay) "on" else "off"} (test hook)")
            intent.removeExtra("autoplay")
        }
        // Neon Tokyo OS test hook: the video's last seconds (the CI's shot of the countdown to the next)
        if (intent?.getBooleanExtra("seek_end", false) == true && ciBox) {
            intent.removeExtra("seek_end")
            // (seek_left: how much is left, 2.5 s unless the test asks for more: the countdown over a video's end)
            val left = intent.getIntExtra("seek_left", 2_500).toLong().also { intent.removeExtra("seek_left") }
            YtPlayback.playerOrNull?.let { p -> if (p.duration > left + 2_500) p.seekTo(p.duration - left) }
        }
        if (intent?.hasExtra("no_words") == true && ciBox) { LyricsFinder.testNone = intent.getBooleanExtra("no_words", false); intent.removeExtra("no_words") }
        if (intent?.getBooleanExtra("words_test", false) == true && ciBox) {
            intent.removeExtra("words_test")
            lifecycleScope.launch {
                val line = LyricsFinder.lineForTest() ?: return@launch
                while (model.pop()) Unit
                model.openSearch(music = true, focus = false)
                model.searchQuery.value = line
                model.searchFilter.value = 0
                model.search(line)
            }
        }
        if (intent?.hasExtra("song_fade") == true && ciBox) { YtPlayback.songFadeForTest(this, intent.getIntExtra("song_fade", 0)); intent.removeExtra("song_fade") }
        // Neon Tokyo OS test hook: evenings of so many minutes, as if watched here ([YtUsual]); 0: none
        if (intent?.hasExtra("usual") == true && ciBox) { model.usualForTest = intent.getIntExtra("usual", 0).takeIf { it > 0 }?.let { YtUsual.Evening("Thursday", it) }; model.stepTime(YtWhen.Time.Any); intent.removeExtra("usual") }
        // Neon Tokyo OS test hook: every row counts as passed over for three evenings ([YtPassed.rowAsks])
        if (intent?.hasExtra("rows_passed") == true && ciBox) { YtPassed.rowForTest = intent.getBooleanExtra("rows_passed", false); intent.removeExtra("rows_passed") }
        // Neon Tokyo OS test hook: the player's More, "Start from the first episode"
        if (intent?.getBooleanExtra("from_first", false) == true && ciBox) { intent.removeExtra("from_first"); YtPlayback.fromFirst(this) }
        // Neon Tokyo OS test hook: the page of all the episodes of what is playing, and Your series
        // with a single show in it
        if (intent?.getBooleanExtra("show_page", false) == true && ciBox) { intent.removeExtra("show_page"); showOfPlaying() }
        if (intent?.getBooleanExtra("show_one", false) == true && ciBox) { intent.removeExtra("show_one"); YtShows.least = 1; YtBecause.easy = true; model.showsChanged(); model.becauseAgain() }
        // Neon Tokyo OS test hook: hours with no key pressed (the CI's shot of "Still watching?")
        if (YtNight.testBedtime == null && ciBox) YtNight.testBedtime = false
        if (intent?.hasExtra("bedtime") == true && ciBox) { YtNight.testBedtime = intent.getBooleanExtra("bedtime", false); intent.removeExtra("bedtime") }
        if (intent?.getBooleanExtra("night_test", false) == true && ciBox) { intent.removeExtra("night_test"); YtNight.test() }
        // Neon Tokyo OS test hooks: hours away from YouTube, music asleep behind Home, and what can't be played
        if (intent?.hasExtra("away_anew") == true && ciBox) { awayAnew = intent.getIntExtra("away_anew", 3 * 3600) * 1000L; intent.removeExtra("away_anew") }
        if (intent?.getBooleanExtra("night_away", false) == true && ciBox) { intent.removeExtra("night_away"); YtNight.test(away = true); moveTaskToBack(true) }
        // Neon Tokyo OS test hooks: an account made up for the pages of a signed-in evening (`--es account_test
        // "Mira Vale"`, with `--ez account_refuses true` its changes are refused; blank signs out), and one
        // Google no longer takes (`--es account_lost "Mira Vale"`)
        if (intent?.hasExtra("account_test") == true && ciBox) {
            val name = intent.getStringExtra("account_test").orEmpty()
            val refuses = intent.getBooleanExtra("account_refuses", false)
            val moves = intent.getBooleanExtra("account_moves", false)
            intent.removeExtra("account_test")
            lifecycleScope.launch {
                val s = YtEngine.standIn
                if (s != null && s.account.name == name) { s.refuses = refuses; return@launch }
                // (with what the pages and this TV hold already, for a machine YouTube answers nothing)
                val atHand = (model.home.value.rows + model.music.value.rows).flatMap { it.items } + LocalResume.history() + MusicListens.all()
                val made = YtEngine.standInFor(name, refuses, atHand)
                android.util.Log.i("NeonYouTube", "stand-in account: ${if (made) "ready" else "not made"}")
                // (`--ez account_moves true`: with things saved on this TV before, asked about as after a real sign-in)
                if (made && moves) {
                    YtEngine.standIn?.leaveOnThisTv()
                    if (YtMoveIn.asks(this@YouTubeActivity)) model.push(YtScreen.MoveIn)
                }
            }
        }
        if (intent?.hasExtra("account_lost") == true && ciBox) { YtEngine.loseForTest(intent.getStringExtra("account_lost").orEmpty()); intent.removeExtra("account_lost") }
        if (intent?.getBooleanExtra("diary_test", false) == true && ciBox) {
            intent.removeExtra("diary_test")
            MusicDiary.test(model.music.value.rows.flatMap { it.items }.filter { it.kind == YtVideo.Kind.Music && it.playable && it.id.length == 11 }.distinctBy { it.id })
            YtNewMusic.test(model.music.value.rows.flatMap { it.items }.filter { it.id.startsWith("MPRE") }.distinctBy { it.id }.take(3))
            // (and two of them skipped at once twice: the Library's row of what is left out for now)
            model.music.value.rows.flatMap { it.items }.filter { it.kind == YtVideo.Kind.Music && it.playable && it.id.length == 11 }.distinctBy { it.id }.takeLast(2).forEach { v -> repeat(2) { MusicListens.skippedEarly(v) } }
        }
        // Neon Tokyo OS test hook: the first evening's question, though something has been heard here
        if (intent?.getBooleanExtra("tastes_test", false) == true && ciBox) { intent.removeExtra("tastes_test"); lifecycleScope.launch { runCatching { YtTastes.ask(test = true) } } }
        intent?.getStringExtra("problem")?.takeIf { ciBox }?.let { intent.removeExtra("problem"); YtPlayback.testProblem(it) }
        // Neon Tokyo OS test hook: the tab as if it had been left alone while music plays
        if (intent?.getBooleanExtra("idle_tab", false) == true && ciBox) { intent.removeExtra("idle_tab"); idleToMusic(0L) }
        // Neon Tokyo OS test hook: the box as if its network had gone, or come back (the music read ahead)
        if (intent?.hasExtra("yt_offline") == true && ciBox) {
            YtPlayback.testOffline = intent.getBooleanExtra("yt_offline", false)
            intent.removeExtra("yt_offline")
            YtPlayback.offline(YtPlayback.testOffline)
            if (YtPlayback.testOffline) lifecycleScope.launch { offlineSaid() } else YtPlayback.netAway(null)
        }
        // Neon Tokyo OS test hook: Now Playing's pane on the song's words (the CI's lyrics shot)
        if (intent?.hasExtra("lyrics") == true && !intent.getBooleanExtra("lyrics", false) && ciBox) { YtSettings.get(this).showLyrics = false; intent.removeExtra("lyrics") }
        if (intent?.getBooleanExtra("lyrics", false) == true && ciBox) {
            // (on Now Playing: a song playing behind another screen comes forward first)
            if (model.stack.value.lastOrNull() != YtScreen.NowPlaying && YtPlayback.state.value.video != null) model.push(YtScreen.NowPlaying)
            YtSettings.get(this).showLyrics = true
            lifecycleScope.launch { delay(700); com.lumera.app.youtube.ui.lyricsAsked.tryEmit(Unit) }
            intent.removeExtra("lyrics")
        }
        // Neon Tokyo OS test hook: the focus on the music tab's mood chips (the CI then picks one with keys)
        if (intent?.getBooleanExtra("moods", false) == true && ciBox) {
            intent.removeExtra("moods")
            lifecycleScope.launch { delay(500); com.lumera.app.youtube.ui.moodsAsked.tryEmit(Unit) }
        }
        // Neon Tokyo OS test hook: Now Playing's pane on the song's Related (the CI's shot of it)
        if (intent?.getBooleanExtra("related", false) == true && ciBox) {
            intent.removeExtra("related")
            if (model.stack.value.lastOrNull() != YtScreen.NowPlaying && YtPlayback.state.value.video != null) model.push(YtScreen.NowPlaying)
            lifecycleScope.launch { delay(700); com.lumera.app.youtube.ui.relatedAsked.tryEmit(Unit) }
        }
        // Neon Tokyo OS test hook: Now Playing over whatever stands
        if (intent?.getBooleanExtra("now_playing", false) == true && ciBox) {
            intent.removeExtra("now_playing")
            if (model.stack.value.lastOrNull() != YtScreen.NowPlaying && YtPlayback.state.value.video != null) model.push(YtScreen.NowPlaying)
        }
        // Neon Tokyo OS test hooks: the sleep timer's line under the song, and the queue opened on what was played
        if (intent?.getBooleanExtra("sleep_line", false) == true && ciBox) {
            intent.removeExtra("sleep_line")
            lifecycleScope.launch { delay(700); com.lumera.app.youtube.ui.sleepAsked.tryEmit(Unit) }
        }
        if (intent?.getBooleanExtra("played", false) == true && ciBox) {
            intent.removeExtra("played")
            if (model.stack.value.lastOrNull() != YtScreen.NowPlaying && YtPlayback.state.value.video != null) model.push(YtScreen.NowPlaying)
            lifecycleScope.launch { delay(700); com.lumera.app.youtube.ui.playedAsked.tryEmit(Unit) }
        }
        // Neon Tokyo OS test hook: the resting screen's look being chosen, as its row in More does
        if (intent?.getBooleanExtra("rest_look", false) == true && ciBox) {
            intent.removeExtra("rest_look")
            if (model.stack.value.lastOrNull() != YtScreen.NowPlaying && YtPlayback.state.value.video != null) model.push(YtScreen.NowPlaying)
            lifecycleScope.launch { delay(700); com.lumera.app.youtube.ui.restLookAsked.tryEmit(Unit) }
        }
        // Neon Tokyo OS test hook: so many frames kept, out of what Home shows, in the shapes videos have; and their page
        if (intent?.hasExtra("frames_seed") == true && ciBox) {
            val many = intent.getIntExtra("frames_seed", 0)
            intent.removeExtra("frames_seed")
            if (many == 0) YtFrames.now().forEach { YtFrames.drop(it.key) }
            val from = model.home.value.rows.flatMap { it.items }.filter { it.playable && it.id.length == 11 && !it.isShorts }.distinctBy { it.id }.take(many)
            lifecycleScope.launch {
                from.forEachIndexed { i, v ->
                    val r = coil.Coil.imageLoader(this@YouTubeActivity).execute(coil.request.ImageRequest.Builder(this@YouTubeActivity).data("https://i.ytimg.com/vi/${v.id}/hq720.jpg").size(1280, 720).allowHardware(false).build())
                    val b = ((r as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@forEachIndexed
                    val shape = listOf(16f / 9f, 2.39f, 16f / 9f, 4f / 3f, 1.85f, 16f / 9f, 9f / 16f)[i % 7]
                    val w = minOf(b.width, (b.height * shape).toInt())
                    val h = minOf(b.height, (w / shape).toInt())
                    YtFrames.keep(v, v.title, v.channel, 61_000L * (i + 1), android.graphics.Bitmap.createBitmap(b, (b.width - w) / 2, (b.height - h) / 2, w, h))
                }
                android.util.Log.i("NeonYouTube", "frames: ${YtFrames.now().size} there for the test")
            }
        }
        if (intent?.getBooleanExtra("frames_page", false) == true && ciBox) { intent.removeExtra("frames_page"); model.push(YtScreen.Frames) }
        // Neon Tokyo OS test hook: the record at rest on side A or B (it turns over from A to B)
        if (intent?.hasExtra("rest_side") == true && ciBox) { com.lumera.app.youtube.ui.restSideB = intent.getStringExtra("rest_side") == "b"; intent.removeExtra("rest_side") }
        // Neon Tokyo OS test hook: Now Playing at rest (the CI's shot of it)
        if (intent?.getBooleanExtra("rest", false) == true && ciBox) {
            intent.removeExtra("rest")
            if (model.stack.value.lastOrNull() != YtScreen.NowPlaying && YtPlayback.state.value.video != null) model.push(YtScreen.NowPlaying)
            lifecycleScope.launch { delay(700); com.lumera.app.youtube.ui.restAsked.tryEmit(Unit) }
        }
        intent?.getStringExtra(EXTRA_TAB)?.takeIf { NeonOs.active }?.let { tab ->
            // (Home's YT Music tile while a video was left on the screen: the tab came under it and the
            // old video was what one saw. The music's own pages stay, they are what the tile asks for;
            // speed thread's critic, round 20)
            val top = model.stack.value.lastOrNull()
            val stays = tab == "music" && (top == YtScreen.NowPlaying || top is YtScreen.MusicPage)
            makeWay(video = !stays)
            if (!stays) while (model.pop()) Unit
        }
        when (intent?.getStringExtra(EXTRA_TAB)) {
            "home" -> if (com.lumera.app.os.NeonOs.active) model.goTab(YtTab.Home)
            "music" -> model.goTab(YtTab.Music)
            "search" -> model.goTab(YtTab.Search)
            "explore" -> if (com.lumera.app.os.NeonOs.active) model.goTab(YtTab.Explore)
            "library" -> if (com.lumera.app.os.NeonOs.active) model.goTab(YtTab.Library)
            "subscriptions" -> if (com.lumera.app.os.NeonOs.active) model.goTab(YtTab.Subscriptions)
            "account" -> if (com.lumera.app.os.NeonOs.active) model.goTab(YtTab.Account)
        }
        // Neon Tokyo OS: words said to the remote, or sent from the phone's: searched here, the first
        // thing found in focus, a video that plays going on in the corner as behind any page
        intent?.getStringExtra(EXTRA_FIND)?.trim()?.takeIf { NeonOs.active && it.isNotEmpty() }?.let { said ->
            val music = intent?.getBooleanExtra(EXTRA_FIND_MUSIC, false) == true
            intent?.removeExtra(EXTRA_FIND)
            makeWay()
            while (model.pop()) Unit
            model.find(said, music)
        }
        // Neon Tokyo OS test hook: the history's own search
        if (intent?.getBooleanExtra("yt_past", false) == true && ciBox) {
            intent?.removeExtra("yt_past")
            model.push(YtScreen.ChannelSearch(OwnSearch.IN_HISTORY, "History"))
        }
        // Neon Tokyo OS test hook: a search with a filter (`--es yt_search "city pop|Live"`)
        if (intent?.hasExtra("yt_search") == true && ciBox) intent.getStringExtra("yt_search")?.split('|')?.let { parts ->
            val q = parts[0].trim()
            if (q.isNotEmpty()) {
                // (`"queen|Albums|music"`: YouTube Music's search, with its own chip)
                val music = parts.getOrNull(2)?.trim() == "music"
                model.openSearch(music = music, focus = false)
                model.searchQuery.value = q
                model.searchFilter.value = parts.getOrNull(1)?.let { com.lumera.app.youtube.ui.searchFilterNamed(it, music) } ?: 0
                model.search(q)
                android.util.Log.i("NeonYouTube", "search \"$q\" filter ${parts.getOrNull(1) ?: "All"}")
            }
        }
        if (intent?.getBooleanExtra(EXTRA_SIGN_IN, false) == true) model.push(YtScreen.SignIn)
        // Neon Tokyo OS: Settings › Phone & sharing › Link with TV code (and the CI's shot of it)
        if (com.lumera.app.os.NeonOs.active && intent?.getBooleanExtra("linkphone", false) == true) model.push(YtScreen.LinkPhone)
        // Neon Tokyo OS: a link may carry what a card would (`--es title`, `--es channel`), so the
        // player names the video at once instead of waiting on YouTube for it
        fun known(id: String): YtVideo {
            val bare = YtVideo.bare(id)
            if (!com.lumera.app.os.NeonOs.active) return bare
            val title = intent?.getStringExtra("title")?.takeIf { it.isNotBlank() } ?: return bare
            val still = intent?.getStringExtra("thumb")?.takeIf { it.isNotBlank() }
            return bare.copy(title = title, channel = intent?.getStringExtra("channel").orEmpty()).let { if (still != null) it.copy(thumb = still) else it }
        }
        intent?.getStringExtra(EXTRA_VIDEO)?.let { id ->
            android.util.Log.i("NeonYouTube", "opened with a video: $id")
            castVideo = if (intent?.getBooleanExtra("fromPhone", false) == true) id else null
            makeWay(video = false)
            // Neon Tokyo OS: a video from a phone's YouTube app plays on in the phone's own queue
            val list = intent?.getStringExtra("list")?.takeIf { com.lumera.app.os.NeonOs.active && it.isNotBlank() }
            val video = if (list != null) known(id).copy(playlistId = list, playlistIndex = intent?.getIntExtra("index", -1) ?: -1) else known(id)
            // (a video sent from a phone in the middle of a party: the guests' songs wait behind it)
            val waiting = if (YtParty.info.value != null) keptQueue(video, asMusic = false) else emptyList()
            YtPlayback.play(this, video, waiting, music = false, own = waiting.size)
            model.push(YtScreen.Player)
        }
        // Neon Tokyo OS test hook: the first stream LIVE NOW for some words (`--es live_search "lofi"`),
        // played with its chat: a fixed id stops being live when its stream is restarted
        if (intent?.hasExtra("live_search") == true && ciBox) intent.getStringExtra("live_search")?.takeIf { it.isNotBlank() }?.let { words ->
            lifecycleScope.launch {
                // (the search asked apart, and waited for 15 s at most: runs 493 and 517 never logged
                // here at all, the wait held by a search that never let go)
                android.util.Log.i("NeonYouTube", "live search \"$words\": asking")
                val asked = lifecycleScope.async {
                    runCatching {
                        YtEngine.search(words, com.liskovsoft.mediaserviceinterfaces.data.SearchOptions.FEATURE_LIVE).firstOrNull { list -> list.any { r -> r.items.isNotEmpty() } }
                    }.onFailure { android.util.Log.w("NeonYouTube", "live search failed", it) }.getOrNull().orEmpty()
                }
                val rows = kotlinx.coroutines.withTimeoutOrNull(15_000) { asked.await() }.orEmpty()
                asked.cancel()
                var live = rows.flatMap { it.items }.filter { it.playable }
                // (the search sent nothing in run 369, while Home's Live now row had 8 streams:
                // then a stream from that row, so the chat is still seen)
                val from = if (live.isEmpty()) "Live now row" else "search"
                if (live.isEmpty()) live = model.homeExtras.value.live?.items.orEmpty().filter { it.playable }
                val pick = live.firstOrNull { it.isLive } ?: live.firstOrNull()
                android.util.Log.i("NeonYouTube", "live search \"$words\": ${pick?.id ?: "nothing"} (live=${pick?.isLive}, ${live.size} found, from $from)")
                if (pick != null) {
                    com.lumera.app.youtube.ui.liveChatOn.value = true
                    YtPlayback.play(this@YouTubeActivity, pick, emptyList(), music = false)
                    model.push(YtScreen.Player)
                }
            }
        }
        // Neon Tokyo OS test hook: YouTube Music's first album or artist for some words, on its
        // own page (`--es ytm_album "a night at the opera queen"`, `--es ytm_artist queen`)
        if (com.lumera.app.os.NeonOs.active) for ((extra, type) in listOf("ytm_album" to YtMusicParse.Type.Album, "ytm_artist" to YtMusicParse.Type.Artist)) {
            val words = intent?.getStringExtra(extra)?.takeIf { it.isNotBlank() } ?: continue
            if (!ciBox) continue
            lifecycleScope.launch {
                val hit = YtMusicApi.search(words).flatMap { it.items }.firstOrNull { YtMusicApi.pageOf(it) == type }
                android.util.Log.i("NeonYtMusic", "$extra '$words': ${hit?.id ?: "nothing found"}")
                if (hit != null) { YtPagesKept.saw(hit); model.push(YtScreen.MusicPage(hit.id, hit.title)) }
            }
        }
        // Neon Tokyo OS test hook: Shorts as a row of them would play (`--es shorts "id|id|id"`)
        if (intent?.hasExtra("shorts") == true && ciBox) intent.getStringExtra("shorts")?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }?.let { ids ->
            val list = ids.map { YtVideo.bare(it).copy(isShorts = true, thumb = "https://i.ytimg.com/vi/$it/oardefault.jpg") }
            YtPlayback.playShorts(this, list.first(), list.drop(1))
            model.push(YtScreen.Player)
        }
        // Neon Tokyo OS test hook: a song straight to Now Playing (the CI's music pass)
        if (com.lumera.app.os.NeonOs.active) intent?.getStringExtra("music")?.let { id ->
            // (`--es queue "id~title~artist|…"`: songs of one's own after it, so the queue is pictured)
            // (the queue is the CI's alone: the phone's song link comes without one)
            val queue = (if (intent?.hasExtra("queue") == true && ciBox) intent.getStringExtra("queue") else null).orEmpty().split('|').mapNotNull { part ->
                val bits = part.split('~')
                bits.first().trim().takeIf { it.isNotEmpty() }?.let { qid ->
                    YtVideo.bare(qid).copy(title = bits.getOrNull(1).orEmpty(), channel = bits.getOrNull(2).orEmpty(), kind = YtVideo.Kind.Music)
                }
            }
            makeWay(video = false)
            YtPlayback.play(this, known(id), queue, music = true)
            model.push(YtScreen.NowPlaying)
            // (Bass Dojo's "Your songs": at rest from the start, where the roots lie under the record)
            if (com.lumera.app.os.NeonOs.box && intent?.getBooleanExtra("playalong", false) == true) {
                intent.removeExtra("playalong")
                lifecycleScope.launch {
                    com.lumera.app.youtube.ui.restAsked.subscriptionCount.first { it > 0 }
                    delay(400)
                    com.lumera.app.youtube.ui.restAsked.tryEmit(Unit)
                }
            }
        }
    }

    /**
     * Neon Tokyo OS: something asked for from outside (a tile on Home, a phone, words said to the remote)
     * while a card's menu, a sheet or a video stands in front: the menus are put away, or it would land
     * under them, and with [video] the one on the screen goes on in the corner, one left paused behind
     * Home is let go of, its place kept.
     */
    override fun onResume() {
        super.onResume()
        // (what asked for YouTube has been told by now: a stopped screen hears of it before this)
        cameBehind = false
        resumed = true
        com.lumera.app.overlay.OpeningHold.under(this)
        if (com.lumera.app.os.NeonOs.box) com.lumera.app.jam.JamSongHud.browsing = hudPages
    }

    /** A video stood behind Home as YouTube came forward (it is made ready again before what was asked for is known). */
    private var cameBehind = false

    private fun makeWay(video: Boolean = true) {
        if (!NeonOs.active) return
        // (someone is here: the night's question isn't left to stand over what they asked for)
        YtNight.someone()
        com.lumera.app.youtube.ui.YtCardMenu.close()
        model.pendingAdd.value = null
        model.renaming.value = null
        model.partySheet.value = false
        if (!video || model.stack.value.lastOrNull() != YtScreen.Player) return
        val s = YtPlayback.state.value
        if (s.music) return
        val goesOn = s.video != null && (s.problem == null || s.upcomingAt > 0L) && !s.shorts && !cameBehind && !YtPlayback.behindHome()
        android.util.Log.i("NeonYouTube", "made way: the video ${s.video?.id} ${if (goesOn) "goes on in the corner" else "is let go of"}")
        if (goesOn) mini.value = true else { YtPlayback.leaveVideo(); model.refreshResume() }
    }

    // A held arrow moves at a steady pace instead of 20 cards a second (see KeyPace)
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        com.lumera.app.os.OneBack.begins(this, event) || com.lumera.app.ui.motion.KeyPace.drop(event) || com.lumera.app.os.OsSounds.around(event) {
            // (the dark screen's first key, or the answer to "Still watching?": theirs before anyone's)
            if (NeonOs.active && YtNight.key(it, this)) return@around true
            if (NeonOs.active && ::model.isInitialized && playKey(it)) return@around true
            // (what is in focus from now on was chosen: a fresh answer leaves it there)
            if (it.action == android.view.KeyEvent.ACTION_DOWN && ::model.isInitialized) {
                model.touched = true
                // (the menu takes the focus from a key alone, for as long as that key is being looked at)
                if (NeonOs.active) {
                    model.keyNow = it.keyCode
                    model.keyHeld = model.held
                    model.keyRepeat = it.repeatCount
                    keyDone.postAtFrontOfQueue { model.keyNow = 0 }
                }
            }
            com.lumera.app.os.OsFocus.key { super.dispatchKeyEvent(it) }
        }

    // ---- Neon Tokyo OS: one way back to what plays, from wherever one is ----

    private val keyDone = android.os.Handler(android.os.Looper.getMainLooper())
    private var playHeld: kotlinx.coroutines.Job? = null
    private var playJumped = false

    /**
     * Play/Pause held half a second goes to what plays: a song's Now Playing, or the corner's video on
     * the whole screen (gap critic, 25 Dec: four presses from deep in a page). Pressed shortly it plays
     * and pauses as ever, as the key comes up; on the player and Now Playing themselves at once.
     */
    private fun playKey(e: android.view.KeyEvent): Boolean {
        if (e.keyCode != android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && e.keyCode != android.view.KeyEvent.KEYCODE_MEDIA_PLAY) return false
        // (let go somewhere this screen didn't hear of: a new press starts over)
        if (e.action == android.view.KeyEvent.ACTION_DOWN && e.repeatCount == 0) playFresh = false
        if (playFresh || YtPlayback.state.value.video == null) return playFreshKey(e)
        if (e.keyCode != android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) return false
        if (e.action == android.view.KeyEvent.ACTION_DOWN) {
            if (e.repeatCount > 0) {
                if (playHeld != null && e.isLongPress) { playHeld?.cancel(); playHeld = null; toPlaying("held") }
                return playHeld != null || playJumped
            }
            playHeld?.cancel()
            playHeld = null
            playJumped = false
            val top = model.stack.value.lastOrNull()
            if (YtPlayback.state.value.video == null || top == YtScreen.Player || top == YtScreen.NowPlaying || top == YtScreen.SignIn) return false
            playHeld = lifecycleScope.launch { delay(500); playHeld = null; toPlaying("held") }
            return true
        }
        if (playJumped) { playJumped = false; return true }
        val held = playHeld ?: return false
        held.cancel()
        playHeld = null
        super.dispatchKeyEvent(android.view.KeyEvent.changeAction(e, android.view.KeyEvent.ACTION_DOWN))
        super.dispatchKeyEvent(e)
        return true
    }

    /** Play pressed while nothing played, until it is let go. */
    private var playFresh = false

    /**
     * Play with nothing playing: the card in focus starts, as OK on it would (an album, a playlist
     * or an artist plays, without its page); held, or with no card in focus, what one was in the
     * middle of goes on ([goOn]). It did nothing at all (function critic round 46: "quick start").
     */
    private fun playFreshKey(e: android.view.KeyEvent): Boolean {
        if (e.action == android.view.KeyEvent.ACTION_DOWN) {
            if (e.repeatCount > 0) {
                if (playFresh && playHeld != null && e.isLongPress) { playHeld?.cancel(); playHeld = null; playJumped = goOn("held") }
                return playFresh
            }
            val top = model.stack.value.lastOrNull()
            if (top == YtScreen.Player || top == YtScreen.NowPlaying || top == YtScreen.SignIn || top == YtScreen.LinkPhone || top == YtScreen.MoveIn ||
                model.partySheet.value || model.pendingAdd.value != null || model.renaming.value != null || com.lumera.app.youtube.ui.YtCardMenu.shown.value != null) return false
            playHeld?.cancel()
            playFresh = true
            playJumped = false
            playHeld = lifecycleScope.launch { delay(500); playHeld = null; playJumped = goOn("held") }
            return true
        }
        if (!playFresh) return false
        playFresh = false
        if (playJumped) { playJumped = false; return true }
        val held = playHeld ?: return true
        held.cancel()
        playHeld = null
        // (on a tab, with nothing to play in focus, what one was in the middle of; on a page, or among
        // the search's keys, a press is nobody's, and only held it goes on)
        if (!playCard() && model.stack.value.isEmpty() && model.tab.value != YtTab.Search) goOn("pressed")
        return true
    }

    /** The card in focus started ([playFreshKey]); false with none in focus. */
    private fun playCard(): Boolean {
        val spot = com.lumera.app.youtube.ui.YtFocusSpot
        if (spot.picture == null && spot.rect == null && spot.plays == null) return false
        val v = model.focused.value?.takeIf { spot.pictureId != null && it.id == spot.pictureId }
        android.util.Log.i("NeonYouTube", "play key: the card in focus starts (${spot.pictureId ?: "a row"})")
        if (v != null && YtMusicApi.pageOf(v) != null) playPageFromCard(v, com.lumera.app.youtube.ui.CardAction.PagePlay)
        else for (what in intArrayOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) super.dispatchKeyEvent(android.view.KeyEvent(what, android.view.KeyEvent.KEYCODE_DPAD_CENTER))
        return true
    }

    /**
     * What one was in the middle of goes on: on the music tab the music as it was left, else the
     * mix; elsewhere the video Home leads with while it is one begun or the episode after it, else
     * the music, else what Home leads with.
     */
    private fun goOn(why: String): Boolean {
        val lead = model.leads()
        val begun = lead?.kind == HomeLead.Kind.Resume || lead?.kind == HomeLead.Kind.Next
        val music = model.stack.value.isEmpty() && model.tab.value == YtTab.Music
        // (with no network only what is whole on this TV)
        val away = YtPlayback.offline.value
        val (what, row) = when {
            away && YtSession.now()?.song?.let { YtAhead.ready(it.id) } != true -> YtVideo.bare(YtAhead.CARD) to null
            YtSession.now() != null && (music || away || !begun) -> YtVideo.bare(YtSession.CARD) to null
            music && MusicListens.mixSongs().isNotEmpty() -> YtVideo.bare(MusicListens.MIX_ID) to null
            lead != null -> lead.video to lead.row
            else -> { model.toast("Nothing to go on with yet: pick something to play"); return false }
        }
        android.util.Log.i("NeonYouTube", "play key ($why): goes on with ${what.id}")
        openCard(what, row, music = false)
        return true
    }

    private fun toPlaying(why: String) {
        val s = YtPlayback.state.value
        if (s.video == null) return
        if (why == "held") { playJumped = true; YtSettings.get(this).playHoldKnown = true }
        com.lumera.app.youtube.ui.YtCardMenu.close()
        model.partySheet.value = false
        model.pendingAdd.value = null
        model.renaming.value = null
        android.util.Log.i("NeonYouTube", "to what plays ($why): ${if (s.music) "Now Playing" else if (mini.value) "the corner video grows" else "the player"}")
        when {
            mini.value && !s.music -> growMini()
            s.music -> { model.popTo { it == YtScreen.NowPlaying }; model.push(YtScreen.NowPlaying) }
            else -> { model.popTo { it == YtScreen.Player }; model.push(YtScreen.Player) }
        }
    }

    /** Music playing and a tab left alone for a minute and a half: Now Playing comes by itself, as on Apple TV; Back is the tab again. */
    private fun idleToMusic(after: Long = 90_000L) {
        val s = YtPlayback.state.value
        // (a party with guests in: its wall comes from wherever the remote was put down, its own sheet
        // too: begun from the music's tab, the room had the sheet's buttons to look at all evening;
        // party critic, 26 Dec)
        if (after > 0L && YtParty.info.value?.people?.isNotEmpty() == true) {
            val top = model.stack.value.lastOrNull()
            val sheet = model.partySheet.value
            if (!s.music || s.video == null || YtPlayback.playerOrNull?.isPlaying != true || YtNight.handsOff() < PARTY_WALL_MS) return
            if (top == YtScreen.Player || top == YtScreen.SignIn || (top == YtScreen.NowPlaying && !sheet) || model.pendingAdd.value != null || model.renaming.value != null) return
            if (YtNight.card.value != null || YtNight.dark.value || com.lumera.app.youtube.ui.YtCardMenu.shown.value != null) return
            // (someone just came in or put a song in: the sheet says so first, and asks whose phone it is)
            if (sheet && android.os.SystemClock.uptimeMillis() - (YtParty.info.value?.lastEventAt ?: 0L) < 20_000L) return
            android.util.Log.i("NeonYouTube", "party: the wall comes by itself${if (sheet) ", from the party's sheet" else ""}")
            toPlaying("the party's wall")
            return
        }
        if (!s.music || s.video == null || YtPlayback.playerOrNull?.isPlaying != true || YtNight.quiet() < (if (com.lumera.app.youtube.ui.SleeveReading.open) maxOf(after, 5 * 60_000L) else after)) return
        // (over a record's or an artist's own page too: left there with its songs playing, the TV stood
        // lit on a list all night; critic of an evening with music, round 3)
        // (and over the search and a playlist: the keyboard stood there all evening; round 4)
        if (model.stack.value.lastOrNull().let { it != null && it !is YtScreen.MusicPage && it !is YtScreen.Grid } || model.partySheet.value || model.pendingAdd.value != null || model.renaming.value != null) return
        if (YtNight.card.value != null || YtNight.dark.value || com.lumera.app.youtube.ui.YtCardMenu.shown.value != null) return
        toPlaying("left alone")
    }

    /** The most of a page that goes into the queue at once: a record of sixty songs lost its last ten (critic of an evening with music, round 3). */
    private val WHOLE_PAGE get() = if (NeonOs.active) 150 else 50

    /** A party's wall comes after this long with no key. */
    private val PARTY_WALL_MS = 45_000L

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("fromPhone", false)) com.lumera.app.os.WakeTv.forPhone(this, "a video from a phone")
        applyIntent(intent)
    }

    /** Lifecycle steps' own time on the main thread, for the perf run's log. */
    private inline fun <T> timed(what: String, block: () -> T): T {
        val t = android.os.SystemClock.uptimeMillis()
        return block().also { android.util.Log.i("NeonLag", "$what took ${android.os.SystemClock.uptimeMillis() - t} ms") }
    }

    override fun onStart() = timed("onStart") {
        super.onStart()
        front = this
        YtFront.on.value = true
        leaves?.cancel()
        // A look chosen on Home's theme picker while away
        com.lumera.app.os.OsAppLooks.load(this)
        // (The media session is bound by YtPlayback once something plays, which keeps music alive
        // behind other apps. Binding it here as well started the service, and made a player and a
        // session, on the main thread on every opening, before the first picture.)
        startAnew()
        cameBehind = YtPlayback.behindHome()
        if (YtPlayback.state.value.songMode && model.stack.value.lastOrNull() == YtScreen.Player) YtPlayback.setVideoShown(true)
        YtPlayback.resumeFromBackground()
    }

    /** When YouTube was last left (elapsed time, 0: not since it opened). */
    private var leftAt = 0L

    /**
     * Neon Tokyo OS: hours since YouTube was left and nothing plays: it opens on Home from its top,
     * a video left paused goes to Continue watching. Music (paused too) and a party stay as they are.
     */
    private fun startAnew() {
        // (nor when a Play from a phone or a headset is what brings it forward)
        if (!NeonOs.active || leftAt == 0L || YtPlayback.askedBack()) return
        val away = android.os.SystemClock.elapsedRealtime() - leftAt
        leftAt = 0L
        if (away < awayAnew || busyBehind()) return
        letGoOfVideo()
        android.util.Log.i("NeonYouTube", "back after ${away / 60_000} min: Home from its top")
        com.lumera.app.youtube.ui.YtCardMenu.close()
        model.freshStart()
    }
    /** Three hours; the tests' box says its own. */
    private var awayAnew = 3 * 3_600_000L

    /** Something of YouTube's goes on without its pages: music or a video that plays, a party, the night's question. */
    private fun busyBehind(): Boolean {
        val s = YtPlayback.state.value
        // (the night's own question is what meets one who fell asleep: [YtNight])
        // (a video stopped on a problem plays nothing, though it was to)
        return (YtPlayback.playerOrNull?.playWhenReady == true && (s.problem == null || s.songMode)) || YtParty.info.value != null || YtNight.dark.value
    }

    /** A video left paused stops; where it was is kept, for Continue watching. */
    private fun letGoOfVideo() {
        if (YtPlayback.state.value.let { it.video != null && !it.songMode }) { mini.value = false; YtPlayback.stop() }
    }

    private var leaves: kotlinx.coroutines.Job? = null

    /**
     * Neon Tokyo OS: left for so long that it would open on Home from its top anyway, its pages are
     * let go of: they stood in the memory behind Home, with their pictures, until the box was
     * restarted (the speed critic, round 21).
     */
    private fun leaveLater() {
        if (!NeonOs.active) return
        leaves?.cancel()
        leaves = lifecycleScope.launch {
            do delay(awayAnew + 60_000L) while (busyBehind())
            letGoOfVideo()
            // (music paused stays, with its place in the Control Center and on Home: only the pages go)
            YtPlayback.keepSong()
            android.util.Log.i("NeonYouTube", "left ${awayAnew / 60_000} min ago: its pages are let go of")
            finish()
        }
    }

    // Neon Tokyo OS: YouTube is a card of its own in the app switcher (Home twice)
    override fun onPause() {
        super.onPause()
        if (com.lumera.app.os.NeonOs.active && !isFinishing) com.lumera.app.launcher.RecentApps.seen(this, com.lumera.app.launcher.RecentApps.NEON_YOUTUBE)
        // (another app in front: the bass mode's chord card is no longer kept off YouTube's pages)
        resumed = false
        if (com.lumera.app.os.NeonOs.box) com.lumera.app.jam.JamSongHud.browsing = false
    }

    /** Whether YouTube's own pages (not a video, not Now Playing) were last in front; and whether this is. */
    private var hudPages = false
    private var resumed = false

    override fun onStop() = timed("onStop") {
        super.onStop()
        if (front === this) { front = null; YtFront.on.value = false; leaveLater() }
        leftAt = android.os.SystemClock.elapsedRealtime()
        // Neon Tokyo OS: Home and other apps get the UI's own mode back (music plays on, its picture is gone)
        if (claimedFor != null) {
            com.lumera.app.os.HdmiModeOwner.release(this, "youtube")
            claimedFor = null
        }
        switchHold?.cancel()
        val s = YtPlayback.state.value
        val player = YtPlayback.playerOrNull
        if (player != null) {
            // playWhenReady, not isPlaying: music between two songs or buffering is still playing
            if (player.playWhenReady && s.songMode && YtSettings.get(this).musicInBackground) YtPlayback.setVideoShown(false)
            else YtPlayback.suspendForBackground()
        }
    }

    /** Neon Tokyo OS: the network's return, which takes up again what failed without it. */
    private var netWatch: android.net.ConnectivityManager.NetworkCallback? = null

    /**
     * Neon Tokyo OS: when the network comes back, a page that couldn't load loads again, and a
     * video stopped on its error page is asked for again, without a press.
     */
    private fun watchNetwork() {
        // (the application's, never this screen's: ConnectivityManager keeps the last one made in a
        // static, which held this activity after it was destroyed; the OS health pass, run 476)
        val cm = applicationContext.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            // (the callback answers once at once for the network already there: that is no return)
            private var skip = cm.activeNetwork != null
            private var checked = true
            // Neon Tokyo OS: the network gone while music plays: how far it goes on by itself ([YtAhead])
            override fun onLost(network: android.net.Network) { if (com.lumera.app.os.NeonOs.active) gone() }
            private var goneJob: kotlinx.coroutines.Job? = null
            private fun gone() {
                if (goneJob?.isActive == true) return
                goneJob = lifecycleScope.launch {
                    delay(3_000)
                    if (!YtPlayback.onlineNow()) { if (!YtPlayback.offline.value) { YtPlayback.offline(true); offlineSaid() } }
                }
            }
            // (and back, whenever it is checked to reach the internet: a router that took longer than
            // the ten seconds below left "Offline" up for good; code critic, 25 Dec)
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
                // (a line that dropped behind a router that stayed up is a return too, though no new
                // network came: what failed meanwhile stood until a press; resilience critic, 25 Dec)
                val was = checked
                checked = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                if (NeonOs.active && checked && !was) back()
                // (and the line gone behind a router that stays up is a loss as much as the router gone: nothing stood back; critic round 79)
                if (NeonOs.active && was && !checked) gone()
                if ((YtPlayback.netAway.value != null || YtPlayback.offline.value) && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) && YtPlayback.onlineNow()) { YtPlayback.netAway(null); YtPlayback.offline(false) }
            }
            override fun onAvailable(network: android.net.Network) {
                if (skip) { skip = false; return }
                back()
            }
            private var backJob: kotlinx.coroutines.Job? = null
            private fun back() {
                if (NeonOs.active && backJob?.isActive == true) return
                backJob = lifecycleScope.launch {
                    // (until the network is checked to reach the internet, up to 10 s: asked again
                    // before it was, a song failed once more and was skipped; function critic round 13)
                    if (com.lumera.app.os.NeonOs.active) { for (i in 0 until 10) { delay(1_000); if (YtPlayback.onlineNow()) break } } else delay(1_500)
                    if (YtPlayback.onlineNow()) { YtPlayback.netAway(null); YtPlayback.offline(false) }
                    if (model.refreshIfFailed(model.tab.value)) android.util.Log.i("NeonYouTube", "network back: ${model.tab.value} loads again")
                    YtEngine.firstClientAgain()
                    model.networkBack.tryEmit(Unit)
                    YtNet.back.tryEmit(Unit)
                    YtPlayback.networkBack()
                    val s = YtPlayback.state.value
                    // (only a problem the network could have caused: a removed or private video stays as it is)
                    if (s.problem != null && s.video != null && YtPlayback.problemMayHeal()) {
                        android.util.Log.i("NeonYouTube", "network back: ${s.video.id} asked for again")
                        YtPlayback.retry(this@YouTubeActivity, byItself = true)
                    }
                }
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(cb); netWatch = cb }
        // (opened with no network: nothing tells of it being gone)
        if (com.lumera.app.os.NeonOs.active) lifecycleScope.launch { delay(1_500); YtPlayback.offline(!YtPlayback.onlineNow()) }
    }

    private suspend fun offlineSaid() {
        val n = YtPlayback.readyAhead()
        if (n < 0) return
        android.util.Log.i("NeonYouTube", "offline: $n songs after this one are on the disk")
        YtPlayback.netAway(n)
        // (over the music itself its time line says it, for as long as it lasts: the toast lay on the
        // cover for two seconds, then nothing did; looks critic round 44, m-166)
        if (model.stack.value.lastOrNull() == YtScreen.NowPlaying) return
        // (a tab says it already, beside its name and on what leads it: said there three times; whole-OS round 66)
        if (NeonOs.active && model.stack.value.isEmpty() && model.tab.value.let { it == YtTab.Home || it == YtTab.Music }) return
        model.toast(when (n) { 0 -> "No connection. This song plays on"; 1 -> "No connection. One more song is on this TV"; else -> "No connection. $n more songs are on this TV, and play on" })
    }

    private val ledBy: (YtVideo) -> Boolean = { v -> model.homeExtras.value.chosen?.second?.id == v.id }
    private val atHand: () -> List<YtVideo> = { model.homeLaid().filterNot { HomeRows.isShorts(it) }.take(6).flatMap { it.items } }

    override fun onDestroy() = timed("onDestroy") {
        netWatch?.let { cb ->
            val cm = applicationContext.getSystemService(android.net.ConnectivityManager::class.java)
            val off = { runCatching { cm?.unregisterNetworkCallback(cb) } }
            // (asked of the system on a worker: with the network service busy the main thread stood there for six
            // seconds as YouTube closed; the health pass, run 1113)
            if (NeonOs.active) kotlin.concurrent.thread(name = "yt-net-off", isDaemon = true) { off() } else off()
        }
        netWatch = null
        // (a screen opened since has put its own there; what Home last had stays for a song that plays on)
        if (com.lumera.app.youtube.ui.YtCardMenu.ledBy === ledBy) com.lumera.app.youtube.ui.YtCardMenu.ledBy = { false }
        // (one left open as YouTube was closed stood over the next one, tied to this screen; critic round 79)
        if (NeonOs.active && isFinishing) com.lumera.app.youtube.ui.YtCardMenu.close()
        com.lumera.app.youtube.ui.YtCardMenu.letGo()
        if (YtPlayback.atHand === atHand) {
            val last = model.home.value.rows
            YtPlayback.atHand = { last.filterNot { HomeRows.isShorts(it) }.take(6).flatMap { it.items } }
        }
        super.onDestroy()
        // A party ends only from its own button (or after hours of silence), never because the host
        // paused and went Home; the player lets go of the decoder only when nothing plays or waits.
        // Seconds later, not now: Neon Home shares this thread and is drawing its first frames.
        YtPlayback.screens--
        YtPlayback.releaseIfIdleSoon()
    }

    /** Neon Tokyo OS: the video and rate the TV's mode was last set for ("id@fps"), null when not ours. */
    private var claimedFor: String? = null
    private var switchHold: kotlinx.coroutines.Job? = null

    /**
     * Neon Tokyo OS: frame-rate matching for YouTube, as the film player has it. The rate is the
     * video's own, measured from its frames (YouTube calls 23.976 "24"); upright videos and sound
     * only never switch. A switch blanks the TV for a moment, so the video waits it out.
     */
    private fun matchPicture(p: YtPlayback.Picture?) {
        if (p == null) {
            if (claimedFor != null) {
                com.lumera.app.os.HdmiModeOwner.release(this, "youtube")
                claimedFor = null
                android.util.Log.i("NeonYouTube", "frame rate: nothing on screen to match, the UI's mode is back")
            }
            return
        }
        val key = "${p.videoId}@${p.fps}"
        if (claimedFor == key) return
        claimedFor = key
        // (a rate read from YouTube's rounded name alone never blanks a TV whose own mode shows it
        // evenly; and 25 and 30 fps go out at twice that, each frame shown twice, so the deck and
        // the pages over the video still move at the TV's full pace)
        val modes = com.lumera.app.os.HdmiModeOwner.read(this).first
        val own = com.lumera.app.os.HdmiModeOwner.uiMode(modes, com.lumera.app.os.DisplayPrefs.uiPick(this))
        // (twice the rate only where the TV has it at the page's own size: over an old HDMI some have 4K at 25 and not at 50)
        val twice = p.fps in 24.9f..30.1f && modes.any { it.width == own?.width && it.height == own?.height && kotlin.math.abs(it.hz - p.fps * 2f) < 0.2f }
        val rate = when {
            own != null && p.guessed && YtRates.fits(own.hz, p.fps) -> own.hz
            twice -> p.fps * 2f
            else -> p.fps
        }
        val switched = com.lumera.app.os.HdmiModeOwner.claim(this, "youtube", rate, false, p.width, p.height)
        android.util.Log.i("NeonYouTube", "frame rate ${p.videoId}: ${String.format(java.util.Locale.US, "%.3f", p.fps)} fps, ${if (switched) "the TV switches${if (YtPlayback.firstFrame.value == p.videoId) "" else " before the picture"}" else "the TV's mode stays"}")
        if (switched) holdForSwitch(p.videoId)
    }

    /** Pauses the video while the TV changes mode (the screen goes dark a moment), then plays on. */
    private fun holdForSwitch(videoId: String) {
        val player = YtPlayback.playerOrNull ?: return
        if (!player.playWhenReady) return
        player.pause()
        YtPlayback.switching.value = videoId
        val dm = getSystemService(DISPLAY_SERVICE) as android.hardware.display.DisplayManager
        val changed = kotlinx.coroutines.CompletableDeferred<Unit>()
        val listener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) { changed.complete(Unit) }
        }
        dm.registerDisplayListener(listener, android.os.Handler(mainLooper))
        switchHold?.cancel()
        switchHold = lifecycleScope.launch {
            // (paused by hand meanwhile, it stays paused: [YtPlayback.switching] is let go then)
            var stillWanted = false
            try {
                kotlinx.coroutines.withTimeoutOrNull(4_000L) { changed.await() }
                // (the TV takes a moment more to lock on to the new mode)
                delay(900)
                stillWanted = YtPlayback.switching.value == videoId
            } finally {
                dm.unregisterDisplayListener(listener)
                if (YtPlayback.switching.value == videoId) YtPlayback.switching.value = null
            }
            if (stillWanted && YtPlayback.state.value.video?.id == videoId && !player.playWhenReady) player.play()
        }
    }

    companion object {
        /** Neon Tokyo OS: YouTube is on the screen, or right behind the remote's voice panel (what is said then is said to it). */
        val onScreen: Boolean get() = front != null
        @Volatile private var front: YouTubeActivity? = null
        /** ... and it is its music one is in. */
        fun musicOnScreen(): Boolean = front?.takeIf { it::model.isInitialized }?.model?.let { m -> m.stack.value.lastOrNull().let { it == YtScreen.NowPlaying || it is YtScreen.MusicPage || (it == null && m.tab.value == YtTab.Music) } } == true
        /** Neon Tokyo OS: the account's "Save queue" while it adds the songs one by one (a second ask meanwhile does nothing). */
        private var saveQueueJob: kotlinx.coroutines.Job? = null
        /** Neon Tokyo OS: the account said to be signed out by Google, once each time the box starts. */
        private var lostSaid: String? = null
        /** Neon Tokyo OS: "Clear watched" on the account's Watch later at work. */
        private var clearJob: kotlinx.coroutines.Job? = null
        private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

        const val EXTRA_TAB = "tab"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_SIGN_IN = "signin"
        /** Neon Tokyo OS: words to search for, as they were said ([YtAsk]), and whether it is music that is asked for. */
        const val EXTRA_FIND = "find"
        const val EXTRA_FIND_MUSIC = "find_music"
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
