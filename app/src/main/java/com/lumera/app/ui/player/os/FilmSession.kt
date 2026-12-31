package com.lumera.app.ui.player.os

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/**
 * Neon Tokyo OS: the film player as a media session ("neon-film"), so the box knows a film is
 * playing: the Control Center's Now Playing shows its picture, name and time and drives it
 * (play/pause, seek, 10 s back and on), and the remote's media keys reach it from anywhere.
 * Opened with the player, closed with it. OS app only.
 */
object FilmSession {
    private var session: MediaSession? = null
    /** The player [session] speaks for. */
    private var of: Player? = null

    /** What the player shows next: its name, the show it is part of, a picture of it. */
    private data class Described(val title: String, val show: String?, val art: String?)
    @Volatile private var described: Described? = null

    /** Called by the player screen before it loads a title. */
    fun describe(title: String, show: String?, art: String?) {
        described = Described(
            title = title.trim(),
            show = show?.trim()?.takeIf { it.isNotEmpty() && !it.equals(title.trim(), true) },
            art = art?.takeIf { it.startsWith("http") }
        )
    }

    /**
     * What plays next as its screen names it: [id] of a film or an episode, [show] the series' name.
     * At the press on Play already, as the player begins there: it was named by the screen that came
     * after it, so the Control Center and the phone showed the film before (speed critic, round 29).
     */
    fun describe(id: String, type: String, title: String, show: String?, poster: String?, episodes: List<com.lumera.app.data.model.stremio.MetaVideo>) {
        // (a trailer is only what it is called)
        if (id.startsWith("trailer_")) return describe(title, null, null)
        val series = type.equals("series", true)
        val key = if (series) id.split(":").let { parts -> if (parts.size >= 3) parts.dropLast(2).joinToString(":") else id } else id
        val meta = com.lumera.app.ui.player.base.NowPlayingMeta.forId(key)
        val episode = episodes.firstOrNull { it.id == id }
        describe(
            title = episode?.title?.takeIf { it.isNotBlank() && it != "Episode" } ?: title,
            show = show ?: meta?.name?.takeIf { series },
            art = episode?.thumbnail ?: meta?.background ?: meta?.poster ?: poster
        )
    }

    /** The media item's metadata for [fallbackTitle] (the title the backend was handed). */
    fun metadata(fallbackTitle: String): MediaMetadata {
        val d = described
        val title = d?.title?.takeIf { it.isNotEmpty() } ?: fallbackTitle
        return MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .apply {
                d?.show?.let { setArtist(it); setSubtitle(it); setAlbumTitle(it) }
                d?.art?.let { setArtworkUri(Uri.parse(it)) }
            }
            .setMediaType(if (d?.show != null) MediaMetadata.MEDIA_TYPE_TV_SHOW else MediaMetadata.MEDIA_TYPE_MOVIE)
            .build()
    }

    /**
     * Whether the film stands behind Home with its decoders let go. Play from the Control Center, a
     * phone or the remote then brings its screen back and starts it there: the session started the
     * bare player, and the film was heard with no picture (the speed critic, round 20).
     */
    @Volatile private var behind = false
    /** When Play was asked for behind Home; it starts as the screen is back. */
    private var askedAt = 0L

    /** [player] let go of its decoders behind Home. (Not one whose screen is on its way out as the next film plays.) */
    fun left(player: Player) { if (of === player) behind = true }

    /** [player]'s screen is back: whether it was brought by a Play, which it answers now. */
    fun back(player: Player?): Boolean {
        if (of !== player) return false
        behind = false
        val asked = askedAt != 0L && SystemClock.uptimeMillis() - askedAt < BACK_WITHIN_MS
        askedAt = 0L
        return asked
    }

    @OptIn(UnstableApi::class)
    private class InFront(private val context: Context, player: Player) : ForwardingPlayer(player) {
        private fun bring() {
            val now = SystemClock.uptimeMillis()
            // (the session asks to prepare and to play, a moment apart)
            if (now - askedAt < 1_000L) return
            askedAt = now
            android.util.Log.i("FilmSession", "play asked behind Home: its screen comes back")
            com.lumera.app.launcher.HomeApps.start(context, Intent(context, com.lumera.app.MainActivity::class.java))
        }

        override fun prepare() { if (behind) Unit else super.prepare() }
        override fun play() { if (behind) bring() else super.play() }
        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady && behind) bring() else super.setPlayWhenReady(playWhenReady)
        }
    }

    fun open(context: Context, player: Player) {
        if (!com.lumera.app.os.NeonOs.active) return
        of?.let { close(it) }
        of = player
        session = runCatching {
            val back = Intent(context, com.lumera.app.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            val activity = PendingIntent.getActivity(
                context, 7311, back, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            MediaSession.Builder(context, InFront(context.applicationContext, player))
                .setId(ID)
                .setSessionActivity(activity)
                .build()
        }.onFailure { android.util.Log.w("FilmSession", "no session: ${it.message}") }.getOrNull()
        if (session != null) android.util.Log.i("FilmSession", "open")
    }

    /**
     * [player] is let go, and its session with it. A film app begun anew has the next film open
     * before Android puts its old screen away: that one's goodbye closed the new film's session,
     * and the Control Center and the remote's Play had nothing to hold (health run 789).
     */
    fun close(player: Player) {
        if (of !== player) return
        of = null
        session?.let { runCatching { it.release() } }
        if (session != null) android.util.Log.i("FilmSession", "closed")
        session = null
        behind = false
        askedAt = 0L
    }

    private const val BACK_WITHIN_MS = 15_000L
    const val ID = "neon-film"
}
