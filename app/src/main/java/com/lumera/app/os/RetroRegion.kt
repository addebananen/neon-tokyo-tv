package com.lumera.app.os

/**
 * Neon Tokyo OS: which classic games run at 50 Hz. A European release of a TV console's game is
 * made for PAL televisions and runs 50 frames a second; on a 60 Hz picture every fifth frame is
 * shown twice, a steady judder in every scroll. RetroArch takes a "REFRESH" extra as it starts (its
 * window then asks Android for that rate, which the box's HDMI output switches to), so such a game
 * goes out at 50 Hz and anything else at 60.
 *
 * Told by the release's regions in its name, as No-Intro and Redump write them ("Super Mario World
 * (Europe)", "Sonic the Hedgehog (USA, Europe)"): PAL only where every region named is a PAL one.
 * A release for the USA, Japan or the world as well is one that plays at 60 in the cores' own
 * region pick. Handhelds have one rate the world over and are never switched.
 */
object RetroRegion {
    /** The consoles with PAL releases at 50 Hz, by their short names. */
    private val TV = setOf("NES", "SNES", "N64", "Mega Drive", "Master System", "Mega-CD", "32X", "Saturn", "PlayStation", "Dreamcast", "Atari 7800", "Atari 2600")

    private val PAL = setOf(
        "europe", "pal", "germany", "france", "spain", "italy", "uk", "united kingdom", "sweden", "scandinavia",
        "netherlands", "denmark", "norway", "finland", "portugal", "greece", "australia", "new zealand",
        "austria", "switzerland", "belgium", "poland", "russia", "eu", "e"
    )
    private val SIXTY = setOf("usa", "us", "u", "japan", "jp", "j", "world", "w", "brazil", "korea", "asia", "canada", "ntsc", "taiwan", "hong kong", "china")

    /** The regions named in the first bracket of [label] that names any ("(USA, Europe)" -> usa, europe). */
    fun regionsOf(label: String): List<String> {
        val groups = Regex("\\(([^)]*)\\)").findAll(label).map { it.groupValues[1] }
        for (g in groups) {
            val parts = g.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            if (parts.any { it in PAL || it in SIXTY }) return parts.filter { it in PAL || it in SIXTY }
        }
        return emptyList()
    }

    /** Whether a game of [console] called [label] (or kept as [fileName]) is a 50 Hz PAL release. */
    fun isPal(console: String, label: String, fileName: String = ""): Boolean {
        if (console !in TV) return false
        val r = regionsOf(label).ifEmpty { regionsOf(fileName) }
        return r.isNotEmpty() && r.all { it in PAL }
    }

    /** The refresh rate to ask RetroArch for, or null to leave the display as it is. */
    fun refreshFor(console: String, label: String, fileName: String = ""): String? =
        if (isPal(console, label, fileName)) "50" else null
}
