package com.lumera.app.youtube.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/**
 * A look for Neon Tokyo OS's YouTube: the night behind it, its panels and greys, and the light
 * focus is drawn in. YouTube's own red (the logo, progress, live) is the same in every one.
 * [ambient] looks also light the night with the colours of the video in focus.
 */
class YtLook(
    val key: String,
    val title: String,
    val blurb: String,
    val tags: List<String>,
    /** The top of the night, where the screen's light falls first. */
    val top: Color,
    val night: Color,
    val deep: Color,
    val panel: Color,
    val raised: Color,
    val muted: Color,
    val faint: Color,
    val glow: Color,
    val glowCore: Color,
    val glowDeep: Color,
    val ambient: Boolean = false,
    /** The focus rim's width (dp) and how much light spills round it (0 = a flat ring). */
    val rim: Float = 2.5f,
    val halo: Float = 1f,
    /** How bright the cards out of focus stay (1 = as they are; less sinks them into the night). */
    val rest: Float = 1f,
    /** What else the night holds, the one thing each look has of its own. */
    val scene: YtScene = YtScene.None,
    /** (each look three things of its own, not a tint alone: whole-OS round 66, App looks 8.1)
     * How heavy a row's name is, and how wide its small capitals are set. */
    val rows: androidx.compose.ui.text.font.FontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
    val spaced: Float = 1.2f,
    /** How much of the page's own two lights falls on the night (0: paper or a dark screen). */
    val light: Float = 1f,
    /** The focus's light lies under the card alone, as a sign's on a wet street. */
    val wet: Boolean = false,
    /** The focus's rim goes from this colour at its top to [glow] at its foot. */
    val rimTop: Color? = null,
    /** Whether a short line is drawn under the card in focus. */
    val thread: Boolean = true
)

enum class YtScene {
    None,
    /** A cinema with the house lights down: a warm light from above, the corners in the dark. */
    Spotlight,
    /** An 80s night drive: a grid running to a lit horizon along the foot of the screen. */
    Horizon,
    /** A side street: the red of lanterns rising from below, a darker sky. */
    Lanterns
}

object YtLooks {
    val DeepBlue = YtLook(
        "deep_blue", "Deep Blue", "The OS's own deep-blue night with an ice-white focus, as on Home.",
        listOf("Default", "Calm"),
        top = Color(0xFF0E1A2C), night = Color(0xFF07101D), deep = Color(0xFF040A14),
        panel = Color(0xFF0B1525), raised = Color(0xFF13203A),
        muted = Color(0xFF9DA9BC), faint = Color(0xFF66718A),
        glow = Color(0xFFDCE8FF), glowCore = Color(0xFFF7FAFF), glowDeep = Color(0xFF7C9CD6),
        // the window: a clear light from the upper left, the rows named in a firm hand
        rows = androidx.compose.ui.text.font.FontWeight.SemiBold, light = 1.7f
    )

    val all: List<YtLook> = listOf(
        DeepBlue,
        YtLook(
            "classic", "Classic", "YouTube's own near-black and greys, with a clean white focus.",
            listOf("As on YouTube"),
            top = Color(0xFF181818), night = Color(0xFF0F0F0F), deep = Color(0xFF0A0A0A),
            panel = Color(0xFF181818), raised = Color(0xFF242424),
            muted = Color(0xFFAAAAAA), faint = Color(0xFF717171),
            glow = Color(0xFFEDEDED), glowCore = Color(0xFFFFFFFF), glowDeep = Color(0xFF8A8A8A),
            // as YouTube's own TV app: a plain, thick white ring, no light round it
            rim = 3.5f, halo = 0f, light = 0f
        ),
        YtLook(
            "oled", "OLED Black", "True black behind everything: only the picture in focus is lit, the rest sink into the dark of the screen itself.",
            listOf("True black", "Dark room"),
            top = Color(0xFF050505), night = Color(0xFF000000), deep = Color(0xFF000000),
            panel = Color(0xFF0B0B0D), raised = Color(0xFF17181B),
            muted = Color(0xFF9A9CA2), faint = Color(0xFF5E6066),
            glow = Color(0xFFE6F0FF), glowCore = Color(0xFFFFFFFF), glowDeep = Color(0xFF6F86AD),
            // a hairline and no light: the dark stays dark, and the cards out of focus go down into it
            rim = 1.5f, halo = 0f, rest = 0.55f, light = 0f
        ),
        YtLook(
            "tokyo_red", "Tokyo Red", "Night red as the lanterns of a side street, focus lit as a red neon tube.",
            listOf("Red neon", "Warm night"),
            top = Color(0xFF1E0A10), night = Color(0xFF12060A), deep = Color(0xFF0A0306),
            panel = Color(0xFF1A0A10), raised = Color(0xFF2A1018),
            muted = Color(0xFFC2A2A8), faint = Color(0xFF7C5C62),
            glow = Color(0xFFFF4D63), glowCore = Color(0xFFFFEEF0), glowDeep = Color(0xFFE0102F),
            halo = 1.5f, scene = YtScene.Lanterns, wet = true
        ),
        YtLook(
            "synthwave", "Synthwave", "Violet night and a hot pink focus, as an 80s record sleeve.",
            listOf("80s", "Pink neon"),
            top = Color(0xFF1A1036), night = Color(0xFF0D0820), deep = Color(0xFF08051A),
            panel = Color(0xFF160F33), raised = Color(0xFF221A48),
            muted = Color(0xFFB4A8D4), faint = Color(0xFF6F6494),
            glow = Color(0xFFFF8AD8), glowCore = Color(0xFFFFF0FB), glowDeep = Color(0xFFB04CFF),
            halo = 1.4f, scene = YtScene.Horizon, rimTop = Color(0xFF8FE8FF), spaced = 2.8f
        ),
        YtLook(
            "theatre", "Theatre", "The house lights down: a warm light from above, the rows a little dimmed and the picture in focus lit in soft gold.",
            listOf("Warm", "Gold"),
            top = Color(0xFF1C150F), night = Color(0xFF120D0A), deep = Color(0xFF0B0806),
            panel = Color(0xFF1C1511), raised = Color(0xFF2A201A),
            muted = Color(0xFFC4B4A2), faint = Color(0xFF7D6E5E),
            glow = Color(0xFFFFD9A0), glowCore = Color(0xFFFFF7EA), glowDeep = Color(0xFFC98A3C),
            halo = 1.8f, rest = 0.62f, scene = YtScene.Spotlight
        ),
        YtLook(
            "ambient", "Ambient Light", "The night behind takes on the colours of the video in focus, as a TV's ambient light falls on the wall.",
            listOf("Follows the video", "Living"),
            top = Color(0xFF111318), night = Color(0xFF0A0B0F), deep = Color(0xFF060709),
            panel = Color(0xFF12141A), raised = Color(0xFF1D2028),
            muted = Color(0xFFA4A8B2), faint = Color(0xFF686C76),
            glow = Color(0xFFEEF2FF), glowCore = Color(0xFFFFFFFF), glowDeep = Color(0xFF8C95AD),
            ambient = true, thread = false
        )
    )

    fun of(key: String?): YtLook = all.firstOrNull { it.key == key } ?: DeepBlue

    /** The look in use (OS only; the Google TV app keeps its own colours in [Yt]). */
    val current: YtLook get() {
        // (asked for every colour drawn: the last one found is kept)
        val key = com.lumera.app.os.OsAppLooks.youTubeNow()
        val was = last
        if (was.key == key) return was
        return of(key).also { last = it }
    }

    @Volatile private var last: YtLook = DeepBlue
}

/**
 * The colour the ambient look lights the night with: the video in focus's own, averaged from a
 * tiny copy of its picture. Transparent until a card has been in focus.
 */
object YtAmbient {
    val color = mutableStateOf(Color.Transparent)
}

/**
 * The colour a video's picture lends the night in the ambient look: a 16 x 9 copy of it (from
 * the disk cache, the card has just shown it) averaged with its brighter, more colourful pixels
 * counting most, so a dark frame with one lit sign gives that sign's colour, not grey. Then
 * lifted to a glow's brightness, never to a wash of white.
 */
internal suspend fun ambientOf(context: android.content.Context, url: String?): Color? {
    if (url.isNullOrBlank()) return null
    val result = coil.Coil.imageLoader(context).execute(
        coil.request.ImageRequest.Builder(context)
            .data(url)
            .size(16, 9)
            .allowHardware(false)
            .memoryCacheKey("yt-ambient:$url")
            .build()
    )
    val bitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
    return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        bitmap.getPixels(px, 0, w, 0, 0, w, h)
        // The picture's strongest colour, not the mean of all of them: a blue sky over an orange
        // lion averaged to a grey wash (round 32's Ambient Light shot). Each pixel votes for its
        // hue (one of twelve) by how colourful and bright it is; the winning hue and its two
        // neighbours give the colour
        val bins = 12
        val vote = FloatArray(bins)
        val hue = IntArray(px.size)
        val weight = FloatArray(px.size)
        val hsv = FloatArray(3)
        for ((i, p) in px.withIndex()) {
            android.graphics.Color.colorToHSV(p, hsv)
            val k = hsv[1] * hsv[2] * hsv[2]
            val bin = ((hsv[0] / 360f) * bins).toInt().coerceIn(0, bins - 1)
            hue[i] = bin
            weight[i] = if (hsv[1] < 0.12f) 0f else k
            vote[bin] += weight[i]
        }
        fun near(i: Int) = vote[(i + bins - 1) % bins] + vote[i] + vote[(i + 1) % bins]
        var best = (0 until bins).maxByOrNull { near(it) } ?: return@withContext null
        // (a hue that dims to mud over the night, orange or yellow, gives way to the picture's
        // next colour where it has one worth the name: round 46's blue-and-gold picture lit the
        // night milk-chocolate)
        fun centre(i: Int) = (i + 0.5f) * 360f / bins
        if (com.lumera.app.os.OsGlow.muddy(centre(best))) {
            val clear = (0 until bins).filter { !com.lumera.app.os.OsGlow.muddy(centre(it)) }.maxByOrNull { near(it) }
            if (clear != null && near(clear) >= near(best) * 0.35f) best = clear
        }
        var r = 0f; var g = 0f; var b = 0f; var sum = 0f
        for ((i, p) in px.withIndex()) {
            val d = (hue[i] - best + bins) % bins
            if (d != 0 && d != 1 && d != bins - 1) continue
            r += android.graphics.Color.red(p) * weight[i]
            g += android.graphics.Color.green(p) * weight[i]
            b += android.graphics.Color.blue(p) * weight[i]
            sum += weight[i]
        }
        // (a picture with no colour to speak of, black and white, leaves the light as it was)
        if (sum < 0.5f) return@withContext null
        // As a glow: through the OS's one floor for a picture's colour on the night (the hue
        // kept unless it dims to mud, clear enough never to read as grey), else the look's own
        val rgb = ((r / sum).toInt() shl 16) or ((g / sum).toInt() shl 8) or (b / sum).toInt()
        com.lumera.app.os.OsGlow.of(rgb)?.let { Color(it or 0xFF000000.toInt()) } ?: Yt.GlowDeep
    }
}
