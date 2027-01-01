package com.lumera.app.launcher

import com.lumera.app.ui.player.base.letGo
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.animation.Crossfade
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.delay

/** A capture's card on the Games tab: the picture itself, the game and when at its foot; three and the wall fill the row. */
internal val CaptureTile = 234.dp to 132.dp

/** The white rim of a card that is all picture: over it, as the picture hides the glass's own light. */
@Composable
internal fun PictureRim(focused: Boolean, shape: RoundedCornerShape) {
    val l by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 140 else 160), label = "pictureRim")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = l }.border(2.5.dp, Color.White, shape))
}

/** "Today 21:04", "Yesterday 18:30", "Monday 12:10", "12 December": when a capture was kept. */
internal fun captureWhen(context: android.content.Context, at: Long, now: Long = System.currentTimeMillis()): String {
    val day = 86_400_000L
    val zone = java.util.TimeZone.getDefault()
    fun dayOf(t: Long) = (t + zone.getOffset(t)) / day
    val gap = dayOf(now) - dayOf(at)
    val clock = com.lumera.app.os.osClock(context, at)
    return when {
        gap <= 0L -> "Today $clock"
        gap == 1L -> "Yesterday $clock"
        gap < 7L -> java.text.SimpleDateFormat("EEEE", java.util.Locale.ENGLISH).format(java.util.Date(at)) + " $clock"
        else -> java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH).format(java.util.Date(at))
    }
}

@Composable
internal fun CaptureCard(
    capture: GameCapture.Capture,
    shape: RoundedCornerShape,
    onFocusColor: (String?, String, Color) -> Unit,
    onSpot: (Spot) -> Unit,
    /** Not seen on this tab before, and how many such stand before it. */
    new: Boolean = false,
    after: Int = 0,
    onDeveloped: () -> Unit = {},
    /** Whether the tab has been moved down to where this row is. */
    scrolledTo: () -> Boolean = { true },
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val brand = Color(0xFF39C6FF)
    CaptureShapes.changed
    // (as wide as its own picture asks, at the row's one height: nothing cut off it)
    val own = CaptureShapes.of(capture)
    NeonTile(
        width = (CaptureTile.second * own.aspect).coerceIn(138.dp, CaptureTile.first),
        height = CaptureTile.second,
        shape = shape,
        color = Color(0xFF0B1228),
        onClick = onClick,
        onFocus = { onFocusColor(null, capture.game, brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        // (on the card itself: with the words it lifted off it in focus, square at the corners; whole-OS round 64)
        onGlass = { focused ->
        // The picture made small by the system's own media store (run 162: a sized image request
        // for it drew nothing on the card, while the full picture opened fine)
        val t = rememberHung(capture, 480)
        // (whole on the screen, not only its top edge at the foot: it came up where nobody saw it)
        var stands by remember { mutableStateOf(!new) }
        // (and still there after a moment: as the tab opens, the rows over it may not have come yet)
        var whole by remember { mutableStateOf(false) }
        LaunchedEffect(whole) { if (whole && !stands) { delay(if (scrolledTo()) 250 else 2500); stands = true } }
        // (one not seen before comes up as a print does in the darkroom's tray)
        val come by rememberDeveloping(new, after, ready = t != null && stands, onDone = onDeveloped)
        if (t != null) HungPicture(
            t, own, said = capture.game, filter = developed(come),
            modifier = Modifier.fillMaxSize()
                .then(if (stands) Modifier else Modifier.onGloballyPositioned { at -> whole = at.boundsInWindow().let { it.height > at.size.height * 0.85f && it.width > at.size.width * 0.5f } })
                .clip(shape)
        )
        Box(Modifier.fillMaxSize().clip(shape).background(Brush.verticalGradient(0.38f to Color.Transparent, 0.72f to Color(0xFF040914).copy(alpha = 0.62f), 1f to Color(0xFF040914).copy(alpha = 0.88f))))
        PictureRim(focused, shape)
        }
    ) {
        // The game and when, inside the card at its foot over a shade, as a photo's caption is
        // (round 22: written under the card, it floated alone when the row slid up under the tabs)
        Box(
            Modifier.fillMaxSize()
        ) {
            // A clip says so at its corner, with its length, as a video's card does
            if (capture.clip) ClipMark(capture.videoMs, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 9.dp)) {
                BasicText(
                    capture.game,
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White),
                    maxLines = 1
                )
                BasicText(
                    captureWhen(context, capture.at),
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f)),
                    maxLines = 1
                )
            }
        }
    }
}

/** Where a clip is as it plays, "0:05" (counted down to the second it has reached). */
internal fun clipClock(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

internal fun clipLength(ms: Long): String {
    val s = ((ms + 500L) / 1000L).coerceAtLeast(1L)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** A small play mark and a clip's length, in a dark pill at its card's corner. */
@Composable
internal fun ClipMark(ms: Long, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF040914).copy(alpha = 0.72f))
            .padding(start = 7.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(Glyph.Play, Color.White, Modifier.size(9.dp), plain = true)
        Spacer(Modifier.width(4.dp))
        BasicText(clipLength(ms), style = TextStyle(fontFamily = OutfitFamily, fontSize = 10.5.sp, color = Color.White))
    }
}

/**
 * A clip playing in the viewer's frame, round and round, with its sound: drawn on a TextureView so
 * the frame's round corners cut it (a SurfaceView would stand square over them). Until its first
 * picture the card's small copy shows under it.
 */
@Composable
internal fun ClipPlayer(
    uri: android.net.Uri,
    playing: Boolean,
    modifier: Modifier = Modifier,
    /** Its picture alone: something else has the sound. */
    silent: Boolean = false,
    onProgress: (atMs: Long, ofMs: Long) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val player = remember(uri) {
        androidx.media3.exoplayer.ExoPlayer.Builder(context).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(uri))
            repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
            playWhenReady = true
            if (silent) {
                volume = 0f
                // (its sound isn't even read: the room's own music plays on)
                trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build()
            }
            prepare()
        }
    }
    androidx.compose.runtime.DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() { android.util.Log.i("HomeCaptures", "clip playing") }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                android.util.Log.w("HomeCaptures", "clip couldn't play: ${error.errorCodeName}")
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.letGo() }
    }
    com.lumera.app.livetv.PlayerRests(player, live = false)
    // OK pauses and plays it again
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    // Where it is, for the line under it and the time in its words
    LaunchedEffect(player) {
        while (true) {
            val of = player.duration
            onProgress(player.currentPosition.coerceAtLeast(0L), if (of > 0L) of else 0L)
            kotlinx.coroutines.delay(200)
        }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx -> android.view.TextureView(ctx).also { player.setVideoTextureView(it) } },
        modifier = modifier
    )
}

private val ViewOut = androidx.compose.animation.core.CubicBezierEasing(0.3f, 0.1f, 0.1f, 1f)
private val ViewIn = androidx.compose.animation.core.CubicBezierEasing(0.5f, 0f, 0.2f, 1f)

/** What can be done with a capture, as the rows beside it say: the first is what OK does as it opens. */
private enum class Act(val glyph: Glyph) { Whole(Glyph.Expand), Play(Glyph.Play), Home(Glyph.TvScreen), Face(Glyph.Gamepad), Album(Glyph.Picture), Send(Glyph.Phone), Delete(Glyph.Bin) }

private val StillActs = listOf(Act.Whole, Act.Home, Act.Face, Act.Album, Act.Send, Act.Delete)
private val ClipActs = listOf(Act.Play, Act.Send, Act.Delete)

private fun useOf(a: Act): CaptureUse.Use? = when (a) { Act.Home -> CaptureUse.Use.Home; Act.Face -> CaptureUse.Use.Face; Act.Album -> CaptureUse.Use.Album; else -> null }

/**
 * A capture over the whole screen: the picture as it was kept, the game and when beside it, and what
 * can be done with it under that. Left and right go through the others, Up and Down through what can
 * be done, OK does it, Back leaves. (Send and Delete were Up and Down, told only at the foot; with
 * Home, the album and its game's picture there are more of them than there are keys.)
 */
@Composable
internal fun CaptureViewer(
    captures: List<GameCapture.Capture>,
    start: Int,
    onDeleted: (GameCapture.Capture) -> Unit = {},
    /** The one shown now, by its place in the list. */
    onAt: (Int) -> Unit = {},
    /** The frame it was pressed in, on the screen: the picture grows out of it and goes back into it. */
    from: androidx.compose.ui.geometry.Rect? = null,
    onClose: () -> Unit
) {
    if (captures.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var at by remember { mutableIntStateOf(start.coerceIn(0, captures.size - 1)) }
    // How far out of its frame it is: the room and the words come once the picture is nearly there
    val out = remember { androidx.compose.animation.core.Animatable(0f) }
    var placed by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val pressed = remember { captures.getOrNull(start)?.uri }
    var leaving by remember { mutableStateOf(false) }
    val still = com.lumera.app.os.OsAccess.still
    LaunchedEffect(Unit) { out.animateTo(1f, tween(if (still) 160 else 320, easing = ViewOut)) }
    fun close() {
        if (leaving) return
        leaving = true
        scope.launch { out.animateTo(0f, tween(if (still) 120 else 230, easing = ViewIn)); onClose() }
    }
    if (at > captures.size - 1) at = captures.size - 1
    // (a delete leaves another one at the same place)
    LaunchedEffect(at, captures) { onAt(at) }
    // The row OK does, kept as one browses on, so ten can be put in the album with Right and OK
    var act by remember { mutableStateOf(Act.Whole) }
    val acts = if (captures[at].clip) ClipActs else if (gameNamed(captures[at].game) == null) StillActs - Act.Face else StillActs
    val chosen = if (act in acts) act else acts.first()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.album.AlbumStore.load(context) } }
    // OK pressed once: the foot asks before the picture goes (OK again deletes, Back keeps it)
    var asking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // The answer lit while it asks: Keep first, so OK pressed twice by habit never loses a picture
    // (critic round 33: Delete was lit and OK said Delete); Left and Right choose
    var deleteLit by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // A clip: paused by OK, and where it is in its length
    var paused by remember { mutableStateOf(false) }
    var clipAt by remember { mutableStateOf(0L) }
    var clipOf by remember { mutableStateOf(0L) }
    // A still: OK shows it on the whole screen, without its words, and OK or Back again brings
    // them back (round 36: OK deleted a still while ▼ deleted a clip; now ▼ deletes both)
    var full by remember { mutableStateOf(false) }
    val fullShown by androidx.compose.animation.core.animateFloatAsState(if (full) 1f else 0f, tween(if (full) 280 else 220), label = "captureFull")
    // (full screen goes on from still to still, for looking through them)
    LaunchedEffect(at) { paused = false; clipAt = 0L; clipOf = 0L; if (captures.getOrNull(at)?.clip != false) full = false }
    // Up: the code that takes this one to a phone, beside it where its words are (whole-OS rounds
    // 58-60 and games visual critic 9: the way there was four steps in words)
    var sending by remember { mutableStateOf(false) }
    // (the code by the capture it is for: browsing on, the next one's comes, never one under another's words)
    var code by remember { mutableStateOf<Pair<android.net.Uri, android.graphics.Bitmap>?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    var taken by remember { mutableStateOf<android.net.Uri?>(null) }
    LaunchedEffect(sending, at, captures) {
        if (!sending) { com.lumera.app.os.GameDropPage.shareClosed(); return@LaunchedEffect }
        val c = captures.getOrNull(at) ?: return@LaunchedEffect
        taken = null
        val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.lumera.app.os.GameDropPage.share(context, c) {
                taken = c.uri
                android.util.Log.i("HomeCaptures", "opened on a phone")
            }?.let { com.lumera.app.ui.profiles.qrCode(it, 360) }
        }
        noNetwork = made == null
        if (made != null) code = c.uri to made
        android.util.Log.i("HomeCaptures", if (made != null) "code shown ${at + 1}" else "code: no network")
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { com.lumera.app.os.GameDropPage.shareClosed() } }
    val focus = remember { FocusRequester() }
    // Every picture starts as the small copy its card already drew, so the frame is never empty
    // while the whole one is read (runs 50430717427 and 50434394743: the viewer stood an empty
    // frame under its caption, the card beside it showing the picture). Kept by the file, not its
    // place in the list, so a delete never shows one picture under another's words.
    val pictures = remember {
        androidx.compose.runtime.mutableStateMapOf<android.net.Uri, androidx.compose.ui.graphics.ImageBitmap>().apply {
            captures.forEach { c -> CaptureThumbs.small[c.uri]?.let { put(c.uri, it) } }
        }
    }
    val whole = remember { mutableSetOf<android.net.Uri>() }
    val unread = remember { androidx.compose.runtime.mutableStateListOf<android.net.Uri>() }
    LaunchedEffect(at, captures) {
        // The one asked for first as the system's own small copy, at once, then whole (run 181: the
        // whole 4K picture took the slow emulator longer than the CI waited, and the frame stood empty)
        val now = captures.getOrNull(at) ?: return@LaunchedEffect
        if (!pictures.containsKey(now.uri)) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { captureThumb(context, now.uri) }?.let {
                if (!pictures.containsKey(now.uri)) pictures[now.uri] = it
                android.util.Log.i("HomeCaptures", "shown ${at + 1} (small)")
            }
        }
        // (only the one shown and its neighbours whole: a 4K picture is 33 MB, and paging through
        // all 48 held a gigabyte and a half; the others go back to their small copies)
        val near = listOfNotNull(captures.getOrNull(at - 1), now, captures.getOrNull(at + 1)).map { it.uri }
        for (uri in whole.filter { it !in near }) {
            whole -= uri
            val small = CaptureThumbs.small[uri]
            if (small != null) pictures[uri] = small else pictures.remove(uri)
        }
        // (browsed on: read whole once the arrow rests; the first one opened, at once)
        if (whole.isNotEmpty() && now.uri !in whole) delay(CAPTURE_REST_MS)
        for (i in listOf(at, at + 1, at - 1)) {
            val c = captures.getOrNull(i) ?: continue
            // (one already read as a neighbour says so too: the CI waits for the word)
            if (c.uri in whole) { if (i == at) android.util.Log.i("HomeCaptures", "shown ${i + 1}"); continue }
            // A clip: its small copy under it until it plays (the player reads the file itself)
            if (c.clip) {
                // (the system's small copy, else a frame of the clip read here: games critic
                // round 2 found a clip's room flat, with no picture to light it)
                if (!pictures.containsKey(c.uri)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { captureThumb(context, c.uri) ?: clipFrame(context, c.uri) }?.let { pictures[c.uri] = it }
                whole += c.uri
                if (i == at) android.util.Log.i("HomeCaptures", "shown ${i + 1} (clip)")
                continue
            }
            val pic = kotlinx.coroutines.withContext(CaptureLane) { decodeCapture(context, c.uri) }
            if (pic == null) {
                android.util.Log.w("HomeCaptures", "couldn't read ${i + 1}")
                if (c.uri !in unread) unread += c.uri
                continue
            }
            pictures[c.uri] = pic
            whole += c.uri
            if (i == at) android.util.Log.i("HomeCaptures", "shown ${i + 1}")
        }
    }
    fun delete() {
        val c = captures.getOrNull(at) ?: return
        // (OK twice: the second found the picture gone already and said it couldn't be deleted)
        if (deleting) return
        deleting = true
        // (the question goes at the press, not once the file has gone)
        asking = false
        // (on Home it goes too, and what stood there before comes back: with it gone there was no way back to that)
        val home = !c.clip && CaptureUse.used(context, CaptureUse.Use.Home, c)
        scope.launch {
            val gone = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { GameCapture.delete(context, c.uri) }
            } finally {
                deleting = false
            }
            if (gone) {
                android.util.Log.i("HomeCaptures", "deleted ${at + 1} of ${captures.size}")
                CaptureThumbs.small.remove(c.uri)
                CaptureUse.behind { LastKept.again(context.applicationContext, c.game) }
                pictures.remove(c.uri)
                failed = false
                if (home) CaptureUse.ask(context, CaptureUse.Use.Home, c, on = false)
                onDeleted(c)
            } else {
                android.util.Log.w("HomeCaptures", "couldn't delete ${at + 1}")
                failed = true
            }
        }
    }
    val night = remember { Brush.radialGradient(listOf(Color(0xFC0E1730), Color(0xFF04070F)), radius = 1700f) }
    fun words() = ((out.value - 0.6f) / 0.4f).coerceIn(0f, 1f)
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(view) {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        LaunchedEffect(Unit) { android.util.Log.i("HomeCaptures", "viewing ${captures.size}") }
        var hasFocus by remember { mutableStateOf(false) }
        FocusOnceShown(focus) { hasFocus }
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(night, alpha = out.value) }
                .focusRequester(focus)
                .onFocusChanged { hasFocus = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { e ->
                    // Back while the foot asks keeps the picture and leaves the viewer open (both
                    // halves of the press, or the dialog's own Back would still close it)
                    if (e.key == Key.Back && asking) {
                        if (e.type == KeyEventType.KeyUp) asking = false
                        return@onPreviewKeyEvent true
                    }
                    // (Back on a still shown whole goes back to it framed, the viewer stays)
                    if (e.key == Key.Back && full) {
                        if (e.type == KeyEventType.KeyUp) full = false
                        return@onPreviewKeyEvent true
                    }
                    // (Back with the code up puts it away first)
                    if (e.key == Key.Back && sending) {
                        if (e.type == KeyEventType.KeyUp) sending = false
                        return@onPreviewKeyEvent true
                    }
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (leaving) return@onPreviewKeyEvent true
                    when (e.key) {
                        Key.DirectionLeft -> {
                            if (asking) deleteLit = true
                            else if (at > 0) { at--; failed = false }
                            true
                        }
                        Key.DirectionRight -> {
                            if (asking) deleteLit = false
                            else if (at < captures.size - 1) { at++; failed = false }
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            val c = captures.getOrNull(at)
                            // (held down it does what it does once: a switch would flicker)
                            if (e.nativeKeyEvent.repeatCount > 0 || c == null) return@onPreviewKeyEvent true
                            if (asking) { if (deleteLit) delete() else asking = false }
                            else if (full) { full = false; android.util.Log.i("HomeCaptures", "still framed") }
                            else if (sending) sending = false
                            else when (chosen) {
                                Act.Whole -> { full = true; android.util.Log.i("HomeCaptures", "still full screen") }
                                Act.Play -> {
                                    paused = !paused
                                    android.util.Log.i("HomeCaptures", if (paused) "clip paused" else "clip played")
                                }
                                Act.Send -> { failed = false; sending = true }
                                Act.Delete -> {
                                    asking = true; deleteLit = false; failed = false
                                    android.util.Log.i("HomeCaptures", "asking to delete ${at + 1}")
                                }
                                else -> useOf(chosen)?.let { u ->
                                    val on = !CaptureUse.used(context, u, c)
                                    android.util.Log.i("HomeCaptures", "${u.key} ${if (on) "on" else "off"} ${at + 1}")
                                    CaptureUse.ask(context, u, c, on)
                                }
                            }
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown -> {
                            // (a still shown whole or the code up: the first press puts that away)
                            if (full) full = false
                            else if (sending) sending = false
                            else if (!asking) {
                                val to = acts.indexOf(chosen) + if (e.key == Key.DirectionUp) -1 else 1
                                acts.getOrNull(to)?.let { act = it; android.util.Log.i("HomeCaptures", "row ${it.name}") }
                                failed = false
                            }
                            true
                        }
                        else -> false
                    }
                }
        ) {
            // The picture framed on night, its words under it, so it reads as a kept picture and
            // never as the live screen (run 50362687991: full screen, a capture of Home looked like
            // Home, and its caption sat on the picture's own words); the keys at the foot on the
            // left, where every sheet of the OS says them (critic round 31: at the foot's right here)
            // (the picture on the left keyline, its words in a column at its right reaching the
            // right keyline, the keys at the foot: round 41 found two keylines with the picture
            // centred, round 43 an empty column right of a picture whose words sat under it)
            // (round 44: the picture hung at the top over a dead band: it stands in the middle of
            // the room above the keys, its words beside it from its top line to its foot)
            // The picture's own light behind it all, soft and low, as a photo viewer lets the photo
            // colour the room (round 51: the column of words stood on a flat navy field)
            // (round 52: its colours reach the edges and the words' column, softer and a touch brighter,
            // the night over it lighter but for a pool behind the words)
            CaptureLight(captures.getOrNull(at)) { 0.62f * (1f - fullShown) * out.value }
            // (games critic round 2: the room still read nearly flat, about a fifth of the picture's
            // light; now about a third, the night deeper only behind the words)
            // (games visual critic 5: the words' column at 2.5-3.4:1 over a bright capture's glow: a
            // floor of night behind it, and a pool under the keys at the foot, so every word holds
            // 4.5:1 whatever the capture shows)
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(Brush.horizontalGradient(0f to Color(0xFF04070F).copy(alpha = 0.16f), 0.6f to Color(0xFF04070F).copy(alpha = 0.24f), 0.72f to Color(0xFF04070F).copy(alpha = 0.62f), 1f to Color(0xFF04070F).copy(alpha = 0.7f))))
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(Brush.verticalGradient(0.8f to Color.Transparent, 1f to Color(0xFF04070F).copy(alpha = 0.62f))))
            val band = 78.dp
            val words = 214.dp
            val beside = 40.dp
            val w = minOf(maxWidth - Side * 2 - words - beside, (maxHeight - 88.dp - band) * (16f / 9f))
            val h = w * (9f / 16f)
            val top = ((maxHeight - band - h) / 2).coerceAtLeast(32.dp)
            val tallest = minOf(405.dp, maxHeight - top - 72.dp).coerceAtLeast(h)
            val shape = RoundedCornerShape(16.dp)
            CaptureShapes.changed
            // (the picture and its words stand together in the middle of the TV, whatever the picture's shape: an old
            // console's had a hole between the two; visual critic 17)
            val of = captures.getOrNull(at)?.takeIf { !it.clip }?.let(CaptureShapes::of)
            val wideNow = if (of == null) w else minOf(w, (if (of.aspect < 1.5f) tallest else h) * of.aspect)
            val across by androidx.compose.animation.core.animateDpAsState(wideNow, if (still) androidx.compose.animation.core.snap() else tween(260), label = "captureWide")
            Row(
                Modifier.fillMaxSize().padding(top = top, start = ((maxWidth - across - beside - words) / 2).coerceAtLeast(Side)),
                verticalAlignment = Alignment.Top
            ) {
                Column {
                CaptureShapes.changed
                // (a still nearer square than the screen stands taller, from the same corner: in a wide
                // one's band it was small and adrift between two gaps; visual critic 15)
                val square = captures.getOrNull(at)?.takeIf { !it.clip }?.let(CaptureShapes::of)?.let { it.aspect < 1.5f } == true
                val most = if (square) tallest else h
                Box(
                    Modifier.width(across).height(most).wrapContentWidth(Alignment.Start, unbounded = true).width(w)
                ) {
                    // Each picture decoded whole at the screen's width, off the main thread; the one
                    // beside it is read ahead so browsing never waits (run 164: the viewer stood black
                    // while the image loader was still busy with a 4K picture)
                    // (to and from a clip at once: a player's own picture can't be faded, so the
                    // clip stood under the still's words for the length of the turn; games visual
                    // critic 10)
                    val wasClip = remember { BooleanArray(1) }
                    val turn: androidx.compose.animation.core.FiniteAnimationSpec<Float> = remember(at, captures) {
                        val clip = captures.getOrNull(at)?.clip == true
                        val cut = clip || wasClip[0]
                        wasClip[0] = clip
                        if (cut) androidx.compose.animation.core.snap() else tween(260)
                    }
                    Crossfade(targetState = captures.getOrNull(at), animationSpec = turn, label = "capture") { c ->
                        val pic = c?.let { pictures[it.uri] }
                        // (each in its own shape, as it hung on the wall: an old console's stood here
                        // in a wide frame with black at its sides; the words beside it never move)
                        val own = c?.let(CaptureShapes::of) ?: CaptureShapes.Whole
                        val tall = if (c?.clip == false && own.aspect < 1.5f) tallest else h
                        val wide = minOf(w, tall * own.aspect)
                        val mine = c != null && c.uri == pressed
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                        Box(
                            Modifier.size(wide, wide / own.aspect)
                                .then(if (mine) Modifier.onGloballyPositioned { placed = it.boundsInWindow() } else Modifier)
                                .graphicsLayer {
                                    val p = out.value
                                    val a = from?.takeIf { mine && !still && it.width > 12f }
                                    val b = placed
                                    if (p >= 1f) return@graphicsLayer
                                    if (a == null) { alpha = p; return@graphicsLayer }
                                    if (b == null) { alpha = 0f; return@graphicsLayer }
                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                                    scaleX = a.width / b.width + (1f - a.width / b.width) * p
                                    scaleY = a.height / b.height + (1f - a.height / b.height) * p
                                    translationX = (a.left - b.left) * (1f - p)
                                    translationY = (a.top - b.top) * (1f - p)
                                }
                                .clip(shape)
                                .background(Color.White.copy(alpha = 0.04f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                        ) {
                        if (pic != null) {
                            HungPicture(pic, own, Modifier.fillMaxSize(), said = c?.game)
                        }
                        if (c != null && c.clip) {
                            ClipPlayer(c.uri, playing = !paused, modifier = Modifier.fillMaxSize()) { a, of -> clipAt = a; clipOf = of }
                            Box(Modifier.fillMaxSize()) {
                            if (paused) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier.size(72.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFF050A1A).copy(alpha = 0.6f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // (paused: the play mark, what OK does next, as the film player shows it)
                                    NeonGlyph(Glyph.Play, { Color.White }, Modifier.size(30.dp).padding(start = 3.dp), plain = true)
                                }
                            }
                            }
                        } else if (pic == null && c != null && c.uri in unread) {
                            // Said, never an empty frame: the file was moved or can't be read
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                BasicText(
                                    "Couldn\u2019t open this capture",
                                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f))
                                )
                            }
                        }
                        }
                        }
                    }
                }
                // A clip's timeline under its frame, as wide as the picture: a track that reads
                // even before it plays, how far it has played in the OS's blue, and where it is
                // (round 47: a line inside the frame's foot vanished into the picture's edge, and
                // the clip read as a still with no time to it)
                val clipNow = captures.getOrNull(at)
                if (clipNow != null && clipNow.clip) {
                    Spacer(Modifier.height(14.dp))
                    val f = if (clipOf > 0L) (clipAt.toFloat() / clipOf).coerceIn(0f, 1f) else 0f
                    Box(Modifier.width(w).height(10.dp), contentAlignment = Alignment.CenterStart) {
                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.22f)))
                        Box(Modifier.fillMaxWidth(f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF39C4FF)))
                        Box(
                            Modifier
                                .graphicsLayer { translationX = (w.toPx() - 10.dp.toPx()) * f }
                                .size(10.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(Color.White)
                        )
                    }
                    // Its time right under the line: how far in at the start, its length at the
                    // end (games visual critic 8: said 400 px away in the column beside it)
                    Row(Modifier.width(w).padding(top = 6.dp)) {
                        val clock = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.74f), fontFeatureSettings = "tnum")
                        BasicText(clipClock(clipAt), style = clock, maxLines = 1)
                        Spacer(Modifier.weight(1f))
                        BasicText(clipLength(clipOf.takeIf { it > 0L } ?: clipNow.videoMs), style = clock, maxLines = 1)
                    }
                }
                }
                Spacer(Modifier.width(beside))
                // The game and when, and where this one is among them (always: run 50379615568 showed
                // the picture but never the words that were to fade in with it)
                val c = captures[at.coerceIn(0, captures.size - 1)]
                Column(Modifier.width(words).height(h).graphicsLayer { alpha = words() }) {
                    BasicText(c.game, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 28.sp, color = Color.White, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    val quiet = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, lineHeight = 21.sp, color = Color.White.copy(alpha = 0.66f))
                    when {
                        asking -> BasicText(
                            // (the question a line of its own: round 52 found "It" left alone at the end of the first)
                            if (c.clip) "Delete this clip?\nIt can\u2019t be brought back." else (if (CaptureUse.used(context, CaptureUse.Use.Home, c)) "Delete this screenshot?\nHome goes back to its picture before." else "Delete this screenshot?\nIt can\u2019t be brought back."),
                            style = quiet.copy(color = Color.White.copy(alpha = 0.85f))
                        )
                        // (one name for a still everywhere, "Screenshot", Captures being where they and clips go; visual critic 6)
                        failed -> BasicText(if (c.clip) "Couldn\u2019t delete this clip" else "Couldn\u2019t delete this screenshot", style = quiet)
                        else -> {
                            BasicText(captureWhen(context, c.at), style = quiet, maxLines = 1)
                            // (where this one is among them, with its facts, not alone at the foot:
                            // round 53 and games round 3 found the column empty down to it)
                            // (one form for both: "Clip · 1 of 2" as "Screenshot · 1 of 2", its time under it; games critic 4)
                            BasicText((if (c.clip) "Clip · " else "Screenshot · ") + "${at + 1} of ${captures.size}" + (if (c.clip && paused) " · Paused" else ""), style = quiet, maxLines = 1)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = if (asking) 14.dp else 0.dp)) {
                        // The question with its two answers under it, the one OK gives lit: Keep a
                        // white plate, Delete red once chosen (critic round 32: the ask was red words
                        // alone; round 33: Delete must not be what OK does first)
                        if (asking) {
                            // (the sheets' own button height, 46 dp, not half of it: visual critic 6
                            // read 32 px answers beside 46-50 px buttons on every other sheet)
                            Box(
                                // (unlit on a deep plate of its own: on 8 % white over the glow its
                                // red read at 2.5:1; games visual critic 5)
                                Modifier.heightIn(min = AnswerHeight).clip(RoundedCornerShape(50))
                                    .background(if (deleteLit) Color(0xFFE5484D) else Color(0xFF2A1116).copy(alpha = 0.9f))
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                // (one line, always: visual critic 7 read "Ke / ep" in the narrow column)
                                BasicText("Delete", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = if (deleteLit) Color.White else Color(0xFFFF9EA1)), maxLines = 1, softWrap = false)
                            }
                            Spacer(Modifier.width(12.dp))
                            Box(
                                Modifier.heightIn(min = AnswerHeight).clip(RoundedCornerShape(50))
                                    .background(if (deleteLit) Color.White.copy(alpha = 0.12f) else Color.White)
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                BasicText("Keep", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = if (deleteLit) Color.White.copy(alpha = 0.85f) else Color(0xFF0A1530)), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    if (!asking && !sending) {
                        Spacer(Modifier.height(18.dp))
                        for (a in acts) {
                            val on = useOf(a)?.let { CaptureUse.used(context, it, c) }
                            // (by itself at the foot: never one step past sending it)
                            if (a == Act.Delete) Box(Modifier.padding(vertical = 8.dp).width(148.dp).height(1.dp).background(Color.White.copy(alpha = 0.14f)))
                            ActRow(
                            if (a == Act.Play && !paused) Glyph.Pause else a.glyph,
                            when (a) {
                                Act.Whole -> "Full screen"
                                Act.Play -> if (paused) "Play" else "Pause"
                                Act.Send -> "Send to a phone"
                                Act.Delete -> "Delete"
                                else -> useOf(a)!!.let { if (on == true) it.on else it.ask }
                            },
                            lit = a == chosen, on = on
                        )
                        }
                    }
                    if (sending && !asking) {
                        Spacer(Modifier.height(18.dp))
                        SendCode(code?.takeIf { it.first == c.uri }?.second, noNetwork, opened = taken == c.uri, clip = c.clip)
                    }
                }
            }
            // (on the sheets' left keyline at the foot, where every sheet of the OS says its keys:
            // round 33 found them at the picture's edge, round 40 centred here alone)
            Row(
                Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 24.dp).graphicsLayer { alpha = words() },
                horizontalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                if (asking) {
                    SheetHint("\u25C0 \u25B6", "Choose")
                    SheetHint("OK", if (deleteLit) "Delete" else "Keep")
                    SheetHint("Back", "Cancel")
                } else {
                    if (captures.size > 1) SheetHint("\u25C0 \u25B6", "Browse")
                    val c = captures[at.coerceIn(0, captures.size - 1)]
                    if (!sending) {
                        SheetHint("\u25B2 \u25BC", "Choose")
                        SheetHint("OK", when (chosen) {
                            Act.Whole -> "Full screen"
                            Act.Play -> if (paused) "Play" else "Pause"
                            Act.Home -> if (CaptureUse.used(context, CaptureUse.Use.Home, c)) "Take it off Home" else "Put it there"
                            Act.Face -> if (CaptureUse.used(context, CaptureUse.Use.Face, c)) "The picture before" else "For ${c.game}"
                            Act.Album -> if (CaptureUse.used(context, CaptureUse.Use.Album, c)) "Take it out" else "Add it"
                            Act.Send -> "Show the code"
                            Act.Delete -> "Delete"
                        })
                    }
                    SheetHint("Back", if (sending) "Hide the code" else "Close")
                }
            }
            // A still on the whole screen, over its frame and words
            if (fullShown > 0f) {
                val c = captures.getOrNull(at)
                val pic = c?.let { pictures[it.uri] }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = fullShown }
                        .background(Color.Black)
                ) {
                    if (pic != null) Image(
                        pic, contentDescription = c?.game, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            val k = 0.94f + 0.06f * fullShown
                            scaleX = k; scaleY = k
                        }
                    )
                }
            }
        }
    }
}

/** One thing that can be done with the capture shown: the one OK does on a white plate, a use of it with its tick. */
@Composable
private fun ActRow(glyph: Glyph, words: String, lit: Boolean, on: Boolean?) {
    val k by androidx.compose.animation.core.animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 90 else 160), label = "actLit")
    val ink = androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.86f), Color(0xFF0A1022), k)
    Row(
        // (the plate reaches out over the words' keyline, so the words themselves stay on it)
        Modifier.fillMaxWidth().height(36.dp).graphicsLayer { translationX = -12.dp.toPx() }
            .clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = k)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(glyph, { ink }, Modifier.size(17.dp), plain = true)
        Spacer(Modifier.width(11.dp))
        BasicText(words, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = ink), maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
        if (on != null) {
            val o by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, tween(if (on) 180 else 120), label = "actOn")
            NeonGlyph(Glyph.Check, { androidx.compose.ui.graphics.lerp(OsChosen, Color(0xFF0B66C2), k) }, Modifier.size(17.dp).graphicsLayer { alpha = o; scaleX = 0.6f + 0.4f * o; scaleY = scaleX }, plain = true)
        }
    }
}

/**
 * The code that takes the capture shown to a phone: scanned, that one picture or clip opens there
 * with a Save button. Said under it once the phone has it open, and in words with no network.
 */
@Composable
private fun SendCode(code: android.graphics.Bitmap?, noNetwork: Boolean, opened: Boolean, clip: Boolean) {
    val rise = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (com.lumera.app.os.OsAccess.still) 0 else 260)) }
    Column(Modifier.graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 14.dp.toPx() }) {
        val words = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, lineHeight = 20.sp, color = Color.White, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
        if (noNetwork) {
            BasicText("Connect the box to your network to send it to a phone", style = words.copy(color = Color.White.copy(alpha = 0.8f)))
            return@Column
        }
        Box(
            Modifier.size(144.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(9.dp),
            contentAlignment = Alignment.Center
        ) {
            // (said once it stands on the screen: the CI shot a loading dot where the code was coming)
            if (code != null) LaunchedEffect(code) {
                androidx.compose.runtime.withFrameNanos { }
                androidx.compose.runtime.withFrameNanos { }
                android.util.Log.i("HomeCaptures", "code drawn")
            }
            if (code != null) Image(
                code.asImageBitmap(), "Code for your phone", modifier = Modifier.fillMaxSize(),
                filterQuality = androidx.compose.ui.graphics.FilterQuality.None
            ) else LookingDot()
        }
        Spacer(Modifier.height(12.dp))
        if (opened) Row(verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Check, OsChosen, Modifier.size(15.dp), plain = true)
            Spacer(Modifier.width(6.dp))
            BasicText("Open on your phone", style = words, maxLines = 1)
        } else BasicText(if (clip) "Scan to keep the clip on your phone" else "Scan to keep it on your phone", style = words)
        BasicText(
            if (opened) "Tap Save there to keep it" else "On the same Wi-Fi as the TV",
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.66f)),
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}

/** The small copies the Captures cards drew, kept for the viewer to open on at once. */
internal object CaptureThumbs {
    // (by bytes, 16 MB: some 30 of the 480x270 copies; it was a map that only ever grew)
    val small = object : android.util.LruCache<android.net.Uri, androidx.compose.ui.graphics.ImageBitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: android.net.Uri, value: androidx.compose.ui.graphics.ImageBitmap): Int = value.width * value.height * 4
    }.let(com.lumera.app.os.OsMemory::keep)
}

/** The system's own small copy of a capture (quick), or null. */
private fun captureThumb(context: android.content.Context, uri: android.net.Uri): androidx.compose.ui.graphics.ImageBitmap? =
    if (android.os.Build.VERSION.SDK_INT < 29) null else runCatching {
        context.contentResolver.loadThumbnail(uri, android.util.Size(1280, 720), null).asImageBitmap()
    }.getOrNull()

/** A frame a second into a clip, at 1280 wide (where the system keeps no small copy of it). */
private fun clipFrame(context: android.content.Context, uri: android.net.Uri): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val reader = android.media.MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        val frame = if (android.os.Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(1_000_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 1280, 720)
        else reader.getFrameAtTime(1_000_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        frame?.asImageBitmap()
    } finally { reader.release() }
}.getOrNull()

/** A capture decoded at no more than the screen's width (a 4K picture on a 4K screen whole). */
private fun decodeCapture(context: android.content.Context, uri: android.net.Uri): androidx.compose.ui.graphics.ImageBitmap? = runCatching {
    val width = context.resources.displayMetrics.widthPixels.coerceAtLeast(1280)
    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
    android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val w = info.size.width
        if (w > width) decoder.setTargetSize(width, (info.size.height.toLong() * width / w).toInt())
    }.asImageBitmap()
}.getOrNull()

/** The height of the delete question's two answers: the sheets' own buttons'. */
private val AnswerHeight = 46.dp
