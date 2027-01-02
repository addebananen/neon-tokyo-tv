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
    private var lightAt: RectF? = null

    private fun read(p: AlbumWallpaper.Place) = stage.loader.want(photo, photo.w * p.k, photo.h * p.k)

    /** The one beside it, on its way in, and any before it on its way out. */
    private inner class Mate(val photo: Photo) {
        val stands = AlbumWallpaper.rect(photo, AlbumWallpaper.beside(photo, stage.w, stage.h), stage.w, stage.h)
        val pic = stage.loader.want(photo, stands.width(), stands.height())
        var k = 0f
    }
    private val mates = ArrayList<Mate>().also { l -> to.beside?.let { l.add(Mate(it).apply { k = 1f }) } }
    /** How far another has come in beside it. */
    private var joined = if (to.beside != null) 1f else 0f

    /** Where it is to stand now: it glides there. */
    fun move(place: AlbumWallpaper.Place) {
        if (place == to) return
        place.beside?.let { b -> if (mates.lastOrNull()?.photo != b) mates.add(Mate(b)) }
        if (abs(place.k - to.k) > 0.0005f) { stage.loader.drop(sharper, stage.frame); sharper = read(place) }
        to = place
    }

    override val ready get() = pic.settled && lit && mates.all { it.pic.settled }
    override val leading get() = photo
    override val moving get() = at != to || wall.turn < 1f || sharper != null || !lit || joined != (if (to.beside != null) 1f else 0f) || mates.size > 1 || mates.any { it.k < 1f }

    override fun step(now: Double, dt: Float) {
        // (most of the way in a sixth of a second, whatever the panel's pace: a held arrow is one long glide)
        val k = 1f - kotlin.math.exp(-dt * 15f)
        at = AlbumWallpaper.Place(AlbumStage.lerp(at.x, to.x, k), AlbumStage.lerp(at.y, to.y, k), AlbumStage.lerp(at.k, to.k, k), to.beside)
        if (abs(at.x - to.x) < 0.0004f && abs(at.y - to.y) < 0.0004f && abs(at.k - to.k) < 0.0004f) at = to
        // (it comes in from the left once it is read, the next over it; gone, they go the way they came)
        val new = mates.lastOrNull()
        if (to.beside != null && new != null) {
            if (new.pic.settled) {
                if (mates.size == 1) { joined = (joined + dt / 0.34f).coerceAtMost(1f); new.k = 1f } else new.k = (new.k + dt / 0.26f).coerceAtMost(1f)
                if (new.k >= 1f) while (mates.size > 1) stage.loader.drop(mates.removeAt(0).pic, stage.frame)
            }
        } else if (joined > 0f) {
            joined = (joined - dt / 0.26f).coerceAtLeast(0f)
            if (joined <= 0f) { mates.forEach { stage.loader.drop(it.pic, stage.frame) }; mates.clear() }
        }
        // The reading for the new size takes over once it stands there
        sharper?.let { n -> if (n.settled && at == to) { if (n.bitmap != null) { stage.loader.drop(pic, stage.frame); pic = n } else stage.loader.drop(n, stage.frame); sharper = null } }
        // The light round it, for where it is going: worked out beside the show, and turned to softly
        val l = light
        if (l != null && l.done) {
            light = null
            if (l.value != null || wall.field == null) { wall.fieldBefore = wall.field; wall.fieldBeforeAt = wall.fieldAt; wall.field = l.value; wall.fieldAt = lightAt; wall.turn = if (wall.fieldBefore == null) 1f else 0f }
            lit = true
        }
        if (light == null && lightFor != to && wall.turn >= 1f) {
            lightFor = to
            val stands = AlbumWallpaper.rect(photo, to, stage.w, stage.h)
            lightAt = RectF(stands)
            light = stage.loader.later { wall.carried(stands) }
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
        val near = AlbumStage.ease(joined)
        wall.draw(c, b, stands, near)
        for (m in mates) m.pic.bitmap?.let { wall.mate(c, it, m.stands, near, if (m === mates.first()) 1f else AlbumStage.ease(m.k)) }
        wall.calm(c)
    }

    override fun turn(by: Int, now: Double) {}

    override fun leave() { stage.loader.drop(pic, stage.frame); stage.loader.drop(sharper, stage.frame); mates.forEach { stage.loader.drop(it.pic, stage.frame) } }
}
