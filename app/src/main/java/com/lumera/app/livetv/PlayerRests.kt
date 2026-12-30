package com.lumera.app.livetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player

/**
 * Neon Tokyo OS: [player] gives its decoder, its stream and its sound back while the screen it is
 * on is stopped (Home pressed, the box asleep), and plays again when the screen comes back: a
 * [live] one where the channel is now. A stopped screen is still composed, so what a player lets
 * go of in onDispose it kept for as long as the app stood behind Home.
 */
@Composable
internal fun PlayerRests(player: Player, live: Boolean, onRest: () -> Unit = {}) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    onRest()
                    if (player.playbackState != Player.STATE_IDLE) {
                        player.stop()
                        android.util.Log.i("NeonLive", "player rests: ${player.currentMediaItem?.mediaId.orEmpty()}")
                    }
                }
                Lifecycle.Event.ON_START -> if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                    if (live) player.seekToDefaultPosition()
                    player.prepare()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}
