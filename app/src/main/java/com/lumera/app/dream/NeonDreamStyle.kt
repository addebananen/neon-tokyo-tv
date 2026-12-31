package com.lumera.app.dream

import android.content.Context
import android.view.View
import com.lumera.app.dream.drive.CityDriveView
import com.lumera.app.launcher.HomeDream

/**
 * Which screensaver runs: the style of the profile on Neon Home, the night drive through the
 * city, the Neon Tokyo skyline, your own video, or your album.
 */
object NeonDreamStyle {
    const val HOME = "home"
    const val DRIVE = "drive"
    const val SKYLINE = "skyline"
    const val VIDEO = "video"
    /** Neon Tokyo OS: the album of one's own pictures, in the view chosen on its page. */
    const val ALBUM = "album"
    private const val PREFS = "neon_dream"
    private const val KEY = "style"

    fun get(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, HOME) ?: HOME

    /** Somebody has picked one, here or with a theme: until then it is the box's own. */
    fun chosen(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY)

    fun set(context: Context, style: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, style).apply()
    }

    /**
     * The screensaver's view in the style chosen in Settings; the city drive while no video was sent.
     * Deep Blue and Ice Lake are films already, so while one is on Home it plays on alone instead.
     */
    fun view(context: Context, style: String = get(context)): View {
        if (style == ALBUM && com.lumera.app.os.NeonOs.box && com.lumera.app.album.AlbumStore.any(context)) return com.lumera.app.album.AlbumSurface(context)
        if (style == HOME || style == ALBUM) return HomeDream.view(context)
        // Neon Tokyo OS: the skyline or the drive picked in the theme picker plays whatever Home wears
        if (com.lumera.app.os.NeonOs.active && style == SKYLINE) return NeonNightView(context)
        if (com.lumera.app.os.NeonOs.active && style == DRIVE) return CityDriveView(context)
        if (style == VIDEO && DreamVideo.exists(context)) return VideoDreamView(context, DreamVideo.file(context))
        return HomeDream.film(context) ?: if (style == SKYLINE) NeonNightView(context) else CityDriveView(context)
    }
}
