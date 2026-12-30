package com.lumera.app.os

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DolphinPadsTest {
    @Test
    fun theGameCubePadIsLaidOutAsNintendosOnTheFirstPad() {
        val ini = DolphinPads.gameCube(DolphinPads.device(1, "Wireless Controller")).lines()
        assertEquals("[GCPad1]", ini[0])
        assertTrue("Device = Android/1/Wireless Controller" in ini)
        assertTrue("Buttons/A = `Button A`" in ini)
        assertTrue("Buttons/B = `Button X`" in ini)
        assertTrue("Main Stick/Up = `Axis 1-`" in ini)
        assertTrue("C-Stick/Right = `Axis 11+`" in ini)
        assertTrue("Triggers/R-Analog = `Axis 18+` | `Axis 22+`" in ini)
        assertTrue("Triggers/L = `Axis 17+` | `Axis 23+`" in ini)
        // (a pad whose triggers are only buttons clicks from them)
        val digital = DolphinPads.files("GameCube", listOf("Android/1/SN30"), buttonTriggers = setOf("Android/1/SN30")).getValue("GCPadNew.ini").lines()
        assertTrue("Triggers/R = `Button R2`" in digital)
        assertTrue("D-Pad/Left = `Axis 15-` | `Left`" in ini)
    }

    @Test
    fun aWiiGameGetsARemoteWithANunchukAndTheGameCubePadToo() {
        val files = DolphinPads.files("Wii", "Android/1/8BitDo Pro 2")
        assertEquals(setOf("WiimoteNew.ini", "GCPadNew.ini"), files.keys)
        val wii = files.getValue("WiimoteNew.ini").lines()
        assertTrue("Source = 1" in wii)
        assertTrue("Extension = Nunchuk" in wii)
        assertTrue("Nunchuk/Stick/Left = `Axis 0-`" in wii)
        assertTrue("IR/Up = `Axis 14-`" in wii)
        assertEquals(setOf("GCPadNew.ini"), DolphinPads.files("GameCube", "x").keys)
    }

    @Test
    fun mappingsMadeInDolphinAreLeftAlone() {
        val files = DolphinPads.files("GameCube", "Android/1/x")
        val s = DolphinPads.script("org.dolphinemu.dolphinemu", files, mapOf("GCPadNew.ini" to "abc"))
        assertTrue(s.contains("! grep -q '^Buttons/A'"))
        assertTrue(s.contains("= 'abc' ]"))
        assertTrue(s.endsWith("fi; echo done"))
        assertEquals(32, DolphinPads.md5("x").length)
    }

    @Test
    fun everyPadInHandIsAPlayer() {
        val files = DolphinPads.files("GameCube", listOf("Android/1/Wireless Controller", "Android/2/8BitDo Pro 2"))
        val pads = files.getValue("GCPadNew.ini").lines()
        assertTrue("[GCPad1]" in pads)
        assertTrue("[GCPad2]" in pads)
        assertTrue("Device = Android/2/8BitDo Pro 2" in pads)
        val wii = DolphinPads.files("Wii", listOf("a", "b", "c", "d", "e")).getValue("WiimoteNew.ini").lines()
        assertEquals(4, wii.count { it.startsWith("[Wiimote") })
        // one player plugs in no other port; two plug in port 2 (SIDevice1)
        assertEquals("", DolphinPads.portsScript("org.dolphinemu.dolphinemu", 1))
        assertTrue("SIDevice1 = 6" in DolphinPads.portsScript("org.dolphinemu.dolphinemu", 2))
        assertTrue("SIDevice2" !in DolphinPads.portsScript("org.dolphinemu.dolphinemu", 2))
    }

    @Test
    fun aRightStickOnRxRyIsMappedThere() {
        // (DualSense, Xbox, 8BitDo: Z/RZ with triggers of their own; a pad with only RX/RY uses those)
        assertEquals(false, DolphinPads.rightOnRx(z = true, rz = true, rx = true, ry = true, ownTriggers = true))
        assertEquals(true, DolphinPads.rightOnRx(z = false, rz = false, rx = true, ry = true, ownTriggers = false))
        assertEquals(true, DolphinPads.rightOnRx(z = true, rz = true, rx = true, ry = true, ownTriggers = false))
        assertEquals(false, DolphinPads.rightOnRx(z = true, rz = true, rx = false, ry = false, ownTriggers = false))
        val d = DolphinPads.device(1, "Pad")
        val ini = DolphinPads.files("GameCube", listOf(d), setOf(d)).getValue("GCPadNew.ini")
        assertTrue(ini.contains("C-Stick/Left = `Axis 12-`"))
        assertTrue(DolphinPads.files("GameCube", listOf(d)).getValue("GCPadNew.ini").contains("C-Stick/Left = `Axis 11-`"))
    }

    @Test
    fun dolphinIsStoppedOnlyOnceItsSavesHaveSettled() {
        val script = DolphinPads.quitScript("org.dolphinemu.dolphinemu")
        assertTrue("/data/media/0/Android/data/org.dolphinemu.dolphinemu/files" in script)
        assertTrue("\"\$f/GC\"" in script)
        assertTrue(script.indexOf("settled") < script.indexOf("am force-stop 'org.dolphinemu.dolphinemu'"))
        assertTrue(script.endsWith("&& echo stopped"))
    }

    @Test
    fun dolphinsPictureStartsSmoothOnlyWhereNothingIsSetYet() {
        val script = DolphinPads.gfxScript("org.dolphinemu.dolphinemu")
        assertTrue("/files/Config/GFX.ini" in script)
        assertTrue("grep -q '^\\[Settings\\]'" in script)
        assertTrue("'ShaderCompilationMode = 3'" in script)
        assertTrue("'InternalResolution = 1'" in script)
    }
}
