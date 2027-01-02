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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.layout.wrapContentHeight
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

/** [captures] by game, the game with the newest one first, each game's newest first. */
internal fun wallOrder(captures: List<GameCapture.Capture>): List<GameCapture.Capture> =
    captures.groupBy { it.game }.values.sortedByDescending { l -> l.maxOf { it.at } }.flatMap { l -> l.sortedByDescending { it.at } }

// ---------------------------------------------------------------------------------------------
// A new one comes up as a print does

/**
 * How far a picture has come in the darkroom's tray, 0..1: under the amber lamp it comes up on the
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
    // (never a blank sheet: its picture is faint on it from the first frame, or the card read as one that
    // hadn't come; whole-OS round 69)
    val on = 0.42f + 0.58f * ease(p / 0.66f)
    val lamp = ease((p - 0.6f) / 0.4f)
    val red = 1f - lamp
    val l = floatArrayOf(0.3f, 0.59f, 0.11f)
    val paper = 168f * (1f - on)
    // (amber, as a safelight can be: in red the whole card read as something gone wrong; whole-OS round 64)
    val tint = floatArrayOf(0.74f, 0.42f, 0.13f)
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
        if (wide > 640 && !c.clip && large.get(c.uri) == null) {
            // (not for one the arrow only passes, and one at a time)
            delay(CAPTURE_REST_MS)
            withContext(CaptureLane) { atWidth(context, c.uri, wide.coerceAtMost(2560)) }?.let { large.put(c.uri, it); value = it }
        }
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

/** [g]'s box, or null where what is known as its box is only its screen again (many a game sold without one). */
@Composable
private fun rememberTrueBox(g: AnyGame): ImageBitmap? {
    val cover = rememberCover(g)
    val scene = g.classic?.let { rememberClassicScene(it) }
    return produceState<ImageBitmap?>(null, cover, scene) {
        value = cover?.takeIf { scene == null || !withContext(Dispatchers.Default) { runCatching { alike(it, scene) }.getOrDefault(false) } }
    }.value
}

/** Whether two pictures are the same one, at whatever size each is kept. */
private fun alike(a: ImageBitmap, b: ImageBitmap): Boolean {
    fun small(i: ImageBitmap): IntArray {
        val of = i.asAndroidBitmap().let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        return IntArray(24 * 18).also { Bitmap.createScaledBitmap(of, 24, 18, true).getPixels(it, 0, 24, 0, 0, 24, 18) }
    }
    val x = small(a)
    val y = small(b)
    var off = 0L
    for (i in x.indices) for (s in intArrayOf(0, 8, 16)) off += kotlin.math.abs(((x[i] shr s) and 255) - ((y[i] shr s) and 255))
    return off < x.size * 3L * 14
}

private class ByName(val classic: RetroLibrary.Library, val pc: PcLibrary.Library, val games: Map<String, AnyGame>)
@Volatile private var byName: ByName? = null

// ---------------------------------------------------------------------------------------------
// The wall's card on the Games tab

/** The way to the wall: a few of its pictures hung small, and how many there are. */
@Composable
internal fun WallCard(captures: List<GameCapture.Capture>, /** As wide as what is left of the row, so it ends where every row does. */ width: androidx.compose.ui.unit.Dp, shape: RoundedCornerShape, onFocusColor: (String?, String, Color) -> Unit, onSpot: (Spot) -> Unit, onClick: () -> Unit) {
    val brand = Color(0xFF39C6FF)
    NeonTile(
        width = width, height = CaptureTile.second, shape = shape, color = Color(0xFF0B1228),
        onClick = onClick,
        onFocus = { onFocusColor(null, "Capture wall", brand) },
        onFocusRect = { onSpot(Spot(it, brand)) },
        onGlass = { focused ->
            // (not the newest, which hang beside it in the row: the ones after them)
            Mosaic(remember(captures) { captures.filter { !it.clip }.let { l -> (l.drop(CapturesInRow) + l.take(CapturesInRow)).take(8) } }, captures.size, shape)
            PictureRim(focused, shape)
        }
    ) {}
}

/** A few of them hung small in two rows, each whole in its own shape, and over their foot what it is and how many there are. */
@Composable
private fun Mosaic(some: List<GameCapture.Capture>, count: Int, shape: RoundedCornerShape, /** What it is, on a band of its own at the foot. */ words: Boolean = true) {
    val gap = 3.dp
    CaptureShapes.changed
    BoxWithConstraints(Modifier.fillMaxSize().clip(shape)) {
        val w = maxWidth
        val aspects = some.map { CaptureShapes.of(it).aspect }
        // (over the band its words have to themselves: laid on the pictures, both were hard to read; visual critic 17)
        val high = if (words) maxHeight - MosaicWords else maxHeight
        val rows = remember(aspects, w, high) { smallRows(aspects, w.value, high.value, gap.value) }
        // (what is over that is off the last ones' feet, never off the first ones' tops)
        Column(Modifier.fillMaxWidth().height(high).clip(androidx.compose.ui.graphics.RectangleShape).wrapContentHeight(Alignment.Top, unbounded = true), verticalArrangement = Arrangement.spacedBy(gap)) {
            for (r in rows) Row(Modifier.fillMaxWidth().height(r.high.dp), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (i in r.from until r.from + r.count) Box(Modifier.weight(aspects[i]).fillMaxHeight().background(Color.White.copy(alpha = 0.05f))) {
                    rememberHung(some[i], 480)?.let { HungPicture(it, CaptureShapes.of(some[i]), Modifier.fillMaxSize()) }
                }
            }
        }
    }
    if (words) Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 9.dp)) {
            BasicText("Capture wall", style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White), maxLines = 1)
            BasicText("$count captures", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f)), maxLines = 1)
        }
    }
}

/** The wall in the game view, on what the screens of its first shelf leave of it: standing on the glass as they do, its name under it as theirs. */
@Composable
internal fun WallCover(captures: List<GameCapture.Capture>, wide: androidx.compose.ui.unit.Dp, onFocus: (Boolean) -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val some = remember(captures) { captures.filter { !it.clip }.take(8) }
    Standing(
        Modifier.onFocusChanged { onFocus(it.isFocused) }, PlayedRoom + PlayedTall + PlayedTag, androidx.compose.ui.unit.DpSize(wide, PlayedTall), PlayedTag, false, {}, { onClick() }, null, null,
        under = { onGlass(null, Color(0xFF9FB4DA), it) },
        over = {
            Column(Modifier.align(Alignment.BottomStart).height(PlayedTag - ShelfUnder), verticalArrangement = Arrangement.Center) {
                BasicText("Capture wall", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 17.sp, color = Color.White), maxLines = 1)
                BasicText("${captures.size} captures", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, lineHeight = 15.sp, color = Color.White.copy(alpha = 0.62f)), maxLines = 1)
            }
        }
    ) { lit ->
        Box(Modifier.fillMaxSize().clip(shape).background(Color(0xFF0B1228))) {
            Mosaic(some, captures.size, shape, words = false)
            Box(Modifier.fillMaxSize().drawBehind { drawRect(WallNight.copy(alpha = 0.1f * (1f - lit()))) })
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = lit() }.border(3.dp, Color.White, shape))
        }
    }
}

private val WallNight = Color(0xFF040914)

// ---------------------------------------------------------------------------------------------
// The wall

/** What its words have at a card's foot. */
private val MosaicWords = 44.dp

/** Where the wall's own column ends, and the room between two frames. */
private val WordsWide = 188.dp
private val WordsGap = 30.dp
private val FrameGap = 10.dp
/** and before another game's first. */
private val GameGap = 30.dp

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
    // (each hangs in its own shape: those not looked at yet are, and the wall is hung anew once)
    LaunchedEffect(captures) { withContext(Dispatchers.IO) { CaptureShapes.learn(context, captures) } }
    val shaped = CaptureShapes.changed
    var at by remember { mutableStateOf(captures.first().uri) }
    val now = captures.firstOrNull { it.uri == at } ?: captures.first()
    var viewing by remember { mutableStateOf<Int?>(null) }
    val spot = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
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
            rise.animateTo(1f, tween(if (OsAccess.still) 200 else 240, easing = FastOutSlowInEasing))
            Log.i("HomeCaptures", "wall of ${captures.size}")
        }
        viewing?.let { i ->
            CaptureViewer(captures, i, onDeleted = onDeleted, onAt = { landOn = captures.getOrNull(it)?.uri }, from = spot[0]) { viewing = null }
        }
        val first = remember { FocusRequester() }
        val landing = remember { FocusRequester() }
        var landed by remember { mutableStateOf(false) }
        FocusOnceShown(first) { landed }
        Box(Modifier.fillMaxSize().drawBehind { sheetNight(rise.value); drawRect(WallNight.copy(alpha = 0.34f * rise.value)) }) {
            // The one in focus lights the room, softly, from where it hangs
            CaptureLight(now) { 0.34f * rise.value }
            Column(
                Modifier.fillMaxSize().graphicsLayer { alpha = rise.value; if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx() }
            ) {
                Row(Modifier.fillMaxWidth().padding(start = Side, end = Side, top = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Capture wall", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 28.sp, color = Color.White), maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    CaptureUse.changed
                    NewOnesPill(CaptureUse.keepsNew(context)) { CaptureUse.setKeepsNew(context, !CaptureUse.keepsNew(context)) }
                }
                Row(Modifier.weight(1f).fillMaxWidth().padding(start = Side, top = 12.dp)) {
                    albumRead
                    Label(now, captures, Modifier.width(WordsWide).fillMaxHeight().padding(top = 10.dp))
                    Spacer(Modifier.width(WordsGap))
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                        val w = maxWidth - Side
                        val tall = maxHeight
                        val list = rememberLazyListState()
                        val scope = rememberCoroutineScope()
                        val d = LocalDensity.current
                        // (the wall moves by whole bands, the one in focus in its middle: brought in by the
                        // list itself, each small frame beside a large one moved the whole wall)
                        // Each row knows its game only by its place in the list; a game's first has more room over it
                        val bands = remember(captures, shaped, w) {
                            val out = ArrayList<Pair<WallRow, Boolean>>()
                            var from = 0
                            // (games with one picture each share their rows: alone, each hung in the middle of a hole)
                            for (n in wallRuns(captures.groupBy { it.game }.values.map { it.size })) {
                                val l = captures.subList(from, from + n)
                                wallRows(l.map { CaptureShapes.of(it).aspect }, w.value, FrameGap.value, from).forEachIndexed { i, b -> out += b to (i == 0 && from > 0) }
                                from += l.size
                            }
                            out.toList()
                        }
                        fun show(i: Int) {
                            val h = bands[i].first.high.dp
                            // (the list's own room over it and the band's count as part of the way down)
                            val over = 10.dp + (if (i == 0) 0.dp else if (bands[i].second) GameGap else FrameGap)
                            val lead = with(d) { 
                                val middle = ((tall - 48.dp - h) / 2 - over).coerceAtLeast(0.dp)
                                // (the row above half there at least, where there is room: a strip of its feet was a row cut off; visual critic 17)
                                val half = if (i == 0) 0.dp else (bands[i - 1].first.high.dp / 2 - 10.dp)
                                (if (middle < half && half + over + h <= tall - 48.dp) half else middle).roundToPx()
                            }
                            scope.launch { if (OsAccess.still) list.scrollToItem(i, -lead) else list.animateScrollToItem(i, -lead) }
                        }
                        val still = remember { object : BringIntoViewSpec { override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f } }
                        // (browsed on in the viewer: the focus is on that one when it closes)
                        // (and where one was deleted there, the wall hung anew under it: the frame that had the focus may be another's)
                        val hung = remember { arrayOf(captures) }
                        LaunchedEffect(viewing, landOn) {
                            val u = landOn ?: return@LaunchedEffect
                            if (viewing != null || (u == at && hung[0] === captures)) return@LaunchedEffect
                            hung[0] = captures
                            val i = bands.indexOfFirst { (b, _) -> captures.subList(b.from, b.from + b.count).any { it.uri == u } }
                            if (i >= 0) { list.scrollToItem(i); com.lumera.app.os.OsFocus.whenThere(landing) }
                        }
                        CompositionLocalProvider(LocalBringIntoViewSpec provides still) {
                            LazyColumn(
                                state = list,
                                contentPadding = PaddingValues(top = 10.dp, bottom = 92.dp, end = Side),
                                modifier = Modifier.fillMaxSize()
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        val t = 36.dp.toPx()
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
                                    Hung(band, captures, w, Modifier.padding(top = if (i == 0) 0.dp else if (opens) GameGap else FrameGap)) { n, m ->
                                        val c = captures[n]
                                        Frame(
                                            c, lit = c.uri == now.uri, spot = spot,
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
                // (never its screen again as if it were its box, beside the same one on the wall; whole-OS round 64)
                val cover = g?.let { rememberTrueBox(it) }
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
            BasicText(u.on, style = TextStyle(fontFamily = OutfitFamily, fontSize = 13.sp, color = Color.White.copy(alpha = 0.8f)), maxLines = 1)
        }
    }
}

/** A row of the wall: each picture in its own shape, the row in the middle where one alone can't fill it. */
@Composable
private fun Hung(b: WallRow, captures: List<GameCapture.Capture>, w: Dp, modifier: Modifier, frame: @Composable (Int, Modifier) -> Unit) {
    Row(modifier.width(w).height(b.high.dp), horizontalArrangement = Arrangement.spacedBy(FrameGap, Alignment.CenterHorizontally)) {
        for (i in b.from until b.from + b.count) {
            val aspect = CaptureShapes.of(captures[i]).aspect
            // (the last one takes the pixel the others were rounded by)
            frame(i, if (i == b.from + b.count - 1 && b.high < WALL_MOST) Modifier.weight(1f).fillMaxHeight() else Modifier.width((b.high * aspect).dp).fillMaxHeight())
        }
    }
}

/** One picture on the wall: lit whole with a white rim in focus, the others a little under it. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Frame(c: GameCapture.Capture, lit: Boolean, /** Where the one in focus is on the screen. */ spot: Array<androidx.compose.ui.geometry.Rect?>, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val k by animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 160 else 260), label = "frameLit")
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus() }.then(if (lit) Modifier.onGloballyPositioned { spot[0] = it.boundsInWindow() } else Modifier),
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.985f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.05f), contentColor = Color.White, focusedContainerColor = Color.White.copy(alpha = 0.05f), focusedContentColor = Color.White,
            pressedContainerColor = Color.White.copy(alpha = 0.05f), pressedContentColor = Color.White
        )
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val own = CaptureShapes.of(c)
            val pic = rememberHung(c, (constraints.maxWidth / own.w).toInt())
            if (pic != null) HungPicture(pic, own, Modifier.fillMaxSize(), said = "${c.game}, ${captureWhen(LocalContext.current, c.at)}")
            Box(Modifier.fillMaxSize().drawBehind { drawRect(WallNight.copy(alpha = 0.3f * (1f - k))) })
            if (c.clip) ClipMark(c.videoMs, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp))
            // (a dark picture has an edge on the dark wall)
            Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.1f), shape))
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
    /** [scene] in another light, the [n]:th of them: the same place in the game, another time of its day. */
    fun graded(scene: ImageBitmap, n: Int): ImageBitmap = graded(scene.asAndroidBitmap(), n).asImageBitmap()

    fun graded(of: Bitmap, n: Int): Bitmap {
        if (n % 6 == 0) return of
        val soft = if (of.config == Bitmap.Config.HARDWARE) of.copy(Bitmap.Config.ARGB_8888, false) else of
        val out = Bitmap.createBitmap(soft.width, soft.height, Bitmap.Config.ARGB_8888)
        val (r, g, b) = listOf(Triple(1f, 1f, 1f), Triple(1.08f, 0.94f, 0.78f), Triple(0.72f, 0.86f, 1.12f), Triple(1.1f, 0.78f, 0.86f), Triple(0.8f, 1.02f, 0.86f), Triple(0.62f, 0.62f, 0.86f))[n % 6]
        val m = android.graphics.ColorMatrix(floatArrayOf(r, 0f, 0f, 0f, 0f, 0f, g, 0f, 0f, 0f, 0f, 0f, b, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        android.graphics.Canvas(out).drawBitmap(soft, 0f, 0f, android.graphics.Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(m) })
        return out
    }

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
            // (an old game's screen whole, as it is kept: cut into, its score line went; whole-OS round 64)
            val zoom = if (old) 1f else 1f + 0.22f * (n % 4)
            val shape = if (old) 4f / 3f else 16f / 9f
            // (and drawn out to its TV's shape, not cut to it: the NES's squarer screen lost its first and last lines)
            val ch = if (old) h.toFloat() else minOf(h.toFloat(), w / shape) / zoom
            val cw = if (old) w.toFloat() else ch * shape
            // (the first where the character most often stands: from the very left, Cyberpunk's was a yellow wall)
            val x = (w - cw) * (((n * 37 + 72) % 100) / 100f)
            val y = (h - ch) * ((n * 61 % 100) / 100f)
            val to = if (old) android.graphics.Rect(240, 0, 1680, 1080) else android.graphics.Rect(0, 0, 1920, 1080)
            canvas.drawBitmap(graded(p.second, if (old) n else 0), android.graphics.Rect(x.toInt(), y.toInt(), (x + cw).toInt(), (y + ch).toInt()), to, android.graphics.Paint().apply { isFilterBitmap = !old })
            GameCapture.save(context, pic, p.first, System.currentTimeMillis() - day * (i * 3L + n) - 3_600_000L * (n % 5))
            pic.recycle()
            made++
        }
        return made
    }
}
