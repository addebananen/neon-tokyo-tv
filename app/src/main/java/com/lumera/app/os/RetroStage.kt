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

    /** Where every console's saves and save states are, each console's in a folder of its own. */
    fun saves(pkg: String): String = "${dir(pkg)}/saves"

    /**
     * The saves' folder RetroArch is given for a game of [console]: the console's own, as its games'
     * is ("Tetris.nes" and "Tetris.gb" shared one battery save and one "where you left it", each
     * overwriting the other's; function critic 14).
     */
    fun saves(pkg: String, console: String): String = "${saves(pkg)}/${folderOf(console)}"

    /** The BIOS folder RetroArch is given (its "system" folder). */
    fun system(pkg: String): String = "${dir(pkg)}/system"

    /** The OS's settings file for RetroArch. */
    fun settings(pkg: String): String = "${dir(pkg)}/neon-retroarch.cfg"

    /** The one file of every core's options RetroArch is given. */
    fun coreOptions(pkg: String): String = "${dir(pkg)}/core-options.cfg"

    /**
     * What each core starts with on a TV, where its own default is for a phone or a PC: a DS's two
     * screens side by side and its touch screen worked with the right stick (a pad has no
     * touch), an N64 drawn at 960p, a Game Boy game in the colours a Game Boy Color gives it.
     * Each is added only where the file has no value for it yet, so a choice made in RetroArch's
     * menu stays.
     */
    val CORE_OPTIONS = listOf(
        "melonds_screen_layout" to "Left/Right",
        "melonds_touch_mode" to "Joystick",
        "mupen64plus-43screensize" to "1280x960",
        "mupen64plus-aspect" to "4:3",
        "gambatte_gb_colorization" to "auto"
    )

    /**
     * The script lines that keep a copy of the saves in [backup] (beside the games, out of
     * RetroArch's data, so a RetroArch cleared or put back loses none), each console's in a folder
     * of its own as RetroArch has them, and, with [restore], put back from it any save RetroArch's
     * own folder lacks. Newer files win; the copy is owned and labelled as its folder. Nothing
     * where the backup folder isn't there yet.
     *
     * A good copy is never written over by a save a power cut left half written ([RetroVault]): as the
     * game is next made ready that one is taken from the copy instead. And each new memory of a game is
     * kept day by day beside the copy.
     */
    fun savesSync(pkg: String, backup: String, restore: Boolean): String = buildString {
        append("N=${quote(saves(pkg))}; B=${quote(lower(backup))}; ")
        append("if [ -d \"\$B\" ] && [ -d \"\$N\" ]; then bo=\$(stat -c %u:%g \"\$B\"); bc=\$(ls -Zd \"\$B\" | awk '{print \$1}'); ")
        append(RetroVault.FUNCTIONS)
        if (restore) {
            append("for f in \"\$B\"/*/*; do [ -f \"\$f\" ] || continue; case \"\$f\" in *.txt) continue;; esac; r=\"\${f#\"\$B\"/}\"; ")
            append("mkdir -p \"\$N/\${r%/*}\"; [ -f \"\$N/\$r\" ] || cp -p \"\$f\" \"\$N/\$r\"; done; ")
        }
        append("for f in \"\$N\"/*/*; do [ -f \"\$f\" ] || continue; r=\"\${f#\"\$N\"/}\"; t=\"\$B/\$r\"; d=\"\$B/\${r%/*}\"; ")
        append("[ -d \"\$d\" ] || { mkdir \"\$d\" && chown \"\$bo\" \"\$d\" && chmod 770 \"\$d\"; chcon \"\$bc\" \"\$d\" 2>/dev/null; }; ")
        append("if [ ! -f \"\$t\" ] || [ \"\$f\" -nt \"\$t\" ]; then if [ -s \"\$t\" ] && bad \"\$f\" && ! bad \"\$t\"; then ")
        if (restore) {
            // (the moment it was left at, cut off: the copy's is older than what the game itself has saved
            // since, and would take that back with it: it stands among the places before, and the game opens at its title)
            append("q=\"\${f%.state.auto}\"; if [ \"\$q\" != \"\$f\" ] && [ \"\$q.srm\" -nt \"\$t\" ]; then [ -e \"\$q.state.was\" ] || cp -p \"\$t\" \"\$q.state.was\"; rm -f \"\$f\" \"\$f.png\" \"\$t\" \"\$t.png\"; else cp -p \"\$t\" \"\$f\"; fi; echo \"healed \$r\"; ")
        }
        append("continue; fi; if mem \"\$f\"; then x=\"\${f##*/}\"; [ ! -s \"\$t\" ] || [ -d \"\$d/${RetroVault.FOLDER}/\${x%.*}\" ] || kept \"\$t\" \"\$d\" \"\${f%/*}\"; bad \"\$f\" || kept \"\$f\" \"\$d\" \"\${f%/*}\"; fi; ")
        append("cp -p \"\$f\" \"\$t\" && chown \"\$bo\" \"\$t\" && chmod 660 \"\$t\"; chcon \"\$bc\" \"\$t\" 2>/dev/null; fi; done; fi; ")
    }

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
    /**
     * The script, as root, that puts only the settings [settingsText] in RetroArch [pkg]'s own data
     * (with its saves and system folders), owned and labelled as RetroArch's: for a game RetroArch
     * reads itself (its own playlist, a folder picked in its menu), so the box's keys still hold
     * where the Play Store's RetroArch can't read the Download folder; function critic 5.
     * Says "set" or "failed".
     */
    fun settingsScript(pkg: String, console: String, settingsText: String, picture: RetroPicture.Look = RetroPicture.Look.Sharp): String {
        val data = quote("/data/data/$pkg")
        val n = quote(dir(pkg))
        val b64 = java.util.Base64.getEncoder().encodeToString(settingsText.toByteArray())
        val f = quote(settings(pkg))
        return "u=\$(stat -c %u $data); c=\$(ls -Zd $data | awk '{print \$1}'); mkdir -p ${quote(saves(pkg, console))} $n/system; " +
            "echo '$b64' | base64 -d > $f.neon && mv $f.neon $f; " + RetroPicture.script(dir(pkg), picture) +
            "chown -R \$u:\$u $n; chmod -R u+rwX,go-rwx $n; chcon -R \"\$c\" $n 2>/dev/null || restorecon -R $n 2>/dev/null; " +
            "if [ -f $f ]; then echo set; else echo failed; fi"
    }

    fun script(pkg: String, console: String, game: String, bios: String, settingsText: String, backup: String? = null, named: Set<String> = emptySet(), picture: RetroPicture.Look = RetroPicture.Look.Sharp): String {
        val data = quote("/data/data/$pkg")
        val n = quote(dir(pkg))
        val into = quote("${dir(pkg)}/games/${folderOf(console)}")
        val src = lower(game)
        val target = quote(gamePath(pkg, console, src.substringAfterLast('/')))
        // the game itself, or a disc's sheet with every file in its folder whose name starts as
        // the sheet's does ("Game (USA).cue" brings "Game (USA).bin" and "Game (USA) (Track 2).bin")
        // (and every file the sheet names in its own folder, whatever it is called: a .cue's
        // "track01.bin", an .m3u's discs; function critic 6)
        val folder = src.substringBeforeLast('/')
        val names = named.filter { it.isNotBlank() && '/' !in it }
        val files = if (isSheet(src)) (listOf(quote(src.substringBeforeLast('.')) + "*") + names.map { quote("$folder/$it") }).joinToString(" ") else quote(src)
        // (only the sheet's own: "Mario.cue" never brings "Mario Kart 64.z64" along, function critic 5)
        val b = src.substringAfterLast('/').substringBeforeLast('.')
        val alsoNamed = names.joinToString("") { "|" + quote(it) }
        val own = if (isSheet(src)) "case \"\$(basename \"\$f\")\" in ${quote(b)}.*|${quote("$b (Track ")}*|${quote("$b (Disc ")}*$alsoNamed) ;; *) continue;; esac; " else ""
        val settings64 = java.util.Base64.getEncoder().encodeToString(settingsText.toByteArray())
        return buildString {
            append("u=\$(stat -c %u $data); c=\$(ls -Zd $data | awk '{print \$1}'); ")
            // (RetroArch passes over a saves' folder that isn't there as it starts)
            append("mkdir -p $into ${quote(saves(pkg, console))} $n/system; ")
            // (copied when missing or changed in size; touched each time it plays, for the clean-up)
            append("for f in $files; do [ -f \"\$f\" ] || continue; $own t=$into/\$(basename \"\$f\"); ")
            // (or newer than the copy: a hack patched to the same size; function critic 6)
            append("if [ ! -f \"\$t\" ] || [ \"\$f\" -nt \"\$t\" ] || [ \"\$(stat -c %s \"\$f\")\" != \"\$(stat -c %s \"\$t\")\" ]; then cp \"\$f\" \"\$t.neon\" && mv \"\$t.neon\" \"\$t\"; fi; ")
            append("touch \"\$t\"; done; ")
            append("for f in ${quote(lower(bios))}/*; do [ -f \"\$f\" ] || continue; t=$n/system/\$(basename \"\$f\"); ")
            append("if [ ! -f \"\$t\" ] || [ \"\$(stat -c %s \"\$f\")\" != \"\$(stat -c %s \"\$t\")\" ]; then cp \"\$f\" \"\$t\"; fi; done; ")
            append("echo '$settings64' | base64 -d > ${quote(settings(pkg))}.neon && mv ${quote(settings(pkg))}.neon ${quote(settings(pkg))}; ")
            // (each core option the box starts with, where the file has none for it yet)
            val o = quote(coreOptions(pkg))
            append("touch $o; ")
            for ((key, value) in CORE_OPTIONS) append("grep -q ${quote("^$key ")} $o || echo ${quote("$key = \"$value\"")} >> $o; ")
            // (saves put back from the copy beside the games where RetroArch's folder lacks them, and copied there)
            if (backup != null) append(savesSync(pkg, backup, restore = true))
            // (the game's picture look, or none, [RetroPicture])
            append(RetroPicture.script(dir(pkg), picture))
            append("chown -R \$u:\$u $n; chmod -R u+rwX,go-rwx $n; ")
            append("chcon -R \"\$c\" $n 2>/dev/null || restorecon -R $n 2>/dev/null; ")
            // (a copy not played for 30 days goes; the saves stay)
            append("find $n/games -type f -mtime +30 -delete 2>/dev/null; ")
            // (every file the sheet names there, or RetroArch fails on its own screen: said here)
            val need = names.joinToString(" ") { quote("${dir(pkg)}/games/${folderOf(console)}/$it") }
            if (names.isNotEmpty()) append("m=0; for t in $need; do [ -f \"\$t\" ] || m=1; done; [ \"\$m\" = 0 ] || rm -f $target; ")
            append("if [ -f $target ]; then echo staged; else echo failed; fi")
        }
    }

    /** [s] in single quotes for the shell. */
    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
