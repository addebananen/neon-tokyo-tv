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

    /** Where the game stood before another of its moments was gone back to ([startAtScript]): nothing is lost by going back. */
    const val WAS = -2

    /** The three places it was left at before that, the latest first: trying one save after another never costs the real one. */
    val PLACES = listOf(WAS, WAS - 1, WAS - 2)

    /** Every moment of a game its channel can start it at. */
    val MOMENTS = SLOTS + PLACES

    /**
     * Where another of the household left the game ([RetroPeople]), by their number: -101 is person 1's.
     * It stands aside while somebody else plays, and is where the game opens for them again.
     */
    fun by(person: Int): Int = BY - person
    /** Whose place [slot] is, or null for one that is no person's. */
    fun personOf(slot: Int): Int? = (BY - slot).takeIf { it in 1..99 }
    private const val BY = -100

    /** One save state found: its [slot], when it was made (ms) and its picture, as base64 PNG (or null). */
    data class Found(val slot: Int, val at: Long, val picture: String?)

    /** The game's own name RetroArch names its saves by: its file's, without the ending. */
    fun base(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')

    /** [slot]'s file name for the game called [base]. */
    fun stateName(base: String, slot: Int): String = when (slot) {
        AUTO -> "$base.state.auto"
        WAS -> "$base.state.was"
        in PLACES -> "$base.state.was${WAS - slot + 1}"
        in BY - 99 until BY -> "$base.state.by${BY - slot}"
        0 -> "$base.state"
        else -> "$base.state$slot"
    }

    /** The slot's name as the menu says it. */
    fun slotName(slot: Int): String = when (slot) {
        AUTO -> "Where you left it"
        WAS -> "Where it was before"
        in PLACES -> "Further back"
        in BY - 99 until BY -> "Someone else\u2019s place"
        0 -> "Quick save"
        else -> "Slot $slot"
    }

    /**
     * The shell script that says, for each slot of [base] in [dir] that has a save, a line
     * "slot|<slot>|<seconds>|<picture as base64>", then "done" ([pictures] false: with no picture).
     */
    fun script(dir: String, base: String, pictures: Boolean = true, slots: List<Int> = SLOTS): String = buildString {
        append("d=${quote(dir)}; ")
        for (slot in slots) {
            val f = "\"\$d\"/${quote(stateName(base, slot))}"
            append("if [ -f $f ]; then t=\$(stat -c %Y $f); p=''; ")
            // (a picture much older than where it was left is of another time)
            if (pictures) append("[ -f $f.png ] ${if (slot == AUTO) "&& [ \$((t - \$(stat -c %Y $f.png))) -lt 60 ] " else ""}&& p=\$(base64 -w 0 $f.png 2>/dev/null || base64 $f.png | tr -d '\\n'); ")
            append("echo \"slot|$slot|\$t|\$p\"; fi; ")
        }
        append("echo done")
    }

    /** Every slot there may be for a game: the menu's, those RetroArch's own menu adds and the places before. */
    val ALL_SLOTS = (AUTO..9).toList() + PLACES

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
            append("rm -f $f $f.png${if (slot in PLACES) " $f.srm" else ""}; [ ! -e $f ] || left=1; ")
        }
        append("[ -z \"\$left\" ] && echo forgotten || echo left")
    }

    private const val LIKE = "like() { chown \$(stat -c %u:%g \"\$1\") \"\$2\"; chmod \$(stat -c %a \"\$1\") \"\$2\"; chcon \"\$(ls -Z \"\$1\" | awk '{print \$1}')\" \"\$2\" 2>/dev/null; true; }; "

    /** Its RetroArch [pkg] ended, once the moment it writes as it is left ([auto]) has stopped growing. */
    private fun ended(pkg: String?, auto: String): String = if (pkg == null) "" else
        "if pidof ${quote(pkg)} >/dev/null 2>&1; then s=; for i in 1 2 3 4 5 6 7 8; do n=\$(stat -c %s-%Y $auto 2>/dev/null); [ \"\$n\" = \"\$s\" ] && break; s=\$n; sleep 0.3; done; fi; " +
            "am force-stop ${quote(pkg)}; sleep 0.3; "

    /**
     * What stands as [AUTO] in the folder the shell is in goes to [WAS], and what stood there one place
     * further back ([PLACES]), each with its picture and the game's own save as it was then. Not where
     * it is a copy of another save, or only a look at one (under two minutes since [startAtScript] put
     * it there): then it goes, and the places before stay.
     */
    private fun placed(base: String): String = buildString {
        fun f(slot: Int) = quote("./" + stateName(base, slot))
        val auto = f(AUTO)
        val mark = quote("./$base.state.from")
        // (a copy made as root is root's: it takes its owner, its mode and its label from the one it is of)
        append(LIKE)
        append("aside() { [ -s $auto ] || return 0; k=1; for o in ${((0..9) + PLACES).joinToString(" ") { f(it) }} ${quote("./$base.state.by")}[0-9]*; do cmp -s \"\$o\" $auto && k=; done; ")
        append("if [ -f $mark ]; then d=\$((\$(stat -c %Y $auto) - \$(stat -c %Y $mark))); [ \$d -ge 0 ] && [ \$d -lt 120 ] && k=; fi; ")
        append("if [ -n \"\$k\" ]; then ")
        for ((to, from) in PLACES.reversed().zipWithNext()) for (end in listOf("", ".png", ".srm"))
            append("rm -f ${f(to)}$end; [ -f ${f(from)}$end ] && mv ${f(from)}$end ${f(to)}$end; ")
        append("mv $auto ${f(WAS)} || return 1; [ -f $auto.png ] && mv $auto.png ${f(WAS)}.png; ")
        append("if [ -f ${quote("./$base.srm")} ]; then cp ${quote("./$base.srm")} ${f(WAS)}.srm && like ${quote("./$base.srm")} ${f(WAS)}.srm; fi; fi; ")
        append("rm -f $auto $auto.png; return 0; }; ")
    }

    /**
     * The shell script that makes [slot]'s moment of [base] in [dir] the one the game opens at: what
     * stood there goes to [WAS] ([placed]), as files RetroArch still owns. A place from before brings
     * the game's own save as it was then. [stop]: that RetroArch ended first, as it would write its own
     * moment over this one as it closed. [copies]: where the box keeps the saves too, whose old picture
     * would come back beside this moment. Says "set" once it is there, else "not", with all as it was.
     */
    fun startAtScript(dir: String, base: String, slot: Int, stop: String? = null, copies: List<String> = emptyList()): String = buildString {
        val from = quote("./" + stateName(base, slot))
        val auto = quote("./" + stateName(base, AUTO))
        val mark = quote("./$base.state.from")
        append("cd ${quote(dir)} 2>/dev/null && [ -s $from ] || { echo not; exit; }; ")
        append(ended(stop, auto))
        append(placed(base))
        // (whole and aside first, on the disk itself, so a full box or a power cut leaves both as they were)
        append("rm -f .going .going.png .going.srm; cp $from .going && cmp -s $from .going && like $from .going || { rm -f .going; echo not; exit; }; ")
        append("[ -f $from.png ] && cp $from.png .going.png && like $from.png .going.png; ")
        val own = slot in PLACES || personOf(slot) != null
        if (own) append("[ -f $from.srm ] && cp $from.srm .going.srm && like $from.srm .going.srm; ")
        append("fsync .going 2>/dev/null; aside || { rm -f .going .going.png .going.srm; echo not; exit; }; ")
        append("mv .going $auto; [ -f .going.png ] && mv .going.png $auto.png && touch $auto.png; ")
        // (the save it takes the place of is kept beside it: it may be newer than any place)
        val srm = quote("./$base.srm")
        if (own) append("if [ -f .going.srm ]; then [ -f $srm ] && ! cmp -s .going.srm $srm && mv $srm $srm.before; mv .going.srm $srm; fi; ")
        for (c in copies.distinct()) if (c != dir) append("rm -f ${quote(c + "/" + stateName(base, AUTO) + ".png")}; ")
        append("touch $auto $mark; [ -s $auto ] && echo set || echo not")
    }

    /**
     * The shell script that has [base] in [dir] open from its beginning: where it was left is set
     * aside ([placed]), and taken out of its [copies] (else it comes back from there as the game is
     * next made ready; one that is only there is set aside there). Says "aside" once nothing is left
     * to open at, else "left".
     */
    fun asideScript(dir: String, copies: List<String>, base: String, stop: String? = null): String = buildString {
        val auto = quote("./" + stateName(base, AUTO))
        append("cd ${quote(dir)} 2>/dev/null || { echo left; exit; }; ")
        append(ended(stop, auto))
        append(placed(base))
        for (c in copies.distinct()) if (c != dir) {
            val a = quote(c + "/" + stateName(base, AUTO))
            val w = quote(c + "/" + stateName(base, WAS))
            append("if [ -s $auto ]; then rm -f $a $a.png; elif [ -s $a ]; then mv -f $a $w; [ -f $a.png ] && mv -f $a.png $w.png; fi; ")
        }
        append("aside; touch ${quote("./$base.state.from")}; [ -e $auto ] && echo left || echo aside")
    }

    /**
     * The shell script that gives the game to person [to], who left it to somebody else last ([from]):
     * where that one left it stands aside as theirs ([by]) with the game's own save as it was then, and
     * [to]'s own place, if they have one, is where the game opens, with the game's own save of theirs.
     * One who never played it begins at its title, with the game's own save as it stands. Each file is
     * moved whole on the one disk, so a power cut costs nobody their place. The [copies] beside the games
     * lose theirs of what moved, or it would come back from there. Says "yours", else "not" with all as it was.
     */
    fun handOverScript(dir: String, base: String, from: Int, to: Int, stop: String? = null, copies: List<String> = emptyList()): String = buildString {
        val auto = quote("./" + stateName(base, AUTO))
        val srm = quote("./$base.srm")
        val theirs = quote("./" + stateName(base, by(from)))
        val mine = quote("./" + stateName(base, by(to)))
        // (no folder yet: nobody has played it)
        append("cd ${quote(dir)} 2>/dev/null || { echo yours; exit; }; ")
        append(ended(stop, auto))
        append(LIKE)
        append("rm -f .pass.srm; if [ -f $srm ]; then cp $srm .pass.srm && cmp -s $srm .pass.srm && like $srm .pass.srm || { rm -f .pass.srm; echo not; exit; }; touch -r $srm .pass.srm; fi; ")
        append("if [ -s $auto ]; then mv -f $auto $theirs || { rm -f .pass.srm; echo not; exit; }; rm -f $theirs.png; [ -f $auto.png ] && mv -f $auto.png $theirs.png; fi; ")
        append("rm -f $auto $auto.png $theirs.srm; [ -f .pass.srm ] && mv -f .pass.srm $theirs.srm; ")
        append("if [ -s $mine ]; then mv -f $mine $auto; [ -f $mine.png ] && mv -f $mine.png $auto.png; fi; ")
        // (newer than the copy beside the games, so it is that one that follows)
        append("if [ -f $mine.srm ]; then mv -f $mine.srm $srm; touch $srm; fi; rm -f $mine.png ${quote("./$base.state.from")}; ")
        for (c in copies.distinct()) if (c != dir) for (slot in listOf(AUTO, by(to))) {
            val f = quote(c + "/" + stateName(base, slot))
            append("rm -f $f $f.png $f.srm; ")
        }
        append("echo yours")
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
