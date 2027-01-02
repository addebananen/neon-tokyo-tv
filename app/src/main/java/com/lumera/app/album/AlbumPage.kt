package com.lumera.app.album

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.viewinterop.AndroidView
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.OsNameSheet
import com.lumera.app.launcher.SheetHint
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsNote
import com.lumera.app.os.noWidow
import com.lumera.app.os.osClock
import com.lumera.app.os.osDate
import com.lumera.app.remote_input.AlbumUploadServer
import com.lumera.app.remote_input.ServerInfo
import com.lumera.app.ui.profiles.qrCode
import com.lumera.app.launcher.OutfitFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

private val Night = Color(0xFF040914)

private fun words(size: Float, alpha: Float = 1f, line: Float = 0f) = TextStyle(
    fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = size.sp, color = Color.White.copy(alpha = alpha),
    lineHeight = if (line > 0f) line.sp else androidx.compose.ui.unit.TextUnit.Unspecified
)

/** The album's page: the show on a screen in it, the words beside that and the shelf at its foot, or the table where a phone's pictures land. */
@Composable
internal fun AlbumPage(ui: AlbumUi) {
    val photos by AlbumStore.photos.collectAsState()
    val setup by AlbumStore.setup.collectAsState()
    val context = LocalContext.current.applicationContext
    LaunchedEffect(photos) { ui.settle() }
    Follow(ui)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ ui.surface }, Modifier.fillMaxSize())
        val rise = remember { Animatable(0f) }
        val up = !ui.away && !ui.adding && (photos.isNotEmpty() || ui.removed != null)
        LaunchedEffect(up) { rise.animateTo(if (up) 1f else 0f, tween(if (up) 240 else 200, easing = LinearOutSlowInEasing)) }
        LaunchedEffect(ui.away) { ui.surface.page(!ui.away) }
        LaunchedEffect(ui.touched, ui.away, ui.tab, ui.row, ui.adding, ui.restAfter) { if (!ui.away && !ui.adding) { delay(ui.restAfter * 1000L); ui.rest() } }
        if (rise.value > 0.001f || up) Shelf(ui, photos, setup) { rise.value }
        HomeOver(ui)
        if (ui.adding) Adding(ui, photos.size)
        // A line of one's own on it, with the remote or the phone's keyboard
        ui.writing?.let { p ->
            OsNameSheet(
                title = "Write on it", initial = p.words.orEmpty(), face = null, maxLength = AlbumStore.WORDS, extra = ".,!?:0123456789", mark = Glyph.Pencil, night = true, words = true, blank = true,
                onTv = { said -> Written(p, said) },
                onDone = { AlbumStore.write(context, p, it); ui.writing = null }, onClose = { ui.writing = null }
            )
        }
    }
}

/** What the show behind plays, once the focus rests: the view on its card, or the picture in focus by itself. */
@Composable
private fun Follow(ui: AlbumUi) {
    // (one just taken out stays up beside the words that say so)
    val photo = if (ui.tab == AlbumUi.Tab.Photos) ui.removed ?: ui.photo else null
    val view = when (ui.tab) {
        AlbumUi.Tab.View -> AlbumView.entries[ui.viewAt]
        // (what is set is seen as it is set, in a view it is of)
        AlbumUi.Tab.Details -> AlbumStore.setup.value.view.let { if (ui.row == AlbumUi.Row.Cards) AlbumUi.Detail.entries[ui.detailAt].seenIn(it, ui.photos.size) else it }
        else -> AlbumStore.setup.value.view
    }
    LaunchedEffect(ui.tab, view, photo?.id, ui.away, ui.adding) {
        if (ui.away || ui.adding) return@LaunchedEffect
        // (and the one the next Right would ask for is read meanwhile)
        if (photo != null) { delay(260); ui.surface.pin(photo, if (ui.removed != null) null else ui.shelf.order.getOrNull(ui.photoAt)) }
        else { delay(350); ui.surface.pin(null); ui.surface.choose(view) }
    }
}

@Composable
private fun BoxScope.Shelf(ui: AlbumUi, photos: List<Photo>, setup: AlbumSetup, rise: () -> Float) {
    // (looked at again as somebody writes on one)
    AlbumStore.written.collectAsState().value
    val said = said(ui, photos, setup)
    // The tabs, and under them the words, beside the screen the show plays on ([AlbumStage.SCREEN]): nothing is written over a picture
    Column(
        Modifier.align(Alignment.TopStart).graphicsLayer { alpha = rise(); translationX = (1f - rise()) * -28.dp.toPx() }
            .padding(start = 52.dp, top = 28.dp).width(316.dp).height((540f * (AlbumStage.SCREEN[3] - AlbumStage.SCREEN[1])).dp)
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.06f)).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(50)).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AlbumUi.Tab.entries.forEach { t -> TabWord(t.title, if (t == AlbumUi.Tab.Photos) "${photos.size}" else null, open = t == ui.tab, lit = t == ui.tab && ui.row == AlbumUi.Row.Tabs) }
        }
        Spacer(Modifier.weight(1f))
        Column(Modifier.padding(start = 4.dp).width(290.dp)) {
            BasicText(said.name, style = words(29f, 1f, 33f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                said.tags.forEachIndexed { i, tag ->
                    val on = i == said.on
                    BasicText(tag, style = words(10.5f, if (said.on >= 0 && !on) 0.66f else 0.86f).let { if (on) it.copy(color = Color(0xFF0A1530)) else it }, maxLines = 1, softWrap = false, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = if (on) 0.9f else 0.11f)).padding(horizontal = 9.dp, vertical = 3.dp))
                }
            }
            Spacer(Modifier.height(11.dp))
            // (room for four lines kept, so the name stands still from card to card)
            BasicText(said.blurb.noWidow(), style = words(13.5f, 0.74f, 19f), minLines = 4, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
    Column(
        Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .graphicsLayer { alpha = rise(); translationY = (1f - rise()) * 60.dp.toPx() }
            .padding(bottom = 24.dp)
    ) {
        // (room for the cards' names whole, whatever the letters' own height: they stood cut at the foot, run 958)
        Box(Modifier.height(164.dp).fillMaxWidth()) {
            // What can be done with a picture takes the row's place while it is asked
            val asked = ui.row == AlbumUi.Row.Actions
            val a by animateFloatAsState(if (asked) 1f else 0f, tween(200), label = "albumActions")
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - a; translationY = a * 14.dp.toPx() }) {
                key(ui.tab) {
                    when (ui.tab) {
                        AlbumUi.Tab.View -> Views(ui, photos)
                        AlbumUi.Tab.Photos -> Pictures(ui)
                        AlbumUi.Tab.Details -> Details(ui, setup)
                    }
                }
            }
            if (a > 0.01f) {
                // (seven of them are more than the screen is wide: the row goes along with the focus)
                val acts = ui.acts()
                val state = rememberLazyListState()
                Keep(state, ui.actAt)
                LazyRow(
                    state = state, userScrollEnabled = false, contentPadding = PaddingValues(horizontal = 56.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = a; translationY = (1f - a) * -14.dp.toPx() }
                ) { items(acts.size, key = { acts[it] }) { ActButton(acts[it], asked && it == ui.actAt) } }
            }
        }
        Row(Modifier.padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            said.hints.forEach { (k, what) -> SheetHint(k, what) }
        }
    }
}

private class Said(val name: String, val tags: List<String>, val blurb: String, val hints: List<Pair<String, String>>, /** Which of the tags it is now, where they are what it can be. */ val on: Int = -1)

private var manyOf: List<Photo>? = null
private var manyAre = 0
/** How many the show has of [photos], each burst being one; worked out once for an album. */
private fun many(photos: List<Photo>): Int { if (photos !== manyOf) { manyAre = AlbumDeck.many(photos); manyOf = photos }; return manyAre }

private var daylessOf: List<Photo>? = null
private var daylessIs = false
/** Whether nothing in [photos] tells when it was taken. */
private fun dayless(photos: List<Photo>): Boolean { if (photos !== daylessOf) { daylessIs = photos.none { it.taken > 0L }; daylessOf = photos }; return daylessIs }

/** The words over the shelf for what has the focus. */
private fun said(ui: AlbumUi, photos: List<Photo>, setup: AlbumSetup): Said = when (ui.tab) {
    AlbumUi.Tab.View -> {
        val v = AlbumView.entries[ui.viewAt]
        val short = many(photos) < v.least
        val used = ui.inUse(v)
        Said(
            v.title,
            (if (short) listOf("From ${v.least} pictures") else v.tags) + (if (used) listOf("Screensaver now") else emptyList()),
            if (v == AlbumView.Day && !short && dayless(photos)) "These pictures carry no dates. Until some of them do, each is shown whole, one at a time."
            else if (short) "It takes ${v.least} pictures to fill this one. Until then each is shown whole, one at a time." else v.blurb,
            listOf("OK" to (if (used) "Watch it" else "Use as the screensaver"), "Hold OK" to "Watch it", "Back" to "Close").let { if (used) it - it[1] else it }
        )
    }
    AlbumUi.Tab.Photos -> {
        val p = ui.photo
        val gone = ui.removed
        when {
            gone != null && ui.row == AlbumUi.Row.Actions -> Said("Taken out", listOf("Your phone\u2019s copy isn\u2019t touched"), "The picture is gone from the album and the screensaver.", listOf("OK" to "Put it back", "Back" to "Leave it out"))
            p == null -> Said("Add from your phone", if (ui.left > 0) listOf("${ui.left} on the way") else listOf("Full resolution", "Stays on the box"), "Scan a code and pick as many as you like. They arrive exactly as you took them.", listOf("OK" to "Show the code", "Back" to "Close"))
            else -> {
                val whole = AlbumWallpaper.fills(p)
                Said(
                    p.words ?: p.from ?: if (p.taken > 0L) AlbumUi.DAY.format(Date(p.taken)) else "Picture ${ui.photoAt}",
                    (if (p.from != null && p.taken > 0L) listOf("Kept ${AlbumUi.DAY.format(Date(p.taken))}") else if (p.words != null && p.taken > 0L) listOf(AlbumUi.DAY.format(Date(p.taken))) else emptyList()) + listOf("${p.w} \u00D7 ${p.h}", if (whole) "Fills the screen" else if (p.upright) "Upright" else "Its real size") + (if (p.id == ui.worn) listOf("On Home") else emptyList()),
                    when (if (ui.row == AlbumUi.Row.Actions) ui.acts().getOrNull(ui.actAt) else null) {
                        AlbumUi.Act.Home -> "See it behind Home first. It stands where Home hides the least of it, and the arrows move it."
                        AlbumUi.Act.Pair -> "Home filled by two upright pictures, this one and one from about the same time. The arrows find another."
                        AlbumUi.Act.Move -> "Where it stands behind Home, and how near."
                        AlbumUi.Act.Daily -> "Another picture from the album behind Home every morning, these very days in earlier years first."
                        AlbumUi.Act.Down -> "Home gets its own wallpaper back. The picture stays in the album."
                        AlbumUi.Act.Look -> "The whole box in the colours of this picture: Home, its icons, its clock and its light. Your other looks stay in Themes."
                        AlbumUi.Act.Words -> if (p.words == null) "A few words of your own: who it is, or where. They stand on its white edge, by hand." else "Change what is written on it, or rub it out."
                        AlbumUi.Act.Remove -> "Gone from the album and the screensaver. The copy on your phone isn\u2019t touched."
                        else -> if (whole) "It has the pixels for the whole screen, and fills it as sharp as the screen can be."
                        else if (p.w < 3840 && p.h < 2160) "Shown pixel for pixel, never enlarged. What is around it takes its light."
                        else "Shown whole, never enlarged. What is around it takes its light."
                    },
                    if (ui.row == AlbumUi.Row.Actions) listOf("OK" to (ui.acts().getOrNull(ui.actAt)?.title ?: "Choose"), "Back" to "Back to the pictures") else listOf("OK" to "What to do with it", "Hold OK" to "See it alone", "Play" to "Watch the album", "Back" to "Close")
                )
            }
        }
    }
    AlbumUi.Tab.Details -> {
        val d = AlbumUi.Detail.entries[ui.detailAt]
        d.choices(setup).let { (all, on) -> Said(d.title, all, if (d == AlbumUi.Detail.Mix) mixed(setup) else if (d == AlbumUi.Detail.Many && setup.many == AlbumMany.Many && photos.size < 48) "How many pictures stand together. Rivers has more of them too, from 48 pictures." else d.blurb, listOf("OK" to "Change it", "Play" to "Watch it", "Back" to "Close"), on) }
    }
}

/** What the mix goes through as it is set, by name. */
private fun mixed(setup: AlbumSetup): String {
    val of = AlbumView.round.filter { it in setup.mix }
    return if (of.size == AlbumView.round.size) "A Little of Each goes through every view there is." else "A Little of Each goes through " + of.dropLast(1).joinToString { it.title } + " and " + of.last().title + "."
}

@Composable
private fun TabWord(title: String, count: String?, open: Boolean, lit: Boolean) {
    val k by animateFloatAsState(if (lit) 1f else 0f, tween(140), label = "albumTab")
    val o by animateFloatAsState(if (open) 1f else 0f, tween(200), label = "albumTabOpen")
    Box(Modifier.clip(RoundedCornerShape(50)).background(lerp(Color.White.copy(alpha = 0.16f * o), Color.White.copy(alpha = 0.92f), k)).padding(horizontal = 14.dp, vertical = 5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val ink = lerp(Color.White.copy(alpha = 0.72f + 0.28f * o), Color(0xFF0A1530), k)
            BasicText(title, style = words(13f).copy(color = ink))
            if (count != null) BasicText(count, style = words(13f).copy(color = ink.copy(alpha = ink.alpha * 0.55f)))
        }
    }
}

/** Keeps the card at [at] whole on the screen, a card's step at a time. */
@Composable
private fun Keep(state: LazyListState, at: Int) {
    val density = LocalDensity.current
    LaunchedEffect(at) {
        val margin = with(density) { 56.dp.toPx() }
        val here = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at }
        if (here == null) { state.scrollToItem(at); return@LaunchedEffect }
        val wide = state.layoutInfo.viewportSize.width
        // (offsets count from the first card's own place, a margin in from the edge)
        val x = here.offset.toFloat()
        val by = if (x < 0f) x else if (x + here.size > wide - 2 * margin) x + here.size - (wide - 2 * margin) else 0f
        if (by != 0f) state.animateScrollBy(by, spring(dampingRatio = 1f, stiffness = 380f))
    }
}

@Composable
private fun CardRow(at: Int, count: Int, name: (Int) -> Any, card: @Composable (Int) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (at - 2).coerceAtLeast(0))
    Keep(state, at)
    LazyRow(
        state = state, userScrollEnabled = false,
        // (cards past either edge melt away there)
        modifier = Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            val m = 56.dp.toPx()
            if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.62f to Color.Transparent, 0.9f to Color.Black, startX = 0f, endX = m), blendMode = BlendMode.DstIn, size = Size(m, size.height))
            if (state.canScrollForward) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - m * 1.2f, endX = size.width), blendMode = BlendMode.DstIn, topLeft = Offset(size.width - m * 1.2f, 0f), size = Size(m * 1.2f, size.height))
        },
        contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) { items(count, key = { name(it) }) { card(it) } }
}

/** A card as the theme picker's: lifted and ringed in white in focus, the others a step back. */
@Composable
private fun Card(label: String?, lit: Boolean, wide: Dp = 178.dp, high: Dp = 100.dp, more: Float = 0.1f, inUse: Boolean = false, ground: Color = Color(0xFF0A1424), down: Boolean = false, /** What it is set to: the card comes forward round it, and the words stand still. */ set: String? = null, picture: @Composable BoxScope.() -> Unit) {
    val k by animateFloatAsState(if (lit) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 420f), label = "albumCard")
    val dip by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 60 else 160), label = "albumPress")
    val shape = RoundedCornerShape(13.dp)
    Column {
        Box(Modifier.size(wide, high)) {
        Box(
            Modifier.size(wide, high)
                .graphicsLayer { val s = (1f + more * k) * (1f - 0.05f * dip); scaleX = s; scaleY = s; shadowElevation = 18.dp.toPx() * k; this.shape = shape; clip = true }
                .background(ground)
        ) {
            picture()
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.32f * (1f - k) }.background(Night))
            Box(Modifier.fillMaxSize().drawBehind {
                if (k > 0.01f) {
                    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f * k), 0.45f to Color.Transparent))
                    val w = 2.dp.toPx()
                    drawRoundRect(Color.White.copy(alpha = 0.95f * k.coerceIn(0f, 1f)), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(13.dp.toPx() - w / 2), style = Stroke(w))
                }
            })
            if (inUse) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(18.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                NeonGlyph(Glyph.Check, Color(0xFF0A1530), Modifier.size(13.dp), plain = true)
            }
        }
        if (set != null) BasicText(set, style = words(19f, 0.78f + 0.22f * k.coerceIn(0f, 1f)), modifier = Modifier.align(Alignment.BottomStart).padding(start = 13.dp, bottom = 10.dp))
        }
        if (label != null) {
            Spacer(Modifier.height(9.dp))
            BasicText(label, style = words(11.5f, 0.7f + 0.3f * k), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(wide))
        }
    }
}

@Composable
private fun Views(ui: AlbumUi, photos: List<Photo>) {
    val app = LocalContext.current.applicationContext
    CardRow(ui.viewAt, AlbumView.entries.size, { AlbumView.entries[it].key }) { i ->
        val v = AlbumView.entries[i]
        val set by AlbumStore.setup.collectAsState()
        val picture by produceState(AlbumCards.ready(v, photos)?.asImageBitmap(), photos, set.many, set.frames) {
            // (not while pictures are still landing: one drawing for the album as it ends up)
            if (value != null) delay(400)
            value = withContext(Dispatchers.Default) { AlbumCards.card(app, v, photos) }?.asImageBitmap() ?: value
        }
        Card(v.title, ui.row == AlbumUi.Row.Cards && ui.viewAt == i, inUse = ui.inUse(v), down = ui.pressed && ui.viewAt == i) { Arriving(picture) }
    }
}

/** A picture that comes up softly when it wasn't there from the start. */
@Composable
private fun Arriving(picture: ImageBitmap?) {
    val late = remember { picture == null }
    val a by animateFloatAsState(if (picture != null) 1f else 0f, tween(if (late) 220 else 0), label = "albumArrive")
    if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (late) a else 1f })
}

/** The shelf's small pictures; as many are kept as a few screens of the row show. */
private object SmallPictures {
    private val kept = object : LruCache<String, ImageBitmap>(40 * 1024) { override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024 }.let(com.lumera.app.os.OsMemory::keep)
    fun ready(p: Photo): ImageBitmap? = kept.get(p.id)
    fun read(context: android.content.Context, p: Photo): ImageBitmap? = kept.get(p.id)
        ?: (BitmapFactory.decodeFile(AlbumStore.thumb(context, p).path) ?: AlbumRead.picture(p, (p.w * 368f / p.h).roundToInt().coerceAtLeast(1), 368, shown = false))
            ?.let { b: Bitmap -> b.prepareToDraw(); b.asImageBitmap().also { kept.put(p.id, it) } }
}

@Composable
private fun smallPicture(p: Photo): ImageBitmap? {
    val app = LocalContext.current.applicationContext
    val picture by produceState(SmallPictures.ready(p), p.id) { value = SmallPictures.ready(p); if (value == null) value = withContext(Dispatchers.IO) { runCatching { SmallPictures.read(app, p) }.getOrNull() } }
    return picture
}

/** The album along the shelf ([AlbumShelf]): Add from phone, then every month with its name over it. */
@Composable
private fun Pictures(ui: AlbumUi) {
    val shelf = ui.shelf
    val on = ui.row != AlbumUi.Row.Tabs
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = maxWidth.value
        val room = screen - 2 * EDGE
        /** How far along the shelf is for the one at [at] to stand whole, with a bit of the ones beside it. */
        fun scrollFor(at: Int, from: Float): Float {
            val s = shelf.spots.getOrNull(at - 1) ?: return 0f
            val peek = 54f
            val to = when {
                // (the first ones stand with Add from phone in sight)
                s.x + s.wide < room * 0.6f -> 0f
                s.x - peek < from -> s.x - peek
                s.x + s.wide + peek > from + room -> s.x + s.wide + peek - room
                else -> from
            }
            return to.coerceIn(0f, (shelf.long - room).coerceAtLeast(0f))
        }
        val along = remember { Animatable(scrollFor(ui.photoAt, 0f)) }
        LaunchedEffect(ui.photoAt, shelf) {
            val to = scrollFor(ui.photoAt, along.targetValue)
            if (OsAccess.still) along.snapTo(to) else if (to != along.value) along.animateTo(to, spring(dampingRatio = 1f, stiffness = 380f))
        }
        // (only what is near the screen is there at all, looked over every third of a screen)
        val stretch by remember { derivedStateOf { (along.value / 320f).toInt() } }
        val from = stretch * 320f - 260f
        val to = stretch * 320f + 320f + screen + 200f
        Box(
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                val m = EDGE.dp.toPx()
                if (along.value > 1f) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.4f to Color.Transparent, 0.95f to Color.Black, startX = 0f, endX = m), blendMode = BlendMode.DstIn, size = Size(m, size.height))
                if (along.value < shelf.long - room - 1f) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - m * 1.2f, endX = size.width), blendMode = BlendMode.DstIn, topLeft = Offset(size.width - m * 1.2f, 0f), size = Size(m * 1.2f, size.height))
            }
        ) {
            fun Modifier.stand(x: Float, y: Float) = graphicsLayer { translationX = (EDGE + x - along.value).dp.toPx(); translationY = y.dp.toPx() }
            val whole = shelf.whole
            if (from < AlbumShelf.ADD) Box(Modifier.stand(0f, TOP)) {
                Card(null, on && ui.photoAt == 0, AlbumShelf.ADD.dp, whole.dp) {
                    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF24417A), Color(0xFF6A2B7E)))))
                    NeonGlyph(Glyph.Phone, Color.White, Modifier.align(Alignment.Center).offset(y = (-9).dp).size(34.dp), plain = true)
                    BasicText("Add from phone", style = words(11.5f), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 11.dp))
                }
            }
            shelf.groups.forEach { g ->
                if (g.title.isNotEmpty() && g.x + g.wide > from && g.x < to) key("g" + g.title) {
                    // (a long month keeps its name in sight until it has gone by)
                    BasicText(g.title, style = words(11.5f, 0.72f), maxLines = 1, softWrap = false, modifier = Modifier.graphicsLayer {
                        val x = along.value.coerceAtMost(g.x + g.wide - size.width / density).coerceAtLeast(g.x)
                        translationX = (EDGE + x - along.value).dp.toPx()
                    })
                }
            }
            shelf.spots.forEachIndexed { i, s ->
                val lit = on && ui.photoAt == i + 1
                if (lit || (s.x + s.wide > from && s.x < to)) key(s.photo.id) {
                    // (in its own shape: nothing of it is cut on the shelf either)
                    Box(Modifier.zIndex(if (lit) 1f else 0f).stand(s.x, TOP + s.row * (shelf.high + AlbumShelf.GAP))) {
                        Card(null, lit, s.wide.dp, (if (s.tall) shelf.whole else shelf.high).dp, more = if (shelf.rows == 2 && !s.tall) 0.13f else 0.1f, inUse = s.photo.id == ui.worn, ground = Color(s.photo.tone or 0xFF000000.toInt()), down = lit && ui.pressed) { Arriving(smallPicture(s.photo)) }
                    }
                }
            }
        }
    }
}

private const val EDGE = 56f
private const val TOP = 24f

/** Home itself over the picture being put there: where its clock, its rows and its buttons will lie. */
@Composable
private fun BoxScope.HomeOver(ui: AlbumUi) {
    val shown = ui.placing != null
    val a = remember { Animatable(0f) }
    LaunchedEffect(shown) { a.animateTo(if (shown) 1f else 0f, tween(if (shown) 240 else 160)) }
    if (!shown && a.value < 0.001f) return
    val context = LocalContext.current
    val clock by produceState(osClock(context)) { while (true) { delay(5_000); value = osClock(context) } }
    val tabs = AlbumWallpaper.homeTabs * 540f
    val today = remember { SimpleDateFormat("EEEE d MMMM", Locale.ENGLISH).format(Date()).uppercase(Locale.ENGLISH) }
    // (what it said stays while it goes)
    var last by remember { mutableStateOf(ui.placing to ui.place) }
    val now = if (shown) ui.placing to ui.place else last
    SideEffect { if (shown) last = now }
    // (the panes of Home that have somebody's face behind them: said while it is being put there, not found out afterwards)
    val panes = remember(tabs) { homePanes(tabs) }
    val heads = now.first?.let { p -> now.second?.let { at -> AlbumWallpaper.heads(p, at) } }.orEmpty()
    fun over(p: FloatArray, f: FloatArray): Boolean {
        val x = (f[0] * 960f).coerceIn(p[0], p[0] + p[2]) - f[0] * 960f
        val y = (f[1] * 540f).coerceIn(p[1], p[1] + p[3]) - f[1] * 540f
        return (x / (f[2] * 960f)).let { it * it } + (y / (f[3] * 540f)).let { it * it } < 0.7f
    }
    val hides = panes.map { p -> heads.any { over(p, it) } }
    val hidden = heads.count { f -> panes.any { over(it, f) } }
    // (the time and the date over somebody's face are read on it)
    val clocked = hidden == 0 && heads.any { over(CLOCK, it) }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = a.value }.drawBehind {
            // (the night Home lays over any picture, so it is judged as it will be seen)
            drawRect(Brush.verticalGradient(0f to Night.copy(alpha = 0.34f), 0.45f to Night.copy(alpha = 0.22f), 1f to Night.copy(alpha = 0.62f)))
            val glass = Color.White.copy(alpha = 0.10f)
            val edge = Color.White.copy(alpha = 0.42f)
            val line = Stroke(1.dp.toPx())
            // (where Home's own rows stand now: with widgets under them they lie higher)
            panes.forEachIndexed { i, (x, y, w, h, round) ->
                val r = CornerRadius(round.dp.toPx())
                val o = Offset(x.dp.toPx(), y.dp.toPx())
                val s = Size(w.dp.toPx(), h.dp.toPx())
                drawRoundRect(glass, o, s, r)
                if (hides[i]) { drawRoundRect(Sun.copy(alpha = 0.16f), o, s, r); drawRoundRect(Sun, o, s, r, style = Stroke(1.8f.dp.toPx())) } else drawRoundRect(edge, o, s, r, style = line)
            }
        }
    ) {
        BasicText(clock, style = words(46f), modifier = Modifier.offset(56.dp, 30.dp))
        BasicText(today, style = words(13f, 0.78f).copy(letterSpacing = 0.6.sp), modifier = Modifier.offset(56.dp, 86.dp))
        // (and what Home says of a picture of these very days)
        now.first?.let { p -> AlbumDeck.memory(p.taken, System.currentTimeMillis())?.takeIf { said -> now.second?.beside.let { m -> m == null || AlbumDeck.memory(m.taken, System.currentTimeMillis()) == said } } }?.takeIf { AlbumStore.setup.value.dates }?.let { MemoryWords(it, null, Modifier.align(Alignment.TopEnd).padding(end = 55.dp).offset(y = (tabs + 4f).dp)) }
        listOf("Home" to 68, "All apps" to 135, "Games" to 214, "Inputs" to 288).forEach { (t, x) -> BasicText(t, style = words(13.5f, 0.85f), modifier = Modifier.offset(x.dp, (tabs + 4f).dp)) }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp).clip(RoundedCornerShape(50)).background(Color(0xD0060C1C)).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(50)).padding(horizontal = 20.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            val (photo, place) = now
            // (each size is looked for over all of Home: once for a picture and what is known of it, not at every step of a held arrow)
            val sizes = remember(photo, photo?.finder) { photo?.let { AlbumWallpaper.sizes(it) }.orEmpty() }
            val own = remember(photo, photo?.finder) { photo?.let { AlbumWallpaper.placed(it) } }
            BasicText(if (photo != null && place != null) (place.beside?.let { AlbumWallpaper.together(photo, it) } ?: sizeOf(photo, place.k, sizes, own)) else "", style = words(13f))
            // (a cat is somebody too, and a button of Home's hides as much as a tile)
            if (hidden > 0 || clocked) BasicText(if (clocked) "Somebody is behind the clock" else if (hidden == 1) "Somebody is behind a tile" else "$hidden of them are behind tiles", style = words(13f).copy(color = Sun))
            if (place?.beside != null) { if (ui.mates.size > 1) SheetHint("Left, right", "Another beside it"); SheetHint("Up, down", "Move it") }
            else if (photo != null && remember(photo, photo.finder) { AlbumWallpaper.moves(photo) }) SheetHint("Arrows", "Move it")
            if (place?.beside != null) SheetHint("Hold OK", "This one alone") else if (sizes.size > 1) SheetHint("Hold OK", "Size")
            SheetHint("OK", "Put it there")
            SheetHint("Back", "Cancel")
        }
    }
}

/** Home's tiles, widgets and round buttons, its tabs at [tabs]: each from where, how large and how round, as the page counts. */
private fun homePanes(tabs: Float): List<FloatArray> = buildList {
    fun pane(x: Float, y: Float, w: Float, h: Float, round: Float) = add(floatArrayOf(x, y, w, h, round))
    pane(49f, tabs + 66f, 170f, 108f, 17f)
    for (i in 1..4) pane(56f + 173f * i, tabs + 70f, 157f, 100f, 15f)
    pane(55f, tabs, 63f, 26f, 13f)
    if (tabs < 262f) { pane(55f, tabs + 205f, 417f, 84f, 15f); pane(488f, tabs + 205f, 201f, 84f, 15f); pane(704f, tabs + 205f, 201f, 84f, 15f) }
    pane(741f, 36f, 32f, 32f, 16f)
    for (i in 0..2) pane(781f + 44f * i, 36f, 36f, 32f, 16f)
}

private val CLOCK = floatArrayOf(56f, 38f, 170f, 62f)

/** What wants looking at, as warm as a lamp. */
private val Sun = Color(0xFFFFC46B)

/** The size it stands in, in words. */
private fun sizeOf(p: Photo, k: Float, sizes: List<Float>, own: AlbumWallpaper.Place?): String = when {
    k > 0.995f -> "Every pixel its own"
    k <= sizes.first() * 1.01f -> "The whole picture"
    own != null && k == own.k -> if (AlbumWallpaper.fills(p) && p.w * k >= AlbumWallpaper.W * 0.99f && p.h * k >= AlbumWallpaper.H * 0.99f) "Fills the screen" else "Everyone in sight".takeIf { p.heads != null && AlbumWallpaper.clear(p, own) } ?: "Shows the most of it"
    else -> "Nearer"
}

@Composable
private fun Details(ui: AlbumUi, setup: AlbumSetup) {
    val mine = rememberOwn(ui.photos)
    val own = remember(mine) { mine.map { it.small } }
    val context = LocalContext.current
    CardRow(ui.detailAt, AlbumUi.Detail.entries.size, { it }) { i ->
        val d = AlbumUi.Detail.entries[i]
        Card(d.title, ui.row == AlbumUi.Row.Cards && ui.detailAt == i, set = d.value(setup)) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF14233F), Color(0xFF0C162A)))))
            // (what each is set to, seen on one's own pictures, not a sign for it)
            when (d) {
                AlbumUi.Detail.Clock, AlbumUi.Detail.Daily -> {
                    val on = d != AlbumUi.Detail.Daily || setup.daily
                    if (on) (if (d == AlbumUi.Detail.Clock) own.getOrNull(1) ?: own.firstOrNull() else own.firstOrNull())?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Box(Modifier.fillMaxSize().drawBehind {
                        drawRect(Brush.verticalGradient(0f to Night.copy(alpha = 0.25f), 0.45f to Night.copy(alpha = 0.1f), 1f to Night.copy(alpha = 0.8f)))
                        if (d == AlbumUi.Detail.Daily) home(0.5f)
                    })
                    if (d == AlbumUi.Detail.Clock && setup.clock) Column(Modifier.align(Alignment.TopStart).padding(start = 13.dp, top = 9.dp)) {
                        BasicText(osClock(context), style = words(21f))
                        BasicText(osDate(System.currentTimeMillis()), style = words(10f, 0.9f))
                    }
                }
                AlbumUi.Detail.Dates -> {
                    // (a print of one's own, with its day burnt into its corner)
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 15.dp).size(98.dp, 67.dp).graphicsLayer { rotationZ = 3.5f; shadowElevation = 7.dp.toPx() }.background(Color(0xFFF4F1EA)).padding(4.dp).background(Color(0xFF1B2947))) {
                        (own.getOrNull(2) ?: own.firstOrNull())?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        if (setup.dates) BasicText(burnt((mine.getOrNull(2) ?: mine.firstOrNull())?.taken?.takeIf { it > 0 } ?: System.currentTimeMillis()), style = words(8f).copy(color = Color(0xFFFF9A4D), letterSpacing = 0.8.sp), modifier = Modifier.align(Alignment.BottomEnd).padding(end = 5.dp, bottom = 3.dp))
                    }
                }
                else -> Box(Modifier.fillMaxSize().drawBehind { detail(d, setup, own) })
            }
        }
    }
}

/** On the cards of what is set: so many on the screen, a corner of the frame itself, a little of each there is in the mix. */
private fun DrawScope.detail(d: AlbumUi.Detail, setup: AlbumSetup, own: List<ImageBitmap>) {
    val u = 1.dp.toPx()
    val ink = Color.White
    /** The [n]th picture there is, cut to fill a place; the place alone until it is read. */
    fun print(n: Int, x: Float, y: Float, w: Float, h: Float, dim: Float = 0f) {
        val b = own.getOrNull(if (own.isEmpty()) 0 else n % own.size)
        if (b == null) { drawRoundRect(ink.copy(alpha = 0.34f + 0.13f * (n * 5 % 4)), Offset(x, y), Size(w, h), CornerRadius(1.4f * u)); return }
        val k = minOf(b.width / w, b.height / h)
        val sw = (w * k).roundToInt().coerceIn(1, b.width)
        val sh = (h * k).roundToInt().coerceIn(1, b.height)
        clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(x, y, x + w, y + h, CornerRadius(1.6f * u))) }) {
            drawImage(b, IntOffset((b.width - sw) / 2, ((b.height - sh) * 0.35f).roundToInt()), IntSize(sw, sh), IntOffset(x.roundToInt(), y.roundToInt()), IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Medium)
            if (dim > 0f) drawRect(Night.copy(alpha = dim), Offset(x, y), Size(w, h))
        }
    }
    when (d) {
        AlbumUi.Detail.Pace -> {
            // (the same stretch of an evening: two pictures in it, or three, or five, and where it is now)
            val n = when (setup.pace) { AlbumPace.Calm -> 2; AlbumPace.Normal -> 3; else -> 5 }
            val w = 152 * u
            val g = 2 * u
            val one = (w - g * (n - 1)) / n
            for (i in 0 until n) print(i, 13 * u + i * (one + g), 13 * u, one, 36 * u, dim = if (i == 0) 0f else 0.12f)
            drawRoundRect(ink.copy(alpha = 0.2f), Offset(13 * u, 54 * u), Size(w, 2 * u), CornerRadius(u))
            drawRoundRect(ink.copy(alpha = 0.9f), Offset(13 * u, 54 * u), Size(one * 0.6f, 2 * u), CornerRadius(u))
        }
        AlbumUi.Detail.Order -> {
            // (by moment: those of one day lie on each other, the next day beside them; by date: one after another)
            if (setup.order == AlbumOrder.Moments) listOf(3, 2, 3).fold(0 to 13 * u) { (from, x), n ->
                for (i in 0 until n) print(from + i, x + i * 11 * u, (12 + i * 4) * u, 26 * u, 33 * u)
                from + n to x + (26 + (n - 1) * 11 + 9) * u
            } else {
                val one = 23.6f * u
                for (i in 0..5) print(i, 13 * u + i * (one + 2 * u), 13 * u, one, 33 * u)
                drawRoundRect(ink.copy(alpha = 0.35f), Offset(13 * u, 53.5f * u), Size(150 * u, 1 * u), CornerRadius(u))
                for (i in 0..5) drawCircle(ink.copy(alpha = 0.9f), 1.7f * u, Offset(13 * u + i * (one + 2 * u) + one / 2, 54 * u))
            }
        }
        AlbumUi.Detail.Many -> {
            // (a screen with that many in it, as the mosaic would cut it)
            val cut = when (setup.many) {
                AlbumMany.Few -> listOf(Rect(0f, 0f, 0.58f, 1f), Rect(0.58f, 0f, 1f, 0.5f), Rect(0.58f, 0.5f, 1f, 1f))
                AlbumMany.Some -> listOf(Rect(0f, 0f, 0.38f, 0.46f), Rect(0f, 0.46f, 0.38f, 1f), Rect(0.38f, 0f, 0.74f, 0.62f), Rect(0.38f, 0.62f, 0.74f, 1f), Rect(0.74f, 0f, 1f, 0.5f), Rect(0.74f, 0.5f, 1f, 1f))
                else -> listOf(0f to 0.3f, 0.3f to 0.52f, 0.52f to 0.8f, 0.8f to 1f).flatMapIndexed { i, (a, b) -> val m = 0.28f + 0.12f * (i % 2); listOf(Rect(a, 0f, b, m), Rect(a, m, b, m + 0.34f), Rect(a, m + 0.34f, b, 1f)) }
            }
            val w = 90 * u
            val h = w * 9 / 16
            val g = 1.1f * u
            cut.forEachIndexed { i, r -> print(i, 13 * u + r.left * w + g / 2, 13 * u + r.top * h + g / 2, r.width * w - g, r.height * h - g) }
        }
        AlbumUi.Detail.Frames -> {
            // (the lower left corner of one, hung in the card's upper right)
            val woods = setup.frames.woods.distinct()
            val x = size.width * 0.5f
            val foot = size.height * 0.63f
            clipRect(x - 14 * u, 0f, size.width, foot + 16 * u) {
                for (i in 0..5) drawRect(Color.Black.copy(alpha = 0.07f), Offset(x - 8 * u + i * u, -10f), Size(size.width, foot + (11 - i * 1.4f) * u))
                // (mixed: the first wood along the side, the other along the foot)
                drawRect(Color(woods[0]), Offset(x, 0f), Size(size.width - x, foot))
                if (woods.size > 1) drawPath(Path().apply { moveTo(x, foot); lineTo(x + 7 * u, foot - 7 * u); lineTo(size.width, foot - 7 * u); lineTo(size.width, foot); close() }, Color(woods[2 % woods.size]))
                drawRect(Color.White.copy(alpha = 0.22f), Offset(x, 0f), Size(0.7f * u, foot))
                drawRect(Color.Black.copy(alpha = 0.3f), Offset(x + 6.3f * u, 0f), Size(0.7f * u, foot - 6.3f * u))
                drawRect(Color(setup.frames.card), Offset(x + 7 * u, 0f), Size(size.width, foot - 7 * u))
                drawRect(Brush.linearGradient(listOf(Color(0xFF6D3B7D), Color(0xFFFF8A6B)), Offset(x + 21 * u, 0f), Offset(size.width, foot - 21 * u)), Offset(x + 21 * u, 0f), Size(size.width, foot - 21 * u))
                own.firstOrNull()?.let { b ->
                    // (its own lower left corner, as it would hang there)
                    val k = b.height * 0.8f / (foot - 21 * u)
                    val sw = minOf(b.width, ((size.width - x - 21 * u) * k).roundToInt())
                    val sh = (b.height * 0.8f).roundToInt()
                    drawImage(b, IntOffset(0, b.height - sh), IntSize(sw, sh), IntOffset((x + 21 * u).roundToInt(), 0), IntSize((sw / k).roundToInt(), (sh / k).roundToInt()), filterQuality = FilterQuality.Medium)
                }
                drawRect(Color.Black.copy(alpha = 0.25f), Offset(x + 21 * u, 0f), Size(0.6f * u, foot - 21 * u))
            }
        }
        else -> AlbumView.round.forEachIndexed { i, v ->
            // (each a small screen of its own shape of things: those in the mix lit)
            val on = v in setup.mix
            val w = 30 * u
            val h = 17 * u
            val o = Offset(13 * u + (i % 4) * (w + 4 * u), 12 * u + (i / 4) * (h + 4 * u))
            val a = if (on) 0.8f else 0.16f
            drawRoundRect(ink.copy(alpha = if (on) 0.12f else 0.05f), o, Size(w, h), CornerRadius(2.5f * u))
            var nth = i * 2
            fun part(x: Float, y: Float, x1: Float, y1: Float, k: Float = 1f) = if (on && y1 - y > 0.2f && own.isNotEmpty()) print(nth++, o.x + x * w, o.y + y * h, (x1 - x) * w, (y1 - y) * h, dim = (1f - k) * 0.5f) else drawRoundRect(ink.copy(alpha = a * k), Offset(o.x + x * w, o.y + y * h), Size((x1 - x) * w, (y1 - y) * h), CornerRadius(0.9f * u))
            when (v) {
                AlbumView.Full -> part(0.08f, 0.12f, 0.92f, 0.88f)
                AlbumView.Day -> { part(0.1f, 0.42f, 0.34f, 0.56f); part(0.44f, 0.16f, 0.92f, 0.7f, 0.8f); part(0.1f, 0.84f, 0.92f, 0.88f, 0.6f) }
                AlbumView.Lanterns -> { part(0.14f, 0.2f, 0.44f, 0.66f); part(0.62f, 0.34f, 0.8f, 0.64f, 0.7f); part(0.14f, 0.74f, 0.44f, 0.86f, 0.35f) }
                AlbumView.Mosaic -> { part(0.06f, 0.1f, 0.5f, 0.56f); part(0.06f, 0.62f, 0.5f, 0.9f, 0.7f); part(0.54f, 0.1f, 0.94f, 0.4f, 0.7f); part(0.54f, 0.46f, 0.94f, 0.9f) }
                AlbumView.Gallery -> { part(0f, 0.28f, 0.14f, 0.72f, 0.7f); part(0.24f, 0.2f, 0.72f, 0.78f); part(0.82f, 0.3f, 1f, 0.7f, 0.7f) }
                AlbumView.Sheet -> for (k in 0..2) { part(0.05f, 0.1f + 0.29f * k, 0.95f, 0.13f + 0.29f * k, 0.3f); for (n in 0..3) part(0.06f + 0.225f * n, 0.15f + 0.29f * k, 0.265f + 0.225f * n, 0.355f + 0.29f * k, if (k == 1 && n == 2) 1f else 0.6f) }
                AlbumView.Prints -> listOf(Triple(0.3f, 0.36f, -9f), Triple(0.7f, 0.42f, 7f), Triple(0.48f, 0.64f, -3f)).forEachIndexed { n, (x, y, turn) -> rotate(turn, Offset(o.x + x * w, o.y + y * h)) { part(x - 0.2f, y - 0.24f, x + 0.2f, y + 0.24f, 0.6f + 0.2f * n) } }
                else -> { part(0.04f, 0f, 0.2f, 0.4f, 0.5f); part(0.04f, 0.46f, 0.2f, 1f, 0.5f); part(0.26f, 0.2f, 0.74f, 0.8f); part(0.8f, 0f, 0.96f, 0.6f, 0.5f); part(0.8f, 0.66f, 0.96f, 1f, 0.5f) }
            }
        }
    }
}

/** Home's own rows over a picture, small: what a new one each day is behind. */
private fun DrawScope.home(a: Float) {
    val u = size.width / 960f
    for (i in 0..4) drawRoundRect(Color.White.copy(alpha = 0.22f * a), Offset((56f + 173f * i) * u, 222f * u), Size(157f * u, 96f * u), CornerRadius(15f * u))
    for (i in 0..4) drawRoundRect(Color.White.copy(alpha = 0.9f * a), Offset((56f + 173f * i) * u, 222f * u), Size(157f * u, 96f * u), CornerRadius(15f * u), style = Stroke(0.7.dp.toPx()))
    for (i in 0..3) drawCircle(Color.White.copy(alpha = 0.8f * a), 15f * u, Offset((760f + 43f * i) * u, 54f * u))
}

/** A day as a camera burnt it into its prints. */
private fun burnt(t: Long): String = SimpleDateFormat("''yy M d", Locale.ENGLISH).format(Date(t))

/** A few of the album's own pictures, small, for the cards of what is set; the first few are wide enough to fill one. Kept: they stand there the next time at once. */
@Composable
private fun rememberOwn(photos: List<Photo>): List<Own> {
    val context = LocalContext.current.applicationContext
    val key = photos.size to photos.firstOrNull()?.id
    return produceState(owned?.takeIf { it.first == key }?.second.orEmpty(), key) {
        if (owned?.first == key) { value = owned!!.second; return@produceState }
        val wide = photos.filter { it.aspect > 1.2f }.sortedByDescending { it.taken + (if (it.heads != null) 4_000_000_000L else 0L) }.let { l -> listOfNotNull(l.firstOrNull(), l.getOrNull(l.size / 2), l.lastOrNull()).distinct() }
        val some = wide + photos.sortedByDescending { it.taken }.filter { it !in wide }.take(11)
        val read = withContext(Dispatchers.IO) { some.mapNotNull { p -> runCatching { BitmapFactory.decodeFile(AlbumStore.thumb(context, p).path, BitmapFactory.Options().apply { inSampleSize = if (p in wide) 1 else 2 })?.asImageBitmap()?.let { Own(p.taken, it) } }.getOrNull() } }
        owned = key to read
        value = read
    }.value
}
@Volatile private var owned: Pair<Pair<Int, String?>, List<Own>>? = null
private class Own(val taken: Long, val small: ImageBitmap)

/** [p] as the instant picture it becomes with [said] written at its foot. */
@Composable
private fun Written(p: Photo, said: String) {
    val picture = smallPicture(p)
    val wide = (104f * p.aspect.coerceIn(0.75f, 1.7f)).dp
    Box(Modifier.fillMaxSize().background(lerp(Color(p.tone), Color(0xFF0B0E16), 0.7f)), contentAlignment = Alignment.Center) {
        Column(Modifier.graphicsLayer { rotationZ = -2f }.shadow(14.dp).background(Color(0xFFF4F1EA)).padding(start = 6.dp, top = 6.dp, end = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(wide, 104.dp).background(Color(p.tone))) { if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.size(wide, 27.dp), contentAlignment = Alignment.Center) {
                // (smaller the more there is of it: on its paper it is one line)
                val size = min(19f, 19f * wide.value / (said.length * 7.4f).coerceAtLeast(1f))
                BasicText(said, style = TextStyle(fontFamily = Hand, fontSize = size.sp, color = Color(0xFF25304E)), maxLines = 1, softWrap = false)
            }
        }
    }
}

private val Hand = androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(com.lumera.app.R.font.caveat_medium))

@Composable
private fun ActButton(act: AlbumUi.Act, lit: Boolean) {
    val k by animateFloatAsState(if (lit) 1f else 0f, tween(140), label = "albumAct")
    val ink = lerp(Color.White, Color(0xFF0A1530), k)
    Row(
        Modifier.height(44.dp).graphicsLayer { val s = 1f + 0.04f * k; scaleX = s; scaleY = s }.clip(RoundedCornerShape(50))
            .background(lerp(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.94f), k)).padding(start = 16.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NeonGlyph(when (act) { AlbumUi.Act.Home -> Glyph.Picture; AlbumUi.Act.Pair -> Glyph.Layers; AlbumUi.Act.Move -> Glyph.Expand; AlbumUi.Act.Daily -> Glyph.Sunrise; AlbumUi.Act.Down, AlbumUi.Act.PutBack -> Glyph.Undo; AlbumUi.Act.Look -> Glyph.Palette; AlbumUi.Act.Words -> Glyph.Pencil; AlbumUi.Act.Remove -> Glyph.Bin }, ink, Modifier.size(19.dp), plain = true, lines = true)
        Spacer(Modifier.width(10.dp))
        BasicText(act.title, style = words(14f).copy(color = ink))
    }
}

// ---- Pictures arriving ----

/** A code at the left, and beside it the dark table each picture lands on as its phone sends it. */
@Composable
private fun BoxScope.Adding(ui: AlbumUi, count: Int) {
    val app = LocalContext.current.applicationContext
    var info by remember { mutableStateOf<ServerInfo?>(null) }
    var code by remember { mutableStateOf<ImageBitmap?>(null) }
    var offline by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var server: AlbumUploadServer? = null
        var closed = false
        var toCome = 0
        var heard = 0L
        val listener = object : AlbumUploadServer.Listener {
            override fun onPhone() { main.post { ui.phone = true } }
            override fun onLeft(left: Int) { main.post { hear(); toCome = left; ui.left = left; if (left == 0 && closed) ui.surface.more() } }
            private fun hear() { heard = android.os.SystemClock.uptimeMillis(); ui.quiet = false }
            override fun onPicture(photo: Photo, twice: Boolean, key: String?) { main.post {
                hear()
                if (ui.came.add(photo.id)) ui.arrived++
                ui.filled()
                // (its print is there since it set out: the picture itself clears in it, and nothing moves)
                val print = ui.landed.firstOrNull { key != null && it.key == key }
                ui.landed.removeAll { it !== print && it.photo?.id == photo.id }
                if (print != null) print.photo = photo else land(AlbumUi.Landing(key ?: photo.id, null, photo))
            } }
            override fun onSmall(key: String, small: Bitmap) { small.prepareToDraw(); main.post { hear(); if (ui.landed.none { it.key == key }) { land(AlbumUi.Landing(key, small.asImageBitmap(), null)); Log.i("AlbumPage", "a small one is here") } } }
            override fun onNot(key: String) { main.post { ui.landed.removeAll { it.key == key && it.photo == null } } }
            override fun onHome(photo: Photo) { main.post { hear(); ui.worn = photo.id; OsNote.say(app, "On Home now") } }
            override fun onDone() { main.post { ui.landed.removeAll { it.photo == null } } }
            private fun land(print: AlbumUi.Landing) {
                ui.landed.add(print)
                // (those under all the others go, the last few of them fading: [Table])
                while (ui.landed.size > 15 + 3) ui.landed.removeAt(0)
            }
        }
        val job = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()).also { scope ->
            scope.launch {
                val up = AlbumUploadServer.open(app, listener)
                if (closed) { up?.first?.stop(); return@launch }
                if (up == null) { offline = true; return@launch }
                server = up.first
                info = up.second
                code = withContext(Dispatchers.Default) { qrCode(up.second.url, 640) }?.asImageBitmap()
            }
        }
        // (its page closed, or the phone gone out of the door with some of them: it is said, and nobody stands waiting)
        val watch = object : Runnable {
            override fun run() {
                if (closed) return
                if (toCome > 0 && !ui.quiet && server?.taking != true && android.os.SystemClock.uptimeMillis() - heard > 20_000L) {
                    ui.quiet = true
                    ui.landed.removeAll { it.photo == null }
                }
                main.postDelayed(this, 2_000L)
            }
        }
        main.postDelayed(watch, 2_000L)
        onDispose {
            closed = true
            // (a moment more for the phone to hear that its last picture is here)
            // (and while there are more on the way it stays up behind the page, until they are here or the phone has gone quiet)
            // (and ten minutes after that for the phone, where one of those just sent can still be put on Home)
            val left = android.os.SystemClock.uptimeMillis()
            val sent = ui.arrived > 0
            server?.let { s ->
                val end = object : Runnable {
                    override fun run() {
                        val quiet = android.os.SystemClock.uptimeMillis() - heard
                        if ((toCome > 0 || s.taking) && quiet < 90_000L) { main.postDelayed(this, 1_000L); return }
                        if (toCome > 0 && !ui.adding) ui.left = 0
                        toCome = 0
                        if (sent && !ui.adding && android.os.SystemClock.uptimeMillis() - left < 600_000L) { main.postDelayed(this, 5_000L); return }
                        Thread { s.stop() }.start()
                    }
                }
                main.postDelayed(end, 1_500L)
            }
            job.cancel()
        }
    }
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, tween(240, easing = LinearOutSlowInEasing)) }
    Row(
        Modifier.fillMaxSize().graphicsLayer { alpha = rise.value }.drawBehind {
            drawRect(Color(0xFF0B0E16))
            drawRect(Brush.radialGradient(listOf(Color(0xFF2B2F3D), Color.Transparent), center = Offset(size.width * 0.68f, size.height * 0.34f), radius = size.width * 0.55f))
            drawRect(Brush.radialGradient(listOf(Color(0x33FF3D9A), Color.Transparent), center = Offset(0f, 0f), radius = size.width * 0.4f))
        }
    ) {
        Column(Modifier.width(384.dp).fillMaxHeight().padding(start = 56.dp), verticalArrangement = Arrangement.Center) {
            BasicText(if (ui.arrived > 0) (if (ui.quiet) "Your phone went quiet" else if (ui.left > 0) "On their way" else "In your album") else if (count == 0) "Your album" else "Add from your phone", style = words(30f))
            Spacer(Modifier.height(8.dp))
            BasicText(
                when {
                    offline -> "The box isn\u2019t on a network. Connect it, then open this again."
                    ui.arrived > 0 && ui.quiet -> "${ui.arrived} here. Open the page on your phone and they go on. If it starts afresh, pick the other ${ui.left} again."
                    ui.arrived > 0 && ui.left > 0 -> "${ui.arrived} here, ${ui.left} to go."
                    ui.arrived > 0 -> "${if (ui.arrived == 1) "1 picture has" else "${ui.arrived} pictures have"} landed. Send more, or press OK."
                    ui.phone -> "Your phone is here. Pick your pictures on it, as many as you like."
                    else -> "Point your phone\u2019s camera at the code and pick your pictures. They come exactly as you took them, in full resolution, and stay on this box."
                },
                style = words(13.5f, 0.74f, 19f), modifier = Modifier.width(300.dp).height(60.dp)
            )
            Spacer(Modifier.height(18.dp))
            if (!offline) Box(Modifier.size(208.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = if (code == null) 0.08f else 1f)), contentAlignment = Alignment.Center) {
                code?.let { Image(it, contentDescription = "Code", modifier = Modifier.size(192.dp)) }
            }
            Spacer(Modifier.height(12.dp))
            BasicText(info?.url?.removePrefix("http://").orEmpty(), style = words(11f, 0.75f))
            Spacer(Modifier.height(26.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) { SheetHint("OK", if (ui.left > 0) "Go on, the rest keep coming" else if (count == 0) "Close" else "Done") }
        }
        Table(ui.landed, Modifier.weight(1f).fillMaxHeight())
    }
}

/** The table: each picture a print that comes down onto it, turned a little, the last on top. */
@Composable
private fun Table(prints: List<AlbumUi.Landing>, modifier: Modifier) {
    Box(modifier) {
        val rest by animateFloatAsState(if (prints.isEmpty()) 1f else 0f, tween(400), label = "albumEmpty")
        // Three plain prints until there are pictures: what this page is for, at a glance
        if (rest > 0.01f) listOf(
            Triple(Offset(-0.20f, 0.03f), -9f, listOf(Color(0xFF14264F), Color(0xFF6D3B7D), Color(0xFFFF8A6B))),
            Triple(Offset(0.20f, 0.05f), 8f, listOf(Color(0xFF0B2A3D), Color(0xFF1C8A96), Color(0xFFBFF3E6))),
            Triple(Offset(0f, -0.03f), -1.5f, listOf(Color(0xFF2A0F4F), Color(0xFFB0307E), Color(0xFFFFB066)))
        ).forEach { (at, turn, colours) ->
            Print(at, turn, 1.35f, Modifier.align(Alignment.Center).graphicsLayer { alpha = rest; compositingStrategy = CompositingStrategy.ModulateAlpha }) { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colours))) }
        }
        prints.forEachIndexed { i, p ->
            key(p.key) {
                // Where it lands is its own (by its key), so nothing already lying moves as another comes
                val r = remember { java.util.Random(p.key.hashCode().toLong()) }
                val spot = remember { SPOTS[Spots.next()] .let { Offset(it.x + (r.nextFloat() - 0.5f) * 0.05f, it.y + (r.nextFloat() - 0.5f) * 0.05f) } }
                val turn = remember { (r.nextFloat() - 0.5f) * 15f }
                val fall = remember { Animatable(if (OsAccess.still) 1f else 0f) }
                val photo = p.photo
                val small = photo?.let { smallPicture(it) }
                // (it comes down with something on it: a blank card on the table was only a brown patch; and waits no longer than this for it)
                val seen = p.small != null || small != null
                val late by produceState(false) { delay(700); value = true }
                LaunchedEffect(seen || late) { if (seen || late) fall.animateTo(1f, tween(620, easing = CubicBezierEasing(0.16f, 0.9f, 0.25f, 1f))) }
                val aspect = remember { p.small?.let { it.width.toFloat() / it.height } ?: photo?.aspect ?: 1.35f }
                val veil by animateFloatAsState(if (photo == null) 0.5f else 0f, tween(700, easing = LinearOutSlowInEasing), label = "albumVeil")
                val stays by animateFloatAsState(if (i < prints.size - 15) 0f else 1f, tween(500), label = "albumUnder")
                Print(
                    spot, turn, aspect,
                    Modifier.align(Alignment.Center).graphicsLayer {
                        val f = fall.value
                        val s = 1.5f - 0.5f * f
                        scaleX = s; scaleY = s
                        translationY = (1f - f) * -180.dp.toPx()
                        rotationZ = (1f - f) * 14f
                        // (not by way of a picture of its own: that would be cut off where the print stood before it was moved)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        alpha = (f * 3f).coerceAtMost(1f) * stays
                    },
                    lift = { 1f - fall.value },
                    // (its own colour until its small picture is read)
                    ground = photo?.let { Color(it.tone or 0xFF000000.toInt()) } ?: Color(0xFFD9D5CB)
                ) {
                    p.small?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                    if (photo != null) Arriving(small)
                    // (under a thin veil, like a print still in its bath, until the picture itself is here)
                    Box(Modifier.fillMaxSize().drawBehind { if (veil > 0f) drawRect(Color(0xFF10131C), alpha = veil) })
                }
            }
        }
    }
}

private object Spots { private var at = 0; fun next(): Int = (at++) % SPOTS.size }
private val SPOTS = listOf(
    Offset(0f, 0f), Offset(-0.27f, -0.22f), Offset(0.27f, 0.20f), Offset(0.26f, -0.24f), Offset(-0.26f, 0.22f), Offset(0.02f, -0.27f), Offset(0.0f, 0.29f), Offset(-0.33f, 0.0f), Offset(0.34f, -0.02f)
)

@Composable
private fun Print(at: Offset, turn: Float, aspect: Float, modifier: Modifier, lift: () -> Float = { 0f }, ground: Color = Color(0xFFD9D5CB), picture: @Composable () -> Unit) {
    // (of about the same area whatever its shape)
    val h = (140f / kotlin.math.sqrt(aspect.coerceIn(0.4f, 2.6f))).dp
    val w = h * aspect.coerceIn(0.4f, 2.6f)
    // (all of it on the table, however it is turned)
    val a = Math.toRadians(turn.toDouble())
    val halfW = (w + 10.dp) / 2; val halfH = (h + 10.dp) / 2
    val reachX = 280.dp - (halfW * kotlin.math.abs(kotlin.math.cos(a)).toFloat() + halfH * kotlin.math.abs(kotlin.math.sin(a)).toFloat())
    val reachY = 262.dp - (halfW * kotlin.math.abs(kotlin.math.sin(a)).toFloat() + halfH * kotlin.math.abs(kotlin.math.cos(a)).toFloat())
    Box(
        modifier.offset(x = (560.dp * at.x).coerceIn(-reachX, reachX), y = (500.dp * at.y).coerceIn(-reachY, reachY))
            .graphicsLayer { rotationZ = turn; shadowElevation = (10f + 26f * lift()).dp.toPx(); shape = RoundedCornerShape(2.dp); clip = true }
            .background(Color(0xFFF4F1EA)).padding(5.dp)
    ) { Box(Modifier.size(w, h).background(ground)) { picture() } }
}
