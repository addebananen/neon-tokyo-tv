package com.lumera.app.control

import com.lumera.app.os.osTv

import com.lumera.app.launcher.stillSource
import com.lumera.app.launcher.rememberStillBackdrop
import com.lumera.app.launcher.LocalBackdrop
import androidx.compose.runtime.CompositionLocalProvider
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.GlassInk
import com.lumera.app.launcher.HomeGlass
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.ProfileFace
import com.lumera.app.launcher.WiredOutput
import com.lumera.app.launcher.blueDisc
import com.lumera.app.launcher.btPanel
import com.lumera.app.launcher.glassPane
import com.lumera.app.ui.components.NeonPalette

private val Numbers = FontFamily(Font(R.font.oswald_medium, FontWeight.Medium))
private val Body = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))
private val Ink = GlassInk
private val Soft get() = Color.White.copy(alpha = if (Os) 0.7f else 0.62f)
private val Calm = Color(0xFF9B8CFF)
/** Neon Tokyo OS: the Control Center in tvOS 26's own terms (plain ticks, On/Off), in the OS's cyan. */
private val Os get() = com.lumera.app.os.NeonOs.active
private val OnSystemBlue = Color.White
/** What is on, in the blue every switch of the OS has (h13: cyan discs beside royal-blue switches). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.osOnBlue() =
    Brush.linearGradient(listOf(com.lumera.app.os.OsOn.from, com.lumera.app.os.OsOn.to), Offset(0f, size.height), Offset(size.width, 0f))
/** Inside each pane: just enough shade for white text over a bright film, the glass stays clear. */
private val Clear = Color(0x2E05060A)

// Sized as Apple TV's: a small cluster in the corner, the film all round it, on one sheet of
// frosted glass as the sound corner on Neon Home
private const val PANEL_W_TV = 236
private const val LIST_W_TV = 288
// Neon Tokyo OS: one width for every page, so a page changes inside the same panel
private val PANEL_W get() = if (Os) 272 else PANEL_W_TV
private val LIST_W get() = if (Os) 272 else LIST_W_TV
private val Sheet = RoundedCornerShape(28.dp)
// Neon Tokyo OS: denser, so the Home tiles behind never show through the rows (no blur across windows yet)
private val Smoke get() = if (Os) Color(0xF00B1A33) else Color(0x9410131B)
private const val GAP = 8
private const val UNIT_H = 44
private val UNIT_W get() = (PANEL_W - 3 * GAP) / 4f

/** 0 to 1 as the panel comes down, back to 0 as it goes. */
@Composable
private fun entrance(shown: Boolean): State<Float> =
    // read only inside graphicsLayer blocks, so opening and closing never recomposes the panel
    animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        // In on a spring that settles without overshoot, out quicker
        animationSpec = if (shown) spring(dampingRatio = 1f, stiffness = 380f) else tween(160, easing = FastOutSlowInEasing),
        label = "CcEntrance"
    )

/** A soft shadow under white text, gone as the button turns white. */
private fun shade(lit: Float) = Shadow(Color.Black.copy(alpha = 0.5f * (1f - lit)), Offset(0f, 1f), 6f)

/**
 * A button: clear liquid glass lit at its rim at rest, a white plate in focus, the way Apple TV's
 * buttons turn.
 */
internal fun Modifier.ccPane(shape: Shape, lit: () -> Float): Modifier =
    if (Os && !com.lumera.app.os.OsAccess.contrast) osPane(shape, lit)
    else drawBehind { drawOutline(shape.createOutline(size, layoutDirection, this), Clear) }
        .glassPane(HomeGlass.Liquid, shape, lit).drawBehind {
        val l = lit()
        if (l > 0f) drawOutline(shape.createOutline(size, layoutDirection, this), Color.White.copy(alpha = 0.94f), alpha = l)
    }

/**
 * The Control Center over whatever the TV shows: the picture behind dims a touch towards the
 * corner the panel hangs in, and the panel grows out of that corner.
 */
@Composable
internal fun ControlPanel(model: CcModel, shown: Boolean) {
    val enter by entrance(shown)
    // A still of what lay under the panel as it opened: the glass blurs and bends it, as Apple's
    // does. Over a protected film there is none, and the panel keeps its smoked glass
    val still = model.still
    val backdrop = rememberStillBackdrop()
    val glassy = still != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    CompositionLocalProvider(LocalBackdrop provides if (glassy) backdrop else null) {
    Box(Modifier.fillMaxSize().stillSource(backdrop, still)) {
        // Neon Tokyo OS: the box's own settings are at work under the panel (a pair of headphones
        // being connected): what was there stays in sight over them, nothing flashes past
        if (model.covering) Box(
            Modifier.fillMaxSize().then(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(40.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Rectangle) else Modifier).drawBehind {
                if (still != null) drawImage(still, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
                else drawRect(Color(0xFF071226))
            }
        )
        // Dim down the whole right side the panel hangs on (a long list reaches the bottom), so
        // the clear glass keeps its look but text behind it never fights the panel's own
        // Says once per opening when the panel has really been drawn all the way in (the CI waits for it)
        val told = remember(shown) { booleanArrayOf(false) }
        val veil by animateFloatAsState(if (CcShown.home && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.26f else 0.73f, tween(220), label = "CcVeil")
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = enter }.drawBehind {
                if (shown && !told[0] && enter > 0.98f) {
                    told[0] = true
                    android.util.Log.i("ControlCenter", "drawn ${model.page}")
                }
                // In the OS all of Home steps back a little, so nothing behind reads as a second focus
                // (over Home less: Home is light by then, as it is under Settings: round 61)
                if (Os) drawRect(Color(0xFF050A1A), alpha = veil)
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        (if (Os) 0.30f else 0.40f) to Color.Transparent,
                        0.62f to Color.Black.copy(alpha = if (Os || glassy) 0.34f else 0.58f),
                        1f to Color.Black.copy(alpha = if (Os) 0.6f else if (glassy) 0.5f else 0.78f)
                    )
                )
            }
        )
        Column(
            Modifier
                .align(Alignment.TopEnd)
                // Neon Tokyo OS: on Home's own right margin and the banner's top, one edge for all
                .padding(top = if (Os) 26.dp else 24.dp, end = if (Os) 55.dp else 32.dp)
                .graphicsLayer {
                    alpha = enter.coerceIn(0f, 1f)
                    val s = 0.9f + 0.1f * enter
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(1f, 0f)
                }
        ) {
            AnimatedContent(
                targetState = model.page,
                // The sheet of glass under it all follows each page's size on the same spring
                // Over another app nothing can be blurred, so the frost lies on a smoked layer that
                // keeps the film's own writing from showing through the rows. Neon Tokyo OS: the glass
                // a shade deeper, so a lit tile's colour behind it (the red of Neon Tokyo's) stays a hint
                modifier = Modifier
                    .then(if (glassy) Modifier else Modifier.drawBehind { drawOutline(Sheet.createOutline(size, layoutDirection, this), Smoke) })
                    .btPanel(Sheet, sheet = true, tone = if (Os) 0.66f else 0.8f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                transitionSpec = {
                    val deeper = targetState != CcPage.Main
                    // A quiet cross-fade, the new page settling in from a touch smaller or larger
                    (fadeIn(tween(180, delayMillis = 60)) + scaleIn(tween(240, delayMillis = 40, easing = LinearOutSlowInEasing), initialScale = if (deeper) 0.96f else 1.03f)) togetherWith
                        fadeOut(tween(110)) using
                        // Unclipped: a button in focus grows past the panel's edge
                        SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 1f, stiffness = 520f) }
                },
                label = "CcPage"
            ) { page ->
                when (page) {
                    CcPage.Main -> MainPage(model)
                    // Neon Tokyo OS: Now Playing's own page, the cover large and its buttons
                    CcPage.Playing -> NowPage(model, LIST_W) { lit -> ccPane(RoundedCornerShape(50), lit) }
                    else -> ListPage(model, page)
                }
            }
        }
        if (model.poweringOff) PowerOff()
    }
    }
}

@Composable
private fun MainPage(model: CcModel) {
    Column(Modifier.width(PANEL_W.dp)) {
        Header(model, Modifier)
        Spacer(Modifier.height(10.dp))
        // Neon Tokyo OS: the name under a round button in focus needs room, and under the lowest row of
        // them it is always kept: given only while one had the focus, the whole panel grew under the
        // hand each time one came to that row (h18)
        val roundRow = if (Os) CcLayout.CELLS.filter { round(it.item) && it.w == 1f }.maxOfOrNull { it.y } else null
        val room = if (roundRow != null) 18f else 0f
        val under = roundRow != null && CcLayout.CELLS.any { it.y > roundRow }
        // (as tall as the lowest button's foot)
        val tall = CcLayout.CELLS.filter { it.y >= 0f }.maxOf { it.y * (UNIT_H + GAP) + it.h * UNIT_H + (it.h - 1f) * GAP } + if (under) room else 0f
        Box(Modifier.fillMaxWidth().height(tall.dp)) {
            CcLayout.CELLS.filter { it.y >= 0f }.forEach { cell -> androidx.compose.runtime.key(cell.item) {
                // Neon Tokyo OS: a row of round buttons spans the panel, the first and last flush with
                // the tiles' edges above them (critic round 17: they sat inset from the tiles)
                val flush = Os && round(cell.item) && cell.w == 1f
                // (the cell keeps its width, centred on the button, so the name under it has its room)
                val x = if (flush) cell.x * (PANEL_W - UNIT_H) / 3f + (UNIT_H - UNIT_W) / 2f else cell.x * (UNIT_W + GAP)
                val stepped = roundRow != null && cell.y > roundRow
                // (a round button being moved: it and the one it changes places with go there, the rest stand)
                val goes = if (Os && round(cell.item) && model.edit != null && !com.lumera.app.os.OsAccess.still) spring<Float>(dampingRatio = 0.82f, stiffness = 480f) else androidx.compose.animation.core.snap()
                val atX by animateFloatAsState(x, goes, label = "CcX")
                val atY by animateFloatAsState(cell.y * (UNIT_H + GAP), goes, label = "CcY")
                val w = cell.w * UNIT_W + (cell.w - 1f) * GAP
                val h = cell.h * UNIT_H + (cell.h - 1f) * GAP
                Box(
                    Modifier
                        .offset { androidx.compose.ui.unit.IntOffset(atX.dp.roundToPx(), (atY + if (stepped) room else 0f).dp.roundToPx()) }
                        .size(w.dp, h.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(model, cell.item)
                }
            } }
        }
        // Room for the name under a round button in focus at the panel's foot
        if (Os) Spacer(Modifier.height(if (under) 4.dp else (4f + room * 14f / 18f).dp))
        else Spacer(Modifier.height(18.dp))
    }
}

/** The time on the left; the sound in use, the network and the profile on the right. */
@Composable
private fun Header(model: CcModel, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(
            model.clock,
            style = TextStyle(fontFamily = if (Os) Body else Numbers, fontSize = if (Os) 15.sp else 16.sp, color = Color.White, shadow = shade(0f))
        )
        // Neon Tokyo OS: the day beside the time, which Home's own big clock doesn't repeat
        if (Os) {
            val day = remember(model.clock) {
                // in capitals, as every date in the OS is written (Home's "FRIDAY 18 DECEMBER"), short
                // here so the panel's header keeps room for its icons
                java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.ENGLISH)).uppercase(java.util.Locale.ENGLISH)
            }
            Spacer(Modifier.width(10.dp))
            BasicText(day, style = TextStyle(fontFamily = Body, fontSize = 12.5.sp, letterSpacing = 1.2.sp, color = Color.White.copy(alpha = 0.62f), shadow = shade(0f)))
        }
        Spacer(Modifier.weight(1f))
        model.connected?.let { d ->
            NeonGlyph(if (d.kind == com.lumera.app.launcher.BtKind.Earbuds) Glyph.Earbuds else Glyph.Headphones, Color.White, Modifier.size(15.dp), plain = true)
            Spacer(Modifier.width(9.dp))
        }
        NeonGlyph(
            when (model.net.kind) {
                NetInfo.Kind.Wifi -> Glyph.Wifi
                NetInfo.Kind.Ethernet -> Glyph.Ethernet
                NetInfo.Kind.Other -> Glyph.Globe
                NetInfo.Kind.Offline -> Glyph.Offline
            },
            Color.White.copy(alpha = if (model.net.internet) 1f else 0.5f), Modifier.size(15.dp), plain = true
        )
        Spacer(Modifier.width(10.dp))
        ProfileChip(model)
    }
}

@Composable
private fun ProfileChip(model: CcModel) {
    val focused = model.page == CcPage.Main && model.focus == CcItem.Profile
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "CcProfileLit")
    val scale by animateFloatAsState(if (focused) 1.14f else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "CcProfileScale")
    val profile = model.profile ?: return
    // Just the face in a ring of glass, as Apple TV shows the user
    Box(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .ccPane(CircleShape) { lit }
            .padding(2.dp)
    ) {
        ProfileFace(profile, Modifier.size(24.dp), letterSize = 11.sp)
    }
}

/** One button of the front page, drawn for what it is. */
@Composable
private fun Button(model: CcModel, item: CcItem) {
    val focused = model.page == CcPage.Main && model.focus == item
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "CcLit")
    val pressedAt = model.pressed?.takeIf { it.first == item }?.second
    // Neon Tokyo OS: wide tiles grow less, so a focused tile keeps its gutter to the next one
    val base = if (item == CcItem.Power && !Os) 1.07f else if (round(item)) 1.13f else if (Os) 1.04f else 1.07f
    // Grows to the focus and settles there, no wobble
    val scale by animateFloatAsState(if (focused) base else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "CcScale")
    // A short dip as OK goes down on it
    val dip = remember { Animatable(1f) }
    LaunchedEffect(pressedAt) {
        if (pressedAt == null) return@LaunchedEffect
        dip.snapTo(0.95f)
        dip.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium))
    }
    // Neon Tokyo OS: OK down on a round button presses it in at once; what it does comes as OK is let
    // go, since OK held picks it up instead. While one is in the hand the others step back
    val inHand = Os && model.edit == item
    val held by animateFloatAsState(if (Os && model.held == item) 0.9f else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium), label = "CcHeld")
    val back by animateFloatAsState(if (Os && model.edit != null && !inHand && item != CcItem.Notices) (if (round(item)) 0.62f else 0.34f) else 1f, tween(200), label = "CcBack")
    val shape: Shape = when {
        item == (if (Os) CcItem.Audio else CcItem.Power) -> RoundedCornerShape(24.dp)
        round(item) -> CircleShape
        else -> RoundedCornerShape(50)
    }
    val mod = Modifier
        .graphicsLayer {
            val s = scale * dip.value * held
            scaleX = s
            scaleY = s
            alpha = back
        }
    when {
        Os && item == CcItem.Notices && (model.edit != null || model.tip) -> RoundHints(model, mod.fillMaxSize().ccPane(shape) { 0f })
        item == CcItem.NowPlaying -> NowTile(model, focused) { l -> ccPane(RoundedCornerShape(22.dp), l) }
        // Neon Tokyo OS: the large tile is where the sound comes out, changed every evening (round 61:
        // Power off stood four times as large as anything used daily)
        Os && item == CcItem.Audio -> SoundTile(model, lit, mod.fillMaxSize().ccPane(shape) { lit })
        item == CcItem.Power && !Os -> Box(
            mod.fillMaxSize().ccPane(shape) { lit },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NeonGlyph(Glyph.Power, { lerp(Color.White, Ink, lit) }, Modifier.size(34.dp), plain = true)
                Spacer(Modifier.height(6.dp))
                BasicText(com.lumera.app.os.osEn("Power Off", "Power off"), style = TextStyle(fontFamily = Body, fontSize = if (Os) 11.5.sp else 10.sp, color = lerp(Color.White, Ink.copy(alpha = 0.8f), lit), shadow = shade(lit)))
            }
        }
        round(item) -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(mod.size(UNIT_H.dp).ccPane(shape) { lit }, contentAlignment = Alignment.Center) {
                // (the lamps' own button is warm while any of them is lit)
                val warm = Os && item == CcItem.Lamps && CcRounds.lampsOn == true
                NeonGlyph(glyphOf(item), { lerp(if (warm) Color(0xFFFFC66E) else Color.White, if (warm) Color(0xFFB36A00) else Ink, lit) }, Modifier.size(19.dp), plain = true)
            }
            if (inHand) InHand(back = CcRoundRules.move(CcRounds.items, item, -1) != null, on = CcRoundRules.move(CcRounds.items, item, 1) != null)
            // The name of a round button shows under it while it has the focus
            BasicText(
                labelOf(item),
                maxLines = 1,
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = 19.dp).graphicsLayer { alpha = lit },
                style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Color.White, shadow = Shadow(Color.Black, Offset(0f, 1f), 6f))
            )
        }
        else -> Row(
            mod.fillMaxSize().ccPane(shape) { lit }.padding(start = 6.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (Neon Tokyo OS: the blue disc means a thing is on, so notices new are a white count
            // on the bell's grey glass instead: h10 read the blue bell as "on")
            val unread = if (Os && item == CcItem.Notices) com.lumera.app.os.OsNotices.unread else 0
            val on = activeOf(model, item) && !(Os && item == CcItem.Notices)
            val tint = accentOf(item)
            // The mark sits in a disc that fills with its colour while the thing is on
            Box(
                Modifier.size(30.dp).then(
                    // On: the sound corner's drop of blue glass (violet for Do Not Disturb, sun for the timer)
                    if (on && Os) Modifier.drawBehind { drawCircle(osOnBlue()) }
                    else if (on) Modifier.blueDisc(tint = tint)
                    else Modifier.drawBehind { drawCircle(Color.White.copy(alpha = 0.12f + 0.06f * lit)) }
                ),
                contentAlignment = Alignment.Center
            ) {
                val markInk = { if (on) (if (Os) OnSystemBlue else Ink) else lerp(Color.White, Ink, lit) }
                val extraIcon = if (item == CcItem.Extra) CcExtra.icon else null
                if (extraIcon != null) Box(Modifier.size(17.dp), contentAlignment = Alignment.Center) { extraIcon(markInk()) }
                else NeonGlyph(if (item == CcItem.Audio) soundGlyph(model) else glyphOf(item), markInk, Modifier.size(17.dp), plain = true)
                if (unread > 0) Box(
                    // (on the disc's own corner, a ring of the panel's night cut round it, clear of
                    // the name beside it: h11 found it touching "Notifications")
                    Modifier.align(Alignment.TopEnd).offset(x = 1.dp, y = (-2).dp).size(14.dp)
                        .drawBehind {
                            drawCircle(lerp(Color(0xFF22355A), Color(0xFFF1F2F5), lit), radius = size.minDimension / 2f + 1.8.dp.toPx())
                            drawCircle(lerp(Color.White, Ink, lit))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    BasicText(if (unread > 9) "9+" else "$unread", style = TextStyle(fontFamily = Body, fontSize = 8.5.sp, fontWeight = FontWeight.SemiBold, color = lerp(Ink, Color.White, lit)))
                }
            }
            Spacer(Modifier.width(if (Os && item == CcItem.Notices) 8.dp else 6.dp))
            // As on Apple TV, a button that is off says only its name, over two lines if it needs them
            // (Neon Tokyo OS: "Off" said too, so every button has its name and its state on two
            // lines at one height: round 41 found Do not disturb and Sleep timer on one line beside
            // Wi-Fi's and Sound output's two)
            val detail = detailOf(model, item)?.takeIf { it != "Off" || com.lumera.app.os.NeonOs.active }
            Column(Modifier.weight(1f)) {
                BasicText(
                    labelOf(item), maxLines = if (detail == null) 2 else 1, overflow = TextOverflow.Ellipsis,
                    // (OS: a size up, round 51 read the state under the name at about 12 px)
                    style = TextStyle(fontFamily = Body, fontSize = if (Os) 11.5.sp else 10.5.sp, lineHeight = if (Os) 13.sp else 12.sp, color = lerp(Color.White, Ink, lit), shadow = shade(lit))
                )
                detail?.let {
                    BasicText(
                        it, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Body, fontSize = if (Os) 10.5.sp else 9.sp, color = lerp(if (Os) Color.White.copy(alpha = 0.75f) else Soft, Ink.copy(alpha = 0.65f), lit), shadow = shade(lit))
                    )
                }
            }
            if (item == CcItem.Extra) CcExtra.trailing?.let { it(lerp(Color.White, Ink, lit)) }
            if (Os && item == CcItem.Notices) {
                com.lumera.app.os.OsNotices.list.firstOrNull()?.let { n ->
                    BasicText(
                        com.lumera.app.os.OsNotices.ago(n.at), maxLines = 1,
                        style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = lerp(Color.White.copy(alpha = 0.75f), Ink.copy(alpha = 0.65f), lit), shadow = shade(lit))
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Chevron(lerp(Color.White, Ink, lit))
                Spacer(Modifier.width(6.dp))
            }
        }
    }
}

/** A round button in the hand: a white line round it, and the ways it can go. */
@Composable
private fun InHand(back: Boolean, on: Boolean) {
    val come = remember { Animatable(0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)) }
    Box(Modifier.size(UNIT_H.dp).drawBehind {
        val k = come.value
        val r = size.minDimension / 2f * 1.13f
        drawCircle(Color.White, r + 2.2.dp.toPx() * k, style = Stroke(1.6.dp.toPx()), alpha = k.coerceIn(0f, 1f))
        fun way(dx: Float, dy: Float) {
            // (clear of the panel's own edge at the last button, h17)
            val at = Offset(center.x + dx * (r + 7.4.dp.toPx() * k), center.y + dy * (r + (if (dy > 0f) 6.4f else 12.2f).dp.toPx() * k) - (if (dy > 0f) 2f * (r + 6.4.dp.toPx() * k) + 2.dp.toPx() else 0f))
            val a = 2.6.dp.toPx()
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(at.x + dx * a, at.y + dy * a)
                lineTo(at.x - dx * a * 0.5f + dy * a * 1.2f, at.y - dy * a * 0.5f + dx * a * 1.2f)
                lineTo(at.x - dx * a * 0.5f - dy * a * 1.2f, at.y - dy * a * 0.5f - dx * a * 1.2f)
                close()
            }
            drawPath(p, Color.White, alpha = k.coerceIn(0f, 1f))
        }
        // (no way that leads nowhere)
        if (back) way(-1f, 0f)
        if (on) way(1f, 0f)
        // (that it can be changed too the hints under it say: over the button the marks lay on its neighbour, h20)
    })
}

/** At the foot of the panel, in the notices' place: what the keys do with a round button in the hand, or that it can be held. */
@Composable
private fun RoundHints(model: CcModel, modifier: Modifier) {
    val edit = model.edit
    val says = when {
        edit == null -> listOf("Hold OK" to "to move or change it")
        CcRoundRules.stays(edit) -> listOf("\u25C0 \u25B6" to "Move", "OK" to "Done", "Back" to "Undo")
        else -> listOf("\u25C0 \u25B6" to "Move", "\u25B2 \u25BC" to "Change", "OK" to "Done", "Back" to "Undo")
    }
    Row(modifier, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(if (says.size > 3) 9.dp else 11.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        says.forEach { (key, what) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.height(16.dp).drawBehind { drawRoundRect(Color.White.copy(alpha = 0.2f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())) }.padding(horizontal = if (says.size > 3) 4.dp else 5.dp), contentAlignment = Alignment.Center) {
                    BasicText(key, maxLines = 1, style = TextStyle(fontFamily = Body, fontSize = if (says.size > 3) 9.sp else 9.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White))
                }
                Spacer(Modifier.width(if (says.size > 3) 4.dp else 5.dp))
                BasicText(what, maxLines = 1, style = TextStyle(fontFamily = Body, fontSize = if (says.size > 3) 10.5.sp else 11.sp, color = Color.White.copy(alpha = 0.9f), shadow = shade(0f)))
            }
        }
    }
}

/** Neon Tokyo OS: the front page's large tile: what the sound comes out of, its name and its battery. */
@Composable
private fun SoundTile(model: CcModel, lit: Float, modifier: Modifier) {
    Column(modifier.padding(start = 12.dp, end = 10.dp, top = 11.dp, bottom = 11.dp)) {
        val device = model.connected
        val asked = model.soundAsked
        // (blue: headphones have the sound, as every other tile's disc says a thing is on)
        val on by animateFloatAsState(if (asked == null && device != null || model.soundAsk?.let { !it.failed && it.key.startsWith("bt:") } == true) 1f else 0f, tween(160), label = "CcSoundOn")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).drawBehind { drawCircle(lerp(Color.White.copy(alpha = 0.14f), Ink.copy(alpha = 0.08f), lit)); if (on > 0f) drawCircle(osOnBlue(), alpha = on) },
                contentAlignment = Alignment.Center
            ) { NeonGlyph(soundGlyph(model), { lerp(lerp(Color.White, Ink, lit), OnSystemBlue, on) }, Modifier.size(20.dp), plain = true) }
            Spacer(Modifier.weight(1f))
            val level = device?.let { model.batteries[it.address] }?.takeIf { asked == null }
            if (level != null) {
                val small = lerp(Color.White.copy(alpha = 0.75f), Ink.copy(alpha = 0.65f), lit)
                BasicText("$level%", style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, color = small, shadow = shade(lit)))
                Spacer(Modifier.width(4.dp))
                Battery(level, small)
            }
        }
        Spacer(Modifier.weight(1f))
        BasicText(
            labelOf(CcItem.Audio), maxLines = 1,
            style = TextStyle(fontFamily = Body, fontSize = 10.5.sp, lineHeight = 13.sp, color = lerp(Color.White.copy(alpha = 0.75f), Ink.copy(alpha = 0.65f), lit), shadow = shade(lit))
        )
        BasicText(
            detailOf(model, CcItem.Audio).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontFamily = Body, fontSize = 13.sp, lineHeight = 16.sp, color = lerp(Color.White, Ink, lit), shadow = shade(lit))
        )
    }
}

internal fun round(item: CcItem) = item == CcItem.Screensaver || item == CcItem.Diagnostics || item == CcItem.Gaming || item == CcItem.Settings ||
    item in CcRoundRules.ALL

private fun glyphOf(item: CcItem): Glyph = when (item) {
    CcItem.Profile -> Glyph.Star
    CcItem.Power -> Glyph.Power
    CcItem.Wifi -> Glyph.Wifi
    CcItem.Quiet -> Glyph.Moon
    CcItem.Audio -> Glyph.Earbuds
    CcItem.Sleep -> Glyph.Timer
    // Neon Tokyo OS: a framed picture, since Do Not Disturb already wears the moon
    CcItem.Screensaver -> if (com.lumera.app.os.NeonOs.active) Glyph.Picture else Glyph.Dream
    CcItem.Diagnostics -> if (com.lumera.app.os.NeonOs.box) Glyph.TvScreen else Glyph.Pulse
    CcItem.Gaming -> Glyph.Gamepad
    CcItem.Settings -> Glyph.Gear
    CcItem.AirPlay -> if (com.lumera.app.os.NeonOs.active) Glyph.Phone else Glyph.AirPlay
    CcItem.Inputs -> Glyph.Hdmi
    CcItem.Bluetooth -> Glyph.Bluetooth
    CcItem.Motion -> Glyph.Sparkle
    CcItem.Notices -> Glyph.Bell
    CcItem.NowPlaying -> Glyph.Play
    CcItem.Extra -> Glyph.Note
    CcItem.Themes -> Glyph.Palette
    CcItem.Photos -> Glyph.Layers
    CcItem.Equalizer -> Glyph.Equaliser
    CcItem.Lamps -> Glyph.Bulb
}

/** The Sound button's mark: what plays the sound now (the device, the soundbar or the TV). */
internal fun soundGlyph(model: CcModel): Glyph = model.soundAsk?.takeIf { !it.failed }?.let { ask ->
    when (ask.key) {
        "tv" -> Glyph.TvScreen
        "hdmi" -> Glyph.Soundbar
        else -> model.devices.firstOrNull { "bt:${it.address}" == ask.key }?.kind?.glyph
    }
} ?: model.connected?.kind?.glyph
    ?: if (model.wired?.inUse == WiredOutput.Hdmi) Glyph.Soundbar else Glyph.TvScreen

private fun labelOf(item: CcItem): String = when (item) {
    CcItem.Profile -> "Profile"
    CcItem.Power -> com.lumera.app.os.osEn("Power Off", "Power off")
    CcItem.Wifi -> "Wi-Fi"
    CcItem.Quiet -> com.lumera.app.os.osEn("Do Not Disturb", "Do not disturb")
    CcItem.Audio -> com.lumera.app.os.osEn("Sound", "Sound output")
    CcItem.Sleep -> com.lumera.app.os.osEn("Sleep Timer", "Sleep timer")
    CcItem.Screensaver -> "Screensaver"
    CcItem.Diagnostics -> "Picture"
    CcItem.Gaming -> com.lumera.app.os.osEn("Gaming HUD", "Gaming HUD")
    CcItem.Settings -> "Settings"
    CcItem.AirPlay -> if (com.lumera.app.os.NeonOs.active) "Phone" else "AirPlay"
    CcItem.Inputs -> "Inputs"
    CcItem.Bluetooth -> "Bluetooth"
    CcItem.Motion -> "Motion"
    CcItem.Notices -> "Notifications"
    CcItem.NowPlaying -> "Now playing"
    CcItem.Extra -> CcExtra.title
    CcItem.Themes -> "Themes"
    CcItem.Photos -> "Photos"
    CcItem.Equalizer -> "Equalizer"
    CcItem.Lamps -> when (CcRounds.lampsOn) { true -> "Lights on"; false -> "Lights off"; null -> "Lights" }
}

private fun accentOf(item: CcItem): Color = when (item) {
    CcItem.Quiet -> Calm
    CcItem.Sleep -> NeonPalette.Sun
    else -> NeonPalette.Cyan
}

private fun activeOf(model: CcModel, item: CcItem): Boolean = when (item) {
    CcItem.Wifi -> model.net.kind != NetInfo.Kind.Offline && model.net.internet
    CcItem.Quiet -> model.quiet
    CcItem.Audio -> model.connected != null
    CcItem.Sleep -> model.sleepLeft > 0
    CcItem.Notices -> com.lumera.app.os.OsNotices.unread > 0
    CcItem.Extra -> CcExtra.live
    else -> false
}

private fun detailOf(model: CcModel, item: CcItem): String? = when (item) {
    CcItem.Wifi -> when (model.net.kind) {
        NetInfo.Kind.Ethernet -> "Ethernet"
        NetInfo.Kind.Wifi -> model.net.ssid ?: if (model.net.internet) "Connected" else "No internet"
        NetInfo.Kind.Other -> if (model.net.internet) "Connected" else "No internet"
        NetInfo.Kind.Offline -> "Not connected"
    }
    CcItem.Quiet -> if (model.quiet) "On" else "Off"
    CcItem.Audio -> model.soundAsked ?: model.connected?.name
        ?: if (model.wired?.inUse == WiredOutput.Hdmi) model.wired?.hdmiName ?: "Sound system" else if (Os) "TV speakers" else "TV Speakers"
    CcItem.Sleep -> if (model.sleepLeft > 0) SleepRules.left(model.sleepLeft) else "Off"
    // The newest, and how many came since the list was last opened; the time only when
    // nothing is new, so the line fits the button (it was cut at "2 min a...")
    CcItem.Notices -> com.lumera.app.os.OsNotices.list.firstOrNull()?.let { n ->
        val new = com.lumera.app.os.OsNotices.unread
        // (Neon Tokyo OS: "AirPods Pro and 2 more": "3 new · AirPods Pro" read as three from the
        // headphones, critic h4)
        // (h5: "AirPods Pro and 2 more" read as a list of devices: the count alone)
        // (h11: "Notifications / 3 new notifications" said it twice)
        // (h12: the count is on the bell already: the line says the newest, its time at the far end)
        if (Os) n.title
        else if (new > 0) "$new new \u00b7 " + n.title else n.title + " \u00b7 " + com.lumera.app.os.OsNotices.ago(n.at)
    } ?: "Nothing new"
    CcItem.Extra -> CcExtra.status
    else -> null
}

/** A list the front page opened: the sound's devices, the networks, the profiles, the timer. */
@Composable
private fun ListPage(model: CcModel, page: CcPage) {
    // (a page on its way out keeps the rows it had: it took the next page's, and so faded out
    // blank or as another list, h14)
    val here = model.page == page
    val kept = remember { arrayOfNulls<Any>(2) }
    if (here) { kept[0] = model.rows; kept[1] = model.row }
    @Suppress("UNCHECKED_CAST") val rows = kept[0] as? List<CcRow> ?: emptyList()
    val at = kept[1] as? Int ?: 0
    val list = rememberLazyListState()
    LaunchedEffect(model.row, page) {
        if (!here) return@LaunchedEffect
        var target = (model.row - 2).coerceAtLeast(0)
        // Neon Tokyo OS: a group's header stays with its rows: when one is at most two rows above
        // the top row, the list starts there (round 35 saw the soundbar with its header and
        // TV Speakers scrolled away)
        if (Os) for (k in target downTo (target - 2).coerceAtLeast(0)) {
            if (rows.getOrNull(k)?.header == true) { target = k; break }
        }
        list.animateScrollToItem(target)
    }
    Column(Modifier.width(LIST_W.dp)) {
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            if (Os) {
                // A real back chevron, centred on the title's capitals
                Canvas(Modifier.size(13.dp)) {
                    val k = size.minDimension / 100f
                    val p = androidx.compose.ui.graphics.Path().apply { moveTo(64f * k, 14f * k); lineTo(28f * k, 50f * k); lineTo(64f * k, 86f * k) }
                    drawPath(p, Color.White, style = Stroke(width = 13f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                }
                Spacer(Modifier.width(9.dp))
            } else {
                BasicText("‹", style = TextStyle(fontFamily = Body, fontSize = 18.sp, color = Color.White, shadow = shade(0f)))
                Spacer(Modifier.width(8.dp))
            }
            BasicText(
                when (page) {
                    CcPage.Audio -> com.lumera.app.os.osEn("Sound", "Sound output")
                    CcPage.Wifi -> "Wi-Fi"
                    CcPage.Profiles -> if (Os) "Who\u2019s watching?" else "Who's watching?"
                    CcPage.Sleep -> com.lumera.app.os.osEn("Sleep Timer", "Sleep timer")
                    CcPage.Eq -> com.lumera.app.os.osEn("Equalizer", "Equaliser")
                    CcPage.Picture -> "Picture"
                    CcPage.Modes -> "Resolution"
                    CcPage.Notices -> "Notifications"
                    CcPage.Queue -> "Up next"
                    CcPage.Main, CcPage.Playing -> ""
                },
                style = TextStyle(fontFamily = Body, fontSize = 14.sp, color = Color.White, shadow = shade(0f))
            )
            Spacer(Modifier.weight(1f))
            if (!Os) BasicText(model.clock, style = TextStyle(fontFamily = if (Os) Body else Numbers, fontSize = if (Os) 15.sp else 16.sp, color = Color.White, shadow = shade(0f)))
        }
        Spacer(Modifier.height(8.dp))
        if (page == CcPage.Eq) {
            val focusedId = rows.getOrNull(model.row)?.key?.takeIf { it.startsWith("eq:") }?.removePrefix("eq:")
            EqCurve(EqRules.preset(focusedId ?: model.eqPreset), model.eqOutput, live = focusedId == null || focusedId == model.eqPreset)
            Spacer(Modifier.height(8.dp))
        }
        // (Neon Tokyo OS: as tall as this list has stood while it holds these rows: a notice opening to
        // all its words and closing again drew the panel's foot up and down with every step, h11)
        val dense = androidx.compose.ui.platform.LocalDensity.current
        // (notices whatever is left of them: cleared all, the panel fell to half its height, h12)
        var tallest by remember(page, if (page == CcPage.Notices) 0 else rows.size) { mutableIntStateOf(0) }
        // (and once the clearing is over it closes to what is left, softly: h15 saw 360 px of empty
        // glass under the word that all were cleared)
        val had = remember(page) { intArrayOf(rows.size) }
        LaunchedEffect(page, rows.size) {
            val fewer = rows.size < had[0]
            had[0] = rows.size
            if (Os && page == CcPage.Notices && fewer) { delay(700); tallest = 0 }
        }
        val stands by androidx.compose.animation.core.animateIntAsState(tallest, tween(if (tallest == 0) 240 else 0), label = "CcListTall")
        // Neon Tokyo OS: Up next is a night line of the metro, its train where the song is
        val night = if (Os && page == CcPage.Queue) model.track?.let { rememberNightLine(model, it) } else null
        LazyColumn(
            state = list,
            // Neon Tokyo OS: room for a whole page of settings (Picture's last row ended on the
            // fade), the panel's foot still well clear of the screen's
            // (Neon Tokyo OS: 6 dp wider than the page on each side, so the rows at rest span the
            // front page's tiles and the one in focus grows past them as a tile does, not clipped
            // by the fade's layer: h5 measured rows 831-1183 against tiles 825-1187)
            modifier = (if (Os) Modifier.requiredWidth((LIST_W + 12).dp) else Modifier.fillMaxWidth()).heightIn(min = if (Os) with(dense) { stands.toDp() } else 0.dp, max = if (Os) 400.dp else 320.dp)
                .then(if (Os) Modifier.onSizeChanged { if (it.height > tallest) tallest = it.height } else Modifier)
                // Rows that go on below the panel's foot fade out there instead of being cut
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // (Neon Tokyo OS: gone soft at the top too, once rows have gone up there: a line
                    // cut them off under the page's name, h13)
                    if (Os && list.canScrollBackward) {
                        // (and nothing at all in its first half: the foot of a row gone by lay there as a sliver, round 71)
                        val fade = 32.dp.toPx()
                        drawRect(
                            Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fade), size = Size(size.width, fade),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
                    if (list.canScrollForward) {
                        val fade = (if (Os) 26 else 28).dp.toPx()
                        drawRect(
                            Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - fade, endY = size.height),
                            topLeft = Offset(0f, size.height - fade), size = Size(size.width, fade),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
                }
                .nightLine(list, night),
            contentPadding = PaddingValues(start = if (night != null) NIGHT_STRIP.dp else 0.dp, top = if (Os && rows.firstOrNull()?.header == false) 5.dp else 0.dp, bottom = if (Os) 16.dp else 6.dp),
            // (a first row lifts in focus: room for its rim inside the fade's layer, h19)
            // (Neon Tokyo OS: the front page's gap between rows: h5 measured 8 px here, 13 there)
            verticalArrangement = Arrangement.spacedBy(if (Os) 9.dp else 6.dp),
            userScrollEnabled = false
        ) {
            itemsIndexed(rows, key = { _, r -> r.key }) { i, row ->
                if (row.header) HeaderRow(row) else ListRow(model, row, focused = i == at)
            }
        }
    }
}

@Composable
private fun HeaderRow(row: CcRow) {
    BasicText(
        osTv(row.title),
        modifier = Modifier.padding(start = if (Os) 28.dp else 12.dp, top = if (Os) 10.dp else 6.dp, bottom = if (Os) 2.dp else 1.dp),
        style = TextStyle(
            fontFamily = Body, fontSize = if (row.kind == CcRow.Kind.Note) 10.sp else if (Os) 10.sp else 9.sp,
            fontWeight = if (Os && row.kind != CcRow.Kind.Note) FontWeight.SemiBold else null,
            letterSpacing = if (row.kind == CcRow.Kind.Note) 0.sp else if (Os) 0.7.sp else 1.4.sp,
            color = Color.White.copy(alpha = if (Os) 0.75f else 0.7f), shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 1f), 6f)
        )
    )
}

@Composable
private fun ListRow(model: CcModel, row: CcRow, focused: Boolean) {
    // (Neon Tokyo OS: with the focus on one of a notice's buttons, the button is lit, not the row)
    val chips = Os && focused && row.chips.isNotEmpty()
    val onChip = chips && model.chip >= 0
    // (Undo's row stays glass in focus and its button lights, as a notice's buttons do: h6 saw a
    // white row round a grey pill, the button that OK presses the one thing not lit)
    val undoRow = Os && (row.key == "notice-undo" || row.key == "notice-undo-all") && row.value != null
    // (nothing to show: words on the glass, no plate and no lift in focus, as a phone's empty
    // notification centre says it; h7 read the lit row as a button to press)
    val empty = Os && row.key == "notices-none"
    val lit by animateFloatAsState(if (focused && !onChip && !undoRow && !empty) 1f else 0f, tween(120), label = "CcRowLit")
    // Neon Tokyo OS: an app's notice: its name and time on a small line over the title, its words
    // under it, all of them while it has the focus (the row grows to hold them: critic h3)
    val appRow = Os && row.eyebrow != null
    val scale by animateFloatAsState(if (focused && !empty) (if (Os) 1.03f else 1.05f) else 1f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "CcRowScale")
    val shape = if (appRow) RoundedCornerShape(24.dp) else RoundedCornerShape(50)
    val ink = lerp(Color.White, Ink, lit)
    // A picked row gives a short press, so a preset that changes only the sound still answers
    val pulse = remember { Animatable(0f) }
    val pressed = model.rowPressed
    LaunchedEffect(pressed) {
        if (pressed?.first == row.key) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(320))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (Os) 6.dp else 4.dp)
            // (the scale first: the growing row's clip inside it, so the clip grows with the row
            // and never cuts its round corners off: critic h4 saw them clipped square)
            .graphicsLayer { val s = scale * (1f - 0.05f * pulse.value); scaleX = s; scaleY = s }
            .then(
                if (appRow) Modifier.animateContentSize(tween(200)).heightIn(min = 56.dp)
                else Modifier.height(if ((row.detail != null && !(Os && row.key in OsValueRows)) || row.battery != null) 48.dp else 42.dp)
            )
            .then(if (empty) Modifier else if (Os) Modifier.osPane(shape) { lit } else Modifier.ccPane(shape) { lit })
            // (Neon Tokyo OS: only the plate grows: the words keep their size and place, round 61 saw
            // them step to the left with the focus)
            .then(if (Os) Modifier.graphicsLayer { scaleX = 1f / scale; scaleY = 1f / scale } else Modifier)
            .padding(start = 8.dp, end = 10.dp, top = if (appRow) 8.dp else 0.dp, bottom = if (appRow) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // OS: a way into settings at the foot of a list of devices or networks carries a mark like
        // the rows over it, so its words start where theirs do
        // (and so does the Sound page's way into the equaliser, under the devices: round 21 saw
        // its words start left of theirs)
        val marked = Os && ((row.kind == CcRow.Kind.Settings && row.key in OsMarkedSettings) || row.key == "eq-open")
        val plain = Os && row.profile == null && row.kind in OsPlainKinds && !marked
        if (plain) {
            // A list of choices (a timer, a mode, a preset) is words only, as tvOS lists are
            Spacer(Modifier.width(6.dp))
        } else if (row.profile != null) {
            ProfileFace(row.profile, Modifier.size(28.dp), letterSize = 13.sp)
        } else if (Os && row.art != null) {
            // A song's own cover, a small rounded square, as a music app's queue shows it (h6)
            val art: android.graphics.Bitmap = row.art
            val cover = remember(art) { art.asImageBitmap() }
            androidx.compose.foundation.Image(cover, null, Modifier.size(30.dp).clip(RoundedCornerShape(7.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        } else if (Os && row.pkg != null) {
            // Another app's notice: that app's own icon, as a phone's notification centre shows it
            // (by its first lines, where it stays as the row grows to all its words: h6 saw it
            // centred on the whole grown row, away from the name it belongs to)
            AppIconDisc(row.pkg, if (appRow) Modifier.align(Alignment.Top).padding(top = 5.dp) else Modifier)
        } else {
            val glyph = row.glyph ?: when (row.kind) {
                CcRow.Kind.Tv -> Glyph.TvScreen
                CcRow.Kind.Hdmi -> Glyph.Soundbar
                CcRow.Kind.Headphones -> Glyph.Headphones
                CcRow.Kind.Earbuds -> Glyph.Earbuds
                CcRow.Kind.Speaker -> Glyph.Speaker
                CcRow.Kind.Wifi -> Glyph.Wifi
                CcRow.Kind.Timer -> Glyph.Timer
                CcRow.Kind.Eq -> Glyph.Sliders
                CcRow.Kind.Settings -> when (row.key) {
                    "bt-settings" -> Glyph.Bluetooth
                    "eth" -> Glyph.Ethernet
                    "allow-names" -> Glyph.Wifi
                    else -> Glyph.Gear
                }
                CcRow.Kind.Display -> Glyph.TvScreen
                CcRow.Kind.Film -> Glyph.Clapper
                CcRow.Kind.Pulse -> Glyph.Pulse
                CcRow.Kind.Theme -> Glyph.Layers
                else -> Glyph.Ring
            }
            if (row.kind == CcRow.Kind.Settings && !marked) {
                // A way into the TV's own settings: just its mark, no disc
                Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                    NeonGlyph(glyph, { ink }, Modifier.size(17.dp), plain = true)
                }
            } else if (Os) {
                // A grey drop of glass, the mark turning dark with the row in focus
                // (a box's own notice: by its first lines too, as an app's: h7 saw the AirPods
                // notice's mark centred on the whole grown row)
                Box(
                    (if (appRow) Modifier.align(Alignment.Top).padding(top = 5.dp) else Modifier).size(30.dp).drawBehind { drawCircle(lerp(Color.White.copy(alpha = 0.14f), Ink.copy(alpha = 0.08f), lit)) },
                    contentAlignment = Alignment.Center
                ) {
                    if (row.kind == CcRow.Kind.Wifi && row.bars != null) Bars(row.bars, ink)
                    else NeonGlyph(glyph, { ink }, Modifier.size(17.dp), plain = true)
                }
            } else {
                // As in the sound corner: the mark in a drop of blue glass, full while it is in use
                Box(
                    Modifier.size(30.dp).blueDisc { if (row.checked) 0f else 1f - lit },
                    contentAlignment = Alignment.Center
                ) {
                    if (row.kind == CcRow.Kind.Wifi && row.bars != null) Bars(row.bars, Ink)
                    else NeonGlyph(glyph, Ink, Modifier.size(19.dp), plain = true)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            val small = lerp(Soft, Ink.copy(alpha = 0.65f), lit)
            // (the time joined to the app's name, "Shell · 2 min ago", as the banner and iOS write
            // it: critic h4 found it floating in the middle of the line)
            if (appRow) Row(verticalAlignment = Alignment.CenterVertically) {
                val quiet = small.copy(alpha = small.alpha * 0.85f)
                BasicText(row.eyebrow.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false), style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = quiet))
                row.value?.let {
                    BasicText(" \u00b7 " + it, maxLines = 1, style = TextStyle(fontFamily = Body, fontSize = 11.sp, color = quiet))
                }
            }
            BasicText(if (appRow) row.title else osTv(row.title), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Body, fontSize = 13.sp, color = ink, shadow = shade(lit)))
            if (row.battery != null && Os) {
                // As the connect banner says it: what it is doing, then the battery ("Connected · 98%")
                BasicText(
                    listOfNotNull(row.detail?.let(::osTv), "${row.battery}%").joinToString(if (Os) " · " else "  ·  "),
                    maxLines = 1,
                    style = TextStyle(fontFamily = Body, fontSize = 11.5.sp, color = small)
                )
            } else if (row.battery != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(if (Os) "${row.battery}%" else "${row.battery} %", style = TextStyle(fontFamily = Body, fontSize = if (Os) 11.5.sp else 9.sp, color = small))
                    Spacer(Modifier.width(4.dp))
                    Battery(row.battery, small)
                    row.detail?.let { BasicText((if (Os) " · " else "  ·  ") + osTv(it), style = TextStyle(fontFamily = Body, fontSize = if (Os) 11.5.sp else 9.sp, color = small)) }
                }
            } else if (!(Os && row.key in OsValueRows)) {
                row.detail?.let {
                    val detailStyle = TextStyle(fontFamily = Body, fontSize = if (Os) 11.5.sp else 9.sp, lineHeight = if (Os) 14.5.sp else androidx.compose.ui.unit.TextUnit.Unspecified, color = small)
                    // (Neon Tokyo OS: an app's notice out of focus on one line cut at a word's end,
                    // never mid-word: h9 read "all ten epi…")
                    if (Os && appRow && !focused) WordCutLine(it, detailStyle)
                    else BasicText(if (appRow) it else osTv(it), maxLines = if (appRow && focused) 6 else 1, overflow = TextOverflow.Ellipsis, style = detailStyle)
                }
            }
            // (an app's notice: its buttons on a line of their own under its words, so the words
            // keep the row's whole width and do not wrap anew as it takes the focus: critic h4)
            if (chips && appRow) {
                Spacer(Modifier.height(7.dp))
                NoticeChips(row.chips, model.chip, lit, start = 0.dp)
            }
        }
        if (Os && row.key in OsValueRows && row.detail != null) {
            // tvOS writes a setting's value on the right, before the arrow (critic round 31: the
            // equaliser's "Off" sat under its name like a line about it)
            BasicText(
                osTv(row.detail),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp).widthIn(max = 150.dp),
                style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = lerp(Color.White.copy(alpha = 0.6f), Ink.copy(alpha = 0.6f), lit))
            )
            Spacer(Modifier.width(6.dp))
        }
        if (row.secure) {
            NeonGlyph(Glyph.Lock, { ink.copy(alpha = 0.7f) }, Modifier.size(12.dp), plain = true)
            Spacer(Modifier.width(8.dp))
        }
        if (undoRow && row.value != null) {
            // (Undo is a button, drawn as the notices' Clear is, not a word in the times' grey: h5)
            NoticeChips(listOf(row.value), if (focused) 0 else -1, lit)
            Spacer(Modifier.width(4.dp))
        } else if (chips) {
            // (an app's notice has them under its words, and no arrow while they show)
            if (!appRow) {
                // A notice in focus shows its buttons where its time and arrow were: Right into
                // them (no arrow beside them: it promised a way Right does not go, critic h2)
                NoticeChips(row.chips, model.chip, lit)
                Spacer(Modifier.width(4.dp))
            }
        } else if (Os && model.ride > 0 && row.key == model.track?.queue?.getOrNull(model.ride - 1)?.let { "queue:${it.id}" }) {
            // (the song just chosen is the one that plays, from the press on: h20)
            PlayingMark(true, ink.copy(alpha = 0.85f), Modifier.size(14.dp))
            Spacer(Modifier.width(2.dp))
        } else if (row.key == "queue-now" && Os && model.ride > 0) {
            Unit
        } else if (row.key == "queue-now" && Os) {
            // (what plays at the queue's head: the meter's bars, as the tile and the switcher show
            // it, not the word: h7)
            PlayingMark(row.value == "Playing", ink.copy(alpha = 0.85f), Modifier.size(14.dp))
            // (on the arrows' and the ticks' own line at the right: h13)
            Spacer(Modifier.width(2.dp))
        } else if (row.value != null && Os && !appRow) {
            // (a choice that steps on with each press: its value as the switches' word is; a
            // notice's time, fixed at the right so a long body never pushes it out: critic h1)
            BasicText(row.value, maxLines = 1, modifier = Modifier.padding(start = 18.dp), style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = lerp(Color.White.copy(alpha = 0.6f), Ink.copy(alpha = 0.6f), lit)))
            // (with no arrow it ends where the switches and the arrows do: h14)
            if (row.opens) { Spacer(Modifier.width(6.dp)); Chevron(ink) } else Spacer(Modifier.width(4.dp))
        } else if (row.toggle != null && Os) {
            // (the OS's one switch, as in Settings: round 61 found the word here, chips in the
            // Motion panel and a real switch in the bass panel)
            com.lumera.app.os.OsSwitch(row.toggle, { lit }, Modifier.padding(start = 18.dp))
            Spacer(Modifier.width(4.dp))
        } else if (row.toggle != null) Switch(row.toggle, lit)
        else if (row.key == "eq-open" || row.opens || (Os && row.kind == CcRow.Kind.Settings)) Chevron(ink)
        else if (Os && (row.detail == "Connecting\u2026" || row.detail == "Switching\u2026")) OnItsWay(ink)
        else if (row.kind != CcRow.Kind.Settings && row.kind != CcRow.Kind.Note) Tick(row.checked, ink, lit)
    }
}

/**
 * A notice's buttons at the end of its row: small capsules, faint glass while the row has the focus
 * (on its white plate: a dark outline), white with dark words for the one the focus is on.
 */
@Composable
private fun NoticeChips(chips: List<String>, at: Int, rowLit: Float, start: androidx.compose.ui.unit.Dp = 8.dp) {
    Row(Modifier.padding(start = start), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        chips.forEachIndexed { i, label ->
            val on by animateFloatAsState(if (i == at) 1f else 0f, tween(120), label = "CcChip")
            val grow by animateFloatAsState(if (i == at) 1.08f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "CcChipGrow")
            val shape = RoundedCornerShape(50)
            val main = i == 0 && label == NoticeRules.OPEN
            Box(
                Modifier
                    .graphicsLayer { scaleX = grow; scaleY = grow }
                    .clip(shape)
                    .drawBehind {
                        // (on the white row Open is the button OK presses: dark with white words; the
                        // others an outline: h11 read both as one pale grey)
                        val idle = lerp(Color.White.copy(alpha = 0.14f), Ink.copy(alpha = if (main) 0.88f else 0.08f), rowLit)
                        drawRect(lerp(idle, Color.White.copy(alpha = 0.96f), on))
                        val rim = 0.3f * rowLit * (1f - on)
                        if (!main && rim > 0.01f) drawRoundRect(Ink.copy(alpha = rim), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f), style = Stroke(2.dp.toPx()))
                    }
                    // (h6: the buttons' words read smaller than the notice's; 12 sp on a 24 dp capsule)
                    .padding(horizontal = 11.dp, vertical = 5.5.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    label, maxLines = 1,
                    style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = lerp(if (main) Color.White else lerp(Color.White, Ink, rowLit), Ink, on))
                )
            }
        }
    }
}

/** [pkg]'s own icon in the row's 30 dp disc, read off the main thread; a bell until it comes. */
@Composable
private fun AppIconDisc(pkg: String, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val icon by androidx.compose.runtime.produceState(com.lumera.app.overlay.OsBanners.knownIcon(pkg), pkg) {
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.lumera.app.overlay.OsBanners.appIcon(context, pkg) }
    }
    // (a circle, as the banner draws the same icon: critic h1)
    Box(modifier.size(30.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
        val i = icon
        if (i != null) androidx.compose.foundation.Image(i, null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else NeonGlyph(Glyph.Bell, Color.White.copy(alpha = 0.7f), Modifier.size(17.dp), plain = true)
    }
}

/**
 * The one material of Neon Tokyo OS's Control Center, its tiles, buttons and rows alike (h13 saw two,
 * outlined glass with a sheen across it on the front page and flat rows in the lists): a breath of
 * white with the light along its upper edge, a white plate in focus.
 */
private fun Modifier.osPane(shape: Shape, lit: () -> Float): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val rim = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.5f to Color.White.copy(alpha = 0.09f), 1f to Color.White.copy(alpha = 0.07f))
    val hair = Stroke(1.dp.toPx())
    onDrawBehind {
        val l = lit()
        if (l < 1f) {
            drawOutline(outline, Color.White.copy(alpha = 0.10f), alpha = 1f - l)
            drawOutline(outline, rim, alpha = 1f - l, style = hair)
        }
        if (l > 0f) drawOutline(outline, Color.White.copy(alpha = 0.95f), alpha = l)
    }
}

private val OsMarkedSettings = setOf("bt-settings", "wifi-settings", "allow-names", "eth")

/** Rows whose line is a setting's value, written on the right before the arrow in the OS. */
private val OsValueRows = setOf("eq-open", "themes", "pic-format")
private val OsPlainKinds = setOf(CcRow.Kind.Timer, CcRow.Kind.Eq, CcRow.Kind.Display, CcRow.Kind.Film, CcRow.Kind.Pulse, CcRow.Kind.Plain, CcRow.Kind.Settings)

/** A row that opens a page of its own ends in a small arrow, not a ring to tick. */
@Composable
private fun Chevron(ink: Color) {
    Canvas(Modifier.size(18.dp)) {
        val k = size.minDimension / 100f
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(40f * k, 26f * k); lineTo(64f * k, 50f * k); lineTo(40f * k, 74f * k) }
        drawPath(p, ink.copy(alpha = 0.8f), style = Stroke(width = 9f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}

/**
 * A switch at a row's end, as tvOS draws one: a capsule that fills with the accent when on, its
 * knob gliding across on a spring.
 */
@Composable
private fun Switch(on: Boolean, lit: Float) {
    val t by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.78f, stiffness = 520f), label = "CcSwitch")
    Canvas(Modifier.size(width = 34.dp, height = 20.dp)) {
        val r = CornerRadius(size.height / 2f)
        val off = lerp(Color.White.copy(alpha = 0.22f), Ink.copy(alpha = 0.16f), lit)
        val fill = lerp(off, Color(0xFF34C759), t)
        drawRoundRect(fill, cornerRadius = r)
        val pad = 2.dp.toPx()
        val d = size.height - 2 * pad
        val x = pad + (size.width - 2 * pad - d) * t
        drawCircle(Color.Black.copy(alpha = 0.18f), d / 2f, Offset(x + d / 2f, pad + d / 2f + 0.8.dp.toPx()))
        drawCircle(Color.White, d / 2f, Offset(x + d / 2f, pad + d / 2f))
    }
}

/** The round mark at a row's end: an empty ring, or a filled one with a tick for what is in use. */
/**
 * The output picked, at the press: its tick stands at once, as every other choice's does, and fills
 * as the sound gets there; what is on its way is said by the line under its name, and by the tick
 * breathing (round 64: a ring going round where the tick belongs said the press had not gone in).
 */
@Composable
private fun OnItsWay(ink: Color) {
    val breath by androidx.compose.animation.core.rememberInfiniteTransition(label = "CcOnItsWay").animateFloat(
        0.86f, 0.42f, androidx.compose.animation.core.infiniteRepeatable(tween(760), androidx.compose.animation.core.RepeatMode.Reverse), label = "CcOnItsWay"
    )
    Box(Modifier.graphicsLayer { alpha = breath }) { Tick(true, ink, 0f) }
}

@Composable
private fun Tick(checked: Boolean, ink: Color, lit: Float) {
    if (Os) {
        // Only the choice in use is marked: a plain tick, no rings on the others
        Canvas(Modifier.size(18.dp)) {
            if (!checked) return@Canvas
            val k = size.minDimension / 100f
            val p = androidx.compose.ui.graphics.Path().apply { moveTo(22f * k, 52f * k); lineTo(42f * k, 71f * k); lineTo(80f * k, 29f * k) }
            drawPath(p, ink, style = Stroke(width = 10f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        return
    }
    Canvas(Modifier.size(18.dp)) {
        val r = size.minDimension / 2f
        if (checked) {
            drawCircle(lerp(Color.White, Ink, lit), r)
            val k = size.minDimension / 100f
            val p = androidx.compose.ui.graphics.Path().apply {
                moveTo(28f * k, 52f * k); lineTo(44f * k, 67f * k); lineTo(73f * k, 34f * k)
            }
            drawPath(p, lerp(Ink, Color.White, lit), style = Stroke(width = 9f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        } else {
            drawCircle(ink.copy(alpha = 0.75f), r - 1.2.dp.toPx(), style = Stroke(1.8.dp.toPx()))
        }
    }
}

/** A battery drawn as iOS draws one, filled to [level]. */
@Composable
private fun Battery(level: Int, color: Color) {
    Canvas(Modifier.size(width = 18.dp, height = 8.dp)) {
        val body = Size(size.width - 3.dp.toPx(), size.height)
        val r = CornerRadius(3.dp.toPx())
        drawRoundRect(color.copy(alpha = 0.5f), size = body, cornerRadius = r, style = Stroke(1.2.dp.toPx()))
        drawRoundRect(color.copy(alpha = 0.5f), topLeft = Offset(body.width + 0.8.dp.toPx(), size.height * 0.3f), size = Size(1.8.dp.toPx(), size.height * 0.4f), cornerRadius = CornerRadius(1.dp.toPx()))
        val inset = 2.dp.toPx()
        val fill = if (level <= 20) Color(0xFFFF5A5F) else color
        drawRoundRect(
            fill, topLeft = Offset(inset, inset),
            size = Size((body.width - 2 * inset) * level.coerceIn(4, 100) / 100f, body.height - 2 * inset),
            cornerRadius = CornerRadius(1.6.dp.toPx())
        )
    }
}

/** A network's strength as the three arcs of the Wi-Fi mark, the ones it reaches lit. */
@Composable
private fun Bars(bars: Int, color: Color) {
    Canvas(Modifier.size(19.dp)) {
        val k = size.minDimension / 100f
        val w = Stroke(7f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val c = Offset(50f * k, 82f * k)
        val radii = listOf(20f, 40f, 60f)
        drawCircle(color, 5f * k, c)
        radii.forEachIndexed { i, rr ->
            val on = bars >= i + 2 || (i == 0 && bars >= 1)
            val r = rr * k
            drawArc(
                color.copy(alpha = if (on) 1f else 0.25f), startAngle = 225f, sweepAngle = 90f, useCenter = false,
                topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r), style = w
            )
        }
    }
}

/** The screen draws in to a bright line and then a dot, as an old TV did when it went off. */
@Composable
private fun BoxScope.PowerOff() {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) { anim.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
    Canvas(Modifier.matchParentSize()) {
        val p = anim.value
        drawRect(Color.Black, alpha = (p * 2.2f).coerceAtMost(1f))
        val h = size.height * (1f - p).let { it * it * it } * 0.6f + 2.dp.toPx()
        val w = size.width * (if (p < 0.7f) 1f else ((1f - p) / 0.3f).coerceAtLeast(0.01f))
        val glow = (1f - ((p - 0.85f) / 0.15f).coerceIn(0f, 1f))
        drawRect(Color.White.copy(alpha = 0.9f * glow), topLeft = Offset((size.width - w) / 2f, (size.height - h) / 2f), size = Size(w, h))
    }
}

/** The last minute of the sleep timer, in the corner: any button keeps the TV on. */
@Composable
internal fun SleepWarning(model: CcModel, shown: Boolean) {
    val enter by entrance(shown)
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .padding(top = 24.dp, end = 30.dp)
            .graphicsLayer { alpha = enter; translationX = (1f - enter) * 24.dp.toPx() }
            .background(Color(0xE6101018), shape)
            .border(1.dp, Brush.linearGradient(listOf(NeonPalette.Sun.copy(alpha = 0.8f), NeonPalette.Magenta.copy(alpha = 0.5f))), shape)
            .padding(start = 12.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(38.dp).background(NeonPalette.Sun, CircleShape), contentAlignment = Alignment.Center) {
            NeonGlyph(Glyph.Timer, Ink, Modifier.size(22.dp), plain = true)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            BasicText("Turning off in ${SleepRules.left(model.sleepLeft)}", style = TextStyle(fontFamily = Body, fontSize = 16.sp, color = Color.White))
            BasicText("Press any button to keep watching", style = TextStyle(fontFamily = Body, fontSize = 12.sp, color = Soft))
        }
    }
}


/**
 * The shape of the preset in focus, as a glowing line over the ten bands: it glides from one
 * preset to the next as the focus moves, so each sound can be seen before it is picked.
 */
@Composable
private fun EqCurve(preset: EqPreset, output: EqOutput, live: Boolean) {
    // Ten springs read only while drawing: the curve glides without recomposing the panel
    val bands = remember { Array(10) { i -> Animatable(preset.gains[i]) } }
    LaunchedEffect(preset.id) {
        bands.forEachIndexed { i, a -> launch { a.animateTo(preset.gains[i], spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) } }
    }
    val glow = remember { Animatable(1f) }
    LaunchedEffect(live) { glow.animateTo(if (live) 1f else 0.55f, tween(200)) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .ccPane(RoundedCornerShape(18.dp)) { 0f }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                "FOR ${output.title.uppercase()}",
                style = TextStyle(fontFamily = Body, fontSize = 8.5.sp, letterSpacing = 1.3.sp, color = Color.White.copy(alpha = 0.72f), shadow = shade(0f))
            )
            Spacer(Modifier.weight(1f))
            BasicText(
                if (live) preset.title else "${preset.title} · OK to hear",
                style = TextStyle(fontFamily = Body, fontSize = 9.sp, color = Color.White.copy(alpha = 0.9f), shadow = shade(0f))
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(46.dp)) {
            val mid = size.height / 2f
            val perDb = (size.height / 2f - 4f) / 7f
            // The 0 dB line, faint
            drawLine(Color.White.copy(alpha = 0.18f), Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
            val step = size.width / 9f
            val g = glow.value
            val pts = List(10) { i -> Offset(i * step, mid - bands[i].value.coerceIn(-7f, 7f) * perDb) }
            val line = androidx.compose.ui.graphics.Path().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) {
                    val a = pts[i - 1]; val b = pts[i]
                    val cx = (a.x + b.x) / 2f
                    cubicTo(cx, a.y, cx, b.y, b.x, b.y)
                }
            }
            val fill = androidx.compose.ui.graphics.Path().apply {
                addPath(line)
                lineTo(size.width, size.height); lineTo(0f, size.height); close()
            }
            // Clear glass: a white line over a faint white wash, nothing that glows
            drawPath(fill, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f * g), Color.Transparent)))
            drawPath(line, Color.White, alpha = g, style = Stroke(width = 2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
            pts.forEach { drawCircle(Color.White.copy(alpha = 0.85f * g), 1.8.dp.toPx(), it) }
        }
    }
}

/**
 * One line of [text], cut where it has to be at the end of a word, with one "…" after it (Compose's
 * own cut falls mid-word), as wide as the room it is given.
 */
@Composable
internal fun WordCutLine(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val max = constraints.maxWidth
        val shown = remember(text, style, max) {
            if (max == androidx.compose.ui.unit.Constraints.Infinity) return@remember text
            val whole = measurer.measure(text, style = style, softWrap = false, maxLines = 1)
            if (whole.size.width <= max) text else {
                val dots = measurer.measure("\u2026", style = style, softWrap = false, maxLines = 1).size.width
                val fit = whole.getOffsetForPosition(Offset((max - dots).toFloat().coerceAtLeast(0f), whole.size.height / 2f))
                com.lumera.app.launcher.SwitcherRules.cutAt(text, fit.coerceIn(0, text.length)) + "\u2026"
            }
        }
        BasicText(shown, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}
