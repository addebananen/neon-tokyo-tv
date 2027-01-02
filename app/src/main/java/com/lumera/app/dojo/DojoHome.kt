package com.lumera.app.dojo

import com.lumera.app.jam.accentOf
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.jam.BassMark
import com.lumera.app.jam.Jam
import com.lumera.app.jam.gives

// ==================================================================== home: the belt and the skills

@Composable
internal fun DojoHomeScreen() {
    val focus = DojoNav.homeFocus
    val skills = DojoData.SKILLS
    val go = DojoProgress.continueAt()
    DojoProgress.version
    Box(Modifier.fillMaxSize()) {
        // (where the Dojo opens it wears the player's own colour: every page does, the bass page says;
        // along the skills it takes each one's)
        DojoBackdrop(if (focus < 0) com.lumera.app.jam.accentOf(false) else skills[focus].color)
        // (with a bass in, an open string plays one of the three: the low E goes on with the lessons)
        val doors = DojoNav.doors()
        LetRingLoop(Unit, doors.size, { DojoNav.homeFocus = doors[it] }) { i ->
            val dojo = DojoActivity.current
            when (doors[i]) { DojoNav.CONTINUE -> go?.let { dojo?.play(it.first, it.second) }; DojoNav.SONGS -> dojo?.songs(); else -> dojo?.other() }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = SIDE).padding(top = 24.dp)) {
            TopLine(focus == DojoNav.BASS)
            HomeStage(told(focus, go), focus, Modifier.fillMaxWidth().height(146.dp))
            Spacer(Modifier.height(8.dp))
            DoorLine(go, focus)
        }
        SkillNeck(focus, go?.let { skills.indexOf(it.first) } ?: -1, Modifier.fillMaxWidth().offset(y = NECK_AT))
        // (the note from the day before, on that neck's lowest string)
        com.lumera.app.jam.EchoLine(com.lumera.app.jam.accentOf(false), Modifier.fillMaxWidth().offset(y = NECK_AT + NECK_TALL - 24.dp).height(18.dp))
        // (what the bass comes in through, at the foot: at the top it was a third thing beside the name and the belt, round 71)
        // (one row with the keys, so that both stand on the same line)
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = SIDE, end = SIDE, bottom = 30.dp), verticalAlignment = Alignment.CenterVertically) {
            InPill()
            Spacer(Modifier.weight(1f))
            HomeKeys(focus, go, Modifier)
        }
    }
}

/** Where the neck's wood begins. */
private val NECK_AT = 322.dp

/** At the foot: what OK does, and the sounds. */
@Composable
private fun HomeKeys(focus: Int, go: Pair<Skill, Int>?, modifier: Modifier) {
    val s = DojoData.SKILLS.getOrNull(focus)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        when {
            focus == DojoNav.SONGS -> { RingHint(of = DojoNav.SONGS_STRING); DojoKeys("OK" to "Open", soundKeys(), "Back" to "Home") }
            focus == DojoNav.OTHER -> { RingHint(of = DojoNav.OTHER_STRING); DojoKeys("OK" to if (OtherPlayer.take == null) "Record" else "Play", soundKeys(), "Back" to "Home") }
            focus == DojoNav.BASS -> DojoKeys("OK" to "Change it", soundKeys(), "Back" to "Home")
            s == null -> { RingHint(of = 0); if (go != null) DojoKeys("OK" to "Play", soundKeys(), "Back" to "Home") else DojoKeys(soundKeys(), "Back" to "Home") }
            s.id == "tune" || s.id == "sync" -> DojoKeys("OK" to "Start", soundKeys(), "Back" to "Home")
            DojoProgress.open(s) -> DojoKeys("OK" to "Open", soundKeys(), "Back" to "Home")
            else -> DojoKeys(soundKeys(), "Back" to "Home")
        }
    }
}

/** The player's bass, the name, the belt they have earned, and what the bass comes in through. */
@Composable
private fun TopLine(onBass: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // (the player's own bass where a mark stood: Up from Continue takes the remote to it)
        OwnBass(onBass, Modifier.offset(x = (-8).dp))
        Spacer(Modifier.width(8.dp))
        LeftOn()
        Spacer(Modifier.weight(1f))
        BeltNow()
    }
}

/** What the bass comes in through, or that it doesn't. */
@Composable
internal fun InPill(modifier: Modifier = Modifier) {
        val (dot, words) = when {
            Jam.live && !Jam.simulated -> Mint to "${Jam.route?.inName ?: "Sound card"} · live"
            // (the demo bass playing or not yet: the same words, its dot says which)
            Jam.live -> Amber to "No sound card · demos"
            Jam.cardIn -> Amber to "Sound card in · starting"
            else -> Amber to "No sound card · demos"
        }
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).drawBehind { drawCircle(dot) })
            Spacer(Modifier.width(8.dp))
            Say(words, 13.sp, color = Soft, font = Heavy)
        }
}

/** The Dojo's name; while the note from the day before rings on the bass beside it, under it which, and from when. */
@Composable
private fun LeftOn() {
    val l = DojoNav.left
    val rings = l != null && com.lumera.app.jam.JamEcho.pluck > 0L
    var said by remember { mutableStateOf("") }
    if (l != null) said = if (l.second == 1) "Yesterday’s ${Theory.pcName(l.first)} rings on" else "${Theory.pcName(l.first)} from ${l.second} days ago"
    val a by animateFloatAsState(if (rings) 1f else 0f, tween(if (rings) 250 else 900), label = "DojoLeft")
    Box {
        Say("Bass Dojo", 28.sp, Modifier.graphicsLayer { translationY = -8.dp.toPx() * a }, font = Display)
        // (it takes no room of its own: the belt beside it stood aside for it)
        if (a > 0.01f) Say(said, 12.sp, Modifier.align(Alignment.BottomStart).graphicsLayer { alpha = a }.layout { m, c ->
            val p = m.measure(androidx.compose.ui.unit.Constraints(maxHeight = c.maxHeight))
            layout(0, 0) { p.place(1.dp.roundToPx(), -7.dp.roundToPx()) }
        }, color = Soft)
    }
}

/** The belt with its bar to the next one. */
@Composable
private fun BeltNow() {
    val belt = DojoProgress.belt()
    val next = DojoProgress.nextBelt()
    Row(verticalAlignment = Alignment.CenterVertically) {
        BeltKnot(belt.color, Modifier.size(width = 52.dp, height = 24.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Say(belt.name, 14.sp, font = Heavy)
            Row(verticalAlignment = Alignment.CenterVertically) {
                val v = if (next == null) 1f else (DojoProgress.xp - belt.from).toFloat() / (next.from - belt.from)
                val p by animateFloatAsState(v, tween(900), label = "DojoHomeBelt")
                Box(Modifier.width(96.dp).height(6.dp).drawBehind { bar(p, if ((belt.color.red + belt.color.green + belt.color.blue) / 3f > 0.25f) belt.color else Cyan) })
                Spacer(Modifier.width(8.dp))
                // (the way on, in words: what the next belt takes)
                Say(if (next == null) "Every belt is yours" else if (next.from - DojoProgress.xp <= GOOD_LESSON) "Almost ${next.name}" else "${next.name} next", 12.sp, color = Soft, font = Heavy)
            }
        }
    }
}

/** The three ways in, one press each, and beside them the days in a row and today's lessons. */
@Composable
private fun DoorLine(go: Pair<Skill, Int>?, focus: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (go != null) {
            Door("Play", focus == DojoNav.CONTINUE, 0, 164.dp, { PlaySign() })
            Spacer(Modifier.width(12.dp))
        }
        Door("Your songs", focus == DojoNav.SONGS, DojoNav.SONGS_STRING, 212.dp, { SongsSign() })
        Spacer(Modifier.width(12.dp))
        val t = OtherPlayer.take
        Door(if (t == null) "Other player" else OtherPlayer.who(t), focus == DojoNav.OTHER, DojoNav.OTHER_STRING, 216.dp, { DuetMark(Modifier.size(width = 34.dp, height = 40.dp)) }) {
            // (somebody waits: a light, its words are at the head of the page)
            if (OtherPlayer.waits()) Box(Modifier.size(8.dp).drawBehind { drawCircle(Pale) })
        }
        Spacer(Modifier.weight(1f))
        // (nothing yet: one invitation, today's ring with a string at rest in it, not two zeros side by side)
        if (DojoProgress.streak == 0 && DojoProgress.today == 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).drawBehind {
                    ring(center, size.minDimension / 2f - 3.dp.toPx(), 4.dp.toPx(), 0f, Mint)
                    ringing(0)
                })
                Spacer(Modifier.width(9.dp))
                Column {
                    Say("Today · 0 of ${DojoProgress.DAILY_GOAL}", 13.sp, font = Heavy)
                    Say("One lesson starts a streak", 12.sp, color = accentOf(false), font = Heavy)
                }
            }
            return@Row
        }
        // (the day's ring and the days in a row, in one: three doors stand beside it now)
        val done = DojoProgress.today >= DojoProgress.DAILY_GOAL
        val v = (DojoProgress.today.toFloat() / DojoProgress.DAILY_GOAL).coerceAtMost(1f)
        Box(Modifier.size(40.dp).drawBehind {
            ring(center, size.minDimension / 2f - 3.dp.toPx(), 4.dp.toPx(), v, Mint)
            ringing(DojoProgress.streak)
        })
        Spacer(Modifier.width(9.dp))
        Column {
            Say(if (done) "Goal done" else "Today · ${DojoProgress.today} of ${DojoProgress.DAILY_GOAL}", 13.sp, font = Heavy, color = if (done) Mint else Color.White)
            Say(if (DojoProgress.streak == 0) "One lesson starts a streak" else if (DojoProgress.streak == 1) "1 day in a row" else "${DojoProgress.streak} days in a row", 12.sp, color = accentOf(false), font = Heavy)
        }
    }
}

/** The days in a row as a string that is kept ringing: it swings wider for each day, up to a week. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.ringing(days: Int) {
    val c = accentOf(false)
    val x0 = 9.dp.toPx(); val x1 = size.width - x0; val y = size.height / 2f
    val wide = (if (days <= 0) 0f else 3f + 1.1f * days.coerceAtMost(7)).dp.toPx()
    if (wide > 0f) {
        val p = androidx.compose.ui.graphics.Path().apply { moveTo(x0, y); quadraticTo(size.width / 2f, y - wide * 2f, x1, y); quadraticTo(size.width / 2f, y + wide * 2f, x0, y); close() }
        drawPath(p, c.copy(alpha = 0.28f))
        drawPath(p, c.copy(alpha = 0.9f), style = Stroke(1.3.dp.toPx()))
    }
    drawLine(if (wide > 0f) Color.White else c.copy(alpha = 0.8f), Offset(x0, y), Offset(x1, y), (if (wide > 0f) 1.3f else 2f).dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
    for (x in floatArrayOf(x0, x1)) drawCircle(Color.White, 1.7.dp.toPx(), Offset(x, y))
}

/** A small padlock, before the words that say what opens a locked skill or level. */
@Composable
private fun Padlock(c: Color) {
    Box(Modifier.size(10.dp, 12.dp).drawBehind {
        val u = 1.dp.toPx()
        drawArc(c, 180f, 180f, false, Offset(2f * u, 0.5f * u), Size(size.width - 4f * u, 8f * u), style = Stroke(1.5f * u))
        drawRoundRect(c, Offset(0f, 4.5f * u), Size(size.width, size.height - 4.5f * u), CornerRadius(2f * u))
    })
}

/** The number keys pick the bass sound anywhere in the Dojo. */
internal fun soundKeys() = "1–${Jam.modes.size.coerceAtLeast(8)}" to "Sound" + (Jam.current?.let { " · ${it.name}" } ?: "")

// ==================================================================== a skill's levels

@Composable
internal fun LevelsScreen(s: Skill) {
    DojoProgress.version
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(s.color)
        Row(Modifier.fillMaxSize().padding(horizontal = SIDE, vertical = 36.dp)) {
            // the skill, large
            Column(Modifier.width(330.dp)) {
                Box(Modifier.size(120.dp).drawBehind {
                    drawCircle(s.color.copy(alpha = 0.14f))
                    drawCircle(s.color.copy(alpha = 0.4f), style = Stroke(2.dp.toPx()))
                    skillMark(s.id, s.color)
                })
                Spacer(Modifier.height(18.dp))
                Say(s.name, 38.sp, font = Display, glow = s.color)
                Say(s.line, 16.sp, color = Soft)
                Spacer(Modifier.height(18.dp))
                val stars = DojoProgress.starsOf(s)
                // the skill's pearls: one, the count, a bar filling to all of them
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pearls(1, Modifier.width(22.dp).height(22.dp), of = 1)
                    Spacer(Modifier.width(10.dp))
                    Say("$stars / ${s.levels.size * 3} pearls", 16.sp, color = PearlTone, font = Heavy)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(220.dp).height(6.dp).drawBehind { bar(stars / (s.levels.size * 3f).coerceAtLeast(1f), PearlTone) })
                Spacer(Modifier.height(14.dp))
                val lv = s.levels.getOrNull(DojoNav.levelFocus)
                // what the level's pearls take (the column under the bar stood empty, rounds 15 and 16)
                if (lv != null) {
                    val groove = lv.game is Game.Groove || lv.game is Game.Roots
                    val at = if (groove) listOf(55, 75, 90) else listOf(60, 80, 95)
                    val got = DojoProgress.stars(s.id, DojoNav.levelFocus)
                    Say("LEVEL ${DojoNav.levelFocus + 1} · PEARLS", 11.sp, color = s.color, font = Heavy, spacing = 2.sp)
                    Spacer(Modifier.height(6.dp))
                    for (k in 1..3) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(22.dp)) {
                        Pearls(if (k <= got) k else 0, Modifier.width((16 * k + 3 * (k - 1)).dp).height(16.dp), of = k)
                        Spacer(Modifier.width((72 - 16 * k - 3 * (k - 1)).dp))
                        Say("${at[k - 1]}% accuracy", 13.sp, color = if (k <= got) Color.White else Soft, font = Heavy)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                lv?.tip?.let { Say(it, 13.sp, color = Soft, lines = 3) }
                Spacer(Modifier.weight(1f))
                // (the pegs say E♭ and the lessons say E: that both are meant, said once where a lesson is chosen)
                if (com.lumera.app.jam.MyAxe.down(false) > 0) { Say("Written as E A D G, sounds ${com.lumera.app.jam.MyAxe.bass.tune.label.lowercase().removeSuffix(" down")} lower", 13.sp, color = Soft); Spacer(Modifier.height(8.dp)) }
                DojoKeys("OK" to "Play", "Back" to "Dojo")
            }
            Spacer(Modifier.width(30.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // (a long list scrolls by keeping the focused row in view: eight rows fit)
                val first = (DojoNav.levelFocus - 6).coerceAtLeast(0)
                s.levels.forEachIndexed { i, lv -> if (i >= first && i < first + 8) LevelRow(s, i, lv, DojoNav.levelFocus == i, if (s.levels.size > 7) 50.dp else 54.dp) }
                // (a short list leaves the lower half free: the focused level's preview there, what
                // it asks of the hands, drawn)
                val lv = s.levels.getOrNull(DojoNav.levelFocus)
                if (s.levels.size <= 5 && lv != null) {
                    // (right under the list: at the screen's foot it read as apart from it)
                    Spacer(Modifier.height(10.dp))
                    LevelPreview(s, DojoNav.levelFocus, lv)
                }
            }
        }
    }
}

/**
 * What a level asks, drawn: for the neck's games a small neck with its strings and frets lit, for
 * the grooves the bar's hits on four beats, for the rest its notes or chords in words.
 */
@Composable
private fun LevelPreview(s: Skill, i: Int, lv: Level) {
    val g = lv.game
    val words = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = remember { HashMap<String, androidx.compose.ui.text.TextLayoutResult>() }
    Column(
        Modifier.fillMaxWidth()
            // (nearly solid: the floor's grid ran through the neck's frets, round 16)
            .drawBehind {
                drawRoundRect(Night.copy(alpha = 0.92f), cornerRadius = CornerRadius(18.dp.toPx()))
                drawRoundRect(Color.White.copy(alpha = 0.07f), cornerRadius = CornerRadius(18.dp.toPx()))
            }
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        val (strings, frets) = when (g) {
            is Game.Fret -> Neck.of(g.strings) to g.frets
            is Game.Neck -> g.strings.let { if (g.all) Neck.all.toList() else it } to 0..Theory.FRETS
            else -> null to null
        }
        val all = (g as? Game.Fret)?.naturals == false || (g as? Game.Neck)?.all == true
        val spots = if (strings == null || frets == null) emptyList() else strings.flatMap { st -> frets.filter { f -> all || Theory.pc(Theory.openOf(st) + f) in setOf(0, 2, 4, 5, 7, 9, 11) }.map { st to it } }
        val weak = remember(spots, DojoProgress.version) { DojoProgress.weakest(spots) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Say(if (spots.isEmpty()) "LEVEL ${i + 1} · WHAT YOU PLAY" else "YOUR NECK", 11.sp, color = s.color, font = Heavy, spacing = 2.sp)
            Spacer(Modifier.weight(1f))
            if (spots.isNotEmpty()) {
                if (weak != null) Say("Weakest: ${Theory.pcName(Theory.openOf(weak.first) + weak.second)} on the ${Theory.stringOf(weak.first)} string", 12.sp, color = Pink, font = Heavy)
                else Say("${spots.count { DojoProgress.knows(it.first, it.second) >= 2 }} of ${spots.size} places known", 12.sp, color = Soft, font = Heavy)
            }
        }
        Spacer(Modifier.height(10.dp))
        val hits = when (g) {
            is Game.Groove -> Theory.RHYTHMS[g.pattern]
            is Game.Roots -> g.hits
            else -> null
        }
        val board = com.lumera.app.jam.MyAxe.bass.board
        when {
            strings != null && frets != null -> Column { Box(Modifier.fillMaxWidth().height(if (Neck.count > 4) 80.dp else 70.dp).drawBehind {
                val left = 22.dp.toPx()
                val fw = (size.width - left) / (Theory.FRETS + 1)
                fun y(st: Int) = size.height - 8.dp.toPx() - (st - Neck.low) * (size.height - 16.dp.toPx()) / (Neck.count - 1f)
                // (the player's own neck's wood)
                drawRoundRect(Brush.verticalGradient(listOf(board.top, board.foot)), Offset(left, 0f), Size(size.width - left, size.height), CornerRadius(8.dp.toPx()))
                // the frets the level uses, a lighter band (the skill's colour on wood came out grey)
                drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(left + frets.first * fw, 0f), Size((frets.last - frets.first + 1) * fw, size.height), CornerRadius(8.dp.toPx()))
                for (f in 0..Theory.FRETS + 1) drawLine(Color.White.copy(alpha = if (f == 1) 0.45f else 0.12f), Offset(left + f * fw, 4.dp.toPx()), Offset(left + f * fw, size.height - 4.dp.toPx()), (if (f == 1) 3f else 1f).dp.toPx())
                for (st in Neck.all) {
                    val on = st in strings
                    drawLine(Color.White.copy(alpha = if (on) 0.4f else 0.16f), Offset(left, y(st)), Offset(size.width, y(st)), 1.5.dp.toPx())
                }
                // the very notes it asks for, as the lesson rings them (four thick lines said
                // "everything" and showed nothing to learn, round 16)
                // (five strings lie closer: smaller dots, or they stand as columns)
                val dot = (if (Neck.count > 4) 4.6f else 6f).dp.toPx()
                for (st in strings) for (f in frets) {
                    if (!all && Theory.pc(Theory.openOf(st) + f) !in setOf(0, 2, 4, 5, 7, 9, 11)) continue
                    val c = Offset(left + (f + 0.5f) * fw, y(st))
                    drawCircle(Night, dot, c)
                    // (how well the player knows the place: a ring, half lit, solid, and gold once it comes quickly)
                    val k = DojoProgress.knows(st, f)
                    val col = if (k == 3) Gold else s.color
                    if (k > 0) drawCircle(col.copy(alpha = if (k == 1) 0.4f else 1f), dot, c)
                    drawCircle(col.copy(alpha = if (k == 0) 0.55f else 1f), dot, c, style = Stroke(1.5.dp.toPx()))
                    if (weak == (st to f)) drawCircle(Pink, dot + 2.8.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                }
            }) {
                Column(Modifier.height(if (Neck.count > 4) 80.dp else 70.dp).padding(vertical = 2.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    for (st in Neck.all.reversed()) Say(Theory.letterOf(st), if (Neck.low < 0) 9.5.sp else 11.sp, color = if (st in strings) Color.White else Faint, font = Heavy)
                }
            }
            // the fret numbers under it, the level's own range brighter
            Row(Modifier.fillMaxWidth().padding(start = 22.dp, top = 4.dp)) {
                for (f in 0..Theory.FRETS) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (f in setOf(0, 3, 5, 7, 9, 12) || f == frets.first || f == frets.last) Say("$f", 11.sp, font = Heavy, color = if (f in frets) Color.White else Faint)
                }
            }
            // (what the dots say, learnt from here on without asking)
            Spacer(Modifier.height(8.dp))
            NeckKey(s.color)
            }
            hits != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                // one bar: four beats, the hits on them (and between them) as the lane draws them
                Box(Modifier.weight(1f).height(44.dp).drawBehind {
                    val cy = size.height / 2f
                    drawRoundRect(Color.White.copy(alpha = 0.06f), Offset(0f, cy - 18.dp.toPx()), Size(size.width, 36.dp.toPx()), CornerRadius(18.dp.toPx()))
                    val pad = 22.dp.toPx()
                    val bw = (size.width - 2 * pad) / 4f
                    for (b in 0..4) drawLine(Color.White.copy(alpha = if (b % 4 == 0) 0.35f else 0.15f), Offset(pad + b * bw, cy - 14.dp.toPx()), Offset(pad + b * bw, cy + 14.dp.toPx()), 1.5.dp.toPx())
                    // (each with its count, as the lane writes it)
                    for (h in hits) {
                        val c = Offset(pad + h * bw, cy)
                        drawCircle(Night, 12.dp.toPx(), c)
                        drawCircle(s.color.copy(alpha = 0.3f), 12.dp.toPx(), c)
                        drawCircle(s.color, 12.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                        val n = Theory.countOf(h)
                        val tl = laid.getOrPut(n) { words.measure(n, androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 12.sp, fontFamily = Heavy)) }
                        drawText(tl, topLeft = Offset(c.x - tl.size.width / 2f, c.y - tl.size.height / 2f))
                    }
                })
                Spacer(Modifier.width(16.dp))
                val bpm = when (g) { is Game.Groove -> g.bpm; is Game.Roots -> g.bpm; else -> 0f }
                Say("${bpm.toInt()} BPM", 16.sp, font = Heavy)
            }
            else -> Say(
                when (g) {
                    is Game.Pattern -> (g.scales ?: g.chords ?: emptyList()).joinToString(" · ") { it.replaceFirstChar { c -> c.uppercase() } }
                    is Game.EarBass -> "Roots ${g.degs.joinToString(" ")} · in ${g.keys.joinToString(", ")}"
                    is Game.Echo -> "${g.len} notes · from ${g.pool.joinToString(" ")}"
                    else -> lv.goal
                },
                15.sp, font = Heavy, lines = 2
            )
        }
    }
}

/** The neck map's dots, and what each one says of the player. */
@Composable
private fun NeckKey(color: Color) {
    Row(Modifier.fillMaxWidth().padding(start = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("not yet" to 0, "found" to 1, "known" to 2, "quick" to 3).forEach { (word, k) ->
            val c = if (k == 3) Gold else color
            Box(Modifier.size(9.dp).drawBehind {
                if (k > 0) drawCircle(c.copy(alpha = if (k == 1) 0.4f else 1f))
                drawCircle(c.copy(alpha = if (k == 0) 0.55f else 1f), size.minDimension / 2f - 0.7.dp.toPx(), style = Stroke(1.4.dp.toPx()))
            })
            Spacer(Modifier.width(6.dp))
            Say(word, 11.sp, color = Soft)
            Spacer(Modifier.width(16.dp))
        }
    }
}

@Composable
private fun LevelRow(s: Skill, i: Int, lv: Level, focused: Boolean, tall: androidx.compose.ui.unit.Dp = 54.dp) {
    val open = DojoProgress.levelOpen(s, i)
    val stars = DojoProgress.stars(s.id, i)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 1f, stiffness = 700f), label = "DojoLevel")
    val ink = lerp(Color.White, Ink, lit)
    Row(
        Modifier
            .fillMaxWidth()
            .height(tall)
            .gives(DojoNav.give, focused)
            .graphicsLayer {
                val k = 1f + 0.025f * lit; scaleX = k; scaleY = k; alpha = if (open) 1f else 0.66f + 0.2f * lit
                // (grows inwards from the list's right edge: it ran past the safe edge, round 10)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.85f, 0.5f)
            }
            .drawBehind {
                drawRoundRect(lerp(Color.White.copy(alpha = 0.06f), Color.White, lit), cornerRadius = CornerRadius(16.dp.toPx()))
            }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).drawBehind {
            drawCircle(if (stars > 0) s.color.copy(alpha = if (lit > 0.5f) 1f else 0.3f) else lerp(Color.White.copy(alpha = 0.1f), Ink.copy(alpha = 0.12f), lit))
        }, contentAlignment = Alignment.Center) {
            // (a locked level keeps its number, dimmed: "–" read as no level at all)
            Say("${i + 1}", 14.sp, font = Heavy, color = (if (stars > 0 && lit > 0.5f) Ink else ink).copy(alpha = if (open) 1f else 0.5f), align = TextAlign.Center)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Say(lv.name, 16.sp, font = Heavy, color = ink)
            if (open) Say(lv.goal, 12.sp, color = lerp(Soft, Ink.copy(alpha = 0.6f), lit))
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Padlock(lerp(Soft, Ink.copy(alpha = 0.6f), lit))
                Spacer(Modifier.width(6.dp))
                Say("Win a pearl in level $i first", 12.sp, color = lerp(Soft, Ink.copy(alpha = 0.6f), lit))
            }
        }
        Pearls(stars, Modifier.width(70.dp).height(18.dp), onPlate = lit)
    }
}

/** What one lesson played well takes the belt forward by. */
internal const val GOOD_LESSON = 140
