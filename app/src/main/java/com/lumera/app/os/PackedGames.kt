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

    /** Whether a console said for a .7z (one of [ConsoleFolders]' names) is one RetroArch can play packed. */
    fun playsPacked(folder: String?): Boolean = folder != null && folder in CARTRIDGES

}
