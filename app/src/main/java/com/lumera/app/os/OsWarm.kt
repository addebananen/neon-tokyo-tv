package com.lumera.app.os

import android.content.Context
import java.io.File
import kotlin.concurrent.thread

/**
 * Neon Tokyo OS: the app's settings files read into memory on one background thread as the
 * process starts, so Home's first frame finds them loaded rather than reading each one from flash
 * on the main thread (a few ms each with a cold page cache at boot, a dozen of them before Home's
 * first frame). Small files only, all begun at once; nothing is changed. Then the
 * OS's interface sounds are loaded.
 */
internal object OsWarm {
    private const val MAX_BYTES = 64 * 1024L
    private const val MAX_FILES = 80

    fun start(app: Context) {
        if (!NeonOs.active) return
        thread(name = "neon-prefs-warm", isDaemon = true) {
            runCatching {
                val files = File(app.dataDir, "shared_prefs").listFiles().orEmpty()
                    .filter { it.name.endsWith(".xml") && it.length() in 1..MAX_BYTES }
                    .sortedByDescending { it.lastModified() }
                    .take(MAX_FILES)
                // Every file's read begun at once (Android reads each on a thread of its own as
                // it is first named), then waited for: one after another, Home's own files came
                // late in the list and its main thread reached them first, 40 kinds of disk read
                // a CI run (the speed critic, round 7)
                val begun = files.map { f -> runCatching { app.getSharedPreferences(f.name.removeSuffix(".xml"), Context.MODE_PRIVATE) }.getOrNull() }
                begun.forEach { p -> runCatching { p?.all } }
            }
            // Then the OS's interface sounds (some twenty asset files opened), which Home otherwise
            // opened on its main thread just after its first frame
            runCatching { OsSounds.init(app) }
        }
    }
}
