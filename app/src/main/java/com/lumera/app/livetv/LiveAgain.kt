package com.lumera.app.livetv

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Neon Tokyo OS: how long a live channel that stopped waits before it is asked for again: 1, 2, 4
 * seconds and on up to half a minute, from the start again once it has played a while. A provider
 * that closes the line ends the stream with no error at all, and the last picture then stood for
 * good (the speed critic, round 17). On the main thread.
 */
internal class LiveAgain(private val firstMs: Long = 1_000L, private val now: () -> Long = SystemClock::elapsedRealtime) {
    private var tries = 0
    private var playsSince = -1L

    /** It plays. */
    fun plays() {
        if (playsSince < 0L) playsSince = now()
    }

    /** It stopped by itself: the wait before the next ask. */
    fun waitMs(): Long {
        if (playsSince >= 0L && now() - playsSince >= CALM_MS) tries = 0
        playsSince = -1L
        val wait = (firstMs shl tries.coerceAtMost(5)).coerceAtMost(MOST_MS)
        tries++
        return wait
    }

    /** Another channel: nothing of this one counts. */
    fun fresh() {
        tries = 0
        playsSince = -1L
    }

    private companion object {
        const val CALM_MS = 60_000L
        const val MOST_MS = 30_000L
    }
}

/**
 * Neon Tokyo OS: the sound of several live pictures at once, taken as one: music elsewhere stops
 * for it, and it goes quiet while something else has the sound. The four players took none
 * themselves, so music played on over the match (the speed critic, round 17).
 */
internal class LiveSound(context: Context) {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null

    /** Ours now; read in composition, so the pictures' volume follows it. */
    var ours by mutableStateOf(true)
        private set

    fun take() {
        com.lumera.app.youtube.YtPlayback.pauseForOther()
        if (manager == null) return
        val r = request ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
            )
            .setOnAudioFocusChangeListener { change ->
                // (a short notice over it lowers nothing here: the system does that itself)
                if (change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) ours = change > 0
            }
            .build().also { request = it }
        ours = manager.requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun leave() {
        request?.let { manager?.abandonAudioFocusRequest(it) }
    }
}

/** How many of Live TV's whole-screen players are up (one channel, or several at once). */
internal object LiveOnScreen {
    @Volatile var players = 0
        private set

    @Composable
    fun Counted() = DisposableEffect(Unit) { players++; onDispose { players-- } }
}

/** [LiveSound] held while the screen shows, and given back while it is stopped or gone. */
@Composable
internal fun rememberLiveSound(): LiveSound {
    val context = LocalContext.current
    val sound = remember { LiveSound(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, sound) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> sound.take()
                Lifecycle.Event.ON_STOP -> sound.leave()
                else -> Unit
            }
        }
        // (told of ON_START at once where the screen is up already)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            sound.leave()
        }
    }
    return sound
}
