package com.lumera.app.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.OsGames
import kotlinx.coroutines.delay
import kotlin.math.min

/** A controller the pairing sheet found nearby, and how far its pairing has got. */
internal data class NearPad(
    val address: String,
    val name: String,
    val kind: OsGames.PadKind,
    val state: State,
    /** Paired with the box before, and now in pairing mode again (it has been used with something else since). */
    val again: Boolean = false
) {
    enum class State { Found, Pairing, Paired, Connected, Failed }
}

/** How each kind of controller is put in pairing mode, in the words on its own box. */
private enum class PairHow(val label: String, val brand: Color, val steps: List<String>, val note: String? = null) {
    DualSense(
        "DualSense", Color(0xFF4D8BFF),
        listOf("Start with its light off", "Hold Create and the PS button together", "Let go when the light bar flashes quickly")
    ),
    EightBitDo(
        "8BitDo", Color(0xFFFF8A3D),
        listOf("Set its switch to D, or to the Bluetooth mark", "Turn it on, then hold Pair for 3 seconds", "Let go when its lights run or flash quickly"),
        note = "No switch? Turn it on with Start and B held"
    ),
    Xbox(
        "Xbox", Color(0xFF86FF6A),
        listOf("Turn it on with the Xbox button", "Hold the pair button on top for 3 seconds", "Let go when the Xbox button flashes quickly")
    ),
    SwitchPro(
        "Switch Pro", Color(0xFFFF4D4D),
        listOf("Hold the small sync button on top, by the cable", "Let go when the player lights run to and fro")
    )
}

internal fun brandOf(kind: OsGames.PadKind): Color = when (kind) {
    OsGames.PadKind.PlayStation -> Color(0xFF4D8BFF)
    OsGames.PadKind.EightBitDo -> Color(0xFFFF8A3D)
    OsGames.PadKind.Xbox -> Color(0xFF86FF6A)
    OsGames.PadKind.Switch -> Color(0xFFFF4D4D)
    OsGames.PadKind.Other -> Color(0xFFB58CFF)
}

private val Soft = Color.White.copy(alpha = 0.66f)
private val Faint = Color.White.copy(alpha = 0.5f)
private val Warm = Color(0xFFFFB86B)
// (the OS's one cyan for yes and connected, not green: whole-OS round 53, games round 3)
private val Good = OsChosen

/**
 * Neon Tokyo OS: a sheet opened over another full sheet is up (pairing or the controller test
 * over Settings or the welcome): the sheet under it steps its own words away.
 */
internal object SubSheet {
    var open by androidx.compose.runtime.mutableIntStateOf(0)
    val on: Boolean get() = open > 0
}

/** Marks a sheet as up over another for as long as it is composed. */
@Composable
internal fun OverASheet() {
    DisposableEffect(Unit) {
        SubSheet.open += 1
        onDispose { SubSheet.open -= 1 }
    }
}

/**
 * Neon Tokyo OS: pairing a controller, from the Games tab. On the left, how the controller in
 * hand goes into pairing mode (DualSense, 8BitDo, Xbox, Switch Pro), drawn with the buttons to
 * hold pulsing and its lights doing what they will; on the right, the controllers the box finds
 * in pairing mode as they turn up, each paired with OK and followed until it is connected. The
 * TV's own Bluetooth page stays a press away. [over] a sheet that already draws its night over
 * Home (Settings, the welcome), that sheet steps its own words away and this draws no second night.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun PadPair(over: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    val demo = OsGames.demo
    val finder = remember { PadFinder(context.applicationContext) }
    var allowed by remember { mutableStateOf(demo || finder.allowed()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = finder.allowed()
    }
    var how by remember { mutableStateOf(PairHow.DualSense) }
    var howFocused by remember { mutableStateOf(false) }
    // (said once its steps are drawn, for the CI to wait on)
    LaunchedEffect(how) {
        androidx.compose.runtime.withFrameNanos { }
        android.util.Log.i("PadPair", "showing ${how.label}")
    }
    val first = remember { FocusRequester() }
    val pads = rememberPads()

    // The CI's picture (the emulator has no Bluetooth): a DualSense pairing, an 8BitDo just
    // connected and an Xbox pad found, as three controllers in pairing mode would be
    LaunchedEffect(demo) {
        if (!demo) return@LaunchedEffect
        finder.near.clear()
        finder.near += NearPad("demo:1", "DualSense Wireless Controller", OsGames.PadKind.PlayStation, NearPad.State.Pairing)
        finder.near += NearPad("demo:2", "8BitDo Ultimate 2C", OsGames.PadKind.EightBitDo, NearPad.State.Connected)
        finder.near += NearPad("demo:3", "Xbox Wireless Controller", OsGames.PadKind.Xbox, NearPad.State.Found)
        finder.looking = true
    }
    // Looking only while the sheet shows, and only once it may
    DisposableEffect(allowed, demo) {
        if (allowed && !demo) finder.start()
        onDispose { finder.stop() }
    }
    LaunchedEffect(Unit) {
        android.util.Log.i("PadPair", "open")
        if (!allowed && Build.VERSION.SDK_INT >= 31) {
            runCatching { ask.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)) }
        }
    }

    // Home blurs into light under it, as under Settings
    VeilsHome()
    OverASheet()
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        // The first chip takes the focus once the dialog's own window has it, so the lit chip and
        // the steps shown always agree (run 50362687991: asked for from outside the dialog, before
        // its window was up, the sheet opened with nothing in focus, and the first Right lit the
        // DualSense chip over the 8BitDo's steps)
        // (once the window has the focus: run 50379615568's 4K emulator took over 6 s to give it)
        FocusOnceShown(first) { howFocused }
        LaunchedEffect(howFocused) { if (howFocused) android.util.Log.i("PadPair", "in focus") }
        // Over Home as Settings is: Home blurred into light behind, a deep blue night between
        // (round 26: an opaque slab of its own, unlike every other full sheet)
        val view = androidx.compose.ui.platform.LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            blurBehind(window, blur)
            onDispose { }
        }
        val rise = rememberSheetRise()
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    if (over) return@drawBehind
                    sheetNight(rise.value)
                }
        ) {
            Column(Modifier.fillMaxSize().sheetWords(rise).padding(start = Side, end = Side, top = 40.dp, bottom = 24.dp)) {
                BasicText("Pair a controller", style = TextStyle(fontFamily = OutfitFamily, fontSize = 28.sp, color = Color.White))
                Spacer(Modifier.height(6.dp))
                BasicText(
                    "Put it in pairing mode, then choose it on the right.",
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft)
                )
                Spacer(Modifier.height(22.dp))
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    // How: the controller in hand, drawn, and its steps (as wide as the PC and Add
                    // games sheets' left column, so "Nearby" starts where their right side does:
                    // round 39 saw 719 here against 666 there)
                    Column(Modifier.width(400.dp)) {
                        Row(Modifier.onFocusChanged { howFocused = it.hasFocus }.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PairHow.entries.forEach { h ->
                                HowChip(h, chosen = h == how, focus = if (h == PairHow.DualSense) first else null) { how = h }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        val measurer = rememberTextMeasurer()
                        val clock = rememberInfiniteTransition(label = "PairClock")
                        val t by clock.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "PairT")
                        Canvas(Modifier.width(400.dp).height(176.dp)) { drawHow(how, t, measurer) }
                        Spacer(Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            how.steps.forEachIndexed { i, s ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // (the one quiet glass disc of every sheet, not the brand's colour)
                                    StepBadge(i + 1)
                                    Spacer(Modifier.width(12.dp))
                                    BasicText(s, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.9f)))
                                }
                            }
                            how.note?.let {
                                BasicText(it, Modifier.padding(start = 36.dp), style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint))
                            }
                        }
                    }
                    Spacer(Modifier.width(44.dp))
                    // Nearby: what the box finds in pairing mode
                    Column(Modifier.weight(1f).fillMaxHeight().focusGroup()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("NEARBY", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                            Spacer(Modifier.width(10.dp))
                            if (finder.looking) LookingDot()
                        }
                        Spacer(Modifier.height(10.dp))
                        when {
                            !demo && !finder.available() -> Said("This box has no Bluetooth")
                            !allowed -> {
                                Said("Neon Tokyo needs your yes to look for controllers nearby. It never uses it for where you are.")
                                Spacer(Modifier.height(12.dp))
                                SheetButton("Allow", primary = true) {
                                    if (Build.VERSION.SDK_INT >= 31) runCatching {
                                        ask.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT))
                                    }
                                }
                            }
                            !demo && !finder.power -> {
                                Said("Bluetooth is off")
                                Spacer(Modifier.height(12.dp))
                                SheetButton("Turn on", primary = true) { finder.turnOn(context) }
                            }
                            finder.near.isEmpty() -> Looking()
                            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                finder.near.forEach { n -> androidx.compose.runtime.key(n.address) { NearRow(n) { howOf(n.kind)?.let { how = it }; finder.pair(n.address) } } }
                            }
                        }
                        // (under the list, not alone at the foot of the sheet: round 24)
                        Spacer(Modifier.height(14.dp))
                        SheetButton("Bluetooth settings") { openPairing(context) }
                        Spacer(Modifier.weight(1f))
                        BasicText("PLAYERS", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, letterSpacing = 1.6.sp, color = Faint))
                        Spacer(Modifier.height(8.dp))
                        PadSeats(pads, finder.near)
                    }
                }
                Spacer(Modifier.height(10.dp))
                // (keys told in caps as on every other sheet, round 22)
                // (at the foot on the left, where every other sheet says its keys)
                // (OK's own word beside Back, as every sheet with a choice says it: games critic round 3)
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    SheetHint("OK", "Choose")
                    SheetHint("Back", "Close")
                }
            }
        }
    }
}

/** The steps of a controller of this [kind], where there are any. */
private fun howOf(kind: OsGames.PadKind): PairHow? = when (kind) {
    OsGames.PadKind.PlayStation -> PairHow.DualSense
    OsGames.PadKind.EightBitDo -> PairHow.EightBitDo
    OsGames.PadKind.Xbox -> PairHow.Xbox
    OsGames.PadKind.Switch -> PairHow.SwitchPro
    OsGames.PadKind.Other -> null
}

/**
 * Who plays: four places at the foot of the sheet. A controller chosen up in the list takes the next free one
 * in the very next frame, its ring going round while it pairs, and stays there as it connects; one that didn't
 * pair leaves it again.
 */
@Composable
private fun PadSeats(pads: List<OsGames.Pad>, near: List<NearPad>) {
    val there = pads.map { it.kind to true }
    // (one just connected is among the box's own a moment later, and not here twice)
    val coming = near.filter { it.state == NearPad.State.Pairing || it.state == NearPad.State.Paired || (it.state == NearPad.State.Connected && pads.none { p -> p.kind == it.kind }) }
        .map { it.kind to (it.state == NearPad.State.Connected) }
    val all = (there + coming.sortedByDescending { it.second }).take(4)
    val clock = rememberInfiniteTransition(label = "SeatClock")
    val turn = clock.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "SeatTurn")
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 4) {
            val seat = all.getOrNull(i)
            val color = androidx.compose.animation.animateColorAsState(seat?.first?.let(::brandOf) ?: Color.White, tween(if (com.lumera.app.os.OsAccess.still) 0 else 200), label = "SeatColor")
            val inIt by animateFloatAsState(if (seat != null) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.62f, stiffness = 520f), label = "SeatIn")
            val sat by animateFloatAsState(if (seat?.second == true) 1f else 0f, tween(240), label = "SeatSat")
            Box(Modifier.size(56.dp).drawBehind {
                    val c = color.value
                    val r = size.minDimension / 2f
                    if (sat > 0f) drawCircle(Brush.radialGradient(0f to c.copy(alpha = 0.42f * sat), 1f to c.copy(alpha = 0f), radius = r * 1.5f), r * 1.5f)
                    drawCircle(Color(0xFF060C1E).copy(alpha = 0.5f), r)
                    drawCircle(androidx.compose.ui.graphics.lerp(Color.White.copy(alpha = 0.18f), c, inIt.coerceIn(0f, 1f) * (0.35f + 0.65f * sat)), r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                    if (seat != null && sat < 1f) drawArc(c.copy(alpha = 1f - sat), turn.value, 84f, false, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                }, contentAlignment = Alignment.Center) {
                // (its number in the seat: under it, it fell off the sheet's foot)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (seat != null) NeonGlyph(Glyph.Gamepad, color.value, Modifier.size(24.dp).graphicsLayer { scaleX = 0.4f + 0.6f * inIt; scaleY = scaleX; alpha = inIt.coerceIn(0f, 1f) }, plain = true)
                    BasicText("${i + 1}", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = if (seat != null) 11.sp else 15.sp, lineHeight = if (seat != null) 12.sp else 18.sp, color = Color.White.copy(alpha = if (seat != null) 0.86f else 0.4f)))
                }
            }
        }
    }
}

/** A line of the sheet's own, where a list or a button would be. */
@Composable
private fun Said(text: String) {
    BasicText(text, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Soft, lineHeight = 21.sp))
}

/** Nothing found yet: a slow ring going out, and what to do meanwhile. */
@Composable
private fun Looking() {
    val clock = rememberInfiniteTransition(label = "PairLooking")
    val p by clock.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "PairRing")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(54.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            for (k in 0 until 2) {
                val q = (p + k * 0.5f) % 1f
                drawCircle(Color(0xFF39C6FF).copy(alpha = 0.5f * (1f - q)), radius = size.minDimension * (0.12f + 0.38f * q), center = c, style = Stroke(1.5.dp.toPx()))
            }
            drawCircle(Color(0xFF39C6FF), radius = 3.dp.toPx(), center = c)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            BasicText("Looking for controllers in pairing mode", style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = Color.White.copy(alpha = 0.9f)))
            Spacer(Modifier.height(3.dp))
            BasicText("One shows up here within a few seconds", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Faint))
        }
    }
}

/** The small dot by NEARBY that breathes while the box looks. */
@Composable
internal fun LookingDot() {
    val clock = rememberInfiniteTransition(label = "PairDot")
    val a by clock.animateFloat(0.25f, 1f, infiniteRepeatable(tween(900), androidx.compose.animation.core.RepeatMode.Reverse), label = "PairDotA")
    Box(Modifier.size(6.dp).background(Color(0xFF39C6FF).copy(alpha = a), CircleShape))
}

/** One kind of controller to show the steps for; in focus, it is the one shown. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HowChip(how: PairHow, chosen: Boolean, focus: FocusRequester?, onChosen: () -> Unit) {
    // The white pill is the controller whose steps are shown, from the sheet's first frame and
    // while the focus is over in the list on the right; the focus on a chip brings it forward
    // (critic round 32: on a slow box DualSense stood grey with nothing lit; round 33: the white
    // pill stayed on DualSense while the 8BitDo's steps showed)
    // (at once, not eased: round 37's shot had the white plate still on DualSense seconds after
    // the 8BitDo's steps came, the ease held by a stalled frame clock; a segment switches flat)
    val lit = if (chosen) 1f else 0f
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onChosen,
        modifier = (if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .height(34.dp)
            .onFocusChanged { if (it.isFocused) onChosen() },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        // (as wide as its name: filling the size, the first chip took the whole row, run 172)
        Box(
            // Chosen: a filled pill (the steps below are its); in focus: the white plate. Drawn
            // plainly with the chip, not as glass, so the plate and the steps never disagree for
            // a frame (round 25: the glass behind lagged the focus on the 4K emulator)
            Modifier.fillMaxHeight().drawBehind {
                val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                val rest = if (chosen) 0.2f else 0.06f
                if (lit < 1f) drawRoundRect(Color.White.copy(alpha = rest * (1f - lit)), cornerRadius = r)
                if (lit > 0f) drawRoundRect(Color.White.copy(alpha = 0.95f * lit), cornerRadius = r)
            }.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                how.label,
                style = TextStyle(
                    fontFamily = OutfitFamily, fontSize = 13.sp,
                    color = lerp(if (chosen) Color.White else Soft, Color(0xFF0A1222), lit)
                )
            )
        }
    }
}

/** A plain glass button of the sheet's. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SheetButton(label: String, primary: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "SheetButtonLit")
    val shape = RoundedCornerShape(50)
    Surface(
        onClick = onClick,
        modifier = Modifier.height(36.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        Box(
            Modifier.fillMaxHeight().btPane(shape, { lit }, rest = if (primary) 0.12f else 0f).padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(label, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = lerp(Color.White, Color(0xFF0A1222), lit)))
        }
    }
}

/** A controller found nearby: its name, what kind, and where its pairing stands; OK pairs it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NearRow(n: NearPad, onPair: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "NearRowLit")
    val shape = RoundedCornerShape(14.dp)
    val brand = brandOf(n.kind)
    val name = OsGames.shortName(OsGames.Pad(0, n.name, n.kind, null))
    Surface(
        onClick = { if (n.state == NearPad.State.Found || n.state == NearPad.State.Failed) onPair() },
        modifier = Modifier.fillMaxWidth().height(58.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.Transparent, focusedContentColor = Color.White,
            pressedContainerColor = Color.Transparent, pressedContentColor = Color.White
        )
    ) {
        val ink = lerp(Color.White, Color(0xFF0A1222), lit)
        Row(
            Modifier.fillMaxSize().btPane(shape, { lit }).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NeonGlyph(OsGames.glyphOf(n.kind), { lerp(brand, Color(0xFF0A1222), lit) }, Modifier.size(26.dp), plain = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                BasicText(name, style = TextStyle(fontFamily = OutfitFamily, fontSize = 15.sp, color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                BasicText(
                    when (n.kind) {
                        OsGames.PadKind.PlayStation -> "PlayStation controller"
                        OsGames.PadKind.EightBitDo -> "8BitDo controller"
                        OsGames.PadKind.Xbox -> "Xbox controller"
                        OsGames.PadKind.Switch -> "Nintendo controller"
                        OsGames.PadKind.Other -> "Controller"
                    },
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, color = ink.copy(alpha = 0.6f))
                )
            }
            Spacer(Modifier.width(10.dp))
            StateMark(n.state, lit, n.again)
        }
    }
}

/** Where a pairing stands, at the row's end: Pair, a turning ring, Connected with a tick. */
@Composable
private fun StateMark(state: NearPad.State, lit: Float, again: Boolean) {
    val ink = lerp(Color.White, Color(0xFF0A1222), lit)
    val style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp)
    when (state) {
        NearPad.State.Found -> Box(
            Modifier.background(lerp(Color.White.copy(alpha = 0.14f), Color(0xFF0A1222), lit), RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 5.dp)
        ) { BasicText(if (again) "Pair again" else "Pair", style = style.copy(color = Color.White)) }
        NearPad.State.Pairing -> Row(verticalAlignment = Alignment.CenterVertically) {
            val clock = rememberInfiniteTransition(label = "PairSpin")
            val turn by clock.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "PairTurn")
            Canvas(Modifier.size(16.dp)) {
                drawArc(ink.copy(alpha = 0.2f), 0f, 360f, false, style = Stroke(2.dp.toPx()))
                drawArc(ink, turn, 100f, false, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
            Spacer(Modifier.width(8.dp))
            BasicText("Pairing", style = style.copy(color = ink.copy(alpha = 0.85f)))
        }
        NearPad.State.Paired -> BasicText("Paired · press its home button", style = style.copy(color = ink.copy(alpha = 0.75f)))
        NearPad.State.Connected -> Row(verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Check, lerp(Good, Color(0xFF0A1222), lit), Modifier.size(16.dp), plain = true)
            Spacer(Modifier.width(6.dp))
            BasicText("Connected", style = style.copy(color = lerp(Good, Color(0xFF0A1222), lit)))
        }
        NearPad.State.Failed -> BasicText("Didn’t pair · try again", style = style.copy(color = lerp(Warm, Color(0xFF0A1222), lit)))
    }
}

// ── The drawing: a controller seen from the front, the buttons to hold pulsing ──

/** A pad's outline: its middle and two grips as one piece, the corner where a grip leaves it filled as it is on a cast shell. [p]: its 720 wide units. */
internal fun padShell(body: Path, gripL: Path, gripR: Path, p: (Float, Float) -> Offset): Path {
    fun fillet(x: (Float) -> Float) = Path().apply {
        // (from on the one edge to on the other, along both: a point of it stood out of the shell)
        val a = p(x(135f), 100f); val m = p(x(129.7f), 113.9f); val b = p(x(104.6f), 146f); val c = p(x(180f), 160f)
        moveTo(a.x, a.y); quadraticTo(m.x, m.y, b.x, b.y); lineTo(c.x, c.y); close()
    }
    return listOf(gripL, gripR, fillet { it }, fillet { 720f - it }).fold(body) { all, one -> Path().apply { op(all, one, PathOperation.Union) } }
}

private fun DrawScope.drawHow(how: PairHow, t: Float, measurer: TextMeasurer) {
    // (the same body as the controller test's, smaller: 720 x 390 units)
    val u = min(size.width / 720f, size.height / 390f)
    val ox = (size.width - 720f * u) / 2f
    fun p(x: Float, y: Float) = Offset(ox + x * u, y * u)
    fun r(l: Float, tp: Float, rt: Float, b: Float) = Rect(ox + l * u, tp * u, ox + rt * u, b * u)
    fun label(text: String, at: Offset, color: Color = Soft) {
        // (13 sp: round 40 read 11 sp as 8 px on the 4K screen)
        val layout = measurer.measure(text, TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = color))
        drawText(layout, topLeft = Offset(at.x - layout.size.width / 2f, at.y - layout.size.height / 2f))
    }
    val brand = how.brand

    val body = Path().apply { addRoundRect(RoundRect(r(130f, 52f, 590f, 306f), CornerRadius(70f * u))) }
    val gripL = Path().apply { addRoundRect(RoundRect(r(78f, 112f, 262f, 376f), CornerRadius(92f * u, 112f * u))) }
    val gripR = Path().apply { addRoundRect(RoundRect(r(458f, 112f, 642f, 376f), CornerRadius(92f * u, 112f * u))) }
    val shell = padShell(body, gripL, gripR, ::p)
    // (filled as the controller test draws it, so the two read as one pad: round 22 saw a
    // filled pad there and a grey outline here)
    drawPath(shell, Brush.verticalGradient(listOf(Color(0xFF1A2648), Color(0xFF0B1228)), startY = 52f * u, endY = 376f * u))
    drawPath(shell, Color.White.copy(alpha = 0.2f), style = Stroke(1.5f * u.coerceAtLeast(1f)))

    // The parts every pad has, faint: the sticks, the D-pad, the face buttons
    val idle = Color.White.copy(alpha = 0.16f)
    // (the left stick over the D-pad on every pad but Sony's, as they are made; visual critic 10)
    val stick = if (how == PairHow.DualSense) p(262f, 246f) else p(200f, 160f)
    val cross = if (how == PairHow.DualSense) p(200f, 160f) else p(262f, 246f)
    drawCircle(idle, 34f * u, stick, style = Stroke(2f * u))
    drawCircle(idle, 34f * u, p(458f, 246f), style = Stroke(2f * u))
    for ((dx, dy) in listOf(0f to -26f, 0f to 26f, -26f to 0f, 26f to 0f)) {
        drawRoundRect(idle, Offset(cross.x + (dx - 11f) * u, cross.y + (dy - 11f) * u), Size(22f * u, 22f * u), CornerRadius(5f * u))
    }
    for ((dx, dy) in listOf(0f to -28f, 0f to 28f, -28f to 0f, 28f to 0f)) drawCircle(idle, 12f * u, p(520f + dx, 160f + dy))

    // A pulse: the button lit in the brand's colour, a ring going out from it
    val pulse = (t * 2f) % 1f
    fun press(c: Offset, radius: Float) {
        drawCircle(brand.copy(alpha = 0.55f * (1f - pulse)), radius * (1.2f + 1.1f * pulse), c, style = Stroke(2f * u))
        drawCircle(brand, radius, c)
        drawCircle(Color.White.copy(alpha = 0.6f), radius * 0.45f, c)
    }
    fun pressPill(rect: Rect) {
        val grow = 6f * u + 14f * u * pulse
        drawRoundRect(
            brand.copy(alpha = 0.55f * (1f - pulse)),
            Offset(rect.left - grow, rect.top - grow), Size(rect.width + 2 * grow, rect.height + 2 * grow),
            CornerRadius(rect.height / 2f + grow), style = Stroke(2f * u)
        )
        drawRoundRect(brand, rect.topLeft, rect.size, CornerRadius(rect.height / 2f))
    }

    when (how) {
        PairHow.DualSense -> {
            // The touch pad, its light bars either side flashing twice and twice again
            drawRoundRect(Color.White.copy(alpha = 0.1f), p(290f, 66f), Size(140f * u, 96f * u), CornerRadius(14f * u))
            val flash = ((t * 8f).toInt() % 4).let { it == 0 || it == 2 }
            val bar = if (flash) Color(0xFF4D8BFF) else Color(0xFF4D8BFF).copy(alpha = 0.18f)
            drawLine(bar, p(280f, 74f), p(280f, 154f), strokeWidth = 5f * u, cap = StrokeCap.Round)
            drawLine(bar, p(440f, 74f), p(440f, 154f), strokeWidth = 5f * u, cap = StrokeCap.Round)
            pressPill(r(244f, 76f, 262f, 104f))
            press(p(360f, 232f), 15f * u)
            // (above the pad on a short leader, not on its outline: round 24)
            drawLine(Color.White.copy(alpha = 0.35f), p(222f, 44f), p(246f, 72f), strokeWidth = 1.2f * u, cap = StrokeCap.Round)
            label("Create", p(206f, 30f), Color.White)
            label("PS", p(360f, 274f), Color.White)
            label("Light bar", p(360f, 186f))
        }
        PairHow.EightBitDo -> {
            // Pair on the top edge; four lights along the foot running while it looks
            pressPill(r(222f, 44f, 270f, 58f))
            label("Pair (on top)", p(246f, 22f), Color.White)
            drawCircle(Color.White.copy(alpha = 0.22f), 11f * u, p(396f, 140f))
            label("Start", p(396f, 104f))
            val lit = (t * 8f).toInt() % 4
            for (i in 0 until 4) {
                val on = i == lit
                drawCircle(if (on) brand else Color.White.copy(alpha = 0.16f), 6f * u, p(330f + i * 20f, 290f))
            }
            // (over its dots, on the body: under them it crossed the body's foot)
            label("Lights", p(360f, 262f))
        }
        PairHow.Xbox -> {
            // The Xbox button flashing; the pair button on the top edge
            val quick = ((t * 10f).toInt() % 2) == 0
            drawCircle(if (quick) brand.copy(alpha = 0.9f) else brand.copy(alpha = 0.25f), 22f * u, p(360f, 104f))
            drawCircle(Color.White.copy(alpha = 0.5f), 22f * u, p(360f, 104f), style = Stroke(1.5f * u))
            pressPill(r(400f, 44f, 444f, 58f))
            label("Pair (on top)", p(422f, 22f), Color.White)
            label("Xbox", p(360f, 144f))
        }
        PairHow.SwitchPro -> {
            // The sync button on the top edge; the four player lights along the foot running to and fro
            pressPill(r(322f, 44f, 352f, 58f))
            label("Sync (on top)", p(337f, 22f), Color.White)
            val k = (t * 12f).toInt() % 6
            val lit = if (k < 4) k else 6 - k
            for (i in 0 until 4) {
                drawCircle(if (i == lit) Color(0xFF86FF6A) else Color.White.copy(alpha = 0.16f), 6f * u, p(330f + i * 20f, 290f))
            }
            label("Lights", p(360f, 262f))
        }
    }
}

// ── Finding and pairing ──

/**
 * Looks for controllers in pairing mode while the sheet shows (Bluetooth discovery, started again
 * each time it ends), pairs the one chosen, and follows it until Android has it as a controller.
 */
@SuppressLint("MissingPermission")
internal class PadFinder(private val context: Context) {
    val near = mutableStateListOf<NearPad>()
    var looking by mutableStateOf(false)
    var power by mutableStateOf(false)
    private val adapter: BluetoothAdapter? = runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()
    private val main = Handler(Looper.getMainLooper())
    private var open = false
    /** The controller whose old pairing is being taken away, to be paired anew. */
    @Volatile private var renewing: String? = null

    fun available(): Boolean = adapter != null

    fun allowed(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        fun has(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
        return has(Manifest.permission.BLUETOOTH_SCAN) && has(Manifest.permission.BLUETOOTH_CONNECT)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED, BluetoothDevice.ACTION_CLASS_CHANGED -> {
                    val d = deviceOf(i) ?: return
                    val cls = classOf(i) ?: runCatching { d.bluetoothClass }.getOrNull()
                    // (a pad whose name comes a moment later, in a name-changed broadcast of its own,
                    // is listed by its class as a Controller meanwhile; function critic 5)
                    val said = runCatching { d.name }.getOrNull() ?: i.getStringExtra(BluetoothDevice.EXTRA_NAME)
                    val name = said ?: near.firstOrNull { it.address == d.address }?.name ?: if (isController(null, cls)) "Controller" else return
                    if (!isController(name, cls)) return
                    if (near.none { it.address == d.address }) android.util.Log.i("PadPair", "found $name")
                    val was = near.firstOrNull { it.address == d.address }
                    // (one the box knows that still answers has been paired with something else since:
                    // it said Paired and could not be chosen, so it never came back; the speed critic,
                    // round 19)
                    val bonded = runCatching { d.bondState }.getOrNull() == BluetoothDevice.BOND_BONDED
                    val state = if (was != null && was.state != NearPad.State.Found) was.state else NearPad.State.Found
                    put(NearPad(d.address, name, OsGames.kindOf(name, 0), state, again = bonded && state == NearPad.State.Found))
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> looking = true
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    looking = false
                    // Again, unless a pairing is under way (looking slows it down)
                    if (open) main.postDelayed({ if (open && near.none { it.state == NearPad.State.Pairing }) scan() }, 1500)
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val d = deviceOf(i) ?: return
                    val was = near.firstOrNull { it.address == d.address } ?: return
                    // (its old pairing is gone: now the new one)
                    if (renewing == d.address && i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) == BluetoothDevice.BOND_NONE) {
                        renewing = null
                        return pair(d.address)
                    }
                    val state = when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)) {
                        BluetoothDevice.BOND_BONDING -> NearPad.State.Pairing
                        // (connected only once Android has it as an input of its own, [inputs]: a
                        // second DualSense read "Connected" off the first one; function critic 9)
                        BluetoothDevice.BOND_BONDED -> if (was.state == NearPad.State.Connected) NearPad.State.Connected else NearPad.State.Paired
                        else -> if (was.state == NearPad.State.Pairing) NearPad.State.Failed else was.state
                    }
                    android.util.Log.i("PadPair", "${was.name}: $state")
                    put(was.copy(state = state))
                    if (state != NearPad.State.Pairing && open) main.postDelayed({ if (open && !looking) scan() }, 1500)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    power = adapter?.isEnabled == true
                    if (power && open) scan()
                }
            }
        }
    }

    /** The pads Android already had as inputs when the sheet opened (and those since matched). */
    private val hadPads = HashSet<String>()

    // A controller Android now has as an input: the one just paired is connected. Only a pad that
    // is new since the sheet opened, matched by its name first, else by its kind (function critic
    // 10: a first DualSense coming back, or a pad's change, marked a second one still pairing)
    private val inputs = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = check(deviceId)
        override fun onInputDeviceChanged(deviceId: Int) {}
        override fun onInputDeviceRemoved(deviceId: Int) {}
        private fun check(deviceId: Int) {
            val device = android.view.InputDevice.getDevice(deviceId)?.takeIf { OsGames.isPad(it) } ?: return
            if (!hadPads.add(device.descriptor)) return
            val kind = OsGames.kindOf(device.name, device.vendorId)
            // (or one the box knew, that only woke and came back by itself)
            val waiting = near.filter { it.state == NearPad.State.Paired || it.state == NearPad.State.Pairing || it.again }
            val n = waiting.firstOrNull { it.name.equals(device.name, ignoreCase = true) }
                ?: waiting.firstOrNull { it.kind == kind }
                // (or the only one waiting, whatever it was called while found: a pad found as
                // "Controller" has no kind to match; function critic 11)
                ?: waiting.filter { !it.again }.singleOrNull() ?: waiting.singleOrNull() ?: return
            put(n.copy(state = NearPad.State.Connected, again = false))
            android.util.Log.i("PadPair", "${n.name}: connected")
            // It says hello in hand, and takes the OS's light
            OsGames.rumble(device, pulses = 2, ms = 90L)
            OsGames.lightAll(context)
        }
    }

    fun start() {
        if (open) return
        open = true
        power = adapter?.isEnabled == true
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothDevice.ACTION_CLASS_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        // (exported: below Android 13 ContextCompat's NOT_EXPORTED asks the sender for this app's
        // own signature permission, and found pads come from the Bluetooth app's own uid, so the
        // list stayed empty on the box)
        val flag = if (com.lumera.app.os.NeonOs.active) ContextCompat.RECEIVER_EXPORTED else ContextCompat.RECEIVER_NOT_EXPORTED
        runCatching { ContextCompat.registerReceiver(context, receiver, filter, flag) }
        hadPads.clear()
        context.getSystemService(InputManager::class.java)?.let { im ->
            im.inputDeviceIds.forEach { id -> im.getInputDevice(id)?.takeIf { OsGames.isPad(it) }?.let { hadPads += it.descriptor } }
        }
        context.getSystemService(InputManager::class.java)?.registerInputDeviceListener(inputs, main)
        scan()
    }

    fun stop() {
        if (!open) return
        open = false
        main.removeCallbacksAndMessages(null)
        renewing = null
        runCatching { adapter?.cancelDiscovery() }
        runCatching { context.unregisterReceiver(receiver) }
        context.getSystemService(InputManager::class.java)?.unregisterInputDeviceListener(inputs)
        looking = false
    }

    private fun scan() {
        val a = adapter ?: return
        if (!a.isEnabled || !allowed()) return
        runCatching {
            if (a.isDiscovering) a.cancelDiscovery()
            looking = a.startDiscovery()
        }.onFailure { android.util.Log.w("PadPair", "can't look: ${it.message}") }
    }

    /** Pairs the one at [address]: it stands as pairing in the next frame, Android is asked behind (each of its answers took the keys' own thread). */
    fun pair(address: String) {
        val a = adapter ?: return
        val n = near.firstOrNull { it.address == address } ?: return
        put(n.copy(state = NearPad.State.Pairing))
        fun came(state: NearPad.State, from: NearPad.State? = NearPad.State.Pairing) = main.post {
            // (what Android itself has said of it since goes before this)
            if (open) near.firstOrNull { it.address == address && (from == null || it.state == from) }?.let { put(it.copy(state = state)) }
        }
        Thread({
            runCatching {
                // (looking and pairing at once makes the pairing slow or fail)
                a.cancelDiscovery()
                val d = a.getRemoteDevice(address)
                if (d.bondState == BluetoothDevice.BOND_BONDED) {
                    // (Android only pairs with one it doesn't know: the old pairing goes first)
                    renewing = address
                    val gone = runCatching { d.javaClass.getMethod("removeBond").invoke(d) as? Boolean }.getOrNull() == true
                    android.util.Log.i("PadPair", "pair ${n.name} again: $gone")
                    if (!gone) { renewing = null; came(NearPad.State.Failed) }
                    else main.postDelayed({ if (renewing == address) { renewing = null; came(NearPad.State.Failed, null) } }, 8_000)
                    return@Thread
                }
                val asked = d.createBond()
                android.util.Log.i("PadPair", "pair ${n.name}: $asked")
                if (!asked) came(if (d.bondState == BluetoothDevice.BOND_BONDED) NearPad.State.Paired else NearPad.State.Failed)
            }.onFailure {
                android.util.Log.w("PadPair", "can't pair ${n.name}: ${it.message}")
                came(NearPad.State.Failed)
            }
        }, "pad-pair").start()
    }

    fun turnOn(context: Context) {
        runCatching { context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }


    private fun put(n: NearPad) {
        val at = near.indexOfFirst { it.address == n.address }
        if (at >= 0) { if (near[at] != n) near[at] = n } else near += n
    }

    @Suppress("DEPRECATION")
    private fun deviceOf(i: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)

    @Suppress("DEPRECATION")
    private fun classOf(i: Intent): BluetoothClass? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
        else i.getParcelableExtra(BluetoothDevice.EXTRA_CLASS)

    companion object {
        /** A gamepad or joystick by its Bluetooth class, or a controller by its name (8BitDo's in some modes say only their name). */
        fun isController(name: String?, cls: BluetoothClass?): Boolean {
            if (cls != null && cls.majorDeviceClass == BluetoothClass.Device.Major.PERIPHERAL) {
                val minor = cls.deviceClass and 0x3C
                if (minor == 0x04 || minor == 0x08) return true
            }
            val n = name?.lowercase() ?: return false
            return listOf("controller", "gamepad", "8bitdo", "dualsense", "dualshock", "xbox", "joy-con").any { it in n }
        }
    }
}
