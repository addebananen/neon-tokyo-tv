package com.lumera.app.os.emoji

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.emoji2.bundled.BundledEmojiCompatConfig
import androidx.emoji2.text.EmojiCompat

/**
 * Neon Tokyo OS: the emoji of today drawn from a font the app carries, not the box's own older
 * one (Android 11 draws newer emoji as empty boxes): both critics of round 24 found them in live
 * chat and in video titles.
 *
 * Set up before androidx.startup's own emoji set-up, which then finds this one and only loads it,
 * 500 ms after the first screen comes up (so the load strategy is manual, as its own is).
 */
internal object OsEmoji {
    fun init(base: Context) {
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
        // (loaded by itself too, a moment after the start, should androidx.startup's own load never
        // come: run 665 logged neither loaded nor failed 12 s after the music tab's fresh start)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching {
                val e = EmojiCompat.get()
                val state = e.loadState
                if (state == EmojiCompat.LOAD_STATE_DEFAULT || state == EmojiCompat.LOAD_STATE_FAILED) {
                    Log.i("NeonEmoji", "bundled emoji font: loading (state was $state)")
                    e.load()
                }
            }.onFailure { Log.w("NeonEmoji", "bundled emoji font could not be loaded", it) }
        }, 1_500L)
    }
}
