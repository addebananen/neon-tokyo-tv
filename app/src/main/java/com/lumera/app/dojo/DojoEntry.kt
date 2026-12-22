package com.lumera.app.dojo

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.lumera.app.jam.BassMark
import com.lumera.app.launcher.ExtraApp
import com.lumera.app.launcher.HomeExtraApps

/** Bass Dojo as an app of its own on Home, in All apps and in the switcher (Neon Tokyo OS only). */
internal object DojoEntry {
    const val KEY = "neon.dojo"
    /** The Dojo's tile: deep violet-blue, the bass mark in white on it. */
    val COLOR = Color(0xFF3B2B8F)

    fun register() {
        if (!com.lumera.app.os.NeonOs.active) return
        if (HomeExtraApps.apps.any { it.key == KEY }) return
        HomeExtraApps.apps += ExtraApp(
            key = KEY,
            label = "Bass Dojo",
            color = COLOR,
            icon = { ink -> BassMark(ink, Modifier.fillMaxSize()) },
            open = { ctx -> ctx.startActivity(Intent(ctx, DojoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            activity = "com.lumera.app.dojo.DojoActivity",
        )
    }
}
