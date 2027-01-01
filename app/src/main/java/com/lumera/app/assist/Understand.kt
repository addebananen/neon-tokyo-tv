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
data class Meaning(val ask: Ask, val swedish: Boolean, val text: String, val film: Title? = null, val game: Thing? = null, val app: Thing? = null)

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
        if (!named && a !is Ask.Unknown) return m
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
            // (nothing a rule knows: what it is most like, of all one says to the box)
            if (m.ask is Ask.Unknown) near?.of(text, now)?.let { (a, how) -> if (how >= Nearby.ENOUGH) { m = Meaning(a, said.swedish, text); fit = how - 0.9f } }
            // (nothing it knows: perhaps only the first word was heard wrong)
            if (m.ask is Ask.Unknown) mended(text)?.let { t ->
                val (m2, fit2) = about(Sentence.read(t, now, name, swedishBefore), t, library)
                if (m2.ask !is Ask.Unknown && fit2 != 0f) { m = m2; fit = (fit2 ?: 0f) - 0.5f }
            }
            if (m.ask is Ask.Unknown) inside(said, text, library)?.let { m = it; fit = -0.5f }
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

    private fun film(l: Library, s: String) = nearest(l.filmNames, s) { it.worth }
    private fun game(l: Library, s: String) = nearest(l.gameNames, s) { it.worth }
    private fun app(l: Library, s: String) = nearest(l.appNames, s) { it.worth }

    /** The sentence with what it names found on the box; how well it fits, 0 when it names something not there, null when it names nothing. */
    private fun about(said: Said, text: String, l: Library): Pair<Meaning, Float?> {
        fun m(film: Title? = null, game: Thing? = null, app: Thing? = null, ask: Ask = said.ask) = Meaning(ask, said.swedish, text, film, game, app)
        when (val a = said.ask) {
            is Ask.Play -> {
                // "nästa avsnitt av Severance": the series' page, where its next one waits
                val name = a.name.replace(EPISODE, "")
                val f = if (a.kind != Ask.Kind.Game && a.app == null) film(l, name) else null
                val g = if (a.kind != Ask.Kind.Film && a.app == null && a.kind != Ask.Kind.Music) game(l, name) else null
                // ("jag vill se YouTube", "sätt på Spotify": an app is opened)
                val p = if (a.app == null && a.kind != Ask.Kind.Game) app(l, name)?.takeIf { it.score > 0.9f } else null
                val fs = f?.score ?: 0f; val gs = g?.score ?: 0f; val ps = p?.score ?: 0f
                if (a.kind == Ask.Kind.Music) return m() to null
                return when {
                    fs == 0f && gs == 0f && ps == 0f -> m() to 0f
                    ps >= fs && ps >= gs -> m(app = p!!.item, ask = Ask.Open(p.item.name)) to ps
                    // (a name that is both: what is played is a game, unless it was to be seen)
                    gs >= fs -> m(game = g!!.item) to gs
                    else -> m(film = f!!.item) to fs
                }
            }
            is Ask.Open -> {
                val p = app(l, a.name)
                val f = film(l, a.name); val g = game(l, a.name)
                val best = listOfNotNull(p?.score, g?.score, f?.score).maxOrNull() ?: return m() to 0f
                return when (best) { p?.score -> m(app = p.item); g?.score -> m(game = g.item, ask = Ask.Play(a.name, Ask.Kind.Game)); else -> m(film = f!!.item, ask = Ask.Play(a.name, Ask.Kind.Film)) } to best
            }
            is Ask.Opinion -> {
                val t = a.title ?: return m() to null
                // (said of a film one has seen: a name that is only rather like one is meant as that one)
                val f = film(l, t) ?: nearest(l.filmNames, t, 0.62f) { it.worth } ?: return m() to 0f
                return m(film = f.item) to f.score
            }
            is Ask.Profile -> {
                val who = SoundAlike.best(l.people, a.name) { it } ?: return m() to 0f
                return m(ask = Ask.Profile(who.item)) to who.score
            }
            // (a bare name, and it can be nothing else: that one)
            is Ask.Unknown -> {
                if (text.trim().split(' ').size > 7) return m() to null
                val p = app(l, text)?.takeIf { it.score > 0.86f }; val g = game(l, text)?.takeIf { it.score > 0.86f }; val f = film(l, text)?.takeIf { it.score > 0.86f }
                val best = listOfNotNull(p?.score, g?.score, f?.score).maxOrNull() ?: return m() to null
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
        var found: Meaning? = null; var top = 0.9f
        for (from in 0..minOf(5, w.size - 1)) for (to in w.size downTo maxOf(from + 1, w.size - 3)) {
            if (from == 0 && to == w.size) continue
            val part = w.subList(from, to).joinToString(" ")
            // (a title of one short word, "It", "Up", "Us", is a word like any other here)
            if (part.length < 6 || part in COMMON) continue
            val more = 0.004f * (to - from)
            film(l, part)?.let { if (it.score + more > top) { top = it.score + more; found = Meaning(Ask.Play(it.item.name, Ask.Kind.Film), said.swedish, text, film = it.item) } }
            game(l, part)?.let { if (it.score + more > top) { top = it.score + more; found = Meaning(Ask.Play(it.item.name, Ask.Kind.Game), said.swedish, text, game = it.item) } }
            app(l, part)?.let { if (it.score + more > top) { top = it.score + more; found = Meaning(Ask.Open(it.item.name), said.swedish, text, app = it.item) } }
        }
        return found
    }
    private val COMMON = setOf("filmer", "musik", "bilder", "friends", "the office", "office", "control", "casino", "games", "smile", "frozen", "arrival")

    private val EPISODE = re("^(?:nästa|förra|senaste|next|the next|the last) (?:avsnitt(?:et)?|episode) (?:av|i|på|of|in) ")
}
