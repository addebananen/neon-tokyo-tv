package com.lumera.app.os

/**
 * Neon Tokyo OS: games packed as .7z, as many collections keep their cartridges (plain Kotlin,
 * no Android: [GameDrop] and the phone's page use it). A .7z's list of files is packed at its end,
 * so the box can't look inside it as it does a zip; RetroArch opens one itself, though, so the box
 * keeps it as it is once its console is said: by the folder it was sent from ("SNES/", "roms/
 * megadrive/", RetroArch's own "Nintendo - Super Nintendo Entertainment System/"), else by the
 * player choosing on the page (function critic 8: every .7z was refused).
 */
object PackedGames {
    /** The ending of a packed game kept as it is. */
    const val ENDING = "7z"

    /** 7-Zip's mark, the file's first six bytes. */
    private val MARK = byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)

    fun packed(name: String): Boolean = name.substringAfterLast('.', "").equals(ENDING, ignoreCase = true)

    /** Whether [head] (a file's first bytes) is a 7-Zip archive's. */
    fun isSevenZip(head: ByteArray): Boolean = head.size >= MARK.size && MARK.indices.all { head[it] == MARK[it] }

    /**
     * The consoles a .7z can hold for RetroArch to open: cartridges, a file each. A disc of
     * several files (PlayStation), a disc of gigabytes unpacked at every start (PSP), and
     * Dolphin's discs (Dolphin opens no archive) are to be unpacked first.
     */
    val CARTRIDGES: List<String> = listOf(
        "NES", "Famicom Disk", "SNES", "N64", "Game Boy", "Game Boy Color", "GBA", "DS", "Virtual Boy",
        "Mega Drive", "Master System", "Game Gear", "32X", "PC Engine", "Neo Geo Pocket",
        "Atari 2600", "Atari 7800", "Lynx", "WonderSwan", "WonderSwan Color", "Arcade"
    )

    /** The box's folder for a console said by a folder's name or a word, any spelling below; null if none. */
    fun folderFor(word: String?): String? {
        val w = key(word ?: return null)
        if (w.isEmpty()) return null
        return WORDS[w]
    }

    /** The console said by the folders of [path] ("roms/snes/Mario.7z"), the nearest folder first; null if none. */
    fun folderIn(path: String?): String? {
        val parts = path?.replace('\\', '/')?.split('/')?.filter { it.isNotBlank() } ?: return null
        return parts.dropLast(1).asReversed().firstNotNullOfOrNull { folderFor(it) }
    }

    /** Whether a console said for a .7z is one RetroArch can play packed. */
    fun playsPacked(folder: String?): Boolean = folder != null && folder in CARTRIDGES

    private fun key(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /** Every way a console is named in folders: the box's own, RetroArch's (libretro's database names), front ends' short ones. */
    private val WORDS: Map<String, String> = buildMap {
        fun say(folder: String, vararg words: String) {
            put(key(folder), folder)
            for (w in words) put(key(w), folder)
        }
        say("NES", "Nintendo - Nintendo Entertainment System", "Nintendo Entertainment System", "famicom", "fc", "nes")
        say("Famicom Disk", "Nintendo - Family Computer Disk System", "fds", "Famicom Disk System")
        say("SNES", "Nintendo - Super Nintendo Entertainment System", "Super Nintendo", "Super Famicom", "sfc", "snes")
        say("N64", "Nintendo - Nintendo 64", "Nintendo 64", "n64")
        say("Game Boy", "Nintendo - Game Boy", "gb", "gameboy")
        say("Game Boy Color", "Nintendo - Game Boy Color", "gbc", "GB Color")
        say("GBA", "Nintendo - Game Boy Advance", "Game Boy Advance", "gba")
        say("DS", "Nintendo - Nintendo DS", "Nintendo DS", "nds")
        say("Virtual Boy", "Nintendo - Virtual Boy", "vb", "virtualboy")
        say("GameCube", "Nintendo - GameCube", "gc", "ngc", "gamecube")
        say("Wii", "Nintendo - Wii", "wii")
        say("Mega Drive", "Sega - Mega Drive - Genesis", "megadrive", "genesis", "md", "Sega Genesis", "Sega Mega Drive")
        say("Master System", "Sega - Master System - Mark III", "mastersystem", "sms")
        say("Game Gear", "Sega - Game Gear", "gamegear", "gg")
        say("32X", "Sega - 32X", "sega32x")
        say("PlayStation", "Sony - PlayStation", "psx", "ps1", "playstation")
        say("PSP", "Sony - PlayStation Portable", "PlayStation Portable", "psp")
        say("PC Engine", "NEC - PC Engine - TurboGrafx 16", "pcengine", "pce", "tg16", "TurboGrafx 16", "TurboGrafx-16")
        say("Neo Geo Pocket", "SNK - Neo Geo Pocket Color", "SNK - Neo Geo Pocket", "ngp", "ngpc", "Neo Geo Pocket Color")
        say("Atari 2600", "Atari - 2600", "atari2600", "a2600")
        say("Atari 7800", "Atari - 7800", "atari7800", "a7800")
        say("Lynx", "Atari - Lynx", "atarilynx", "lynx")
        say("WonderSwan", "Bandai - WonderSwan", "ws", "wonderswan")
        say("WonderSwan Color", "Bandai - WonderSwan Color", "wsc", "wonderswancolor")
        say("Arcade", "FBNeo - Arcade Games", "mame", "fbneo", "fba", "arcade")
    }
}
