package com.lumera.app.launcher

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Neon Tokyo OS: the app Home was pressed over, and its screen at that very moment, whole.
 *
 * Home's first frame on the way back is this picture, so the system's cut from the app to Home
 * never shows; from there the picture shrinks into its card in the app switcher (Home twice), or
 * steps back and melts into Home (Home once). The overlay service asks for the picture as Home
 * goes down ([asked]) and hands it over ([ready]) a few hundredths of a second later, usually
 * before Home is even up; Home waits for it a moment at most ([take]).
 */
object AppLeave {
    private const val TAG = "AppLeave"

    /** How long Home waits for a picture still being taken, on its way in. */
    private const val WAIT_MS = 160L

    /** A press older than this was not the one that brought Home. */
    private const val FRESH_MS = 1_500L

    /** The app left ([key], as the switcher knows it), its last frame, and when Home came in with it ([at], uptime). */
    class Frame(val key: String, val picture: ImageBitmap, val at: Long)

    private val lock = Object()
    private var askedKey: String? = null
    private var askedAt = 0L
    private var ready: Frame? = null

    /** The frame Home is zooming out of right now (read by Home as it composes); null once it has gone. */
    val shown = mutableStateOf<Frame?>(null)

    /** Home went down over the app [key] (the overlay service, at once). */
    fun asked(key: String, at: Long) = synchronized(lock) {
        askedKey = key
        askedAt = at
        ready = null
    }

    /** The picture of [key] as Home went down: whole, still on the graphics chip. */
    fun ready(key: String, picture: Bitmap) = synchronized(lock) {
        if (askedKey == key) ready = Frame(key, picture.asImageBitmap(), askedAt)
        lock.notifyAll()
    }

    /** No picture of [key] (copy protection, or the system said no): Home comes back as before. */
    fun failed(key: String) = synchronized(lock) {
        if (askedKey == key) askedKey = null
        lock.notifyAll()
    }

    /**
     * On the main thread, as Home comes back: the frame of the app just left, when Home was
     * pressed over one a moment ago, waiting at most [waitMs] for a picture still being taken.
     * Each frame is taken once.
     */
    fun take(waitMs: Long = WAIT_MS): Frame? = synchronized(lock) {
        val key = askedKey ?: return null
        val start = SystemClock.uptimeMillis()
        if (start - askedAt > FRESH_MS) {
            askedKey = null
            ready = null
            return null
        }
        val until = start + waitMs
        while (ready == null && askedKey == key) {
            val left = until - SystemClock.uptimeMillis()
            if (left <= 0) break
            lock.wait(left)
        }
        val frame = ready?.takeIf { it.key == key }?.let { Frame(it.key, it.picture, SystemClock.uptimeMillis()) }
        if (frame == null) Log.i(TAG, "No frame of $key in time") else Log.i(TAG, "Home zooms out of $key (waited ${SystemClock.uptimeMillis() - start} ms)")
        askedKey = null
        ready = null
        frame
    }

    /**
     * A Home press brought Home in: the app it was pressed over, if any, is what Home shows first.
     * True when Home has that picture to zoom out of.
     */
    fun arrive(): Boolean {
        shown.value = take()
        return shown.value != null
    }

    /** Home's own zoom is the way in or out: the system's own window animation would play over it. */
    @Suppress("DEPRECATION")
    fun stillWindow(activity: android.app.Activity) {
        runCatching { activity.overridePendingTransition(0, 0) }
        Log.i(TAG, "no system transition")
    }

    /** The zoom is over (or Home went away): the picture goes. */
    fun clear() {
        if (shown.value != null) shown.value = null
    }
}
