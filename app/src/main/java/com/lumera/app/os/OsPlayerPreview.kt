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
}
