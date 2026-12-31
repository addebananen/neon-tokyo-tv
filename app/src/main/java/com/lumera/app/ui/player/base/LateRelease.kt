package com.lumera.app.ui.player.base

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.lumera.app.os.NeonOs

/** Long after the page behind the film stands still, and the codecs are gone. */
private const val LATER_MS = 450L

private val main by lazy { Handler(Looper.getMainLooper()) }

/**
 * Neon Tokyo OS: a player nobody looks at any more. Media3's release() holds its caller until the
 * playback thread has let the video decoder go, 50 to 300 ms on the main thread just as Back should
 * show the page. Stopped here instead, which lets the decoder and the line go on that thread by
 * itself, and put away once there is nothing left to wait for (speed critic, round 29).
 *
 * [then] runs after it: what the playback thread may still have touched until now.
 */
@OptIn(UnstableApi::class)
internal fun ExoPlayer.letGo(then: () -> Unit = {}) {
    if (!NeonOs.box) {
        release()
        then()
        return
    }
    val at = SystemClock.elapsedRealtime()
    stop()
    Log.i("NeonMotion", "film: let go in ${SystemClock.elapsedRealtime() - at} ms")
    main.postDelayed({
        runCatching { release() }
        runCatching(then)
    }, LATER_MS)
}
