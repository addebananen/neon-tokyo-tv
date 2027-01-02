package com.lumera.app.launcher

import android.app.ActivityOptions
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lumera.app.os.NeonOs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.roundToInt

/** Neon Tokyo OS, for the CI: a stand-in for what plays (`--es nowplaying video|music` with the switcher's preview). */
internal object SwitcherNow {
    @Volatile var demo: Track? = null

    /** When a preview's apps were open: the last one now, each before it further back. */
    fun ago(pkg: String, index: Int, size: Int, now: Long): Long = now - longArrayOf(0L, 24L, 190L, 1_500L, 4_400L).let { it[(size - 1 - index).coerceIn(0, it.lastIndex)] } * 60_000L

    fun ask(intent: android.content.Intent) {
        demo = if (NeonOs.active) com.lumera.app.control.NowDemo.track(intent.getStringExtra("nowplaying")) else null
    }
}

/** An app on a card of the switcher: its package and its name. */
private data class SwitcherEntry(val packageName: String, val label: String)

/** How the cards come and go: quick to start, long and soft to settle, as Apple TV's do. */
private val Glide = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)

/**
 * The app switcher, opened by pressing Home twice, made like Apple TV's: the apps opened lately as
 * big cards, the newest in front with the older ones stacked behind it on the left. Left and right
 * glide through them, OK jumps into the one in front, Up throws it off the top and closes the app
 * for good, Down goes to the Bluetooth corner and Back puts the switcher away.
 *
 * Each card shows the app as it was left when the overlay service could take a picture of it,
 * and otherwise the app's own banner.
 *
 * Neon Tokyo OS: pressed over an app, Home comes back showing the app exactly as it was left
 * ([from]), which zooms out of the screen at once. Until the second press ([open]) only that
 * picture shows, stepping back a little and fading into Home; the second press catches it and
 * settles it into its card instead, with the other cards and Home round them.
 */
@Composable
internal fun AppSwitcher(
    onDone: () -> Unit,
    onBluetooth: () -> Unit,
    onMove: () -> Unit,
    preview: List<String>? = null,
    open: Boolean = true,
    from: AppLeave.Frame? = null,
    onPeekDone: () -> Unit = {}
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val look = LocalHomeLook.current
    val homeLife = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val done by rememberUpdatedState(onDone)
    val peekDone by rememberUpdatedState(onPeekDone)

    val recent by remember { RecentApps.list(appContext) }.collectAsState()
    // Neon Tokyo OS: what plays now, said by its card ("Playing · <title>")
    val nowHub = remember { NowPlaying(appContext) }
    androidx.compose.runtime.DisposableEffect(nowHub) {
        if (NeonOs.active) nowHub.start()
        onDispose { nowHub.stop() }
    }
    val liveNow by nowHub.track.collectAsState()
    val nowTrack = if (NeonOs.active) SwitcherNow.demo ?: liveNow else null
    // Read off the main thread: which of them are still on the TV, and their names
    val entries by produceState<List<SwitcherEntry>?>(null, recent, preview) {
        val remembered = preview ?: SwitcherRules.onScreen(recent.orEmpty()).map { it.packageName }
        // Neon Tokyo OS asks the system (as root) what really runs; the remembered list shows
        // meanwhile if that takes a moment, and stands alone without root
        val system = if (preview == null && NeonOs.active) {
            async(Dispatchers.IO) { RecentApps.systemList(appContext)?.reversed() }
        } else null
        val first = system?.let { withTimeoutOrNull(380) { it.await() } }
        suspend fun named(pkgs: List<String>) = withContext(Dispatchers.IO) {
            val pm = appContext.packageManager
            pkgs.mapNotNull { pkg ->
                if (pkg == RecentApps.NEON_YOUTUBE) return@mapNotNull SwitcherEntry(pkg, YOUTUBE_NAME)
                HomeExtraApps.of(pkg)?.let { return@mapNotNull SwitcherEntry(pkg, it.label) }
                val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                when {
                    info != null -> SwitcherEntry(pkg, runCatching { pm.getApplicationLabel(info).toString() }.getOrDefault(pkg))
                    // (a preview's app the box can't see: a known name, not the package's last word:
                    // critic h4 read "Vending" for the Play Store)
                    preview != null -> SwitcherEntry(pkg, PreviewNames[pkg] ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() })
                    else -> null
                }
            }
        }
        value = named(first ?: remembered)
        if (first == null && system != null) system.await()?.let { value = named(it) }
    }
    // Closed ones go at once, before the list read again from the TV comes back without them
    var gone by remember { mutableStateOf(emptySet<String>()) }
    // Neon Tokyo OS: the app just left is the newest card, there from the first frame (before the
    // list has been read) and last in the list whatever order the system gives
    val left = from?.key
    val leftEntry = remember(left) { left?.let { SwitcherEntry(it, labelOf(appContext, it)) } }
    val apps = (entries ?: leftEntry?.let { listOf(it) })?.filter { it.packageName !in gone }?.let { list ->
        if (leftEntry == null || leftEntry.packageName in gone || list.lastOrNull()?.packageName == left) list
        else list.filter { it.packageName != left } + (list.firstOrNull { it.packageName == left } ?: leftEntry)
    }
    // (said once its cards are on screen: the CI waits for it, as a cold start on the slow
    // emulator took over 18 s and its shots caught Home)
    val listed = entries != null
    LaunchedEffect(listed) {
        if (!listed) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        android.util.Log.i("AppSwitcher", "shown ${apps?.size ?: 0} cards")
    }
    var focusKey by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }
    // The newest app has the focus as the switcher opens
    LaunchedEffect(apps) {
        if (apps != null && apps.none { it.packageName == focusKey }) focusKey = apps.lastOrNull()?.packageName
    }
    // Neon Tokyo OS: the app just left shrinks from the whole screen into its card, as on Apple TV
    val arrive = remember { Animatable(if (NeonOs.active && from != null) 1f else 0f) }
    // ...and, Home pressed only once so far, fades into Home as it steps back a little ([open] brings it back)
    val melt = remember { Animatable(1f) }
    // (read as a yes or no, so the cards don't compose again on every frame of the zoom)
    val arriving by remember { derivedStateOf { arrive.value > 0f } }
    // Only the app that was on the screen a moment ago, in the very picture it was left at, shrinks
    // into its card: opened from Home the cards simply come in, never an old picture of an app
    // that wasn't there blown up over the screen first
    val grows = remember(apps?.lastOrNull()?.packageName, left) {
        val last = apps?.lastOrNull()?.packageName
        if (NeonOs.active) last != null && last == left
        else last != null && last != context.packageName && RecentApps.hasShot(appContext, last)
    }
    LaunchedEffect(open, apps != null) {
        if (apps == null) return@LaunchedEffect
        if (open) {
            if (melt.value < 1f) launch { melt.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }
            if (arrive.value > 0f) {
                if (apps.isEmpty()) arrive.snapTo(0f) else arrive.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 300f))
            }
        } else if (from != null) {
            // Home once: a quiet fade. The app steps back only a little from the whole screen and
            // fades out into Home as it goes, Home settling from a touch closer at the same time
            // (a second press within the double-press time catches it and brings it into its card)
            // (Neon Tokyo OS, Reduce motion: no step back, only the dissolve)
            launch { melt.animateTo(0f, tween(FADE_MS, delayMillis = 30, easing = Fade)) }
            if (!com.lumera.app.os.OsAccess.still) arrive.animateTo(PEEK_REST, tween(FADE_MS + 120, easing = FastOutSlowInEasing))
            // ...and waits, unseen, until a second press could no longer come
            val wait = from.at + BtRules.DOUBLE_HOME_MS + 80L - android.os.SystemClock.uptimeMillis()
            if (wait > 0) delay(wait)
            peekDone()
        }
    }
    val focus = apps?.indexOfFirst { it.packageName == focusKey }?.takeIf { it >= 0 } ?: ((apps?.size ?: 1) - 1)

    // Neon Tokyo OS: the evening's last station. The hand can go on to it, past the last app; OK
    // there has the box turn itself off at that hour (and OK again leaves it on)
    val bedAt = remember(apps == null) {
        // (late enough that one thinks of it: the hour the household set on its evening's page)
        if (!NeonOs.box) null else {
            val at = System.currentTimeMillis()
            Bedtime.next(HomeBoard.bed(appContext, HomeProfiles.get(appContext).active().id) ?: Bedtime.FIRST, at, within = (if (preview != null) 24L else 4L) * 3_600_000L)
        }
    }
    var atBed by remember { mutableStateOf(false) }
    var bedSet by remember { mutableStateOf(preview == null && bedAt != null && SleepAt.isAt(bedAt)) }
    val bedside = animateFloatAsState(if (atBed) 1f else 0f, tween(if (com.lumera.app.os.OsAccess.still) 1 else 200), label = "bedside")
    fun sleepThen() {
        val at = bedAt ?: return
        // (shown at the press; a box that can't be set says so by staying as it was)
        bedSet = !bedSet
        if (preview == null && !SleepAt.set(if (bedSet) at else null)) bedSet = !bedSet
        com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Select)
        android.util.Log.i("AppSwitcher", "the last station, ${if (bedSet) "off at ${boardClock(at)}" else "stays on"}")
    }

    // The whole switcher's way in and out (once it is open: before that only the app left shows)
    val shown = remember { Animatable(0f) }
    LaunchedEffect(open) { if (open) shown.animateTo(1f, tween(if (NeonOs.active) 240 else 420, easing = Glide)) }
    var leaving by remember { mutableStateOf(false) }
    fun leave(then: () -> Unit = {}) {
        if (leaving) return
        leaving = true
        scope.launch {
            shown.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
            then()
            done()
        }
    }

    val requester = remember { FocusRequester() }
    LaunchedEffect(open) {
        if (!open) return@LaunchedEffect
        repeat(10) {
            withFrameNanos { }
            if (runCatching { requester.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }
    BackHandler(enabled = open && !leaving) { leave() }

    // A card thrown off the top, and the one grown to the whole screen as its app opens
    val lift = remember { Animatable(0f) }
    val zoom = remember { Animatable(0f) }

    // (Neon Tokyo OS: Up again while a card is on its way off takes the next one after it)
    var closeNext by remember { mutableStateOf(false) }
    fun close() {
        val list = apps ?: return
        val app = list.getOrNull(focus) ?: return
        if (closing != null && opening == null && NeonOs.active) closeNext = true
        if (closing != null || opening != null) return
        closing = app.packageName
        scope.launch {
            lift.snapTo(0f)
            lift.animateTo(1f, tween(if (NeonOs.active) 240 else 300, easing = CubicBezierEasing(0.5f, 0f, 0.9f, 0.6f)))
            // The neighbour on the left slides out of the stack into its place
            focusKey = list.getOrNull(SwitcherRules.afterClose(focus, list.size).let { if (it >= focus) focus + 1 else it })?.packageName
            gone = gone + app.packageName
            if (preview == null) RecentApps.close(context, app.packageName)
            closing = null
            lift.snapTo(0f)
            if (NeonOs.active && list.size == 1) leave()
        }
    }

    if (NeonOs.active) LaunchedEffect(closing, closeNext) {
        if (closing != null || !closeNext) return@LaunchedEffect
        closeNext = false
        close()
    }

    // Neon Tokyo OS: holding Up throws every card off the top, one after another, and closes them all
    val sweep = remember { Animatable(0f) }
    var sweeping by remember { mutableStateOf(false) }
    fun closeAll() {
        val list = apps ?: return
        if (sweeping || opening != null || list.isEmpty()) return
        sweeping = true
        scope.launch {
            sweep.animateTo(1f, tween(560 + 50 * list.size.coerceAtMost(6), easing = CubicBezierEasing(0.45f, 0f, 0.85f, 0.55f)))
            gone = gone + list.map { it.packageName }
            if (preview == null) list.forEach { RecentApps.close(context, it.packageName) }
            // Neon Tokyo OS: the switcher goes with the last card, no "No apps open" in between
            if (!NeonOs.active) delay(420)
            leave()
        }
    }

    fun open() {
        val app = apps?.getOrNull(focus) ?: return
        if (closing != null || opening != null) return
        opening = app.packageName
        scope.launch {
            // Neon Tokyo OS: the app is asked for at the press and starts under the card's growing
            // (the speed critic, round 25: it was asked for only as the card had grown, a third of a
            // second later); a couple of frames first, so the growing is under way before Home is busy
            if (NeonOs.active) {
                launch { zoom.animateTo(1f, tween(280, easing = Glide)) }
                delay(50)
            } else zoom.animateTo(1f, tween(340, easing = Glide))
            if (preview == null) {
                HomeApps.growFrom = { ActivityOptions.makeCustomAnimation(context, android.R.anim.fade_in, android.R.anim.fade_out).toBundle() }
                try {
                    // (Neon Tokyo OS: a classic game somebody else left behind is never gone on with as theirs:
                    // one's own place in it instead; function critic 18)
                    val theirs = if (NeonOs.active) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.os.RetroLibrary.lastIn(context, app.packageName) }?.takeIf { it.pkg == app.packageName && !com.lumera.app.os.RetroPeople.mine(context, it) } else null
                    if (theirs != null) com.lumera.app.os.RetroLibrary.play(context, theirs) else HomeApps.open(context, app.packageName)
                } finally {
                    HomeApps.growFrom = null
                }
            }
            // The app's window comes over the card; the switcher goes once it is hidden under it
            // (Neon Tokyo OS: when that is, Home itself knows: it is stopped. A clock of 900 ms bared Home
            // again under an app slower than that; speed critic, round 31. Nothing came: back at once)
            if (NeonOs.box && preview == null) {
                delay(900)
                val life = homeLife.lifecycle
                kotlinx.coroutines.withTimeoutOrNull(3_100L) {
                    while (life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && !life.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) delay(50)
                }
            } else delay(900)
            done()
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .focusRequester(requester)
            .onPreviewKeyEvent { event ->
                // Only the app being left shows yet: the remote is Home's
                if (!open) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val ours = native.keyCode in SwitcherKeys
                if (!ours) return@onPreviewKeyEvent false
                if (event.type != KeyEventType.KeyDown || leaving) return@onPreviewKeyEvent true
                val size = apps?.size ?: 0
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (atBed) { atBed = false; onMove() } else if (focus > 0 && closing == null && opening == null) {
                        focusKey = apps?.getOrNull(focus - 1)?.packageName
                        onMove()
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (focus < size - 1 && closing == null && opening == null) {
                        focusKey = apps?.getOrNull(focus + 1)?.packageName
                        onMove()
                    } else if (bedAt != null && !atBed && size > 0 && native.repeatCount == 0 && closing == null && opening == null) { atBed = true; onMove() }
                    KeyEvent.KEYCODE_DPAD_UP -> if (!atBed) when {
                        native.repeatCount == 0 -> close()
                        // Held, by time rather than repeat count: remotes (and a busy box) repeat at their own pace
                        NeonOs.active && native.eventTime - native.downTime >= 700 -> closeAll()
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> if (native.repeatCount == 0 && opening == null) leave(onBluetooth)
                    else -> if (native.repeatCount == 0) { if (atBed) sleepThen() else open() }
                }
                true
            }
            .focusable(enabled = open)
    ) {
        val density = LocalDensity.current
        val screenW = maxWidth
        val screenH = maxHeight
        val cardW = screenW * CARD_WIDTH
        val cardH = cardW * 9f / 16f
        val cardLeft = (screenW - cardW) / 2
        // (Neon Tokyo OS: a little higher, for the line with its stations under the cards: h19)
        val cardTop = (screenH - cardH) / 2 + if (NeonOs.active) 4.dp else 18.dp
        val cardWPx = with(density) { cardW.toPx() }
        val fullScale = screenW / cardW
        val toCentre = with(density) { (screenH / 2 - (cardTop + cardH / 2)).toPx() }
        val aboveTop = with(density) { (cardTop - HEADER).toPx() } + 40f

        // The home screen sinks back behind the cards
        Box(
            Modifier
                .fillMaxSize()
                // Neon Tokyo OS: the shade is down first (about 0.18 s), the cards follow it
                // (under every card: the cards beside the one in front lie below 0, so this night over
                // Home lay over them too, and they stood at a tenth of their light: h12)
                .zIndex(-100f)
                .graphicsLayer { alpha = if (NeonOs.active && !leaving) (shown.value * 2.4f).coerceAtMost(1f) else shown.value }
                .background(
                    Brush.verticalGradient(
                        // Neon Tokyo OS: Home stays in sight round the cards, stepped back into the
                        // deep-blue night (darkest behind the cards themselves, below)
                        // (a little deeper since round 17: Home's words still read beside the cards)
                        0f to (if (NeonOs.active) Color(0xC2040914) else Color.Black.copy(alpha = 0.78f)),
                        0.5f to (if (NeonOs.active) Color(0xA8040914) else Color.Black.copy(alpha = 0.62f)),
                        1f to (if (NeonOs.active) Color(0xD4040914) else Color.Black.copy(alpha = 0.82f))
                    )
                )
                .drawBehind {
                    // Neon Tokyo OS: a pool of night right behind the cards, so they stand clear of
                    // Home while Home reads at the edges
                    if (NeonOs.active) drawRect(
                        Brush.radialGradient(
                            listOf(Color(0xFF040914).copy(alpha = 0.55f), Color(0xFF040914).copy(alpha = 0.3f), Color.Transparent),
                            center = Offset(size.width * 0.46f, size.height * 0.52f),
                            radius = size.width * 0.5f
                        )
                    )
                    // A breath of the style's colour under the cards
                    drawRect(
                        Brush.radialGradient(
                            listOf(look.accent.copy(alpha = 0.16f), Color.Transparent),
                            center = Offset(size.width / 2, size.height * 0.55f),
                            radius = size.width * 0.55f
                        )
                    )
                }
        )

        if (apps != null && apps.isEmpty() && !(NeonOs.active && (sweeping || gone.isNotEmpty()))) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        alpha = shown.value
                        val s = 0.94f + 0.06f * shown.value
                        scaleX = s
                        scaleY = s
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BasicText("No apps open", style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Color.White))
                Spacer(Modifier.height(8.dp))
                BasicText("The apps you open show up here", style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 15.sp, color = Color.White.copy(alpha = 0.6f)))
            }
        }

        val lastIndex = apps?.lastIndex ?: -1
        apps?.forEachIndexed { index, app ->
            key(app.packageName) {
                val target = (index - focus).toFloat()
                // Read only where the card is drawn, so a glide redraws the cards without composing them again
                val dState = animateFloatAsState(
                    target,
                    // Neon Tokyo OS: a quicker, settled glide (about a quarter second), as tvOS moves between cards
                    if (NeonOs.active) spring(dampingRatio = 0.92f, stiffness = 560f)
                    else spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessLow * 1.6f),
                    label = "card"
                )
                val isClosing = closing == app.packageName
                val isOpening = opening == app.packageName
                val anyOpening = opening != null
                val newest = index == lastIndex
                val grown = { if (isOpening) zoom.value else if (newest && grows) arrive.value else 0f }
                // The app being left melts into Home when Home was pressed once (only that card)
                val melted = { if (newest && grows) melt.value else 1f }
                Column(
                    Modifier
                        .zIndex(if (isOpening || (newest && grows && arriving)) 10f else SwitcherRules.pose(target).z)
                        .offset(x = cardLeft, y = cardTop - HEADER)
                        .width(cardW)
                        .graphicsLayer {
                            val d = dState.value
                            val pose = SwitcherRules.pose(d)
                            val enter = if (NeonOs.active && !leaving) ((shown.value - 0.15f) / 0.85f).coerceIn(0f, 1f) else shown.value
                            val z = grown()
                            val swept = if (sweeping) (sweep.value * 1.7f - abs(index - focus) * 0.16f).coerceIn(0f, 1f) else 0f
                            val l = maxOf(if (isClosing) lift.value else 0f, swept)
                            // Coming in, the cards glide in from the right and settle (the one
                            // shrinking from the whole screen comes straight down into its place)
                            val glide = if (newest && NeonOs.active && grows) 0f else 1f
                            translationX = (pose.x + glide * (1f - enter) * (0.5f + 0.25f * abs(d))) * cardWPx
                            translationY = -l * (size.height + aboveTop) + z * toCentre
                            val s = pose.scale * (0.94f + 0.06f * enter)
                            scaleX = s + (fullScale - s) * z
                            scaleY = s + (fullScale - s) * z
                            val seen = if (glide == 0f && !leaving) 1f else enter
                            alpha = (pose.alpha * seen * (1f - (if (NeonOs.active) l else 0.6f * l))).coerceIn(0f, 1f) *
                                (if (anyOpening && !isOpening) 1f - zoom.value else 1f) * melted()
                            transformOrigin = TransformOrigin(0.5f, (HEADER + cardH / 2) / (HEADER + cardH))
                        }
                ) {
                    // (the name changes with the press, not once the cards have glided: h14)
                    val named by animateFloatAsState(if (target == 0f) 1f else 0f, androidx.compose.animation.core.snap(), label = "cardName")
                    val plays = nowTrack?.takeIf { SwitcherRules.plays(app.packageName, it.packageName, it.tag, appContext.packageName) }
                    CardHeader(
                        app,
                        now = plays,
                        // (the app being left gets its name once the switcher is open)
                        front = { (if (NeonOs.active) named else (1f - abs(dState.value) * 1.6f).coerceIn(0f, 1f)) * (1f - grown()) * (if (newest && grows) shown.value * (1f - grown()) else 1f) * (1f - bedside.value) },
                        stacked = { dState.value < -0.5f },
                        near = { (1f - abs(dState.value) * 1.6f).coerceIn(0f, 1f) },
                        // Neon Tokyo OS: only the first card of the stack shows its icon over its
                        // strip; the ones further back would pile up there
                        back = { (-dState.value - 1f).coerceAtLeast(0f) },
                        side = { dState.value }
                    )
                    CardFace(
                        app = app,
                        fresh = from?.takeIf { it.key == app.packageName }?.picture,
                        // (what plays there, when the card has no picture of its own yet: critic h3
                        // saw a playing video's card as its icon on a plain slab)
                        playing = plays?.art,
                        // (and how far it has come, a thin line along the card's foot: critic h4)
                        progress = plays?.takeIf { it.duration > 0 && it.position >= 0 }?.let { t -> { (t.positionNow().toFloat() / t.duration).coerceIn(0f, 1f) } },
                        height = cardH,
                        // (the app fading into Home is no card in focus: no lit edge till the switcher opens)
                        front = { (1f - abs(dState.value).coerceAtMost(1f)) * (if (NeonOs.active && newest && grows) shown.value else 1f) * (1f - bedside.value) },
                        // Neon Tokyo OS: the cards beside the one in front stay readable, a little
                        // darker rather than nearly gone into the night
                        shade = { if (NeonOs.active) SwitcherRules.osShade(dState.value).let { s -> s + (0.72f - s).coerceAtLeast(0f) * bedside.value } else SwitcherRules.pose(dState.value).shade },
                        flat = grown,
                        side = { dState.value },
                        tucked = target < 0f
                    )
                }
            }
        }

        // (the hour for bed stands where the app's name stood)
        if (bedAt != null) Row(
            Modifier.align(Alignment.TopStart).zIndex(2f).offset(x = cardLeft, y = cardTop - HEADER).height(40.dp)
                .graphicsLayer { alpha = bedside.value * shown.value; translationX = (1f - bedside.value) * 18.dp.toPx() },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(40.dp).background(Color(0xFF1B2C5C), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { NeonGlyph(Glyph.Moon, Color(0xFFC6D8FF), Modifier.size(23.dp), plain = true) }
            Spacer(Modifier.width(14.dp))
            BasicText("Bed ${boardClock(bedAt)}", style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Color.White))
            Spacer(Modifier.width(16.dp))
            BasicText(if (bedSet) "The box turns off then" else "The box stays on", style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 16.sp, color = Color.White.copy(alpha = 0.78f)))
        }

        // Neon Tokyo OS: when each was last open, as a line with a station for every app and the train
        // where the focus is ("Not open lately" stood alone on a card that had no picture: h19)
        if (NeonOs.active && !apps.isNullOrEmpty()) {
            val now = remember(apps.size) { System.currentTimeMillis() }
            val stops = apps.map { app ->
                LineStop(
                    app.packageName,
                    if (app.packageName == left) now else if (preview != null) SwitcherNow.ago(app.packageName, apps.indexOf(app), apps.size, now) else recent?.firstOrNull { it.packageName == app.packageName }?.at,
                    rememberTone(app),
                    playing = nowTrack?.playing == true && SwitcherRules.plays(app.packageName, nowTrack.packageName, nowTrack.tag, appContext.packageName)
                )
            }
            SwitcherLine(
                stops, focus,
                Modifier
                    .align(Alignment.TopStart)
                    .zIndex(1f)
                    .offset(x = cardLeft, y = cardTop + cardH + 12.dp)
                    .width(cardW)
                    .graphicsLayer { alpha = shown.value * (1f - zoom.value) * (1f - (sweep.value * 4f).coerceAtMost(1f)) },
                now,
                last = bedAt?.let { "${if (bedSet) "Off" else "Bed"} ${boardClock(it)}" }, toLast = atBed, lastSet = bedSet
            ) { i -> apps.getOrNull(i)?.let { StationFace(it) } }
        }

        // What the remote does, quietly under the cards (Neon Tokyo OS: on a shade of night of
        // their own, so Home's writing down there never shows through them)
        if (apps != null && NeonOs.active) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(150.dp)
                    .graphicsLayer { alpha = shown.value * (1f - zoom.value) * (1f - (sweep.value * 4f).coerceAtMost(1f)) }
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF02060C).copy(alpha = 0.62f), Color(0xFF02060C).copy(alpha = 0.78f))))
            )
        }
        if (apps != null) {
            Row(
                Modifier
                    // Neon Tokyo OS: at the foot on the left, where every sheet of the OS says its
                    // keys (round 28: centred under the cards here alone), on the line the card in
                    // front and its name start on, as a sheet's hints start on its words' line (h7:
                    // the keys at the screen's edge, the card 184 px further in)
                    .then(
                        if (NeonOs.active) Modifier.align(Alignment.BottomStart).padding(start = (screenW - cardW) / 2, bottom = 21.dp)
                        else Modifier.align(Alignment.TopCenter).offset(y = cardTop + cardH + 34.dp)
                    )
                    .graphicsLayer { alpha = shown.value * (1f - zoom.value) * 0.85f * (if (NeonOs.active) 1f - (sweep.value * 4f).coerceAtMost(1f) else 1f) },
                horizontalArrangement = Arrangement.spacedBy(if (NeonOs.active) 26.dp else 30.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (NeonOs.active) {
                    // Neon Tokyo OS: the one hint style of its sheets, the keys named in their caps
                    // and a hold said in the cap as "Hold B" is on the controller test (round 28:
                    // drawn marks here, words in caps elsewhere, "Hold:" in the words)
                    if (atBed) {
                        SheetHint("\u25C0", "Apps")
                        SheetHint("OK", if (bedSet) "Leave it on" else "Turn off then")
                    } else if (apps.isNotEmpty()) {
                        SheetHint("\u25B2", "Close app")
                        if (apps.size > 1) SheetHint("Hold \u25B2", "Close all")
                        SheetHint("OK", "Open")
                    }
                    // (what Down opens, the headphones and speakers, by the name Settings gives it:
                    // round 19, round 37)
                    SheetHint("\u25BC", "Sound output")
                } else {
                    if (apps.isNotEmpty()) {
                        Hint(up = true, "Close app")
                        Hint(up = null, "Open")
                    }
                    Hint(up = false, "Bluetooth")
                }
            }
        }
    }
}

/**
 * The app's icon over its card, and its name over the card in front. [near] is how near the card
 * is to the front, leaving out its growing to the whole screen as it opens.
 */
/**
 * One line of [text] cut by the letter into one "…" where it has to be, its box only as wide as its
 * letters: Compose's own cut keeps the box as wide as the room, so what follows it stood a gap away.
 */
@Composable
private fun FittedLine(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val max = constraints.maxWidth
        val shown = remember(text, style, max) {
            fun width(s: String) = measurer.measure(s, style = style, softWrap = false, maxLines = 1).size.width
            if (max == androidx.compose.ui.unit.Constraints.Infinity || width(text) <= max) text else {
                var lo = 0
                var hi = text.length
                while (lo < hi) {
                    val mid = (lo + hi + 1) / 2
                    if (width(text.take(mid).trimEnd() + "\u2026") <= max) lo = mid else hi = mid - 1
                }
                SwitcherRules.cutAt(text, lo) + "\u2026"
            }
        }
        BasicText(shown, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

@Composable
private fun CardHeader(app: SwitcherEntry, now: Track? = null, front: () -> Float, stacked: () -> Boolean, near: () -> Float = front, back: () -> Float = { 0f }, side: () -> Float = { 0f }) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val art = remember(app.packageName) { artOf(context, app.packageName) }
    // (whether the load is over: an app whose icon will not load shows its initial, not an empty
    // slot, as Play Store on the emulator does: critic h6)
    var tried by remember(art) { mutableStateOf(art == null) }
    if (NeonOs.active) LaunchedEffect(art) { delay(160); tried = true }
    val icon by produceState<ImageBitmap?>(art?.let { AppArt.cached(it, false) }, art) {
        if (value == null && art != null) value = AppArt.load(context, art, banner = false)
        tried = true
    }
    // Neon Tokyo OS: the card in front has its own icon and its name over its left edge. The cards
    // beside it show none there: their own face carries the app's icon in the strip that is seen
    // (round 23: an icon over the next card besides the one in it read as a stray copy)
    if (NeonOs.active) {
        Row(Modifier.height(HEADER).padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(40.dp)
                    .graphicsLayer {
                        alpha = front()
                        shape = RoundedCornerShape(10.dp)
                        clip = true
                    }
            ) {
                // The OS's own YouTube on a box without the YouTube app has no icon to borrow: it
                // shows its own red mark there rather than an empty slot (critic h2)
                val ownMark = app.packageName == RecentApps.NEON_YOUTUBE && art == null
                // (an app inside Neon Tokyo, the Dojo: its own icon)
                val extra = HomeExtraApps.of(app.packageName)
                // (an app the box has no icon of at all: its initial, as its card shows it, not an
                // empty slot beside its name: critic h5)
                val letter = icon == null && tried && !ownMark && extra == null
                val shownIcon by animateFloatAsState(if (icon != null || ownMark || extra != null || letter) 1f else 0f, tween(200), label = "switcherIcon")
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = shownIcon }.background(if (ownMark) Color(0xFF1C0D12) else Color.White.copy(alpha = 0.12f)))
                icon?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shownIcon }) }
                if (letter) BasicText(
                    app.label.take(1).uppercase(),
                    modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = shownIcon },
                    style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Color.White)
                )
                if (ownMark) YouTubePlate(40.dp, Modifier.graphicsLayer { alpha = shownIcon })
                if (extra != null) ExtraIcon(extra, 40.dp, Modifier.graphicsLayer { alpha = shownIcon })
            }
            Spacer(Modifier.width(14.dp))
            BasicText(
                app.label,
                style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = front() }
            )
            // What plays in it, beside its name: a living meter while it plays, then its title
            if (now != null) {
                Spacer(Modifier.width(16.dp))
                Box(Modifier.size(15.dp).graphicsLayer { alpha = front() }) {
                    if (now.playing) PlayingBars(Color.White.copy(alpha = 0.8f)) else NeonGlyph(Glyph.Pause, Color.White.copy(alpha = 0.7f), Modifier.fillMaxSize(), plain = true)
                }
                Spacer(Modifier.width(9.dp))
                val nowStyle = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 16.sp, color = Color.White.copy(alpha = 0.68f))
                // (Neon Tokyo OS: cut to the width its letters take, so what it has left follows
                // right after the "…": h6 measured a 15 px gap there)
                if (com.lumera.app.os.NeonOs.active) FittedLine(
                    SwitcherRules.nowLine(now.playing, now.title, os = true), nowStyle,
                    Modifier.weight(1f, fill = false).graphicsLayer { alpha = front() }
                ) else BasicText(
                    SwitcherRules.nowLine(now.playing, now.title),
                    style = nowStyle,
                    maxLines = 1,
                    // (cut by the letter into one "…", not at a word with a space before it: h5)
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).graphicsLayer { alpha = front() }
                )
                // (how long it has left, never cut with the title: a film's or a long video's)
                val left by produceState(SwitcherRules.left(now.duration, now.positionNow()), now) {
                    while (true) { delay(15_000L); value = SwitcherRules.left(now.duration, now.positionNow()) }
                }
                if (com.lumera.app.os.NeonOs.active) left?.let {
                    BasicText(
                        " \u00b7 $it",
                        style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 16.sp, color = Color.White.copy(alpha = 0.68f)),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { alpha = front() }
                    )
                }
            }
        }
        return
    }
    Row(
        Modifier.height(HEADER).padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(40.dp)
                .graphicsLayer {
                    alpha = if (stacked()) 0.9f else 1f
                    shape = RoundedCornerShape(10.dp)
                    clip = true
                }
        ) {
            // The icon fades in as it arrives, on the card face's own 200 ms, instead of popping
            // onto the empty square (Neon Tokyo OS: no empty square first at all)
            val shownIcon by animateFloatAsState(if (icon != null) 1f else 0f, tween(200), label = "switcherIcon")
            Box(Modifier.fillMaxSize().graphicsLayer { if (com.lumera.app.os.NeonOs.active) alpha = shownIcon }.background(Color.White.copy(alpha = 0.12f)))
            icon?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shownIcon }) }
        }
        Spacer(Modifier.width(14.dp))
        BasicText(
            app.label,
            style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, color = Color.White),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer { alpha = front() }
        )
    }
}

/** Three bars rising and falling while something plays (drawn from a clock, never composed again). */
@Composable
private fun PlayingBars(color: Color) {
    val t = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = android.os.SystemClock.uptimeMillis()
        while (true) {
            withFrameNanos { }
            t.floatValue = (android.os.SystemClock.uptimeMillis() - start) / 1000f
            delay(60)
        }
    }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val w = size.width / 5f
        val levels = MeterBars.levels(t.floatValue)
        for (i in 0 until 3) {
            val h = size.height * levels[i]
            drawRoundRect(color, topLeft = Offset(i * 2f * w, size.height - h), size = Size(w, h), cornerRadius = CornerRadius(w / 2f))
        }
    }
}

/**
 * The card itself: the picture of the app as it was left, or its banner on the style's own
 * colours. [front] is how near it is to having the focus, [flat] how far it has grown to the
 * whole screen as its app opens, when its corners and edge go.
 */
@Composable
private fun CardFace(app: SwitcherEntry, height: Dp, front: () -> Float, shade: () -> Float, flat: () -> Float, fresh: ImageBitmap? = null, side: () -> Float = { 0f }, playing: android.graphics.Bitmap? = null, progress: (() -> Float)? = null, tucked: Boolean = false) {
    val context = LocalContext.current
    val look = LocalHomeLook.current
    val shotsVersion by RecentApps.shots.collectAsState()
    // Neon Tokyo OS: a picture already in memory is there from the card's first frame
    val shot by produceState(if (NeonOs.active) RecentApps.cachedShot(app.packageName) else null, app.packageName, shotsVersion) {
        value = RecentApps.shot(context, app.packageName) ?: value
    }
    // The app as it was left a moment ago, whole (Neon Tokyo OS), over any older picture of it
    // (a video's own frame, wide as the card; a song's square cover stays with the app's icon)
    val playingPicture = remember(playing) { playing?.takeIf { NeonOs.active && it.width >= it.height * 13 / 10 }?.asImageBitmap() }
    val picture = fresh ?: shot ?: playingPicture
    val art = remember(app.packageName) { artOf(context, app.packageName) }
    val banner by produceState<ImageBitmap?>(art?.let { AppArt.cached(it, true) }, art, picture == null) {
        if (picture == null && value == null && art != null) value = AppArt.load(context, art, banner = true)
    }
    val cachedIcon = art?.let { AppArt.cached(it, false) }
    // Neon Tokyo OS: the card reads the app's icon itself (with no picture and no banner the card
    // shows it), and knows once the TV has answered, so its initial never flashes up meanwhile
    // (h13: "Demo" stood with an empty street and no sign while a slow box read its icon: past a
    // moment the initial hangs there, and the icon takes its place when it comes)
    val osIcon by produceState(cachedIcon to (cachedIcon != null || art == null), art) {
        if (NeonOs.active && value.first == null && art != null) launch { kotlinx.coroutines.delay(160); if (value.first == null) value = null to true }
        if (NeonOs.active && value.first == null && art != null) value = AppArt.load(context, art, banner = false) to true
    }
    val icon = if (NeonOs.active) osIcon.first else cachedIcon
    // (gone at once as it comes forward, for it is drawn over the others from that frame on)
    // (whether it lies under the card in front, or is on its way to be that card: h11 saw the one
    // coming forward still in the shadow of a card no longer over it, its right side near black)
    // (read straight from [tucked]: a snap still drew one frame of the old shadow, 4k-178)
    val sinking by animateFloatAsState(if (tucked) 1f else 0f, if (tucked) tween(160) else androidx.compose.animation.core.snap(), label = "cardCovered")
    val covered = if (tucked) sinking else 0f
    val edge = look.accent2
    val top = lerp(look.tileTop, Color.Black, 0.35f)
    val bottom = lerp(look.tileBottom, Color.Black, 0.55f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            // A soft dark halo under the card
            .drawBehind {
                val f = flat()
                val r = CORNER.toPx() * (1f - f)
                for (i in 1..3) {
                    val grow = i * 9f
                    drawRoundRect(
                        Color.Black.copy(alpha = 0.16f * (1f - f)),
                        topLeft = Offset(-grow, -grow + 10f),
                        size = Size(size.width + 2 * grow, size.height + 2 * grow),
                        cornerRadius = CornerRadius(r + grow)
                    )
                }
            }
            .graphicsLayer {
                shape = RoundedCornerShape(CORNER * (1f - flat()))
                clip = true
            }
            .drawBehind { drawRect(Brush.verticalGradient(listOf(top, bottom))) }
            .drawWithContent {
                drawContent()
                val f = flat()
                val dark = shade()
                if (dark > 0f) drawRect(Color.Black.copy(alpha = dark))
                // Neon Tokyo OS: a card beside the one in front sinks into shadow along the edge
                // that goes under it, so its own words never stop in a cut there (round 19: the
                // Play Store's "Sign i / apps, / more" cut by the front card's edge)
                val d = side()
                // (only the stack on the left goes under the front card; the cards to its right
                // stand clear of it, and round 21 found the next one a near-black slab under this)
                val under = if (NeonOs.active && d < 0f) (abs(d) * 1.6f).coerceIn(0f, 1f) * (1f - f) * covered else 0f
                if (under > 0f) {
                    val toRight = d < 0f
                    val night = Color(0xFF040914)
                    drawRect(
                        Brush.horizontalGradient(
                            // (round 20: the words still read up to the cut; deeper, and from further in)
                            if (toRight) listOf(Color.Transparent, night.copy(alpha = 0.3f * under), night.copy(alpha = 0.78f * under), night.copy(alpha = 0.92f * under))
                            else listOf(night.copy(alpha = 0.92f * under), night.copy(alpha = 0.78f * under), night.copy(alpha = 0.3f * under), Color.Transparent)
                        )
                    )
                }
                // Light along the top as on glass, and the edge of the card in front in the style's colour
                drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f * (1f - f)), 0.35f to Color.Transparent))
                val lit = front() * (1f - f)
                if (lit > 0f) {
                    val w = 2.dp.toPx()
                    // (on a line of night of its own: a bright picture shone through the thin light and
                    // read as spilling out past the card: h11)
                    if (NeonOs.active) drawRoundRect(
                        Color(0xFF040914).copy(alpha = 0.72f),
                        topLeft = Offset(w / 2, w / 2),
                        size = Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(CORNER.toPx() * (1f - f) - w / 2),
                        alpha = lit,
                        style = Stroke(w * 1.5f)
                    )
                    drawRoundRect(
                        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.55f), if (NeonOs.active) Color.White.copy(alpha = 0.3f) else edge.copy(alpha = 0.7f), Color.White.copy(alpha = 0.25f))),
                        topLeft = Offset(w / 2, w / 2),
                        size = Size(size.width - w, size.height - w),
                        cornerRadius = CornerRadius(CORNER.toPx() * (1f - f) - w / 2),
                        alpha = lit,
                        style = Stroke(w)
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val wide = banner
        // Neon Tokyo OS: a card beside the one in front shows its app's icon rather than its banner,
        // whose wordmark the screen's edge would cut (round 23: "NE / TO" cut at the right edge);
        // it turns to the banner as it comes to the front
        val beside by remember { androidx.compose.runtime.derivedStateOf { NeonOs.active && abs(side()) > 0.5f } }
        // Neon Tokyo OS: the card's picture fades over its stand-in (name, icon or banner) as it
        // arrives, instead of popping in
        val face = when { picture != null -> 0; wide != null && !(beside && icon != null) -> 1; icon != null -> 2; else -> 3 }
        if (NeonOs.active) androidx.compose.animation.Crossfade(
            face,
            animationSpec = tween(200),
            label = "cardFace",
            // A card beside the one in front shows only its near edge: its stand-in (the app's icon
            // or banner) slides toward that edge so it is seen there, coming back to the middle as
            // the card comes to the front (round 22: the next card read as an empty slab, its icon
            // in a middle that was off the screen)
            // (h9: moved that way the stand-in's lit night left the card's far side bare, a hard
            // seam at x 628 of a card mid-move: it is laid out wider by as much as it slides, both
            // ways, so its night still reaches the card's far edge; its middle stays where it was)
            modifier = Modifier.fillMaxSize()
                .layout { measurable, constraints ->
                    val w = constraints.maxWidth
                    val extra = if (face == 0 || w == Constraints.Infinity) 0 else (abs(side()).coerceAtMost(1f) * w * SwitcherRules.toStrip(side())).roundToInt()
                    val placed = measurable.measure(Constraints.fixed(w + 2 * extra, constraints.maxHeight))
                    layout(w, constraints.maxHeight) { placed.place(-extra, 0) }
                }
                .graphicsLayer {
                    // (to the middle of the strip the next card shows, about a quarter of it; round 23)
                    val s = abs(side()).coerceAtMost(1f)
                    val slide = SwitcherRules.toStrip(side())
                    translationX = if (face == 0) 0f else -s * slide * size.width / (1f + 2f * slide * s)
                }
        ) { f ->
            when (f) {
                0 -> picture?.let { pic ->
                    // A card beside the one in front: its picture blurred and dimmed under its app's
                    // icon, in the strip that is seen, as the cards with no picture show it, so no
                    // words in the picture stop at the screen's edge or under the front card (round
                    // 24: the Play Store's "Sign i / apps. / more" in the left card); sharp again as
                    // it comes to the front
                    Box(Modifier.fillMaxSize()) {
                        Image(
                            pic, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                val k = ((abs(side()) - 0.25f) / 0.5f).coerceIn(0f, 1f)
                                // (a blur that changes every frame of a swipe: the SK3 only, the TCL's Mali-G52 dropped frames on it)
                                renderEffect = if (k > 0.02f && com.lumera.app.os.NeonOs.box && android.os.Build.VERSION.SDK_INT >= 31)
                                    androidx.compose.ui.graphics.BlurEffect(28.dp.toPx() * k, 28.dp.toPx() * k, androidx.compose.ui.graphics.TileMode.Clamp)
                                else null
                            }
                        )
                        if (icon != null) Box(
                            Modifier.fillMaxSize().graphicsLayer {
                                alpha = ((abs(side()) - 0.7f) / 0.3f).coerceIn(0f, 1f)
                                translationX = -abs(side()).coerceAtMost(1f) * size.width * SwitcherRules.toStrip(side())
                            }.drawBehind { drawRect(Color(0xFF040914).copy(alpha = 0.45f)) },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                icon, contentDescription = null, contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(ICON_FACE)
                                    .graphicsLayer { val k = 1f - SwitcherRules.stripShrink(side()); scaleX = k; scaleY = k }
                                    .drawBehind {
                                        val c = Offset(size.width / 2, size.height * 0.6f)
                                        drawCircle(
                                            Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), center = c, radius = size.width * 0.75f),
                                            radius = size.width * 0.75f,
                                            center = c
                                        )
                                    }
                                    .clip(RoundedCornerShape(ICON_FACE * 0.22f))
                            )
                        }
                    }
                }
                // No picture of the app yet: its own art, blown up and melted, lights the whole card
                // in the app's colours, with the art itself sharp in the middle on a soft shadow
                1 -> wide?.let { StandIn(it, icon, Modifier.fillMaxWidth(0.5f), 14.dp) }
                // No banner either: the app's own icon, large, on a night lit in the icon's colour
                // (its name is over the card already, so it isn't written in it a second time)
                2 -> icon?.let { IconStandIn(it, null, app.label, shrink = { SwitcherRules.stripShrink(side()) }) }
                else -> IconStandIn(null, app.label.takeIf { osIcon.second }, app.label, ownYouTube = app.packageName == RecentApps.NEON_YOUTUBE, extra = HomeExtraApps.of(app.packageName), shrink = { SwitcherRules.stripShrink(side()) })
            }
        } else when {
            picture != null -> Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            wide != null -> Image(
                wide,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(0.46f).clip(RoundedCornerShape(14.dp))
            )
            icon != null -> Image(icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(height * 0.3f).clip(RoundedCornerShape(18.dp)))
            else -> BasicText(app.label, style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, color = Color.White))
        }
        // Neon Tokyo OS: what plays in it, how far it has come: a thin line along the foot of the
        // card in front, as tvOS's switcher shows a video's place (gone as the card grows to the app)
        if (progress != null && NeonOs.active) {
            val tick by produceState(0L) { while (true) { value = android.os.SystemClock.elapsedRealtime(); kotlinx.coroutines.delay(500) } }
            // (a YouTube video's in YouTube's red, as the YouTube shelf and the Control Center show it: h10)
            val fill = if (app.packageName == RecentApps.NEON_YOUTUBE || (app.packageName.startsWith("com.google.android.youtube") && !app.packageName.contains("music"))) YtShelf.RED else Color.White
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 16.dp)
                    .height(4.dp)
                    .graphicsLayer { alpha = (front() * (1f - flat())).coerceIn(0f, 1f) }
                    .drawBehind {
                        if (tick < 0L) return@drawBehind
                        val r = CornerRadius(size.height / 2f)
                        // (a soft dark bed, so it reads over a bright frame)
                        drawRoundRect(Color.Black.copy(alpha = 0.35f), topLeft = Offset(-2.dp.toPx(), -2.dp.toPx()), size = Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()), cornerRadius = CornerRadius(size.height))
                        drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = r)
                        drawRoundRect(fill, size = Size(size.width * progress(), size.height), cornerRadius = r)
                    }
            )
        }
    }
}

/**
 * Neon Tokyo OS: a card with no picture of its app yet. The app's own banner, sharp on a soft
 * shadow, on the same night lit in the app's colour as a card with only its icon (read off the
 * icon, whose colour is surer than a banner's white or black ground), so no blurred copy of the
 * banner sits behind the banner itself.
 */
@Composable
private fun StandIn(art: ImageBitmap, icon: ImageBitmap?, size: Modifier, corner: Dp) {
    val look = LocalHomeLook.current
    val tone = remember(art, icon) { icon?.let { iconTone(it) } ?: iconTone(art) } ?: look.accent
    Box(Modifier.fillMaxSize().toneNight(tone), contentAlignment = Alignment.Center) {
        Image(
            art, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = size
                // One soft shadow drawn under the banner (an elevation shadow came out as blocky
                // plates of the banner's colour on some GPUs)
                .drawBehind {
                    val r = corner.toPx()
                    for (i in 1..4) {
                        val grow = i * 6.dp.toPx()
                        drawRoundRect(
                            Color.Black.copy(alpha = 0.09f),
                            topLeft = Offset(-grow, -grow + 8.dp.toPx()),
                            size = Size(this.size.width + 2 * grow, this.size.height + 2 * grow),
                            cornerRadius = CornerRadius(r + grow)
                        )
                    }
                }
                .clip(RoundedCornerShape(corner))
        )
    }
}

/** Neon Tokyo OS: the colour an app that brings none is lit in, always the same for it. */
internal object NightSign {
    fun of(name: String): Color = SIGNS[Math.floorMod(name.lowercase().hashCode(), SIGNS.size)]

    private val SIGNS = listOf(Color(0xFF7B5CFF), Color(0xFFFF5FA2), Color(0xFF3C8BFF), Color(0xFFFF8A4C), Color(0xFF27C3E8), Color(0xFFB65CFF))
}

/** YouTube's sign as Home's tile has it, for the OS's own YouTube on a box without Google's app. */
@Composable
private fun YouTubePlate(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) = Box(
    modifier.size(size).clip(RoundedCornerShape(size * 0.24f))
        .background(Brush.verticalGradient(listOf(Color(0xFFFF8A9C), YOUTUBE_RED, Color(0xFFC23A55))))
        .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(size * 0.24f)),
    contentAlignment = Alignment.Center
) { NeonGlyph(Glyph.YouTube, Color.White, Modifier.size(size * 0.56f), plain = true) }

/** The night a stand-in card is lit by: [tone] darkened toward the deep blue, pooled brightest in the middle. */
private fun Modifier.toneNight(tone: Color): Modifier {
    // (deep blue with a seventh of the app's colour: the colour itself darkened made an orange one mud, h18)
    val night = Color(0xFF0A1634)
    val deep = Color(0xFF050B1C)
    return background(Brush.linearGradient(listOf(lerp(night, tone, 0.15f), lerp(night, tone, 0.1f), lerp(deep, tone, 0.05f))))
        .drawBehind {
            // The colour pooled behind the art, as if it lit the glass from within
            drawRect(
                Brush.radialGradient(
                    listOf(tone.copy(alpha = 0.26f), tone.copy(alpha = 0.1f), Color.Transparent),
                    center = Offset(size.width / 2, size.height / 2),
                    radius = size.height * 0.8f
                )
            )
        }
}

/**
 * Neon Tokyo OS: a card with no picture of its app and no banner. The app's own [icon], large and
 * rounded, on a night lit in the icon's colour: the colour darkened toward the deep blue, brightest
 * behind the icon. An app with no icon at all shows the initial of its name ([mark]) on a glass
 * tile in its place, once the TV has answered.
 */
@Composable
private fun IconStandIn(icon: ImageBitmap?, mark: String?, name: String, ownYouTube: Boolean = false, shrink: () -> Float = { 0f }, extra: ExtraApp? = null) {
    val look = LocalHomeLook.current
    // (an app with no colour of its own to take: one of the city's signs, always the same for it)
    // (from the first frame, by its name, and over to the icon's own when that has come: a card with no
    // sign yet stood teal and was another colour a moment later, h17)
    val tone by androidx.compose.animation.animateColorAsState(
        remember(icon) { icon?.let { iconTone(it) } } ?: extra?.color ?: if (ownYouTube) YOUTUBE_RED else NightSign.of(name), tween(220), label = "cardTone"
    )
    // (it stands on its floor at any size: beside the card in front a little smaller, so it sits whole in the strip seen)
    val stands = Modifier.graphicsLayer { val k = 1f - shrink(); scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
    val round = RoundedCornerShape(ICON_FACE * 0.22f)
    @Composable
    fun Sign(/** As its floor gives it back: a letter upside down is another letter (a P was a b, round 71). */ mirrored: Boolean = false) {
        if (icon != null) Image(
            icon, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.size(ICON_FACE).then(stands)
                // A soft shadow pooled under the icon, whatever shape its mask cuts it to
                .drawBehind {
                    val c = Offset(size.width / 2, size.height * 0.6f)
                    drawCircle(
                        Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), center = c, radius = size.width * 0.75f),
                        radius = size.width * 0.75f,
                        center = c
                    )
                }
                .clip(round)
        )
        // The OS's own YouTube with Google's app not on the box: YouTube's sign, as on its Home tile
        else if (ownYouTube) YouTubePlate(ICON_FACE, stands)
        // An app inside Neon Tokyo: its own icon, as on its Home tile
        else if (extra != null) ExtraIcon(extra, ICON_FACE, stands)
        else if (mark != null) Box(
            Modifier
                .size(ICON_FACE).then(stands)
                .clip(round)
                .background(Color(0xFF040914).copy(alpha = 0.5f))
                // (a sign's tube round it, in the app's colour, and its light)
                .border(2.dp, lerp(tone, Color.White, 0.45f), round),
            contentAlignment = Alignment.Center
        ) {
            if (!mirrored) BasicText(
                mark.take(1).uppercase(),
                style = TextStyle(fontFamily = look.font, fontWeight = FontWeight.SemiBold, fontSize = 56.sp, color = Color.White, shadow = androidx.compose.ui.graphics.Shadow(tone, blurRadius = 34f))
            )
        }
    }
    // One light in the app's colour behind its sign, and night (the street of lit windows that stood
    // here made every app nearly the same picture, a game's more than a TV's, h15). The sign stands on
    // a dark floor that gives it back: alone in the middle of so much night the card was empty, round 68
    Box(
        Modifier.fillMaxSize().toneNight(tone).drawBehind {
            val y = size.height * STAND_AT
            drawRect(Brush.verticalGradient(0f to lerp(Color(0xFF0A1634), tone, 0.14f), 1f to Color(0xFF050B1C), startY = y, endY = size.height), Offset(0f, y), Size(size.width, size.height - y))
            drawRect(Brush.radialGradient(listOf(tone.copy(alpha = 0.3f), Color.Transparent), Offset(size.width / 2, y), size.width * 0.36f), Offset(0f, y), Size(size.width, size.height - y))
            drawRect(Brush.horizontalGradient(0.1f to Color.Transparent, 0.5f to lerp(tone, Color.White, 0.5f).copy(alpha = 0.55f), 0.9f to Color.Transparent), Offset(0f, y), Size(size.width, 1.dp.toPx()))
        }
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val floor = maxHeight * STAND_AT
            Box(Modifier.align(Alignment.TopCenter).offset(y = floor - ICON_FACE)) { Sign() }
            Box(
                Modifier.align(Alignment.TopCenter).offset(y = floor + 1.dp)
                    .graphicsLayer { scaleY = -1f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(Brush.verticalGradient(0.56f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.34f)), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                    }
            ) { Sign(mirrored = true) }
        }
    }
}

/** Where a stand-in's sign stands on its floor, in shares of the card's height. */
private const val STAND_AT = 0.66f

/** An app's own sign as small as a station: its icon, an app of the box's own drawn as on its tile. */
@Composable
private fun StationFace(app: SwitcherEntry) {
    val context = LocalContext.current
    val extra = HomeExtraApps.of(app.packageName)
    if (extra != null) return ExtraIcon(extra, StationSign)
    if (app.packageName == RecentApps.NEON_YOUTUBE) return YouTubePlate(StationSign)
    val art = remember(app.packageName) { artOf(context, app.packageName) }
    var told by remember(art) { mutableStateOf(false) }
    val icon by produceState(art?.let { AppArt.cached(it, false) }, art) { if (value == null && art != null) value = AppArt.load(context, art, banner = false); told = true }
    val sign = icon
    if (sign != null) Image(sign, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(StationSign).clip(RoundedCornerShape(4.dp)))
    // (an app with no icon at all: the letter its card stands under)
    else if (told) BasicText(app.label.take(1).uppercase(), style = TextStyle(fontFamily = LocalHomeLook.current.font, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = Color.White))
}

/** The colour an app goes by on the line: its icon's once that is read, and until then the sign it is always lit by. */
@Composable
private fun rememberTone(app: SwitcherEntry): Color {
    val context = LocalContext.current
    HomeExtraApps.of(app.packageName)?.let { return it.color }
    if (app.packageName == RecentApps.NEON_YOUTUBE) return YOUTUBE_RED
    val art = remember(app.packageName) { artOf(context, app.packageName) }
    val tone by produceState(NightSign.of(app.label), art) {
        val icon = art?.let { AppArt.cached(it, false) ?: AppArt.load(context, it, banner = false) } ?: return@produceState
        withContext(Dispatchers.Default) { iconTone(icon) }?.let { value = it }
    }
    return tone
}

/** The colour an app's icon carries, read off a 24 px copy as the film pages read a poster's; null for a grey one. */
private fun iconTone(icon: ImageBitmap): Color? = runCatching {
    val source = icon.asAndroidBitmap()
    val soft = if (source.config == android.graphics.Bitmap.Config.HARDWARE) source.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else source
    val small = android.graphics.Bitmap.createScaledBitmap(soft, 24, 24, true)
    com.lumera.app.ui.details.PosterColor.vivid(small)?.let { Color(it) }
}.getOrNull()

/** A quiet hint under the cards: an arrow ([up], down, or OK when null) and what it does; [double] for a held press. */
@Composable
private fun Hint(up: Boolean?, text: String, double: Boolean = false) {
    val look = LocalHomeLook.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(26.dp)
                .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(50))
                .drawBehind {
                    val c = Color.White.copy(alpha = 0.85f)
                    val w = size.width
                    if (up == null) {
                        drawCircle(c, radius = w * 0.13f)
                    } else if (double) {
                        // Two chevrons, one over the other: every card at once
                        val path = Path().apply {
                            for (tip in floatArrayOf(0.29f, 0.53f)) {
                                val t = if (up) tip else 1f - tip
                                val base = if (up) t + 0.15f else t - 0.15f
                                moveTo(w * 0.33f, w * base)
                                lineTo(w * 0.5f, w * t)
                                lineTo(w * 0.67f, w * base)
                            }
                        }
                        drawPath(path, c, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    } else {
                        val path = Path().apply {
                            val y0 = if (up) w * 0.58f else w * 0.42f
                            val y1 = if (up) w * 0.40f else w * 0.60f
                            moveTo(w * 0.33f, y0)
                            lineTo(w * 0.5f, y1)
                            lineTo(w * 0.67f, y0)
                        }
                        drawPath(path, c, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
        )
        Spacer(Modifier.width(9.dp))
        BasicText(text, style = TextStyle(fontFamily = look.font, fontWeight = look.weight, fontSize = 14.sp, color = Color.White.copy(alpha = 0.75f)))
    }
}

/** How wide the card in front is, of the screen. */
private const val CARD_WIDTH = 0.6f

/**
 * Neon Tokyo OS, Home pressed once over an app: how far toward its card the app steps back as it
 * fades into Home (0 its card, 1 the whole screen): to about seven eighths of the screen, so it
 * reads as a fade with a breath of depth rather than a card flying off, and how long the fade takes.
 */
private const val PEEK_REST = 0.72f
private const val FADE_MS = 420
private val Fade = CubicBezierEasing(0.33f, 0f, 0.4f, 1f)

/** The OS's own YouTube's card. */
private const val YOUTUBE_NAME = "YouTube"
private val YOUTUBE_RED = Color(0xFFFF4D6D)

/** The package whose icon and banner a card shows: the OS's own YouTube has Google's YouTube's, when it is on the box. */
private fun artOf(context: android.content.Context, key: String): String? {
    if (HomeExtraApps.of(key) != null) return null
    if (key != RecentApps.NEON_YOUTUBE) return key
    return HomeCatalog.YouTube.packages.firstOrNull { pkg ->
        runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.isSuccess
    }
}

/** A card's name on its very first frame, before the list is read (the TV's own name for the app). */
private fun labelOf(context: android.content.Context, key: String): String {
    if (key == RecentApps.NEON_YOUTUBE) return YOUTUBE_NAME
    HomeExtraApps.of(key)?.let { return it.label }
    val pm = context.packageManager
    return runCatching { pm.getApplicationLabel(pm.getApplicationInfo(key, 0)).toString() }.getOrDefault(key)
}

private val PreviewNames = mapOf("com.android.vending" to "Play Store", "com.google.android.youtube.tv" to "YouTube", "com.android.chrome" to "Chrome")

/** The rounding of a card's corners, gone once it has grown to the whole screen. */
private val CORNER = 22.dp

/** The room over each card for its icon and name. */
private val HEADER = 64.dp

/** Neon Tokyo OS: how large an app's icon shows on a card with no picture of the app. */
private val ICON_FACE = 128.dp

/** The remote's keys the switcher answers itself; Back goes to its back handler. */
private val SwitcherKeys = setOf(
    KeyEvent.KEYCODE_DPAD_LEFT,
    KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_UP,
    KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_DPAD_CENTER,
    KeyEvent.KEYCODE_ENTER,
    KeyEvent.KEYCODE_NUMPAD_ENTER
)
