package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsSounds
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

/** What the season's page says of each game, and what OK does there. */
internal object SeasonRules {
    /** Close enough to the puck's drop that it is watched rather than waited for. */
    const val SOON_MS = 3 * 3_600_000L
    /** How long before it the box says so. */
    const val AHEAD_MS = 10 * 60_000L

    enum class Act { Watch, Remind, Highlights, None }

    /** The games in the order they are played: those with a result, one on now, those to come (none whose hour went by with no word of it). */
    fun line(games: List<HockeyGame>, now: Long): List<HockeyGame> = games.filter { it.played || it.live(now) || it.start > now }.sortedBy { it.start }

    fun act(g: HockeyGame, now: Long): Act = when {
        g.played -> if (g.homeScore != null) Act.Highlights else Act.None
        g.live(now) || g.start - now < SOON_MS -> Act.Watch
        else -> Act.Remind
    }

    /** How long there is to wait, or how it ended, in a few words. */
    fun words(g: HockeyGame, team: String, now: Long): String {
        if (g.live(now)) return "On now"
        if (g.played) {
            val how = if (g.shootout) " on penalties" else if (g.overtime) " in overtime" else ""
            return when (g.won(team)) { true -> "Won$how"; false -> "Lost$how"; null -> "Played" }
        }
        val min = ((g.start - now + 59_999) / 60_000).toInt()
        return when {
            min < 48 * 60 -> "In ${SkyWalk.span(if (min < 600) min else min / 60 * 60)}"
            else -> "In ${(min + 720) / 1440} days"
        }
    }

    /** "Won the last 3", "4 of the last 5 won": how it goes for them. */
    fun form(games: List<HockeyGame>, team: String): String? {
        val last = games.filter { it.won(team) != null }.sortedByDescending { it.start }
        if (last.size < 3) return null
        val first = last.first().won(team)
        val row = last.takeWhile { it.won(team) == first }.size
        return if (row >= 3) (if (first == true) "Won the last $row" else "Lost the last $row") else "${last.take(5).count { it.won(team) == true }} of the last ${minOf(5, last.size)} won"
    }

    fun keyOf(profileId: String, game: String) = HomeCalls.keyOf(profileId, HomeCalls.HOCKEY + game)
}

/**
 * The season as a line of games to walk along: what has been to the left, what comes to the right. The
 * one under the hand stands large over it, between the two teams' own lights.
 */
@Composable
internal fun SeasonPage(games: List<HockeyGame>, team: String, profileId: String, onClose: () -> Unit, /** Live TV, on the channel that shows it. */ watch: (Context, HockeyGame) -> Unit) {
    val context = LocalContext.current
    val minute = rememberMinute()
    val line = remember(games, minute) { SeasonRules.line(games, minute) }
    // (kept by its name: a result that comes in meanwhile moves nobody)
    var on by remember { mutableStateOf(HomeHockey.pick(line, team, minute)?.game?.id) }
    val at = line.indexOfFirst { it.id == on }.takeIf { it >= 0 } ?: line.lastIndex
    val game = line.getOrNull(at)
    val liveTv = remember { com.lumera.app.livetv.LiveTv.source(context) != null }
    val tv4 = remember { HomeApps.isInstalled(context, HomeCatalog.Tv4Play) }
    val told by HomeCalls.version.collectAsState()
    val set = remember(told, game?.id) { game != null && HomeCalls.of(context, SeasonRules.keyOf(profileId, game.id)) != null }
    // (every game the box was asked to tell of: a small bell stands at its stop)
    val bells = remember(told, line) { HomeCalls.all(context).mapTo(HashSet()) { it.key }.let { keys -> line.filter { SeasonRules.keyOf(profileId, it.id) in keys }.mapTo(HashSet()) { it.id } } }
    val act = if (game == null) SeasonRules.Act.None else SeasonRules.act(game, minute)
    val canTell = game != null && !game.played && game.start - minute > SeasonRules.AHEAD_MS
    val tellFirst = act == SeasonRules.Act.Watch && !liveTv && !tv4 && canTell
    fun remind() {
        val g = game ?: return
        val key = SeasonRules.keyOf(profileId, g.id)
        if (set) HomeCalls.drop(context, key)
        else HomeCalls.set(context, HomeCalls.Call(key, g.start - SeasonRules.AHEAD_MS, "${g.home.short} vs ${g.away.short}", listOfNotNull("Starts ${boardClock(g.start)}", g.venue).joinToString(" \u00B7 "), ahead = SeasonRules.AHEAD_MS))
        Log.i("HomeBoard", "season, reminder ${if (set) "off" else "on"}")
        OsSounds.play(OsSounds.Kind.Select)
    }
    fun press() {
        val g = game ?: return
        when (act) {
            // (nowhere on the box to watch it yet: the press does what can be done now, and the setting up lies under Down: h20)
            SeasonRules.Act.Watch -> if (tellFirst) remind() else { if (!liveTv && tv4) HomeApps.open(context, HomeCatalog.Tv4Play) else watch(context, g); onClose() }
            SeasonRules.Act.Remind -> remind()
            SeasonRules.Act.Highlights -> {
                HomeApps.start(context, Intent(context, com.lumera.app.youtube.YouTubeActivity::class.java)
                    .putExtra(com.lumera.app.youtube.YouTubeActivity.EXTRA_FIND, "${g.home.short} ${g.away.short} SHL highlights ${SimpleDateFormat("d MMMM", Locale("sv")).format(g.start)}"))
                onClose()
            }
            SeasonRules.Act.None -> OsSounds.play(OsSounds.Kind.Edge)
        }
    }
    LaunchedEffect(Unit) { Log.i("HomeBoard", "season, ${line.size} games") }
    val armed = remember { booleanArrayOf(false) }
    BoardPage("The season", onClose, onKey = { e, down ->
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (down) {
                    val to = at + if (e.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1
                    val ok = to in line.indices
                    if (ok) on = line[to].id
                    if (ok || e.repeatCount == 0) OsSounds.play(if (ok) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_UP -> { if (down && e.repeatCount == 0) { if (canTell && act == SeasonRules.Act.Watch && !tellFirst) remind() else OsSounds.play(OsSounds.Kind.Edge) }; true }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down && e.repeatCount == 0) { if (act == SeasonRules.Act.Watch && liveTv && tv4) { HomeApps.open(context, HomeCatalog.Tv4Play); onClose() } else if (tellFirst && game != null) { watch(context, game); onClose() } else OsSounds.play(OsSounds.Kind.Edge) }
                true
            }
            in GalleryOk -> { if (down && e.repeatCount == 0) armed[0] = true else if (!down && armed[0]) { armed[0] = false; press() }; true }
            else -> false
        }
    }) {
        // The two teams' own lights, one from each side, meeting in the middle
        val a by animateColorAsState(game?.let { teamColour(it.home.code) } ?: Color.Transparent, tween(380), label = "HomeLight")
        val b by animateColorAsState(game?.let { teamColour(it.away.code) } ?: Color.Transparent, tween(380), label = "AwayLight")
        Canvas(Modifier.fillMaxSize()) {
            val r = size.width * 0.44f
            listOf(a to 0.17f, b to 0.83f).forEach { (c, x) ->
                val o = Offset(size.width * x, size.height * 0.39f)
                drawCircle(Brush.radialGradient(listOf(lerp(c, Color.White, 0.12f).copy(alpha = 0.58f), c.copy(alpha = 0.2f), Color.Transparent), o, r), r, o)
            }
        }
        val mine = games.firstOrNull()?.side(team)
        Column(Modifier.align(Alignment.TopCenter).padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BoardWords(mine?.long ?: "Hockey", 21f, alpha = 0.94f, bold = true)
            val played = games.filter { it.played }
            BoardWords(listOfNotNull("${played.count { it.won(team) == true }} of ${played.size} won this season".takeIf { played.isNotEmpty() }, remember(games) { SeasonRules.form(games, team) }).joinToString(" \u00B7 "), 15f, Modifier.padding(top = 2.dp), alpha = 0.78f)
        }
        if (game == null) BoardWords("No games yet this season", 24f, Modifier.align(Alignment.Center), bold = true)
        else AnimatedContent(
            at, Modifier.align(Alignment.TopCenter).padding(top = 104.dp), contentAlignment = Alignment.TopCenter, label = "Match",
            transitionSpec = {
                val way = if (targetState > initialState) 1 else -1
                if (OsAccess.still) fadeIn(tween(120)) togetherWith fadeOut(tween(80))
                else (fadeIn(tween(200, delayMillis = 40)) + slideInHorizontally(tween(260, easing = PageEase)) { way * it / 14 }) togetherWith (fadeOut(tween(90)) + slideOutHorizontally(tween(160)) { -way * it / 22 })
            }
        ) { i -> line.getOrNull(i)?.let { Match(it, team, minute) } }
        // The season's line, the game under the hand in the middle of it
        val hand by animateFloatAsState(at.toFloat(), if (OsAccess.still) tween(0) else spring(dampingRatio = 0.9f, stiffness = 320f), label = "SeasonHand")
        val next = line.indexOfFirst { !it.played }
        Canvas(Modifier.align(Alignment.TopCenter).padding(top = 381.dp).fillMaxSize()) {
            // (the line lies under the crests, lit as far as the season has come)
            val step = STEP.dp.toPx()
            val y = 26.dp.toPx()
            fun x(i: Float) = size.width / 2 + (i - hand) * step
            val from = x(0f).coerceAtLeast(0f); val to = x(line.lastIndex.toFloat()).coerceAtMost(size.width)
            val now = x((if (next < 0) line.size else next) - 0.5f)
            fun part(l: Float, r: Float, c: Color) { if (r > l) drawLine(Brush.horizontalGradient(0f to Color.Transparent, 0.2f to c, 0.8f to c, 1f to Color.Transparent, startX = 0f, endX = size.width), Offset(l, y), Offset(r, y), 2.dp.toPx()) }
            part(from, minOf(to, now), Color.White.copy(alpha = 0.55f))
            part(maxOf(from, now), to, Color.White.copy(alpha = 0.2f))
        }
        line.forEachIndexed { i, g ->
            if (abs(i - at) > 7) return@forEachIndexed
            key(g.id) {
                val up by animateFloatAsState(if (i == at) 1f else 0f, tween(170), label = "Stop")
                Column(
                    Modifier.align(Alignment.TopCenter).padding(top = 372.dp).width(STEP.dp).graphicsLayer {
                        val d = i - hand
                        translationX = d * STEP.dp.toPx()
                        alpha = (1.15f - abs(d) / 5.4f).coerceIn(0f, 1f)
                    },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(70.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.graphicsLayer { alpha = up }.size(66.dp).background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(50)).border(2.dp, Color.White.copy(alpha = 0.92f), RoundedCornerShape(50)))
                        TeamBadge(g.other(team), Modifier.size(40.dp).graphicsLayer { scaleX = 0.84f + 0.16f * up; scaleY = scaleX })
                        if (g.id in bells) Box(Modifier.align(Alignment.TopEnd).padding(top = 7.dp, end = 7.dp).size(20.dp).background(Color(0xFF0B1738), RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
                            NeonGlyph(Glyph.Bell, BoardWarm, Modifier.size(13.dp), plain = true)
                        }
                    }
                    val won = g.won(team)
                    BoardWords(
                        if (g.played && g.homeScore != null) score(g) else if (g.live(minute)) "Live" else SimpleDateFormat("d MMM", Locale.ENGLISH).format(g.start),
                        15f, Modifier.padding(top = 3.dp), alpha = 0.78f + 0.22f * up, bold = true, color = when (won) { true -> Won; false -> null; null -> if (g.live(minute)) OnNow else null }
                    )
                    if (won != null) BoardWords((if (won) "Won" else "Lost") + (if (g.home.code.equals(team, true)) "" else " away"), 13f, alpha = 0.7f, color = if (won) Won else null)
                }
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            SheetHint("\u25C0 \u25B6", "Games")
            when (act) {
                SeasonRules.Act.Watch -> if (tellFirst) {
                    SheetHint("OK", if (set) "Don\u2019t remind me" else "Remind me")
                    SheetHint("\u25BC", "Set up Live TV")
                } else {
                    SheetHint("OK", if (liveTv) "Watch on Live TV" else if (tv4) "Open TV4 Play" else "Set up Live TV")
                    if (liveTv && tv4) SheetHint("\u25BC", "TV4 Play")
                    if (canTell) SheetHint("\u25B2", if (set) "Don\u2019t remind me" else "Remind me")
                }
                SeasonRules.Act.Remind -> SheetHint("OK", if (set) "Don\u2019t remind me" else "Remind me")
                SeasonRules.Act.Highlights -> SheetHint("OK", "Highlights on YouTube")
                SeasonRules.Act.None -> Unit
            }
            SheetHint("Back", "Close")
        }
        if (set) BoardWords("The TV tells you ten minutes before", 15f, Modifier.align(Alignment.TopCenter).padding(top = 344.dp), color = BoardWarm, bold = true)
    }
}

/** How far apart the games stand on their line. */
private const val STEP = 92
private val Won = Color(0xFF7BE3A8)
private val OnNow = Color(0xFFFF7A86)

/** The score as the scoreboard has it, the home team's first: the same on the line as large over it. */
private fun score(g: HockeyGame): String = "${g.homeScore}\u2013${g.awayScore}"

/** One game, large: the home team to the left as on every scoreboard, the hour or the score between them. */
@Composable
private fun Match(g: HockeyGame, team: String, now: Long) = Row(Modifier.height(236.dp), verticalAlignment = Alignment.Top) {
    @Composable
    fun side(t: HockeyTeam) = Column(Modifier.width(232.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(14.dp))
        TeamBadge(t, Modifier.size(116.dp))
        BoardWords(t.long, 20f, Modifier.padding(top = 17.dp), bold = true, alpha = if (t.code.equals(team, true)) 1f else 0.9f)
    }
    side(g.home)
    Column(Modifier.width(336.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val live = g.live(now)
        val scored = (live || g.played) && g.homeScore != null && g.awayScore != null
        BoardWords(if (live) "LIVE" else HomeHockey.whenText(g.start, now).substringBeforeLast(boardClock(g.start)).trim().trimEnd('\u00B7').trim().ifBlank { HomeHockey.listDay(g.start) }, 17f, Modifier.padding(top = 8.dp), alpha = 0.9f, bold = live, color = if (live) OnNow else null, spaced = live)
        BoardWords(if (scored) score(g) else boardClock(g.start), 74f, bold = true)
        BoardWords(SeasonRules.words(g, team, now), 20f, Modifier.padding(top = 2.dp), bold = true, color = if (g.won(team) == true) Won else null)
        g.venue?.let { BoardWords(it, 15f, Modifier.padding(top = 5.dp), alpha = 0.78f) }
    }
    side(g.away)
}
