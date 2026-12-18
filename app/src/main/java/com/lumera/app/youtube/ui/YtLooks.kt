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
    val ambient: Boolean = false
)

object YtLooks {
    val DeepBlue = YtLook(
        "deep_blue", "Deep Blue", "The OS's own deep-blue night with an ice-white focus, as on Home.",
        listOf("Default", "Calm"),
        top = Color(0xFF0E1A2C), night = Color(0xFF07101D), deep = Color(0xFF040A14),
        panel = Color(0xFF0B1525), raised = Color(0xFF13203A),
        muted = Color(0xFF9DA9BC), faint = Color(0xFF66718A),
        glow = Color(0xFFDCE8FF), glowCore = Color(0xFFF7FAFF), glowDeep = Color(0xFF7C9CD6)
    )

    val all: List<YtLook> = listOf(
        DeepBlue,
        YtLook(
            "classic", "Classic", "YouTube's own near-black and greys, with a clean white focus.",
            listOf("As on YouTube"),
            top = Color(0xFF181818), night = Color(0xFF0F0F0F), deep = Color(0xFF0A0A0A),
            panel = Color(0xFF181818), raised = Color(0xFF242424),
            muted = Color(0xFFAAAAAA), faint = Color(0xFF717171),
            glow = Color(0xFFEDEDED), glowCore = Color(0xFFFFFFFF), glowDeep = Color(0xFF8A8A8A)
        ),
        YtLook(
            "oled", "OLED Black", "True black behind everything: the pictures float in the dark of the screen itself.",
            listOf("True black", "Dark room"),
            top = Color(0xFF050505), night = Color(0xFF000000), deep = Color(0xFF000000),
            panel = Color(0xFF0B0B0D), raised = Color(0xFF17181B),
            muted = Color(0xFF9A9CA2), faint = Color(0xFF5E6066),
            glow = Color(0xFFE6F0FF), glowCore = Color(0xFFFFFFFF), glowDeep = Color(0xFF6F86AD)
        ),
        YtLook(
            "tokyo_red", "Tokyo Red", "Night red as the lanterns of a side street, focus lit as a red neon tube.",
            listOf("Red neon", "Warm night"),
            top = Color(0xFF1E0A10), night = Color(0xFF12060A), deep = Color(0xFF0A0306),
            panel = Color(0xFF1A0A10), raised = Color(0xFF2A1018),
            muted = Color(0xFFC2A2A8), faint = Color(0xFF7C5C62),
            glow = Color(0xFFFF4D63), glowCore = Color(0xFFFFEEF0), glowDeep = Color(0xFFE0102F)
        ),
        YtLook(
            "synthwave", "Night Drive", "Violet night and a hot pink focus, as an 80s record sleeve.",
            listOf("80s", "Pink neon"),
            top = Color(0xFF1A1036), night = Color(0xFF0D0820), deep = Color(0xFF08051A),
            panel = Color(0xFF160F33), raised = Color(0xFF221A48),
            muted = Color(0xFFB4A8D4), faint = Color(0xFF6F6494),
            glow = Color(0xFFFF8AD8), glowCore = Color(0xFFFFF0FB), glowDeep = Color(0xFFB04CFF)
        ),
        YtLook(
            "theatre", "Theatre", "Warm black and a soft gold focus, as the lights of a cinema dimmed.",
            listOf("Warm", "Gold"),
            top = Color(0xFF1C150F), night = Color(0xFF120D0A), deep = Color(0xFF0B0806),
            panel = Color(0xFF1C1511), raised = Color(0xFF2A201A),
            muted = Color(0xFFC4B4A2), faint = Color(0xFF7D6E5E),
            glow = Color(0xFFFFD9A0), glowCore = Color(0xFFFFF7EA), glowDeep = Color(0xFFC98A3C)
        ),
        YtLook(
            "ambient", "Ambient light", "The night behind takes on the colours of the video in focus, as a TV's ambient light falls on the wall.",
            listOf("Follows the video", "Living"),
            top = Color(0xFF111318), night = Color(0xFF0A0B0F), deep = Color(0xFF060709),
            panel = Color(0xFF12141A), raised = Color(0xFF1D2028),
            muted = Color(0xFFA4A8B2), faint = Color(0xFF686C76),
            glow = Color(0xFFEEF2FF), glowCore = Color(0xFFFFFFFF), glowDeep = Color(0xFF8C95AD),
            ambient = true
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
        var r = 0f; var g = 0f; var b = 0f; var sum = 0f
        val hsv = FloatArray(3)
        for (p in px) {
            android.graphics.Color.colorToHSV(p, hsv)
            val weight = 0.15f + hsv[1] * hsv[2] * hsv[2]
            r += android.graphics.Color.red(p) * weight
            g += android.graphics.Color.green(p) * weight
            b += android.graphics.Color.blue(p) * weight
            sum += weight
        }
        if (sum <= 0f) return@withContext null
        android.graphics.Color.RGBToHSV((r / sum).toInt(), (g / sum).toInt(), (b / sum).toInt(), hsv)
        // As a glow: the hue kept, colour a little richer, brightness held in a band
        hsv[1] = (hsv[1] * 1.25f).coerceIn(0f, 0.85f)
        hsv[2] = hsv[2].coerceIn(0.55f, 0.9f)
        Color(android.graphics.Color.HSVToColor(hsv))
    }
}
