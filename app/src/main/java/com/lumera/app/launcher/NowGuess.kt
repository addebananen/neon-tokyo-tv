package com.lumera.app.launcher

/**
 * Neon Tokyo OS: what a press on what plays will come to, shown at once while the app that plays it
 * is still answering (a pause takes a music app a tenth of a second, a next song from the net half a
 * second and more). [show] lays it over what the app last told; [over] says when the app has got
 * there (or somewhere else), and its own word stands again. One the app never answers is dropped
 * after [HOLD_MS], and the button is back as it was.
 */
internal class NowGuess private constructor(
    private val from: Track,
    private val lay: (Track) -> Track,
    private val there: (Track) -> Boolean
) {
    /** The press before this one, where the app hasn't answered that either: this one lies over it. */
    private var before: NowGuess? = null
    /** The title the app told of as this was pressed. */
    private var toldTitle: String = from.title

    fun after(guess: NowGuess?, told: Track): NowGuess = apply {
        before = guess
        toldTitle = told.title
    }

    fun show(told: Track): Track = lay(before?.show(told) ?: told)

    /**
     * Whether [told] is the app's answer: it got there (and to where the presses before this one were
     * going), or something else altogether plays now.
     */
    fun over(told: Track): Boolean {
        if (before?.over(told) == true) before = null
        if (told.packageName != from.packageName || (told.title != from.title && told.title != toldTitle)) return true
        return before == null && there(told)
    }

    companion object {
        const val HOLD_MS = 4_000L

        /** How near the asked place counts as there. */
        private const val NEAR_MS = 1_500L

        /** This far into a song "previous" starts it over in most apps, and at its start goes back one. */
        const val RESTART_MS = 3_000L

        /** Plays, or stands still where it is. */
        fun play(from: Track, playing: Boolean, now: Long): NowGuess {
            val at = from.positionNow(now)
            return NowGuess(from, { it.copy(playing = playing, loading = false, position = at, positionAt = now) }, { it.playing == playing && (playing || !it.loading) })
        }

        /** The time line at [to]. */
        fun seek(from: Track, to: Long, now: Long): NowGuess =
            NowGuess(from, { it.copy(position = to, positionAt = now) }, { kotlin.math.abs(it.positionNow(it.positionAt) - to) < NEAR_MS && it.positionAt >= now })

        /** The title of the queue with [id] (the next one when null) from its start; null when the app shares no queue. */
        fun skip(from: Track, id: Long?, now: Long): NowGuess? {
            val at = if (id == null) 0 else from.queue.indexOfFirst { it.id == id }
            val entry = from.queue.getOrNull(at) ?: return null
            val rest = from.queue.drop(at + 1)
            return NowGuess(from, {
                it.copy(
                    title = entry.title, artist = entry.artist ?: it.artist, album = null, art = entry.art ?: it.art, artUri = if (entry.art == null) it.artUri else null,
                    playing = true, position = if (it.position < 0) -1L else 0L, positionAt = now, queue = rest, upNext = rest.firstOrNull()?.title
                )
            }, { it.title == entry.title })
        }

        /** The app's own button [action] (like, shuffle) turned; null for one that is no switch. */
        fun turn(from: Track, action: String): NowGuess? {
            val was = from.extras.firstOrNull { it.action == action }?.takeIf { TrackExtra.turns(it.name) } ?: return null
            return NowGuess(from, { t -> t.copy(extras = t.extras.map { if (it.action == action) it.copy(on = !was.on) else it }) }, { t ->
                // (an app says it by another name, another icon or another action in its place)
                t.extras.none { it.action == was.action && it.name == was.name && it.icon === was.icon }
            })
        }
    }
}
