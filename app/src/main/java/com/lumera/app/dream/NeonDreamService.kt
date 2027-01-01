package com.lumera.app.dream

import android.service.dreams.DreamService
import android.view.KeyEvent
import com.lumera.app.album.AlbumSurface
import com.lumera.app.launcher.DreamWidgetsView

/**
 * The screensaver: the night drive through the city, the Neon Tokyo skyline, or your own video.
 * Google TV hides third-party screensavers from its settings, so the TV setup script switches
 * to it over ADB.
 */
class NeonDreamService : DreamService() {

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isFullscreen = true
        // The home profile's widgets ride along when it wants them on the screensaver
        val scene = NeonDreamStyle.view(this)
        album = scene as? AlbumSurface
        // (the album takes the arrows: to the next picture, to another view; every other screensaver
        // ends on any key by itself)
        isInteractive = album != null
        setContentView(DreamWidgetsView.wrap(this, scene))
    }

    private var album: AlbumSurface? = null

    override fun onDreamingStarted() { super.onDreamingStarted(); up = true }

    override fun onDreamingStopped() { up = false; super.onDreamingStopped() }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val a = album ?: return super.dispatchKeyEvent(event)
        if (!a.key(event) && event.action == KeyEvent.ACTION_DOWN) finish()
        return true
    }

    companion object {
        /** The screensaver is on the screen. */
        @Volatile var up = false
            private set

        /** The value for the TV's screensaver_components setting. */
        fun component(packageName: String) = "$packageName/${NeonDreamService::class.java.name}"
    }
}
