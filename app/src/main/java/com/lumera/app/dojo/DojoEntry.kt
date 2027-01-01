package com.lumera.app.dojo

import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lumera.app.jam.BassMark
import com.lumera.app.launcher.ExtraApp
import com.lumera.app.launcher.HomeApps
import com.lumera.app.launcher.HomeExtraApps
import com.lumera.app.launcher.TodayExtra

/** Bass Dojo as an app of its own on Home, in All apps and in the switcher (Neon Tokyo OS only). */
internal object DojoEntry {
    const val KEY = "neon.dojo"
    /** The Dojo's tile: deep violet-blue, the bass mark in white on it. */
    val COLOR = Color(0xFF3B2B8F)

    fun register() {
        if (!com.lumera.app.os.NeonOs.box) return
        if (HomeExtraApps.apps.any { it.key == KEY }) return
        HomeExtraApps.apps += ExtraApp(
            key = KEY,
            label = "Bass Dojo",
            color = COLOR,
            icon = { ink -> BassMark(ink, Modifier.fillMaxSize()) },
            // (it grows out of the tile pressed, as every other app does)
            open = { ctx -> ctx.startActivity(Intent(ctx, DojoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), runCatching { HomeApps.growFrom?.invoke() }.getOrNull()) },
            activity = "com.lumera.app.dojo.DojoActivity",
        )
        // (made here, on the main thread: its progress is read by a worker first, see OsStates)
        DojoProgress.ready
        OtherPlayer.ready
        // Today's lesson beside the weather, once its player adds it (Settings, the Today row)
        TodayExtra.put(TodayExtra.Card("dojo", "Bass Dojo", width = 252.dp, byChoice = true) { m -> DojoTodayCard(m) })
    }
}
