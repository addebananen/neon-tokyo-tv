package com.lumera.app.youtube.ui

import androidx.media3.ui.SubtitleView

/**
 * Neon Tokyo OS: where the subtitles stand over the picture. Up and down they glide with the deck;
 * but given another width (a panel or the next video's card at the right, a chip of the moment at
 * the left) they go out, are set anew and come back in their new place: they jumped sideways under
 * the chip while the deck still stood there (run 766's m-100).
 */
internal class CaptionPlace {
    private var left = -1
    private var right = -1
    private var lift = Float.NaN
    private var seen = -1f
    /** Out for a new width: nothing else moves them until they are back. */
    private var away = false
    private var view: SubtitleView? = null

    /** To [l] and [r] px from the sides, [up] px down (up: less than 0), [alpha] seen; [glide]: words stand there now. [set] breaks their lines for the new width. */
    fun move(sv: SubtitleView, l: Int, r: Int, up: Float, alpha: Float, glide: Boolean, set: () -> Unit) {
        // (another view, the player opened again: placed at once)
        if (view !== sv) { view = sv; left = -1; right = -1; lift = Float.NaN; seen = -1f; away = false }
        val wide = l != left || r != right
        val first = left < 0
        left = l; right = r
        val moved = up != lift
        lift = up
        val turned = alpha != seen
        seen = alpha
        if (away) return
        fun put() {
            if (sv.paddingLeft != left || sv.paddingRight != right) { sv.setPadding(left, sv.paddingTop, right, sv.paddingBottom); set() }
        }
        if (wide && !first && glide && sv.alpha > 0.05f && sv.isAttachedToWindow && !com.lumera.app.os.OsAccess.still) {
            away = true
            sv.animate().cancel()
            sv.animate().alpha(0f).setDuration(90).withEndAction {
                away = false
                if (view !== sv) return@withEndAction
                put()
                sv.translationY = lift
                sv.animate().alpha(seen).setDuration(170).start()
            }.start()
            return
        }
        if (wide) put()
        if (moved) sv.animate().translationY(lift).setDuration(220).start()
        if (turned) sv.animate().alpha(seen).setDuration(180).start()
    }
}
