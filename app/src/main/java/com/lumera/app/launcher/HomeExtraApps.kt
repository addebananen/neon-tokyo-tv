package com.lumera.app.launcher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import com.lumera.app.os.NeonOs

/**
 * Neon Tokyo OS: an app that lives inside Neon Tokyo itself (an activity of its own, in a task of
 * its own) and shows on Home as an app like any other: on the Home row, in All apps, and as a card
 * of its own in the app switcher. Another part of the app registers it at start; nothing here
 * knows any of them by name.
 */
internal data class ExtraApp(
    /** Its key wherever a package name would go (Home's tiles, All apps, the switcher), e.g. "neon.dojo". */
    val key: String,
    val label: String,
    /** Its colour: its icon is a rounded square filled with it. */
    val color: Color,
    /** Its mark, drawn in the colour given (white), in the middle of its icon. */
    val icon: @Composable (Color) -> Unit,
    /** Opens it (its own activity, in its own task). */
    val open: (Context) -> Unit,
    /**
     * The activity it opens, by its full class name, e.g. "com.lumera.app.dojo.DojoActivity": how
     * the switcher knows its window among the system's tasks and closes it. Without it, it has no card.
     */
    val activity: String? = null,
    /** On the Home row until Adrian picks his own tiles (after the four favourites). */
    val onHome: Boolean = true
)

internal object HomeExtraApps {
    /** Registered at start; `HomeExtraApps.apps += ExtraApp(...)` (a second with the same key replaces it). */
    val apps = mutableStateListOf<ExtraApp>()

    /** The ones that show: none outside Neon Tokyo OS. */
    fun shown(): List<ExtraApp> = if (NeonOs.active) apps.toList().associateBy { it.key }.values.toList() else emptyList()

    /** The extra app with [key], or null for an app on the TV (or outside Neon Tokyo OS). */
    fun of(key: String?): ExtraApp? {
        if (key == null || !NeonOs.active) return null
        return apps.toList().lastOrNull { it.key == key }
    }

    /** The extra app whose window is the activity [className] (full, or short as ".x.Y" after [pkg]). */
    fun byActivity(className: String?, pkg: String? = null): ExtraApp? {
        if (className.isNullOrEmpty() || !NeonOs.active) return null
        val full = if (className.startsWith(".") && pkg != null) pkg + className else className
        return apps.toList().lastOrNull { it.activity == full }
    }

    /**
     * The CI's preview: a stand-in app inside Neon Tokyo, so its tile, its place in All apps and its
     * switcher card can be seen before the real one registers (left out when one already has).
     */
    fun demo() {
        if (apps.isNotEmpty()) return
        apps += ExtraApp(
            DEMO, "Bass Dojo", Color(0xFFFF7A45),
            icon = { ink -> NeonGlyph(Glyph.Note, ink, Modifier.fillMaxSize(), plain = true) },
            open = { android.util.Log.i(TAG, "open Bass Dojo (stand-in)") }
        )
        android.util.Log.i(TAG, "stand-in registered")
    }

    const val DEMO = "neon.demo"
    private const val TAG = "HomeExtraApps"

    /** Activity class name to key, for the switcher's reading of the system's tasks. */
    fun activities(): Map<String, String> =
        shown().mapNotNull { app -> app.activity?.let { it to app.key } }.toMap()
}

/**
 * An extra app's icon: a rounded square in its colour (lit from the top, as an app's own icon is
 * drawn) with its mark in white in the middle, [size] across.
 */
@Composable
internal fun ExtraIcon(app: ExtraApp, size: Dp, modifier: Modifier = Modifier) {
    val top = lerp(app.color, Color.White, 0.18f)
    val foot = lerp(app.color, Color.Black, 0.38f)
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(Brush.verticalGradient(listOf(top, app.color, foot))),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(size * 0.58f), contentAlignment = Alignment.Center) { app.icon(Color.White) }
    }
}
