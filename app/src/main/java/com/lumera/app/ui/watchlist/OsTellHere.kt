package com.lumera.app.ui.watchlist

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.lumera.app.data.Online
import com.lumera.app.data.repository.AddonRepository
import com.lumera.app.data.stream.SourceRanker
import com.lumera.app.domain.ContinueEntry
import com.lumera.app.launcher.BoardWords
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.HomeProfile
import com.lumera.app.launcher.HomeWatchingEntryPoint
import com.lumera.app.launcher.HomeWatchingSource
import com.lumera.app.launcher.LocalHomeLook
import com.lumera.app.launcher.NeonTile
import com.lumera.app.launcher.TodayExtra
import com.lumera.app.livetv.VodLibrary
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsNotices
import com.lumera.app.os.OsOn
import com.lumera.app.ui.components.NeonPalette
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Neon Tokyo OS: a title nobody had yet. Asked for on its page ("Tell me when it's here"), the box
 * asks the sources again by itself a few times a day while Home is in front; the day one has it, it
 * lies on Home for the one who asked, with a notice in the Control Center. OK opens its page.
 */
internal object OsTellHere {
    private const val KEY = "here"
    private const val PREFS = "os_tell_here"
    private const val TAG = "NeonFilm"
    const val EVERY = 6 * 3_600_000L
    /** So many at most: each is a question to every add-on. */
    const val MOST = 20

    /**
     * [play] is what was asked for (the film, or the episode Play would start), [id] its page;
     * [found] the best source's own words once one came ("4K, HDR"), null while it is waited for.
     */
    data class Ask(
        val profileId: Int, val type: String, val play: String, val id: String, val name: String, val year: Int? = null,
        val poster: String? = null, val background: String? = null, val logo: String? = null, val found: List<String>? = null,
        /** Its name has been lit on Home. */
        val lit: Boolean = false,
        /** When the sources were last asked for it. */
        val at: Long = 0L
    )

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Sources { fun addons(): AddonRepository }

    var list by mutableStateOf<List<Ask>>(emptyList())
        private set
    private var loaded = false

    /** The CI's OS pass ("nt_here"): asks at once, whenever it was asked last. */
    var now: Boolean
        get() = atOnce.value
        set(v) { atOnce.value = v }
    private val atOnce = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Until the sources are to be asked again, [ms] on, or at once when the CI says so. */
    suspend fun rest(ms: Long) {
        delay(5_000L)
        kotlinx.coroutines.withTimeoutOrNull(ms.coerceAtLeast(55_000L)) { atOnce.first { it } }
    }

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        list = runCatching { read(prefs(context).getString("list", null)) }.getOrDefault(emptyList())
    }

    fun has(profileId: Int?, play: String): Boolean = list.any { it.profileId == profileId && it.play == play }

    /** Asks for [ask], or takes it back; true when it is now asked for. */
    fun toggle(context: Context, ask: Ask): Boolean {
        load(context)
        val on = !has(ask.profileId, ask.play)
        // (its page has just asked them all)
        list = toggled(list, ask.copy(at = System.currentTimeMillis()))
        save(context)
        android.util.Log.i(TAG, "tell me when it's here: ${if (on) "asked" else "taken back"} ${ask.name} (${ask.play})")
        return on
    }

    fun toggled(list: List<Ask>, ask: Ask): List<Ask> {
        val rest = list.filterNot { it.profileId == ask.profileId && it.play == ask.play }
        return if (rest.size < list.size) rest else (rest + ask).takeLast(MOST)
    }

    /** Its page found it, or it was opened from Home: nothing more to tell. */
    fun done(context: Context, profileId: Int?, play: String) {
        load(context)
        if (!has(profileId, play)) return
        list = list.filterNot { it.profileId == profileId && it.play == play }
        save(context)
        android.util.Log.i(TAG, "tell me when it's here: done $play")
        if (list.none { it.profileId == profileId && it.found != null }) TodayExtra.remove(KEY)
    }

    /** How long until the sources are to be asked again, [last] when they were. */
    fun wait(last: Long, now: Long): Long = if (last > now) 0L else (last + EVERY - now).coerceAtLeast(0L)

    /** Home is in front: asks what is due, and lays [profile]'s on the board. Gives how long to the next time. */
    suspend fun look(context: Context, profile: HomeProfile): Long {
        withContext(Dispatchers.IO) { load(context) }
        if (list.isEmpty()) { TodayExtra.remove(KEY); return EVERY }
        val entry = EntryPointAccessors.fromApplication(context.applicationContext, HomeWatchingEntryPoint::class.java)
        val mine = withContext(Dispatchers.IO) { runCatching { HomeWatchingSource.match(profile.name, entry.dao().getProfiles().first()) ?: entry.dao().getProfiles().first().firstOrNull().takeIf { now } }.getOrNull() }
        show(mine?.id)
        // (each by its own clock, the one longest unasked first, and that set as its answer is in: Home
        // left in the middle had all of them wait six hours, and began with the same ones again, so the
        // last of a long list might never be asked for. Speed critic, round 33)
        val t = System.currentTimeMillis()
        val due = list.filter { it.found == null && (now || wait(it.at, t) == 0L) }.sortedBy { it.at }
        if (due.isEmpty()) return next()
        // (no network is no answer: asked again soon)
        if (!Online.connected(context)) return 10 * 60_000L
        val addons = EntryPointAccessors.fromApplication(context.applicationContext, Sources::class.java).addons()
        // (one at a time: nobody waits for it, and Home has the box to itself)
        for (a in due) {
            val labels = withContext(Dispatchers.IO) {
                val all = runCatching { addons.getStreams(a.type, a.play) }.getOrDefault(emptyList()) +
                    runCatching { VodLibrary.streams(context, a.type, a.play, a.name, a.year, null) }.getOrDefault(emptyList())
                all.filter { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
                    .map { SourceRanker.features(it) }.minByOrNull { it.quality.ordinal }?.let { SourceRanker.labels(it).take(2) }
            }
            android.util.Log.i(TAG, "tell me when it's here: ${a.name} ${if (labels == null) "not yet" else "is here, ${labels.joinToString(" ")}"}")
            if (!has(a.profileId, a.play)) continue
            list = list.map { if (it.profileId == a.profileId && it.play == a.play) it.copy(found = labels, at = System.currentTimeMillis()) else it }
            save(context)
            if (labels == null) continue
            OsNotices.add(context, Glyph.Ticket, "It\u2019s here: ${a.name}", "You asked to hear when it could be played \u00B7 ${if (a.type == "series") "Series" else "Films"}")
        }
        // (only now: Home left in the middle of it asks again when it is back, run 1164)
        now = false
        show(mine?.id)
        return next()
    }

    private fun next(): Long = System.currentTimeMillis().let { t -> list.filter { it.found == null }.minOfOrNull { wait(it.at, t) } ?: EVERY }

    private fun show(profileId: Int?) {
        val here = list.lastOrNull { it.profileId == profileId && it.found != null }
        if (here == null) { TodayExtra.remove(KEY); return }
        TodayExtra.put(TodayExtra.Card(KEY, "It\u2019s here") { m -> HereCard(here, m) }, first = true)
    }

    fun away() = TodayExtra.remove(KEY)

    /** "Pirates of the Caribbean" and "The Curse of the Black Pearl": a name in two parts says both. */
    fun parts(name: String): Pair<String, String?> {
        val at = name.indexOf(": ")
        return if (at < 3 || name.length < 24) name to null else name.take(at) to name.drop(at + 2).trim().ifEmpty { null }
    }

    /** Its name was lit: once, the first time it is seen. (The card on the board is not made again for it.) */
    fun wasLit(context: Context, a: Ask) {
        list = list.map { if (it.profileId == a.profileId && it.play == a.play) it.copy(lit = true) else it }
        save(context)
    }

    /** The CI's OS pass ("nt_here"): the name's light slowed down, its screen is caught every few seconds. */
    @Volatile var slow = false

    /** How lit the name is [ms] after its tube is struck: it catches twice, stands, and goes over into plain letters. */
    internal fun tube(ms: Float): Float {
        val at = floatArrayOf(0f, 70f, 150f, 240f, 310f, 460f, 1_700f, 2_600f)
        val lit = floatArrayOf(0f, 0.9f, 0.15f, 0.7f, 0.3f, 1f, 1f, 0f)
        if (ms <= 0f || ms >= at.last()) return 0f
        val i = at.indexOfLast { it <= ms }
        return lit[i] + (lit[i + 1] - lit[i]) * (ms - at[i]) / (at[i + 1] - at[i])
    }

    fun open(context: Context, a: Ask) {
        android.util.Log.i(TAG, "tell me when it's here: open ${a.name}")
        HomeWatchingSource.open(context, a.profileId, ContinueEntry(a.id, a.type, a.name, a.poster, a.background, a.logo, 0f, false, null, null, System.currentTimeMillis()))
        // (gone when they come back, not under the press)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ done(context, a.profileId, a.play); show(a.profileId) }, 900L)
    }

    // ── Kept ──

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(raw: String?): List<Ask> {
        val arr = JSONArray(raw ?: return emptyList())
        fun JSONObject.word(k: String) = optString(k).takeIf { it.isNotEmpty() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Ask(
                o.optInt("profile"), o.optString("type", "movie"), o.word("play") ?: return@mapNotNull null, o.word("id") ?: return@mapNotNull null, o.optString("name"),
                o.optInt("year").takeIf { it > 0 }, o.word("poster"), o.word("background"), o.word("logo"),
                o.optJSONArray("found")?.let { f -> (0 until f.length()).map { f.optString(it) } }, o.optBoolean("lit"), o.optLong("at")
            )
        }
    }

    private fun save(context: Context) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().put("profile", a.profileId).put("type", a.type).put("play", a.play).put("id", a.id).put("name", a.name).put("year", a.year ?: 0)
                .put("poster", a.poster.orEmpty()).put("background", a.background.orEmpty()).put("logo", a.logo.orEmpty()).put("lit", a.lit).put("at", a.at)
                .apply { a.found?.let { put("found", JSONArray(it)) } })
        }
        prefs(context).edit().putString("list", arr.toString()).apply()
    }
}

/** On Home's glass: its poster, that it is here, and in what. */
@Composable
private fun HereCard(a: OsTellHere.Ask, modifier: Modifier) {
    val context = LocalContext.current
    val (name, rest) = remember(a.name) { OsTellHere.parts(a.name) }
    // The first time Home shows it, its name lights as the film's own does at its start: a tube that
    // catches, stands, and goes over into the card's plain letters
    val glow = remember(a.play) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var whole by remember(a.play) { mutableStateOf(a.lit || OsAccess.reduceMotion) }
    var seen by remember(a.play) { mutableStateOf(false) }
    val screen = LocalView.current
    LaunchedEffect(seen) {
        if (!seen || whole) return@LaunchedEffect
        delay(700)
        android.util.Log.i("NeonFilm", "tell me when it's here: its name lights")
        // (by the screen's own frames, not the system's animation speed: with that off it was lit and gone in one)
        val from = androidx.compose.runtime.withFrameNanos { it }
        val long = if (OsTellHere.slow) 14f else 1f
        while (true) {
            val ms = (androidx.compose.runtime.withFrameNanos { it } - from) / 1_000_000f / long
            glow.floatValue = OsTellHere.tube(ms)
            if (ms >= 2_600f) break
        }
        whole = true
        OsTellHere.wasLit(context, a)
    }
    NeonTile(
        width = STUB_WIDE, height = STUB_HIGH, shape = RoundedCornerShape(LocalHomeLook.current.corner), color = OsOn.light,
        onClick = { OsTellHere.open(context, a) },
        onFocus = {},
        modifier = modifier.onGloballyPositioned { c -> if (!seen && !whole) { val b = c.boundsInWindow(); seen = b.height >= c.size.height * 0.98f && b.bottom <= screen.height } },
        onGlass = {
            Row(Modifier.fillMaxSize().clip(RoundedCornerShape(LocalHomeLook.current.corner))) {
                Box(Modifier.width(64.dp).fillMaxHeight().background(Brush.verticalGradient(listOf(Color(0xFF274B78), Color(0xFF0B1530))))) {
                    if (!a.poster.isNullOrBlank()) AsyncImage(
                        model = a.poster, contentDescription = null, contentScale = ContentScale.Crop,
                        alignment = androidx.compose.ui.BiasAlignment(0f, -0.4f), modifier = Modifier.fillMaxSize()
                    )
                }
                // (the card goes dark for its sign: on the bright glass the light hardly read)
                Spacer(Modifier.weight(1f).fillMaxHeight().graphicsLayer { alpha = (glow.floatValue * 1.1f).coerceAtMost(1f) * 0.78f }.background(Color(0xFF050B1C)))
            }
        }
    ) { _ ->
        Column(Modifier.fillMaxSize().padding(start = 78.dp, end = 16.dp), verticalArrangement = Arrangement.Center) {
            BoardWords("IT\u2019S HERE", 10.5f, bold = true, spaced = true, color = OsOn.lit)
            Spacer(Modifier.height(1.dp))
            Box {
                BoardWords(name, 19f, bold = true)
                // (the tube's light in the air, close round it, and the tube itself)
                if (!whole) for ((ink, blur) in listOf(NeonPalette.Cyan to 64f, NeonPalette.Cyan to 26f, Color(0xFFD9F8FF) to 9f)) BasicText(
                    // (no layer of its own: that cut the glow in a straight box round the name, critic film round 74)
                    name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { alpha = glow.floatValue; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha },
                    style = TextStyle(
                        fontFamily = LocalHomeLook.current.font, fontWeight = FontWeight.SemiBold, fontSize = 19.sp,
                        color = ink, shadow = Shadow(NeonPalette.Cyan, blurRadius = blur)
                    )
                )
            }
            Spacer(Modifier.height(1.dp))
            BoardWords((listOfNotNull(rest, OsTickets.episode(a.play)) + a.found.orEmpty() + listOfNotNull("You asked for it".takeIf { rest == null })).joinToString("  \u00B7  "), 12.5f, alpha = 0.74f)
        }
    }
}
