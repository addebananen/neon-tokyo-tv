package com.lumera.app.launcher

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import java.util.Locale

/**
 * The neon line icons of the home screen, the same ones as on the Projectivy banners: drawn
 * on a 100 by 100 grid, lit as a thin tube with a soft glow around it. None of them copies
 * an app's own logo.
 */
/**
 * [accent]: the solid form is a small mark drawn over the outline (the room's heart on its two
 * cards), never in its place: plain icons draw the outline and the mark both.
 */
enum class Glyph(pathData: String, solidData: String? = null, private val holes: Boolean = false, val accent: Boolean = false) {
    YouTube(rect(14, 26, 72, 48, 16) + "M44 39 L62 50 L44 61 Z"),
    YtMusic(circle(50, 50, 32) + circle(50, 50, 19) + "M45 42 L58 50 L45 58 Z"),
    Spotify(circle(50, 50, 33) + "M31 40 Q50 33 70 42 M34 51 Q50 45 66 53 M37 61 Q50 57 62 63"),
    Stremio("M50 15 L85 50 L50 85 L15 50 Z M44 38 L61 50 L44 62 Z"),
    // Tokyo Tower: the mast, the legs bowing out to the arch at its foot, and its two decks
    NeonTokyo("M50 8 V21 M50 21 Q46.7 56.4 30.2 89.6 M50 21 Q53.3 56.4 69.8 89.6 M41.7 41.7 H58.3 M34.6 64.6 H65.4 M38.5 89.6 Q50 75 61.5 89.6"),
    Tv(rect(16, 34, 68, 48, 12) + rect(24, 42, 40, 32, 7) + "M40 34 L30 16 M60 34 L70 16 M71 62 H77" + circle(74, 50, 2.5f)),
    Parcel("M20 50 L50 62 L80 50 V76 L50 88 L20 76 Z M50 62 V88 M20 50 L12 40 M80 50 L88 40" + circle(50, 28, 14) + "M46 21 L57 28 L46 35 Z"),
    Castle(
        "M18 86 V56 H28 V42 L33 32 L38 42 V56 H62 V42 L67 32 L72 42 V56 H82 V86 Z M44 86 V72 A6 6 0 0 1 56 72 V86 " +
            "M42 56 V44 L50 30 L58 44 V56 M50 30 V18 L58 21 L50 24"
    ),
    Moon("M58 16 A34 34 0 1 0 86 66 A27 27 0 0 1 58 16 Z M74 26 L76 32 L82 34 L76 36 L74 42 L72 36 L66 34 L72 32 Z"),
    Bag("M22 36 H78 L74 86 H26 Z M38 36 V30 A12 12 0 0 1 62 30 V36 M44 52 L61 61 L44 70 Z"),
    Folder("M14 28 H40 L47 36 H86 V80 H14 Z M44 50 L61 59 L44 68 Z"),

    // The rest of the apps on Adrian's TVs, each drawn for what the app is about, not its logo
    Satellite("M20 34 A38 38 0 0 0 66 80 Z M43 57 L70 30" + circle(73, 27, 5) + "M36 70 L28 88 H56"),
    Angel("M36 18 A14 5 0 1 0 64 18 A14 5 0 1 0 36 18 Z " + circle(50, 38, 9) + "M44 52 Q22 40 12 56 Q24 58 26 70 Q36 64 44 64 M56 52 Q78 40 88 56 Q76 58 74 70 Q64 64 56 64 M44 52 L40 86 H60 L56 52"),
    Clapper(rect(16, 42, 68, 42, 6) + "M16 42 L80 28 L77 15 L13 29 Z M31 26 L37 37 M49 22 L55 33 M67 18 L73 29 M44 54 L60 63 L44 72 Z"),
    Lantern("M40 10 H60 M50 10 V18 M24 34 Q24 18 50 18 Q76 18 76 34 V66 Q76 82 50 82 Q24 82 24 66 Z M38 19 Q30 50 38 81 M62 19 Q70 50 62 81 M24 34 H76 M24 66 H76 M50 82 V92"),
    Tube("M28 30 H70 A10 20 0 0 1 70 70 H28 A10 20 0 0 1 28 30 Z M70 30 A10 20 0 0 0 70 70 M36 40 L54 50 L36 60 Z M86 14 L82 24 M92 28 L84 30"),
    Ticket("M14 32 H86 V42 A8 8 0 0 0 86 58 V68 H14 V58 A8 8 0 0 0 14 42 Z M66 34 V40 M66 47 V53 M66 60 V66 M32 42 L48 50 L32 58 Z"),
    Fish("M18 48 Q42 22 68 48 Q42 74 18 48 Z M68 48 L86 34 V62 Z" + circle(32, 44, 2.5) + "M22 82 Q30 77 38 82 Q46 87 54 82 Q62 77 70 82"),
    Tower("M50 34 L36 88 M50 34 L64 88 M42 64 H58 M39 76 H61 M45 50 H55" + circle(50, 26, 5) + "M38 14 A16 16 0 0 0 38 38 M62 14 A16 16 0 0 1 62 38 M28 6 A26 26 0 0 0 28 46 M72 6 A26 26 0 0 1 72 46"),
    Mic(rect(38, 12, 24, 40, 12) + "M28 40 A22 22 0 0 0 72 40 M50 62 V80 M36 84 H64 M44 24 H56 M44 32 H56"),
    Arcade(rect(14, 62, 72, 24, 6) + "M44 62 L36 32" + circle(34, 24, 8) + circle(62, 74, 4) + circle(75, 74, 4)),
    Popcorn("M28 46 L36 88 H64 L72 46 Z M44 46 L46 88 M56 46 L54 88 M28 46 A10 10 0 0 1 38 30 A12 12 0 0 1 62 30 A10 10 0 0 1 72 46"),
    // What should we watch?: two film cards being swiped, a heart on the front one (the phone's own
    // mark; the popcorn tub read as a bin at row size, round 54)
    Match(rect(44, 26, 36, 56, 8) + "M40 20 H28 A8 8 0 0 0 20 28 V68 A8 8 0 0 0 28 76 H38", solidData = "M62 65 L52 55 A6.5 6.5 0 0 1 62 46.5 A6.5 6.5 0 0 1 72 55 Z", accent = true),
    /** A stick with its blade on the ice and the puck before it. */
    Hockey("M62 12 L42 66 Q40 72 34 72 H14 V84 H40 Q50 84 54 74 L75 16 Z M50 46 L61 50" + rect(64, 72, 24, 12, 4)),
    /** A bass: its body with two horns, the long neck up to four pegs. */
    Bass("M50 52 Q44 42 36 46 Q32 50 34 56 Q18 56 14 70 Q12 84 26 88 Q40 90 44 72 Q52 72 56 66 Q60 58 54 54 Z M52 54 L78 22 M48 50 L74 18 M74 18 L80 10 L90 18 L78 22 M72 12 L76 15 M84 26 L81 22" + circle(28, 72, 4)),
    Gamepad("M27 34 H73 A16 16 0 0 1 88 52 L85 70 A10 10 0 0 1 67 74 L61 64 H39 L33 74 A10 10 0 0 1 15 70 L12 52 A16 16 0 0 1 27 34 Z M30 46 V58 M24 52 H36" + circle(66, 48, 3) + circle(74, 56, 3)),
    // The pads each console came with, so its sign and its plain covers say which it is: the NES's
    // brick, the Super Nintendo's bone, the Nintendo 64's three grips, the Mega Drive's boomerang
    PadBrick(rect(8, 30, 84, 40, 5) + "M26 42 V58 M18 50 H34 M44 56 H50" + circle(64, 54, 5) + circle(79, 54, 5)),
    PadBone("M30 29 H70 A21 21 0 1 1 57 67 H43 A21 21 0 1 1 30 29 Z M30 42 V58 M22 50 H38" + circle(70, 41, 2.6f) + circle(79, 50, 2.6f) + circle(70, 59, 2.6f) + circle(61, 50, 2.6f)),
    PadGrips("M22 26 Q50 16 78 26 Q90 30 90 44 L85 72 Q81 82 74 75 L66 56 H58 L55 82 Q50 90 45 82 L42 56 H34 L26 75 Q19 82 15 72 L10 44 Q10 30 22 26 Z M27 34 V46 M21 40 H33" + circle(50, 44, 5) + circle(71, 44, 3) + circle(79, 37, 3)),
    PadBend("M26 28 H74 A20 20 0 0 1 84 65 Q74 70 66 62 Q50 54 34 62 Q26 70 16 65 A20 20 0 0 1 26 28 Z M27 39 V53 M20 46 H34" + circle(64, 50, 3.4f) + circle(73, 46, 3.4f) + circle(81, 40, 3.4f)),
    // A handheld (a Game Boy, a PSP) and a disc (PlayStation, GameCube, Saturn): a plain classic
    // cover says what kind of machine it is (games visual critic 8: ten of twelve wore one gamepad)
    Handheld(rect(28, 10, 44, 80, 8) + rect(35, 18, 30, 26, 3) + "M40 60 v14 M33 67 h14" + circle(55, 71, 3.2f) + circle(62, 63, 3.2f)),
    Disc(circle(50, 50, 36) + circle(50, 50, 9) + "M50 24 A26 26 0 0 1 76 50"),
    Ball(circle(58, 52, 24) + "M48 58 Q58 66 68 58" + circle(50, 46, 2) + circle(64, 46, 2) + "M10 40 H24 M8 52 H22 M12 64 H26"),
    Download("M50 14 V60 M32 44 L50 62 L68 44 M18 66 V84 H82 V66"),
    // Motion: a ball with its speed lines behind it (Reduce motion; the figure is for the screen reader)
    Motion(circle(64, 50, 17) + "M10 36 H38 M4 50 H36 M10 64 H38"),
    // Text size: a large A and a small a
    TextSize("M8 82 L32 20 L56 82 M17 60 H47" + circle(76, 68, 13) + "M89 54 V82"),
    // A bin with its lid: taking an app off the box (the cross is for clearing a list, round 30)
    Bin("M16 28 H84 M40 28 V18 H60 V28 M24 28 L29 86 H71 L76 28 M42 42 V72 M58 42 V72"),
    LiveTv(rect(12, 22, 76, 50, 6) + "M38 86 H62 M50 72 V86" + circle(50, 47, 5) + "M39 36 A15 15 0 0 0 39 58 M61 36 A15 15 0 0 1 61 58"),
    Globe(circle(50, 50, 34) + "M16 50 H84 M50 16 A17 34 0 0 1 50 84 A17 34 0 0 1 50 16 M22 32 H78 M22 68 H78"),
    Sliders("M16 30 H84 M16 50 H84 M16 70 H84" + circle(36, 30, 6) + circle(64, 50, 6) + circle(44, 70, 6)),
    // An equaliser: three upright faders at different heights (not General's level sliders)
    Equaliser("M30 16 V84 M50 16 V84 M70 16 V84" + rect(22, 56, 16, 10, 3) + rect(42, 30, 16, 10, 3) + rect(62, 46, 16, 10, 3)),
    // A controller being tried out: a pad with a tick beside it
    PadCheck("M28 38 H60 Q72 38 74 52 L76 64 Q77 72 69 72 Q64 72 61 64 L58 58 H30 L27 64 Q24 72 19 72 Q11 72 12 64 L14 52 Q16 38 28 38 Z M24 50 V58 M20 54 H28 M66 54 H66.1 M74 24 L80 30 L92 16"),
    // The first start again: a door ajar with light through it
    Welcome("M28 14 H72 V86 H28 Z M28 14 L58 22 V94 L28 86 M50 56 H50.1"),
    Sparkle(rect(18, 18, 64, 64, 8) + "M50 30 L55 45 L70 50 L55 55 L50 70 L45 55 L30 50 L45 45 Z"),
    // Instant replay: a turn back round with its arrowhead, and a play mark in it
    Replay("M28.8 28.8 A30 30 0 1 1 20.5 55.2 M28.8 28.8 L29 15 M28.8 28.8 L15 29 M44 38 L61 50 L44 62 Z"),
    // (start over: the round arrow alone, so it never reads as Save's tray; games critic round 2)
    Restart("M28.8 28.8 A30 30 0 1 1 20.5 55.2 M28.8 28.8 L29 15 M28.8 28.8 L15 29"),
    Picture(rect(12, 22, 76, 56, 6) + "M12 70 L36 46 L52 62 L62 52 L88 74" + circle(64, 38, 6)),
    Shield("M50 12 L82 24 V48 Q82 76 50 90 Q18 76 18 48 V24 Z M36 50 L46 60 L66 40"),
    Cast("M14 40 V26 A6 6 0 0 1 20 20 H80 A6 6 0 0 1 86 26 V66 A6 6 0 0 1 80 72 H52 M14 54 A18 18 0 0 1 32 72 M14 64 A8 8 0 0 1 22 72" + circle(15, 71, 1.5)),
    Book("M50 26 Q34 16 14 20 V80 Q34 76 50 86 Q66 76 86 80 V20 Q66 16 50 26 Z M50 26 V86 M24 36 H40 M24 48 H40 M60 36 H76 M60 48 H76"),
    Key(circle(30, 50, 16) + circle(30, 50, 5) + "M46 50 H88 M76 50 V62 M86 50 V58"),
    Layers("M50 16 L86 34 L50 52 L14 34 Z M14 50 L50 68 L86 50 M14 66 L50 84 L86 66"),
    Headphones(
        "M18 62 V50 A32 32 0 0 1 82 50 V62" + rect(12, 56, 18, 28, 7) + rect(70, 56, 18, 28, 7),
        // Solid: the band as a ribbon over the top, joined to the two cups
        "M16 62 V50 A34 34 0 0 1 84 50 V62 H77 V50 A27 27 0 0 0 23 50 V62 Z " + rect(10, 54, 22, 32, 8) + rect(68, 54, 22, 32, 8)
    ),
    Channel(rect(20, 32, 60, 44, 6) + "M28 24 H72 M36 16 H64 M44 44 L60 54 L44 64 Z"),
    Speaker(
        rect(28, 10, 44, 80, 8) + circle(50, 62, 15) + circle(50, 62, 4) + circle(50, 29, 7),
        // Solid: the cabinet with the woofer's ring and the tweeter cut out of it
        rect(27, 9, 46, 82, 10) + circle(50, 62, 15.5f) + circle(50, 62, 9) + circle(50, 29, 6.5f),
        holes = true
    ),
    Projector(circle(32, 30, 12) + circle(60, 26, 14) + rect(16, 46, 56, 32, 6) + "M72 56 L88 48 V76 L72 68 M30 78 L24 90 M58 78 L64 90" + circle(32, 30, 3) + circle(60, 26, 3)),
    Lock(rect(24, 44, 52, 42, 8) + "M34 44 V32 A16 16 0 0 1 66 32 V44" + circle(50, 62, 5) + "M50 67 V74"),
    Server(rect(18, 16, 64, 20, 5) + rect(18, 40, 64, 20, 5) + rect(18, 64, 64, 20, 5) + circle(29, 26, 2.5) + circle(29, 50, 2.5) + circle(29, 74, 2.5) + "M58 26 H72 M58 50 H72 M58 74 H72"),
    Cone("M36 82 L46 18 H54 L64 82 M40 60 H60 M43 40 H57 M22 84 H78"),
    Grid(rect(14, 18, 32, 28, 5) + rect(54, 18, 32, 28, 5) + rect(14, 54, 32, 28, 5) + rect(54, 54, 32, 28, 5)),
    Kite("M50 10 L72 36 L50 64 L28 36 Z M28 36 H72 M50 10 V64 M50 64 Q40 72 48 78 Q56 84 46 90"),
    Onigiri("M50 16 Q60 16 80 62 Q86 82 66 82 H34 Q14 82 20 62 Q40 16 50 16 Z M38 82 V60 H62 V82"),
    Star("M50 12 L60 38 L88 39 L66 56 L74 84 L50 68 L26 84 L34 56 L12 39 L40 38 Z"),

    Pc(rect(15, 18, 70, 46, 4) + "M38 82 h24 M50 64 v18 M44 33 L59 41 L44 49 Z"),
    Switch2(rect(12, 24, 18, 52, 9) + rect(70, 24, 18, 52, 9) + rect(33, 26, 34, 48, 3) + circle(21, 38, 3) + circle(79, 60, 3)),
    Xbox360(circle(50, 50, 32) + "M34 31 Q50 47 66 69 M66 31 Q50 47 34 69 M50 9 v8"),
    Xbox(rect(18, 18, 64, 64, 12) + "M33 33 L67 67 M67 33 L33 67" + circle(50, 50, 7)),
    Wii(rect(38, 10, 24, 80, 11) + "M50 22 v14 M43 29 h14" + circle(50, 49, 4.5f) + circle(50, 70, 2) + circle(50, 78, 2)),
    WiiU(rect(8, 27, 84, 46, 16) + rect(31, 33, 38, 30, 2) + circle(19, 41, 4) + circle(81, 59, 4)),
    /** The ring around the first letter of an app the home screen has no icon of its own for. */
    Ring(circle(50, 50, 36)),

    // The buttons at the top of the home screen
    Search(circle(43, 43, 25) + "M62 62 L84 84"),
    Hdmi("M14 34 H86 V54 L74 70 H26 L14 54 Z M30 47 H70"),
    Gear(gear(50f, 50f, 38f, 28f, 8) + circle(50, 50, 11)),
    Update("M50 16 V60 M33 44 L50 61 L67 44 M20 68 V82 H80 V68"),
    /** A screen with a triangle coming up into it, as the iPhone draws AirPlay. */
    AirPlay("M32 70 H20 A6 6 0 0 1 14 64 V24 A6 6 0 0 1 20 18 H80 A6 6 0 0 1 86 24 V64 A6 6 0 0 1 80 70 H68 M50 56 L72 86 H28 Z"),

    Bluetooth("M30 34 L68 66 L50 84 V16 L68 34 L30 66"),

    // The TV's own sound outputs: a flat screen on its foot, and a soundbar with its drivers
    TvScreen(
        rect(10, 20, 80, 52, 8) + "M38 84 H62 M50 72 V84",
        rect(9, 18, 82, 56, 9) + rect(17, 26, 66, 40, 3) + rect(35, 81, 30, 7, 3.5f) + rect(45, 74, 10, 7, 0),
        holes = true
    ),
    Soundbar(
        rect(6, 36, 88, 28, 14) + circle(22, 50, 3.5f) + circle(36, 50, 3.5f) + circle(64, 50, 3.5f) + circle(78, 50, 3.5f) + circle(50, 50, 5),
        rect(5, 35, 90, 30, 15) + circle(22, 50, 3.5f) + circle(36, 50, 3.5f) + circle(64, 50, 3.5f) + circle(78, 50, 3.5f) + circle(50, 50, 5),
        holes = true
    ),

    // Earbuds, as AirPods look: two round heads, each running into its stem in one outline, the
    // stems on the inner side; solid, each head has its little speaker opening cut out
    Earbuds(
        EARBUDS,
        EARBUDS + circle(22, 28.5f, 4) + circle(78, 28.5f, 4),
        holes = true
    ),

    // The widgets by the clock
    Sun(circle(50, 50, 16) + "M50 14 V24 M50 76 V86 M14 50 H24 M76 50 H86 M24.5 24.5 L31.6 31.6 M68.4 68.4 L75.5 75.5 M24.5 75.5 L31.6 68.4 M68.4 31.6 L75.5 24.5"),
    Cloud("M30 70 H72 A14 14 0 0 0 70 42 A20 20 0 0 0 32 46 A12 12 0 0 0 30 70 Z"),
    Rain("M30 56 H72 A14 14 0 0 0 70 28 A20 20 0 0 0 32 32 A12 12 0 0 0 30 56 Z M38 66 L33 80 M52 66 L47 80 M66 66 L61 80"),
    Snow("M30 56 H72 A14 14 0 0 0 70 28 A20 20 0 0 0 32 32 A12 12 0 0 0 30 56 Z " + circle(38, 70, 2.5) + circle(52, 76, 2.5) + circle(66, 70, 2.5) + circle(44, 86, 2.5) + circle(60, 86, 2.5)),
    Storm("M30 56 H72 A14 14 0 0 0 70 28 A20 20 0 0 0 32 32 A12 12 0 0 0 30 56 Z M54 60 L44 74 H56 L46 90"),
    Fog("M18 40 H82 M26 52 H74 M18 64 H82 M30 76 H70"),
    Wifi("M12 40 A54 54 0 0 1 88 40 M24 54 A36 36 0 0 1 76 54 M36 67 A18 18 0 0 1 64 67" + circle(50, 80, 4)),
    Ethernet(rect(22, 20, 56, 50, 6) + "M36 70 V84 H64 V70 M34 34 V46 M44 34 V46 M56 34 V46 M66 34 V46"),
    Offline("M12 40 A54 54 0 0 1 88 40 M24 54 A36 36 0 0 1 76 54 M36 67 A18 18 0 0 1 64 67 M18 18 L82 82"),
    Note("M40 72 V22 L78 14 V64" + circle(30, 72, 10) + circle(68, 64, 10) + "M40 34 L78 26"),
    // A pencil, for the note on Home's board
    Pencil("M22 78 L28 56 L66 18 A5 5 0 0 1 73 18 L82 27 A5 5 0 0 1 82 34 L44 72 Z M57 27 L73 43 M28 56 L44 72"),
    Calendar(rect(16, 22, 68, 62, 8) + "M16 40 H84 M34 14 V28 M66 14 V28 M30 54 H38 M46 54 H54 M62 54 H70 M30 68 H38 M46 68 H54"),

    // The Today cards on Neon Home
    Bulb("M50 12 A24 24 0 0 1 64 55 Q60 59 60 66 H40 Q40 59 36 55 A24 24 0 0 1 50 12 Z M40 74 H60 M42 82 H58 M46 90 H54"),
    // Increase contrast: a disc half dark, half lit (lines across its lit half)
    Contrast(circle(50, 50, 34) + "M50 16 V84 M50 28 H76 M50 39 H82 M50 50 H84 M50 61 H82 M50 72 H76"),
    // Colour filters: three lights overlapping, as colour is mixed
    Filters(circle(38, 40, 21) + circle(62, 40, 21) + circle(50, 61, 21)),
    Stick("M28 10 L50 68 Q54 78 64 78 H86 V88 H60 Q46 88 41 74 L18 14 Z M14 84 A12 5 0 1 0 38 84 A12 5 0 1 0 14 84 Z"),
    Play("M34 22 L76 50 L34 78 Z"),
    Pause("M32 22 V78 M68 22 V78"),
    Next("M24 24 L60 50 L24 76 Z M74 24 V76"),
    FastForward("M14 26 L48 50 L14 74 Z M50 26 L84 50 L50 74 Z"),
    Rewind("M86 26 L52 50 L86 74 Z M50 26 L16 50 L50 74 Z"),
    Previous("M76 24 L40 50 L76 76 Z M26 24 V76"),
    Phone(rect(30, 10, 40, 80, 9) + "M44 20 H56" + circle(50, 78, 3)),

    // The Control Center
    Power("M31.6 27.4 A32 32 0 1 0 68.4 27.4 M50 12 V50"),
    Timer(circle(50, 56, 32) + "M50 56 L66 38 M40 12 H60 M50 12 V24"),
    Cross("M30 30 L70 70 M70 30 L30 70"),
    Bell("M20 70 H80 Q70 62 70 48 V42 A20 20 0 0 0 30 42 V48 Q30 62 20 70 Z M42 77 A8 8 0 0 0 58 77 M50 14 V22"),
    Check("M26 52 L43 69 L76 32"),
    Pulse("M8 54 H28 L38 30 L52 76 L62 42 L68 54 H92"),
    // The screensaver: a screen resting, a crescent and a star on it (round t3: the same moon as
    // sleep and "After sunset")
    Dream(rect(14, 20, 72, 52, 9) + "M45 31 A14 14 0 1 0 61 53 A11 11 0 0 1 45 31 Z M66 31 L67.5 35 L71.5 36.5 L67.5 38 L66 42 L64.5 38 L60.5 36.5 L64.5 35 Z M38 84 H62 M50 72 V84"),
    // Neon Tokyo OS's Settings: a figure with open arms, as accessibility is drawn
    Access(circle(50, 19, 8) + "M22 38 Q50 45 78 38 M50 43 V62 M50 62 L38 87 M50 62 L62 87"),
    // A chip with its pins (Settings › System: the box itself)
    Chip(rect(26, 26, 48, 48, 7) + rect(40, 40, 20, 20, 3) + "M38 26 V14 M50 26 V14 M62 26 V14 M38 74 V86 M50 74 V86 M62 74 V86 M26 38 H14 M26 50 H14 M26 62 H14 M74 38 H86 M74 50 H86 M74 62 H86"),
    // A controller's rumble: a pad between two pairs of short arcs
    Rumble("M36 42 H64 Q74 42 76 54 L78 64 Q79 71 72 71 Q68 71 65 64 L62 59 H38 L35 64 Q32 71 28 71 Q21 71 22 64 L24 54 Q26 42 36 42 Z M14 34 Q10 44 14 54 M6 28 Q0 44 6 60 M86 34 Q90 44 86 54 M94 28 Q100 44 94 60"),
    // A person: a head over the round of the shoulders (Settings › Profiles)
    Person(circle(50, 33, 15) + "M20 86 Q20 58 50 58 Q80 58 80 86"),
    // A person with a plus beside: someone new on the box
    PersonAdd(circle(42, 33, 14) + "M14 86 Q14 60 42 60 Q62 60 68 74 M76 40 V64 M64 52 H88"),
    // Bold text: a heavy B beside a light b
    Bold("M14 20 H38 Q54 20 54 35 Q54 47 42 49 Q58 51 58 66 Q58 82 40 82 H14 Z M24 30 V45 H37 Q44 45 44 37.5 Q44 30 37 30 Z M24 54 V72 H39 Q47 72 47 63 Q47 54 39 54 Z M70 30 V82 M70 66 A11 11 0 1 0 70 65.9"),
    // An old television switching on: the set, and a bright line across its screen
    OldTv(rect(14, 28, 72, 52, 12) + "M38 28 L28 12 M62 28 L72 12 M26 54 H64 M74 44 V64"),
    // A sound wave in a circle: the synth's voice
    Wave(circle(50, 50, 34) + "M26 50 Q32 34 38 50 Q44 66 50 50 Q56 34 62 50 Q68 66 74 50"),
    // Sun and moon halves: a look that changes from day to night
    DayNight(circle(50, 50, 26) + "M50 24 V76 M50 8 V16 M50 84 V92 M8 50 H16 M84 50 H92 M20 20 L26 26 M74 74 L80 80 M80 20 L74 26 M26 74 L20 80"),
    // A name tag on its string: what someone or something is called
    Tag("M16 30 H62 L84 50 L62 70 H16 Z M66 50 H66.1 M30 44 H48 M30 56 H44"),
    // A painter's palette: a whole look (paint, wallpaper and the rest together)
    Palette("M50 14 A36 36 0 1 0 50 86 Q60 86 60 76 Q60 68 68 68 H76 Q86 68 86 54 Q86 14 50 14 Z" + circle(32, 44, 5) + circle(46, 30, 5) + circle(64, 32, 5) + circle(36, 64, 5)),
    // A speech bubble saying hello: the wake greeting someone by name
    Hello("M16 22 H84 V66 H46 L28 82 V66 H16 Z M34 38 V52 M34 45 H46 M46 38 V52 M58 38 V52 M66 38 V52"),
    // Two people, one behind the other: whose Home it is
    People(circle(38, 34, 13) + "M12 84 Q12 58 38 58 Q64 58 64 84" + "M58 24 A13 13 0 1 1 64 47 M70 60 Q88 64 88 84"),
    // An hourglass: after this long
    Hourglass("M28 14 H72 M28 86 H72 M32 14 Q32 40 50 50 Q68 40 68 14 M32 86 Q32 60 50 50 Q68 60 68 86 M42 78 H58"),
    // A frame with arrows out to its corners: a picture brought up to a bigger size
    Expand(rect(30, 30, 40, 40, 6) + "M14 30 V14 H30 M70 14 H86 V30 M86 70 V86 H70 M30 86 H14 V70 M18 18 L30 30 M82 18 L70 30 M82 82 L70 70 M18 82 L30 70"),
    // A clock face: the time of day
    Clock(circle(50, 50, 34) + "M50 28 V50 L64 60"),
    // (round t4: Restart, Sleep and Wake were one power sign, Updates and Back up one arrow, Undo
    // and Replay one sign; each now has its own)
    // Undo: an arrow bending back on itself
    Undo("M30 38 H58 A21 21 0 0 1 58 80 H38 M30 38 L43 25 M30 38 L43 51"),
    // Back up: a box with its lid and a slot, the settings kept in it
    Archive(rect(14, 20, 72, 18, 4) + "M20 38 V76 Q20 82 26 82 H74 Q80 82 80 76 V38 M40 54 H60"),
    // Waking: the sun coming up over the line, an arrow rising from it
    Sunrise("M12 74 H88 M28 74 A22 22 0 0 1 72 74 M50 16 V40 M41 25 L50 16 L59 25 M22 48 L28 54 M78 48 L72 54"),
    // The evening's start: the sun going down under the line, an arrow sinking to it
    Sunset("M12 74 H88 M28 74 A22 22 0 0 1 72 74 M50 14 V38 M41 29 L50 38 L59 29 M22 48 L28 54 M78 48 L72 54"),
    // Late at night: a clock with the moon's crescent at its shoulder
    // (the clock smaller and lower, the moon further up and out: round t5 saw the two fused)
    LateClock(circle(40, 60, 27) + "M40 44 V60 L51 67 M80 5 A14 14 0 1 0 96 25 A11 11 0 0 1 80 5 Z"),
    // The day kept on into the evening: the whole sun held up above the line it would set under
    // (round t6: "Keep the day look tonight" wore By day's own sun)
    DayKept(circle(50, 46, 14) + "M12 76 H88 M50 18 V25 M28.8 26.8 L33.7 31.7 M71.2 26.8 L66.3 31.7 M21 46 H28 M72 46 H79 M30 64 L34 61 M70 64 L66 61"),
    // The day look kept tonight: the sun still up over the line, the moon waiting under it (round
    // 63: it shared its sign with "Turn with the sun")
    DayOverNight(circle(50, 34, 12) + "M12 62 H88 M50 9 V14 M28 12 L31.6 15.6 M72 12 L68.4 15.6 M22 34 H29 M71 34 H78 M46 72 A11 11 0 1 0 60 86 A9 9 0 0 1 46 72 Z"),
    // The cat: its two ears and its round face, eyes and nose
    Cat("M22 82 Q14 66 18 48 L20 16 Q21 12 25 15 L42 30 H58 L75 15 Q79 12 80 16 L82 48 Q86 66 78 82 Q66 92 50 92 Q34 92 22 82 Z M36 56 V62 M64 56 V62 M46 71 L50 75 L54 71 M50 75 V79"),
    // What is on now: a ring round the one in wear (round t6: "Worn now" took Day & night's sign)
    NowWorn(circle(50, 50, 30) + circle(50, 50, 10)),
    // Home's tiles: a wide one over two smaller
    Tiles(rect(14, 22, 72, 24, 7) + rect(14, 54, 33, 24, 7) + rect(53, 54, 33, 24, 7));

    /** The icon's outline on the 100 by 100 grid, made once. */
    val path: Path by lazy { PathParser().parsePathString(pathData).toPath() }

    /** The icon filled in, as Apple draws device symbols on glass, or null for a line icon. */
    val solid: Path? by lazy {
        solidData?.let { d ->
            PathParser().parsePathString(d).toPath().apply { if (holes) fillType = PathFillType.EvenOdd }
        }
    }
}

/** One AirPod each side: the head (radius 16) and the stem leaving it straight down at its inner edge. */
private const val EARBUDS =
    "M44 32 V78 A5.5 5.5 0 0 1 33 78 V47.2 A16 16 0 1 1 44 32 Z " +
        "M56 32 V78 A5.5 5.5 0 0 0 67 78 V47.2 A16 16 0 1 0 56 32 Z "

private fun rect(x: Number, y: Number, w: Number, h: Number, r: Number): String {
    val l = x.toFloat(); val t = y.toFloat(); val rx = r.toFloat()
    val right = l + w.toFloat(); val bottom = t + h.toFloat()
    return "M${l + rx} $t H${right - rx} A$rx $rx 0 0 1 $right ${t + rx} V${bottom - rx} " +
        "A$rx $rx 0 0 1 ${right - rx} $bottom H${l + rx} A$rx $rx 0 0 1 $l ${bottom - rx} V${t + rx} " +
        "A$rx $rx 0 0 1 ${l + rx} $t Z "
}

/** A cog wheel with [teeth] square teeth between radius [inner] and [outer]. */
internal fun gear(cx: Float, cy: Float, outer: Float, inner: Float, teeth: Int): String {
    val corners = teeth * 4
    return (0 until corners).joinToString(" ", postfix = " Z ") { k ->
        // Two corners out on a tooth, two in between, turned so a tooth points straight up
        val angle = 2.0 * Math.PI * (k - 0.5) / corners - Math.PI / 2
        val r = if (k % 4 < 2) outer else inner
        val x = cx + r * Math.cos(angle)
        val y = cy + r * Math.sin(angle)
        (if (k == 0) "M" else "L") + String.format(Locale.ROOT, "%.2f %.2f", x, y)
    }
}

private fun circle(cx: Number, cy: Number, r: Number): String {
    val x = cx.toFloat(); val y = cy.toFloat(); val radius = r.toFloat()
    return "M${x - radius} $y A$radius $radius 0 1 0 ${x + radius} $y A$radius $radius 0 1 0 ${x - radius} $y Z "
}

/**
 * A neon icon filling its size: a 4 unit tube with a 10 unit glow at a fifth of its strength, or
 * [plain], a firmer line with no glow, as signs on glass, filled in where the icon has a solid
 * form. [color] is read as the line is drawn. The outline is laid out at the drawn size, never
 * scaled as a picture, so it stays sharp at any size.
 */
@Composable
fun NeonGlyph(glyph: Glyph, color: Color, modifier: Modifier = Modifier, plain: Boolean = false, lines: Boolean = false) {
    NeonGlyph(glyph, { color }, modifier, plain, lines)
}

/** [lines]: the outline even where the icon has a solid form (a list of line icons, round 31). */
@Composable
fun NeonGlyph(glyph: Glyph, color: () -> Color, modifier: Modifier = Modifier, plain: Boolean = false, lines: Boolean = false) {
    Spacer(
        modifier.drawWithCache {
            val k = size.minDimension / 100f
            val place = Matrix().apply {
                scale(k, k)
                translate((size.width / k - 100f) / 2f, (size.height / k - 100f) / 2f)
            }
            // (an accent's solid is drawn over the outline: run 502's focused room row showed the
            // heart alone, its two cards gone, round 55)
            val solid = if (plain && !lines && !glyph.accent) glyph.solid else null
            val mark = if (glyph.accent && !lines) glyph.solid?.let { m -> Path().apply { addPath(m); transform(place) } } else null
            val source = solid ?: glyph.path
            val line = Path().apply { addPath(source); transform(place); fillType = source.fillType }
            val glow = Stroke(width = 10f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tube = Stroke(width = (if (plain) 6.5f else 4f) * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            onDrawBehind {
                val c = color()
                when {
                    solid != null -> drawPath(line, c)
                    plain -> drawPath(line, c, style = tube)
                    else -> {
                        drawPath(line, c, alpha = 0.22f, style = glow)
                        drawPath(line, c, style = tube)
                    }
                }
                mark?.let { drawPath(it, c) }
            }
        }
    )
}

/**
 * [glyph] as a lit neon tube: a wide soft bloom and a nearer glow in [color], the glass tube in
 * it, and a white-hot core along its middle, as the wake's neon sign draws its letters.
 */
@Composable
fun NeonTube(glyph: Glyph, color: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier.drawWithCache {
            val k = size.minDimension / 100f
            val place = Matrix().apply {
                scale(k, k)
                translate((size.width / k - 100f) / 2f, (size.height / k - 100f) / 2f)
            }
            val line = Path().apply { addPath(glyph.path); transform(place) }
            fun stroke(w: Float) = Stroke(width = w * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val tube = stroke(5.2f)
            val core = stroke(1.8f)
            // The light round the tube as two soft blurs, a wide one and a near one, so it fades
            // out with no edge (round 44: the bloom read as a flat band with a hard rim)
            val native = line.asAndroidPath()
            val tint = color
            fun soft(width: Float, radius: Float, a: Float) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                style = android.graphics.Paint.Style.STROKE
                strokeCap = android.graphics.Paint.Cap.ROUND
                strokeJoin = android.graphics.Paint.Join.ROUND
                strokeWidth = width * k
                this.color = tint.copy(alpha = a).toArgb()
                maskFilter = android.graphics.BlurMaskFilter(radius * k, android.graphics.BlurMaskFilter.Blur.NORMAL)
            }
            val wide = soft(9f, 11f, 0.42f)
            val near = soft(6f, 3.5f, 0.62f)
            onDrawBehind {
                drawIntoCanvas { c ->
                    c.nativeCanvas.drawPath(native, wide)
                    c.nativeCanvas.drawPath(native, near)
                }
                drawPath(line, color, style = tube)
                drawPath(line, Color.White.copy(alpha = 0.92f), style = core)
            }
        }
    )
}
