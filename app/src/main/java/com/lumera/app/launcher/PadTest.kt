package com.lumera.app.launcher

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumera.app.os.OsGames
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max

/** Where a stick, a trigger and the D-pad stand now (-1..1 for sticks and the pad, 0..1 for triggers). */
private data class PadAxes(
    val lx: Float = 0f, val ly: Float = 0f, val rx: Float = 0f, val ry: Float = 0f,
    val l2: Float = 0f, val r2: Float = 0f, val hx: Float = 0f, val hy: Float = 0f
)

/** The buttons the test asks for, each once: the face four, the D-pad, shoulders, triggers, sticks, the two small ones. */
private val TESTED = listOf(
    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
    KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START
)

/**
 * The test has the controller's own button (PS, Xbox, the 8BitDo's heart) while it is up: the keys'
 * filter hands it here instead of going Home, so it can be tested like the rest (function critic 13
 * found it leaving the test). Held, it still goes Home.
 */
internal object PadTestGuide {
    @Volatile var open = false
        internal set
    /** Down or up, as the filter saw it (the screen listens). */
    internal var down by mutableStateOf(false)
    internal var seen by mutableStateOf(false)

    fun key(isDown: Boolean) {
        down = isDown
        if (isDown) seen = true
    }
}

private val Lit = Color(0xFF39C6FF)
private val LitCore = Color(0xFFDDF6FF)
private val Idle = Color.White.copy(alpha = 0.14f)
private val Edge = Color.White.copy(alpha = 0.3f)
/** A part pressed once: a cyan wash, quieter than one held down. */
private val SeenFill = Color(0xFF39C6FF).copy(alpha = 0.26f)

/** The light bar's colours, one more on each press of Create (or Select). */
private val BAR_COLOURS = intArrayOf(0xFFFF3D9A.toInt(), 0xFF39C6FF.toInt(), 0xFFFFB340.toInt(), 0xFF6AFF8C.toInt(), 0xFFA070FF.toInt())

/**
 * Neon Tokyo OS: a controller's test, from the Games tab. The controller drawn large, and every
 * button, the D-pad, the triggers' travel and both sticks lit live as they are used; each button
 * is ticked off once it has worked, and a stick that doesn't come back to its centre is named
 * (drift). Options (Start) rumbles, Create (Select) turns the light bar to the next colour, and
 * holding Circle (B) leaves, as does Back on the remote.
 */
@Composable
internal fun PadTest(over: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    val demo = OsGames.demo
    val down = remember { mutableStateMapOf<Int, Boolean>() }
    val seen = remember { mutableStateMapOf<Int, Boolean>() }
    var axes by remember { mutableStateOf(PadAxes()) }
    var deviceId by remember { mutableIntStateOf(-1) }
    var pad by remember { mutableStateOf(OsGames.pads(context).firstOrNull()) }
    // Where each stick comes to rest: the drift check
    var restL by remember { mutableStateOf(Offset.Zero) }
    var restR by remember { mutableStateOf(Offset.Zero) }
    var restSeen by remember { mutableStateOf(false) }
    val hold = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    var barColour by remember { mutableIntStateOf(-1) }
    val focus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        PadTestGuide.seen = false
        PadTestGuide.down = false
        PadTestGuide.open = true
        onDispose { PadTestGuide.open = false }
    }

    // The CI's picture: a DualSense mid-test (Cross and R1 held, R2 most of the way, the left stick
    // pushed up and right, the D-pad up), as no controller is there
    LaunchedEffect(demo) {
        if (!demo) return@LaunchedEffect
        listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_R1).forEach { down[it] = true }
        TESTED.take(11).forEach { seen[it] = true }
        axes = PadAxes(lx = 0.55f, ly = -0.42f, r2 = 0.72f, hy = -1f)
        restL = Offset(0.02f, -0.01f); restR = Offset(0.13f, 0.04f); restSeen = true
    }

    fun deviceOf(id: Int) {
        if (id == deviceId) return
        deviceId = id
        InputDevice.getDevice(id)?.takeIf { OsGames.isPad(it) }?.let { pad = OsGames.pad(it) }
    }

    fun press(code: Int, isDown: Boolean) {
        if (isDown) { down[code] = true; seen[code] = true } else down.remove(code)
    }

    // Home blurs into light under it, as under Settings and pairing (round 27: an opaque slab)
    VeilsHome()
    OverASheet()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        val sheetView = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        androidx.compose.runtime.DisposableEffect(sheetView) {
            val window = (sheetView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        // The sticks, triggers and a D-pad that comes as a hat: read straight from the window, so
        // nothing turns them into arrow keys first
        LaunchedEffect(Unit) {
            android.util.Log.i("PadTest", "open")
            // (the dialog's window takes a frame or two to be the one with focus)
            repeat(3) { runCatching { focus.requestFocus() }; delay(80) }
        }
        // (the dialog's own window, which has the focus while the test shows)
        val view = LocalView.current
        DisposableEffect(view) {
            view.setOnGenericMotionListener { _, e ->
                if (e.actionMasked != MotionEvent.ACTION_MOVE || !OsGames.isPad(e.device)) return@setOnGenericMotionListener false
                deviceOf(e.deviceId)
                val d = e.device
                fun has(axis: Int) = d?.getMotionRange(axis, e.source) != null
                fun v(axis: Int) = if (has(axis)) e.getAxisValue(axis) else 0f
                // A trigger read as 0..1 whatever its range (some pads report -1..1)
                fun t(axis: Int): Float {
                    val r = d?.getMotionRange(axis, e.source) ?: return 0f
                    val raw = e.getAxisValue(axis)
                    return if (r.min < -0.5f) ((raw + 1f) / 2f).coerceIn(0f, 1f) else raw.coerceIn(0f, 1f)
                }
                // The right stick is Z/RZ where the triggers have axes of their own (Android's
                // layouts for the DualSense, Xbox and 8BitDo pads); a pad without them has its
                // right stick on RX/RY and its triggers on Z/RZ, or the other way round
                val dedicated = has(MotionEvent.AXIS_LTRIGGER) || has(MotionEvent.AXIS_BRAKE)
                val zStick = has(MotionEvent.AXIS_Z) && has(MotionEvent.AXIS_RZ) &&
                    (dedicated || !(has(MotionEvent.AXIS_RX) && has(MotionEvent.AXIS_RY)))
                val rx = if (zStick) v(MotionEvent.AXIS_Z) else v(MotionEvent.AXIS_RX)
                val ry = if (zStick) v(MotionEvent.AXIS_RZ) else v(MotionEvent.AXIS_RY)
                var l2 = max(t(MotionEvent.AXIS_LTRIGGER), t(MotionEvent.AXIS_BRAKE))
                var r2 = max(t(MotionEvent.AXIS_RTRIGGER), t(MotionEvent.AXIS_GAS))
                if (!dedicated) {
                    if (zStick && has(MotionEvent.AXIS_RX)) { l2 = t(MotionEvent.AXIS_RX); r2 = t(MotionEvent.AXIS_RY) }
                    else if (!zStick && has(MotionEvent.AXIS_Z)) { l2 = t(MotionEvent.AXIS_Z); r2 = t(MotionEvent.AXIS_RZ) }
                }
                val now = PadAxes(v(MotionEvent.AXIS_X), v(MotionEvent.AXIS_Y), rx, ry, l2, r2, v(MotionEvent.AXIS_HAT_X), v(MotionEvent.AXIS_HAT_Y))
                // The hat ticks the D-pad's arrows off as keys would
                if (now.hy < -0.5f) seen[KeyEvent.KEYCODE_DPAD_UP] = true
                if (now.hy > 0.5f) seen[KeyEvent.KEYCODE_DPAD_DOWN] = true
                if (now.hx < -0.5f) seen[KeyEvent.KEYCODE_DPAD_LEFT] = true
                if (now.hx > 0.5f) seen[KeyEvent.KEYCODE_DPAD_RIGHT] = true
                // (a trigger counts once past 0.7: some pads never report the last tenth, so 0.9
                // left them "not tested" pressed all the way; function critic 6)
                if (now.l2 > 0.7f) seen[KeyEvent.KEYCODE_BUTTON_L2] = true
                if (now.r2 > 0.7f) seen[KeyEvent.KEYCODE_BUTTON_R2] = true
                // A stick let go: where it settles is its rest (a few readings, smoothed)
                fun settle(rest: Offset, x: Float, y: Float): Offset =
                    if (hypot(x, y) < 0.3f) Offset(rest.x + (x - rest.x) * 0.25f, rest.y + (y - rest.y) * 0.25f) else rest
                // (only when it moves enough to change the words: the sticks report hundreds of
                // times a second, and the words are read where the screen is laid out)
                settle(restL, now.lx, now.ly).let { if ((it - restL).getDistance() > 0.004f) restL = it }
                settle(restR, now.rx, now.ry).let { if ((it - restR).getDistance() > 0.004f) restR = it }
                if (hypot(now.lx, now.ly) < 0.3f && hypot(now.rx, now.ry) < 0.3f) restSeen = true
                axes = now
                true
            }
            onDispose {
                view.setOnGenericMotionListener(null)
                // The light bar back to the OS's own colour
                OsGames.lightAll(context.applicationContext)
            }
        }
        val rise = rememberSheetRise()
        // The room is lit by the controller in hand: its maker's colour, then whatever its light bar is turned to
        val light = androidx.compose.animation.animateColorAsState(
            if (barColour >= 0) Color(BAR_COLOURS[barColour]).let { com.lumera.app.os.glowOf(it, it) } else pad?.kind?.let(::brandOf) ?: Color(0xFF2F6BFF),
            tween(if (com.lumera.app.os.OsAccess.still) 0 else 320), label = "PadRoom"
        )
        Box(
            Modifier
                .fillMaxSize()
                // (a night of its own, whole from the first: through a thinner one Home's clock and cards stood as
                // ghosts under the pad while a busy box was still to blur them; whole-OS rounds 58, 61 and 71)
                .drawBehind {
                    // (over Settings, whose own night is already there, none of its own)
                    if (over) return@drawBehind
                    drawRect(Color(0xFF060C1E).copy(alpha = rise.value))
                    pageLight(rise.value, light.value, Offset(size.width * 0.5f, size.height * 0.1f))
                    drawRect(Brush.radialGradient(0f to Color(0xFF050A1A).copy(alpha = 0.62f * rise.value), 1f to Color.Transparent, center = Offset(size.width / 2f, size.height * 0.56f), radius = size.width * 0.4f))
                }
                .focusRequester(focus)
                .focusable()
                .onPreviewKeyEvent { k ->
                    val e = k.nativeKeyEvent
                    val fromPad = OsGames.isPad(e.device)
                    // Back on the remote leaves; on a controller (some send it for B) it is B
                    val code = if (fromPad && e.keyCode == KeyEvent.KEYCODE_BACK) KeyEvent.KEYCODE_BUTTON_B else e.keyCode
                    if (!fromPad && (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE)) {
                        if (e.action == KeyEvent.ACTION_UP) onClose()
                        return@onPreviewKeyEvent true
                    }
                    if (!fromPad) return@onPreviewKeyEvent true
                    deviceOf(e.deviceId)
                    val isDown = e.action == KeyEvent.ACTION_DOWN
                    if (isDown && e.repeatCount > 0) return@onPreviewKeyEvent true
                    press(code, isDown)
                    val device = e.device
                    when (code) {
                        // Hold B to leave: a ring fills round it
                        KeyEvent.KEYCODE_BUTTON_B -> if (isDown) {
                            holdJob?.cancel()
                            holdJob = scope.launch {
                                hold.snapTo(0f)
                                hold.animateTo(1f, tween(900, easing = LinearEasing))
                                onClose()
                            }
                        } else {
                            holdJob?.cancel(); holdJob = null
                            scope.launch { hold.animateTo(0f, tween(160)) }
                        }
                        KeyEvent.KEYCODE_BUTTON_START -> if (isDown && device != null) OsGames.rumble(device, pulses = 1, ms = 220L)
                        KeyEvent.KEYCODE_BUTTON_SELECT -> if (isDown && device != null) {
                            barColour = (barColour + 1) % BAR_COLOURS.size
                            OsGames.light(device, BAR_COLOURS[barColour])
                        }
                    }
                    true
                }
        ) {
            val ps = pad?.kind == OsGames.PadKind.PlayStation
            val nintendo = pad?.kind == OsGames.PadKind.Switch
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(horizontal = 80.dp, vertical = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("Controller test", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                val p = pad
                // (its battery drawn as on the Games cards and the game bar, round 22: here it was words only)
                // (the cell before its number, as there: round 23)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    val said = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.66f))
                    BasicText(
                        if (p == null) "Press a button on a controller"
                        else OsGames.shortName(p) + (if (p.battery != null) "  ·  " else ""),
                        style = said
                    )
                    p?.battery?.let { level ->
                        BatteryMark(level, p.charging)
                        Spacer(Modifier.width(7.dp))
                        BasicText("$level%" + if (p.charging) " · charging" else "", style = said)
                    }
                }
                Spacer(Modifier.height(18.dp))
                val measurer = rememberTextMeasurer()
                // (sized to leave room for the words under it on a 540-high screen: run 162 pushed them off)
                Canvas(Modifier.width(540.dp).height(300.dp)) {
                    drawPad(axes, down, seen, ps, nintendo, hold.value, measurer, PadTestGuide.down, PadTestGuide.seen, light.value.takeIf { ps })
                }
                Spacer(Modifier.height(10.dp))
                // Each stick says how it rests under itself; a drift is told in full here too
                val drift = listOfNotNull(
                    driftLine("Left stick", restL, restSeen),
                    driftLine("Right stick", restR, restSeen)
                ).firstOrNull()
                // (else how each stick rests, in words, as one line)
                val rests = "Left stick: " + stickWord(axes.lx, axes.ly, restL, restSeen).lowercase() +
                    "   ·   Right stick: " + stickWord(axes.rx, axes.ry, restR, restSeen).lowercase()
                BasicText(
                    drift ?: rests,
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = if (drift != null) Color(0xFFFFB86B) else Color.White.copy(alpha = 0.72f))
                )
                Spacer(Modifier.weight(1f))
                // (the home button counted once it has been felt: a pad whose own never reaches
                // Android, a wired one's, isn't left at "16 of 17" for ever)
                val done = TESTED.count { seen[it] == true } + (if (PadTestGuide.seen) 1 else 0)
                val all = TESTED.size + (if (PadTestGuide.seen) 1 else 0)
                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(
                        if (done == all) "Every button works" else "$done of $all buttons tested",
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = if (done == all) OsChosen else Color.White.copy(alpha = 0.8f))
                    )
                    // What the drawing's three looks mean (games visual critic 9: no key for tested
                    // and untested)
                    if (done < all) {
                        KeyDot(Lit, LitCore, "Pressed")
                        KeyDot(SeenFill, Lit.copy(alpha = 0.9f), "Tested")
                        KeyDot(Idle, Edge, "Not yet")
                    }
                }
                // (room under it for the keys at the foot)
                Spacer(Modifier.height(30.dp))
            }
            // The keys in caps as on every other sheet (round 22), at the foot on the left where
            // every other sheet says them (round 27: centred here alone)
            androidx.compose.foundation.layout.Row(
                Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 26.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(22.dp)
            ) {
                SheetHint(if (ps) "Options" else "Start", "Rumble")
                SheetHint(if (ps) "Create" else "Select", if (ps) "Light bar colour" else "Light colour")
                // (the key in words, as every sheet names its keys: the drawn ring came out 6 px small, round 41)
                SheetHint(if (ps) "Hold Circle" else "Hold B", "Close")
            }
        }
    }
}

/** One look of the drawing's buttons and what it means. */
@Composable
private fun KeyDot(fill: Color, edge: Color, words: String) {
    androidx.compose.foundation.layout.Row(Modifier.padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(11.dp)) {
            val line = 1.2.dp.toPx()
            drawCircle(fill, size.minDimension / 2f)
            drawCircle(edge, size.minDimension / 2f - line / 2f, style = Stroke(line))
        }
        Spacer(Modifier.width(7.dp))
        BasicText(words, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.66f)))
    }
}

/** A stick that drifts, said in full (with the reading), or null while it rests near its centre. */
private fun driftLine(name: String, rest: Offset, seen: Boolean): String? {
    if (!seen) return null
    val off = hypot(rest.x, rest.y)
    return if (off < 0.15f) null else "$name drifts${if (off < 0.25f) " a little" else ""}: a dead zone in the game helps"
}

/** What a stick is doing, in a word or two under it: moving, or how it rests (the drift check). */
private fun stickWord(x: Float, y: Float, rest: Offset, seen: Boolean): String {
    if (hypot(x, y) > 0.2f) return "Moving"
    if (!seen) return "Let go to check"
    val off = hypot(rest.x, rest.y)
    return when {
        off < 0.06f -> "Centred"
        // (in words, not a number: round 39 read "0.14 off centre" as raw data)
        off < 0.15f -> "Nearly centred"
        off < 0.25f -> "Drifts a little"
        else -> "Drifts"
    }
}

/** Words on a part lit cyan. */
private val OnLit = Color(0xFF06142A)

private fun DrawScope.drawPad(
    a: PadAxes,
    down: Map<Int, Boolean>,
    seen: Map<Int, Boolean>,
    ps: Boolean,
    nintendo: Boolean,
    hold: Float,
    measurer: androidx.compose.ui.text.TextMeasurer,
    guideDown: Boolean,
    guideSeen: Boolean,
    /** Its light bar's colour, on a pad that has one. */ bar: Color?
) {
    val u = size.width / 720f
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun r(l: Float, t: Float, rt: Float, b: Float) = Rect(l * u, t * u, rt * u, b * u)
    fun isDown(code: Int) = down[code] == true
    fun isSeen(code: Int) = seen[code] == true
    fun label(text: String, at: Offset, px: Float, color: Color) {
        val layout = measurer.measure(text, TextStyle(fontFamily = OutfitFamily, fontSize = (px * u).toSp(), color = color))
        drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
    }

    // The body: the middle and two grips in one outline
    // (deep enough that the sticks sit on it, not on its lower edge)
    // (its top a clear step under the shoulder buttons: L1 and R1 sat on its edge; visual critic 9)
    val body = Path().apply { addRoundRect(RoundRect(r(130f, 55f, 590f, 306f), CornerRadius(70f * u))) }
    val gripL = Path().apply { addRoundRect(RoundRect(r(78f, 112f, 262f, 376f), CornerRadius(92f * u, 112f * u))) }
    val gripR = Path().apply { addRoundRect(RoundRect(r(458f, 112f, 642f, 376f), CornerRadius(92f * u, 112f * u))) }
    val shape = padShell(body, gripL, gripR, ::p)
    // The lit look of a part: down = lit with a glow, tested once = a faint lit edge
    // (games critic round 2: a button tested once looked as one never pressed: now it keeps a
    // cyan wash and a clear cyan edge, so the count under the drawing can be read off it)
    fun fillOf(code: Int) = when { isDown(code) -> Lit; isSeen(code) -> SeenFill; else -> Idle }
    fun edgeOf(code: Int) = when { isDown(code) -> LitCore; isSeen(code) -> Lit.copy(alpha = 0.9f); else -> Edge }

    // Triggers: a pill that fills with the travel
    fun trigger(code: Int, value: Float, rect: Rect, name: String) {
        val v = if (isDown(code)) max(value, 1f) else value
        val cr = CornerRadius(9f * u)
        drawRoundRect(if (isSeen(code)) SeenFill else Idle, rect.topLeft, rect.size, cr)
        if (v > 0.01f) drawRoundRect(Lit.copy(alpha = 0.35f + 0.65f * v), rect.topLeft, Size(rect.width * v.coerceIn(0f, 1f), rect.height), cr)
        drawRoundRect(edgeOf(code), rect.topLeft, rect.size, cr, style = Stroke(1.2f * u))
        // (a size the room can read: round 39 measured the trigger and shoulder names at 7-8 px)
        // (dark on the lit part, white on the rest: white on bright cyan was hardly there; visual critic 10)
        val edge = rect.left + rect.width * v.coerceIn(0f, 1f)
        clipRect(left = edge, right = rect.right + 1f) { label(name, rect.center, 16f, Color.White.copy(alpha = 0.9f)) }
        if (v > 0.01f) clipRect(left = rect.left, right = edge) { label(name, rect.center, 16f, if (v > 0.45f) OnLit else Color.White) }
    }
    trigger(KeyEvent.KEYCODE_BUTTON_L2, a.l2, r(160f, 4f, 252f, 26f), if (nintendo) "ZL" else if (ps) "L2" else "LT")
    trigger(KeyEvent.KEYCODE_BUTTON_R2, a.r2, r(468f, 4f, 560f, 26f), if (nintendo) "ZR" else if (ps) "R2" else "RT")
    // Shoulders
    fun shoulder(code: Int, rect: Rect, name: String) {
        val cr = CornerRadius(8f * u)
        if (isDown(code)) drawRoundRect(Lit.copy(alpha = 0.3f), Offset(rect.left - 4f * u, rect.top - 4f * u), Size(rect.width + 8f * u, rect.height + 8f * u), CornerRadius(12f * u))
        drawRoundRect(fillOf(code), rect.topLeft, rect.size, cr)
        drawRoundRect(edgeOf(code), rect.topLeft, rect.size, cr, style = Stroke(1.2f * u))
        label(name, Offset(rect.center.x, rect.top + 10.5f * u), 14f, if (isDown(code)) OnLit else Color.White.copy(alpha = 0.88f))
    }
    shoulder(KeyEvent.KEYCODE_BUTTON_L1, r(150f, 32f, 262f, 90f), if (nintendo) "L" else if (ps) "L1" else "LB")
    shoulder(KeyEvent.KEYCODE_BUTTON_R1, r(458f, 32f, 570f, 90f), if (nintendo) "R" else if (ps) "R1" else "RB")
    // (the body over their lower half: they come out from behind it, as on the pad itself; they
    // hung loose above it, visual critic 12)
    drawPath(shape, Brush.verticalGradient(listOf(Color(0xFF1A2648), Color(0xFF0B1228)), startY = 50f * u, endY = 380f * u))
    drawPath(shape, Color.White.copy(alpha = 0.2f), style = Stroke(1.5f * u))

    // The light bar down either side of the touchpad, as it burns on the pad in hand
    if (bar != null) for (x in listOf(312f, 408f)) for ((w, k) in listOf(18f to 0.1f, 11f to 0.2f, 3.4f to 1f))
        drawLine(if (k == 1f) androidx.compose.ui.graphics.lerp(bar, Color.White, 0.35f) else bar.copy(alpha = k), p(x, 76f), p(x, 134f), strokeWidth = w * u, cap = StrokeCap.Round)

    // The D-pad: one cross, its four arms lit by keys or the hat (four boxes with a line round each
    // crossed one another in the middle; visual critic 12)
    val dc = p(205f, 160f)
    val cross = Path().apply {
        val across = Path().apply { addRoundRect(RoundRect(Rect(dc.x - 40f * u, dc.y - 13f * u, dc.x + 40f * u, dc.y + 13f * u), CornerRadius(6f * u))) }
        val tall = Path().apply { addRoundRect(RoundRect(Rect(dc.x - 13f * u, dc.y - 40f * u, dc.x + 13f * u, dc.y + 40f * u), CornerRadius(6f * u))) }
        op(across, tall, PathOperation.Union)
    }
    drawPath(cross, Idle)
    fun arm(code: Int, hat: Boolean, dx: Float, dy: Float) {
        val lit = isDown(code) || hat
        val w = 26f * u
        val len = 27f * u
        val cx = dc.x + dx * (len / 2f + 13f * u)
        val cy = dc.y + dy * (len / 2f + 13f * u)
        val sz = if (dx != 0f) Size(len, w) else Size(w, len)
        val tl = Offset(cx - sz.width / 2f, cy - sz.height / 2f)
        if (lit) drawRoundRect(Lit.copy(alpha = 0.28f), Offset(tl.x - 5f * u, tl.y - 5f * u), Size(sz.width + 10f * u, sz.height + 10f * u), CornerRadius(10f * u))
        if (lit || isSeen(code)) drawRoundRect(if (lit) Lit else SeenFill, tl, sz, CornerRadius(5f * u))
    }
    arm(KeyEvent.KEYCODE_DPAD_UP, a.hy < -0.5f, 0f, -1f)
    arm(KeyEvent.KEYCODE_DPAD_DOWN, a.hy > 0.5f, 0f, 1f)
    arm(KeyEvent.KEYCODE_DPAD_LEFT, a.hx < -0.5f, -1f, 0f)
    arm(KeyEvent.KEYCODE_DPAD_RIGHT, a.hx > 0.5f, 1f, 0f)
    drawPath(
        cross,
        if (listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT).any { isSeen(it) }) Lit.copy(alpha = 0.9f) else Edge,
        style = Stroke(1.2f * u)
    )

    // The face buttons, where they sit (south, east, west, north), with each kind's own marks
    val fc = p(515f, 160f)
    val br = 18f * u
    fun face(code: Int, dx: Float, dy: Float, mark: Int, letter: String) {
        val c = Offset(fc.x + dx * 40f * u, fc.y + dy * 40f * u)
        val lit = isDown(code)
        if (lit) drawCircle(Lit.copy(alpha = 0.3f), br * 1.55f, c)
        drawCircle(fillOf(code), br, c)
        drawCircle(edgeOf(code), br, c, style = Stroke(if (!lit && isSeen(code)) 1.6f * u else 1.2f * u))
        val ink = if (lit) Color(0xFF06142A) else Color.White.copy(alpha = 0.85f)
        if (ps) {
            val s = br * 0.48f
            val st = Stroke(2.2f * u, cap = StrokeCap.Round)
            when (mark) {
                0 -> { // cross
                    drawLine(ink, Offset(c.x - s, c.y - s), Offset(c.x + s, c.y + s), st.width, StrokeCap.Round)
                    drawLine(ink, Offset(c.x + s, c.y - s), Offset(c.x - s, c.y + s), st.width, StrokeCap.Round)
                }
                1 -> drawCircle(ink, s * 1.05f, c, style = st) // circle
                2 -> drawRect(ink, Offset(c.x - s, c.y - s), Size(s * 2f, s * 2f), style = st) // square
                else -> { // triangle
                    val t = Path().apply {
                        moveTo(c.x, c.y - s * 1.1f); lineTo(c.x + s * 1.1f, c.y + s * 0.75f); lineTo(c.x - s * 1.1f, c.y + s * 0.75f); close()
                    }
                    drawPath(t, ink, style = st)
                }
            }
        } else label(letter, c, 15f, ink)
        // Hold B (Circle) to leave: a ring fills round it
        if (code == KeyEvent.KEYCODE_BUTTON_B && hold > 0.01f) {
            val rr = br * 1.45f
            drawArc(LitCore, -90f, 360f * hold, false, Offset(c.x - rr, c.y - rr), Size(rr * 2f, rr * 2f), style = Stroke(2.6f * u, cap = StrokeCap.Round))
        }
    }
    // (Nintendo's letters stand the other way round from Xbox's)
    face(KeyEvent.KEYCODE_BUTTON_A, 0f, 1f, 0, if (nintendo) "B" else "A")
    face(KeyEvent.KEYCODE_BUTTON_B, 1f, 0f, 1, if (nintendo) "A" else "B")
    face(KeyEvent.KEYCODE_BUTTON_X, -1f, 0f, 2, if (nintendo) "Y" else "X")
    face(KeyEvent.KEYCODE_BUTTON_Y, 0f, -1f, 3, if (nintendo) "X" else "Y")

    // The middle: the touchpad (DualSense), the two small buttons, the home button (Home's own)
    if (ps) {
        val tp = r(318f, 70f, 402f, 140f)
        drawRoundRect(Idle.copy(alpha = 0.08f), tp.topLeft, tp.size, CornerRadius(10f * u))
        drawRoundRect(Edge.copy(alpha = 0.2f), tp.topLeft, tp.size, CornerRadius(10f * u), style = Stroke(1f * u))
    }
    fun small(code: Int, at: Offset) {
        val sz = Size(14f * u, 24f * u)
        val tl = Offset(at.x - sz.width / 2f, at.y - sz.height / 2f)
        drawRoundRect(fillOf(code), tl, sz, CornerRadius(7f * u))
        drawRoundRect(edgeOf(code), tl, sz, CornerRadius(7f * u), style = Stroke(1.2f * u))
    }
    small(KeyEvent.KEYCODE_BUTTON_SELECT, p(300f, 100f))
    small(KeyEvent.KEYCODE_BUTTON_START, p(420f, 100f))
    // (the home button lights as the others do while the test is up: [PadTestGuide])
    if (guideDown) drawCircle(Lit.copy(alpha = 0.3f), 18f * u, p(360f, 172f))
    drawCircle(if (guideDown) Lit else if (guideSeen) SeenFill else Idle, 11f * u, p(360f, 172f))
    drawCircle(if (guideDown) LitCore else if (guideSeen) Lit.copy(alpha = 0.9f) else Edge.copy(alpha = 0.3f), 11f * u, p(360f, 172f), style = Stroke(1.2f * u))

    // The sticks: a ring, the cap where it is now, a line from the centre while it is pushed
    fun stick(code: Int, at: Offset, x: Float, y: Float) {
        val ring = 38f * u
        val pressed = isDown(code)
        if (pressed) drawCircle(Lit.copy(alpha = 0.25f), ring * 1.25f, at)
        drawCircle(Color.Black.copy(alpha = 0.3f), ring, at)
        drawCircle(edgeOf(code), ring, at, style = Stroke(1.4f * u))
        val pushed = hypot(x, y) > 0.12f
        val cap = Offset(at.x + x.coerceIn(-1f, 1f) * 22f * u, at.y + y.coerceIn(-1f, 1f) * 22f * u)
        if (pushed) drawLine(Lit.copy(alpha = 0.6f), at, cap, 2f * u, StrokeCap.Round)
        if (pushed) drawCircle(Lit.copy(alpha = 0.3f), 20f * u, cap)
        drawCircle(if (pushed || pressed) Lit else Color.White.copy(alpha = 0.22f), 14f * u, cap)
        drawCircle(if (pushed || pressed) LitCore else Edge, 14f * u, cap, style = Stroke(1.2f * u))
        // its centre, to see a drift against
        drawCircle(Color.White.copy(alpha = 0.35f), 1.6f * u, at)
    }
    stick(KeyEvent.KEYCODE_BUTTON_THUMBL, p(290f, 252f), a.lx, a.ly)
    stick(KeyEvent.KEYCODE_BUTTON_THUMBR, p(430f, 252f), a.rx, a.ry)
    // Its short name just over each stick, on the body (what each stick does is said in words
    // under the drawing; under the body they read as belonging to nothing, visual critic 10)
    label(if (ps) "L3" else "LS", p(290f, 200f), 16f, Color.White.copy(alpha = 0.8f))
    label(if (ps) "R3" else "RS", p(430f, 200f), 16f, Color.White.copy(alpha = 0.8f))
}
