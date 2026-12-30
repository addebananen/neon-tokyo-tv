package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameDropTest {
    private fun folder(name: String, head: ByteArray? = null) = GameDrop.kindOf(name, head)?.folder

    @Test
    fun cartridgesAreToldByTheirEnding() {
        assertEquals("SNES", folder("Super Mario World (USA).sfc"))
        assertEquals("NES", folder("Zelda.NES"))
        assertEquals("GBA", folder("Pokemon Emerald.gba"))
        assertEquals("N64", folder("Mario Kart 64 (USA).z64"))
        assertEquals("Mega Drive", folder("Sonic.md"))
        assertEquals("PSP", folder("Lumines.cso"))
        assertEquals("WonderSwan", folder("Gunpey (Japan).ws"))
        assertEquals("WonderSwan Color", folder("Final Fantasy (Japan).wsc"))
    }

    @Test
    fun aZipIsWhatItsFirstFileIs() {
        val head = zipHead("Metroid Fusion (USA).gba")
        assertEquals("GBA", folder("Metroid Fusion (USA).zip", head))
        // a zip of chips is an arcade board
        assertEquals("Arcade", folder("sf2.zip", zipHead("sf2-30a.11e")))
    }

    @Test
    fun startUpFilesGoToBios() {
        assertEquals("BIOS", folder("scph5501.bin"))
        assertEquals("BIOS", folder("SCPH1001.BIN"))
        assertEquals("BIOS", folder("gba_bios.bin"))
    }

    @Test
    fun discsAreToldByTheirOwnName() {
        val psp = ByteArray(0x8010).also { "PSP GAME".toByteArray().copyInto(it, 0x8008) }
        assertEquals("PSP", folder("Game.iso", psp))
        val cd = ByteArray(2352).also { it.fill(0xFF.toByte(), 1, 11) }
        assertEquals("PlayStation", folder("Game (Track 1).bin", cd))
        val sega = ByteArray(0x200).also { "SEGA".toByteArray().copyInto(it, 0x100) }
        assertEquals("Mega Drive", folder("Sonic.bin", sega))
        assertEquals("PlayStation", folder("Game.cue"))
        // (a disc's audio track has no data header: its name keeps it with its disc)
        assertEquals("PlayStation", folder("Game (Track 2).bin", ByteArray(2352)))
        assertEquals("Mega Drive", folder("Streets of Rage 2.bin", ByteArray(0x200)))
    }

    @Test
    fun gameCubeAndWiiDiscsAreToldApart() {
        fun be(at: Int, v: Long, size: Int = at + 4) = ByteArray(size).also {
            it[at] = (v shr 24).toByte(); it[at + 1] = (v shr 16).toByte(); it[at + 2] = (v shr 8).toByte(); it[at + 3] = v.toByte()
        }
        assertEquals("GameCube", folder("Wind Waker.iso", be(0x1C, 0xC2339F3DL)))
        assertEquals("Wii", folder("Mario Galaxy.iso", be(0x18, 0x5D1C9EA3L)))
        assertEquals("Wii", folder("Mario Kart Wii.wbfs"))
        // Dolphin's packed discs say which in their header
        assertEquals("Wii", folder("Mario Galaxy.rvz", be(0x48, 2)))
        assertEquals("GameCube", folder("Wind Waker.rvz", be(0x48, 1)))
        assertEquals("GameCube", folder("Wind Waker.rvz"))
        val gcz = ByteArray(8).also { it[4] = 1 }
        assertEquals("Wii", folder("Game.gcz", gcz))
        assertEquals("GameCube", folder("Game.gcz", ByteArray(8)))
        assertEquals("Wii", folder("Game.ciso", be(0x8018, 0x5D1C9EA3L)))
        // a WiiWare package, never Doom's
        val wad = be(0, 0x20, 8).also { it[4] = 'I'.code.toByte(); it[5] = 's'.code.toByte() }
        assertEquals("Wii", folder("Channel.wad", wad))
        assertNull(folder("doom.wad", "IWAD....".toByteArray()))
    }

    @Test
    fun aBiosIsNamedByWhatItIsFor() {
        assertEquals("PlayStation BIOS (SCPH-5501)", GameDrop.biosName("scph5501.bin"))
        assertEquals("Game Boy Advance BIOS", GameDrop.biosName("gba_bios.bin"))
        assertNull(GameDrop.biosName("Super Mario World.sfc"))
    }

    @Test
    fun otherFilesAreLeftOut() {
        assertNull(folder("notes.txt"))
        assertNull(folder("cover.jpg"))
    }

    @Test
    fun namesAreKeptSafe() {
        assertEquals("Game_ One.sfc", GameDrop.safeName("folder/Game: One.sfc"))
        assertEquals("game", GameDrop.safeName("..."))
    }

    @Test
    fun aDiscSheetStandsForItsTracks() {
        fun k(name: String, folder: String) = GameDrop.Kept(name, GameDrop.kindOfFolder(folder)!!, "/x/$name", 1, 0)
        val kept = listOf(
            k("Crash (USA).cue", "PlayStation"),
            k("Crash (USA) (Track 1).bin", "PlayStation"),
            k("Crash (USA) (Track 2).bin", "PlayStation"),
            k("Sonic.md", "Mega Drive")
        )
        assertEquals(listOf("Crash (USA).cue", "Sonic.md"), GameDrop.playable(kept).map { it.name })
    }

    private fun zipHead(inner: String): ByteArray {
        val name = inner.toByteArray()
        val h = ByteArray(30 + name.size)
        h[0] = 'P'.code.toByte(); h[1] = 'K'.code.toByte(); h[2] = 3; h[3] = 4
        h[26] = (name.size and 0xFF).toByte(); h[27] = (name.size shr 8).toByte()
        name.copyInto(h, 30)
        return h
    }

    @Test
    fun aCartridgeIsKnownByItsCrcWithAndWithoutItsHeader() {
        fun crc(b: ByteArray) = java.util.zip.CRC32().apply { update(b) }.value.let { "%08X".format(it) }
        val payload = ByteArray(32 * 1024) { (it * 7 + 3).toByte() }
        // a NES dump: the iNES header's 16 bytes, then the game
        val nes = byteArrayOf(0x4E, 0x45, 0x53, 0x1A) + ByteArray(12) + payload
        assertEquals(listOf(crc(nes), crc(payload)), GameDrop.crcsOfBytes(nes))
        // a Super Nintendo dump with a copier's 512 bytes in front
        val snes = ByteArray(512) + payload
        assertEquals(listOf(crc(snes), crc(payload)), GameDrop.crcsOfBytes(snes))
        // a plain dump: its own CRC alone
        assertEquals(listOf(crc(payload)), GameDrop.crcsOfBytes(payload))
    }

    @Test
    fun aGameOnSeveralDiscsIsOneGame() {
        val names = listOf(
            "Final Fantasy VII (USA) (Disc 1).cue", "Final Fantasy VII (USA) (Disc 1).bin",
            "Final Fantasy VII (USA) (Disc 2).cue", "Final Fantasy VII (USA) (Disc 2).bin",
            "Final Fantasy VII (USA) (Disc 3).cue", "Final Fantasy VII (USA) (Disc 3).bin",
            "Crash Bandicoot (USA).cue", "Crash Bandicoot (USA).bin"
        )
        val lists = GameDrop.discLists(names)
        assertEquals(setOf("Final Fantasy VII (USA).m3u"), lists.keys)
        assertEquals(
            listOf("Final Fantasy VII (USA) (Disc 1).cue", "Final Fantasy VII (USA) (Disc 2).cue", "Final Fantasy VII (USA) (Disc 3).cue"),
            lists.getValue("Final Fantasy VII (USA).m3u")
        )
        // once its list is there it isn't asked for again, and the library shows the list alone
        assertEquals(emptyMap<String, List<String>>(), GameDrop.discLists(names + "Final Fantasy VII (USA).m3u"))
        val ps = GameDrop.kindOf("x.cue")!!
        val kept = (names + "Final Fantasy VII (USA).m3u").map { GameDrop.Kept(it, ps, "/x/$it", 1L, 0L) }
        assertEquals(listOf("Crash Bandicoot (USA).cue", "Final Fantasy VII (USA).m3u"), GameDrop.playable(kept).map { it.name }.sorted())
        assertEquals(2, GameDrop.discOf("Metal Gear Solid (Europe) (Disc 2 of 2).chd"))
        assertNull(GameDrop.discOf("Crash Bandicoot (USA).cue"))
    }

    @Test
    fun removingADiscTakesItsOwnFilesOnly() {
        val cue = "FILE \"Crash Bandicoot (USA) (Track 1).bin\" BINARY\n  TRACK 01 MODE2/2352\nFILE \"Crash Bandicoot (USA) (Track 2).bin\" BINARY\n"
        val named = GameDrop.sheetNames("Crash Bandicoot (USA).cue", cue)
        assertEquals(setOf("Crash Bandicoot (USA) (Track 1).bin", "Crash Bandicoot (USA) (Track 2).bin"), named)
        val goes = listOf(
            "Crash Bandicoot (USA).cue", "Crash Bandicoot (USA) (Track 1).bin", "Crash Bandicoot (USA) (Track 2).bin",
            "Crash Bandicoot (USA) (Rev 1).cue", "Crash Bandicoot (USA) (Rev 1).bin", "Crash Bandicoot 2 (USA).cue"
        ).filter { GameDrop.partOfSheet("Crash Bandicoot (USA).cue", it, named) }
        assertEquals(listOf("Crash Bandicoot (USA).cue", "Crash Bandicoot (USA) (Track 1).bin", "Crash Bandicoot (USA) (Track 2).bin"), goes)
        // a single-track disc named alike, a cue naming its bin by another name
        assertTrue(GameDrop.partOfSheet("Spyro (USA).cue", "Spyro (USA).bin", emptySet()))
        assertTrue(GameDrop.partOfSheet("Spyro (USA).cue", "spyro.bin", GameDrop.sheetNames("Spyro (USA).cue", "FILE spyro.bin BINARY")))
        // a disc list takes its discs and their tracks
        val m3u = GameDrop.sheetNames("FF7 (USA).m3u", "FF7 (USA) (Disc 1).cue\r\nFF7 (USA) (Disc 2).cue\r\n")
        assertTrue(GameDrop.partOfSheet("FF7 (USA).m3u", "FF7 (USA) (Disc 2).cue", m3u))
        assertTrue(GameDrop.partOfSheet("FF7 (USA).m3u", "FF7 (USA) (Disc 2) (Track 1).bin", m3u))
        assertFalse(GameDrop.partOfSheet("FF7 (USA).m3u", "FF7 (USA) (Rev 1) (Disc 1).cue", m3u))
        // a Dreamcast gdi's tracks by its lines
        assertEquals(setOf("track01.bin", "track02.raw"), GameDrop.sheetNames("Game.gdi", "2\n1 0 4 2352 track01.bin 0\n2 600 0 2352 \"track02.raw\" 0\n"))
    }

    @Test
    fun aDiscNamedByItsCodeIsCalledByItsTitle() {
        val iso = ByteArray(0x400)
        "GALE01".toByteArray().copyInto(iso, 0)
        "Super Smash Bros Melee".toByteArray().copyInto(iso, 0x20)
        byteArrayOf(0xC2.toByte(), 0x33, 0x9F.toByte(), 0x3D).copyInto(iso, 0x1C)
        assertEquals("GALE01" to "Super Smash Bros Melee", GameDrop.discTitle("GALE01.iso", iso))
        // RVZ keeps its copy of the disc's header 0x58 in
        val rvz = ByteArray(0x58) + iso
        assertEquals("GALE01" to "Super Smash Bros Melee", GameDrop.discTitle("GALE01.rvz", rvz))
        assertTrue(GameDrop.idName("GALE01.rvz"))
        assertTrue(!GameDrop.idName("Super Smash Bros. Melee (USA).rvz"))
        assertNull(GameDrop.discTitle("x.iso", ByteArray(0x400)))
    }

    @Test
    fun aDiscsFolderSaysItsConsole() {
        fun said(name: String, console: String?, head: ByteArray? = null) = GameDrop.kindOf(name, head, console)?.folder
        // (nothing said: a PlayStation's, the most common)
        assertEquals("PlayStation", said("Panzer Dragoon.cue", null))
        assertEquals("Saturn", said("Panzer Dragoon.cue", "Saturn"))
        assertEquals("Saturn", said("Panzer Dragoon (Track 2).bin", "Sega - Saturn"))
        assertEquals("Mega-CD", said("Sonic CD.chd", "segacd"))
        assertEquals("Dreamcast", said("Shenmue.gdi", null))
        assertEquals("Dreamcast", said("track03.bin", null))
        assertEquals("Dreamcast", said("track02.raw", null))
        // (a cartridge's .bin too, and never a cartridge console for a disc's sheet)
        assertEquals("Atari 2600", said("Pitfall!.bin", "atari2600"))
        assertEquals("Mega Drive", said("Sonic.bin", null))
        assertEquals("PlayStation", said("Crash.cue", "snes"))
        // (what the file itself says stands)
        assertEquals("NES", said("Metroid.nes", "Saturn"))
        assertEquals("Saturn", said("Nights.iso", null, "SEGA SEGASATURN ".toByteArray()))
    }
}
