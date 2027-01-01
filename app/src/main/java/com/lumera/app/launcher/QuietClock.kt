package com.lumera.app.launcher

import androidx.compose.ui.graphics.drawscope.scale
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.R
import kotlin.math.cos
import kotlin.math.sin

/**
 * Neon Tokyo OS: the faces the quiet Home's clock can wear, a kind of theme of its own (the
 * picker's Clock tab). The face chosen is kept for the whole box, not per profile: it is the TV's
 * clock, whoever was watching last.
 */
internal object QuietClock {
    class Face(val key: String, val name: String, val blurb: String, val tags: List<String>)

    val faces = listOf(
        Face("classic", "Classic", "Large and calm at the foot of the film, with the date and the day at a glance under it.", listOf("Calm", "Weather and game")),
        Face("neon", "Neon", "The time in a glowing neon tube that flickers awake on every new minute, ネオン東京 beside the date.", listOf("Glow", "Neon tube")),
        Face("stacked", "Stacked", "The hour over the minutes, big and bold at the right of the screen, the film free on the left.", listOf("Bold", "Big")),
        Face("centre", "Bedside", "A large clock in the middle of the screen, readable from across the room, the date under it.", listOf("Easy to read", "Centred")),
        Face("dial", "Dial", "A glass dial with fine hands at the foot of the film, the date beside it; the minute hand glides on to each new minute.", listOf("Analog", "Glass")),
        Face("flip", "Flip", "The time on split-flap tiles of smoked glass at the foot of the film, each figure folding over as the minute turns, as on an old station board.", listOf("Retro", "Folds each minute"))
    )

    private const val PREFS = "os_quiet_clock"

    /** The face in use. */
    var face by mutableStateOf("classic")
        private set

    /** A face the picker (or the CI) is trying for a moment; never kept. */
    var trying by mutableStateOf<String?>(null)

    /** What the quiet Home shows now. */
    val shown: String get() = trying ?: face

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        face = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("face", "classic")
            ?.takeIf { key -> faces.any { it.key == key } } ?: "classic"
    }

    fun choose(context: Context, key: String) {
        if (faces.none { it.key == key }) return
        face = key
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("face", key).apply()
    }
}

// (Bold text makes the clock's faces heavier too, round t1)
private val OutfitRegularOwn = FontFamily(Font(R.font.outfit_regular, FontWeight.Normal))
private val OutfitSemiOwn = FontFamily(Font(R.font.outfit_semibold, FontWeight.SemiBold))
private val OutfitRegularBold = FontFamily(Font(R.font.outfit_semibold, FontWeight.Normal))
private val OutfitSemiBold = FontFamily(Font(R.font.outfit_bold, FontWeight.SemiBold))
private val OutfitRegular: FontFamily get() = if (com.lumera.app.os.OsAccess.bold) OutfitRegularBold else OutfitRegularOwn
private val OutfitSemi: FontFamily get() = if (com.lumera.app.os.OsAccess.bold) OutfitSemiBold else OutfitSemiOwn
private val NeonJp = FontFamily(Font(R.font.neon_jp, FontWeight.Normal))
private val Night = Color(0x73000A1E)
private val TubeCore = Color(0xFFF4FBFF)
private val TubeHalo = Color(0xFF39C6FF)

/** True under Home's own quiet clock (not a sample on a theme card): its words keep Deep Blue's motes off them. */
internal val LocalCalmsMotes = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Tells the tide where the face's words stand, under Home's quiet clock only. */
@Composable
private fun calmsMotes(): Modifier = if (!LocalCalmsMotes.current) Modifier else Modifier.onGloballyPositioned { c ->
    val b = c.boundsInWindow()
    com.lumera.app.launcher.glass.NeonGlass.calm = android.graphics.RectF(b.left, b.top, b.right, b.bottom)
}

/** Where every face's last line (the weather, the game) stands over the screen's foot: one height for all (round 19 found three). */
private val LINE_FOOT = 44.dp

/** The neon tube's face, read once from the OS's own fonts (Outfit where the OS has none). */
@Composable
internal fun tiltNeon(): FontFamily {
    val context = LocalContext.current
    return remember {
        runCatching {
            FontFamily(androidx.compose.ui.text.font.Typeface(android.graphics.Typeface.createFromAsset(context.assets, "fonts/tiltneon.ttf")))
        }.getOrNull() ?: OutfitFamily
    }
}

/**
 * How far, in px, the tube face's first digit's ink starts right of where its text starts: its
 * side bearing at 92 sp, and the half of the 1 sp letter spacing Android puts before a glyph.
 */
@Composable
private fun tubeLead(time: String): Int {
    val context = LocalContext.current
    val density = LocalDensity.current
    val face = remember {
        runCatching { android.graphics.Typeface.createFromAsset(context.assets, "fonts/tiltneon.ttf") }.getOrNull()
    }
    return remember(time.take(1), density) {
        if (time.isEmpty()) return@remember 0
        val size = with(density) { 92.sp.toPx() }
        val paint = android.graphics.Paint().apply {
            typeface = face ?: android.graphics.Typeface.DEFAULT
            textSize = size
        }
        val ink = android.graphics.Rect()
        paint.getTextBounds(time, 0, 1, ink)
        (ink.left + with(density) { 1.sp.toPx() } / 2f).toInt().coerceAtLeast(0)
    }
}

/**
 * One face of the quiet clock over the whole screen: [time] "16:44", [date] "Thursday 17
 * December", [line] the day at a glance (or null). [layer] fades it in and out with Home's hush.
 */
@Composable
internal fun BoxScope.QuietClockFace(face: String, time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit = {}) {
    // The clock moves a few points each minute, slowly, so nothing stands still on the panel for
    // hours (the TV may sit on the quiet Home all evening)
    val minute = time.substringAfter(':').toIntOrNull() ?: 0
    val driftX by animateFloatAsState(sin(minute * 0.71f) * 7f, tween(1600), label = "driftX")
    val driftY by animateFloatAsState(cos(minute * 1.37f) * 4f, tween(1600), label = "driftY")
    // ...and late at night it glows lower, so a dark room isn't lit by it (11 pm to 6 am)
    val hour = time.substringBefore(':').toIntOrNull() ?: 12
    val night by animateFloatAsState(if (hour >= 23 || hour < 6) 0.62f else 1f, tween(4000), label = "nightDim")
    val drifting: GraphicsLayerScope.() -> Unit = {
        layer()
        alpha *= night
        // (the alpha laid on each thing drawn, not on a layer the size of the face: a layer's own
        // bounds cut the neon face's wide glow into a box, round 54)
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        translationX += driftX.dp.toPx()
        translationY += driftY.dp.toPx()
    }
    // (said once it is up, so the CI shoots each face only once it shows)
    LaunchedEffect(face) { android.util.Log.i("QuietClock", "face $face") }
    when (face) {
        "neon" -> NeonFace(time, date, line, drifting)
        "stacked" -> StackedFace(time, date, line, drifting)
        "centre" -> CentreFace(time, date, line, drifting, layer)
        "dial" -> DialFace(time, date, line, drifting)
        "flip" -> FlipFace(time, date, line, drifting)
        else -> ClassicFace(time, date, line, drifting)
    }
}

// (small and low enough to stay clear of the whale's lit rim at the film's left)
private val DIAL = 186.dp

private val FLAP_W = 84.dp
private val FLAP_H = 118.dp

/**
 * Flip: the time on four split-flap tiles of smoked glass at the foot of the film, the date and
 * the day at a glance beside them. As a figure changes its tile's upper leaf folds down over the
 * hinge and the new figure's lower leaf comes down after it (Reduce motion: the figure just changes).
 */
@Composable
private fun BoxScope.FlipFace(time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit) {
    val hour = time.substringBefore(':').trim().padStart(2, '0')
    val minutes = time.substringAfter(':', "00").take(2).padStart(2, '0')
    Row(
        Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 34.dp).graphicsLayer(layer).then(calmsMotes()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlapTile(hour[0])
        Spacer(Modifier.width(8.dp))
        FlapTile(hour[1])
        // the colon as two small lit points between the pairs
        Canvas(Modifier.size(width = 26.dp, height = FLAP_H)) {
            val r = 3.6.dp.toPx()
            for (y in listOf(0.36f, 0.64f)) {
                drawCircle(Color.White.copy(alpha = 0.18f), r * 2.2f, Offset(size.width / 2f, size.height * y))
                drawCircle(Color.White.copy(alpha = 0.9f), r, Offset(size.width / 2f, size.height * y))
            }
        }
        FlapTile(minutes[0])
        Spacer(Modifier.width(8.dp))
        FlapTile(minutes[1])
        Spacer(Modifier.width(30.dp))
        Column {
            BasicText(
                date.uppercase(),
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 2.4.sp, color = Color.White.copy(alpha = 0.82f), shadow = Shadow(Night, blurRadius = 14f))
            )
            if (line != null) DayLine(line, Modifier.padding(top = 10.dp))
        }
    }
}

/** One split-flap tile: [figure] shown, the one before it folding away when it changes. */
@Composable
private fun FlapTile(figure: Char) {
    var was by remember { mutableStateOf(figure) }
    val fold = remember { Animatable(1f) }
    LaunchedEffect(figure) {
        if (figure == was) return@LaunchedEffect
        if (com.lumera.app.os.OsAccess.still) { was = figure; return@LaunchedEffect }
        fold.snapTo(0f)
        fold.animateTo(1f, tween(620, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        was = figure
    }
    val p = fold.value
    val old = if (p < 1f) was else figure
    Box(Modifier.size(FLAP_W, FLAP_H)) {
        // the new figure's upper half stands behind from the start; the old one's lower half until the fold passes
        FlapHalf(figure, upper = true)
        FlapHalf(if (p < 0.5f) old else figure, upper = false)
        if (p < 0.5f) FlapHalf(old, upper = true, Modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 1f)
            rotationX = -180f * p
            cameraDistance = 14f * density
        }, shade = p * 1.2f)
        else if (p < 1f) FlapHalf(figure, upper = false, Modifier.graphicsLayer {
            transformOrigin = TransformOrigin(0.5f, 0f)
            rotationX = 180f * (1f - p)
            cameraDistance = 14f * density
        }, shade = (1f - p) * 1.2f)
        // the hinge: a fine dark line across the middle
        Canvas(Modifier.size(FLAP_W, FLAP_H)) {
            drawLine(Color(0xCC020814), Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.6.dp.toPx())
        }
    }
}

/** The upper or lower half of a tile with its figure, the lower half laid one leaf down. */
@Composable
private fun FlapHalf(figure: Char, upper: Boolean, modifier: Modifier = Modifier, shade: Float = 0f) {
    val shape = if (upper) androidx.compose.foundation.shape.RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    else androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)
    // (laid down first, so a folding leaf's layer starts at the hinge it turns on)
    // (on a picture of one's own the glass is clear smoke, not the sea's navy: critic t14)
    val own = LocalPictureLight.current.night != null
    Box(
        Modifier
            .offset(y = if (upper) 0.dp else FLAP_H / 2)
            .then(modifier)
            .size(FLAP_W, FLAP_H / 2)
            .clip(shape)
            // Smoked glass: the film shows through, the upper leaf catching the light from above and
            // the lower one in its shadow, a bright rim along the top edge and the hinge's dark line
            // (round t3 read solid navy blocks)
            .background(
                Brush.verticalGradient(
                    if (own) (if (upper) listOf(Color(0x4DFFFFFF), Color(0x24FFFFFF)) else listOf(Color(0x66000000), Color(0x8C000000)))
                    else if (upper) listOf(Color(0x8C55678C), Color(0x73283A5C)) else listOf(Color(0x80122038), Color(0x99070D1C))
                )
            )
            .drawBehind {
                if (upper) {
                    drawRect(Color.White.copy(alpha = 0.22f), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
                    drawRect(Color.Black.copy(alpha = 0.35f), topLeft = Offset(0f, size.height - 1.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
                }
            }
    ) {
        // the figure drawn at the tile's full height, this half of it showing
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(FLAP_W, FLAP_H)
                .offset(y = if (upper) 0.dp else -FLAP_H / 2),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                figure.toString(),
                style = TextStyle(fontFamily = OutfitSemi, fontWeight = FontWeight.SemiBold, fontSize = 92.sp, color = Color.White, textAlign = TextAlign.Center)
            )
        }
        // a leaf turned from the light darkens as it folds
        if (shade > 0f) Box(Modifier.size(FLAP_W, FLAP_H / 2).background(Color.Black.copy(alpha = (0.45f * shade).coerceIn(0f, 0.45f))))
    }
}

/**
 * Dial: the time on a small round of glass at the foot of the film, its hands fine and white with
 * the minute hand's tip lit like the neon tube, the date and the day at a glance beside it. Between
 * minutes the hands glide on (and on round past twelve, never back).
 */
@Composable
private fun BoxScope.DialFace(time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit) {
    val hour = time.substringBefore(':').trim().toIntOrNull() ?: 0
    val minute = time.substringAfter(':').take(2).toIntOrNull() ?: 0
    // where the hands stand, in minutes round the dial's twelve hours
    val target = ((hour % 12) * 60 + minute).toFloat()
    val turn = remember { Animatable(target) }
    LaunchedEffect(target) {
        val goal = if (target < turn.value - 360f) target + 720f else target
        turn.animateTo(goal, tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        if (goal >= 720f) turn.snapTo(goal - 720f)
    }
    Row(
        Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = 34.dp).graphicsLayer(layer).then(calmsMotes()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(DIAL)) {
            val c = center
            val r = size.minDimension / 2f
            // the glass: a round of night, light along its upper rim, a fine edge
            drawCircle(Brush.radialGradient(listOf(Color(0x14020814), Color(0x66020814)), center = c, radius = r), r, c)
            drawCircle(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f), 0.45f to Color.Transparent, startY = c.y - r, endY = c.y + r),
                r, c
            )
            drawCircle(Color.White.copy(alpha = 0.3f), r - 0.5.dp.toPx(), c, style = Stroke(1.dp.toPx()))
            // the hours as fine marks, the quarters longer; the minutes as points
            for (i in 0 until 60) {
                val a = Math.toRadians(i * 6.0)
                val dx = sin(a).toFloat()
                val dy = -cos(a).toFloat()
                when {
                    // (twelve the strongest, so the dial has an up)
                    i % 15 == 0 -> drawLine(Color.White.copy(alpha = if (i == 0) 1f else 0.85f), Offset(c.x + dx * r * (if (i == 0) 0.71f else 0.77f), c.y + dy * r * (if (i == 0) 0.71f else 0.77f)), Offset(c.x + dx * r * 0.9f, c.y + dy * r * 0.9f), (if (i == 0) 3.6.dp else 2.2.dp).toPx(), cap = StrokeCap.Round)
                    i % 5 == 0 -> drawLine(Color.White.copy(alpha = 0.7f), Offset(c.x + dx * r * 0.81f, c.y + dy * r * 0.81f), Offset(c.x + dx * r * 0.9f, c.y + dy * r * 0.9f), 1.4.dp.toPx(), cap = StrokeCap.Round)
                    else -> drawCircle(Color.White.copy(alpha = 0.26f), 0.6.dp.toPx(), Offset(c.x + dx * r * 0.88f, c.y + dy * r * 0.88f))
                }
            }
            val minutes = turn.value
            fun hand(turns: Float, length: Float, width: Float, color: Color, tail: Float = 0.12f) {
                val a = Math.toRadians(turns * 360.0)
                val dx = sin(a).toFloat()
                val dy = -cos(a).toFloat()
                val from = Offset(c.x - dx * r * tail, c.y - dy * r * tail)
                val to = Offset(c.x + dx * r * length, c.y + dy * r * length)
                // a soft shadow under each hand, as if it stood a little off the glass
                val drop = Offset(0f, 2.dp.toPx())
                drawLine(Color.Black.copy(alpha = 0.32f), from + drop, to + drop, width * 1.6f, cap = StrokeCap.Round)
                drawLine(color, from, to, width, cap = StrokeCap.Round)
            }
            hand(minutes / 720f, 0.5f, 5.dp.toPx(), Color.White)
            hand((minutes % 60f) / 60f, 0.8f, 2.4.dp.toPx(), TubeHalo)
            // the minute hand is the tube, all its length: where the two meet they are still two (critic t14)
            run {
                val a = Math.toRadians((minutes % 60f) / 60.0 * 360.0)
                val dx = sin(a).toFloat()
                val dy = -cos(a).toFloat()
                val from = Offset(c.x + dx * r * 0.06f, c.y + dy * r * 0.06f)
                val to = Offset(c.x + dx * r * 0.8f, c.y + dy * r * 0.8f)
                drawLine(TubeHalo.copy(alpha = 0.28f), from, to, 7.dp.toPx(), cap = StrokeCap.Round)
                drawLine(TubeHalo, from, to, 3.dp.toPx(), cap = StrokeCap.Round)
                drawLine(TubeCore, from, to, 1.2.dp.toPx(), cap = StrokeCap.Round)
            }
            drawCircle(Color.White, 4.5.dp.toPx(), c)
            drawCircle(Color(0xFF0A1424), 1.8.dp.toPx(), c)
        }
        Spacer(Modifier.width(30.dp))
        Column {
            BasicText(
                date.uppercase(),
                style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 2.4.sp, color = Color.White.copy(alpha = 0.82f), shadow = Shadow(Night, blurRadius = 14f))
            )
            if (line != null) DayLine(line, Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun BoxScope.ClassicFace(time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit) {
    Column(
        Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = LINE_FOOT).graphicsLayer(layer).then(calmsMotes())
            // (a soft pool of night under the figures and their lines, as the stacked face has: round
            // t8 read Classic's digits at about 3.5:1 where the sea is mid-blue)
            .drawBehind {
                val c = Offset(size.width * 0.4f, size.height * 0.5f)
                val r = size.width * 0.85f
                scale(1f, (size.height * 0.95f) / r, c) {
                    drawCircle(Brush.radialGradient(0f to Night.copy(alpha = 0.34f), 0.55f to Night.copy(alpha = 0.18f), 1f to Color.Transparent, center = c, radius = r), r, c)
                }
            }
    ) {
        BasicText(time, style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 76.sp, letterSpacing = (-1.5).sp, color = Color.White, shadow = Shadow(Night, blurRadius = 28f)))
        BasicText(
            date.uppercase(),
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 2.4.sp, color = Color.White.copy(alpha = 0.8f), shadow = Shadow(Night, blurRadius = 14f)),
            // on the digits' own left edge (the figures' side bearing is about a point at this size)
            modifier = Modifier.padding(start = 2.dp, top = 2.dp)
        )
        if (line != null) DayLine(line, Modifier.padding(start = 2.dp, top = 12.dp))
    }
}

@Composable
private fun DayLine(line: String, modifier: Modifier, align: TextAlign = TextAlign.Start, size: Float = 15f) {
    BasicText(
        line,
        // (brighter, on a closer shadow: round 23 found it weak over the bright looks)
        // (and a step brighter and larger again, round t8: about 16 px grey on the sea)
        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = (size + 1f).sp, letterSpacing = 0.5.sp, color = Color.White.copy(alpha = 0.84f), shadow = Shadow(Night.copy(alpha = 0.9f), blurRadius = 8f), textAlign = align),
        modifier = modifier
    )
}

/** Neon: three passes of the same words (a wide halo, a tight glow, the white-hot core), as a real tube lights the air round it. */
@Composable
private fun BoxScope.NeonFace(time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit) {
    val tube = tiltNeon()
    val px = LocalDensity.current.density
    // The tube stutters awake on each new minute, as at the film start: never dark, only dimmer for a beat
    val flicker = remember { Animatable(1f) }
    LaunchedEffect(time) {
        flicker.snapTo(0.3f)
        flicker.animateTo(1f, keyframes {
            durationMillis = 520
            0.3f at 0
            1f at 70
            0.45f at 130
            0.95f at 210
            0.7f at 260
            1f at 340
        })
    }
    Column(Modifier.align(Alignment.BottomStart).padding(start = Side, bottom = LINE_FOOT).graphicsLayer(layer).then(calmsMotes())) {
        // (drawn left by the first digit's own side bearing, measured, so its light starts on
        // Home's margin as every other face's does, whatever the digit: a fixed 10 dp put a "1"
        // at x 60 of 1280 against the 75 of the rest, round 38)
        val lead = tubeLead(time)
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(-lead, 0) }.graphicsLayer {
            alpha = 0.55f + 0.45f * flicker.value
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
        }) {
            val base = TextStyle(fontFamily = tube, fontSize = 92.sp, letterSpacing = 1.sp)
            // The light the tube throws on the air round it: a wide soft bloom, drawn as the glyphs'
            // own shadow (a blurred copy of the whole face took the 4K screen's renderer seconds a
            // frame: round 22's shot still showed the face before it), sized with the face, so the
            // picker's small card glows as the screen does
            BasicText(time, style = base.copy(color = TubeHalo.copy(alpha = 0.3f), shadow = Shadow(TubeHalo, blurRadius = 64f * px)))
            BasicText(time, style = base.copy(color = TubeHalo.copy(alpha = 0.55f), shadow = Shadow(TubeHalo, blurRadius = 34f * px)))
            BasicText(time, style = base.copy(color = Color(0xFF9BE7FF), shadow = Shadow(TubeHalo, blurRadius = 10f * px)))
            BasicText(time, style = base.copy(color = TubeCore, shadow = Shadow(Color(0xFFBFF2FF), blurRadius = 2.5f * px)))
        }
        val words = remember(date) {
            buildAnnotatedString {
                append(date.uppercase())
                append("  ·  ")
                // (lighter pink: round t8 measured the darker one at about 2.5:1 on the sea)
                withStyle(SpanStyle(fontFamily = NeonJp, letterSpacing = 1.sp, color = Color(0xFFFF9BD0))) { append("ネオン東京") }
            }
        }
        BasicText(
            words,
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 2.6.sp, color = Color(0xFFB8EEFF), shadow = Shadow(TubeHalo.copy(alpha = 0.6f), blurRadius = 6f * px)),
            modifier = Modifier.padding(start = 1.dp, top = 2.dp)
        )
        if (line != null) DayLine(line, Modifier.padding(start = 1.dp, top = 12.dp))
    }
}

/** Stacked: the hour over the minutes at the right, with the date above them. */
@Composable
private fun BoxScope.StackedFace(time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit) {
    val hour = time.substringBefore(':')
    val minutes = time.substringAfter(':', "")
    Column(
        Modifier.align(Alignment.BottomEnd).padding(end = Side, bottom = LINE_FOOT).graphicsLayer(layer).then(calmsMotes())
            // (a soft pool of night under the block: round t4 found the date on the brightest water)
            .drawBehind {
                val c = Offset(size.width * 0.62f, size.height * 0.5f)
                val r = size.maxDimension * 0.95f
                drawCircle(Brush.radialGradient(0f to Night.copy(alpha = 0.34f), 0.6f to Night.copy(alpha = 0.16f), 1f to Color.Transparent, center = c, radius = r), r, c)
                // and a wide slope of night from the screen's own edge under all of it: critic t10 saw the
                // date's own long pool as a grey streak across the brightest water)
                val l = -size.width * 0.75f; val t = -size.height * 0.5f
                drawRect(
                    Brush.horizontalGradient(0f to Color.Transparent, 0.4f to Night.copy(alpha = 0.2f), 0.7f to Night.copy(alpha = 0.42f), 1f to Night.copy(alpha = 0.5f), startX = l, endX = size.width + Side.toPx()),
                    // (and past it: the clock drifts a few points each minute, and a bright seam stood at the edge)
                    topLeft = Offset(l, t - size.height), size = androidx.compose.ui.geometry.Size(size.width + Side.toPx() + 32.dp.toPx() - l, size.height * 3f)
                )
            },
        horizontalAlignment = Alignment.End
    ) {
        BasicText(
            date.uppercase(),
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 2.4.sp, color = Color.White.copy(alpha = 0.92f), shadow = Shadow(Night, blurRadius = 10f)),
            modifier = Modifier.padding(end = 1.dp, bottom = 12.dp)
        )
        val big = TextStyle(fontFamily = OutfitSemi, fontWeight = FontWeight.SemiBold, fontSize = 132.sp, letterSpacing = (-4).sp, color = Color.White, shadow = Shadow(Night, blurRadius = 36f), textAlign = TextAlign.End)
        // Each line trimmed to its digits (a line of type this size is a third taller than its
        // figures), so the hour and the minutes stand about 12 dp apart and read as one time
        val digits = Modifier.layout { m, c ->
            val p = m.measure(c)
            val top = (p.height * 0.18f).toInt()
            val bottom = (p.height * 0.19f).toInt()
            layout(p.width, p.height - top - bottom) { p.place(0, -top) }
        }
        BasicText(hour, style = big, modifier = digits)
        Spacer(Modifier.height(12.dp))
        // The minutes the faintest shade softer, so the two read as one time and not two numbers
        // (round 35: at 0.78 they read grey, as if switched off)
        BasicText(minutes, style = big.copy(color = Color.White.copy(alpha = 0.92f)), modifier = digits)
        // (larger beside digits this size: round t4 read 15 sp under 132 sp as a footnote)
        if (line != null) DayLine(line, Modifier.padding(end = 1.dp, top = 16.dp), align = TextAlign.End, size = 20f)
    }
}

/**
 * Bedside: large and low on the screen, under the people in the film rather than across them, with
 * the film dimmed behind it as a bedside clock dims at night. [scrim] fades the dimming with Home's
 * hush but doesn't drift with the clock, so its edges never show.
 */
@Composable
private fun BoxScope.CentreFace(time: String, date: String, line: String?, layer: GraphicsLayerScope.() -> Unit, scrim: GraphicsLayerScope.() -> Unit) {
    Box(
        Modifier
            .matchParentSize()
            .graphicsLayer(scrim)
            .background(Brush.verticalGradient(0f to Color(0x4D01060F), 0.55f to Color(0x6601060F), 1f to Color(0xA601060F)))
    )
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = LINE_FOOT)
            .graphicsLayer(layer)
            .then(calmsMotes())
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(Color(0x59020814), Color.Transparent), center = Offset(size.width / 2f, size.height / 2f), radius = size.width * 0.75f),
                    radius = size.width * 0.75f,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        BasicText(time, style = TextStyle(fontFamily = OutfitRegular, fontWeight = FontWeight.Normal, fontSize = 132.sp, letterSpacing = (-3).sp, color = Color.White, shadow = Shadow(Night, blurRadius = 40f)))
        BasicText(
            date.uppercase(),
            style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 2.4.sp, color = Color.White.copy(alpha = 0.82f), shadow = Shadow(Night, blurRadius = 14f)),
            modifier = Modifier.offset(y = (-8).dp)
        )
        if (line != null) DayLine(line, Modifier.padding(top = 2.dp), align = TextAlign.Center)
    }
}

/**
 * A face on a picker card: the whole screen's face drawn at the card's size, so the card shows
 * exactly what the quiet Home will.
 */
@Composable
internal fun QuietClockSample(face: String) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val k = maxWidth / 960.dp
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(960.dp, 540.dp)
                .graphicsLayer {
                    scaleX = k
                    scaleY = k
                    transformOrigin = TransformOrigin(0f, 0f)
                }
        ) {
            // Today's own day and time, as the face will show them (round 32: every sample said Friday)
            // (and the weather Home has now, as the face shows it: round 34 read "−4° Snow" here
            // beside Home's 8° Rain)
            val context = LocalContext.current
            val line = remember {
                HomeWeather.last(context)?.let { w ->
                    (if (w.celsius < 0) "\u2212${-w.celsius}°" else "${w.celsius}°") + " " + HomeWeather.words(w.kind, w.day)
                }
            }
            QuietClockFace(face, rememberOsClock(), com.lumera.app.os.osDate(), line)
        }
    }
}

/**
 * The time as the OS writes it, turning over with each minute: the samples in the theme picker
 * show the same time as Home's clock above them (round 33: a sample said 09:27 under 09:28, and
 * the screensaver and wake samples still said 21:30).
 */
@Composable
internal fun rememberOsClock(): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    var now by remember { mutableStateOf(com.lumera.app.os.osClock(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
            now = com.lumera.app.os.osClock(context)
        }
    }
    return now
}
