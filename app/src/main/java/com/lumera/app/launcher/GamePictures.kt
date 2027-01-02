package com.lumera.app.launcher

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.offset
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import com.lumera.app.album.AlbumActivity
import com.lumera.app.album.AlbumRead
import com.lumera.app.album.AlbumStore
import com.lumera.app.album.Photo
import com.lumera.app.os.GameFaces
import com.lumera.app.os.OsAccess
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.SteamArt
import com.lumera.app.overlay.GameCapture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** One picture a game could wear: the one found for it, a screen kept from it, or one of the album's. */
private sealed class Wear(val key: String) {
    data object Found : Wear("found")
    class Kept(val c: GameCapture.Capture) : Wear(c.uri.toString())
    class Mine(val p: Photo) : Wear("album:${p.id}")
    data object Phone : Wear("phone")
    /** A frame that stands empty while it is looked for what goes in it. */
    class Waits(n: Int) : Wear("waits:$n")
}

/**
 * Neon Tokyo OS: a game in a picture of one's own. Its picture (behind it in its channel and on its
 * card) and its cover, each from what the household already has: the screens kept from the game, then
 * the album's photos; a phone sends more. The one in focus stands on the game's own screen at the
 * left before it is chosen; OK puts it on everywhere the game stands, the first card takes it off.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun GamePictures(g: AnyGame, onDone: () -> Unit) {
    val context = LocalContext.current
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var slot by remember { mutableStateOf(GameFaces.Slot.Picture) }
    val album by AlbumStore.photos.collectAsState()
    var kept by remember { mutableStateOf<List<GameCapture.Capture>?>(null) }
    LaunchedEffect(Unit) {
        kept = withContext(Dispatchers.IO) {
            AlbumStore.load(context)
            GameCapture.list(context, 600).filter { GameCapture.key(it.game) == GameCapture.key(g.title) }.take(60)
        }
    }
    // (one kept in the album from this very game would hang here twice)
    val all = remember(kept, album, slot) {
        val k = kept ?: return@remember listOf<Wear>(Wear.Found, Wear.Phone) + List(4) { Wear.Waits(it) }
        val twice = k.mapNotNull { CaptureUse.photoOf(context, it) }.toSet()
        // (large enough to stand there as sharp as it is: nothing of one's own is blown up)
        // (a phone's way in right after the one it came with: last, it stood alone on a row of its own)
        listOf<Wear>(Wear.Found, Wear.Phone) + k.map { Wear.Kept(it) } + album.filter { it.id !in twice && if (slot == GameFaces.Slot.Cover) it.w >= 480 && it.h >= 640 else it.aspect > 1.15f && it.w >= 1280 }.take(200).map { Wear.Mine(it) }
    }
    // What it wears, as last asked for (the work goes on behind)
    val asked = remember { mutableStateMapOf<GameFaces.Slot, String>() }
    GameFaces.changed
    fun worn(s: GameFaces.Slot): String = asked[s] ?: GameFaces.from(context, g.title, s) ?: "found"
    // (none in focus yet: the game as it is now)
    var shown by remember { mutableStateOf<Wear?>(null) }

    fun wear(w: Wear) {
        val s = slot
        if (w is Wear.Phone) { Log.i("GamePictures", "to the album's page"); AlbumActivity.open(context, "photos", add = true); return }
        if (worn(s) == w.key) return
        asked[s] = w.key
        Log.i("GamePictures", "${s.key}: ${w.key.take(24)}")
        // (one after another, and only the last one asked for: two quick ones could end as the first)
        CaptureUse.behind {
            if (asked[s] != w.key) return@behind
            val ok = runCatching { put(context, g, s, w) }.getOrDefault(false)
            main.post {
                if (asked[s] == w.key) asked.remove(s)
                if (!ok) com.lumera.app.os.OsNote.say(context, "Couldn\u2019t use that picture")
            }
        }
    }

    VeilsHome()
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.DisposableEffect(view) {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(0f)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) { rise.animateTo(1f, tween(if (OsAccess.still) 200 else 240, easing = FastOutSlowInEasing)); Log.i("GamePictures", "open ${g.title}") }
        val first = remember { FocusRequester() }
        var landed by remember { mutableStateOf(false) }
        FocusOnceShown(first) { landed }
        Box(Modifier.fillMaxSize().drawBehind { sheetNight(rise.value) }) {
            Row(
                Modifier.fillMaxSize().graphicsLayer { alpha = rise.value; if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx() }
                    .padding(start = Side, top = 44.dp)
            ) {
                Column(Modifier.width(356.dp).fillMaxHeight(), verticalArrangement = Arrangement.Top) {
                    // (the page's name where every page has it, and its picture level with the first of the frames)
                    BasicText(
                        g.title,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = if (g.title.length > 22) 22.sp else 28.sp, lineHeight = 36.sp, color = Color.White),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(36.dp)
                    )
                    Spacer(Modifier.height(24.dp))
                    Preview(g, slot, shown)
                    Spacer(Modifier.height(18.dp))
                    BasicText(
                        when (val w = shown) {
                            Wear.Found -> if (slot == GameFaces.Slot.Picture) "The picture it came with" else "The cover it came with"
                            is Wear.Kept -> "Kept ${captureWhen(context, w.c.at).replaceFirstChar { it.lowercase() }.let { if (it.startsWith("today") || it.startsWith("yesterday")) it else it.replaceFirstChar { ch -> ch.uppercase() } }}"
                            is Wear.Mine -> "From your album"
                            null -> if (slot == GameFaces.Slot.Picture) "Its picture now" else "Its cover now"
                            Wear.Phone -> "Your phone sends it to the album, and it is here when you come back"
                            is Wear.Waits -> ""
                        },
                        style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.76f)), maxLines = 2
                    )
                }
                Spacer(Modifier.width(40.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (s in GameFaces.Slot.entries) SlotPill(if (s == GameFaces.Slot.Picture) "Picture" else "Cover", s == slot) { if (slot != s) { slot = s; shown = null } }
                    }
                    Spacer(Modifier.height(18.dp))
                    val cover = slot == GameFaces.Slot.Cover
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (cover) (if (boxSize(g).let { it.width > it.height * 1.2f }) 3 else if (boxSize(g).let { it.width > it.height * 0.9f }) 4 else 5) else 3),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(start = 4.dp, top = 6.dp, end = Side, bottom = 80.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth().focusGroup()
                    ) {
                        itemsIndexed(all, key = { _, w -> "${slot.key} ${w.key}" }) { i, w ->
                            if (w is Wear.Waits) EmptyFrame(Modifier.fillMaxWidth().aspectRatio(cardShape(g, slot)))
                            else WearCard(
                                g, slot, w, on = worn(slot) == w.key,
                                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                                onFocus = { landed = true; shown = w }
                            ) { wear(w) }
                        }
                        // (nothing of one's own yet: where such pictures come from, on the frames they will hang in)
                        if (kept != null && all.size <= 2) item(key = "none", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            BasicText(
                                "Keep a moment while you play, or add photos to your album, and they hang here too.",
                                style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, lineHeight = 19.sp, color = Color.White.copy(alpha = 0.66f)), modifier = Modifier.padding(top = 10.dp, end = 40.dp)
                            )
                        }
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                if (shown != null) SheetHint("OK", if (shown == Wear.Phone) "Open the album" else if (worn(slot) == shown?.key) "In use" else "Use it")
                SheetHint("Back", "Close")
            }
        }
    }
}

/** [w] made into [g]'s picture or cover: cut to the shape it stands in, round what the photo is of. Not for the main thread. */
private fun put(context: android.content.Context, g: AnyGame, s: GameFaces.Slot, w: Wear): Boolean = when (w) {
    Wear.Found -> { GameFaces.clear(context, g.title, s); true }
    is Wear.Kept -> if (s == GameFaces.Slot.Picture) CaptureUse.toFace(context, w.c, g.title, lent = false) else {
        CaptureUse.picture(context, w.c)?.let { whole -> GameFaces.put(context, g.title, s, CaptureUse.asCover(whole, 780), w.key) } ?: false
    }
    is Wear.Mine -> {
        val shape = if (s == GameFaces.Slot.Picture) 16f / 9f else 2f / 3f
        val tall = if (s == GameFaces.Slot.Cover) 780 else if (g.classic != null) 720 else 1440
        // (a wide photo whole across the cover, over its own colours: cut to one it was a slice of it; visual critic 17)
        if (s == GameFaces.Slot.Cover && w.p.w > w.p.h * WholeFrom) {
            val k = minOf(1f, tall / w.p.w.toFloat())
            AlbumRead.picture(w.p, (w.p.w * k).roundToInt().coerceAtLeast(1), (w.p.h * k).roundToInt().coerceAtLeast(1), shown = false)
                ?.let { GameFaces.put(context, g.title, s, CaptureUse.asCover(it, tall), w.key) } ?: false
        } else {
        // (read no larger than it takes to fill that)
        val k = minOf(1f, maxOf(tall * shape / w.p.w, tall / w.p.h.toFloat()))
        AlbumRead.picture(w.p, (w.p.w * k).roundToInt().coerceAtLeast(1), (w.p.h * k).roundToInt().coerceAtLeast(1), shown = false)
            ?.let { GameFaces.put(context, g.title, s, cut(it, shape, w.p.fx, w.p.fy, tall), w.key) } ?: false
        }
    }
    Wear.Phone, is Wear.Waits -> false
}

/** From how wide (to its height) a photo is worn whole as a cover. */
private const val WholeFrom = 1.15f

/** [whole] cut to [shape] with ([fx], [fy]) as near its middle as the edges let it, no taller than [tall]. */
internal fun cut(whole: Bitmap, shape: Float, fx: Float, fy: Float, tall: Int): Bitmap {
    val w = minOf(whole.width, (whole.height * shape).roundToInt()).coerceAtLeast(1)
    val h = minOf(whole.height, (whole.width / shape).roundToInt()).coerceAtLeast(1)
    val x = (fx * whole.width - w / 2f).roundToInt().coerceIn(0, whole.width - w)
    val y = (fy * whole.height - h * 0.45f).roundToInt().coerceIn(0, whole.height - h)
    val part = Bitmap.createBitmap(whole, x, y, w, h)
    return if (h <= tall) part else Bitmap.createScaledBitmap(part, (tall * shape).roundToInt(), tall, true)
}

/** The picture [w] is, small enough for a card; for [Wear.Found] what was found for the game, whatever it wears. */
@Composable
private fun rememberWear(g: AnyGame, slot: GameFaces.Slot, w: Wear, wide: Int): ImageBitmap? {
    if (w is Wear.Kept) {
        // (as it will be worn: without the black an old console's picture has at its sides)
        val hung = rememberHung(w.c, wide) ?: return null
        return produceState<ImageBitmap?>(null, hung, slot) {
            value = withContext(Dispatchers.Default) {
                runCatching {
                    val b = hung.asAndroidBitmap()
                    CaptureUse.trimmed(if (b.config == Bitmap.Config.HARDWARE) b.copy(Bitmap.Config.ARGB_8888, false) else b, CaptureShapes.of(w.c))
                        .let { if (slot == GameFaces.Slot.Cover) CaptureUse.asCover(it, 540) else it }.asImageBitmap()
                }.getOrDefault(hung)
            }
        }.value
    }
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, slot, w.key) {
        value = null
        value = withContext(Dispatchers.IO) {
            when (w) {
                Wear.Found -> found(context, g, slot)
                is Wear.Mine -> runCatching { android.graphics.BitmapFactory.decodeFile(AlbumStore.thumb(context, w.p).path)?.let { if (slot == GameFaces.Slot.Cover && it.width > it.height * WholeFrom) CaptureUse.asCover(it, 540) else it }?.asImageBitmap() }.getOrNull()
                else -> null
            }
        }
    }.value
}

private fun found(context: android.content.Context, g: AnyGame, slot: GameFaces.Slot): ImageBitmap? {
    val wide = slot == GameFaces.Slot.Picture
    g.classic?.let { return RetroLibrary.found(context, it, wide) }
    val a = SteamArt.cached(context, g.title)
    val f = (if (wide) a?.hero else a?.cover) ?: g.pc?.boxArt.takeIf { !wide } ?: return null
    return runCatching { android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull()
}

/**
 * The game as its channel has it, wearing [w]: the very screen and box that stand there, small. A PC
 * game's picture fills it; its cover, which only stands in the lists, stands there alone.
 */
@Composable
private fun Preview(g: AnyGame, slot: GameFaces.Slot, w: Wear?) {
    val shape = RoundedCornerShape(16.dp)
    val picNow = if (g.classic != null) rememberGameScene(g.classic) else rememberSteamFace(g.title)?.hero
    val coverNow = rememberCover(g)
    val ms = if (OsAccess.still) 0 else 260
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Color(0xFF050A1A)).border(1.dp, Color.White.copy(alpha = 0.16f), shape)
    ) {
        val k = maxWidth / 960.dp
        val boxW = maxWidth * 0.5f
        val boxH = maxHeight * 0.78f
        Crossfade(slot to w, animationSpec = tween(ms), label = "gameWears") { (s, p) ->
            val worn = if (p == null || p == Wear.Phone) null else p
            val pic = if (s == GameFaces.Slot.Picture && worn != null) rememberWear(g, s, worn, 900) ?: picNow.takeIf { worn == Wear.Found } else picNow
            val cover = if (s == GameFaces.Slot.Cover && worn != null) rememberWear(g, s, worn, 480) ?: coverNow.takeIf { worn == Wear.Found } else coverNow
            val light = remember(pic, cover) { (pic ?: cover)?.let(::lightIn) }?.let { com.lumera.app.os.glowOf(it, g.color) } ?: g.color
            Box(Modifier.fillMaxSize().drawBehind {
                drawRect(Color(0xFF050A1A))
                drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.5f), light.copy(alpha = 0.12f), Color.Transparent), center = androidx.compose.ui.geometry.Offset(size.width * 0.7f, size.height * 0.42f), radius = size.width * 0.62f))
            }) {
                if (g.classic == null && s == GameFaces.Slot.Picture) {
                    if (pic != null) Image(pic, null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
                } else if (g.classic == null) {
                    if (cover != null) Image(
                        cover, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.align(Alignment.Center).fillMaxHeight(0.9f).aspectRatio(CoverShape).clip(RoundedCornerShape(8.dp))
                    )
                } else if (s == GameFaces.Slot.Cover) {
                    // (the box is what is chosen here: alone and large, not small beside its screen; whole-OS round 64)
                    if (cover != null) GameBox(cover, light, { -26f }, { 0.5f }, Modifier.align(Alignment.Center).offset(y = (-12).dp).size(boxW, boxH))
                } else Box(
                    // (laid out at the channel's own size and drawn small, so all of it is in its places)
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(960.dp, 540.dp)
                        .graphicsLayer { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
                ) {
                    if (pic != null) GameScreen(pic, light, { 0.5f }, { 1f }, shapeOf(pic, g), Modifier.align(Alignment.TopEnd).padding(end = Side, top = ScreenTop))
                    if (cover != null) GameBox(cover, light, { -26f }, { 0.5f }, Modifier.align(Alignment.TopStart).offset(x = if (pic != null) 404.dp else 500.dp, y = if (pic != null) 176.dp else 84.dp).size(230.dp, 214.dp))
                    ChannelButtons(g, light, Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 86.dp))
                    Column(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 160.dp).width(338.dp)) {
                        BasicText(
                            g.classic.console.name.uppercase(),
                            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 1.4.sp, color = androidx.compose.ui.graphics.lerp(g.color, Color.White, 0.45f)), maxLines = 1
                        )
                        Spacer(Modifier.height(8.dp))
                        val size = when { g.title.length <= 18 -> 42.sp; g.title.length <= 34 -> 35.sp; else -> 28.sp }
                        BasicText(
                            keepLastWord(g.title), style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size * 1.06f, color = Color.White),
                            maxLines = 3, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** The channel's buttons as they stand there now, drawn alone: Start (or Continue) lit, the others at rest. */
@Composable
private fun ChannelButtons(g: AnyGame, light: Color, modifier: Modifier) {
    com.lumera.app.os.RetroLeft.came
    val moments = g.classic?.let(com.lumera.app.os.RetroLeft::knownMoments).orEmpty()
    val goesOn = moments.any { it.slot == com.lumera.app.os.RetroSaveFiles.AUTO }
    val marks = listOfNotNull(Glyph.Play, Glyph.Replay.takeIf { moments.any { it.slot != com.lumera.app.os.RetroSaveFiles.AUTO } }, Glyph.Sliders, Glyph.Note, Glyph.Grid)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for ((i, mark) in marks.withIndex()) Row(
            Modifier.height(48.dp).width(if (i > 0) 48.dp else if (goesOn) 158.dp else 142.dp)
                .drawBehind {
                    val c = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    if (i == 0) drawRoundRect(light.copy(alpha = 0.3f), topLeft = androidx.compose.ui.geometry.Offset(-8.dp.toPx(), -8.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width + 16.dp.toPx(), size.height + 16.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f + 8.dp.toPx()))
                    drawRoundRect(if (i == 0) Color.White else Color(0xFF16233F).copy(alpha = 0.72f), cornerRadius = c)
                },
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            if (i == 0) androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
                val p = androidx.compose.ui.graphics.Path().apply { moveTo(size.width * 0.27f, size.height * 0.17f); lineTo(size.width * 0.84f, size.height * 0.5f); lineTo(size.width * 0.27f, size.height * 0.83f); close() }
                drawPath(p, Color(0xFF0A1222))
                drawPath(p, Color(0xFF0A1222), style = androidx.compose.ui.graphics.drawscope.Stroke(size.width * 0.1f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            } else NeonGlyph(mark, Color.White, Modifier.size(22.dp), plain = true)
            if (i == 0) BasicText(if (goesOn) "Continue" else "Start", style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = Color(0xFF0A1222)), modifier = Modifier.padding(start = 9.dp))
        }
    }
}

/** The shape a card has: what it is a picture for. */
private fun cardShape(g: AnyGame, slot: GameFaces.Slot): Float =
    if (slot == GameFaces.Slot.Cover) boxSize(g).let { it.width / it.height } else if (g.classic != null) 4f / 3f else 16f / 9f

/** A frame with nothing in it yet. */
@Composable
private fun EmptyFrame(modifier: Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(modifier.clip(shape).background(Color.White.copy(alpha = 0.05f)).border(1.dp, Color.White.copy(alpha = 0.1f), shape))
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WearCard(g: AnyGame, slot: GameFaces.Slot, w: Wear, on: Boolean, modifier: Modifier, onFocus: () -> Unit, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    val pic = if (w == Wear.Phone) null else rememberWear(g, slot, w, 480)
    // (its frame hangs there from the first, and its picture comes up in it; whole-OS round 71)
    val bare = pic == null && w !is Wear.Phone && w != Wear.Found
    val come by animateFloatAsState(if (bare) 0f else 1f, tween(if (OsAccess.still) 0 else 200), label = "wearComes")
    var focused by remember { mutableStateOf(false) }
    val k by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 140 else 200), label = "wearLit")
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().aspectRatio(cardShape(g, slot)).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (OsAccess.still) 1f else 1.04f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.06f), contentColor = Color.White, focusedContainerColor = Color.White.copy(alpha = 0.06f), focusedContentColor = Color.White,
            pressedContainerColor = Color.White.copy(alpha = 0.06f), pressedContentColor = Color.White
        )
    ) {
        Box(Modifier.fillMaxSize()) {
            // (an old console's screen whole, in the shape its TV gave it)
            if (pic != null) Image(pic, null, contentScale = if (slot == GameFaces.Slot.Picture && g.classic != null && pic.width / pic.height.toFloat() in 1.05f..1.45f) ContentScale.FillBounds else ContentScale.Crop, filterQuality = pixelsOf(pic), modifier = Modifier.fillMaxSize().graphicsLayer { alpha = come })
            else if (w == Wear.Phone || w == Wear.Found) Column(Modifier.align(Alignment.Center).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                NeonGlyph(if (w == Wear.Phone) Glyph.Phone else Glyph.Picture, Color.White.copy(alpha = 0.9f), Modifier.size(24.dp), plain = true)
                Spacer(Modifier.height(8.dp))
                BasicText(if (w == Wear.Phone) "From a phone" else "Original", style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.5.sp, lineHeight = 16.sp, color = Color.White.copy(alpha = 0.86f), textAlign = TextAlign.Center), maxLines = 2)
            }
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF040914).copy(alpha = 0.2f * (1f - k))) })
            // (the first card's name on it: a picture among pictures did not say it was the way back)
            if (w == Wear.Found && pic != null) Box(Modifier.align(Alignment.BottomStart).padding(7.dp).clip(RoundedCornerShape(50)).background(Color(0xB8040914)).padding(horizontal = 9.dp, vertical = 3.dp)) {
                BasicText("Original", style = TextStyle(fontFamily = OutfitFamily, fontSize = 11.5.sp, color = Color.White), maxLines = 1)
            }
            if (on) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(22.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                NeonGlyph(Glyph.Check, Color(0xFF0B66C2), Modifier.size(14.dp), plain = true)
            }
            if (w == Wear.Phone || bare) Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = if (bare) 0.1f else 0.2f), shape))
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = k }.border(2.5.dp, Color.White, shape))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SlotPill(label: String, chosen: Boolean, onFocus: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onFocus,
        modifier = Modifier.height(34.dp).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() },
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(50)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (chosen) OsChosen.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f), contentColor = Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color(0xFF0A1022), pressedContainerColor = Color.White, pressedContentColor = Color(0xFF0A1022)
        )
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            BasicText(label, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = if (focused) Color(0xFF0A1022) else Color.White.copy(alpha = if (chosen) 1f else 0.72f)), maxLines = 1)
        }
    }
}
