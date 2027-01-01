package com.lumera.app.dojo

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
    val onGo = focus == DojoNav.CONTINUE && go != null
    val onBass = focus == DojoNav.BASS
    val onOther = focus == DojoNav.OTHER
    val focused = if ((onGo || onBass || onOther) && go != null) go.first else skills.getOrNull(focus) ?: skills[0]
    DojoProgress.version
    Box(Modifier.fillMaxSize()) {
        // (where the Dojo opens it wears the player's own colour: every page does, the bass page says;
        // along the skills it takes each one's)
        DojoBackdrop(if (onBass || onGo || onOther) com.lumera.app.jam.accentOf(false) else focused.color)
        // (all of it on a 540 dp screen: two rows of five cards and the line under them)
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp)) {
            // (with a bass in, an open string plays one of the two: the low E goes on with the lessons)
            val doors = if (go != null) listOf(DojoNav.CONTINUE, DojoNav.OTHER) else listOf(DojoNav.OTHER)
            LetRingLoop(Unit, doors.size, { DojoNav.homeFocus = doors[it] }) { i ->
                val dojo = DojoActivity.current
                if (doors[i] == DojoNav.CONTINUE) go?.let { dojo?.play(it.first, it.second) } else dojo?.other()
            }
            TopLine(onBass)
            Spacer(Modifier.height(11.dp))
            DoorLine(go, onGo, onOther)
            // (the note from the day before, on a string across the whole page: on the small bass alone
            // it was hardly seen, round 22)
            com.lumera.app.jam.EchoLine(com.lumera.app.jam.accentOf(false), Modifier.fillMaxWidth().height(18.dp))
            // the skills: five over four
            // (one string through the skills, in their order, lit as far as the player has come, round 17)
            val reached = skills.indexOfLast { s -> s.levels.indices.any { DojoProgress.stars(s.id, it) > 0 } }
            val along by animateFloatAsState((reached + 1).toFloat(), tween(900, easing = FastOutSlowInEasing), label = "DojoWay")
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.drawBehind {
                val gap = 14.dp.toPx()
                val cw = (size.width - 4 * gap) / 5f
                val ch = (size.height - gap) / 2f
                for (i in skills.indices) {
                    if (i % 5 == 4 || i == skills.lastIndex) continue
                    val x = (i % 5) * (cw + gap) + cw
                    val y = (i / 5) * (ch + gap) + ch / 2f
                    val lit = (along - i).coerceIn(0f, 1f)
                    drawLine(Color.White.copy(alpha = 0.16f), Offset(x, y), Offset(x + gap, y), 2.dp.toPx())
                    if (lit > 0f) {
                        drawLine(skills[i].color.copy(alpha = 0.35f), Offset(x, y), Offset(x + gap * lit, y), 7.dp.toPx())
                        drawLine(lerp(skills[i].color, Color.White, 0.4f), Offset(x, y), Offset(x + gap * lit, y), 2.dp.toPx())
                    }
                }
            }) {
                skills.chunked(5).forEachIndexed { row, line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        line.forEachIndexed { col, s -> SkillCard(s, row * 5 + col == focus, col) }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            if (onBass) OwnBassLine() else if (onOther) OtherLine() else if (onGo) ContinueLine(go!!.first, go.second) else FocusLine(focused)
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
        Spacer(Modifier.width(28.dp))
        BeltNow()
        Spacer(Modifier.weight(1f))
        val (dot, words) = when {
            Jam.live && !Jam.simulated -> Mint to "${Jam.route?.inName ?: "Sound card"} · live"
            // (the demo bass playing or not yet: the same words, its dot says which)
            Jam.live -> Amber to "No sound card · demos"
            Jam.cardIn -> Amber to "Sound card in · starting"
            else -> Amber to "No sound card · demos"
        }
        Box(Modifier.drawBehind { drawRoundRect(dot.copy(alpha = 0.14f), cornerRadius = CornerRadius(size.height / 2)) }.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).drawBehind { drawCircle(dot) })
                Spacer(Modifier.width(7.dp))
                Say(words, 12.sp, color = Color.White, font = Heavy)
            }
        }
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
                Say(if (next != null) "${(next.from - DojoProgress.xp).coerceAtLeast(0)} XP to ${next.name}" else "${DojoProgress.xp} XP", 12.sp, color = Soft, font = Heavy)
            }
        }
    }
}

/**
 * What to play now, the two of one size: Continue (the next lesson, one press away: where the Dojo
 * opens) and the other player. Beside them the days in a row and today's lessons.
 */
@Composable
private fun DoorLine(go: Pair<Skill, Int>?, onGo: Boolean, onOther: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (go != null) {
            ContinueCard(go.first, go.second, onGo)
            Spacer(Modifier.width(18.dp))
        }
        OtherCard(onOther, Modifier.width(292.dp))
        Spacer(Modifier.weight(1f))
        // (no streak yet: one invitation, today's ring with the flame in it, not two zeros side by side)
        if (DojoProgress.streak == 0 && DojoProgress.today == 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).drawBehind {
                    ring(center, size.minDimension / 2f - 3.dp.toPx(), 4.dp.toPx(), 0f, Mint)
                    // (the flame inside the ring, smaller: the box's middle, 9 dp in from each side)
                    inset(10.dp.toPx()) { flame(Amber) }
                })
                Spacer(Modifier.width(9.dp))
                Column {
                    Say("Today · 0 of ${DojoProgress.DAILY_GOAL}", 13.sp, font = Heavy)
                    Say("one lesson starts a streak", 12.sp, color = Amber, font = Heavy)
                }
            }
            return@Row
        }
        // the streak: a flame and the days
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).drawBehind { flame(if (DojoProgress.streak > 0) Amber else Amber.copy(alpha = 0.45f)) })
            Spacer(Modifier.width(6.dp))
            if (DojoProgress.streak == 0) Column {
                Say("Keep it going", 13.sp, font = Heavy, color = Amber)
                Say("a streak starts today", 12.sp, color = Soft)
            } else Column {
                Say("${DojoProgress.streak}", 18.sp, font = Heavy, color = Amber)
                Say(if (DojoProgress.streak == 1) "day in a row" else "days in a row", 12.sp, color = Soft)
            }
        }
        Spacer(Modifier.width(20.dp))
        // today's goal: three lessons, the ring filling with each
        Row(verticalAlignment = Alignment.CenterVertically) {
            val done = DojoProgress.today >= DojoProgress.DAILY_GOAL
            val v = (DojoProgress.today.toFloat() / DojoProgress.DAILY_GOAL).coerceAtMost(1f)
            Box(Modifier.size(36.dp).drawBehind { ring(center, size.minDimension / 2f - 3.dp.toPx(), 4.dp.toPx(), v, Mint) }, contentAlignment = Alignment.Center) {
                Say("${DojoProgress.today.coerceAtMost(9)}", 13.sp, font = Heavy)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Say(if (done) "Goal done" else "Today", 12.sp, font = Heavy, color = if (done) Mint else Color.White)
                Say("of ${DojoProgress.DAILY_GOAL} lessons", 12.sp, color = Soft)
            }
        }
    }
}

/**
 * The next lesson as a card: a play button in the skill's colour, what it is. In focus it lights
 * like a skill card (its colour round it, a little larger), and OK plays it straight away.
 */
@Composable
private fun ContinueCard(s: Skill, level: Int, focused: Boolean) {
    val own = com.lumera.app.jam.accentOf(false)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "DojoGo")
    Row(
        Modifier
            .width(292.dp)
            .height(58.dp)
            .gives(DojoNav.give, focused)
            .graphicsLayer { val k = 1f + 0.03f * lit; scaleX = k; scaleY = k }
            .drawBehind {
                val r = CornerRadius(20.dp.toPx())
                // (quiet out of focus, a hairline and a faint tint, its colour kept in the play disc:
                // a saturated rim competed with the tile in focus, round 15)
                drawRoundRect(Brush.horizontalGradient(listOf(lerp(Color(0xFF16223D), own, 0.08f + 0.34f * lit), Color(0xFF0A1226))), cornerRadius = r)
                ringFill(LetRing.fillOf(0), own.copy(alpha = 0.55f), r.x)
                drawRoundRect(Color.White.copy(alpha = 0.16f * (1f - lit)), cornerRadius = r, style = Stroke(1.dp.toPx()))
                focusRim(lit, r.x)
            }
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // the play button: a disc in the skill's colour, its triangle in ink
        Box(Modifier.size(38.dp).drawBehind {
            drawCircle(own)
            val w = size.width
            val tri = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.4f, w * 0.29f); lineTo(w * 0.73f, w * 0.5f); lineTo(w * 0.4f, w * 0.71f); close()
            }
            drawPath(tri, Ink)
        })
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Say("CONTINUE · ${s.name.uppercase()}", 11.sp, color = lerp(own, Color.White, if (LetRing.fillOf(0) > 0f) 0.85f else 0.25f * lit), font = Heavy, spacing = 1.5.sp)
            Say("${level + 1} · ${s.levels[level].name}", 16.sp, font = Heavy)
        }
        LetRing.string(0)?.let { StringTag(it, LetRing.fillOf(0)); Spacer(Modifier.width(7.dp)) }
    }
}

/** Under the skills while Continue is in focus: the lesson it plays. */
@Composable
private fun ContinueLine(s: Skill, level: Int) {
    val l = s.levels[level]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(34.dp).drawBehind { drawRoundRect(com.lumera.app.jam.accentOf(false), cornerRadius = CornerRadius(2.dp.toPx())) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(l.goal, 16.sp, font = Heavy)
            // (what the next star takes: the card itself says the level, round 17)
            val got = DojoProgress.stars(s.id, level)
            val at = if (l.game is Game.Groove || l.game is Game.Roots) listOf(55, 75, 90) else listOf(60, 80, 95)
            Say("${listOf("First", "Second", "Third")[got.coerceIn(0, 2)]} star at ${at[got.coerceIn(0, 2)]}% accuracy", 13.sp, color = Soft)
        }
        RingHint(of = 0)
        DojoKeys("OK" to "Play", soundKeys())
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.flame(c: Color) {
    val w = size.width
    val h = size.height
    val p = androidx.compose.ui.graphics.Path().apply {
        moveTo(w * 0.5f, h * 0.05f)
        cubicTo(w * 0.62f, h * 0.3f, w * 0.88f, h * 0.45f, w * 0.85f, h * 0.68f)
        cubicTo(w * 0.82f, h * 0.9f, w * 0.65f, h * 0.98f, w * 0.5f, h * 0.98f)
        cubicTo(w * 0.32f, h * 0.98f, w * 0.15f, h * 0.88f, w * 0.15f, h * 0.66f)
        cubicTo(w * 0.15f, h * 0.48f, w * 0.3f, h * 0.4f, w * 0.34f, h * 0.24f)
        cubicTo(w * 0.42f, h * 0.34f, w * 0.44f, h * 0.42f, w * 0.44f, h * 0.5f)
        cubicTo(w * 0.52f, h * 0.38f, w * 0.52f, h * 0.2f, w * 0.5f, h * 0.05f)
        close()
    }
    drawPath(p, c.copy(alpha = 0.25f))
    drawPath(p, c, style = Stroke(2.dp.toPx()))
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

/** One skill: its mark, name, stars and how far, lit in its colour in focus; dim and locked until opened. */
@Composable
private fun SkillCard(s: Skill, focused: Boolean, col: Int = 2) {
    val open = s.id == "tune" || DojoProgress.open(s)
    val lit by animateFloatAsState(if (focused) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "DojoCard")
    val stars = DojoProgress.starsOf(s)
    val max = s.levels.size * 3
    Box(
        Modifier
            // (five and their gaps are the page's width: tiles, chip and hint end on one line, round 16)
            .size(161.6.dp, 136.dp)
            .gives(DojoNav.give, focused)
            .graphicsLayer {
                val k = 1f + (if (col == 0 || col == 4) 0.05f else 0.07f) * lit; scaleX = k; scaleY = k; alpha = if (open) 1f else 0.55f + 0.3f * lit
                // (the edge columns grow inwards, a little less: the last one's focus ran past the
                // TV's safe edge, round 9, then touched its neighbour, round 10)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(when (col) { 0 -> 0.25f; 4 -> 0.75f; else -> 0.5f }, 0.5f)
            }
            .drawBehind {
                val r = CornerRadius(22.dp.toPx())
                drawRoundRect(Brush.verticalGradient(listOf(lerp(Color(0xFF16223D), s.color.copy(alpha = 1f), 0.18f * lit + 0.05f), Color(0xFF0A1226))), cornerRadius = r)
                drawRoundRect(Color.White.copy(alpha = 0.12f * (1f - lit)), cornerRadius = r, style = Stroke(1.5.dp.toPx()))
                focusRim(lit, r.x)
            }
            .padding(14.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.size(52.dp).drawBehind {
                drawCircle(s.color.copy(alpha = 0.12f + 0.1f * lit))
                skillMark(s.id, if (open) s.color else Faint)
            })
            Spacer(Modifier.weight(1f))
            Say(s.name, 16.sp, font = Heavy)
            Spacer(Modifier.height(3.dp))
            // (one height for every line under the name: the names stood at two heights, round 16)
            Box(Modifier.fillMaxWidth().height(18.dp), contentAlignment = Alignment.CenterStart) {
            if (s.id == "tune") Say("Before you play", 12.sp, color = Soft)
            else if (s.id == "sync") {
                val ms = DojoProgress.syncMs(DojoSync.kindNow())
                Say(if (ms != null) "${DojoSync.outLabel()} · ${DojoSync.msText(ms)}" else "Once for each output", 12.sp, color = if (ms != null) s.color else Soft, font = if (ms != null) Heavy else Text)
            }
            // (what opens it, short: the skill it waits on)
            else if (!open) Row(verticalAlignment = Alignment.CenterVertically) {
                // (a padlock: locked said at a glance, not only in words)
                Padlock(Soft)
                Spacer(Modifier.width(6.dp))
                Say("After " + s.needs.joinToString(" and ") { (id, _) -> DojoData.skill(id).name }, 12.sp, color = Soft)
            }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).drawBehind { star(center, size.minDimension / 2f, if (stars > 0) Gold else null, if (stars > 0) Gold else Faint, 1.dp.toPx()) })
                Spacer(Modifier.width(5.dp))
                Say("$stars / $max", 11.sp, color = if (stars > 0) Gold else Soft, font = Heavy)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).height(4.dp).drawBehind { bar(stars / max.toFloat(), s.color) })
            }
            }
        }
    }
}

/** The number keys pick the bass sound anywhere in the Dojo. */
internal fun soundKeys() = "1–${Jam.modes.size.coerceAtLeast(8)}" to "Sound" + (Jam.current?.let { " · ${it.name}" } ?: "")

/** Under the skills: what OK does on the one in focus. */
@Composable
private fun FocusLine(s: Skill) {
    val open = s.id == "tune" || DojoProgress.open(s)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(34.dp).drawBehind { drawRoundRect(s.color, cornerRadius = CornerRadius(2.dp.toPx())) })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Say(s.line, 16.sp, font = Heavy)
            val next = if (s.levels.isEmpty()) null else s.levels[DojoProgress.next(s)]
            Say(
                when {
                    s.id == "tune" -> "Every string within 4 cents"
                    s.id == "sync" -> "Pluck on eight clicks: what you play through is timed from your ears"
                    !open -> "Opens once you have a star in " + s.needs.joinToString(" and ") { (id, l) -> "${DojoData.skill(id).name} · ${DojoData.skill(id).levels[l].name}" }
                    next != null -> "Next: ${next.name} · ${next.goal}"
                    else -> ""
                },
                13.sp, color = if (open) Soft else Amber
            )
        }
        DojoKeys(*(if (open) arrayOf("OK" to if (s.id == "tune" || s.id == "sync") "Start" else "Open", soundKeys()) else arrayOf(soundKeys())))
    }
}

// ==================================================================== a skill's levels

@Composable
internal fun LevelsScreen(s: Skill) {
    DojoProgress.version
    Box(Modifier.fillMaxSize()) {
        DojoBackdrop(s.color)
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 36.dp)) {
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
                // the skill's stars: one gold star, the count, a bar filling to all of them
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Stars(1, Modifier.width(22.dp).height(22.dp), of = 1)
                    Spacer(Modifier.width(10.dp))
                    Say("$stars / ${s.levels.size * 3} stars", 16.sp, color = Gold, font = Heavy)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(220.dp).height(6.dp).drawBehind { bar(stars / (s.levels.size * 3f).coerceAtLeast(1f), Gold) })
                Spacer(Modifier.height(14.dp))
                val lv = s.levels.getOrNull(DojoNav.levelFocus)
                // what the level's stars take (the column under the bar stood empty, rounds 15 and 16)
                if (lv != null) {
                    val groove = lv.game is Game.Groove || lv.game is Game.Roots
                    val at = if (groove) listOf(55, 75, 90) else listOf(60, 80, 95)
                    val got = DojoProgress.stars(s.id, DojoNav.levelFocus)
                    Say("LEVEL ${DojoNav.levelFocus + 1} · STARS", 11.sp, color = s.color, font = Heavy, spacing = 2.sp)
                    Spacer(Modifier.height(6.dp))
                    for (k in 1..3) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(22.dp)) {
                        Stars(if (k <= got) k else 0, Modifier.width((16 * k + 3 * (k - 1)).dp).height(16.dp), of = k)
                        Spacer(Modifier.width((72 - 16 * k - 3 * (k - 1)).dp))
                        Say("${at[k - 1]}% accuracy", 13.sp, color = if (k <= got) Color.White else Soft, font = Heavy)
                    }
                    Spacer(Modifier.height(12.dp))
                }
                lv?.tip?.let { Say(it, 13.sp, color = Soft, lines = 3) }
                Spacer(Modifier.weight(1f))
                // (the pegs say E♭ and the lessons say E: that both are meant, said once where a lesson is chosen)
                if (com.lumera.app.jam.MyAxe.down(false) > 0) { Say("Written as E A D G, sounds ${com.lumera.app.jam.MyAxe.bass.tune.label.lowercase().removeSuffix(" down")} lower", 13.sp, color = Soft); Spacer(Modifier.height(8.dp)) }
                DojoKeys("OK" to "Play", "Back" to "Skills")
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
                if (stars == 3 && lit < 1f) drawRoundRect(Gold.copy(alpha = 0.5f * (1f - lit)), cornerRadius = CornerRadius(16.dp.toPx()), style = Stroke(1.5.dp.toPx()))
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
                Say("Get a star in level $i first", 12.sp, color = lerp(Soft, Ink.copy(alpha = 0.6f), lit))
            }
        }
        Stars(stars, Modifier.width(70.dp).height(18.dp), onPlate = lit)
    }
}
