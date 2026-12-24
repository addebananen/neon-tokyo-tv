package com.lumera.app.os

/**
 * How much of a logo's picture is ink (pixels at least [atLeast] opaque, out of 255), 0 to 1: the
 * OS's studio tiles show a company's name in words where its logo would not read in white on the
 * tile, either a thin drawing with small lettering ("Michael De Luca Productions" came out a white
 * smudge, critic film rounds 14 and 15) or one with no clear ground (a solid white block).
 */
fun osInkShare(alphas: IntArray, atLeast: Int = 96): Float {
    if (alphas.isEmpty()) return 0f
    var ink = 0
    for (a in alphas) if (a >= atLeast) ink++
    return ink.toFloat() / alphas.size
}

/**
 * Whether a logo with [share] of ink reads on a studio tile (see [osInkShare]), and with [area]
 * square dp of ink as drawn (see [osLogoInkArea]): under 300 it is a smudge from the sofa, whatever
 * its share ("Michael De Luca Productions", a thin mountain, drew about 175; FX about 750, critic
 * film round 17).
 */
fun osLogoReads(share: Float, area: Float = Float.MAX_VALUE): Boolean = share in 0.18f..0.85f && area >= 300f

/**
 * The ink, in square dp, of a [w] x [h] picture with [share] of ink fitted (as ContentScale.Fit)
 * in the studio tile's [boxW] x [boxH] dp logo box.
 */
fun osLogoInkArea(share: Float, w: Int, h: Int, boxW: Float = 84f, boxH: Float = 25f): Float {
    if (w <= 0 || h <= 0) return 0f
    val aspect = w.toFloat() / h
    val drawnW = if (aspect > boxW / boxH) boxW else boxH * aspect
    val drawnH = if (aspect > boxW / boxH) boxW / aspect else boxH
    return share * drawnW * drawnH
}

/** The alpha of every pixel of [bitmap], scaled down to [width] across (main thread safe: small). */
fun osLogoAlphas(bitmap: android.graphics.Bitmap, width: Int = 48): IntArray? {
    if (bitmap.width <= 0 || bitmap.height <= 0) return null
    if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == android.graphics.Bitmap.Config.HARDWARE) return null
    val w = width.coerceAtMost(bitmap.width)
    val h = (bitmap.height * w.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
    val small = android.graphics.Bitmap.createScaledBitmap(bitmap, w, h, true)
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    if (small !== bitmap) small.recycle()
    return IntArray(px.size) { i -> (px[i] ushr 24) and 0xFF }
}
