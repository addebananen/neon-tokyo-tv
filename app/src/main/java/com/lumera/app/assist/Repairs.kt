package com.lumera.app.assist

/**
 * People do not speak in sentences: they begin again, put themselves right in the middle, and ask
 * for two things at once. This is taken care of before the meaning is looked for.
 */
internal object Repairs {
    private val hums = setOf("eh", "öh", "äh", "uh", "um", "uhm", "hmm", "hm", "ehm", "öhm", "mm", "asså", "alltså")
    /** What one begins a wish with: said twice, the first was only a start. */
    private val begins = listOf("jag vill", "jag skulle", "vi vill", "kan du", "kan vi", "kan jag", "skulle du", "ska vi", "sätt en", "sätt på", "ställ en", "stäng av", "påminn mig", "väck mig", "i want", "i'd like", "can you", "could you", "set a", "turn on", "turn off", "turn the", "remind me", "wake me", "jag tänkte", "vad är", "vad har", "när är", "what is", "what's the")

    private val no = "(?:nej|nä|nää|näe|nejvänta|nope)"
    private val sorry = "(?:vänta|förlåt|ursäkta|jag menar|jag menade|menar jag|jag mena|snarare|rättare sagt|eller|sorry|wait|i mean|i meant|make that|make it|rather|actually|det ska vara|det blir|blir det|säg)"
    private val turn = re("(?<=\\S )(?:$no(?: $no)*(?: $sorry)*|(?:jag menar|jag menade|menar jag|rättare sagt|förlåt|ursäkta|i mean|i meant|no wait|wait no|no sorry|sorry|no make that|no i mean|make that)(?: $sorry)*|no(?= (?:\\d+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|forty|fifty|sixty|half|at|for|in|on)\\b))(?= \\S)")
    private val calledOff = re("^.+ $no(?: $no)*(?: (?:vänta|förlåt|glöm det|glöm|strunta i det|skit i det|det var inget|inget|avbryt|sorry|wait|never mind|forget it|cancel(?: that)?|ta bort det|tack))*$|^.+ (?:glöm det|strunta i det|skit i det|det var inget|never mind|nevermind|forget it)$")

    /** [w] with its hums gone and a wish begun twice begun once. */
    fun restarted(w: List<String>): List<String> {
        var l = w.filterNot { it in hums }.ifEmpty { w }
        // ("jag jag vill", "the the")
        l = l.filterIndexed { i, x -> i == 0 || x != l[i - 1] || x.length > 4 || x.any(Char::isDigit) || x == "ha" || SpokenTime.number(listOf(x), 0) != null }
        for (b in begins) {
            val (p, q) = b.split(' ')
            if (l.size < 5 || l[0] != p) continue
            val k = (1..minOf(6, l.size - 3)).lastOrNull { l[it] == p && l[it + 1] == q } ?: continue
            // ("jag vill att du ... kan du": only the same beginning again, or the first broken off at once)
            if (l[1] == q || k == 1) return l.drop(k)
        }
        return l
    }

    private val LEADS_ON = ("på i till för om med att och eller en ett den de det min mitt jag vill se är har klockan sätt ställ påminn mig spela starta öppna visa nej vänta eh öh ehm " +
        "the a an to for at on in with and or my of set play watch open start want i is remind me no wait uh um").split(' ').toSet()

    /** A sentence that stops here is not over: "sätt en timer på", "jag vill se". */
    fun leadsOn(s: String): Boolean = SpokenTime.words(s).let { w -> w.size in 2..14 && w.last() in LEADS_ON && !(w.last() in setOf("på", "on", "i", "in", "om") && w[0] in setOf("sätt", "turn", "slå", "släck", "tänd", "lamporna", "ljuset")) }

    /** It was asked for and then called off: "stäng av... nej, glöm det". */
    fun off(s: String) = calledOff.matches(s)

    /**
     * "en timer på fem, nej vänta, tio minuter" is ten minutes; "jag vill se Dune, nej, Interstellar"
     * is Interstellar. [means]: whether words on their own are a whole wish, and [name] what a
     * sentence names.
     */
    fun corrected(s: String, means: (String) -> Boolean, name: (String) -> String?): String {
        val m = turn.findAll(s).lastOrNull() ?: return s
        val before = corrected(s.take(m.range.first).trim(), means, name)
        val after = s.drop(m.range.last + 1).trim().replace(re("^(?:$sorry )+"), "")
        if (before.isEmpty() || after.isEmpty()) return s
        // (nothing was asked for yet: "i want to watch sorry to bother you" is a name, "jag vill se, nej, Dune" only a start)
        if (!means(before)) return if (re("\\b$no\\b").containsMatchIn(m.value)) "$before $after" else s
        val a = before.split(' '); val b = after.split(' ')
        // ("klockan åtta, nej nio, att ringa mamma": the number put right, and the rest as it was)
        SpokenTime.number(b, 0)?.second?.let { k -> if (k < b.size && b[k] in setOf("att", "för", "om", "for", "to") && !means(after)) return corrected("$before nej ${b.take(k).joinToString(" ")}", means, name) + " " + b.drop(k).joinToString(" ") }
        val length = SpokenTime.length(b); val number = SpokenTime.number(b, 0)
        val bare = length != null && length.from <= 1 || number != null && number.second == b.size
        if (!bare && means(after)) return after
        // ("i köket, nej i hallen", "på fredag, nej på lördag": from the same small word on)
        if (!bare || length == null) { val k = a.indexOfLast { it == b[0] && it !in setOf("en", "ett", "a") }; if (k > 0) return (a.take(k) + b).joinToString(" ") }
        val today = java.time.LocalDate.of(2027, 1, 1)
        // a length for a length, an hour for an hour, a number for a number
        if (bare) {
            val rest = if (length != null) b.drop(length.from) else b
            val old = SpokenTime.length(a)
            if (old != null) {
                if (length != null) return (a.take(old.from) + rest + a.drop(old.to)).joinToString(" ")
                // ("tio minuter, nej femton": the minutes stay)
                val n = SpokenTime.number(a, old.from)
                if (n != null) return (a.take(old.from) + rest + a.drop(old.from + n.second)).joinToString(" ")
            }
            SpokenTime.clockAt(a)?.let { return (a.take(it.first) + rest + a.drop(it.last + 1)).joinToString(" ") }
            val k = a.indices.lastOrNull { SpokenTime.number(a, it) != null && a[it] !in setOf("en", "ett", "a", "an") }
            if (k != null) return (a.take(k) + rest + a.drop(k + SpokenTime.number(a, k)!!.second)).joinToString(" ")
            return s
        }
        SpokenTime.clockAt(listOf("klockan") + b)?.takeIf { it.last == b.size }?.let { _ -> SpokenTime.clockAt(a)?.let { return (a.take(it.first) + b.dropWhile { x -> x == "klockan" } + a.drop(it.last + 1)).joinToString(" ") } }
        SpokenTime.day(b, today)?.takeIf { it.from == 0 }?.let { SpokenTime.day(a, today)?.let { d -> return (a.take(d.from) + b + a.drop(d.to)).joinToString(" ") } }
        name(before)?.let { n -> val k = before.lastIndexOf(n); if (k > 0) return before.take(k) + after + before.drop(k + n.length) }
        return s
    }

    private val join = re("(?<=\\S )(?:och|and|samt|plus|å)(?: (?:sen|sedan|då|then|also|också|så))?(?= \\S)|(?<=\\S )(?:sen|sedan|then)(?= \\S)")
    private const val DOES = "(?:tänd|släck|dimma|dämpa|sätt|ställ|stäng|slå|öppna|starta|spela|kör|höj|sänk|pausa|pause|visa|väck|påminn|sök|gör|byt|dra|lägg|ge|turn|switch|set|open|play|start|put|show|dim|raise|lower|make|remind|wake|mute|stop|stoppa|avbryt|cancel|jag vill (?:se|spela|titta|kolla|lyssna)|i want to (?:watch|play|see)|titta på|kolla på|berätta|säg|vad|what|god natt|godnatt|good night)"
    private val begun = re("^(?:(?:kan du|can you|snälla|please|hej|ok|okej) )*$DOES\\b")

    /** "för pizzan tolv minuter och pastan åtta minuter", "två timrar, en på fem och en på tio": each a sentence of its own. */
    fun timers(w: List<String>): List<String>? {
        // "tio för pastan och fem för såsen"
        re("^(?:timer |en timer |två timrar |sätt (?:en |två )?(?:timer|timrar) |ställ (?:en |två )?(?:timer|timrar) )?(?:på )?(.+?)( minut\\S*)? (?:för|till|for) (.+?) (?:och|and|å) (.+?)( minut\\S*)? (?:för|till|for) (.+)$").find(w.joinToString(" "))?.groupValues?.let { g ->
            fun whole(x: String) = x.split(' ').let { n -> SpokenTime.number(n, 0)?.second == n.size }
            if (whole(g[1]) && whole(g[4])) return listOf("timer ${g[1]} minuter för ${g[3]}", "timer ${g[4]} minuter för ${g[6]}")
        }
        if (w.none { it.startsWith("timer") || it.startsWith("timrar") }) return null
        val first = SpokenTime.length(w) ?: w.indices.firstOrNull { it > 1 && w[it - 1] == "på" && SpokenTime.number(w, it) != null }?.let { SpokenTime.Found(0L, it, it + SpokenTime.number(w, it)!!.second) } ?: return null
        if (w.getOrNull(first.to) !in setOf("och", "and", "å")) return null
        val rest = w.drop(first.to + 1).filterNot { it in setOf("en", "one", "ett", "till", "another", "timer") }
        val lead = w.take(first.to).filterNot { it in setOf("två", "två", "two", "2", "timrar", "timers", "timer", "sätt", "ställ", "starta", "set", "start", "en", "one", "a") }
        val n = SpokenTime.length(rest)
        val more = if (n != null) rest.joinToString(" ") else if (rest.size <= 3 && rest.isNotEmpty() && SpokenTime.number(rest, rest.size - 1) != null) rest.joinToString(" ") + (if ("minutes" in w) " minutes" else " minuter") else return null
        if (rest.size > 6) return null
        val one = lead.joinToString(" ") + if (first.value == 0L) " minuter" else ""
        return listOf("timer $one", "timer $more")
    }

    /** "släck lampan och sätt på Interstellar": the places where one wish may end and another begin. */
    fun halves(s: String): List<Pair<String, String>> = join.findAll(s).mapNotNull { m ->
        val a = s.take(m.range.first).trim(); val b = s.drop(m.range.last + 1).trim()
        if (begun.containsMatchIn(b) && (a.contains(' ') || a in setOf("pausa", "pause", "släck", "tänd")) && (b.contains(' ') || b in setOf("släck", "tänd", "pausa", "pause", "mute"))) a to b else null
    }.toList()
}
