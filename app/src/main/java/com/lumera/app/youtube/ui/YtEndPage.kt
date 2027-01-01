package com.lumera.app.youtube.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtCountdown
import com.lumera.app.youtube.YtEngine
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** How many more videos stand under the next one. */
private const val END_CARDS = 4

/** What the end page leads with: the next video, or nothing known yet; and the ones under it. */
internal fun endPicks(count: YtVideo?, upNext: List<YtVideo>): Pair<YtVideo?, List<YtVideo>> {
    val next = count ?: upNext.firstOrNull()
    return next to upNext.filter { it.id != next?.id && it.title.isNotBlank() }.distinctBy { it.id }.take(END_CARDS)
}

/**
 * Neon Tokyo OS: a video that ended, as a page of its own (gap critic, 25 Dec: a small card in the
 * corner of a frozen last frame): the next video large, its picture melting into the page from the
 * right, Play now in focus, its seconds counting down in the button itself; under it four more to pick
 * from. Going down to them stops the count: nothing starts under a choice being made. With no next
 * video the one that ended stands there, with Play again and More videos.
 *
 * [lit] is told what the button or card in focus does, for the remote's Play key; [inRow] whether
 * the cards have the focus (Up then goes back to the buttons, not to the player's bar).
 */
@Composable
internal fun BoxScope.YtEndPage(
    now: YtNowPlaying,
    count: YtCountdown?,
    autoplayOff: Boolean,
    onNext: () -> Unit,
    onAgain: () -> Unit,
    onReplay: (() -> Unit)?,
    onCancel: () -> Unit,
    onHold: () -> Unit,
    onPick: (YtVideo) -> Unit,
    onMore: () -> Unit,
    lit: Array<(() -> Unit)?>,
    inRow: BooleanArray
) {
    val ended = now.video ?: return
    val (next, cards) = remember(count?.next?.id, now.upNext) { endPicks(count?.next, now.upNext) }
    val live = ended.isLive
    val finding = now.findingNext && next == null
    val hero = next ?: ended
    val first = remember { FocusRequester() }
    var has by remember { mutableStateOf(false) }
    LaunchedEffect(count != null) {
        // (the page's first frame already has its button in focus; a count that starts on a page
        // not yet touched takes the focus to Play now; Cancel going away gives it back)
        if (count != null || !has) runCatching { first.requestFocus() }
        repeat(12) { delay(40); if (!has) runCatching { first.requestFocus() } }
    }
    val pageIn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pageIn.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }

    // the seconds left, read where they are drawn
    var left by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(count) {
        while (count != null) {
            val rest = count.at - android.os.SystemClock.uptimeMillis()
            left = (rest.toFloat() / count.lengthMs).coerceIn(0f, 1f)
            if (rest <= 0) break
            delay(50)
        }
    }

    // (the channel and the length asked of the video's details when the list didn't carry them)
    var asked by remember(hero.id) { mutableStateOf<Pair<String, Long>?>(null) }
    if (next != null && (next.channel.isBlank() || next.durationMs <= 0)) LaunchedEffect(next.id) {
        val meta = withTimeoutOrNull(4_000L) { YtEngine.metadata(next.copy(playlistId = null)) }
        if (meta != null) asked = meta.author.orEmpty() to meta.durationMs
    }
    val channel = com.lumera.app.youtube.bylineName((if (next == null) now.channel.ifBlank { hero.channel } else hero.channel).ifBlank { asked?.first.orEmpty() })
    val length = hero.durationMs.takeIf { it > 0 } ?: asked?.second?.takeIf { it > 0 }
    val facts = when {
        next != null -> listOfNotNull(channel.takeIf { it.isNotBlank() }, length?.let { formatDuration(it) }).joinToString("  \u00B7  ")
        // (its line is kept; the next comes into it, or nothing does and that is said)
        finding -> ""
        live -> "The live stream is over."
        else -> "Nothing is set to play after it."
    }
    LaunchedEffect(next?.id, cards.size) {
        if (next != null) android.util.Log.i("NeonYouTube", "end card: next video shown with its still (${next.id}${if (facts.isNotBlank()) ", " + facts else ""}), ${cards.size} more under it")
    }

    // What the button in focus does, for the remote's Play (by its name, looked up on every pass)
    var litName by remember { mutableStateOf<String?>(null) }
    val litNow = litName
    fun named(n: String, f: (() -> Unit)?): (() -> Unit)? = f?.let { g -> { android.util.Log.i("NeonYouTube", "end card: Play on the \"$n\" chip"); g() } }
    SideEffect {
        lit[0] = when {
            litNow == null -> null
            litNow == "next" -> named("Play now", onNext.takeIf { next != null })
            litNow == "again" -> named("Play again", onAgain.takeIf { !live })
            litNow == "replay" -> named("Watch from the start", onReplay?.takeIf { live })
            litNow == "more" -> named("More videos", onMore)
            litNow.startsWith("card:") -> cards.firstOrNull { "card:" + it.id == litNow }?.let { c -> named("card", { onPick(c) }) }
            else -> null
        }
    }
    fun Modifier.tells(name: String) = this.onFocusChanged { if (it.isFocused) litName = name else if (litName == name) litName = null }

    Box(Modifier.matchParentSize().graphicsLayer { alpha = pageIn.value }.onFocusChanged { has = it.hasFocus }) {
        // The page's own night, lit in the hero's colour, as the browse page is
        WatchMoreBackdrop(hero) { 1f }
        // (how far the words reach from their start: the picture comes in where they end, or its own
        // lettering ran on out of theirs; run 766's m-103)
        var said by remember(hero.id) { mutableStateOf(0f) }
        var saidEnded by remember(ended.id) { mutableStateOf(0f) }
        Hero(hero, dim = next == null, shown = { pageIn.value }, words = { px -> maxOf(56f * px + said, if (next != null) 148f * px + saidEnded else 0f) })

        // What ended, small on the page's first line
        if (next != null) Row(Modifier.padding(start = 56.dp, top = 36.dp).width(520.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                "https://i.ytimg.com/vi/${ended.id}/hqdefault.jpg", null, contentScale = ContentScale.Crop,
                modifier = Modifier.width(80.dp).height(45.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.08f))
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (live) "STREAM ENDED" else "VIDEO ENDED", style = YtType.eyebrow(11.sp), maxLines = 1)
                CutText(playerTitle(now.title), style = Yt.body(14.sp, Yt.Text.copy(alpha = 0.84f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp), onReach = { saidEnded = it })
            }
        }

        Column(
            // (standing on one line over the cards, so a title of one line or two keeps the buttons still)
            Modifier.height(if (cards.isEmpty()) 460.dp else 316.dp).padding(start = 56.dp).width(480.dp)
                .graphicsLayer { translationY = (1f - pageIn.value) * 14.dp.toPx() },
            verticalArrangement = Arrangement.Bottom
        ) {
            val word = when {
                next == null -> if (live) "STREAM ENDED" else "VIDEO ENDED"
                autoplayOff && count == null -> nextWord(next).uppercase() + "  \u00B7  AUTOPLAY IS OFF"
                else -> nextWord(next).uppercase()
            }
            Text(word, style = YtType.eyebrow(12.sp), maxLines = 1)
            CutText(
                playerTitle(if (next == null) now.title else next.title).ifBlank { if (next != null) "The next video" else if (live) "This stream" else "This video" },
                style = YtType.headline(32.sp).copy(lineBreak = LineBreak.Heading), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp), onReach = { said = it }
            )
            // (its line kept while the details are asked, so nothing moves when they come)
            CutText(facts.ifBlank { "\u00A0" }, style = Yt.body(15.sp, Yt.Muted, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            // (the chips carry 18 dp of their own under them)
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val lead = when { next != null -> "next"; live && onReplay != null -> "replay"; !live -> "again"; else -> "more" }
                fun at(name: String) = (if (lead == name) Modifier.focusRequester(first) else Modifier).tells(name)
                // (the count in the button it presses, which fills as the seconds go: a ring stood on the
                // picture, away from what it was about; looks critic round 44, m-100)
                val seconds by remember(count) { derivedStateOf { if (count == null) 0 else kotlin.math.ceil(left * count.lengthMs / 1000f).toInt().coerceAtLeast(1) } }
                if (next != null) TextChip(if (count != null) "Play now  \u00B7  $seconds" else "Play now", lit = true, icon = Icons.Rounded.PlayArrow, modifier = at("next").then(if (count != null) Modifier.drawWithContent {
                    drawContent()
                    // (the plate stands 18 dp over the chip's foot and grows a little in focus)
                    val foot = 18.dp.toPx()
                    val h = size.height - foot
                    val grow = if (litNow == "next") 1.06f else 1f
                    val w = size.width * grow
                    val plate = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(
                            androidx.compose.ui.geometry.Rect(Offset((size.width - w) / 2f, h * (1f - grow) / 2f), Size(w, h * grow)),
                            androidx.compose.ui.geometry.CornerRadius(h * grow / 2f)
                        ))
                    }
                    clipPath(plate) { drawRect(if (litNow == "next") Yt.Red.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.16f), Offset((size.width - w) / 2f, h * (1f - grow) / 2f), Size(w * (1f - left), h * grow)) }
                } else Modifier)) { onNext() }
                if (!live) TextChip("Play again", lit = lead == "again", icon = Icons.Rounded.Replay, modifier = at("again")) { onAgain() }
                if (live && onReplay != null) TextChip("Watch from the start", lit = lead == "replay", icon = Icons.Rounded.Replay, modifier = at("replay")) { onReplay() }
                if (count != null) TextChip("Cancel", modifier = at("cancel")) { runCatching { first.requestFocus() }; onCancel() }
                if (cards.isEmpty()) TextChip("More videos", lit = lead == "more", modifier = at("more")) { onMore() }
            }
        }

        if (cards.isNotEmpty()) Column(
            Modifier.padding(start = 56.dp, top = 316.dp, end = 56.dp).fillMaxWidth()
                .graphicsLayer { translationY = (1f - pageIn.value) * 26.dp.toPx() }
                .onFocusChanged {
                    inRow[0] = it.hasFocus
                    if (it.hasFocus) onHold()
                }
                // Down from the cards: all the rows to browse
                .onPreviewKeyEvent { e -> if (e.key == Key.DirectionDown) { if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) onMore(); true } else false }
        ) {
            Text("More videos", style = YtType.rowTitle(16.sp).copy(color = Yt.Text), maxLines = 1)
            Row(Modifier.padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                cards.forEachIndexed { i, c ->
                    androidx.compose.runtime.key(c.id) {
                        Box(Modifier.width(194.dp)) {
                            YtCard(
                                c, onClick = { onPick(c) }, onFocused = {}, fill = true,
                                modifier = Modifier.tells("card:" + c.id).focusProperties {
                                    up = first
                                    if (i == 0) this.left = FocusRequester.Cancel
                                    if (i == cards.lastIndex) this.right = FocusRequester.Cancel
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { lit[0] = null; inRow[0] = false } }
}

/**
 * The page's pictures asked for while the video still plays, [next] large and the cards' own, so the
 * page comes with them: it stood with empty plates for a second (looks critic round 45).
 */
internal fun warmEndPage(context: android.content.Context, next: YtVideo?, upNext: List<YtVideo>) {
    val (hero, cards) = endPicks(next, upNext)
    val loader = coil.Coil.imageLoader(context)
    val px = context.resources.displayMetrics.density
    hero?.let { loader.enqueue(coil.request.ImageRequest.Builder(context).data("https://i.ytimg.com/vi/${it.id}/maxresdefault.jpg").size((660 * px).toInt(), (372 * px).toInt()).noBars().build()) }
    (listOfNotNull(hero) + cards).forEach { v ->
        val w = (Yt.CardWidth.value * px).toInt()
        v.thumb?.takeIf { it.isNotBlank() }?.let { loader.enqueue(coil.request.ImageRequest.Builder(context).data(it).size(w, w * 9 / 16).build()) }
    }
}

/** The hero's large picture in the page's top right corner, melting away to the left and below. */
@Composable
private fun BoxScope.Hero(v: YtVideo, dim: Boolean, shown: () -> Float, words: (density: Float) -> Float) {
    // (a frame out of the film first, whose middle has no lettering for the page's own to lie over; where there
    // is none the card's picture begins clear of the words; looks critic round 78)
    val frame = frameFor(v.id, large = true)
    // (none found, or not yet: the colours of its card's picture, and the picture itself small and whole, with
    // an edge of its own. Cut by the page's fades it was a poster with half its lettering gone; looks critic round 79)
    if (frame.isNullOrEmpty()) {
        Box(Modifier.align(Alignment.TopEnd).width(660.dp).height(372.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = if (dim) 0.62f else 1f }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.5f to Color.Black), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0.4f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }) { YtWash(v.thumb?.takeIf { it.isNotBlank() } ?: "https://i.ytimg.com/vi/${v.id}/mqdefault.jpg", 0.5f) }
        if (frame != null) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            var at by remember(v.id) { mutableIntStateOf(0) }
            val pictures = remember(v.id) { listOf("https://i.ytimg.com/vi/${v.id}/maxresdefault.jpg", "https://i.ytimg.com/vi/${v.id}/hq720.jpg", "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg") }
            AsyncImage(
                remember(v.id, at) { coil.request.ImageRequest.Builder(ctx).data(pictures[at]).noBars().apply { v.thumb?.takeIf { it.isNotBlank() }?.let { placeholderMemoryCacheKey(it) } }.crossfade(200).build() },
                null, contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 84.dp, end = 55.dp).width(320.dp).height(180.dp)
                    .graphicsLayer { alpha = (if (dim) 0.62f else 1f) * shown(); val s = 1.03f - 0.03f * shown(); scaleX = s; scaleY = s }.clip(RoundedCornerShape(12.dp)),
                onError = { if (at < pictures.lastIndex) at++ },
                onSuccess = { s -> if (s.result.drawable.intrinsicWidth == 120 && at < pictures.lastIndex) at++ }
            )
        }
        return
    }
    val stills = remember(v.id, frame) { listOf(frame) + listOf("https://i.ytimg.com/vi/${v.id}/maxresdefault.jpg", "https://i.ytimg.com/vi/${v.id}/hq720.jpg", "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg") }
    var tried by remember(v.id, frame) { mutableIntStateOf(0) }
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .width(660.dp)
            .height(372.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = if (dim) 0.62f else 1f }
            .drawWithContent {
                drawContent()
                // (the page is 960 dp wide and this stands at its right: the words' end in its own width)
                val from = ((words(density) - 300f * density) / size.width).coerceIn(0.1f, 0.42f)
                drawRect(Brush.horizontalGradient(0f to Color.Transparent, from to Color.Black.copy(alpha = 0.08f), from + 0.26f to Color.Black.copy(alpha = 0.86f), from + 0.4f to Color.Black), blendMode = BlendMode.DstIn)
                drawRect(Brush.verticalGradient(0.62f to Color.Black, 0.86f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
    ) {
        AsyncImage(
            remember(v.id, tried, frame) {
                coil.request.ImageRequest.Builder(context).data(stills[tried]).noBars().crossfade(260).build()
            },
            null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer { val s = 1.05f - 0.05f * shown(); scaleX = s; scaleY = s },
            onError = { if (tried < stills.lastIndex) tried++ },
            // (YouTube's grey "no picture" is 120 x 90: the next still)
            onSuccess = { s -> if (s.result.drawable.intrinsicWidth == 120 && tried < stills.lastIndex) tried++ }
        )
    }
}
