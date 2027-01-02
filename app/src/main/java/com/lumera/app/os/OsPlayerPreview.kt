package com.lumera.app.os

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Neon Tokyo OS test hook (the CI's player pass, `--ez nt_preview true` with `nt_play`): the
 * film shows the player's moments a loose test file never has, a Skip intro pill early on and
 * the Up next card after, so they can be looked at. Nothing is skipped or played by them.
 */
object OsPlayerPreview {
    var on by mutableStateOf(false)

    /**
     * The test file the OS's measuring tools asked the player for (nt_play): served from the
     * machine itself (localhost), it gets its seek pictures as any film from a server does, which
     * other local sources (a torrent engine's one connection) don't.
     */
    @Volatile var testFile: String? = null

    /**
     * `--el nt_resume_at <ms>` with nt_play: the test file starts there as a title picked up again
     * would, so the CI sees the player's Start over (a loose file keeps no progress of its own).
     */
    @Volatile var resumeAtMs: Long = 0L

    /**
     * `--ez nt_still true` with nt_play: the test file stands in for the third episode in a row
     * that followed on by itself, and asks "Still watching?" a moment after it starts.
     */
    @Volatile var stillWatching: Boolean = false

    /** `--ez nt_runup true` with nt_resume_at: as left there five days ago, so it takes its run-up. */
    @Volatile var runUp: Boolean = false

    /** `--el nt_interval <ms>`: how long a pause stands before it is an interval, for a walk that can't sit one out. */
    @Volatile var intervalMs: Long = 0L
}
