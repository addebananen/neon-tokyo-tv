package com.lumera.app.os

/**
 * Neon Tokyo OS: a classic game put where RetroArch can read it (plain Kotlin, no Android:
 * [RetroLibrary] runs the script as root).
 *
 * RetroArch from the Play Store has no storage permission at all (its store build removes
 * READ/WRITE/MANAGE_EXTERNAL_STORAGE from its manifest; it reaches shared storage only through
 * folders picked in its own menu), so a game kept in "Download/Neon Tokyo Games" is a file it
 * can't open by its path, and neither is the OS's settings file beside it. So before a game
 * starts, the box copies it (once; again only when it changed) into RetroArch's own data, where
 * its cores already are ([RetroCoreList.ownFolder]): the game, the files a disc's sheet names
 * (.cue/.gdi/.m3u), the BIOS files, the settings, and the folder RetroArch saves into, all owned
 * by RetroArch and labelled as its own. A copy not played for 30 days goes; the saves stay.
 */
object RetroStage {
    /** RetroArch's own folder the OS keeps its games, settings and saves in. */
    fun dir(pkg: String): String = "/data/data/$pkg/neon"

    /** Where a game of [console] called [file] is put for RetroArch. */
    fun gamePath(pkg: String, console: String, file: String): String = "${dir(pkg)}/games/${folderOf(console)}/$file"

    /** The saves' and save states' folder RetroArch is given. */
    fun saves(pkg: String): String = "${dir(pkg)}/saves"

    /** The BIOS folder RetroArch is given (its "system" folder). */
    fun system(pkg: String): String = "${dir(pkg)}/system"

    /** The OS's settings file for RetroArch. */
    fun settings(pkg: String): String = "${dir(pkg)}/neon-retroarch.cfg"

    /** A console's name as a folder ("GB Color" → "GB_Color"). */
    fun folderOf(console: String): String = console.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")

    /** Games whose file is a sheet that names other files beside it: those come along. */
    private val SHEETS = setOf("cue", "gdi", "m3u", "ccd", "mds")

    /** Whether [path] is a disc's sheet (its tracks, or a game's discs, are files of their own). */
    fun isSheet(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in SHEETS

    /**
     * Shared storage as root sees it underneath (no FUSE view in between): "/storage/emulated/0/…"
     * is "/data/media/0/…".
     */
    fun lower(path: String): String = when {
        path.startsWith("/storage/emulated/0/") -> "/data/media/0/" + path.removePrefix("/storage/emulated/0/")
        path.startsWith("/sdcard/") -> "/data/media/0/" + path.removePrefix("/sdcard/")
        else -> path
    }

    /**
     * The script, as root, that puts [game] (a path in shared storage) of [console] in RetroArch
     * [pkg]'s own data with the BIOS files from [bios] and the settings [settingsText], owned and
     * labelled as RetroArch's own. It says "staged" at the end when the game is in place, else
     * "failed": always a word, so a failed step never reads as root refused.
     */
    fun script(pkg: String, console: String, game: String, bios: String, settingsText: String): String {
        val data = quote("/data/data/$pkg")
        val n = quote(dir(pkg))
        val into = quote("${dir(pkg)}/games/${folderOf(console)}")
        val src = lower(game)
        val target = quote(gamePath(pkg, console, src.substringAfterLast('/')))
        // the game itself, or a disc's sheet with every file in its folder whose name starts as
        // the sheet's does ("Game (USA).cue" brings "Game (USA).bin" and "Game (USA) (Track 2).bin")
        val files = if (isSheet(src)) quote(src.substringBeforeLast('.')) + "*" else quote(src)
        val settings64 = java.util.Base64.getEncoder().encodeToString(settingsText.toByteArray())
        return buildString {
            append("u=\$(stat -c %u $data); c=\$(ls -Zd $data | awk '{print \$1}'); ")
            append("mkdir -p $into $n/saves $n/system; ")
            // (copied when missing or changed in size; touched each time it plays, for the clean-up)
            append("for f in $files; do [ -f \"\$f\" ] || continue; t=$into/\$(basename \"\$f\"); ")
            append("if [ ! -f \"\$t\" ] || [ \"\$(stat -c %s \"\$f\")\" != \"\$(stat -c %s \"\$t\")\" ]; then cp \"\$f\" \"\$t.neon\" && mv \"\$t.neon\" \"\$t\"; fi; ")
            append("touch \"\$t\"; done; ")
            append("for f in ${quote(lower(bios))}/*; do [ -f \"\$f\" ] || continue; t=$n/system/\$(basename \"\$f\"); ")
            append("if [ ! -f \"\$t\" ] || [ \"\$(stat -c %s \"\$f\")\" != \"\$(stat -c %s \"\$t\")\" ]; then cp \"\$f\" \"\$t\"; fi; done; ")
            append("echo '$settings64' | base64 -d > ${quote(settings(pkg))}.neon && mv ${quote(settings(pkg))}.neon ${quote(settings(pkg))}; ")
            append("chown -R \$u:\$u $n; chmod -R u+rwX,go-rwx $n; ")
            append("chcon -R \"\$c\" $n 2>/dev/null || restorecon -R $n 2>/dev/null; ")
            // (a copy not played for 30 days goes; the saves stay)
            append("find $n/games -type f -mtime +30 -delete 2>/dev/null; ")
            append("if [ -f $target ]; then echo staged; else echo failed; fi")
        }
    }

    /** [s] in single quotes for the shell. */
    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
