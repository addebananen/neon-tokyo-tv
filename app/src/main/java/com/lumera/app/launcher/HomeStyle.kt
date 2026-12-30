package com.lumera.app.launcher

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumera.app.R
import com.lumera.app.ui.components.NeonPalette
import com.lumera.app.ui.theme.KanitFamily

// The other faces the styles letter in (SIL Open Font License, see third_party/fonts)
private val OutfitMedium = FontFamily(Font(R.font.outfit_medium, FontWeight.Medium))

// Neon Tokyo OS › Accessibility › Bold text: the same words two weights heavier, bold for the
// medium the OS writes in and for its headings, semibold for its few regular words (round t1:
// one weight heavier barely showed from the sofa)
private val OutfitHeavier = FontFamily(
    Font(R.font.outfit_semibold, FontWeight.Normal),
    Font(R.font.outfit_bold, FontWeight.Medium),
    Font(R.font.outfit_bold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold)
)

/** The OS's typeface; read in composition, so Bold text changes every screen at once. */
internal val OutfitFamily: FontFamily get() = if (com.lumera.app.os.OsAccess.bold) OutfitHeavier else OutfitMedium
private val NunitoFamily = FontFamily(
    Font(R.font.nunito_bold, FontWeight.Bold),
    Font(R.font.nunito_bold_italic, FontWeight.Bold, FontStyle.Italic)
)

/**
 * How a style dresses the home screen: its colours, its type and its tiles. [text] and [dim] are
 * for everything written on the screen and on the tiles; [accent] lights what has the focus and
 * [accent2] the glyphs on the buttons and the rule beside a row's title.
 */
data class HomeLook(
    val accent: Color,
    val accent2: Color,
    val text: Color,
    val dim: Color,
    /** Behind the tabs and the note at the foot of the screen. */
    val pane: Color,
    /** The buttons at the top, resting and in focus. */
    val pill: Color,
    val pillFocused: Color,
    val tileTop: Color,
    val tileBottom: Color,
    val font: FontFamily,
    val weight: FontWeight,
    /** Titles, tabs and the clock lean when the face has an italic. */
    val italic: Boolean,
    val clockSize: TextUnit,
    val clockColor: Color,
    /** The clock's glow, or the soft shadow that keeps it readable on a bright picture. */
    val clockGlow: Color,
    val clockBlur: Float,
    /** A soft shadow under writing that sits right on the picture, or none on a dark one. */
    val shade: Color?,
    val corner: Dp,
    val glow: Dp,
    /** How far an app's own colour is drawn towards [toward], so the tiles sit in the picture. */
    val toward: Color?,
    val pull: Float,
    val letterSpacing: TextUnit = 1.sp,
    val upperTitles: Boolean = true,
    /** Writing lit like neon tubes, glowing in the accents, rather than shaded for readability. */
    val glowingText: Boolean = false,
    /** The glass the tiles, tabs, buttons and menus are made of, or none for the style's own tiles. */
    val glassMode: HomeGlass = HomeGlass.Off,
    /** On glass, the white signs on the tiles take the app's own colour in focus. */
    val brandInFocus: Boolean = true,
    /** On liquid glass, what a tile plays as the focus lands on it. */
    val focusMotion: GlassFocus = GlassFocus.Glow
) {
    val tileFill: Brush = Brush.verticalGradient(listOf(tileTop, tileBottom))
    val fontStyle: FontStyle get() = if (italic) FontStyle.Italic else FontStyle.Normal

    /** An app's colour as this style shows it. */
    fun tint(color: Color): Color = if (toward == null) color else lerp(color, toward, pull)

    val glassy: Boolean get() = glassMode != HomeGlass.Off

    /**
     * This look in [glass]: one quiet face in sentence case, a small clock with a soft shadow
     * rather than a glow, and no glow round anything; the colours stay the style's own.
     */
    fun inGlass(glass: HomeGlass): HomeLook = if (glass == HomeGlass.Off) copy(glassMode = glass) else copy(
        glassMode = glass,
        font = OutfitFamily,
        weight = FontWeight.Medium,
        italic = false,
        glowingText = false,
        clockSize = 44.sp,
        clockGlow = Color(0x59000000),
        clockBlur = 16f,
        corner = 15.dp,
        glow = 0.dp,
        letterSpacing = 0.4.sp,
        upperTitles = false
    )
}

/**
 * What moves in a style's picture. Each is a few lights or specks drawn on one layer, and only
 * while the home screen shows.
 */
enum class Ambience { NeonSky, Lake, Calm, Dusk, Aurora, None }

/**
 * The looks a home profile can wear. Neon is the original: the skyline that takes the colour of
 * the tile in focus. The others each have their own painting, light and type.
 */
enum class HomeStyle(
    val key: String,
    val title: String,
    val blurb: String,
    val backdrop: Int?,
    val ambience: Ambience,
    val look: HomeLook,
    /** Where the light falls in a photo, so the ambience can make it breathe. */
    val light: Int? = null,
    /** A photo drifts slowly closer and back, as a painting would not, towards this point. */
    val drift: Boolean = false,
    val driftX: Float = 0.62f,
    val driftY: Float = 0.3f,
    /** A film that loops behind everything instead of the painting, which shows until it plays. */
    val video: Int? = null,
    // What a profile in this style shows until it chooses otherwise
    /** The glass the tiles and menus are made of; Off keeps the style's own tiles. */
    val glass: HomeGlass = HomeGlass.Off,
    /** Watch & listen down at the foot of the screen, under the picture. */
    val rowsDown: Boolean = false,
    /** The consoles in a row on Home too, not only on Källor. */
    val consolesOnHome: Boolean = false,
    /** Square glass icons, as on Apple TV, rather than wide tiles. */
    val squareIcons: Boolean = false,
    /** The apps' names under their tiles and the words on the buttons at the top all the time, not only in focus. */
    val namesAlways: Boolean = true,
    /** Offered on Neon Tokyo OS only; the Google TV app never lists it. */
    val osOnly: Boolean = false,
    /** Offered on the SK3 only (its film is in the OS's own resources); not in the TV app's OS look either. */
    val boxOnly: Boolean = false,
    /** Still offered on the SK3: false for those Adrian took off the box (2026-12-24), which the TV app keeps. */
    val onBox: Boolean = true
) {
    Neon(
        "neon", "Neon", "Tokyo at night, lit in the colour of what you point at",
        null, Ambience.NeonSky,
        HomeLook(
            accent = NeonPalette.Magenta, accent2 = NeonPalette.Cyan, text = NeonPalette.Text, dim = Color(0xFFB9A6D6),
            pane = Color(0xCC0D0721), pill = Color(0x990D0721), pillFocused = Color(0xCC1A0B36),
            tileTop = Color(0xEB2A0F4F), tileBottom = Color(0xEB0D0721),
            font = KanitFamily, weight = FontWeight.Medium, italic = true,
            clockSize = 60.sp, clockColor = Color(0xFFFFF1F8), clockGlow = NeonPalette.Magenta.copy(alpha = 0.85f), clockBlur = 26f,
            shade = null, corner = 10.dp, glow = 14.dp, toward = null, pull = 0f, glowingText = true
        )
    ),
    Nature(
        "nature", "Nature", "Moraine Lake as the first sun reaches the peaks",
        R.drawable.home_style_nature, Ambience.Lake,
        HomeLook(
            accent = Color(0xFFFFC897), accent2 = Color(0xFF9FE3EC), text = Color(0xFFFFF7EE), dim = Color(0xFFC4D3D6),
            pane = Color(0xB30E1C24), pill = Color(0x990E1C24), pillFocused = Color(0xCC1F3A48),
            tileTop = Color(0xD91A2E3A), tileBottom = Color(0xD90A161E),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 60.sp, clockColor = Color(0xFFFFF8F0), clockGlow = Color(0x99FFB98A), clockBlur = 22f,
            shade = Color(0x660A1020), corner = 12.dp, glow = 12.dp, toward = Color(0xFFFFD2A0), pull = 0.3f,
            letterSpacing = 2.sp, brandInFocus = false
        ),
        light = R.drawable.home_style_nature_glow,
        drift = true,
        glass = HomeGlass.Frost,
        consolesOnHome = true,
        onBox = false
    ),
    Clean(
        "clean", "Clean", "Black, quiet and still",
        R.drawable.home_style_clean, Ambience.Calm,
        HomeLook(
            accent = Color(0xFFFFFFFF), accent2 = Color(0xFF8C8C8C), text = Color(0xFFF2F2F2), dim = Color(0xFF7C7C7C),
            pane = Color(0xCC0B0B0B), pill = Color(0xB30B0B0B), pillFocused = Color(0xFF1E1E1E),
            tileTop = Color(0xF2141414), tileBottom = Color(0xF2080808),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 64.sp, clockColor = Color(0xFFFFFFFF), clockGlow = Color.Transparent, clockBlur = 0f,
            shade = null, corner = 6.dp, glow = 6.dp, toward = Color(0xFFEDEDED), pull = 0.86f,
            letterSpacing = 3.sp
        ),
        glass = HomeGlass.Frost,
        onBox = false
    ),
    Dusk(
        "dusk", "Golden Dusk", "A path under burning evening clouds, from a painting by Angel Ganev",
        R.drawable.home_style_dusk, Ambience.Dusk,
        HomeLook(
            accent = Color(0xFFFFB36B), accent2 = Color(0xFFB78CFF), text = Color(0xFFFFF3EA), dim = Color(0xFFE2BFC8),
            pane = Color(0xB82A1230), pill = Color(0x992A1230), pillFocused = Color(0xD0472250),
            tileTop = Color(0xD93A1A3E), tileBottom = Color(0xD91A0A1E),
            font = NunitoFamily, weight = FontWeight.Bold, italic = false,
            clockSize = 74.sp, clockColor = Color(0xFFFFF3EA), clockGlow = Color(0xAAFF9A70), clockBlur = 22f,
            shade = null, corner = 18.dp, glow = 14.dp, toward = Color(0xFFFFC08A), pull = 0.4f,
            letterSpacing = 1.sp
        ),
        // No slow zoom here: it would push the artist's signature off the corner
        light = R.drawable.home_style_dusk_glow,
        onBox = false
    ),
    DeepBlue(
        "deepblue", "Deep Blue", "A girl adrift in the light under the sea, fish circling and a whale gliding past, animated by Adrian",
        R.drawable.home_style_deepblue, Ambience.Calm,
        HomeLook(
            accent = Color(0xFF7FF6FF), accent2 = Color(0xFFB9F1FF), text = Color(0xFFF1FDFF), dim = Color(0xFFA9D3E0),
            pane = Color(0xB3041A2E), pill = Color(0x99041A2E), pillFocused = Color(0xCC0B3550),
            tileTop = Color(0xD90A2C46), tileBottom = Color(0xD9031322),
            font = NunitoFamily, weight = FontWeight.Bold, italic = false,
            clockSize = 66.sp, clockColor = Color(0xFFF1FDFF), clockGlow = Color(0xCC00131F), clockBlur = 24f,
            shade = Color(0x99001320), corner = 16.dp, glow = 14.dp, toward = Color(0xFF8FEFFF), pull = 0.35f,
            letterSpacing = 1.5.sp
        ),
        video = R.raw.home_style_deepblue,
        glass = HomeGlass.Liquid,
        namesAlways = false
    ),
    IceLake(
        "icelake", "Ice Lake", "A frozen lake at sundown under streaks of cloud, filmed from Adrian's drone",
        R.drawable.home_style_icelake, Ambience.None,
        HomeLook(
            accent = Color(0xFFFFFFFF), accent2 = Color(0xFFFFC98A), text = Color(0xFFFFFCF7), dim = Color(0xFFD9D2CB),
            pane = Color(0x8C0E131D), pill = Color(0x730E131D), pillFocused = Color(0xB3243046),
            tileTop = Color(0xB31B2333), tileBottom = Color(0xB30B1019),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 64.sp, clockColor = Color(0xFFFFFCF7), clockGlow = Color(0x59000000), clockBlur = 14f,
            shade = Color(0x80000000), corner = 18.dp, glow = 8.dp, toward = Color(0xFFFFE6C8), pull = 0.18f,
            letterSpacing = 0.5.sp, upperTitles = false
        ),
        video = R.raw.home_style_icelake,
        glass = HomeGlass.Liquid,
        rowsDown = true
    ),
    Aurora(
        "aurora", "Aurora", "Northern lights rippling over a frozen lake, a cabin lit on the shore",
        R.drawable.home_style_aurora, Ambience.Aurora,
        HomeLook(
            accent = Color(0xFF5CFFB8), accent2 = Color(0xFFB58CFF), text = Color(0xFFEFFFF8), dim = Color(0xFFA8CCC4),
            pane = Color(0xB3061420), pill = Color(0x99061420), pillFocused = Color(0xCC0C2C3A),
            tileTop = Color(0xD90A2433), tileBottom = Color(0xD9040E18),
            font = NunitoFamily, weight = FontWeight.Bold, italic = false,
            clockSize = 66.sp, clockColor = Color(0xFFEFFFF8), clockGlow = Color(0x8800140E), clockBlur = 22f,
            shade = Color(0x80000A10), corner = 16.dp, glow = 14.dp, toward = Color(0xFF7DFFC8), pull = 0.3f,
            letterSpacing = 1.5.sp
        ),
        light = R.drawable.home_style_aurora_glow,
        glass = HomeGlass.Liquid,
        namesAlways = false,
        osOnly = true,
        onBox = false
    ),

    // The SK3's live wallpapers from Adrian's own films (2026-12-24): each loops without a seam
    // (tools/video/wallfilm.py), the rows down at the foot so the picture's sky and sun stay clear
    Falls(
        "falls", "Silent Falls", "A red sun behind twin waterfalls, blossom drifting from a lone tree",
        R.drawable.home_style_falls, Ambience.None,
        HomeLook(
            accent = Color(0xFFFF7A5C), accent2 = Color(0xFFF2E4DC), text = Color(0xFFFFF6F1), dim = Color(0xFFC8BCB8),
            pane = Color(0xB3121418), pill = Color(0x99121418), pillFocused = Color(0xCC2A2228),
            tileTop = Color(0xD91C1E24), tileBottom = Color(0xD90C0D10),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 64.sp, clockColor = Color(0xFFFFF6F1), clockGlow = Color(0x66000000), clockBlur = 16f,
            shade = Color(0x80000000), corner = 16.dp, glow = 10.dp, toward = Color(0xFFFFB8A0), pull = 0.25f,
            letterSpacing = 0.5.sp, upperTitles = false
        ),
        video = R.raw.home_style_falls,
        glass = HomeGlass.Liquid,
        rowsDown = true,
        namesAlways = false
    ),
    SakuraTree(
        "sakuratree", "Sakura Tree", "A cherry tree in full bloom under a summer sky, petals on the wind",
        R.drawable.home_style_sakuratree, Ambience.None,
        HomeLook(
            accent = Color(0xFFFF8FC4), accent2 = Color(0xFFA8DBFF), text = Color(0xFFFFFFFF), dim = Color(0xFFE6EEF8),
            pane = Color(0xA60E2244), pill = Color(0x8C0E2244), pillFocused = Color(0xBF1D3D6E),
            tileTop = Color(0xB3203A66), tileBottom = Color(0xB30E1C38),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 64.sp, clockColor = Color(0xFFFFFFFF), clockGlow = Color(0x80001030), clockBlur = 18f,
            // (the brightest of the films: a firmer shade under what sits right on the picture)
            shade = Color(0x99081A38), corner = 16.dp, glow = 10.dp, toward = Color(0xFFFFC2DE), pull = 0.25f,
            letterSpacing = 0.5.sp, upperTitles = false
        ),
        video = R.raw.home_style_sakuratree,
        glass = HomeGlass.Liquid,
        rowsDown = true,
        namesAlways = false
    ),
    BlockSunset(
        "blocksunset", "Block Sunset", "The sun going down over a world built of blocks, leaves stirring in the warm light",
        R.drawable.home_style_blocksunset, Ambience.None,
        HomeLook(
            accent = Color(0xFFFFC46B), accent2 = Color(0xFFB9E27C), text = Color(0xFFFFF8EC), dim = Color(0xFFE3D3B6),
            pane = Color(0xA61C1308), pill = Color(0x8C1C1308), pillFocused = Color(0xBF3A2810),
            tileTop = Color(0xB32E2010), tileBottom = Color(0xB3140C04),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 64.sp, clockColor = Color(0xFFFFF8EC), clockGlow = Color(0x80140A00), clockBlur = 16f,
            shade = Color(0x80140A00), corner = 16.dp, glow = 10.dp, toward = Color(0xFFFFD9A0), pull = 0.25f,
            letterSpacing = 0.5.sp, upperTitles = false
        ),
        video = R.raw.home_style_blocksunset,
        glass = HomeGlass.Liquid,
        rowsDown = true,
        namesAlways = false
    ),
    Synthwave(
        "synthwave", "Synthwave", "A night drive into a striped sun, palm trees and a neon grid rolling past",
        R.drawable.home_style_synthwave, Ambience.None,
        HomeLook(
            accent = Color(0xFFFF5BD6), accent2 = Color(0xFFFFD36E), text = Color(0xFFFFF0FB), dim = Color(0xFFD6B4E6),
            pane = Color(0xB3170628), pill = Color(0x99170628), pillFocused = Color(0xCC34104F),
            tileTop = Color(0xD92A0C44), tileBottom = Color(0xD9100420),
            font = OutfitFamily, weight = FontWeight.Medium, italic = false,
            clockSize = 64.sp, clockColor = Color(0xFFFFF0FB), clockGlow = Color(0x99FF4FD8), clockBlur = 22f,
            shade = Color(0x660A0014), corner = 16.dp, glow = 12.dp, toward = Color(0xFFFFA8EC), pull = 0.25f,
            letterSpacing = 0.5.sp, upperTitles = false
        ),
        video = R.raw.home_style_synthwave,
        glass = HomeGlass.Liquid,
        rowsDown = true,
        namesAlways = false
    );

    /**
     * The rows low under the picture: Deep Blue too in Neon Tokyo OS, where the tiles cut the girl
     * off at the knees and left the lower third of the screen empty (h13).
     */
    val sitsLow: Boolean get() = rowsDown || (this == DeepBlue && com.lumera.app.os.NeonOs.active)

    companion object {
        fun of(key: String?): HomeStyle = choices.firstOrNull { it.key == key } ?: BASE

        /**
         * The styles this app offers: the OS-only ones only on Neon Tokyo OS, and on the SK3 none of
         * those taken off it (a profile on one wakes up in [BASE]). Adrian's four films are in both:
         * 4K on the SK3, lighter 1080p copies in the Google TV app (2026-12-24).
         */
        val choices: List<HomeStyle> get() = entries.filter { offered(it, com.lumera.app.os.NeonOs.active, com.lumera.app.os.NeonOs.box) }

        /** Whether [style] is offered where the OS look is [active] and the app runs on the SK3 ([box]). */
        internal fun offered(style: HomeStyle, active: Boolean, box: Boolean): Boolean =
            (!style.osOnly || active) && (!style.boxOnly || box) && (style.onBox || !box)

        /** Where new profiles and unknown keys land: Deep Blue on Neon Tokyo OS, Neon on Google TV. */
        val BASE: HomeStyle get() = if (com.lumera.app.os.NeonOs.active) DeepBlue else Neon
    }
}

/** The look of the profile whose home screen shows. */
val LocalHomeLook = staticCompositionLocalOf { HomeStyle.BASE.look }

/**
 * The style's painting as a one frame film, so the TV's video chip shows it at the panel's own
 * resolution (see [PlaneSurface]); the painting itself stands in until then. Neon draws its skyline
 * and Deep Blue and Ice Lake have their films.
 */
val HomeStyle.still: Int?
    get() = when (this) {
        HomeStyle.Nature -> R.raw.home_still_nature
        HomeStyle.Clean -> R.raw.home_still_clean
        HomeStyle.Dusk -> R.raw.home_still_dusk
        // Through the video path NeonGlass gets the painting too, so Aurora's panes are real glass
        HomeStyle.Aurora -> R.raw.home_still_aurora
        else -> null
    }
