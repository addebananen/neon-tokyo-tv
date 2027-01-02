package com.lumera.app.ui.player.base

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.tv.material3.Icon
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.overlay.PlaybackSignal
import com.lumera.app.ui.motion.osNeonRim
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.roundToInt

/**
 * The title being played as its details page knew it, for the pause screen. The page sets it
 * when its title loads; the player reads it for the matching title.
 */
object NowPlayingMeta {
    @Volatile var meta: MetaItem? = null
        private set
    /** Every id the title goes by (its addon id, IMDb id, the page's own). */
    @Volatile private var ids: Set<String> = emptySet()

    /** The title's own colour, taken from its poster by the details page; null for the theme's. */
    @Volatile var accent: Int? = null

    /** Who is in it (the title page's cast, best billed first), for the pause screen. */
    @Volatile private var cast: List<com.lumera.app.data.tmdb.TmdbCastInfo> = emptyList()
    @Volatile private var castOf: String? = null

    fun set(item: MetaItem, aliases: Set<String>) {
        if (item.id != meta?.id) cast = emptyList()
        meta = item
        ids = (aliases + item.id).filter { it.isNotBlank() }.toSet()
    }

    fun setCast(metaId: String, members: List<com.lumera.app.data.tmdb.TmdbCastInfo>) {
        castOf = metaId
        cast = members
    }

    /** The title's age rating ("PG-13"), from its page's TMDB facts, for the notice at the start. */
    @Volatile private var age: String? = null
    @Volatile private var ageOf: String? = null

    fun setAge(metaId: String, rating: String?) {
        ageOf = metaId
        age = rating?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun ageFor(playbackId: String): String? {
        val m = forId(playbackId) ?: return null
        return if (ageOf == m.id) age else null
    }

    fun castFor(playbackId: String): List<com.lumera.app.data.tmdb.TmdbCastInfo> {
        val m = forId(playbackId) ?: return emptyList()
        return if (castOf == m.id) cast else emptyList()
    }

    fun forId(playbackId: String): MetaItem? {
        val m = meta ?: return null
        return if (ids.any { playbackId == it || playbackId.startsWith("$it:") }) m else null
    }
}

/** What the pause screen shows about the title. */
data class PauseInfo(
    val logoUrl: String?,
    val title: String,
    /** "S2 · E4  Kintsugi" for an episode. */
    val episodeLine: String?,
    /** "2017 · 2 h 44 min · Sci-Fi, Drama" */
    val factsLine: String?,
    val description: String?,
    val rating: String?,
    /** The best-billed faces (Neon Tokyo OS): name, part, photo */
    val cast: List<PauseCast> = emptyList(),
    /** The age rating, said for a few seconds as the film starts (Neon Tokyo OS) */
    val advisory: String? = null
)

data class PauseCast(val name: String, val part: String?, val photo: String?, val tmdbId: Int? = null)

/** The player's remembered choices: night mode, sound sync, the stats panel, picture fit per title. */
internal object PlayerPrefs {
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("player_extras", Context.MODE_PRIVATE)

    fun nightMode(context: Context): Boolean = prefs(context).getBoolean("night_mode", false)
    fun setNightMode(context: Context, on: Boolean) = prefs(context).edit().putBoolean("night_mode", on).apply()
    /** Clear voices, kept on for the TV once chosen, as Night mode is */
    fun clearVoices(context: Context): Boolean = prefs(context).getBoolean("clear_voices", false)
    fun setClearVoices(context: Context, on: Boolean) = prefs(context).edit().putBoolean("clear_voices", on).apply()

    /** Sound sync belongs to the sound system, not the film: one value for the TV. */
    fun audioDelayMs(context: Context): Long = prefs(context).getLong("audio_delay_ms", 0L)
    fun setAudioDelayMs(context: Context, ms: Long) = prefs(context).edit().putLong("audio_delay_ms", ms).apply()

    fun statsOn(context: Context): Boolean = prefs(context).getBoolean("stats", false)
    fun setStatsOn(context: Context, on: Boolean) = prefs(context).edit().putBoolean("stats", on).apply()

    fun resizeMode(context: Context, titleKey: String?): Int =
        titleKey?.let { prefs(context).getInt("fit.$it", ResizeModes.FIT) } ?: ResizeModes.FIT

    fun setResizeMode(context: Context, titleKey: String?, mode: Int) {
        if (titleKey == null) return
        prefs(context).edit().apply { if (mode == ResizeModes.FIT) remove("fit.$titleKey") else putInt("fit.$titleKey", mode) }.apply()
    }

    /**
     * Skipping a show's intro or recap by hand twice makes it skip by itself after that; a press
     * on "Watch it" while the notice shows turns that off again.
     */
    fun autoSkip(context: Context, seriesKey: String?, kind: String): Boolean =
        seriesKey != null && prefs(context).getInt("skips.$kind.$seriesKey", 0) >= AUTO_SKIP_AFTER

    fun countSkip(context: Context, seriesKey: String?, kind: String) {
        if (seriesKey == null) return
        val key = "skips.$kind.$seriesKey"
        val p = prefs(context)
        p.edit().putInt(key, (p.getInt(key, 0) + 1).coerceAtMost(99)).apply()
    }

    fun stopAutoSkip(context: Context, seriesKey: String?, kind: String) {
        if (seriesKey == null) return
        prefs(context).edit().putInt("skips.$kind.$seriesKey", -2).apply()
    }

    private const val AUTO_SKIP_AFTER = 2
}

/** The clock time [fromNowMs] from now, as the TV writes times (24 hours in Sweden). */
fun clockIn(context: Context, fromNowMs: Long): String =
    if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.osClock(context, System.currentTimeMillis() + fromNowMs.coerceAtLeast(0L))
    else android.text.format.DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + fromNowMs.coerceAtLeast(0L)))

/** "1 h 03 min" or "42 min" */
fun durationWords(ms: Long): String {
    val minutes = ((ms.coerceAtLeast(0L) + 30_000L) / 60_000L).toInt()
    return if (minutes >= 60) "${minutes / 60} h %02d min".format(minutes % 60) else "$minutes min"
}

/**
 * The pause screen: after a few seconds paused, the film steps back behind a dark veil and the
 * title, a line of facts, what it is about and how much is left come up one after another.
 */
/** One face on the pause screen: the photo in a disc (or the initials), the name, the part. */
@Composable
private fun PauseFace(face: PauseCast, lit: Boolean = false, among: Boolean = false) {
    // (gone in among: the one asked about stands out, the rest step back)
    val on = animateFloatAsState(if (lit) 1f else 0f, tween(if (lit) 180 else 140), label = "faceLit")
    val back = animateFloatAsState(if (among && !lit) 1f else 0f, tween(180), label = "faceBack")
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(88.dp).graphicsLayer { alpha = 1f - 0.42f * back.value }) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .graphicsLayer { val s = 1f + 0.12f * on.value; scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f) }
                .osNeonRim(30.dp) { on.value }
                .size(60.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF1E2A3F))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
        ) {
            val initials = face.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
            Text(initials, color = Color.White.copy(alpha = 0.8f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (!face.photo.isNullOrBlank()) AsyncImage(
                model = face.photo,
                contentDescription = face.name,
                contentScale = ContentScale.Crop,
                alignment = com.lumera.app.ui.details.OS_FACE,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            face.name,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        face.part?.takeIf { it.isNotBlank() }?.let {
            Text(
                it.substringBefore(" / "),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
internal fun CinematicPauseOverlay(
    info: PauseInfo,
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    /** OS: the film's frame as a print, over the veil and under the words ([com.lumera.app.ui.player.os.OsPausePrintLayer]), which tells how far it has come. */
    print: (@Composable ((Float) -> Unit) -> Unit)? = null,
    /** Left standing a while: the house lights are up, and it says for how long ([com.lumera.app.ui.player.os.OsHouseLights]). */
    interval: Boolean = false,
    /** OS: which of the faces is asked about, -1 for none, and where the viewer knows each from ([com.lumera.app.ui.player.os.OsWhoIsIt]). */
    who: Int = -1,
    /** And which of their titles has the focus, -1 for the face itself. */
    whoTitle: Int = -1,
    from: (Int) -> List<com.lumera.app.ui.player.os.OsWhoIsIt.From>? = { null }
) {
    val context = LocalContext.current
    val remaining = (durationMs - positionMs).coerceAtLeast(0L)
    val nowClock by produceState(clockIn(context, 0L)) {
        while (true) {
            delay(15_000L)
            value = clockIn(context, 0L)
        }
    }
    // Paused, the time left stands still while the clock moves on, so the end time follows the clock
    val endsAt = remember(remaining / 60_000L, nowClock) { clockIn(context, remaining) }
    // The veil and each line arrive on their own beat
    val steps = remember { List(6) { Animatable(0f) } }
    // (how far the print has come: the words follow it, not a clock of their own, and come once it all
    // but lies in its place: they showed through it on a slow picture, critic film round 71)
    val way = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        steps.forEachIndexed { i, a ->
            launch {
                // (with a print leaving the picture the words wait till it has cleared their places: its
                // white edge went through the cast's names, critic film round 70)
                if (print == null || i == 0) delay(70L * i) else {
                    // (no picture to print: the words come all the same)
                    kotlinx.coroutines.withTimeoutOrNull(1_200L) { androidx.compose.runtime.snapshotFlow { way.floatValue >= 0.97f }.first { it } }
                    delay(45L * (i - 1))
                }
                a.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 210f))
            }
        }
    }
    // (the film's own words make room for the person asked about)
    val filmGone = animateFloatAsState(if (who >= 0) 1f else 0f, tween(if (who >= 0) 240 else 200), label = "filmGone")
    fun Modifier.film() = graphicsLayer { alpha = 1f - filmGone.value }
    fun Modifier.step(i: Int) = graphicsLayer {
        val t = steps[i].value
        alpha = t.coerceIn(0f, 1f)
        translationY = (1f - t) * 26.dp.toPx()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = if (print != null) 1f else steps[0].value.coerceIn(0f, 1f) }
            .drawBehind {
                // (with a print the veil alone fades in: the paper over it is whole from the first)
                val k = if (print != null) steps[0].value.coerceIn(0f, 1f) else 1f
                drawRect(
                    Brush.horizontalGradient(
                        // (with the print over it a lighter one, so the film stays there behind)
                        0f to Color.Black.copy(alpha = if (print == null) 0.88f else 0.7f),
                        0.45f to Color.Black.copy(alpha = if (print == null) 0.62f else 0.48f),
                        1f to Color.Black.copy(alpha = if (print == null) 0.18f else 0.26f)
                    ), alpha = k
                )
                drawRect(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)), alpha = k)
            }
    ) {
        print?.invoke { way.floatValue = it }
        Text(
            text = nowClock,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                // (OS: its end on the player's keyline, where the bar and the time below end,
                // critic film round 21: 9 px further out)
                .padding(top = 36.dp, end = if (com.lumera.app.os.NeonOs.osPlayer) PlayerEdge else 48.dp)
                // (last, over the print come to rest: its white edge flew through the clock, critic
                // film round 69)
                .then(if (print == null) Modifier.step(1) else {
                    val come = remember { Animatable(0f) }
                    LaunchedEffect(Unit) { come.animateTo(1f, androidx.compose.animation.core.tween(220, delayMillis = 760)) }
                    Modifier.graphicsLayer { alpha = come.value }
                })
        )
        // (OS: the person asked about, where the film's own words stood, and the way in to them where the
        // controls have theirs to the scenes)
        if (com.lumera.app.os.NeonOs.osPlayer && info.cast.isNotEmpty()) {
            val asked = info.cast.getOrNull(who)
            // (going out it keeps whom it told of)
            val last = remember { arrayOfNulls<PauseCast>(1) }
            if (asked != null) last[0] = asked
            val told = last[0]
            if (told != null && (asked != null || filmGone.value > 0.01f)) com.lumera.app.ui.player.os.OsWhoBlock(
                told.name, told.part, info.title, from(info.cast.indexOf(told)), whoTitle,
                Modifier.align(Alignment.BottomStart).padding(start = PlayerEdge, bottom = 116.dp).width(430.dp)
                    .graphicsLayer { alpha = filmGone.value; translationY = (1f - filmGone.value) * 14.dp.toPx() }
            )
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).step(5),
                horizontalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                if (asked == null) com.lumera.app.os.OsKeyHint("\u25BC", "Who is it?", small = true)
                else {
                    val theirs = from(who).orEmpty()
                    val title = theirs.getOrNull(whoTitle)
                    if (title != null) com.lumera.app.os.OsKeyHint("OK", if (title.kept) "Take it off the Watchlist" else "Keep for later", small = true)
                    else {
                        if (info.cast.size > 1) com.lumera.app.os.OsKeyHint("\u25C0 \u25B6", "Who", small = true)
                        if (theirs.isNotEmpty()) com.lumera.app.os.OsKeyHint("OK", "Their titles", small = true)
                    }
                    com.lumera.app.os.OsKeyHint("Back", if (title != null) "The faces" else "The film", small = true)
                }
            }
        }
        if (interval) com.lumera.app.ui.player.os.OsIntervalLine(
            // (before the clock, on its line: under it lies the print)
            Modifier.align(Alignment.TopEnd).padding(top = 39.dp, end = PlayerEdge + 78.dp)
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                // (on the player's own keyline, its line as long as the player's: round 2 found the
                // pause screen 13 px in and its line two thirds as long)
                // (OS: its line and time line where the controls have theirs, so nothing jumps as
                // the controls melt into it, critic film round 4)
                // (OS: 59 dp, the controls' 40 plus the room of their "▼ Scenes" line, so the bar
                // and its times stand on the controls' own lines: at 39 dp they sat 27 px lower,
                // critic film round 22)
                .padding(start = if (com.lumera.app.os.NeonOs.osPlayer) PlayerEdge else 64.dp, end = if (com.lumera.app.os.NeonOs.osPlayer) PlayerEdge else 64.dp, bottom = if (com.lumera.app.os.NeonOs.osPlayer) 59.dp else 56.dp)
                .then(if (com.lumera.app.os.NeonOs.osPlayer) Modifier else Modifier.widthIn(max = 560.dp)),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.step(1).film()) {
                if (!info.logoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = info.logoUrl,
                        contentDescription = info.title,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.CenterStart,
                        modifier = Modifier
                            .width(340.dp)
                            .height(110.dp)
                    )
                } else {
                    Text(
                        text = info.title,
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        // (OS: clear of the faces, which rise beside the title at the far end)
                        modifier = if (com.lumera.app.os.NeonOs.osPlayer) Modifier.widthIn(max = 600.dp) else Modifier
                    )
                }
            }
            if (!info.episodeLine.isNullOrBlank()) {
                Text(
                    text = info.episodeLine,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.step(2).film()
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.step(2).film()
            ) {
                // (OS: the age rating the film said as it started, in its box after the year as on
                // Home's hero and the title page: the pause dropped it, critic film round 25)
                val age = info.advisory?.trim()?.takeIf { com.lumera.app.os.NeonOs.active && it.isNotEmpty() }
                val facts = info.factsLine
                if (!facts.isNullOrBlank() && age != null) {
                    val factStyle = MaterialTheme.typography.bodyMedium
                    val factInk = Color.White.copy(alpha = 0.78f)
                    // ("Film  ·  Drama  ·  2024  ·  6 min": the box goes after the year)
                    val parts = facts.split("\u00B7").map { it.trim() }.filter { it.isNotEmpty() }
                    val yearAt = parts.indexOfLast { it.length == 4 && it.all(Char::isDigit) }
                    val cut = if (yearAt >= 0) yearAt + 1 else parts.size
                    val head = parts.take(cut).joinToString("  \u00B7  ")
                    val rest = parts.drop(cut).joinToString("  \u00B7  ")
                    if (head.isNotEmpty()) {
                        Text(head, style = factStyle, color = factInk, maxLines = 1)
                        Text("\u00B7", style = factStyle, color = factInk)
                    }
                    // (the line's own grey at medium weight, critic film round 27)
                    Text(
                        text = age,
                        style = factStyle.copy(fontWeight = FontWeight.Medium),
                        color = factInk,
                        maxLines = 1,
                        modifier = Modifier
                            .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                    if (rest.isNotEmpty()) {
                        Text("\u00B7", style = factStyle, color = factInk)
                        Text(rest, style = factStyle, color = factInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else if (!facts.isNullOrBlank()) {
                    Text(
                        text = facts,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // (OS: a dot before the badge, as every facts line sets IMDb after its last fact,
                // critic film round 12)
                if (!info.rating.isNullOrBlank()) {
                    if (com.lumera.app.os.NeonOs.osPlayer && !info.factsLine.isNullOrBlank()) Text(
                        "·", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.78f)
                    )
                    RatingChip(info.rating)
                }
                QualityChips(accent)
            }
            // (OS: the story, and beside it at the line's far end who is in it: a pause is when
            // "who is that?" comes up, critic film rounds 18-20 asked for the cast on pause)
            val faces = if (com.lumera.app.os.NeonOs.osPlayer) info.cast.take(4) else emptyList()
            if (!info.description.isNullOrBlank() || faces.isNotEmpty()) Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!info.description.isNullOrBlank()) {
                    Text(
                        text = info.description,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 560.dp).step(3).film()
                    )
                }
                if (faces.isNotEmpty()) {
                    Spacer(Modifier.weight(1f))
                    // (the faces take no height of the column's own: their foot on the story's, they
                    // rise beside the title, and the story sits right under the facts; as tall as
                    // the faces the row left 100 px of air above the story, critic film round 22)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.step(3).layout { m, c ->
                            val p = m.measure(c.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                            layout(p.width, 0) { p.place(0, -p.height) }
                        }
                    ) {
                        faces.forEachIndexed { i, f -> PauseFace(f, lit = i == who, among = who >= 0) }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (durationMs > 0L) {
                val played = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .step(4)
                        .fillMaxWidth()
                        .height(4.dp)
                        // (OS: the playhead's dot where the film stands, as on the controls' bar: the
                        // pause screen's bar alone had no mark, critic film round 19)
                        .then(
                            if (com.lumera.app.os.NeonOs.osPlayer) Modifier.drawWithContent {
                                drawContent()
                                drawCircle(Color.White, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(size.width * played, size.height / 2f))
                            } else Modifier
                        )
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.18f))
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(played)
                            .background(Color.White.copy(alpha = 0.92f))
                    )
                }
                // (OS: the controls' whole time row, the time played at its left too, critic film
                // round 18: the pause screen dropped it)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .then(if (com.lumera.app.os.NeonOs.osPlayer) Modifier.fillMaxWidth() else Modifier)
                        .padding(top = if (com.lumera.app.os.NeonOs.osPlayer) 4.dp else 0.dp).step(5)
                ) {
                // (OS: the controls' own size and figures: "3:11" was a quarter narrower here and
                // jumped as they came up, critic film round 69)
                val timeStyle = if (com.lumera.app.os.NeonOs.osPlayer) MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium, fontSize = 14.sp) else MaterialTheme.typography.labelLarge
                if (com.lumera.app.os.NeonOs.osPlayer) {
                    Text(formatTime(positionMs), style = timeStyle, color = Color.White.copy(alpha = 0.86f))
                    Spacer(Modifier.weight(1f))
                }
                // (OS: the controls' own words, tones and gap, "Ends at 02:06  −5:36": as one line of
                // text with spaces between, the end time stood 6 px further left here and jumped as
                // the controls came up, critic film rounds 16, 17 and 70)
                if (com.lumera.app.os.NeonOs.osPlayer) {
                    Text("Ends at $endsAt", style = timeStyle, color = Color.White.copy(alpha = 0.72f))
                    Spacer(Modifier.width(16.dp))
                    Text("\u2212" + formatTime(remaining), style = timeStyle, color = Color.White.copy(alpha = 0.86f))
                } else Text(
                    text = "${durationWords(remaining)} left  \u00B7  Ends at $endsAt",
                    style = timeStyle,
                    color = Color.White.copy(alpha = 0.85f)
                )
                }
            }
        }
    }
}

@Composable
private fun RatingChip(rating: String) {
    // Neon Tokyo OS: IMDb's badge, then the number beside it in the line's own white, as the
    // title page and Home write it (critic film round 10: the number inside the badge here was
    // a third way)
    if (com.lumera.app.os.NeonOs.osPlayer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(id = com.lumera.app.R.drawable.imdb_logo),
                contentDescription = "IMDb",
                modifier = Modifier.height(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(rating, color = Color.White.copy(alpha = 0.86f), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
        }
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xFFF5C518))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text("IMDb $rating", color = Color.Black, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
    }
}

/** 4K, HDR/Dolby Vision and Atmos/5.1, as the decoder really gets them. */
@Composable
internal fun QualityChips(accent: Color) {
    val signal = PlaybackSignal.current ?: return
    val chips = buildList {
        when {
            signal.height >= 1600 || signal.width >= 3200 -> add("4K")
            signal.height >= 1000 -> add("HD")
        }
        signal.hdr?.let { add(it) }
        val codec = signal.audioCodec.orEmpty().lowercase()
        when {
            codec.contains("atmos") || codec.contains("joc") -> add("Atmos")
            signal.audioChannels >= 8 -> add("7.1")
            signal.audioChannels >= 6 -> add("5.1")
        }
    }
    chips.forEach { label ->
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
            color = Color.White.copy(alpha = 0.92f),
            modifier = Modifier
                .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

/**
 * The picture over the progress bar while seeking: it follows the playhead along the bar and
 * swaps in the real frame as soon as it is decoded. [barWidthPx] is the bar's width; the bubble
 * stays inside it at both ends.
 */
@Composable
internal fun SeekPreviewBubble(
    thumbnailer: SeekThumbnailer?,
    positionMs: Long,
    durationMs: Long,
    accent: Color,
    modifier: Modifier = Modifier,
    /** False in Neon Tokyo OS: the seek line's own pill over the playhead already says the time. */
    showTime: Boolean = true
) {
    val context = LocalContext.current
    // Ask for the frame once the playhead rests a moment, so holding the arrow doesn't queue dozens
    LaunchedEffect(thumbnailer, positionMs / SeekThumbnailer.BUCKET_MS) {
        if (thumbnailer == null) return@LaunchedEffect
        delay(70L)
        thumbnailer.request(positionMs)
    }
    val noFrames = remember { kotlinx.coroutines.flow.MutableStateFlow(0) }
    val version by (thumbnailer?.version ?: noFrames).collectAsState()
    val exact: Bitmap? = remember(thumbnailer, version, positionMs / SeekThumbnailer.BUCKET_MS) { thumbnailer?.frameFor(positionMs) }
    // Neon Tokyo OS: the frame never goes empty while the next one is decoded. The last frame shown
    // stays until the new one is there, and before the first one the film itself stands in, soft
    // (its tiny copy, blown up), so the box always holds a picture of this film
    val os = com.lumera.app.os.NeonOs.osPlayer
    var lastFrame by remember(thumbnailer) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(exact) { if (exact != null) lastFrame = exact }
    val frame: Bitmap? = exact ?: if (os) lastFrame else null
    val standIn = if (os && thumbnailer != null) com.lumera.app.ui.player.os.rememberFilmSample(active = frame == null).value else null
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 520f)) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val bubbleWidth = if (thumbnailer != null) 208.dp else 92.dp
        val barPx = constraints.maxWidth.toFloat()
        val bubblePx = with(density) { bubbleWidth.toPx() }
        val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val x = (barPx * fraction - bubblePx / 2f).coerceIn(0f, (barPx - bubblePx).coerceAtLeast(0f))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), 0) }
                .width(bubbleWidth)
                .graphicsLayer {
                    val t = appear.value
                    alpha = t.coerceIn(0f, 1f)
                    scaleX = 0.86f + 0.14f * t
                    scaleY = 0.86f + 0.14f * t
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
        ) {
            if (thumbnailer != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(117.dp)
                        .clip(RoundedCornerShape(12.dp))
                        // (on the OS the empty frame waits in the night's blue, not a grey slab: round 49)
                        .background(if (com.lumera.app.os.NeonOs.osPlayer) Color(0xCC0B1736) else Color(0xFF111114))
                        .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                ) {
                    AnimatedContent(
                        targetState = frame,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(220)) },
                        label = "seekFrame"
                    ) { bitmap ->
                        if (bitmap != null) {
                            val image = remember(bitmap) { bitmap.asImageBitmap() }
                            Image(
                                bitmap = image,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (standIn != null) {
                            Box(Modifier.fillMaxSize()) {
                                Image(
                                    bitmap = standIn.image,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Low,
                                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.85f }
                                )
                                ScanShimmer(accent)
                            }
                        } else {
                            ScanShimmer(accent)
                        }
                    }
                }
                // (on the OS, clear room between the picture and the time pill under it: round 51 measured 5 px)
                Spacer(Modifier.height(if (com.lumera.app.os.NeonOs.osPlayer) 12.dp else 6.dp))
            }
            if (showTime) Text(
                text = formatClock(positionMs),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    shadow = Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 1f), 8f)
                ),
                color = Color.White
            )
        }
    }
}

/** A soft neon line sweeping the empty bubble while the frame is on its way. */
@Composable
private fun ScanShimmer(accent: Color) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            sweep.snapTo(0f)
            sweep.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val x = size.width * (sweep.value * 1.4f - 0.2f)
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.1f), Color.Transparent),
                        startX = x - size.width * 0.25f,
                        endX = x + size.width * 0.25f
                    )
                )
            }
    )
}

private fun formatClock(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000L
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * Next episode as a glass card: its still, its name, and a ring that fills while the
 * countdown runs. OK plays it now; Back cancels (handled by the player).
 */
@Composable
internal fun NextUpCard(
    info: NextEpisodeInfo,
    countdownSeconds: Int,
    totalSeconds: Int,
    running: Boolean,
    accent: Color,
    onPlayNow: () -> Unit,
    focusRequester: FocusRequester,
    /** False while the controls are up (someone is scrubbing to the end): it shows, and waits */
    requestFocusOnShow: Boolean = true,
    /** The series' logo, for an episode with no still of its own (Neon Tokyo OS) */
    fallbackArt: String? = null,
    /** The series' name, in the corner of that stand-in when it has no logo either */
    seriesName: String? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        rise.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 260f))
    }
    if (requestFocusOnShow) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    // The ring moves smoothly between the seconds
    val target = if (totalSeconds > 0) 1f - countdownSeconds.toFloat() / totalSeconds else 1f
    val ring by animateFloatAsState(
        targetValue = target,
        animationSpec = if (running) tween(1000, easing = androidx.compose.animation.core.LinearEasing) else tween(200),
        label = "nextRing"
    )
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow), label = "nextScale")
    val osCard = com.lumera.app.os.NeonOs.osPlayer
    // Neon Tokyo OS: the night-blue glass of the OS's own panels, not the player's grey
    val plate by androidx.compose.animation.animateColorAsState(
        if (osCard) (if (focused) Color(0xF0132743) else Color(0xE00B1525)) else if (focused) PlayerGlass.FillFocused else PlayerGlass.Fill,
        label = "nextPlate"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            // Neon Tokyo OS: inside the title-safe edge like the rest of the player, and smaller
            .padding(if (osCard) PaddingValues(start = 32.dp, top = 32.dp, end = PlayerEdge, bottom = 32.dp) else PaddingValues(32.dp))
            .graphicsLayer {
                val t = rise.value
                alpha = t.coerceIn(0f, 1f)
                translationY = (1f - t) * 40.dp.toPx()
                scaleX = scale
                scaleY = scale
                // Neon Tokyo OS: grows from its right edge, which stays on the controls' edge
                if (osCard) transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 1f)
            }
            // (OS: wide enough for both keys' words, "Back Keep watching" was cut to "Keep")
            .width(if (com.lumera.app.os.NeonOs.osPlayer) 528.dp else 400.dp)
            .then(
                // A soft shadow under the card in focus, so it floats over the film like the OS's panels
                if (osCard) Modifier.shadow(if (focused) 22.dp else 10.dp, RoundedCornerShape(18.dp), ambientColor = Color.Black, spotColor = Color.Black)
                else Modifier
            )
            .clip(RoundedCornerShape(18.dp))
            .background(plate)
            .then(
                // Neon Tokyo OS: the glass's own rim, lit from above and fading down the sides, as
                // the OS's other panels have it (round 21: a flat grey outline here stood apart)
                if (osCard) Modifier.border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (focused) 0.4f else 0.16f),
                            Color.White.copy(alpha = if (focused) 0.12f else 0.04f)
                        )
                    ),
                    RoundedCornerShape(18.dp)
                ) else Modifier.border(1.dp, if (focused) PlayerGlass.HairlineFocused else PlayerGlass.Hairline, RoundedCornerShape(18.dp))
            )
            .clickable(interactionSource = interaction, indication = null) { onPlayNow() }
            .focusRequester(focusRequester)
            .focusable(interactionSource = interaction)
            // Neon Tokyo OS: the ring a little further in from the card's edge
            .padding(if (osCard) PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 20.dp) else PaddingValues(10.dp))
    ) {
        val os = com.lumera.app.os.NeonOs.osPlayer
        // (OS: the picture as tall as the words beside it, so the card's padding is even round
        // it: at 81 dp it stood 10 dp from the left and 23 dp from the top and foot, critic film
        // round 19)
        var wordsTall by remember { mutableStateOf(0.dp) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        Box(
            Modifier
                .width(if (os) 144.dp else 150.dp)
                .height(if (os) maxOf(81.dp, wordsTall) else 84.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (os) Brush.linearGradient(listOf(Color(0xFF0B1A33), accent.copy(alpha = 0.55f).compositeOver(Color(0xFF14315C)))) else androidx.compose.ui.graphics.SolidColor(Color(0xFF1C1C22)))
        ) {
            // Neon Tokyo OS: an episode with no still of its own shows the series' logo on the night lit
            // in the film's colour (its number is already in the line beside it), or a quiet play sign
            if (os && info.thumbnail.isNullOrBlank()) {
                if (!fallbackArt.isNullOrBlank()) {
                    AsyncImage(
                        model = fallbackArt,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)
                    )
                } else {
                    // no logo either: the episode's number in the corner of the night lit in the
                    // film's colour, as an episode's card (the OS's neon mark here read as a
                    // loading splash, critic film round 18; a play sign stood beside the card's
                    // own play button as a second one)
                    // (the series' name, not "S2 E5" again: the line beside says it, and the corner
                    // padding even, critic film round 19)
                    // (set in type as a poster with no art is: a short rule, the name in the display
                    // face, critic film rounds 20-21)
                    Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
                        Box(
                            Modifier
                                .padding(bottom = 6.dp)
                                .width(18.dp)
                                .height(2.dp)
                                .background(androidx.compose.ui.graphics.lerp(accent, Color.White, 0.3f), RoundedCornerShape(1.dp))
                        )
                        Text(
                            seriesName?.takeIf { it.isNotBlank() } ?: "S${info.seasonNumber} E${info.episodeNumber}",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = com.lumera.app.ui.theme.GlassFamily,
                                fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 19.sp
                            ),
                            color = Color.White.copy(alpha = 0.95f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        // (the rule and the series' name alone: "S2 E5" under it said again what the
                        // UP NEXT line beside says, critic film round 21)
                    }
                }
            }
            if (!info.thumbnail.isNullOrBlank()) {
                AsyncImage(
                    model = info.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .then(if (os) Modifier.onSizeChanged { with(density) { wordsTall = it.height.toDp() } } else Modifier),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (os) Text(
                // Neon Tokyo OS: one eyebrow line, as on the details page
                text = "UP NEXT  ·  S${info.seasonNumber} E${info.episodeNumber}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp),
                // (the OS's one cyan, as every eyebrow of the player and the guide)
                color = com.lumera.app.os.OsOn.lit.copy(alpha = 0.92f)
            ) else {
                Text(
                    text = "Up next",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.6f)
                )
                Text(
                    text = "S${info.seasonNumber} · E${info.episodeNumber}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.7f)
                )
            }
            Text(
                text = info.title,
                style = if (os) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 17.sp) else MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = if (os) 1 else 2,
                overflow = TextOverflow.Ellipsis
            )
            // Neon Tokyo OS: one line of what happens in it, where the card stood empty between the
            // title and the ring (critic film round 6)
            val story = info.overview?.trim()?.takeIf { os && it.isNotEmpty() }
            // (two lines, round 8: one was cut after a few words, "Mika follows a paper lantern…")
            if (story != null) Text(
                text = story,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = Color.White.copy(alpha = 0.6f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (os) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                // Neon Tokyo OS: the countdown, then Back as a key the remote has, as in the OS's own hints
                // (only once stopped: while it runs the ring beside the card counts, and "In 7 s"
                // counted a second time, critic film round 7)
                if (!running) {
                    Text(
                        // ("Paused" read as the film's state, round 6)
                        text = "Countdown stopped",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                    Spacer(Modifier.width(10.dp))
                }
                // (OK plays it now: said too, as the reminder and the film end say both keys,
                // critic film round 4)
                // (round 7: the OS's one keycap)
                // (the countdown runs as a fill behind "OK Play now", left to right, with the
                // seconds at its end: the ring stood at the card's far right, away from the key
                // it counted down for, critic film round 35)
                if (running) {
                    // (the white pill with dark words that Skip intro, Start over and Keep watching
                    // are in focus: a grey one round a dark keycap read as switched off, critic
                    // film round 65)
                    val fill = (if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsOn.ink else Color(0xFF0AB4CF))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .drawBehind {
                                drawRect(Color(0xFFF5F5F7))
                                // (the time left as Skip intro and Start over show theirs, a round
                                // cyan line along the pill's foot clear of its ends: a fill behind
                                // the keycap was a third way of counting, critic film round 36)
                                val inset = 14.dp.toPx()
                                val y = size.height - 4.dp.toPx()
                                val run = (size.width - 2 * inset).coerceAtLeast(0f)
                                drawLine(fill.copy(alpha = 0.22f), Offset(inset, y), Offset(inset + run, y), strokeWidth = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                                drawLine(fill, Offset(inset, y), Offset(inset + run * (1f - ring).coerceIn(0f, 1f), y), strokeWidth = 3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                            }
                            .height(36.dp)
                            .padding(start = 12.dp, end = 16.dp, bottom = 4.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color(0xFF111114), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (countdownSeconds > 0) "Play now  \u00b7  $countdownSeconds s" else "Play now",
                            color = Color(0xFF111114),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                }
                // ("Watch the credits", as the film end says it: "Keep watching" meant going on to
                // the next episode on the Still watching? card, critic film round 10)
                // (on the OK group's own line: the room its countdown line takes under it lifted
                // "OK Play now" 3 px above "Back Watch the credits", critic film round 64)
                Box(Modifier.padding(bottom = if (running) 4.dp else 0.dp)) {
                    com.lumera.app.os.OsKeyHint(if (running) "Back" else "OK", if (running) "Watch the credits" else "Play", wordColor = Color.White.copy(alpha = 0.66f))
                }
            } else Text(
                text = if (running) "Plays in $countdownSeconds s  ·  Back to stay" else "Paused  ·  OK to play",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f)
            )
        }
        val counting = osCard && running && countdownSeconds > 0
        // (OS: no ring, the fill behind "OK Play now" counts; the whole card is the button)
        if (!osCard) Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (osCard) 44.dp else 38.dp)
                .drawWithCache {
                    val stroke = 3.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    onDrawBehind {
                        // Neon Tokyo OS: the card in focus lights its button as every OS focus, a white disc
                        // (inside the ring, with a gap, so the time left still reads round it: on
                        // a disc out to the ring the white arc was lost, round 0)
                        // (while it counts, a timer, not a button: navy glass under white seconds, so
                        // the white disc of focus isn't read in it, critic film round 12)
                        if (osCard && focused) drawCircle(
                            if (counting) Color(0xFF142640) else Color.White,
                            radius = size.minDimension / 2f - stroke * 2.1f
                        )
                        drawArc(Color.White.copy(alpha = if (osCard) 0.22f else 0.18f), 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                        drawArc(
                            if (osCard) com.lumera.app.os.OsOn.lit else Color.White,
                            -90f, 360f * ring, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round)
                        )
                    }
                }
        ) {
            // (OS: while it counts, the seconds left in the ring, not a second Play mark beside
            // "OK Play now", critic film round 10; stopped, the Play mark)
            if (counting) Text(
                "$countdownSeconds",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            ) else Icon(Icons.Default.PlayArrow, contentDescription = null, tint = if (osCard && focused) Color(0xFF0A1530) else Color.White, modifier = Modifier.size(if (osCard) 18.dp else 20.dp))
        }
    }
}

/** A short notice in the top corner: "Picked up where you left off", "Skipped the intro". */
@Composable
internal fun PlayerNoticePill(text: String, accent: Color, modifier: Modifier = Modifier) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(text) {
        appear.snapTo(0f)
        appear.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 380f))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .graphicsLayer {
                val t = appear.value
                alpha = t.coerceIn(0f, 1f)
                translationX = (1f - t) * 30.dp.toPx()
            }
            .clip(RoundedCornerShape(22.dp))
            .background(PlayerGlass.Fill)
            .border(1.dp, PlayerGlass.Hairline, RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(accent)
        )
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = Color.White)
    }
}

/**
 * Technical info: what the TV is really decoding and how the stream keeps up, refreshed once
 * a second. Handy to see why a source stutters.
 */
/**
 * Neon Tokyo OS: what is playing in one line, for Picture & sound's "Technical info" row:
 * "1080p · SDR · H.264 · AAC stereo", "2160p · HDR10 · HEVC · TrueHD 7.1 to the soundbar"
 * (critic film round 23: Infuse says it where the picture is set; the row said only Off).
 */
internal fun osNowPlayingLine(s: com.lumera.app.overlay.PlayingSignal?): String? {
    if (s == null || s.height <= 0) return null
    val lines = when {
        s.height >= 2000 || s.width >= 3800 -> "2160p"
        s.height >= 1400 -> "1440p"
        s.height >= 1000 || s.width >= 1900 -> "1080p"
        s.height >= 700 || s.width >= 1260 -> "720p"
        else -> "${s.height}p"
    }
    val sound = s.audioCodec?.takeIf { it.isNotBlank() }?.let { codec ->
        val ch = when (s.audioChannels) { 0 -> ""; 1 -> " mono"; 2 -> " stereo"; 6 -> " 5.1"; 8 -> " 7.1"; else -> " ${s.audioChannels} ch" }
        codec + ch + if (s.audioPassthrough == true) " to the soundbar" else ""
    }
    return listOfNotNull(lines, s.hdr ?: "SDR", s.videoCodec?.takeIf { it.isNotBlank() }, sound).joinToString(" \u00B7 ")
}

@Composable
internal fun PlayerStatsPanel(controller: PlayerPlaybackController, accent: Color, modifier: Modifier = Modifier) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            tick++
        }
    }
    val lines = remember(tick) {
        val s = PlaybackSignal.current
        val stats = controller.playbackStats()
        buildList {
            if (s != null && s.width > 0) {
                val fps = if (s.frameRate > 0f) " · %.3f fps".format(s.frameRate) else ""
                add("Picture" to "${s.width}×${s.height}$fps")
                add("Video" to listOfNotNull(s.videoCodec, s.bitDepth?.let { "$it-bit" }, s.hdr ?: "SDR").joinToString(" · "))
                s.videoDecoder?.let { add("Decoder" to it) }
                if (s.videoBitrate > 0) add("Bitrate" to "%.1f Mb/s".format(s.videoBitrate / 1_000_000f))
            }
            if (s != null && !s.audioCodec.isNullOrBlank()) {
                val ch = when (s.audioChannels) { 0 -> ""; 2 -> " · stereo"; 6 -> " · 5.1"; 8 -> " · 7.1"; else -> " · ${s.audioChannels} ch" }
                val out = when (s.audioPassthrough) { true -> " → to the soundbar"; false -> " → decoded on the TV"; null -> "" }
                add("Sound" to "${s.audioCodec}$ch$out")
            }
            if (stats != null) {
                if (stats.bandwidthBps > 0) add("Network" to "%.1f Mb/s".format(stats.bandwidthBps / 1_000_000f))
                add("Buffer" to "%.0f s ahead".format(stats.bufferAheadMs / 1000f))
                stats.host?.let { add("Server" to it) }
            }
            if (s != null) add("Dropped" to "${s.droppedFrames} frames" + if (s.tunneled) " · tunneled" else "")
        }
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(PlayerGlass.Fill)
            .border(1.dp, PlayerGlass.Hairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .widthIn(min = 260.dp, max = 420.dp)
    ) {
        Text(
            "Technical info",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.6f)
        )
        lines.forEach { (k, v) ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(k, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.55f), modifier = Modifier.width(72.dp))
                Text(v, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Sleep after this: the picture fades to black with a quiet good night, then the TV sleeps. */
@Composable
internal fun GoodNightOverlay(accent: Color) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(2600, easing = FastOutSlowInEasing)) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(Color.Black)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Good night", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White.copy(alpha = 0.85f))
            Text("おやすみ", style = MaterialTheme.typography.titleMedium, color = accent.copy(alpha = 0.8f))
        }
    }
}

/**
 * The opening of a film: until the first picture is ready the screen holds the title's logo
 * (or name) in a soft glow of its colour, breathing slowly, instead of a bare spinner on black.
 * When the picture arrives the curtain lifts: the logo grows a touch and fades as the film
 * fades up underneath. Shown once per source, not on later buffering.
 */
@Composable
internal fun StartCurtain(
    logoUrl: String?,
    title: String,
    accent: Color,
    lifted: Boolean,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    skip: Boolean = false,
    mood: String? = null
) {
    // (with Reduce motion on, the OS opens films on the quiet curtain below: the film start flickers)
    if (com.lumera.app.os.NeonOs.osPlayer) com.lumera.app.os.OsAccess.load(androidx.compose.ui.platform.LocalContext.current.applicationContext)
    // (the box alone: on the TCL the start's glowing street is drawn on the CPU at a few frames a
    // second, and its clock waits for every frame, so the film sat behind a dark start for up to
    // 25 s; the TV opens films on the quiet curtain below, which lifts on the first picture)
    if (com.lumera.app.os.NeonOs.box && !com.lumera.app.os.OsAccess.still) {
        // Neon Tokyo OS: the neon film start (a Tokyo street lit by a tube that tears open on the film)
        com.lumera.app.ui.player.os.NeonFilmStart(title = title, lifted = lifted, onDone = onDone, modifier = modifier, skip = skip, mood = mood, film = true)
        return
    }
    val lift by animateFloatAsState(
        targetValue = if (lifted) 1f else 0f,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "curtain_lift"
    )
    // (lifted on the film, the start has ended: the player's controls, resume note and the rest
    // wait for this, as they wait for the neon start's end)
    val doneNow by androidx.compose.runtime.rememberUpdatedState(onDone)
    LaunchedEffect(lifted) {
        if (!lifted) return@LaunchedEffect
        kotlinx.coroutines.delay(750L)
        android.util.Log.i("NeonStart", "done quiet curtain")
        doneNow()
    }
    if (lift >= 0.999f) return
    val breathe = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            breathe.animateTo(1f, tween(1_400, easing = FastOutSlowInEasing))
            breathe.animateTo(0f, tween(1_400, easing = FastOutSlowInEasing))
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = 1f - lift }
            .background(Color.Black)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.16f + 0.06f * breathe.value), Color.Transparent),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = size.minDimension * 0.62f
                    )
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                val s = 1f + 0.08f * lift + 0.012f * breathe.value
                scaleX = s
                scaleY = s
            }
        ) {
            if (!logoUrl.isNullOrBlank()) {
                AsyncImage(
                    model = logoUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.widthIn(max = 460.dp).height(120.dp)
                )
            } else {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(28.dp))
            // A thin line of light running back and forth: something is happening
            Box(
                modifier = Modifier
                    .width(160.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .drawBehind {
                        val w = size.width * 0.35f
                        val x = (size.width - w) * breathe.value
                        drawRect(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.7f), Color.Transparent),
                                startX = x, endX = x + w
                            ),
                            topLeft = Offset(x, 0f),
                            size = Size(w, size.height)
                        )
                    }
            )
        }
    }
}

/**
 * The player's one glass: a dark, slightly see-through plate with a hairline edge. Every card,
 * pill and panel over the film uses it, so the player reads as one calm surface; the film's
 * colour is kept for small accents only.
 */
internal object PlayerGlass {
    val Fill = Color(0xCC16161C)
    val FillFocused = Color(0xF02A2A33)
    val Hairline = Color(0x24FFFFFF)
    val HairlineFocused = Color(0x59FFFFFF)
}

/**
 * The pill buttons that appear over the film (Skip intro, Play next episode): glass at rest,
 * white with dark text in focus, lifting on a soft spring, the way Apple TV does it.
 */
@Composable
internal fun PlayerPillButton(
    label: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    requestFocusOnShow: Boolean = true,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.SkipNext,
    outerPadding: androidx.compose.ui.unit.Dp = 32.dp,
    /** Where the pill grows from in focus: the right edge keeps it on the controls' edge */
    growFrom: androidx.compose.ui.graphics.TransformOrigin = androidx.compose.ui.graphics.TransformOrigin.Center,
    /**
     * How much of what the pill skips has played, 0..1, read at draw time: a light fills the pill
     * from the left as the intro runs, so you can see how much is left to skip (Neon Tokyo OS)
     */
    progress: (() -> Float)? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "pillScale"
    )
    // With a part running (OS), the pill in focus is glass that fills white from the left as the
    // part plays, its words dark over the white and white over the glass (critic round 2: a fill
    // of 12 % dark on the white pill could not be seen)
    // (round 5: the words split dark/white at the fill's edge lost half a glyph, and the pill was
    // dark beside Start over's white: in focus it is the white pill of every other button, the
    // part's run a firm line along its foot)
    val fill by androidx.compose.animation.animateColorAsState(
        if (focused) Color(0xFFF5F5F7) else PlayerGlass.Fill, label = "pillFill"
    )
    val ink by androidx.compose.animation.animateColorAsState(
        if (focused) Color(0xFF111114) else Color.White, label = "pillInk"
    )
    val rise = remember { Animatable(0f) }
    LaunchedEffect(Unit) { rise.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 300f)) }
    if (requestFocusOnShow) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val shape = RoundedCornerShape(50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .padding(outerPadding)
            .graphicsLayer {
                val t = rise.value
                alpha = t.coerceIn(0f, 1f)
                translationY = (1f - t) * 24.dp.toPx()
                scaleX = scale
                scaleY = scale
                transformOrigin = growFrom
            }
            .height(44.dp)
            .clip(shape)
            .background(fill)
            .then(
                if (progress == null) Modifier
                else Modifier.drawBehind {
                    val p = progress().coerceIn(0f, 1f)
                    if (p > 0f) {
                        if (focused) {
                            // (the OS cyan, deepened to read on the white pill: a mid-blue stood apart
                            // from every other progress mark, critic film round 17)
                            // (a line clear of the pill's round ends, its own ends round, round 6:
                            // from the very corner it read as a blob)
                            val inset = 18.dp.toPx()
                            val y = size.height - 6.dp.toPx()
                            val run = (size.width - 2 * inset).coerceAtLeast(0f)
                            drawLine(
                                (if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsOn.ink else Color(0xFF0AB4CF)).copy(alpha = 0.22f),
                                androidx.compose.ui.geometry.Offset(inset, y),
                                androidx.compose.ui.geometry.Offset(inset + run, y),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                            drawLine(
                                (if (com.lumera.app.os.NeonOs.active) com.lumera.app.os.OsOn.ink else Color(0xFF0AB4CF)),
                                androidx.compose.ui.geometry.Offset(inset, y),
                                androidx.compose.ui.geometry.Offset(inset + run * p, y),
                                strokeWidth = 3.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round
                            )
                        } else drawRect(
                            Color.White.copy(alpha = 0.13f),
                            size = androidx.compose.ui.geometry.Size(size.width * p, size.height)
                        )
                    }
                }
            )
            .border(1.dp, if (focused) Color.Transparent else PlayerGlass.Hairline, shape)
            .clickable(interactionSource = interaction, indication = null) { onClick() }
            .focusRequester(focusRequester)
            .focusable(interactionSource = interaction)
            .padding(start = 16.dp, end = 20.dp)
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        Text(label, color = ink, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}
