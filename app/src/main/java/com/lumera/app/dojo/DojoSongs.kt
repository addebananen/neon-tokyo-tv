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
import androidx.compose.runtime.mutableIntStateOf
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
    var at by mutableIntStateOf(0)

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
internal fun Sleeve(t: JamTune, modifier: Modifier, corner: Dp) {
    val hue = remember(t.id) { Math.floorMod(t.id.hashCode(), 360).toFloat() }
    Box(
        modifier.clip(RoundedCornerShape(corner)).drawBehind {
            drawRect(Brush.linearGradient(listOf(Color.hsv(hue, 0.55f, 0.55f), Color.hsv((hue + 40f) % 360f, 0.7f, 0.2f))))
        },
        contentAlignment = Alignment.Center
    ) {
        Say(t.title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "♪", 40.sp, color = Color.White.copy(alpha = 0.55f), font = Display)
        if (t.cover.isNotEmpty()) coil.compose.AsyncImage(t.cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
internal fun SongsScreen() {
    val own = accentOf(false)
    val all = JamSongs.all
    val at = DojoSongs.at.coerceIn(0, (all.size - 1).coerceAtLeast(0))
    val t = all.getOrNull(at)
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(own)
        Box(Modifier.fillMaxSize().padding(top = 26.dp)) {
            Column(Modifier.padding(horizontal = SIDE)) {
                Say("Your songs", 28.sp, font = Display)
                Spacer(Modifier.height(2.dp))
                val heart = all.count { it.stage == 3 }
                Say(
                    if (all.isEmpty()) "Play along to a song on YouTube and it stands here the next time"
                    else listOfNotNull("${all.size} ${if (all.size == 1) "song" else "songs"}", "${longOf(all.sumOf { it.ms })} played along", if (heart > 0) "$heart by heart" else null).joinToString(" · "),
                    13.sp, color = Soft
                )
            }
            Crate(all, at, Modifier.padding(top = 70.dp))
            if (t != null) Row(Modifier.padding(start = SIDE, end = SIDE, top = 284.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Say(t.title, 24.sp, font = Heavy)
                    Say(listOf(t.by, "${longOf(t.ms)} played along", if (t.best >= 4) "${t.best} roots in a row" else "").filter { it.isNotBlank() }.joinToString(" · "), 13.sp, color = Soft)
                    Spacer(Modifier.height(7.dp))
                    Say(DojoSongs.help(t), 14.sp, color = if (t.stage == 3) own else Color.White, font = Heavy)
                }
            }
            RoundStrings(t, Modifier.padding(top = 372.dp).fillMaxWidth().height(92.dp))
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = SIDE, end = SIDE, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                val sits = t?.let { s -> s.chords.map { it.first }.distinct().let { r -> r.count { s.knows(it) } to r.size } }
                Say(
                    when {
                        t == null -> "Forty-five seconds of playing is enough"
                        sits == null || sits.second == 0 -> "Its round comes once it has been heard twice"
                        sits.first == sits.second -> "Every root of it sits"
                        sits.first == 0 -> "${sits.second} roots to find"
                        else -> "${sits.first} of ${sits.second} roots sit"
                    }, 13.sp, Modifier.weight(1f), color = Soft
                )
                if (t == null) DojoKeys("OK" to "YouTube Music", "Back" to "Dojo") else DojoKeys("OK" to "Play along", "Back" to "Dojo")
            }
        }
    }
}

internal val SIDE = 56.dp
private val BIG = 196.dp
private val SMALL = 132.dp

/** The records side by side, the one in front large at the page's left line; those before it stand out of the screen. */
@Composable
private fun Crate(all: List<JamTune>, at: Int, modifier: Modifier) {
    val go by animateFloatAsState(at.toFloat(), spring(dampingRatio = 0.9f, stiffness = 420f), label = "DojoCrate")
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
            val big = SMALL + (BIG - SMALL) * (1f - kotlin.math.abs(i - go)).coerceIn(0f, 1f)
            // (where it stands: every record before it, the large one among them)
            val d = i - go
            val x = if (d >= 1f) SIDE + BIG + 18.dp + (SMALL + 18.dp) * (d - 1f) else if (d >= 0f) SIDE + (BIG + 18.dp) * d else SIDE + (SMALL + 18.dp) * d
            val front = i == at
            val lit by animateFloatAsState(if (front) 1f else 0f, tween(160), label = "DojoSleeve")
            Box(
                Modifier.offset(x = x, y = BIG - big).gives(DojoNav.give, front).size(big).drawBehind { focusRim(lit, 16.dp.toPx()) }
                    .graphicsLayer { alpha = 0.62f + 0.38f * lit }
            ) { Sleeve(t, Modifier.fillMaxSize(), 16.dp) }
            // (how far it is known: the string along its foot, lit as the help has gone)
            Spacer(Modifier.offset(x = x, y = BIG + 8.dp).width(big).height(5.dp).drawBehind {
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
    val run = rememberInfiniteTransition(label = "DojoRound").animateFloat(0f, chords.size.coerceAtLeast(1).toFloat(), infiniteRepeatable(tween(1_500 * chords.size.coerceAtLeast(1), easing = LinearEasing)), label = "DojoRoundAt")
    val words = rememberTextMeasurer()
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
            fun word(s: String, sp: Float, c: Color, p: Offset) { val l = words.measure(s, TextStyle(color = c, fontSize = sp.sp, fontFamily = Heavy)); drawText(l, topLeft = Offset(p.x - l.size.width / 2f, p.y - l.size.height / 2f)) }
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
            val now = if (still) -1f else run.value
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

/** The songs' door on the Dojo's home: three sleeves out of the crate. */
@Composable
internal fun SongsCard(focused: Boolean, modifier: Modifier = Modifier) {
    val own = accentOf(false)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "DojoSongsCard")
    val all = JamSongs.all
    val s = DojoNav.SONGS_STRING
    Row(
        modifier.height(58.dp).gives(DojoNav.give, focused)
            .graphicsLayer { val k = 1f + 0.03f * lit; scaleX = k; scaleY = k }
            .drawBehind {
                val r = CornerRadius(20.dp.toPx())
                drawRoundRect(Brush.horizontalGradient(listOf(lerp(Color(0xFF16223D), own, 0.08f + 0.34f * lit), Color(0xFF0A1226))), cornerRadius = r)
                ringFill(LetRing.fillOf(s), own.copy(alpha = 0.55f), r.x)
                drawRoundRect(Color.White.copy(alpha = 0.16f * (1f - lit)), cornerRadius = r, style = Stroke(1.dp.toPx()))
                focusRim(lit, r.x)
            }
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(width = 46.dp, height = 36.dp)) {
            for (i in 2 downTo 0) {
                val t = all.getOrNull(i)
                val m = Modifier.offset(x = (i * 8).dp, y = (i * 2).dp).size((34 - i * 4).dp)
                // (each sleeve's own edge, or three dark ones were one blot)
                if (t != null) Sleeve(t, m.graphicsLayer { alpha = 1f - 0.22f * i }, 6.dp)
                else if (all.isEmpty()) Spacer(m.drawBehind {
                    drawRoundRect(lerp(Color(0xFF16223D), own, 0.10f), cornerRadius = CornerRadius(6.dp.toPx()))
                    drawRoundRect(own.copy(alpha = 0.8f - 0.25f * i), cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(1.4.dp.toPx()))
                })
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Say("Your songs", 16.sp, font = Heavy)
            Say(if (all.isEmpty()) "Play to YouTube" else all.size.let { if (it == 1) "1 to play along to" else "$it to play along to" }, 12.sp, color = Soft)
        }
        LetRing.string(s)?.let { StringTag(it, LetRing.fillOf(s)); Spacer(Modifier.width(4.dp)) }
    }
}

/** Under the skills while the songs are in focus. */
@Composable
internal fun SongsLine() {
    val t = JamSongs.all.firstOrNull()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(34.dp).drawBehind { drawRoundRect(accentOf(false), cornerRadius = CornerRadius(2.dp.toPx())) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(if (t == null) "The records you play along to, kept with their roots" else "Last: ${t.title}", 16.sp, font = Heavy)
            Say(if (t == null) "They gather by themselves as you play to YouTube" else DojoSongs.help(t), 13.sp, color = Soft)
        }
        RingHint(of = DojoNav.SONGS_STRING)
        DojoKeys("OK" to "Open", soundKeys())
    }
}
