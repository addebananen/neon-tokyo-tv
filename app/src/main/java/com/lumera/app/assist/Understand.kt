package com.lumera.app.assist

import java.time.ZonedDateTime

/** A film or a series the box knows by name. */
data class Title(val id: String, val type: String, val name: String, val poster: String = "", val background: String = "", val worth: Float = 0f)

/** Something to start: a game or an app, by its own key. */
data class Thing(val key: String, val name: String, val worth: Float = 0f)

/** The names on this box, for the one who is watching. */
class Library(val films: List<Title> = emptyList(), val games: List<Thing> = emptyList(), val apps: List<Thing> = emptyList(), val people: List<String> = emptyList()) {
    // (made ready once: thousands of names, and a sentence asks for them several times)
    internal val filmNames by lazy { films.map { it to SoundAlike.name(it.name) } }
    internal val gameNames by lazy { games.map { it to SoundAlike.name(it.name) } }
    internal val appNames by lazy { apps.map { it to SoundAlike.name(it.name) } }
}

/** What was meant: the ask, and the one on this box it is about. */
/** [then]: a second wish said in the same breath. */
data class Meaning(val ask: Ask, val swedish: Boolean, val text: String, val film: Title? = null, val game: Thing? = null, val app: Thing? = null, val then: Meaning? = null)

/**
 * From what the ears heard, in several readings, to what is meant: the likeliest reading that
 * makes sense on this box. "jag vill se inte ställar" makes none until Interstellar, which it
 * sounds like, is among the films; then it does.
 */
object Understand {
    private const val NONE = 0.35f
    private const val NAMELESS = 0.12f

    /** [free]: what the ears wrote with nothing to lean on; it keeps a name the box has never heard of, a song, a word to look for. */
    fun of(readings: List<Pair<String, Float>>, library: Library, now: ZonedDateTime, name: String? = null, swedishBefore: Boolean = true, free: String? = null, near: Nearby? = null): Meaning {
        val m = leaned(readings, library, now, name, swedishBefore, near)
        if (free.isNullOrBlank()) return m
        val a = m.ask
        val named = a is Ask.Play && a.kind == Ask.Kind.Music || a is Ask.Find || a is Ask.Open && m.app?.name?.lowercase() in PLAYERS
        if (!named && a !is Ask.Unknown || a is Ask.Unknown && a.sure) return m
        val t = respelled(free)
        val said = Sentence.read(t, now, name, swedishBefore)
        val b = said.ask
        fun long(x: Ask) = when (x) { is Ask.Play -> x.name.length; is Ask.Find -> x.query.length; else -> 0 }
        if (b is Ask.Play && b.app != null || b is Ask.Find) return if (long(b) > long(a) + 2) Meaning(b, m.swedish, t) else m
        if (a is Ask.Unknown && b !is Ask.Unknown) { val (x, fit) = about(said, t, library); if (fit != 0f) return x }
        return m
    }

    private val PLAYERS = setOf("youtube", "youtube music", "spotify")

    /** The small Swedish words an ear writes in English when what comes after them is English: "set poor" is "sätt på". */
    private val RESPELL = listOf(
        "^(?:\\S+ )?(?:set|sat|sett|shut|said) (?:poor|pool|po|paw|pour|for|por|pa|på)\\b" to "sätt på", "^(?:sir|sirk|sirke|sirky|shirk|surk|sök|söker) ?(?:k?efter|kefter|gefder|after|f?ter)\\b" to "sök efter",
        "^(?:sherry|cherry|show|share|sure|shur|kör|chair|cher) (?:i ?gong|egong|gong|igång|e gong)\\b" to "kör igång", "\\b(?:poor|po|paw|pour|por|pool|pa) (?=(?:you ?tube|spott?ify)\\b)" to "på ", "\\bspottify\\b" to "spotify", "\\byou tube\\b" to "youtube"
    ).map { re(it.first) to it.second }

    private fun respelled(s: String): String = RESPELL.fold(SpeechText.plain(s)) { x, (r, to) -> x.replace(r, to) }

    private fun leaned(readings: List<Pair<String, Float>>, library: Library, now: ZonedDateTime, name: String?, swedishBefore: Boolean, near: Nearby?): Meaning {
        var best: Meaning? = null
        var top = Float.NEGATIVE_INFINITY
        for ((text, sure) in readings) {
            if (text.isBlank()) continue
            val said = Sentence.read(text, now, name, swedishBefore)
            var (m, fit) = about(said, text, library)
            both(text, m, library, now, name, swedishBefore)?.let { m = it; fit = 1f }
            // (said to somebody else, or telling of something: then what it is rather like is no reason to act)
            val open = (m.ask as? Ask.Unknown)?.sure == false && !Asides.talk(SpokenTime.words(text).joinToString(" "))
            // (nothing a rule knows: what it is most like, of all one says to the box; of a word or two it has to be very like)
            if (open) near?.of(text, now)?.let { (a, how) -> if (how >= (if (SpokenTime.words(text).size <= 2) Nearby.SHORT else Nearby.ENOUGH)) { m = Meaning(a, said.swedish, text); fit = how - 0.9f } }
            // (nothing it knows: perhaps only the first word was heard wrong)
            if (open && m.ask is Ask.Unknown) mended(text)?.let { t ->
                val (m2, fit2) = about(Sentence.read(t, now, name, swedishBefore), t, library)
                // (never to turn things off, or to keep what one thinks, by a word that was only rather like)
                val a2 = m2.ask
                val safe = a2 !is Ask.Unknown && a2 !is Ask.Standby && a2 !is Ask.Close && a2 !is Ask.Never && a2 !is Ask.AgendaWhen && (a2 !is Ask.Volume || re("\\b(?:volym|ljud|volume|sound)\\S*").containsMatchIn(t)) && (a2 !is Ask.Lights || a2.where == null || a2.where.contains('|') || LAMP.containsMatchIn(text.lowercase())) && (a2 !is Ask.Lights || LAMP.containsMatchIn(text.lowercase()) || a2.where != null) && (a2 !is Ask.Opinion || m2.film != null)
                if (safe && fit2 != 0f) { m = m2; fit = (fit2 ?: 0f) - 0.5f }
            }
            if (open && m.ask is Ask.Unknown) inside(said, text, library)?.let { m = it; fit = -0.5f }
            val score = sure + when {
                m.ask is Ask.Unknown -> -NONE
                fit == null -> 0f
                fit!! < 0f -> -0.1f
                fit == 0f -> -NAMELESS
                else -> 0.1f * fit!!
            }
            if (score > top) { top = score; best = m }
        }
        return best ?: Meaning(Ask.Unknown(""), swedishBefore, "")
    }

    /** "släck lampan och sätt på Interstellar": two wishes, each whole by itself. Null: it is one. */
    private fun both(text: String, whole: Meaning, l: Library, now: ZonedDateTime, name: String?, swedishBefore: Boolean): Meaning? {
        val all = SpokenTime.words(text)
        Repairs.timers(all)?.let { (a, b) ->
            val x = Sentence.read(a, now, name, swedishBefore); val y = Sentence.read(b, now, name, swedishBefore)
            if (x.ask is Ask.Timer && y.ask is Ask.Timer && x.ask.ms > 0 && y.ask.ms > 0) Sentence.isSwedish(all, swedishBefore).let { return Meaning(x.ask, it, text, then = Meaning(y.ask, it, text)) }
        }
        if (all.size < 3 || whole.ask is Ask.Later || whole.ask is Ask.Remind || whole.ask is Ask.Find || whole.ask is Ask.Never || whole.ask is Ask.Opinion || whole.ask is Ask.Alarm) return null
        // ("ta bort äggtimern och väckarklockan": the one verb is for both)
        re("^(stoppa|ta bort|stäng av|avbryt|stop|cancel) (.+?) (?:och|and) (.+)$").find(all.joinToString(" "))?.let { h ->
            val (v, a, b) = h.destructured
            val x = Sentence.read("$v $a", now, name, swedishBefore); val y = Sentence.read("$v $b", now, name, swedishBefore)
            if (x.ask is Ask.TimerStop && y.ask is Ask.TimerStop) return Meaning(x.ask, x.swedish, text, then = Meaning(y.ask, x.swedish, text))
        }
        for ((a, b) in Repairs.halves(Repairs.restarted(all).joinToString(" "))) {
            val first = Sentence.read(a, now, name, swedishBefore); val second = Sentence.read(b, now, name, first.swedish)
            val (x, fx) = about(first, a, l); val (y, fy) = about(second, b, l)
            if (x.ask is Ask.Unknown || y.ask is Ask.Unknown || fx == 0f || fy == 0f) continue
            return x.copy(swedish = Sentence.isSwedish(all, swedishBefore), text = text, then = y)
        }
        return null
    }

    private fun <T> nearest(names: List<Pair<T, SoundAlike.Name>>, heard: String, least: Float = SoundAlike.enough(heard), worth: (T) -> Float): SoundAlike.Hit<T>? {
        if (heard.isBlank()) return null
        val h = SoundAlike.name(heard); val floor = least
        var top: SoundAlike.Hit<T>? = null; var best = 0f
        for ((item, n) in names) {
            val s = SoundAlike.fit(n, h)
            if (s < floor) continue
            val v = s + 0.03f * worth(item)
            if (v > best) { best = v; top = SoundAlike.Hit(item, s) }
        }
        return top
    }

    private fun film(l: Library, s0: String): SoundAlike.Hit<Title>? {
        val s = SWEDISH[s0]?.takeIf { x -> l.films.none { SoundAlike.fit(SoundAlike.name(it.name), SoundAlike.name(s0)) > 0.95f } && x.isNotEmpty() } ?: s0
        val w = SpokenTime.words(s)
        // ("gladiator två": the second, and never the first instead of it)
        val n = if (w.size >= 2) w.last().let { x -> SpokenTime.number(listOf(x), 0)?.first ?: ROMAN.indexOf(x).takeIf { it > 1 } }?.takeIf { it in 2..12 && w.last() !in setOf("en", "ett") && SpokenTime.number(w, w.size - 2) == null } else null
        val hit = nearest(l.filmNames, s) { it.worth }
        if (n == null || hit == null || sequel(hit.item.name) == n || SpokenTime.words(hit.item.name).size >= w.size) return hit
        val base = SoundAlike.name(w.dropLast(1).joinToString(" "))
        return l.films.filter { sequel(it.name) == n }.map { it to SoundAlike.fit(SoundAlike.name(SpokenTime.words(it.name.substringBefore(':')).filterNot { x -> number(x) == n || x in setOf("part", "del", "chapter", "vol") }.joinToString(" ")), base) }.maxByOrNull { it.second }?.takeIf { it.second > 0.85f }?.let { SoundAlike.Hit(it.first, it.second) }
    }
    private fun number(x: String): Int? = SpokenTime.number(listOf(x), 0)?.first ?: ROMAN.indexOf(x).takeIf { it > 1 }
    private fun sequel(name: String): Int = SpokenTime.words(name).let { w -> w.indices.drop(1).firstNotNullOfOrNull { i -> number(w[i])?.takeIf { it in 2..12 && SpokenTime.number(w, i - 1) == null } } ?: 1 }

    /** The films Swedes have another name for. */
    private val SWEDISH = ("gudfadern=the godfather|ensam hemma=home alone|lejonkungen=the lion king|hajen=jaws|nyckeln till frihet=the shawshank redemption|när lammen tystnar=the silence of the lambs|stjärnornas krig=star wars|tillbaka till framtiden=back to the future|dödligt vapen=lethal weapon|rovdjuret=predator|den gröna milen=the green mile|gökboet=one flew over the cuckoo's nest|" +
        "frost=frozen|insidan ut=inside out|hitta nemo=finding nemo|hitta doris=finding dory|superhjältarna=the incredibles|bilar=cars|trassel=tangled|modig=brave|skönheten och odjuret=beauty and the beast|djungelboken=the jungle book|snövit=snow white and the seven dwarfs|askungen=cinderella|törnrosa=sleeping beauty|den lilla sjöjungfrun=the little mermaid|lilla sjöjungfrun=the little mermaid|draktränaren=how to train your dragon|dumma mej=despicable me|dumma mig=despicable me|minionerna=minions|" +
        "sagan om ringen=the lord of the rings the fellowship of the ring|sagan om de två tornen=the lord of the rings the two towers|sagan om konungens återkomst=the lord of the rings the return of the king|hungerspelen=the hunger games|harry potter och de vises sten=harry potter and the sorcerer's stone|harry potter och hemligheternas kammare=harry potter and the chamber of secrets|harry potter och fången från azkaban=harry potter and the prisoner of azkaban|harry potter och den flammande bägaren=harry potter and the goblet of fire|harry potter och fenixorden=harry potter and the order of the phoenix|harry potter och halvblodsprinsen=harry potter and the half blood prince|harry potter och dödsrelikerna=harry potter and the deathly hallows|" +
        "sommaren med göran=sommaren med göran|apornas planet=planet of the apes|drakens hemlighet=how to train your dragon|livet är underbart=it's a wonderful life|borta med vinden=gone with the wind|den siste mohikanen=the last of the mohicans|rädda menige ryan=saving private ryan|män i svart=men in black|ringaren i notre dame=the hunchback of notre dame|lady och lufsen=lady and the tramp|pojken i randig pyjamas=the boy in the striped pyjamas|spindelmannen=spider-man|stålmannen=superman|läderlappen=batman")
        .split('|').associate { it.substringBefore('=') to it.substringAfter('=') }
    /** Those of them the box has, by their Swedish name: for the ears. */
    internal fun swedish(films: List<String>): List<String> { val have = films.map { SpokenTime.words(it).joinToString(" ") }.toSet(); return SWEDISH.filterValues { x -> SpokenTime.words(x).joinToString(" ") in have }.keys.toList() }

    /** A film by the way its name begins: "hundraåringen", "låt den rätte". */
    private fun begins(l: Library, s: String): SoundAlike.Hit<Title>? {
        val w = SpokenTime.words(s); val long = w.joinToString("").length
        if (long < 5 || w.size > 4) return null
        val h = SoundAlike.name(w.joinToString(" "))
        return l.films.filter { SpokenTime.words(it.name).size > w.size }.map { t -> SoundAlike.Hit(t, SoundAlike.fit(SoundAlike.name(SpokenTime.words(t.name).take(w.size).joinToString(" ")), h) + 0.01f * t.worth) }.maxByOrNull { it.score }?.takeIf { it.score > 0.94f }?.let { SoundAlike.Hit(it.item, 0.9f) }
    }
    private fun game(l: Library, s: String) = listOfNotNull(nearest(l.gameNames, s) { it.worth }, short(l, s)).maxByOrNull { it.score }

    /** A game by the name people have for it: "gta", "cs", "forza", "red dead". The newest of a row, where there are several. */
    private fun short(l: Library, s: String): SoundAlike.Hit<Thing>? {
        val w = SpokenTime.words(s).ifEmpty { return null }
        val letters = if (w[0].length in 2..5 && w[0].all { it in 'a'..'z' }) w[0] else null
        val no = w.getOrNull(1)?.let { SpokenTime.number(w, 1)?.first ?: ROMAN.indexOf(it).takeIf { n -> n > 0 } }
        // ("red dead två": the one of that number)
        val last = if (w.size >= 2 && SpokenTime.number(w, w.size - 2) == null) number(w.last()) else null; val head = if (last != null) w.dropLast(1) else w
        val hit = l.games.mapNotNull { g ->
            val n = SpokenTime.words(g.name); if (n.size < 2) return@mapNotNull null
            val its = n.lastOrNull { it.all(Char::isDigit) }?.toIntOrNull() ?: n.firstNotNullOfOrNull { ROMAN.indexOf(it).takeIf { k -> k > 1 } } ?: 1
            // ("gta fem": its letters, and its number where one was said)
            val first = n.filterNot { it in SMALL }.joinToString("") { it.take(1) }; val every = n.joinToString("") { it.take(1) }
            val by = letters != null && w.size <= 2 && (no != null || w.size == 1) && listOf(first, every).any { it.startsWith(letters) && it.length <= letters.length + 3 } && (letters.length > 2 || n.size <= 4)
            val begins = w.size < n.size && w.joinToString("").length >= 4 && SoundAlike.fit(SoundAlike.name(n.take(w.size).joinToString(" ")), SoundAlike.name(w.joinToString(" "))) > 0.88f
            if (last != null && last == its && head.size < n.size && head.joinToString("").length >= 4 && SoundAlike.fit(SoundAlike.name(n.take(head.size).joinToString(" ")), SoundAlike.name(head.joinToString(" "))) > 0.88f) return@mapNotNull Triple(g, its, 0.9f)
            if (begins || by && (no == null || no == its)) Triple(g, its, if (begins) 0.9f else 0.87f) else null
        }.maxWithOrNull(compareBy<Triple<Thing, Int, Float>> { it.third }.thenBy { it.second.takeIf { n -> n < 100 } ?: 0 }.thenBy { it.first.worth }) ?: return null
        return SoundAlike.Hit(hit.first, hit.third)
    }
    private val ROMAN = listOf("-", "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
    private val SMALL = setOf("the", "of", "and", "a", "an", "to", "in", "s")
    private fun app(l: Library, s: String) = nearest(l.appNames, s) { it.worth }

    /** The sentence with what it names found on the box; how well it fits, 0 when it names something not there, null when it names nothing. */
    private fun about(said: Said, text: String, l: Library): Pair<Meaning, Float?> {
        fun m(film: Title? = null, game: Thing? = null, app: Thing? = null, ask: Ask = said.ask) = Meaning(ask, said.swedish, text, film, game, app)
        when (val a = said.ask) {
            is Ask.Play -> {
                // "nästa avsnitt av Severance": the series' page, where its next one waits
                // ("lite jazz": a little of something is music, when it is no game)
                val little = a.name.startsWith("lite ") || a.name.startsWith("some ")
                val name = a.name.replace(EPISODE, "").removePrefix("lite ").let { x -> if (x.startsWith("some ") && film(l, x) == null) x.removePrefix("some ") else x }
                val f = if (a.kind != Ask.Kind.Game && a.app == null) film(l, name) ?: begins(l, name) ?: name.replace(re("^(?:den |det |de |the )?(?:nya|gamla|första|nyaste|senaste|new|old|first|latest|original) "), "").takeIf { it != name }?.let { film(l, it) } else null
                val g = if (a.kind != Ask.Kind.Film && a.app == null && a.kind != Ask.Kind.Music) game(l, name) else null
                // ("jag vill se YouTube", "sätt på Spotify": an app is opened)
                val p = if (a.app == null && a.kind != Ask.Kind.Game) app(l, name)?.takeIf { it.score > 0.9f } else null
                val fs = f?.score ?: 0f; val gs = g?.score ?: 0f; val ps = p?.score ?: 0f
                if (a.kind == Ask.Kind.Music) return m() to null
                if (little && fs == 0f && gs == 0f && ps == 0f) return m(ask = Ask.Play(name.removePrefix("some "), Ask.Kind.Music)) to null
                return when {
                    // ("jag vill se en spännande rysare": no name at all, a kind)
                    fs == 0f && gs == 0f && ps == 0f -> if (a.kind != Ask.Kind.Game && a.name.split(' ').size in 1..4) (Sentence.wishOf(a.name)?.takeIf { w -> w.split(' ').size >= a.name.split(' ').size - 1 }?.let { m(ask = Ask.Suggest(it)) to null } ?: (m() to 0f)) else m() to 0f
                    ps >= fs && ps >= gs -> m(app = p!!.item, ask = Ask.Open(p.item.name)) to ps
                    // (a name that is both: what is played is a game, unless it was to be seen)
                    gs >= fs -> m(game = g!!.item) to gs
                    else -> m(film = f!!.item) to fs
                }
            }
            is Ask.Open -> {
                val p = app(l, a.name)
                val f = film(l, a.name) ?: begins(l, a.name); val g = game(l, a.name)
                // (one starts a game and watches a film: of two by the same name it is the game)
                val best = listOfNotNull(p?.score, g?.score, f?.score?.takeIf { g == null || it > g.score + 0.12f }).maxOrNull() ?: return m() to 0f
                return when (best) { p?.score -> m(app = p.item); g?.score -> m(game = g.item, ask = Ask.Play(a.name, Ask.Kind.Game)); else -> m(film = f!!.item, ask = Ask.Play(a.name, Ask.Kind.Film)) } to best
            }
            is Ask.Opinion -> {
                val t = a.title ?: return m() to null
                // ("seg i början men sen blev den bra": no name in it)
                if (re("\\b(?:men|but|början|slutet|ending|beginning)\\b").containsMatchIn(t)) return m(ask = a.copy(title = null)) to null
                // (said of a film one has seen: a name that is only rather like one is meant as that one)
                val f = film(l, t)?.takeIf { it.score >= 0.8f } ?: begins(l, t)
                // (looked for elsewhere only when it was said of a film, or as of something seen: "jag älskar glass" is neither)
                    ?: return if (OF_A_FILM.containsMatchIn(SpokenTime.words(text).joinToString(" ")) && t.split(' ').size <= 7 && t !in NOBODY) m() to 0f else m(ask = Ask.Unknown(text, sure = true)) to null
                if (t in NOBODY) return m(ask = Ask.Unknown(text, sure = true)) to null
                return m(film = f.item) to f.score
            }
            is Ask.Alike, is Ask.Unsave -> {
                val n = if (a is Ask.Alike) a.name else (a as Ask.Unsave).name
                val f = film(l, n) ?: begins(l, n)
                return m(film = f?.item) to (f?.score ?: 0f)
            }
            // ("något som ..." may be a name all the same: "Some Like It Hot")
            is Ask.Suggest -> {
                if (a.wish.isBlank()) re("\\b(?:se|watch|see|titta på|kolla på|play|spela) (.+)$").find(SpokenTime.words(text).joinToString(" "))?.groupValues?.get(1)?.let { q -> if (q.contains(' ')) film(l, q)?.takeIf { it.score > 0.92f }?.let { return m(film = it.item, ask = Ask.Play(it.item.name, Ask.Kind.Film)) to it.score } }
                return m() to null
            }
            is Ask.Save -> {
                if (a.name in Sentence.THIS) return m() to null
                val f = film(l, a.name)
                // (a list of other things is none of its)
                if (f == null && re("\\blistan$").containsMatchIn(text.trim().trimEnd('.').lowercase())) return m(ask = Ask.Unknown(text)) to null
                return m(film = f?.item) to f?.score }
            is Ask.Close -> {
                val n = a.name ?: return m() to null
                val p = app(l, n); val g = game(l, n)
                val hit = (if ((g?.score ?: 0f) > (p?.score ?: 0f)) g else p) ?: return m(ask = Ask.Unknown(text)) to null
                return m(ask = Ask.Close(hit.item.name), app = hit.item.takeIf { hit === p }, game = hit.item.takeIf { hit === g }) to hit.score
            }
            is Ask.Profile -> {
                val who = SoundAlike.best(l.people, a.name) { it } ?: return if (text.contains("profil")) m() to 0f else m(ask = Ask.Unknown(text, sure = true)) to null
                return m(ask = Ask.Profile(who.item)) to who.score
            }
            // (a bare name, and it can be nothing else: that one)
            is Ask.Unknown -> {
                if (text.trim().split(' ').size > 7 || a.sure) return m() to null
                val one = SpokenTime.words(text).joinToString(" ")
                val p = app(l, text)?.takeIf { it.score > 0.86f } ?: l.apps.firstOrNull { x -> !x.key.startsWith("own:") && one.length >= 3 && x.name.contains(' ') && x.name.substringBefore(' ').equals(one, true) }?.let { SoundAlike.Hit(it, 0.9f) }
                val g = game(l, text)?.takeIf { it.score > 0.86f }; val f = (film(l, one) ?: begins(l, one))?.takeIf { it.score > 0.86f }
                val best = listOfNotNull(p?.score, g?.score, f?.score).maxOrNull() ?: return one.split(' ').let { x ->
                    // ("gladiator två", the first of which is here: a film all the same, looked for by that name)
                    if (x.size in 2..5 && number(x.last()) in 2..12 && (film(l, x.dropLast(1).joinToString(" "))?.score ?: 0f) > 0.9f) m(ask = Ask.Play(one, Ask.Kind.Film)) to 0.5f else m() to null
                }
                return when (best) { p?.score -> m(app = p.item, ask = Ask.Open(p.item.name)); f?.score -> m(film = f.item, ask = Ask.Play(f.item.name, Ask.Kind.Film)); else -> m(game = g!!.item, ask = Ask.Play(g.item.name, Ask.Kind.Game)) } to best
            }
            else -> return m() to null
        }
    }

    /** The ways a sentence begins, and what each is put right to when the ears wrote something like it. */
    private val LEADS = listOf(
        "påminn mig om", "påminn mig", "jag vill se", "jag vill spela", "jag vill titta på", "kan vi kolla på", "stäng av", "slå av", "öppna", "starta", "spela", "släck", "tänd", "sätt på", "dra igång", "stoppa", "avbryt",
        "väck mig", "kör igång", "sätt igång", "starta upp", "ta fram", "sök efter", "gå till", "jag vill lira", "jag älskade", "jag gillade", "höj", "sänk", "när är", "vad har jag", "hur lång tid", "blir det regn", "stäng av timern", "lägg till", "remind me to", "turn off", "turn on", "i want to watch", "i want to play", "open", "play", "start", "stop"
    ).map { it to SoundAlike.name(it) }

    private fun mended(text: String): String? {
        val w = text.trim().split(' ')
        if (w.size < 2) return null
        var best: String? = null; var top = 0.66f
        for (n in 1..minOf(5, w.size)) {
            val head = SoundAlike.name(w.take(n).joinToString(" "))
            for ((lead, l) in LEADS) {
                // (a short word is like many: it has to be nearer)
                val s = SoundAlike.fit(l, head) - (if (lead.length < 6) 0.06f else 0f) + 0.01f * n
                if (s > top && s < 0.999f) { top = s; best = (lead + " " + w.drop(n).joinToString(" ")).trim() }
            }
        }
        return best
    }

    /** A name of the box's own heard clearly in a sentence otherwise lost: its page opens, which plays nothing and breaks nothing. */
    private fun inside(said: Said, text: String, l: Library): Meaning? {
        val w = text.trim().split(' ')
        if (w.size !in 2..12) return null
        var found: Meaning? = null; var top = 0.93f
        for (from in 0..minOf(5, w.size - 1)) for (to in w.size downTo maxOf(from + 1, w.size - 3)) {
            if (from == 0 && to == w.size) continue
            val part = w.subList(from, to).joinToString(" ")
            // (a title of one short word, "It", "Up", "Us", is a word like any other here)
            if (part.length < 6 || part in COMMON || part.startsWith("a ") || part.startsWith("en ") || part.startsWith("ett ")) continue
            val more = 0.004f * (to - from)
            film(l, part)?.let { if (it.score + more > top) { top = it.score + more; found = Meaning(Ask.Play(it.item.name, Ask.Kind.Film), said.swedish, text, film = it.item) } }
            game(l, part)?.let { if (it.score + more > top || part.contains(' ') && found == null && it.score >= 0.9f) { top = it.score + more; found = Meaning(Ask.Play(it.item.name, Ask.Kind.Game), said.swedish, text, game = it.item) } }
            app(l, part)?.let { if (it.score + more > top) { top = it.score + more; found = Meaning(Ask.Open(it.item.name), said.swedish, text, app = it.item) } }
        }
        return found
    }
    private val COMMON = setOf("filmer", "musik", "bilder", "friends", "the office", "office", "control", "casino", "games", "smile", "frozen", "arrival")

    private val LAMP = re("\\b(?:\\S*lamp\\S*|\\S*ljus\\S*|\\S*belysning\\S*|lights?|släck|tänd)\\b")
    private val OF_A_FILM = re("\\b(?:film\\S*|serie\\S*|movie|show|avsnitt\\S*|älskade|gillade|hatade|avskydde|tyckte|tycker|var|såg|loved|liked|hated|enjoyed|was|thought|think|didn't|av fem|av tio|out of|stjärn\\S*|betyg\\S*)\\b")
    private val NOBODY = setOf("han", "hon", "hen", "de", "dom", "dem", "honom", "henne", "dig", "mig", "er", "oss", "du", "jag", "vi", "ni", "him", "them", "you", "us", "he", "she", "they", "we", "maten", "middagen", "mamma", "pappa", "låten", "den här låten", "musiken", "this song", "the song", "idag", "dagen", "today", "vädret", "allt", "det här spelet", "spelet", "this game", "the game")
    private val EPISODE = re("^(?:nästa|förra|senaste|next|the next|the last) (?:avsnitt(?:et)?|episode) (?:av|i|på|of|in) ")
}
