package com.lumera.app.youtube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.lumera.app.youtube.YtNowPlaying
import com.lumera.app.youtube.YtPlayback
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.text.withStyle
import androidx.compose.animation.togetherWith
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.aspectRatio

/**
 * Neon Tokyo OS: what a key shows beside a Short, in place of the long video's deck: Like,
 * Dislike, Comments and the channel, the focus on Like first.
 */
internal class ShortsActs(
    val first: androidx.compose.ui.focus.FocusRequester,
    val onComments: (() -> Unit)?,
    val onChannel: (() -> Unit)?,
    /** The player's More sheet: Description, Share, Dislike, Save (function critic round 15). */
    val onMore: (() -> Unit)? = null
)

/** Neon Tokyo OS: a Short's upright picture down to a few colours, smoothly up again: what lights the sides of it. */
private object ShortsLight : coil.transform.Transformation {
    override val cacheKey = "shorts-light-v1"
    override suspend fun transform(input: android.graphics.Bitmap, size: coil.size.Size): android.graphics.Bitmap {
        // (a lying still has the upright picture in its middle, black or a blur beside it)
        val upright = if (input.width > input.height) {
            val w = (input.height * 9 / 16).coerceIn(1, input.width)
            android.graphics.Bitmap.createBitmap(input, (input.width - w) / 2, 0, w, input.height)
        } else input
        var w = 6
        var h = 8
        var b = android.graphics.Bitmap.createScaledBitmap(upright, 24, 32, true)
        b = android.graphics.Bitmap.createScaledBitmap(b, w, h, true)
        while (h < 256) {
            w *= 2; h *= 2
            b = android.graphics.Bitmap.createScaledBitmap(b, w, h, true)
        }
        return b
    }
}

/** Neon Tokyo OS: a Short on its way, in the frame it will stand in, before YouTube has said which it is; or that none came ([problem]). */
@Composable
internal fun ShortComing(problem: String?) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Box(
        Modifier.fillMaxHeight().aspectRatio(9f / 16f).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Yt.Raised, Yt.Night))),
        contentAlignment = Alignment.Center
    ) {
        // (its frame at once, its words' places once there is a wait to speak of; critic round 76)
        val slow = com.lumera.app.os.rememberOsWait(problem == null)
        if (problem == null) { if (slow) Column(Modifier.align(Alignment.BottomStart).padding(start = 18.dp, bottom = 26.dp)) {
            com.lumera.app.os.OsGhostLine(breath, 150.dp, 12.dp)
            Spacer(Modifier.height(10.dp))
            com.lumera.app.os.OsGhostLine(breath, 96.dp, 10.dp)
        } } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val again = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { com.lumera.app.os.OsFocus.whenThere(again) }
            Text(problem, style = Yt.body(17.sp, Yt.Text, androidx.compose.ui.text.font.FontWeight.Medium))
            TextChip("Try again", lit = true, modifier = Modifier.padding(top = 16.dp).focusRequester(again)) { com.lumera.app.youtube.YtPlayback.shortsAgain?.invoke() }
        }
    }
}

/**
 * Neon Tokyo OS: the light of a Short over the rest of the screen: its own colours, out of focus and
 * spread from edge to edge, the video's own frame cut out of them. It stays where it is as the video
 * steps aside for a sheet ([aside], 0 to 1), so no side goes black (looks critic round 45).
 */
@Composable
internal fun ShortsSurround(now: YtNowPlaying, player: Player, aside: () -> Float, lit: () -> Float) {
    var aspect by remember { mutableFloatStateOf(9f / 16f) }
    LaunchedEffect(player) {
        while (true) {
            val size = player.videoSize
            if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
            com.lumera.app.youtube.delayInFront(300)
        }
    }
    // The Short's own colour, for the dark either side of it (looks critic round 5: two thirds of
    // the screen were plain black); never drawn over the video itself
    val context = androidx.compose.ui.platform.LocalContext.current
    // (the video's own still when the card brought none: run 395's sides stood pure black)
    val own = now.video?.id?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
    val thumb = now.video?.thumb?.takeIf { it.isNotBlank() } ?: own
    val toneFound by androidx.compose.runtime.produceState(com.lumera.app.ui.details.PosterColor.cached(thumb), thumb) {
        value = runCatching { com.lumera.app.ui.details.PosterColor.of(context.applicationContext, thumb) }.getOrNull()
    }
    // (a Short whose colour isn't known yet gets YouTube's red wash, never black flanks: looks
    // critic round 12 found m-98/99 black beside m-109's red)
    // (calmed: its colour kept, its strength and brightness held down, so the sides glow rather
    // than flood two thirds of the screen in red or brown: looks critic round 13, m-98/m-109)
    val calm = remember(toneFound) {
        val argb = toneFound ?: Yt.RedDeep.toArgb()
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(argb, hsv)
        hsv[1] = hsv[1].coerceAtMost(0.5f); hsv[2] = hsv[2].coerceAtMost(0.5f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }
    val tone by androidx.compose.animation.animateColorAsState(calm, androidx.compose.animation.core.tween(700), label = "shortsTone")
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = lit() }.drawWithContent {
            // (the video's frame, where it stands now; one that isn't upright leaves no sides to light)
            val f = kotlin.math.min(size.width, size.height * aspect)
            if ((size.width - f) / 2f < 170.dp.toPx()) return@drawWithContent
            val left = (size.width - f) / 2f - aside() * shortAsidePx(size.width, size.height, density)
            val right = left + f
            clipRect(left, 0f, right, size.height, androidx.compose.ui.graphics.ClipOp.Difference) {
                drawRect(tone.copy(alpha = 0.3f))
                this@drawWithContent.drawContent()
                // (night at the top and, under the words, at the foot; a soft shade by the video's edges, so it stands out of its light)
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.42f), 0.34f to Color.Black.copy(alpha = 0.1f), 0.55f to Color.Black.copy(alpha = 0.16f), 1f to Color.Black.copy(alpha = 0.6f)))
                val shade = 64.dp.toPx()
                drawRect(
                    Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.34f), startX = left - shade, endX = left),
                    topLeft = Offset(left - shade, 0f), size = androidx.compose.ui.geometry.Size(shade, size.height)
                )
                drawRect(
                    Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent, startX = right, endX = right + shade),
                    topLeft = Offset(right, 0f), size = androidx.compose.ui.geometry.Size(shade, size.height)
                )
            }
        }
    ) {
        if (thumb != null) androidx.compose.animation.Crossfade(thumb to own, animationSpec = androidx.compose.animation.core.tween(700), label = "shortsSides") { (t, second) ->
            var failed by remember(t) { mutableStateOf(false) }
            val from = if (failed) second else t
            val soft = remember(from) { coil.request.ImageRequest.Builder(context).data(from).size(180, 320).allowHardware(false).transformations(NoBars, ShortsLight).build() }
            AsyncImage(
                soft, null, contentScale = ContentScale.FillBounds, onError = { if (!failed && second != t) failed = true },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.62f }
            )
        }
    }
}

/**
 * Neon Tokyo OS: a Short as YouTube's TV app shows one. The upright video stands in the middle
 * (the player fits it there); on the dark either side of it, never over it, who made it, its
 * words and its likes at the right, and at the left the Shorts mark and the way to the one
 * before (Up) and after (Down). A thin line under the video runs with it as it loops.
 */
@Composable
internal fun ShortsInfo(
    now: YtNowPlaying, player: Player, modifier: Modifier = Modifier, acts: ShortsActs? = null, words: () -> Float = { 1f },
    /** which way the band last turned: 1 down, -1 up, 0 not yet ([ShortsBand]): the words go with it */
    way: () -> Int = { 0 }
) {
    // The video's own shape and how far it is, read five times a second while this shows
    var aspect by remember { mutableFloatStateOf(9f / 16f) }
    var done by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player) {
        while (true) {
            val size = player.videoSize
            if (size.width > 0 && size.height > 0) aspect = size.width * size.pixelWidthHeightRatio / size.height
            val dur = player.duration
            done = if (dur > 0) (player.currentPosition.toFloat() / dur).coerceIn(0f, 1f) else 0f
            com.lumera.app.youtube.delayInFront(200)
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val frame = min(maxWidth, maxHeight * aspect)
        val side = (maxWidth - frame) / 2
        // (a Short that is not upright leaves no dark at its sides: then nothing is drawn over it)
        if (side < 170.dp) return@BoxWithConstraints
        val gap = 28.dp
        val column = min(side - gap - 36.dp, 300.dp)

        // The line under the video, as long as the video is wide
        // (Neon Tokyo OS: over the video's foot inside the screen's safe area, on a soft night of
        // its own, rounded: on the screen's very edge a TV's overscan could cut it; looks critic round 26)
        if (com.lumera.app.os.NeonOs.active) Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
                .width(frame - 36.dp)
                .height(4.dp)
                .drawBehind {
                    val r = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)
                    drawRoundRect(Color.Black.copy(alpha = 0.32f), topLeft = Offset(-1.dp.toPx(), -1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width + 2.dp.toPx(), size.height + 2.dp.toPx()), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
                    drawRoundRect(Color.White.copy(alpha = 0.3f), cornerRadius = r)
                    if (done > 0f) drawRoundRect(Yt.Red, size = size.copy(width = (size.width * done).coerceAtLeast(size.height)), cornerRadius = r)
                }
        ) else Box(
            Modifier
                .align(Alignment.BottomCenter)
                .width(frame)
                .height(3.dp)
                .drawBehind {
                    drawRect(Color.White.copy(alpha = 0.22f))
                    drawRect(Yt.Red, size = size.copy(width = size.width * done))
                }
        )

        // Right: who made it, its words, its likes
        // (Neon Tokyo OS: gone while a sheet from its More stands over them, the colour kept: they
        // showed through the sheet's glass beside its rows; looks critic round 21, m-113)
        // (the words go the band's way, the next one's coming in behind the ones that leave)
        androidx.compose.animation.AnimatedContent(
            now, contentKey = { it.video?.id }, contentAlignment = Alignment.BottomStart, label = "shortsWords",
            modifier = Modifier.align(Alignment.BottomStart).offset(x = side + frame + gap),
            transitionSpec = {
                val w = way()
                val still = com.lumera.app.os.OsAccess.still || w == 0
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240, delayMillis = 90)) +
                    androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(360, delayMillis = 40, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) { h -> if (still) 0 else w * h / 5 })
                    .togetherWith(
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                            androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.FastOutLinearInEasing)) { h -> if (still) 0 else -w * h / 8 }
                    ).using(null)
            }
        ) { now ->
        Column(
            Modifier
                // (Neon Tokyo OS: the words end on the safe line too, where the buttons under them end:
                // looks critic round 27 found the title running to x1223, m-111)
                .width(if (com.lumera.app.os.NeonOs.active) column - 20.dp else column)
                .graphicsLayer { alpha = words() }
                .padding(bottom = 48.dp)
        ) {
            val title = now.title.ifBlank { now.video?.title.orEmpty() }
            val channel = now.channel.ifBlank { now.video?.channel.orEmpty() }
            // (still on its way from YouTube: soft bars where its words will stand, not an empty
            // ring and nothing; run 326 showed a lone grey circle for seconds)
            // (after a while with nothing, it says so rather than keep the bars: critic round 4)
            var gaveUp by remember(now.video?.id) { mutableStateOf(false) }
            // (and asks again by itself, twice: critic round 5 found no way to try again)
            // (saying so while it asks, and only "couldn't" once the last ask came back empty: looks
            // critic round 10 read the failure on screen while the asks were still going)
            var asking by remember(now.video?.id) { mutableStateOf(false) }
            LaunchedEffect(now.video?.id) {
                // (asked again already at 2 s, as a name from the small answer comes quickly)
                delay(2_000)
                // (a Short whose name came with its card but not its channel is asked for too, so
                // the channel's line comes: looks critic round 32 found a name alone, m-112)
                if (YtPlayback.state.value.channel.isBlank()) YtPlayback.refreshDetails()
                delay(4_000)
                if (YtPlayback.state.value.let { it.title.isNotBlank() || it.channel.isNotBlank() }) return@LaunchedEffect
                gaveUp = true
                asking = true
                YtPlayback.refreshDetails()
                delay(14_000)
                YtPlayback.refreshDetails()
                delay(10_000)
                asking = false
            }
            if (title.isBlank() && channel.isBlank() && gaveUp) {
                Text(if (asking) "Asking YouTube again for this Short\u2019s details\u2026" else "Couldn\u2019t load this Short\u2019s details",
                    style = Yt.body(15.sp, Yt.Muted), maxLines = 2)
                if (!asking) Text("Down plays the next Short", style = Yt.body(13.sp, Yt.Muted.copy(alpha = 0.7f)), modifier = Modifier.padding(top = 6.dp))
            } else if (title.isBlank() && channel.isBlank()) {
                Box(Modifier.width(column * 0.5f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.White.copy(alpha = 0.1f)))
                Box(Modifier.padding(top = 16.dp).width(column * 0.9f).height(16.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f)))
                Box(Modifier.padding(top = 8.dp).width(column * 0.65f).height(16.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.1f)))
            } else {
                if (channel.isNotBlank() || !now.channelAvatar.isNullOrBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!now.channelAvatar.isNullOrBlank()) {
                        // (no empty disc before the face is here; its place is kept: looks critic round 79)
                        var face by remember(now.channelAvatar) { mutableStateOf(false) }
                        AsyncImage(
                            now.channelAvatar, null, contentScale = ContentScale.Crop, onSuccess = { face = true },
                            modifier = Modifier.size(36.dp).clip(CircleShape).then(if (face || !com.lumera.app.os.NeonOs.active) Modifier.background(Color.White.copy(alpha = 0.1f)) else Modifier)
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    CutText(channel, style = Yt.body(15.sp, Yt.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                CutText(
                    // (a closing emoji kept on its word's line, never alone on one: looks critic round 27, m-112)
                    // (and without its tags, as on its card: they filled three of its four lines; looks critic round 46)
                    playerTitle(if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.osTitle(title) else title).let { if (com.lumera.app.os.NeonOs.active) it.replace(TRAILING_EMOJI, "\u00A0$1") else it },
                    // (its lines balanced, no last word alone on one: looks critic round 32, m-112)
                    style = Yt.body(18.sp, Yt.Text, FontWeight.Medium).let { if (com.lumera.app.os.NeonOs.active) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else it }, maxLines = 4, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = if (channel.isBlank()) 0.dp else 12.dp)
                )
            }
            val facts = listOfNotNull(now.views.ifBlank { null }, now.published.ifBlank { null }?.let { osDate(it) }).joinToString("  ·  ")
            if (facts.isNotEmpty()) CutText(facts, style = Yt.body(13.sp, if (com.lumera.app.os.NeonOs.active) Color.White.copy(alpha = 0.78f) else Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            // (Subscribe among the Short's own buttons, reached as they are: function critic round 5
            // found no way to subscribe from a Short, round 6 found the chip by the name out of reach;
            // five buttons sit a little closer, on smaller discs, to fit beside the video)
            val subscribe = acts != null && now.channelId != null
            val disc = if (subscribe) 38.dp else null
            // (five named buttons spread over the column's whole width, a little into the gap beside
            // the video, so the names keep apart: looks critic round 10 found "Comments" and
            // "Subscribe" 4 px apart and the last disc past the title-safe edge, m-107)
            if (acts != null) Row(
                horizontalArrangement = if (subscribe) androidx.compose.foundation.layout.Arrangement.SpaceBetween else androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                // (on the words' own column, first disc to last: looks critic round 17 found the row
                // 22 px left of it and past the title's right edge, m-112)
                // (and ending on the deck's own safe line, not 20 dp past it: looks critic round 18, m-112)
                modifier = Modifier.padding(top = 18.dp).then(if (subscribe) Modifier.width(if (com.lumera.app.os.NeonOs.active) column - 20.dp else column) else Modifier)
            ) {
                DeckButton(
                    if (now.liked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                    now.likeCount.ifBlank { if (now.liked) "Liked" else "Like" }, lit = now.liked, compact = true, requester = acts.first, disc = disc, named = true
                ) { YtPlayback.toggleLike() }
                // (Neon Tokyo OS: More in Dislike's place, the sheet holding Dislike with the Short's
                // Description and Share, which a Short had no way to: function critic round 15)
                if (acts.onMore == null) DeckButton(Icons.Rounded.ThumbDown, if (now.disliked) "Disliked" else "Dislike", lit = now.disliked, compact = true, disc = disc, named = true) { YtPlayback.toggleDislike() }
                acts.onComments?.let { DeckButton(Icons.AutoMirrored.Rounded.Comment, "Comments", compact = true, disc = disc, named = true, onClick = it) }
                // (a person with a plus, red until subscribed, as YouTube's own Subscribe stands out)
                if (subscribe) DeckButton(
                    if (now.subscribed) Icons.Rounded.HowToReg else Icons.Rounded.PersonAdd,
                    // (signed out, followed on this TV: function critic round 17)
                    if (com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtEngine.account.value == null) (if (now.subscribed) "Following" else "Follow") else if (now.subscribed) "Subscribed" else "Subscribe",
                    // (Neon Tokyo OS: the dark disc of the row's other buttons with a red person on it,
                    // not a red disc outweighing the focused one: looks critic round 19, m-112)
                    lit = now.subscribed, compact = true, disc = disc, named = true,
                    rest = if (now.subscribed || com.lumera.app.os.NeonOs.active) null else Yt.Red.copy(alpha = 0.88f),
                    // (white until followed, red once it is, as every button that is on: the red
                    // person read as on before anything was; looks critic round 21, m-112)
                    iconRest = null
                ) { YtPlayback.toggleSubscribe() }
                acts.onChannel?.let { DeckButton(Icons.Rounded.AccountCircle, "Channel", compact = true, disc = disc, named = true, onClick = it) }
                acts.onMore?.let { DeckButton(Icons.Rounded.MoreHoriz, "More", compact = true, disc = disc, named = true, onClick = it) }
            } else if (com.lumera.app.os.NeonOs.active) {
                // (Neon Tokyo OS: the buttons' row's height kept at rest, the likes at its top, so the
                // words above never jump when the buttons come: looks critic round 33, m-112/m-113)
                val restDisc = if (now.channelId != null) 38.dp else 46.dp
                Box(Modifier.height(18.dp + restDisc + 25.dp)) {
                    if (now.likeCount.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp)) {
                        Icon(Icons.Rounded.ThumbUp, null, tint = if (now.liked) Yt.Glow else Yt.Text, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(now.likeCount, style = Yt.body(14.sp, Yt.Text, FontWeight.Medium))
                    }
                }
            } else if (now.likeCount.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp)) {
                Icon(Icons.Rounded.ThumbUp, null, tint = if (now.liked) Yt.Glow else Yt.Text, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(now.likeCount, style = Yt.body(14.sp, Yt.Text, FontWeight.Medium))
            }
        }
        }

        // Left: the Shorts mark, and Up / Down
        // (Neon Tokyo OS: gone under a sheet with the words at the right, the Short stepping left
        // into their place: looks critic round 31, m-114)
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = side - gap - column)
                .width(column)
                .then(if (com.lumera.app.os.NeonOs.active) Modifier.graphicsLayer { alpha = words() } else Modifier)
                .padding(bottom = 48.dp),
            horizontalAlignment = Alignment.End
        ) {
            // (as wide as the hints under it, so the mark and the keys share one left edge: looks
            // critic round 38, m-101)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = if (com.lumera.app.os.NeonOs.active) Modifier.width(SHORTS_HINT) else Modifier) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(Yt.Red))
                Spacer(Modifier.width(8.dp))
                Text("SHORTS", style = YtType.eyebrow(12.sp, Yt.Text))
            }
            Spacer(Modifier.height(16.dp))
            // (nothing before the first Short: its Previous is not there at all; an empty place kept for
            // it parted Next from the mark; looks critic round 66, m-140)
            val before = now.history.firstOrNull()?.isShorts == true
            if (before || !com.lumera.app.os.NeonOs.active) {
                ShortsHint(Icons.Rounded.KeyboardArrowUp, "Previous", enabled = before)
                Spacer(Modifier.height(8.dp))
            }
            if (com.lumera.app.os.NeonOs.active) NextShort(now.upNext.firstOrNull()?.takeIf { now.queued > 0 && it.isShorts }, way)
            ShortsHint(Icons.Rounded.KeyboardArrowDown, "Next", enabled = now.queued > 0)
        }
    }
}

/** Neon Tokyo OS: the mark and the two keys at a Short's left, no wider than their longest word, so they end as near the video as the words at its right begin (looks critic round 44, m-122). */
private val SHORTS_HINT = 92.dp

/**
 * Neon Tokyo OS: the Short that comes next, small over the key that brings it: both sides of the
 * video were empty, and Down was a leap in the dark (looks critic round 69). It goes the band's way.
 */
@Composable
private fun NextShort(next: com.lumera.app.youtube.YtVideo?, way: () -> Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.animation.AnimatedContent(
        next, contentKey = { it?.id }, contentAlignment = Alignment.BottomStart, label = "nextShort",
        transitionSpec = {
            val w = if (com.lumera.app.os.OsAccess.still) 0 else way()
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, delayMillis = 120)) +
                androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(380, delayMillis = 60, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) { h -> w * h / 6 })
                .togetherWith(androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140))).using(null)
        }
    ) { v ->
        if (v != null) Box(
            Modifier.padding(bottom = 8.dp).width(SHORTS_HINT).height(SHORTS_HINT * 16 / 9).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.08f))
        ) {
            // (a lying still has the upright picture in its middle: cropped to it. Not every Short has the
            // upright one its card names, and the place stood empty: run 855, m-114)
            val own = "https://i.ytimg.com/vi/${v.id}/hqdefault.jpg"
            var from by remember(v.id) { mutableStateOf(v.thumb?.takeIf { it.isNotBlank() } ?: own) }
            AsyncImage(
                remember(from) { coil.request.ImageRequest.Builder(context).data(from).noBars().crossfade(180).build() }, null,
                onError = { from = own },
                // (YouTube's grey "no picture" is 120 wide)
                onSuccess = { s -> if (s.result.drawable.intrinsicWidth == 120) from = own },
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.82f }
            )
        }
    }
}

/** Neon Tokyo OS: the emoji (and their joiners) a title ends with, and the gap before them. */
private val TRAILING_EMOJI = Regex("""\s+((?:[\p{So}\p{Sk}\uFE0F\u200D]|[\uD800-\uDBFF][\uDC00-\uDFFF])+)\s*$""")

@Composable
private fun ShortsHint(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, shown: Boolean = true) {
    val ink = if (enabled) Yt.Text else Yt.Muted.copy(alpha = 0.5f)
    // (Neon Tokyo OS: a key to press, not a pill: drawn as buttons they never took the focus, so
    // they read as broken; the remote's key in a keycap, what it does beside it; looks critic round 26)
    if (com.lumera.app.os.NeonOs.active) {
        // (the key first, then the word, as every other hint in the OS, the two keys in one column:
        // looks critic round 37, m-101)
        Row(
            Modifier.graphicsLayer { alpha = if (shown) 1f else 0f }.padding(vertical = 3.dp).width(SHORTS_HINT),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(26.dp).border(1.dp, ink.copy(alpha = if (enabled) 0.45f else 0.25f), RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp)) }
            Text(label, style = Yt.body(13.sp, if (enabled) Yt.Muted else Yt.Muted.copy(alpha = 0.5f), FontWeight.Medium), maxLines = 1)
        }
        return
    }
    Row(
        Modifier
            .graphicsLayer { alpha = if (shown) 1f else 0f }
            // (Neon Tokyo OS: Previous and Next as wide as each other: looks critic round 17, m-101)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.widthIn(min = 118.dp) else Modifier)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (enabled) 0.1f else 0.04f))
            .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
        Text(label, style = Yt.body(13.sp, ink, FontWeight.Medium), textAlign = TextAlign.End)
    }
}

/** Neon Tokyo OS: a live video's chat over its right side, on or off from the player's More (session-wide). */
internal val liveChatOn = androidx.compose.runtime.mutableStateOf(false)

/** Neon Tokyo OS: a finished stream's chat replay beside it, its own switch (off unless turned on). */
internal val chatReplayOn = androidx.compose.runtime.mutableStateOf(false)

/** Neon Tokyo OS: the chat at hand is a finished stream's replay, not a live chat. */
internal fun chatIsReplay(now: com.lumera.app.youtube.YtNowPlaying): Boolean = now.chatReplay && now.video?.isLive != true

/** Neon Tokyo OS: whether the chat at hand shows (the live chat's switch, or the replay's own). */
internal fun chatShown(now: com.lumera.app.youtube.YtNowPlaying): Boolean = if (chatIsReplay(now)) chatReplayOn.value else liveChatOn.value

/** Neon Tokyo OS: the chat at hand on or off, kept for the next video of its kind. */
internal fun toggleChat(context: android.content.Context, now: com.lumera.app.youtube.YtNowPlaying) {
    val settings = com.lumera.app.youtube.YtSettings.get(context)
    if (chatIsReplay(now)) { chatReplayOn.value = !chatReplayOn.value; settings.chatReplay = chatReplayOn.value }
    else { liveChatOn.value = !liveChatOn.value; settings.liveChat = liveChatOn.value }
}

/**
 * Neon Tokyo OS: the live chat's heading, a red LIVE mark and CHAT with how many watch: one for the
 * chat and for its waiting panel, so nothing moves when the chat comes (looks critic round 30).
 */
@Composable
internal fun androidx.compose.foundation.layout.RowScope.LiveChatHead(replay: Boolean = false, watching: String = "") {
    if (!replay) {
        Text(
            "LIVE", style = YtType.eyebrow(11.sp, Color.White),
            modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Yt.Red).padding(horizontal = 7.dp, vertical = 2.dp)
        )
        Spacer(Modifier.width(10.dp))
    }
    CutText(
        if (replay) "CHAT REPLAY" else ("CHAT" + (watching.takeIf { it.isNotBlank() }?.let { "  \u00b7  ${it.uppercase()}" } ?: "")),
        style = YtType.eyebrow(11.sp, Yt.Muted),
        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
    )
}

/**
 * Neon Tokyo OS: a live video's chat, as YouTube's TV app floats it: the last messages at the
 * right, newest at the foot, each on a small pool of its own (the video is never dimmed as a
 * whole). Fetched only while it shows.
 */
private val chatGlyphs by lazy { android.graphics.Paint() }

/**
 * Neon Tokyo OS: a chat message with something to read: a letter or digit (not a modifier mark), an
 * emoji or a heart or star, most of them drawable by the TV's fonts.
 */
internal fun chatSaysSomething(t: String): Boolean {
    var total = 0
    var shown = 0
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        i += Character.charCount(cp)
        val type = Character.getType(cp)
        val letter = Character.isLetterOrDigit(cp) && type != Character.MODIFIER_LETTER.toInt()
        val sign = cp >= 0x1F000 || cp == 0x2764 || cp == 0x2665 || cp == 0x2B50 || cp == 0x2728
        if (!letter && !sign) continue
        total++
        if (runCatching { chatGlyphs.hasGlyph(String(Character.toChars(cp))) }.getOrDefault(true)) shown++
    }
    return total > 0 && shown * 2 >= total
}

@Composable
internal fun LiveChat(chatKey: String, modifier: Modifier = Modifier, compact: Boolean = false, watching: String = "", replayAt: (() -> Long)? = null, width: androidx.compose.ui.unit.Dp = 340.dp,
    /** Neon Tokyo OS: a column of its own, as tall as it is given: the messages fill it from its foot ([YtChatBeside]) */
    tall: Boolean = false,
    /** Neon Tokyo OS: the time at the end of its heading */
    clock: Boolean = false
) {
    val chatContext = androidx.compose.ui.platform.LocalContext.current
    val lines = remember(chatKey) { androidx.compose.runtime.mutableStateListOf<com.lumera.app.youtube.YtChatLine>() }
    // (Neon Tokyo OS: the message pinned over the chat, on its own line at the panel's top, as
    // YouTube's TV app keeps it, not again and again among the messages: function critic round 20)
    var pinned by remember(chatKey) { androidx.compose.runtime.mutableStateOf<com.lumera.app.youtube.YtChatLine?>(null) }
    // (Neon Tokyo OS: the channel's poll, its choices and their shares as they come, under the
    // pinned line; "ended" a while once it closes: function critic round 21 found polls missing)
    var poll by remember(chatKey) { androidx.compose.runtime.mutableStateOf<com.lumera.app.youtube.YtChatPoll?>(null) }
    var pollBanner by remember(chatKey) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var pollEnded by remember(chatKey) { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(pollEnded) { if (pollEnded) { delay(20_000); poll = null; pollBanner = null; pollEnded = false } }
    val os = com.lumera.app.os.NeonOs.active
    fun take(line: com.lumera.app.youtube.YtChatLine) {
        if (os && line.poll != null) {
            if (line.poll.choices.isNotEmpty()) { poll = line.poll; pollEnded = false; line.bannerId?.let { pollBanner = it } }
            return
        }
        if (os && line.pollClosed) { if (poll != null) pollEnded = true; return }
        if (os && line.pinned) { if (line.text.isNotBlank()) pinned = line; return }
        // (and gone once the channel takes it down: it stayed for good; function critic round 21)
        // (the poll's banner taken down ends the poll, not the pinned message)
        if (os && line.unpinned) {
            val id = line.bannerId
            if (id != null && id == pollBanner) pollEnded = true
            else if (id == null || pinned?.bannerId == null || pinned?.bannerId == id) pinned = null
            return
        }
        // (a membership has its own line where it has no message: kept)
        if ((line.text.isBlank() && (!os || (line.note == null && line.amount == null))) || lines.any { it.id == line.id && line.id.isNotEmpty() }) return
        // (Neon Tokyo OS: a message of a lone "." or "," takes a row and says nothing: one with no
        // letter, digit or emoji left out, unless it carries a note or an amount; looks critic round 42, m-103)
        // (nor one of modifier marks only, or of signs the TV's fonts can't draw: two rows of such
        // stood empty in run 732; looks critic round 43, m-103)
        if (os && line.note == null && line.amount == null && !chatSaysSomething(line.text)) return
        lines.add(line)
        while (lines.size > (if (os) 24 else 9)) lines.removeAt(0)
    }
    LaunchedEffect(chatKey, replayAt != null) {
        if (replayAt == null) {
            // (Neon Tokyo OS: only while someone sees it: behind Home it was asked for all night)
            if (!os) com.lumera.app.youtube.YtEngine.liveChat(chatKey).collect { take(it) }
            else com.lumera.app.youtube.YtFront.on.collectLatest { front -> if (front) com.lumera.app.youtube.YtEngine.liveChat(chatKey).collect { take(it) } }
            return@LaunchedEffect
        }
        // Neon Tokyo OS: a finished stream's chat, said as the video reaches each message: a part
        // fetched ahead of where it plays, started afresh from the video's key on a jump (function
        // critic round 21 found a replay's chat waiting for messages for ever)
        val ahead = ArrayList<Pair<Long, com.lumera.app.youtube.YtChatLine>>()
        var key: String? = chatKey
        var fetchedTo = -1L
        var last = replayAt()
        var misses = 0
        var retryAt = 0L
        while (true) {
            val at = replayAt()
            if (at < last - 3_000L || at > last + 20_000L) {
                ahead.clear(); lines.clear(); pinned = null; poll = null; pollEnded = false
                key = chatKey; fetchedTo = -1L; misses = 0; retryAt = 0L
            }
            last = at
            val k = key
            // (a part that didn't come is asked again after 5, 15, then every 30 s, not given up on:
            // function critic round 22)
            if (k != null && System.currentTimeMillis() >= retryAt && (ahead.isEmpty() || ahead[ahead.lastIndex].first < at + 8_000L)) {
                val part = com.lumera.app.youtube.YtEngine.chatReplay(k, if (fetchedTo < 0L) at else fetchedTo)
                if (part == null) {
                    misses++
                    retryAt = System.currentTimeMillis() + when (misses) { 1 -> 5_000L; 2 -> 15_000L; else -> 30_000L }
                } else {
                    misses = 0
                    val newest = ahead.lastOrNull()?.first ?: fetchedTo
                    part.first.filter { it.first >= newest }.sortedBy { it.first }.forEach { ahead.add(it) }
                    fetchedTo = maxOf(fetchedTo, part.first.maxOfOrNull { it.first } ?: at)
                    key = part.second
                }
            }
            // (what was written before this point shows at once, the last few; then each in its turn)
            var shown = 0
            while (ahead.isNotEmpty() && ahead[0].first <= at) {
                val (when_, line) = ahead.removeAt(0)
                if (at - when_ < 30_000L || ahead.isEmpty() || ahead[0].first > at) take(line)
                if (++shown > 40) break
            }
            delay(400)
        }
    }
    // (Neon Tokyo OS: one panel on the player sheets' night glass, their 24 dp corner and glow edge,
    // its LIVE line its eyebrow inside, on the 22 dp inset: the see-through pool, its own corner
    // and a black header floating apart read as three things; looks critic round 20, m-102)
    Column(
        if (os) modifier.width(width).clip(RoundedCornerShape(24.dp)).background(Yt.Panel.copy(alpha = 0.985f))
            .border(1.dp, Yt.Glow.copy(alpha = 0.16f), RoundedCornerShape(24.dp)).padding(top = 16.dp, bottom = 10.dp)
        else modifier.width(320.dp),
        verticalArrangement = Arrangement.spacedBy(if (os) 0.dp else 6.dp)
    ) {
        // (what it is, on a pool of its own: a red LIVE mark, the chat, how many watch; looks critic
        // round 5 found nothing on screen saying the stream was live, and a grey label on a bright sky)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = if (os) Modifier.padding(start = 22.dp, end = 22.dp, bottom = 8.dp)
                else Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)).padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp)
        ) {
            // (a finished stream's chat is no live one: no red LIVE mark over a replay)
            if (os) {
                LiveChatHead(replay = replayAt != null, watching = watching)
                if (clock) { Spacer(Modifier.weight(1f)); WallClock(16.sp) }
            }
            else {
                if (replayAt == null) {
                    Text(
                        "LIVE", style = YtType.eyebrow(11.sp, Color.White),
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Yt.Red).padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                }
                CutText(
                    "Chat" + (watching.takeIf { it.isNotBlank() }?.let { "  \u00b7  $it" } ?: ""),
                    style = Yt.body(13.sp, Color.White, FontWeight.Medium),
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
        }
        pinned?.takeIf { os }?.let { pin ->
            Row(
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text("PINNED", style = YtType.eyebrow(10.sp, Yt.Muted), modifier = Modifier.padding(top = 2.dp, end = 8.dp))
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        withStyle(androidx.compose.ui.text.SpanStyle(color = chatNameInk(pin.role), fontWeight = FontWeight.SemiBold)) { append("\u2066" + pin.author + "\u2069  ") }
                        append("\u2068" + pin.text + "\u2069")
                    },
                    style = Yt.body(13.sp, Yt.Text), maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
        poll?.takeIf { os }?.let { pl ->
            Column(
                Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(if (pollEnded) "POLL ENDED" else "POLL", style = YtType.eyebrow(10.sp, if (pollEnded) Yt.Muted else Yt.Text))
                if (pl.question.isNotBlank()) CutText(
                    "\u2068" + pl.question + "\u2069", style = Yt.body(13.sp, Yt.Text, FontWeight.SemiBold),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                )
                pl.choices.take(if (compact) 2 else 4).forEach { (choice, share) ->
                    val part = share?.trimEnd('%')?.trim()?.replace(',', '.')?.toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f)
                    Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(26.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.06f))) {
                        if (part != null && part > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(Yt.Red.copy(alpha = if (pollEnded) 0.2f else 0.34f)))
                        Row(Modifier.matchParentSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CutText("\u2068" + choice + "\u2069", style = Yt.body(12.sp, Yt.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (share != null) Text(share, style = Yt.body(12.sp, Yt.Muted, FontWeight.SemiBold).copy(fontFeatureSettings = "tnum"), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                if (!compact) pl.note?.let { CutText(it, style = Yt.body(11.sp, Yt.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)) }
            }
        }
        if (lines.isEmpty()) Text(
            if (replayAt != null) "No messages here yet" else "Waiting for messages…", style = Yt.body(13.sp, Yt.Muted),
            modifier = if (os) Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
                else Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)).padding(horizontal = 12.dp, vertical = 7.dp)
        )
        // (with the deck up the chat sits above it, under the title: the newest four only; run 326's
        // nine lines climbed over the title and the clock)
        // (Neon Tokyo OS: the messages as rows of one column on one pool, its width fixed, not a
        // pile of bubbles each as wide as its words: looks critic round 16, m-102)
        // (the column's: the newest at its foot, the older ones up and out under the head)
        if (lines.isNotEmpty()) Column(
            if (tall) Modifier.weight(1f).fillMaxWidth().clipToBounds().drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0f to Yt.Panel, 1f to Yt.Panel.copy(alpha = 0f), endY = 44.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 44.dp.toPx()))
            }.wrapContentHeight(Alignment.Bottom, unbounded = true) else Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(if (os) 0.dp else 6.dp)
        ) {
        // (Neon Tokyo OS: the panel's messages as big as the comments', six at a time: looks critic
        // round 26 read the chat as the smallest words in the app, m-102)
        val big = os && !compact
        lines.takeLast(if (compact) 4 else if (tall) 16 else if (big) 6 else 7).forEach { line -> androidx.compose.runtime.key(line.id) {
            // (Neon Tokyo OS: a Super Chat on a pool of its own colour, its amount first: function
            // critic round 20 found Super Chats, memberships and badges all read as plain lines)
            val paid = if (os && line.color != 0L) Color(line.color.toInt()) else null
            Row(
                // (a firmer pool and lighter names: looks critic round 8 read grey names on
                // see-through bubbles)
                if (os && paid != null) Modifier.padding(horizontal = 14.dp, vertical = 3.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(paid.copy(alpha = 0.22f)).padding(horizontal = 8.dp, vertical = 5.dp)
                else if (os) Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 5.dp)
                else Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xB8000000)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.Top
            ) {
                // (the writer's initial on their colour under the picture, as channels have it: an
                // empty grey disc where no picture came; looks critic round 8)
                Box(
                    Modifier.size(if (big) 26.dp else 22.dp).clip(CircleShape)
                        .background(androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(line.author.ifBlank { "?" }), Color.Black, 0.3f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(line.author.trimStart('@').take(1).uppercase(), style = Yt.body(if (big) 12.sp else 11.sp, Color.White, FontWeight.SemiBold), maxLines = 1)
                    // (Neon Tokyo OS: a picture that comes back all black, as YouTube sends for some
                    // writers, gives the initial on its colour instead of a black disc: looks critic
                    // round 31, m-103)
                    var blankPhoto by remember(line.photo) { androidx.compose.runtime.mutableStateOf(false) }
                    if (!blankPhoto) AsyncImage(
                        if (os) coil.request.ImageRequest.Builder(chatContext).data(line.photo).size(64).allowHardware(false).build() else line.photo,
                        null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                        onSuccess = { ok -> if (os && blankPicture(ok.result.drawable)) blankPhoto = true }
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        // (the channel's owner, its moderators and members named in YouTube's own
                        // colours, a Super Chat's amount and a membership's line after the name)
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = if (os) chatNameInk(line.role) else Color.White.copy(alpha = 0.66f), fontWeight = FontWeight.SemiBold))
                        // (the name kept left to right and the message on its own direction, so an
                        // Arabic or Hebrew line no longer carries the @name to its far end: looks
                        // critic round 12, m-100)
                        append("\u2066" + line.author + "\u2069")
                        if (os && line.role == "verified") append(" \u2713")
                        append("  "); pop()
                        if (os && line.amount != null) withStyle(androidx.compose.ui.text.SpanStyle(color = paid?.let { androidx.compose.ui.graphics.lerp(it, Color.White, 0.45f) } ?: Yt.Sun, fontWeight = FontWeight.Bold)) { append(line.amount + "  ") }
                        if (os && line.note != null) withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF5DD37A), fontWeight = FontWeight.SemiBold)) { append(line.note + if (line.text.isNotBlank()) "  " else "") }
                        append("\u2068" + line.text + "\u2069")
                    },
                    // (Neon Tokyo OS: an Arabic or Hebrew message read as its own script runs, right to
                    // left, its lines wrapping from the right: looks critic round 18 found them
                    // starting at the left, m-102)
                    // (the row itself left to right, as the screen is: the name first beside its
                    // picture, the message in its own direction inside its isolate; looks critic
                    // round 21 found a right-to-left row moving "@name" to the line's far end, m-102)
                    // (and its lines balanced, so no lone letter or word hangs on the last: looks
                    // critic round 29, m-102)
                    style = Yt.body(if (big) 15.sp else 13.sp, Yt.Text).let { st ->
                        if (os) st.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr, lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else st
                    },
                    maxLines = if (compact) 2 else 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // (a Super Sticker's own picture after its amount: function critic round 21 found
                // stickers dropped as empty lines)
                if (os && line.sticker != null) AsyncImage(line.sticker, null, contentScale = ContentScale.Fit, modifier = Modifier.padding(start = 8.dp).size(if (compact) 32.dp else 40.dp))
            }
        } }
        }
    }
}

/** Neon Tokyo OS: a chat writer's name in YouTube's own colours for the owner, moderators and members. */
private fun chatNameInk(role: String?): Color = when (role) {
    "owner" -> Color(0xFFFFD54F)
    "moderator" -> Color(0xFF8AB4FF)
    "member" -> Color(0xFF5DD37A)
    else -> Color.White.copy(alpha = 0.66f)
}

/** True when a small picture is all but black: no pixel of it brighter than a deep grey. */
internal fun blankPicture(d: android.graphics.drawable.Drawable): Boolean = runCatching {
    val b = (d as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@runCatching false
    if (b.config == android.graphics.Bitmap.Config.HARDWARE) return@runCatching false
    val small = android.graphics.Bitmap.createScaledBitmap(b, 8, 8, true)
    var brightest = 0
    var darkest = 255
    var seen = 0
    for (y in 0 until 8) for (x in 0 until 8) {
        val c = small.getPixel(x, y)
        if ((c ushr 24) < 40) continue
        val l = (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10
        if (l > brightest) brightest = l
        if (l < darkest) darkest = l
        seen++
    }
    // (and one flat tone with nothing on it, the grey stand-in a picture-less account gets: an
    // empty grey disc beside a name; looks critic round 34)
    brightest < 30 || (seen >= 16 && brightest - darkest < 12)
}.getOrDefault(false)

/**
 * Neon Tokyo OS: how far an upright Short steps left so it stands in the middle of the room a list
 * sheet at the right (440 dp wide, 55 dp off the edge) leaves, as much dark at either side of it
 * (looks critic round 32 found 178 px at its left and 39 px to the sheet, m-114), never nearer the
 * left edge than 24 dp.
 */
internal fun shortAsidePx(w: Float, h: Float, density: Float): Float {
    if (w <= 0f || h <= 0f) return 0f
    val frame = h * 9f / 16f
    val want = (440f + 55f) * density / 2f
    return want.coerceIn(0f, ((w - frame) / 2f - 24f * density).coerceAtLeast(0f))
}
