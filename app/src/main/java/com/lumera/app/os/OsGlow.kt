package com.lumera.app.os

/**
 * Neon Tokyo OS: a colour taken from a picture to light the night with (YouTube's Ambient Light,
 * YT Music's wash behind the song, a game's glow). Laid thin over the OS's navy, an orange goes
 * brown and a yellow goes olive: round 46 measured RGB 98,73,53 behind a blue-and-gold picture
 * and 57,44,38 behind a white sleeve. So one floor for all of them: a picture with too little
 * colour lends none (the look's own glow stands in), and the hues that dim to mud are steered to
 * the nearest that dims to a colour (orange and yellow to a coral red, which dims to wine; a
 * yellow-green to green). Every other hue is kept, made clear enough never to read as grey.
 */
object OsGlow {
    /** Whether a hue (degrees) turns to mud when it is laid thin over the night. */
    fun muddy(hue: Float): Boolean = hue in 15f..100f

    /**
     * [rgb] (0xRRGGBB) as it may light the night, as 0xRRGGBB, or null where it has no colour
     * worth lending (then the look's own glow is used).
     */
    fun of(rgb: Int): Int? {
        val hsv = hsv(rgb)
        if (hsv[1] < 0.25f || hsv[2] < 0.14f) return null
        hsv[0] = when (hsv[0]) {
            in 15f..78f -> 8f
            in 78f..100f -> 132f
            else -> hsv[0]
        }
        hsv[1] = hsv[1].coerceAtLeast(0.7f)
        hsv[2] = hsv[2].coerceIn(0.6f, 0.92f)
        return rgbOf(hsv)
    }

    internal fun hsv(rgb: Int): FloatArray {
        val r = (rgb shr 16 and 0xFF) / 255f
        val g = (rgb shr 8 and 0xFF) / 255f
        val b = (rgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, if (max == 0f) 0f else d / max, max)
    }

    internal fun rgbOf(hsv: FloatArray): Int {
        val (h, s, v) = Triple(hsv[0], hsv[1], hsv[2])
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt().coerceIn(0, 5)) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
