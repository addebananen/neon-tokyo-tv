package com.lumera.app.launcher

import com.lumera.app.os.wordPool
import com.lumera.app.os.poolShade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.ui.motion.kenBurns
import com.lumera.app.ui.motion.lightLeak
import com.lumera.app.ui.motion.riseIn
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: the Top Shelf, as on Apple TV. With the Neon Tokyo tile in focus the whole
 * picture behind Home becomes what you were watching: its artwork drifting closer, its title
 * over the open sky above the tabs, how far you got, and every seven seconds the next one in a
 * slow dissolve. Leaving the tile brings the home film back. Drawn under the glass, which blurs
 * it like anything else behind the tiles; nothing here takes the focus.
 */
@Composable
internal fun TopShelf(
    entries: List<ContinueEntry>?,
    shown: Boolean,
    tabsTop: Dp,
    accent: Color,
    ignite: () -> Float,
    // (the YouTube tile's shelf: videos' long titles on two lines, and its own words under them)
    video: Boolean = false,
    lineOf: ((ContinueEntry) -> String?)? = null,
    // (Neon Tokyo OS: the title in front, for the remote's play key to play it; null while none shows)
    now: androidx.compose.runtime.MutableState<ContinueEntry?>? = null
) {
    val context = LocalContext.current
    // Artwork that would not load is left out, and the shelf waits for a picture before it shows
    var failed by remember { mutableStateOf(emptySet<String>()) }
    var loaded by remember { mutableStateOf(emptySet<String>()) }
    var noLogo by remember { mutableStateOf(emptySet<String>()) }
    val list = entries.orEmpty()
        .filter { (!it.background.isNullOrBlank() || !it.poster.isNullOrBlank()) && it.id !in failed }
        .take(MAX)
    var index by remember { mutableIntStateOf(0) }
    // The first picture and its logo are fetched before anything shows, so the shelf comes in
    // whole, picture, shade and words together, never the bare picture with the words late
    suspend fun fetch(e: ContinueEntry): Boolean {
        // The same request the shelf draws with (same size, same memory key), so the picture is
        // in memory when the crossfade starts instead of popping in one frame later
        val ok = context.imageLoader.execute(if (!e.background.isNullOrBlank()) shelfArt(context, e.background.orEmpty()) else ImageRequest.Builder(context).data(e.art).build()) is SuccessResult
        e.logo?.takeIf { it.isNotBlank() }?.let { logo ->
            // (Neon Tokyo OS: the very request the shelf draws its logo with, read in software and
            // cut to its ink, so it is in memory when the title comes: critic h1 caught a title
            // standing with no logo and no name while the shelf's own copy was still being made)
            val ask = if (com.lumera.app.os.NeonOs.active) shelfLogo(context, logo) else ImageRequest.Builder(context).data(logo).build()
            if (context.imageLoader.execute(ask) !is SuccessResult) noLogo = noLogo + e.id
        }
        // (and its soft copy, which lies under the rows from the first frame)
        if (ok && com.lumera.app.os.NeonOs.active && !e.background.isNullOrBlank()) context.imageLoader.execute(shelfSoft(context, e.background.orEmpty()))
        if (ok) loaded = loaded + e.id else failed = failed + e.id
        return ok
    }
    val first = list.getOrNull(index.coerceAtMost((list.size - 1).coerceAtLeast(0)))
    LaunchedEffect(first?.id) { if (first != null && first.id !in loaded) fetch(first) }
    val wanted = shown && first != null && first.id in loaded
    // (a picture that failed is asked for again after a while, whenever the shelf isn't up: a boot
    // before the network left every title out for as long as Home lived: the speed critic, round 15)
    LaunchedEffect(wanted, failed, noLogo) {
        if (wanted || (failed.isEmpty() && noLogo.isEmpty())) return@LaunchedEffect
        delay(FAILED_AGAIN_MS)
        failed = emptySet()
        noLogo = emptySet()
    }
    val on by animateFloatAsState(if (wanted) 1f else 0f, tween(if (wanted) 650 else 420), label = "shelf")
    if (now != null) LaunchedEffect(wanted) { if (!wanted) now.value = null }
    if (on == 0f && !wanted) return
    LaunchedEffect(wanted, list.size) {
        if (!wanted) return@LaunchedEffect
        index = index.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        while (list.size > 1) {
            delay(CYCLE_MS)
            // The next picture is fetched first and the shelf moves on only once it is there, so
            // the home picture never flashes through between two titles
            var step = 1
            while (step < list.size) {
                val next = list[(index + step) % list.size]
                if (next.id in loaded || fetch(next)) {
                    index = (index + step) % list.size
                    break
                }
                step++
            }
            if (step >= list.size) break
        }
    }
    val entry = list.getOrNull(index.coerceAtMost(list.lastIndex.coerceAtLeast(0))) ?: return
    // (said once a title is in front, so the CI's shots wait for one title standing still and
    // never catch two mid-change: round 38 read a half-faded Inception logo as grey)
    // (and only once its picture has come, or failed: h9's first YouTube shot, taken 2 s after the
    // word, still showed the bare home picture while a slow emulator read the thumbnail)
    val artIn = entry.id in loaded || entry.id in failed || entry.art.isNullOrBlank()
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(entry.id, wanted, artIn) {
        if (wanted) now?.value = entry
        if (wanted && artIn) { delay(900); android.util.Log.i("TopShelf", "showing ${entry.name}") }
    }
    val ready by animateFloatAsState(if (entry.id in loaded) 1f else 0f, tween(400, delayMillis = 250), label = "shelfReady")
    // A title with only a standing poster keeps the home picture behind it: a poster blown up to
    // the whole screen would be soft. Its poster stands sharp beside the words instead.
    val wide = !entry.background.isNullOrBlank()
    // Neon Tokyo OS: behind such a title its poster's own colours without its shapes, as the foot
    // of a wide picture gives way to them (h8: the shelf flipped from a film's picture to the bare
    // wallpaper and back as it turned)
    val softPoster = com.lumera.app.os.NeonOs.active && !wide && !entry.poster.isNullOrBlank()
    val shade by animateFloatAsState(if (wide || softPoster) 1f else 0f, tween(700), label = "shelfShade")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = on * ignite() }) {
        Crossfade(entry, animationSpec = tween(700, easing = FastOutSlowInEasing), label = "shelfArt") { shown ->
            Box(Modifier.fillMaxSize()) {
                if (!shown.background.isNullOrBlank()) {
                    val art: @Composable (Modifier) -> Unit = { m ->
                        // (Neon Tokyo OS: a video's thumbnail across the whole width from the top:
                        // a wide film's, its bars cut off, is wider than the screen, and cropped to
                        // fill it lost a quarter of its width, "TEARS OF STEEL" cut to "TEA" (h9,
                        // h10); the soft copy under it fills the rest)
                        val whole = video && com.lumera.app.os.NeonOs.active
                        AsyncImage(
                            model = remember(shown.background) { shelfArt(context, shown.background.orEmpty()) },
                            contentDescription = null,
                            contentScale = if (whole) ContentScale.FillWidth else ContentScale.Crop,
                            alignment = if (whole) Alignment.TopCenter else Alignment.Center,
                            onSuccess = { loaded = loaded + shown.id },
                            onError = { failed = failed + shown.id },
                            // (Neon Tokyo OS: a video's thumbnail stands still, framed whole: its
                            // lettering runs to its edges, and the slow push-in cut "TEA" at the
                            // right one in h9's shot)
                            modifier = (if (video && com.lumera.app.os.NeonOs.active) m else m.kenBurns()).lightLeak(accent, durationMs = 6_500)
                        )
                    }
                    if (com.lumera.app.os.NeonOs.active) {
                        // Neon Tokyo OS: the picture is sharp over the top of the screen and gives
                        // way, by the top of the tiles, to its own colours without its shapes. So
                        // no figure stands half behind a pane of glass (round 42: Inception's crew
                        // cut at the waist by the tiles), and the rows keep the picture's light.
                        AsyncImage(
                            model = remember(shown.background) { shelfSoft(context, shown.background.orEmpty()) },
                            // (its colour where the words stand, for their pool's shade: round 49)
                            onSuccess = { ok -> (ok.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let { b -> shelfShades[b]?.let { shelfTints[shown.background.orEmpty()] = it } } },
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // (its own layer only over the top half, where the picture still shows)
                        Box(
                            Modifier.fillMaxWidth().fillMaxHeight(0.5f).clipToBounds()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        Brush.verticalGradient(0.68f to Color.Black, 0.86f to Color.Black.copy(alpha = 0.42f), 1f to Color.Transparent),
                                        blendMode = BlendMode.DstIn
                                    )
                                    // (a video's thumbnail carries its title in big letters, most often
                                    // at the left: under the clock they stood as grey slabs whatever
                                    // night lay over them (h11). There the picture gives way sideways
                                    // to its soft copy too: its light under the clock, no letters)
                                    if (video) drawRect(
                                        Brush.horizontalGradient(0.48f to Color.Transparent, 0.6f to Color.Black.copy(alpha = 0.4f), 0.74f to Color.Black),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                        ) {
                            // (laid out as tall as the screen, so it is framed as its soft copy is)
                            art(Modifier.layout { measurable, constraints ->
                                val placed = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight * 2))
                                layout(constraints.maxWidth, constraints.maxHeight) { placed.place(0, 0) }
                            })
                        }
                    } else art(Modifier.fillMaxSize())
                } else if (com.lumera.app.os.NeonOs.active && !shown.poster.isNullOrBlank()) {
                    AsyncImage(
                        model = remember(shown.poster) { shelfSoft(context, shown.poster.orEmpty()) },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        // The rows and the glass stay readable over any picture: clear sky on top, night below
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = shade }.drawBehind {
                // (Neon Tokyo OS: night by the rows' top, so the tiles' and Today's glass read the
                // night and not the picture's own colour: round 55 saw Breaking Bad's yellow turn
                // the glass olive)
                val os = com.lumera.app.os.NeonOs.active
                // (h9: the whole picture still read dim, a film's light gone grey: in the OS the sky
                // over the top keeps nearly all of it, the pools below doing the words' work)
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = if (os) 0.08f else 0.18f),
                        0.3f to Color.Black.copy(alpha = if (os) 0.05f else 0.12f),
                        0.42f to Color.Black.copy(alpha = if (os) 0.42f else 0.35f),
                        0.6f to Color.Black.copy(alpha = if (os) 0.68f else 0.55f),
                        1f to Color.Black.copy(alpha = if (os) 0.78f else 0.70f)
                    )
                )
                // Neon Tokyo OS: a little more night on the left, where the tabs and row titles sit
                if (com.lumera.app.os.NeonOs.active) {
                    drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.4f to Color.Transparent, endX = size.width))
                    // and a soft pool under the clock and the tabs, where a lit suit or a bright sky
                    // sat right behind the words (round 16: the astronaut under "All apps")
                    val c = Offset(size.width * 0.13f, size.height * 0.3f)
                    val r = size.width * 0.34f
                    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.34f), 0.55f to Color.Black.copy(alpha = 0.16f), 1f to Color.Transparent, center = c, radius = r), radius = r, center = c)
                    // and in the top right corner, where the round buttons are faint glass over a
                    // bright street or sky (round 33: they all but vanished over Inception's)
                    // (round 43: their rims still went over a bright sky: deeper)
                    val c3 = Offset(size.width * 0.9f, size.height * 0.07f)
                    val r3 = size.width * 0.2f
                    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.52f), 0.6f to Color.Black.copy(alpha = 0.26f), 1f to Color.Transparent, center = c3, radius = r3), radius = r3, center = c3)
                    // and right under the clock and the date, wider than tall (critic h3: a video
                    // thumbnail's own lettering stood behind "13:37"), and a little night at the
                    // right edge, where a picture's logo was cut off beside the buttons
                    // (critic h4: still about 3:1 over Big Buck Bunny's grey letters: deeper, and
                    // held flat over the clock and date before it feathers out)
                    // (critic h6 / round 55: the date still stood on a thumbnail's lettering:
                    // deeper again, and wider, the flat middle reaching past the date's end)
                    // (h7: the date still on "SPRING" in a thumbnail's lettering; h8: "SINTEL" a
                    // ghost heading under the date, but the 1.8-wide pool had sunk the whole
                    // picture, Sintel's face at x 700 in murk: deeper in the middle, the flat part
                    // over the clock, the date and a title's lettering under them to about x 440,
                    // and gone by x 690 of 1280, so the picture's subject keeps its light)
                    // (h10: a video's thumbnail lettering, "Big Buck BUNNY", still read behind the
                    // clock and date: over a video's, flatter and deeper to about x 600)
                    val c6 = Offset(size.width * 0.15f, size.height * 0.14f)
                    val r6 = size.width * 0.27f
                    val lettered = video && com.lumera.app.os.NeonOs.active
                    withTransform({ scale(if (lettered) 1.6f else 1.45f, 1f, pivot = c6) }) {
                        // (h11: with the lettering itself gone soft the night over it is light again)
                        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = if (lettered) 0.56f else 0.82f), 0.5f to Color.Black.copy(alpha = if (lettered) 0.5f else 0.76f), 0.8f to Color.Black.copy(alpha = if (lettered) 0.22f else 0.3f), 1f to Color.Transparent, center = c6, radius = r6), radius = r6, center = c6)
                    }
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.4f), startX = size.width * 0.9f, endX = size.width))
                    // and a long soft band along the tabs, so no face or lit figure stands right
                    // behind "Home  All apps  Games" (round 43: the tabs sat over people): a circle
                    // of night drawn wide, deepest under the tabs, gone by the middle of the screen
                    val c4 = Offset(size.width * 0.2f, tabsTop.toPx() + 14.dp.toPx())
                    val r4 = 84.dp.toPx()
                    withTransform({ scale(3.2f, 1f, pivot = c4) }) {
                        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.34f), 0.55f to Color.Black.copy(alpha = 0.18f), 1f to Color.Transparent, center = c4, radius = r4), radius = r4, center = c4)
                    }
                }
            }
        )
        // Shade under the title on the right (the clock keeps the left), fading out on every side
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = ready }.drawBehind {
                // Darker over the home picture, where no backdrop of the title's own shades it
                val c = Offset(size.width * 0.8f, size.height * 0.26f)
                // Follows the backdrop's own fade between a wide picture and a poster, never a jump
                val r = size.width * (0.44f - 0.08f * shade)
                // (Neon Tokyo OS: over a film's own picture the pools fitted to the words below and
                // the words' own pool do it; this wide one, a third of the screen deep, sank the
                // picture's subject in murk: h9 asked for the dim kept to the block of words)
                val os = com.lumera.app.os.NeonOs.active
                val deep = if (os) 0.5f * (1f - shade) else 0.6f - 0.1f * shade
                if (deep > 0.01f) drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = deep), Color.Transparent), center = c, radius = r), radius = r, center = c)
                // Neon Tokyo OS: and under the lines of words lower down, a bright suit or sky there too
                if (os) {
                    val c2 = Offset(size.width * 0.82f, size.height * 0.5f)
                    val r2 = size.width * 0.26f
                    if (shade < 0.99f) drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.4f * (1f - shade)), Color.Transparent), center = c2, radius = r2), radius = r2, center = c2)
                    // and one long soft pool right behind the block of words itself, wider than it is
                    // tall, so the title never stands on the brightest light of the home picture
                    // (round 45: Shawshank's title over the sun-shaft, m-01)
                    // (round 46: it began too far right, the title's first word still on haze
                    // of grey 118-144: now from about x 0.27 of the screen, deeper, and flatter)
                    // (h9: fitted to the block of words, x 680-1206 and y 110-310 of 1280 x 720, and
                    // deepest under them, so the picture round it keeps its light)
                    val c5 = Offset(size.width * 0.74f, size.height * 0.29f)
                    val r5 = size.height * 0.24f
                    withTransform({ scale(1.75f, 1f, pivot = c5) }) {
                        drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.4f), 0.6f to Color.Black.copy(alpha = 0.28f), 1f to Color.Transparent, center = c5, radius = r5), radius = r5, center = c5)
                    }
                }
            }
        )
        // Title, where you are, and how far: over the sky on the right, just above the tabs
        // Neon Tokyo OS: the words on the picture's own curve and time, so both change as one
        val shelfText: @Composable (ContinueEntry) -> Unit = { shown ->
            Box(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    // (Neon Tokyo OS: a little higher, so the dots under it keep clear of the tiles;
                    // round 19 found them 12 px over the focused tile, on the row's title line, and
                    // round 31 on the row's name line: the block stands 9 dp higher for them; round
                    // 37 wanted air between it and the tabs: 30 dp more, the dots level with the tabs)
                    // (a standing poster is never higher than the foot of the top buttons: round 40
                    // found it running under the download and settings buttons)
                    // (Neon Tokyo OS, round 60: the Play line and its dots stood on the tabs' own line and
                    // read as more tabs: the whole block 18 dp higher, its two small lines now one)
                    .padding(end = Side, top = if (com.lumera.app.os.NeonOs.active) ShelfFoot.top(tabsTop, poster = shown.background.isNullOrBlank() && !shown.poster.isNullOrBlank())
                    else (tabsTop - (if (shown.background.isNullOrBlank()) 196.dp else 132.dp)).coerceAtLeast(84.dp)),
                verticalAlignment = Alignment.Bottom
            ) {
            // (Neon Tokyo OS, round 47: the title's first word still stood on haze, m-02: a pool
            // shaped to the block of words, as deep under its first letter as under its last;
            // round 48: it read as a grey slab: it runs off the right edge and fades over 150 dp)
            // (with no art of the film's own behind them the words stand on Home's sea: the pool
            // takes the sea's colour in the hour's look; round 50 read navy over a dusk sea as grey)
            val seaShade = remember(shown.background, (System.currentTimeMillis() / 600_000L)) {
                if (com.lumera.app.os.NeonOs.active && shown.background.isNullOrBlank()) com.lumera.app.launcher.glass.DeepBlueTide.midColour() else null
            }
            Column(Modifier.widthIn(max = 560.dp).then(if (com.lumera.app.os.NeonOs.active) Modifier.wordPool({ 0.46f }, padStart = 150.dp, padEnd = 90.dp, padY = 44.dp, colour = poolShade(shelfTints[shown.background.orEmpty()] ?: seaShade)) else Modifier), horizontalAlignment = Alignment.End) {
                // Neon Tokyo OS: with the poster beside the words, its title is already there
                val posterBeside = com.lumera.app.os.NeonOs.active && shown.background.isNullOrBlank() && !shown.poster.isNullOrBlank()
                // Neon Tokyo OS: the title's own logo carries the shelf, so it stands a size larger
                val logoH = if (com.lumera.app.os.NeonOs.active) ShelfFoot.LOGO else 72.dp
                if (!posterBeside) Box(Modifier.height(logoH).riseIn(80, shown.id), contentAlignment = Alignment.BottomEnd) {
                    if (!shown.logo.isNullOrBlank() && shown.id !in noLogo) {
                        val logoContext = androidx.compose.ui.platform.LocalContext.current
                        // (Neon Tokyo OS: a logo still coming after a moment leaves the name set in
                        // type until it is there, so a title never stands nameless)
                        var logoOk by remember(shown.id) { mutableStateOf(false) }
                        var logoLate by remember(shown.id) { mutableStateOf(false) }
                        if (com.lumera.app.os.NeonOs.active) LaunchedEffect(shown.id) { delay(700); logoLate = true }
                        // Neon Tokyo OS: a streak cut flat at the logo picture's edge (Interstellar's)
                        // fades out into the sky instead of stopping in a straight cut, and the
                        // logo is cropped to its ink so its right edge lines up with the words
                        // (round 20: an empty margin left one logo 60 px short of the others)
                        // (a streak carried on past the picture's edge draws out beyond the box, so
                        // the letters still end where the words do)
                        var trail by remember(shown.id) { mutableStateOf(0f) }
                        // (Neon Tokyo OS: its ink's width to its height, once it has come, for its size)
                        var inkRatio by remember(shown.id) { mutableStateOf(0f) }
                        // (Neon Tokyo OS: a tighter pool of the same shade right under the logo:
                        // round 51 read Interstellar's light letters washed out on the nebula)
                        Box(if (com.lumera.app.os.NeonOs.active) Modifier.wordPool({ 0.42f }, padStart = 36.dp, padEnd = 20.dp, padY = 16.dp, colour = poolShade(shelfTints[shown.background.orEmpty()] ?: seaShade)) else Modifier) {
                        AsyncImage(
                            // Neon Tokyo OS: read in software so its ink can be looked at (its own
                            // cache key, or the hardware copy read ahead for the shelf comes back)
                            model = if (com.lumera.app.os.NeonOs.active) remember(shown.logo) { shelfLogo(logoContext, shown.logo.orEmpty()) } else shown.logo,
                            contentDescription = shown.name,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.BottomEnd,
                            onError = { noLogo = noLogo + shown.id },
                            // A logo cut out of a picture (its own dark box round it) looks broken
                            // on the backdrop: the name is set in type instead
                            onSuccess = { ok ->
                                logoOk = true
                                if (com.lumera.app.os.NeonOs.active && boxedLogo(ok.result.drawable)) noLogo = noLogo + shown.id
                                if (com.lumera.app.os.NeonOs.active) {
                                    trail = (ok.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let { shelfTrails[it] } ?: 0f
                                    val d = ok.result.drawable
                                    if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) inkRatio = d.intrinsicWidth * (1f - trail) / d.intrinsicHeight
                                }
                            },
                            // (Neon Tokyo OS: the logo itself no taller than the space under the top
                            // buttons, standing on the box's foot: round 41 found Breaking Bad's tall
                            // logo running up under the search and settings buttons)
                            // (and every logo of about one weight, by the room its ink takes rather
                            // than by the box it fits: h6 read the films' logos twice the size of
                            // one another, a wide one filling 420 dp and a tall one a quarter of it)
                            modifier = ((if (com.lumera.app.os.NeonOs.active) LogoRules.size(inkRatio) else null)?.let { (w, h) -> Modifier.size((w / (1f - trail)).dp, h.dp) } ?: Modifier
                                .heightIn(max = if (com.lumera.app.os.NeonOs.active) LogoUnderButtons else logoH).widthIn(max = (if (com.lumera.app.os.NeonOs.active) 420.dp else 340.dp) / (1f - trail)))
                                .graphicsLayer { translationX = size.width * trail }
                        )
                        }
                        if (com.lumera.app.os.NeonOs.active && logoLate && !logoOk) ShelfTitle(shown.name, video)
                    } else {
                        // Neon Tokyo OS: with no logo, the title set plainly in the OS's own type, as the
                        // words under it are (round 33: a big tinted title read as a logo gone wrong)
                        ShelfTitle(shown.name, video)
                    }
                }
                // Neon Tokyo OS: beside a poster, the title in the OS's own type over the words
                // (round 34: the poster's own lettering was all there was to say what it is)
                if (posterBeside) BasicText(
                    shown.name,
                    modifier = Modifier.widthIn(max = 420.dp).riseIn(120, shown.id),
                    style = TextStyle(
                        fontFamily = OutfitFamily, fontSize = 26.sp, fontWeight = FontWeight.Medium, color = Color.White,
                        shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 18f)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(if (posterBeside) 6.dp else 10.dp))
                if (com.lumera.app.os.NeonOs.active) {
                    // Neon Tokyo OS: what it is, how long is left and how far, on one quiet line (h11: a
                    // line of its own, "Continue watching · Blender", outweighed the title's subtitle;
                    // where a bar shows how far, the words "Continue watching" say nothing more)
                    val bar = shown.progress in 0.02f..0.98f
                    val left = shelfLeft(shown.leftMs)
                    val (what, time) = ShelfLineRules.line(lineOf?.invoke(shown), episodeLabel(shown), shown.hasNewEpisode, bar, left)
                    val quiet = TextStyle(fontFamily = LocalHomeLook.current.font, fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White.copy(alpha = 0.76f), shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 1f), 12f))
                    // (the words first and the bar last, so the bar ends on the line the title
                    // and every line above it end on: h7 found it lined up with nothing, its
                    // start moving with the words after it)
                    Row(Modifier.height(ShelfLeftRow).riseIn(200, shown.id), verticalAlignment = Alignment.CenterVertically) {
                        if (what != null) BasicText(what, style = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (time != null) BasicText(if (what != null) " · $time" else time, style = quiet, maxLines = 1)
                        if (bar) {
                            if (what != null || time != null) Spacer(Modifier.width(14.dp))
                            Box(
                                Modifier
                                    // One length for every title (round 42: three lengths in three
                                    // shots, the longest across two faces)
                                    .size(120.dp, 4.dp)
                                    .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(2.dp))
                                    .drawBehind {
                                        // (white as the words are, as the music shelf's is; a
                                        // video's keeps YouTube's red)
                                        drawRoundRect(if (video) accent else Color.White, size = Size(size.width * shown.progress, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                                    }
                            )
                        }
                    }
                } else Row(Modifier.riseIn(200, shown.id), verticalAlignment = Alignment.CenterVertically) {
                    val where = episodeLabel(shown)
                    BasicText(
                        (if (shown.hasNewEpisode) "New episode" else "Continue watching") + (where?.let { "  ·  $it" } ?: ""),
                        style = TextStyle(fontFamily = LocalHomeLook.current.font, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.92f))
                    )
                    if (shown.progress in 0.02f..0.98f) {
                        Spacer(Modifier.width(14.dp))
                        Box(
                            Modifier
                                .size(120.dp, 4.dp)
                                .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(2.dp))
                                .drawBehind {
                                    drawRoundRect(accent, size = Size(size.width * shown.progress, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                                }
                        )
                    }
                }
                if (list.size > 1 && !com.lumera.app.os.NeonOs.active) {
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.indices.forEach { i ->
                            val lit = i == index
                            Box(
                                Modifier
                                    .size(if (lit) 18.dp else 6.dp, 6.dp)
                                    .background(if (lit) Color.White else Color.White.copy(alpha = 0.35f), RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
            if (shown.background.isNullOrBlank() && !shown.poster.isNullOrBlank()) {
                Spacer(Modifier.width(26.dp))
                // The poster standing sharp in a neon light, as the music shelf's cover
                AsyncImage(
                    model = shown.poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { loaded = loaded + shown.id },
                    onError = { failed = failed + shown.id },
                    modifier = Modifier
                        .riseIn(0, shown.id)
                        // OS: its foot level with the dots, where every title's words end, and so
                        // as clear of the tiles as the wide pictures' words (round 18: 4 px above them);
                        // a little smaller, so it stands clear of the top buttons too (round 24: 22 px
                        // under the settings button), the whole block 10 dp higher off the tiles
                        .size(if (com.lumera.app.os.NeonOs.active) ShelfFoot.POSTER * 2 / 3 else 112.dp, if (com.lumera.app.os.NeonOs.active) ShelfFoot.POSTER else 168.dp)
                        .drawBehind {
                            // The light fades out inside what is drawn, so it has no edge
                            val c = Offset(size.width / 2, size.height * 0.6f)
                            val r = size.height * 0.8f
                            drawCircle(
                                Brush.radialGradient(listOf(accent.copy(alpha = 0.5f), Color.Transparent), center = c, radius = r),
                                radius = r,
                                center = c
                            )
                        }
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            }
            }
        }
        val textModifier = Modifier.fillMaxSize().graphicsLayer { alpha = ready }
        if (com.lumera.app.os.NeonOs.active) AnimatedContent(
            entry,
            // Neon Tokyo OS: the old words go first, then the new ones come, so two title logos
            // never lie over each other mid-change (the picture keeps its slow crossfade)
            transitionSpec = { fadeIn(tween(380, delayMillis = 200, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(160)) },
            label = "shelfText",
            modifier = textModifier
        ) { shown -> shelfText(shown) }
        else Crossfade(entry, animationSpec = tween(300, delayMillis = 150), label = "shelfText", modifier = textModifier) { shown -> shelfText(shown) }
        // Neon Tokyo OS: the dots keep one place whatever the title, at the keyline on the row's
        // name line (round 25: beside a poster they stood with its words, 46 px higher and 170 px
        // further left than under a wide picture, so they jumped each time the shelf turned)
        if (com.lumera.app.os.NeonOs.active && list.size > 1) Row(
            Modifier
                .align(Alignment.TopEnd)
                // (over the row's name line: round 28 found them crowding the focused tile, round 31
                // standing on the "Watch & listen" line itself; since round 38 level with the tabs,
                // the block above them having moved up)
                // (round 60: on the tabs' own line they read as more tabs: 18 dp above it)
                .padding(end = Side, top = tabsTop - ShelfFoot.RISE + (if (now != null) 0.dp else 7.dp))
                .graphicsLayer { alpha = ready },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // (the remote's play key plays the title in front, as tvOS's Top Shelf lets it: said
            // once, small, on the dots' line, where it never moves the words)
            if (now != null) {
                PlayKeyHint(Modifier)
                Spacer(Modifier.width(16.dp))
            }
            list.indices.forEach { i ->
                // (its light grows with its length, so a dot on its way is never a white dot beside
                // a grey bar, as run 551's shelf caught mid turn)
                val f by androidx.compose.animation.core.animateFloatAsState(if (i == index) 1f else 0f, tween(320, easing = FastOutSlowInEasing), label = "shelfDot")
                Box(
                    Modifier
                        .size((6f + 12f * f).dp, 6.dp)
                        .background(Color.White.copy(alpha = 0.35f + 0.65f * f), RoundedCornerShape(3.dp))
                )
            }
        }
    }
}

/** The remote's play/pause key, drawn as a small key with its mark, then what it does here. */
@Composable
internal fun PlayKeyHint(modifier: Modifier, label: String = "Play") {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp, 20.dp)
                .background(Color.Black.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                .drawBehind {
                    drawRoundRect(Color.White.copy(alpha = 0.7f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2.dp.toPx()))
                    // ▶❚❚: a play mark and two bars
                    val h = size.height * 0.42f
                    val cy = size.height / 2f
                    val x0 = size.width * 0.27f
                    val tri = androidx.compose.ui.graphics.Path().apply {
                        moveTo(x0, cy - h / 2f); lineTo(x0 + h * 0.8f, cy); lineTo(x0, cy + h / 2f); close()
                    }
                    drawPath(tri, Color.White)
                    val bw = h * 0.22f
                    val bx = x0 + h * 0.95f
                    drawRect(Color.White, Offset(bx, cy - h / 2f), Size(bw, h))
                    drawRect(Color.White, Offset(bx + bw * 1.8f, cy - h / 2f), Size(bw, h))
                }
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            label,
            // (the shelf's one quiet size)
            style = TextStyle(fontFamily = LocalHomeLook.current.font, fontSize = 16.sp, fontWeight = FontWeight.Normal, color = Color.White.copy(alpha = 0.76f), shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 1f), 12f))
        )
    }
}

/** "1 h 12 min left" / "42 min left", or null when the length isn't known or almost nothing is left. */
private fun shelfLeft(ms: Long): String? {
    val min = ((ms + 30_000L) / 60_000L).toInt()
    if (min < 1) return null
    return if (min >= 60) "${min / 60} h ${min % 60} min left".replace(" 0 min", "") else "$min min left"
}

/** The picture the shelf shows for [this]: its wide backdrop, or else its poster. */
private val ContinueEntry.art: String?
    get() = background?.takeIf { it.isNotBlank() } ?: poster

/** The CI's preview: well-known films with Cinemeta's artwork, in place of a watch history. */
internal object TopShelfDemo {
    @Volatile var on = false
    val entries: List<ContinueEntry>
        get() = listOf(
            "tt0816692" to "Interstellar",
            // One with only a poster, as some addons give: it stands beside the words instead
            "tt0111161" to "The Shawshank Redemption",
            "tt1375666" to "Inception",
            "tt0903747" to "Breaking Bad"
        ).mapIndexed { i, (id, name) ->
            ContinueEntry(
                id = id, type = if (i == 3) "series" else "movie", name = name,
                poster = "https://images.metahub.space/poster/medium/$id/img",
                background = if (i == 1) null else "https://images.metahub.space/background/medium/$id/img",
                logo = "https://images.metahub.space/logo/medium/$id/img",
                progress = 0.25f + 0.2f * i, hasNewEpisode = false,
                season = if (i == 3) 3 else null, episode = if (i == 3) 7 else null,
                lastActivity = 0L,
                leftMs = longArrayOf(169, 142, 148, 47)[i] * 60_000L * (75 - 20 * i) / 100
            )
        }
}

private const val MAX = 5
private const val CYCLE_MS = 7_000L
private const val FAILED_AGAIN_MS = 5 * 60_000L

/** A shelf backdrop at screen size at most, one memory key for the fetch and the drawing. */
private fun shelfArt(context: android.content.Context, url: String): ImageRequest =
    ImageRequest.Builder(context).data(url).size(1920, 1080).precision(coil.size.Precision.INEXACT).crossfade(false)
        // (a video's thumbnail often carries a wide film's black bars inside it: critic h2 saw one
        // as a hard black band under the clock; they are cut off, so the picture fills edge to edge)
        .apply { if (url.contains("ytimg.com")) transformations(TrimBars) }
        .build()

/** Cuts off black letterbox bars baked into a picture (rows with nothing brighter than near black). */
private object TrimBars : coil.transform.Transformation {
    override val cacheKey = "trim-bars-v1"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        val w = input.width
        val h = input.height
        if (w < 16 || h < 16) return input
        val step = (w / 64).coerceAtLeast(1)
        val row = IntArray(w)
        fun dark(y: Int): Boolean {
            input.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val p = row[x]
                val l = (android.graphics.Color.red(p) * 3 + android.graphics.Color.green(p) * 6 + android.graphics.Color.blue(p)) / 10
                if (l > 30) return false
                x += step
            }
            return true
        }
        var top = 0
        while (top < h / 4 && dark(top)) top++
        var bottom = 0
        while (bottom < h / 4 && dark(h - 1 - bottom)) bottom++
        // (only real bars: a few rows of a dark picture's edge stay)
        if (top + bottom < h / 25) return input
        // (a little more, past the bar's soft edge from the video's compression)
        val cutTop = if (top > 0) (top + 2).coerceAtMost(h / 4) else 0
        val cutBottom = if (bottom > 0) (bottom + 2).coerceAtMost(h / 4) else 0
        return android.graphics.Bitmap.createBitmap(input, 0, cutTop, w, h - cutTop - cutBottom)
    }
}

/** Neon Tokyo OS: the same picture as its colours alone, for under the rows. */
private fun shelfSoft(context: android.content.Context, url: String): ImageRequest =
    ImageRequest.Builder(context).data(url).size(320, 180).transformations(if (url.contains("ytimg.com")) listOf(TrimBars, SoftArt) else listOf(SoftArt)).crossfade(false).build()

/** A picture's light and colours without its shapes: down to 24 x 14, then up again in steps. */
private object SoftArt : coil.transform.Transformation {
    override val cacheKey = "shelf-soft-v1"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        var w = 24
        var h = 14
        var b = android.graphics.Bitmap.createScaledBitmap(input, w, h, true)
        // The picture's colour where the shelf's words stand (its right, upper middle)
        var r = 0L; var g = 0L; var bl = 0L; var n = 0
        for (y in 2..7) for (x in 11..22) {
            val p = b.getPixel(x, y)
            r += android.graphics.Color.red(p); g += android.graphics.Color.green(p); bl += android.graphics.Color.blue(p); n++
        }
        val shade = Color((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
        while (w < 384) {
            w *= 2; h *= 2
            b = android.graphics.Bitmap.createScaledBitmap(b, w, h, true)
        }
        shelfShades[b] = shade
        return b
    }
}

/** [SoftArt]'s colour where the words stand, by the picture it made. */
private val shelfShades: MutableMap<android.graphics.Bitmap, Color> =
    java.util.Collections.synchronizedMap(java.util.WeakHashMap())

/** The same colour by backdrop link, once its soft copy is drawn: the words' pool takes its shade. */
private val shelfTints = androidx.compose.runtime.mutableStateMapOf<String, Color>()

/** A title with no logo (or one still coming), set in type. */
@Composable
private fun ShelfTitle(name: String, video: Boolean) {
    // Neon Tokyo OS: a video's title of two phrases stands as a title and its subtitle, the second
    // smaller under it (h9: "Big Buck Bunny 60fps 4K – Official / Blender Foundation…" broke mid-phrase)
    val (head, sub) = if (video && com.lumera.app.os.NeonOs.active) ShelfTitleRules.lines(name) else name to null
    val shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 18f)
    Column(horizontalAlignment = Alignment.End) {
        BasicText(
            head,
            style = if (com.lumera.app.os.NeonOs.active) TextStyle(
                // (a video's: smaller and in a narrower block, critic h4 found two 700 px lines of it)
                // (h10: beside its subtitle the title stands larger and bolder, so the two never
                // read as one size: 30 sp semibold over a 19 sp regular line)
                fontFamily = OutfitFamily, fontSize = if (sub != null) 30.sp else if (video) 25.sp else 32.sp, lineHeight = if (sub != null) 36.sp else if (video) 31.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
                fontWeight = if (sub != null) FontWeight.SemiBold else FontWeight.Medium, color = Color.White,
                textAlign = if (video) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Unspecified,
                // (two lines of near even length, as a heading is set: h6 read "Movie" alone on the second)
                lineBreak = if (video) androidx.compose.ui.text.style.LineBreak.Heading else androidx.compose.ui.text.style.LineBreak.Unspecified,
                shadow = shadow
            ) else TextStyle(fontFamily = LocalHomeLook.current.font, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White),
            // (a video's title is a sentence: two lines, the second cut at a word)
            maxLines = if (video && sub == null) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (video && com.lumera.app.os.NeonOs.active) Modifier.widthIn(max = 440.dp) else Modifier
        )
        if (sub != null) BasicText(
            sub,
            style = TextStyle(
                fontFamily = OutfitFamily, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Normal,
                color = Color.White.copy(alpha = 0.88f), textAlign = androidx.compose.ui.text.style.TextAlign.End, shadow = shadow,
                lineBreak = androidx.compose.ui.text.style.LineBreak.Heading
            ),
            // (h11: a long one across the picture's middle: two even lines in a narrower block)
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp).widthIn(max = 370.dp)
        )
    }
}

/** Neon Tokyo OS: how a video's title is set on the shelf. */
internal object ShelfTitleRules {
    /** A title that fits one line at the shelf's size (25 sp, 440 dp wide), about. */
    const val LINE = 32

    /** A subtitle that fits one line at its smaller size (20 sp, 440 dp wide), about. */
    const val SUB = 44

    /**
     * A spaced hyphen as the dash it stands for ("Spring – Blender Open Movie"), and a title too long
     * for one line that is two phrases split at that dash: the first as the title, the second as its
     * subtitle with the dash dropped, as a title and its subtitle stand (h8: "Tears of Steel -
     * Blender / VFX Open Movie" broke mid-phrase); otherwise left whole to the balanced breaks.
     */
    fun lines(name: String): Pair<String, String?> {
        val dashed = name.trim().replace(" - ", " \u2013 ")
        if (dashed.length <= LINE) return dashed to null
        val parts = dashed.split(" \u2013 ")
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank() || parts[0].length > LINE - 2 || parts[1].length > SUB) return dashed to null
        return parts[0] to parts[1]
    }

    /** [lines] as one string, the subtitle on a line of its own. */
    fun video(name: String): String = lines(name).let { (head, sub) -> if (sub == null) head else head + "\n" + sub }
}

/** Neon Tokyo OS: a title logo as the shelf draws it: read in software (its ink is looked at) and cut to its ink. */
private fun shelfLogo(context: android.content.Context, logo: String): ImageRequest =
    ImageRequest.Builder(context).data(logo).allowHardware(false).memoryCacheKey("soft10:$logo").transformations(ShelfLogo).build()

/** Neon Tokyo OS: the tallest a Top Shelf logo stands, so its top stays below the round buttons. */
private val LogoUnderButtons = 64.dp

/** The height of the shelf's one quiet line ("Blender · 6 min left" and its bar). */
private val ShelfLeftRow = 20.dp

/** Neon Tokyo OS: where the Top Shelf's block and its Play line stand over the tabs. */
internal object ShelfFoot {
    /** The Play line's top, this far over the tabs' own. */
    val RISE = 16.dp

    /** The room a logo or a title set in type stands at the foot of. */
    val LOGO = 104.dp

    /** A standing poster's height: under the top buttons, over the Play line. */
    val POSTER = 97.dp

    /** The block's top, so its foot ends a little over the Play line; a [poster]'s a little more. */
    fun top(tabsTop: Dp, poster: Boolean): Dp =
        if (poster) tabsTop - RISE - 9.dp - POSTER else tabsTop - RISE - 6.dp - ShelfLeftRow - 10.dp - LOGO
}

/** Neon Tokyo OS: the shelf's one quiet line under a title. */
internal object ShelfLineRules {
    private const val GOING_ON = "Continue watching"

    /**
     * What it is, and how long is left: a video's own [line] ("Continue watching · Blender"), or a
     * film's or an episode's ("S3 E7"). Where a bar or the time left says it is part way,
     * "Continue watching" is left out; with nothing else to say, it stays.
     */
    fun line(line: String?, episode: String?, new: Boolean, bar: Boolean, left: String?): Pair<String?, String?> {
        val partway = bar || left != null
        val what = if (line != null) {
            if (partway) line.removePrefix(GOING_ON).removePrefix(" · ").ifBlank { null } else line
        } else listOfNotNull(if (new) "New episode" else if (partway) null else GOING_ON, episode).joinToString(" · ").ifBlank { null }
        return what to left
    }
}

/**
 * Neon Tokyo OS: a Top Shelf logo's size, in dp, so logos of every shape stand at about one weight:
 * the same room for their ink ([AREA] dp²), no taller than the space under the round buttons and
 * no wider than the words under them, as the Apple TV app sizes its title art by eye.
 */
internal object LogoRules {
    const val AREA = 10_500f
    const val MAX_H = 64f
    const val MIN_H = 34f
    const val MAX_W = 420f

    /** Width and height of a logo whose ink is [ratio] times as wide as it is tall; null while not known. */
    fun size(ratio: Float): Pair<Float, Float>? {
        if (ratio <= 0f || ratio.isNaN() || ratio.isInfinite()) return null
        var h = kotlin.math.sqrt(AREA / ratio).coerceIn(MIN_H, MAX_H)
        if (h * ratio > MAX_W) h = MAX_W / ratio
        return h * ratio to h
    }
}

/** The share of its width that [ShelfLogo]'s trail adds to a logo picture, by picture. */
private val shelfTrails: MutableMap<android.graphics.Bitmap, Float> =
    java.util.Collections.synchronizedMap(java.util.WeakHashMap())

/** A steady grain value in 0..1 for a pixel of a trail. */
private fun grain(x: Int, y: Int): Float {
    var v = x * -0x61C8864F + y * -0x7A143589
    v = v xor (v ushr 15); v *= 0x2C1B3C6D; v = v xor (v ushr 12); v *= 0x297A2D39; v = v xor (v ushr 15)
    return (v and 0xFFFF) / 65536f
}

/** What the Top Shelf made of a logo's edge, for the CI's log (the logos can't be fetched outside it). */
private fun shelfLog(what: String, w: Int, h: Int) = android.util.Log.i("ShelfLogo", "${w}x$h: $what")

/**
 * Neon Tokyo OS: a streak cut flat at a logo picture's right edge (Interstellar's dust) carried on
 * past the edge, narrowing and breaking up into grains as it goes, the way its other end thins
 * out, so it ends in the sky instead of in a straight cut. The letters are left as they are. Null
 * when the edge is no cut streak: a letter's edge there is fainter than a few columns in (a curve),
 * or its longest stroke is short (an E's arms) or the whole height (a stem) and one even colour,
 * where a cut streak is as dense at the edge as further in, a band of it, and rough inside.
 */
private fun trailed(b: android.graphics.Bitmap): android.graphics.Bitmap? {
    val w = b.width
    val h = b.height
    if (h < 12) return null
    val px = IntArray(w * h)
    b.getPixels(px, 0, w, 0, 0, w, h)
    // The edge: the first column from the right with ink in a fifth of its rows (the crop to the ink
    // may leave a column or two of stray grains, or one softened by the scaling, outside the cut)
    fun inkRowsAt(x: Int): Int { var n = 0; for (y in 0 until h) if ((px[y * w + x] ushr 24) > 40) n++; return n }
    val inkEdge = (w - 1 downTo maxOf(0, w - 4)).firstOrNull { inkRowsAt(it) >= h * 0.2f } ?: return null.also { shelfLog("no edge ink", w, h) }
    // A cut may be feathered over its last pixel or three (Interstellar's: its last column held an
    // eighth of the ink three columns in, so it read as a logo fading out by design and kept its cut,
    // run 50434394743): the cut is taken where the full ink starts, a few columns in at most
    fun sumAt(x: Int): Long { var n = 0L; for (y in 0 until h) n += px[y * w + maxOf(0, x)] ushr 24; return n }
    val edge = (0..4).map { inkEdge - it }.firstOrNull { x -> x >= 0 && sumAt(x) >= 0.6f * (1..6).maxOf { sumAt(x - it) } } ?: inkEdge
    var edgeSum = 0L
    var innerSum = 0L
    for (y in 0 until h) {
        edgeSum += px[y * w + edge] ushr 24
        innerSum += px[y * w + maxOf(0, edge - 3)] ushr 24
    }
    if (edgeSum < innerSum * 0.6f) return null.also { shelfLog("edge fainter ($edgeSum < $innerSum)", w, h) }
    fun lum(c: Int) = ((c shr 16) and 255) * 0.299f + ((c shr 8) and 255) * 0.587f + (c and 255) * 0.114f
    // In each of the last three columns, the longest run of ink: a cut streak's stands a good part
    // of the height but not all of it (a letter's stem does), and it is rough inside, dust, where
    // a letter's stroke is one even colour or a smooth gradient (round 22: Interstellar's streak is
    // dense at the cut, so counting the grains alone missed it)
    var share = 0f
    var rough = 0f
    for (i in 0 until 3) {
        val x = maxOf(0, edge - i)
        var bestFrom = 0
        var bestTo = 0
        var from = -1
        for (y in 0..h) {
            val on = y < h && (px[y * w + x] ushr 24) > 40
            if (on && from < 0) from = y
            if (!on && from >= 0) {
                if (y - from > bestTo - bestFrom) { bestFrom = from; bestTo = y }
                from = -1
            }
        }
        share += (bestTo - bestFrom).toFloat() / h
        if (bestTo - bestFrom >= 8) {
            var sum = 0f
            var n = 0
            var prev = -1f
            for (y in bestFrom + 2 until bestTo - 2) {
                val c = px[y * w + x]
                val v = (c ushr 24) * lum(c) / 255f
                if (prev >= 0f) { sum += kotlin.math.abs(v - prev); n++ }
                prev = v
            }
            if (n > 0) rough += sum / n
        }
    }
    share /= 3f
    rough /= 3f
    // Or a light band behind dark letters, cut at the edge (run 181's log: Interstellar's streak is
    // solid white there, all but the whole height, smooth: share .95, rough 0), where a letter at
    // the edge of a logo of light letters has no dark letters beside it
    var lit = 0f
    var litRows = 0
    for (y in 0 until h) {
        val c = px[y * w + edge]
        if ((c ushr 24) > 40) { lit += lum(c); litRows++ }
    }
    val edgeLum = if (litRows > 0) lit / litRows else 0f
    var dark = 0
    for (c in px) if ((c ushr 24) > 200 && lum(c) < 90f) dark++
    val darkShare = dark.toFloat() / (w * h)
    // The letters in a band may be cut out of it rather than printed dark on it (run 50379615568:
    // Interstellar's are, dark 0.000): then the band itself says so, solid ink right across the
    // last eighth of the width above and below them, where letters always leave a gap between two
    // (every pixel of the row: at 80 % Inception's N passed for a band, run 50434394743)
    var solid = 0
    val span = (w * 0.12f).toInt().coerceAtLeast(8)
    for (y in 0 until h) {
        var whole = true
        for (x in maxOf(0, edge - span)..edge) if ((px[y * w + x] ushr 24) <= 40) { whole = false; break }
        if (whole) solid++
    }
    val solidShare = solid.toFloat() / h
    val dust = share in 0.25f..0.9f && rough >= 3f
    val band = share >= 0.5f && edgeLum > 170f && (darkShare > 0.008f || solidShare >= 0.15f)
    shelfLog("edge ${w - 1 - edge} in, share ${"%.2f".format(share)}, rough ${"%.1f".format(rough)}, light ${edgeLum.toInt()}, dark ${"%.3f".format(darkShare)}, solid ${"%.2f".format(solidShare)}", w, h)
    if (!dust && !band) return null
    // (any stray grains right of the cut are left off: the trail starts at the cut itself)
    val keep = edge + 1
    val trail = (w * 0.16f).toInt().coerceIn(12, 160)
    val m = (w / 80).coerceIn(3, 4)
    // The last few columns, a letter's dark ink in a light streak marked (Interstellar's R stands
    // a few pixels from the edge), and their average with that ink left out to stand in for it
    val ink = Array(m) { BooleanArray(h) }
    val sumA = FloatArray(h)
    val sumR = FloatArray(h)
    val sumG = FloatArray(h)
    val sumB = FloatArray(h)
    val count = IntArray(h)
    for (i in 0 until m) {
        val x = maxOf(0, keep - 1 - i)
        var lit = 0f
        var all = 0f
        for (y in 0 until h) {
            val c = px[y * w + x]
            val a = (c ushr 24) / 255f
            lit += lum(c) * a
            all += a
        }
        val mean = if (all > 0f) lit / all else 0f
        for (y in 0 until h) {
            val c = px[y * w + x]
            val a = (c ushr 24) / 255f
            if (a > 0.25f && lum(c) < 0.55f * mean) { ink[i][y] = true; continue }
            // (or a letter cut out of the band: clear where the cut edge itself is solid)
            if (i > 0 && a < 0.25f && (px[y * w + edge] ushr 24) > 200) { ink[i][y] = true; continue }
            sumA[y] += a
            sumR[y] += ((c shr 16) and 255) * a
            sumG[y] += ((c shr 8) and 255) * a
            sumB[y] += (c and 255) * a
            count[y]++
        }
    }
    var weight = 0f
    var middle = 0f
    for (y in 0 until h) {
        val a = if (count[y] > 0) sumA[y] / count[y] else 0f
        weight += a
        middle += y * a
    }
    val cy = if (weight > 0f) middle / weight else h / 2f
    val wide = keep + trail
    val out = IntArray(wide * h)
    for (y in 0 until h) System.arraycopy(px, y * w, out, y * wide, keep)
    for (j in 0 until trail) {
        val t = (j + 1f) / trail
        val fall = Math.pow((1f - t).toDouble(), 1.5).toFloat()
        val k = j % (2 * m)
        val i = if (k < m) k else 2 * m - 1 - k
        val jitter = Math.round((grain(j, 7) - 0.5f) * 6f * t)
        for (y in 0 until h) {
            val ys = Math.round(cy + (y - cy) * (1f + 0.7f * t)) + jitter
            if (ys < 0 || ys >= h) continue
            if (grain(j, y) < t * 0.9f) continue
            val a: Float
            val rgb: Int
            if (ink[i][ys]) {
                if (count[ys] == 0 || sumA[ys] <= 0f) continue
                a = sumA[ys] / count[ys]
                rgb = ((sumR[ys] / sumA[ys]).toInt().coerceIn(0, 255) shl 16) or
                    ((sumG[ys] / sumA[ys]).toInt().coerceIn(0, 255) shl 8) or (sumB[ys] / sumA[ys]).toInt().coerceIn(0, 255)
            } else {
                val c = px[ys * w + maxOf(0, keep - 1 - i)]
                a = (c ushr 24) / 255f
                rgb = c and 0xFFFFFF
            }
            // (light grains only: the streak's dark haze carried past the cut stood as a dark box
            // round the trail over the night sky, round 36)
            val light = ((lum(rgb) - 70f) / 90f).coerceIn(0f, 1f)
            val alpha = (a * fall * light * 255f).toInt().coerceIn(0, 255)
            if (alpha > 0) out[y * wide + keep + j] = (alpha shl 24) or rgb
        }
    }
    val result = android.graphics.Bitmap.createBitmap(out, wide, h, android.graphics.Bitmap.Config.ARGB_8888)
    shelfTrails[result] = trail.toFloat() / wide
    shelfLog("trailed by $trail", w, h)
    return result
}

/** True when a logo has no see-through corners: a picture with the logo in it, not a cut-out. */
private fun boxedLogo(d: android.graphics.drawable.Drawable): Boolean = runCatching {
    val b = (d as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return false
    if (b.config == android.graphics.Bitmap.Config.HARDWARE) return false
    if (!b.hasAlpha()) return true
    val w = b.width - 1; val h = b.height - 1
    if (w < 8 || h < 8) return false
    // A ring two pixels in from the edge: a cut-out logo cropped to its ink touches the edge only
    // where a letter does, a picture with its own box is solid nearly all the way round (round 36:
    // a box with soft or rounded corners passed the four-corner test)
    var solid = 0; var all = 0
    fun at(x: Int, y: Int) { all++; if (android.graphics.Color.alpha(b.getPixel(x, y)) > 235) solid++ }
    for (x in 2..w - 2 step 3) { at(x, 2); at(x, h - 2) }
    for (y in 2..h - 2 step 3) { at(2, y); at(w - 2, y) }
    val boxed = solid >= all * 0.8f
    shelfLog(if (boxed) "boxed ($solid of $all solid round the edge): the name in type" else "cut out ($solid of $all solid round the edge)", b.width, b.height)
    boxed
}.getOrDefault(false)

/**
 * Neon Tokyo OS: a Top Shelf title logo cropped to its ink (as the film app's logos are), and a
 * streak cut flat at its right edge (Interstellar's dust) faded out over the last few per cent of
 * the picture, quickly at the very edge and gently further in, so it ends in a soft trail rather
 * than a straight cut. Letters standing at the edge are solid strokes, not dust, and are left as
 * they are. (Rounds 17 to 20: a wide fade took letters with it; a strip drawn out past the edge
 * came out dark.)
 */
private object ShelfLogo : coil.transform.Transformation {
    override val cacheKey = "neon-shelf-logo-10"

    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        val cropped = com.lumera.app.ui.components.LogoTransformation.transform(input, size)
        val b = if (cropped.isMutable && cropped.config == android.graphics.Bitmap.Config.ARGB_8888) cropped
            else cropped.copy(android.graphics.Bitmap.Config.ARGB_8888, true) ?: return cropped
        val w = b.width
        val h = b.height
        if (!b.hasAlpha() || w < 40) return b
        // A dense streak cut at the edge goes on past it (round 22: Interstellar's is solid white
        // there, so the fade below, made for half-clear dust, left it as it was)
        trailed(b)?.let { return it }
        // The ink a few columns in from the edge: dust is part half-clear and stands a good part
        // of the height; a letter is solid
        val cols = IntArray(4 * h)
        b.getPixels(cols, 0, 4, w - 5, 0, 4, h)
        var solid = 0
        var partial = 0
        val rows = BooleanArray(h)
        for (y in 0 until h) for (x in 0 until 4) {
            val a = cols[y * 4 + x] ushr 24
            if (a > 235) solid++ else if (a > 40) partial++
            if (a > 40) rows[y] = true
        }
        if (rows.count { it } < h * 0.3f || partial < solid * 0.4f) return b
        val fade = (w * 0.06f).toInt().coerceIn(8, 72)
        // and across the whole width the fade would take: dust stays half-clear all the way in,
        // where a letter's edge is a pixel or two of soft ink before its solid stroke (run 161
        // faded Inception's N)
        val band = IntArray(fade * h)
        b.getPixels(band, 0, fade, w - fade, 0, fade, h)
        var inkIn = 0
        var softIn = 0
        for (c in band) {
            val a = c ushr 24
            if (a > 40) { inkIn++; if (a <= 235) softIn++ }
        }
        if (inkIn == 0 || softIn < inkIn * 0.55f) return b
        // The trail runs on in from the edge until a letter's solid stroke stands in a column:
        // the whole of it fades (round 21: a fade over the last few per cent still read as a cut)
        var start = w - fade
        val col = IntArray(h)
        val limit = (w * 0.72f).toInt()
        var x = w - fade - 1
        while (x >= limit) {
            b.getPixels(col, 0, 1, x, 0, 1, h)
            var ink = 0
            var hard = 0
            for (c in col) {
                val a = c ushr 24
                if (a > 40) { ink++; if (a > 235) hard++ }
            }
            if (hard > 2 && hard > ink * 0.45f) break
            start = x
            x--
        }
        val span = w - start
        val line = IntArray(span)
        for (y in 0 until h) {
            b.getPixels(line, 0, span, start, y, span, 1)
            for (i in 0 until span) {
                // 1 where the trail starts, 0 at the edge, eased at both ends so no line shows
                val t = (span - 1 - i).toFloat() / (span - 1).coerceAtLeast(1)
                val keep = t * t * (3f - 2f * t)
                val c = line[i]
                // (getPixels gives the colour unpremultiplied: only the alpha fades, so the
                // trail keeps its own light instead of going dark)
                val a = ((c ushr 24) * keep).toInt()
                line[i] = (a shl 24) or (c and 0xFFFFFF)
            }
            b.setPixels(line, 0, span, start, y, span, 1)
        }
        return b
    }
}
