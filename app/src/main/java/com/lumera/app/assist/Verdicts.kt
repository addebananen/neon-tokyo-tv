package com.lumera.app.assist

/** What somebody thought of a film, as the box keeps it: not for them, liked, loved. */
enum class Verdict { NotForMe, Like, Love }

/**
 * What is meant by what one says of a film. Words of praise and of blame are weighed, "inte" and
 * "not" turn the word after them, "riktigt" and "really" make it weigh more; a grade ("fyra av
 * fem", "8 out of 10") counts as said. Null when nothing in it says good or bad: then it was not
 * about what one thought, and nothing is kept.
 */
object Verdicts {
    private val praise = mapOf(
        3 to "fantastisk fantastiskt fantastic amazing incredible masterpiece mästerverk mästerlig underbar underbart otrolig otroligt outstanding perfekt perfect älskade älskar loved love suverän suveränt grym grymt magisk magiskt magical bäst bästa best brilliant briljant wow awesome episk epic tårar rockade rockar rocks rocked ägde äger klockren klockrent mästerligt",
        2 to "jättebra skitbra superbra toppen great excellent wonderful superb stark starkt beautiful vacker vackert gripande rörande kanon kanonbra skitkul jätterolig asbra",
        1 to "bra good nice fin fint gillade gillar liked like enjoyed kul rolig roligt fun funny spännande exciting smart mysig mysigt cozy sevärd okej-plus snygg snyggt interesting intressant intressanta underhållande entertaining tyckte-om värd worth"
    ).flatMap { (v, s) -> s.split(' ').map { it to v } }.toMap()
    private val blame = mapOf(
        -3 to "hatade hatar hated hate avskydde usel uselt värdelös värdelöst awful terrible horrible worst sämst sämsta skit kass kasst trash garbage sög suger sucks sucked floppade blew fruktansvärd fruktansvärt katastrof",
        -2 to "dålig dåligt bad trist trista boring tråkig tråkigt tråkiga seg segt somnade asleep slow långsam långsamt meningslös pointless besvikelse disappointing besviken disappointed overrated överskattad stupid dum dumt fånig",
        -1 to "sådär meh mediocre medelmåttig svag svagt weak konstig konstigt rörig rörigt messy förutsägbar predictable"
    ).flatMap { (v, s) -> s.split(' ').map { it to v } }.toMap()
    private val not = setOf("inte", "not", "ej", "aldrig", "never", "didn't", "didnt", "wasn't", "wasnt", "isn't", "knappast", "hardly")
    private val more = setOf("riktigt", "verkligen", "väldigt", "jätte", "otroligt", "really", "very", "so", "så", "super", "absolutely", "sjukt", "extremely", "jävla", "jävligt", "fucking", "helt", "sinnessjukt", "fruktansvärt", "galet", "insanely", "ruskigt")
    private val too = setOf("för", "too", "alldeles")

    private val STRONG = Regex("^(skit|jätte|as|super|svin|ur|dö|grym|mega|sjukt|hur|kanon|riktigt)(?=\\p{L}{3,})")
    private fun worth(x: String): Int? = praise[x] ?: blame[x]
        // ("skitdålig", "svinbra": the front only makes it weigh more)
        ?: STRONG.replace(x, "").takeIf { it != x }?.let { praise[it] ?: blame[it] }?.let { if (it > 0) it + 1 else it - 1 }

    /** It begins with praise or blame, or with what makes them weigh more. */
    fun weighs(w: List<String>): Boolean { val k = w.indexOfFirst { it !in more && it !in not && it !in setOf("lite", "ganska", "rätt", "helt", "a", "bit", "inte", "för", "too", "kind", "of", "pretty") }; return k >= 0 && worth(w[k]) != null }

    private val PHRASES = listOf(
        "inget vidare|inte mycket att ha|inget för mig|inte (?:min|vår) (?:grej|smak|typ|stil)|inget speciellt|inte så mycket att se|slöseri med tid|tidsslöseri|kunde varit bättre|lämnade mig kall|inte värd\\S* (?:att se|tiden)|not (?:for me|my thing|my cup of tea|my type)|nothing special|(?:a )?waste of time|could have been better|not worth (?:it|watching)" to Verdict.NotForMe,
        "(?:helt )?(?:okej|ok|okay)|över förväntan|bättre än (?:jag trodde|väntat)|helt klart sevärd|värd\\S* (?:att se|tiden)|inte (?:så )?(?:dum|tokig|pjåkig)\\S*|inte (?:illa|dålig\\S*)|not bad(?: at all)?|better than (?:i )?expected|worth (?:it|watching)|pretty good" to Verdict.Like,
        "bland det bästa jag sett|(?:den |det )?bästa (?:jag|vi) (?:har )?sett(?: på länge)?|(?:min )?nya favorit|(?:the )?best (?:thing )?i've (?:ever )?seen|new favou?rite|gåshud|goosebumps" to Verdict.Love
    ).map { re("^(?:(.+?) )?(?:(?:det |den )?(?:var|va|är|was|is|it was|it's) )?(?:${it.first})$") to it.second }

    /** What is said in a phrase rather than a word: "inget vidare", "not my thing"; and of what, when that was said. */
    fun phrase(s: String): Pair<Verdict, String?>? { for ((r, v) in PHRASES) r.find(s)?.let { m -> val t = m.groupValues[1].trim(); if (t.split(' ').size <= 6 && (t.isNotEmpty() || s !in setOf("okej", "ok", "okay"))) return v to t.takeIf { it.isNotEmpty() && it !in more } }; return null }

    fun of(text: String): Verdict? {
        val w = SpokenTime.words(text)
        phrase(w.joinToString(" "))?.let { return it.first }
        val turnsAt = w.indexOfLast { it == "men" || it == "but" }
        var sum = 0f
        var said = false
        w.forEachIndexed { i, x ->
            // ("otroligt bra": the first only makes the second weigh more)
            val next = w.getOrNull(i + 1)
            if (x in more && next != null && worth(next) != null) return@forEachIndexed
            // ("för lång", "too scary": whatever it was, it was too much of it)
            val v = worth(x) ?: (if (w.getOrNull(i - 1) in too && MUCH.containsMatchIn(x)) -1 else return@forEachIndexed)
            said = true
            val near = w.subList(maxOf(0, i - 3), i)
            val turned = near.any { it in not } && !(near.lastOrNull() == "bara")
            val much = near.takeLast(2).any { it in more }
            var n = v.toFloat()
            if (turned) n = if (v > 0) -1.5f - 0.3f * (v - 1) else 1f
            // ("för spännande", "too slow": too much of anything is a fault)
            else if (near.lastOrNull() in too && v in 1..2) n = -1f
            else if (much) n += if (v > 0) 1f else -1f
            // (what comes after "men" is what one means most)
            if (turnsAt >= 0) n *= if (i > turnsAt) 1.4f else 0.5f
            sum += n
        }
        if (!said) return null
        return when {
            sum >= 2.5f -> Verdict.Love
            sum > 0f -> Verdict.Like
            sum < 0f -> Verdict.NotForMe
            else -> Verdict.Like
        }
    }

    private val MUCH = Regex("^(?:lång|kort|läskig|våldsam|barnslig|sorglig|mörk|svår|komplicerad|blodig|gullig|long|short|scary|violent|childish|sad|dark|complicated|gory|weird|loud|cheesy|mycket|much)")

    /** "Dune en fyra av fem", "interstellar 9 out of 10", "fem stjärnor": the grade, and what it was given to. */
    fun grade(w: List<String>): Pair<Verdict, String?>? {
        for (i in w.indices) {
            val one = w[i].removeSuffix("a").let { x -> SpokenTime.number(listOf(w[i]), 0)?.first ?: mapOf("femm" to 5, "fyr" to 4, "tre" to 3, "tv" to 2, "ett" to 1, "sju" to 7, "åtta" to 8, "ni" to 9, "ti" to 10)[x] } ?: continue
            if (one !in 0..10) continue
            var k = i + 1
            val of = if (w.getOrNull(k) in setOf("av", "of") || w.getOrNull(k) == "out" && w.getOrNull(k + 1) == "of") {
                if (w[k] == "out") k++
                SpokenTime.number(w, k + 1)?.also { k += 1 + it.second }?.first
            } else if (w.getOrNull(k)?.startsWith("stjärn") == true || w.getOrNull(k)?.startsWith("star") == true) 5.also { k++ } else null
            if (of == null || of !in setOf(5, 6, 10) || one > of) continue
            val share = one.toFloat() / of
            val rest = (w.take(i) + w.drop(k)).filterNot { it in setOf("en", "a", "an", "to", "till", "betyget", "betyg", "på") }.joinToString(" ").trim()
            return (if (share >= 0.85f) Verdict.Love else if (share >= 0.58f) Verdict.Like else Verdict.NotForMe) to rest.ifEmpty { null }
        }
        return null
    }

    /** What was said about it, in kinds of film: what a "för läskig" or a "så rolig" tells of the next one (kind to -1 or 1). */
    fun kinds(text: String): Map<String, Int> {
        val w = SpokenTime.words(text)
        val out = HashMap<String, Int>()
        w.forEachIndexed { i, x ->
            val kind = when {
                x.startsWith("läskig") || x == "scary" || x.startsWith("otäck") -> "Horror"
                x.startsWith("rolig") || x == "funny" || x == "hilarious" || x.startsWith("skratt") -> "Comedy"
                x.startsWith("romantisk") || x == "romantic" -> "Romance"
                x.startsWith("spännande") || x == "thrilling" || x == "tense" -> "Thriller"
                x.startsWith("våldsam") || x == "violent" || x == "gory" -> "Horror"
                x.startsWith("sorglig") || x == "sad" -> "Drama"
                else -> return@forEachIndexed
            }
            val near = w.subList(maxOf(0, i - 3), i)
            out[kind] = if (near.lastOrNull() in too || near.any { it in not }) -1 else if (kind == "Horror" && x.startsWith("våld")) -1 else 1
        }
        return out
    }
}
