package com.lumera.app.launcher

import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.album.AlbumActivity
import com.lumera.app.album.AlbumStore
import com.lumera.app.dream.NeonDreamStyle
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsRest
import com.lumera.app.os.OsSounds
import com.lumera.app.os.noWidow
import com.lumera.app.os.osTv
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

private val GuideInk = Color(0xFF0A1222)
private val GuideLight = Color(0xFFBFD6FF)
private fun guideWords(size: Float, alpha: Float = 1f, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = OutfitFamily, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.4f).sp, color = Color.White.copy(alpha = if (OsAccess.contrast && alpha < 1f) (alpha + 0.2f).coerceAtMost(1f) else alpha))

/** A new profile's first page: what the next two minutes do, seen on the TV at once. */
@Composable
internal fun PersonHello(profile: HomeProfile, onBegin: () -> Unit, onSkip: () -> Unit) {
    val begin = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(begin, "person") { has }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Spacer(Modifier.weight(1f))
            BasicText("A Home\nof your own", style = WelcomeTitle.copy(fontSize = 54.sp, lineHeight = 60.sp))
            Spacer(Modifier.height(14.dp))
            BasicText(
                "A few small choices: how it looks, how it moves, what it does when it rests. You see each one on the TV before you choose, and can change your mind whenever you like.".noWidow(),
                style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeButton("Begin", Modifier.focusRequester(begin), primary = true, first = true, onFocus = { has = it }, onClick = onBegin)
                WelcomeButton("Straight to Home", onClick = onSkip)
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        AtTheTv(1.08f, Color(0xFFD9A8FF), Unit) { GuideTrailer(profile) }
    }
}

// ---- how Home moves ----

@Composable
internal fun MotionStep(profiles: HomeProfiles, profile: HomeProfile, onNext: () -> Unit) {
    val context = LocalContext.current
    val worn = remember { HomeMotion.load(context); GuideMotion.worn(profile) }
    val first = remember { FocusRequester() }
    var at by remember { mutableStateOf<GuideMotion?>(null) }
    WelcomeFocus(first, "motion") { at != null }
    val shown = at ?: worn
    val t = rememberGuideClock(shown, 1f)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("How should Home move?", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText("The remote on the right is pressed again and again. Watch what each press does.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(16.dp))
            // What moves, each line lit as it happens on the TV
            Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MoveLine(Glyph.Tiles, "The app you land on", shown.tile, moves = true) { MiniFocus.at(t.floatValue).since in 0.05f..0.75f }
                MoveLine(Glyph.Picture, "The picture behind", shown.picture, moves = shown.lean != HomeMotion.Lean.Off) { MiniFocus.at(t.floatValue).since in 0.15f..0.95f }
                MoveLine(Glyph.Star, "The app\u2019s own icon", shown.icon, moves = shown.icons != HomeMotion.Icons.Off) { MiniFocus.at(t.floatValue).since in 0.3f..1.35f }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.height(56.dp)) {
                BasicText(shown.title, style = guideWords(20f))
                Spacer(Modifier.height(2.dp))
                BasicText(if (OsAccess.still) "Reduce motion is on, so Home stands still until it is turned off." else shown.says, style = guideWords(13f, 0.74f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GuideMotion.entries.forEach { m ->
                    WelcomeButton(
                        m.title, if (m == worn) Modifier.focusRequester(first) else Modifier, primary = true, first = m == worn, tight = true,
                        onFocus = { if (it) at = m }
                    ) { m.put(context.applicationContext, profiles, profile); onNext() }
                }
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        Box {
            AtTheTv(1.08f, GuideLight, shown) { MiniHome(profile, shown, { MiniFocus.at(t.floatValue) }) }
            GuideRemote(
                { MiniFocus.at(t.floatValue).let { f -> if (f.since > 1.5f || f.since < 0.35f) (if (f.since > 1.5f) MiniFocus.at(t.floatValue + 0.45f) else f).let { n -> if (n.way > 0) RemoteKey.Right else RemoteKey.Left } else null } },
                { MiniFocus.at(t.floatValue).since.let { s -> if (s < 0.3f) 1f - s / 0.3f else 0f } },
                RemoteAt
            )
        }
    }
}

/** Where the remote stands: at the right of the TV, over its foot. */
private val RemoteAt = Modifier.offset(x = 296.dp, y = 166.dp).graphicsLayer { rotationZ = 7f }

/** One of the things that move: its sign and words come alight for as long as it does. */
@Composable
private fun MoveLine(glyph: Glyph, name: String, what: String, moves: Boolean, on: () -> Boolean) {
    val now by remember(moves) { derivedStateOf { moves && on() } }
    val lit = animateFloatAsState(if (now) 1f else 0f, tween(if (now) 90 else 420), label = "MoveLine")
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(shape).drawBehind { drawRect(lerp(Color(0x4D0E2A55), Color(0x8C2B6CB0), lit.value)) }.border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(glyph, { Color.White.copy(alpha = 0.55f + 0.45f * lit.value) }, Modifier.size(20.dp), plain = true)
        Spacer(Modifier.width(13.dp))
        BasicText(name, style = guideWords(14f, 0.72f), maxLines = 1, modifier = Modifier.width(150.dp))
        Crossfade(what, animationSpec = tween(200), label = "MoveWhat") { BasicText(it, style = guideWords(14f), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ---- what plays when it rests ----

@Composable
internal fun RestStep(profile: HomeProfile, onNext: () -> Unit) {
    val context = LocalContext.current
    val worn = remember { NeonDreamStyle.get(context) }
    val minutes = remember { OsRest.load(context); OsRest.saverMinutes(context) }
    val offers = remember { OsGuide.rests.filter { it.first != NeonDreamStyle.ALBUM || com.lumera.app.os.NeonOs.box } }
    val first = remember { FocusRequester() }
    var at by remember { mutableStateOf<String?>(null) }
    WelcomeFocus(first, "rest") { at != null }
    val start = offers.firstOrNull { it.first == worn }?.first ?: offers.first().first
    val shown = at ?: start
    val t = rememberGuideClock(shown, 4f)
    // The evening in nine seconds: Home, the remote put down, the picture, a press, Home
    val stage by remember { derivedStateOf { (t.floatValue % 9f).let { if (it < 1.5f) 0 else if (it < 7.6f) 1 else 2 } } }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("When nobody is watching", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText("Leave the remote alone for a while and the TV plays this.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(18.dp))
            offers.chunked(2).forEachIndexed { r, pair ->
                if (r > 0) Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    pair.forEach { (key, name, _) ->
                        GuideCard(
                            name, inUse = key == worn, modifier = if (key == start) Modifier.focusRequester(first) else Modifier, waiting = key == start && at == null,
                            onFocus = { at = key },
                            onPick = {
                                NeonDreamStyle.set(context.applicationContext, key)
                                Log.i("OsGuide", "rests: $key")
                                // (an album with nothing in it: the page that takes photos from a phone, and back here)
                                if (key == NeonDreamStyle.ALBUM && !AlbumStore.any(context)) AlbumActivity.open(context, "photos", add = true)
                                onNext()
                            }
                        ) { if (key == NeonDreamStyle.ALBUM) GuidePrints(profile, large = false) else RestPictureOf(key, profile) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            BasicText(offers.first { it.first == shown }.third, style = guideWords(13f, 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(WelcomeFoot))
        }
        Column {
            Box {
                AtTheTv(1.08f, if (stage == 1) Color(0xFF8C7BFF) else GuideLight, shown, dark = if (stage == 1) 0.62f else 0f) {
                    MiniHome(profile, GuideMotion.Calm, { MiniFocus.Rest })
                    val k by animateFloatAsState(if (stage == 1) 1f else 0f, tween(if (OsAccess.still) 100 else if (stage == 1) 900 else 300), label = "RestIn")
                    if (k > 0f) Box(Modifier.fillMaxSize().graphicsLayer {
                        alpha = k
                        val s = 1.02f + 0.008f * (t.floatValue % 9f)
                        scaleX = s; scaleY = s
                    }) { if (shown == NeonDreamStyle.ALBUM) GuidePrints(profile, large = true) else RestPictureOf(shown, profile) }
                }
                GuideRemote({ if (stage == 2 || t.floatValue % 9f > 7.2f) RemoteKey.Ok else null }, { ((t.floatValue % 9f) - 7.4f).let { if (it in 0f..0.5f) 1f - it / 0.5f else 0f } }, RemoteAt)
            }
            Spacer(Modifier.height(6.dp))
            // and the same told in words, the part that is on lit
            Row(Modifier.width(290.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                val told = listOf("Home", if (minutes <= 0) "No key for a while" else "No key for ${OsRest.name(minutes)}", "Any key")
                told.forEachIndexed { i, w ->
                    if (i > 0) BasicText("\u203a", style = guideWords(13f, 0.4f))
                    val lit by animateFloatAsState(if (i == stage) 1f else 0.5f, tween(200), label = "RestTold")
                    BasicText(w, style = guideWords(13f), modifier = Modifier.graphicsLayer { alpha = lit }, maxLines = 1)
                }
            }
        }
    }
}

/** The album as it rests: one's own once there are any, and a few of the box's pictures as prints on a table until then. */
@Composable
private fun GuidePrints(profile: HomeProfile, large: Boolean) {
    val context = LocalContext.current
    val any = remember { AlbumStore.any(context) }
    if (any) { if (large) com.lumera.app.album.AlbumDreamViews() else RestPictureOf(NeonDreamStyle.ALBUM, profile); return }
    // (the box's own wallpapers, read small and off the main thread)
    val pictures by androidx.compose.runtime.produceState(guidePrintsKept ?: List<androidx.compose.ui.graphics.ImageBitmap?>(GuidePrintPlaces.size) { null }) {
        if (guidePrintsKept == null) guidePrintsKept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            GuidePrintPlaces.map { p -> runCatching { android.graphics.BitmapFactory.decodeResource(context.resources, p.picture, android.graphics.BitmapFactory.Options().apply { inSampleSize = 6; inScaled = false }).asImageBitmap() }.getOrNull() }
        }
        guidePrintsKept?.let { value = it }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color(0xFF4A3426), Color(0xFF1C120D))))) {
        val w = maxWidth
        val h = maxHeight
        GuidePrintPlaces.forEachIndexed { i, p ->
            val wide = w * p.wide
            Box(
                Modifier.offset(x = w * p.x - wide / 2, y = h * p.y - wide * 0.36f).graphicsLayer { rotationZ = p.turn; shadowElevation = 6.dp.toPx() }
                    .size(wide, wide * 0.72f).background(Color(0xFFF6F2EA)).padding(wide * 0.035f)
            ) { pictures[i]?.let { androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) } ?: Box(Modifier.fillMaxSize().background(Color(0xFF2A4A5E))) }
        }
    }
}

@Volatile private var guidePrintsKept: List<androidx.compose.ui.graphics.ImageBitmap?>? = null

private class GuidePrint(val picture: Int, val x: Float, val y: Float, val wide: Float, val turn: Float)
private val GuidePrintPlaces = listOf(
    GuidePrint(com.lumera.app.R.drawable.home_style_nature, 0.17f, 0.3f, 0.36f, -9f), GuidePrint(com.lumera.app.R.drawable.home_style_icelake, 0.84f, 0.26f, 0.36f, 7f), GuidePrint(com.lumera.app.R.drawable.home_style_dusk, 0.2f, 0.82f, 0.36f, 6f),
    GuidePrint(com.lumera.app.R.drawable.home_style_aurora, 0.82f, 0.8f, 0.36f, -6f), GuidePrint(com.lumera.app.R.drawable.home_style_sakuratree, 0.5f, 0.52f, 0.42f, 2f)
)

// ---- widgets ----

@Composable
internal fun WidgetsStep(profile: HomeProfile, onNext: () -> Unit) {
    val context = LocalContext.current
    var board by remember { mutableStateOf(HomeBoard.get(context, profile.id)) }
    val clean = remember { board.items.isEmpty() }
    val offers = OsGuide.offered
    val first = remember { FocusRequester() }
    val onward = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf<GuideWidget?>(null) }
    WelcomeFocus(first, "widgets") { has }
    val room = remember(profile) { BoardRoom(profile, null, sea = false, hockey = false, sample = true) }
    fun turn(w: GuideWidget) {
        val items = board.items
        val there = items.firstOrNull { it.kind == w.kind }
        val next = if (there != null) items - there else {
            val opts = when (w.kind) { BoardKind.Countdown -> nextDay(items, dayOf(System.currentTimeMillis())); BoardKind.City -> mapOf("city" to "newyork"); else -> emptyMap() }
            val made = HomeBoard.fresh(items, w.kind, opts)
            // (in the order they are offered here, which always fits; a board of one's own keeps its order)
            val order = offers.map { it.kind }
            val placed = (items + made).let { all -> if (all.all { it.kind in order }) all.sortedBy { order.indexOf(it.kind) } else all }
            listOf(placed, items + made, items + made.copy(size = BoardSize.Small)).firstOrNull { BoardRules.fits(it) } ?: items
        }
        if (next == items) { OsSounds.play(OsSounds.Kind.Edge); return }
        board = BoardSetup(next, inSight = next.isNotEmpty())
        HomeBoard.set(context, profile.id, board)
        HomeSheets.touch()
        Log.i("OsGuide", "widgets: ${next.joinToString { it.id }.ifEmpty { "none" }}")
    }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText("Anything on your Home?", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText(if (board.items.isEmpty() || clean) "It starts clean, just your apps. OK on a card puts it there, OK again takes it away." else "These can stand under your apps. OK on a card puts it there, OK again takes it away.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                offers.chunked(3).forEachIndexed { r, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        line.forEachIndexed { c, w ->
                            val on = board.items.any { it.kind == w.kind }
                            WidgetCard(
                                w, on, room, waiting = r == 0 && c == 0 && !has && at == null,
                                modifier = if (r == 0 && c == 0) Modifier.focusRequester(first) else Modifier,
                                onFocus = { if (it) { has = true; at = w } }
                            ) { turn(w) }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            BasicText(
                (at?.says ?: if (board.items.isEmpty()) "Nothing added. The plus under your apps has all of them, whenever you want." else "Hold OK on any of them on Home to move it, make it larger or take it away.").noWidow(),
                style = guideWords(13f, 0.8f), maxLines = 2, modifier = Modifier.height(38.dp).widthIn(max = WelcomeWide)
            )
            Spacer(Modifier.height(6.dp))
            WelcomeButton(
                when (val n = board.items.size) { 0 -> "Keep it clean"; 1 -> "Continue with one"; else -> "Continue with $n" },
                Modifier.focusRequester(onward), primary = true, onFocus = { if (it) { has = true; at = null } }, onClick = onNext
            )
            Spacer(Modifier.height(WelcomeFoot))
        }
        AtTheTv(1.08f, GuideLight, board.items.size) { MiniHome(profile, GuideMotion.worn(profile), { MiniFocus.Rest }, widgets = board.items) }
    }
}

/** A widget to add: itself, small, with what it shows; lit and ticked once it is on Home. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WidgetCard(w: GuideWidget, on: Boolean, room: BoardRoom, waiting: Boolean, modifier: Modifier, onFocus: (Boolean) -> Unit, onPick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(150), label = "WidgetCard")
    val there by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "WidgetOn")
    val item = remember(w) {
        BoardItem("offer-${w.kind.name}", w.kind, BoardSize.Small, when (w.kind) { BoardKind.Countdown -> nextDay(emptyList(), dayOf(System.currentTimeMillis())); BoardKind.City -> mapOf("city" to "newyork"); else -> emptyMap() })
    }
    val k = OfferWide / BoardCell
    Column {
        Surface(
            onClick = onPick,
            modifier = modifier.size(OfferWide, BoardRowHeight * k).onFocusChanged { focused = it.isFocused; onFocus(it.isFocused) }.graphicsLayer { val s = 1f + 0.07f * lit; scaleX = s; scaleY = s },
            shape = ClickableSurfaceDefaults.shape(shape = OfferRound),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.96f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF0A1530), focusedContainerColor = Color(0xFF0A1530), pressedContainerColor = Color(0xFF0A1530))
        ) {
            Box(Modifier.fillMaxSize()) {
                // (on Home already: the card steps back, what is there stands on the TV)
                Box(Modifier.graphicsLayer { alpha = 0.72f + 0.28f * maxOf(lit, there) }) { SmallStand(item, room, k) }
                Box(Modifier.fillMaxSize().border(androidx.compose.ui.unit.lerp(1.dp, 2.dp, lit), Color.White.copy(alpha = 0.16f + 0.79f * lit), OfferRound))
                // (the OS's one sign for what is on: a white disc with a tick; a plus where there is none yet)
                Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(17.dp).clip(CircleShape).drawBehind { drawRect(lerp(Color(0x99081230), Color.White, there)) }, contentAlignment = Alignment.Center) {
                    if (on) NeonGlyph(Glyph.Check, GuideInk, Modifier.size(11.dp), plain = true)
                    else BasicText("+", style = guideWords(13f).copy(lineHeight = 13.sp))
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        BasicText(w.name, style = guideWords(12.5f, 0.7f + 0.3f * lit), maxLines = 1, modifier = Modifier.width(OfferWide))
    }
}

private val OfferWide = 136.dp
private val OfferRound = RoundedCornerShape(12.dp)

// ---- the buttons, tried for real ----

/**
 * Four presses, each on the real remote: the guide shows one, the person makes it, and the TV
 * answers. Right goes past one. Nothing of it does anything to Home, so nothing can go wrong.
 */
@Composable
internal fun PracticeStep(profile: HomeProfile, onNext: () -> Unit) {
    val all = GuidePress.entries
    var at by remember { mutableIntStateOf(0) }
    var made by remember { mutableStateOf(emptySet<GuidePress>()) }
    // (0: shown; 1: just made by the person, and the answer stands)
    var won by remember { mutableStateOf(false) }
    var almost by remember { mutableStateOf<String?>(null) }
    val stage = remember { FocusRequester() }
    val onward = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(stage, "practice") { has }
    val press = all.getOrNull(at)
    val done = press == null
    fun next() { won = false; almost = null; at = (at + 1).coerceAtMost(all.size) }
    fun hear(p: GuidePress?) {
        val now = press ?: return
        if (won) return
        if (p == now) { made = made + p; won = true; almost = null; OsSounds.play(OsSounds.Kind.Select); Log.i("OsGuide", "did ${p.name}"); return }
        almost = when {
            now == GuidePress.HomeTwice -> "Once more, a little quicker"
            now == GuidePress.HoldHome -> "Keep it down a little longer"
            else -> null
        }
    }
    // (a lambda, not ::hear: references to one local function are equal whatever they hold, and the first was kept)
    val hears by rememberUpdatedState<(GuidePress?) -> Unit> { hear(it) }
    LaunchedEffect(won, at) { if (won) { delay(2_800); next() } }
    LaunchedEffect(done) { if (done) { delay(60); runCatching { onward.requestFocus() } } }
    // The remote's Home is heard here for as long as this is what one sees
    val lives = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lives) {
        // (STARTED: a press of Home pauses the home screen just as it is handed over)
        lives.repeatOnLifecycle(Lifecycle.State.STARTED) {
            OsPractice.heard = { hears(it) }
            try { awaitCancellation() } finally { OsPractice.heard = null }
        }
    }
    DisposableEffect(Unit) { onDispose { OsPractice.heard = null } }
    var okDown by remember { mutableStateOf(0L) }
    LaunchedEffect(okDown) { if (okDown > 0L) { delay(480); if (okDown > 0L) hear(GuidePress.HoldOk) } }
    val t = rememberGuideClock(at to won, 3f)
    val last = remember { arrayOf(all.first()) }
    if (press != null) last[0] = press
    val shown = last[0]
    val answer: () -> Float = { if (won || done) 1f else PressShow.at(shown, t.floatValue).answer }
    Row(
        Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.weight(1f).fillMaxHeight()
        ) {
            BasicText(if (done) "That is all there is to it" else "Four presses to know", style = WelcomeTitle)
            Spacer(Modifier.height(8.dp))
            BasicText(if (done) "The arrows, OK and Back do the rest." else "Try each one now on your own remote. It only happens on the TV here, so nothing can go wrong.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.width(WelcomeWide)
                    .focusRequester(stage)
                    .onFocusChanged { has = it.isFocused }
                    .onPreviewKeyEvent { k ->
                        val e = k.nativeKeyEvent
                        if (done) return@onPreviewKeyEvent false
                        val down = e.action == KeyEvent.ACTION_DOWN
                        when (e.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                                if (press == GuidePress.HoldOk) {
                                    if (down && e.repeatCount == 0) okDown = e.eventTime.coerceAtLeast(1L)
                                    else if (down && e.isLongPress) { okDown = 0L; hear(GuidePress.HoldOk) }
                                    else if (!down) { if (okDown > 0L && !won) almost = "Keep it down a little longer"; okDown = 0L }
                                }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_DOWN -> { if (down && e.repeatCount == 0) { if (press == GuidePress.Down) hear(GuidePress.Down) else OsSounds.play(OsSounds.Kind.Edge) }; true }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (down && e.repeatCount == 0) { OsSounds.play(OsSounds.Kind.Move); next() }; true }
                            KeyEvent.KEYCODE_DPAD_LEFT -> { if (down && e.repeatCount == 0 && at > 0) { OsSounds.play(OsSounds.Kind.Move); won = false; almost = null; at -= 1 }; true }
                            KeyEvent.KEYCODE_DPAD_UP -> true
                            else -> false
                        }
                    }
                    .focusable(enabled = !done),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                all.forEachIndexed { i, p -> PressLine(p, now = i == at, made = p in made, words = if (i != at) null else if (won) p.done else almost ?: p.does, warm = i == at && !won && almost != null) }
            }
            Spacer(Modifier.weight(1f))
            if (done) WelcomeButton("Continue", Modifier.focusRequester(onward), primary = true, first = true, onClick = onNext)
            else Spacer(Modifier.height(44.dp))
            Spacer(Modifier.height(WelcomeFoot))
        }
        Box {
            AtTheTv(1.08f, GuideLight, shown) { Crossfade(shown, animationSpec = tween(if (OsAccess.still) 80 else 240), label = "PracticeTv") { p -> PressOnTv(p, profile, answer) } }
            GuideRemote({ if (done) null else PressShow.at(shown, t.floatValue).key }, { if (won || done) 0f else PressShow.at(shown, t.floatValue).down }, RemoteAt)
        }
    }
}

/** One press of the four: its keys, what it is for, and as it is its turn what to do; ticked once it is made. */
@Composable
private fun PressLine(p: GuidePress, now: Boolean, made: Boolean, words: String?, warm: Boolean) {
    val lit by animateFloatAsState(if (now) 1f else 0f, tween(if (OsAccess.still) 80 else 220), label = "PressLine")
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().height(androidx.compose.ui.unit.lerp(40.dp, 82.dp, lit)).clip(shape)
            .drawBehind { drawRect(lerp(Color(0x330E2A55), Color(0x8C1E4C86), lit)) }
            .border(androidx.compose.ui.unit.lerp(1.dp, 1.6.dp, lit), Color.White.copy(alpha = 0.08f + 0.6f * lit), shape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.width(132.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { p.keys.forEach { GuideKey(it, lit) } }
        Column(Modifier.weight(1f)) {
            BasicText(p.title, style = guideWords(15f, 0.72f + 0.28f * lit), maxLines = 1)
            if (words != null && lit > 0.5f) {
                Spacer(Modifier.height(2.dp))
                BasicText(words, style = guideWords(13f, 0.82f).let { if (warm) it.copy(color = Color(0xFFFFC98F)) else it }, maxLines = 2)
            }
        }
        if (made) Box(Modifier.size(20.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) { NeonGlyph(Glyph.Check, GuideInk, Modifier.size(13.dp), plain = true) }
    }
}

@Composable
private fun GuideKey(key: String, lit: Float = 1f) {
    Box(Modifier.height(26.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.12f + 0.1f * lit)).padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
        BasicText(key, style = guideWords(13f, 0.92f).copy(lineHeight = 15.sp), maxLines = 1)
    }
}

// ---- done ----

/** All of it on the TV, by name; OK goes into that very Home. */
@Composable
internal fun GuideReady(profile: HomeProfile, room: Modifier, onMore: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val done = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    WelcomeFocus(done, "ready") { has }
    val who = profile.name.takeUnless { it.isBlank() || it.startsWith("Profile") || it.equals("Home", true) || it.equals("Me", true) }
    val look = remember(profile) { wornLookName(context, profile) ?: osThemeName(profile.style) }
    val moves = remember(profile) { HomeMotion.load(context); GuideMotion.worn(profile) }
    val rests = remember { NeonDreamStyle.get(context).let { k -> OsGuide.rests.firstOrNull { it.first == k }?.second ?: "My video" } }
    val board = remember { HomeBoard.get(context, profile.id) }
    val t = rememberGuideClock(Unit, 1f)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            BasicText(who?.let { "All yours, $it" } ?: "All yours", style = WelcomeTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            BasicText("This is the Home you made. Change any of it in Settings \u203a Look & feel.", style = WelcomeWords, modifier = Modifier.widthIn(max = WelcomeWide))
            Spacer(Modifier.height(24.dp))
            Column(Modifier.width(WelcomeWide), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MadeLine(Glyph.Palette, "Looks", look)
                MadeLine(Glyph.Motion, "Moves", moves.title)
                MadeLine(Glyph.Dream, "Rests", rests)
                MadeLine(Glyph.Tiles, "Widgets", when (val n = board.items.size) { 0 -> "None, clean"; 1 -> "One"; else -> "$n" })
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeButton("Go to my Home", Modifier.focusRequester(done), primary = true, first = true, onFocus = { has = it }, onClick = onDone)
                WelcomeButton("What else can it do?", onClick = onMore)
            }
            Spacer(Modifier.height(WelcomeFoot))
        }
        Box(room) { AtTheTv(1.08f, rememberPictureGlow(roomWallpaper(profile)), Unit) { MiniHome(profile, moves, { MiniFocus.at(t.floatValue) }, widgets = board.items) } }
    }
}

@Composable
private fun MadeLine(glyph: Glyph, name: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).background(Color.White.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) { NeonGlyph(glyph, Color.White, Modifier.size(19.dp), plain = true) }
        Spacer(Modifier.width(14.dp))
        BasicText(name, style = guideWords(15f, 0.66f), modifier = Modifier.width(86.dp))
        BasicText(value, style = guideWords(17f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---- what else there is ----

/** All the OS can do, one thing at a time: a list at the left, and the one in focus shown in the room with how it is done. */
@Composable
internal fun MoreStep(profile: HomeProfile, onDone: () -> Unit) {
    val context = LocalContext.current
    val fresh = remember { OsGuide.fresh(context, profile.id).map { it.id }.toSet() }
    // (what is new stands first)
    val list = remember { OsGuide.shown.sortedByDescending { it.id in fresh } }
    LaunchedEffect(Unit) { OsGuide.seen(context, profile.id) }
    val first = remember { FocusRequester() }
    var at by remember { mutableIntStateOf(-1) }
    WelcomeFocus(first, "more") { at >= 0 }
    val shown = list[at.coerceAtLeast(0)]
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(372.dp).fillMaxHeight()) {
            BasicText(osTv("What the box can do"), style = WelcomeTitle)
            Spacer(Modifier.height(14.dp))
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                itemsIndexed(list, key = { _, m -> m.id }) { i, m ->
                    MoreRow(m, m.id in fresh, waiting = i == 0 && at < 0, if (i == 0) Modifier.focusRequester(first) else Modifier, onFocus = { at = i }, onPick = onDone)
                }
            }
        }
        Spacer(Modifier.width(56.dp))
        Column(Modifier.fillMaxHeight().width(400.dp), horizontalAlignment = Alignment.Start) {
            Box(Modifier.height(306.dp).offset(y = (-34).dp)) {
                Crossfade(shown, animationSpec = tween(if (OsAccess.still) 80 else 220), label = "MoreTv") { m ->
                    val press = m.press
                    if (press != null) {
                        val t = rememberGuideClock(m.id, 3f)
                        Box {
                            AtTheTv(1.04f, GuideLight, m.id) { PressOnTv(press, profile) { PressShow.at(press, t.floatValue).answer } }
                            GuideRemote({ PressShow.at(press, t.floatValue).key }, { PressShow.at(press, t.floatValue).down }, RemoteAt)
                        }
                    } else m.scene?.let { OsRoom(it, profile, scale = 1.04f) }
                }
            }
            BasicText(shown.name, style = guideWords(21f), maxLines = 1)
            Spacer(Modifier.height(3.dp))
            BasicText(shown.says.noWidow(), style = guideWords(14.5f, 0.8f), maxLines = 2, modifier = Modifier.height(42.dp))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.keys.forEach { GuideKey(it) }
                shown.where?.let { BasicText(it, style = guideWords(13.5f, 0.92f), maxLines = 1) }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MoreRow(m: GuideMore, new: Boolean, waiting: Boolean, modifier: Modifier, onFocus: () -> Unit, onPick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit by animateFloatAsState(if (focused || waiting) 1f else 0f, tween(150), label = "MoreRow")
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onPick,
        modifier = modifier.fillMaxWidth().height(42.dp).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent, pressedContainerColor = Color.Transparent)
    ) {
        Row(Modifier.fillMaxSize().btPane(shape, { lit }).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val ink = lerp(Color.White, GuideInk, lit)
            NeonGlyph(m.glyph, ink, Modifier.size(19.dp), plain = true)
            Spacer(Modifier.width(13.dp))
            BasicText(m.name, style = guideWords(15f).copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (new) BasicText("New", style = guideWords(11.5f).copy(color = if (lit > 0.5f) GuideInk else Color(0xFF7FD6FF)))
        }
    }
}
