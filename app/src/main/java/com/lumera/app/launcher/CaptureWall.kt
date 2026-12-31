package com.lumera.app.launcher

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.os.OsAccess
import com.lumera.app.os.PcLibrary
import com.lumera.app.os.RetroLibrary
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------------------------------------
// How the wall is hung

/** One band of the wall: how [count] pictures from [from] in the list hang in it. */
internal data class WallBand(val hang: Hang, val from: Int, val count: Int)

/** One across; two side by side; three small; one large with two beside it, at its right or left. */
internal enum class Hang(val count: Int) { One(1), Two(2), Three(3), LargeLeft(3), LargeRight(3) }

/**
 * How a game's [n] pictures hang, starting at [from]: every band as wide as the wall, so nothing is
 * left empty, the newest one large where there are enough for it, and large and small by turns so a
 * long row of them never becomes a table.
 */
internal fun wallBands(n: Int, from: Int = 0, flip: Boolean = false): List<WallBand> {
    val out = ArrayList<WallBand>()
    var at = from
    var left = n
    var large = true
    var right = flip
    fun add(h: Hang) { out += WallBand(h, at, h.count); at += h.count; left -= h.count }
    while (left > 0) {
        when {
            left == 1 -> add(Hang.One)
            left == 2 -> add(Hang.Two)
            left == 4 -> { add(Hang.Two); add(Hang.Two) }
            large || left == 3 -> { add(if (right) Hang.LargeRight else Hang.LargeLeft); right = !right; large = false }
            else -> { add(Hang.Three); large = true }
        }
    }
    return out
}

/** [captures] by game, the game with the newest one first, each game's newest first. */
internal fun wallOrder(captures: List<GameCapture.Capture>): List<GameCapture.Capture> =
    captures.groupBy { it.game }.values.sortedByDescending { l -> l.maxOf { it.at } }.flatMap { l -> l.sortedByDescending { it.at } }

// ---------------------------------------------------------------------------------------------
// A new one comes up as a print does

/**
 * How far a picture has come in the darkroom's tray, 0..1: under the red lamp it comes up on the
 * paper, dark parts first, then the light goes on and its colours are there. 1 for one seen before.
 */
@Composable
internal fun rememberDeveloping(new: Boolean, after: Int = 0, ready: Boolean, onDone: () -> Unit = {}): State<Float> {
    val done by androidx.compose.runtime.rememberUpdatedState(onDone)
    val p = remember { Animatable(if (new && !OsAccess.still) 0f else 1f) }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        if (p.value >= 1f) { if (new) done(); return@LaunchedEffect }
        HomeGamesHook.developAt?.let { h -> p.snapTo(h); Log.i("HomeCaptures", "developing held"); delay(45_000) }
        delay(420L + 180L * after)
        p.animateTo(1f, tween(1500, easing = LinearEasing))
        Log.i("HomeCaptures", "developed")
        done()
    }
    return p.asState()
}

/** The picture [p] of the way through the tray, as a filter over it; null once it is whole. */
internal fun developed(p: Float): ColorFilter? {
    if (p >= 1f) return null
    fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    // (what is on the paper so far, and how much of the room's own light is on)
    val on = ease(p / 0.66f)
    val lamp = ease((p - 0.6f) / 0.4f)
    val red = 1f - lamp
    val l = floatArrayOf(0.3f, 0.59f, 0.11f)
    val paper = 168f * (1f - on)
    val tint = floatArrayOf(0.66f, 0.1f, 0.07f)
    val m = FloatArray(20)
    for (row in 0..2) {
        for (c in 0..2) m[row * 5 + c] = red * tint[row] * on * l[c] * 1.25f + (if (row == c) lamp else 0f)
        m[row * 5 + 4] = red * tint[row] * paper
    }
    m[18] = 1f
    return ColorFilter.colorMatrix(ColorMatrix(m))
}

// ---------------------------------------------------------------------------------------------
// The pictures

/** The wall's larger pictures, read at the size they hang at. */
private val large = object : android.util.LruCache<Uri, ImageBitmap>(64 shl 20) {
    override fun sizeOf(key: Uri, value: ImageBitmap) = value.width * value.height * 4
}.let(com.lumera.app.os.OsMemory::keep)

/** [c] for a frame [wide] across: its small copy at once, a sharper one after where the frame is larger than that. */
@Composable
internal fun rememberHung(c: GameCapture.Capture, wide: Int): ImageBitmap? {
    val context = LocalContext.current
    return produceState(large.get(c.uri) ?: CaptureThumbs.small[c.uri], c.uri, wide) {
        value = large.get(c.uri) ?: CaptureThumbs.small[c.uri]
        if (value == null) value = withContext(Dispatchers.IO) { smallCopy(context, c) }
        if (wide > 640 && !c.clip && large.get(c.uri) == null) withContext(Dispatchers.IO) { atWidth(context, c.uri, wide.coerceAtMost(2560)) }?.let { large.put(c.uri, it); value = it }
    }.value
}

/** The system's own small copy of [c], kept for whoever draws it next. Never on the main thread. */
internal fun smallCopy(context: android.content.Context, c: GameCapture.Capture): ImageBitmap? = runCatching {
    if (android.os.Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(c.uri, android.util.Size(480, 270), null)
    else context.contentResolver.openInputStream(c.uri)?.use { s ->
        android.graphics.BitmapFactory.decodeStream(s, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })
    }
}.onFailure { Log.w("HomeCaptures", "no thumbnail: ${it.message}") }.getOrNull()?.asImageBitmap()?.also { CaptureThumbs.small.put(c.uri, it) }

private fun atWidth(context: android.content.Context, uri: Uri, width: Int): ImageBitmap? = runCatching {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
        if (info.size.width > width) d.setTargetSize(width, (info.size.height.toLong() * width / info.size.width).toInt())
    }.asImageBitmap()
}.getOrNull()

/** The game [name] is of, where the box has it: its cover and its console's colour. By a capture's name too. */
internal fun gameNamed(name: String): AnyGame? {
    val classic = RetroLibrary.now
    val pc = PcLibrary.now
    // (the lists by name, made once for each time they are read: asked for every picture on the wall)
    val names = byName?.takeIf { it.classic === classic && it.pc === pc } ?: ByName(classic, pc, HashMap<String, AnyGame>().apply {
        for (g in pc.games) put(GameCapture.key(g.title), anyGameOf(g))
        for (g in classic.games) put(GameCapture.key(g.name), anyGameOf(g))
    }).also { byName = it }
    return names.games[GameCapture.key(name)]
}

private class ByName(val classic: RetroLibrary.Library, val pc: PcLibrary.Library, val games: Map<String, AnyGame>)
@Volatile private var byName: ByName? = null

// ---------------------------------------------------------------------------------------------
// The wall's card on the Games tab

/** The way to the wall: a few of its pictures hung small, and how many there are. */
@Composable
internal fun WallCard(captures: List<GameCapture.Capture>, shape: RoundedCornerShape, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit, onClick: () -> Unit) {
    val brand = Color(0xFF39C6FF)
    NeonTile(
        width = CaptureTile.first, height = CaptureTile.second, shape = shape, color = Color(0xFF0B1228),
        onClick = onClick,
        onFocus = { onFocusColor(null, "Capture wall", brand) },
        onFocusRect = { onSpot(Spot(it, brand)) }
    ) {
        // (not the newest, which hang beside it in the row: the ones after them)
        Mosaic(remember(captures) { captures.filter { !it.clip }.let { l -> (l.drop(CapturesInRow) + l.take(CapturesInRow)).take(5) } }, captures.size, shape)
    }
}

/** A few of them hung small, and over their foot what it is and how many there are. */
@Composable
private fun Mosaic(some: List<GameCapture.Capture>, count: Int, shape: RoundedCornerShape) {
    val gap = 3.dp
    Column(Modifier.fillMaxSize().clip(shape), verticalArrangement = Arrangement.spacedBy(gap)) {
        for ((row, share) in listOf(0..1 to 0.54f, 2..4 to 0.46f)) Row(Modifier.fillMaxWidth().weight(share), horizontalArrangement = Arrangement.spacedBy(gap)) {
            for (i in row) {
                val c = if (some.isEmpty()) null else some[i % some.size]
                val weight = when (i) { 0 -> 1.25f; 3 -> 1.3f; else -> 1f }
                Box(Modifier.weight(weight).fillMaxHeight().background(Color.White.copy(alpha = 0.05f))) {
                    if (c != null) rememberHung(c, 480)?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().clip(shape).background(Brush.verticalGradient(0f to WallNight.copy(alpha = 0.06f), 0.46f to WallNight.copy(alpha = 0.12f), 0.76f to WallNight.copy(alpha = 0.72f), 1f to WallNight.copy(alpha = 0.92f)))) {
        Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 9.dp)) {
            BasicText("Capture wall", style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White), maxLines = 1)
            BasicText("$count captures", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f)), maxLines = 1)
        }
    }
}

/**
 * The wall in the game view, after a first row of a few games: the rest of that row, which stood empty
 * (whole-OS round 62), as tall as the covers beside it. [spans] columns of them with [gap] between.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun WallCover(captures: List<GameCapture.Capture>, spans: Int, gap: Dp, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 180 else 240), label = "wallCover")
    val shape = RoundedCornerShape(10.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = (maxWidth - gap * (spans - 1)) / spans / CoverShape
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().height(h).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape = shape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.03f, pressedScale = 0.98f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF0B1228), contentColor = Color.White, focusedContainerColor = Color(0xFF0B1228), focusedContentColor = Color.White,
                pressedContainerColor = Color(0xFF0B1228), pressedContentColor = Color.White
            )
        ) {
            Mosaic(remember(captures) { captures.filter { !it.clip }.take(5) }, captures.size, shape)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(WallNight.copy(alpha = 0.1f * (1f - k))) })
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = k }.border(3.dp, Color.White, shape))
        }
    }
}

private val WallNight = Color(0xFF040914)

// ---------------------------------------------------------------------------------------------
// The wall

/** Where the wall's own column ends, and the room between two frames. */
private val WordsWide = 188.dp
private val WordsGap = 30.dp
private val FrameGap = 10.dp

/**
 * Neon Tokyo OS: every screen kept from a game, hung on one wall by game. What the picture in focus
 * is of stands still at the left, its game's cover over its words, as a museum's label does; OK opens
 * it large, where it can go on Home, into the album or become its game's own picture.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun CaptureWall(all: List<GameCapture.Capture>, onDeleted: (GameCapture.Capture) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val captures = remember(all) { wallOrder(all) }
    if (captures.isEmpty()) { LaunchedEffect(Unit) { onClose() }; return }
    // Each band knows its game only by its place in the list; a game's first has more room over it
    val bands = remember(captures) {
        val out = ArrayList<Pair<WallBand, Boolean>>()
        var at = 0
        var flip = false
        for ((_, l) in captures.groupBy { it.game }) {
            wallBands(l.size, at, flip).forEachIndexed { i, b -> out += b to (i == 0 && at > 0); if (b.hang == Hang.LargeLeft || b.hang == Hang.LargeRight) flip = !flip }
            at += l.size
        }
        out.toList()
    }
    var at by remember { mutableStateOf(captures.first().uri) }
    val now = captures.firstOrNull { it.uri == at } ?: captures.first()
    var viewing by remember { mutableStateOf<Int?>(null) }
    var albumRead by remember { mutableStateOf(false) }
    var landOn by remember { mutableStateOf<Uri?>(null) }
    // (which of them are in the album is on its label from the start)
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { com.lumera.app.album.AlbumStore.load(context) }; albumRead = true }

    VeilsHome()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(view) {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            rise.animateTo(1f, tween(if (OsAccess.still) 200 else 420, easing = FastOutSlowInEasing))
            Log.i("HomeCaptures", "wall of ${captures.size}")
        }
        viewing?.let { i ->
            CaptureViewer(captures, i, onDeleted = onDeleted, onAt = { landOn = captures.getOrNull(it)?.uri }) { viewing = null }
        }
        val first = remember { FocusRequester() }
        val landing = remember { FocusRequester() }
        var landed by remember { mutableStateOf(false) }
        FocusOnceShown(first) { landed }
        Box(Modifier.fillMaxSize().drawBehind { sheetNight(rise.value); drawRect(WallNight.copy(alpha = 0.34f * rise.value)) }) {
            // The one in focus lights the room, softly, from where it hangs
            Crossfade(now.uri, animationSpec = tween(if (OsAccess.still) 0 else 520), label = "wallLight") { u ->
                val pic = captures.firstOrNull { it.uri == u }?.let { rememberHung(it, 480) }
                if (pic != null) Image(
                    pic, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.3f; scaleY = 1.3f; alpha = 0.34f * rise.value }.blur(80.dp)
                )
            }
            Column(
                Modifier.fillMaxSize().graphicsLayer { alpha = rise.value; if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx() }
            ) {
                Row(Modifier.fillMaxWidth().padding(start = Side, end = Side, top = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Capture wall", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 28.sp, color = Color.White), maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    CaptureUse.changed
                    NewOnesPill(CaptureUse.keepsNew(context)) { CaptureUse.setKeepsNew(context, !CaptureUse.keepsNew(context)) }
                }
                Row(Modifier.weight(1f).fillMaxWidth().padding(start = Side)) {
                    albumRead
                    Label(now, captures, Modifier.width(WordsWide).fillMaxHeight().padding(top = 22.dp))
                    Spacer(Modifier.width(WordsGap))
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                        val w = maxWidth - Side
                        val tall = maxHeight
                        val list = rememberLazyListState()
                        val scope = rememberCoroutineScope()
                        val d = LocalDensity.current
                        // (the wall moves by whole bands, the one in focus in its middle: brought in by the
                        // list itself, each small frame beside a large one moved the whole wall)
                        fun show(i: Int) {
                            val h = bandHeight(bands[i].first.hang, w)
                            // (the list's own room over it and the band's count as part of the way down)
                            val over = 22.dp + (if (i == 0) 0.dp else if (bands[i].second) 26.dp else FrameGap)
                            val lead = with(d) { ((tall - 48.dp - h) / 2 - over).coerceAtLeast(0.dp).roundToPx() }
                            scope.launch { if (OsAccess.still) list.scrollToItem(i, -lead) else list.animateScrollToItem(i, -lead) }
                        }
                        val still = remember { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f } }
                        // (browsed on in the viewer: the focus is on that one when it closes)
                        LaunchedEffect(viewing, landOn) {
                            val u = landOn ?: return@LaunchedEffect
                            if (viewing != null || u == at) return@LaunchedEffect
                            val i = bands.indexOfFirst { (b, _) -> captures.subList(b.from, b.from + b.count).any { it.uri == u } }
                            if (i >= 0) { list.scrollToItem(i); com.lumera.app.os.OsFocus.whenThere(landing) }
                        }
                        CompositionLocalProvider(LocalBringIntoViewSpec provides still) {
                            LazyColumn(
                                state = list,
                                contentPadding = PaddingValues(top = 22.dp, bottom = 92.dp, end = Side),
                                modifier = Modifier.fillMaxSize()
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        val t = 20.dp.toPx()
                                        if (list.canScrollBackward) drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = t), size = androidx.compose.ui.geometry.Size(size.width, t), blendMode = BlendMode.DstIn)
                                        val f = 48.dp.toPx()
                                        drawRect(
                                            Brush.verticalGradient(0f to Color.Black, 0.86f to Color.Transparent, 1f to Color.Transparent, startY = size.height - f, endY = size.height),
                                            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - f), size = androidx.compose.ui.geometry.Size(size.width, f), blendMode = BlendMode.DstIn
                                        )
                                    }
                                    .focusGroup()
                            ) {
                                itemsIndexed(bands, key = { _, b -> captures[b.first.from].uri.toString() }) { i, (band, opens) ->
                                    Band(band, w, Modifier.padding(top = if (i == 0) 0.dp else if (opens) 26.dp else FrameGap)) { n, m ->
                                        val c = captures[n]
                                        Frame(
                                            c, lit = c.uri == now.uri,
                                            modifier = m.then(if (n == 0) Modifier.focusRequester(first) else Modifier).then(if (c.uri == landOn) Modifier.focusRequester(landing) else Modifier),
                                            onFocus = { landed = true; at = c.uri; show(i) }
                                        ) { Log.i("HomeCaptures", "open ${n + 1} from the wall"); landOn = null; viewing = n }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                SheetHint("OK", "Open")
                SheetHint("Back", "Close")
            }
        }
    }
}

/** The label beside the wall: whose picture it is, how many hang there, when this one was kept. */
@Composable
private fun Label(c: GameCapture.Capture, all: List<GameCapture.Capture>, modifier: Modifier) {
    val context = LocalContext.current
    Column(modifier) {
        Crossfade(c.game, animationSpec = tween(if (OsAccess.still) 0 else 240), label = "wallGame") { name ->
            val g = remember(name, RetroLibrary.now, PcLibrary.now) { gameNamed(name) }
            val mine = remember(name, all) { all.filter { it.game == name } }
            Column {
                val cover = g?.let { rememberCover(it) }
                if (cover != null) {
                    // (each box in its own shape, on one foot)
                    val aspect = (cover.width / cover.height.toFloat()).coerceIn(0.6f, 1.6f)
                    val h = if (aspect > 1f) 168f / aspect else 168f
                    Box(Modifier.height(168.dp), contentAlignment = Alignment.BottomStart) {
                        Image(
                            cover, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size((h * aspect).dp, h.dp).graphicsLayer { shadowElevation = 18.dp.toPx(); shape = RoundedCornerShape(9.dp); clip = true }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                BasicText(
                    keepLastWord(name),
                    style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 24.sp, color = Color.White),
                    maxLines = 3, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
                val clips = mine.count { it.clip }
                val stills = mine.size - clips
                BasicText(
                    listOfNotNull("$stills screenshot${if (stills == 1) "" else "s"}".takeIf { stills > 0 }, "$clips clip${if (clips == 1) "" else "s"}".takeIf { clips > 0 }).joinToString("  \u00B7  "),
                    style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f)), maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        BasicText(captureWhen(context, c.at), style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White.copy(alpha = 0.92f)), maxLines = 1)
        // What this one is used for, where it is
        val uses = CaptureUse.Use.entries.filter { CaptureUse.used(context, it, c) }
        for (u in uses) Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            NeonGlyph(Glyph.Check, OsChosen, Modifier.size(13.dp), plain = true)
            Spacer(Modifier.width(7.dp))
            BasicText(u.word, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f)), maxLines = 1)
        }
    }
}

private fun smallWide(w: Dp): Dp = (w - FrameGap * (16f / 9f + 1f)) / 3f

private fun bandHeight(h: Hang, w: Dp): Dp = when (h) {
    Hang.One -> w * (9f / 16f)
    Hang.Two -> (w - FrameGap) / 2f * (9f / 16f)
    Hang.Three -> (w - FrameGap * 2f) / 3f * (9f / 16f)
    else -> smallWide(w) * (9f / 16f) * 2f + FrameGap
}

@Composable
private fun Band(b: WallBand, w: Dp, modifier: Modifier, frame: @Composable (Int, Modifier) -> Unit) {
    val h = bandHeight(b.hang, w)
    Row(modifier.width(w).height(h), horizontalArrangement = Arrangement.spacedBy(FrameGap)) {
        when (b.hang) {
            Hang.One, Hang.Two, Hang.Three -> for (i in 0 until b.count) frame(b.from + i, Modifier.weight(1f).fillMaxHeight())
            else -> {
                val pair: @Composable () -> Unit = {
                    Column(Modifier.width(smallWide(w)).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(FrameGap)) {
                        frame(b.from + 1, Modifier.weight(1f).fillMaxWidth())
                        frame(b.from + 2, Modifier.weight(1f).fillMaxWidth())
                    }
                }
                if (b.hang == Hang.LargeRight) pair()
                frame(b.from, Modifier.weight(1f).fillMaxHeight())
                if (b.hang == Hang.LargeLeft) pair()
            }
        }
    }
}

/** One picture on the wall: lit whole with a white rim in focus, the others a little under it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Frame(c: GameCapture.Capture, lit: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val k by animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 160 else 260), label = "frameLit")
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.985f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.05f), contentColor = Color.White, focusedContainerColor = Color.White.copy(alpha = 0.05f), focusedContentColor = Color.White,
            pressedContainerColor = Color.White.copy(alpha = 0.05f), pressedContentColor = Color.White
        )
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pic = rememberHung(c, constraints.maxWidth)
            if (pic != null) Image(pic, "${c.game}, ${captureWhen(LocalContext.current, c.at)}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().drawBehind { drawRect(WallNight.copy(alpha = 0.3f * (1f - k))) })
            if (c.clip) ClipMark(c.videoMs, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp))
            // (the rim inside the frame: outside it, it touched the next one)
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = k }.border(2.5.dp, Color.White, shape))
        }
    }
}

/** Whether new ones join the album by themselves: the one setting the wall has. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun NewOnesPill(on: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 140 else 200), label = "newOnes")
    Surface(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 40.dp).onFocusChanged { focused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color(0xFF0A1022),
            pressedContainerColor = Color.White, pressedContentColor = Color(0xFF0A1022)
        )
    ) {
        Row(Modifier.padding(start = 18.dp, end = 10.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Add new captures to the album", style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = androidx.compose.ui.graphics.lerp(Color.White, Color(0xFF0A1022), k)), maxLines = 1)
            Spacer(Modifier.width(14.dp))
            com.lumera.app.os.OsSwitch(on, { k })
        }
    }
}

// ---------------------------------------------------------------------------------------------
// The CI's wall

/** Screens to hang while the emulator has played nothing: the demo games' own pictures, as if kept over a few weeks. */
internal object CaptureDemo {
    fun hang(context: android.content.Context, most: Int): Int {
        if (GameCapture.list(context, 200).size >= most) return 0
        val from = ArrayList<Pair<String, Bitmap>>()
        for (g in RetroLibrary.now.games) RetroLibrary.found(context, g, wide = true)?.let { from += g.name to it.asAndroidBitmap() }
        for (g in PcLibrary.now.games.filter { !it.isFrontEnd }) com.lumera.app.os.SteamArt.cached(context, g.title)?.hero?.let { f -> android.graphics.BitmapFactory.decodeFile(f.path)?.let { from += g.title to it } }
        if (from.isEmpty()) return 0
        val day = 86_400_000L
        var made = 0
        // (each game another number of them, so every way the wall hangs is there)
        val each = intArrayOf(8, 1, 5, 2, 4, 3, 7)
        for ((i, p) in from.take(7).withIndex()) for (n in 0 until each[i]) {
            if (made >= most) return made
            val pic = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(pic).apply { drawColor(android.graphics.Color.BLACK) }
            val (w, h) = p.second.width to p.second.height
            val old = h < 600
            val zoom = 1f + 0.22f * (n % 4)
            val shape = if (old) 4f / 3f else 16f / 9f
            val ch = (minOf(h.toFloat(), w / shape) / zoom)
            val cw = ch * shape
            val x = (w - cw) * ((n * 37 % 100) / 100f)
            val y = (h - ch) * ((n * 61 % 100) / 100f)
            val to = if (old) android.graphics.Rect(240, 0, 1680, 1080) else android.graphics.Rect(0, 0, 1920, 1080)
            canvas.drawBitmap(p.second, android.graphics.Rect(x.toInt(), y.toInt(), (x + cw).toInt(), (y + ch).toInt()), to, android.graphics.Paint().apply { isFilterBitmap = !old })
            GameCapture.save(context, pic, p.first, System.currentTimeMillis() - day * (i * 3L + n) - 3_600_000L * (n % 5))
            pic.recycle()
            made++
        }
        return made
    }
}
