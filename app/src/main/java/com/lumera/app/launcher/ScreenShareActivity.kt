package com.lumera.app.launcher

import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lumera.app.R
import com.lumera.app.os.NeonOs
import com.lumera.app.os.share.ScreenShare
import com.lumera.app.os.share.ScreenShare.State
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private val Night = Color(0xFF040A16)
private val Soft = Color.White.copy(alpha = 0.72f)
private val Faint = Color.White.copy(alpha = 0.5f)
private val Cyan = Color(0xFF39C4FF)

/**
 * Neon Tokyo OS: screen sharing. A phone that picks the box from its own list (an iPhone's Screen
 * Mirroring, AirPlay in an app) opens this over whatever was on: its screen fills the TV, its music
 * plays with the cover, a video it hands over plays here. Opened from Home it waits, and says how
 * to pick the box. Back lets the phone go and closes it; so does the phone stopping.
 * Only in the OS app's manifest (OsManifestPermissions).
 */
class ScreenShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NeonOs.fullScreen(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // (an iPhone that starts sharing wakes the box and, over HDMI-CEC, the TV)
        com.lumera.app.os.WakeTv.forPhone(this, "screen sharing")
        demo(intent)
        ScreenShare.ensure(this)
        Log.i("ScreenShare", "screen opened")
        setContent { ShareScreen(onClose = { finish() }) }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        demo(intent)
    }

    override fun onDestroy() {
        if (isFinishing) ScreenShare.demo.value = null
        super.onDestroy()
    }

    // CI and screenshots: `--es demo music|mirror|video|connecting|off`
    private fun demo(intent: android.content.Intent?) {
        val what = intent?.getStringExtra("demo") ?: return
        val name = ScreenShare.name(this)
        val cover = runCatching {
            val full = android.graphics.BitmapFactory.decodeResource(resources, R.drawable.theme_deepblue_backdrop)
            val side = minOf(full.width, full.height)
            Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
        }.getOrNull()
        ScreenShare.demo.value = when (what) {
            "music" -> State.Music("Midnight Drive", "Neon Tokyo FM", "City Lights", cover, 83_000, 241_000, true)
            "mirror" -> State.Mirroring(1179f / 2556f)
            "video" -> State.Video(16f / 9f, "Shibuya at night", 42_000, 150_000, true, false)
            "connecting" -> State.Connecting(name)
            "off" -> null
            else -> State.Ready(name)
        }
        Log.i("ScreenShare", "showing $what")
    }
}

private fun State.sharing() = this is State.Mirroring || this is State.Music || this is State.Video

@Composable
private fun ShareScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val engine = remember { ScreenShare.engine }
    val none = remember { MutableStateFlow<State>(State.Off) }
    val live by (engine?.state ?: none).collectAsState()
    val demo by ScreenShare.demo.collectAsState()
    val state = demo ?: live
    val name = remember { ScreenShare.name(context) }
    val isDemo = demo != null

    // The phone stopping closes the screen (back to what was on); one opened from Home waits
    var shared by remember { mutableStateOf(false) }
    LaunchedEffect(state.sharing(), state is State.Connecting) {
        if (state.sharing()) shared = true
        else if (shared && state !is State.Connecting) {
            delay(700)
            Log.i("ScreenShare", "phone stopped, closing")
            onClose()
        }
    }
    BackHandler {
        if (state.sharing() || state is State.Connecting) engine?.letGo()
        Log.i("ScreenShare", "closed with Back")
        onClose()
    }
    // A press shows a video's time for a while
    var pressedAt by remember { mutableLongStateOf(0L) }
    // The cover leans the way the key went at the press; the song itself comes when the phone says so
    val lean = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun lean(way: Float) {
        scope.launch {
            lean.snapTo(way * 0.5f)
            lean.animateTo(way, tween(70))
            lean.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 380f))
        }
    }
    val androidReady = remember { com.lumera.app.os.share.RockchipWfd.available(context) }
    val keys = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { keys.requestFocus() } }

    Box(
        Modifier
            .fillMaxSize()
            .background(Night)
            .focusRequester(keys)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                pressedAt = SystemClock.elapsedRealtime()
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.Spacebar -> when {
                        state is State.Music || state is State.Video -> { engine?.playPause(); true }
                        // Waiting: OK readies the box for Android phones (the firmware's Miracast receiver)
                        e.key != Key.MediaPlayPause && androidReady -> { com.lumera.app.os.share.RockchipWfd.open(context); true }
                        else -> false
                    }
                    Key.DirectionLeft -> when (state) {
                        is State.Video -> { engine?.seekBy(-10_000); true }
                        is State.Music -> { lean(-1f); engine?.previous(); true }
                        else -> false
                    }
                    Key.DirectionRight -> when (state) {
                        is State.Video -> { engine?.seekBy(10_000); true }
                        is State.Music -> { lean(1f); engine?.next(); true }
                        else -> false
                    }
                    Key.MediaNext -> { lean(1f); engine?.next(); true }
                    Key.MediaPrevious -> { lean(-1f); engine?.previous(); true }
                    else -> false
                }
            }
    ) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(220)) },
            label = "ShareState"
        ) { s ->
            when (s) {
                is State.Mirroring -> MirrorView(s, demo = isDemo, onSurface = { engine?.showMirror(it) })
                is State.Video -> VideoView(s, demo = isDemo, pressedAt = pressedAt, onSurface = { engine?.showVideo(it) })
                is State.Music -> MusicView(s) { lean.value }
                else -> WaitingView(s, name, androidReady)
            }
        }
    }
    // (said once drawn, for the CI's shots)
    LaunchedEffect(state::class) { withFrameNanos { }; Log.i("ScreenShare", "drawn ${state::class.simpleName?.lowercase()}") }
}

/** Deep Blue's frosted picture, as behind every OS sheet. */
@Composable
private fun Backdrop(alpha: Float = 1f) {
    Image(
        painterResource(R.drawable.theme_deepblue_backdrop), null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().alpha(alpha)
    )
}

// ── Waiting: how to pick the box ──

@Composable
private fun WaitingView(state: State, name: String, androidOnOk: Boolean = false) {
    Box(Modifier.fillMaxSize()) {
        Backdrop()
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.horizontalGradient(0f to Night.copy(alpha = 0.78f), 0.55f to Night.copy(alpha = 0.6f), 1f to Night.copy(alpha = 0.42f)))
            }
        )
        // (the box's name stands at the right of the heading: under it, the page ran past the
        // TV's 540 dp and the YouTube line and the key hints were cut off, round 52)
        // (no eyebrow over the title and the sheets' 40 dp top keyline, as Connect your phone and the
        // room: sheets carry OsSheetTitle alone, the themes thread's call after round 53)
        // (the title on the keyline and the box's name card level with it, the hints on the sheets'
        // foot line: the bottom-aligned row pushed the title 19 px down, round 54)
        Column(Modifier.fillMaxSize().padding(start = Side, end = Side, top = 40.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    OsSheetTitle("Share your phone\u2019s screen")
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        if (state is State.Off) "Screen sharing is off. Turn it on in Settings, under Phone & sharing."
                        else "Pick this box on your phone, as on any TV. Nothing to install.",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft, lineHeight = 21.sp)
                    )
                }
                Spacer(Modifier.width(32.dp))
                NamePlate(name, connecting = state is State.Connecting, off = state is State.Off)
            }
            Spacer(Modifier.height(30.dp))
            // (both cards as tall as the taller, their notes on one line at the foot)
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                HowCard(
                    Modifier.weight(1f).fillMaxHeight(), Glyph.AirPlay, "iPhone or iPad",
                    listOf("Open Control Center", "Tap Screen Mirroring", "Choose $name"),
                    "Music and videos: tap AirPlay in the app, then $name"
                )
                HowCard(
                    Modifier.weight(1f).fillMaxHeight(), Glyph.Cast, "Android",
                    if (androidOnOk) listOf("Press OK here first", "On the phone: Smart View or Screen cast", "Choose $name")
                    else listOf("Swipe down to Quick settings", "Tap Smart View or Screen cast", "Choose $name"),
                    "Samsung, Xiaomi, OnePlus and more; not Pixel phones"
                )
            }
            Spacer(Modifier.height(14.dp))
            YouTubeLine(name)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                if (androidOnOk) SheetHint(HintMark.Ok, "Android phone")
                SheetHint("Back", "Close")
            }
        }
    }
}

/** The box's name as phones list it, lit, with whether it is ready. */
@Composable
private fun NamePlate(name: String, connecting: Boolean, off: Boolean) {
    Row(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(start = 18.dp, end = 24.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(Glyph.TvScreen, Cyan, Modifier.size(40.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            BasicText(name, style = TextStyle(fontFamily = OutfitFamily, fontSize = 24.sp, color = Color.White))
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!off) { LookingDot(); Spacer(Modifier.width(8.dp)) }
                BasicText(
                    when {
                        off -> "Not on offer"
                        connecting -> "A phone is connecting…"
                        else -> "Ready. Phones nearby list it by this name"
                    },
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Soft)
                )
            }
        }
    }
}

@Composable
private fun HowCard(modifier: Modifier, glyph: Glyph, title: String, steps: List<String>, note: String) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(glyph, Color.White, Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
            BasicText(title, style = TextStyle(fontFamily = OutfitFamily, fontSize = 18.sp, color = Color.White))
        }
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            steps.forEachIndexed { i, s -> OsStep(i + 1, s) }
        }
        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.weight(1f))
        BasicText(note, style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The YouTube app's own way: the box is under Cast (any phone, Pixel too), or linked with a code. */
@Composable
private fun YouTubeLine(name: String) {
    // (as wide as the two cards above it: round 53 saw it stop short at two thirds)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(Glyph.YouTube, Color.White, Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        BasicText("YouTube app", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White))
        Spacer(Modifier.width(14.dp))
        BasicText(
            "Tap Cast on any video and choose $name. The phone becomes the remote.",
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Faint), maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

// ── The phone's screen ──

/** A surface the receiver draws into, as wide as [aspect] allows in the middle of the TV. */
@Composable
private fun FittedSurface(aspect: Float, demo: Boolean, onSurface: (android.view.Surface?) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val screen = maxWidth / maxHeight
        val (w, h) = if (aspect >= screen) maxWidth to maxWidth / aspect else maxHeight * aspect to maxHeight
        Box(Modifier.size(w, h)) {
            AndroidView(
                factory = { c ->
                    SurfaceView(c).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) = onSurface(holder.surface)
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                            override fun surfaceDestroyed(holder: SurfaceHolder) = onSurface(null)
                        })
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            // (no phone in the CI: its place shows the frosted picture, so the shot shows the frame)
            if (demo) Image(painterResource(R.drawable.theme_deepblue_backdrop), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
    DisposableEffect(Unit) { onDispose { onSurface(null) } }
}

@Composable
private fun MirrorView(state: State.Mirroring, demo: Boolean, onSurface: (android.view.Surface?) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        // A phone held upright leaves the sides: Deep Blue's night there, dimmed, not black bars
        if (state.aspect < 1.5f) {
            Backdrop(alpha = 0.32f)
            Box(Modifier.fillMaxSize().background(Night.copy(alpha = 0.35f)))
        }
        FittedSurface(state.aspect, demo, onSurface)
        SharingPill("Sharing your screen", Modifier.align(Alignment.TopCenter).padding(top = 22.dp))
        // (an upright phone leaves room at the side: what it is stays said there, quietly, once the
        // pill has gone; a mirror with no word at all read as a stray picture, whole-OS round 58)
        if (state.aspect < 1.5f) MarginCue(Modifier.align(Alignment.CenterStart).padding(start = 54.dp))
    }
}

/** What fills the screen, said in the dimmed room beside an upright phone's picture. */
@Composable
private fun MarginCue(modifier: Modifier) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(4600); shown = true }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(700), label = "MarginCue")
    if (a <= 0f) return
    Column(modifier.alpha(a), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonGlyph(Glyph.Phone, Cyan.copy(alpha = 0.8f), Modifier.size(26.dp))
        BasicText("FROM YOUR PHONE", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
        BasicText("Screen mirroring", style = TextStyle(fontFamily = OutfitFamily, fontSize = 19.sp, color = Soft))
        Spacer(Modifier.height(4.dp))
        SheetHint("Back", "Stop")
    }
}

/** The word that sharing has begun, at the top, gone after a few seconds. */
@Composable
private fun SharingPill(text: String, modifier: Modifier) {
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(4200); shown = false }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 240 else 600), label = "SharingPill")
    if (a <= 0f) return
    Row(
        modifier
            .alpha(a)
            .clip(RoundedCornerShape(50))
            .background(Night.copy(alpha = 0.72f))
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(Glyph.Phone, Cyan, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicText(text, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White))
        Spacer(Modifier.width(14.dp))
        SheetHint("Back", "Stop")
    }
}

// ── A video the phone handed over ──

@Composable
private fun VideoView(state: State.Video, demo: Boolean, pressedAt: Long, onSurface: (android.view.Surface?) -> Unit) {
    Box(Modifier.fillMaxSize()) {
        FittedSurface(state.aspect, demo, onSurface)
        // The time for a few seconds after a press, and at the start
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(pressedAt) { now = SystemClock.elapsedRealtime(); delay(4000); now = SystemClock.elapsedRealtime() }
        val opened = remember { SystemClock.elapsedRealtime() }
        val show = !state.playing || now - maxOf(pressedAt, opened) < 4000
        val a by animateFloatAsState(if (show) 1f else 0f, tween(400), label = "VideoBar")
        if (a > 0f) Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .alpha(a)
                .drawBehind { drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Night.copy(alpha = 0.85f))) }
                .padding(start = Side, end = Side, top = 60.dp, bottom = 30.dp)
        ) {
            BasicText("FROM YOUR PHONE", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Faint))
            if (state.title.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                BasicText(state.title, style = TextStyle(fontFamily = OutfitFamily, fontSize = 24.sp, color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(12.dp))
            TimeLine(state.positionMs, state.durationMs, state.playing && !state.buffering)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                SheetHint(HintMark.Ok, if (state.playing) "Pause" else "Play")
                SheetHint("◀ ▶", "10 seconds")
                SheetHint("Back", "Stop")
            }
        }
    }
}

// ── Music from the phone ──

@Composable
private fun MusicView(state: State.Music, lean: () -> Float) {
    // (a key that never reached the phone: said once, where the keys are told)
    val missed by ScreenShare.missed.collectAsState()
    var silent by remember { mutableStateOf(false) }
    LaunchedEffect(missed) {
        if (missed == 0L || SystemClock.elapsedRealtime() - missed > 1_000L) return@LaunchedEffect
        silent = true; delay(3_200); silent = false
    }
    Box(Modifier.fillMaxSize()) {
        val cover = remember(state.cover) { state.cover?.asImageBitmap() }
        // The cover's own light behind it all
        if (cover != null) Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(60.dp).alpha(0.55f))
        else Backdrop(alpha = 0.8f)
        Box(Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.horizontalGradient(0f to Night.copy(alpha = 0.5f), 1f to Night.copy(alpha = 0.78f)))
        })
        Row(
            Modifier.fillMaxSize().padding(start = Side + 40.dp, end = Side + 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(300.dp)
                    .graphicsLayer { translationX = lean() * 18.dp.toPx() }
                    .drawBehind {
                        drawRoundRect(
                            Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), center = Offset(size.width / 2, size.height * 0.56f), radius = size.width * 0.7f),
                            topLeft = Offset(-40f, -20f), size = Size(size.width + 80f, size.height + 80f), cornerRadius = CornerRadius(60f)
                        )
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center
            ) {
                if (cover != null) Image(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else NeonGlyph(Glyph.Note, Color.White.copy(alpha = 0.8f), Modifier.size(96.dp))
            }
            Spacer(Modifier.width(48.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NeonGlyph(Glyph.AirPlay, Cyan, Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    BasicText("FROM YOUR PHONE", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, letterSpacing = 1.6.sp, color = Soft))
                }
                Spacer(Modifier.height(10.dp))
                BasicText(state.title.ifBlank { "Playing from your phone" }, style = TextStyle(fontFamily = OutfitFamily, fontSize = 34.sp, color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (state.artist.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    BasicText(state.artist, style = TextStyle(fontFamily = OutfitFamily, fontSize = 19.sp, color = Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (state.album.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(state.album, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(28.dp))
                TimeLine(state.positionMs, state.durationMs, state.playing)
                Spacer(Modifier.height(22.dp))
                if (silent) BasicText("Your phone didn\u2019t answer. Try again on the phone.", style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White), maxLines = 1)
                else Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    SheetHint(HintMark.Ok, if (state.playing) "Pause" else "Play")
                    SheetHint("◀ ▶", "Previous, next")
                    SheetHint("Back", "Stop")
                }
            }
        }
    }
}

/** Where a song or video is, counting on between the phone's words while it plays. */
@Composable
private fun TimeLine(positionMs: Long, durationMs: Long, playing: Boolean) {
    val since = remember(positionMs, playing) { SystemClock.elapsedRealtime() }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(positionMs, playing) {
        while (playing) { delay(500); tick = SystemClock.elapsedRealtime() }
    }
    val at = (positionMs + if (playing) (maxOf(tick, since) - since) else 0L).coerceIn(0L, maxOf(durationMs, 0L).takeIf { it > 0 } ?: Long.MAX_VALUE)
    val part = if (durationMs > 0) (at.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            val r = CornerRadius(size.height / 2)
            drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = r)
            if (durationMs > 0) drawRoundRect(Color.White, size = Size(size.width * part, size.height), cornerRadius = r)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            BasicText(clock(at), style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Soft))
            Spacer(Modifier.weight(1f))
            if (durationMs > 0) BasicText("\u2212" + clock(durationMs - at), style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Soft))
        }
    }
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
