package com.lumera.app.overlay

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.os.OsGames
import com.lumera.app.launcher.OutfitFamily
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: the game bar. A short press of the controller's own button (PS, Xbox, the
 * 8BitDo's heart or home) in a game brings it down over the game, as a console's guide does: the
 * game and how long it has been played, the controllers and their batteries, game mode, the time.
 * It is worked with the controller's face buttons, which every pad sends as keys (its D-pad may
 * come as a hat that only the game sees): A Home, X the app switcher, Y game mode on or off, B
 * back to the game, L1/R1 the volume (the TV's own, over HDMI, where the box's is fixed). The
 * remote works it too (OK Home, Back to the game). It goes by itself after a few seconds untouched.
 */
internal class GameBar(private val context: Context, private val actions: Actions) {
    interface Actions {
        fun home()
        fun switcher()
        fun modeChanged()
        /** Keeps the screen as a picture once the bar has gone ([game]: its name, for the file). */
        fun capture(game: String)
        /** Keeps the last half minute as a clip (Create held). */
        fun clip(game: String)
    }

    /** What the bar shows: the game, its picture and name, and the face buttons' own marks. */
    class Shown(val pkg: String, val name: String, val icon: ImageBitmap?, val playstation: Boolean, val since: Long, val colour: Int = OsGames.LIGHT_BAR_GAME)

    private val shown = mutableStateOf<Shown?>(null)
    private val pads = mutableStateOf<List<OsGames.Pad>>(emptyList())
    private val mode = mutableStateOf(OsGames.Mode.Auto)
    private val touched = mutableLongStateOf(0L)
    private val idle = mutableLongStateOf(IDLE_MS)
    /** The volume just changed with the shoulder buttons, in words, or null. */
    private val volume = mutableStateOf<String?>(null)
    /**
     * A classic game in RetroArch that answers the OS (its network commands, on for every game
     * started from Games): paused under the bar, saved and loaded from it. Null for any other game.
     */
    private val retro = mutableStateOf<RetroRow?>(null)
    /** The bar paused the classic game as it came down, so it carries on as the bar goes. */
    @Volatile private var pausedByBar = false
    private var window: OverlayWindow? = null

    /** Up (read from the keys' own thread, which hands the bar every press while it is). */
    @Volatile var isOpen = false
        private set

    /** When it last came down (the window changes its own coming sets off are not a screen change). */
    @Volatile var openedAt = 0L
        private set

    /** [idleMs]: how long it stays untouched (longer for the CI's slow screenshots). */
    fun open(pkg: String, padKind: OsGames.PadKind?, idleMs: Long = IDLE_MS) {
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        // (a classic game started from Home by its own name, not RetroArch's)
        val name = com.lumera.app.os.RetroLibrary.playingIn(pkg)
            // (a PC's game started from the game view by its own name, not Moonlight's)
            ?: com.lumera.app.os.PcLibrary.playingIn(pkg)
            ?: info?.let { pm.getApplicationLabel(it).toString() }
            ?: OsGames.services.firstOrNull { pkg in it.packages }?.name ?: pkg
        val icon = info?.let { runCatching { pm.getApplicationIcon(it).toBitmap(144, 144).asImageBitmap() }.getOrNull() }
        // (no controller known, as from the CI: the first connected, else a DualSense's marks)
        val ps = (padKind ?: OsGames.pads(context).firstOrNull()?.kind ?: OsGames.PadKind.PlayStation) == OsGames.PadKind.PlayStation
        // (the game's own colour, as the controller's light bar wears it)
        // (a service the box knows wears its own colour even when it isn't installed, as its card does)
        shown.value = Shown(pkg, name, icon, ps, OsGames.since, if (info != null || OsGames.serviceOf(pkg) != null) OsGames.gameLight(context, pkg) else OsGames.LIGHT_BAR_GAME)
        pads.value = OsGames.pads(context)
        mode.value = OsGames.modeFor(context, pkg)
        volume.value = null
        retro.value = null
        askRetro(pkg)
        touched.longValue = SystemClock.uptimeMillis()
        idle.longValue = idleMs
        if (window?.isShowing == true) return
        val w = OverlayWindow(context, OverlayWindow.TOP_RIGHT, exitMs = 240L) { on ->
            shown.value?.let { GameBarUi(it, pads.value, mode.value, volume.value, retro.value, on, touched.longValue, idle.longValue) { close() } }
        }
        window = w
        if (!w.show()) { window = null; return }
        isOpen = true
        openedAt = SystemClock.uptimeMillis()
        android.util.Log.i("GameBar", "open over $pkg")
    }

    /** Its window is off the screen (it leaves over 240 ms after [close], longer on a slow chip). */
    val gone: Boolean get() = window == null

    fun close() {
        if (isOpen) android.util.Log.i("GameBar", "closed")
        // (the classic game carries on as the bar goes, if it was the bar that paused it)
        if (pausedByBar) {
            pausedByBar = false
            if (!OsGames.demo) kotlin.concurrent.thread(name = "retro-resume") { com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE") }
        }
        main.removeCallbacks(createHeld)
        createDown = 0L
        isOpen = false
        val w = window ?: return
        w.hide { if (window === w) window = null }
    }

    /** When Create went down in the bar, 0 when it isn't held. */
    private var createDown = 0L
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    /** Create held: the last half minute kept as a clip, as a console's capture button held does. */
    private val createHeld = Runnable {
        if (createDown == 0L) return@Runnable
        createDown = 0L
        val game = shown.value?.name ?: "Game"
        close()
        actions.clip(game)
    }

    /** A press while the bar is up (on the main thread): what it does, and true, as every press is the bar's. */
    fun key(event: KeyEvent): Boolean {
        // Create let go before it was held: a screenshot, the bar out of it first
        if (event.action == KeyEvent.ACTION_UP) {
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT && createDown != 0L) {
                main.removeCallbacks(createHeld)
                createDown = 0L
                val game = shown.value?.name ?: "Screen"
                close()
                actions.capture(game)
            }
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        // (the shoulders keep stepping the volume while held, as a remote's volume key does)
        val shoulder = event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1
        if (event.repeatCount > 0 && !shoulder) return true
        touched.longValue = SystemClock.uptimeMillis()
        val classic = retro.value
        if (classic != null) when (event.keyCode) {
            // R2 saves the game where it is, L2 goes back to that save, Options/Start quits it
            KeyEvent.KEYCODE_BUTTON_R2 -> { retroDo("SAVE_STATE"); retro.value = classic.copy(said = "Saved"); return true }
            KeyEvent.KEYCODE_BUTTON_L2 -> { retroDo("LOAD_STATE"); close(); return true }
            KeyEvent.KEYCODE_BUTTON_START -> {
                // (no resume first: the game goes, saved as it is left, and Home comes)
                pausedByBar = false
                retroDo("QUIT")
                close()
                actions.home()
                return true
            }
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> nudgeVolume(up = false)
            KeyEvent.KEYCODE_BUTTON_R1 -> nudgeVolume(up = true)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_HOME -> { close(); actions.home() }
            KeyEvent.KEYCODE_BUTTON_X -> { close(); actions.switcher() }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                // For this game: kept as its own choice, the box's stays as it was
                val pkg = shown.value?.pkg
                val next = if (OsGames.modeFor(context, pkg) == OsGames.Mode.Auto) OsGames.Mode.Off else OsGames.Mode.Auto
                if (pkg != null) OsGames.setModeFor(context, pkg, next) else OsGames.setMode(context, next)
                mode.value = next
                actions.modeChanged()
            }
            // Create (Select): pressed, the game's screen kept as a picture as it is let go; held,
            // the last half minute kept as a clip
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                createDown = SystemClock.uptimeMillis()
                main.removeCallbacks(createHeld)
                main.postDelayed(createHeld, CREATE_HOLD_MS)
            }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_ESCAPE -> close()
            else -> Unit
        }
        return true
    }

    /**
     * Whether the game in front is a classic game RetroArch will take the bar's commands for: asked
     * behind (RetroArch answers on the box itself in a few ms); paused under the bar if it plays.
     */
    private fun askRetro(pkg: String) {
        if (OsGames.serviceOf(pkg)?.name != "RetroArch") return
        if (OsGames.demo) {
            // (the CI has no RetroArch: the row as a paused game would show it)
            retro.value = RetroRow(paused = true)
            return
        }
        kotlin.concurrent.thread(name = "retro-status") {
            val status = com.lumera.app.os.RetroCommand.status() ?: return@thread
            if (!status.paused) {
                com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE")
                pausedByBar = true
            }
            main.post { if (isOpen) retro.value = RetroRow(paused = true) }
            android.util.Log.i("GameBar", "classic game answers: ${status.game ?: "?"}")
        }
    }

    private fun retroDo(command: String) {
        android.util.Log.i("GameBar", "classic: $command")
        if (!OsGames.demo) kotlin.concurrent.thread(name = "retro-command") { com.lumera.app.os.RetroCommand.send(command) }
    }

    /**
     * One step of the volume, without the system's own volume panel over the game: the box's own
     * level, or on a box whose output is fixed (HDMI) the TV's or the sound system's over HDMI-CEC,
     * which Android sends for a fixed output's volume.
     */
    private fun nudgeVolume(up: Boolean) {
        val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return
        runCatching {
            audio.adjustStreamVolume(
                android.media.AudioManager.STREAM_MUSIC,
                if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER,
                0
            )
        }
        volume.value = if (audio.isVolumeFixed) {
            if (up) "TV volume up" else "TV volume down"
        } else {
            val now = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            "Volume ${now * 100 / max}%"
        }
        android.util.Log.i("GameBar", "volume ${if (up) "up" else "down"}: ${volume.value}")
    }

    companion object {
        /** How long the bar stays untouched before it goes by itself. */
        const val IDLE_MS = 7_000L
        /** How long Create is held for a clip rather than a screenshot. */
        const val CREATE_HOLD_MS = 600L
    }
}

/** A classic game under the bar: paused there, and what the last command did ("Saved"). */
internal data class RetroRow(val paused: Boolean, val said: String? = null)

/** The bar itself: a wide pane of night glass hanging from the top of the screen. */
@Composable
private fun GameBarUi(shown: GameBar.Shown, pads: List<OsGames.Pad>, mode: OsGames.Mode, volume: String?, retro: RetroRow?, on: Boolean, touched: Long, idleMs: Long, idle: () -> Unit) {
    val enter by animateFloatAsState(
        if (on) 1f else 0f,
        if (on) spring(dampingRatio = 0.8f, stiffness = 340f) else tween(200),
        label = "gameBar"
    )
    LaunchedEffect(touched, idleMs, retro != null) {
        // (a classic game paused under the bar waits for the player: the bar stays)
        if (retro != null) return@LaunchedEffect
        delay(idleMs)
        idle()
    }
    // The clock and the time played, a minute at a time
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // (on the minute itself, as Home's clock turns: round 39 found the bar a minute behind Home)
    LaunchedEffect(Unit) { while (true) { delay(60_050L - System.currentTimeMillis() % 60_000L); now = System.currentTimeMillis() } }
    val shape = RoundedCornerShape(30.dp)
    val text = { size: Float, alpha: Float, bold: Boolean ->
        TextStyle(fontFamily = OutfitFamily, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium, fontSize = size.sp, color = Color.White.copy(alpha = alpha))
    }
    // Says once per opening when the bar has really been drawn all the way in (the CI waits for it:
    // the test emulator's software GPU takes seconds over a new 4K window)
    val told = remember(on) { booleanArrayOf(false) }
    Box(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 30.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                // Home's own margins, so the bar's edges line up with the clock and the tiles under it
                .fillMaxWidth()
                .padding(horizontal = com.lumera.app.launcher.Side)
                .drawBehind {
                    if (on && !told[0] && enter > 0.98f) {
                        told[0] = true
                        android.util.Log.i("GameBar", "drawn")
                    }
                }
                .graphicsLayer {
                    alpha = enter.coerceIn(0f, 1f)
                    translationY = (1f - enter) * -26.dp.toPx()
                    val s = 0.95f + 0.05f * enter
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .shadow(24.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                // (solid: round 21 read Home's date through the glass at 96 %)
                .background(Brush.verticalGradient(listOf(Color(0xFF1A2540), Color(0xFF0A1222))))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.05f))), shape)
                .padding(start = 14.dp, end = 26.dp, top = 14.dp, bottom = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The game, as its own icon, ringed in its own colour (the light bar's), pink for a grey icon
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(1.5.dp, Color(shown.colour).copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (shown.icon != null) Image(shown.icon, contentDescription = null, modifier = Modifier.size(56.dp))
                    // (no icon: the mark and colour its card on the Games tab wears, round 34 saw
                    // RetroArch three ways: a white pad here, a lavender joystick there)
                    else NeonGlyph(OsGames.serviceOf(shown.pkg)?.glyph ?: com.lumera.app.launcher.Glyph.Gamepad, Color(shown.colour), Modifier.size(30.dp), plain = true)
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.widthIn(max = 300.dp)) {
                    BasicText(shown.name, style = text(19f, 1f, true), maxLines = 1)
                    val minutes = if (shown.since <= 0L) -1L else ((android.os.SystemClock.elapsedRealtime() - shown.since) / 60_000L).coerceAtLeast(0L)
                    val length = when {
                        minutes < 1L -> null
                        minutes < 60L -> "$minutes min"
                        else -> "${minutes / 60} h ${minutes % 60} min"
                    }
                    // (what it is doing first: "Paused · played 5 min", round 42 read "Playing ·
                    // 5 min · paused" as two answers)
                    // (round 48: "played 3 min" beside the Games tab's "3 h 20 min this week"
                    // read as two answers to one question: this one says it is this sitting)
                    val played = when {
                        retro?.paused == true -> if (length == null) "Paused" else "Paused · $length this time"
                        minutes < 0L -> "Playing"
                        length == null -> "Playing · just started"
                        else -> "Playing · $length this time"
                    }
                    BasicText(played, style = text(13f, 0.62f, false), maxLines = 1)
                }
                Spacer(Modifier.width(28.dp))
                // Game mode, as the TV has it now
                val modeOn = mode == OsGames.Mode.Auto
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (modeOn) Color(shown.colour).copy(alpha = 0.18f) else Color.White.copy(alpha = 0.07f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NeonGlyph(com.lumera.app.launcher.Glyph.Pulse, if (modeOn) Color(shown.colour) else Color.White.copy(alpha = 0.4f), Modifier.size(16.dp), plain = true)
                    Spacer(Modifier.width(8.dp))
                    BasicText(if (modeOn) "Game mode on · low latency" else "Game mode off", style = text(12.5f, if (modeOn) 0.95f else 0.6f, false), maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                // The controllers: each with its battery as a short bar
                pads.take(3).forEach { pad -> PadChip(pad, text) ; Spacer(Modifier.width(14.dp)) }
                Spacer(Modifier.width(10.dp))
                BasicText(
                    java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(now)),
                    style = text(26f, 0.95f, true), maxLines = 1
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
            Spacer(Modifier.height(10.dp))
            // What the face buttons do, in the marks the controller in hand wears
            val home = @Composable { Hint(if (shown.playstation) FaceMark.Cross else FaceMark.A, "Home", text) }
            val switcher = @Composable { Hint(if (shown.playstation) FaceMark.Square else FaceMark.X, "App switcher", text) }
            val gameMode = @Composable { Hint(if (shown.playstation) FaceMark.Triangle else FaceMark.Y, if (mode == OsGames.Mode.Auto) "Turn off game mode" else "Turn on game mode", text) }
            val back = @Composable { Hint(if (shown.playstation) FaceMark.Circle else FaceMark.B, "Back to the game", text) }
            val create = if (shown.playstation) "Create" else "Select"
            // L1/R1 step the volume; while it changes, its level shows in that hint's own place
            // (round 25: the level at the row's end had no room left: "Volu")
            val sound = @Composable {
                val volumeKeys = if (shown.playstation) "L1  R1" else "LB  RB"
                // (in a place as wide as the level needs, so nothing beside it moves as it shows:
                // round 43 saw Create pushed along by the slider)
                OneOf(
                    if (volume == null) 0 else 1,
                    { PillHint(volumeKeys, "Volume", text) },
                    { VolumeLevel(volumeKeys, volume ?: "Volume 100%", text) }
                )
            }
            // (no "Hold PS: Home" beside them: the first hint already says Home, round 26 read
            // two ways to the same place; the welcome and the controller pages tell the hold)
            if (retro == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    home(); switcher(); gameMode(); back()
                    // (held, the last half minute as a clip, where Instant replay is recording)
                    PillHint(create, if (GameClips.recording) "Screenshot · hold for a clip" else "Screenshot", text)
                    sound()
                }
            } else {
                // A classic game: its own keys (kept and taken back as a console's resume does)
                // under the face buttons', each pair's starts in line (round 42: nine hints in two
                // ragged rows)
                // (the two keys of a column in cells of one width, as wide as its wider key, each
                // mark flush with the cell's end, so the column's words start on one line: round
                // 44 found "Turn off game mode" 40 px left of "Quit the game" under it; one width
                // for every column ran the last one off the bar)
                // (spread over the bar's whole width, the same room between every column and the
                // last ending on the bar's own inner edge: round 46 saw 118 px empty at the right
                // against 48 at the left)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    HintPair(home, cell = 30.dp) {
                        // What saving did, in the key's own place: a green check and the word, so it
                        // reads as that key's answer (round 42: it stood at the row's far end), in
                        // a place as wide as the hint, so the columns beside it stay (round 43)
                        val key = if (shown.playstation) "R2" else "RT"
                        OneOf(
                            if (retro.said == null) 0 else 1,
                            { PillHint(key, "Save the game", text) },
                            {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PillCap(key, text)
                                    Spacer(Modifier.width(8.dp))
                                    NeonGlyph(com.lumera.app.launcher.Glyph.Check, Color(0xFF86FF6A), Modifier.size(14.dp), plain = true)
                                    Spacer(Modifier.width(6.dp))
                                    BasicText(retro.said ?: "Saved", style = text(12.5f, 0.95f, false).copy(color = Color(0xFF86FF6A)), maxLines = 1)
                                }
                            }
                        )
                    }
                    HintPair(switcher, cell = 30.dp) { PillHint(if (shown.playstation) "L2" else "LT", "Load the save", text) }
                    HintPair(gameMode, cell = 58.dp) { PillHint(if (shown.playstation) "Options" else "Start", "Quit the game", text) }
                    HintPair(back, cell = 52.dp) { sound() }
                    HintPair({ PillHint(create, "Screenshot", text) }) {
                        // (held, the last half minute as a clip, where Instant replay is recording)
                        if (GameClips.recording) PillHint(create, "Hold: save a clip", text)
                    }
                }
            }
        }
    }
}

/** One of [options] shown, in a place as wide as the widest of them, so nothing beside it moves as they change. */
@Composable
private fun OneOf(shown: Int, vararg options: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.CenterStart) {
        options.forEachIndexed { i, option ->
            Box(Modifier.graphicsLayer { alpha = if (i == shown) 1f else 0f }) { option() }
        }
    }
}

/** The volume's level in the volume hint's own place: its keys, a short bar and the figure. */
@Composable
private fun VolumeLevel(keys: String, volume: String, text: (Float, Float, Boolean) -> TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PillCap(keys, text)
        Spacer(Modifier.width(8.dp))
        val pct = volume.removePrefix("Volume ").removeSuffix("%").toIntOrNull()
        if (pct != null) {
            Box(
                Modifier
                    .size(56.dp, 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.18f))
                    .drawBehind { drawRoundRect(Color.White, size = Size(size.width * pct.coerceIn(0, 100) / 100f, size.height), cornerRadius = CornerRadius(2.dp.toPx())) }
            )
            Spacer(Modifier.width(8.dp))
            // (a figure's width fixed, so 9 % and 100 % take the same room)
            BasicText("$pct%", style = text(12.5f, 0.95f, true), maxLines = 1, modifier = Modifier.widthIn(min = 34.dp))
        } else BasicText(volume, style = text(12.5f, 0.95f, true), maxLines = 1)
    }
}

/** Two hints one over the other, their starts in line: a face button's, and a classic game's own under it. */
@Composable
private fun HintPair(top: @Composable () -> Unit, cell: androidx.compose.ui.unit.Dp? = null, under: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalKeyCell provides cell) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) { top() }
            Box(Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) { under() }
        }
    }
}

@Composable
private fun PadChip(pad: OsGames.Pad, text: (Float, Float, Boolean) -> TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        NeonGlyph(OsGames.glyphOf(pad.kind), Color.White.copy(alpha = 0.85f), Modifier.size(20.dp), plain = true)
        Spacer(Modifier.width(7.dp))
        Column {
            BasicText(OsGames.shortName(pad), style = text(12f, 0.85f, false), maxLines = 1)
            val level = pad.battery
            if (level != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.lumera.app.launcher.BatteryMark(level, pad.charging)
                    Spacer(Modifier.width(6.dp))
                    BasicText("$level%" + if (pad.charging) " · charging" else "", style = text(11f, 0.6f, false), maxLines = 1)
                }
            }
        }
    }
}

/** One of the small middle buttons (Create, Select), named in a pill, and what it does. */
@Composable
private fun PillHint(button: String, words: String, text: (Float, Float, Boolean) -> TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PillCap(button, text)
        Spacer(Modifier.width(8.dp))
        BasicText(words, style = text(12.5f, 0.8f, false), maxLines = 1)
    }
}

/** The width every key's mark takes where hints stand in columns (a classic game's bar), or null. */
private val LocalKeyCell = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.unit.Dp?> { null }

/**
 * [mark] in the middle of a cell of [LocalKeyCell]'s width (as it is where there is none): the
 * words after it start on one line down the column, and the marks stand centred over each other
 * (round 46: flush right, ✕ and R2 began at different x).
 */
@Composable
private fun KeyCell(mark: @Composable () -> Unit) {
    val cell = LocalKeyCell.current
    if (cell == null) mark() else Box(Modifier.widthIn(min = cell), contentAlignment = Alignment.Center) { mark() }
}

/** A wide button's name in its pill (Create, L1 R1). */
@Composable
private fun PillCap(button: String, text: (Float, Float, Boolean) -> TextStyle) = KeyCell {
    Box(
        Modifier.height(22.dp).clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(11.dp)).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) { BasicText(button, style = text(10.5f, 0.9f, true), maxLines = 1) }
}

/** A face button's own mark: the letters most pads wear, or PlayStation's shapes in their colours. */
private enum class FaceMark { A, B, X, Y, Cross, Circle, Square, Triangle }

@Composable
private fun Hint(mark: FaceMark, words: String, text: (Float, Float, Boolean) -> TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        KeyCell { Box(
            Modifier.size(22.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            when (mark) {
                FaceMark.A, FaceMark.B, FaceMark.X, FaceMark.Y -> BasicText(mark.name, style = text(11.5f, 0.95f, true))
                else -> Canvas(Modifier.size(11.dp)) {
                    val s = 1.6.dp.toPx()
                    val w = size.width
                    when (mark) {
                        FaceMark.Cross -> {
                            drawLine(Color(0xFF8FB8FF), Offset(0f, 0f), Offset(w, w), s)
                            drawLine(Color(0xFF8FB8FF), Offset(w, 0f), Offset(0f, w), s)
                        }
                        FaceMark.Circle -> drawCircle(Color(0xFFFF8A9A), radius = w / 2f - s / 2f, style = Stroke(s))
                        FaceMark.Square -> drawRect(Color(0xFFF2A8E0), topLeft = Offset(s / 2f, s / 2f), size = Size(w - s, w - s), style = Stroke(s))
                        else -> {
                            val p = androidx.compose.ui.graphics.Path().apply { moveTo(w / 2f, s / 2f); lineTo(w - s / 2f, w - s / 2f); lineTo(s / 2f, w - s / 2f); close() }
                            drawPath(p, Color(0xFF6FE3C8), style = Stroke(s))
                        }
                    }
                }
            }
        } }
        Spacer(Modifier.width(8.dp))
        BasicText(words, style = text(12.5f, 0.8f, false), maxLines = 1)
    }
}
