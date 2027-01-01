package com.lumera.app.os

import com.lumera.app.os.RetroSaveFiles.quote

/**
 * Neon Tokyo OS: a classic game's own memory, day by day (plain Kotlin, no Android). RetroArch keeps
 * one battery save of a game and writes over it, so a save deleted in the game, a wrong slot or a
 * memory card that went bad was gone for good. As the saves are copied beside the games
 * ([RetroStage.savesSync]) each new one is kept as it was too, in "Earlier/<game>/<seconds>.p<person>.srm"
 * beside the copy: one for each forty minutes or so of saving, and the latest, [MOST] in all. The game's channel starts it
 * from any of them ([startScript]).
 *
 * And what a power cut left half written is put right there: a save state cut off, or a memory with
 * nothing in it where the copy has something, is taken from the copy ([RetroStage.savesSync]'s `heal`).
 */
object RetroVault {
    /** The folder beside a console's copied saves that the earlier ones are in. */
    const val FOLDER = "Earlier"

    /** How many of one game's are kept, for each person. */
    const val MOST = 40

    /** Memories larger than this (bytes) aren't kept day by day. */
    private const val LARGEST = 2 * 1024 * 1024

    /** The endings kept: a game's memory, not its clock (that alone changes every second). */
    private val KEPT = RetroSaveFiles.OWN - ".rtc"

    /** The memory of [seconds] (since 1970), as a slot of the game's: it opens at its title with that in it. */
    fun slot(seconds: Long): Int = -seconds.toInt()

    /** When [slot]'s memory is from (seconds), or null for any other slot. */
    fun secondsOf(slot: Int): Long? = (-slot.toLong()).takeIf { it > 100_000_000L }

    /**
     * The shell functions [RetroStage.savesSync] keeps and heals with:
     * `bad f` : f is a save state cut off, or a memory with nothing in it (all of one of two empty bytes);
     * `mem f` : f is a game's own memory; `kept f folder own-folder`: f, a memory, kept day by day in folder.
     */
    val FUNCTIONS: String = buildString {
        // (a box whose shell lacks what a file is judged by judges none: nothing is healed there)
        append("judge=; [ \"\$(printf 'x' | od -An -tx1 2>/dev/null | tr -d ' \\n0f*')\" = 78 ] && [ \"\$(printf 'MEM END ....' | tail -c 8 2>/dev/null | head -c 3)\" = END ] && [ \"\$(printf 'RASTATE.' | head -c 7)\" = RASTATE ] && judge=1; ")
        append("mem() { case \"\$1\" in *.state*) return 1;; ${KEPT.joinToString("|") { "*$it" }}) return 0;; esac; return 1; }; ")
        // (RetroArch writes a state from its head to the word END; one written packed has no such words and is let be)
        append("bad() { [ -n \"\$judge\" ] || return 1; [ -s \"\$1\" ] || return 0; case \"\$1\" in *.png|*.who|*.from|*.turn*) return 1;; esac; ")
        append("if mem \"\$1\"; then [ -z \"\$(od -An -tx1 \"\$1\" | tr -d ' \\n0f*' | head -c 1)\" ]; return; fi; ")
        append("[ \"\$(head -c 7 \"\$1\" 2>/dev/null | tr -d '\\0')\" = RASTATE ] || return 1; [ \"\$(tail -c 8 \"\$1\" | head -c 3)\" != END ]; }; ")
        append("kept() { x=\"\${1##*/}\"; e=\".\${x##*.}\"; g=\"\${x%\"\$e\"}\"; o=\"\$2/$FOLDER/\$g\"; ")
        append("[ \$(stat -c %s \"\$1\") -le $LARGEST ] || return 0; w=\$(cat \"\$3/\$g.state.who\" 2>/dev/null); w=p\${w:-0}; ")
        append("y=\$(stat -c %Y \"\$1\"); l=; b=; c=0; for k in \"\$o\"/*.\$w\"\$e\"; do [ -f \"\$k\" ] || continue; b=\$l; l=\$k; c=\$((c+1)); done; ")
        append("[ -n \"\$l\" ] && cmp -s \"\$1\" \"\$l\" && return 0; ")
        append("mkdir -p \"\$o\" && cp -p \"\$1\" \"\$o/.new\" && cmp -s \"\$1\" \"\$o/.new\" || { rm -f \"\$o/.new\"; return 0; }; ")
        // (one soon after the one before it goes as another comes soon after it: the last of an evening stays)
        append("at() { v=\"\${1##*/}\"; echo \"\${v%%.*}\"; }; ")
        append("if [ -n \"\$b\" ] && [ \$((\$(at \"\$l\") - \$(at \"\$b\"))) -lt 2400 ] && [ \$((y - \$(at \"\$l\"))) -lt 2400 ]; then rm -f \"\$l\" \"\${l%\"\$e\"}.png\"; c=\$((c-1)); fi; ")
        append("mv -f \"\$o/.new\" \"\$o/\$y.\$w\$e\"; a=\"\$3/\$g.state.auto.png\"; ")
        append("if [ -f \"\$a\" ] && [ \$(stat -c %s \"\$a\") -le 2500000 ] && v=\$((y - \$(stat -c %Y \"\$a\"))) && [ \$v -lt 3600 ] && [ \$v -gt -3600 ]; then cp -p \"\$a\" \"\$o/\$y.\$w.png\"; fi; ")
        append("for k in \"\$o\"/*.\$w\"\$e\"; do [ \$c -ge $MOST ] || break; rm -f \"\$k\" \"\${k%\"\$e\"}.png\"; c=\$((c-1)); done; ")
        append("chown -R \"\$bo\" \"\$2/$FOLDER\"; chmod -R u+rwX,g+rwX \"\$2/$FOLDER\"; chcon -R \"\$bc\" \"\$2/$FOLDER\" 2>/dev/null; return 0; }; ")
        // `newer f`: where the game of the memory f was left is from well before it: it goes among the places
        // before, with the memory it had (the copy's). A place cut off is taken from the copy.
        append("newer() { q=\"\${1%.*}\"; Q=\"\$B/\${q#\"\$N\"/}\"; a=\"\$q.state.auto\"; [ -f \"\$a\" ] || return 1; bad \"\$a\" && a=\"\$Q.state.auto\"; [ -s \"\$a\" ] && ! bad \"\$a\" || return 1; ")
        append("[ \$((\$(stat -c %Y \"\$1\") - \$(stat -c %Y \"\$a\"))) -gt 20 ] || return 1; ")
        append("for e in '' .png ${RetroSaveFiles.OWN.joinToString(" ")}; do for m in 'was2 was3' 'was was2'; do rm -f \"\$q.state.\${m#* }\$e\"; [ -f \"\$q.state.\${m% *}\$e\" ] && mv -f \"\$q.state.\${m% *}\$e\" \"\$q.state.\${m#* }\$e\"; done; done; ")
        append("cp -p \"\$a\" \"\$q.state.was\" && cmp -s \"\$a\" \"\$q.state.was\" || return 1; [ -f \"\$a.png\" ] && cp -p \"\$a.png\" \"\$q.state.was.png\"; ")
        append("for e in ${RetroSaveFiles.OWN.joinToString(" ")}; do [ -f \"\$Q\$e\" ] && cp -p \"\$Q\$e\" \"\$q.state.was\$e\"; done; ")
        append("rm -f \"\$q.state.auto\" \"\$q.state.auto.png\" \"\$Q.state.auto\" \"\$Q.state.auto.png\"; return 0; }; ")
    }

    /**
     * The ones of [at] (when each is from, ms, the latest first) worth a row: every one of the last two days,
     * the last of each day before that.
     */
    fun worth(at: List<Long>, now: Long, zoneOffsetMs: Long = 0L): List<Long> {
        fun day(t: Long) = Math.floorDiv(t + zoneOffsetMs, 86_400_000L)
        return at.filterIndexed { i, t -> day(now) - day(t) < 2 || i == 0 || day(at[i - 1]) != day(t) }
    }

    /**
     * What the earlier memories of [base] are, in [copy] (the console's copied saves): the lines
     * [RetroSaveFiles.parse] reads, each a slot by [slot], then "done". Those of [people] ("0" for one from
     * before anybody was noted), not one that is what the game has in it now ([stem], in [dir]). [pictures]:
     * with the screen it was left at then. [only]: that one alone.
     */
    fun script(dir: String, copy: String, base: String, stem: String, people: List<Int>, pictures: Boolean, only: Int? = null): String = buildString {
        append("o=${quote("$copy/$FOLDER/$base")}; n=${quote("$dir/$stem")}; ")
        append("for f in \"\$o\"/*; do case \"\$f\" in ${people.joinToString("|") { p -> KEPT.joinToString("|") { "*.p$p$it" } }}) ;; *) continue;; esac; [ -s \"\$f\" ] || continue; e=\".\${f##*.}\"; ")
        append("s=\"\${f##*/}\"; s=\"\${s%%.*}\"; ")
        if (only != null) append("[ \"\$s\" = ${secondsOf(only)} ] || continue; ") else append("cmp -s \"\$f\" \"\$n\$e\" && continue; ")
        append("p=''; ")
        if (pictures) append("[ -f \"\${f%\"\$e\"}.png\" ] && p=\$(base64 -w 0 \"\${f%\"\$e\"}.png\" 2>/dev/null); ")
        append("echo \"slot|-\$s|\$s|\$p\"; done; echo done")
    }

    /**
     * The shell script that has [base] in [dir] open at its title with the memory of [slot] in it: where it
     * was left is set aside first, with the memory it had then ([RetroSaveFiles.PLACES]), and that memory is
     * kept among the earlier ones too, so neither is lost. Says "set", else "not" with all as it was.
     */
    fun startScript(dir: String, copy: String, base: String, slot: Int, people: List<Int>, stop: String? = null): String = buildString {
        val auto = quote("./" + RetroSaveFiles.stateName(base, RetroSaveFiles.AUTO))
        val from = "${quote("$copy/$FOLDER/$base/${secondsOf(slot) ?: 0}")}.p"
        append("cd ${quote(dir)} 2>/dev/null || { echo not; exit; }; C=${quote(copy)}; bo=\$(stat -c %u:%g \"\$C\" 2>/dev/null); bc=\$(ls -Zd \"\$C\" 2>/dev/null | awk '{print \$1}'); ")
        append(RetroSaveFiles.ended(stop, auto))
        append(RetroSaveFiles.placed(base))
        append(FUNCTIONS)
        append("g=; for w in ${people.joinToString(" ")}; do for e in ${KEPT.joinToString(" ")}; do f=$from\$w\$e; [ -s \"\$f\" ] || continue; ")
        append("rm -f .mem\$e; cp \"\$f\" .mem\$e && cmp -s \"\$f\" .mem\$e || { rm -f .mem.*; echo not; exit; }; g=1; done; done; [ -n \"\$g\" ] || { echo not; exit; }; ")
        append("for e in ${KEPT.joinToString(" ")}; do t=${quote("./$base")}\$e; [ -f .mem\$e ] && [ -f \"\$t\" ] && kept \"\$t\" \"\$C\" .; done; ")
        append("fsync .mem.* 2>/dev/null; aside || { rm -f .mem.*; echo not; exit; }; ")
        append("r=.; for t in ${quote("./$base")}.*; do [ -f \"\$t\" ] && r=\$t && break; done; ")
        append("for e in ${KEPT.joinToString(" ")}; do [ -f .mem\$e ] || continue; like \"\$r\" .mem\$e; touch .mem\$e; mv -f .mem\$e ${quote("./$base")}\$e; done; ")
        val c = quote(copy + "/" + RetroSaveFiles.stateName(base, RetroSaveFiles.AUTO))
        append("rm -f $c $c.png; touch ${quote("./$base.state.from")}; [ -e $auto ] && echo not || echo set")
    }
}
