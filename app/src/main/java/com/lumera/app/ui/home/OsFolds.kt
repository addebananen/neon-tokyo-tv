package com.lumera.app.ui.home

import android.content.Context
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.data.model.stremio.MetaItem
import com.lumera.app.launcher.SeatColours
import com.lumera.app.ui.theme.GlassFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A title one of the household folded the corner of, for the others. */
internal data class OsFold(
    val id: String, val type: String, val name: String, val poster: String?, val year: String?,
    /** Whose hand it was. */
    val by: Int, val byName: String,
    val at: Long,
    /** The profiles that have opened its page since: for them the corner is smooth again. */
    val opened: Set<Int> = emptySet(),
    /** What one of them said of it once it was seen: the word they stamped on its ticket. */
    val answer: OsFoldAnswer? = null
) {
    /** The folder's own colour; once it is answered, the one's who answered: the corner has turned. */
    val colour: Color get() = (answer?.by ?: by).let { SeatColours[((it % SeatColours.size) + SeatColours.size) % SeatColours.size] }
    /** Whether [profile] sees the corner: the one who folded it, and each of the others until they have looked. */
    fun shownTo(profile: Int?): Boolean = profile != null && (by == profile || profile !in opened)
}

internal data class OsFoldAnswer(val by: Int, val byName: String, val word: String, val at: Long) {
    /** "Sara called it beautiful", "Sara fell asleep". */
    val words: String get() = if (word == "Fell asleep") "$byName fell asleep" else "$byName called it ${word.lowercase()}"
}

/**
 * Neon Tokyo OS: a film for someone else at home, told as one tells it in a magazine left on the table:
 * its corner folded. Hold OK on a poster folds it, in one's own colour; the others find the corner on the
 * poster wherever it stands, in a row of its own on the film home, and whose hand it was on its page. No
 * message; once they have opened it the corner is smooth again for them. The word they stamp on its ticket
 * goes back the same way: the corner turns to their colour, and its page says what they called it, once.
 */
internal object OsFolds {
    private const val PREFS = "os_folds"
    private const val KEY = "all"
    private const val KEPT = 60

    var list by mutableStateOf<List<OsFold>>(emptyList())
        private set
    /** Who looks: the film app's profile. */
    var me by mutableStateOf<Int?>(null)
    @Volatile private var read = false

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun load(context: Context, profile: Int?) {
        if (!read) {
            val all = withContext(Dispatchers.IO) { read(prefs(context).getString(KEY, null)) }
            withContext(Dispatchers.Main.immediate) { if (!read) { list = all; read = true } }
        }
        withContext(Dispatchers.Main.immediate) { me = profile }
    }

    private fun keep(context: Context, all: List<OsFold>) {
        list = all.take(KEPT)
        prefs(context).edit().putString(KEY, words(list)).apply()
    }

    /** The corner [profile] sees on [id]: another's before their own. */
    fun cornerOf(id: String?, profile: Int? = me): OsFold? {
        if (id == null || list.isEmpty()) return null
        return list.filter { it.id == id && it.shownTo(profile) }.maxByOrNull { if (it.by != profile) 1 else 0 }
    }

    fun mine(id: String, profile: Int?): Boolean = list.any { it.id == id && it.by == profile }

    fun fold(context: Context, item: MetaItem, by: Int, byName: String, now: Long = System.currentTimeMillis()) {
        keep(context, listOf(OsFold(item.id, item.type, item.name, item.poster, item.releaseInfo?.take(4), by, byName, now)) + list.filterNot { it.id == item.id && it.by == by })
        Log.i("TitleMenu", "folded: ${item.name}")
    }

    /** The CI's OS pass: two that Sara folded. */
    fun made(context: Context, now: Long = System.currentTimeMillis()) {
        fun one(id: String, type: String, name: String, year: String, days: Int) =
            OsFold(id, type, name, "https://images.metahub.space/poster/medium/$id/img", year, SARA, "Sara", now - days * 86_400_000L)
        // (and one of this profile's own, which she has answered)
        val mine = me?.let { m -> one("tt0816692", "movie", "Interstellar", "2014", 6).copy(by = m, byName = "You", opened = setOf(SARA), answer = OsFoldAnswer(SARA, "Sara", "Beautiful", now - 3_600_000L)) }
        keep(context, listOfNotNull(mine) + listOf(one("tt2543164", "movie", "Arrival", "2016", 1), one("tt14452776", "series", "The Bear", "2022", 3)))
    }
    // (a colour of her own, another than the test's one profile has)
    private const val SARA = 1_000_005

    fun unfold(context: Context, id: String, by: Int?) {
        keep(context, list.filterNot { it.id == id && it.by == by })
        Log.i("TitleMenu", "unfolded $id")
    }

    /** [profile] stamped [word] on a title someone folded for them: it goes back to whoever did. */
    fun answered(context: Context, id: String, profile: Int?, name: String, word: String?, now: Long = System.currentTimeMillis()) {
        if (profile == null) return
        val all = answeredIn(list, id, profile, name, word, now)
        if (all != list) { keep(context, all); Log.i("TitleMenu", "fold answered: ${word ?: "taken back"}") }
    }

    internal fun answeredIn(all: List<OsFold>, id: String, profile: Int, name: String, word: String?, now: Long): List<OsFold> = all.map { f ->
        when {
            f.id != id || f.by == profile -> f
            word != null && profile in f.opened -> f.copy(answer = OsFoldAnswer(profile, name, word, now))
            word == null && f.answer?.by == profile -> f.copy(answer = null)
            else -> f
        }
    }

    fun opened(context: Context, id: String, profile: Int) {
        // (the answer read by the one who folded it: the corner is done)
        if (list.any { it.id == id && it.by == profile && it.answer != null }) return unfold(context, id, profile)
        if (list.none { it.id == id && it.by != profile && profile !in it.opened }) return
        keep(context, list.map { if (it.id == id && it.by != profile) it.copy(opened = it.opened + profile) else it })
    }

    /** What the others folded for [profile] and they have not looked at yet, the newest first. */
    fun forMe(profile: Int?): List<OsFold> = if (profile == null) emptyList() else
        list.filter { it.by != profile && profile !in it.opened }.sortedByDescending { it.at }.distinctBy { it.id }

    /** Their row's head: "Sara folded these for you", or "Folded for you" from more than one. */
    fun head(folds: List<OsFold>): String {
        val one = folds.map { it.byName }.distinct().singleOrNull() ?: return "Folded for you"
        return "$one folded ${if (folds.size == 1) "this" else "these"} for you"
    }

    internal fun words(all: List<OsFold>): String = JSONArray().apply {
        all.forEach { f ->
            put(JSONObject().put("id", f.id).put("t", f.type).put("n", f.name).put("p", f.poster ?: "").put("y", f.year ?: "")
                .put("by", f.by).put("who", f.byName).put("at", f.at).put("o", JSONArray(f.opened.toList()))
                .apply { f.answer?.let { a -> put("a", JSONObject().put("by", a.by).put("who", a.byName).put("w", a.word).put("at", a.at)) } })
        }
    }.toString()

    internal fun read(words: String?): List<OsFold> = runCatching {
        val a = JSONArray(words ?: return emptyList())
        List(a.length()) { a.getJSONObject(it) }.map { o ->
            val seen = o.optJSONArray("o") ?: JSONArray()
            OsFold(
                o.getString("id"), o.getString("t"), o.getString("n"), o.optString("p").ifBlank { null }, o.optString("y").ifBlank { null },
                o.getInt("by"), o.getString("who"), o.getLong("at"), List(seen.length()) { seen.getInt(it) }.toSet(),
                o.optJSONObject("a")?.let { a -> OsFoldAnswer(a.getInt("by"), a.getString("who"), a.getString("w"), a.getLong("at")) }
            )
        }
    }.getOrDefault(emptyList())
}

/** "today", "yesterday", "on Tuesday", "12 Dec": when a corner was folded. */
internal fun osFoldedWhen(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val day = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    return when (val days = java.time.temporal.ChronoUnit.DAYS.between(day, java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate())) {
        in Long.MIN_VALUE..0L -> "today"
        1L -> "yesterday"
        in 2L..6L -> "on " + day.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)
        else -> if (days < 300) day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH)) else day.year.toString()
    }
}

/**
 * The folded corner itself, at the top right of whatever it lies on: the sheet's back in the folder's
 * colour, lit along the crease, its shade on the picture under it, and night where the corner was.
 * [open] 0 is a smooth corner, 1 folded.
 */
@Composable
internal fun OsFoldedCorner(colour: Color, size: Dp, modifier: Modifier = Modifier, /** How dark it is where the corner was: a page lets its own light through. */ night: Float = 1f, open: () -> Float = { 1f }) {
    Spacer(
        modifier.size(size * 1.25f).drawWithCache {
            val full = size.toPx()
            val w = this.size.width
            val flap = Path()
            val gone = Path()
            val shade = Path()
            val back = lerp(colour, Color.White, 0.18f)
            onDrawBehind {
                val s = full * open().coerceIn(0f, 1f)
                if (s < 1f) return@onDrawBehind
                val x = w - s
                gone.reset(); gone.moveTo(x, 0f); gone.lineTo(w, 0f); gone.lineTo(w, s); gone.close()
                // (the flap's own tip rounded, as a sheet folded by hand)
                val r = s * 0.2f
                flap.reset()
                flap.moveTo(x, 0f); flap.lineTo(x, s - r)
                flap.quadraticBezierTo(x, s, x + r, s)
                flap.lineTo(w, s); flap.close()
                // (soft, thinner the further out: one dark edge was a hard L, critic film round 73)
                for (i in 1..6) {
                    val d = s * 0.035f * i
                    shade.reset(); shade.moveTo(x - d, 0f); shade.lineTo(x - d, s - r); shade.quadraticBezierTo(x - d, s + d, x + r, s + d); shade.lineTo(w, s + d); shade.close()
                    drawPath(shade, Color.Black.copy(alpha = 0.075f))
                }
                drawPath(gone, Color(0xFF060C18).copy(alpha = night))
                drawPath(flap, Brush.linearGradient(
                    0f to lerp(back, Color.Black, 0.34f), 0.55f to back, 0.9f to lerp(back, Color.White, 0.35f), 1f to lerp(back, Color.White, 0.6f),
                    start = Offset(x, s), end = Offset(x + s / 2f, s / 2f)
                ))
                drawLine(Color.White.copy(alpha = 0.55f), Offset(x, 0f), Offset(w, s), 1.dp.toPx())
            }
        }
    )
}

/**
 * On the title's page: the page's own corner folded, and whose hand it was ("Sara folded this corner ·
 * yesterday"). Opening the page is the answer: the next time the corner is smooth.
 */
@Composable
internal fun OsPageFold(profile: Int?, id: String?, ready: Boolean, away: Boolean, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var fold by remember(id, profile) { mutableStateOf<OsFold?>(null) }
    LaunchedEffect(id, profile, ready) {
        if (id == null || profile == null || !ready || fold != null) return@LaunchedEffect
        OsFolds.load(context, profile)
        fold = OsFolds.cornerOf(id, profile)
        // (looked at, not passed by)
        if (fold != null) { delay(1_500); OsFolds.opened(context, id, profile) }
    }
    val f = fold ?: return
    val come = remember(f) { Animatable(0f) }
    LaunchedEffect(f) {
        Log.i("TitleMenu", "page corner: ${if (f.by == profile) "one's own" else "another's"}")
        come.animateTo(1f, tween(if (com.lumera.app.os.OsAccess.reduceMotion) 0 else 520, delayMillis = 240, easing = FastOutSlowInEasing))
    }
    val there by androidx.compose.animation.core.animateFloatAsState(if (away) 0f else 1f, tween(200), label = "pageFold")
    Box(modifier.fillMaxSize().graphicsLayer { alpha = there }) {
        Text(
            (f.answer?.takeIf { f.by == profile }?.words ?: ((if (f.by == profile) "You" else f.byName) + " folded this corner")) +
                "  \u00B7  " + remember(f) { osFoldedWhen(f.answer?.takeIf { f.by == profile }?.at ?: f.at, System.currentTimeMillis()) },
            style = TextStyle(
                fontFamily = GlassFamily, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
                shadow = Shadow(Color.Black.copy(alpha = 0.75f), blurRadius = 14f)
            ),
            color = lerp(f.colour, Color.White, 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = 104.dp).widthIn(max = 420.dp)
                .graphicsLayer { val k = ((come.value - 0.5f) * 2f).coerceIn(0f, 1f); alpha = k; translationX = (1f - k) * 14.dp.toPx() }
        )
        OsFoldedCorner(f.colour, 76.dp, Modifier.align(Alignment.TopEnd), night = 0.62f) { come.value }
    }
}
