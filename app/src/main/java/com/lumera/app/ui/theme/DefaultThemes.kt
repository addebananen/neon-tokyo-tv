package com.lumera.app.ui.theme

import com.lumera.app.data.model.ThemeEntity

/**
 * Built-in theme presets for Lumera TV.
 * These themes are marked as isBuiltIn = true and cannot be deleted.
 */
object DefaultThemes {

    val NEON_TOKYO = ThemeEntity(
        id = "neon_tokyo",
        name = "Neon Tokyo",
        primaryColor = 0xFFFF3D9A,      // Neon Magenta
        backgroundColor = 0xFF0D0721,   // Night Violet
        surfaceColor = 0xFF2A0F4F,      // Violet
        textColor = 0xFFF6EAFF,         // Soft White
        textMutedColor = 0xFFB9A6D6,    // Lilac Grey
        errorColor = 0xFFFF5A6E,        // Neon Red
        isBuiltIn = true,
        category = "colorful"
    )

    /**
     * The calm one, after the Apple TV and Neon Home's Deep Blue: the sea's blue, white writing
     * and glass that lifts in focus instead of neon. Its look besides the colours is [UiStyle.Glass].
     */
    val DEEP_BLUE = ThemeEntity(
        id = "deep_blue",
        name = "Deep Blue",
        primaryColor = 0xFF8FDCFF,      // Light through the water
        backgroundColor = 0xFF061423,   // The deep
        surfaceColor = 0xFF102A40,      // Glass over the deep
        textColor = 0xFFF2F8FF,         // White
        textMutedColor = 0xFF9DB4C8,    // Sea grey
        errorColor = 0xFFFF6B6B,
        isBuiltIn = true,
        category = "dark"
    )

    val VOID = ThemeEntity(
        id = "void",
        name = "Void",
        primaryColor = 0xFFFFFFFF,      // White
        backgroundColor = 0xFF000000,   // Pure Black
        surfaceColor = 0xFF111111,      // Very Dark Gray
        textColor = 0xFFEEEEEE,         // Text White
        textMutedColor = 0xFF9AA0A6,    // Text Grey
        errorColor = 0xFFFF5252,        // Error Red
        isBuiltIn = true,
        category = "dark"
    )

    val NEON = ThemeEntity(
        id = "neon",
        name = "Neon",
        primaryColor = 0xFFD500F9,      // Magenta
        backgroundColor = 0xFF0D001A,   // Deep Purple-Black
        surfaceColor = 0xFF1A0033,      // Dark Purple
        textColor = 0xFFFFFFFF,
        textMutedColor = 0xFFB388FF,
        errorColor = 0xFFFF1744,
        isBuiltIn = true,
        category = "colorful"
    )

    val OCEAN = ThemeEntity(
        id = "ocean",
        name = "Ocean",
        primaryColor = 0xFF2979FF,      // Blue
        backgroundColor = 0xFF0A1628,   // Deep Ocean Blue
        surfaceColor = 0xFF132238,
        textColor = 0xFFE3F2FD,
        textMutedColor = 0xFF90CAF9,
        errorColor = 0xFFFF5252,
        isBuiltIn = true,
        category = "dark"
    )

    val SUNSET = ThemeEntity(
        id = "sunset",
        name = "Sunset",
        primaryColor = 0xFFFF9100,      // Orange
        backgroundColor = 0xFF1A0A0A,   // Dark Red-Brown
        surfaceColor = 0xFF2A1515,
        textColor = 0xFFFFF3E0,
        textMutedColor = 0xFFFFCC80,
        errorColor = 0xFFFF1744,
        isBuiltIn = true,
        category = "colorful"
    )

    val EMERALD = ThemeEntity(
        id = "emerald",
        name = "Emerald",
        primaryColor = 0xFF00E676,      // Green
        backgroundColor = 0xFF0A1A0D,   // Deep Forest
        surfaceColor = 0xFF152A18,
        textColor = 0xFFE8F5E9,
        textMutedColor = 0xFFA5D6A7,
        errorColor = 0xFFFF5252,
        isBuiltIn = true,
        category = "dark"
    )

    val AMBER = ThemeEntity(
        id = "amber",
        name = "Amber",
        primaryColor = 0xFFFFEA00,      // Gold
        backgroundColor = 0xFF1A150A,   // Dark Amber
        surfaceColor = 0xFF2A2515,
        textColor = 0xFFFFFDE7,
        textMutedColor = 0xFFFFF59D,
        errorColor = 0xFFFF5252,
        isBuiltIn = true,
        category = "colorful"
    )

    val CRIMSON = ThemeEntity(
        id = "crimson",
        name = "Crimson",
        primaryColor = 0xFFFF1744,      // Red
        backgroundColor = 0xFF1A0A0F,   // Deep Crimson
        surfaceColor = 0xFF2A151A,
        textColor = 0xFFFFEBEE,
        textMutedColor = 0xFFEF9A9A,
        errorColor = 0xFFFF1744,
        isBuiltIn = true,
        category = "colorful"
    )

    val SLATE = ThemeEntity(
        id = "slate",
        name = "Slate",
        primaryColor = 0xFF78909C,      // Blue Grey
        backgroundColor = 0xFF12141A,   // Dark Slate
        surfaceColor = 0xFF1E2128,
        textColor = 0xFFECEFF1,
        textMutedColor = 0xFF90A4AE,
        errorColor = 0xFFFF5252,
        isBuiltIn = true,
        category = "dark"
    )

    // Neon Tokyo OS: Deep Blue's glass in other lights. The same calm look (white writing, glass
    // that lifts in focus, the frosted backdrop) with the backdrop, the panels and the light in
    // focus turned to another colour. OS app only.
    private fun os(id: String, name: String, primary: Long, background: Long, surface: Long, text: Long, muted: Long, category: String) =
        ThemeEntity(
            id = id, name = name, primaryColor = primary, backgroundColor = background, surfaceColor = surface,
            textColor = text, textMutedColor = muted, errorColor = 0xFFFF6B6B, isBuiltIn = true, category = category
        )

    /** Graphite and white, as quiet as a cinema before the lights go down. */
    val MIDNIGHT = os("glass_midnight", "Midnight", 0xFFE8EEF8, 0xFF08090C, 0xFF17191E, 0xFFF4F6FA, 0xFF9AA0AA, "dark")
    /**
     * Frost over dark water: the light a cold, clear white-blue. Brighter and bluer than Midnight's
     * graphite (the film thread's critic: the two read as one at 64,88,100 vs 67,70,75).
     */
    val ICE = os("glass_ice", "Ice", 0xFFBDEBFF, 0xFF0B2233, 0xFF173E5C, 0xFFF4FAFF, 0xFFA9C4D4, "dark")
    /** Northern lights: green and teal over a dark sea. */
    val AURORA = os("glass_aurora", "Aurora", 0xFF7DF5C8, 0xFF03161A, 0xFF0C2E33, 0xFFEFFFF9, 0xFF94BDB8, "colorful")
    /** Embers and lamplight: warm amber on brown-black, for late films. */
    val EMBER = os("glass_ember", "Ember", 0xFFFFB86B, 0xFF160B06, 0xFF2E1A10, 0xFFFFF5EC, 0xFFC8AE98, "colorful")
    /** Cherry blossom at dusk: soft pink on plum. */
    val SAKURA = os("glass_sakura", "Sakura", 0xFFFFB3D1, 0xFF170A12, 0xFF2E1524, 0xFFFFF3F8, 0xFFC9A7B8, "colorful")
    /** Violet light, as a city after the rain. */
    val ULTRAVIOLET = os("glass_ultraviolet", "Ultraviolet", 0xFFC9A2FF, 0xFF0E0820, 0xFF21153F, 0xFFF6F0FF, 0xFFADA2C8, "colorful")
    /**
     * The house neon, magenta in glass instead of tubes, on a black night with a cyan tube's light
     * in a corner ([NEON_NIGHT_CYAN]). Round 48: on Ultraviolet's violet-black the two looks read
     * as one; round 49: on a magenta-black night it read as Sakura.
     */
    // (round 52: still plum (52,22,48) behind the hero: the night is a blue-black now, the panels
    // a dark ink, and both colours come only as the two tubes' light low in the corners)
    val NEON_NIGHT = os("glass_neon_night", "Neon Night", 0xFFFF4FA3, 0xFF07091A, 0xFF16142A, 0xFFFFEAF6, 0xFFCFA2C2, "colorful")

    /** Neon Night's second light, the cyan of the house neon, drawn over its backdrop's corner. */
    const val NEON_NIGHT_CYAN = 0xFF3EF0FF

    /** Neon Tokyo OS's looks, Deep Blue first. */
    val OS_LOOKS = listOf(DEEP_BLUE, MIDNIGHT, ICE, AURORA, EMBER, SAKURA, ULTRAVIOLET, NEON_NIGHT)

    /**
     * All built-in themes in display order: the Google TV app's, or on Neon Tokyo OS the OS's glass looks.
     */
    val ALL = if (com.lumera.app.os.NeonOs.active) OS_LOOKS
        else listOf(NEON_TOKYO, DEEP_BLUE, VOID, NEON, OCEAN, SUNSET, EMERALD, AMBER, CRIMSON, SLATE)

    /**
     * Get a built-in theme by ID, returns NEON_TOKYO as fallback (Deep Blue on Neon Tokyo OS).
     */
    fun getById(id: String): ThemeEntity {
        return ALL.find { it.id == id } ?: if (com.lumera.app.os.NeonOs.active) DEEP_BLUE else NEON_TOKYO
    }
}
