package com.lumera.app.overlay

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.NeonGlyph
import com.lumera.app.launcher.OutfitFamily
import com.lumera.app.os.OsGames
import com.lumera.app.os.RetroLibrary
import com.lumera.app.os.RetroSaves
import kotlinx.coroutines.delay

/**
 * Neon Tokyo OS: the game menu. A short press of the controller's own button (PS, Xbox, the
 * 8BitDo's heart or home) in a game opens it over the game, as a console's own does: a classic
 * game pauses under it, the game's name and how long it has been played stand at the top with the
 * controllers and their batteries, and along the foot a row of cards worked with the controller's
 * D-pad or stick and A (the remote's arrows and OK too): back to the game, save and load (four
 * slots, each with the picture of its moment), restart, a screenshot, game mode, Home, quit.
 *
 * The buttons a player reaches for without looking still work as they did: B back to the game,
 * R2/L2 the quick save and its load, L1/R1 the volume, X the app switcher, Y game mode, Create a
 * screenshot (held, a clip). Over an Android game or a stream that can't be paused, the menu
 * has what applies there. A game that goes on under it closes it after a few seconds untouched.
 */
internal class GameBar(private val context: Context, private val actions: Actions) {
    interface Actions {
        fun home()
        fun switcher()
        fun modeChanged()
        /** Keeps the screen as a picture once the menu has gone ([game]: its name, for the file); [taken] as the picture is taken (or isn't). */
        fun capture(game: String, taken: () -> Unit = {})
        /** Keeps the last half minute as a clip (Create held). */
        fun clip(game: String)
        /** A word over the game once the menu has gone ("Saved in slot 2"). */
        fun note(title: String, detail: String) {}
        /** Dolphin's own menu over its game (its save states, discs): a Back sent to it once the menu has gone. */
        fun dolphinMenu() {}
    }

    /** What the menu shows: the game, its picture and name, and the face buttons' own marks. */
    class Shown(val pkg: String, val name: String, val icon: ImageBitmap?, val playstation: Boolean, val since: Long, val colour: Int = OsGames.LIGHT_BAR_GAME, val nintendo: Boolean = false)

    /** What a card of the menu does. */
    enum class Act(val words: String, val glyph: Glyph) {
        Resume("Resume", Glyph.Play),
        Save("Save", Glyph.Download),
        Load("Load", Glyph.Layers),
        Restart("Restart", Glyph.Restart),
        Speed("Speed", Glyph.FastForward),
        Rewind("Rewind", Glyph.Rewind),
        Disc("Next disc", Glyph.Ring),
        // (a GameCube or Wii game's save states are Dolphin's own: its menu, a card away;
        // function critic 13 found Back over Dolphin had taken the only way to them)
        DolphinStates("Save states", Glyph.Layers),
        Screenshot("Screenshot", Glyph.Picture),
        Clip("Save a clip", Glyph.Replay),
        Mode("Game mode", Glyph.Pulse),
        Switcher("App switcher", Glyph.Grid),
        Home("Home", Glyph.Tv),
        Quit("Quit game", Glyph.Power)
    }

    /** Where the focus is: a card of the row along the foot, or a save slot above it. */
    data class Focus(val slots: Boolean, val index: Int)

    /** The slots shown above the cards: to save into, or to load from. */
    enum class SlotsFor { Save, Load }

    private val shown = mutableStateOf<Shown?>(null)
    private val pads = mutableStateOf<List<OsGames.Pad>>(emptyList())
    private val mode = mutableStateOf(OsGames.Mode.Auto)
    private val touched = mutableLongStateOf(0L)
    private val idle = mutableLongStateOf(IDLE_MS)
    /** The volume just changed with the shoulder buttons, in words, or null. */
    private val volume = mutableStateOf<String?>(null)
    /**
     * A classic game in RetroArch that answers the OS (its network commands, on for every game
     * started from Games): paused under the menu, saved and loaded from it. Null for any other game.
     */
    private val retro = mutableStateOf<RetroRow?>(null)
    /** That classic game itself (its file, for its saves), where it was started from Home. */
    private val classic = mutableStateOf<RetroLibrary.Game?>(null)
    private val focus = mutableStateOf(Focus(false, 0))
    private val slotsFor = mutableStateOf<SlotsFor?>(null)
    private val slots = mutableStateOf<List<RetroSaves.Slot>>(emptyList())
    /** The slot just saved into (its picture flashes, "Saved" under it), or null. */
    private val savedSlot = mutableStateOf<Int?>(null)
    /** A card or a slot asked once to do something that can't be undone (restart, a save over a save): a second OK does it. */
    private val asked = mutableStateOf<String?>(null)
    /**
     * When the classic game going fast was started (its start's time, so a game started again,
     * which RetroArch starts at its own speed, isn't said to be fast); 0 at its own speed.
     */
    private val fastAt = mutableLongStateOf(0L)
    private fun fastNow(): Boolean = fastAt.value != 0L && fastAt.value == com.lumera.app.os.RetroLibrary.startedAt(context)

    /** The classic game menu paused the game as it opened, so it carries on as the menu goes. */
    @Volatile private var pausedByBar = false
    private var window: OverlayWindow? = null

    /** Open (read from the keys' own thread, which hands the menu every press while it is). */
    @Volatile var isOpen = false
        private set(v) { field = v; anyOpen = v }

    /** When it last opened (the window changes its own coming sets off are not a screen change). */
    @Volatile var openedAt = 0L
        private set

    /** The cards along the foot, for what plays now. */
    private fun acts(): List<Act> =
        if (retro.value != null) listOfNotNull(
            // (Speed: fast forward, as a handheld front end has; function critic 4. A classic
            // game's Game mode stays in its options: the TV's low-latency mode is always right for
            // one, and the row holds nine cards at most)
            Act.Resume, Act.Save, Act.Load, Act.Restart, Act.Speed,
            // (the last seconds back, on the light consoles that keep them: function critic 4 and 6)
            Act.Rewind.takeIf { com.lumera.app.os.RetroCommand.rewinds(classic.value?.console?.short) },
            // (a game on several discs, its list of them: the disc changed as the console's lid
            // was; function critic 4)
            Act.Disc.takeIf { classic.value?.path?.endsWith(".m3u", ignoreCase = true) == true },
            // (the last half minute kept, as for every other game while Instant replay runs;
            // function critic 5)
            Act.Screenshot, Act.Clip.takeIf { GameClips.recording }, Act.Home, Act.Quit
        )
        else listOfNotNull(
            Act.Resume,
            Act.DolphinStates.takeIf { shown.value?.pkg == com.lumera.app.os.RetroLibrary.DOLPHIN },
            Act.Screenshot, Act.Clip.takeIf { GameClips.recording }, Act.Mode, Act.Switcher, Act.Home,
            // (Dolphin and Android games end from the menu too, as a console's do; a PC's game is
            // the PC's to end, so a stream is only left; function critic 3)
            Act.Quit.takeUnless { shown.value?.pkg?.let { com.lumera.app.os.PcLibrary.isMoonlight(it) } == true }
        )

    /** The slots the menu offers (the quick save and three more; where the game was left is RetroArch's own at its start). */
    private fun menuSlots(): List<RetroSaves.Slot> = slots.value.filter { it.slot >= 0 }

    /**
     * [idleMs]: how long a game that goes on under it leaves it untouched (longer for the CI's slow
     * screenshots). [why]: what brought it down when the player didn't (a controller that dropped),
     * said over the game's name.
     */
    fun open(pkg: String, padKind: OsGames.PadKind?, idleMs: Long = IDLE_MS, why: String? = null) {
        reason = why
        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        // (a classic game started from Home by its own name, not RetroArch's; the CI's stand-in
        // is Super Mario World, as no RetroArch runs there)
        val game = RetroLibrary.playing(context, pkg) ?: if (OsGames.demo && OsGames.serviceOf(pkg)?.name == "RetroArch") RetroLibrary.demoPlaying() else null
        val name = game?.name
            ?: RetroLibrary.playingIn(pkg)
            // (a PC's game started from the game view by its own name, not Moonlight's)
            ?: com.lumera.app.os.PcLibrary.playingIn(pkg)
            ?: info?.let { pm.getApplicationLabel(it).toString() }
            ?: OsGames.services.firstOrNull { pkg in it.packages }?.name ?: pkg
        // (a classic game's own box where it has one, else the app's icon)
        val icon = game?.let { RetroLibrary.cachedArt(it) }
            ?: info?.let { runCatching { pm.getApplicationIcon(it).toBitmap(144, 144).asImageBitmap() }.getOrNull() }
        // (no controller known, as from the CI: the first connected, else a DualSense's marks)
        val ps = (padKind ?: OsGames.pads(context).firstOrNull()?.kind ?: OsGames.PadKind.PlayStation) == OsGames.PadKind.PlayStation
        // (the game's own colour, as the controller's light bar wears it; a classic game wears its console's)
        val colour = game?.console?.color?.toArgb()
            ?: if (info != null || OsGames.serviceOf(pkg) != null) OsGames.gameLight(context, pkg) else OsGames.LIGHT_BAR_GAME
        // (a pad printed with Nintendo's letters, B at the bottom: the hints say the letter that is
        // printed there; function critic 4 found "A Select" pointing at an 8BitDo's right button)
        val kind = padKind ?: OsGames.pads(context).firstOrNull()?.kind
        val nintendo = !ps && OsGames.nintendoLetters(kind, OsGames.pads(context).firstOrNull { it.kind == kind }?.name)
        shown.value = Shown(pkg, name, icon, ps, OsGames.since, colour, nintendo)
        classic.value = game
        pads.value = OsGames.pads(context)
        mode.value = OsGames.modeFor(context, pkg)
        volume.value = null
        retro.value = null
        slotsFor.value = null
        slots.value = emptyList()
        savedSlot.value = null
        asked.value = null
        focus.value = Focus(false, 0)
        askRetro(pkg)
        // (the OS app started again since the game did: the library read behind, the game known
        // by the one started last in this RetroArch, its slots and name back in the menu)
        if (game == null && !OsGames.demo && OsGames.serviceOf(pkg)?.name == "RetroArch") kotlin.concurrent.thread(name = "menu-game") {
            RetroLibrary.load(context)
            val g = RetroLibrary.playing(context, pkg) ?: return@thread
            main.post {
                val s = shown.value
                if (!isOpen || s?.pkg != pkg || classic.value != null) return@post
                classic.value = g
                shown.value = Shown(s.pkg, g.name, RetroLibrary.cachedArt(g) ?: s.icon, s.playstation, s.since, g.console.color.toArgb(), s.nintendo)
            }
        }
        if (game != null && RetroLibrary.cachedArt(game) == null) kotlin.concurrent.thread(name = "menu-art") {
            // (kept from the Games screens, else fetched now: libretro's box by the game's name)
            if (RetroLibrary.art(context, game) == null) RetroLibrary.fetchArt(context, listOf(game))
            RetroLibrary.art(context, game)?.let { art -> main.post { shown.value?.takeIf { it.pkg == pkg }?.let { s -> shown.value = Shown(s.pkg, s.name, art, s.playstation, s.since, s.colour, s.nintendo) } } }
        }
        touched.longValue = SystemClock.uptimeMillis()
        idle.longValue = idleMs
        if (window?.isShowing == true) return
        val w = OverlayWindow(context, OverlayWindow.FULL, exitMs = 260L, fullScreen = true, onKey = ::fromWindow, onFocused = ::hasFocus) { on ->
            shown.value?.let { s ->
                GameMenuUi(
                    MenuState(s, pads.value, mode.value, volume.value, retro.value, classic.value, acts(), focus.value, slotsFor.value, menuSlots(), savedSlot.value, asked.value, fast = fastNow(), held = heldStill.value),
                    on, touched.longValue, idle.longValue
                ) { close() }
            }
        }
        window = w
        if (!w.show()) { window = null; return }
        isOpen = true
        openedAt = SystemClock.uptimeMillis()
        android.util.Log.i("GameBar", "open over $pkg" + if (game != null) " (${game.name})" else "")
    }

    /**
     * The menu's window has the focus. Dolphin stands still under the menu, as RetroArch does by
     * itself: its process held by root until the menu goes (function critic 7 found the GameCube
     * game playing on under it). Held only now, a moment after the focus left it: held as the menu
     * opened, it never answered the key it was still being given, nor that the focus had gone, and
     * Android said it wasn't responding over the menu (the speed critic, round 18).
     */
    private fun hasFocus() {
        main.removeCallbacks(holdStill)
        if (isOpen) main.postDelayed(holdStill, HOLD_AFTER_MS)
    }

    private val holdStill = Runnable {
        val pkg = shown.value?.pkg
        if (isOpen && frozen == null && pkg == RetroLibrary.DOLPHIN && !OsGames.demo && com.lumera.app.os.RootShell.possible) freeze(pkg, true)
    }

    /** The app game [pkg] held still (SIGSTOP) or let go (SIGCONT), as root, in the order asked. */
    private fun freeze(pkg: String, hold: Boolean) {
        if (hold) frozen = pkg else if (frozen == pkg) frozen = null else return
        if (!hold) heldStill.value = false
        val q = com.lumera.app.os.RootShell.quote(pkg)
        freezeLane.execute {
            val said = com.lumera.app.os.RootShell.run("for p in \$(pidof $q); do kill -${if (hold) "STOP" else "CONT"} \$p; done; echo ${if (hold) "held" else "let go"}")
            android.util.Log.i("GameBar", "$pkg ${said?.trim() ?: "not ${if (hold) "held" else "let go"}"}")
            // (the menu waits for the player only once root has really held the game: with root
            // not given, Dolphin plays on and the menu goes by itself as over any game;
            // function critic 9)
            if (hold && said?.contains("held") == true) main.post { if (frozen == pkg) heldStill.value = true }
        }
    }

    /** Root has held the app game still under the menu (said back by the shell). */
    private val heldStill = mutableStateOf(false)

    /** The app game the menu holds still, if one. */
    @Volatile private var frozen: String? = null

    /** Its window is off the screen (it leaves over 260 ms after [close], longer on a slow chip). */
    val gone: Boolean get() = window == null

    /**
     * The menu goes. [after] runs on RetroArch's lane once its window has gone and RetroArch has
     * the focus again: RetroArch 1.22 pauses itself and goes idle while another window has the
     * focus, and an idle RetroArch drops the commands that act as its hotkeys (fast forward, the
     * disc's lid, a save into the slot in use), so those are sent only then (function critic 5).
     */
    fun close(fast: Boolean = false, letGo: Boolean = true, after: (() -> Unit)? = null) {
        if (isOpen) android.util.Log.i("GameBar", "closed")
        // (the time the game stood still under the menu isn't play: function critic 11 found it
        // counted in "Played … this week")
        if (isOpen && openedAt > 0L && (retro.value != null || heldStill.value)) {
            OsGames.pausedMs += (SystemClock.uptimeMillis() - openedAt).coerceAtLeast(0L)
        }
        main.removeCallbacks(holdStill)
        reason = null
        // (Dolphin let go first, whatever comes next: back to it, Home, the switcher or Quit; held
        // on only for a screenshot, let go once the picture is taken)
        if (letGo) frozen?.let { freeze(it, false) }
        // (the classic game carries on as the menu goes, if it was the menu that paused it)
        val resume = pausedByBar
        pausedByBar = false
        main.removeCallbacks(createHeld)
        createDown = 0L
        isOpen = false
        val gone = Runnable {
            if (OsGames.demo || (!resume && after == null)) return@Runnable
            retroLane.execute {
                // (RetroArch carries on by itself as it gets the focus back: a toggle only when it
                // is still paused a moment later, so the game never pauses with no menu over it;
                // [fast]'s [after] holds the game itself, the moment it plays again)
                if (resume && !fast && com.lumera.app.os.RetroCommand.status()?.paused == true) {
                    Thread.sleep(AFTER_GONE_MS * 2)
                    if (com.lumera.app.os.RetroCommand.status()?.paused == true) com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE")
                }
                after?.invoke()
            }
        }
        val w = window
        // ([fast]: the window gone at once, no leaving animation, and RetroArch asked straight away:
        // a save is of the moment the menu opened, not of play the player never saw; function critic 7)
        val wait = if (fast) 0L else AFTER_GONE_MS
        if (w == null) { main.postDelayed(gone, wait); return }
        w.hide(now = fast) { if (window === w) window = null; main.postDelayed(gone, wait) }
    }

    /** When Create went down in the menu, 0 when it isn't held. */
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

    /**
     * A key that reached the menu's own window (a controller's D-pad and stick as Android turns
     * them into keys, and the CI's keys): handled as one from the keys' own filter. The volume
     * keys are the TV's.
     */
    private fun fromWindow(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_MUTE) return false
        if (!isOpen) return false
        return key(event)
    }

    /** A press while the menu is open (on the main thread): what it does, and true, as every press is the menu's. */
    fun key(event: KeyEvent): Boolean {
        // (a press queued behind the menu's going, posted while it was still open, acts on nothing:
        // a pad sending L2 as a key and an axis in one report ran a second save on a closed menu;
        // function critic 10. Create's let-go still takes its screenshot)
        if (!isOpen && !(event.action == KeyEvent.ACTION_UP && createDown != 0L)) return true
        // Create let go before it was held: a screenshot, the menu out of it first
        if (event.action == KeyEvent.ACTION_UP) {
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_SELECT && createDown != 0L) {
                main.removeCallbacks(createHeld)
                createDown = 0L
                shot()
            }
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true
        // (the shoulders keep stepping the volume while held, as a remote's volume key does; the
        // D-pad keeps moving along the row)
        val shoulder = event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1
        val along = event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (event.repeatCount > 0 && !shoulder && !along) return true
        touched.longValue = SystemClock.uptimeMillis()
        // (the volume leaves the header with the next other press too: in the CI's still pictures
        // it has no clock of its own, and visual critic 6 saw it stay over every later card)
        if (!shoulder && volume.value != null) { main.removeCallbacks(volumeGone); volume.value = null }
        val isClassic = retro.value != null
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> move(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> move(1)
            // The slots stand over the cards: up into them, down back to the card that opened them
            KeyEvent.KEYCODE_DPAD_UP -> if (!focus.value.slots && slotsFor.value != null) { asked.value = null; focus.value = Focus(true, slotStart()) }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (focus.value.slots) backToCards()
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> activate()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (slotsFor.value != null) backToCards(shut = true) else close()
            // (the button that opened it, and Start as a pause menu's own, back to the game)
            KeyEvent.KEYCODE_BUTTON_MODE, KeyEvent.KEYCODE_BUTTON_START -> close()
            KeyEvent.KEYCODE_BUTTON_L1 -> nudgeVolume(up = false)
            KeyEvent.KEYCODE_BUTTON_R1 -> nudgeVolume(up = true)
            // R2 saves the game where it is (the quick save), L2 goes back to it
            KeyEvent.KEYCODE_BUTTON_R2 -> if (isClassic) saveInto(0)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (isClassic) quickLoadAsked()
            KeyEvent.KEYCODE_BUTTON_X -> leave { actions.switcher() }
            KeyEvent.KEYCODE_BUTTON_Y -> toggleMode()
            // Create (Select): pressed, the game's screen kept as a picture as it is let go; held,
            // the last half minute kept as a clip
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                createDown = SystemClock.uptimeMillis()
                main.removeCallbacks(createHeld)
                main.postDelayed(createHeld, CREATE_HOLD_MS)
            }
            else -> Unit
        }
        return true
    }

    private fun move(by: Int) {
        val f = focus.value
        val count = if (f.slots) menuSlots().size else acts().size
        if (count == 0) return
        val next = (f.index + by).coerceIn(0, count - 1)
        if (next != f.index) { asked.value = null; focus.value = f.copy(index = next) }
    }

    /** Where the focus lands in the slots: an empty one to save into (else the oldest), the newest to load. */
    private fun slotStart(): Int {
        val list = menuSlots()
        if (list.isEmpty()) return 0
        return when (slotsFor.value) {
            SlotsFor.Save -> list.indexOfFirst { it.empty }.takeIf { it >= 0 } ?: list.indices.minByOrNull { list[it].at } ?: 0
            else -> list.indices.filter { !list[it].empty }.maxByOrNull { list[it].at } ?: 0
        }
    }

    /** Back from the slots to the card that opened them ([shut]: and the slots go). */
    private fun backToCards(shut: Boolean = false) {
        val opened = when (slotsFor.value) { SlotsFor.Save -> Act.Save; SlotsFor.Load -> Act.Load; null -> null }
        asked.value = null
        focus.value = Focus(false, acts().indexOf(opened).coerceAtLeast(0))
        if (shut) slotsFor.value = null
    }

    private fun activate() {
        val f = focus.value
        if (f.slots) {
            val slot = menuSlots().getOrNull(f.index) ?: return
            when (slotsFor.value) {
                SlotsFor.Save -> {
                    // (a slot that holds a save, or may, asks once before it is saved over)
                    if (!slot.empty && asked.value != "slot:${slot.slot}") { asked.value = "slot:${slot.slot}"; return }
                    saveInto(slot.slot)
                }
                // (an empty-looking slot too: loadFrom asks the box and says "Nothing saved" if so,
                // where before OK did nothing and said nothing; function critic 12)
                SlotsFor.Load -> loadFrom(slot.slot)
                null -> Unit
            }
            return
        }
        when (acts().getOrNull(f.index)) {
            Act.Resume -> close()
            Act.Save -> openSlots(SlotsFor.Save)
            Act.Load -> openSlots(SlotsFor.Load)
            Act.Restart -> {
                // (asks once: a second OK starts the game over)
                if (asked.value != "restart") { asked.value = "restart"; return }
                // (once RetroArch has its focus back and plays: sent while the menu had the focus it
                // could land on a RetroArch gone idle, as Speed and Save avoid; function critic 10)
                android.util.Log.i("GameBar", "classic: RESET")
                close {
                    playing()
                    if (!OsGames.demo) com.lumera.app.os.RetroCommand.send("RESET")
                }
            }
            Act.Speed -> {
                // (back to the game first: a paused RetroArch doesn't take the toggle)
                val on = !fastNow()
                android.util.Log.i("GameBar", "classic: FAST_FORWARD")
                if (OsGames.demo) fastAt.value = if (on) com.lumera.app.os.RetroLibrary.startedAt(context) else 0L
                // (once RetroArch plays again, and the card's word changed only once the toggle
                // went: function critic 6)
                close {
                    playing()
                    com.lumera.app.os.RetroCommand.send("FAST_FORWARD")
                    val at = if (on) com.lumera.app.os.RetroLibrary.startedAt(context) else 0L
                    main.post { fastAt.value = at }
                }
            }
            Act.Rewind -> {
                // (RetroArch goes back while its rewind is held: held from here, a frame at a time,
                // once it plays again; every second frame kept, so 2.5 s held is 5 s back)
                android.util.Log.i("GameBar", "classic: REWIND")
                close {
                    playing()
                    val until = SystemClock.uptimeMillis() + REWIND_HOLD_MS
                    while (SystemClock.uptimeMillis() < until) {
                        com.lumera.app.os.RetroCommand.send("REWIND")
                        // (twice a frame: a frame with no REWIND plays on instead, so 15 ms steps
                        // against 16.7 ms frames went back in jerks; a second in one frame is
                        // harmless; function critic 7)
                        Thread.sleep(8L)
                    }
                }
            }
            Act.Disc -> {
                // (back to the game, then the lid opened, the next disc in, the lid shut, each once
                // RetroArch plays again)
                android.util.Log.i("GameBar", "classic: next disc")
                close {
                    playing()
                    com.lumera.app.os.RetroCommand.send("DISK_EJECT_TOGGLE")
                    Thread.sleep(DISC_STEP_MS)
                    com.lumera.app.os.RetroCommand.send("DISK_NEXT")
                    Thread.sleep(DISC_STEP_MS)
                    com.lumera.app.os.RetroCommand.send("DISK_EJECT_TOGGLE")
                }
            }
            Act.Screenshot -> shot()
            Act.DolphinStates -> {
                android.util.Log.i("GameBar", "Dolphin's own menu")
                close()
                actions.dolphinMenu()
            }
            Act.Clip -> { val game = shown.value?.name ?: "Game"; close(); actions.clip(game) }
            Act.Mode -> toggleMode()
            Act.Switcher -> leave { actions.switcher() }
            Act.Home -> leave { actions.home() }
            Act.Quit -> {
                // (asks once, as a console does: a second OK ends the game, saved as it is left)
                if (asked.value != "quit") { asked.value = "quit"; return }
                // (RetroArch itself is never ended from outside, even when it didn't answer: it
                // is asked to quit, so it writes its saves; function critic 4)
                if (retro.value == null && OsGames.serviceOf(shown.value?.pkg ?: "")?.name != "RetroArch") { quitApp(); return }
                // (no resume first: the game goes, saved as it is left, and Home comes)
                pausedByBar = false
                heldIn = null
                android.util.Log.i("GameBar", "classic: QUIT")
                if (OsGames.demo) { close(); actions.home(); return }
                // (function critic 3: an older RetroArch takes the command as its quit key and asks
                // for a second press on a screen the OS keeps quiet: once more while it still
                // answers; Home only once it has gone, its saves written as it closed)
                // (the window gone at once and QUIT sent the moment RetroArch has the focus again,
                // held still there: sent while the menu had it, the hotkey was lost and the game
                // played on unseen until the retry, its exit save of that moment; function critic 13)
                close(fast = true) {
                    // (kept with its picture first, as leaving does: ended alone it wrote where it was
                    // with the picture of the time before beside it)
                    if (catchPlaying()) Thread.sleep(SLOT_STEP_MS)
                    keepWhereItIs()
                    com.lumera.app.os.RetroCommand.send("QUIT")
                    Thread.sleep(1_200L)
                    if (com.lumera.app.os.RetroCommand.status() != null) com.lumera.app.os.RetroCommand.send("QUIT")
                    var waits = 0
                    while (waits++ < 6 && com.lumera.app.os.RetroCommand.status() != null) Thread.sleep(500L)
                    main.post { actions.home() }
                }
            }
            null -> Unit
        }
    }

    /**
     * A game that is an app of its own (Dolphin, an Android game) ends as one: Home first, so it
     * is told it is left and writes what it keeps, then its process goes (root's force-stop where
     * root works, else Android's own end for an app in the background).
     */
    private fun quitApp() {
        val pkg = shown.value?.pkg ?: return
        close()
        actions.home()
        android.util.Log.i("GameBar", "quit app $pkg")
        if (OsGames.demo) return
        // (a lane of its own: its wait and Dolphin's settling never hold RetroArch's commands
        // back; and a quit is called off when the same app is started again meanwhile, so a
        // second GameCube game is never ended by the first one's quit; function critic 7)
        val token = SystemClock.uptimeMillis()
        quitting[pkg] = token
        quitLane.execute {
            Thread.sleep(QUIT_APP_WAIT_MS)
            if (quitting[pkg] != token) { android.util.Log.i("GameBar", "quit app $pkg: started again, kept"); return@execute }
            // (Dolphin only once its memory card and Wii saves have settled, never mid-write)
            val stop = if (pkg == com.lumera.app.os.RetroLibrary.DOLPHIN) com.lumera.app.os.DolphinPads.quitScript(pkg)
                else "am force-stop ${com.lumera.app.os.RootShell.quote(pkg)} && echo stopped"
            // (and never while it is in front again: the script itself looks first)
            // (an if, never an exit: root's shell is kept open for the next script)
            // ("ResumedActivity" as Android 14 says it too: "mResumedActivity" before, "ResumedActivity:"
            // and "topResumedActivity=" since 12; function critic 8)
            val front = "if dumpsys activity activities | grep -q \"ResumedActivity.*${pkg.replace(".", "\\.")}/\"; then echo 'in front'; else $stop; fi"
            val said = if (com.lumera.app.os.RootShell.possible) com.lumera.app.os.RootShell.run(front, timeoutMs = 15_000L) else null
            quitting.remove(pkg, token)
            if (said?.contains("in front") == true) { android.util.Log.i("GameBar", "quit app $pkg: in front again, kept"); return@execute }
            if (said != null) android.util.Log.i("GameBar", "quit app $pkg: ${said.lines().joinToString(", ")}")
            val byRoot = said?.contains("stopped") == true
            if (!byRoot) runCatching {
                (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).killBackgroundProcesses(pkg)
            }
        }
    }

    private fun shot() {
        val game = shown.value?.name ?: "Screen"
        // (the picture is taken as the menu has gone; no pause sent after it: RetroArch carries on
        // by itself as it gets the focus back, and a toggle then froze the game with no menu,
        // function critic 5)
        // (a classic game: the menu gone at once and RetroArch held still the moment it plays
        // again, so the picture is of the moment the menu opened, not of play after it; let go
        // once the picture is taken; function critic 7)
        if (retro.value != null && !OsGames.demo) {
            close(fast = true) {
                val held = catchPlaying()
                // (let go the moment the picture is taken, not after a fixed wait; function critic 8)
                val taken = java.util.concurrent.CountDownLatch(1)
                main.post { actions.capture(game) { taken.countDown() } }
                taken.await(CAPTURE_HOLD_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (held) com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE")
            }
            return
        }
        // (Dolphin held still under the menu: still held as the picture is taken, so it is of the
        // moment the menu opened, then let go; function critic 8 found it let go first)
        val still = frozen
        if (still != null) {
            close(fast = true, letGo = false)
            actions.capture(game) { if (frozen == still && !isOpen) freeze(still, false) }
            main.postDelayed({ if (frozen == still && !isOpen) freeze(still, false) }, CAPTURE_HOLD_MS)
            return
        }
        close()
        actions.capture(game)
    }

    /**
     * Leaving the game for Home or the app switcher ([go]). A classic game is first kept where it
     * is, in RetroArch's own "where you left it" (slot -1, the one it loads as the game starts),
     * with its battery save written: should Android end RetroArch behind (memory, a power cut),
     * the game still picks up here, not at the last time it was quit (function critic 8). The
     * game stays paused until it is back in front.
     */
    /** Over a classic game RetroArch answers for (its save and load cards shown). */
    val overClassic: Boolean get() = isOpen && retro.value != null

    /** The remote's Home with the menu up over a classic game: kept where it is, then Home, as the menu's Home. */
    fun homeAsked() = leave { actions.home() }

    private fun leave(go: () -> Unit) {
        holdPaused()
        if (retro.value == null || OsGames.demo) {
            close()
            go()
            return
        }
        close(fast = true) {
            val held = catchPlaying()
            if (held) Thread.sleep(SLOT_STEP_MS)
            keepWhereItIs()
            android.util.Log.i("GameBar", "classic: kept where it is, then left")
            main.post { go() }
        }
    }

    /**
     * Waits (on RetroArch's lane) for RetroArch to play again as it gets the focus back and pauses
     * it that moment, asked every few ms (it answers on the box in about 1 ms): the game moves a
     * frame or two, never the half second [playing]'s 250 ms steps let it run; whether it played.
     */
    private fun catchPlaying(): Boolean {
        val until = SystemClock.uptimeMillis() + 1_500L
        while (SystemClock.uptimeMillis() < until) {
            val now = com.lumera.app.os.RetroCommand.status(timeoutMs = 40)
            if (now != null && !now.paused) { com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE"); return true }
            Thread.sleep(4L)
        }
        return false
    }

    /** Waits (on RetroArch's lane) until RetroArch says it plays again, 1.5 s at most; whether it does. */
    private fun playing(): Boolean {
        var waits = 0
        while (com.lumera.app.os.RetroCommand.status()?.paused != false) {
            if (waits++ >= 6) return false
            Thread.sleep(250L)
        }
        return true
    }

    /** Leaving the game for Home or the app switcher: the game the menu paused waits there, paused, until it is back in front. */
    private fun holdPaused() {
        if (!pausedByBar) return
        pausedByBar = false
        heldIn = shown.value?.pkg
        heldAway = false
        heldAt = SystemClock.uptimeMillis()
    }

    private fun toggleMode() {
        // For this game: kept as its own choice, the box's stays as it was
        val pkg = shown.value?.pkg
        val next = if (OsGames.modeFor(context, pkg) == OsGames.Mode.Auto) OsGames.Mode.Off else OsGames.Mode.Auto
        if (pkg != null) OsGames.setModeFor(context, pkg, next) else OsGames.setMode(context, next)
        mode.value = next
        actions.modeChanged()
    }

    /** The slots over the cards, read behind (each one's picture), the focus up in them. */
    /**
     * L2: the quick save's load, asked first: the first press opens the saves on the quick save,
     * a second L2 (or OK) loads it (function critic 11: a DualSense's L2, brushed while reaching
     * for R1's volume, replaced the game with its last save at once).
     */
    private fun quickLoadAsked() {
        val list = menuSlots()
        val on = list.getOrNull(focus.value.index)?.slot
        // (the second press counted even before the slots' pictures are read: the focus is on the
        // quick save from the first; function critic 12 found a quick second L2 opening them again)
        // (a second L2 only, even with the Load slots already open on the quick save: function critic 13)
            if (slotsFor.value == SlotsFor.Load && focus.value.slots && quickAsked && (on == 0 || on == null)) {
            quickAsked = false
            loadFrom(0)
            return
        }
        slotsFor.value = SlotsFor.Load
        asked.value = null
        quickAsked = true
        focus.value = Focus(true, list.indexOfFirst { it.slot == 0 }.coerceAtLeast(0))
        readSlots {
            val q = menuSlots().indexOfFirst { it.slot == 0 }
            focus.value = Focus(true, if (q >= 0) q else slotStart())
        }
        android.util.Log.i("GameBar", "slots: load, on the quick save (L2 again loads it)")
    }

    /** L2 has opened the saves on the quick save: a second L2 loads it. */
    private var quickAsked = false

    private fun openSlots(kind: SlotsFor) {
        slotsFor.value = kind
        quickAsked = false
        asked.value = null
        readSlots { focus.value = Focus(true, slotStart()) }
        android.util.Log.i("GameBar", "slots: ${kind.name.lowercase()}")
    }

    private fun readSlots(then: () -> Unit = {}) {
        val game = classic.value
        if (game == null) {
            // (a game the menu doesn't know by its file: the four slots, what they hold not known)
            slots.value = RetroSaves.unknown()
            then()
            return
        }
        kotlin.concurrent.thread(name = "retro-saves") {
            // (what each slot holds and since when first, in one light look; the pictures, some
            // megabytes through root, come into them a moment later)
            val quick = runCatching { RetroSaves.stamps(context, game) }.getOrNull()
            if (quick != null) main.post {
                if (!isOpen || classic.value != game) return@post
                // (put away again meanwhile, by B: the focus stays on the cards)
                slots.value = quick.map { q -> slots.value.firstOrNull { it.slot == q.slot && it.at == q.at }?.takeIf { it.picture != null } ?: q }
                if (slotsFor.value != null) then()
            }
            val read = runCatching { RetroSaves.read(context, game) }.getOrNull()
            main.post {
                if (!isOpen || classic.value != game) return@post
                slots.value = read ?: quick ?: RetroSaves.unknown()
                // (the focus set once, with the first look: never moved under the player's thumb)
                if (quick == null && slotsFor.value != null) then()
                android.util.Log.i("GameBar", "slots shown: " + if (read == null && quick == null) "not known" else "${menuSlots().count { !it.empty }} saved")
            }
        }
    }

    /** Saves the game into [slot] where it is: its picture flashes and comes back new, "Saved" under it. */
    private fun saveInto(slot: Int) {
        asked.value = null
        val before = slots.value.firstOrNull { it.slot == slot }?.at ?: 0L
        android.util.Log.i("GameBar", "classic: SAVE_STATE into slot $slot")
        if (!OsGames.demo) {
            // (RetroArch 1.22, the one in the stores, has no command that saves into a slot by
            // its number, function critic 5: back in the game, the slot in use stepped to that one,
            // then its save key, a few frames apart, and a word over the game)
            val game = shown.value?.name ?: "Game"
            val kept = classic.value
            // (said at once: the game stands still a second as the slot is found, and with no
            // word it looked frozen; a banner takes no focus, so RetroArch still takes the keys;
            // function critic 8)
            main.post { actions.note(game, "Saving…") }
            close(fast = true) {
                // (paused again at once, the moment kept as near the one chosen as RetroArch
                // allows: a paused RetroArch still takes its slot and save keys, an unfocused one
                // doesn't; and the game stands still while the slot is found; function critic 6)
                val held = catchPlaying()
                if (held) Thread.sleep(SLOT_STEP_MS)
                // (the slot in use found again each time, never kept in memory: down to RetroArch's
                // floor, -1, where it stops, then up to [slot]; a slot changed in RetroArch's own
                // menu or a game it loaded itself never sends the save elsewhere; function critic 6)
                for (key in com.lumera.app.os.RetroCommand.slotKeys(slot, SLOT_FLOOR)) {
                    com.lumera.app.os.RetroCommand.send(key)
                    Thread.sleep(SLOT_STEP_MS)
                }
                val since = System.currentTimeMillis()
                com.lumera.app.os.RetroCommand.send("SAVE_STATE")
                if (held) { Thread.sleep(SLOT_STEP_MS * 3); com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE") }
                // (where the box can read the saves: "Saved" only once the slot's file is new,
                // function critic 1; asked every 300 ms for up to 5 s, as RetroArch writes a big
                // state (N64, PlayStation) on a thread of its own: a fixed 1.2 s said "Couldn't
                // save" of a save still being written; function critic 8)
                // (watched on a lane of its own: RetroArch's stays free for what comes next, the
                // remote's Home keeping the game; function critic 11 found Home queued behind
                // this wait and its own fallback beating the keep)
                checkLane.execute {
                    var saved = false
                    var known = false
                    if (kept != null) {
                        val until = SystemClock.uptimeMillis() + 5_000L
                        while (!saved && SystemClock.uptimeMillis() < until) {
                            Thread.sleep(300L)
                            val at = runCatching { RetroSaves.savedAt(context, kept, slot) }.getOrNull()
                            if (at != null) known = true
                            saved = at != null && com.lumera.app.os.RetroSaveFiles.madeSince(at, since) && at >= before
                        }
                    }
                    if (!saved) android.util.Log.w("GameBar", if (known) "slot $slot: no new save" else "slot $slot: can't be looked at")
                    // (a box that can't read RetroArch's folder can't tell, and says so; function critic 14)
                    main.post { actions.note(game, if (!known) "Save sent \u00B7 the box can't check it" else if (!saved) "Couldn't save" else if (slot == 0) "Saved" else "Saved in slot $slot") }
                }
            }
            return
        }
        // (the CI's stand-in, with no RetroArch: the slot holds a save from now, with the game's picture)
        savedSlot.value = slot
        retro.value = retro.value?.copy(said = "Saved")
        val picture = slots.value.firstOrNull { it.picture != null }?.picture
        slots.value = slots.value.map { if (it.slot == slot) RetroSaves.Slot(slot, System.currentTimeMillis(), picture) else it }
    }

    /** Goes back to [slot]'s save and back into the game. */
    private fun loadFrom(slot: Int) {
        val game = classic.value
        val name = shown.value?.name ?: "Game"
        // (L2 with no quick save, or a slot not known to hold one: asked of the box first, as
        // RetroArch's own "no save" word is hidden with its widgets, and the menu just went;
        // function critic 8)
        if (game != null && !OsGames.demo && slots.value.none { it.slot == slot && it.known && !it.empty }) {
            close()
            retroLane.execute {
                val at = runCatching { RetroSaves.savedAt(context, game, slot) }.getOrNull()
                if (at == 0L) {
                    android.util.Log.i("GameBar", "classic: no save in slot $slot")
                    main.post { actions.note(name, if (slot == 0) "No quick save yet · R2 saves one" else "Nothing saved in slot $slot") }
                    return@execute
                }
                goBack(game, slot)
            }
            return
        }
        android.util.Log.i("GameBar", "classic: LOAD_STATE_SLOT $slot")
        if (!OsGames.demo) retroLane.execute { goBack(game, slot) }
        close()
    }

    /**
     * On RetroArch's lane: to [slot]'s save, with nothing lost by it, as from the game's channel: where the game
     * stands is kept first, and stands among the places before from then on, with the game's own save as it was
     * (function critic 19: the older memory in the save went over a newer one).
     */
    private fun goBack(game: RetroLibrary.Game?, slot: Int) {
        val keeps = game != null && slot != com.lumera.app.os.RetroSaveFiles.AUTO && com.lumera.app.os.RootShell.possible && com.lumera.app.os.RetroPeople.mine(context, game)
        if (keeps) keepWhereItIs()
        com.lumera.app.os.RetroCommand.send("LOAD_STATE_SLOT $slot")
        if (keeps) checkLane.execute {
            Thread.sleep(200L)
            RetroSaves.startAt(context, game!!, slot, stop = false)
        }
    }

    /**
     * Whether the game in front is a classic game RetroArch will take the menu's commands for:
     * asked behind (RetroArch answers on the box itself in a few ms); paused under the menu if it plays.
     */
    private fun askRetro(pkg: String) {
        if (OsGames.serviceOf(pkg)?.name != "RetroArch") return
        if (OsGames.demo) {
            // (the CI has no RetroArch: the cards as a paused game would show them)
            retro.value = RetroRow(paused = true)
            return
        }
        kotlin.concurrent.thread(name = "retro-status") {
            // (a RetroArch just opened or busy writing can take longer than the first ask: once
            // more, longer, before the menu goes on without its save cards; function critic 4)
            val status = com.lumera.app.os.RetroCommand.status() ?: com.lumera.app.os.RetroCommand.status(1_000) ?: return@thread
            android.util.Log.i("GameBar", "classic game answers: ${status.game ?: "?"}")
            main.post {
                // (only while this menu is still up over that game: a menu closed meanwhile never
                // leaves the game paused with nothing over it; function critic 2)
                if (!isOpen || shown.value?.pkg != pkg) return@post
                if (!status.paused) {
                    pausedByBar = true
                    retroLane.execute { com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE") }
                }
                // (RetroArch plays another game than the one started last from Home: the menu turns
                // to that one, its name, its saves and its play time; one the library doesn't
                // have leaves the slots unknown)
                val said = status.game
                if (said != null) {
                    val turned = RetroLibrary.heard(context, pkg, said, status.system) { GameMode.banker?.invoke() }
                    val real = RetroLibrary.playing(context, pkg)
                    if (turned || (real == null && shown.value?.name != said)) {
                        classic.value = real
                        shown.value?.let { s ->
                            shown.value = Shown(s.pkg, real?.name ?: said, real?.let { RetroLibrary.cachedArt(it) }, s.playstation, if (turned) OsGames.since else s.since, real?.console?.color?.toArgb() ?: s.colour, s.nintendo)
                        }
                    }
                }
                retro.value = RetroRow(paused = true)
            }
        }
    }

    private fun retroDo(command: String) {
        android.util.Log.i("GameBar", "classic: $command")
        if (!OsGames.demo) retroLane.execute { com.lumera.app.os.RetroCommand.send(command) }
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
        // The level goes again 3 s after the last step, so the header is the game's again (games
        // critic 4: it stayed through every card after; the CI's stand-in keeps it to be shot)
        main.removeCallbacks(volumeGone)
        if (!OsGames.demo) main.postDelayed(volumeGone, VOLUME_HOLD_MS)
    }

    private val volumeGone = Runnable { volume.value = null }

    companion object {
        private const val VOLUME_HOLD_MS = 3_000L
        /** RetroArch's commands one after another on one thread, in the order they were asked (pause, then save, never the other way round). */
        private val retroLane = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "retro-lane").apply { isDaemon = true } }
        /** Quitting an app game, on a lane of its own (never ahead of RetroArch's commands). */
        private val quitLane = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "quit-lane").apply { isDaemon = true } }
        /** Whether a game menu is open now (its window up). */
        @Volatile var anyOpen = false
            private set
        /** What brought the menu down when the player didn't ([open]'s why), or null. */
        var reason by androidx.compose.runtime.mutableStateOf<String?>(null)
            private set
        /** Holding Dolphin still under the menu and letting it go, one after the other. */
        private val freezeLane = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "freeze-lane").apply { isDaemon = true } }
        /** Where a save is watched for (its file new), off RetroArch's own lane. */
        private val checkLane = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "save-check").apply { isDaemon = true } }
        /** The app games being quit, by package, to the quit's token; a start of the same app calls its quit off ([calledOff]). */
        private val quitting = java.util.concurrent.ConcurrentHashMap<String, Long>()
        /** [pkg] came to the front again: its quit, if one waits, is called off. */
        fun calledOff(pkg: String) {
            // (not the app's own last word as Home comes in front of it, only a start a while after)
            val at = quitting[pkg] ?: return
            if (SystemClock.uptimeMillis() - at > 1_500L) quitting.remove(pkg, at)
        }

        /**
         * On RetroArch's lane, with RetroArch in front: the game kept where it is in its auto slot
         * (the one RetroArch picks up at the next start), the slot in use back to the quick save,
         * and the game's own battery save written, before the box may stop RetroArch.
         */
        private fun keepWhereItIs() {
            for (key in com.lumera.app.os.RetroCommand.slotKeys(com.lumera.app.os.RetroSaveFiles.AUTO, SLOT_FLOOR)) {
                com.lumera.app.os.RetroCommand.send(key)
                Thread.sleep(SLOT_STEP_MS)
            }
            com.lumera.app.os.RetroCommand.send("SAVE_STATE")
            Thread.sleep(SLOT_STEP_MS * 3)
            // (the slot in use back to the quick save, as RetroArch starts with)
            com.lumera.app.os.RetroCommand.send("STATE_SLOT_PLUS")
            Thread.sleep(SLOT_STEP_MS)
            com.lumera.app.os.RetroCommand.send("SAVE_FILES")
        }

        /**
         * Leaving a classic game with no menu over it (the Guide button held, the remote's Home):
         * where it is kept first, as the menu's Home does, then [then] on the main thread; at once
         * for any other app, or a RetroArch with no game (function critic 9: only the menu's own
         * ways out kept the game where it was).
         */
        fun keepThen(pkg: String?, then: () -> Unit) {
            if (pkg == null || OsGames.serviceOf(pkg)?.name != "RetroArch" || OsGames.demo) { then(); return }
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            // (then once, whichever comes first: the keep done, or [KEEP_LONGEST_MS] gone with
            // RetroArch busy or silent; function critic 11 found a held Guide doing nothing then)
            val once = java.util.concurrent.atomic.AtomicBoolean(false)
            val go = Runnable { if (once.compareAndSet(false, true)) then() }
            main.postDelayed(go, KEEP_LONGEST_MS)
            retroLane.execute {
                val status = com.lumera.app.os.RetroCommand.status()
                if (status?.game != null && !once.get()) {
                    // (silent from the press: it played on under the night for as long as its keep took, 4 s at
                    // most; speed critic, round 32. It waits paused, as one left from the menu, until it is back)
                    if (!status.paused) {
                        com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE")
                        heldIn = pkg
                        heldAway = false
                        val mine = SystemClock.uptimeMillis()
                        heldAt = mine
                        // (Home never came: it goes on by itself)
                        main.postDelayed({
                            if (heldIn == pkg && heldAt == mine && !heldAway && OsGames.inFront == pkg && !anyOpen) {
                                heldIn = null
                                android.util.Log.w("GameBar", "Home never came: the game goes on")
                                retroLane.execute { if (com.lumera.app.os.RetroCommand.status()?.paused == true) com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE") }
                            }
                        }, KEEP_LONGEST_MS + 2_500L)
                        Thread.sleep(SLOT_STEP_MS)
                    }
                    keepWhereItIs()
                    android.util.Log.i("GameBar", "classic: kept where it is, then left (no menu)")
                }
                main.post(go)
            }
        }

        /**
         * The classic game that plays kept where it is while it goes on ([GameMode] asks, at a quiet
         * moment): a power cut then costs minutes, not the evening. Best while it stands still under the menu;
         * in play only where it has waited long ([playing]), and never with a button down ([quiet]).
         * [then], off the main thread: whether it was kept.
         */
        fun keepOn(playing: Boolean, quiet: () -> Boolean, then: (Boolean) -> Unit) {
            retroLane.execute {
                val status = com.lumera.app.os.RetroCommand.status()
                val may = status?.game != null && quiet() && (if (anyOpen) status.paused else playing && !status.paused)
                if (may) {
                    keepWhereItIs()
                    android.util.Log.i("GameBar", "classic: kept where it is, while it plays")
                }
                then(may)
            }
        }

        /** The longest a keep before leaving may take before the leaving goes on without it. */
        private const val KEEP_LONGEST_MS = 4_000L

        /** How long the menu stays untouched over a game that goes on under it. */
        const val IDLE_MS = 12_000L
        /** After the menu's window has the focus, for Dolphin to be done with what it was still given. */
        private const val HOLD_AFTER_MS = 300L
        /** The longest the menu holds Dolphin still untouched before it lets it go (and goes). */
        const val HELD_MAX_MS = 10 * 60_000L
        /** How long Create is held for a clip rather than a screenshot. */
        const val CREATE_HOLD_MS = 600L
        /** After the menu's window has gone, for RetroArch to have the focus again. */
        private const val AFTER_GONE_MS = 150L
        /** Between two steps of RetroArch's slot in use (it takes each on a frame of its own). */
        private const val SLOT_STEP_MS = 50L
        /** Steps down that reach RetroArch's floor (-1) from any slot the OS uses (0 to 3), with one to spare. */
        private const val SLOT_FLOOR = 5
        /** How long Rewind holds RetroArch's rewind: 5 s back at every second frame kept. */
        private const val REWIND_HOLD_MS = 2_500L
        /** The longest a game is held still for its screenshot (let go as the picture is taken, about 0.5 s in). */
        private const val CAPTURE_HOLD_MS = 3_000L
        /** How long a game app has, once Home is in front, to write what it keeps before it is ended. */
        private const val QUIT_APP_WAIT_MS = 5_000L
        /** Between the lid opening, the disc changing and the lid shutting (RetroArch takes each on its next frame). */
        private const val DISC_STEP_MS = 400L

        /**
         * The RetroArch whose game the menu left paused as it went to Home or the app switcher
         * (a console's game waits where it was, silent), and whether something else has been in
         * front since: it carries on as that RetroArch comes back to the front.
         */
        @Volatile private var heldIn: String? = null
        @Volatile private var heldAway = false
        @Volatile private var heldAt = 0L

        /** Something other than the held game came to the front (Home, the switcher, another app). */
        fun wentAway(pkg: String? = null) {
            if (heldIn != null && pkg != heldIn) heldAway = true
        }

        /** What is in front changed ([GameMode.front]): RetroArch back in front carries on with the game the menu left paused. */
        fun cameBack(pkg: String) {
            val held = heldIn ?: return
            if (pkg != held) { heldAway = true; return }
            // (not the echo of the menu's own window going, a moment after it was left)
            if (!heldAway || SystemClock.uptimeMillis() - heldAt < 1_200L) return
            heldIn = null
            heldAway = false
            android.util.Log.i("GameBar", "back in $pkg: the game carries on")
            if (!OsGames.demo) retroLane.execute {
                if (com.lumera.app.os.RetroCommand.status()?.paused == true) com.lumera.app.os.RetroCommand.send("PAUSE_TOGGLE")
            }
        }
    }
}

/** A classic game under the menu: paused there, and what the last command did ("Saved"). */
internal data class RetroRow(val paused: Boolean, val said: String? = null)

/** Everything the menu draws, at one moment. */
internal class MenuState(
    val shown: GameBar.Shown,
    val pads: List<OsGames.Pad>,
    val mode: OsGames.Mode,
    val volume: String?,
    val retro: RetroRow?,
    val classic: RetroLibrary.Game?,
    val acts: List<GameBar.Act>,
    val focus: GameBar.Focus,
    val slotsFor: GameBar.SlotsFor?,
    val slots: List<RetroSaves.Slot>,
    val savedSlot: Int?,
    val asked: String?,
    /** The classic game goes at fast forward. */
    val fast: Boolean = false,
    /** The app game under it is held still (Dolphin): it waits for the player, as a paused classic game does. */
    val held: Boolean = false
)

private val Night = Color(0xFF050A1A)
private val Ink = Color(0xFF0A1222)
// (the OS's one done colour, cyan; games critic 4)
private val Good = com.lumera.app.launcher.OsChosen
private val Warm = Color(0xFFFFB86B)

private fun style(size: Float, alpha: Float, bold: Boolean = false, colour: Color = Color.White) =
    TextStyle(fontFamily = OutfitFamily, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium, fontSize = size.sp, color = colour.copy(alpha = colour.alpha * alpha))

/**
 * The menu: the game behind it dimmed at the top for the words and at the foot for the cards, its
 * middle left clear so the paused moment still shows; the game's name and the controllers at the
 * top, the save slots (when asked for) and the cards along the foot, the keys' hints under them.
 */
@Composable
private fun GameMenuUi(m: MenuState, on: Boolean, touched: Long, idleMs: Long, idle: () -> Unit) {
    val still = com.lumera.app.os.OsAccess.still
    val enter by animateFloatAsState(
        if (on) 1f else 0f,
        if (on) spring(dampingRatio = 0.86f, stiffness = 300f) else tween(220, easing = FastOutSlowInEasing),
        label = "gameMenu"
    )
    LaunchedEffect(touched, idleMs, m.retro != null, m.held) {
        // (a classic game paused under the menu waits for the player: the menu stays; so does
        // one over Dolphin held still, which the menu going by itself let play on with nobody at
        // the pad; function critic 8)
        if (m.retro != null) return@LaunchedEffect
        // (Dolphin held still at most ten minutes untouched: a process stopped that long can miss
        // what Android asks of it and be ended, the game lost with it; let go with the menu then,
        // as a console left paused for ages would carry on; function critic 8)
        delay(if (m.held) GameBar.HELD_MAX_MS else idleMs)
        idle()
    }
    // The clock, on the minute itself, as Home's clock turns
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_050L - System.currentTimeMillis() % 60_000L); now = System.currentTimeMillis() } }
    val glow = Color(m.shown.colour)
    // (said once per opening when the menu has really been drawn all the way in: the CI waits for it)
    val told = remember(on) { booleanArrayOf(false) }
    val contrast = com.lumera.app.os.OsAccess.contrast
    val slotsShown by animateFloatAsState(if (m.slotsFor != null) 1f else 0f, tween(if (m.slotsFor != null) 260 else 160, easing = FastOutSlowInEasing), label = "slots")
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                if (on && !told[0] && enter > 0.98f) {
                    told[0] = true
                    android.util.Log.i("GameBar", "drawn")
                }
                val a = enter.coerceIn(0f, 1f) * (if (contrast) 1.15f else 1f)
                // (round 53's shots: what was behind read through the name and the cards, the
                // screen's own words colliding with the menu's; night down to the name's foot,
                // the middle still clear for the paused moment, the cards on a deep foot)
                // (games critic round 2: the screen's own words still read under the name and
                // through the cards: night all but whole there, the middle at under half)
                // (games critic round 3: Home's own tiles and words still read through the cards
                // and the hints: night whole from the cards' head down, and under the name)
                drawRect(
                    Brush.verticalGradient(
                        // (games critic 4: Home's clock still read under the name at .97/.93)
                        0f to Night.copy(alpha = (0.99f * a).coerceAtMost(1f)),
                        // (and let go of over a longer way, in steps that ease: from .97 to .5 in
                        // 8 % of the height it read as a hard edge over a bright picture; visual critic 10)
                        0.19f to Night.copy(alpha = (0.96f * a).coerceAtMost(1f)),
                        0.24f to Night.copy(alpha = 0.88f * a),
                        0.3f to Night.copy(alpha = 0.72f * a),
                        0.36f to Night.copy(alpha = 0.56f * a),
                        0.42f to Night.copy(alpha = 0.46f * a),
                        0.5f to Night.copy(alpha = 0.43f * a),
                        0.62f to Night.copy(alpha = (0.9f * a).coerceAtMost(1f)),
                        0.68f to Night.copy(alpha = (0.97f * a).coerceAtMost(1f)),
                        1f to Night.copy(alpha = (0.98f * a).coerceAtMost(1f))
                    )
                )
                // (the save slots open over the middle: it goes deeper with them, so their
                // pictures stand on night and never on the game's own picture)
                // (from the very top: begun at the header's foot it left a band at y 155-222
                // where the header's night had thinned and the slots' had not yet come, read as a
                // seam; games visual critic 5)
                if (slotsShown > 0.01f) drawRect(
                    Brush.verticalGradient(
                        // (about .96 with the night under it: games critic 4 still read Home's
                        // tiles through the slots at .84)
                        0f to Night.copy(alpha = 0.93f * slotsShown * a),
                        0.62f to Night.copy(alpha = 0.93f * slotsShown * a),
                        0.68f to Color.Transparent,
                        startY = 0f, endY = size.height
                    )
                )
                // (the game's own colour, faint, rising from the foot behind the cards)
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = 0.16f * a), Color.Transparent),
                        center = Offset(size.width * 0.3f, size.height * 1.05f),
                        radius = size.width * 0.6f
                    )
                )
            }
    ) {
        // The game, how long it has been played, the controllers, the time
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = com.lumera.app.launcher.Side, end = com.lumera.app.launcher.Side, top = 34.dp)
                .graphicsLayer {
                    alpha = enter.coerceIn(0f, 1f)
                    if (!still) translationY = (1f - enter) * -14.dp.toPx()
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            GameMark(m)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.widthIn(max = 440.dp)) {
                BasicText(
                    // (and why, when it came down by itself: "CONTROLLER DISCONNECTED · PAUSED")
                    (GameBar.reason?.let { "${it.uppercase()} · " } ?: "") + if (m.retro?.paused == true || m.held) "PAUSED" else "IN GAME",
                    style = style(11f, 1f, true, lerp(glow, Color.White, 0.45f)).copy(letterSpacing = 1.8.sp)
                )
                Spacer(Modifier.height(2.dp))
                BasicText(m.shown.name, style = style(27f, 1f, true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                BasicText(facts(m), style = style(13f, 0.66f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // (the pads take what the name and the clock leave: the clock is measured first and
            // never cut, games critic round 3 read "18:5"; the volume stands at the foot by its own
            // keys now, so nothing up here moves or is cut as it turns: whole-OS round 60)
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                // (three pads leave no room for "charging" in words: the green cell says it there)
                m.pads.take(3).forEach { pad -> PadChip(pad, ::textOf, words = m.pads.size < 3); Spacer(Modifier.width(16.dp)) }
            }
            Spacer(Modifier.width(6.dp))
            // (figures of one width: the pads beside it moved as the minute turned; games visual critic 7)
            Box(Modifier.widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) {
                BasicText(java.text.SimpleDateFormat("HH:mm", java.util.Locale.ENGLISH).format(java.util.Date(now)), style = style(26f, 0.95f, true).copy(fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false)
            }
        }

        // The save slots (asked for), the cards, the keys
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = com.lumera.app.launcher.Side, end = com.lumera.app.launcher.Side, bottom = 26.dp)
        ) {
            if (slotsShown > 0.01f) {
                Column(Modifier.graphicsLayer {
                    alpha = slotsShown * enter.coerceIn(0f, 1f)
                    if (!still) translationY = (1f - slotsShown) * 18.dp.toPx()
                }) {
                    BasicText(
                        if (m.slotsFor == GameBar.SlotsFor.Load) "LOAD A SAVE" else "SAVE INTO A SLOT",
                        style = style(11f, 0.62f, true).copy(letterSpacing = 1.6.sp)
                    )
                    Spacer(Modifier.height(10.dp))
                    // (the slots span the cards' row under them, end to end: visual critic 6 found
                    // four of 176 dp stopping well short of the cards' right edge)
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val n = m.acts.size.coerceAtLeast(1)
                        val cardsRow = minOf(maxWidth, 100.dp * n + 10.dp * (n - 1))
                        val k = m.slots.size.coerceAtLeast(1)
                        val slotWidth = ((cardsRow - 14.dp * (k - 1)) / k).coerceIn(176.dp, 240.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            m.slots.forEachIndexed { i, slot ->
                                SlotCard(slot, m.slotsFor, focused = m.focus.slots && m.focus.index == i, saved = m.savedSlot == slot.slot, asked = m.asked == "slot:${slot.slot}", glow = glow, still = still, width = slotWidth)
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
            // (round 53: eight cards of 100 dp ran 20 dp past the keylines and the last, squeezed,
            // cut "Quit game" short: each as wide as the row allows, at most 100)
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val n = m.acts.size.coerceAtLeast(1)
                val cardWidth = ((maxWidth - 10.dp * (n - 1)) / n).coerceAtMost(100.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    m.acts.forEachIndexed { i, act ->
                        // (the cards rise in one after another as the menu opens)
                        val rise = if (still) 1f else ((enter - i * 0.045f) / (1f - i * 0.045f)).coerceIn(0f, 1f)
                        ActCard(act, m, focused = !m.focus.slots && m.focus.index == i, open = (act == GameBar.Act.Save && m.slotsFor == GameBar.SlotsFor.Save) || (act == GameBar.Act.Load && m.slotsFor == GameBar.SlotsFor.Load), glow = glow, rise = rise, still = still, width = cardWidth)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Hints(m)
        }
    }
}

private fun textOf(size: Float, alpha: Float, bold: Boolean): TextStyle = style(size, alpha, bold)

/** The facts line under the name: the console and what plays it, how long this time, the last save. */
private fun facts(m: MenuState): String {
    val minutes = if (m.shown.since <= 0L) -1L else ((SystemClock.elapsedRealtime() - m.shown.since) / 60_000L).coerceAtLeast(0L)
    val length = when {
        minutes < 0L -> null
        minutes < 1L -> "Just started"
        minutes < 60L -> "$minutes min this time"
        else -> "${minutes / 60} h ${minutes % 60} min this time"
    }
    val where = m.classic?.let { listOf(it.console.name, RetroLibrary.engineName(it).removePrefix("RetroArch · ")) }.orEmpty()
    val saved = when {
        m.retro?.said == "Saved" -> "Saved just now"
        // (RetroArch saves as a game is left; another emulator under the menu may not)
        m.classic != null && m.retro != null -> "Saved as you leave"
        else -> null
    }
    return (where + listOfNotNull(length, saved)).joinToString(" · ")
}

/** The game's own picture: a classic game's box, else its app's icon, else its service's mark, on its colour. */
@Composable
private fun GameMark(m: MenuState) {
    val glow = Color(m.shown.colour)
    val box = m.classic != null && m.shown.icon != null
    Box(
        Modifier
            .size(if (box) 52.dp else 60.dp, if (box) 70.dp else 60.dp)
            .shadow(14.dp, RoundedCornerShape(12.dp), ambientColor = glow, spotColor = glow)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(lerp(glow, Night, 0.55f), lerp(glow, Night, 0.82f))))
            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        val icon = m.shown.icon
        // (a wide box, Super Nintendo's, whole on a soft field of itself, never cut; games critic 4)
        val wide = box && icon != null && icon.width > icon.height * 1.1f
        if (wide && icon != null) {
            val field = com.lumera.app.launcher.rememberColoursOf(icon)
            if (field != null) Image(field, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else if (icon != null) Image(icon, null, Modifier.fillMaxSize(), contentScale = if (box) ContentScale.Crop else ContentScale.Fit)
        else NeonGlyph(m.classic?.let { Glyph.Arcade } ?: OsGames.serviceOf(m.shown.pkg)?.glyph ?: Glyph.Gamepad, Color.White.copy(alpha = 0.92f), Modifier.size(30.dp), plain = true)
    }
}

/** One card along the foot: its mark at the top, its word at the foot, what it says now under it. */
@Composable
private fun ActCard(act: GameBar.Act, m: MenuState, focused: Boolean, open: Boolean, glow: Color, rise: Float, still: Boolean, width: androidx.compose.ui.unit.Dp = 100.dp) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 160 else 110, easing = FastOutSlowInEasing), label = "actLit")
    val scale by animateFloatAsState(if (focused && !still) 1.07f else 1f, spring(dampingRatio = 0.72f, stiffness = 520f), label = "actScale")
    val shape = RoundedCornerShape(20.dp)
    val asking = (act == GameBar.Act.Restart && m.asked == "restart") || (act == GameBar.Act.Quit && m.asked == "quit")
    val (word, under) = when (act) {
        GameBar.Act.Mode -> act.words to if (m.mode == OsGames.Mode.Auto) "On" else "Off"
        // (games critic round 2: the buttons were said three times, on the cards, in the hints
        // and on the pad; each card's second line now says what it does or how it stands, the
        // buttons are the hints' own)
        // (what it does while its slots are open, "Saved" only once the menu is back on the cards:
        // games visual critic 7 read "Saved" under SAVE INTO A SLOT)
        GameBar.Act.Save -> act.words to (if (m.slotsFor == GameBar.SlotsFor.Save) "Into a slot" else m.retro?.said ?: "Into a slot")
        GameBar.Act.Load -> act.words to "From a slot"
        // (short enough for ten cards in a row: "From the st…" was cut; games shots of run 487)
        GameBar.Act.Restart -> if (asking) "Restart?" to "Press again" else act.words to "Start over"
        GameBar.Act.Speed -> act.words to if (m.fast) "Fast" else "Normal"
        GameBar.Act.Rewind -> act.words to "5 s back"
        GameBar.Act.Disc -> act.words to "When it asks"
        GameBar.Act.DolphinStates -> act.words to "Dolphin\u2019s menu"
        GameBar.Act.Screenshot -> act.words to "To Captures"
        GameBar.Act.Clip -> act.words to "Last 30 s"
        GameBar.Act.Resume -> act.words to "Back to it"
        GameBar.Act.Switcher -> act.words to "Other apps"
        GameBar.Act.Quit -> if (asking) "Quit?" to "Press again" else act.words to when {
            m.retro != null || OsGames.serviceOf(m.shown.pkg)?.name == "RetroArch" -> "Saves first"
            // (Dolphin keeps the game's own saves only: what wasn't saved in the game is left)
            m.shown.pkg == com.lumera.app.os.RetroLibrary.DOLPHIN -> "Save in it first"
            else -> "Closes it"
        }
        GameBar.Act.Home -> act.words to "Game waits"
    }
    val onPlate = lit > 0.5f
    val ink = if (onPlate) Ink else Color.White
    val markColour = when {
        onPlate -> Ink
        act == GameBar.Act.Mode && m.mode == OsGames.Mode.Auto -> lerp(glow, Color.White, 0.35f)
        act == GameBar.Act.Speed && m.fast -> lerp(glow, Color.White, 0.35f)
        else -> Color.White.copy(alpha = 0.88f)
    }
    Box(
        Modifier
            .size(width, 92.dp)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 1f)
                alpha = rise
                if (!still) translationY = (1f - rise) * 26.dp.toPx()
            }
            .shadow((14f * lit).dp, shape, ambientColor = glow, spotColor = glow)
            .clip(shape)
            // (a plate of night under the glass: what lies behind never reads through a card)
            .background(Night.copy(alpha = 0.9f * (1f - lit)))
            .background(lerp(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.96f), lit))
            // (the card whose slots are open: outlined, never lit, so only one thing on the screen
            // looks pressed; visual critic 10)
            .border(if (open) 2.dp else 1.dp, Color.White.copy(alpha = if (open) 0.85f * (1f - lit) else 0.12f * (1f - lit)), shape)
            .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)
    ) {
        NeonGlyph(act.glyph, markColour, Modifier.size(24.dp).align(Alignment.TopStart), plain = true)
        if (act == GameBar.Act.Save && m.retro?.said == "Saved" && m.slotsFor != GameBar.SlotsFor.Save) {
            NeonGlyph(Glyph.Check, if (onPlate) Color(0xFF0A7FB8) else Good, Modifier.size(19.dp).align(Alignment.TopEnd), plain = true)
        }
        Column(Modifier.align(Alignment.BottomStart)) {
            // (nine cards, with a game's discs, are narrower: the words a step smaller there)
            BasicText(word, style = style(if (width < 92.dp) 12.5f else 13.5f, 1f, true, if (asking && !onPlate) Warm else ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                under,
                style = style(10.5f, if (asking) 1f else if (onPlate) 0.62f else 0.52f, false, if (asking) (if (onPlate) Color(0xFFB4461E) else Warm) else ink),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** One save slot: the picture of its moment (sharp pixels), its name and when; an empty one a dashed frame. */
@Composable
private fun SlotCard(slot: RetroSaves.Slot, kind: GameBar.SlotsFor?, focused: Boolean, saved: Boolean, asked: Boolean, glow: Color, still: Boolean, width: androidx.compose.ui.unit.Dp = 176.dp) {
    val lit by animateFloatAsState(if (focused) 1f else 0f, tween(if (focused) 160 else 110), label = "slotLit")
    val scale by animateFloatAsState(if (focused && !still) 1.05f else 1f, spring(dampingRatio = 0.75f, stiffness = 520f), label = "slotScale")
    // (a slot just saved into flashes white and settles, as a camera's does)
    val flash = remember(slot.slot) { Animatable(0f) }
    // (only a save made while the slots stand open: the Load row flashed white each time it opened,
    // over a save made long before; games visual critic 10)
    val was = remember(slot.slot) { longArrayOf(slot.at, if (saved) 1L else 0L) }
    LaunchedEffect(saved, slot.at) {
        val fresh = saved && (was[1] == 0L || was[0] != slot.at)
        was[0] = slot.at; was[1] = if (saved) 1L else 0L
        if (fresh && kind == GameBar.SlotsFor.Save && !still) { flash.snapTo(0.85f); flash.animateTo(0f, tween(520, easing = FastOutSlowInEasing)) }
    }
    val shape = RoundedCornerShape(16.dp)
    // (loading from an empty slot does nothing: it stands back)
    val dim = if (kind == GameBar.SlotsFor.Load && slot.empty) 0.62f else 1f
    Column(Modifier.width(width).graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0.5f, 1f); alpha = dim }) {
        Box(
            Modifier
                .fillMaxWidth()
                // (a picture's 16:9 at any width)
                .height(width * 9f / 16f)
                // (a shadow under the see-through empty slot showed inside it as a dark box: games
                // critic round 2; only a picture casts one)
                .shadow(if (slot.picture != null) (16f * lit).dp else 0.dp, shape, ambientColor = glow, spotColor = glow)
                .clip(shape)
                .background(Color.White.copy(alpha = 0.06f))
                .drawBehind {
                    if (slot.empty) {
                        val w = 1.5.dp.toPx()
                        drawRoundRect(
                            Color.White.copy(alpha = 0.32f + 0.4f * lit),
                            topLeft = Offset(w, w), size = Size(size.width - 2 * w, size.height - 2 * w),
                            cornerRadius = CornerRadius(15.dp.toPx()),
                            style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx())))
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val picture = slot.picture
            if (picture != null) {
                // The moment whole, in the shape its console showed it (4:3 for one on a TV, a handheld's
                // own), over its own colours: cut to the card, saves lost what tells them apart; visual critic 15
                val own = picture.width / picture.height.toFloat()
                val shown = if (own in 1.05f..1.45f && kotlin.math.abs(own - 10f / 9f) > 0.005f) 4f / 3f else own
                if (shown < 1.7f) {
                    val field = com.lumera.app.launcher.rememberColoursOf(picture, 16f / 9f)
                    if (field != null) Image(field, null, Modifier.fillMaxSize().graphicsLayer { alpha = 0.55f }, contentScale = ContentScale.FillBounds)
                }
                Image(picture, null, Modifier.aspectRatio(shown, matchHeightConstraintsFirst = shown < 16f / 9f), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None)
            }
            else if (slot.empty && kind == GameBar.SlotsFor.Save) {
                // A plus, drawn: an empty slot to save into (none in Load: nothing to go back to)
                Canvas(Modifier.size(20.dp)) {
                    val s = 2.dp.toPx(); val c = size.width / 2f
                    val ink = Color.White.copy(alpha = if (kind == GameBar.SlotsFor.Save) 0.75f else 0.4f)
                    drawLine(ink, Offset(c, 0f), Offset(c, size.height), s)
                    drawLine(ink, Offset(0f, c), Offset(size.width, c), s)
                }
            } else if (!slot.known) BasicText("?", style = style(22f, 0.5f, true))
            else if (!slot.empty) NeonGlyph(Glyph.Layers, Color.White.copy(alpha = 0.6f), Modifier.size(24.dp), plain = true)
            if (flash.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value)))
            // The ring the focus wears on a picture (its plate would hide the moment)
            if (lit > 0f) Box(Modifier.fillMaxSize().border((2.5f * lit).dp, Color.White.copy(alpha = lit), shape))
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (saved) {
                NeonGlyph(Glyph.Check, Good, Modifier.size(13.dp), plain = true)
                Spacer(Modifier.width(5.dp))
            }
            BasicText(slot.name, style = style(13f, 0.75f + 0.25f * lit, true), maxLines = 1)
        }
        BasicText(
            when {
                asked -> if (slot.known) "Save over it? Press again" else "Save here? Press again"
                saved -> "Saved just now"
                slot.empty -> if (kind == GameBar.SlotsFor.Save) "Empty · save here" else "Empty"
                // (the box couldn't look: said, never shown as empty)
                !slot.known -> "May hold a save"
                else -> com.lumera.app.os.RetroSaveFiles.whenSaid(slot.at, System.currentTimeMillis(), java.util.TimeZone.getDefault().getOffset(slot.at).toLong())
            },
            style = style(11f, if (asked || saved) 1f else 0.68f, false, if (asked) Warm else if (saved) Good else Color.White),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** The keys a player uses without looking, under the cards. */
@Composable
private fun Hints(m: MenuState) {
    val ps = m.shown.playstation
    Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
        val n = m.shown.nintendo
        Hint(if (ps) FaceMark.Circle else if (n) FaceMark.A else FaceMark.B, if (m.slotsFor != null) "Back" else "Back to the game", ::textOf)
        // (a Nintendo-style 8BitDo, Pro 2 or SN30, is printed L1/R1 and L2/R2 as a DualSense is,
        // not LB/RB and LT/RT; function critic 10)
        val numbered = ps || n
        val shoulders = if (numbered) "L1  R1" else "LB  RB"
        val volume = m.volume
        if (volume != null) VolumeLevel(shoulders, volume, ::textOf) else {
            PillHint(shoulders, "Volume", ::textOf)
            // (a card's own button without the menu, learnt where it stands: all of them at once were six
            // lines to read under nine cards; whole-OS round 67. Last, so nothing moves as it changes)
            when (if (m.focus.slots) null else m.acts.getOrNull(m.focus.index)) {
                GameBar.Act.Save -> if (m.retro != null) PillHint(if (numbered) "R2" else "RT", "Quick save, at once", ::textOf)
                GameBar.Act.Load -> if (m.retro != null) PillHint(if (numbered) "L2" else "LT", "Twice: quick load", ::textOf)
                GameBar.Act.Screenshot, GameBar.Act.Clip -> PillHint(if (ps) "Create" else "Select", if (GameClips.recording) "Screenshot · hold for a clip" else "Screenshot", ::textOf)
                else -> Unit
            }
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
                    .size(120.dp, 5.dp)
                    .clip(RoundedCornerShape(2.5.dp))
                    .background(Color.White.copy(alpha = 0.22f))
                    .drawBehind { drawRoundRect(Color.White, size = Size(size.width * pct.coerceIn(0, 100) / 100f, size.height), cornerRadius = CornerRadius(2.dp.toPx())) }
            )
            Spacer(Modifier.width(10.dp))
            // (a figure's width fixed, so 9 % and 100 % take the same room)
            BasicText("$pct%", style = text(13.5f, 1f, true).copy(fontFeatureSettings = "tnum"), maxLines = 1, modifier = Modifier.widthIn(min = 38.dp))
        } else BasicText(volume, style = text(13.5f, 1f, true), maxLines = 1)
    }
}

@Composable
private fun PadChip(pad: OsGames.Pad, text: (Float, Float, Boolean) -> TextStyle, words: Boolean = true) {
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
                    BasicText("$level%" + if (pad.charging && words) " · charging" else "", style = text(11f, 0.66f, false), maxLines = 1, softWrap = false)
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
