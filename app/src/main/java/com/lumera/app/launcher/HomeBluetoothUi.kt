package com.lumera.app.launcher

import androidx.compose.ui.graphics.ImageBitmap
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.R
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.DialogWindowProvider
import android.view.WindowManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider

/** "AirPods turned on": the name, cut short when it is long. */
internal fun btTitle(name: String): String = "${name.take(24).trimEnd()} turned on"

/** What Connect told the person, when it did not just connect. */
internal fun btConnectNote(result: BtConnect, name: String, disconnect: Boolean = false): String? = when (result) {
    BtConnect.Direct -> if (disconnect) "Disconnecting $name…" else "Connecting $name…"
    BtConnect.Helper -> null
    BtConnect.Settings -> if (disconnect) "Pick $name and press Disconnect" else "Pick $name and press Connect"
    BtConnect.Failed -> "Couldn't reach $name"
}

// The Bluetooth card, corner and panel are made of the Control Center's liquid glass in every
// style: clear panes lit at the rim, white text on them, a white plate under the button in focus
private val Body = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))
private val Ink = GlassInk
private val Soft = Color.White.copy(alpha = 0.64f)
/** Inside each pane: just enough shade for white text over a bright picture, the glass stays clear. */
private val Clear = Color(0x2E05060A)
/** The colour of a device that is on, as the Control Center marks what is on. */
private val On = Color(0xFF5CE1FF)
private val Pill = RoundedCornerShape(50)

/** A soft shadow under white text, gone as the plate under it turns white. */
private fun shade(lit: Float) = Shadow(Color.Black.copy(alpha = 0.5f * (1f - lit)), Offset(0f, 1f), 6f)

/** A button or row: clear liquid glass at rest, a white plate in focus, as on Apple TV. */
internal fun Modifier.btPane(shape: Shape, lit: () -> Float, rest: Float = 0f): Modifier =
    drawBehind {
        val outline = shape.createOutline(size, layoutDirection, this)
        drawOutline(outline, Clear)
        // The button to press stands out a touch from the rest
        if (rest > 0f) drawOutline(outline, Color.White.copy(alpha = rest))
    }
        .glassPane(HomeGlass.Liquid, shape, lit)
        .drawBehind {
            val l = lit()
            if (l > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), Color.White.copy(alpha = 0.94f), alpha = l)
        }

/**
 * The panel everything sits on: liquid glass as Apple makes it, over what lies under it blurred,
 * its colours deepened and bent at the rim like a lens ([backdropBlur]), a soft shadow round it.
 * On the home screen that is the home screen itself; in a window of its own, or over another app,
 * a still of the screen as it opened. Where nothing can be blurred it stays clear, with only a
 * breath of smoke under it so the writing holds. A [sheet] without a backdrop lies over the TV's
 * own blur of the whole screen behind its window, where the TV has one, so it takes only frost.
 * [tone] below 1 darkens what shows through, for writing over a bright picture.
 */
@Composable
internal fun Modifier.btPanel(shape: Shape, sheet: Boolean = false, tone: Float = 0.9f): Modifier {
    val frosted = LocalBackdrop.current != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return glassShadow(shape) { 1f }
        .then(
            when {
                frosted -> Modifier.backdropBlur(shape, tone = tone)
                sheet -> Modifier.drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), Frost) }
                else -> Modifier.drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), Clear) }
            }
        )
        // Neon Tokyo OS: the glass carries the deep blue of the rest of the OS instead of neutral grey
        .then(if (com.lumera.app.os.NeonOs.active) Modifier.drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), OsDeep) } else Modifier)
        .glassPane(HomeGlass.Liquid, shape, lit = { 0f })
}

private val Frost = Color(0x1FFFFFFF)
private val OsDeep = Color(0x660E2A55)

/**
 * The sheet's window blurs the whole screen behind it where the TV can (Android 12 and later, if
 * the maker left cross-window blur on), and dims it only lightly, so the sheet reads as glass.
 */
@Composable
private fun SheetWindow() {
    val view = LocalView.current
    val density = LocalDensity.current
    DisposableEffect(view) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            val blurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && window.windowManager.isCrossWindowBlurEnabled
            if (blurs && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply { blurBehindRadius = with(density) { 36.dp.roundToPx() } }
                window.setDimAmount(0.22f)
            } else {
                window.setDimAmount(0.4f)
            }
        }
        onDispose { }
    }
}

/** The blue of a device's mark: a drop of liquid glass, lighter at its top and lit along its rim. */
private val BlueTop = Color(0xFFA6F0FF)
private val BlueFoot = Color(0xFF2BB8EE)

internal fun Modifier.blueDisc(tint: Color = On, dim: () -> Float = { 0f }): Modifier = drawWithCache {
    val r = size.minDimension / 2f
    val top = if (tint == On) BlueTop else lerp(tint, Color.White, 0.45f)
    val foot = if (tint == On) BlueFoot else lerp(tint, Color.Black, 0.18f)
    val body = Brush.verticalGradient(listOf(top, tint, foot))
    val gloss = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.55f), 1f to Color.Transparent,
        center = Offset(size.width * 0.38f, size.height * 0.22f), radius = r * 0.85f
    )
    val rim = Stroke(1.2.dp.toPx())
    val halo = Brush.radialGradient(
        0.6f to tint.copy(alpha = 0.35f), 1f to Color.Transparent,
        center = Offset(size.width / 2f, size.height / 2f), radius = r * 1.45f
    )
    onDrawBehind {
        val a = 1f - 0.4f * dim().coerceIn(0f, 1f)
        drawCircle(halo, r * 1.45f, alpha = a)
        drawCircle(body, r, alpha = a)
        drawCircle(gloss, r, alpha = a)
        drawCircle(Color.White, r - rim.width / 2f, style = rim, alpha = 0.45f * a)
    }
}

private fun btText(size: Float, color: Color, lit: Float = 0f, align: TextAlign? = null) = TextStyle(
    fontFamily = Body,
    fontSize = size.sp,
    color = color,
    shadow = shade(lit),
    textAlign = align ?: TextAlign.Unspecified
)

/**
 * A glass pill with its words in the middle. The rows of buttons give each the same width, so a
 * row of them reads as one even bar.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlassButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    glyph: Glyph? = null,
    height: Dp = 38.dp
) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "BtButtonLit")
    Surface(
        onClick = onClick,
        modifier = modifier.height(height).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = Pill),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f, pressedScale = 0.97f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = Ink,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = Ink
        )
    ) {
        Row(
            Modifier.fillMaxSize().btPane(Pill, { lit }, rest = if (primary) 0.12f else 0f).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ink = lerp(Color.White, Ink, lit)
            if (glyph != null) {
                NeonGlyph(glyph, { lerp(Color.White, Ink, lit) }, Modifier.size(13.dp), plain = true)
                Spacer(Modifier.width(6.dp))
            }
            BasicText(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = btText(12f, ink, lit))
        }
    }
}

/**
 * A device as a row of glass: its mark in a disc that fills with colour while it is on, its name
 * and what it is doing, and at the end the round mark Apple uses for the sound in use.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DeviceLine(
    glyph: Glyph,
    name: String,
    inUse: Boolean,
    status: (focused: Boolean) -> String?,
    lit: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "BtRowLit")
    Surface(
        onClick = onClick,
        modifier = modifier.height(50.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = Pill),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = Ink,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = Ink
        )
    ) {
        val ink = lerp(Color.White, Ink, glow)
        Row(
            Modifier.fillMaxSize().btPane(Pill, { glow }).padding(start = 9.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(32.dp).blueDisc { if (lit) 0f else 1f - glow },
                contentAlignment = Alignment.Center
            ) {
                NeonGlyph(glyph, Ink, Modifier.size(20.dp), plain = true)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BasicText(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = btText(13f, ink, glow))
                status(focused)?.let {
                    BasicText(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = btText(10f, lerp(Soft, Ink.copy(alpha = 0.65f), glow), glow))
                }
            }
            Spacer(Modifier.width(8.dp))
            Tick(inUse, ink, glow)
        }
    }
}

/** The round mark at a row's end: an empty ring, or a filled one with a tick for what is in use. */
@Composable
private fun Tick(checked: Boolean, ink: Color, lit: Float) {
    Canvas(Modifier.size(20.dp)) {
        val r = size.minDimension / 2f
        if (checked) {
            drawCircle(lerp(Color.White, Ink, lit), r)
            val k = size.minDimension / 100f
            val p = Path().apply {
                moveTo(28f * k, 52f * k); lineTo(44f * k, 67f * k); lineTo(73f * k, 34f * k)
            }
            drawPath(p, lerp(Ink, Color.White, lit), style = Stroke(width = 9f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
        } else {
            drawCircle(ink.copy(alpha = 0.7f), r - 1.2.dp.toPx(), style = Stroke(1.8.dp.toPx()))
        }
    }
}

/**
 * The time a card has left, as a short bar in the middle of its foot that draws in to its centre
 * from both ends. Drawn only: no layout or composition per frame.
 */
@Composable
private fun TimeLeft(left: () -> Float) {
    Spacer(
        Modifier.width(64.dp).height(3.dp).drawBehind {
            val r = CornerRadius(size.height / 2f)
            drawRoundRect(Color.White.copy(alpha = 0.14f), cornerRadius = r)
            val w = size.width * left().coerceIn(0f, 1f)
            if (w > 0f) drawRoundRect(Color.White.copy(alpha = 0.75f), topLeft = Offset((size.width - w) / 2f, 0f), size = Size(w, size.height), cornerRadius = r)
        }
    )
}

/**
 * The card of a paired device that was just switched on, in the corner: its mark in a disc of glass
 * with its signal going out round it, its name under it, and Connect and Not now side by side, the
 * same width. It takes the focus, so OK connects at once; Back, "Not now" or the time running out
 * put it away.
 */
@Composable
internal fun BluetoothCard(
    device: BtDevice,
    onConnect: () -> Unit,
    onDismiss: (hadFocus: Boolean, pressed: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showMs: Int = BtRules.SHOW_MS
) {
    val connect = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState(onDismiss)

    // The mark grows into its disc on a spring, then its signal starts going out
    val mark = remember(device.address) { Animatable(0f) }
    val left = remember(device.address) { Animatable(1f) }
    LaunchedEffect(device.address) {
        mark.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 260f))
    }
    LaunchedEffect(device.address) {
        // Asked again until the focus has truly landed: the card is still growing in on the first frames
        for (attempt in 0 until 30) {
            withFrameNanos { }
            if (focused) break
            runCatching { connect.requestFocus() }
        }
        left.snapTo(1f)
        left.animateTo(0f, tween(showMs, easing = LinearEasing))
        dismiss(focused, false)
    }
    val wave by rememberBeatLoop(0f, 1f, 2400)
    BackHandler(enabled = focused) { dismiss(true, true) }

    Column(
        modifier = modifier
            .width(292.dp)
            .btPanel(RoundedCornerShape(28.dp))
            .onFocusChanged { focused = it.hasFocus }
            .focusGroup()
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            SignalWaves(On, inner = 29.dp, progress = { wave }, lit = { mark.value.coerceIn(0f, 1f) })
            Box(
                Modifier
                    .size(58.dp)
                    .graphicsLayer {
                        val m = mark.value
                        alpha = m.coerceIn(0f, 1f)
                        scaleX = 0.55f + 0.45f * m
                        scaleY = 0.55f + 0.45f * m
                    }
                    .blueDisc(),
                contentAlignment = Alignment.Center
            ) {
                NeonGlyph(device.kind.glyph, Ink, Modifier.size(32.dp), plain = true)
            }
        }
        Spacer(Modifier.height(4.dp))
        BasicText(
            btTitle(device.name),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = btText(16f, Color.White, align = TextAlign.Center)
        )
        Spacer(Modifier.height(2.dp))
        BasicText("Bluetooth · nearby", maxLines = 1, style = btText(10.5f, Soft, align = TextAlign.Center))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Connect", onConnect, Modifier.weight(1f).focusRequester(connect), primary = true)
            GlassButton("Not now", { dismiss(true, true) }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        TimeLeft { left.value }
    }
}

/** Rings going out round the disc and fading as they go: drawn only, no layout per frame. */
@Composable
private fun SignalWaves(color: Color, inner: Dp, progress: () -> Float, lit: () -> Float) {
    Spacer(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val line = Stroke(1.5.dp.toPx())
                val from = inner.toPx()
                val to = size.minDimension / 2 - 1.dp.toPx()
                val soft = Brush.radialGradient(
                    0f to color.copy(alpha = 0.22f),
                    1f to Color.Transparent,
                    center = Offset(size.width / 2, size.height / 2),
                    radius = size.minDimension / 2
                )
                onDrawBehind {
                    val l = lit()
                    if (l <= 0f) return@onDrawBehind
                    drawCircle(soft, alpha = l)
                    for (k in 0 until 3) {
                        val t = (progress() + k / 3f) % 1f
                        drawCircle(color, radius = from + (to - from) * t, alpha = (1f - t) * 0.65f * l, style = line)
                    }
                }
            }
    )
}

/**
 * The Bluetooth button's panel: the paired devices that play sound, which of them are on, and
 * which belong to the profile at home. OK on a device connects it; the button beside it takes it as
 * this profile's, so its card shows here and on no one else's home screen. With [preview] it shows
 * those made-up devices instead of the TV's, for the screenshots of the emulator, which has none.
 */
@Composable
internal fun HomeBluetoothDialog(
    bt: HomeBluetooth,
    profile: HomeProfile,
    profiles: List<HomeProfile>,
    onConnect: (BtDevice) -> Unit,
    onDismiss: () -> Unit,
    preview: List<BtDevice>? = null
) {
    val context = LocalContext.current
    val realDevices by bt.devices.collectAsState()
    val realNearby by bt.nearby.collectAsState()
    val realOwners by bt.owners.collectAsState()
    val realOn by bt.on.collectAsState()
    val realPermitted by bt.permitted.collectAsState()
    val previewDevices = remember(preview) { preview?.mapIndexed { i, d -> if (i == 0) d.copy(connected = true) else d } }
    var previewOwners by remember(preview) {
        mutableStateOf(preview?.firstOrNull()?.let { mapOf(it.address to setOf(profile.id)) }.orEmpty())
    }
    val devices = previewDevices ?: realDevices
    val nearby = if (previewDevices != null) previewDevices.drop(1).take(1).map { it.address }.toSet() else realNearby
    val owners = if (previewDevices != null) previewOwners else realOwners
    val on = previewDevices != null || realOn
    val permitted = previewDevices != null || realPermitted
    val available = previewDevices != null || bt.available
    fun take(address: String, mine: Boolean) {
        if (previewDevices != null) previewOwners = BtRules.take(previewOwners, address, profile.id, mine)
        else bt.take(address, profile.id, mine)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { bt.permissionChanged() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { bt.refresh() }
    LaunchedEffect(permitted, on, devices.isEmpty()) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    val names = profiles.associate { it.id to it.name }
    var showOthers by remember { mutableStateOf(false) }
    // The home screen's layer belongs to its own window: the sheet's glass takes a still of it
    // as the sheet opens, the home screen as it was a frame before
    val home = LocalBackdrop.current
    var still by remember { mutableStateOf<ImageBitmap?>(null) }
    if (home != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        LaunchedEffect(home) {
            home.users += 1
            try {
                withFrameNanos { }
                withFrameNanos { }
                still = runCatching { home.layer.toImageBitmap() }.getOrNull()
            } finally {
                home.users -= 1
            }
        }
    }
    val sheetBackdrop = rememberStillBackdrop()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        SheetWindow()
        CompositionLocalProvider(LocalBackdrop provides if (still != null) sheetBackdrop else null) {
            Box(Modifier.fillMaxSize().stillSource(sheetBackdrop, still), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier
                        .width(452.dp)
                        .panelIn()
                        .btPanel(RoundedCornerShape(30.dp), sheet = true)
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // The mark in its disc over the name, in the middle, as Apple heads a sheet
                    Box(Modifier.size(46.dp).blueDisc(), contentAlignment = Alignment.Center) {
                        NeonGlyph(Glyph.Bluetooth, Ink, Modifier.size(22.dp), plain = true)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BasicText("Bluetooth", style = btText(19f, Color.White, align = TextAlign.Center))
                        BasicText("${profile.name}'s devices", style = btText(10.5f, Soft, align = TextAlign.Center))
                    }
                    val note = when {
                        !available -> "This TV has no Bluetooth."
                        !permitted -> "Neon Tokyo needs Android's OK to see the TV's Bluetooth devices."
                        !on -> "Bluetooth is off on the TV."
                        // Neon Tokyo OS: the words point at the button under them (critic round 31: they
                        // sent you to the TV's settings over a button that pairs)
                        devices.isEmpty() && com.lumera.app.os.NeonOs.active -> "Nothing paired yet. Choose Pair new device to add headphones or a speaker."
                        devices.isEmpty() -> "No headphones or speakers are paired yet. Pair one in the TV's settings, then it shows here."
                        else -> null
                    }
                    if (note != null) {
                        BasicText(note, style = btText(12.5f, Color.White, align = TextAlign.Center), modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                    }
                    // Someone else's headphones stay out of the way unless asked for
                    val theirs = devices.filter { d -> owners[d.address].orEmpty().let { it.isNotEmpty() && profile.id !in it } }
                    val shown = if (showOthers) devices else devices - theirs.toSet()
                    if (available && permitted && on && shown.isNotEmpty()) {
                        Spacer(Modifier.height(2.dp))
                        shown.forEachIndexed { index, device ->
                            val who = owners[device.address].orEmpty()
                            val mine = profile.id in who
                            val others = who.filter { it != profile.id }.mapNotNull { names[it] }.joinToString(", ")
                            val lit = device.connected || device.address in nearby
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                DeviceLine(
                                    glyph = device.kind.glyph,
                                    name = device.name,
                                    inUse = device.connected,
                                    status = { focused ->
                                        val what = when {
                                            device.connected && focused -> "Connected · OK disconnects"
                                            device.connected -> "Connected"
                                            device.address in nearby -> "On, nearby"
                                            focused -> "OK to connect"
                                            mine -> "Off or away"
                                            else -> null
                                        }
                                        val whose = when {
                                            others.isEmpty() -> null
                                            mine -> "also $others's"
                                            else -> "$others's"
                                        }
                                        listOfNotNull(what, whose).joinToString(" · ").ifEmpty { null }
                                    },
                                    lit = lit,
                                    onClick = {
                                        if (!mine) take(device.address, true)
                                        if (preview != null) return@DeviceLine
                                        // A device that is connected lets go, and the sound comes back to the TV
                                        if (device.connected) {
                                            btConnectNote(bt.connect(device.address, disconnect = true), device.name, disconnect = true)
                                                ?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
                                        } else {
                                            onConnect(device)
                                        }
                                    },
                                    modifier = Modifier.weight(1f).then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                                )
                                GlassButton(
                                    if (mine) "Mine" else "Make mine",
                                    { take(device.address, !mine) },
                                    Modifier.width(104.dp),
                                    glyph = if (mine) Glyph.Check else null,
                                    height = 50.dp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    // The panel's buttons share its width evenly, whatever number of them there is
                    // (Neon Tokyo OS: 16 dp, so the white plate in focus, a little larger, keeps clear
                    // of the button beside it; round 31 found 4 px between them)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (com.lumera.app.os.NeonOs.active) 16.dp else 8.dp)) {
                        val even = Modifier.weight(1f)
                        if (available && permitted && on && theirs.isNotEmpty()) {
                            GlassButton(
                                if (showOthers) "Hide others'" else "Others' (${theirs.size})",
                                { showOthers = !showOthers },
                                even.then(if (shown.isEmpty()) Modifier.focusRequester(first) else Modifier)
                            )
                        }
                        if (available && !permitted) {
                            GlassButton(
                                "Allow",
                                { if (Build.VERSION.SDK_INT >= 31) ask.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                even.focusRequester(first),
                                primary = true
                            )
                        }
                        if (available) {
                            GlassButton(
                                if (on && permitted) "Pair new device" else "Bluetooth settings",
                                { HomeApps.start(context, BluetoothHelper.settingsIntent(context)) },
                                even.then(if (permitted && (!on || devices.isEmpty())) Modifier.focusRequester(first) else Modifier),
                                primary = permitted && (!on || devices.isEmpty())
                            )
                        }
                        GlassButton("Close", onDismiss, even.then(if (!available) Modifier.focusRequester(first) else Modifier))
                    }
                    if (available && permitted && devices.isNotEmpty()) {
                        BasicText(
                            "Devices marked as yours pop up in the corner when they're switched on, on your home screen only." +
                                if (preview == null && Build.VERSION.SDK_INT >= 33 && !BluetoothHelper.available(context)) " This TV connects from its own Bluetooth page; Connect opens it." else "",
                            style = btText(10f, Soft.copy(alpha = 0.55f), align = TextAlign.Center),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * The sound corner, opened with Down in the app switcher (Home twice): where the sound can go, as
 * rows of glass. This profile's Bluetooth devices first (OK connects one, or lets it go once
 * connected), then the TV's own outputs: its speakers and the sound system on HDMI (a soundbar or
 * an amplifier on ARC). The one playing has the tick. The first row takes the focus; Back or a
 * while without a press put it away.
 */
@Composable
internal fun SoundCorner(
    devices: List<BtDevice>,
    nearby: Set<String>,
    wired: WiredSound?,
    offerHdmi: Boolean,
    note: String?,
    onConnect: (BtDevice) -> Unit,
    onWired: (WiredOutput) -> Unit,
    onAll: () -> Unit,
    onDismiss: (hadFocus: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showMs: Int = BtRules.CORNER_MS
) {
    val first = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val dismiss by rememberUpdatedState(onDismiss)
    // Each press starts the time again
    var presses by remember { mutableStateOf(0) }
    val left = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        for (attempt in 0 until 30) {
            withFrameNanos { }
            if (focused) break
            runCatching { first.requestFocus() }
        }
    }
    LaunchedEffect(presses) {
        left.snapTo(1f)
        left.animateTo(0f, tween(showMs, easing = LinearEasing))
        dismiss(focused)
    }
    BackHandler(enabled = focused) { dismiss(true) }
    val shown = devices.take(3)
    // Until the TV has said where its sound goes, no wired row has the tick
    val onBluetooth = devices.any { it.connected }
    val tvInUse = wired != null && !onBluetooth && wired.inUse == WiredOutput.Speakers
    val hdmiInUse = wired != null && !onBluetooth && wired.inUse == WiredOutput.Hdmi
    val showHdmi = offerHdmi || wired?.hdmiOn == true
    val hdmiKind = if (wired?.earc == true) "HDMI eARC" else "HDMI ARC"

    Column(
        modifier = modifier
            .width(316.dp)
            .btPanel(RoundedCornerShape(28.dp))
            .onFocusChanged { focused = it.hasFocus }
            .onPreviewKeyEvent {
                presses++
                false
            }
            .focusGroup()
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.height(26.dp), verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Speaker, Color.White, Modifier.size(14.dp), plain = true)
            Spacer(Modifier.width(6.dp))
            BasicText("Sound", style = btText(14f, Color.White))
        }
        if (note != null) {
            BasicText(note, style = btText(11.5f, Soft, align = TextAlign.Center), modifier = Modifier.padding(horizontal = 6.dp))
        }
        shown.forEachIndexed { index, device ->
            DeviceLine(
                glyph = device.kind.glyph,
                name = device.name,
                inUse = device.connected,
                status = { focused ->
                    when {
                        device.connected && focused -> "Playing now · OK disconnects"
                        device.connected -> "Playing now"
                        device.address in nearby -> if (focused) "On, nearby · OK connects" else "On, nearby"
                        focused -> "OK to connect"
                        else -> null
                    }
                },
                lit = device.connected || device.address in nearby,
                onClick = {
                    presses++
                    onConnect(device)
                },
                modifier = Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(first) else Modifier)
            )
        }
        DeviceLine(
            glyph = Glyph.TvScreen,
            name = "TV Speakers",
            inUse = tvInUse,
            status = { focused ->
                when {
                    tvInUse -> "Playing now"
                    focused -> "OK plays the sound here"
                    else -> null
                }
            },
            lit = true,
            onClick = {
                presses++
                onWired(WiredOutput.Speakers)
            },
            modifier = Modifier.fillMaxWidth().then(if (shown.isEmpty()) Modifier.focusRequester(first) else Modifier)
        )
        if (showHdmi) {
            DeviceLine(
                glyph = Glyph.Soundbar,
                name = wired?.hdmiName ?: "Sound system",
                inUse = hdmiInUse,
                status = { focused ->
                    when {
                        hdmiInUse -> "Playing now · $hdmiKind"
                        focused -> "$hdmiKind · OK plays the sound here"
                        wired?.hdmiOn == false -> "$hdmiKind · off or not linked"
                        else -> hdmiKind
                    }
                },
                lit = wired?.hdmiOn != false,
                onClick = {
                    presses++
                    onWired(WiredOutput.Hdmi)
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
        GlassButton("All Bluetooth devices", onAll, Modifier.fillMaxWidth())
        Spacer(Modifier.height(2.dp))
        TimeLeft { left.value }
    }
}
