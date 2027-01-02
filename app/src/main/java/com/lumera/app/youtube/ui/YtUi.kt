package com.lumera.app.youtube.ui

import com.lumera.app.ui.motion.osLeadingFade
import com.lumera.app.ui.motion.osTrailingFade

import com.lumera.app.ui.motion.neonFocus
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import com.lumera.app.os.osGhost
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.lumera.app.R
import com.lumera.app.youtube.YtRow
import com.lumera.app.youtube.YtVideo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Where a card reports that it took focus, so focus can come back to it after the player closes. */
/** Neon Tokyo OS: the card in focus says what holding OK on it does (the first visits: YtBrowse's HoldHint). */
internal val holdHintOn = androidx.compose.runtime.mutableStateOf(false)
/** A card whose menu has Play next and a playlist to save to, and whose own line has room to say so. */
internal fun holdHintFits(v: YtVideo): Boolean =
    v.playable && !v.isShorts && (v.channel.isNotBlank() || v.subtitle.isNotBlank()) &&
        v.id != com.lumera.app.youtube.MusicListens.MIX_ID && v.id != com.lumera.app.youtube.YtSession.CARD && !v.id.startsWith(com.lumera.app.youtube.MusicListens.ARTIST_MIX) && !v.id.startsWith(com.lumera.app.youtube.MusicDiary.CARD)
val LocalFocusSink = androidx.compose.runtime.staticCompositionLocalOf<(FocusRequester) -> Unit> { {} }
/** Neon Tokyo OS: how wide a row's lying cards are where it stands among others of a size of their own (the search's grid). */
/** The width those cards are on their way to. */
internal val LocalYtCardWhole = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.unit.Dp?> { null }
internal val LocalYtCardWidth = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.unit.Dp?> { null }
/** False while a screen (a video, the music, a channel) covers the tabs: loops under it pause. */
val LocalTabsShown = androidx.compose.runtime.compositionLocalOf { true }

/**
 * The YouTube mode's look: clean and quiet like YouTube's own TV app, with one touch of Neon Tokyo:
 * a soft red neon, YouTube's own red as a glowing tube. Near-black, white type, grey for what
 * matters less; the neon lights round the logo, what has focus and the progress, as a soft glow,
 * never as colour splashed around.
 */
object Yt {
    /**
     * Neon Tokyo OS: the look chosen for YouTube ([YtLooks]; the OS's deep-blue night and its
     * ice-white focus unless another is), read where it is drawn so a new look shows at once.
     * YouTube's red stays its own in all of them.
     */
    private val os = com.lumera.app.os.NeonOs.active
    private val look: YtLook get() = YtLooks.current
    val Top: Color get() = if (os) look.top else Color(0xFF151618)
    val Night: Color get() = if (os) look.night else Color(0xFF0F0F0F)
    val Deep: Color get() = if (os) look.deep else Color(0xFF0A0A0A)
    val Panel: Color get() = if (os) look.panel else Color(0xF2181818)
    val Raised: Color get() = if (os) look.raised else Color(0xFF212121)
    /** A card whose picture is on its way, the same for every one of them. */
    val Waits: Color get() = androidx.compose.ui.graphics.lerp(Raised, Color(0xFF141B2A), 0.5f)
    val Line = Color(0x1FFFFFFF)
    val Text = Color(0xFFF1F1F1)
    val Muted: Color get() = if (os) look.muted else Color(0xFFA0A0A0)
    val Faint: Color get() = if (os) look.faint else Color(0xFF6E6E6E)
    /** YouTube's red: progress bars, live, the logo. */
    val Red = Color(0xFFFF0033)
    /** The accents the screens used to light in neon; both are quiet now. */
    val Magenta = Red
    val Cyan = Color(0xFFF1F1F1)
    val Sun = Color(0xFFFFC46B)
    /**
     * Focus and lit things: a soft red tube, its warm white-hot core and the deep red its light
     * falls off to. In the OS the same light is ice-white, as everywhere else in the OS.
     */
    val Glow: Color get() = if (os) look.glow else Color(0xFFFF4D63)
    val GlowCore: Color get() = if (os) look.glowCore else Color(0xFFFFEEF0)
    val GlowDeep: Color get() = if (os) look.glowDeep else Color(0xFFE0102F)
    /** YouTube's own red neon, kept on the logo and the progress line in the OS too. */
    val RedGlow = Color(0xFFFF4D63)
    val RedDeep = Color(0xFFE0102F)
    val Sponsor = Color(0xFF00D26A)

    val Body = FontFamily(
        Font(R.font.outfit_regular, FontWeight.Normal),
        Font(R.font.outfit_medium, FontWeight.Medium),
        Font(R.font.outfit_bold, FontWeight.Bold)
    )

    fun body(size: TextUnit = 14.sp, color: Color = Text, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = Body, fontSize = size, color = color, fontWeight = weight)

    // Beside the closed menu (84 dp) and the gutter, a 1080p TV shows about four and a half
    // videos across, six songs and seven or eight Shorts: the next one always peeks in
    val Gutter = 40.dp
    val CardWidth = 176.dp
    val SquareCard = 132.dp
    val ShortCard = 100.dp
    // (Neon Tokyo OS: the focus's ring stood 4 px from the next card; looks critic round 44, m-145)
    val CardGap = if (com.lumera.app.os.NeonOs.active) 18.dp else 14.dp
    val CardCorner = 12.dp

    /** The springs every focus change uses: quick to arrive, a touch of give, no wobble. */
    // (Neon Tokyo OS: there in 120 ms and still, so an arrow is answered as it is pressed: the softer
    // spring took 250 and swayed past; critic round 72)
    val focusSpring: androidx.compose.animation.core.SpringSpec<Float> get() = if (com.lumera.app.os.NeonOs.active) osSpring else tvSpring
    private val tvSpring = spring<Float>(dampingRatio = 0.8f, stiffness = 560f)
    private val osSpring = spring<Float>(dampingRatio = 1f, stiffness = 1500f)
}

/**
 * The type of the YouTube screens: the same calls the neon type had, so every screen changed at
 * once, but plain upright weights with no glow. The colour a caller passes for the old glow is
 * ignored on purpose; only red (live) and grey stay as they come.
 */
object YtType {
    fun display(size: TextUnit = 40.sp, @Suppress("UNUSED_PARAMETER") glow: Color = Yt.Text) =
        TextStyle(fontFamily = Yt.Body, fontSize = size, fontWeight = if (com.lumera.app.os.NeonOs.active) FontWeight.SemiBold else FontWeight.Bold, color = Yt.Text, letterSpacing = (-0.5).sp)

    fun headline(size: TextUnit = 26.sp, @Suppress("UNUSED_PARAMETER") glow: Color = Yt.Text) =
        TextStyle(fontFamily = Yt.Body, fontSize = size, fontWeight = if (com.lumera.app.os.NeonOs.active) FontWeight.SemiBold else FontWeight.Bold, color = Yt.Text, letterSpacing = (-0.2).sp)

    fun rowTitle(size: TextUnit = 16.sp) =
        TextStyle(fontFamily = Yt.Body, fontSize = size, fontWeight = if (com.lumera.app.os.NeonOs.active) YtLooks.current.rows else FontWeight.Medium, color = Yt.Text)

    fun eyebrow(size: TextUnit = 11.sp, color: Color = Yt.Muted) =
        TextStyle(
            fontFamily = Yt.Body, fontSize = size, fontWeight = FontWeight.Medium, letterSpacing = (if (com.lumera.app.os.NeonOs.active) YtLooks.current.spaced else 1.2f).sp,
            // (white where it stands on a red mark: LIVE over a chat read grey on red; looks critic round 46)
            color = if (color == Yt.Red) Yt.Red else if (color == Color.White && com.lumera.app.os.NeonOs.active) Color.White else Yt.Muted
        )
}

/**
 * Focus on a card: a crisp rim lit like a neon tube, a white-hot core with a soft red halo.
 * Three strokes, drawn only while lit; [lit] is read while drawing, so focus never recomposes the card.
 */
fun Modifier.ytFocusRing(@Suppress("UNUSED_PARAMETER") color: Color, corner: Dp, lit: () -> Float): Modifier =
    drawWithCache {
        // Neon Tokyo OS: each look draws focus its own way (a flat white ring, a hairline, a warm glow)
        val look = if (com.lumera.app.os.NeonOs.active) YtLooks.current else null
        val gap = 3.dp.toPx()
        val width = (look?.rim ?: 2.5f).dp.toPx()
        val spill = look?.halo ?: 1f
        val radius = androidx.compose.ui.geometry.CornerRadius(corner.toPx() + gap)
        val stroke = Stroke(width)
        val halo = Stroke(2.5.dp.toPx() * 2.6f)
        val haloWide = Stroke(2.5.dp.toPx() * 5.2f)
        val twoTone = look?.rimTop?.let { Brush.verticalGradient(0f to it, 0.5f to Color.White, 1f to look.glow, startY = -gap, endY = size.height + gap) }
        val wetLight = Brush.verticalGradient(listOf(Yt.Glow.copy(alpha = 0.7f), Color.Transparent), startY = size.height + gap, endY = size.height + gap + 26.dp.toPx())
        onDrawWithContent {
            drawContent()
            val a = lit().coerceIn(0f, 1f)
            if (a > 0.01f) {
                val at = Offset(-gap, -gap)
                val box = Size(size.width + gap * 2, size.height + gap * 2)
                // Ambient light: the picture's own colour spills round it onto the night, as a
                // TV's light falls on the wall behind it (round 20: the look read as Classic)
                val bleed = if (look?.ambient == true) YtAmbient.color.value.takeIf { it.alpha > 0.01f } else null
                if (bleed != null) {
                    var spread = 4f
                    for (k in 0 until 5) {
                        val w = (6f + spread).dp.toPx()
                        val o = w / 2f
                        drawRoundRect(
                            bleed, Offset(-gap - o, -gap - o), Size(box.width + o * 2, box.height + o * 2),
                            androidx.compose.ui.geometry.CornerRadius(radius.x + o), style = Stroke(w),
                            alpha = (0.2f * a / (1f + k * 1.1f))
                        )
                        spread *= 1.8f
                    }
                } else if (look?.wet == true) {
                    // (a sign over a wet street: no light round it, its own colour long and soft under it)
                    val foot = size.height + gap
                    drawRect(wetLight, Offset(size.width * 0.06f, foot), Size(size.width * 0.88f, 26.dp.toPx()), alpha = 0.5f * a)
                } else if (spill > 0f) {
                    drawRoundRect(Yt.Glow, at, box, radius, style = haloWide, alpha = (0.10f * spill * a).coerceAtMost(1f))
                    drawRoundRect(Yt.Glow, at, box, radius, style = halo, alpha = (0.30f * spill * a).coerceAtMost(1f))
                }
                if (twoTone != null) drawRoundRect(twoTone, at, box, radius, style = stroke, alpha = a)
                else drawRoundRect(Yt.GlowCore, at, box, radius, style = stroke, alpha = a)
            }
        }
    }

fun formatDuration(ms: Long): String {
    if (ms <= 0) return ""
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * Behind every YouTube screen: YouTube's own near-black, and the neon's light falling on it, a faint
 * red spill from the logo's corner and a fainter one far off at the bottom right. Drawn once.
 */
@Composable
fun YtBackground(modifier: Modifier = Modifier) {
    // OS ambient look: the night takes the colour of the video in focus, fading over to the next
    val ambient = com.lumera.app.os.NeonOs.active && YtLooks.current.ambient
    val wash = if (ambient) {
        androidx.compose.animation.animateColorAsState(YtAmbient.color.value, tween(900), label = "ytAmbient")
    } else null
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Yt.Top, Yt.Night, Yt.Deep)))
            .drawWithCache {
                val lights = if (com.lumera.app.os.NeonOs.active) YtLooks.current.light else 1f
                val spill = Brush.radialGradient(
                    listOf(Yt.GlowDeep.copy(alpha = 0.08f * lights), Yt.GlowDeep.copy(alpha = 0.025f * lights), Color.Transparent),
                    center = Offset(size.width * 0.02f, size.height * 0.04f), radius = size.width * 0.42f
                )
                val far = Brush.radialGradient(
                    listOf(Yt.Glow.copy(alpha = if (lights == 0f) 0f else 0.03f), Color.Transparent),
                    center = Offset(size.width * 0.98f, size.height * 1.02f), radius = size.width * 0.5f
                )
                val scene = if (com.lumera.app.os.NeonOs.active) YtLooks.current.scene else YtScene.None
                onDrawBehind {
                    drawRect(spill); drawRect(far)
                    ytScene(scene)
                    // As a TV's ambient light on the wall behind it: strongest up at the right, where
                    // the picture of the video in focus sits highest, a fainter pool along the foot
                    val c = wash?.value ?: return@onDrawBehind
                    if (c.alpha < 0.01f) return@onDrawBehind
                    drawRect(
                        Brush.radialGradient(
                            // (stronger since round 45, when the light read as a flat slate wash;
                            // the colour itself is kept clear by OsGlow since round 46)
                            listOf(c.copy(alpha = 0.58f * c.alpha), c.copy(alpha = 0.24f * c.alpha), Color.Transparent),
                            center = Offset(size.width * 0.78f, size.height * 0.08f), radius = size.width * 0.72f
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            listOf(c.copy(alpha = 0.28f * c.alpha), Color.Transparent),
                            center = Offset(size.width * 0.3f, size.height * 1.05f), radius = size.width * 0.58f
                        )
                    )
                }
            }
    )
}

/**
 * Neon Tokyo OS: a title in Japanese, Chinese or Korean ends on three characters held together
 * (word joiners between them), so its second line never holds one character alone (looks critic
 * round 7: "…の" alone under a card). Other titles come back as they are.
 */
internal fun cjkKeepEnd(title: String): String {
    val t = title.trimEnd()
    if (t.length < 6) return title
    fun cjk(c: Char) = Character.UnicodeScript.of(c.code).let {
        it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA ||
            it == Character.UnicodeScript.KATAKANA || it == Character.UnicodeScript.HANGUL
    } || c in '\u3000'..'\u303F' || c in '\uFF00'..'\uFFEF'
    val end = t.takeLast(3)
    if (end.any { it.isWhitespace() || it.isSurrogate() } || !end.all { cjk(it) }) return title
    return t.dropLast(3) + end.toList().joinToString("\u2060")
}

/**
 * Neon Tokyo OS: Japanese and Chinese words kept whole: a word joiner between the characters of
 * each word the platform's word breaker finds (ICU's dictionary), so a line never ends inside one.
 * Phrase breaking needs API 33 and the box's text stack still split the word for Japan; this works
 * on every level (looks critic round 19, m-107).
 */
internal fun cjkKeepWords(raw0: String): String {
    // (a letter-spaced word, "K Y O T O  1 9 8 0", held whole: its spaces no-break ones; looks
    // critic round 21 found it broken inside, m-107)
    // (and a word joiner each side of those no-break spaces: the phrase breaker of Japanese titles
    // broke "1 9 8 / 0" at a no-break space alone, as it does not at a word joiner, which already
    // holds the full-width "１９８０"; looks critic round 42, m-108)
    val raw = holdSpacedLetters(raw0).replace(HELD_SPACE, "\u2060\u00A0\u2060")
    fun cj(c: Char) = Character.UnicodeScript.of(c.code).let { it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA }
    // (a run of fullwidth letters or digits held as one word too: "１９８０" broke after its "８";
    // looks critic round 20, m-107)
    fun wide(c: Char) = c in '\uFF10'..'\uFF19' || c in '\uFF21'..'\uFF3A' || c in '\uFF41'..'\uFF5A'
    val text = if (raw.none(::wide)) raw else buildString(raw.length + 8) {
        raw.forEachIndexed { i, c -> if (i > 0 && wide(c) && wide(raw[i - 1])) append('\u2060'); append(c) }
    }
    if (text.none { cj(it) }) return text
    return runCatching {
        val words = java.text.BreakIterator.getWordInstance(java.util.Locale.JAPANESE)
        words.setText(text)
        val b = StringBuilder(text.length + 16)
        var start = words.first()
        var end = words.next()
        while (end != java.text.BreakIterator.DONE) {
            val word = text.substring(start, end)
            // (a word of up to eight such characters only: a breaker that found none gives the whole run)
            if (word.length in 2..8 && word.all { cj(it) || it == 'ー' }) word.forEachIndexed { i, c -> if (i > 0) b.append('⁠'); b.append(c) }
            else b.append(word)
            start = end
            end = words.next()
        }
        b.toString()
    }.getOrDefault(text)
}

/**
 * Neon Tokyo OS: three or more single letters or digits in a row, each after a plain space (a
 * word spelled out letter by letter), joined by no-break spaces, so a line never breaks inside it.
 */
internal fun holdSpacedLetters(s: String): String {
    if (s.none { it == ' ' || it == '\u3000' || it in '\u2000'..'\u200A' }) return s
    // (split at every kind of space, the ideographic one and the typographic ones too, each kept:
    // "T S U K I J I\u30001 9 8 0" held its "1" to the "I" and broke before "980"; an ideographic
    // space or a doubled space ends a run, the place the line may break; looks critic round 35, m-108)
    val parts = ArrayList<String>()
    val seps = ArrayList<String>()
    var last = 0
    for (m in SPACE_LIKE.findAll(s)) { parts.add(s.substring(last, m.range.first)); seps.add(m.value); last = m.range.last + 1 }
    parts.add(s.substring(last))
    fun single(p: String) = p.length == 1 && p[0].isLetterOrDigit()
    val out = StringBuilder(s.length)
    var i = 0
    while (i < parts.size) {
        var j = i
        while (j < parts.size && single(parts[j]) && (j == i || seps[j - 1] != "\u3000")) j++
        if (j - i >= 3) {
            for (k in i until j) { out.append(parts[k]); if (k < j - 1) out.append('\u00A0') }
            i = j
        } else { out.append(parts[i]); i++ }
        if (i < parts.size) out.append(seps[i - 1])
    }
    return out.toString()
}
private val SPACE_LIKE = Regex("[ \u3000\u2000-\u200A]")
private val HELD_SPACE = Regex("(?<=[\\p{L}\\p{N}])\u00A0(?=[\\p{L}\\p{N}])")

/**
 * Neon Tokyo OS: Korean breaks between words only, as CSS's keep-all has it: a word joiner between
 * the syllables of a word (looks critic round 8: a Short's title broke "강남스 / 타일").
 */
internal fun hangulKeepAll(text: String): String {
    if (text.none { it in '\uAC00'..'\uD7A3' }) return text
    val b = StringBuilder(text.length + 8)
    for (i in text.indices) {
        val c = text[i]
        if (i > 0 && c in '\uAC00'..'\uD7A3' && text[i - 1] in '\uAC00'..'\uD7A3') b.append('\u2060')
        b.append(c)
    }
    return b.toString()
}

/**
 * Neon Tokyo OS: how far a video's still must grow to fill a square without its black bars. The
 * 4:3 stills (hqdefault, sddefault, 0.jpg) carry a 16:9 picture between bars, an eighth of the
 * height each; the 16:9 ones (mqdefault, maxresdefault, hq720) have none. 1 outside the OS.
 */
internal fun barsZoom(url: String?): Float {
    if (!com.lumera.app.os.NeonOs.active || url == null || !url.contains("ytimg.com/vi")) return 1f
    val name = url.substringAfterLast('/').substringBefore('?')
    return if (name == "hqdefault.jpg" || name == "sddefault.jpg" || name == "0.jpg" || name == "default.jpg" ||
        name == "hqdefault.webp" || name == "sddefault.webp") 4f / 3f else 1f
}

/** Neon Tokyo OS: how long the focus rests on a card before what it opens is read ahead. */
internal const val YT_REST = 400L

/**
 * Neon Tokyo OS: [v] has the focus: what it plays, or its page, is asked for once it is rested on.
 * A minute's asks run out when one browses, just when they are wanted: the last of them go to the
 * cards rested on for longer, and a card still in focus is asked for as soon as there is room.
 */
internal suspend fun restThenWarm(v: YtVideo, page: Boolean = false, rest: Long = YT_REST) {
    delay(rest)
    if (!page && com.lumera.app.youtube.YtPlayback.warmedALot) delay(500)
    while (!(if (page) com.lumera.app.youtube.YtPagesKept.warm(v) else com.lumera.app.youtube.YtPlayback.warm(v))) delay(1_500)
    // (a card that plays at the press, its music never opened as a page: its first song; critic round 80)
    val plays = when (v.id) {
        com.lumera.app.youtube.YtSession.CARD -> com.lumera.app.youtube.YtSession.now()?.song
        com.lumera.app.youtube.MusicListens.MIX_ID -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.lumera.app.youtube.MusicListens.mixSongs().firstOrNull() }
        else -> null
    }
    if (page && plays != null) while (!com.lumera.app.youtube.YtPlayback.warm(plays)) delay(1_500)
}

/** [b] over the whole of it, its middle kept, as a picture that is cropped to its card. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStamp(b: androidx.compose.ui.graphics.ImageBitmap) {
    val k = minOf(b.width / size.width, b.height / size.height)
    val w = (size.width * k).toInt().coerceIn(1, b.width)
    val h = (size.height * k).toInt().coerceIn(1, b.height)
    drawImage(b, androidx.compose.ui.unit.IntOffset((b.width - w) / 2, (b.height - h) / 2), androidx.compose.ui.unit.IntSize(w, h),
        dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt() + 1, size.height.toInt() + 1), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
}

/**
 * The colours of the picture at [url] and nothing of what is written in it: sixteen dots by nine, grown
 * soft. What stands at once where a picture is on its way and words lie over it (looks critic round 79).
 */
@Composable
internal fun YtWash(url: String?, alpha: Float, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    AsyncImage(
        remember(url) { ImageRequest.Builder(context).data(url).size(16, 9).memoryCacheKey("lead-soft:$url").noBars().build() }, null,
        contentScale = ContentScale.Crop, modifier = modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }
    )
}

/**
 * A YouTube card: 16:9 picture (square for music, round for channels), title and channel under it.
 * Focus lifts it with a spring and lights a neon edge; the picture zooms in slowly behind the edge.
 * Everything that moves is read while drawing, so focus never recomposes the row.
 */
@Composable
fun YtCard(
    video: YtVideo,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    square: Boolean = false,
    fill: Boolean = false,
    vertical: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val selfRequester = remember { FocusRequester() }
    val focusSink = LocalFocusSink.current
    val rowTypeNow = LocalYtRowType.current
    val listPageNow = LocalYtListPage.current
    val accountRowNow = LocalYtAccountRow.current
    val rowSpotNow = LocalYtRowSpot.current
    val lift by animateFloatAsState(if (focused) 1f else 0f, Yt.focusSpring, label = "lift")
    // (Neon Tokyo OS: the ring is there and gone faster than the card grows: the row had moved on and a
    // sliver of it stood at the row's start with nothing lit; looks critic round 74)
    val ringed by animateFloatAsState(if (focused) 1f else 0f, if (com.lumera.app.os.NeonOs.active) androidx.compose.animation.core.snap() else Yt.focusSpring, label = "ring")
    // (a colour of one's own for its channel, its show or its list, in the line under it; critic round 77)
    val tint = if (com.lumera.app.os.NeonOs.active) com.lumera.app.youtube.YtMine.news.collectAsState().value.let { n -> remember(video.id, video.channelId, n) { com.lumera.app.youtube.YtMine.tintOf(video)?.let { Color(it) } } } else null
    val asksNow = com.lumera.app.os.NeonOs.active && square && video.kind == YtVideo.Kind.Playlist && YtCardMenu.working.collectAsState().value == video.id
    val voice = LocalYtVoice.current
    val channel = video.kind == YtVideo.Kind.Channel
    val width = if (vertical) Yt.ShortCard else if (channel) LocalYtDisc.current ?: Yt.SquareCard else if (square) Yt.SquareCard else LocalYtCardWidth.current ?: Yt.CardWidth
    val ratio = if (vertical) 9f / 16f else if (square || channel) 1f else 16f / 9f
    // Songs show their album's cover, looked up once, instead of a frame of their video
    val cover by if (square && !channel && com.lumera.app.youtube.CoverArt.wanted(video)) {
        androidx.compose.runtime.produceState(com.lumera.app.youtube.CoverArt.known(video), video.id) {
            if (value == null) value = com.lumera.app.youtube.CoverArt.find(video)
        }
    } else remember { mutableStateOf<String?>(null) }
    val cardShape = if (channel) CircleShape else RoundedCornerShape(Yt.CardCorner)
    // Neon Tokyo OS: with no network, what needs it stands back; what is on this TV does not
    val away = com.lumera.app.os.NeonOs.active && com.lumera.app.youtube.YtPlayback.offline.collectAsState().value
    // (looked at again as the buffer opens and songs come onto it; a playlist kept on this TV opens without it)
    val needsNet = away && video.id != com.lumera.app.youtube.YtSession.CARD && !video.id.startsWith(com.lumera.app.youtube.YtLocalLists.CARD) &&
        com.lumera.app.youtube.YtAhead.news.collectAsState().value.let { !com.lumera.app.youtube.YtAhead.ready(video.id) }
    val dim = animateFloatAsState(if (needsNet) (if (focused) 0.7f else 0.45f) else 1f, tween(260), label = "away")
    val dimmed by remember { androidx.compose.runtime.derivedStateOf { dim.value < 1f } }
    val density = LocalDensity.current
    val context = LocalContext.current
    // (a card on its way to another size is asked for, and its words are set, as it will be: each step of the
    // way asked for a picture of its own, and the words kept the cut of the smaller card; critics round 80)
    val whole = if (vertical || channel || square) width else LocalYtCardWhole.current ?: width
    val pxW = with(density) { whole.roundToPx() }
    // Neon Tokyo OS: a picture that never comes (or a card that names none) gives way to the
    // still every video has (looks critic round 7: a channel's Shorts stood as empty tiles)
    val fallback = if (com.lumera.app.os.NeonOs.active && video.playable && video.id.length == 11) "https://i.ytimg.com/vi/${video.id}/hqdefault.jpg" else null
    var broken by remember(video.id) { mutableStateOf(false) }
    // (Neon Tokyo OS: a Short whose still is one flat tone, a white first frame, shows a frame from
    // its middle instead: looks critic round 35 found a pure white tile in the Shorts row, m-91)
    var flat by remember(video.id) { mutableStateOf(false) }
    // (in Continue watching, and wherever else that row's cards stand, the picture it was left on: [com.lumera.app.youtube.YtLastFrame])
    val leftOn = if (com.lumera.app.os.NeonOs.active && !square && !vertical && !channel && LocalYtPlaceRow.current == LEFT_ROW && begun(video))
        com.lumera.app.youtube.YtLastFrame.news.collectAsState().value.let { n -> remember(video.id, n) { com.lumera.app.youtube.YtLastFrame.of(video.id) } } else null
    val request = remember(video.thumb, cover, pxW, broken, flat, leftOn) {
        ImageRequest.Builder(context)
            .data(if (leftOn != null && !broken) leftOn else if (flat) "https://i.ytimg.com/vi/${video.id}/hq2.jpg" else if (broken) fallback else (cover ?: video.thumb?.takeIf { it.isNotBlank() } ?: fallback))
            .size(pxW, (pxW / ratio).toInt())
            // The video's picture stays up while the real cover comes in over it: no empty blink
            .apply { if (cover != null) video.thumb?.let { placeholderMemoryCacheKey(it) } }
            .crossfade(180)
            .build()
    }
    // (Neon Tokyo OS: the waiting plate breathes until its picture comes, as every loading shape in
    // the OS does: still plates in a row of them read as pictures that failed; looks critic round 36, m-144)
    var picCame by remember(request.data) { mutableStateOf(false) }
    // (where the picture lies in memory: the card grows into the player with it, see [YtFlight])
    val picKey = remember(request.data) { arrayOfNulls<coil.memory.MemoryCache.Key>(1) }
    val waitBreath = if (com.lumera.app.os.NeonOs.active && !picCame) loadingBreath() else null
    // (what it looked like when Home was kept, a stamp of it: drawn large it is the picture out of focus, and
    // the sharp one comes in over it; every cold start stood on flat plates; critic round 79)
    // (it lies there until the sharp one has come all the way: let go of as that one began to come, the card was an
    // empty plate once more in between; walks 1191 to 1199)
    var stamp by remember(video.id) { mutableStateOf(if (com.lumera.app.os.NeonOs.active && !channel && !vertical) com.lumera.app.youtube.YtSmall.of(video.id) else null) }
    if (stamp != null && picCame) LaunchedEffect(video.id) { repeat(3) { androidx.compose.runtime.withFrameNanos { } }; delay(400); stamp = null }
    // (one quiet colour for them all: a row of tinted plates read as covers that had failed; looks critic round 80)
    val waitTint = if (com.lumera.app.os.NeonOs.active) Yt.Waits else Yt.Raised
    Column(
        modifier
            .keepsPlace(video.key)
            .then(if (fill) Modifier.fillMaxWidth() else Modifier.width(width))
            // (each part dimmed as it is drawn, no buffer of the card's own size: it cut the focus's ring)
            .then(if (needsNet || dimmed) Modifier.graphicsLayer { alpha = dim.value; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha } else Modifier)
            .focusRequester(selfRequester)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) { focusSink(selfRequester); onFocused() }
                }
            }
            // Neon Tokyo OS: OK held opens what you can do with the card (YtCardMenu)
            // (with the TV's own playlist the card is shown in, when it is: function critic round 21)
            .then(if (com.lumera.app.os.NeonOs.active) Modifier.holdForMenu(onPress = { if (video.playable) com.lumera.app.youtube.YtPlayback.warm(video) else com.lumera.app.youtube.YtPagesKept.warm(video) }) { YtCardMenu.ask(video, list = com.lumera.app.youtube.YtLocalLists.keyOfType(rowTypeNow), listPage = listPageNow, later = rowTypeNow == com.lumera.app.youtube.YtLocalLists.LATER_TYPE, account = accountRowNow, plays = onClick.takeIf { video.playable }, row = rowSpotNow) } else Modifier)
            // Neon Tokyo OS: the corner video steps out of the way of the card in focus
            .ytFocusSpot(focused)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                // (where the picture stands, for the ring an open menu leaves on it)
                .ytPictureSpot(focused, if (channel) width / 2 else Yt.CardCorner, id = video.id, url = request.data as? String, key = { picKey[0] }, lift = 1.06f)
                // (Neon Tokyo OS: no tilt and no sway here since round 72: YouTube is the calm room of the
                // OS, and picture, ring and line move as one, there in 120 ms)
                .graphicsLayer {
                    val s = 1f + 0.06f * lift
                    scaleX = s; scaleY = s
                }
                .ytFocusRing(Color.White, if (channel) width / 2 else Yt.CardCorner) { if (com.lumera.app.os.NeonOs.active) (if (focused) 1f else 0f) else ringed }
                .then(if (tint != null || (!(com.lumera.app.os.NeonOs.active && !YtLooks.current.thread) && !square && !vertical && !channel && video.kind == YtVideo.Kind.Video)) Modifier.ytThread(tint ?: LitRed) { /* gone with the focus: the row had moved on with a red line left under the old card; looks critic round 79 */ if (!com.lumera.app.os.NeonOs.active || focused) lift else 0f } else Modifier)
                // (Play from its menu: the record's songs are on their way, and its card says so; critic round 74)
                .then(if (asksNow) Modifier.ytThread { 1f } else Modifier)
                .clip(cardShape)
                // Neon Tokyo OS: until the picture comes, a quiet card rather than an empty box:
                // a little light from the top and a faint play mark (a channel: a faint face)
                // (on a night plate faintly lit in the channel's own colour, so a row still loading
                // reads as cards on their way, not empty navy squares: looks critic round 22)
                .then(if (com.lumera.app.os.NeonOs.active) Modifier.drawBehind {
                    drawRect(Yt.Raised)
                    stamp?.let { drawStamp(it); return@drawBehind }
                    drawRect(waitTint, alpha = waitBreath?.value ?: 1f)
                    // (a sleeve still to come is a plain breathing plate: a row of play marks on grey
                    // read as pictures that failed; looks critic round 40, m-144)
                    // (and a video's too, every card still to come one way: looks critic round 41 found
                    // play marks on video plates beside plain music ones, m-105)
                    ytWaiting(channel, Color.White.copy(alpha = 0.13f), waitTint, glyph = channel)
                } else Modifier.background(Yt.Raised))
        ) {
            // Neon Tokyo OS: an album's square picture on a wide card (a YouTube Music song or
            // album among search results) shows whole, on a dim copy of itself, not cut to 16:9
            val squareArt = com.lumera.app.os.NeonOs.active && !square && !vertical && !channel &&
                (cover ?: video.thumb)?.contains("googleusercontent.com") == true
            // (as a wash of its own colours, the picture shrunk to a few pixels and grown back soft,
            // asked for once the picture itself has come, from the disk: the dim copy of it read
            // as stretched art at the sides; whole-OS critic round 54)
            var artCame by remember(request.data) { mutableStateOf(false) }
            val wash = remember(request.data, artCame) {
                if (!squareArt || !artCame) null else ImageRequest.Builder(context).data(request.data).size(10, 10)
                    .precision(coil.size.Precision.EXACT).crossfade(240).build()
            }
            if (wash != null) AsyncImage(
                model = wash, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.62f }
            )
            // (Neon Tokyo OS: a video's 4:3 still in a square sleeve zooms past its black bars, as the
            // record's sleeve does: looks critic round 7 found letterboxed squares in the music shelves)
            // (and in an upright Shorts tile: a wide video's 4:3 still stood there with its black
            // bar across the top; looks critic round 8)
            val bars = if ((square || (vertical && com.lumera.app.os.NeonOs.active)) && !channel) barsZoom(request.data as? String) else 1f
            // (Neon Tokyo OS: YouTube's own grey "no picture" still (120 x 90) is no picture: the
            // video's other still is tried, then a night plate lit in the channel's colour with a
            // white mark; whole-OS critic round 55 found the pale grey plate glaring, m-92)
            var plate by remember(video.id) { mutableStateOf(false) }
            var shortCame by remember(request.data) { mutableStateOf(false) }
            if (com.lumera.app.os.NeonOs.active && vertical && shortCame && !flat && video.playable && video.id.length == 11) LaunchedEffect(request.data) {
                val r = runCatching { coil.Coil.imageLoader(context).execute(ImageRequest.Builder(context).data(request.data).size(8, 14).allowHardware(false).build()) }.getOrNull()
                if ((r as? coil.request.SuccessResult)?.drawable?.let { blankPicture(it) } == true) flat = true
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                onError = { picCame = true; if (flat) plate = true else if (!broken && fallback != null && request.data != fallback) broken = true else if (com.lumera.app.os.NeonOs.active && !channel) plate = true },
                onSuccess = { st ->
                    picCame = true
                    picKey[0] = st.result.memoryCacheKey
                    if (vertical) shortCame = true
                    if (squareArt) artCame = true
                    val d = st.result.drawable
                    if (com.lumera.app.os.NeonOs.active && !channel && d.intrinsicWidth == 120 && d.intrinsicHeight == 90 && (request.data as? String)?.contains("ytimg.com") == true) {
                        if (!broken && fallback != null && request.data != fallback) broken = true else plate = true
                    }
                },
                contentScale = if (squareArt) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { val z = (1f + 0.04f * lift) * bars; scaleX = z; scaleY = z; alpha = if (plate) 0f else 1f }
            )
            // Neon Tokyo OS: a video's card rested on asks for its streams, so OK starts it at once
            // (a song's too: every one began with a silence; critic of an evening with music, 26 Dec)
            if (com.lumera.app.os.NeonOs.active && !channel && video.playable) LaunchedEffect(focused, video.id) {
                if (focused) restThenWarm(video)
            }
            // (and an album's, a playlist's or an artist's card for its page)
            if (com.lumera.app.os.NeonOs.active && !video.playable) LaunchedEffect(focused, video.id) {
                if (focused) restThenWarm(video, page = true)
            }
            // Neon Tokyo OS: a video's card rested on plays YouTube's own few seconds of it
            if (com.lumera.app.os.NeonOs.active && !square && !vertical && !channel && !squareArt && video.kind == YtVideo.Kind.Video) MovingStill(video, focused)
            // (Neon Tokyo OS: "Your mix" wears four of its songs' covers, as YouTube Music's own
            // lists of one's songs do, never the first pick's cover beside the pick itself)
            // (and an evening with music here four of its own: [MusicDiary])
            val sitting = video.id.startsWith(com.lumera.app.youtube.MusicDiary.CARD)
            if (com.lumera.app.os.NeonOs.active && (sitting || video.id == com.lumera.app.youtube.MusicListens.MIX_ID)) {
                val told = if (sitting) com.lumera.app.youtube.MusicDiary.news.collectAsState().value else 0
                val covers = remember(video.thumb, video.subtitle, told) { if (sitting) com.lumera.app.youtube.MusicDiary.covers(video.id) else com.lumera.app.youtube.MusicListens.mixCovers() }
                // (fewer than four covers set crosswise, never the first pick's cover alone: looks critic round 40)
                val order = when (covers.size) { 1 -> listOf(0, 0, 0, 0); 2 -> listOf(0, 1, 1, 0); 3 -> listOf(0, 1, 2, 0); else -> listOf(0, 1, 2, 3) }
                if (covers.isNotEmpty()) Column(Modifier.fillMaxSize().graphicsLayer { val z = 1f + 0.04f * lift; scaleX = z; scaleY = z }) {
                    for (r in 0..1) Row(Modifier.weight(1f).fillMaxWidth()) {
                        for (c in 0..1) {
                            val url = covers[order[r * 2 + c]]
                            AsyncImage(
                                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).fillMaxSize().clipToBounds().background(Yt.Raised)
                                    .graphicsLayer { val z = barsZoom(url); scaleX = z; scaleY = z }
                            )
                        }
                    }
                }
            }
            if (plate) {
                val lit = remember(video.channel, video.title) {
                    androidx.compose.ui.graphics.lerp(com.lumera.app.launcher.HomeCatalog.monogramColor(video.channel.ifBlank { video.title }.ifBlank { "?" }), Color(0xFF0A1222), 0.5f)
                }
                Box(Modifier.fillMaxSize().background(lit).drawBehind { ytWaiting(false, Color.White.copy(alpha = 0.92f), lit) })
            }
            // OS ambient look: the card in focus lends the night behind its colour (after a short
            // rest, so a quick run along a row doesn't relight the screen at every card)
            if (com.lumera.app.os.NeonOs.active && YtLooks.current.ambient) {
                LaunchedEffect(focused, cover, video.thumb) {
                    if (!focused) return@LaunchedEffect
                    delay(160)
                    runCatching { ambientOf(context, cover ?: video.thumb) }.getOrNull()?.let { YtAmbient.color.value = it }
                }
            }
            // Light catching the card as it lifts: one band sweeps across it, as on an Apple TV
            // poster, then a faint gloss stays along the top. Drawn only on the card in focus.
            val sweep = remember { Animatable(0f) }
            LaunchedEffect(focused) {
                if (focused) {
                    sweep.snapTo(0f)
                    delay(70)
                    sweep.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
                } else sweep.snapTo(0f)
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val l = lift.coerceIn(0f, 1f)
                        // OS looks that sink the cards out of focus into the night (OLED, Theatre)
                        val rest = if (com.lumera.app.os.NeonOs.active) YtLooks.current.rest else 1f
                        if (rest < 1f && l < 0.99f) drawRect(Color.Black, alpha = (1f - rest) * (1f - l))
                        if (l < 0.01f) return@drawBehind
                        val w = size.width
                        drawRect(
                            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.06f * l), Color.Transparent), 0f, size.height * 0.45f)
                        )
                        val p = sweep.value
                        if (p > 0f && p < 1f) {
                            val x = -0.4f * w + p * 1.8f * w
                            drawRect(
                                Brush.linearGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.14f * l), Color.Transparent),
                                    start = Offset(x - w * 0.3f, 0f),
                                    end = Offset(x + w * 0.3f, size.height)
                                )
                            )
                        }
                    }
            )
            // (OS music covers wear no pill: the line under the card says what the list is, round
            // 31's PLAYLIST chips still sat on the charts' lettering)
            // (and a song's square sleeve wears no length either, as YouTube Music's own covers
            // never carry one: looks critic round 17 found one cover with a length in a row, m-136)
            if (com.lumera.app.os.NeonOs.active && square && video.kind == YtVideo.Kind.Playlist) RecordMark(video)
            CardBadges(video, upright = vertical, quiet = com.lumera.app.os.NeonOs.active && square && (video.kind == YtVideo.Kind.Playlist || video.kind == YtVideo.Kind.Music))
        }
        Spacer(Modifier.height(8.dp))
        // (Neon Tokyo OS, round 47: a card's second line held one short word, "Came / From":
        // the last two words kept together, as YouTube Music's own titles are)
        val osTitle = com.lumera.app.os.NeonOs.active && !vertical
        // (the words go down clear of the red thread, where there is one: looks critic round 74)
        val under = if (osTitle && !square && !channel && video.kind == YtVideo.Kind.Video) 9.dp else 4.dp
        val rowLines = LocalYtRowLines.current
        var ownLines by remember(video.title) { androidx.compose.runtime.mutableIntStateOf(2) }
        // (two lines at rest too, in the room the row keeps for them: names were cut after three words; looks critic round 80)
        val calm = LocalYtCalm.current && osTitle && !channel
        val ownName = LocalYtOwnChannel.current
        var plainTitle by remember(video.title) { mutableStateOf(false) }
        val cjkTitle = remember(video.title) { osTitle && video.title.any { c -> Character.UnicodeScript.of(c.code).let { it == Character.UnicodeScript.HAN || it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA || it == Character.UnicodeScript.HANGUL } } }
        // (Neon Tokyo OS: a video's or song's title without "(Official Video)", "[HD]" and their kind,
        // as the player and its browse view show it, on every card: one card had two names, raw on
        // Home and cleaned in the player's browse view; looks critic round 40, m-90/m-95)
        // (and broken simply, a dash still keeps to the word before it, the line free to break after
        // it, so no line starts with "- ": looks critic round 40, m-108)
        // (on its show's page an episode goes by its own name, its number first: [YtShowScreen])
        val calledAs = LocalYtTitleAs.current?.invoke(video)
        // (one's own name for a channel, a record or a list: [com.lumera.app.youtube.YtMine.calls])
        val mineSaid = if (osTitle && !video.playable) com.lumera.app.youtube.YtMine.news.collectAsState().value.let { n -> remember(video.id, n) { com.lumera.app.youtube.YtMine.calls(com.lumera.app.youtube.YtMine.idOf(video)) } } else null
        val titleText = if (mineSaid != null) mineSaid else if (osTitle) remember(video.title, plainTitle, ownName, calledAs) {
            // (the channel's own name taken off the raw title first, then cleaned)
            val bare = calledAs ?: withoutOwnName(video.title, ownName)
            val clean = if (calledAs != null) bare else if (video.kind == YtVideo.Kind.Video || video.kind == YtVideo.Kind.Music) playerTitle(bare) else bare
            val t0 = halfWidthLatin(clean); val t = if (video.isLive) liveTitle(t0) else t0
            hangulKeepAll(cjkKeepEnd(cjkKeepWords(if (plainTitle) t else ytKeepLastWord(t)))).let { if (plainTitle) dashToWordBefore(it) else titleBreaks(it) }
        } else video.title
        // (a title still cut once it's broken simply ends on its last whole word: looks critic round 31
        // found "Gamin…" and "70s …" on cards)
        var cutTitle by remember(titleText, whole) { mutableStateOf<String?>(null) }
        // (the cut title set again in balanced lines, the simple breaking kept only should the
        // balanced lines not hold it: looks critic round 36 found one word alone on the cut line, m-115)
        var cutPlain by remember(titleText, whole) { mutableStateOf(false) }
        Text(
            // (and " - " keeps to the words after it, as in the player: looks critic round 12 found
            // "THE LEGEND OF ZELDA -" hanging at a card's line end, m-92/91/106)
            // (only a short last word kept with the one before it, and the two lines balanced:
            // "Don't / Get Comfortable" stood one word over two, looks critic round 16, m-116)
            // (balanced and with its last word kept only when the whole title fits in two lines and
            // leaves no first line of a short word alone; else broken simply, Japanese by phrase:
            // looks critic round 17 found "Mariya" alone over a cut line, "The" alone, and the
            // word for Japan split, m-107/m-109)
            // (broken simply, without the glue round its dashes and bars either: "Season 2 | Official"
            // held as one word left "3 Body Problem:" alone over a cut line; looks critic round 21, m-90/m-107)
            // (a live video's title without its own red dot and "LIVE", which its badge says: looks
            // critic round 21, m-92)
            // (and on a channel's own page, or in its search, without the channel's name at its front,
            // after a bracketed mark too: every card there read "Rick Astley - ..." and was cut;
            // looks critic round 23, m-102/m-106)
            cutTitle ?: titleText,
            style = Yt.body(if (vertical) 12.sp else 13.sp, Yt.Text, FontWeight.Medium).let { st ->
                when {
                    !osTitle -> st
                    // (in the title's own language, which phrase breaking needs: looks critic round 18
                    // found the word for Japan still split, m-107)
                    cjkTitle -> st.copy(lineBreak = androidx.compose.ui.text.style.LineBreak(
                        androidx.compose.ui.text.style.LineBreak.Strategy.Balanced, androidx.compose.ui.text.style.LineBreak.Strictness.Strict,
                        androidx.compose.ui.text.style.LineBreak.WordBreak.Phrase
                    ), localeList = androidx.compose.ui.text.intl.LocaleList(if (video.title.any { it in '\uAC00'..'\uD7A3' } && video.title.none { c -> Character.UnicodeScript.of(c.code).let { it == Character.UnicodeScript.HIRAGANA || it == Character.UnicodeScript.KATAKANA } }) "ko" else "ja"))
                    cutTitle != null && !cutPlain -> st.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
                    plainTitle -> st.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Simple)
                    else -> st.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading)
                }.let { s2 -> if (osTitle && opensFullWidth(video.title)) s2.copy(fontFeatureSettings = "halt") else s2 }
                    // (one line height for every script, its words in its middle: titles in Japanese or
                    // Korean, set in a fallback font with taller lines, stood 3-4 px lower than the
                    // row's others and pushed their facts out of line; looks critic round 39, m-107/m-108)
                    .let { s3 -> if (osTitle) s3.copy(lineHeight = if (vertical) 16.sp else 17.sp, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None)) else s3 }
            },
            // (Neon Tokyo OS: a Short's title on two lines as well: one line cut nearly every one;
            // looks critic round 23)
            maxLines = if (vertical && !com.lumera.app.os.NeonOs.active) 1 else 2,
            // (Neon Tokyo OS: two lines kept for every title, so a row's facts lines share one
            // baseline whether a title took one line or two: looks critic round 42, m-90/m-94)
            // (and since looks critic round 69 straight under the title, one line or two: a line of nothing
            // stood between them. What is left of the two is room under the facts, so a row keeps its height)
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { r ->
                if (osTitle) ownLines = r.lineCount.coerceIn(1, 2)
                if (osTitle) rowLines?.let { rl -> val n = r.lineCount.coerceAtMost(2); if (n > rl.intValue) rl.intValue = n }
                // (on its way to another size: cut once it has it)
                if (width != whole) {}
                else if (cutTitle != null && !cutPlain && !cjkTitle && (r.hasVisualOverflow || brokeInWord(r))) cutPlain = true
                else if (osTitle && !plainTitle && !cjkTitle && (r.hasVisualOverflow || (r.lineCount >= 2 && r.getLineEnd(0, visibleEnd = true) <= 4) || brokeInWord(r))) plainTitle = true
                // (a Short's title too, upright in its tile: function and looks critics round 32 found
                // a word cut midway and a comma before the dots there, m-91/m-92)
                else if ((osTitle || (vertical && com.lumera.app.os.NeonOs.active)) && cutTitle == null && r.lineCount > 0) {
                    val last = minOf(r.lineCount, 2) - 1
                    if (r.isLineEllipsized(last)) cutAtWord(titleText, r.getLineStart(last), r.getLineEnd(last, visibleEnd = true))?.let { cutTitle = it }
                }
            },
            modifier = (if (tint != null && !focused && !channel && osTitle) Modifier.ownColour(tint) else Modifier).graphicsLayer { alpha = (0.78f + 0.22f * lift) * (voice?.value ?: 1f); translationY = under.toPx() * lift }
        )
        // Under the title, as on YouTube: the channel, the views and how long ago, on one grey line
        val ownChannel = LocalYtOwnChannel.current
        val rowWordNow = LocalYtRowWord.current
        val keepsAge = LocalYtKeepsAge.current
        // (Neon Tokyo OS: a followed channel with something new since it was last opened says so, as
        // YouTube's own list of them does with its dot)
        val news = com.lumera.app.os.NeonOs.active && channel && com.lumera.app.youtube.YtChannelNews.hasNews(video)
        if (news) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp).graphicsLayer { translationY = under.toPx() * lift }) {
            Box(Modifier.size(7.dp).background(Yt.Red, CircleShape))
            Text("New videos", style = Yt.body(11.5.sp, Yt.Text, FontWeight.Medium), maxLines = 1, modifier = Modifier.padding(start = 6.dp))
        }
        val sub = when {
            news -> ""
            channel -> video.subtitle
            // (a song found by a line of its words shows the line: [LyricsFinder.sung])
            com.lumera.app.os.NeonOs.active && video.subtitle.startsWith('\u201C') -> video.subtitle.replace('\u00B7', ' ').replace('\u2022', ' ')
            // (begun and not finished: what is left says more than how many have seen it; critic, 26 Dec, round 2)
            com.lumera.app.os.NeonOs.active && begun(video) -> "${com.lumera.app.youtube.bylineName(video.channel)} \u2022 ${com.lumera.app.youtube.HomeLead.left(video)}"
            // (when it begins is on its badge, in the evening's own words)
            com.lumera.app.os.NeonOs.active && video.isUpcoming && com.lumera.app.youtube.YtWhen.starts(video) != null -> com.lumera.app.youtube.YtWhen.withoutStart(com.lumera.app.youtube.HomeRows.cardLine(video.channel, video.subtitle))
            else -> com.lumera.app.youtube.HomeRows.cardLine(video.channel, video.subtitle)
        }.let { line ->
            // (Neon Tokyo OS: a list with no line of its own says what it is, so its row keeps the
            // others' height: a channel search's album list stood a line short; looks critic round 41, m-107)
            if (com.lumera.app.os.NeonOs.active && line.isBlank() && video.kind == YtVideo.Kind.Playlist && !square && !vertical)
                playlistWord(video).lowercase().replaceFirstChar { it.uppercaseChar() }.replace("Ep", "EP") else line
        }
        // (Neon Tokyo OS: a record left partway says where, before whose it is: [YtMarks])
        val mark = if (com.lumera.app.os.NeonOs.active && square && video.kind == YtVideo.Kind.Playlist)
            com.lumera.app.youtube.YtMarks.news.collectAsState().value.let { n -> remember(video.id, n) { com.lumera.app.youtube.YtMarks.of(video.id) } } else null
        if (sub.isNotEmpty() && !vertical) {
            // OS: a line too long for the card gives up its last part (how long ago) rather than
            // being cut mid-word ("3 months a…")
            var parts by remember(sub, mark, whole) {
                mutableStateOf(
                    if (!com.lumera.app.os.NeonOs.active) sub.split(" • ")
                    // OS: some lists (Up next) give the parts apart by wide spaces or lines, not dots,
                    // and the views as a bare number ("218K"), which reads as views only with the word
                    else sub.split(Regex("\\s*[•·]\\s*|\\s{2,}|\\n")).map { it.trim() }.filter { it.isNotEmpty() }
                        // (a name once: round 34 read "Faouzia · Faouzia" under a music video)
                        .distinctBy { p -> p.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { p } }
                        // (a bare "CC" mark is no part of the line: looks critic round 13, m-104)
                        // (nor a quality mark, "4K" first in the line read as a count: looks critic round 16, m-94)
                        .filterNot { it == "CC" || it.uppercase() in setOf("4K", "8K", "HD", "HDR", "4K HDR", "8K HDR", "VR180", "360°") }
                        // (never a year, nor on music: an album's "1981" read "1981 views"; function critic round 8)
                        .mapIndexed { i, part -> if (i > 0 && video.kind == YtVideo.Kind.Video && !Regex("(19|20)\\d\\d").matches(part) && Regex("[\\d.,]+\\s?[KMB]?").matches(part)) "$part views" else com.lumera.app.youtube.HomeRows.shortAge(part) }
                        // (ages read one way, "17y ago" as "3y ago" beside it: looks critic round 12, m-102)
                        .map { part -> if (Regex("\\d+(s| min|h|d|w|mo|y)").matches(part)) "$part ago" else part }
                        // (the channel's own name left out on its own page, where every card is its: m-102)
                        .let { p -> if (ownChannel != null && p.size > 1) p.filterNot { it.equals(ownChannel, ignoreCase = true) } else p }
                        // (the row's own kind of list, once in its name, not on every card)
                        .let { p -> if (rowWordNow != null && p.size > 1) p.filterNot { it.equals(rowWordNow, ignoreCase = true) } else p }
                        // a music list says what it is first, as its cover no longer does
                        .let { p -> if (square && video.kind == YtVideo.Kind.Playlist && !saysItsKind(video)) listOf(playlistWord(video).lowercase().replaceFirstChar { it.uppercaseChar() }.replace("Ep", "EP")) + p else p }
                        // (Neon Tokyo OS: the kind first, as YouTube Music writes it, so the name takes
                        // the cut at its end, at a word: names were cut mid-word to keep "· Single";
                        // looks critic round 33, m-110)
                        // (wherever it stands: the year after it, "Queen · Album · 1975", kept it second)
                        .let { p ->
                            val k = p.indexOfFirst { it.lowercase() in LIST_KINDS }
                            if (com.lumera.app.os.NeonOs.active && k > 0) listOf(p[k]) + p.filterIndexed { i, _ -> i != k } else p
                        }
                        // (whose it is and how new: how many have seen it is on its page; critic round 76)
                        .let { p -> if (calm) withoutViews(p) ?: p else p }
                        .let { p -> if (mark != null) listOf("${mark.at} of ${mark.of}") + p.filterNot { it.lowercase() in LIST_KINDS || Regex("(19|20)\\d\\d").matches(it) } else p }
                )
            }
            // OS: the one separator the whole OS uses, a middle dot with room round it
            val subLine = parts.joinToString(if (com.lumera.app.os.NeonOs.active) "  \u00B7  " else " • ")
            // (and a line that can give up nothing more ends at a word, without an open bracket
            // before its dots: looks critic round 36 found "Neon City Pop (…", m-108)
            var cutSub by remember(subLine, whole) { mutableStateOf<String?>(null) }
            // (Neon Tokyo OS: the first visits' word of what holding OK does, on the card it is about)
            val hinted = com.lumera.app.os.NeonOs.active && focused && holdHintOn.value && holdHintFits(video)
            if (hinted) Text("Hold OK: play next, save", style = Yt.body(11.5.sp, Color.White, FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.graphicsLayer { translationY = under.toPx() * lift })
            else Text(
                cutSub ?: subLine,
                style = Yt.body(11.5.sp, Yt.Muted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // (an ellipsis on the line doesn't always count as overflow: ask the line itself too)
                onTextLayout = {
                    if (com.lumera.app.os.NeonOs.active && width == whole && cutSub == null && (it.hasVisualOverflow || (it.lineCount > 0 && it.isLineEllipsized(0)))) {
                        val shorter = (if (keepsAge) withoutViews(parts) else null) ?: ytShorter(parts)
                        if (shorter != parts) parts = shorter
                        else if (it.lineCount > 0) cutAtWord(subLine, it.getLineStart(0), it.getLineEnd(0, visibleEnd = true))?.let { c -> cutSub = c }
                    }
                },
                modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = voice?.value ?: 1f; translationY = under.toPx() * lift }
            )
        }
        val spare = if (calm) 2 - ownLines else if (osTitle) (rowLines?.intValue?.coerceIn(1, 2) ?: 2) - ownLines else 0
        if (spare > 0) Spacer(Modifier.height(with(density) { 17.sp.toDp() * spare }))
    }
}

/** The row of what was begun here. */
private const val LEFT_ROW = "Continue watching"

/** Neon Tokyo OS: a video its card knows was begun and not finished. */
private fun begun(v: YtVideo): Boolean = v.kind == YtVideo.Kind.Video && v.watchedPercent in 1..94 && v.durationMs > 180_000L && !v.isLive && !v.isShorts && v.channel.isNotBlank() &&
    !com.lumera.app.youtube.YtLists.over(v.watchedPercent, v.durationMs) && !com.lumera.app.youtube.OwnSearch.saysWatched(v)

/**
 * What a list is called on its card: in the OS an album, single or EP says so, as its own line
 * under it already does (round 20: albums wore a PLAYLIST badge); else "PLAYLIST".
 */
internal fun playlistWord(video: YtVideo): String {
    if (com.lumera.app.os.NeonOs.active) {
        val first = video.subtitle.split('·', '•').firstOrNull()?.trim()?.lowercase().orEmpty()
        when (first) {
            "album" -> return "ALBUM"
            "single" -> return "SINGLE"
            "ep" -> return "EP"
        }
        // (an album's page id says it is one when its line says only the year: an artist's
        // Albums row read "Playlist · 2026" in critic round 4)
        if (video.id.startsWith("MPREb_")) return "ALBUM"
        // (and an album's own list, by its id or its title, never called a playlist under a title
        // ending "(Album)": looks critic round 42, m-107)
        if (video.id.startsWith("OLAK5uy_") || video.playlistId?.startsWith("OLAK5uy_") == true || ALBUM_WORD.containsMatchIn(video.title)) return "ALBUM"
    }
    return com.lumera.app.os.osEn("SPELLISTA", "PLAYLIST")
}
private val ALBUM_WORD = Regex("\\b(full )?album\\b", RegexOption.IGNORE_CASE)

/** The card's own line under it says what list it is ("Playlist", "Album", "Single", "EP"). */
private fun saysItsKind(video: YtVideo): Boolean =
    video.subtitle.split('·', '•').any { it.trim().lowercase() in setOf("playlist", "album", "single", "ep", "mix") }

/** Neon Tokyo OS: how far into a record left partway one was, along its sleeve's foot as a video's card has it. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.RecordMark(video: YtVideo) {
    val n by com.lumera.app.youtube.YtMarks.news.collectAsState()
    val m = remember(video.id, n) { com.lumera.app.youtube.YtMarks.of(video.id) } ?: return
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x59FFFFFF))) {
        Box(Modifier.fillMaxWidth(m.at / m.of.coerceAtLeast(1).toFloat()).height(3.dp).background(Yt.Red))
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.CardBadges(video: YtVideo, quiet: Boolean = false, upright: Boolean = false) {
    when {
        quiet -> {}
        video.isLive -> Pill("LIVE", Yt.Red, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        // (a Short among whole videos, in a search or a list, says that it is one: critic, 26 Dec, round 2)
        com.lumera.app.os.NeonOs.active && video.isShorts && !upright -> Pill("SHORT", Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
        video.isUpcoming -> Pill((if (com.lumera.app.os.NeonOs.active) remember(video.subtitle) { com.lumera.app.youtube.YtWhen.starts(video)?.let { com.lumera.app.youtube.YtWhen.startsWord(it) }?.uppercase() } else null) ?: com.lumera.app.os.osEn("SNART", "UPCOMING"), Yt.Sun.copy(alpha = 0.9f), Modifier.align(Alignment.BottomEnd).padding(8.dp), dark = true)
        // (in the OS a list whose own line already names it wears no badge over its art: round 30's
        // PLAYLIST chips sat on the covers' lettering, under "YouTube Music · Playlist")
        video.kind == YtVideo.Kind.Playlist && com.lumera.app.os.NeonOs.active && (saysItsKind(video) || (LocalYtAllLists.current && video.badge == null)) -> {}
        video.kind == YtVideo.Kind.Playlist -> Pill(video.badge ?: playlistWord(video), Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
        video.durationMs > 0 -> Pill(formatDuration(video.durationMs), Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
        // (a stream kept in History while it was still on wears YouTube's red LIVE: round 35)
        video.badge != null && video.kind != YtVideo.Kind.Channel -> Pill(video.badge, if (video.badge == "LIVE" && com.lumera.app.os.NeonOs.active) Yt.Red else Color(0xE6000000), Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
    // (Neon Tokyo OS: seen to its end, here or on the account: the line whole and the word for it, where
    // the card's own line doesn't say so: signed out, a film seen last night looked like a new one;
    // critic of finding something to watch, 26 Dec)
    val over = com.lumera.app.os.NeonOs.active && video.kind == YtVideo.Kind.Video && video.playable && !video.isLive && !video.isUpcoming &&
        com.lumera.app.youtube.LocalResume.version.collectAsState().value.let { v -> remember(video.id, video.watchedPercent, v) {
            com.lumera.app.youtube.LocalResume.done(video.id) || (com.lumera.app.youtube.YtLists.over(video.watchedPercent, video.durationMs) && com.lumera.app.youtube.LocalResume.get(video.id) == null)
        } }
    if (over && !quiet && !video.isShorts && LocalYtAccountRow.current?.list != com.lumera.app.youtube.YtLists.HISTORY && !com.lumera.app.youtube.OwnSearch.saysWatched(video))
        Pill("Watched", Color(0xE6000000), Modifier.align(Alignment.BottomStart).padding(8.dp))
    // (Neon Tokyo OS: where it was left on this box when YouTube gives no mark, as signed out)
    val watched = if (over) 100 else if (video.watchedPercent > 0 || !com.lumera.app.os.NeonOs.active || video.durationMs <= 180_000 || video.kind != YtVideo.Kind.Video) video.watchedPercent
        else com.lumera.app.youtube.LocalResume.version.collectAsState().value.let { v -> remember(video.id, v) { com.lumera.app.youtube.LocalResume.get(video.id)?.let { (it * 100 / video.durationMs).toInt().coerceIn(0, 100) } ?: 0 } }
    if (watched > 0) {
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x59FFFFFF))) {
            Box(
                Modifier
                    .fillMaxWidth(watched / 100f)
                    .height(3.dp)
                    .background(Yt.Red)
            )
        }
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, dark: Boolean = false) {
    Text(
        text,
        style = Yt.body(11.sp, if (dark) Yt.Night else Color.White, FontWeight.Bold),
        modifier = modifier
            .background(color, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/**
 * A titled row of cards. Asks for the next page when focus gets near the end, as YouTube does.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun YtRowView(
    row: YtRow,
    onOpen: (YtVideo, YtRow) -> Unit,
    onFocused: (YtVideo) -> Unit,
    onNeedMore: (YtRow) -> Unit,
    modifier: Modifier = Modifier,
    square: Boolean = false,
    firstRequester: FocusRequester? = null,
    vertical: Boolean = false,
    /** Neon Tokyo OS: the row ends in "See all", its page with Play all (the library's rows). */
    onSeeAll: (() -> Unit)? = null,
    /** Neon Tokyo OS: what the See all tile says under it, where the row's own count isn't the whole (an artist's albums). */
    seeAllNote: String? = null,
    /** Neon Tokyo OS: the focus went on to the See all tile, on no card any more. */
    onSeeAllFocused: () -> Unit = {},
    /** Neon Tokyo OS: what stands in the row's name's place (a channel's Videos with its orders). */
    heading: (@Composable () -> Unit)? = null
) {
    val state = com.lumera.app.ui.motion.rememberRowState(cards = 5)
    val gutter = LocalYtGutter.current
    var focusedIndex by remember { mutableStateOf(0) }
    // (a moment's wait before a row stands back: between two cards of it the focus is in neither)
    var mine by remember { mutableStateOf(false) }
    val quietNow = LocalYtOneVoice.current && !mine
    val voice = animateFloatAsState(if (quietNow) 0.55f else 1f, if (quietNow) tween(160, 50) else tween(120), label = "voice")
    // (Neon Tokyo OS: a row with a page of its own shows a screen or two of cards and then the way
    // there: the history's stood two hundred cards away, and fled as it was gone after; critic of
    // finding something to watch, 26 Dec, round 2)
    val most = if (onSeeAll != null && com.lumera.app.os.NeonOs.active) (if (row.items.firstOrNull()?.kind == YtVideo.Kind.Channel) SEE_ALL_DISCS else SEE_ALL_CARDS) else Int.MAX_VALUE
    val cards = remember(row.items, most) { if (row.items.size > most + 2) row.items.take(most) else row.items }
    // (and a page that held only what stands on the page already leaves the row as long as it was: the next is asked for all the same)
    // (Neon Tokyo OS: from fifteen cards before the end, about a second of a held arrow, and again by
    // itself while a page that didn't come is waited for: at the last card no arrow moves the focus
    // any more, so nobody asked and the row stood still for good; speed critic round 28)
    val rowNow by androidx.compose.runtime.rememberUpdatedState(row)
    val screen = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(row.items.size, row.canGrow, if (com.lumera.app.os.NeonOs.active) row.raw?.nextPageKey else null) {
        if (com.lumera.app.os.NeonOs.active) {
            if (!row.canGrow || cards.size != row.items.size) return@LaunchedEffect
            val last = row.items.size
            snapshotFlow { focusedIndex >= last - 6 || (focusedIndex >= last - 15 && (mine || focusedIndex > 0)) }
                .distinctUntilChanged()
                .collectLatest { near ->
                    var tries = 0
                    while (near) {
                        if (screen.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) onNeedMore(rowNow)
                        // (for as long as one stands there, slower and slower, and at once as the network is back:
                        // after six tries the row stood still until the focus went back up it; critic round 75)
                        kotlinx.coroutines.withTimeoutOrNull((4_000L * ++tries).coerceAtMost(60_000L)) { com.lumera.app.youtube.YtNet.back.first() }
                        // (a short row is always near its end: asked again only once someone stands in it,
                        // or the network is back; every one on the page asked for ever; round 29)
                        if (!mine) kotlinx.coroutines.flow.merge(snapshotFlow { mine }.filter { it }.map { }, com.lumera.app.youtube.YtNet.back.map { }).first()
                    }
                }
            return@LaunchedEffect
        }
        snapshotFlow { focusedIndex }
            .distinctUntilChanged()
            .filter { row.canGrow && cards.size == row.items.size && it >= row.items.size - 6 }
            .collect { onNeedMore(row) }
    }
    // (Neon Tokyo OS: a card carried along one's own row: the row goes with it)
    val ownRow = com.lumera.app.os.NeonOs.active && row.raw == null && row.title == com.lumera.app.youtube.YtMine.ROW
    val heldKey = remember { arrayOfNulls<String>(1) }
    if (ownRow) LaunchedEffect(row.items.map { it.key }) {
        val at = row.items.indexOfFirst { it.key == heldKey[0] }
        if (mine && at >= 0 && at != focusedIndex) { focusedIndex = at; state.animateScrollToItem(at) }
    }
    Column(modifier.fillMaxWidth()) {
        if (heading != null) heading()
        else if (row.title.isNotBlank()) {
            Text(
                row.title,
                style = YtType.rowTitle(16.sp).copy(color = Yt.Text),
                modifier = Modifier.padding(start = gutter, bottom = 4.dp).graphicsLayer { alpha = voice.value }
            )
        }
        // The focused card glides to one place at the row's start, as in the film rows
        val density = LocalDensity.current
        val pivot = remember(density, gutter) { com.lumera.app.ui.home.FocusPivotSpec(customOffset = with(density) { gutter.toPx() }) }
        // (Neon Tokyo OS: a "More from <channel>" row is that channel's, its name left off its
        // cards as on its own page: every title there began with it and was cut; looks critic
        // round 23, m-95)
        val ownBefore = LocalYtOwnChannel.current
        val own = if (com.lumera.app.os.NeonOs.active && row.title.startsWith("More from ")) row.title.removePrefix("More from ").trim().ifBlank { null } ?: ownBefore else ownBefore
        // (Neon Tokyo OS: the most lines a title in this row has taken, so every card keeps that many
        // and the facts lines share a baseline, never a blank line under a row of one-line titles:
        // looks critic round 43, m-124/m-106)
        val rowLines = remember(row.title) { androidx.compose.runtime.mutableIntStateOf(1) }
        val allLists = remember(row.items) { com.lumera.app.os.NeonOs.active && row.items.size > 1 && row.items.all { it.kind == YtVideo.Kind.Playlist } }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides pivot, LocalYtVoice provides voice, LocalYtRowWord provides (if (com.lumera.app.os.NeonOs.active) rowWord(row.title) else null), LocalYtRowType provides row.type, LocalYtAccountRow provides row.takeIf { it.list != null }, LocalYtOwnChannel provides own, LocalYtRowLines provides rowLines, LocalYtPlaceRow provides row.title, LocalYtAllLists provides allLists) {
        // (Neon Tokyo OS: a card keeps its key whatever its place, a repeat counted apart, so a new
        // first card, a song just heard in Listen again, never takes the focus off the card in
        // it: function critic round 26)
        val cardKeys = remember(cards) {
            if (!com.lumera.app.os.NeonOs.active) null
            else countedKeys(cards.map { it.key })
        }
        // (Neon Tokyo OS: a card taken out from its menu, of Watch later or a playlist, hands the focus to
        // the one that came into its place; it went to the page's first card)
        val heir = remember { Heir() }
        if (com.lumera.app.os.NeonOs.active) LaunchedEffect(row.items) { heir.handOver(row.items.map { it.key }, last = cards.lastIndex) }
        // (Right at the row's last card: the row gives a little and comes back, so the press is answered)
        val give = remember { androidx.compose.animation.core.Animatable(0f) }
        // (in the OS where there is more than the row shows without a step: two lists had a tile for "all" of
        // them, and one video had one as large as itself; looks critics round 75 and 76)
        val seeAllShown = onSeeAll != null && if (com.lumera.app.os.NeonOs.active) row.canGrow || row.items.size > 4 || (row.title == com.lumera.app.youtube.YtFrames.ROW && row.raw == null && row.items.size > 1) else row.items.size > 1
        val giving = rememberCoroutineScope()
        LazyRow(
            state = state,
            // Coming back into the row lands on the card you left in it, not the nearest one
            // In the OS, cards that have gone past the start fade out before the menu, and the
            // ones still to come melt into the right margin instead of being cut by the screen
            modifier = (if (!com.lumera.app.os.NeonOs.active || com.lumera.app.os.OsAccess.still) Modifier else Modifier.graphicsLayer { translationX = -give.value * 6.dp.toPx() }.onPreviewKeyEvent { e ->
                if (e.key == androidx.compose.ui.input.key.Key.DirectionRight && e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && !state.canScrollForward && focusedIndex >= cards.lastIndex && !seeAllShown)
                    giving.launch { give.animateTo(1f, tween(80)); give.animateTo(0f, tween(200)) }
                false
            }).onFocusChanged { heir.focus(it.hasFocus); mine = it.hasFocus }.focusRestorer()
                .osLeadingFade(clearUntil = gutter - Yt.CardGap, opaqueAt = gutter - 5.dp)
                .osTrailingFade(gutter + 72.dp, clear = 14.dp) { state.canScrollForward },
            contentPadding = PaddingValues(start = gutter, end = gutter, top = if (com.lumera.app.os.NeonOs.active) 12.dp else 8.dp, bottom = 8.dp), // (the ring clear of the row's name over it: looks critic round 44, m-171)
            horizontalArrangement = Arrangement.spacedBy(if (vertical) 12.dp else if (LocalYtCardWidth.current != null) 16.dp else Yt.CardGap)
        ) {
            // (Neon Tokyo OS: Right at the row's end stays there, as on YouTube's TV app: run 636's
            // walk left the row for the header's search pill, where OK opened the search; function
            // critic round 23)
            itemsIndexed(cards, key = { i, v -> cardKeys?.getOrNull(i) ?: "${v.key}#$i" }) { i, v ->
                val m = (if (i == 0 && firstRequester != null) Modifier.focusRequester(firstRequester) else Modifier)
                    .then(if (com.lumera.app.os.NeonOs.active && i == cards.lastIndex && !seeAllShown) Modifier.focusProperties { right = FocusRequester.Cancel } else Modifier)
                YtCard(
                    v,
                    onClick = { onOpen(v, row) },
                    onFocused = { focusedIndex = i; heldKey[0] = v.key; heir.held(v.key, i); onFocused(v) },
                    square = square,
                    vertical = vertical,
                    modifier = (if (i == heir.at) m.focusRequester(heir.spot) else m).then(if (ownRow && !com.lumera.app.os.OsAccess.still) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = tween(180)) else Modifier)
                )
            }
            // (Neon Tokyo OS: more are on their way: the row's end is not where it stops)
            if (com.lumera.app.os.NeonOs.active && row.canGrow && !seeAllShown && row.items.size > 4) item(key = "coming") {
                val wide = LocalYtCardWidth.current ?: if (vertical) Yt.ShortCard else if (square) Yt.SquareCard else Yt.CardWidth
                Row(horizontalArrangement = Arrangement.spacedBy(if (vertical) 12.dp else Yt.CardGap)) {
                    repeat(2) { n -> Box(Modifier.width(wide).aspectRatio(if (vertical) 9f / 16f else if (square) 1f else 16f / 9f).background(Color.White.copy(alpha = 0.08f - 0.03f * n), RoundedCornerShape(Yt.CardCorner))) }
                }
            }
            if (seeAllShown) item(key = "see-all") {
                val noun = remember(row.items) {
                    val half = row.items.size / 2
                    when {
                        row.items.count { it.kind == com.lumera.app.youtube.YtVideo.Kind.Music } > half -> "songs"
                        row.items.count { it.kind == com.lumera.app.youtube.YtVideo.Kind.Playlist } > half -> "lists"
                        row.items.count { it.kind == com.lumera.app.youtube.YtVideo.Kind.Channel } > half -> "channels"
                        else -> "videos"
                    }
                }
                // (a row YouTube still has more of says so, "40+ videos": function critic round 23
                // read its first page's count as the whole)
                SeeAllTile(seeAllNote ?: "${row.items.size}${if (row.canGrow) "+" else ""} $noun", square, vertical, onSeeAll, disc = noun == "channels", onFocused = onSeeAllFocused)
            }
        }
        }
    }
}

/** Neon Tokyo OS: how many cards a row shows before its See all, and of the small round channels. */
private const val SEE_ALL_CARDS = 12
private const val SEE_ALL_DISCS = 20

/**
 * Neon Tokyo OS: a row's last tile, as big as its cards' pictures: the row's own page, where all
 * of it shows at once with Play all and Shuffle (function critic round 22 found the library's
 * long rows, History and Liked, with no way to play them through).
 */
@Composable
private fun SeeAllTile(count: String, square: Boolean, vertical: Boolean, onClick: () -> Unit, /** round, as the channels before it */ disc: Boolean = false, onFocused: () -> Unit = {}) {
    var focused by remember { mutableStateOf(false) }
    val small = LocalYtDisc.current
    val width = if (vertical) Yt.ShortCard else if (disc) small ?: Yt.SquareCard else if (square) Yt.SquareCard else Yt.CardWidth
    val ratio = if (vertical) 9f / 16f else if (square || disc) 1f else 16f / 9f
    val lit by androidx.compose.animation.core.animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "seeAll")
    Column(Modifier.width(width)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .graphicsLayer { val z = 1f + 0.06f * lit; scaleX = z; scaleY = z }
                // (Neon Tokyo OS: focused with the cards' own ring round its dark plate, never a white
                // plate of its own: looks critic round 39 found it outside the cards' focus, m-118)
                .then(if (com.lumera.app.os.NeonOs.active) Modifier.ytFocusRing(Yt.GlowCore, if (disc) width / 2 else Yt.CardCorner) { lit } else Modifier)
                .clip(if (disc) CircleShape else RoundedCornerShape(Yt.CardCorner))
                .background(if (com.lumera.app.os.NeonOs.active) androidx.compose.ui.graphics.lerp(Yt.Raised, Color.White, 0.10f * lit) else androidx.compose.ui.graphics.lerp(Yt.Raised, Color.White, lit))
                // (no rim at rest, a plate like a card's picture: beside a focused card its line read
                // as a second focus ring; looks critic round 26, m-116)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
                .focusProperties { right = FocusRequester.Cancel }
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            val ink = if (com.lumera.app.os.NeonOs.active) Yt.Text else androidx.compose.ui.graphics.lerp(Yt.Text, Color(0xFF0F0F0F), lit)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("See all", style = Yt.body(if (disc && small != null) 14.sp else 17.sp, ink, FontWeight.SemiBold))
                Text(count, style = Yt.body(if (disc && small != null) 11.sp else 13.sp, ink.copy(alpha = 0.66f)).copy(fontFeatureSettings = "tnum"))
            }
        }
    }
}

/** A thin white arc turning while something loads. */
@Composable
fun NeonSpinner(modifier: Modifier = Modifier, size: Dp = 40.dp, color: Color = Yt.Text) {
    val angle by rememberInfiniteTransition(label = "spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "a")
    Canvas(modifier.size(size)) {
        val w = 3.dp.toPx()
        val arcSize = Size(this.size.width - w * 2, this.size.height - w * 2)
        drawArc(Color.White.copy(alpha = 0.14f), 0f, 360f, false, Offset(w, w), arcSize, style = Stroke(w))
        drawArc(Yt.Glow, angle, 90f, false, Offset(w, w), arcSize, style = Stroke(w * 2.8f, cap = StrokeCap.Round), alpha = 0.22f)
        drawArc(Yt.GlowCore, angle, 90f, false, Offset(w, w), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** A gentle intro: fades and lifts content in once it first appears. */
@Composable
fun rememberEntrance(key: Any?): Animatable<Float, *> {
    val a = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { a.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 180f)) }
    return a
}

@Composable
fun SectionTitle(text: String, eyebrow: String? = null, modifier: Modifier = Modifier, /** Neon Tokyo OS: the most lines it may take, cut after them */ lines: Int = Int.MAX_VALUE) {
    Column(modifier) {
        if (eyebrow != null) Text(eyebrow, style = YtType.eyebrow(11.sp), maxLines = lines, overflow = TextOverflow.Ellipsis)
        Text(text, style = YtType.headline(28.sp), maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(horizontal = LocalYtGutter.current, vertical = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = Yt.body(16.sp, Yt.Muted))
    }
}

/**
 * Rows of empty cards in the feed's own layout while it loads, so the page has its shape from the
 * first moment and the cards simply fill in, rather than a lone spinner and then a jump.
 */
@Composable
fun YtSkeletonRows(
    square: Boolean = false, modifier: Modifier = Modifier,
    /** Neon Tokyo OS: the page is one a wide card leads: its shape stands first, so nothing jumps when it comes */
    lead: Boolean = false,
    /** ... with no plate, its picture behind the page ([LeadStage]) */
    bare: Boolean = false
) {
    val glow by rememberInfiniteTransition(label = "skeleton").animateFloat(
        0.45f, 0.8f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow"
    )
    // (what is here within the blink of the press shows no waiting at all: [com.lumera.app.os.OsSteady]; critic round 74)
    val late = remember { Animatable(if (com.lumera.app.os.NeonOs.active) 0f else 1f) }
    if (com.lumera.app.os.NeonOs.active) LaunchedEffect(Unit) { delay(com.lumera.app.os.OsSteady.AFTER); late.animateTo(1f, tween(140)) }
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .graphicsLayer {
                alpha = glow * late.value
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
    ) {
        // (as [YtLeadCard] stands: its plate, its two lines and its two buttons)
        if (lead) Box(
            Modifier.padding(start = LocalYtGutter.current, end = 55.dp, bottom = 8.dp).fillMaxWidth().height(212.dp)
                .then(if (bare) Modifier else Modifier.background(Color(0x1AFFFFFF), RoundedCornerShape(22.dp))), contentAlignment = Alignment.CenterStart
        ) {
            Column(Modifier.padding(start = if (bare) 0.dp else 28.dp)) {
                Box(Modifier.width(110.dp).height(10.dp).background(Color(0x1AFFFFFF), RoundedCornerShape(5.dp)))
                Box(Modifier.padding(top = 14.dp).width(320.dp).height(22.dp).background(Color(0x1FFFFFFF), RoundedCornerShape(11.dp)))
                Box(Modifier.padding(top = 12.dp).width(200.dp).height(12.dp).background(Color(0x14FFFFFF), RoundedCornerShape(6.dp)))
                Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.width(104.dp).height(43.dp).background(Color(0x1FFFFFFF), RoundedCornerShape(21.5.dp)))
                    Box(Modifier.width(if (bare) 46.dp else 132.dp).height(43.dp).background(Color(0x14FFFFFF), RoundedCornerShape(21.5.dp)))
                    if (bare) Box(Modifier.width(46.dp).height(43.dp).background(Color(0x14FFFFFF), RoundedCornerShape(21.5.dp)))
                }
            }
        }
        repeat(if (lead) 2 else 3) { r ->
            Box(Modifier.padding(start = LocalYtGutter.current, top = 6.dp, bottom = 12.dp).width(if (r == 0) 180.dp else 130.dp).height(14.dp).background(Color(0x1FFFFFFF), RoundedCornerShape(7.dp)))
            // (Neon Tokyo OS: on past the screen's edge as the cards go, the last not squeezed into what was left)
            Row(Modifier.padding(start = LocalYtGutter.current, bottom = 22.dp).then(if (com.lumera.app.os.NeonOs.active) Modifier.wrapContentWidth(Alignment.Start, unbounded = true) else Modifier), horizontalArrangement = Arrangement.spacedBy(Yt.CardGap)) {
                repeat(if (com.lumera.app.os.NeonOs.active && square) 7 else 6) {
                    Column(Modifier.width(if (square) Yt.SquareCard else Yt.CardWidth)) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f)
                                .background(Color(0x1FFFFFFF), RoundedCornerShape(Yt.CardCorner))
                        )
                        Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f).height(11.dp).background(Color(0x1AFFFFFF), RoundedCornerShape(6.dp)))
                        Box(Modifier.padding(top = 6.dp).fillMaxWidth(0.5f).height(9.dp).background(Color(0x14FFFFFF), RoundedCornerShape(5.dp)))
                    }
                }
            }
        }
    }
}

/** Nothing at first, and there only once the wait is one: what is mostly quicker than that never shows as grey plates. */
@Composable
internal fun Modifier.lateIn(afterMs: Long = 900, over: Int = 260): Modifier {
    val late = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(afterMs); late.animateTo(1f, tween(over)) }
    return graphicsLayer { alpha = late.value }
}

/** Neon Tokyo OS: a row of cards on their way, as the cards will stand. */
@Composable
internal fun CardsComing(modifier: Modifier = Modifier, square: Boolean = false) {
    val breath = com.lumera.app.os.rememberOsBreath()
    Row(modifier.wrapContentWidth(Alignment.Start, unbounded = true), horizontalArrangement = Arrangement.spacedBy(Yt.CardGap)) {
        repeat(if (square) 7 else 6) {
            Column(Modifier.width(if (square) Yt.SquareCard else Yt.CardWidth)) {
                Box(Modifier.fillMaxWidth().aspectRatio(if (square) 1f else 16f / 9f).osGhost(breath, Yt.CardCorner))
                Box(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f).height(11.dp).osGhost(breath, 6.dp))
                Box(Modifier.padding(top = 7.dp).fillMaxWidth(0.5f).height(9.dp).osGhost(breath, 5.dp))
            }
        }
    }
}

/** Neon Tokyo OS: an account with no picture of its own: its first letter in a quiet colour that is always its own. */
@Composable
internal fun InitialDisc(name: String, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val letter = remember(name) { name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "\u2022" }
    val ground = remember(name) { DISCS[(name.trim().lowercase().hashCode() and 0x7FFFFFFF) % DISCS.size] }
    Box(modifier.size(size).background(ground, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
        // (in the disc's middle by its letter alone: no line height of its own)
        Text(letter, style = Yt.body((size.value * 0.46f).sp, Color.White, FontWeight.SemiBold).copy(lineHeight = (size.value * 0.5f).sp), maxLines = 1)
    }
}
private val DISCS = listOf(Color(0xFF7A4A9E), Color(0xFF2F6F8F), Color(0xFF8A5A2B), Color(0xFF3E7A56), Color(0xFF9A3F5C), Color(0xFF4A5BA8))

/** Neon Tokyo OS: an album's or playlist's page while it is on its way: its cover, its words and its songs' lines where they come to stand. */
@Composable
internal fun AlbumWaiting(title: String, eyebrow: String) {
    val glow by rememberInfiniteTransition(label = "albumWaiting").animateFloat(
        0.45f, 0.8f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow"
    )
    val soft = Modifier.graphicsLayer { alpha = glow; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha }
    @Composable fun bar(w: androidx.compose.ui.unit.Dp, h: androidx.compose.ui.unit.Dp, m: Modifier = Modifier) =
        Box(m.then(soft).size(w, h).background(Color(0x1AFFFFFF), RoundedCornerShape(h / 2)))
    Column(Modifier.fillMaxSize().padding(top = 44.dp, start = LocalYtGutter.current, end = LocalYtGutter.current)) {
        Row(Modifier.padding(bottom = 22.dp)) {
            Box(soft.size(208.dp).background(Color(0x1FFFFFFF), RoundedCornerShape(14.dp)))
            Spacer(Modifier.width(28.dp))
            Column(Modifier.height(208.dp)) {
                Text(eyebrow, style = YtType.eyebrow(11.sp))
                if (title.isNotBlank()) CutText(title, style = YtType.headline(30.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                else bar(300.dp, 24.dp, Modifier.padding(top = 10.dp))
                bar(220.dp, 11.dp, Modifier.padding(top = 14.dp))
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { listOf(96, 88, 80, 72).forEach { bar(it.dp, 43.dp) } }
            }
        }
        SongsComing()
    }
}

/** Neon Tokyo OS: what a YouTube card shows while its picture is on the way. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.ytWaiting(channel: Boolean, mark: Color = Color.White.copy(alpha = 0.1f), cut: Color = Yt.Raised, glyph: Boolean = true) {
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.Transparent), 0f, size.height * 0.7f))
    if (!glyph) return
    val c = center
    if (channel) {
        val r = size.minDimension
        drawCircle(mark, radius = r * 0.13f, center = androidx.compose.ui.geometry.Offset(c.x, c.y - r * 0.08f))
        drawArc(
            mark, startAngle = 180f, sweepAngle = 180f, useCenter = true,
            topLeft = androidx.compose.ui.geometry.Offset(c.x - r * 0.24f, c.y + r * 0.1f),
            size = androidx.compose.ui.geometry.Size(r * 0.48f, r * 0.36f)
        )
        return
    }
    val h = size.minDimension * 0.22f
    val w = h * 1.42f
    drawRoundRect(
        mark,
        topLeft = androidx.compose.ui.geometry.Offset(c.x - w / 2f, c.y - h / 2f),
        size = androidx.compose.ui.geometry.Size(w, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.28f)
    )
    val t = h * 0.22f
    val play = androidx.compose.ui.graphics.Path().apply {
        moveTo(c.x - t * 0.8f, c.y - t)
        lineTo(c.x + t * 1.1f, c.y)
        lineTo(c.x - t * 0.8f, c.y + t)
        close()
    }
    drawPath(play, cut)
}

/**
 * Neon Tokyo OS: a card's grey line one step shorter. A channel of two ("Warner Bros. and The Lord
 * of the Rings") keeps the first; then the last part goes (how long ago, then the views); a channel
 * alone loses whole words from its end, never cut mid-word.
 */
/**
 * Neon Tokyo OS: a line cut with "…" ends on its last word, never on a space before the dots
 * ("Madison …", "States. …"): where the cut falls at a space, the words up to it are set again with
 * the dots right after them (looks critic round 30). Elsewhere as a plain Text.
 */
@Composable
internal fun CutText(
    text: String, style: TextStyle = androidx.compose.material3.LocalTextStyle.current, modifier: Modifier = Modifier, maxLines: Int = 1,
    @Suppress("UNUSED_PARAMETER") overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: androidx.compose.ui.text.style.TextAlign? = null,
    /** How far its longest line reaches, in px from its start, each time it is laid out. */
    onReach: (Float) -> Unit = {}
) {
    if (!com.lumera.app.os.NeonOs.active) { Text(text, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier, textAlign = textAlign); return }
    var shown by remember(text) { mutableStateOf(text) }
    var passes by remember(text) { mutableStateOf(0) }
    // (a cut text over two lines or more set again with balanced lines: the cut left one word and
    // its dots alone on the last line; looks critic round 35, m-115)
    val cutStyle = if (shown != text && maxLines >= 2) style.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading) else style
    Text(
        shown, style = cutStyle, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier, textAlign = textAlign,
        onTextLayout = { r ->
            onReach((0 until r.lineCount).maxOfOrNull { r.getLineRight(it) } ?: 0f)
            if (shown == text && r.lineCount > 0) {
                val last = minOf(r.lineCount, maxLines) - 1
                if (r.isLineEllipsized(last)) cutAtWord(text, r.getLineStart(last), r.getLineEnd(last, visibleEnd = true))?.let { shown = it }
            }
            // (a cut that still runs out, its own dots pushing the last word past the edge, cut again
            // at the word before, twice more at most: looks critic round 36 found the platform's dots
            // mid-word after the first cut, m-140)
            else if (shown != text && passes < 2 && r.lineCount > 0) {
                val last = minOf(r.lineCount, maxLines) - 1
                if (r.isLineEllipsized(last)) {
                    passes++
                    val base = shown.removeSuffix("\u2026")
                    val end = minOf(r.getLineEnd(last, visibleEnd = true), base.length - 1)
                    if (end > r.getLineStart(last)) cutAtWord(base, r.getLineStart(last), end)?.takeIf { it.length < shown.length }?.let { shown = it }
                }
            }
        }
    )
}

/**
 * Neon Tokyo OS: a line of facts, "Red Arcade · 22M views · 2y ago": one that doesn't fit gives up its
 * last fact whole, never half of it ("22M views…"; looks critic round 45). The first alone is cut as any.
 */
@Composable
internal fun FactsText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val parts = remember(text) { text.split("\u00B7").map { it.trim() }.filter { it.isNotEmpty() } }
    var kept by remember(text) { androidx.compose.runtime.mutableIntStateOf(parts.size) }
    if (kept <= 1) CutText(parts.firstOrNull().orEmpty(), style = style, maxLines = 1, modifier = modifier)
    else Text(
        parts.take(kept).joinToString("  \u00B7  "), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier,
        onTextLayout = { r -> if (r.lineCount > 0 && r.isLineEllipsized(0) && kept > 1) kept-- }
    )
}

/** The marks taken off a cut line's end before its dots, with the spaces round them. */
private const val CUT_TRIM = "\u00B7-|,:;/&([\u3010.\u2013\u2014+\u300C\u300E"

/**
 * Where a line cut with "…" at [end] (its last line from [lineStart]) should stop instead: at the
 * end of its last whole word, without the space, full stop, dash or bracket before the dots (looks
 * critic rounds 30 and 31: "hard rock an…", "States.…", "Queen (…"). A word cut in the middle goes
 * back to the word before, unless that would give up more than two fifths of the line (one long
 * word, or writing without spaces, is cut where it ends). Null: nothing to change.
 */
internal fun cutAtWord(text: String, lineStart: Int, end: Int): String? {
    val e = end.coerceIn(0, text.length)
    if (e <= 0) return null
    val atSpace = text[e - 1].isWhitespace() || (e < text.length && text[e].isWhitespace())
    var stop = e
    val lineLen = (e - lineStart).coerceAtLeast(1)
    // (a cut inside a bracket's words ends before the bracket, the name whole, when that leaves a
    // fair part of the line: "Name (Remastere…" and "Name (From…" read as broken; looks critic
    // round 33, m-140)
    val open = text.lastIndexOfAny(charArrayOf('(', '[', '\u3010', '\uFF08'), e - 1)
    val closed = open >= 0 && text.indexOfAny(charArrayOf(')', ']', '\u3011', '\uFF09'), open) in open until e
    // (any name of four letters or more before it is enough: "Maniac (From "Flashda…" kept the
    // bracket, the name being under a third of the line; run 707's Related, m-140)
    val inBracket = open > lineStart && !closed && (open - lineStart >= 4 || lineStart > 0)
    // (and a bracket that opens the last line itself: the line above ends "…", the name whole,
    // never a last line of "(From the…" alone; looks critic round 34)
    val opensLine = lineStart > 0 && open >= lineStart && !closed && text.substring(lineStart, open).isBlank()
    if (inBracket || opensLine) stop = open
    else if (!atSpace) {
        val sp = (e - 1 downTo lineStart.coerceAtLeast(0) + 1).firstOrNull { text[it].isWhitespace() } ?: -1
        if (sp > lineStart && e - sp <= maxOf(4, (lineLen * 2) / 5)) stop = sp
    }
    // (spaces and marks taken off together, so "Name, (" ends "Name…", not "Name,…": looks critic
    // round 32 found a comma before the dots, m-91/m-92)
    val head = text.substring(0, stop).trimEnd { it.isWhitespace() || it in CUT_TRIM }
    if (head.isEmpty()) return null
    // (a bracket that ends the name, taken off whole: the name is whole without it, so it ends as
    // one, no dots; looks critic round 45)
    if (stop == open && (inBracket || opensLine)) {
        val close = text.indexOfAny(charArrayOf(')', ']', '\u3011', '\uFF09'), open)
        if (close >= 0 && text.substring(close + 1).isBlank() && head.last() !in ".,") return head
    }
    // (cut mid-word with nowhere to go back to, and nothing to take off: as the line cut itself)
    if (!atSpace && stop == e && head.length == e) return null
    return head + "\u2026"
}

/** The kinds a music list's line names ("Album", "Single"…), kept when its line is shortened. */
internal val LIST_KINDS = setOf("album", "single", "ep", "playlist", "mix")

/**
 * A line given up word by word ends without a mark before its dots, nor inside a bracket it opened
 * and never closed: looks critic round 36 found "Neon City Pop (…" under a card, m-108.
 */
internal fun cutEnd(t: String): String {
    var s = t.trimEnd(',', '&', '-', '|', ':', '\u00B7', ' ', '\u2026', '(', '[', '\uFF08', '\u3010')
    val open = maxOf(s.lastIndexOf('('), s.lastIndexOf('['), s.lastIndexOf('\uFF08'), s.lastIndexOf('\u3010'))
    val close = maxOf(s.lastIndexOf(')'), s.lastIndexOf(']'), s.lastIndexOf('\uFF09'), s.lastIndexOf('\u3011'))
    if (open > 0 && open > close) s = s.substring(0, open).trimEnd(',', '&', '-', '|', ':', '\u00B7', ' ')
    return s.ifEmpty { t.trimEnd() } + "\u2026"
}

internal fun ytShorter(parts: List<String>): List<String> {
    if (parts.isEmpty()) return parts
    // (Neon Tokyo OS, the kind first: the name after it gives way word by word; a name of one word
    // that won't fit beside the kind shows alone, whole, the cover saying the rest; looks critic
    // round 33, m-110)
    if (parts.size == 2 && parts.first().lowercase() in LIST_KINDS && parts.last().lowercase() !in LIST_KINDS) {
        val words = parts.last().trimEnd('\u2026').split(' ').filter { it.isNotEmpty() }
        if (words.size >= 2) return listOf(parts.first(), cutEnd(words.dropLast(1).joinToString(" ")))
        // (one word: cut letter by letter beside its kind while five letters stay, as its
        // neighbours keep theirs; looks critic round 36 found "ForeverSongs" alone among
        // "Album · Queen", m-110)
        val bare = parts.last().trimEnd('\u2026')
        val cut = maxOf(2, bare.length / 6)
        return if (bare.length - cut >= 5) listOf(parts.first(), bare.dropLast(cut).trimEnd() + "\u2026") else listOf(parts.last())
    }
    val first = parts.first()
    val joint = Regex("\\s+(and|&|feat\\.?|ft\\.)\\s+", RegexOption.IGNORE_CASE).find(first)
    if (joint != null && joint.range.first > 0 && first.length > 22) return listOf(first.substring(0, joint.range.first)) + parts.drop(1)
    // (a list's kind, "Single", "Album", "EP", stays: the name gives way word by word before it;
    // looks critic round 29 found "D-Man the…" with its kind gone)
    val kinds = LIST_KINDS
    if (parts.size == 2 && parts.last().lowercase() in kinds && first.split(' ').size >= 2) {
        val words = first.split(' ')
        return listOf(cutEnd(words.dropLast(1).joinToString(" ")), parts.last())
    }
    // (and a name of one word gives way letter by letter, never the kind: looks critic round 31
    // found "ForeverSongs" alone where its line said Album, m-110)
    if (com.lumera.app.os.NeonOs.active && parts.size == 2 && parts.last().lowercase() in kinds) {
        val bare = first.trimEnd('\u2026')
        val cut = maxOf(2, bare.length / 6)
        // (while five letters or more of it stay: a name cut shorter reads as no name)
        if (bare.length - cut >= 5) return listOf(bare.dropLast(cut).trimEnd() + "\u2026", parts.last())
    }
    // (a longer line gives up its last part that is not the kind first: the year before "Album")
    if (com.lumera.app.os.NeonOs.active && parts.size > 2 && parts.any { it.lowercase() in kinds }) {
        val drop = parts.indices.drop(1).lastOrNull { parts[it].lowercase() !in kinds }
        if (drop != null) return parts.filterIndexed { i, _ -> i != drop }
    }
    // (a video's line gives up how long ago first, then its channel word by word: its views, or how
    // many watch, are what tells one card from the next, and went before the channel gave way at
    // all; looks critic round 46, m-152/m-119)
    if (com.lumera.app.os.NeonOs.active && parts.size == 2 && Regex("\\b(views?|watching)$", RegexOption.IGNORE_CASE).containsMatchIn(parts.last())) {
        val bare = first.trimEnd('\u2026')
        val w = bare.split(' ').filter { it.isNotEmpty() }
        if (w.size >= 2) return listOf(cutEnd(w.dropLast(1).joinToString(" ")), parts.last())
        val cut = maxOf(2, bare.length / 6)
        if (bare.length - cut >= 5) return listOf(bare.dropLast(cut).trimEnd() + "\u2026", parts.last())
    }
    if (parts.size > 1) return parts.dropLast(1)
    val words = first.split(' ')
    if (words.size < 2) return parts
    // (with an ellipsis where the words stop: "LOS DOS DE" read as a whole name; looks critic round 5)
    return listOf(cutEnd(words.dropLast(1).joinToString(" ")))
}

/**
 * What a YouTube look's night holds besides its colours ([YtScene]): drawn behind everything, once,
 * faint enough that the pictures stay the brightest thing on the screen.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.ytScene(scene: YtScene) {
    val w = size.width
    val h = size.height
    when (scene) {
        YtScene.None -> Unit
        YtScene.Spotlight -> {
            // The house lights down: one warm light from above the middle, the corners going dark
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0xFFFFC98A).copy(alpha = 0.17f), Color(0xFFFFB86B).copy(alpha = 0.06f), Color.Transparent),
                    center = Offset(w * 0.55f, -h * 0.12f), radius = w * 0.62f
                )
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                    center = Offset(w * 0.5f, h * 0.42f), radius = w * 0.78f
                )
            )
        }
        YtScene.Horizon -> {
            // A grid running out to a lit horizon along the foot, and the striped sun of an 80s
            // sleeve setting behind the top right corner, where the page has no words. The
            // horizon is a soft glow, not a line, and the grid comes up out of nothing: as hard
            // lines they ran through the rows' titles as the page scrolled (round 17)
            // (low, in the foot the rows keep clear of: round 19 found the sun's bands crossing titles)
            val horizon = h * 0.955f
            val hair = 1.dp.toPx()
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0xFFFF5FB8).copy(alpha = 0.13f), Color(0xFF7A2CFF).copy(alpha = 0.10f), Color.Transparent),
                    startY = horizon - h * 0.16f, endY = horizon + h * 0.06f
                )
            )
            // (no drawn line along the horizon: round 22 saw it run between the Shorts row's name
            // and its cards; the glow band alone says where the sky meets the grid)
            val line = Color(0xFFC77DFF)
            val vanish = Offset(w * 0.55f, horizon)
            for (i in -9..9) {
                val x = vanish.x + i * w * 0.11f
                drawLine(
                    Brush.verticalGradient(listOf(line.copy(alpha = 0f), line.copy(alpha = 0.12f)), startY = horizon, endY = h),
                    vanish.copy(x = vanish.x + i * w * 0.012f), Offset(x, h), strokeWidth = hair
                )
            }
            var y = 0.03f
            while (y < 1f) {
                val yy = horizon + (h - horizon) * y
                drawLine(line.copy(alpha = 0.03f + 0.11f * y), Offset(0f, yy), Offset(w, yy), strokeWidth = hair)
                y = y * 1.75f + 0.02f
            }
            // The sun just set: its light left on the horizon, gold where it went down and pink
            // round that, rather than the striped disc itself (rounds 18 to 21: wherever the disc
            // sat, a row's title or cards came across it as the page scrolled; round 21 saw it
            // peeking out between the Gaming and Shorts rows)
            val c = Offset(w * 0.8f, horizon + h * 0.02f)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFFFFC46B).copy(alpha = 0.22f), Color(0xFFFF6FA8).copy(alpha = 0.12f), Color(0xFF7A2CFF).copy(alpha = 0.04f), Color.Transparent),
                    center = c, radius = w * 0.2f
                ),
                radius = w * 0.2f, center = c
            )
        }
        YtScene.Lanterns -> {
            // A side street at night: red rising from the lanterns below, the sky above darker
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color(0xFFE0102F).copy(alpha = 0.12f), Color(0xFFFF2E4D).copy(alpha = 0.26f)),
                    startY = 0f, endY = h
                )
            )
            for ((cx, r) in listOf(0.12f to 0.30f, 0.62f to 0.36f, 0.95f to 0.26f)) {
                drawRect(
                    Brush.radialGradient(
                        listOf(Color(0xFFFF4D63).copy(alpha = 0.15f), Color.Transparent),
                        center = Offset(w * cx, h * 1.04f), radius = w * r
                    )
                )
            }
            // Strings of paper lanterns along the top, in the gap between the page's heading and
            // the buttons on the right (round 17: the red light alone showed no lanterns at all):
            // a far string, small and dim, behind a near one whose lanterns differ a little in
            // size and hang, each round paper lit from inside (round 45: five flat ovals in a row
            // read as clip art)
            fun string(x0: Float, x1: Float, sag: Float, top: Float, scale: Float, glow: Float, hangs: List<Float>) {
                fun along(t: Float): Offset {
                    // a quadratic hang from just above the top edge, lowest in the middle
                    val u = 1f - t
                    return Offset(u * u * x0 + 2f * u * t * (x0 + x1) / 2f + t * t * x1, top - 2f * u * u + 2f * u * t * sag - 2f * t * t)
                }
                val cord = androidx.compose.ui.graphics.Path().apply {
                    moveTo(along(0f).x, along(0f).y)
                    for (i in 1..24) along(i / 24f).let { lineTo(it.x, it.y) }
                }
                drawPath(cord, Color(0xFF2A0A10).copy(alpha = 0.7f * glow), style = Stroke(1.2.dp.toPx() * scale))
                hangs.forEachIndexed { i, t ->
                    // (each a little its own: sizes and drops from a fixed pattern, so the string
                    // is never a row of copies)
                    val k = scale * floatArrayOf(0.9f, 1.06f, 0.96f, 1.12f, 0.92f)[i % 5]
                    val lw = w * 0.022f * k
                    val lh = lw * 1.3f
                    val drop = floatArrayOf(6f, 10f, 4f, 8f, 5f)[i % 5].dp.toPx() * scale
                    val hang = along(t)
                    val c = Offset(hang.x, hang.y + drop + lh / 2f)
                    drawLine(Color(0xFF2A0A10).copy(alpha = 0.7f * glow), hang, Offset(c.x, c.y - lh / 2f), strokeWidth = 1.dp.toPx() * scale)
                    // its glow on the night round it, warm at the heart
                    drawCircle(
                        Brush.radialGradient(listOf(Color(0xFFFF6A5C).copy(alpha = 0.34f * glow), Color(0xFFFF2E4D).copy(alpha = 0.12f * glow), Color.Transparent), center = c, radius = lw * 2.8f),
                        radius = lw * 2.8f, center = c
                    )
                    // the paper body, lit from inside: a hot core low in the middle, deep red at its rim
                    drawOval(
                        Brush.radialGradient(
                            listOf(Color(0xFFFFE0B8), Color(0xFFFF7A5E), Color(0xFFE81E3C), Color(0xFF8E0C22)),
                            center = Offset(c.x, c.y + lh * 0.06f), radius = lh * 0.6f
                        ),
                        topLeft = Offset(c.x - lw / 2f, c.y - lh / 2f), size = androidx.compose.ui.geometry.Size(lw, lh), alpha = 0.86f * glow
                    )
                    // its ribs, curved round the paper's belly, and a soft sheen down one side
                    for (r in listOf(-0.32f, -0.12f, 0.12f, 0.32f)) {
                        val rib = androidx.compose.ui.graphics.Path().apply {
                            moveTo(c.x + lw * r * 0.45f, c.y - lh * 0.45f)
                            quadraticTo(c.x + lw * r * 1.5f, c.y, c.x + lw * r * 0.45f, c.y + lh * 0.45f)
                        }
                        drawPath(rib, Color(0xFF6E0818).copy(alpha = 0.32f * glow), style = Stroke(0.8.dp.toPx() * scale))
                    }
                    drawOval(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.16f * glow), Color.Transparent), startX = c.x - lw * 0.42f, endX = c.x - lw * 0.05f),
                        topLeft = Offset(c.x - lw * 0.42f, c.y - lh * 0.36f), size = androidx.compose.ui.geometry.Size(lw * 0.37f, lh * 0.72f)
                    )
                    // dark caps top and foot, and a short gold tassel
                    val cap = androidx.compose.ui.geometry.Size(lw * 0.52f, lh * 0.1f)
                    drawRoundRect(Color(0xFF2A0A10), topLeft = Offset(c.x - cap.width / 2f, c.y - lh / 2f - cap.height * 0.4f), size = cap, cornerRadius = androidx.compose.ui.geometry.CornerRadius(cap.height / 3f), alpha = 0.9f * glow)
                    drawRoundRect(Color(0xFF2A0A10), topLeft = Offset(c.x - cap.width / 2f, c.y + lh / 2f - cap.height * 0.6f), size = cap, cornerRadius = androidx.compose.ui.geometry.CornerRadius(cap.height / 3f), alpha = 0.9f * glow)
                    drawLine(Color(0xFFFFC34D).copy(alpha = 0.65f * glow), Offset(c.x, c.y + lh / 2f), Offset(c.x, c.y + lh / 2f + lh * 0.32f), strokeWidth = 1.3.dp.toPx() * scale)
                }
            }
            // the far string first, higher and smaller, then the near one over it; both across
            // the street's width, each far lantern in the gap between two near ones (round 46:
            // they filled only the middle, and one far lantern stood half behind a near one)
            // (round 47: the right edge still stood bare past x 0.87: both cords now run on past the
            // screen's edge, the near lanterns to x 0.95, the far ones between them)
            // (no lantern where Home's time pill and its words stand, x 0.3 to 0.7: one hung over "1 h 2
            // min"; the far string there close under the screen's edge; whole-OS critic round 58)
            // (round 61: they hung through the page's heading at the left and the buttons' words at
            // the right: both strings now hang only over the middle of the street, x 0.35 to 0.75,
            // the near one's lanterns at its two ends, clear of the time pill between them)
            string(w * 0.33f, w * 0.77f, h * 0.012f, -2f, 0.62f, 0.5f, listOf(0.2f, 0.35f, 0.5f, 0.65f, 0.8f))
            string(w * 0.34f, w * 0.76f, h * 0.05f, 0f, 0.86f, 1f, listOf(0.06f, 0.94f))
        }
    }
}

/**
 * The left keyline of rows and words, [Yt.Gutter] beside the menu. Neon Tokyo OS: a page of its
 * own (a channel, an album) gives [YtPageGutter], Home's keyline (73 px at 1080p): whole-OS critic
 * round 55 found 54 px there, under Home's 73 and the film app's 64.
 */
internal val LocalYtGutter = androidx.compose.runtime.staticCompositionLocalOf { Yt.Gutter }

/** Neon Tokyo OS: where what is new is looked for (a search, Subscriptions) a card's line keeps its age before its views. */
/** Neon Tokyo OS: the size of the round channels in a row that only leads on to what is under it (Subscriptions'), null: as large as sleeves. */
internal val LocalYtDisc = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.unit.Dp?> { null }

internal val LocalYtKeepsAge = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Neon Tokyo OS: a page of pictures first (Home, Explore, Subscriptions): under a card out of focus stand one line of its title and whose it is. */
internal val LocalYtCalm = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Neon Tokyo OS: every card of this row is a list: none of them says so. */
internal val LocalYtAllLists = androidx.compose.runtime.staticCompositionLocalOf { false }

/** [parts] without the views, where the age stands after them (null: one of the two isn't there). */
internal fun withoutViews(parts: List<String>): List<String>? {
    val views = parts.indexOfFirst { it.endsWith(" views", ignoreCase = true) || it.endsWith(" view", ignoreCase = true) }
    return if (views > 0 && parts.any { it.endsWith(" ago") }) parts.filterIndexed { i, _ -> i != views } else null
}

/** Neon Tokyo OS: the channel whose own page this is (its name is left off its cards there). */
internal val LocalYtOwnChannel = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

/**
 * Neon Tokyo OS: the one kind of list a row holds, by its name ("Albums": "album"), left off its
 * cards' lines, where every card said it again ("Album · 2019" under "Albums": looks critic round 13).
 */
/** Neon Tokyo OS: the remote is among the rows: only the one it is in speaks up, the others' words stand back ("one voice", looks critic round 72). */
internal val LocalYtOneVoice = androidx.compose.runtime.compositionLocalOf { false }
/** How strong the words of this row are now, read as they are drawn. */
internal val LocalYtVoice = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.State<Float>?> { null }

internal val LocalYtRowWord = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }
/** Neon Tokyo OS: the row's title line count, shared by its cards (none: a grid, which keeps two). */
internal val LocalYtRowLines = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableIntState?> { null }

/** Neon Tokyo OS: the [YtRow.type] of the row a card stands in (one of the TV's own playlists says which). */
internal val LocalYtRowType = androidx.compose.runtime.staticCompositionLocalOf { 0 }

/** Neon Tokyo OS, signed in: the row of one of the account's lists a card stands in ([com.lumera.app.youtube.YtLists]). */
internal val LocalYtAccountRow = androidx.compose.runtime.compositionLocalOf<com.lumera.app.youtube.YtRow?>(androidx.compose.runtime.referentialEqualityPolicy()) { null }

/** Neon Tokyo OS: the card stands on its own list's page (its menu leaves out "Open"). */
internal val LocalYtListPage = androidx.compose.runtime.staticCompositionLocalOf { false }

internal fun rowWord(title: String): String? = when (title.trim().lowercase()) {
    "albums" -> "album"
    "singles" -> "single"
    "eps" -> "ep"
    "playlists", "featured on", "community playlists" -> "playlist"
    else -> null
}
internal val YtPageGutter = 55.dp

/**
 * Neon Tokyo OS: a title's spaced dashes and bars held to the words on both sides, so no line
 * starts or ends with one: held to the word after, a line began with a blank or a dash (looks
 * critic round 13: " Official Trailer | Netflix", "- Official Trailer"), held to the word before, a
 * line ended with one (whole-OS critic round 55: "(Part 2) -" over "Rick Astley"). The word joiner
 * keeps the break out of the gap between the mark and the no-break space after it.
 */
/**
 * Neon Tokyo OS: a card title broken inside a word, between two letters ("Se / lf-Made"): a glued
 * last run wider than the card was split to fit (looks critic round 18, m-109).
 */
/**
 * Neon Tokyo OS: a live video's title without the red dot and "LIVE" it starts with ("🔴LIVE |
 * Name" → "Name"), its badge saying so already; the title as it was if nothing would be left.
 */
internal fun liveTitle(t: String): String {
    val cut = t.replaceFirst(Regex("^\\s*(?:\uD83D\uDD34|\u2B55|\u25CF)?\\s*(?:[\\[(]?LIVE(?:\\s*NOW)?\\b[\\])]?\\s*(?:[|:\\-\u2013\u2014!]+\\s*)?)?", RegexOption.IGNORE_CASE), "")
    return cut.ifBlank { t }
}

internal fun brokeInWord(r: androidx.compose.ui.text.TextLayoutResult): Boolean {
    val t = r.layoutInput.text.text
    for (i in 0 until r.lineCount - 1) {
        val e = r.getLineEnd(i, visibleEnd = false)
        if (e in 1 until t.length && t[e - 1].isLetterOrDigit() && t[e].isLetterOrDigit()) return true
    }
    return false
}

/** Neon Tokyo OS: " - " kept to the word before it, the line free to break after it (no line starts with a dash). */
internal fun dashToWordBefore(t: String): String =
    listOf(" - ", " \u2013 ", " \u2014 ").fold(t) { acc, mark -> acc.replace(mark, "\u00A0" + mark.trim() + " ") }

internal fun titleBreaks(t0: String): String = halfWidthLatin(t0).let { t ->
    // (with the bars of other scripts too, "\u2502" and the full-width "\uFF5C": run 636's countdown
    // card began its second line with one; looks critic round 23, m-98)
    listOf(" - ", " \u2013 ", " \u2014 ").fold(t) { acc, mark -> acc.replace(mark, "\u00A0" + mark.trim() + "\u2060\u00A0") }
        // (a bar keeps to the word before it but lets the line break after it, "Trailer |" over
        // "In Theatres": held to both sides, the line broke inside the phrase after it instead;
        // looks critic round 37, m-71)
        .let { u -> listOf(" | ", " \u2502 ", " \uFF5C ", " \u00A6 ").fold(u) { acc, mark -> acc.replace(mark, "\u00A0" + mark.trim() + " ") } }
        // (a full-width bar set close, as East Asian titles have it, keeps to the word before)
        .replace(CLOSE_BAR) { m -> "\u2060" + m.value }
        // (and a number kept with the word it counts, "Season 2", "Part 3", "Ep. 12", never "Season"
        // at a line's end and "2" alone under it: looks critic round 14)
        .replace(NUMBERED) { m -> m.groupValues[1] + "\u00A0" + m.groupValues[2] }
        // (a full-width closing bracket has its own space: one more after it read as a double gap;
        // looks critic round 24, m-106)
        .let { fullWidthGaps(it) }
}

/**
 * Neon Tokyo OS: full-width Latin letters and digits ("ＫＹＯＴＯ １９８０") set as plain ones, the
 * Japanese and Chinese around them left as they are: wide digits broke inside "1980" and read as
 * spaced letters; looks critic round 28, m-107.
 */
internal fun halfWidthLatin(t: String): String {
    if (!com.lumera.app.os.NeonOs.active || t.none { it in '\uFF10'..'\uFF19' || it in '\uFF21'..'\uFF3A' || it in '\uFF41'..'\uFF5A' }) return t
    val b = StringBuilder(t.length)
    for (c in t) b.append(if (c in '\uFF10'..'\uFF19' || c in '\uFF21'..'\uFF3A' || c in '\uFF41'..'\uFF5A') (c.code - 0xFEE0).toChar() else c)
    return b.toString()
}

/**
 * Neon Tokyo OS: whether a title opens with a full-width bracket ("【MV】..."), whose own half-blank
 * pushed its first line right of its column; such titles are set with the font's half-width
 * punctuation ("halt"): looks critic round 26, m-106.
 */
internal fun opensFullWidth(t: String): Boolean = t.trimStart().firstOrNull()?.let { it in "\u3010\u300C\u300E\uFF08\u3008\u300A\u3014" } == true

/** Neon Tokyo OS: no space after a full-width closing bracket ("【MV】 Song" as "【MV】Song"), which carries its own. */
internal fun fullWidthGaps(t: String): String = t.replace(FULL_CLOSE_GAP, "$1")

// (never before a dash or a bar, "【MV】 - Song" keeps its spaced dash: function critic round 25)
private val FULL_CLOSE_GAP = Regex("([\u3011\u300D\u300F\uFF09\u3009\u300B\u3015])[ \u00A0]+(?=[^\\s\\-\u2013\u2014|\uFF5C/\u00B7])")

/** The last channel name's pattern: a page asks for one name on every card of it (function critic round 24). */
@Volatile private var ownNamePattern: Pair<String, Regex>? = null

/**
 * Neon Tokyo OS: [title] without the channel [own]'s name at its front ("Name - Song" as "Song"),
 * after a leading bracketed mark too ("[4K] Name - Song" as "[4K] Song"); unchanged when nothing
 * would be left.
 */
internal fun withoutOwnName(title: String, own: String?): String {
    val name = own?.trim().orEmpty()
    if (name.length < 2) return title
    val re = ownNamePattern?.takeIf { it.first == name }?.second
        // (the marks a title's dash holds once broken for the screen, no-break spaces and the word
        // joiner, taken as spaces: one was left in front of the song, a gap before every title
        // in the browse view's row; looks critic round 41, m-95)
        ?: Regex("^([\\s\u00A0\u2060]*[\\[(\u3010][^\\])\u3011]{1,24}[\\])\u3011][\\s\u00A0\u2060]*)?" + Regex.escape(name) + "[\\s\u00A0\u2060]*[-\u2013\u2014:|\u2502\uFF5C][\\s\u00A0\u2060]*", RegexOption.IGNORE_CASE).also { ownNamePattern = name to it }
    val m = re.find(title) ?: return title
    val rest = title.substring(m.range.last + 1).trim { it.isWhitespace() || it == '\u00A0' || it == '\u2060' }
    if (rest.length < 2) return title
    val mark = m.groupValues[1].trim { it.isWhitespace() || it == '\u00A0' || it == '\u2060' }
    // (a full-width bracket carries its own space)
    return if (mark.isEmpty()) rest else if (mark.last() == '\u3011') "$mark$rest" else "$mark $rest"
}

// (a bar already held by a no-break space before it is left as it is: round 38's tests found a
// second, joining mark put in front of it)
private val CLOSE_BAR = Regex("""(?<=[^\s\u00A0])[\u2502\uFF5C]""")
private val NUMBERED = Regex("""\b(Season|Part|Pt\.|Episode|Ep\.|Vol\.|Volume|Chapter|Book|Act|Day|Week|Round|Game|Level|No\.)\s+(\d+)""", RegexOption.IGNORE_CASE)


/** Neon Tokyo OS: a card title's last word kept with the one before it only when it is short (six letters at most). */
internal fun ytKeepLastWord(title: String): String {
    val t = title.trimEnd()
    val at = t.lastIndexOf(' ')
    if (at <= 0 || t.length - at - 1 > 6) return title
    return com.lumera.app.launcher.keepLastWord(title)
}

/** Neon Tokyo OS: the colour one gave it, a short line before its name while it rests: it was seen under the card in focus alone (critic round 78). */
private fun Modifier.ownColour(c: Color): Modifier = drawBehind {
    val w = 14.dp.toPx(); val h = 3.dp.toPx()
    drawRoundRect(c, Offset(0f, 8.5.dp.toPx() - h / 2f), Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2f))
}.padding(start = 20.dp)

/** Each card its own key wherever it stands, a repeat counted apart: what comes in over the card in focus never takes the focus off it. */
internal fun countedKeys(keys: List<String>): List<String> {
    val seen = HashMap<String, Int>()
    return keys.map { k -> val n = seen.merge(k, 1, Int::plus)!!; if (n == 1) k else "$k#$n" }
}

/**
 * Neon Tokyo OS: the white of what has the focus, apart from its size: gone in 50 ms, there 90 ms after,
 * so what it leaves is dark before what it comes to is lit. Elsewhere as the size goes ([spring]).
 */
@Composable
internal fun focusWhite(focused: Boolean, spring: Float): Float {
    if (!com.lumera.app.os.NeonOs.active) return spring
    val w by animateFloatAsState(
        if (focused) 1f else 0f,
        if (focused) tween(70, 20, androidx.compose.animation.core.LinearOutSlowInEasing) else tween(50, easing = androidx.compose.animation.core.LinearEasing), label = "white"
    )
    return w
}

/**
 * Neon Tokyo OS: a card taken out from its menu, of Watch later, a playlist or what is recommended,
 * hands the focus to the one that came into its place; it went to the page's first card.
 */
internal class Heir {
    val spot = FocusRequester()
    /** Where the card that is to have the focus stands, -1: none is. */
    var at by mutableStateOf(-1)
        private set
    private var key: String? = null
    private var place = 0
    private var lostAt = 0L
    private var toMenu = false
    private var has = false

    /** The card [key] at [place] has the focus. */
    fun held(key: String, place: Int) { this.key = key; this.place = place }

    /** Whether one of the cards has it. */
    fun focus(has: Boolean) {
        this.has = has
        if (has) { lostAt = 0L; holder = java.lang.ref.WeakReference(this) }
        else if (lostAt == 0L) { lostAt = android.os.SystemClock.uptimeMillis(); toMenu = YtCardMenu.shown.value != null }
    }

    /** The cards are now [keys]: is the one that had the focus gone, the next in its place gets it. */
    suspend fun handOver(keys: List<String>, last: Int = keys.lastIndex) {
        val k = key ?: return
        val now = android.os.SystemClock.uptimeMillis()
        // (gone before its menu had given the focus back, as one of the TV's own lists is)
        val byMenu = toMenu && lostAt != 0L && YtCardMenu.shown.value == null && now - YtCardMenu.closedAt < 1_000L
        if (keys.isEmpty() || k in keys || (lostAt != 0L && now - lostAt > 500L && !byMenu)) return
        // (left by an arrow for another row meanwhile: that one keeps it; critic round 78, a held Down jumped back up)
        if (!byMenu && !has && holder?.get()?.let { it !== this && it.has } == true) return
        at = place.coerceAtMost(last)
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        // (after the menu's own giving back, which finds no card and falls to the page's first)
        delay(if (byMenu) 140 else 40)
        runCatching { spot.requestFocus() }
        at = -1
    }

    private companion object { var holder: java.lang.ref.WeakReference<Heir>? = null }
}
