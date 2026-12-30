package com.lumera.app.os

/**
 * The player (libretro core) Neon Tokyo OS fetches for each console when RetroArch has none for it,
 * where it comes from, and how it is put in RetroArch's own folder (plain Kotlin, no Android:
 * [RetroCores] does the fetching). RetroArch from the Play Store comes without them, and its own
 * menu is where they would otherwise be found one by one; the box gets the one a console needs.
 */
object RetroCoreList {
    /**
     * Each console's player, by libretro's own name: the accurate one where the box runs it at full
     * speed with a frame to spare for run-ahead, the fast one where it doesn't (pcsx_rearmed's ARM
     * recompiler for the PlayStation, the GLES 3 build of Mupen64Plus-Next for the N64).
     */
    val FETCH = mapOf(
        // (FCEUmm: light enough to run twice over for run-ahead on the box's cores, Mesen isn't)
        "NES" to "fceumm",
        "Famicom Disk" to "fceumm",
        "SNES" to "snes9x",
        "N64" to "mupen64plus_next_gles3",
        "Game Boy" to "gambatte",
        "GB Color" to "gambatte",
        "GBA" to "mgba",
        "DS" to "melonds",
        "Mega Drive" to "genesis_plus_gx",
        "Master System" to "genesis_plus_gx",
        "Game Gear" to "genesis_plus_gx",
        "Mega-CD" to "genesis_plus_gx",
        "PlayStation" to "pcsx_rearmed",
        "PC Engine" to "mednafen_pce_fast",
        "Arcade" to "fbneo",
        "Neo Geo" to "fbneo",
        "Dreamcast" to "flycast",
        "Saturn" to "yabasanshiro",
        "Atari 2600" to "stella",
        "Atari 7800" to "prosystem",
        "Lynx" to "handy",
        "Virtual Boy" to "mednafen_vb",
        "32X" to "picodrive",
        "PSP" to "ppsspp",
        "Neo Geo Pocket" to "mednafen_ngp",
        "WonderSwan" to "mednafen_wswan",
        "DOS" to "dosbox_pure"
    )

    /** The player the box fetches for [console] ("SNES"), or null where it fetches none. */
    fun forConsole(console: String): String? = FETCH[console]

    /** A core's file as RetroArch's Android build names it. */
    fun fileName(core: String) = "${core}_libretro_android.so"

    /** Where libretro's build server keeps [core] for [abi] ("arm64-v8a"), zipped. */
    fun url(abi: String, core: String) = "https://buildbot.libretro.com/nightly/android/latest/$abi/${fileName(core)}.zip"

    /** The ABI of the cores a RetroArch [pkg] loads (its 32-bit build takes 32-bit cores). */
    fun abiFor(pkg: String, deviceAbis: List<String>): String = when {
        pkg.endsWith(".ra32") -> if ("x86" in deviceAbis && "armeabi-v7a" !in deviceAbis) "x86" else "armeabi-v7a"
        "arm64-v8a" in deviceAbis -> "arm64-v8a"
        "x86_64" in deviceAbis -> "x86_64"
        else -> deviceAbis.firstOrNull() ?: "arm64-v8a"
    }

    /**
     * Whether core file [file] ("mupen64plus_next_gles3_libretro_android.so") is a build of [want]
     * ("mupen64plus_next"): its own name, or a GLES build of it.
     */
    fun isBuildOf(file: String, want: String): Boolean =
        file.startsWith(want + "_libretro") || file.startsWith(want + "_gles3_libretro") || file.startsWith(want + "_gles2_libretro")

    /** The folder in RetroArch [pkg]'s own data the box puts the players it fetched in (RetroArch's own updater never touches it). */
    fun ownFolder(pkg: String) = "/data/data/$pkg/neon-cores"

    /**
     * The shell script that puts [src] (the unzipped core, in the OS's cache) into [dir] in
     * RetroArch [pkg]'s data as [file], RetroArch's own and labelled as its data is, so RetroArch
     * may load it. The one it takes the place of is kept beside it ([keptName]), when it is another
     * build: libretro's newest is a nightly one, and may be worse. Ends by saying "installed", and
     * "kept" before it where there was one to keep.
     */
    fun installScript(pkg: String, dir: String, src: String, file: String): String {
        val data = quote("/data/data/$pkg")
        val d = quote(dir)
        val to = quote("$dir/$file")
        val kept = quote("$dir/${keptName(file)}")
        return buildString {
            append("u=\$(stat -c %u $data); c=\$(ls -Zd $data | awk '{print \$1}'); ")
            append("[ -d $d ] || { mkdir -p $d && chown \$u:\$u $d && chmod 700 $d; chcon \"\$c\" $d 2>/dev/null; }; ")
            // (the same build fetched again is no reason to forget the one before it)
            append("if [ -f $to ] && ! cmp -s ${quote(src)} $to; then cp -p $to $kept && chown \$u:\$u $kept && { chcon \"\$c\" $kept 2>/dev/null; echo kept; }; fi; ")
            append("cp ${quote(src)} $to.neon && mv $to.neon $to && chown \$u:\$u $to && chmod 600 $to && ")
            // (always a word at the end: a failed step must never read as root refused, [RootShell])
            append("{ chcon \"\$c\" $to 2>/dev/null || restorecon $to 2>/dev/null; true; } && echo installed || echo failed")
        }
    }

    /** The player before [file]'s newest, beside it: a name no list of cores takes for one. */
    fun keptName(file: String) = "before-$file.kept"

    /**
     * The shell script that puts the player kept beside [file] in [dir] (in RetroArch [pkg]'s data)
     * back in its place, the two changing places. Owned and labelled again as RetroArch's: without
     * its label RetroArch isn't let to open it (function critic 14). Says "back".
     */
    fun backScript(pkg: String, dir: String, file: String): String {
        val data = quote("/data/data/$pkg")
        val now = quote("$dir/$file")
        val kept = quote("$dir/${keptName(file)}")
        return "u=\$(stat -c %u $data); c=\$(ls -Zd $data | awk '{print \$1}'); " +
            "if [ -f $kept ]; then mv $now $now.neon; mv $kept $now && { mv $now.neon $kept; " +
            "chown \$u:\$u $now $kept; chmod 600 $now $kept; chcon \"\$c\" $now $kept 2>/dev/null || restorecon $now $kept 2>/dev/null; echo back; } || { mv $now.neon $now; echo no; }; else echo no; fi"
    }

    /** [s] in single quotes for the shell. */
    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
