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
    /** [slot] of person [person]'s, while the game is somebody else's: everything of theirs stands aside, not only where they left it. */
    fun aside(person: Int, slot: Int): Int = if (slot == AUTO) by(person) else -(person * 1000 + slot + 100)
    /** What [slot] is to the one whose it is: [AUTO] for a place that stands aside, and so on. */
    private fun kind(slot: Int): Int = if (slot <= -1000) -slot % 1000 - 100 else if (personOf(slot) != null) AUTO else slot
    /** Whose place [slot] is, or null for one that is no person's. */
    fun personOf(slot: Int): Int? = (BY - slot).takeIf { it in 1..99 }
    private const val BY = -100

    /**
     * The files a game's own memory may be in, as the players name them: the battery save (`.srm`), a DS
     * game's (melonDS writes `<game>.sav` itself, beside RetroArch's), its clock, a Mega-CD's, a Lynx's, a
     * Neo Geo Pocket's. All of them are one's own and go with one's place.
     */
    val OWN = listOf(".srm", ".sav", ".rtc", ".brm", ".eeprom", ".flash")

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
        in Int.MIN_VALUE..-1000 -> "$base.state.by${-slot / 1000}.q" + stateName(base, kind(slot)).removePrefix("$base.state")
        0 -> "$base.state"
        else -> "$base.state$slot"
    }

    /** The slot's name as the menu says it. */
    fun slotName(slot: Int): String = when (slot) {
        AUTO -> "Where you left it"
        WAS -> "Where you were before"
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
            if (pictures) append("[ -f $f.png ] ${if (kind(slot) == AUTO) "&& [ \$((t - \$(stat -c %Y $f.png))) -lt 60 ] " else ""}&& p=\$(base64 -w 0 $f.png 2>/dev/null || base64 $f.png | tr -d '\\n'); ")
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
            append("rm -f $f $f.png${if (kind(slot) in PLACES) OWN.joinToString("") { " $f$it" } else ""}; [ ! -e $f ] || left=1; ")
        }
        append("[ -z \"\$left\" ] && echo forgotten || echo left")
    }

    internal const val LIKE = "like() { chown \$(stat -c %u:%g \"\$1\") \"\$2\"; chmod \$(stat -c %a \"\$1\") \"\$2\"; chcon \"\$(ls -Z \"\$1\" | awk '{print \$1}')\" \"\$2\" 2>/dev/null; true; }; "

    /** Its RetroArch [pkg] ended, once the moment it writes as it is left ([auto]) has stopped growing. */
    internal fun ended(pkg: String?, auto: String): String = if (pkg == null) "" else
        "if pidof ${quote(pkg)} >/dev/null 2>&1; then sleep 0.4; s=; for i in 1 2 3 4 5 6 7 8; do n=\$(stat -c %s-%Y $auto 2>/dev/null); [ \"\$n\" = \"\$s\" ] && break; s=\$n; sleep 0.3; done; fi; " +
            "am force-stop ${quote(pkg)}; sleep 0.3; "

    /**
     * What stands as [AUTO] in the folder the shell is in goes to [WAS], and what stood there one place
     * further back ([PLACES]), each with its picture and the game's own save as it was then. Not where
     * it is a copy of another save, or only a look at one (under two minutes since [startAtScript] put
     * it there): then it goes, and the places before stay.
     */
    internal fun placed(base: String): String = buildString {
        fun f(slot: Int) = quote("./" + stateName(base, slot))
        val auto = f(AUTO)
        val mark = quote("./$base.state.from")
        // (a copy made as root is root's: it takes its owner, its mode and its label from the one it is of)
        append(LIKE)
        append("aside() { [ -s $auto ] || return 0; k=1; for o in ${((0..9) + PLACES).joinToString(" ") { f(it) }} ${quote("./$base.state.by")}[0-9]*; do cmp -s \"\$o\" $auto && k=; done; ")
        append("if [ -f $mark ]; then d=\$((\$(stat -c %Y $auto) - \$(stat -c %Y $mark))); [ \$d -ge 0 ] && [ \$d -lt 120 ] && k=; fi; ")
        append("if [ -n \"\$k\" ]; then ")
        for ((to, from) in PLACES.reversed().zipWithNext()) for (end in listOf("", ".png") + OWN)
            append("rm -f ${f(to)}$end; [ -f ${f(from)}$end ] && mv ${f(from)}$end ${f(to)}$end; ")
        append("mv $auto ${f(WAS)} || return 1; [ -f $auto.png ] && mv $auto.png ${f(WAS)}.png; ")
        append("for e in ${OWN.joinToString(" ")}; do if [ -f ${quote("./$base")}\$e ]; then cp ${quote("./$base")}\$e ${f(WAS)}\$e && like ${quote("./$base")}\$e ${f(WAS)}\$e; fi; done; fi; ")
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
        val going = ".going .going.png" + OWN.joinToString("") { " .going$it" }
        append("rm -f $going; cp $from .going && cmp -s $from .going && like $from .going || { rm -f .going; echo not; exit; }; ")
        append("[ -f $from.png ] && cp $from.png .going.png && like $from.png .going.png; ")
        val own = slot in PLACES || personOf(slot) != null
        if (own) append("for e in ${OWN.joinToString(" ")}; do [ -f $from\$e ] && cp $from\$e .going\$e && like $from\$e .going\$e; done; ")
        append("fsync .going 2>/dev/null; aside || { rm -f $going; echo not; exit; }; ")
        append("mv .going $auto; [ -f .going.png ] && mv .going.png $auto.png && touch $auto.png; ")
        // (the save it takes the place of is kept beside it: it may be newer than any place)
        val mem = quote("./$base")
        if (own) append("for e in ${OWN.joinToString(" ")}; do if [ -f .going\$e ]; then [ -f $mem\$e ] && ! cmp -s .going\$e $mem\$e && mv $mem\$e $mem\$e.before; mv .going\$e $mem\$e; fi; done; ")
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
     * The shell script that gives the game to person [to], who left it to somebody else last ([from], or
     * whoever the folder itself says: "<game>.state.who"). Everything of the game that is that one's (where
     * it was left, the quick save and the slots, the places before, the game's own save as it is) stands
     * aside in their number ([by], [aside]), and all [to] has comes in its place. One who never played it
     * begins at its title, with the game's own save as it stands. Each file is moved whole on the one disk
     * and the folder keeps how far it came, so a power cut or a second try costs nobody anything. The
     * [copies] beside the games turn the same way. Says "yours", else "not".
     */
    fun handOverScript(dir: String, base: String, from: Int, to: Int, stop: String? = null, copies: List<String> = emptyList()): String = buildString {
        append("B=${quote("./$base.state")}; P=${quote("./$base")}; ")
        // (no folder yet: nobody has played it)
        append("cd ${quote(dir)} 2>/dev/null || { echo yours; exit; }; ")
        append(ended(stop, "\"\$B.auto\""))
        append(LIKE)
        // Everything in place, to stand aside as person $1's; "q": a slot or a place, by its own ending
        append("off() { for e in ${OWN.joinToString(" ")}; do S=\"\$P\$e\"; rm -f .pass.srm; if [ -f \"\$S\" ]; then cp \"\$S\" .pass.srm && cmp -s \"\$S\" .pass.srm && like \"\$S\" .pass.srm && touch -r \"\$S\" .pass.srm && mv -f .pass.srm \"\$B.by\$1\$e\" || { rm -f .pass.srm; return 1; }; fi; done; ")
        append("for f in \"\$B\"*; do [ -f \"\$f\" ] || continue; r=\"\${f#\"\$B\"}\"; case \"\$r\" in .by*|.who*|.turn*) continue;; .auto*) n=\".by\$1\${r#.auto}\";; *) n=\".by\$1.q\$r\";; esac; mv -f \"\$f\" \"\$B\$n\" || return 1; done; return 0; }; ")
        // Person $1's own, back in place; [$2] the game's own save counts as newer than any copy
        append("on() { m=\"\$B.by\$1\"; for f in \"\$m\".q*; do [ -f \"\$f\" ] || continue; mv -f \"\$f\" \"\$B\${f#\"\$m\".q}\" || return 1; done; ")
        append("if [ -f \"\$m.png\" ]; then mv -f \"\$m.png\" \"\$B.auto.png\" || return 1; fi; if [ -f \"\$m\" ]; then mv -f \"\$m\" \"\$B.auto\" || return 1; fi; ")
        append("for e in ${OWN.joinToString(" ")}; do if [ -f \"\$m\$e\" ]; then [ -n \"\$2\" ] && touch \"\$m\$e\"; mv -f \"\$m\$e\" \"\$P\$e\" || return 1; fi; done; ")
        // (a full box can't write a new word: the turn's own then says it)
        append("echo \"\$1\" > \"\$B.who.new\" && [ \"\$(cat \"\$B.who.new\")\" = \"\$1\" ] && mv -f \"\$B.who.new\" \"\$B.who\" && rm -f \"\$B.turned\"; return 0; }; ")
        append("who() { w=\$(cat \"\$B.turned\" 2>/dev/null); w=\"\${w#*>}\"; [ -n \"\$w\" ] || w=\$(cat \"\$B.who\" 2>/dev/null); echo \"\${w:-\$1}\"; }; ")
        append("turn() { w=\$(who \"\$1\"); if [ -f \"\$B.turned\" ]; then on \"\$w\" \"\$2\" || return 1; fi; ")
        append("[ \"\$w\" = $to ] && return 0; echo \"\$w>$to\" > \"\$B.turn\"; [ \"\$(cat \"\$B.turn\" 2>/dev/null)\" = \"\$w>$to\" ] || { rm -f \"\$B.turn\"; return 1; }; ")
        append("off \"\$w\" && mv -f \"\$B.turn\" \"\$B.turned\" && on $to \"\$2\" && { fsync . 2>/dev/null; return 0; }; }; ")
        append("W=\$(who $from); ")
        for (c in copies.distinct()) if (c != dir) append("( cd ${quote(c)} 2>/dev/null || exit 0; turn \"\$W\" ) || { echo not; exit; }; ")
        append("turn \"\$W\" new && echo yours || echo not")
    }

    /**
     * The same on a made-up game in a folder of its own under [dir], with [startAtScript] after it: says
     * "proven" where this box's shell does each step as meant, "no" where not, "later" where there is no
     * folder yet. Asked once before anybody's saves are moved at all.
     */
    fun proofScript(dir: String): String = buildString {
        val t = "$dir/.neonproof"
        fun q(end: String) = quote("$t/x$end")
        fun has(end: String, what: String) = "[ \"\$(cat ${q(end)} 2>/dev/null)\" = $what ]"
        append("[ -d ${quote(dir)} ] || { echo later; exit; }; rm -rf ${quote(t)}; mkdir ${quote(t)} || { echo no; exit; }; ")
        for ((end, what) in listOf(".state.auto" to "a", ".srm" to "s", ".state" to "k", ".state.by2" to "b", ".state.by2.srm" to "t")) append("printf $what > ${q(end)}; ")
        append("( ${handOverScript(t, "x", 1, 2)} ) >/dev/null; ok=; ")
        append("${has(".state.auto", "b")} && ${has(".srm", "t")} && ${has(".state.by1", "a")} && ${has(".state.by1.srm", "s")} && ${has(".state.by1.q", "k")} && [ ! -e ${q(".state")} ] && ok=1; ")
        append("( ${startAtScript(t, "x", by(1))} ) >/dev/null; ${has(".state.auto", "a")} && ${has(".state.was", "b")} && ${has(".srm", "s")} || ok=; ")
        append("rm -rf ${quote(t)}; [ -n \"\$ok\" ] && echo proven || echo no")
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
    internal fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
