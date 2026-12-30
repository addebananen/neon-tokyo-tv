package com.lumera.app.os

/**
 * A classic game's save states as RetroArch keeps them in the saves' folder the OS gives it
 * (plain Kotlin, no Android: [RetroSaves] reads them). RetroArch names them by the game's file:
 * "Super Mario World (USA).state" for slot 0, ".state1" on for the others, ".state.auto" for the
 * one it keeps as the game is left, each with its picture beside it (".state1.png").
 */
object RetroSaveFiles {
    /** The slot RetroArch keeps as the game is left (and goes back to as it starts). */
    const val AUTO = -1

    /** The slots the game menu offers: where the game was left, the quick save (R2) and three more. */
    val SLOTS = listOf(AUTO, 0, 1, 2, 3)

    /** One save state found: its [slot], when it was made (ms) and its picture, as base64 PNG (or null). */
    data class Found(val slot: Int, val at: Long, val picture: String?)

    /** The game's own name RetroArch names its saves by: its file's, without the ending. */
    fun base(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')

    /** [slot]'s file name for the game called [base]. */
    fun stateName(base: String, slot: Int): String = when (slot) {
        AUTO -> "$base.state.auto"
        0 -> "$base.state"
        else -> "$base.state$slot"
    }

    /** The slot's name as the menu says it. */
    fun slotName(slot: Int): String = when (slot) {
        AUTO -> "Where you left it"
        0 -> "Quick save"
        else -> "Slot $slot"
    }

    /**
     * The shell script that says, for each slot of [base] in [dir] that has a save, a line
     * "slot|<slot>|<seconds>|<picture as base64>", then "done" ([pictures] false: with no picture).
     */
    fun script(dir: String, base: String, pictures: Boolean = true): String = buildString {
        append("d=${quote(dir)}; ")
        for (slot in SLOTS) {
            val f = "\"\$d\"/${quote(stateName(base, slot))}"
            append("if [ -f $f ]; then t=\$(stat -c %Y $f); p=''; ")
            if (pictures) append("[ -f $f.png ] && p=\$(base64 -w 0 $f.png 2>/dev/null || base64 $f.png | tr -d '\\n'); ")
            append("echo \"slot|$slot|\$t|\$p\"; fi; ")
        }
        append("echo done")
    }

    /** Every slot RetroArch may have written for a game: the menu's and those its own menu adds. */
    val ALL_SLOTS = (AUTO..9).toList()

    /**
     * The shell script that takes [slots]' save states of [base], with their pictures, out of each
     * of [dirs]; the game's own battery save is never touched. [stop]: that RetroArch ended first
     * (one still open behind would write where it was again as it closes). Says "forgotten" once every one is gone, else "left".
     */
    fun forgetScript(dirs: List<String>, base: String, slots: List<Int>, stop: String? = null): String = buildString {
        append("left=; ")
        if (stop != null) append("am force-stop ${quote(stop)}; sleep 0.3; ")
        for (dir in dirs.distinct()) for (slot in slots) {
            val f = "${quote(dir)}/${quote(stateName(base, slot))}"
            append("rm -f $f $f.png; [ ! -e $f ] || left=1; ")
        }
        append("[ -z \"\$left\" ] && echo forgotten || echo left")
    }

    /** Whether the script behind [output] came to its end (cut off, it says nothing of the slots left). */
    fun whole(output: String): Boolean = output.lineSequence().lastOrNull { it.isNotBlank() }?.trim() == "done"

    /** The saves in [output] (the script's lines), newest first. */
    fun parse(output: String): List<Found> =
        output.lineSequence().mapNotNull { line ->
            val parts = line.trim().split('|')
            if (parts.size < 3 || parts[0] != "slot") return@mapNotNull null
            val slot = parts[1].toIntOrNull() ?: return@mapNotNull null
            val seconds = parts[2].toLongOrNull() ?: return@mapNotNull null
            Found(slot, seconds * 1000L, parts.getOrNull(3)?.takeIf { it.isNotBlank() })
        }.distinctBy { it.slot }.sortedByDescending { it.at }.toList()

    /**
     * The shell script that says when [slot]'s save of [base] in [dir] was made: "at|<seconds>",
     * "at|0" where there is none. Light: no picture, for asking again and again as a save is written.
     */
    fun stampScript(dir: String, base: String, slot: Int): String {
        val f = "\"\$d\"/${quote(stateName(base, slot))}"
        return "d=${quote(dir)}; if [ -f $f ]; then echo \"at|\$(stat -c %Y $f)\"; else echo 'at|0'; fi"
    }

    /** When the save [stampScript] asked about was made (ms), 0 for none, null when the answer isn't one. */
    fun parseStamp(output: String): Long? =
        output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("at|") }
            ?.removePrefix("at|")?.toLongOrNull()?.times(1000L)

    /**
     * Whether a save made at [at] (ms, to the second, as the file says) is the one asked for at
     * [askedAt] (ms): made that second or after. A file's time keeps whole seconds only.
     */
    fun madeSince(at: Long, askedAt: Long): Boolean = at > 0L && at >= askedAt - Math.floorMod(askedAt, 1000L)

    /** When a save was made, as the menu says it ([now] and [at] in ms; [zoneOffsetMs]: the box's time zone). */
    fun whenSaid(at: Long, now: Long, zoneOffsetMs: Long = 0L): String {
        val ago = now - at
        if (ago < 60_000L) return "Just now"
        if (ago < 60 * 60_000L) return "${ago / 60_000L} min ago"
        val day = 24 * 60 * 60_000L
        val today = Math.floorDiv(now + zoneOffsetMs, day)
        val thatDay = Math.floorDiv(at + zoneOffsetMs, day)
        val minutes = Math.floorMod(at + zoneOffsetMs, day) / 60_000L
        val clock = "%02d:%02d".format(minutes / 60, minutes % 60)
        return when (today - thatDay) {
            0L -> "Today $clock"
            1L -> "Yesterday $clock"
            in 2L..6L -> "${listOf("Thu", "Fri", "Sat", "Sun", "Mon", "Tue", "Wed")[Math.floorMod(thatDay, 7L).toInt()]} $clock"
            else -> {
                // (days since 1970-01-01 to a day and month, the civil calendar's own way)
                val z = thatDay + 719468
                val era = Math.floorDiv(z, 146097)
                val doe = z - era * 146097
                val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
                val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
                val mp = (5 * doy + 2) / 153
                val d = doy - (153 * mp + 2) / 5 + 1
                val m = if (mp < 10) mp + 3 else mp - 9
                "$d ${listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[(m - 1).toInt()]}"
            }
        }
    }

    /** [s] in single quotes for the shell. */
    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
