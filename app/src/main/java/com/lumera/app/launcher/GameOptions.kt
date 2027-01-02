package com.lumera.app.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.lumera.app.os.OsAccess
import com.lumera.app.os.OsGames

/**
 * Neon Tokyo OS: one game's own options, as OK held on its card opens them (a console's "game
 * options"): its game mode apart from the box's, whether the Guide (PS) button opens the game
 * bar over it or is left to the game, the time played, and Android's page for it. Laid out as
 * Settings is: the game's mark large on the left, the rows on the right.
 */
@Composable
internal fun GameOptions(app: InstalledApp, onDone: () -> Unit) {
    val context = LocalContext.current
    val pkg = app.packageName
    OptionsSheet(app.name, OsGames.serviceOf(pkg)?.glyph ?: Glyph.Gamepad, "open $pkg", onDone) { tick, changed ->
        gameRows(context, app, tick, changed)
    }
}

/**
 * A game kept from an app that streams it (Moonlight), or a PC, as OK held on its card opens it:
 * play it, where it plays, its app, and taking it off the Games tab.
 */
@Composable
internal fun ShortcutOptions(e: com.lumera.app.os.OsShortcuts.Entry, onDone: () -> Unit) {
    val context = LocalContext.current
    // (a game shows its own cover, as in the game view's grid, not a drawn controller: round 44)
    val cover = if (e.pinned) rememberSteamCover(e.name) else null
    val app = e.service?.name ?: "Moonlight"
    val game = if (e.pinned) remember(e.name, com.lumera.app.os.PcLibrary.now) { gameNamed(e.name) } else null
    var pictures by remember { mutableStateOf(false) }
    if (pictures && game != null) GamePictures(game) { pictures = false }
    // (under a cover the game's status, as the game view's PC sheet: round 49)
    val line = if (cover != null) (if (e.host != null) "On ${e.host}  \u00B7  $app" else "Streamed by $app") else null
    OptionsSheet(e.name, if (e.pinned) Glyph.Gamepad else Glyph.Pc, "open shortcut ${e.name}", onDone, cover, restLine = line) { _, changed ->
        shortcutRows(context, e, onDone, changed, onPictures = game?.let { { pictures = true } })
    }
}

/**
 * A classic game's own options, as OK held on its cover in the game view opens them: play it,
 * what it plays in, that it picks up where it was left, and finding its cover again.
 */
@Composable
internal fun ClassicOptions(game: com.lumera.app.os.RetroLibrary.Game, onPlay: () -> Unit, onDone: () -> Unit, /** starts it over, where the one who opened this has a start of its own */ onFresh: (() -> Unit)? = null) {
    val context = LocalContext.current
    val cover = rememberClassicArt(game)
    val face: @Composable (Modifier) -> Unit = { m ->
        PlainBox(game.console.color, game.name, game.console.name, null, m)
    }
    var pictures by remember { mutableStateOf(false) }
    // (a game put back from a copy: its channel, at its saves)
    var back by remember { mutableStateOf<ChannelAsk?>(null) }
    if (pictures) GamePictures(anyGameOf(game)) { pictures = false }
    if (HomeGamesHook.savesAway) SavesSheet(game, onOpen = { back = ChannelAsk(anyGameOf(it), listOf(anyGameOf(it)), null, cover = true).also { a -> a.saves = true }; HomeGamesHook.savesAway = false }) { HomeGamesHook.savesAway = false }
    back?.let { GameChannel(it, onStarted = { back = null; onDone() }, onDone = { back = null }) }
    val line = "${game.console.name}  \u00B7  ${com.lumera.app.os.RetroLibrary.engineName(game)}"
    OptionsSheet(game.name, Glyph.Gamepad, "open classic ${game.name}", onDone, cover, face, restLine = line, covered = pictures || HomeGamesHook.savesAway, faceSize = boxSize(anyGameOf(game))) { _, changed ->
        classicRows(context, game, onPlay, changed, onDone, onFresh) { pictures = true }
    }
}

/**
 * A game on a PC, as OK held on its cover in the game view opens it: play it, the PC it plays on,
 * and its picture.
 */
@Composable
internal fun PcGameOptions(game: com.lumera.app.os.PcLibrary.Game, onPlay: () -> Unit, onDone: () -> Unit) {
    val cover = rememberSteamCover(game.title)
    val face: @Composable (Modifier) -> Unit = { m ->
        CoverFace(PcBlue, null, "PC", if (game.isFrontEnd) Glyph.TvScreen else Glyph.Gamepad, game.title, lit = 0f, modifier = m)
    }
    val context = LocalContext.current
    var pictures by remember { mutableStateOf(false) }
    if (pictures) GamePictures(anyGameOf(game)) { pictures = false }
    OptionsSheet(game.title, Glyph.Pc, "open pc game ${game.title}", onDone, cover, face, restLine = "On ${game.pcName}  \u00B7  ${if (game.hdr) "HDR" else "SDR"}") { _, changed ->
        pcRows(context, game, onPlay, changed) { pictures = true }
    }
}

/**
 * The options of [g] for the list in its own channel ([GameChannel]), beside its screen: the same rows
 * as its sheet has, but for the start, which is the button they were opened beside.
 */
internal fun channelRows(context: Context, g: AnyGame, tick: Int, changed: () -> Unit, onDone: () -> Unit, onFresh: () -> Unit, onPictures: () -> Unit, /** How many pictures are kept of it, and the way to them. */ kept: Int = 0, onKept: () -> Unit = {}): List<OsSetRow> = when {
    g.classic != null -> classicRows(context, g.classic, {}, changed, onDone, onFresh, onPictures)
    g.pc != null -> pcRows(context, g.pc, {}, changed, onPictures)
    g.app != null -> gameRows(context, g.app, tick, changed)
    else -> emptyList()
}.filterNot { it.key.endsWith(":play") }.let { rows ->
    if (kept == 0) return@let rows
    // (after the picture it wears: both are of its pictures)
    val at = rows.indexOfFirst { it.key.endsWith("pictures") }.let { if (it < 0) minOf(2, rows.size) else it + 1 }
    rows.take(at) + OsSetRow("channel:kept", "Your captures of it", "$kept", kind = RowKind.Act, glyph = Glyph.Grid, note = "The pictures and clips you have kept of this game, the latest first") { onKept() } + rows.drop(at)
}

/** A PC game's rows. */
private fun pcRows(context: Context, game: com.lumera.app.os.PcLibrary.Game, onPlay: () -> Unit, changed: () -> Unit, onPictures: () -> Unit): List<OsSetRow> =
        listOfNotNull(
            OsSetRow("pcgame:play", "Start", null, kind = RowKind.Act, glyph = Glyph.Play,
                note = "Starts it on ${game.pcName} and plays it here; a sleeping PC is woken first") { onPlay() },
            // (the PC's desktop and Big Picture are ways in, not games to keep)
            favouriteRow(context, "pc:${game.key}", changed).takeUnless { game.isFrontEnd },
            picturesRow(context, game.title, onPictures).takeUnless { game.isFrontEnd },
            OsSetRow("pcgame:where", "Plays on", game.pcName, kind = RowKind.Info, glyph = Glyph.Pc,
                note = "Streamed from ${game.pcName} by Moonlight"),
            OsSetRow("pcgame:picture", "Picture", if (game.hdr) "HDR" else "SDR", kind = RowKind.Info, glyph = Glyph.Sparkle,
                note = if (game.hdr) "The PC sends it in HDR, and the TV shows it so" else "The PC sends it in SDR")
        )

/** A classic game's rows. */
private fun classicRows(context: Context, game: com.lumera.app.os.RetroLibrary.Game, onPlay: () -> Unit, changed: () -> Unit, done: () -> Unit, onFresh: (() -> Unit)? = null, onPictures: () -> Unit): List<OsSetRow> {
    val engine = com.lumera.app.os.RetroLibrary.engineName(game)
    val dolphin = engine == "Dolphin"
    // (a game sent to the box can be taken off it, asked once as the game menu asks; games critic
    // round 2: the PC's games had Remove, the classic ones nothing)
    val sent = game.path.startsWith("${com.lumera.app.os.GameDrop.ROOT_PATH}/")
    val asking = removeAsked?.let { (p, at) -> p == game.path && System.currentTimeMillis() - at < REMOVE_ASK_MS } == true
    val remove = if (!sent) null else OsSetRow(
        "classic:remove", if (asking) "Remove it? Press again" else "Remove from Games", null, kind = RowKind.Act, glyph = Glyph.Bin,
        note = "Takes the game off the box; its saves stay, and it can be sent again"
    ) {
        if (!asking) {
            removeAsked = game.path to System.currentTimeMillis()
            changed()
        } else {
            removeAsked = null
            val app = context.applicationContext
            // (gone from every list at the press; the list read after says so, or puts it back)
            com.lumera.app.os.RetroLibrary.takenOff(game)
            Thread {
                com.lumera.app.os.GameDrop.remove(app, game.path)
                com.lumera.app.os.RetroLibrary.dropped(app)
            }.start()
            done()
        }
    }
    return listOfNotNull(
        OsSetRow("classic:play", if (!dolphin && (com.lumera.app.os.RetroLibrary.lastGame(context)?.path == game.path && com.lumera.app.os.RetroPeople.mine(context, game) || com.lumera.app.os.RetroLeft.knownMoments(game)?.any { it.slot == com.lumera.app.os.RetroSaveFiles.AUTO } == true)) "Continue" else "Start", null, kind = RowKind.Act, glyph = Glyph.Play,
            note = if (dolphin) "Starts it in Dolphin, set for your controller" else "Picks up where you left it, set for your controller") { onPlay() },
        // (the game over from its title, and its save slots cleared: a save manager's two jobs,
        // each asked once as Remove is; function critic 13)
        if (dolphin) null else askedRow(
            "classic:fresh", game.path, "Start from the beginning", "Start over? Press again", Glyph.Restart,
            "Where you left it stands by under Saves; nothing is deleted", changed
        ) {
            if (onFresh != null) onFresh() else {
                com.lumera.app.os.RetroLibrary.playFromStart(context, game)
                done()
            }
        },
        favouriteRow(context, "classic:${game.path}", changed),
        picturesRow(context, game.name, onPictures),
        OsSetRow("classic:engine", "Plays in", engine, kind = RowKind.Info, glyph = Glyph.Arcade,
            note = if (dolphin) "Dolphin plays GameCube and Wii games best on this box" else "RetroArch's ${game.console.name} engine, chosen by itself"),
        // (Dolphin keeps no moment of its own as a game is left: only the game's own saves, on its
        // memory card or the Wii's memory; function critic 3. RetroArch's: Play's own line says it)
        if (!dolphin) null else OsSetRow("classic:resume", "Saves", "The game's own", kind = RowKind.Info, glyph = Glyph.Replay,
            note = "Save in the game as you would on the console; Dolphin keeps them"),
        // (a light game has room for more than its console drew; asked about first for Mario Kart Wii)
        if (!dolphin || !com.lumera.app.os.DolphinLook.knows(game.path)) null else com.lumera.app.os.DolphinTune.sharper(context, game.path).let { on ->
            OsSetRow("classic:sharper", "Sharper picture", if (on) "On" else "Off", kind = RowKind.Toggle, on = on, glyph = Glyph.Sparkle,
                note = if (on) "Drawn at twice the ${game.console.short}\u2019s own resolution from its next start. Turn it off should the game stutter"
                else "Drawn at the ${game.console.short}\u2019s own resolution. A light game has room for twice as much") {
                com.lumera.app.os.DolphinTune.setSharper(context, game.path, !on)
                changed()
            }
        },
        // (how the game is drawn: its own pixels, an old TV's lines, a handheld's grid; OK steps
        // through them, from the next start; function critic 7's flagship ask. The 2D consoles
        // only: a 3D one's picture six times over (an N64's 640x480 at 3840x2880) is more than the
        // box's GPU draws each frame; function critic 8)
        if (dolphin || !com.lumera.app.os.RetroPicture.offered(game.console.short)) null else com.lumera.app.os.RetroLibrary.picture(context, game).let { look ->
            OsSetRow("classic:picture", "Screen look", look.words, kind = RowKind.Act, glyph = Glyph.Sparkle,
                note = look.note + " · OK for ${look.next().words}") {
                com.lumera.app.os.RetroLibrary.setPicture(context, game, look.next())
                changed()
            }
        },
        // (a console's player fetched again, should a build of it have broken: RetroArch's own
        // core updater's one job, in the OS's options; function critic 8)
        if (dolphin) null else run {
            val getting = com.lumera.app.os.RetroCores.getting?.takeIf { it.console == game.console.short }
            val said = playerSaid?.takeIf { it.first == game.path }?.second
            OsSetRow("classic:player", "Get its newest player", getting?.let { "${(it.fraction * 100).toInt()}%" } ?: said, kind = RowKind.Act, glyph = Glyph.Download,
                note = "Fetches the newest ${game.console.name} player from libretro, should the game stop starting. The one it has now is kept") {
                if (getting == null) {
                    val app = context.applicationContext
                    playerSaid = game.path to "Fetching\u2026"
                    Thread {
                        val ok = runCatching { com.lumera.app.os.RetroLibrary.playerAgain(app, game) }.getOrDefault(false)
                        playerSaid = game.path to (if (ok) "Fetched" else "Couldn't fetch it")
                        android.os.Handler(android.os.Looper.getMainLooper()).post { changed() }
                    }.start()
                    changed()
                }
            }
        },
        // (the newest is a nightly build: one that broke a console had no way back; function critic 13)
        if (dolphin || !com.lumera.app.os.RetroLibrary.hasPlayerBefore(context, game)) null else OsSetRow(
            "classic:player-before", "Go back to the previous player", backSaid?.takeIf { it.first == game.path }?.second, kind = RowKind.Act, glyph = Glyph.Replay,
            note = "Should the newest ${game.console.name} player be worse: the two change places, and OK here changes them back"
        ) {
            val app = context.applicationContext
            // (said at the press, and taken back if it could not)
            backSaid = game.path to "Changed"
            changed()
            Thread {
                val ok = runCatching { com.lumera.app.os.RetroLibrary.playerBefore(app, game) }.getOrDefault(false)
                backSaid = game.path to (if (ok) "Changed" else "Couldn't change it")
                android.os.Handler(android.os.Looper.getMainLooper()).post { changed() }
            }.start()
        },
        // (all the games' at once: a box that breaks or starts over loses none)
        if (dolphin) null else OsSetRow("classic:away", "Keep your saves elsewhere too", null, kind = RowKind.Act, glyph = Glyph.Phone,
            note = "On a phone, or on a USB stick by itself after you play, and back from it. Nothing on the box is written over") { HomeGamesHook.savesAway = true },
        OsSetRow("classic:cover", "Find its cover again", coverSaid?.takeIf { it.first == game.path }?.second, kind = RowKind.Act, glyph = Glyph.Picture,
            note = "Looks it up again in libretro's lists, by its name and its own bytes") {
            val app = context.applicationContext
            coverSaid = game.path to "Looking\u2026"
            changed()
            Thread {
                runCatching { com.lumera.app.os.RetroLibrary.findArtAgain(app, game) }
                coverSaid = game.path to (if (com.lumera.app.os.RetroLibrary.art(app, game) != null) "Found" else "None found")
                android.os.Handler(android.os.Looper.getMainLooper()).post { changed() }
            }.start()
        },
        if (dolphin) null else askedRow(
            "classic:forget", game.path, "Delete its save slots", "Delete them? Press again", Glyph.Bin,
            "Your slots and the places you left it, nobody else's. The game's own save stays, and this can't be undone", changed,
            value = forgetSaid?.takeIf { it.first == game.path }?.second
        ) {
            val app = context.applicationContext
            forgetSaid = game.path to "Deleting\u2026"
            changed()
            Thread {
                val ok = runCatching { com.lumera.app.os.RetroSaves.forget(app, game, com.lumera.app.os.RetroSaveFiles.ALL_SLOTS, stop = true) }.getOrDefault(false)
                forgetSaid = game.path to (if (ok) "Deleted" else "Couldn't delete them")
                android.os.Handler(android.os.Looper.getMainLooper()).post { changed() }
            }.start()
        },
        remove
    )
}

/** A row that asks once: OK turns [words] to [ask], a second OK within [REMOVE_ASK_MS] does it. */
private fun askedRow(key: String, path: String, words: String, ask: String, glyph: Glyph, note: String, changed: () -> Unit, value: String? = null, act: () -> Unit): OsSetRow {
    val id = "$key|$path"
    val asking = rowAsked?.let { (k, at) -> k == id && System.currentTimeMillis() - at < REMOVE_ASK_MS } == true
    return OsSetRow(key, if (asking) ask else words, if (asking) null else value, kind = RowKind.Act, glyph = glyph, note = note) {
        if (!asking) { rowAsked = id to System.currentTimeMillis(); changed() }
        else { rowAsked = null; changed(); act() }
    }
}

/**
 * A game's Favourite switch: on, it joins the Favourites group at the top of the game view
 * (function critic 4: a library of hundreds had no way to keep the few played most at hand).
 */
private fun favouriteRow(context: Context, key: String, changed: () -> Unit): OsSetRow {
    val on = OsGames.isFavourite(context, key)
    return OsSetRow(
        "fav:$key", "Favourite", if (on) "On" else "Off", kind = RowKind.Toggle, on = on, glyph = Glyph.Star,
        // (visual critic 6: "puts it under Favourites" was untrue below FAVOURITES_ROW_MIN, where a star is all it gets)
        note = if (on) "Starred in All your games. From $FAVOURITES_ROW_MIN favourites they get their own row" else "Adds a star to its cover. From $FAVOURITES_ROW_MIN favourites they get their own row"
    ) {
        OsGames.setFavourite(context, key, !on)
        changed()
    }
}

/** A picture and a cover of one's own for a game ([GamePictures]): what it wears now, OK to change it. */
private fun picturesRow(context: Context, name: String, open: () -> Unit): OsSetRow {
    val own = com.lumera.app.os.GameFaces.Slot.entries.filter { com.lumera.app.os.GameFaces.has(context, name, it) }
    return OsSetRow(
        "game:pictures", "Picture and cover", if (own.isEmpty()) "Original" else "Yours", kind = RowKind.Act, glyph = Glyph.Picture,
        note = "A screenshot of yours or a photo from the album, everywhere the game stands, for everyone on this box"
    ) { open() }
}

/** The classic game asked about removing and when (a second OK within [REMOVE_ASK_MS] removes it). */
@Volatile private var removeAsked: Pair<String, Long>? = null
/** The row of a classic game's options asked about, by its key and the game's path, and when. */
@Volatile private var rowAsked: Pair<String, Long>? = null
/** What going back to the player before, and deleting its saves, came to, by the game's path. */
@Volatile private var backSaid: Pair<String, String>? = null
@Volatile private var forgetSaid: Pair<String, String>? = null
/** What looking for its cover again came to, by the game's path. */
@Volatile private var coverSaid: Pair<String, String>? = null
/** What fetching a game's player again came to, by the game's path. */
@Volatile private var playerSaid: Pair<String, String>? = null
private const val REMOVE_ASK_MS = 6_000L

/** The options sheet: the thing's mark large on the left, its rows on the right, Home blurred behind. */
@Composable
private fun OptionsSheet(
    title: String,
    glyph: Glyph,
    said: String,
    onDone: () -> Unit,
    cover: androidx.compose.ui.graphics.ImageBitmap? = null,
    /** A game with no picture: its drawn cover, as the game view's grid has it. */
    face: (@Composable (Modifier) -> Unit)? = null,
    /**
     * Said under the cover: what it is and where it plays, never the name again (round 48: the
     * name in the heading, on the drawn cover and under it). It stays as rows take the focus.
     */
    restLine: String? = null,
    /** Another sheet stands over it: only its night is left, or the two are read through one another. */
    covered: Boolean = false,
    /** The shape of [face]: its own box's, as on the shelves. */
    faceSize: androidx.compose.ui.unit.DpSize? = null,
    rowsOf: (tick: Int, changed: () -> Unit) -> List<OsSetRow>
) {
    var tick by remember { mutableIntStateOf(0) }
    var focusedKey by remember { mutableStateOf<String?>(null) }
    var focusedNote by remember { mutableStateOf<Pair<Glyph, String>?>(null) }
    LaunchedEffect(Unit) { Log.i("GameOptions", said) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { Log.i("GameOptions", "closed") } }
    // Home blurs into light under it, as under Settings
    VeilsHome()

    Dialog(
        onDismissRequest = onDone,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        // Home behind keeps its own light: the night over it is drawn here
        val view = LocalView.current
        val blur = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
        DisposableEffect(view) {
            val window = (view.parent as? DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            // (the film under Home blurred too, where the box can)
            blurBehind(window, blur)
            onDispose { }
        }
        val rise = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            rise.animateTo(1f, tween(if (OsAccess.still) 160 else 240, easing = FastOutSlowInEasing))
            Log.i("GameOptions", "risen")
        }
        // (said once its rows are first drawn in full, for the CI to wait on: run 50422304731's
        // shot had the sheet in focus but not yet drawn over Home)
        val told = remember { booleanArrayOf(false) }
        val clear by androidx.compose.animation.core.animateFloatAsState(if (covered) 0f else 1f, tween(if (covered) 120 else 220), label = "optionsCovered")
        Box(Modifier.fillMaxSize().drawBehind {
            sheetNight(rise.value)
            if (!told[0] && rise.value >= 1f) { told[0] = true; Log.i("GameOptions", "drawn") }
        }) {
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = rise.value * clear
                        if (!OsAccess.still) translationY = (1f - rise.value) * 18.dp.toPx()
                    }
                    .padding(start = Side, end = Side, top = 44.dp, bottom = 24.dp)
            ) {
                Box(Modifier.weight(0.4f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    when {
                        // (a game's sheet keeps its status line under the cover; the rows say what they do)
                        cover != null -> CoverShowcase(cover, restLine ?: focusedNote?.second ?: title)
                        face != null -> FaceShowcase(restLine ?: focusedNote?.second ?: title, faceSize, face)
                        else -> Showcase(focusedNote ?: (glyph to title))
                    }
                    // The keys at the foot on the left, as on every sheet
                    Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                        SheetHint("OK", "Choose")
                        SheetHint("Back", "Close")
                    }
                }
                Spacer(Modifier.width(40.dp))
                Column(Modifier.weight(0.6f).fillMaxHeight()) {
                    BasicText(
                        title,
                        style = TextStyle(fontFamily = OutfitFamily, fontWeight = FontWeight.Medium, fontSize = 30.sp, color = Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // (on the rows' keyline, as Settings' title)
                        modifier = Modifier.padding(start = 18.dp)
                    )
                    Spacer(Modifier.height(18.dp))
                    val rows = rowsOf(tick) { tick++ }
                    val first = remember { FocusRequester() }
                    FocusOnceShown(first) { rows.any { it.key == focusedKey } }
                    // (moves with the focus: a sent game's eight rows are taller than the sheet, and the
                    // last, Remove from Games, was squashed to a line)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEachIndexed { i, r ->
                            SetRowView(
                                r,
                                modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                                waiting = i == 0 && rows.none { it.key == focusedKey },
                                onFocus = {
                                    focusedKey = r.key
                                    focusedNote = (r.glyph ?: glyph) to (r.note ?: title)
                                    Log.i("GameOptions", "in focus ${r.key}")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The game's rows, each read as it is now ([tick] changes after each choice). */
private fun gameRows(context: Context, app: InstalledApp, tick: Int, changed: () -> Unit): List<OsSetRow> {
    @Suppress("UNUSED_VARIABLE") val t = tick
    val pkg = app.packageName
    val mode = OsGames.modeFor(context, pkg)
    val bar = OsGames.barFor(context, pkg)
    // The row is already called Played: its value is the time alone ("3 h 20 min this week", "Yesterday")
    val played = OsGames.playLine(context, pkg)?.removePrefix("Played ")?.replaceFirstChar { it.uppercase() }
    fun openAndroid(intent: Intent) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Log.w("GameOptions", "no page for ${intent.action}") }
    }
    return listOf(
        favouriteRow(context, "app:$pkg", changed),
        OsSetRow(
            "game:mode", "Game mode", if (mode == OsGames.Mode.Auto) "On" else "Off",
            kind = RowKind.Toggle, on = mode == OsGames.Mode.Auto, glyph = Glyph.Pulse,
            note = "The TV’s low-latency mode, on only while ${app.name} is in front"
        ) {
            OsGames.setModeFor(context, pkg, if (mode == OsGames.Mode.Auto) OsGames.Mode.Off else OsGames.Mode.Auto)
            changed()
        },
        OsSetRow(
            "game:guide", "PS or Guide button", if (bar) "Game bar" else "The game’s own",
            kind = RowKind.Toggle, on = bar, glyph = Glyph.Gamepad,
            note = if (bar) "A short press brings the game bar down over the game; held, it goes Home"
            else "Left to the game for its own menu; held, it still goes Home"
        ) {
            OsGames.setBarFor(context, pkg, !bar)
            changed()
        },
        OsSetRow(
            "game:played", "Played", played ?: "Not yet this week", kind = RowKind.Info, glyph = Glyph.Timer,
            note = "Time in the game this week"
        ),
        OsSetRow("game:info", "App info", null, glyph = Glyph.Gear, note = "Android’s page for it: storage, permissions, force stop") {
            openAndroid(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        },
        OsSetRow("game:uninstall", "Uninstall", null, kind = RowKind.Act, glyph = Glyph.Bin, note = "Android asks first") {
            openAndroid(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")))
        }
    )
}

/** A kept game's or a PC's rows. */
private fun shortcutRows(context: Context, e: com.lumera.app.os.OsShortcuts.Entry, done: () -> Unit, changed: () -> Unit = {}, onPictures: (() -> Unit)? = null): List<OsSetRow> {
    val app = e.service?.name ?: "Moonlight"
    return buildList {
        add(OsSetRow("pc:play", if (e.pinned) "Start" else "Open", null, kind = RowKind.Act, glyph = Glyph.Play,
            note = if (e.pinned) "Starts it in $app; a sleeping PC is woken first" else "$app wakes the PC and lists its games") {
            com.lumera.app.os.OsShortcuts.open(context, e)
            done()
        })
        // (the same Favourite as the game's own in the game view, where the PC's list has it:
        // games critic round 3 found every sheet but this one with it)
        if (e.pinned) com.lumera.app.os.PcLibrary.now.games
            .firstOrNull { it.title.equals(e.name, ignoreCase = true) && !it.isFrontEnd }
            ?.let { add(favouriteRow(context, "pc:${it.key}", changed)) }
        if (onPictures != null) add(picturesRow(context, gameNamed(e.name)?.title ?: e.name, onPictures))
        if (e.host != null) add(OsSetRow("pc:where", "Plays on", e.host, kind = RowKind.Info, glyph = Glyph.Pc,
            note = "Streamed from ${e.host} by $app"))
        add(OsSetRow("pc:app", "Open $app", null, glyph = e.service?.glyph ?: Glyph.Moon, note = "Its PCs, its settings and every game on them") {
            context.packageManager.getLeanbackLaunchIntentForPackage(e.pkg)
                ?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        })
        if (e.pinned) add(OsSetRow("pc:remove", "Remove from Games", null, kind = RowKind.Act, glyph = Glyph.Bin,
            note = "$app can add it again: Create shortcut on the game") {
            com.lumera.app.os.OsShortcuts.remove(context, e)
            done()
        })
    }
}
