package com.lumera.app.launcher

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lumera.app.os.OsAccess
import com.lumera.app.os.WatchMatch
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val Night = Color(0xFF081430)
private val Soft = Color.White.copy(alpha = 0.7f)
private val Cyan = Color(0xFF39C4FF)

/** The colour of a phone by its seat. */
internal fun seatColour(seat: Int): Color = SeatColours[seat % SeatColours.size]

/**
 * The room's hand of cards: where each lies, and which phone turns which. Pure, so it is tested
 * without a screen. A card is known by its rank: 0 is the middle one, taken first, then the ones
 * beside it, out to the ends.
 */
internal object WatchHand {
    const val FEWEST = 5
    const val MOST = 6
    private const val STEP = 0.86f

    /** Where a card lies: its middle from the hand's middle (in card widths), its turn, how far it sinks (in card heights). */
    data class Place(val across: Float, val turn: Float, val sink: Float)

    /** How many cards there are for [phones]: five wait from the start, a sixth comes with the sixth phone. */
    fun cards(phones: Int): Int = phones.coerceIn(FEWEST, MOST)

    /** A card's width when [n] of them fill [room]. */
    fun width(room: Float, n: Int): Float = room / ((n - 1) * STEP + 1f)

    /** The card of [rank] in a hand of [n]. */
    fun place(rank: Int, n: Int): Place {
        val at = (0 until n).sortedWith(compareBy({ abs(it - (n - 1) / 2f) }, { it }))[rank.coerceIn(0, n - 1)]
        val d = at - (n - 1) / 2f
        return Place(d * STEP, d * 4.5f, d * d * 0.018f)
    }

    /**
     * Which seat has which card: a phone keeps the one it turned for as long as it is in the room,
     * a new one takes the first that lies face down. Phones past the sixth have none.
     */
    fun deal(held: Map<Int, Int>, seats: List<Int>): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        seats.forEach { s -> held[s]?.let { out[s] = it } }
        seats.forEach { s ->
            if (s !in out) (0 until MOST).firstOrNull { it !in out.values }?.let { out[s] = it }
        }
        return out
    }

    /** Stars a phone can have in the sky. */
    const val STARS = 9

    /** Where the [k]th yes of [seat] stands in the sky, 0..1 each way: spread evenly, the same every time. */
    fun star(seat: Int, k: Int): Pair<Float, Float> {
        fun part(v: Double) = (v - Math.floor(v)).toFloat()
        return part(0.137 + seat * 0.31 + k * 0.618034) to part(0.41 + seat * 0.27 + k * 0.7548777)
    }
}

/** One yes: from the phone's card up to its place in the sky, where it stays. */
internal class WatchStar(val seat: Int, val k: Int) {
    val up = Animatable(0f)
    val colour = seatColour(seat)
}

/** The sky over the room: a star in the phone's colour for each yes. What was said yes to stays with the phone. */
internal class WatchSky {
    val stars = mutableStateListOf<WatchStar>()
    /** The hand of cards on the screen, and each seat's card in it (its rank). */
    var hand by mutableStateOf(Rect.Zero)
    var dealt by mutableStateOf<Map<Int, Int>>(emptyMap())

    /** Where a star stands: over the room's column, beside the sheet's title. */
    fun home(seat: Int, k: Int, top: Float, bottom: Float): Offset {
        val (x, y) = WatchHand.star(seat, k)
        return Offset(hand.left + hand.width * (0.04f + 0.92f * x), top + (bottom - top) * y)
    }

    /** The top of the card a star rises from. */
    fun card(seat: Int): Offset {
        val n = WatchHand.cards((dealt.values.maxOrNull() ?: 0) + 1)
        val w = WatchHand.width(hand.width, n)
        val place = dealt[seat]?.let { WatchHand.place(it, n) } ?: WatchHand.Place(0f, 0f, 0f)
        return Offset(hand.center.x + place.across * w, hand.top + place.sink * w * CARD_TALL)
    }

    /** How bright a seat's card is just now: a yes leaves it with a flash. */
    fun flash(seat: Int): Float = stars.maxOfOrNull { if (it.seat == seat && it.up.value > 0f) 1f - it.up.value / 0.4f else 0f }?.coerceIn(0f, 1f) ?: 0f
}

private const val CARD_TALL = 1.5f
/** The sky's band: from the top of the sheet to the subtitle. */
private val SkyTop = 26.dp
private val SkyBottom = 84.dp

/** Keeps the sky in step with what the phones have said yes to. */
@Composable
internal fun rememberWatchSky(players: List<WatchMatch.Player>): WatchSky {
    val sky = remember { WatchSky() }
    val scope = rememberCoroutineScope()
    val yeses = players.associate { it.seat to it.liked.coerceAtMost(WatchHand.STARS) }
    LaunchedEffect(yeses) {
        sky.stars.removeAll { it.k >= (yeses[it.seat] ?: 0) }
        yeses.forEach { (seat, n) ->
            for (k in 0 until n) if (sky.stars.none { it.seat == seat && it.k == k }) {
                val star = WatchStar(seat, k)
                sky.stars += star
                scope.launch { if (OsAccess.still) star.up.snapTo(1f) else star.up.animateTo(1f, tween(1150, easing = FastOutSlowInEasing)) }
            }
        }
        if (sky.stars.isNotEmpty()) android.util.Log.i("WatchMatch", "sky: ${sky.stars.size} stars")
    }
    val seats = players.map { it.seat }
    remember(seats) { sky.dealt = WatchHand.deal(sky.dealt, seats) }
    return sky
}

/** The stars and what rises to them, over the whole sheet. Never in the way of a press. */
@Composable
internal fun WatchSkyLight(sky: WatchSky) {
    Canvas(Modifier.fillMaxSize()) {
        if (sky.hand.isEmpty) return@Canvas
        sky.stars.forEach { s ->
            val t = s.up.value
            if (t > 0f) spark(sky.card(s.seat), sky.home(s.seat, s.k, SkyTop.toPx(), SkyBottom.toPx()), t, s.colour, stays = true)
        }
    }
}

private fun way(from: Offset, to: Offset, t: Float): Offset {
    // (up first, then across: a spark lifts off the card before the wind takes it)
    val bend = Offset(from.x + (to.x - from.x) * 0.16f, to.y + (from.y - to.y) * 0.3f)
    val u = 1f - t
    return Offset(u * u * from.x + 2f * u * t * bend.x + t * t * to.x, u * u * from.y + 2f * u * t * bend.y + t * t * to.y)
}

/** A spark [t] of its way: a white-hot head, its colour round it and a tail while it moves. */
private fun DrawScope.spark(from: Offset, to: Offset, t: Float, colour: Color, stays: Boolean) {
    val moving = 1f - t
    if (moving > 0.004f) for (j in 1..14) {
        val back = t - j * 0.02f
        if (back <= 0f) break
        val fade = 1f - j / 15f
        drawCircle(colour.copy(alpha = 0.55f * fade * moving.coerceAtMost(0.5f) * 2f), (3.2.dp.toPx()) * fade, way(from, to, back))
    }
    val at = way(from, to, t)
    val glow = (if (stays) 8f + 12f * moving else 16f).dp.toPx()
    drawCircle(
        Brush.radialGradient(0f to colour.copy(alpha = 0.75f), 0.35f to colour.copy(alpha = 0.26f), 1f to colour.copy(alpha = 0f), center = at, radius = glow),
        glow, at
    )
    drawCircle(lerp(colour, Color.White, 0.78f), (if (stays) 1.7f + 1.8f * moving else 3f).dp.toPx(), at)
}

/**
 * The phones in the room as a hand of cards: five lie face down from the start, and the next one to
 * be taken breathes. A phone that joins turns its card over, in its own colour, and its card says how
 * far it has come.
 */
@Composable
internal fun WatchHandOfCards(players: List<WatchMatch.Player>, pile: Int, sky: WatchSky, width: Dp, waiting: Boolean) {
    val n = WatchHand.cards((sky.dealt.values.maxOrNull() ?: 0) + 1)
    val w = WatchHand.width(width.value, n).dp
    val h = w * CARD_TALL
    val density = LocalDensity.current
    val back = remember(w, density) { with(density) { paintedBack(w.roundToPx(), h.roundToPx(), density) } }
    val held = sky.dealt.entries.associate { (seat, rank) -> rank to seat }
    val next = (0 until n).firstOrNull { it !in held }
    val breath: () -> Float = if (waiting && !OsAccess.still) {
        val b = rememberInfiniteTransition(label = "NextCard").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "NextCard")
        ({ b.value })
    } else ({ 0.5f })
    Box(Modifier.fillMaxWidth().height(handHeight(width, n)).padding(top = HandLift).onGloballyPositioned { sky.hand = it.boundsInRoot() }) {
        for (rank in 0 until n) {
            val place = WatchHand.place(rank, n)
            val across by animateFloatAsState(place.across, tween(420, easing = FastOutSlowInEasing), label = "CardAcross")
            val lean by animateFloatAsState(place.turn, tween(420, easing = FastOutSlowInEasing), label = "CardLean")
            val seat = held[rank]
            RoomCard(
                player = players.firstOrNull { it.seat == seat }, pile = pile, back = back,
                calls = { if (rank == next && waiting) 0.35f + 0.65f * breath() else 0f },
                flash = { seat?.let(sky::flash) ?: 0f },
                modifier = Modifier
                    .zIndex(10f - abs(place.across))
                    .offset(x = width / 2 + w * across - w / 2, y = h * place.sink)
                    .size(w, h)
                    .graphicsLayer { rotationZ = lean; transformOrigin = TransformOrigin(0.5f, 1f) }
            )
        }
    }
}

private val HandLift = 18.dp

/** How much height the hand takes, its lift and lean with it. */
internal fun handHeight(width: Dp, n: Int = WatchHand.FEWEST): Dp = HandLift + WatchHand.width(width.value, n).dp * (CARD_TALL * 1.08f) + 8.dp

/** One card of the hand: the sea's waves on its back, the phone's colour, letter and name on its face. */
@Composable
private fun RoomCard(player: WatchMatch.Player?, pile: Int, back: ImageBitmap, calls: () -> Float, flash: () -> Float, modifier: Modifier) {
    // (a phone that leaves turns its card down again, its name on it till it has)
    val last = remember { arrayOfNulls<WatchMatch.Player>(1) }
    if (player != null) last[0] = player
    val turn by animateFloatAsState(if (player != null) 1f else 0f, if (OsAccess.still) snap() else tween(660, easing = FastOutSlowInEasing), label = "CardTurn")
    val face by remember { derivedStateOf { turn > 0.5f } }
    val p = player ?: last[0]
    Box(
        modifier.graphicsLayer {
            rotationY = (if (face) turn - 1f else turn) * 180f
            cameraDistance = 14f
            translationY = -(14.dp.toPx() * sin(PI.toFloat() * turn) + 9.dp.toPx() * turn)
            alpha = if (face && p?.away == true) 0.5f else 1f
        }
    ) {
        if (face && p != null) CardFace(p, pile, flash) else CardBack(back, calls)
    }
}

@Composable
private fun CardBack(back: ImageBitmap, calls: () -> Float) {
    Spacer(
        Modifier.fillMaxSize().drawWithCache {
            val edge = cardEdge(size, 12.dp.toPx())
            onDrawBehind {
                drawImage(back)
                val a = calls()
                if (a > 0f) glowEdge(edge, Cyan, a)
            }
        }
    )
}

private fun cardEdge(size: Size, corner: Float) = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner))) }

/**
 * The back every card shares, painted once: seigaiha, the blue sea's waves, rows of nested half
 * rings with every other row half a wave on.
 */
private fun paintedBack(w: Int, h: Int, density: Density): ImageBitmap {
    val image = ImageBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1))
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, GraphicsCanvas(image), Size(w.toFloat(), h.toFloat())) {
        val card = cardEdge(size, 12.dp.toPx())
        val top = Color(0xFF16305F)
        val ring = size.width / 4f
        val line = Stroke(1.dp.toPx())
        drawPath(card, Brush.verticalGradient(listOf(top, Night)))
        clipPath(card) {
            var row = 0
            var y = ring * 0.5f
            while (y < size.height + ring) {
                var x = if (row % 2 == 0) 0f else ring / 2f
                while (x < size.width + ring) {
                    // (each wave covers the ones behind it, as printed)
                    drawCircle(lerp(top, Night, (y / size.height).coerceIn(0f, 1f)), ring / 2f, Offset(x, y))
                    for (r in 0..2) drawCircle(Cyan.copy(alpha = 0.24f - r * 0.05f), ring / 2f * (1f - r * 0.32f), Offset(x, y), style = line)
                    x += ring
                }
                y += ring / 4f
                row++
            }
            drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Night.copy(alpha = 0.55f)))
        }
        drawPath(card, Color.White.copy(alpha = 0.24f), style = line)
    }
    return image
}

/** An edge lit like a tube: wide and soft, then near, then the line itself. */
private fun DrawScope.glowEdge(edge: Path, colour: Color, a: Float) {
    drawPath(edge, colour.copy(alpha = 0.07f * a), style = Stroke(16.dp.toPx()))
    drawPath(edge, colour.copy(alpha = 0.16f * a), style = Stroke(8.dp.toPx()))
    drawPath(edge, lerp(colour, Color.White, 0.35f).copy(alpha = a), style = Stroke(1.6.dp.toPx()))
}

@Composable
private fun CardFace(p: WatchMatch.Player, pile: Int, flash: () -> Float) {
    val colour = seatColour(p.seat)
    val part = if (pile > 0) (p.swiped.toFloat() / pile).coerceIn(0f, 1f) else 0f
    val shown by animateFloatAsState(part, tween(400), label = "SwipedPart")
    Column(
        Modifier.fillMaxSize()
            .drawWithCache {
                val edge = cardEdge(size, 12.dp.toPx())
                val ground = Brush.verticalGradient(listOf(lerp(Night, colour, 0.42f), lerp(Night, colour, 0.1f)))
                onDrawBehind {
                    drawPath(edge, ground)
                    drawPath(edge, colour.copy(alpha = 0.75f), style = Stroke(1.2.dp.toPx()))
                    val a = flash()
                    if (a > 0f) glowEdge(edge, colour, a)
                }
            }
            .padding(horizontal = 9.dp, vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(38.dp).background(colour, CircleShape), contentAlignment = Alignment.Center) {
            BasicText(p.name.take(1).uppercase(), style = TextStyle(fontFamily = OutfitFamily, fontSize = 18.sp, color = Color(0xFF06101F)))
        }
        Spacer(Modifier.height(10.dp))
        BasicText(p.name, style = TextStyle(fontFamily = OutfitFamily, fontSize = 14.sp, color = Color.White, textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        BasicText(
            when {
                p.away -> "Away"
                p.swiped == 0 -> "Just in"
                else -> "${p.swiped} swiped"
            },
            style = TextStyle(fontFamily = OutfitFamily, fontSize = 12.sp, color = Soft), maxLines = 1
        )
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.16f))) {
            Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(colour))
        }
    }
}

/** What the match is lit by: every yes in the sky, and where it stood. */
internal class MatchLight(val sparks: List<Pair<Offset, Color>>, val colours: List<Color>)

@Composable
internal fun rememberMatchLight(sky: WatchSky, title: String, players: List<WatchMatch.Player>): MatchLight {
    val density = LocalDensity.current
    return remember(title) {
        val top = with(density) { SkyTop.toPx() }
        val bottom = with(density) { SkyBottom.toPx() }
        // (from the phones' own count, so the yes that made the match is in it before its star is)
        val sparks = (0 until WatchHand.STARS).flatMap { k -> players.filter { k < it.liked }.map { sky.home(it.seat, k, top, bottom) to seatColour(it.seat) } }
        MatchLight(sparks.take(28), players.map { seatColour(it.seat) }.distinct().ifEmpty { listOf(Cyan) })
    }
}

/** How far the match is lit: the sparks on their way, then the sign itself, coming on as a tube does. */
internal class MatchGlow {
    val fly = Animatable(0f)
    val lit = Animatable(0f)
}

@Composable
internal fun rememberMatchGlow(id: String, light: MatchLight): MatchGlow {
    val glow = remember(id) { MatchGlow() }
    LaunchedEffect(glow) {
        if (OsAccess.still || light.sparks.isEmpty()) glow.lit.animateTo(1f, tween(320))
        else {
            glow.fly.animateTo(1f, tween(980, easing = LinearEasing))
            glow.lit.animateTo(1f, keyframes {
                durationMillis = 560
                0.6f at 50
                0.12f at 120
                0.95f at 220
                0.38f at 300
                1f at 430
            })
        }
        android.util.Log.i("WatchMatch", "match lit")
    }
    return glow
}

/** The film's name as a neon sign: grey glass at first, then lit in the colours of all who said yes. */
@Composable
internal fun MatchSign(name: String, light: MatchLight, glow: MatchGlow, at: (Rect) -> Unit) {
    val style = TextStyle(fontFamily = OutfitFamily, fontSize = 44.sp, lineHeight = 48.sp, color = Color.White)
    Box(
        Modifier.drawBehind {
            // The sign's light on the wall behind it, each one's colour in its own part
            val a = glow.lit.value
            if (a <= 0f) return@drawBehind
            // (a short name has room for one: three on each other, pink, blue and green, mixed to a grey smear)
            val n = (size.width / 150.dp.toPx()).toInt().coerceIn(1, light.colours.size)
            light.colours.take(n).forEachIndexed { i, c ->
                val x = size.width * (i + 0.5f) / n
                val r = (size.width / n).coerceIn(150.dp.toPx(), 260.dp.toPx())
                drawCircle(Brush.radialGradient(0f to c.copy(alpha = 0.26f * a), 0.5f to c.copy(alpha = 0.09f * a), 1f to c.copy(alpha = 0f), center = Offset(x, size.height / 2f), radius = r), r, Offset(x, size.height / 2f))
            }
        }
    ) {
        BasicText(name, style = style.copy(color = Color.White.copy(alpha = 0.3f)), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.onGloballyPositioned { at(it.boundsInRoot()) })
        BasicText(
            name,
            style = style.copy(shadow = Shadow(light.colours.first(), Offset.Zero, 26f)),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            // (its glow reaches past the words' own box: never drawn into a layer of that size)
            modifier = Modifier.graphicsLayer { alpha = glow.lit.value; compositingStrategy = CompositingStrategy.ModulateAlpha }
        )
    }
}

/** Every yes in the sky on its way down into the film's name. */
@Composable
internal fun MatchSparks(light: MatchLight, glow: MatchGlow, sign: () -> Rect) {
    Canvas(Modifier.fillMaxSize()) {
        val f = glow.fly.value
        val to = sign()
        if (f <= 0f || f >= 1f || to.isEmpty) return@Canvas
        val n = light.sparks.size
        light.sparks.forEachIndexed { i, (from, colour) ->
            val late = 0.34f * i / n
            val t = ((f - late) / 0.66f).coerceIn(0f, 1f)
            if (t < 1f) {
                val eased = FastOutSlowInEasing.transform(t)
                spark(from, Offset(to.left + to.width * (i + 0.5f) / n, to.center.y), eased, colour, stays = false)
            }
        }
    }
}
