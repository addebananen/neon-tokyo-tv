package com.lumera.app.dojo

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.JamSong
import com.lumera.app.jam.JamSongs
import com.lumera.app.jam.JamTune
import com.lumera.app.jam.LetGo
import com.lumera.app.jam.MyAxe
import com.lumera.app.jam.SongRound
import com.lumera.app.jam.accentOf
import com.lumera.app.jam.gives
import com.lumera.app.jam.longOf
import kotlin.math.pow

/**
 * The player's own songs: the records they have played along to on YouTube stand here by themselves,
 * the latest first. Under them the two low strings run the whole way across the wall, with the round of
 * the record in front on them: a root that sits is filled, one that is still looked for is a broken
 * ring. OK puts the record on, its roots under it from the start.
 */
internal object DojoSongs {
    /** The record in front, by its id: played, it goes to the head of the row, and the page with it. */
    var front by mutableStateOf<String?>(null)
    var at: Int
        get() = JamSongs.all.indexOfFirst { it.id == front }.coerceAtLeast(0)
        set(v) { front = JamSongs.all.getOrNull(v)?.id }
    /** The one just taken out, and where it stood: for a few seconds OK puts it back. */
    var gone by mutableStateOf<Pair<JamTune, Int>?>(null)

    /** Under the records, the remote on who plays the bass of them. */
    var low by mutableStateOf(false)
    /** Left or right there. */
    fun lead(d: Int): Boolean {
        val l = com.lumera.app.jam.Lead.entries
        val t = JamSongs.all.getOrNull(at) ?: return false
        val to = l.getOrNull(com.lumera.app.jam.TheirBass.leadOf(t.id).ordinal + d) ?: return false
        com.lumera.app.jam.TheirBass.pick(to, t.id)
        return true
    }

    fun step(d: Int): Boolean {
        gone = null
        val to = at + d
        if (to !in JamSongs.all.indices) return false
        at = to
        return true
    }

    private var downAt = 0L
    fun okDown() { downAt = android.os.SystemClock.uptimeMillis() }
    /** OK is still down: after a moment the record in front is taken out (true as it goes). */
    fun held(): Boolean {
        val t = JamSongs.all.getOrNull(at)
        if (downAt == 0L || low || gone != null || t == null || android.os.SystemClock.uptimeMillis() - downAt < 600L) return false
        downAt = 0L
        val i = at
        JamSongs.takeOut(t)
        at = i.coerceAtMost(JamSongs.all.size - 1)
        gone = t to i
        android.util.Log.i("BassDojo", "song taken out ${t.id}")
        return true
    }
    fun okUp(): Boolean { val short = downAt > 0L; downAt = 0L; return short }

    /** OK on the page: the record in front goes on, or the one taken out comes back. */
    fun ok(c: Context) {
        val g = gone
        if (g != null) { gone = null; JamSongs.putBack(g.first, g.second); front = g.first.id; return }
        JamSongs.all.getOrNull(at)?.let { front = it.id; play(c, it) } ?: music(c)
    }

    fun play(c: Context, t: JamTune) {
        android.util.Log.i("BassDojo", "song ${t.id}")
        runCatching {
            c.startActivity(
                Intent(c, com.lumera.app.youtube.YouTubeActivity::class.java)
                    .putExtra("music", t.id).putExtra("title", t.title).putExtra("channel", t.by).putExtra("playalong", true)
                    .apply { if (t.cover.isNotEmpty()) putExtra("thumb", t.cover) }
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                android.app.ActivityOptions.makeCustomAnimation(c, android.R.anim.fade_in, android.R.anim.fade_out).toBundle()
            )
        }
    }

    /** No song yet: the music itself. */
    fun music(c: Context) {
        runCatching { c.startActivity(Intent(c, com.lumera.app.youtube.YouTubeActivity::class.java).putExtra("tab", "music").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    /** What the neck does for this song by now, and what the next step takes. */
    fun help(t: JamTune): String {
        val left = LetGo.STEPS.getOrNull(t.stage)?.let { it - t.clean } ?: 0
        val rounds = if (left == 1) "1 more round" else "$left more rounds"
        return when (t.stage) {
            0 -> if (t.clean == 0) "The neck shows you every root" else "$rounds with every root and the fret numbers go"
            1 -> "You don’t need the fret numbers · $rounds and the next root goes too"
            2 -> "You know what comes next · $rounds and only the strings are left"
            else -> "By heart: two bare strings and the record"
        }
    }
}

/** A record's sleeve: its cover, or its own colours and first letter until that is there. */
@Composable
internal fun Sleeve(t: JamTune, modifier: Modifier, corner: Dp, letter: Boolean = true) {
    val hue = remember(t.id) { Math.floorMod(t.id.hashCode(), 360).toFloat() }
    Box(
        modifier.clip(RoundedCornerShape(corner)).drawBehind {
            drawRect(Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.55f), Color.hsv((hue + 40f) % 360f, 0.7f, 0.2f))))
        },
        contentAlignment = Alignment.Center
    ) {
        if (letter) Say(t.title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪", 40.sp, color = Color.White.copy(alpha = 0.55f), font = Display)
        if (t.cover.isNotEmpty()) coil.compose.AsyncImage(t.cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
internal fun SongsScreen() {
    val own = accentOf(false)
    val all = JamSongs.all
    val at = DojoSongs.at
    val t = all.getOrNull(at)
    val gone = DojoSongs.gone
    val live = com.lumera.app.jam.Jam.live
    val c = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(gone) { if (gone != null) { kotlinx.coroutines.delay(5_000); DojoSongs.gone = null } }
    // the bass stays in the hands here too: the low E puts on the record in front, A and D leaf
    LetRingLoop(t?.id, if (t == null) 0 else 3, focus = {}) { i ->
        when (i) { 0 -> { DojoSongs.gone = null; DojoSongs.ok(c) }; 1 -> DojoSongs.step(1); else -> DojoSongs.step(-1) }
    }
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(own)
        Box(Modifier.fillMaxSize().padding(top = 26.dp)) {
            Column(Modifier.padding(horizontal = SIDE)) {
                Say("Your songs", 28.sp, font = Display)
                Spacer(Modifier.height(2.dp))
                val heart = all.count { it.stage == 3 }
                Say(
                    if (all.isEmpty()) "Play along to a song on YouTube and it shows up here"
                    else listOfNotNull("${all.size} ${if (all.size == 1) "song" else "songs"}", "${longOf(all.sumOf { it.ms })} played along", if (heart > 0) "$heart by heart" else null).joinToString(" · "),
                    13.sp, color = Soft
                )
            }
            Box(Modifier.align(Alignment.TopEnd).padding(end = SIDE, top = 11.dp)) { InPill() }
            Crate(all, at, Modifier.padding(top = 70.dp))
            if (t != null) Row(Modifier.padding(start = SIDE, end = SIDE, top = 284.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(end = 24.dp)) {
                    Say(t.title, 24.sp, font = Heavy)
                    Say(listOf(t.by, "${longOf(t.ms)} played along", if (t.best >= 4) "${t.best} roots in a row" else "").filter { it.isNotBlank() }.joinToString(" · "), 13.sp, color = Soft)
                    Spacer(Modifier.height(7.dp))
                    Say(DojoSongs.help(t), 14.sp, color = if (t.stage == 3) own else Color.White, font = Heavy)
                }
                // (clear of the strings under the sleeves)
                Box(Modifier.padding(top = 10.dp)) { LeadPick(t.id, DojoSongs.low) }
            }
            RoundStrings(t, Modifier.padding(top = 372.dp).fillMaxWidth().height(92.dp))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = SIDE, end = SIDE, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                val sits = t?.let { s -> s.chords.map { it.first }.distinct().let { r -> r.count { s.knows(it) } to r.size } }
                Say(
                    when {
                        gone != null -> "Taken out: ${gone.first.title}"
                        t == null -> "Forty-five seconds of playing is enough"
                        sits == null || sits.second == 0 -> "Play it once more and its chords show here"
                        t.led > 0 -> "You have been its bass for ${if (t.led == 1) "a round" else "${t.led} rounds"}"
                        sits.first == sits.second -> if (t.stage == 3) "" else "You know every root"
                        sits.first == 0 -> "${sits.second} roots to find"
                        else -> "You know ${sits.first} of ${sits.second} roots"
                    }, 13.sp, Modifier.weight(1f), color = Soft
                )
                if (gone != null) DojoKeys("OK" to "Put it back", "Back" to "Dojo")
                else if (DojoSongs.low) DojoKeys("\u2039 \u203A" to "Who plays", "OK" to if (live) "Play along" else "Play", "Back" to "Dojo")
                else if (t == null) DojoKeys("OK" to "YouTube Music", "Back" to "Dojo")
                else {
                    RingHint(of = 0)
                    // (with no bass in, the roots don't come: it only plays)
                    DojoKeys("OK" to if (live) "Play along" else "Play", "Hold OK" to "Take out", "Back" to "Dojo")
                }
            }
        }
    }
}

/** Who plays the bass of the record in front, kept with the song: three words on one line, the one that holds on a plate. */
@Composable
private fun LeadPick(song: String, focused: Boolean) {
    val own = accentOf(false)
    val l = com.lumera.app.jam.TheirBass.leadOf(song)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "DojoLead")
    val at by animateFloatAsState(l.ordinal.toFloat(), spring(dampingRatio = 0.9f, stiffness = 900f), label = "DojoLeadAt")
    Column(Modifier.width(330.dp), horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Say("Bass on this song", 13.sp, color = androidx.compose.ui.graphics.lerp(Soft, Color.White, lit), font = Heavy)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.width(198.dp).height(34.dp).drawBehind {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(Color.White.copy(alpha = 0.09f), cornerRadius = r)
                val w = size.width / 3f
                drawRoundRect(androidx.compose.ui.graphics.lerp(own.copy(alpha = 0.36f), Color.White, lit), Offset(w * at + 3.dp.toPx(), 3.dp.toPx()), Size(w - 6.dp.toPx(), size.height - 6.dp.toPx()), r)
            }) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    for (o in com.lumera.app.jam.Lead.entries) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Say(o.label, 13.sp, color = if (o == l) androidx.compose.ui.graphics.lerp(Color.White, Ink, lit) else Soft, font = Heavy)
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        // (with no bass in nothing is left out: the words say what it waits for)
        Say(if (com.lumera.app.jam.TheirBass.can || l == com.lumera.app.jam.Lead.Record) l.says else "With your bass plugged in", 12.sp, color = Soft)
    }
}

internal val SIDE = 56.dp
private val BIG = 196.dp
private val SMALL = 132.dp

/** The records side by side, the one in front large at the page's left line; those before it stand out of the screen. */
@Composable
private fun Crate(all: List<JamTune>, at: Int, modifier: Modifier) {
    val going = animateFloatAsState(at.toFloat(), spring(dampingRatio = 0.9f, stiffness = 420f), label = "DojoCrate")
    Box(modifier.fillMaxWidth().height(BIG + 14.dp)) {
        if (all.isEmpty()) {
            // (the places where they will stand)
            for (i in 0 until 6) Box(
                Modifier.offset(x = SIDE + if (i == 0) 0.dp else BIG + 18.dp + (SMALL + 18.dp) * (i - 1), y = if (i == 0) 0.dp else BIG - SMALL).size(if (i == 0) BIG else SMALL).drawBehind {
                    drawRoundRect(Color.White.copy(alpha = 0.05f - 0.006f * i), cornerRadius = CornerRadius(16.dp.toPx()))
                    drawRoundRect(Color.White.copy(alpha = 0.34f - 0.05f * i), cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx()))))
                }
            )
            return@Box
        }
        for (i in (at - 2).coerceAtLeast(0)..(at + 6).coerceAtMost(all.size - 1)) androidx.compose.runtime.key(all[i].id) {
            val t = all[i]
            // (where it stands and how large: read as it is laid out, so a step along the crate moves the
            // records without putting each together again every frame; speed critic, round 33)
            fun Modifier.record(under: androidx.compose.ui.unit.Dp?) = layout { m, _ ->
                val d = i - going.value
                val big = SMALL + (BIG - SMALL) * (1f - kotlin.math.abs(d)).coerceIn(0f, 1f)
                // (every record before it, the large one among them)
                val x = if (d >= 1f) SIDE + BIG + 18.dp + (SMALL + 18.dp) * (d - 1f) else if (d >= 0f) SIDE + (BIG + 18.dp) * d else SIDE + (SMALL + 18.dp) * d
                val w = big.roundToPx()
                val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(w, under?.roundToPx() ?: w))
                layout(p.width, p.height) { p.place(x.roundToPx(), (if (under != null) BIG + 8.dp else BIG - big).roundToPx()) }
            }
            val front = i == at
            val lit by animateFloatAsState(if (front) 1f else 0f, tween(160), label = "DojoSleeve")
            val rim by animateFloatAsState(if (front && !DojoSongs.low) 1f else 0f, tween(120), label = "DojoSleeveRim")
            Box(
                Modifier.record(null).gives(DojoNav.give, front).drawBehind { focusRim(rim, 16.dp.toPx()) }
                    .graphicsLayer { alpha = 0.62f + 0.38f * lit }
            ) { Sleeve(t, Modifier.fillMaxSize(), 16.dp) }
            // (the strings: the low E rings on the one in front until it goes on, A the next, D the one before)
            val s = when (i - at) { 0 -> 0; 1 -> 1; -1 -> 2; else -> -1 }
            LetRing.string(s)?.let { name ->
                Box(Modifier.record(null).drawBehind { ringFill(LetRing.fillOf(s), accentOf(false).copy(alpha = 0.5f), 16.dp.toPx()) }.padding(9.dp)) {
                    Box(Modifier.align(Alignment.TopEnd).drawBehind { drawCircle(Color(0xFF0B1220).copy(alpha = 0.72f), size.minDimension / 2f + 4.dp.toPx()) }) { StringTag(name, LetRing.fillOf(s), size = 24) }
                }
            }
            // (how far it is known: the string along its foot, lit as the help has gone)
            Spacer(Modifier.record(5.dp).drawBehind {
                val y = size.height / 2f
                drawLine(Color.White.copy(alpha = 0.22f), Offset(8.dp.toPx(), y), Offset(size.width - 8.dp.toPx(), y), 1.5.dp.toPx(), StrokeCap.Round)
                val v = (t.clean / LetGo.STEPS.last().toFloat()).coerceIn(0f, 1f)
                if (v > 0f) drawLine(accentOf(false), Offset(8.dp.toPx(), y), Offset(8.dp.toPx() + (size.width - 16.dp.toPx()) * v, y), 3.dp.toPx(), StrokeCap.Round)
            })
        }
    }
}

/**
 * The song's round on the two low strings, as it will lie under the record: a light goes from root to
 * root in their order, and each rings as it is passed.
 */
@Composable
private fun RoundStrings(t: JamTune?, modifier: Modifier) {
    val own = accentOf(false)
    val still = com.lumera.app.os.OsAccess.still
    val open = MyAxe.open(false)
    val o = if (open.size == 5) 1 else 0
    val low = remember(open.contentHashCode()) { intArrayOf(open[o], open[o + 1]) }
    val names = MyAxe.names(false).let { listOf(it[o], it[o + 1]) }
    val chords = t?.chords.orEmpty()
    val key = remember(t?.id) { chords.firstOrNull()?.let { com.lumera.app.jam.SongKey(it.first, it.second == 1, "") } }
    // (only where there is something to run: an endless animation costs its frames even when nothing moves)
    val run = if (still || chords.isEmpty()) null else rememberInfiniteTransition(label = "DojoRound").animateFloat(0f, chords.size.coerceAtLeast(1).toFloat(), infiniteRepeatable(tween(1_500 * chords.size.coerceAtLeast(1), easing = LinearEasing)), label = "DojoRoundAt")
    val words = rememberTextMeasurer()
    // (each word laid out once: the measurer keeps eight, the page draws ten, and every frame laid them all out anew)
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    Box(modifier) {
        // (its chords in words, in the room before the nut)
        val said = chords.joinToString("  ") { JamSong.nameOf(it.first, it.second, key) }
        Say(said, if (said.length > 13) 14.sp else 18.sp, Modifier.padding(start = SIDE, top = 20.dp).width(132.dp), font = Heavy, lines = 2)
        Spacer(Modifier.fillMaxSize().drawBehind {
            val nut = 262.dp.toPx()
            val long = 1_620.dp.toPx()
            fun wire(f: Int) = nut + long * (1f - 2f.pow(-f / 12f))
            fun x(f: Int) = if (f == 0) nut - 19.dp.toPx() else (wire(f - 1) + wire(f)) / 2f
            val yA = 18.dp.toPx(); val yE = 54.dp.toPx()
            fun word(s: String, sp: Float, c: Color, p: Offset) { val l = laid.getOrPut("$s|$sp|${c.value}") { words.measure(s, TextStyle(color = c, fontSize = sp.sp, fontFamily = Heavy)) }; drawText(l, topLeft = Offset(p.x - l.size.width / 2f, p.y - l.size.height / 2f)) }
            for (f in 0..7) drawLine(Color.White.copy(alpha = if (f == 0) 0.6f else 0.2f), Offset(wire(f), yA - 8.dp.toPx()), Offset(wire(f), yE + 8.dp.toPx()), (if (f == 0) 2.5f else 1.2f).dp.toPx(), StrokeCap.Round)
            val rest = lerp(own, Color.White, 0.72f).copy(alpha = 0.5f)
            for (s in 0..1) {
                val y = if (s == 0) yE else yA
                drawLine(rest, Offset(nut - 46.dp.toPx(), y), Offset(size.width, y), (if (s == 0) 2.6f else 1.8f).dp.toPx(), StrokeCap.Round)
                word(names[s], 13f, Color.White.copy(alpha = 0.7f), Offset(nut - 58.dp.toPx(), y))
            }
            if (chords.isEmpty()) { for (f in intArrayOf(3, 5, 7)) drawCircle(Color.White.copy(alpha = 0.28f), 2.6.dp.toPx(), Offset(x(f), (yA + yE) / 2f)); return@drawBehind }
            val places = chords.map { SongRound.place(it.first, low) }
            fun spot(i: Int) = places[Math.floorMod(i, places.size)].let { Offset(x(it.second), if (it.first == 0) yE else yA) }
            val now = run?.value ?: -1f
            val r = 14.dp.toPx()
            // (the light between two roots: it waits on each, and goes over in the last third)
            if (now >= 0f && chords.size > 1) {
                val i = now.toInt(); val p = ((now - i - 0.66f) / 0.34f).coerceIn(0f, 1f)
                if (p > 0f) {
                    val e = p * p * (3f - 2f * p); val a = spot(i); val b = spot(i + 1)
                    drawLine(Brush.linearGradient(listOf(own.copy(alpha = 0f), own), start = a, end = a + (b - a) * e), a, a + (b - a) * e, 3.dp.toPx(), StrokeCap.Round)
                    drawCircle(Color.White, 4.dp.toPx(), a + (b - a) * e)
                }
            }
            places.indices.distinctBy { chords[it].first }.forEach { i ->
                val c = spot(i)
                val pc = chords[i].first
                val sits = t?.knows(pc) == true
                val rings = now >= 0f && chords[now.toInt() % chords.size].first == pc
                val glow = if (rings) (1f - (now - now.toInt()) * 0.9f).coerceIn(0f, 1f) else 0f
                if (glow > 0f) drawCircle(own.copy(alpha = 0.34f * glow), r * (1.35f + 0.5f * (1f - glow)), c)
                drawCircle(Color(0xFF0B1220), r + 1.dp.toPx(), c)
                if (sits) drawCircle(own, r, c)
                else { drawCircle(own.copy(alpha = 0.16f + 0.2f * glow), r, c); drawCircle(own, r, c, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.5.dp.toPx(), 3.5.dp.toPx())))) }
                word(JamSong.noteName(pc, key), 14f, if (sits) Ink else Color.White, c)
                if ((t?.stage ?: 0) < 1) word(places[i].second.let { if (it == 0) "open" else "$it" }, 13f, Color.White.copy(alpha = 0.8f), Offset(c.x, size.height - 12.dp.toPx()))
            }
        })
    }
}

/** The songs' sign on their door: three sleeves out of the crate. */
@Composable
internal fun SongsSign() {
    val own = accentOf(false)
    val all = JamSongs.all
    Box(Modifier.size(width = 52.dp, height = 36.dp)) {
        for (i in 2 downTo 0) {
            val t = all.getOrNull(i)
            val m = Modifier.offset(x = (i * 11).dp, y = (i * 2.5f).dp).size((34 - i * 5).dp)
            // (each sleeve whole, with a dark edge of its own: seen through each other, the ones behind were one blot)
            if (t != null) Sleeve(t, m.drawBehind { drawRoundRect(Color(0xFF0A1226), Offset(-1.5.dp.toPx(), -1.5.dp.toPx()), Size(size.width + 3.dp.toPx(), size.height + 3.dp.toPx()), CornerRadius(7.dp.toPx())) }, 6.dp, letter = i == 0)
            else if (all.isEmpty()) Spacer(m.drawBehind {
                drawRoundRect(lerp(Color(0xFF16223D), own, 0.10f), cornerRadius = CornerRadius(6.dp.toPx()))
                drawRoundRect(own.copy(alpha = 0.8f - 0.25f * i), cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(1.4.dp.toPx()))
            })
        }
    }
}
