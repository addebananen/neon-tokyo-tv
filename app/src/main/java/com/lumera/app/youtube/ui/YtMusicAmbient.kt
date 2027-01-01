package com.lumera.app.youtube.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.lumera.app.youtube.LyricsFinder
import com.lumera.app.youtube.YtLyrics
import com.lumera.app.youtube.YtNowPlaying
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Neon Tokyo OS: Now Playing at rest. After a while with no key while a song plays, the buttons
 * and the queue fade and the song has the screen: its cover large at the left on a slow drift of
 * its own colour, its name and who sings it, the line being sung when the words are timed, and a
 * fine line for where it is. The first key brings the screen back and does nothing else.
 */
@Composable
internal fun MusicAmbient(shown: Boolean, now: YtNowPlaying, cover: String?, tone: () -> Color, pos: () -> Long, dur: () -> Long, playing: Boolean = true) {
    // (their picture was asked for by Now Playing itself: [ArtistBehind])
    val artist = (now.video?.channelId ?: now.channelId)?.takeIf { now.music }
    // (its look is one's own choice: [RestLook]; a party's wall is the room's, always the same)
    val os = com.lumera.app.os.NeonOs.active
    val contextHere = androidx.compose.ui.platform.LocalContext.current
    if (os) remember { YtRestLook.init(contextHere) }
    // (nothing chosen by hand: once thirty covers of one's own are known, they are what hangs here)
    if (os) androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!YtRestLook.unchosen) return@LaunchedEffect
        kotlinx.coroutines.delay(2_500)
        YtRestLook.filled(wallCovers(emptyList()).count { "ytimg" !in it })
    }
    val partyNow = if (os) com.lumera.app.youtube.YtParty.info.collectAsState().value else null
    // The night and the words fade in round the sleeve, which travels here from Now Playing's own
    // place and back again when a key wakes the screen ([RestSleeve])
    val night = remember { androidx.compose.animation.core.Animatable(0f) }
    val way = remember { androidx.compose.animation.core.Animatable(0f) }
    var place by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    androidx.compose.runtime.LaunchedEffect(shown) {
        val ease = androidx.compose.animation.core.FastOutSlowInEasing
        // (with Reduce motion the sleeve doesn't travel, the screen fades over)
        if (com.lumera.app.os.OsAccess.still) {
            if (shown) way.snapTo(1f)
            night.animateTo(if (shown) 1f else 0f, tween(if (shown) 1_000 else 340))
            if (!shown) way.snapTo(0f)
        } else if (shown) {
            launch { night.animateTo(1f, tween(1_000)) }
            way.animateTo(1f, tween(900, easing = ease))
        } else {
            launch { night.animateTo(0f, tween(340)) }
            way.animateTo(0f, tween(440, easing = ease))
        }
    }
    val there by remember { derivedStateOf { night.value > 0f || way.value > 0f } }
    // (whether both places are known, not where: they are written on every frame of a song's turn)
    val known by remember { derivedStateOf { place != null && RestSleeve.home != null } }
    val travels = (shown || there) && known && !com.lumera.app.os.OsAccess.still
    androidx.compose.runtime.SideEffect { RestSleeve.away = travels }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { RestSleeve.away = false } }
    if (!shown && !there) { if (place != null) androidx.compose.runtime.SideEffect { place = null } }
    else Box(Modifier.fillMaxSize()) {
        val (turned, breathed) = slowTurn()
        val t by turned
        val breathe by breathed
        val video = now.video
        val words by produceState<YtLyrics?>(null, video?.id) {
            // (the last song's words gone at once, never large over the next one's name)
            value = null
            value = video?.let { runCatching { LyricsFinder.find(it, now.title, now.channel) }.getOrNull() }
        }
        val by0 = if (now.music) now.channel.ifBlank { now.video?.channel.orEmpty() } else ""
        // (the look stands while the next artist's is asked for; only one who has none gives way to the sleeve)
        var asking by remember { androidx.compose.runtime.mutableStateOf(false) }
        val picture by produceState<String?>(com.lumera.app.youtube.ArtistPictures.known(artist, by0), artist, by0) {
            val known = com.lumera.app.youtube.ArtistPictures.known(artist, by0)
            asking = os && known == null
            value = known
            if (asking) try { value = runCatching { com.lumera.app.youtube.ArtistPictures.of(artist, by0) }.getOrNull() } finally { asking = false }
        }
        // (and the next one's fetched while this song plays, so it is there as theirs begins)
        val after = now.upNext.firstOrNull()
        val far = os && partyNow == null && YtRestLook.now == RestLook.Artist
        androidx.compose.runtime.LaunchedEffect(after?.id, far) {
            if (!far || after == null) return@LaunchedEffect
            kotlinx.coroutines.delay(6_000)
            val url = runCatching { com.lumera.app.youtube.ArtistPictures.of(after.channelId, after.channel) }.getOrNull() ?: return@LaunchedEffect
            coil.Coil.imageLoader(contextHere).enqueue(coil.request.ImageRequest.Builder(contextHere).data(url).size(1440, 600).precision(coil.size.Precision.INEXACT).build())
        }
        val hang = YtRestLook.now == RestLook.Wall || YtRestLook.choosing
        val covers by produceState(emptyList<String>(), hang) {
            if (os && hang && value.isEmpty()) {
                value = wallCovers(now.upNext)
                android.util.Log.i("NeonYouTube", "rest look: a wall of ${value.size} covers")
            }
        }
        // (an artist with no picture has their sleeve)
        val look = when {
            !os || partyNow != null -> RestLook.Sleeve
            YtRestLook.now == RestLook.Artist && picture == null && !asking -> RestLook.Sleeve
            else -> YtRestLook.now
        }
        val choosing = os && YtRestLook.choosing
        val light = if (os) lateLight() else null
        // (the names of the looks stand at the foot while one is chosen: what they are about goes up from under them)
        val lift by androidx.compose.animation.core.animateDpAsState(if (choosing && look != RestLook.Artist) 32.dp else 0.dp, tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "restLift")
        val move = tween<androidx.compose.ui.unit.Dp>(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)
        val side by androidx.compose.animation.core.animateDpAsState(when (look) { RestLook.Record -> 256.dp; RestLook.Artist -> 132.dp; else -> 320.dp }, move, label = "restSide")
        val wideSide by androidx.compose.animation.core.animateDpAsState(if (look.square) side else 400.dp, move, label = "restWide")
        val out by androidx.compose.animation.core.animateDpAsState(if (look == RestLook.Record) RECORD_OUT else 0.dp, move, label = "restOut")
        val record = androidx.compose.animation.core.animateFloatAsState(if (look == RestLook.Record) 1f else 0f, tween(360), label = "restRecord")
        val wall = androidx.compose.animation.core.animateFloatAsState(if (look == RestLook.Wall && covers.isNotEmpty()) 1f else 0f, tween(700), label = "restWall")
        val whole = androidx.compose.animation.core.animateFloatAsState(if (look == RestLook.Artist) 1f else 0f, tween(700), label = "restWhole")
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = night.value }
                .background(Yt.Deep)
                .drawBehind {
                    // Two pools of the cover's colour wander slowly round the screen
                    val c = com.lumera.app.os.glowOf(tone(), Yt.GlowDeep)
                    val w = size.width; val h = size.height
                    val a = Offset(w * (0.3f + 0.12f * cos(t)), h * (0.45f + 0.15f * sin(t * 2f)))
                    val b = Offset(w * (0.72f + 0.1f * sin(t)), h * (0.6f + 0.12f * cos(t * 1.5f)))
                    // (a faint wash of it over the whole night first, so no corner stays cold navy
                    // beside the warm pools: looks critic round 20, m-135)
                    // (Neon Tokyo OS: softer all round, the wash and the pools: a small blue label
                    // in the picture turned the whole screen royal blue; looks critic round 22, m-137)
                    val os = com.lumera.app.os.NeonOs.active
                    if (os) drawRect(c.copy(alpha = 0.06f))
                    drawRect(Brush.radialGradient(listOf(c.copy(alpha = if (os) 0.40f else 0.55f), Color.Transparent), center = a, radius = w * 0.55f))
                    drawRect(Brush.radialGradient(listOf(c.copy(alpha = if (os) 0.24f else 0.32f), Color.Transparent), center = b, radius = w * 0.45f))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))))
                }
        ) {
            // (Neon Tokyo OS: the artist's own wide picture far behind the words, dim, on the same slow
            // drift: the cover stood on a wash of one colour, however long the music played)
            if (com.lumera.app.os.NeonOs.active) RestPicture(picture, light, { whole.value }, { 1f - wall.value }) { t }
            // (its lowest sleeves give way to the names of the looks while one is chosen; looks critic round 77)
            val wallFoot = androidx.compose.animation.core.animateFloatAsState(if (choosing) 0f else 1f, tween(160), label = "wallFoot")
            val walled by remember { derivedStateOf { wall.value > 0f } }
            if (walled) RestWall(covers, cover?.let(::coverOf), light, 96.dp, 110.dp, 320.dp, { wall.value }, foot = { wallFoot.value }) { translationX = driftX(t).toPx(); translationY = driftY(t).toPx() - lift.toPx() }
        }
            // (Neon Tokyo OS: the song's own light: as its refrain comes round the sleeve lights the room a
            // little, and lets it sink again; three times in a song at most, and never asked for on a clock)
            if (os && partyNow == null && !com.lumera.app.os.OsAccess.still) {
                val turns = remember(words) { words?.takeIf { it.synced }?.let(::refrains).orEmpty() }
                val lit by remember(turns) { derivedStateOf { shown && playing && !choosing && look != RestLook.Artist && turns.any { pos() in it } } }
                val glow = androidx.compose.animation.core.animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 2_400 else 4_000, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "refrain")
                val glows by remember { derivedStateOf { glow.value > 0.004f } }
                androidx.compose.runtime.LaunchedEffect(lit) { if (lit) android.util.Log.i("NeonYouTube", "rest: the refrain lights the room") }
                if (glows) Box(Modifier.fillMaxSize().graphicsLayer { alpha = night.value * way.value; translationX = driftX(t).toPx(); translationY = driftY(t).toPx() }.drawBehind {
                    val r = place ?: return@drawBehind
                    val g = glow.value
                    val c = com.lumera.app.os.glowOf(tone(), Yt.GlowCore)
                    // (soft from the sleeve's edge outwards: rings that add up to a slope)
                    val reach = (18.dp + 34.dp * g).toPx()
                    for (i in REFRAIN_RINGS downTo 1) {
                        val e = reach * i / REFRAIN_RINGS
                        drawRoundRect(c, Offset(r.left - e, r.top - e), androidx.compose.ui.geometry.Size(r.width + 2 * e, r.height + 2 * e), androidx.compose.ui.geometry.CornerRadius(20.dp.toPx() + e), alpha = 0.055f * g)
                    }
                })
            }
            val wide = cover?.contains("ytimg") == true && !look.square
            val step = songStep(56.dp)
            // (Neon Tokyo OS: the next song foretold over the last seconds of this one, words or not, and
            // its small sleeve grows into the large one as it begins; critic of an evening with music, round 4)
            val told = remember { Foretold() }
            // The sleeve, a square one [square] on a side, a video's own picture [wideBy] across
            // (the next song in the same sleeve leaves it where it is: it turned over onto its own twin at
            // every song of a record; critic of an evening with music, round 5)
            // (asked of the sleeve, not the song: the new song's stands a moment after its name does)
            val sleeveOf = remember { arrayOf(video?.id, cover) } // the song it came in with, and which it is
            if (cover != sleeveOf[1]) { sleeveOf[0] = video?.id; sleeveOf[1] = cover }
            val sleeve: @Composable (androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit = { square, wideBy ->
                androidx.compose.animation.AnimatedContent(
                    SongFace(sleeveOf[0], cover), contentKey = { it.id }, contentAlignment = Alignment.CenterStart,
                    transitionSpec = { told.at?.takeIf { targetState.id != null && targetState.id == told.id && place != null }?.let { songGrows(it, place!!) } ?: songTurn(step) }, label = "restSleeve",
                    modifier = Modifier
                        .onGloballyPositioned { c -> c.boundsInRoot().let { r -> if (r.width > 1f && r != place) place = r } }
                        .graphicsLayer {
                            // (from Now Playing's sleeve to its own place here; where that one isn't
                            // known, in with the rest)
                            val from = RestSleeve.home
                            val to = place
                            if (com.lumera.app.os.OsAccess.still || from == null || to == null || to.width < 1f) { alpha = night.value; translationX = driftX(t).toPx(); translationY = driftY(t).toPx(); return@graphicsLayer }
                            val at = way.value
                            val s = androidx.compose.ui.util.lerp(from.height / to.height, 1f, at)
                            scaleX = s; scaleY = s
                            translationX = (from.center.x - to.center.x) * (1f - at) + driftX(t).toPx() * at
                            translationY = (from.center.y - to.center.y) * (1f - at) + driftY(t).toPx() * at
                        }
                ) { face ->
                val cover = face.cover
                val wide = cover?.contains("ytimg") == true && !look.square
                Box(
                    Modifier
                        .size(width = if (wide) wideBy else square, height = if (wide) wideBy * 9 / 16 else square)
                        .graphicsLayer {
                            scaleX = breathe; scaleY = breathe
                            shadowElevation = 40.dp.toPx()
                            shape = RoundedCornerShape(20.dp)
                            clip = true
                            ambientShadowColor = Color.Black
                            spotShadowColor = Color.Black
                        }
                        .background(Yt.Raised)
                ) {
                    // (a video's still a little larger than its frame, as Now Playing's is, so the marks
                    // old music videos carry in their corners stay outside it: looks critic round 28, m-140)
                    // (the cover Now Playing already holds shown at once while this larger one loads:
                    // the rest screen was caught on an empty plate; looks critic round 43, m-141)
                    val restCtx = androidx.compose.ui.platform.LocalContext.current
                    val restCover = remember(cover) {
                        coil.request.ImageRequest.Builder(restCtx).data(cover)
                            .apply { if (com.lumera.app.os.NeonOs.active) artOf(cover) }
                            .apply { (if (com.lumera.app.os.NeonOs.active) artKey(cover) else cover)?.let { placeholderMemoryCacheKey(coil.memory.MemoryCache.Key(it)) } }
                            .crossfade(240)
                            .build()
                    }
                    val lamp = os && !wide && partyNow == null && (look == RestLook.Sleeve || look == RestLook.Wall)
                    AsyncImage(restCover, null, colorFilter = light, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { if (wide && com.lumera.app.os.NeonOs.active) { scaleX = 1.02f; scaleY = 1.02f } })
                    if (lamp) ListeningLamp(face.id, pos, dur, playing, warm = light != null)
                }
                }
            }
            // (Neon Tokyo OS: the bass is in: the song's roots lie along the foot, on its own two low strings)
            if (os && partyNow == null) com.lumera.app.jam.RootsUnder(shown && !choosing, Modifier.align(Alignment.BottomStart).padding(bottom = 6.dp).graphicsLayer { alpha = night.value; translationX = driftX(t).toPx(); translationY = driftY(t).toPx() * 0.5f })
            // (Neon Tokyo OS: a party's night at rest is the room's jukebox: who picked this one, what
            // comes next and the way in, all to be read from across the room; party critic, 26 Dec)
            val party = partyNow
            if (party != null) PartyWall(party, now, words, { night.value }, pos, dur, sleeve) { translationX = driftX(t).toPx(); translationY = driftY(t).toPx() }
            else Box(Modifier.fillMaxSize().graphicsLayer { translationY = -lift.toPx() }.padding(horizontal = 96.dp).then(if (look == RestLook.Artist) Modifier.padding(bottom = if (choosing) 124.dp else if (os && com.lumera.app.jam.JamRoots.shown) 128.dp else 64.dp) else Modifier), contentAlignment = if (look == RestLook.Artist) Alignment.BottomStart else Alignment.CenterStart) {
            // (the album it is heard from, where one is: its songs on the sleeve's back, its sides on the record)
            val albumNews by com.lumera.app.youtube.YtMusicApi.albumNews.collectAsState()
            val disc by produceState<com.lumera.app.youtube.YtRecord.Of?>(null, video?.id, now.upNext.firstOrNull()?.id, albumNews) {
                val v = video?.takeIf { com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtRecord.playing(now) }
                value = if (v == null) null else com.lumera.app.youtube.YtRecord.find(v)?.takeIf { it.at > 0 && it.songs > 2 }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // (beside a square cover closer, so two rows of a name and two of each line stand within it)
                val gap = if (com.lumera.app.os.NeonOs.active && !wide) 16.dp else 28.dp
                // (over the pool of night the words stand in, which reached in over a white sleeve as a grey smudge at its edge)
                if (os) Box(Modifier.zIndex(1f)) {
                    // (the record comes out from behind the sleeve once that is in its place)
                    val spun by remember { derivedStateOf { record.value > 0f } }
                    val face = remember(disc) { disc?.let { d -> DiscSide.of(d.page.songs.map { it.durationMs }, d.at) } }
                    val sideB = restSideB ?: face?.b?.takeIf { (disc?.songs ?: 0) >= 4 }
                    if (spun) RestRecord(cover, 248.dp, turns = shown && look == RestLook.Record && playing, sideB = sideB, light = light, into = {
                        val at = dur().let { d -> if (d > 0) (pos().toFloat() / d).coerceIn(0f, 1f) else 0f }
                        if (face == null) at else androidx.compose.ui.util.lerp(face.from, face.to, at)
                    }, modifier = Modifier.align(Alignment.CenterStart).graphicsLayer {
                        val at = ((way.value - 0.6f) / 0.4f).coerceIn(0f, 1f) * record.value
                        alpha = (at * 3f).coerceAtMost(1f)
                        translationX = (256.dp - 248.dp + RECORD_OUT).toPx() * androidx.compose.animation.core.FastOutSlowInEasing.transform(at) + driftX(t).toPx()
                        translationY = driftY(t).toPx()
                    })
                    sleeve(side, wideSide)
                } else sleeve(320.dp, 400.dp)
                Spacer(Modifier.width((if (look == RestLook.Artist) 28.dp else if (look == RestLook.Record) 36.dp else 56.dp) + out))
                // (Neon Tokyo OS: beside a square cover, the words as tall as it: what plays on its
                // top line, the song's line on its foot; looks critic round 45)
                val tall = com.lumera.app.os.NeonOs.active && !wide && look != RestLook.Artist
                Column(Modifier.weight(1f)
                    // (a pool of night under the words, so a face in the artist's picture never stands in them)
                    .then(if (com.lumera.app.os.NeonOs.active) Modifier.drawBehind {
                        val c = Offset(size.width * 0.46f, size.height * 0.5f)
                        val r = size.width * 0.74f
                        scale(1f, (size.height * 0.86f / r).coerceIn(0.3f, 1f), pivot = c) {
                            drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = 0.5f), 0.55f to Color.Black.copy(alpha = 0.34f), 1f to Color.Transparent, center = c, radius = r), r, c, alpha = night.value)
                        }
                    } else Modifier)
                    // (the words once the page under them is dark: they came in over the lyrics still full
                    // there; looks critic round 46, m-172)
                    .graphicsLayer { alpha = ((night.value - 0.5f) * 2f).coerceIn(0f, 1f); translationX = driftX(t).toPx(); translationY = driftY(t).toPx() }.then(if (tall) Modifier.height(320.dp) else Modifier)) {
                    val by = now.video?.id?.let { now.addedBy[it] }
                    val sleepWords = restSleepWords()
                    val why = rememberWhy(now.video?.id)
                    Text(
                        (if (by != null) "PICKED BY ${by.uppercase()}" else why?.uppercase() ?: "NOW PLAYING") + (sleepWords?.let { "  \u00B7  \u263E $it" } ?: ""),
                        style = YtType.eyebrow(12.sp, Color.White.copy(alpha = 0.7f)), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    // (Neon Tokyo OS: the song's name large as the rest comes and as a new song begins,
                    // then small, the room given to the words being sung, large enough to sing from:
                    // looks critic round 44 found them at 26 sp under a 40 sp name, m-164)
                    // (none while the look is chosen: it is the picture one looks at then)
                    val timed = words?.takeIf { it.synced && it.lines.isNotEmpty() && !choosing }
                    var settled by remember(video?.id) { androidx.compose.runtime.mutableStateOf(false) }
                    androidx.compose.runtime.LaunchedEffect(video?.id) { kotlinx.coroutines.delay(8_000); settled = true }
                    val sing = com.lumera.app.os.NeonOs.active && timed != null && settled && look != RestLook.Artist
                    // (no words to sing and a record playing: the back of its sleeve, its songs with this
                    // one lit; critic of an evening with music, round 2: half the screen stood empty)
                    val back = disc?.takeIf { settled && tall && words?.synced != true && !choosing }
                    androidx.compose.runtime.LaunchedEffect(sing) { if (sing) android.util.Log.i("NeonYouTube", "rest: the words large") }
                    val name: @Composable (SongFace) -> Unit = { face ->
                        val small = face.small
                        Column(Modifier.fillMaxWidth()) {
                            CutText(
                                playerTitle(face.title), style = YtType.display(if (small) 22.sp else 40.sp), maxLines = if (small) 1 else 2, overflow = TextOverflow.Ellipsis
                            )
                            CutText(
                                face.by, style = Yt.body(if (small) 15.sp else 20.sp, Color.White.copy(alpha = 0.78f), FontWeight.Medium),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (small) 2.dp else 6.dp)
                            )
                        }
                    }
                    // (a new song's name comes just behind its sleeve; the same song's gives way to its words)
                    androidx.compose.animation.AnimatedContent(
                        SongFace(video?.id, null, now.title.ifBlank { video?.title.orEmpty() }, now.channel.ifBlank { video?.channel.orEmpty() }, small = sing || back != null),
                        contentKey = { it.id to it.small }, transitionSpec = {
                            if (initialState.id != targetState.id) songTurn(step, behind = 80, deep = false)
                            else (fadeIn(tween(520, 160)) togetherWith fadeOut(tween(260))) using androidx.compose.animation.SizeTransform(clip = false) { _, _ -> tween(620) }
                        }, label = "restName"
                    ) { face -> name(face) }
                    if (sing && timed != null) {
                        val at by remember(timed) { derivedStateOf { timed.lines.indexOfLast { it.atMs <= pos() + 250 } } }
                        Spacer(Modifier.height(24.dp))
                        // (one height whatever the line's own, so nothing under it moves as the song goes)
                        androidx.compose.animation.AnimatedContent(
                            at, modifier = Modifier.fillMaxWidth().then(if (tall) Modifier.weight(1f) else Modifier.height(222.dp)), contentAlignment = Alignment.TopStart,
                            transitionSpec = {
                                (fadeIn(tween(300, 60)) + androidx.compose.animation.slideInVertically(tween(420)) { it / 7 }) togetherWith
                                    (fadeOut(tween(180)) + androidx.compose.animation.slideOutVertically(tween(300)) { -it / 9 }) using null
                            }, label = "restWords"
                        ) { i -> SungWords(timed, i) }
                    } else
                    // The line being sung, the next one after it, dimmed
                    timed?.let { l ->
                        val at by remember(l) { derivedStateOf { l.lines.indexOfLast { it.atMs <= pos() + 250 } } }
                        val line = l.lines.getOrNull(at)?.text.orEmpty()
                        val next = l.lines.getOrNull(at + 1)?.text.orEmpty()
                        Spacer(Modifier.height(gap))
                        // (Neon Tokyo OS: a long line in two even halves, as in the lyrics pane: looks critic round 12, m-128)
                        // (and a long one smaller, on up to three lines, never cut with "…": function
                        // critic round 12 read a sung line cut off at rest, m-129)
                        val os = com.lumera.app.os.NeonOs.active
                        val start = if (!os || line.length <= 70) 26 else if (line.length <= 110) 22 else 19
                        // (and a step smaller while it would still take three rows, so a line stands in
                        // two even halves: looks critic round 27 found one on three rows, m-140)
                        var size by remember(line) { androidx.compose.runtime.mutableIntStateOf(start) }
                        // (a pause as the lyrics pane shows one, the three dots: looks critic round 17)
                        Text(if (lyricGap(line)) (if (os) "\u2022  \u2022  \u2022" else "\u266A") else line, style = Yt.body(size.sp, Color.White, FontWeight.SemiBold).let { if (os) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else it }, maxLines = if (os) 3 else 2, overflow = TextOverflow.Ellipsis,
                            onTextLayout = { r -> if (os && r.lineCount > 2 && size > 19) size -= 3 })
                        // (Neon Tokyo OS: the next line whole, a long one on two even lines, a step
                        // smaller: cut with "…" it read as a line that never comes; looks critic round 29)
                        if (!lyricGap(next)) CutText(next,
                            style = Yt.body(if (os && next.length > 34) 18.sp else 20.sp, Color.White.copy(alpha = 0.45f), FontWeight.Medium)
                                .let { if (os) it.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading, lineHeight = 24.sp) else it },
                            maxLines = if (os) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                    if (back != null && !sing) {
                        val after = back.page.songs.getOrNull(back.at)?.id
                        androidx.compose.runtime.DisposableEffect(after) { told.onBack = after; onDispose { told.onBack = null } }
                        Spacer(Modifier.height(20.dp))
                        SleeveBack(back, told, Modifier.weight(1f))
                    } else if (tall && !sing) {
                        // (what this TV has lived through with the song, one line once its name has stood a while: never
                        // with a party in the room, nor beside why it came; critic round 78)
                        val lived by androidx.compose.runtime.produceState<String?>(null, video?.id, settled) {
                            value = null
                            if (settled && video != null && why == null && timed == null && !choosing && com.lumera.app.youtube.YtParty.info.value == null && !com.lumera.app.youtube.YtGuest.has())
                                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicDiary.story(com.lumera.app.youtube.YtPlayback.songId() ?: video.id, System.currentTimeMillis()) }?.first
                                    ?.also { android.util.Log.i("NeonYouTube", "rest: $it") }
                        }
                        androidx.compose.animation.AnimatedVisibility(lived != null, enter = fadeIn(tween(600)), exit = fadeOut(tween(200))) {
                            val line = remember { arrayOfNulls<String>(1) }.also { if (lived != null) it[0] = lived }[0].orEmpty()
                            CutText(line, style = Yt.body(15.sp, Color.White.copy(alpha = 0.6f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        // (a song with no words to sing: what comes after it stands over its line)
                        var quiet by remember(video?.id) { androidx.compose.runtime.mutableStateOf(false) }
                        androidx.compose.runtime.LaunchedEffect(video?.id) { kotlinx.coroutines.delay(6_000); quiet = true }
                        val next = now.upNext.firstOrNull()?.takeIf { quiet && timed == null && now.repeat != com.lumera.app.youtube.YtRepeat.One && it.title.isNotBlank() && !told.shows }
                        androidx.compose.animation.AnimatedVisibility(next != null, enter = fadeIn(tween(600)), exit = fadeOut(tween(200))) {
                            val n = remember { arrayOfNulls<com.lumera.app.youtube.YtVideo>(1) }.also { if (next != null) it[0] = next }[0]
                            if (n != null) Column {
                                Text("NEXT", style = YtType.eyebrow(11.sp, Color.White.copy(alpha = 0.6f)), maxLines = 1)
                                CutText(
                                    listOf(playerTitle(n.title), com.lumera.app.youtube.bylineName(n.channel)).filter { it.isNotBlank() }.joinToString("  \u00B7  "),
                                    style = Yt.body(16.sp, Color.White.copy(alpha = 0.8f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(gap))
                    // A fine line for where the song is, read while drawing
                    Box(
                        // (Neon Tokyo OS: out to the page's right line: looks critic round 13, m-129)
                        Modifier.fillMaxWidth(if (com.lumera.app.os.NeonOs.active) 1f else 0.8f).height(3.dp).drawBehind {
                            val d = dur()
                            val f = if (d > 0) (pos().toFloat() / d).coerceIn(0f, 1f) else 0f
                            drawRect(Color.White.copy(alpha = 0.18f))
                            drawRect(Color.White.copy(alpha = 0.85f), size = size.copy(width = size.width * f))
                        }
                    )
                }
            }
            if (com.lumera.app.os.NeonOs.active && !choosing && look != RestLook.Artist) NextForetold(now, told, pos, dur, Modifier.align(Alignment.BottomStart).padding(start = if (look == RestLook.Record) 256.dp + RECORD_OUT + 36.dp else (if (wide) 400.dp else 320.dp) + 56.dp, bottom = if (com.lumera.app.jam.JamRoots.shown) 112.dp else 36.dp)) { alpha = ((night.value - 0.5f) * 2f).coerceIn(0f, 1f); translationX = driftX(t).toPx(); translationY = driftY(t).toPx() }
            }
            // (Neon Tokyo OS: the time, small, on the sleeve's side of the screen's top: at rest it is
            // the room's picture for hours, and what one looks up for at night; critic of an evening
            // with music, 26 Dec)
            if (com.lumera.app.os.NeonOs.active && party == null) {
                RestClock(Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 56.dp).graphicsLayer { alpha = ((night.value - 0.5f) * 2f).coerceIn(0f, 1f); translationX = driftX(t).toPx(); translationY = driftY(t).toPx() })
                // (and with a sleep timer set after ten the whole of it sinks to a night light: it is
                // set by someone about to close their eyes in that room)
                val sleep by com.lumera.app.youtube.YtPlayback.sleep.collectAsState()
                val sinks = shown && sleep != null && com.lumera.app.youtube.YtNight.bedtime()
                val low by androidx.compose.animation.core.animateFloatAsState(if (sinks) 0.55f else 0f, tween(if (sinks) 60_000 else 500), label = "restLow")
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = low * night.value }.background(Color.Black))
            }
            if (os) RestLookBar(Modifier.align(Alignment.BottomCenter))
            // A party going on keeps its code on the screen at rest, so a guest who comes late can
            // still join without waking the TV (looks critic round 5: the code went with the buttons)
            // (in Neon Tokyo OS a card of [PartyWall]'s)
            if (!com.lumera.app.os.NeonOs.active) {
                val party by com.lumera.app.youtube.YtParty.info.collectAsState()
                party?.let { p -> RestPartyCard(p, Modifier.align(Alignment.BottomEnd).padding(end = 64.dp, bottom = 30.dp)) }
            }
    }
}

/** (the CI turns the record over by hand: no run plays half an album) */
internal var restSideB by androidx.compose.runtime.mutableStateOf<Boolean?>(null)

/** How far the record stands out of its sleeve. */
private val RECORD_OUT = 138.dp
private const val REFRAIN_RINGS = 12

/**
 * When a song's refrain is sung (ms from, to): two lines or more after each other that come again
 * further on, each time they come; three at most, the first of them and those after it half a minute apart.
 */
internal fun refrains(words: YtLyrics): List<LongRange> {
    val said = words.lines.map { l -> l.text.lowercase().filter { it.isLetterOrDigit() } }
    // (which pairs of lines come more than once: one line alone is an "oh", not a refrain)
    fun pair(i: Int) = if (i + 1 in said.indices && said[i].length > 3 && said[i + 1].length > 3) said[i] + "\n" + said[i + 1] else null
    val often = said.indices.mapNotNull(::pair).groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val out = ArrayList<LongRange>()
    var i = 0
    while (i < said.size && out.size < 3) {
        if (pair(i) !in often) { i++; continue }
        var end = i
        while (pair(end) in often) end++
        val from = words.lines[i].atMs
        val to = (words.lines.getOrNull(end + 1)?.atMs ?: (words.lines[end].atMs + 5_000L)).coerceAtMost(from + 20_000L)
        if (out.isEmpty() || from - out.last().last > 25_000L) out.add(from..to)
        i = end + 1
    }
    return out
}

/** The song foretold at rest: which, where its small sleeve stands, and whether it shows now. */
private class Foretold {
    var id: String? = null
    var at: androidx.compose.ui.geometry.Rect? = null
    var shows by androidx.compose.runtime.mutableStateOf(false)
    /** The song that stands next on the back of the sleeve, while that is shown: it is lit there instead of told of twice. */
    var onBack by androidx.compose.runtime.mutableStateOf<String?>(null)
    /** ... and it is time to light it. */
    var due by androidx.compose.runtime.mutableStateOf(false)
}

/** How long before a song's end the next one is told of. */
private const val FORETOLD_MS = 15_000L

/** Neon Tokyo OS: the next song's small sleeve and name under the one ending, its last seconds. */
@Composable
private fun NextForetold(now: YtNowPlaying, told: Foretold, pos: () -> Long, dur: () -> Long, modifier: Modifier, drift: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit) {
    val sleep by com.lumera.app.youtube.YtPlayback.sleep.collectAsState()
    val last by remember(now.video?.id) { derivedStateOf { val d = dur(); d > 45_000L && d - pos() < FORETOLD_MS } }
    // (not where it comes back to itself, nor where the music stops here)
    val next = now.upNext.firstOrNull()?.takeIf { it.title.isNotBlank() && !now.loading && now.repeat != com.lumera.app.youtube.YtRepeat.One && sleep?.endOfSong != true && !(sleep?.endOfAlbum == true && com.lumera.app.youtube.YtMusicApi.albumOf(it.id) != sleep?.album) }
    // (nor where a timer stops the music before it)
    val stops = last && sleep?.let { it.minutes > 0 && it.at - System.currentTimeMillis() < dur() - pos() } == true
    val listed = next != null && next.id == told.onBack
    val shows = last && next != null && !listed && !stops
    val due = last && listed && !stops
    androidx.compose.runtime.SideEffect {
        if (told.due != due) { told.due = due; if (due) android.util.Log.i("NeonYouTube", "rest: the next song foretold on the sleeve, ${next?.id}") }
        if (shows != told.shows) { told.shows = shows; if (shows) android.util.Log.i("NeonYouTube", "rest: the next song foretold, ${next?.id}") }
        if (shows) told.id = next?.id
    }
    // (its place let go of a while after: a song picked by hand later comes in as songs do)
    androidx.compose.runtime.LaunchedEffect(shows) { if (!shows) { kotlinx.coroutines.delay(2_500); told.id = null } }
    val n = remember { arrayOfNulls<com.lumera.app.youtube.YtVideo>(1) }.also { if (shows) it[0] = next }[0]
    Box(modifier.onGloballyPositioned { c -> c.positionInRoot().let { at -> val side = c.size.height.toFloat(); told.at = androidx.compose.ui.geometry.Rect(at.x, at.y, at.x + side, at.y + side) } }.height(56.dp).graphicsLayer(drift)) {
        androidx.compose.animation.AnimatedVisibility(shows, enter = fadeIn(tween(700)) + androidx.compose.animation.slideInVertically(tween(700)) { it / 3 }, exit = fadeOut(tween(90))) {
            if (n != null) Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    com.lumera.app.youtube.CoverArt.known(n) ?: n.thumb ?: "https://i.ytimg.com/vi/${n.id}/mqdefault.jpg", null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).graphicsLayer { shape = RoundedCornerShape(8.dp); clip = true }.background(Yt.Raised)
                )
                Column(Modifier.padding(start = 16.dp)) {
                    Text("NEXT", style = YtType.eyebrow(11.sp, Color.White.copy(alpha = 0.6f)), maxLines = 1)
                    CutText(
                        listOf(playerTitle(n.title), com.lumera.app.youtube.bylineName(n.channel)).filter { it.isNotBlank() }.joinToString("  \u00B7  "),
                        style = Yt.body(17.sp, Color.White.copy(alpha = 0.86f), FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

/**
 * Neon Tokyo OS: the back of the sleeve, for the resting screen: the record's name and its songs, the
 * one playing lit and never at the edge while more stand past it, as many as there is room for.
 */
@Composable
private fun SleeveBack(of: com.lumera.app.youtube.YtRecord.Of, told: Foretold, modifier: Modifier) {
    val due by androidx.compose.animation.core.animateFloatAsState(if (told.due) 1f else 0f, tween(900), label = "nextOnBack")
    androidx.compose.runtime.LaunchedEffect(of.id, of.at) { android.util.Log.i("NeonYouTube", "rest: the back of the sleeve, song ${of.at} of ${of.songs}") }
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val row = 30.dp
        val fit = ((maxHeight - 26.dp) / row).toInt().coerceIn(1, 9)
        val songs = of.page.songs
        val from = (of.at - 1 - fit / 2).coerceIn(0, (songs.size - fit).coerceAtLeast(0))
        Column {
            CutText(of.page.title.uppercase(), style = YtType.eyebrow(11.sp, Color.White.copy(alpha = 0.6f)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(26.dp))
            for (i in from until minOf(from + fit, songs.size)) {
                val here = i == of.at - 1
                val ink = Color.White.copy(alpha = if (here) 1f else if (i < of.at - 1) 0.5f else if (i == of.at) 0.7f + 0.3f * due else 0.7f)
                Row(Modifier.fillMaxWidth().height(row), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = Yt.body(14.sp, ink, FontWeight.Medium).copy(fontFeatureSettings = "tnum"), textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, modifier = Modifier.width(24.dp))
                    Spacer(Modifier.width(14.dp))
                    CutText(playerTitle(songs[i].title), style = Yt.body(16.sp, ink, if (here) FontWeight.Bold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (songs[i].durationMs > 0) {
                        Spacer(Modifier.width(12.dp))
                        Text(formatDuration(songs[i].durationMs), style = Yt.body(13.sp, ink.copy(alpha = ink.alpha * 0.8f)).copy(fontFeatureSettings = "tnum"), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The resting screen's slow wander, over the drift's 48 s: nothing on it stands still for hours. */
private fun driftX(t: Float) = if (com.lumera.app.os.NeonOs.active) (12f * cos(t)).dp else 0.dp
private fun driftY(t: Float) = if (com.lumera.app.os.NeonOs.active) (8f * sin(t)).dp else 0.dp

/** Neon Tokyo OS: the time of day as the box shows it, for the resting screen. */
@Composable
private fun RestClock(modifier: Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun now() = clock(context, System.currentTimeMillis())
    val time by produceState(now()) {
        while (true) { kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L + 50L); value = now() }
    }
    // (24 sp: 17 was not read from a bed; critic of an evening with music, round 2)
    Text(time, style = Yt.body(24.sp, Color.White.copy(alpha = 0.62f), FontWeight.Medium).copy(fontFeatureSettings = "tnum"), maxLines = 1, modifier = modifier)
}

/**
 * The rest screen's slow turn (0 to 2 pi in 48 s) and its sleeve's breath (1 to 1.025 and back in
 * 12 s). In the OS on a clock of its own, fifteen steps a second: the words and the sleeve move by
 * less than a pixel between two, and the whole screen was drawn sixty times a second for as long as
 * the music played (the speed critic, round 21).
 */
@Composable
private fun slowTurn(): Pair<androidx.compose.runtime.State<Float>, androidx.compose.runtime.State<Float>> {
    if (com.lumera.app.os.NeonOs.active) {
        val at = remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val began = android.os.SystemClock.uptimeMillis()
            while (true) { com.lumera.app.youtube.delayInFront(66); at.longValue = android.os.SystemClock.uptimeMillis() - began }
        }
        return remember {
            derivedStateOf { at.longValue % 48_000L / 48_000f * 6.2832f } to
                derivedStateOf { 1f + 0.0125f * (1f - cos(at.longValue % 12_000L / 12_000f * 6.2832f)) }
        }
    }
    val drift = rememberInfiniteTransition(label = "ambient")
    return drift.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(48_000, easing = LinearEasing)), label = "drift") to
        drift.animateFloat(1f, 1.025f, infiniteRepeatable(tween(6_000), RepeatMode.Reverse), label = "breathe")
}

/**
 * Neon Tokyo OS: a sleep timer running says so at rest too, beside what plays: function critic round
 * 15 found it only under Now Playing's bar.
 */
@Composable
internal fun restSleepWords(): String? {
    val sleep by com.lumera.app.youtube.YtPlayback.sleep.collectAsState()
    val words by produceState<String?>(null, sleep) {
        val s = sleep ?: run { value = null; return@produceState }
        while (true) {
            value = if (s.endOfSong) "PAUSES AFTER THIS SONG" else if (s.endOfAlbum) "PAUSES AFTER THIS ALBUM" else "PAUSES IN ${((s.at - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L} MIN"
            com.lumera.app.youtube.delayInFront(10_000)
        }
    }
    return words
}

/** Neon Tokyo OS: the line being sung, large, and the two after it, for the resting screen. */
@Composable
private fun SungWords(l: YtLyrics, at: Int) {
    val line = l.lines.getOrNull(at)?.text.orEmpty()
    // (a pause's three dots, and the words before the first line is sung)
    val gapNow = lyricGap(line)
    val after = (at + 1..at + 4).mapNotNull { l.lines.getOrNull(it)?.text }.filter { !lyricGap(it) }.take(2)
    Column(Modifier.fillMaxWidth()) {
        val start = if (line.length <= 44) 34 else if (line.length <= 74) 29 else if (line.length <= 110) 24 else 20
        // (a step smaller while it would take more than two rows, never cut)
        var size by remember(line) { androidx.compose.runtime.mutableIntStateOf(start) }
        Text(
            if (gapNow) "\u2022  \u2022  \u2022" else line,
            style = Yt.body(size.sp, Color.White, FontWeight.Bold).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading, lineHeight = (size * 1.18f).sp),
            maxLines = 3, overflow = TextOverflow.Ellipsis,
            onTextLayout = { r -> if (r.lineCount > 2 && size > 20) size -= 3 }
        )
        after.forEachIndexed { i, t ->
            CutText(
                t, style = Yt.body(20.sp, Color.White.copy(alpha = if (i == 0) 0.5f else 0.28f), FontWeight.SemiBold).copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading, lineHeight = 25.sp),
                maxLines = if (i == 0) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = if (i == 0) 16.dp else 10.dp)
            )
        }
    }
}

/** The artist's picture at little more than half its light, so white walls in it never stand as a slab behind the words. */
private val NIGHT_PRINT = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToScale(0.58f, 0.58f, 0.6f, 1f) })

/**
 * Neon Tokyo OS: [artist]'s wide picture behind the whole of Now Playing, dim, as at rest and on the
 * party's wall: held between the cover and the queue's pane it was a wedge that cut faces in half
 * (looks critic round 69). Asked for a moment into their song, once an artist. [shown]: whether it has room (a video's wide picture fills it).
 */
@Composable
internal fun ArtistBehind(artist: String?, name: String, active: Boolean, shown: Boolean, /** the cover's own light, which the picture takes on */ tone: () -> Color = { Color.Transparent }) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val url by produceState<String?>(com.lumera.app.youtube.ArtistPictures.known(artist, name), artist, name, active) {
        value = com.lumera.app.youtube.ArtistPictures.known(artist, name)
        if (value != null || !active) return@produceState
        kotlinx.coroutines.delay(1_500)
        value = runCatching { com.lumera.app.youtube.ArtistPictures.of(artist, name) }.getOrNull()
    }
    androidx.compose.animation.Crossfade(url.takeIf { shown }, animationSpec = tween(900), label = "artistBehind") { u ->
        if (u == null) return@Crossfade
        var came by remember(u) { androidx.compose.runtime.mutableStateOf(false) }
        val shownBy by androidx.compose.animation.core.animateFloatAsState(if (came) 1f else 0f, tween(1_100), label = "artistBehindIn")
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen; alpha = 0.36f * shownBy }
                    .drawWithContent {
                        drawContent()
                        // (in the cover's own light: a bright studio wall stood there as grey)
                        drawRect(tone().copy(alpha = 0.34f), blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                        // (night under the song's words at the left and under the pane, whose glass begins at 576 dp;
                        // the face stands between them, right of the sleeve)
                        drawRect(
                            Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.26f to Color.Black.copy(alpha = 0.85f), 0.36f to Color.Black, 0.56f to Color.Black, 0.66f to Color.Black.copy(alpha = 0.42f), 1f to Color.Black.copy(alpha = 0.3f)),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                        drawRect(
                            Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.16f to Color.Black, 0.52f to Color.Black, 0.72f to Color.Black.copy(alpha = 0.34f), 1f to Color.Black.copy(alpha = 0.12f)),
                            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn
                        )
                    }
            ) {
                AsyncImage(
                    remember(u) { coil.request.ImageRequest.Builder(context).data(u).size(1440, 600).precision(coil.size.Precision.INEXACT).build() },
                    null, contentScale = ContentScale.Crop, alignment = androidx.compose.ui.BiasAlignment(0f, -0.6f), onSuccess = { if (!came) android.util.Log.i("NeonYouTube", "now playing: the artist's picture behind the cover"); came = true },
                    colorFilter = NIGHT_PRINT,
                    modifier = Modifier.fillMaxSize().graphicsLayer { val s = 1.06f - 0.06f * shownBy; scaleX = s; scaleY = s }
                )
            }
        }
    }
}

/** Neon Tokyo OS: [artist]'s wide picture over the whole resting screen, dim; [t] 0 to 2π is where its slow drift is. */
@Composable
private fun RestPicture(url: String?, light: androidx.compose.ui.graphics.ColorFilter?, /** 1: it is the look itself, bright, dark only at its foot */ whole: () -> Float, /** behind the wall of covers it is not there */ there: () -> Float, t: () -> Float) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.animation.Crossfade(url, animationSpec = tween(1_600), label = "restPicture") { u ->
        if (u != null) {
            var came by remember(u) { androidx.compose.runtime.mutableStateOf(false) }
            val shown by androidx.compose.animation.core.animateFloatAsState(if (came) 1f else 0f, tween(1_800), label = "restPictureIn")
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer { alpha = androidx.compose.ui.util.lerp(0.36f, 0.94f, whole()) * shown * there() }
                    .drawWithContent {
                        drawContent()
                        // (darker under the words at the right and at the screen's foot and top)
                        val w = whole()
                        drawRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.1f), 0.42f to Color.Black.copy(alpha = 0.3f), 1f to Color.Black.copy(alpha = 0.62f)), alpha = 1f - w)
                        drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.3f to Color.Transparent, 0.62f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)))
                        if (w > 0f) drawRect(Brush.verticalGradient(0.4f to Color.Transparent, 0.74f to Color.Black.copy(alpha = 0.5f), 1f to Color.Black.copy(alpha = 0.86f)), alpha = w)
                    }
            ) {
                AsyncImage(
                    remember(u) { coil.request.ImageRequest.Builder(context).data(u).size(1440, 600).precision(coil.size.Precision.INEXACT).build() },
                    null, contentScale = ContentScale.Crop, colorFilter = light, alignment = androidx.compose.ui.BiasAlignment(0f, -0.6f), onSuccess = { came = true },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        val s = 1.1f + 0.04f * sin(t())
                        scaleX = s; scaleY = s
                        translationX = size.width * 0.02f * cos(t())
                    }
                )
            }
        }
    }
}

/** A party's code and QR at rest, for a guest who comes late (the Google TV app's; the OS has [PartyWall]). */
@Composable
private fun RestPartyCard(p: com.lumera.app.youtube.YtParty.Info, modifier: Modifier) {
    // (with the QR a late guest scans, as the party's card has it: looks critic round 7
    // found the code alone, no way in for a phone that never saw the address)
    val qr = remember(p.url) { com.lumera.app.ui.profiles.qrCode(p.url, 240) }
    Row(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color.Black.copy(alpha = 0.36f))
            .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (p.online) Color(0xFF3DFFA8) else Yt.Sun))
                Spacer(Modifier.width(10.dp))
                Text("JOIN THE PARTY", style = YtType.eyebrow(11.sp, Color.White.copy(alpha = 0.7f)))
            }
            Spacer(Modifier.height(4.dp))
            Text(p.pretty, style = YtType.display(24.sp, Color.White), maxLines = 1, softWrap = false)
        }
        if (qr != null) {
            Spacer(Modifier.width(14.dp))
            androidx.compose.foundation.Image(qr.asImageBitmap(), null, Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)))
        }
    }
}

/** How much of the sleeve the lamp's light is wide, and how far it leans. */
private const val LAMP_WIDE = 0.42f
private val LAMP_LEAN = Math.toRadians(12.0)

/**
 * Neon Tokyo OS: one lamp for listening: a soft light lying over the sleeve, at its left edge as the
 * song begins and at its right as it ends, so how far it has come is seen from across the room with
 * no number. It moves once a second and is read as it is drawn. Paused it sinks, over the last
 * seconds it rises a little, and late in the evening it is a warm lamp (looks critic round 77).
 */
@Composable
private fun ListeningLamp(song: String?, pos: () -> Long, dur: () -> Long, playing: Boolean, warm: Boolean) {
    val at = remember(song) { androidx.compose.animation.core.Animatable(0f) }
    val come = remember(song) { androidx.compose.animation.core.Animatable(0f) }
    var last by remember(song) { androidx.compose.runtime.mutableStateOf(false) }
    val now by androidx.compose.runtime.rememberUpdatedState(playing)
    androidx.compose.runtime.LaunchedEffect(song) {
        var known = false
        while (true) {
            val d = dur()
            if (d > 20_000L) {
                val p = pos().coerceIn(0L, d)
                val to = p.toFloat() / d
                last = d - p < 8_000L
                // (a step of a second is too small to see; a seek glides)
                if (!known) { at.snapTo(to); known = true; launch { come.animateTo(1f, tween(600)) } }
                else if (kotlin.math.abs(to - at.value) * d > 4_000f) at.animateTo(to, tween(400, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                else if (now) at.snapTo(to)
            }
            com.lumera.app.youtube.delayInFront(1_000)
        }
    }
    val peak = androidx.compose.animation.core.animateFloatAsState(if (!playing) 0.05f else if (last) 0.16f else 0.11f, tween(400), label = "lamp")
    val ink = if (warm) Color(0xFFFFE2B8) else Color.White
    Box(Modifier.fillMaxSize().drawBehind {
        val half = size.width * LAMP_WIDE / 2f
        val c = Offset(size.width * at.value, size.height / 2f)
        val by = Offset(cos(LAMP_LEAN).toFloat() * half, sin(LAMP_LEAN).toFloat() * half)
        drawRect(Brush.linearGradient(0f to ink.copy(alpha = 0f), 0.5f to ink, 1f to ink.copy(alpha = 0f), start = c - by, end = c + by), alpha = peak.value * come.value)
    })
}
