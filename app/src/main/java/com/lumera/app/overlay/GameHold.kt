package com.lumera.app.overlay

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.lumera.app.launcher.HomeGamesHook
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OsGames
import com.lumera.app.os.RetroCommand
import com.lumera.app.os.RetroLibrary
import kotlin.math.roundToInt

/**
 * Neon Tokyo OS: a game's picture stays on the glass until the game itself has drawn. Its channel
 * fills the TV with it at the press, but Home's window goes as soon as the emulator's comes, and
 * that one stands black for a second or two (speed critic, round 31). So the same picture, in the
 * same place, lies over everything from there: a classic game gone on with opens on the very
 * screen it was left at, which then starts to move. It takes no key and no focus. Main thread only.
 */
internal object GameHold {
    private const val TAG = "GameHold"
    private const val OUT_MS = 240
    /** However long it takes: then whatever is under it is seen. A PC's stream has its handshake to go through. */
    private const val LONGEST_MS = 6_000L
    private const val LONGEST_PC_MS = 14_000L
    /** RetroArch in front, and never a word of a game: it says something itself. */
    private const val MUTE_MS = 3_500L
    private val Night = Color(0xFF050A1A)

    /** What is held: [picture] where the channel has it ([at], in pixels of the screen), [sharp] its pixels whole, [words] over it ([late]: only once it takes its time). */
    class Look(val picture: ImageBitmap, val at: Rect, val sharp: Boolean, val late: Boolean, val words: @Composable (shown: () -> Float) -> Unit)

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var window: OverlayWindow? = null
    private var since = 0L
    private var game: RetroLibrary.Game? = null
    /** The game's own window is the one in front. */
    @Volatile private var came = false
    private var connecting = false
    private val tooLong = Runnable { lift("nothing came") }
    private val drawn = Runnable { lift("it has drawn") }

    val up: Boolean get() = window != null

    /** [look] over what opens: [of] the classic game, null a PC's. False where there is nothing to hold it with. */
    fun over(look: Look, of: RetroLibrary.Game?): Boolean {
        if (!NeonOs.active) return false
        if (window != null) return true
        val service = NeonOverlayService.current ?: return false
        val w = OverlayWindow(service, OverlayWindow.FULL, exitMs = OUT_MS + 40L, fullScreen = true, align = Alignment.TopStart) { shown -> Face(look, shown) }
        if (!w.show()) return false
        window = w
        game = of
        came = false
        connecting = false
        since = SystemClock.uptimeMillis()
        main.removeCallbacks(tooLong)
        main.removeCallbacks(drawn)
        if (OsGames.demo) main.postDelayed(drawn, (HomeGamesHook.holdFor * 1000f).toLong().coerceAtLeast(1_500L))
        else {
            main.postDelayed(tooLong, if (of == null) LONGEST_PC_MS else LONGEST_MS)
            if (of != null && RetroLibrary.ownEngine(of.console.short) == null) listen(w)
        }
        Log.i(TAG, "held: ${of?.name ?: "a PC game"}, ${look.picture.width}x${look.picture.height}")
        return true
    }

    /** RetroArch asked until it names a game: the next frames are the game's own. */
    private fun listen(mine: OverlayWindow) = kotlin.concurrent.thread(name = "game-hold") {
        var from = 0L
        while (window === mine) {
            if (came) {
                val t = SystemClock.uptimeMillis()
                if (from == 0L) from = t
                if (RetroCommand.status(150)?.game != null) { main.postDelayed({ if (window === mine) lift("the game runs") }, firstPicture(game)); return@thread }
                if (t - from > MUTE_MS) { main.post { if (window === mine) lift("it says nothing") }; return@thread }
            }
            Thread.sleep(70L)
        }
    }

    /** From RetroArch naming a game to its first picture: a player that draws by the graphics chip sets that up first, black till then. */
    private fun firstPicture(of: RetroLibrary.Game?): Long = when (of?.console?.short) {
        "N64", "PSP", "Dreamcast", "Saturn" -> 850L
        "PlayStation", "DS", "Mega-CD", "32X", "Arcade" -> 420L
        else -> 130L
    }

    /** A window came to the front ([className] null: only its app is known). */
    fun front(pkg: String, className: String?, own: String) {
        if (window == null || pkg == "com.android.systemui") return
        val cls = className.orEmpty()
        if (pkg == own) {
            // (Home's own last words as it is left, and this very window, are not Home come back)
            if (cls.endsWith("Activity") && SystemClock.uptimeMillis() - since > 900L) lift("$cls came")
            return
        }
        // Android's own word over it (a question of Magisk's, a crash) is never covered
        // (and nothing else that isn't the player: a permission asked for, a Magisk by another name)
        if (pkg !in players(game) || cls.endsWith("AlertDialog")) { lift("$pkg $cls came"); return }
        val first = !came
        came = true
        val of = game
        if (of != null) {
            // (Dolphin says nothing of itself: its window, and a moment)
            if (first && RetroLibrary.ownEngine(of.console.short) != null) main.postDelayed(drawn, 700L)
            return
        }
        // Moonlight: the stream's own window, under "Establishing connection" until the picture comes
        when {
            cls.endsWith("ProgressDialog") || cls.contains("Spinner") -> {
                // (the stream's window may say nothing as its dialog goes: then not for long)
                connecting = true; main.removeCallbacks(drawn); main.removeCallbacks(tooLong); main.postDelayed(tooLong, LONGEST_MS)
            }
            cls.endsWith(".Game") -> { main.removeCallbacks(drawn); main.postDelayed(drawn, if (connecting) 160L else 2_600L) }
        }
    }

    /** The apps that may play what is held: for [of], RetroArch and Dolphin; for a PC's game, Moonlight. */
    private fun players(of: RetroLibrary.Game?): Set<String> =
        OsGames.services.filter { if (of == null) it.name == "Moonlight" else it.name == "RetroArch" || it.name == "Dolphin" }.flatMap { it.packages }.toSet()

    fun lift(why: String) {
        main.removeCallbacks(tooLong)
        main.removeCallbacks(drawn)
        val w = window ?: return
        window = null
        game = null
        Log.i(TAG, "lifted after ${SystemClock.uptimeMillis() - since} ms: $why")
        w.hide()
    }

    @Composable
    private fun Face(look: Look, shown: Boolean) {
        // (whole in its very first frame, over the same picture in the same place: faded in, a busy moment
        // left it clear for some frames, and the game's black start was seen through it)
        var been by remember { mutableStateOf(false) }
        if (shown) androidx.compose.runtime.SideEffect { been = true }
        val a by animateFloatAsState(if (shown || !been) 1f else 0f, tween(OUT_MS), label = "GameHold")
        val stood = remember { booleanArrayOf(false) }
        var slow by remember { mutableStateOf(!look.late) }
        LaunchedEffect(Unit) { if (!slow) { kotlinx.coroutines.delay(1_600); slow = true } }
        val said by animateFloatAsState(if (slow) 1f else 0f, tween(if (look.late) 260 else 0), label = "GameHoldSaid")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = a }) {
            Canvas(Modifier.fillMaxSize()) {
                if (!stood[0]) { stood[0] = true; Log.i(TAG, "stands after ${SystemClock.uptimeMillis() - since} ms") }
                drawRect(Night)
                drawImage(
                    look.picture,
                    dstOffset = IntOffset(look.at.left.roundToInt(), look.at.top.roundToInt()), dstSize = IntSize(look.at.width.roundToInt(), look.at.height.roundToInt()),
                    filterQuality = if (look.sharp) androidx.compose.ui.graphics.FilterQuality.None else androidx.compose.ui.graphics.FilterQuality.Medium
                )
            }
            if (slow) look.words { said }
        }
    }
}
