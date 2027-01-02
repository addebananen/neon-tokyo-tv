package com.lumera.app.launcher

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import com.lumera.app.remote_input.phone.PhoneGuests
import com.lumera.app.remote_input.phone.PhoneRemote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Neon Tokyo OS: whose the keys are while someone rings. OK lets them in and Back does not, but only
 * once the window has been up long enough to be seen; an arrow says one is busy with something, and
 * then the window steps aside and every key is Home's again, until Home is pressed.
 */
internal object HomeDoorKeys {
    var up by mutableStateOf<PhoneGuests.Ring?>(null)
        internal set
    var aside by mutableStateOf(false)
        private set
    private var since = 0L
    private var mine = 0

    fun shows(ring: PhoneGuests.Ring?) {
        if (up === ring) return
        up = ring
        aside = false
        since = SystemClock.uptimeMillis()
    }

    fun back() {
        if (up == null || !aside) return
        aside = false
        since = SystemClock.uptimeMillis()
    }

    fun key(context: Context, event: KeyEvent): Boolean {
        val code = event.keyCode
        // (a key taken on its way down is taken on its way up too: it would press what stands behind)
        // (and a new press is never the old one's: its release went elsewhere)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) mine = 0
        if (event.action == KeyEvent.ACTION_UP && mine == code) { mine = 0; return true }
        if (mine == code) return true
        val ring = up ?: return false
        if (aside || event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        val yes = when (code) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> true
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> false
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { aside = true; return false }
            else -> return false
        }
        if (SystemClock.uptimeMillis() - since < SEEN_MS) { Log.i("HomeDoor", "a press before the window was seen: Home's"); return false }
        mine = code
        OsSounds.play(if (yes) OsSounds.Kind.On else OsSounds.Kind.Back, claim = true)
        PhoneRemote.worker.post { PhoneGuests.answer(context, ring.id, yes) }
        said = ring.id to yes
        return true
    }

    /** What was answered here, before the guests' own list has it: the window shows it at the press. */
    var said by mutableStateOf<Pair<String, Boolean>?>(null)
        private set

    private const val SEEN_MS = 900L
}

/** Where the lights stand: along Home's foot, in its middle, each [LAMP_GAP] from the next. */
private fun lampX(i: Int, n: Int): Float = (i - (n - 1) / 2f) * LAMP_GAP
private const val LAMP_GAP = 46f
private const val LAMP_FOOT = 15f
/** The window's middle, down the screen: clear of the tiles and of the round buttons. */
private const val MIDDLE = 0.335f
/** The window's own radius. */
private const val PANE = 88f

@Composable
internal fun HomeDoor() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PhoneGuests.start(context) } }
    val ring by PhoneGuests.ringing.collectAsState()
    val lights by PhoneGuests.lights.collectAsState()
    // (the one in the window stays there until it has left it, in or away)
    var shown by remember { mutableStateOf<PhoneGuests.Ring?>(null) }
    var gone by remember { mutableIntStateOf(0) }
    LaunchedEffect(ring, gone) { if (shown == null) shown = ring?.takeIf { it.answer == PhoneGuests.WAIT } }
    Lamps(lights)
    shown?.let { s -> key(s.id) { Window(s, here = ring === s, place = { lights.indexOfFirst { it.id == s.id }.takeIf { it >= 0 }?.let { lampX(it, lights.size) } ?: lampX(lights.size, lights.size + 1) }) { shown = null; gone++ } } }
}

@Composable
private fun Window(ring: PhoneGuests.Ring, here: Boolean, place: () -> Float, left: () -> Unit) {
    val colour = SeatColours[ring.seat % SeatColours.size]
    val still = OsAccess.still
    val aside = HomeDoorKeys.aside
    val said = HomeDoorKeys.said?.takeIf { it.first == ring.id }?.second
    // (answered here, or from a phone of the house, or nobody stands there any more)
    val answer = if (said != null) said else if (here) null else ring.answer == PhoneGuests.IN
    // open: the window; steps: 0 beside it, 1 in front of it; lit: -1 dark again, 1 inside; fall: to the foot
    val open = remember { Animatable(0f) }
    val steps = remember { Animatable(0f) }
    val lit = remember { Animatable(0f) }
    val fall = remember { Animatable(0f) }
    val rings = remember { Animatable(1f) }
    val breath = remember { Animatable(0f) }
    val words = rememberTextMeasurer()
    val small = animateFloatAsState(if (aside) 1f else 0f, if (still) tween(0) else spring(dampingRatio = 0.9f, stiffness = 260f), label = "doorAside")

    DisposableEffect(Unit) { onDispose { HomeDoorKeys.shows(null) } }
    LaunchedEffect(Unit) {
        HomeDoorKeys.shows(ring)
        Log.i("HomeDoor", "the window is up")
        com.lumera.app.os.OsSounds.play(com.lumera.app.os.OsSounds.Kind.Door)
        if (still) { open.snapTo(1f); steps.snapTo(1f); return@LaunchedEffect }
        launch { open.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 170f)) }
        launch { delay(220); steps.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
        // Two rings of light off its rim, as a bell would sound; then every ten seconds while it stands large
        while (isActive) {
            if (!HomeDoorKeys.aside) { rings.snapTo(0f); rings.animateTo(1f, tween(1_900, easing = LinearEasing)) }
            delay(8_000)
        }
    }
    LaunchedEffect(aside) {
        // (stepped aside it stands still: Home was drawn again every frame for two minutes)
        if (still) return@LaunchedEffect
        if (aside) { breath.animateTo(0f, tween(400)); return@LaunchedEffect }
        delay(1_200)
        while (isActive) { breath.animateTo(1f, tween(1_700, easing = FastOutSlowInEasing)); breath.animateTo(0f, tween(1_900, easing = FastOutSlowInEasing)); delay(400) }
    }
    LaunchedEffect(answer) {
        if (answer == null) return@LaunchedEffect
        HomeDoorKeys.shows(null)
        if (still) { left(); return@LaunchedEffect }
        if (answer) {
            lit.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            delay(260)
            fall.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
        } else coroutineScope {
            launch { lit.animateTo(-1f, tween(300)) }
            launch { delay(160); open.animateTo(0f, tween(300, easing = FastOutSlowInEasing)) }
        }
        Log.i("HomeDoor", if (answer) "the guest's light is at Home's foot" else "the window is dark again")
        left()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val dp = LocalDensity.current.density
        val r = PANE * dp
        // (Home behind is dimmed towards the window alone: what one was looking at stays as it was)
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val shade = Brush.radialGradient(0f to Color.Black.copy(alpha = 0.78f), 0.5f to Color.Black.copy(alpha = 0.5f), 1f to Color.Transparent, center = Offset(w - 210f * dp, h * MIDDLE), radius = 430f * dp)
                onDrawBehind { val a = open.value.coerceIn(0f, 1f) * (1f - small.value) * (1f - fall.value); if (a > 0f) drawRect(shade, alpha = a) }
            }
        )
        val side = (PANE * 2f * 1.7f).dp
        Box(
            Modifier.size(side).graphicsLayer {
                val s = small.value
                val f = fall.value
                val big = (1f - 0.72f * s) * (1f - 0.965f * f)
                scaleX = open.value.coerceAtLeast(0f) * big
                scaleY = scaleX
                // (down to the foot in a bow: across first, then down)
                val x = w - (PANE + 42f - (PANE + 8f) * s) * dp
                val y = h * MIDDLE
                val tx = w / 2f + place() * dp
                val ty = h - LAMP_FOOT * dp
                translationX = x + (tx - x) * f - size.width / 2f
                translationY = y + (ty - y) * f * f - size.height / 2f
                alpha = (open.value * 2f).coerceIn(0f, 1f) * (1f - ((f - 0.86f) / 0.14f).coerceIn(0f, 1f))
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }.drawWithCache {
                val c = Offset(size.width / 2f, size.height / 2f)
                val pane = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
                val night = Brush.verticalGradient(listOf(Color(0xFF101A30), Color(0xFF05070E)), c.y - r, c.y + r)
                val lamp = Brush.radialGradient(0f to lerp(colour, Color.White, 0.35f).copy(alpha = 0.95f), 0.34f to colour.copy(alpha = 0.62f), 1f to colour.copy(alpha = 0.04f), center = Offset(c.x, c.y - r * 0.2f), radius = r * 1.15f)
                val room = Brush.radialGradient(0f to Color(0xFFFFE9C9), 0.5f to lerp(colour, Color(0xFFFFD9A0), 0.5f), 1f to colour.copy(alpha = 0.5f), center = Offset(c.x, c.y), radius = r * 1.2f)
                val someone = person(c, r)
                // Their own face where they took a picture of it, else their letter in the lamp's light as on a
                // profile's face; only somebody without a name is a shape (whole-OS critic round 70)
                val face = ring.pic?.asImageBitmap()
                val letter = if (face != null || ring.name.isEmpty()) null else words.measure(ring.name.take(1).uppercase(),
                    TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = (r * 0.98f / dp).sp, color = Color.White))
                val round = Brush.radialGradient(0.55f to Color.Transparent, 0.86f to colour.copy(alpha = 0.34f), 1f to colour.copy(alpha = 0.8f), center = c, radius = r)
                val sheen = Brush.linearGradient(0f to Color.White.copy(alpha = 0.2f), 0.42f to Color.Transparent, start = Offset(c.x - r, c.y - r), end = Offset(c.x + r * 0.5f, c.y + r))
                onDrawBehind {
                    val on = lit.value
                    // the bell
                    val b = rings.value
                    if (small.value < 1f && fall.value == 0f) for (i in 0..1) {
                        val k = (b * 1.35f - i * 0.35f)
                        if (k > 0f && k < 1f) drawCircle(colour, r * (1f + 0.62f * k), c, alpha = 0.5f * (1f - k) * (1f - k), style = Stroke(1.6.dp.toPx()))
                    }
                    for (i in 4 downTo 1) drawCircle(Color.Black, r + 3.5.dp.toPx() * i, c, alpha = 0.1f)
                    drawPath(pane, night)
                    clipPath(pane) {
                        drawPath(pane, lamp, alpha = (1f + on.coerceAtMost(0f)) * (0.9f + 0.1f * breath.value))
                        if (on > 0f) drawPath(pane, room, alpha = on)
                        val walk = 1f - steps.value
                        translate(left = walk * r * 1.5f, top = kotlin.math.abs(kotlin.math.sin(walk * 9.4f)) * -r * 0.035f - breath.value * r * 0.012f) {
                            if (face != null) {
                                drawImage(face, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - r).toInt(), (c.y - r).toInt()), dstSize = androidx.compose.ui.unit.IntSize((r * 2f).toInt() + 1, (r * 2f).toInt() + 1), filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
                                // (out in the dark until they are let in)
                                drawCircle(Color(0xFF050A16), r, c, alpha = 0.3f * (1f - on.coerceIn(0f, 1f)) + 0.6f * (-on).coerceIn(0f, 1f))
                                drawCircle(round, r, c, alpha = 1f + on.coerceAtMost(0f))
                                return@translate
                            }
                            if (letter != null) {
                                drawText(letter, Color.White, Offset(c.x - letter.size.width / 2f, c.y - letter.size.height / 2f), alpha = 0.96f * (1f + on.coerceAtMost(0f) * 0.7f), shadow = androidx.compose.ui.graphics.Shadow(colour, blurRadius = r * 0.5f))
                                return@translate
                            }
                            // (light from behind them round the edge, then themselves against it)
                            drawPath(someone, lerp(colour, Color.White, 0.55f), alpha = 0.30f * (1f + on.coerceAtMost(0f)), style = Stroke(r * 0.09f))
                            drawPath(someone, lerp(colour, Color.White, 0.7f), alpha = 0.75f * (1f + on.coerceAtMost(0f)), style = Stroke(r * 0.03f))
                            drawPath(someone, lerp(Color(0xFF070A14), lerp(colour, Color(0xFF2A1B14), 0.55f), on.coerceIn(0f, 1f)))
                        }
                        drawPath(pane, sheen)
                    }
                    drawCircle(Color(0xFF0A0E1A), r, c, style = Stroke(5.dp.toPx()))
                    drawCircle(colour, r - 1.6.dp.toPx(), c, alpha = 0.9f * (1f + on.coerceAtMost(0f) * 0.8f), style = Stroke(1.6.dp.toPx()))
                    drawArc(Color.White, 200f, 70f, false, Offset(c.x - r - 1.dp.toPx(), c.y - r - 1.dp.toPx()), androidx.compose.ui.geometry.Size(r * 2f + 2.dp.toPx(), r * 2f + 2.dp.toPx()), alpha = 0.55f, style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
                }
            }
        )
        // Who it is, beside the window
        Column(
            Modifier.align(Alignment.TopEnd).offset(y = (h / dp * MIDDLE - 42f).dp).padding(end = (PANE * 2f + 42f + 26f).dp).width(230.dp)
                .graphicsLayer { alpha = steps.value * open.value.coerceIn(0f, 1f) * (1f - small.value * 1.6f).coerceIn(0f, 1f) * (1f - (fall.value * 4f).coerceIn(0f, 1f)) },
            horizontalAlignment = Alignment.End
        ) {
            BasicText(ring.name.ifEmpty { "Someone" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, color = Color.White, textAlign = TextAlign.End))
            BasicText(when (answer) { null -> "is at the door"; true -> "Come in"; false -> if (ring.answer == PhoneGuests.LATE) "has gone again" else "Not now" },
                style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = lerp(colour, Color.White, 0.45f), textAlign = TextAlign.End))
            Spacer(Modifier.height(14.dp))
            Row(Modifier.graphicsLayer { alpha = if (answer == null) 1f else 0f }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SheetHint("OK", "Let in")
                SheetHint("Back", "Not now")
            }
        }
    }
}

/** Someone from the waist up, in a round window of [r] about [c]. */
private fun person(c: Offset, r: Float): Path = Path().apply {
    fun x(k: Float) = c.x + k * r
    fun y(k: Float) = c.y + k * r
    // (one line all the way round, or the light on its edge would run through the neck)
    moveTo(x(-0.66f), y(1.1f))
    cubicTo(x(-0.66f), y(0.58f), x(-0.58f), y(0.44f), x(-0.3f), y(0.33f))
    cubicTo(x(-0.15f), y(0.27f), x(-0.12f), y(0.24f), x(-0.12f), y(0.12f))
    cubicTo(x(-0.25f), y(0.02f), x(-0.29f), y(-0.12f), x(-0.28f), y(-0.24f))
    cubicTo(x(-0.27f), y(-0.45f), x(-0.14f), y(-0.55f), x(0f), y(-0.55f))
    cubicTo(x(0.14f), y(-0.55f), x(0.27f), y(-0.45f), x(0.28f), y(-0.24f))
    cubicTo(x(0.29f), y(-0.12f), x(0.25f), y(0.02f), x(0.12f), y(0.12f))
    cubicTo(x(0.12f), y(0.24f), x(0.15f), y(0.27f), x(0.3f), y(0.33f))
    cubicTo(x(0.58f), y(0.44f), x(0.66f), y(0.58f), x(0.66f), y(1.1f))
    close()
}

/** One small light for each guest who is in: bright while they hold the remote, low while their phone is away. */
@Composable
private fun Lamps(lights: List<PhoneGuests.Light>) {
    // (those who left go out where they stood, then the others close up)
    val all = remember { mutableStateListOf<PhoneGuests.Light>() }
    LaunchedEffect(lights) {
        lights.forEach { l -> val i = all.indexOfFirst { it.id == l.id }; if (i >= 0) all[i] = l else all += l }
        if (all.any { a -> lights.none { it.id == a.id } }) { delay(3_600); all.removeAll { a -> lights.none { it.id == a.id } } }
    }
    if (all.isEmpty()) return
    val still = OsAccess.still
    val pen = rememberTextMeasurer()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        all.forEachIndexed { i, l ->
            key(l.id) {
                val isIn = lights.any { it.id == l.id }
                val colour = SeatColours[l.seat % SeatColours.size]
                val x by animateFloatAsState(lampX(i, all.size), if (still) tween(0) else spring(dampingRatio = 0.9f, stiffness = 120f), label = "lampX")
                // (it comes up as the window's light reaches it)
                var lit by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { if (!still) delay(900); lit = true }
                val glow = animateFloatAsState(if (!isIn || !lit) 0f else if (l.awake) 1f else 0.42f, tween(if (still) 0 else if (isIn) 500 else 1_400), label = "lamp")
                // Said as they come and as they go, never in between
                var words by remember { mutableStateOf<String?>(null) }
                val fresh = remember { PhoneGuests.fresh(l.id) }
                LaunchedEffect(isIn) {
                    if (isIn && !fresh) return@LaunchedEffect
                    if (isIn && !still) delay(1_300)
                    words = l.name.ifEmpty { "Your guest" } + if (isIn) " is in" else " has left"
                    delay(if (isIn) 5_000L else 2_800L)
                    words = null
                }
                val told = animateFloatAsState(if (words != null) 1f else 0f, tween(if (still) 0 else 380), label = "lampWords")
                val last = remember { arrayOf("") }
                words?.let { last[0] = it }
                Box(Modifier.graphicsLayer { translationX = x * density }, contentAlignment = Alignment.BottomCenter) {
                    val letter = remember(l.name) { if (l.pic != null || l.name.isEmpty()) null else pen.measure(l.name.take(1).uppercase(), TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp)) }
                    val face = remember(l.pic) { l.pic?.asImageBitmap() }
                    Box(
                        Modifier.size(56.dp, 40.dp).drawWithCache {
                            val r = 8.5.dp.toPx()
                            val c = Offset(size.width / 2f, size.height - LAMP_FOOT.dp.toPx())
                            val pane = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
                            val halo = Brush.radialGradient(0f to colour.copy(alpha = 0.6f), 0.36f to colour.copy(alpha = 0.3f), 1f to Color.Transparent, center = c, radius = 24.dp.toPx())
                            onDrawBehind {
                            val g = glow.value
                            if (g <= 0f) return@onDrawBehind
                            // (the window, small: whoever it is can still be made out in it from the sofa)
                            drawCircle(halo, 24.dp.toPx(), c, alpha = g)
                            drawCircle(lerp(Color(0xFF060B18), colour, 0.28f * g), r, c, alpha = (g * 3f).coerceAtMost(1f))
                            if (face != null) clipPath(pane) { drawImage(face, dstOffset = androidx.compose.ui.unit.IntOffset((c.x - r).toInt(), (c.y - r).toInt()), dstSize = androidx.compose.ui.unit.IntSize((r * 2f).toInt() + 1, (r * 2f).toInt() + 1), alpha = 0.3f + 0.7f * g, filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium) }
                            drawCircle(colour, r, c, alpha = 0.4f * (g * 3f).coerceAtMost(1f) + 0.6f * g, style = Stroke(1.2.dp.toPx()))
                            letter?.let { drawText(it, Color.White, Offset(c.x - it.size.width / 2f, c.y - it.size.height / 2f), alpha = (0.35f + 0.65f * g) * (g * 3f).coerceAtMost(1f)) }
                            }
                        }
                    )
                    if (words != null || told.value > 0f) BasicText(
                        words ?: last[0], maxLines = 1, softWrap = false,
                        modifier = Modifier.padding(bottom = 36.dp).graphicsLayer { alpha = told.value; translationY = (1f - told.value) * 6.dp.toPx() },
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = Color.White, shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.8f), blurRadius = 14f))
                    )
                }
            }
        }
    }
}
