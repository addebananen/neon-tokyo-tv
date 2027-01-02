package com.lumera.app.youtube.ui

import com.lumera.app.ui.motion.osTopFade
import com.lumera.app.ui.motion.osBottomFade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtModel
import com.lumera.app.youtube.YtMusicApi
import com.lumera.app.youtube.YtMusicParse
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtScreen
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import com.lumera.app.youtube.YtPagesKept
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.PlayArrow
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.tween

/**
 * Neon Tokyo OS: a YouTube Music page. An album or a playlist as a music app shows one: its
 * cover large at the left with its name, who made it and when, Play and Shuffle under them, and
 * its songs in order as a list beside it, numbered, with their times; what YouTube Music puts
 * after (more by the artist, other versions) follows as rows. An artist: their picture and name,
 * Shuffle and a radio, then their top songs, albums, singles, videos and the artists like them.
 */
@Composable
fun YtMusicPageScreen(
    model: YtModel,
    screen: YtScreen.MusicPage,
    open: OpenCard,
    onPlay: (songs: List<YtVideo>, shuffle: Boolean) -> Unit,
    onRadio: (YtVideo) -> Unit,
    onRadioList: (List<YtVideo>) -> Unit = { it.firstOrNull()?.let(onRadio) }
) {
    // (Neon Tokyo OS: Try again, or the network coming back, asks for a page that failed again)
    var attempt by remember(screen.id) { mutableStateOf(0) }
    val os = com.lumera.app.os.NeonOs.active
    val place = LocalYtPlace.current
    // (Neon Tokyo OS: one opened before stands there at once, read afresh behind it when it has
    // been a while; come back to with Back it stays as it was: [YtPagesKept])
    val kept = remember(screen.id) { if (os) YtPagesKept.musicPage(screen.id) else null }
    val state by produceState<Pair<Boolean, YtMusicApi.MusicPage?>>((kept == null) to (kept?.page as? YtMusicApi.MusicPage), screen.id, attempt) {
        if (attempt == 0 && kept != null && YtPagesKept.fresh(kept, place?.back == true, list = screen.id.startsWith("VL"))) return@produceState
        if (value.second == null) value = true to null
        val got = runCatching { if (os) YtPagesKept.read(screen.id) { part -> if (value.second == null) value = false to part } else YtMusicApi.page(screen.id) }.getOrNull()
        if (!isActive) return@produceState
        // (a page that can't be read afresh stays as it was, and so does one longer than what came before a
        // part of it failed: the song in focus went with the end of the list; critic round 75)
        val less = got?.cut == true && (value.second?.songs?.size ?: 0) > got.songs.size
        if ((got != null && !less) || value.second == null) value = false to got else if (less) value = false to value.second?.copy(comes = false, cut = true)
    }
    // (a part of the list that didn't come is asked for again, and at once as the network is back)
    if (os) LaunchedEffect(screen.id, attempt, state.second?.cut) {
        if (state.second?.cut != true || attempt > 12) return@LaunchedEffect
        kotlinx.coroutines.withTimeoutOrNull((6_000L * (attempt + 1)).coerceAtMost(60_000L)) { model.networkBack.first() }
        attempt++
    }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(screen.id) {
        model.networkBack.collect { if (!state.first && state.second == null) attempt++ }
    }
    val (loading, came) = state
    // (Neon Tokyo OS: until it comes, the page as its card knew it: the cover, the name, whose it is,
    // in their places, the songs still shapes)
    val stub = remember(screen) { if (os) stubOf(screen) else null }
    // (it didn't come: the page stays as its card knew it, with Play's wish kept, and says why under it; the page
    // was torn down after Play had said "Starting"; critic round 79)
    val failed = os && !loading && came == null && stub != null
    val page = came ?: stub.takeIf { loading || failed }
    val first = remember { FocusRequester() }
    // (come back to, and it didn't open: its first button has the focus all the same; critic round 80)
    LaunchedEffect(failed) { if (failed && place?.back == true) place.settle(first) }
    // (Neon Tokyo OS: its buttons stand from the first frame, so the first of them has the focus then)
    LaunchedEffect(came != null, stub != null && loading) { if (came != null || (stub != null && loading && place?.back != true)) place.settle(first) }
    val artist = (page?.type ?: YtMusicApi.pageTypeOf(screen.id)) == YtMusicParse.Type.Artist
    // (its shapes only once there is a wait to speak of: on a fast line they were a flash; critic round 75)
    val shapes = com.lumera.app.os.rememberOsWait(loading && page == null)
    Box(Modifier.fillMaxSize()) {
        YtBackground()
        // (Neon Tokyo OS: an album's or playlist's own colours wash in from the top, the cover
        // shrunk to a few pixels and grown back soft, as YouTube Music's own pages are lit by
        // theirs: whole-OS critic round 55 found the album page without a wash, m-112)
        // (and an artist's with a wide picture, so the night on its left is of the same light)
        val art = page?.thumb?.takeIf { com.lumera.app.os.NeonOs.active && (!artist || page.banner != null) && it.isNotBlank() }
        if (art != null) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val wash = remember(art) {
                coil.request.ImageRequest.Builder(context).data(art).size(8, 8)
                    .precision(coil.size.Precision.EXACT).transformations(Dusk).crossfade(400).build()
            }
            AsyncImage(
                wash, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.62f)
                    .graphicsLayer { alpha = 0.34f; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black.copy(alpha = 0.6f), 1f to Color.Transparent),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
            )
        }
        // (Neon Tokyo OS: on Home's keyline, a page of its own)
        androidx.compose.runtime.CompositionLocalProvider(LocalYtGutter provides if (com.lumera.app.os.NeonOs.active) YtPageGutter else Yt.Gutter) {
        when {
            loading && page == null && com.lumera.app.os.NeonOs.active && eyebrowOf(screen.id, null) != "ARTIST" -> if (shapes) AlbumWaiting(screen.title, eyebrowOf(screen.id, null))
            loading && page == null -> Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
                SectionTitle(screen.title, eyebrowOf(screen.id, null), Modifier.padding(start = LocalYtGutter.current, bottom = 18.dp))
                YtSkeletonRows(square = true)
            }
            page == null -> Column(Modifier.fillMaxSize().padding(top = 44.dp)) {
                SectionTitle(screen.title, eyebrowOf(screen.id, null), Modifier.padding(start = LocalYtGutter.current, bottom = 18.dp))
                if (com.lumera.app.os.NeonOs.active) RetryNote("YouTube Music didn't open this page") { attempt++ }
                else EmptyNote("YouTube Music didn't open this page. Try again in a moment")
            }
            artist -> ArtistPage(model, page, first, open, onPlay, onRadio, onRadioList, waiting = came == null, failed = if (failed) ({ attempt++ }) else null)
            // (an album or playlist played from its page is kept for Listen again: function critic round 14)
            // (the rest goes behind a song picked once that plays, not into what played before it: critic round 75)
            else -> AlbumPage(model, page, first, { v, r, music -> if (r?.items === page.songs) com.lumera.app.youtube.YtPlayback.restOf = if (page.comes || page.cut) page.songs to restOf(page) else null; open(v, r, music) }, { songs, shuffle ->
                if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.MusicListens.addPage(page)
                onPlay(songs, shuffle)
                goOn(page)
            }, onRadio, onRadioList, waiting = came == null, failed = if (failed) ({ attempt++ }) else null)
        }
        }
    }
}

/** Neon Tokyo OS: played while only its first hundred were here: the rest come behind them once they are. */
private fun goOn(page: YtMusicApi.MusicPage) {
    if (page.comes || page.cut) com.lumera.app.youtube.YtPlayback.goOnWith(page.songs, restOf(page))
}
/** All the songs of [page], as kept once they are here, else as they come. */
private fun restOf(page: YtMusicApi.MusicPage): suspend () -> List<YtVideo> = {
    ((YtPagesKept.musicPage(page.id)?.page as? YtMusicApi.MusicPage)?.takeIf { !it.comes && !it.cut } ?: YtPagesKept.read(page.id))?.songs.orEmpty()
}

/**
 * Neon Tokyo OS: a few pixels of a sleeve as light on the night: what is brighter than a third is
 * brought down to it, its colour kept, and white or grey leans to the night's blue: a white sleeve
 * made its album's page a grey slab (looks critic round 66).
 */
internal object Dusk : coil.transform.Transformation {
    override val cacheKey = "dusk-v1"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        val out = input.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
        for (y in 0 until out.height) for (x in 0 until out.width) out.setPixel(x, y, duskOf(out.getPixel(x, y)))
        return out
    }
}

/** [p] (ARGB) no brighter than a third, and a colourless one bluer, as night is. */
internal fun duskOf(p: Int): Int {
    val r = p shr 16 and 255
    val g = p shr 8 and 255
    val b = p and 255
    val light = (r * 3 + g * 6 + b) / 10
    val k = if (light > 104) 104f / light else 1f
    val most = maxOf(r, g, b)
    // (0: grey or white, 1: a colour of its own)
    val own = if (most == 0) 0f else ((most - minOf(r, g, b)).toFloat() / most / 0.25f).coerceIn(0f, 1f)
    fun c(v: Int, night: Float) = (v * k * (own + (1f - own) * night)).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (c(r, 0.42f) shl 16) or (c(g, 0.56f) shl 8) or c(b, 0.95f)
}

/** Neon Tokyo OS: [screen]'s page as far as the card that opened it knew it. */
private fun stubOf(screen: YtScreen.MusicPage): YtMusicApi.MusicPage {
    val card = YtPagesKept.card(screen.id)
    val type = YtMusicApi.pageTypeOf(screen.id)
    return YtMusicApi.MusicPage(
        id = screen.id, type = type, title = screen.title.ifBlank { card?.title.orEmpty() }, subtitle = "",
        artist = if (type == YtMusicParse.Type.Artist) "" else card?.channel?.ifBlank { null } ?: card?.subtitle.orEmpty(),
        thumb = card?.thumb, description = "", songsTitle = "", songs = emptyList(), shelves = emptyList(),
        banner = if (type == YtMusicParse.Type.Artist) com.lumera.app.youtube.ArtistPictures.known(screen.id) else null
    )
}

/** Neon Tokyo OS: a page whose songs didn't come, under the head its card knew: why, and the way to ask again. */
@Composable
private fun PageMissing(again: () -> Unit) {
    val away = com.lumera.app.youtube.YtPlayback.offline.collectAsState().value || !com.lumera.app.youtube.YtPlayback.onlineNow()
    RetryNote(if (away) "No network. The songs come by themselves when it is back" else "YouTube Music didn\u2019t open this page", take = false) { again() }
}

/**
 * Neon Tokyo OS: a record's songs on their way: nothing under its sleeve for a moment, its buttons are there
 * to press; then it is said, once. Six grey bars stood there (looks critics round 78 and 79).
 */
@Composable
internal fun SongsComing(modifier: Modifier = Modifier, numbered: Boolean = false) {
    // (an album's numbers in their places after a moment, the names come in beside them; the words alone read as
    // a fault; looks critic round 80)
    val rows = remember { androidx.compose.animation.core.Animatable(0f) }
    val late = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) { delay(600); if (numbered) rows.animateTo(0.28f, tween(160)); delay(if (numbered) 2_240 else 900); late.animateTo(1f, tween(200)) }
    if (numbered) Column(modifier) {
        repeat(6) { i ->
            Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = Yt.body(14.sp, Yt.Text), maxLines = 1, textAlign = TextAlign.End, modifier = Modifier.width(36.dp).graphicsLayer { alpha = rows.value })
                if (i == 0) Text("Getting the songs", style = Yt.body(14.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(start = 18.dp).graphicsLayer { alpha = late.value })
            }
        }
    } else Text("Getting the songs", style = Yt.body(14.sp, Yt.Muted), maxLines = 1, modifier = modifier.padding(vertical = 8.dp).graphicsLayer { alpha = late.value })
}

/** Neon Tokyo OS: a list of songs still on its way: their covers and words as breathing shapes, where they will stand. */
@Composable
private fun WaitingTracks(rows: Int, covers: Boolean, columns: Int = 1) {
    val breath = loadingBreath()
    Row(Modifier.fillMaxWidth().padding(horizontal = LocalYtGutter.current), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(columns) { c ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (covers) 6.dp else 1.dp)) {
                repeat(rows) { r ->
                    Row(
                        // (an album's own are one line each, a playlist's have the singer under the name)
                        Modifier.widthIn(max = 640.dp).fillMaxWidth().height(if (covers) 54.dp else 36.dp).drawBehind {
                            val a = 0.5f + 0.5f * breath.value
                            if (!covers) {
                                drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(16.dp.toPx(), 13.dp.toPx()), androidx.compose.ui.geometry.Size(12.dp.toPx(), 10.dp.toPx()), CornerRadius(3.dp.toPx()), alpha = 0.08f * a)
                                drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(46.dp.toPx(), 12.5.dp.toPx()), androidx.compose.ui.geometry.Size((size.width - 46.dp.toPx()) * floatArrayOf(0.42f, 0.56f, 0.34f, 0.48f, 0.38f)[r % 5], 11.dp.toPx()), CornerRadius(5.5.dp.toPx()), alpha = 0.11f * a)
                                return@drawBehind
                            }
                            val x = if (covers) 58.dp.toPx() else 46.dp.toPx()
                            if (covers) drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(0f, 7.dp.toPx()), androidx.compose.ui.geometry.Size(40.dp.toPx(), 40.dp.toPx()), CornerRadius(6.dp.toPx()), alpha = 0.1f * a)
                            else drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(16.dp.toPx(), 22.dp.toPx()), androidx.compose.ui.geometry.Size(12.dp.toPx(), 10.dp.toPx()), CornerRadius(3.dp.toPx()), alpha = 0.08f * a)
                            // (not all of one length, as names are)
                            val w = (size.width - x) * floatArrayOf(0.42f, 0.56f, 0.34f, 0.48f, 0.38f)[(r + c * 2) % 5]
                            drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(x, 14.dp.toPx()), androidx.compose.ui.geometry.Size(w, 11.dp.toPx()), CornerRadius(5.5.dp.toPx()), alpha = 0.11f * a)
                            drawRoundRect(Color.White, androidx.compose.ui.geometry.Offset(x, 32.dp.toPx()), androidx.compose.ui.geometry.Size(w * 0.55f, 9.dp.toPx()), CornerRadius(4.5.dp.toPx()), alpha = 0.07f * a)
                        }
                    ) { }
                }
            }
        }
    }
}

/**
 * Neon Tokyo OS: [page]'s own radio: one of its songs plays at the press, the radio comes behind it. A
 * song never turned down here, and not always the first of them.
 */
private fun radioFrom(page: YtMusicApi.MusicPage, onRadio: (YtVideo) -> Unit) {
    val nope = com.lumera.app.youtube.MusicListens.disliked()
    val some = page.songs.filter { it.playable && it.id !in nope }.take(5)
    val seed = com.lumera.app.youtube.YtDrawn.take(some) ?: some.randomOrNull() ?: page.songs.firstOrNull() ?: return
    android.util.Log.i("NeonYouTube", "page radio ${page.id}: ${seed.id} first")
    onRadio(seed)
    page.radioId?.let { com.lumera.app.youtube.YtPlayback.radioBehind(seed, it, "Radio from ${page.title}") }
}

private fun eyebrowOf(id: String, page: YtMusicApi.MusicPage?): String = when (page?.type ?: YtMusicApi.pageTypeOf(id)) {
    YtMusicParse.Type.Artist -> "ARTIST"
    YtMusicParse.Type.Playlist -> "PLAYLIST"
    else -> page?.subtitle?.substringBefore(" • ")?.uppercase()?.takeIf { it.length in 2..12 } ?: "ALBUM"
}

/** "Queen · 1975 · 12 songs · 43 min": the line under an album's name. */
private fun factsOf(page: YtMusicApi.MusicPage): String {
    val parts = page.subtitle.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }.drop(1)
    val total = page.songs.sumOf { it.durationMs }
    val count = if (page.comes) 0 else page.songs.size
    return (listOfNotNull(page.artist.ifBlank { null }) + parts +
        listOfNotNull(if (count > 0) "$count ${if (count == 1) "song" else "songs"}" else null, if (total > 0 && !page.comes) ((total + 30_000) / 60_000).let { m -> if (m >= 60 && com.lumera.app.os.NeonOs.active) "${m / 60} h ${m % 60} min" else "$m min" } else null))
        .distinct().joinToString("  ·  ")
}

/** A button that begins with any of [songs]: which one is settled once the focus has rested on it a moment ([com.lumera.app.youtube.YtDrawn]). */
@Composable
private fun Modifier.draws(songs: () -> List<YtVideo>): Modifier {
    if (!com.lumera.app.os.NeonOs.active) return this
    var on by remember { mutableStateOf(false) }
    val of by androidx.compose.runtime.rememberUpdatedState(songs)
    LaunchedEffect(on) { if (on) { delay(140); com.lumera.app.youtube.YtDrawn.draw(of()) } }
    return onFocusChanged { on = it.isFocused }
}

/** Neon Tokyo OS: the page stands with Play lit: its first song's streams are asked for, so Play starts as a card rested on does. */
@Composable
private fun WarmFirst(page: YtMusicApi.MusicPage, waiting: Boolean, from: Int = 0) {
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(page.id, waiting, from) {
        if (waiting) return@LaunchedEffect
        kotlinx.coroutines.delay(YT_REST)
        page.songs.drop(from).firstOrNull { it.playable }?.let { com.lumera.app.youtube.YtPlayback.warm(it) }
    }
}

@Composable
private fun AlbumPage(
    model: YtModel,
    page: YtMusicApi.MusicPage,
    first: FocusRequester,
    open: OpenCard,
    onPlay: (List<YtVideo>, Boolean) -> Unit,
    onRadio: (YtVideo) -> Unit = {},
    onRadioList: (List<YtVideo>) -> Unit = {},
    /** Neon Tokyo OS: only what its card knew is here yet */
    waiting: Boolean = false,
    /** ... and didn't come: what asks for it again */
    failed: (() -> Unit)? = null
) {
    val songsRow = remember(page) { YtRow(page.title, page.songs, null, 0) }
    val (playsId, playsNow) = playsHere()
    val marks by com.lumera.app.youtube.YtMarks.news.collectAsState()
    // (Neon Tokyo OS: where it was left, while it isn't what plays now)
    val markNow = if (!com.lumera.app.os.NeonOs.active) -1 else remember(page, marks, playsId, playsNow) {
        val m = com.lumera.app.youtube.YtMarks.of(page.id)
        if (m == null || page.songs.any { it.id == playsId } && playsNow) -1 else page.songs.indexOfFirst { it.id == m.song }
    }
    // (the buttons stay as they are while one stands on them: a song paused from a phone took the one
    // in focus away)
    var onHead by remember(page.id) { mutableStateOf(false) }
    val markHeld = remember(page.id) { intArrayOf(markNow) }
    if (!onHead) markHeld[0] = markNow
    // Neon Tokyo OS: this very record plays: the first button says where in it one is and leads there.
    // "Play" stood lit over it, and an OK began it from its first song (critic of an evening with music, round 5)
    val osPage = com.lumera.app.os.NeonOs.active
    val here = if (!osPage) -1 else remember(page, playsId, playsNow) { if (com.lumera.app.youtube.YtPlayback.plays(page.songs)) page.songs.indexOfFirst { it.id == playsId } else -1 }
    val hereHeld = remember(page.id) { intArrayOf(here) }
    // (back from the music, on the button that says it plays: "Play" had the focus again, and an OK
    // began the record anew)
    val spot = LocalYtPlace.current
    if (!onHead || (hereHeld[0] >= 0 && here >= 0)) hereHeld[0] = here
    // Neon Tokyo OS: the buttons stand before the songs do. One pressed meanwhile is carried out as they
    // come; and what the songs then say, that one was partway or that it plays, is taken in once,
    // though one stands on them (critic round 72)
    var wish by remember(page.id) { mutableStateOf(0) }
    val cameNow = remember(page.id) { booleanArrayOf(!waiting) }
    val turns = !cameNow[0] && !waiting
    if (turns) { cameNow[0] = true; markHeld[0] = markNow; hereHeld[0] = here }
    var onPlayChip by remember(page.id) { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (waiting || (markHeld[0] <= 0 && hereHeld[0] < 0) || wish != 0 || !onPlayChip) return@LaunchedEffect
        kotlinx.coroutines.delay(40)
        runCatching { first.requestFocus() }
    }
    // (YouTube said no, and nothing more is coming: "Starting" stood beside that for ever; with no network it waits for it; critic round 80)
    LaunchedEffect(failed != null) { if (failed != null && com.lumera.app.youtube.YtPlayback.onlineNow()) wish = 0 }
    LaunchedEffect(waiting, wish) {
        if (waiting || wish == 0) return@LaunchedEffect
        val does = wish
        wish = 0
        if (page.songs.isEmpty()) return@LaunchedEffect
        spot?.forget()
        if (does == 3) radioFrom(page, onRadio) else onPlay(page.songs, does == 2)
    }
    val onIt = hereHeld[0] >= 0
    val markAt = if (onIt) -1 else markHeld[0]
    // (and Down from the buttons goes to that song, not to the first)
    val goal = if (onIt) hereHeld[0] else markAt
    val goalRow = remember { FocusRequester() }
    // Neon Tokyo OS: one's own story with it, a line under its facts, and its songs' grooves worn by how
    // often they were heard here. (Red rings by the never heard read as faults: looks critic round 74)
    val notesOf = remember { arrayOfNulls<String>(1) }
    val notesHere by produceState<com.lumera.app.youtube.MusicDiary.Notes?>(null, page.id, page.songs.size) {
        // (the rest of a long playlist landing leaves them as they stand until they are counted again; critic round 75)
        if (notesOf[0] != page.id) value = null
        notesOf[0] = page.id
        if (!osPage || page.songs.size < 3) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicDiary.notesOf(page.songs, System.currentTimeMillis()) }
        value?.let { android.util.Log.i("NeonYouTube", "page ${page.id}: its own notes, ${it.plays} plays since ${it.since}") }
    }
    // Neon Tokyo OS: what is written about it, read whole: two lines of it were all one got ([SleeveNotes])
    var reading by remember(page.id) { mutableStateOf(false) }
    val notes = remember { FocusRequester() }
    WarmFirst(page, waiting, markAt.coerceAtLeast(0))
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember(page.id) { mutableStateOf(false) }
    // Neon Tokyo OS: with the focus on the page's own buttons the page stands at its top, its cover
    // and name in sight (critic round 4: the pivot scrolled them off when Play or Shuffle took the focus)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val pinScope = androidx.compose.runtime.rememberCoroutineScope()
    val pinTop = Modifier.onFocusChanged { if (it.hasFocus && com.lumera.app.os.NeonOs.active) pinScope.launch { kotlinx.coroutines.delay(20); list.animateScrollToItem(0) } }
    YtRowsPivot {
        LazyColumn(
            state = list, contentPadding = PaddingValues(top = 44.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            // (Neon Tokyo OS: the songs scrolled up pass under a soft edge, not a hard cut at the top)
            // (and melt at the foot while more wait below, as the queue and Related do: looks critic
            // round 27 found the album's seventh song cut at the screen's edge, m-124)
            modifier = Modifier.osTopFade(56.dp, clear = 0.25f) { list.canScrollBackward }.osBottomFade(56.dp) { list.canScrollForward }
        ) {
            item(key = "head") {
                // (Neon Tokyo OS: the eyebrow on the cover's top line and the buttons on its foot, as
                // the channel's page keeps its picture on the eyebrow's line: looks critic round 31,
                // m-125)
                val osHead = com.lumera.app.os.NeonOs.active
                Row(Modifier.fillMaxWidth().then(pinTop).padding(start = LocalYtGutter.current, end = LocalYtGutter.current, bottom = 22.dp), verticalAlignment = if (osHead) Alignment.Top else Alignment.Bottom) {
                    Box(
                        Modifier.size(208.dp).ytDoorway(page.id, 14.dp)
                            .graphicsLayer { shadowElevation = 24.dp.toPx(); shape = RoundedCornerShape(14.dp); clip = true }
                            .background(Color.White.copy(alpha = 0.06f))
                    ) {
                        // (Neon Tokyo OS: the card's picture first, the page's sharper one over it as it comes)
                        val small = remember(page.id) { if (osHead) YtPagesKept.card(page.id)?.thumb else null }
                        // (it stands behind the sharp one from the first frame, also when they are the same)
                        if (small != null) AsyncImage(small, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val sharp = remember(page.thumb) { coil.request.ImageRequest.Builder(context).data(page.thumb).apply { if (osHead) crossfade(220) }.build() }
                        AsyncImage(sharp, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(28.dp))
                    // (the cover's 208 dp and the chips' own 18 dp under their pills, so the pills end on
                    // the cover's foot: looks critic round 32 found them 25 px short of it, m-125)
                    Column(Modifier.weight(1f).then(if (osHead) Modifier.heightIn(min = 226.dp) else Modifier)) {
                        Text(eyebrowOf(page.id, page), style = YtType.eyebrow(11.sp))
                        CutText(
                            com.lumera.app.launcher.keepLastWord(com.lumera.app.youtube.YtMine.calls(page.id)?.takeIf { com.lumera.app.os.NeonOs.active } ?: page.title), style = YtType.headline(30.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)
                        )
                        CutText(factsOf(page), style = Yt.body(15.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        // (its room kept from the first frame: nothing under it moves as the diary is read)
                        if (osPage && page.songs.size >= 3) Box(Modifier.height(22.dp)) {
                            androidx.compose.animation.AnimatedVisibility(notesHere != null, enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240)), exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(1))) {
                                notesHere?.let { n ->
                                    CutText(
                                        "Yours since ${n.since}  \u00B7  ${n.plays} plays" + (page.songs.getOrNull(n.most)?.let { "  \u00B7  most of all ${playerTitle(it.title)}" } ?: ""),
                                        style = Yt.body(14.sp, Yt.Sun, FontWeight.Medium).copy(lineHeight = 18.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                        if (page.description.length > NOTES_LONG && osPage) NotesDoor(page.description, Modifier.padding(top = 8.dp).widthIn(max = 560.dp), notes) { reading = true }
                        else if (page.description.isNotBlank()) CutText(
                            page.description, style = Yt.body(13.sp, if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.72f) else Yt.Muted.copy(alpha = 0.85f)), maxLines = 2, // (white at 72 %: grey on the cover's tint read at about 3:1; looks critic round 37)
                            modifier = Modifier.padding(top = 8.dp).widthIn(max = 560.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        // (the room the cover leaves under the words, so the buttons end on its foot)
                        if (osHead) Spacer(Modifier.weight(1f))
                        if (page.songs.isNotEmpty() || (osPage && waiting)) Row(
                            Modifier.onFocusChanged { onHead = it.hasFocus }.then(if (goal > 1) Modifier.onPreviewKeyEvent { e ->
                                if (e.key != androidx.compose.ui.input.key.Key.DirectionDown) return@onPreviewKeyEvent false
                                if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) pinScope.launch {
                                    list.animateScrollToItem((goal - 1).coerceAtLeast(0))
                                    repeat(10) { if (runCatching { goalRow.requestFocus() }.isSuccess) return@launch; delay(30) }
                                }
                                true
                            } else Modifier), horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (onIt) TextChip(
                                (if (playsNow) "Playing " else "Go on, ") + "${hereHeld[0] + 1} of ${page.songs.size}", lit = true,
                                icon = if (playsNow) androidx.compose.material.icons.Icons.Rounded.GraphicEq else androidx.compose.material.icons.Icons.Rounded.PlayArrow, modifier = Modifier.focusRequester(first)
                            ) {
                                android.util.Log.i("NeonYouTube", "page ${page.id}: to what plays, song ${hereHeld[0] + 1}")
                                if (!com.lumera.app.youtube.YtPlayback.isPlaying()) com.lumera.app.youtube.YtPlayback.resume("page")
                                model.popTo { it == YtScreen.NowPlaying }
                                model.push(YtScreen.NowPlaying)
                            }
                            // (left partway the last time, it goes on from there first: [YtMarks])
                            if (markAt > 0) TextChip("Go on from ${markAt + 1}", lit = true, icon = androidx.compose.material.icons.Icons.Rounded.PlayArrow, modifier = Modifier.focusRequester(first)) {
                                android.util.Log.i("NeonYouTube", "mark: ${page.id} goes on from ${markAt + 1} of ${page.songs.size}")
                                spot?.forget()
                                onPlay(page.songs.drop(markAt), false)
                            }
                            TextChip(
                                if (wish == 1) "Starting\u2026" else if (osHead) "Play" else "\u25B6  Play", lit = markAt <= 0 && !onIt, icon = if (osHead && markAt <= 0 && !onIt) androidx.compose.material.icons.Icons.Rounded.PlayArrow else null,
                                modifier = (if (markAt > 0 || onIt) Modifier else Modifier.focusRequester(first)).onFocusChanged { onPlayChip = it.isFocused }
                            ) { if (page.songs.isEmpty()) wish = 1 else { spot?.forget(); onPlay(page.songs, false) } }
                            TextChip(if (wish == 2) "Starting\u2026" else "Shuffle", modifier = Modifier.draws { page.songs }) { if (page.songs.isEmpty()) wish = 2 else { spot?.forget(); onPlay(page.songs, true) } }
                            // (Neon Tokyo OS: the album's or playlist's own radio, and Save, as YouTube
                            // Music's header has them: function critic round 9 found Play and Shuffle alone)
                            if (com.lumera.app.os.NeonOs.active) {
                                // (with the way on from where it was left, the row is full: the radio is in
                                // the page's own menu too)
                                if (markAt <= 0 && !onIt) TextChip(if (wish == 3) "Starting\u2026" else "Radio", modifier = Modifier.draws { page.songs.take(5) }) {
                                    if (page.songs.isEmpty()) wish = 3 else radioFrom(page, onRadio)
                                }
                                // (signed out, the chip says when the page is kept on this TV, as a
                                // button that is on: function critic round 17 found it always "Save",
                                // a second press silently taking it out)
                                val savedTick by com.lumera.app.youtube.MusicListens.changes.collectAsState()
                                val keptHere = remember(savedTick, page.id) {
                                    com.lumera.app.youtube.YtEngine.account.value == null && com.lumera.app.youtube.MusicListens.isSaved(page.id)
                                }
                                // (signed in, what the account's library holds: set at the press, YouTube told
                                // behind it; it said Save for ever and a second press saved it again; critic round 72)
                                val account by com.lumera.app.youtube.YtEngine.account.collectAsState()
                                val listId = (page.shuffleId ?: page.id).removePrefix("VL")
                                var saved by remember(listId, account == null) { mutableStateOf(account != null && listId in com.lumera.app.youtube.YtEngine.savedLists) }
                                var chose by remember(page.id) { mutableStateOf(false) }
                                if (account != null) LaunchedEffect(listId) {
                                    if (com.lumera.app.youtube.YtEngine.savedLists.isEmpty()) runCatching { com.lumera.app.youtube.YtEngine.playlists() }
                                    if (!chose) saved = listId in com.lumera.app.youtube.YtEngine.savedLists
                                    com.lumera.app.youtube.YtEngine.changes.collect { c -> if (!chose && c == com.lumera.app.youtube.YtChange.Lists) saved = listId in com.lumera.app.youtube.YtEngine.savedLists }
                                }
                                val isKept = keptHere || saved
                                TextChip(if (isKept) "Saved" else "Save", lit = isKept, chosen = isKept) {
                                    if (account != null && saved) {
                                        if (listId in com.lumera.app.youtube.YtEngine.ownLists) { model.toast("This is your own playlist"); return@TextChip }
                                        chose = true
                                        saved = false
                                        model.toast("Taken out of your library")
                                        scope.launch { kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                                            if (!com.lumera.app.youtube.YtAtOnce.dropList(listId, false)) { saved = true; model.toast("YouTube didn\u2019t take it, try again") }
                                        } }
                                        return@TextChip
                                    }
                                    if (busy && account == null) return@TextChip
                                    if (account != null) { chose = true; saved = true; model.toast("Saved to your library") }
                                    busy = true
                                    scope.launch {
                                        val card = YtVideo(
                                            id = page.id, title = page.title, subtitle = page.subtitle, channel = page.artist, channelId = page.artistId,
                                            thumb = page.thumb, durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false,
                                            isShorts = false, kind = YtVideo.Kind.Playlist, playlistId = page.shuffleId, playlistIndex = 0, raw = null
                                        )
                                        val signedIn = com.lumera.app.youtube.YtEngine.account.value != null
                                        // (Neon Tokyo OS: signed out, kept on this TV: function critic round 16)
                                        if (!signedIn && com.lumera.app.os.NeonOs.active) {
                                            busy = false
                                            model.toast(when (com.lumera.app.youtube.MusicListens.toggleSaved(card)) {
                                                true -> "Saved on this TV"
                                                false -> "Taken out of Saved on this TV"
                                                null -> "This list can't be kept on this TV"
                                            })
                                            return@launch
                                        }
                                        val ok = signedIn && kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtAtOnce.saveList(listId, card) else com.lumera.app.youtube.YtEngine.savePlaylist(card) }
                                        busy = false
                                        if (ok && com.lumera.app.os.NeonOs.active) return@launch
                                        if (!ok) saved = false
                                        model.toast(when { ok -> "Saved to your library"; !signedIn -> "Sign in to save to your library"; page.shuffleId == null && page.id.startsWith("MPRE") -> "YouTube Music gives this album no list to save"; else -> "YouTube didn't save it, try again" })
                                    }
                                }
                            }
                            // (Neon Tokyo OS: Play next, Add to queue and the rest from the page's own
                            // menu, as its card's: function critic round 11 found them only on the card)
                            if (com.lumera.app.os.NeonOs.active) TextChip("\u22EF") {
                                com.lumera.app.youtube.YtMusicApi.notePage(page.id, page.type)
                                YtFocusSpot.rect = null
                                YtCardMenu.ask(
                                    YtVideo(
                                        id = page.id, title = page.title, subtitle = page.subtitle, channel = page.artist, channelId = page.artistId,
                                        thumb = page.thumb, durationMs = 0, badge = null, watchedPercent = 0, isLive = false, isUpcoming = false,
                                        isShorts = false, kind = YtVideo.Kind.Playlist, playlistId = page.shuffleId, playlistIndex = 0, raw = null
                                    ),
                                    page = true
                                )
                            }
                            // (Neon Tokyo OS: the album's artist, as YouTube Music's header links them:
                            // function critic round 6 found no way from an album to who made it)
                            val artistId = page.artistId
                            if (com.lumera.app.os.NeonOs.active && artistId != null && page.artist.isNotBlank()) {
                                TextChip(page.artist.substringBefore(" \u2022 ").substringBefore(" \u00B7 ").let { val most = if (onIt) 13 else if (markAt > 0) 15 else 22; if (it.length > most) it.take(most - 1).trimEnd() + "\u2026" else it } + "  \u203A") {
                                    android.util.Log.i("NeonYouTube", "album ${page.id}: to its artist $artistId")
                                    model.push(com.lumera.app.youtube.YtScreen.MusicPage(artistId, page.artist))
                                }
                            }
                        }
                    }
                }
            }
            if (waiting && failed != null) item(key = "waiting") { PageMissing(failed) }
            else if (waiting) item(key = "waiting") { SongsComing(Modifier.padding(start = LocalYtGutter.current), numbered = page.type == YtMusicParse.Type.Album) }
            else if (page.songs.isEmpty()) item(key = "none") { EmptyNote("No songs here that play on YouTube Music") }
            // (an album's songs carry their place on it; a playlist's are counted as they come)
            itemsIndexed(page.songs, key = { i, v -> "song:${v.id}#$i" }) { i, v ->
                // (Neon Tokyo OS: the first songs fit under the cover and name, which stay in sight
                // for them as Apple Music's albums do; run 435's third song had scrolled both away)
                // (an album's own artist isn't said again under every song: looks critic round 12, m-115)
                TrackRow(v, i + 1, playing = v.id == playsId, moves = playsNow, marked = markAt > 0 && i == markAt, worn = notesHere?.let { n -> n.counts.getOrElse(i) { 0 }.toFloat() / n.counts.max() } ?: 0f, showCover = page.type == YtMusicParse.Type.Playlist, modifier = (if (i < 4) pinTop else Modifier).then(if (i == goal) Modifier.focusRequester(goalRow) else Modifier).padding(horizontal = LocalYtGutter.current - 8.dp),
                    hideArtist = com.lumera.app.os.NeonOs.active && page.type == YtMusicParse.Type.Album && v.channel.trim().equals(page.artist.substringBefore(" \u2022 ").substringBefore(" \u00B7 ").trim(), ignoreCase = true)) {
                    open(v, songsRow, true)
                }
            }
            if (page.comes || page.cut) item(key = "comes") { WaitingTracks(3, covers = true) }
            itemsIndexed(page.shelves, key = { i, r -> "row:${r.title}#$i" }) { _, row ->
                YtRowView(
                    row,
                    onOpen = { v, r -> open(v, r, true) },
                    onFocused = { model.focused.value = it },
                    onNeedMore = { },
                    square = squareFor(row),
                    modifier = Modifier.padding(top = 20.dp)
                )
            }
        }
    }
    if (reading) SleeveNotes(page) { reading = false; pinScope.launch { delay(60); runCatching { notes.requestFocus() } } }
}

/** Whether someone reads the back of a sleeve ([SleeveNotes]): Now Playing waits longer to come over it. */
internal object SleeveReading { @Volatile var open = false }

/** More than this is written about it than its two lines hold. */
private const val NOTES_LONG = 150

/** Neon Tokyo OS: two lines of what is written about a record or an artist, and the way to the rest ([SleeveNotes]). */
@Composable
private fun NotesDoor(text: String, modifier: Modifier, self: FocusRequester, onOpen: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "notes")
    CutText(
        text, style = Yt.body(13.sp, ink(Color.White.copy(alpha = 0.72f), f)), maxLines = 2,
        modifier = modifier
            .drawBehind {
                if (f <= 0.01f) return@drawBehind
                val by = 10.dp.toPx(); val up = 5.dp.toPx()
                drawRoundRect(Color(0xFFF5F5F7), topLeft = androidx.compose.ui.geometry.Offset(-by, -up), size = androidx.compose.ui.geometry.Size(size.width + by * 2, size.height + up * 2), cornerRadius = CornerRadius(10.dp.toPx()), alpha = f)
            }
            .focusRequester(self)
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpen)
    )
}

/**
 * Neon Tokyo OS: the back of the sleeve: all that is written about [page], large enough to read from
 * the sofa, its picture beside it. Up and Down turn it; Back, or OK, puts it away. The music plays on.
 */
@Composable
private fun SleeveNotes(page: YtMusicApi.MusicPage, onClose: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onClose)
    val self = remember { FocusRequester() }
    androidx.compose.runtime.DisposableEffect(Unit) { SleeveReading.open = true; onDispose { SleeveReading.open = false } }
    val scroll = androidx.compose.foundation.rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val come = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(Unit) {
        android.util.Log.i("NeonYouTube", "page ${page.id}: its notes, ${page.description.length} letters")
        launch { come.animateTo(1f, androidx.compose.animation.core.tween(280)) }
        repeat(10) { if (runCatching { self.requestFocus() }.isSuccess) return@LaunchedEffect; delay(40) }
    }
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 216.dp.toPx() }
    val artist = page.type == YtMusicParse.Type.Artist
    Row(
        Modifier.fillMaxSize().graphicsLayer { alpha = come.value }
            // (whole: the page's own words were a ghost behind these; run 855, m-193)
            .background(Color(0xFF070B18))
            .focusRequester(self)
            .onPreviewKeyEvent { e ->
                val way = when (e.key) {
                    androidx.compose.ui.input.key.Key.DirectionDown -> 1
                    androidx.compose.ui.input.key.Key.DirectionUp -> -1
                    androidx.compose.ui.input.key.Key.DirectionLeft, androidx.compose.ui.input.key.Key.DirectionRight -> 0
                    else -> return@onPreviewKeyEvent false
                }
                if (way != 0 && e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) scope.launch { scroll.animateScrollTo((scroll.value + way * step).toInt().coerceIn(0, scroll.maxValue)) }
                true
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose)
            .padding(start = YtPageGutter, end = YtPageGutter, top = 64.dp),
        horizontalArrangement = Arrangement.spacedBy(48.dp)
    ) {
        AsyncImage(
            page.thumb, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(256.dp).clip(if (artist) CircleShape else RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f))
        )
        Column(Modifier.weight(1f)) {
            Text(if (artist) "ABOUT THE ARTIST" else if (page.type == YtMusicParse.Type.Playlist) "ABOUT THE PLAYLIST" else "ABOUT THE ALBUM", style = YtType.eyebrow(11.sp))
            CutText(page.title, style = YtType.headline(30.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp))
            Box(Modifier.weight(1f).osTopFade(36.dp) { scroll.value > 0 }.osBottomFade(72.dp) { scroll.value < scroll.maxValue }) {
                Column(Modifier.widthIn(max = 540.dp).verticalScroll(scroll).padding(bottom = 64.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // (a breath between its paragraphs: it was one grey block down the whole screen)
                    val parts = remember(page.description) { page.description.split('\n').map { it.trim() }.filter { it.isNotEmpty() } }
                    val words = Yt.body(18.sp, Color.White.copy(alpha = 0.88f)).copy(lineHeight = 27.sp)
                    for (part in parts) Text(part, style = words)
                }
            }
        }
    }
}

@Composable
private fun ArtistPage(
    model: YtModel,
    page: YtMusicApi.MusicPage,
    first: FocusRequester,
    open: OpenCard,
    onPlay: (List<YtVideo>, Boolean) -> Unit,
    onRadio: (YtVideo) -> Unit,
    onRadioList: (List<YtVideo>) -> Unit,
    /** Neon Tokyo OS: only what their card knew is here yet */
    waiting: Boolean = false,
    /** ... and didn't come: what asks for it again */
    failed: (() -> Unit)? = null
) {
    // Neon Tokyo OS: with the focus on the page's own buttons the page stands at its top, its cover
    // and name in sight (critic round 4: the pivot scrolled them off when Play or Shuffle took the focus)
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    val songsRow = remember(page) { YtRow("Top songs", page.songs, null, 0) }
    val (playsId, playsNow) = playsHere()
    WarmFirst(page, waiting)
    val pinScope = androidx.compose.runtime.rememberCoroutineScope()
    // Neon Tokyo OS: what is written about them, read whole, as an album's ([SleeveNotes])
    val notes = remember { FocusRequester() }
    var reading by remember(page.id) { mutableStateOf(false) }
    val pinTop = Modifier.onFocusChanged { if (it.hasFocus && com.lumera.app.os.NeonOs.active) pinScope.launch { kotlinx.coroutines.delay(20); list.animateScrollToItem(0) } }
    // (Neon Tokyo OS: an artist with a wide picture has it across the top of the page, as Apple
    // Music's and Spotify's artist pages open: a round crop of it stood beside the name and the
    // page's right half was empty)
    val hero = page.banner.takeIf { com.lumera.app.os.NeonOs.active }
    // (until the page comes the name stands where it does over a wide picture: nearly every artist has one)
    val wide = hero != null || waiting
    if (hero != null) LaunchedEffect(hero) { com.lumera.app.youtube.ArtistPictures.keep(page.id, hero) }
    if (hero != null) ArtistHero(hero) {
        // (it goes up with the page at half its pace, and out)
        if (list.firstVisibleItemIndex > 0) Float.MAX_VALUE else list.firstVisibleItemScrollOffset.toFloat()
    }
    // (Neon Tokyo OS: every card on an artist's page is theirs: their name left off the cards, as
    // on a channel's page; looks critic round 13, m-117/m-118)
    androidx.compose.runtime.CompositionLocalProvider(LocalYtOwnChannel provides page.title.takeIf { com.lumera.app.os.NeonOs.active }) {
    // (Neon Tokyo OS: a focused row stands lower, so a section's name over it keeps clear of the
    // screen's top, and the page melts at its edges while more wait past them: looks critic
    // round 31 found "Top songs" 30 px from the top and the list cut at the foot, m-127/m-128)
    YtRowsPivot(at = if (com.lumera.app.os.NeonOs.active) 84.dp else 48.dp) {
        LazyColumn(
            state = list, contentPadding = PaddingValues(top = 44.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = if (com.lumera.app.os.NeonOs.active) Modifier.osTopFade(56.dp, clear = 0.25f) { list.canScrollBackward }.osBottomFade(56.dp) { list.canScrollForward } else Modifier
        ) {
            item(key = "head") {
                // (Neon Tokyo OS: the picture's top on the eyebrow's line, as on a channel's page:
                // looks critic round 31, m-127)
                Row(Modifier.fillMaxWidth().then(pinTop).padding(start = LocalYtGutter.current, end = LocalYtGutter.current, bottom = 8.dp), verticalAlignment = if (com.lumera.app.os.NeonOs.active) Alignment.Top else Alignment.CenterVertically) {
                    // (Neon Tokyo OS: the album page's header in a round picture: as large as its cover,
                    // the words at the same line, the eyebrow on the picture's top and the buttons on its
                    // foot: looks critic round 32 found two headers, 206 px against 277, m-125/m-127)
                    val osHead = com.lumera.app.os.NeonOs.active
                    if (!wide) {
                        AsyncImage(
                            page.thumb, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(if (osHead) 208.dp else 156.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f))
                        )
                        Spacer(Modifier.width(28.dp))
                    }
                    Column(Modifier.weight(1f).then(if (wide) Modifier.heightIn(min = 210.dp) else if (osHead) Modifier.heightIn(min = 226.dp) else Modifier)) {
                        Text("ARTIST", style = YtType.eyebrow(11.sp))
                        CutText(com.lumera.app.youtube.YtMine.calls(page.id)?.takeIf { com.lumera.app.os.NeonOs.active } ?: page.title, style = YtType.headline(if (wide) 42.sp else 34.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        if (com.lumera.app.os.NeonOs.active && page.audience.isNotBlank()) Text(
                            page.audience, style = Yt.body(15.sp, Yt.Muted), maxLines = 1, modifier = Modifier.padding(top = 4.dp)
                        )
                        if (com.lumera.app.os.NeonOs.active && page.description.length > NOTES_LONG) NotesDoor(page.description, Modifier.padding(top = 6.dp).widthIn(max = if (hero != null) 420.dp else 600.dp), notes) { reading = true }
                        else if (page.description.isNotBlank()) CutText(
                            page.description, style = Yt.body(13.sp, if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.72f) else Yt.Muted.copy(alpha = 0.85f)), maxLines = 2, // (white at 72 %: grey on the cover's tint read at about 3:1; looks critic round 37)
                            // (beside a wide picture the words keep to the night on its left)
                            modifier = Modifier.padding(top = 6.dp).widthIn(max = if (hero != null) 420.dp else 600.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        if (osHead) Spacer(Modifier.weight(1f))
                        // (Neon Tokyo OS: Shuffle plays all the artist's songs, not only the five on
                        // the page, and Radio is the artist's own; the page's songs when YouTube
                        // Music gives neither)
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        var busy by remember { mutableStateOf(false) }
                        // (Neon Tokyo OS: they stand before the songs do, and one pressed meanwhile is
                        // carried out as they come; critic round 72)
                        var wish by remember(page.id) { mutableStateOf(0) }
                        fun play(how: Int) {
                            if (page.songs.isEmpty()) { wish = how; return }
                            wish = 0
                            when (how) {
                                1 -> {
                                    android.util.Log.i("NeonYouTube", "artist play ${page.id}: ${page.songs.size} songs")
                                    onPlay(page.songs, false)
                                    com.lumera.app.youtube.YtPlayback.goOnWith(page.songs) { YtMusicApi.allSongs(page) }
                                }
                                2 -> {
                                    // (one of their top songs at the press, all the rest mixed in behind it: nothing
                                    // happened for as long as YouTube Music took over the whole list; critic round 72)
                                    android.util.Log.i("NeonYouTube", "artist shuffle ${page.id}: ${page.songs.size} songs first")
                                    onPlay(page.songs, true)
                                    com.lumera.app.youtube.YtPlayback.goOnWith(page.songs) { YtMusicApi.allSongs(page).shuffled() }
                                }
                                else -> radioFrom(page, onRadio)
                            }
                        }
                        LaunchedEffect(failed != null) { if (failed != null && com.lumera.app.youtube.YtPlayback.onlineNow()) wish = 0 }
                        LaunchedEffect(waiting) { if (!waiting && wish != 0) { val does = wish; wish = 0; if (page.songs.isNotEmpty()) play(does) } }
                        if (page.songs.isNotEmpty() || (com.lumera.app.os.NeonOs.active && waiting)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            // (Neon Tokyo OS: Play plays the artist's top songs in their order, and All
                            // songs opens every one of them: function critic round 6 found Shuffle and
                            // Radio the only ways to play an artist, and the five songs the end of it)
                            if (com.lumera.app.os.NeonOs.active) TextChip(if (wish == 1) "Starting\u2026" else "Play", lit = true, icon = androidx.compose.material.icons.Icons.Rounded.PlayArrow, modifier = Modifier.focusRequester(first)) { play(1) }
                            TextChip(if (wish == 2) "Starting\u2026" else "Shuffle", lit = !com.lumera.app.os.NeonOs.active, modifier = if (com.lumera.app.os.NeonOs.active) Modifier.draws { page.songs } else Modifier.focusRequester(first)) {
                                if (com.lumera.app.os.NeonOs.active) { play(2); return@TextChip }
                                if (busy) return@TextChip
                                busy = true
                                scope.launch {
                                    val all = YtMusicApi.allSongs(page).ifEmpty { page.songs }
                                    busy = false
                                    android.util.Log.i("NeonYouTube", "artist shuffle ${page.id}: ${all.size} songs")
                                    onPlay(all, true)
                                }
                            }
                            TextChip(if (wish == 3) "Starting\u2026" else "Radio", modifier = Modifier.draws { page.songs.take(5) }) {
                                if (com.lumera.app.os.NeonOs.active) { play(3); return@TextChip }
                                val radio = page.radioId
                                if (radio == null) { onRadio(page.songs.first()); return@TextChip }
                                if (busy) return@TextChip
                                busy = true
                                scope.launch {
                                    val songs = runCatching { YtMusicApi.watchList(radio) }.getOrNull().orEmpty()
                                    busy = false
                                    android.util.Log.i("NeonYouTube", "artist radio ${page.id}: ${songs.size} songs")
                                    // (as a radio, not "Your queue": critic round 4)
                                    if (songs.size >= 3) onRadioList(songs) else onRadio(page.songs.first())
                                }
                            }
                            // (no "All songs" chip here any more: the top songs end in "Show all songs",
                            // and two ways to the same list read as a mistake: looks critic round 14)
                            // (Neon Tokyo OS: the artist followed from their page, as YouTube Music's
                            // own Subscribe: function critic round 7 found no way to; signed out it
                            // says to sign in. Whether you follow them already, from your channels)
                            if (com.lumera.app.os.NeonOs.active && (page.channelId ?: page.id).startsWith("UC")) {
                                // (the artist's YouTube channel, which their videos name: function critic round 19)
                                val channel = page.channelId ?: page.id
                                val account by com.lumera.app.youtube.YtEngine.account.collectAsState()
                                // (from what is known of the account's channels, and never put back by a late answer
                                // once it was pressed; critic round 72)
                                fun mine() = com.lumera.app.youtube.YtEngine.subscribedTo?.let { channel in it || page.id in it }
                                var chose by remember(page.id) { mutableStateOf(false) }
                                var subscribed by remember(page.id) { mutableStateOf(mine() == true) }
                                LaunchedEffect(channel, account != null) {
                                    if (account == null) return@LaunchedEffect
                                    if (mine() == null) runCatching { com.lumera.app.youtube.YtEngine.subscribedChannels() }
                                    if (!chose) subscribed = mine() == true
                                }
                                // (signed out, followed on this TV as a channel's page does, its new
                                // videos in Subscriptions: function critic round 18 found the artist's
                                // page the one place still saying Subscribe and "Sign in")
                                val followTick by com.lumera.app.youtube.YtFollows.changes.collectAsState()
                                val followed = account == null && remember(followTick, channel) { com.lumera.app.youtube.YtFollows.isFollowed(channel) || com.lumera.app.youtube.YtFollows.isFollowed(page.id) }
                                TextChip(
                                    if (account == null) (if (followed) "Following" else "Follow") else if (subscribed) "Subscribed" else "Subscribe",
                                    lit = followed, chosen = followed
                                ) {
                                    if (account == null) {
                                        com.lumera.app.youtube.YtPlayback.say(when (com.lumera.app.youtube.YtFollows.toggle(if (com.lumera.app.youtube.YtFollows.isFollowed(page.id)) page.id else channel, page.title, page.thumb, music = page.id)) {
                                            true -> "Following on this TV: new albums show in Music, new videos in Subscriptions"
                                            false -> "No longer followed on this TV"
                                            null -> com.lumera.app.youtube.YtFollows.refusal()
                                        })
                                        return@TextChip
                                    }
                                    val was = subscribed
                                    chose = true
                                    subscribed = !was
                                    scope.launch {
                                        val ok = if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtAtOnce.subscribe(channel, !was) else com.lumera.app.youtube.YtEngine.subscribe(channel, !was)
                                        android.util.Log.i("NeonYouTube", "artist ${page.id}: ${if (!was) "subscribe" else "unsubscribe"} ${if (ok) "taken" else "not taken"}")
                                        if (ok) com.lumera.app.youtube.YtNewMusic.mine(page.id, page.title, !was)
                                        if (!ok) { subscribed = was; com.lumera.app.youtube.YtPlayback.say("YouTube didn\u2019t take it, try again") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // (Neon Tokyo OS: the top songs as YouTube Music lists them, a numbered list with each
            // song's cover and length, not a row of cards; function critic round 12)
            val songList = com.lumera.app.os.NeonOs.active && page.songs.isNotEmpty()
            if (waiting && failed != null) item(key = "waiting") { PageMissing(failed) }
            else if (waiting) item(key = "waiting") {
                Column {
                    Text("Top songs", style = YtType.rowTitle(16.sp).copy(color = Yt.Text), modifier = Modifier.padding(start = LocalYtGutter.current, bottom = 6.dp))
                    WaitingTracks(3, covers = true, columns = 2)
                }
            }
            val firstSong = page.songs.firstOrNull()?.id
            val shelves = if (songList) page.shelves.filterNot { r -> r.items.firstOrNull()?.id == firstSong && r.items.all { it.kind == YtVideo.Kind.Music } } else page.shelves
            if (songList) {
                item(key = "songs-head") {
                    // (Neon Tokyo OS: in the shelves' own heading style, as "Albums" under it: looks critic round 26, m-126)
                    Text("Top songs", style = if (com.lumera.app.os.NeonOs.active) YtType.rowTitle(16.sp).copy(color = Yt.Text) else Yt.body(20.sp, Yt.Text, FontWeight.SemiBold), modifier = Modifier.padding(start = LocalYtGutter.current, top = 4.dp))
                }
                // (three beside three, the last a way to all of them, as YouTube Music's "Show all":
                // the whole list under the picture on one screen; five long rows and a link down the
                // left half left the right one empty and Albums seven presses away)
                val every = page.allSongsId
                val top = page.songs.take(if (every != null) 5 else 6)
                item(key = "songs") {
                    // (under a wide picture they stand on the first screen with it, which stays for them)
                    Row(Modifier.fillMaxWidth().then(if (hero != null) pinTop else Modifier).padding(horizontal = LocalYtGutter.current - 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (half in 0..1) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (i in half * 3 until half * 3 + 3) {
                                val v = top.getOrNull(i)
                                if (v != null) TrackRow(v, i + 1, playing = v.id == playsId, moves = playsNow, showCover = true, hideArtist = true, numbered = true) {
                                    android.util.Log.i("NeonYouTube", "artist ${page.id}: top song ${i + 1} played")
                                    // (asked as any song is while something plays: here alone OK cut it off)
                                    if (com.lumera.app.os.NeonOs.active) open(v, songsRow, true) else onPlay(page.songs.drop(i), false)
                                } else if (i == top.size && every != null) TrackLink("Show all songs", modifier = Modifier.height(54.dp)) {
                                    android.util.Log.i("NeonYouTube", "artist ${page.id}: all songs $every (from the list)")
                                    model.push(com.lumera.app.youtube.YtScreen.MusicPage(every, page.title))
                                }
                            }
                        }
                    }
                }
            }
            itemsIndexed(shelves, key = { i, r -> "row:${r.title}#$i" }) { i, row ->
                YtRowView(
                    row,
                    onOpen = { v, r -> open(v, r, true) },
                    onFocused = { model.focused.value = it },
                    onNeedMore = { },
                    square = squareFor(row),
                    firstRequester = if (i == 0 && page.songs.isEmpty()) first else null,
                    // (Neon Tokyo OS: Albums and Singles & EPs end in See all, the artist's whole
                    // discography of that kind: function critic round 23)
                    // (and Videos, its playlist page, Live performances and Playlists by the artist:
                    // function critic round 24)
                    onSeeAll = page.more[row.title]?.takeIf { com.lumera.app.os.NeonOs.active }?.let { (id, params) ->
                        if (id.startsWith("VL")) ({ model.push(com.lumera.app.youtube.YtScreen.MusicPage(id, "${page.title}: ${row.title}")) })
                        else ({ model.push(com.lumera.app.youtube.YtScreen.Grid(row.title, page.title.uppercase(), grows = com.lumera.app.youtube.YtMusicApi.discographyGrows(id, params)) { com.lumera.app.youtube.YtMusicApi.discographySoFar(row.title, id, params) }) })
                    },
                    seeAllNote = if (page.more[row.title] == null) null else when {
                        row.title.startsWith("Album", true) -> "Every album"
                        row.title.startsWith("Single", true) -> "Every single and EP"
                        row.title.startsWith("Video", true) -> "Every video"
                        row.title.startsWith("Playlist", true) -> "Every playlist"
                        row.title.startsWith("Live", true) -> "Every live performance"
                        else -> "All of them"
                    }
                )
            }
        }
    }
    }
    if (reading) SleeveNotes(page) { reading = false; pinScope.launch { delay(60); runCatching { notes.requestFocus() } } }
}

/**
 * Neon Tokyo OS: an artist's wide picture in the page's top right corner, melting into the night to
 * the left, where the name stands, and under the songs below. [scrolled]: how far the page has gone
 * up, in pixels.
 */
@Composable
internal fun ArtistHero(
    url: String, what: String = "artist", onFail: () -> Unit = {},
    /** a still with lettering of its own, under a name and a page of cards: further right, dimmer, and gone where the cards begin (looks critic round 46) */
    behind: Boolean = false,
    scrolled: () -> Float
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var came by remember(url) { mutableStateOf(false) }
    val shown by animateFloatAsState(if (came) 1f else 0f, androidx.compose.animation.core.tween(700, easing = androidx.compose.animation.core.LinearOutSlowInEasing), label = "artistHero")
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .width(660.dp)
                .height(if (behind) 262.dp else 348.dp)
                .graphicsLayer {
                    val up = scrolled()
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    translationY = -(up * 0.5f).coerceAtMost(size.height)
                    alpha = shown * (1f - up / (size.height * 0.8f)).coerceIn(0f, 1f) * (if (behind) 0.72f else 1f)
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        if (behind) androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Color.Transparent, 0.36f to Color.Transparent, 0.52f to Color.Black.copy(alpha = 0.36f), 0.74f to Color.Black.copy(alpha = 0.9f), 0.86f to Color.Black)
                        else androidx.compose.ui.graphics.Brush.horizontalGradient(
                            0f to Color.Transparent, 0.14f to Color.Black.copy(alpha = 0.06f), 0.32f to Color.Black.copy(alpha = 0.42f), 0.52f to Color.Black.copy(alpha = 0.92f), 0.66f to Color.Black
                        ),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                    drawRect(
                        androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, 0.5f to Color.Black.copy(alpha = 0.94f), 0.8f to Color.Black.copy(alpha = 0.3f), 1f to Color.Transparent),
                        blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                    )
                }
        ) {
            AsyncImage(
                remember(url) { coil.request.ImageRequest.Builder(context).data(url).size(1440, 600).precision(coil.size.Precision.INEXACT).build() },
                null, contentScale = ContentScale.Crop,
                // (faces stand in a picture's upper part: what doesn't fit goes from its foot)
                alignment = if (what == "artist") androidx.compose.ui.BiasAlignment(0f, -0.6f) else Alignment.Center,
                // (it settles into its place as it comes)
                modifier = Modifier.fillMaxSize().graphicsLayer { val s = 1.06f - 0.06f * shown; scaleX = s; scaleY = s },
                onSuccess = { s ->
                    if (!came) android.util.Log.i("NeonYouTube", "$what: a wide picture, ${s.result.drawable.intrinsicWidth} x ${s.result.drawable.intrinsicHeight}")
                    came = true
                },
                onError = { android.util.Log.w("NeonYouTube", "$what: the wide picture didn't come"); onFail() }
            )
        }
    }
}

/** Songs and albums square, artists round, music videos wide: as YouTube Music draws each. */
private fun squareFor(row: YtRow): Boolean {
    val first = row.items.firstOrNull() ?: return true
    if (first.kind == YtVideo.Kind.Channel) return false
    // (Neon Tokyo OS: and Live performances, videos too: function critic round 25)
    return !((if (com.lumera.app.os.NeonOs.active) WIDE_MUSIC.containsMatchIn(row.title) else row.title.contains("video", ignoreCase = true)) && first.kind == YtVideo.Kind.Music)
}

/** Neon Tokyo OS: the song that plays (its id) and whether it does or stands paused, for the lists it is in. */
@Composable
internal fun playsHere(): Pair<String?, Boolean> {
    if (!com.lumera.app.os.NeonOs.active) return null to false
    val plays by androidx.compose.runtime.produceState<Pair<String?, Boolean>>(null to false) {
        fun look() {
            // (as the song it is, with its video shown too)
            value = com.lumera.app.youtube.YtPlayback.state.value.let { com.lumera.app.youtube.YtPlayback.songId()?.takeIf { _ -> it.songMode } } to com.lumera.app.youtube.YtPlayback.isPlaying()
        }
        // (at the press, and twice a second: the player's own state says nothing of a pause)
        launch { com.lumera.app.youtube.YtPlayback.pressed.collect { look() } }
        while (true) {
            look()
            com.lumera.app.youtube.delayInFront(500)
        }
    }
    return plays
}

/** Neon Tokyo OS: three bars where the number stood, on the song that plays (low and even while it stands paused; still, so a list never redraws for good). */
@Composable
internal fun PlaysMark(moves: Boolean, f: Float, modifier: Modifier = Modifier) {
    Box(modifier.height(16.dp).semanticsLabel(if (moves) "Playing" else "Paused").drawBehind {
        val w = 3.dp.toPx()
        val gap = 2.5.dp.toPx()
        val tall = if (moves) floatArrayOf(0.55f, 1f, 0.72f) else floatArrayOf(0.32f, 0.32f, 0.32f)
        val left = size.width - 3 * w - 2 * gap
        val foot = size.height * 0.94f
        for (i in 0..2) {
            val h = size.height * 0.84f * tall[i]
            drawRoundRect(androidx.compose.ui.graphics.lerp(Yt.Red, Color(0xFFC4001D), f), topLeft = androidx.compose.ui.geometry.Offset(left + i * (w + gap), foot - h), size = androidx.compose.ui.geometry.Size(w, h), cornerRadius = CornerRadius(w / 2))
        }
    })
}

private fun Modifier.semanticsLabel(what: String): Modifier = this.then(Modifier.semantics { this.contentDescription = what })

/** One song in an album's or a playlist's list: its number (or cover), name, singer, time. */
/** So many grooves at the most by a song. */
private const val GROOVES_MOST = 5

@Composable
private fun TrackRow(
    v: YtVideo, number: Int, showCover: Boolean, modifier: Modifier = Modifier, hideArtist: Boolean = false, numbered: Boolean = false,
    /** Neon Tokyo OS: this is the song that plays, and whether it does or stands paused */
    playing: Boolean = false, moves: Boolean = false,
    /** Neon Tokyo OS: the record was left at this one ([com.lumera.app.youtube.YtMarks]) */
    marked: Boolean = false,
    /** Neon Tokyo OS: how worn its grooves are, against the most heard song here (0: never heard on this TV) */
    worn: Float = 0f,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    PlaysOnPlay(focused)
    // (rested on, its streams are asked for: OK is heard at once)
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(focused, v.id) { if (focused) restThenWarm(v) }
    // (Neon Tokyo OS: the words turn dark with the press, the plate comes in the draw alone; critic round 75)
    val plate = animateFloatAsState(if (focused) 1f else 0f, if (com.lumera.app.os.NeonOs.active) tween(if (focused) 50 else 80) else Yt.focusSpring, label = "track")
    val f = if (com.lumera.app.os.NeonOs.active) (if (focused) 1f else 0f) else plate.value
    // (Neon Tokyo OS: a numbered list with no lengths, the artist's top songs, as wide as its words
    // need, not the page's whole width: looks critic round 14 found a white plate to the screen's
    // edge round words that end mid-screen, m-119)
    val narrow = com.lumera.app.os.NeonOs.active && numbered && v.durationMs <= 0
    Row(
        modifier
            .keepsPlace("song $number ${v.id}")
            // (an album's or playlist's rows capped too, at 640 dp (880 was past the 866 dp they have): lengths 1,000 px from short titles
            // and a white plate across the screen; looks critic round 38, m-126)
            .then(if (narrow) Modifier.widthIn(max = TOP_SONGS_W) else if (com.lumera.app.os.NeonOs.active) Modifier.widthIn(max = 640.dp) else Modifier)
            .fillMaxWidth()
            // (a few dp wider in focus, whatever the row's width: 1.5 % of a whole-width row moved
            // its number and title 9 dp off the others' line; run 435's album page)
            // (Neon Tokyo OS: grown from its left edge, so the number and cover keep their line)
            // (Neon Tokyo OS: not grown at all, the white plate is the focus: grown from its left,
            // the plate ran 14 px past the page's right keyline; looks critic round 20, m-120)
            .graphicsLayer {
                if (!com.lumera.app.os.NeonOs.active) { val s = 1f + f * 0.015f; scaleX = s; scaleY = s }
            }
            // in focus a bright glass plate in a neon rim, as Up next's rows
            .drawBehind {
                val f = plate.value
                if (f > 0.01f) {
                    val r = CornerRadius(12.dp.toPx())
                    // (Neon Tokyo OS: the white plate with dark words of the menus and chips: a
                    // grey glass plate was the weakest focus on screen, looks critic round 12, m-115)
                    if (com.lumera.app.os.NeonOs.active) drawRoundRect(Color(0xFFF5F5F7), cornerRadius = r, alpha = f)
                    else {
                        drawRoundRect(Color.White, cornerRadius = r, alpha = 0.14f * f)
                        drawRoundRect(Yt.Glow, cornerRadius = r, alpha = 0.7f * f, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .holdForMenu(onPress = { if (v.playable) com.lumera.app.youtube.YtPlayback.warm(v) }) { YtCardMenu.ask(v) }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (Neon Tokyo OS: a numbered list with covers shows both, the number first: function critic
        // round 13 found the artist's top songs a list with no numbers)
        if (numbered && showCover) { if (playing) PlaysMark(moves, f, Modifier.width(24.dp)) else Text("$number", style = Yt.body(14.sp, ink(Yt.Muted, f)), textAlign = TextAlign.End, modifier = Modifier.width(24.dp)); Spacer(Modifier.width(14.dp)) }
        if (showCover) Box(contentAlignment = Alignment.Center) {
            AsyncImage(
                v.thumb, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.06f))
            )
            // (no number to stand in for: the bars over its cover)
            if (playing && !numbered) Box(Modifier.size(40.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) { PlaysMark(moves, 0f, Modifier.width(14.dp)) }
        } else if (playing) PlaysMark(moves, f, Modifier.width(28.dp))
        else Text("$number", style = Yt.body(14.sp, ink(Yt.Muted, f)), textAlign = TextAlign.End, modifier = Modifier.width(28.dp))
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            CutText(v.title, style = Yt.body(15.sp, ink(Yt.Text, f), if (playing) FontWeight.Bold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            // (on the artist's own page: what YouTube Music says under it there, the plays and the
            // album, with the artist's name left out)
            val second = if (hideArtist && numbered) v.subtitle.split(" \u2022 ").map { it.trim() }.filter { it.isNotEmpty() && !it.equals(v.channel, true) }.joinToString("  \u00B7  ") else v.channel.takeIf { !hideArtist }.orEmpty()
            if (second.isNotBlank()) CutText(second, style = Yt.body(12.sp, ink(Color.White.copy(alpha = 0.6f), f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (marked) {
            Spacer(Modifier.width(12.dp))
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Bookmark, "Left here", tint = Yt.Red, modifier = Modifier.size(18.dp))
        }
        // (a slice of the record's own grooves, one more of them the more it was heard)
        if (worn > 0f) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(width = 26.dp, height = 18.dp).drawBehind {
                val many = (worn * GROOVES_MOST).toInt().coerceIn(1, GROOVES_MOST)
                val ink = ink(Yt.Sun, f)
                val hub = androidx.compose.ui.geometry.Offset(size.width - 58.dp.toPx(), size.height / 2)
                for (g in 0 until many) {
                    val r = (56 - g * 4.4f).dp.toPx()
                    drawArc(ink, -9f, 18f, false, androidx.compose.ui.geometry.Offset(hub.x - r, hub.y - r), androidx.compose.ui.geometry.Size(r * 2, r * 2), alpha = 0.75f - g * 0.09f, style = Stroke(1.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                }
            })
        }
        // (no empty column where YouTube Music gives no length)
        if (v.durationMs > 0 || !numbered) {
            Spacer(Modifier.width(16.dp))
            // (even digits down the column, as the queue's: looks critic round 20, m-119)
            Text(if (v.durationMs > 0) formatDuration(v.durationMs) else "", style = Yt.body(13.sp, ink(Yt.Muted, f)).let { if (com.lumera.app.os.NeonOs.active) it.copy(fontFeatureSettings = "tnum") else it }, textAlign = TextAlign.End, modifier = Modifier.width(56.dp))
        }
    }
}

/** Neon Tokyo OS: a list's last row that leads on ("Show all songs"), focused as its song rows are. */
/** Neon Tokyo OS: an artist's top songs (no lengths) and their "Show all songs", as wide as such lines need. */
private val TOP_SONGS_W = 600.dp

@Composable
private fun TrackLink(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val f by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "trackLink")
    Row(
        modifier
            .keepsPlace(label)
            // (as wide as the top songs it ends: run 576 showed its "›" at the screen's far edge)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.widthIn(max = TOP_SONGS_W) else Modifier)
            .fillMaxWidth()
            .drawBehind { if (f > 0.01f) drawRoundRect(Color(0xFFF5F5F7), cornerRadius = CornerRadius(12.dp.toPx()), alpha = f) }
            .clip(RoundedCornerShape(12.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // (Neon Tokyo OS: on the titles' line, past the numbers and covers it ends: looks critic
        // round 18 found it on the covers' line, m-120)
        Spacer(Modifier.width(if (com.lumera.app.os.NeonOs.active) 96.dp else 38.dp))
        Text(label, style = Yt.body(15.sp, ink(Yt.Text, f), FontWeight.SemiBold), modifier = Modifier.weight(1f))
        Text("\u203A", style = Yt.body(20.sp, ink(Yt.Muted, f), FontWeight.Medium))
    }
}

/** Neon Tokyo OS: a row's words going dark as its white focus plate comes up ([f] 0..1). */
private fun ink(rest: Color, f: Float): Color =
    if (!com.lumera.app.os.NeonOs.active || f <= 0f) rest
    else androidx.compose.ui.graphics.lerp(rest, Color(0xFF111114).copy(alpha = 0.55f + 0.45f * rest.alpha), f)
