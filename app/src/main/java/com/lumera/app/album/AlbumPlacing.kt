package com.lumera.app.album

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import kotlin.math.abs

/**
 * A picture as Home will wear it, moved about under Home's own outline until it stands right. Drawn
 * by the same hand that makes the wallpaper ([AlbumWall]), so what is seen here is what is put there.
 */
internal class PlacingScene(stage: AlbumStage, val photo: Photo, private var to: AlbumWallpaper.Place) : AlbumScene(stage) {
    private val wall = AlbumWall(photo, stage.w, stage.h) { p, w, h -> stage.loader.now(p, w, h) }
    private var pic: Pic = read(to)
    /** The same picture at the size it is going to. */
    private var sharper: Pic? = null
    private var at = to
    private val r = RectF()
    private var light: AlbumLoader.Later<android.graphics.Bitmap?>? = null
    private var lightFor: AlbumWallpaper.Place? = null
    private var lit = false

    private fun read(p: AlbumWallpaper.Place) = stage.loader.want(photo, photo.w * p.k, photo.h * p.k)

    /** Where it is to stand now: it glides there. */
    fun move(place: AlbumWallpaper.Place) {
        if (place == to) return
        if (abs(place.k - to.k) > 0.0005f) { stage.loader.drop(sharper, stage.frame); sharper = read(place) }
        to = place
    }

    override val ready get() = pic.settled && lit
    override val leading get() = photo
    override val moving get() = at != to || wall.turn < 1f || sharper != null || !lit

    override fun step(now: Double, dt: Float) {
        // (most of the way in a sixth of a second, whatever the panel's pace: a held arrow is one long glide)
        val k = 1f - kotlin.math.exp(-dt * 15f)
        at = AlbumWallpaper.Place(AlbumStage.lerp(at.x, to.x, k), AlbumStage.lerp(at.y, to.y, k), AlbumStage.lerp(at.k, to.k, k))
        if (abs(at.x - to.x) < 0.0004f && abs(at.y - to.y) < 0.0004f && abs(at.k - to.k) < 0.0004f) at = to
        // The reading for the new size takes over once it stands there
        sharper?.let { n -> if (n.settled && at == to) { if (n.bitmap != null) { stage.loader.drop(pic, stage.frame); pic = n } else stage.loader.drop(n, stage.frame); sharper = null } }
        // The light round it, for where it is going: worked out beside the show, and turned to softly
        val l = light
        if (l != null && l.done) {
            light = null
            if (l.value != null || wall.field == null) { wall.fieldBefore = wall.field; wall.field = l.value; wall.turn = if (wall.fieldBefore == null) 1f else 0f }
            lit = true
        }
        if (light == null && lightFor != to && wall.turn >= 1f) {
            lightFor = to
            val stands = AlbumWallpaper.rect(photo, to, stage.w, stage.h)
            light = stage.loader.later { wall.light(stands) }
        }
        if (wall.turn < 1f) wall.turn = (wall.turn + dt / 0.3f).coerceAtMost(1f)
    }

    override fun draw(c: Canvas, now: Double) {
        val b = pic.bitmap
        if (b == null) { c.drawColor(AlbumStage.shade(photo.tone, 0.2f)); return }
        val stands = if (at == to) AlbumWallpaper.rect(photo, at, stage.w, stage.h) else r.apply {
            // (between two places on parts of pixels, or it would step)
            val pw = photo.w * at.k
            val ph = photo.h * at.k
            left = (w - pw) * at.x; top = (h - ph) * at.y; right = left + pw; bottom = top + ph
        }
        wall.draw(c, b, stands)
    }

    override fun turn(by: Int, now: Double) {}

    override fun leave() { stage.loader.drop(pic, stage.frame); stage.loader.drop(sharper, stage.frame) }
}
