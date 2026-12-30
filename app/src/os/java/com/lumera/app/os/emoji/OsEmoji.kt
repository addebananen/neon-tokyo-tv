package com.lumera.app.os.emoji

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.emoji2.bundled.BundledEmojiCompatConfig
import androidx.emoji2.text.EmojiCompat

/**
 * Neon Tokyo OS: the emoji of today drawn from a font the app carries, not the box's own older
 * one (Android 11 draws newer emoji as empty boxes): both critics of round 24 found them in live
 * chat and in video titles.
 *
 * Set up as the process starts, loaded once Home stands still or as YouTube opens ([now]), which is
 * where the emoji are (androidx.startup, which loads it half a second into Home's first frames, has
 * its line taken out of the OS's manifest; the speed critic, round 21).
 */
internal object OsEmoji {
    /** How long after the start it is loaded when YouTube isn't opened before. */
    private const val LATER_MS = 15_000L

    fun init(base: Context) {
        // (not in the processes beside the app's own: a crash report's, the root shell's)
        if (android.os.Build.VERSION.SDK_INT >= 28 && Application.getProcessName() != base.packageName) return
        runCatching {
            // (the application's context is not set yet while it attaches: the font is read from
            // the base context's assets, so it stands in for the application's own)
            val app = object : ContextWrapper(base) { override fun getApplicationContext(): Context = this }
            EmojiCompat.init(
                BundledEmojiCompatConfig(app)
                    .setMetadataLoadStrategy(EmojiCompat.LOAD_STRATEGY_MANUAL)
                    .setReplaceAll(false)
                    .registerInitCallback(object : EmojiCompat.InitCallback() {
                        override fun onInitialized() { Log.i("NeonEmoji", "bundled emoji font loaded") }
                        override fun onFailed(throwable: Throwable?) { Log.w("NeonEmoji", "bundled emoji font failed", throwable) }
                    })
            )
        }.onFailure { Log.w("NeonEmoji", "bundled emoji not set up", it) }
        Handler(Looper.getMainLooper()).postDelayed({ now() }, LATER_MS)
    }

    /** The font loaded, on a thread of its own, unless it is or is being already. */
    fun now() {
        runCatching {
            if (!EmojiCompat.isConfigured()) return
            val e = EmojiCompat.get()
            val state = e.loadState
            if (state == EmojiCompat.LOAD_STATE_DEFAULT || state == EmojiCompat.LOAD_STATE_FAILED) e.load()
        }.onFailure { Log.w("NeonEmoji", "bundled emoji font could not be loaded", it) }
    }
}
