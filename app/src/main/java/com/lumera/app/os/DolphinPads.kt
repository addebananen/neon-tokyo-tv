package com.lumera.app.os

/**
 * Neon Tokyo OS: the controller set up in Dolphin by the box (plain Kotlin, no Android: the
 * Android side picks the pad and runs the script as root).
 *
 * Dolphin on Android maps nothing by itself (its GameCube defaults there are rumble alone), so a
 * GameCube or Wii game started from Games would sit unplayable until a pad was mapped by hand in
 * its menus. Before such a game starts, the box writes Dolphin's own controller files for the
 * first pad connected: a GameCube controller on port 1 laid out as Nintendo's (A on the bottom
 * face button, B left of it, X right, Y top, Z on R1, L and R on the triggers, analog where the
 * pad has them) and a Wii Remote with a Nunchuk (the stick, C and Z on the left shoulders, B on
 * the right trigger, pointing with the right stick, a shake on the right face button). Names as
 * Dolphin's Android input reads them: the device "Android/<controller number>/<name>", keys
 * "Button A", "Start", "Up", axes "Axis 0-" (Android's axis number and a direction).
 *
 * Never over mappings made in Dolphin: a file is written only where it is missing, maps nothing
 * yet, or is still exactly what the box wrote last time.
 */
object DolphinPads {
    /** Dolphin's own folder of settings in shared storage, as root reads it underneath. */
    fun configDir(pkg: String): String = "/data/media/0/Android/data/$pkg/files/Config"

    /** The pad as Dolphin names it: "Android/1/Wireless Controller". */
    fun device(controllerNumber: Int, name: String): String = "Android/${controllerNumber.coerceAtLeast(0)}/$name"

    private fun k(name: String) = "`$name`"

    // Android's axes: X/Y the left stick, Z/RZ the right, HAT the D-pad as a hat, the triggers
    // as LTRIGGER/RTRIGGER or BRAKE/GAS depending on the pad
    private val STICK_UP = k("Axis 1-")
    private val STICK_DOWN = k("Axis 1+")
    private val STICK_LEFT = k("Axis 0-")
    private val STICK_RIGHT = k("Axis 0+")
    private val RIGHT_UP = k("Axis 14-")
    private val RIGHT_DOWN = k("Axis 14+")
    private val RIGHT_LEFT = k("Axis 11-")
    private val RIGHT_RIGHT = k("Axis 11+")
    // (a pad whose right stick is RX/RY, its triggers on Z/RZ or none: PadTest's own rule, function critic 5)
    private val RX_UP = k("Axis 13-")
    private val RX_DOWN = k("Axis 13+")
    private val RX_LEFT = k("Axis 12-")
    private val RX_RIGHT = k("Axis 12+")
    private val L_ANALOG = "${k("Axis 17+")} | ${k("Axis 23+")}"
    private val R_ANALOG = "${k("Axis 18+")} | ${k("Axis 22+")}"
    private val DPAD = listOf(
        "Up" to "${k("Axis 16-")} | ${k("Up")}",
        "Down" to "${k("Axis 16+")} | ${k("Down")}",
        "Left" to "${k("Axis 15-")} | ${k("Left")}",
        "Right" to "${k("Axis 15+")} | ${k("Right")}"
    )

    /** GCPadNew.ini's section for [port] (1-4): the pad [device] as a GameCube controller. */
    fun gameCube(device: String, port: Int = 1, rxStick: Boolean = false, axisTriggers: Boolean = true): String = buildString {
        appendLine("[GCPad$port]")
        appendLine("Device = $device")
        appendLine("Buttons/A = ${k("Button A")}")
        appendLine("Buttons/B = ${k("Button X")}")
        appendLine("Buttons/X = ${k("Button B")}")
        appendLine("Buttons/Y = ${k("Button Y")}")
        appendLine("Buttons/Z = ${k("Button R1")}")
        appendLine("Buttons/Start = ${k("Start")}")
        appendLine("Main Stick/Up = $STICK_UP")
        appendLine("Main Stick/Down = $STICK_DOWN")
        appendLine("Main Stick/Left = $STICK_LEFT")
        appendLine("Main Stick/Right = $STICK_RIGHT")
        appendLine("C-Stick/Up = ${if (rxStick) RX_UP else RIGHT_UP}")
        appendLine("C-Stick/Down = ${if (rxStick) RX_DOWN else RIGHT_DOWN}")
        appendLine("C-Stick/Left = ${if (rxStick) RX_LEFT else RIGHT_LEFT}")
        appendLine("C-Stick/Right = ${if (rxStick) RX_RIGHT else RIGHT_RIGHT}")
        // (a pad with trigger axes clicks from the axis alone, at Dolphin's own threshold (90 %),
        // as a GameCube trigger clicks at the end of its travel: a DualSense's L2 bit comes on at a
        // light touch and clicked at once, Sunshine's spray and Melee's light shield gone (function
        // critic 10); a pad whose triggers are only buttons clicks from the button)
        appendLine("Triggers/L = ${if (axisTriggers) L_ANALOG else k("Button L2")}")
        appendLine("Triggers/R = ${if (axisTriggers) R_ANALOG else k("Button R2")}")
        appendLine("Triggers/L-Analog = $L_ANALOG")
        appendLine("Triggers/R-Analog = $R_ANALOG")
        for ((d, e) in DPAD) appendLine("D-Pad/$d = $e")
        appendLine("Rumble/Motor = ${k("Motor 0")}")
    }

    /** WiimoteNew.ini's section for Wii Remote [port] (1-4): emulated, with a Nunchuk, on the pad [device]. */
    fun wii(device: String, port: Int = 1, rxStick: Boolean = false): String = buildString {
        appendLine("[Wiimote$port]")
        appendLine("Device = $device")
        appendLine("Source = 1")
        appendLine("Buttons/A = ${k("Button A")}")
        appendLine("Buttons/B = ${k("Button R2")} | ${k("Axis 18+")} | ${k("Axis 22+")}")
        appendLine("Buttons/1 = ${k("Button X")}")
        appendLine("Buttons/2 = ${k("Button Y")}")
        appendLine("Buttons/- = ${k("Select")}")
        appendLine("Buttons/+ = ${k("Start")}")
        appendLine("Buttons/Home = ${k("Button L3")}")
        for ((d, e) in DPAD) appendLine("D-Pad/$d = $e")
        appendLine("IR/Up = ${if (rxStick) RX_UP else RIGHT_UP}")
        appendLine("IR/Down = ${if (rxStick) RX_DOWN else RIGHT_DOWN}")
        appendLine("IR/Left = ${if (rxStick) RX_LEFT else RIGHT_LEFT}")
        appendLine("IR/Right = ${if (rxStick) RX_RIGHT else RIGHT_RIGHT}")
        appendLine("IR/Recenter = ${k("Button R3")}")
        appendLine("Shake/X = ${k("Button B")}")
        appendLine("Shake/Y = ${k("Button B")}")
        appendLine("Shake/Z = ${k("Button B")}")
        appendLine("Extension = Nunchuk")
        appendLine("Nunchuk/Buttons/C = ${k("Button L1")}")
        appendLine("Nunchuk/Buttons/Z = ${k("Button L2")} | ${k("Axis 17+")} | ${k("Axis 23+")}")
        appendLine("Nunchuk/Stick/Up = $STICK_UP")
        appendLine("Nunchuk/Stick/Down = $STICK_DOWN")
        appendLine("Nunchuk/Stick/Left = $STICK_LEFT")
        appendLine("Nunchuk/Stick/Right = $STICK_RIGHT")
        appendLine("Nunchuk/Shake/X = ${k("Button R1")}")
        appendLine("Nunchuk/Shake/Y = ${k("Button R1")}")
        appendLine("Nunchuk/Shake/Z = ${k("Button R1")}")
        appendLine("Rumble/Motor = ${k("Motor 0")}")
    }

    /** The files the box writes for a game of [console] ("GameCube" or "Wii"), by name. */
    fun files(console: String, device: String): Map<String, String> = files(console, listOf(device))

    /**
     * The files for every pad connected, [devices] in player order (at most four): player 2 on
     * port 2 and so on, so a game for four plays with four (function critic 4: only player 1 was
     * set up).
     */
    fun files(console: String, devices: List<String>, rxSticks: Set<String> = emptySet(), buttonTriggers: Set<String> = emptySet()): Map<String, String> {
        val players = devices.take(4)
        val pads = players.mapIndexed { i, d -> gameCube(d, i + 1, d in rxSticks, axisTriggers = d !in buttonTriggers) }.joinToString("\n")
        return if (console == "Wii") mapOf("WiimoteNew.ini" to players.mapIndexed { i, d -> wii(d, i + 1, d in rxSticks) }.joinToString("\n"), "GCPadNew.ini" to pads)
        else mapOf("GCPadNew.ini" to pads)
    }

    /**
     * Root's lines that plug a standard GameCube controller into ports 2 to [players] in Dolphin's
     * own settings (Dolphin.ini, [Core] SIDevice1-3 = 6), where a port is empty (0) or not set;
     * a port given another device in Dolphin is left as it is.
     */
    fun portsScript(pkg: String, players: Int): String = buildString {
        if (players < 2) return@buildString
        val ini = quote(configDir(pkg) + "/Dolphin.ini")
        append("i=$ini; [ -f \"\$i\" ] || printf '[Core]\\n' > \"\$i\"; grep -q '^\\[Core\\]' \"\$i\" || printf '\\n[Core]\\n' >> \"\$i\"; ")
        for (port in 1 until players.coerceAtMost(4)) {
            append("if grep -q '^SIDevice$port = 0' \"\$i\"; then sed -i 's/^SIDevice$port = 0\$/SIDevice$port = 6/' \"\$i\"; ")
            append("elif ! grep -q '^SIDevice$port ' \"\$i\"; then sed -i '/^\\[Core\\]/a SIDevice$port = 6' \"\$i\"; fi; ")
        }
        append("chown \$(stat -c %u:%g \"\$(dirname \"\$i\")\") \"\$i\"; chmod 660 \"\$i\"; ")
        append("chcon \$(ls -Zd \"\$(dirname \"\$i\")\" | awk '{print \$1}') \"\$i\" 2>/dev/null; echo ports; ")
    }

    /**
     * Root's lines that answer Dolphin's first-start question about sending usage data, as "asked"
     * with nothing sent (its default), so the question never stands over the first game; function
     * critic 5. Only where Dolphin.ini has no [Analytics] section yet: an answer of its own stays.
     */
    fun askedScript(pkg: String): String = buildString {
        val ini = quote(configDir(pkg) + "/Dolphin.ini")
        append("i=$ini; if [ -d \"\$(dirname \"\$i\")\" ] && ! grep -q '^\\[Analytics\\]' \"\$i\" 2>/dev/null; then ")
        append("printf '\\n[Analytics]\\nPermissionAsked = True\\n' >> \"\$i\"; ")
        append("chown \$(stat -c %u:%g \"\$(dirname \"\$i\")\") \"\$i\"; chmod 660 \"\$i\"; ")
        append("chcon \$(ls -Zd \"\$(dirname \"\$i\")\" | awk '{print \$1}') \"\$i\" 2>/dev/null; fi; ")
    }

    /**
     * Root's lines that start Dolphin's picture settings on what the box's small GPU keeps smooth,
     * each only where GFX.ini doesn't set it already (a choice made in Dolphin stays): the
     * console's own resolution, and shaders built behind without holding the frame (mode 3,
     * "skip drawing": an effect seen for the first time is left out for a frame or two rather
     * than the game stuttering; ubershaders, mode 2, are too heavy for a phone-class GPU);
     * function critics 7 and 8. Key by key, under [Settings] (made where missing): function
     * critic 9 found the whole set skipped once Dolphin had written a [Settings] of its own.
     */
    fun gfxScript(pkg: String): String = buildString {
        val ini = quote(configDir(pkg) + "/GFX.ini")
        append("g=$ini; if [ -d \"\$(dirname \"\$g\")\" ]; then ")
        append("[ -f \"\$g\" ] || : > \"\$g\"; ")
        append("grep -q '^\\[Settings\\]' \"\$g\" || printf '\\n[Settings]\\n' >> \"\$g\"; ")
        append("for kv in ${GFX.joinToString(" ") { "'$it'" }}; do k=\"\${kv%% =*}\"; ")
        append("if ! awk -v k=\"\$k\" '/^\\[/{s=(\$0==\"[Settings]\")} s && \$1==k {f=1} END{exit !f}' \"\$g\"; then ")
        append("awk -v kv=\"\$kv\" '{print} \$0==\"[Settings]\"{print kv}' \"\$g\" > \"\$g.neon\" && cat \"\$g.neon\" > \"\$g\"; rm -f \"\$g.neon\"; fi; done; ")
        append("chown \$(stat -c %u:%g \"\$(dirname \"\$g\")\") \"\$g\"; chmod 660 \"\$g\"; ")
        append("chcon \$(ls -Zd \"\$(dirname \"\$g\")\" | awk '{print \$1}') \"\$g\" 2>/dev/null; fi; ")
    }

    /** Dolphin's picture settings the box starts with ([gfxScript]), each "Key = value" as GFX.ini has them. */
    internal val GFX = listOf("InternalResolution = 1", "ShaderCompilationMode = 3", "WaitForShadersBeforeStarting = False")

    /**
     * Whether a pad's right stick is on RX/RY rather than Z/RZ, by the axes it has: Z/RZ where the
     * triggers have axes of their own (Android's layouts for DualSense, Xbox and 8BitDo pads) or
     * where it has no RX/RY ([PadTest]'s rule).
     */
    fun rightOnRx(z: Boolean, rz: Boolean, rx: Boolean, ry: Boolean, ownTriggers: Boolean): Boolean =
        !(z && rz && (ownTriggers || !(rx && ry))) && rx && ry

    /** The md5 of [text] as md5sum prints it, to know the box's own file again. */
    fun md5(text: String): String =
        java.security.MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /**
     * The script, as root, that writes each of [files] into Dolphin [pkg]'s settings folder where
     * that file is missing, maps nothing yet (no "Buttons/A" line), or is what the box wrote last
     * ([written]: file name to the md5 written then), owned and labelled as the folder is. Says
     * "wrote <name>" or "kept <name>" for each, then "done"; "no dolphin folder" before Dolphin's
     * first start (its folder is made as it first runs).
     */
    fun script(pkg: String, files: Map<String, String>, written: Map<String, String>, ports: String = ""): String = buildString {
        val dir = quote(configDir(pkg))
        val files0 = quote(configDir(pkg).substringBeforeLast('/'))
        append("d=$dir; if [ ! -d $files0 ]; then echo 'no dolphin folder'; else ")
        append("[ -d \"\$d\" ] || { mkdir -p \"\$d\" && chown \$(stat -c %u:%g $files0) \"\$d\" && chmod 771 \"\$d\"; chcon \$(ls -Zd $files0 | awk '{print \$1}') \"\$d\" 2>/dev/null; }; ")
        append("o=\$(stat -c %u:%g \"\$d\"); c=\$(ls -Zd \"\$d\" | awk '{print \$1}'); ")
        for ((name, text) in files) {
            val f = "\"\$d\"/${quote(name)}"
            val mine = written[name]?.let { quote(it) } ?: "''"
            val b64 = java.util.Base64.getEncoder().encodeToString(text.toByteArray())
            append("f=$f; ")
            append("if [ ! -f \"\$f\" ] || ! grep -q '^Buttons/A' \"\$f\" || [ \"\$(md5sum \"\$f\" | cut -d' ' -f1)\" = $mine ]; then ")
            append("echo '$b64' | base64 -d > \"\$f.neon\" && mv \"\$f.neon\" \"\$f\" && chown \"\$o\" \"\$f\" && chmod 660 \"\$f\"; ")
            append("chcon \"\$c\" \"\$f\" 2>/dev/null || restorecon \"\$f\" 2>/dev/null; echo ${quote("wrote $name")}; ")
            append("else echo ${quote("kept $name")}; fi; ")
        }
        // (and the GameCube ports for every player, [portsScript], once the folder is there)
        if (ports.isNotEmpty()) append("[ -d \"\$d\" ] && { $ports}; ")
        append("fi; echo done")
    }

    /**
     * Root's lines that end Dolphin [pkg] once its saves have settled: a GameCube memory card is
     * written by a thread of Dolphin's own a moment after the game saves, and a Wii save goes
     * into its NAND, so the process is stopped only when nothing under GC or the Wii's saves
     * has changed for [quietS] seconds (WiiWare and Virtual Console saves too, under title/00010001) (at most [waitS] seconds of waiting), never mid-write;
     * function critic 6. Says "settled" or "still writing", then "stopped" when Dolphin is gone.
     */
    fun quitScript(pkg: String, quietS: Int = 2, waitS: Int = 10): String = buildString {
        val files = quote(configDir(pkg).substringBeforeLast('/'))
        append("f=$files; i=0; s='still writing'; ")
        append("while [ \$i -lt $waitS ]; do ")
        append("l=\$(find \"\$f/GC\" \"\$f/Wii/title\" -type f -exec stat -c %Y {} + 2>/dev/null | sort -n | tail -1); ")
        append("n=\$(date +%s); if [ -z \"\$l\" ] || [ \$((n - l)) -ge $quietS ]; then s=settled; break; fi; ")
        append("sleep 1; i=\$((i + 1)); done; echo \"\$s\"; ")
        append("am force-stop ${quote(pkg)} && echo stopped")
    }

    /** [s] in single quotes for the shell. */
    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
