package com.lumera.app.ui.player.os

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.lumera.app.os.NeonOs
import com.lumera.app.ui.player.base.ExoPlayerBackend
import com.lumera.app.ui.player.base.PlaybackSettings
import com.lumera.app.ui.player.base.PlayerBackendFactory
import com.lumera.app.ui.player.base.PlayerBackendType
import com.lumera.app.ui.player.base.PlayerLoadRequest
import com.lumera.app.ui.player.base.PlayerRuntime
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Neon Tokyo OS: the film begins at the press on Play, not when its screen is there. The player is
 * made and the source opened while the page's signs go out; the player's screen takes both over
 * ([take]) and only has to show them, so the dark between a page and its film is as long as the
 * film itself needs and no longer (speed critic, rounds 25 to 28).
 *
 * One at a time, silent and without a picture until its screen has it, and let go by itself when
 * no screen came for it.
 */
internal object FilmAhead {
    private const val TAG = "NeonMotion"

    /** A press whose player nobody took within this long (another page, the box put away) is let go. */
    private const val WAIT_MS = 15_000L

    private class Begun(val id: String, val settings: PlaybackSettings, val runtime: PlayerRuntime, val at: Long, val of: Context)

    private var begun: Begun? = null
    private var leave: Job? = null
    // (its own: in the page's, a page gone before the fifteen seconds were up took the goodbye with it)
    private val scope by lazy { CoroutineScope(SupervisorJob() + AndroidUiDispatcher.Main) }

    /** On the main thread, at the press. [request] as the player's screen will ask, [startAt] where the film was left. */
    fun begin(context: Context, id: String, settings: PlaybackSettings, request: PlayerLoadRequest, startAt: suspend () -> Long = { 0L }) {
        if (!NeonOs.box || id.isBlank() || request.mediaUrl.isBlank()) return
        letGo()
        val at = SystemClock.elapsedRealtime()
        val runtime = PlayerBackendFactory.create(context, PlayerBackendType.EXOPLAYER, settings)
        val backend = runtime.playbackController as? ExoPlayerBackend ?: return
        val mine = Begun(id, settings, runtime, at, context)
        begun = mine
        leave = scope.launch {
            // (the press and the first sign out are drawn before the player is made: it takes this thread a moment)
            val from = async(Dispatchers.IO) { withTimeoutOrNull(400L) { runCatching { startAt() }.getOrDefault(0L) } ?: 0L }
            repeat(2) { withFrameNanos { } }
            if (begun !== mine) { from.cancel(); return@launch }
            backend.begin(request.copy(startPositionMs = from.await().coerceAtLeast(0L)), at)
            delay(WAIT_MS)
            letGo()
        }
    }

    /** The player begun for [id], for its screen to own from here on; null when there is none. */
    fun take(id: String, settings: PlaybackSettings): PlayerRuntime? {
        val b = begun ?: return null
        if (b.id != id || b.settings != settings) {
            letGo()
            return null
        }
        begun = null
        leave?.cancel()
        leave = null
        Log.i(TAG, "film ahead: its screen came ${SystemClock.elapsedRealtime() - b.at} ms after the press")
        return b.runtime
    }

    /** The screen it was begun from is put away for good. */
    fun goodbye(of: Context) { if (begun?.of === of) letGo() }

    /** Nobody is coming for it: its player and its line are closed. */
    fun letGo() {
        leave?.cancel()
        leave = null
        val b = begun ?: return
        begun = null
        Log.i(TAG, "film ahead: let go unseen")
        b.runtime.playbackController.release()
    }
}
