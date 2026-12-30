package com.lumera.app.os

/**
 * Neon Tokyo OS: the console a folder's name says (plain Kotlin, no Android). Games come in folders
 * named every way: the box's own ("SNES", "Mega Drive"), RetroArch's and libretro's database names
 * ("Nintendo - Super Nintendo Entertainment System"), and the short ones front ends use ("snes",
 * "megadrive", "gbc", "nds", "gc"). Each is the box's own folder name here.
 */
object ConsoleFolders {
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

    private fun key(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /** Every way a console is named in folders: the box's own, RetroArch's (libretro's database names), front ends' short ones. */
    private val WORDS: Map<String, String> = buildMap {
        fun say(folder: String, vararg words: String) {
            put(key(folder), folder)
            for (w in words) put(key(w), folder)
        }
        say("NES", "Nintendo - Nintendo Entertainment System", "Nintendo Entertainment System", "famicom", "fc", "nes")
        say("Famicom Disk", "Nintendo - Family Computer Disk System", "fds", "Famicom Disk System", "famicomdisk")
        say("SNES", "Nintendo - Super Nintendo Entertainment System", "Super Nintendo", "Super Famicom", "sfc", "snes", "supernes")
        say("N64", "Nintendo - Nintendo 64", "Nintendo 64", "n64")
        say("Game Boy", "Nintendo - Game Boy", "gb", "gameboy")
        say("Game Boy Color", "Nintendo - Game Boy Color", "gbc", "GB Color")
        say("GBA", "Nintendo - Game Boy Advance", "Game Boy Advance", "gba")
        say("DS", "Nintendo - Nintendo DS", "Nintendo DS", "nds", "ds")
        say("Virtual Boy", "Nintendo - Virtual Boy", "vb", "virtualboy")
        say("GameCube", "Nintendo - GameCube", "gc", "ngc", "gcn", "gamecube")
        say("Wii", "Nintendo - Wii", "wii")
        say("Mega Drive", "Sega - Mega Drive - Genesis", "megadrive", "genesis", "md", "Sega Genesis", "Sega Mega Drive")
        say("Master System", "Sega - Master System - Mark III", "mastersystem", "sms")
        say("Game Gear", "Sega - Game Gear", "gamegear", "gg")
        say("32X", "Sega - 32X", "sega32x")
        say("Mega-CD", "Sega - Mega-CD - Sega CD", "megacd", "segacd", "Sega CD", "Sega Mega-CD", "mcd")
        say("Saturn", "Sega - Saturn", "segasaturn", "Sega Saturn")
        say("Dreamcast", "Sega - Dreamcast", "dc", "Sega Dreamcast")
        say("PlayStation", "Sony - PlayStation", "psx", "ps1", "playstation")
        say("PSP", "Sony - PlayStation Portable", "PlayStation Portable", "psp")
        say("PC Engine", "NEC - PC Engine - TurboGrafx 16", "pcengine", "pce", "tg16", "TurboGrafx 16", "TurboGrafx-16", "turbografx")
        say("Neo Geo Pocket", "SNK - Neo Geo Pocket Color", "SNK - Neo Geo Pocket", "ngp", "ngpc", "Neo Geo Pocket Color")
        say("Atari 2600", "Atari - 2600", "atari2600", "a2600", "2600")
        say("Atari 7800", "Atari - 7800", "atari7800", "a7800", "7800")
        say("Lynx", "Atari - Lynx", "atarilynx", "lynx")
        say("WonderSwan", "Bandai - WonderSwan", "ws", "wonderswan")
        say("WonderSwan Color", "Bandai - WonderSwan Color", "wsc", "wonderswancolor")
        say("Arcade", "FBNeo - Arcade Games", "mame", "fbneo", "fba", "arcade", "neogeo")
    }
}
