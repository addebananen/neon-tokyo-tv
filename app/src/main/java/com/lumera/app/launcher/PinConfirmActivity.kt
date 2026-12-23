package com.lumera.app.launcher

import android.app.Activity
import android.os.Bundle
import com.lumera.app.os.OsShortcuts
import com.lumera.app.overlay.BannerNote
import com.lumera.app.overlay.NeonOverlayService

/**
 * Neon Tokyo OS: where Android asks the Home to keep an app's shortcut (Moonlight's "Create
 * shortcut" on a game). A game's is kept at once and lands in the Games tab, said by a banner; no
 * window of its own shows. Declared only in the OS app's manifest (build.gradle's
 * OsManifestPermissions), so the TV app never takes these requests.
 */
class PinConfirmActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val kept = OsShortcuts.accept(this, intent)
        if (kept != null) {
            NeonOverlayService.current?.showBanner(BannerNote(Glyph.Gamepad, kept, "Added to Games"))
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
