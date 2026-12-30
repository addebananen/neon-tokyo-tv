package com.lumera.app.youtube

import com.liskovsoft.mediaserviceinterfaces.data.SearchOptions as SO

/**
 * Neon Tokyo OS: a search said aloud, or sent from the phone's remote, read for what it asks beside
 * its words: "long videos about trains" searches for trains, over twenty minutes; "jazz live nu" for
 * jazz that streams now (critic of finding something to watch, 26 Dec: every word went to YouTube as
 * a word, and the filters could only be set by the remote afterwards). What was read shows as the
 * chips chosen over the results, so it can be seen and taken back.
 *
 * Only what is said is read so: what is typed letter by letter has the chips beside it.
 */
internal object YtAsk {
    /** What to search for, and the filters it named, in the order they were said. */
    data class Asked(val words: String, val filters: List<Int>)

    private class Way(val filter: Int, val words: Regex)

    private fun rx(s: String) = Regex(s, RegexOption.IGNORE_CASE)

    /** A video by any name one asks for it by. Never "film": a short film is a kind of film. */
    private const val VIDEOS = "(?:videos?|videor|videon|videorna|clips?|klipp|klippet|klippen|something|anything|n\u00E5got|n\u00E5t)"
    /** "Show me a long video about...", "den senaste videon fr\u00E5n...": said as one says it to someone (critic, 26 Dec, round 2). */
    private const val ONE = "(?:(?:a|an|the|some|en|ett|den|det|de|n\u00E5gon|n\u00E5got|n\u00E5t|n\u00E5gra) )?"
    private const val SOME = "(?:something|anything|n\u00E5got|n\u00E5t) "
    private const val THEN = "(?= (?:about|on|from|with|om|fr\u00E5n|med)\\b)"
    /** Twenty minutes or more, YouTube's one step for long. */
    private const val LONG = "(?:(?:[2-9]\\d|1\\d\\d|twenty|thirty|forty|fifty|sixty|ninety|tjugo|trettio|fyrtio|femtio|sextio|nittio)[ -]?(?:minutes?|mins?|minuters?)|(?:an|one|two|half an|en|tv\u00E5|en halv|1|2|3) (?:hours?|timmars?|timmes?|timme))"

    /** Five to nineteen minutes, YouTube's step between its short and its long (function critic round 48: "about ten minutes" was searched for as words). */
    private const val MID = "(?:(?:[5-9]|1\\d|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|fem|sex|sju|\u00E5tta|nio|tio|elva|tolv|tretton|fjorton|femton|sexton|sjutton|arton|nitton)[ -]?(?:minutes?|mins?|minuters?))"
    /** ... and ten or more of them, what "under" can say of that step: under five is a short one. */
    private const val FEW = "(?:(?:1\\d|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|tio|elva|tolv|tretton|fjorton|femton|sexton|sjutton|arton|nitton)[ -]?(?:minutes?|mins?|minuters?))"
    private const val ABOUT = "(?:about |around |roughly |ungef\u00E4r |omkring |cirka )"
    private const val FOR = "(?: long| l\u00E5ng| l\u00E5ngt| l\u00E5nga)?"

    // (Only at the front, or only at the end, where they say how or when: "live at the harbour" and
    // "a long way home" are names and stay whole.)
    private val WAYS = listOf(
        // ("something long about trains", but never "something new" alone, which names nothing)
        Way(SO.DURATION_OVER_20, rx("^$SOME(?:really |riktigt )?(?:long|l\u00E5ngt)$THEN")),
        Way(SO.DURATION_UNDER_4, rx("^$SOME(?:really |riktigt )?(?:short|kort)$THEN")),
        Way(SO.SORT_BY_UPLOAD_DATE, rx("^$SOME(?:new|nytt)$THEN")),
        Way(SO.DURATION_OVER_20, rx("^$ONE(?:really |riktigt )?(?:long|longer|l\u00E5ng|l\u00E5ngt|l\u00E5nga|l\u00E4ngre) $VIDEOS\\b")),
        Way(SO.DURATION_OVER_20, rx("(?:^|(?<= ))(?:over|longer than|more than|at least|\u00F6ver|l\u00E4ngre \u00E4n|mer \u00E4n|minst) $LONG\\b")),
        Way(SO.DURATION_OVER_20, rx("\\b(?:that(?:'s| is|\u2019s)|som \u00E4r) (?:about |around |ungef\u00E4r |omkring )?$LONG(?: long| l\u00E5ng| l\u00E5nga)?$")),
        Way(SO.DURATION_UNDER_4, rx("^$ONE(?:really |riktigt )?(?:short|shorter|kort|korta|kortare) $VIDEOS\\b")),
        Way(SO.DURATION_UNDER_4, rx("\\b(?:under|shorter than|less than|kortare \u00E4n|mindre \u00E4n) (?:[4-9]|four|five|six|seven|eight|nine|fyra|fem|sex|sju|\u00E5tta|nio) (?:minutes?|mins?|minuter)\\b")),
        Way(SO.DURATION_BETWEEN_4_20, rx("^$ONE$ABOUT?$MID$FOR $VIDEOS\\b")),
        Way(SO.DURATION_BETWEEN_4_20, rx("^$SOME(?:that(?:'s| is|\u2019s) |som \u00E4r )?$ABOUT?$MID$FOR$THEN")),
        Way(SO.DURATION_BETWEEN_4_20, rx("\\b(?:under|shorter than|less than|kortare \u00E4n|mindre \u00E4n) $FEW(?![\\w-])")),
        Way(SO.DURATION_BETWEEN_4_20, rx("\\b(?:that(?:'s| is|\u2019s)|som \u00E4r) $ABOUT?$MID$FOR$")),
        Way(SO.DURATION_BETWEEN_4_20, rx("(?:^|(?<= ))$ABOUT$MID$FOR$")),
        Way(SO.FEATURE_LIVE, rx("^(?:live ?streams?|live ?str\u00F6mmar|direkts\u00E4ndningar?)\\b")),
        Way(SO.FEATURE_LIVE, rx("\\b(?:live(?: right| just)? now|live(?: just)? nu|direkt(?: just)? nu|s\u00E4nder(?: just)? nu)$")),
        // ("today" alone is a word like any other, "a good day today")
        Way(SO.UPLOAD_DATE_TODAY, rx("\\b(?:from|uploaded|posted|fr\u00E5n|uppladdat|uppladdade) (?:today|idag|i dag)$")),
        Way(SO.UPLOAD_DATE_TODAY, rx("(?<=\\b(?:videos|video|videor|clips|clip|klipp) )(?:today|idag|i dag)$")),
        Way(SO.UPLOAD_DATE_THIS_WEEK, rx("\\b(?:from |uploaded |fr\u00E5n )?(?:this week|den h\u00E4r veckan|denna vecka|i veckan)$")),
        Way(SO.UPLOAD_DATE_THIS_MONTH, rx("\\b(?:from |uploaded |fr\u00E5n )?(?:this month|den h\u00E4r m\u00E5naden|denna m\u00E5nad)$")),
        Way(SO.SORT_BY_UPLOAD_DATE, rx("^$ONE(?:newest|latest|new|senaste|nyaste|nya|ny) $VIDEOS\\b")),
        Way(SO.SORT_BY_VIEW_COUNT, rx("^$ONE(?:most (?:viewed|watched|popular)|mest (?:sedda|visade|popul\u00E4ra)) $VIDEOS\\b")),
        Way(SO.FEATURE_4K, rx("\\b(?:in|i) 4 ?k$")),
        Way(SO.TYPE_CHANNEL, rx("^(?:channels?|kanal|kanaler) (?=(?:about|on|for|with|om|f\u00F6r|med)\\b)")),
        Way(SO.TYPE_PLAYLIST, rx("^(?:playlists?|spellista|spellistor) (?=(?:about|of|for|with|om|f\u00F6r|med|av)\\b)"))
    )

    /** How one begins to ask, which is no part of what is asked for. */
    private val PLEASE = rx("^(?:please )?(?:search(?: youtube)? for|look for|s\u00F6k(?: p\u00E5 youtube)? efter|leta efter)\\s+")
    /** ... and this only before a kind of video: "show me" may well begin a song's name. */
    private val SHOW = rx("^(?:can you |could you |kan du )?(?:i want to (?:watch|see)|i'd like to (?:watch|see)|jag vill (?:se|titta p\u00E5)|find me|find|show me|show|give me|play|hitta|visa mig|visa|ge mig|spela)\\s+(?:some |n\u00E5gra |lite )?")
    private val JOIN = rx("^(?:about|on|of|with|from|by|for|om|med|av|fr\u00E5n|p\u00E5|f\u00F6r)\\s+")

    /** Words that ask, and name nothing: "what's new", "something". */
    private val NOTHING = rx("^(?:(?:what'?s|what\u2019s|what is|what|vad \u00E4r|vad|is|\u00E4r|det|on|p\u00E5|there|that|som|new|nytt|nya|something|anything|n\u00E5got|n\u00E5t|n\u00E5gonting|some|n\u00E5gra|the|me|to watch|att se)(?:\\s+|$))+$")

    /** What [said] asks for; in a search of [music] every word is a word. */
    fun read(said: String, music: Boolean = false): Asked {
        val whole = said.trim().trim('.', '!', '?', ',').replace(Regex("\\s+"), " ")
        val bare = whole.replace(PLEASE, "").trim().ifEmpty { whole }
        if (music) return Asked(bare, emptyList())
        val found = ArrayList<Int>()
        fun take(from: String): String? {
            for (w in WAYS) {
                val m = w.words.find(from) ?: continue
                val left = (from.removeRange(m.range)).trim().replace(Regex("\\s+"), " ")
                found += w.filter
                return if (m.range.first == 0) left.replace(JOIN, "") else left
            }
            return null
        }
        // ("show me long videos about trains": the way of asking goes with the kind it asks for)
        val plain = bare.replace(SHOW, "")
        var words = (if (plain != bare) take(plain) else null) ?: bare
        while (found.size < 4) words = take(words) ?: break
        words = words.trim(' ', ',')
        if (found.isEmpty()) return Asked(bare, emptyList())
        // (nothing left to search for but how or when: that is what is searched for, still narrowed so)
        if (words.length < 2 || NOTHING.matches(words)) return Asked(if (SO.FEATURE_LIVE in found) "live" else bare, found.distinct())
        return Asked(words, found.distinct())
    }

    /** What is said of the answer on the page, not for another: "only the long ones", "bara de nyaste". */
    private val ABOUT_THEM = rx("^(?:(?:just|only|and|but|now|bara|endast|och|men|nu|show me|show|give me|i want|visa mig|visa|ge mig|jag vill ha|ta)\\s+)+(?:(?:the|a|some|de|dom|den|det|n\u00E5gra|n\u00E5got)\\s+)?|^(?:the|de|dom)\\s+")
    private val THEM = rx("\\s+(?:ones?|of (?:them|these)|av (?:dem|dom)|videos?|clips?|videor|videorna|klipp|klippen|results?|resultat|only|please|instead|tack|bara|ist\u00E4llet|i st\u00E4llet)$")
    /** [sure]: it can't be a search of its own ("longer", "de nyaste"); the others ("live") have to be said of them. */
    private class Narrow(val filter: Int, val sure: Boolean, s: String) { val words = rx("^(?:$s)(?![\\p{L}\\p{N}])") }
    private val NARROWS = listOf(
        Narrow(0, true, "any length|all lengths|without filters|no filters|alla l\u00E4ngder|utan filter|vilken l\u00E4ngd som helst"),
        Narrow(0, false, "all|everything|alla|allt|allihop"),
        Narrow(SO.DURATION_OVER_20, true, "longer|longest|l\u00E4ngre|l\u00E4ngsta|(?:over|longer than|more than|at least|\u00F6ver|l\u00E4ngre \u00E4n|mer \u00E4n|minst) $LONG"),
        Narrow(SO.DURATION_OVER_20, false, "(?:really |riktigt )?(?:long|l\u00E5ng|l\u00E5nga|l\u00E5ngt)"),
        Narrow(SO.DURATION_UNDER_4, true, "shorter|shortest|kortare|kortaste"),
        Narrow(SO.DURATION_UNDER_4, false, "(?:really |riktigt )?(?:short|kort|korta)"),
        Narrow(SO.DURATION_BETWEEN_4_20, true, "$ABOUT$MID$FOR|(?:under|shorter than|less than|kortare \u00E4n|mindre \u00E4n) $FEW"),
        Narrow(SO.DURATION_BETWEEN_4_20, false, "$MID$FOR|medium|lagom l\u00E5nga"),
        Narrow(SO.SORT_BY_UPLOAD_DATE, true, "newer|newest|most recent|nyare|nyaste"),
        Narrow(SO.SORT_BY_UPLOAD_DATE, false, "new|latest|recent|nya|senaste"),
        Narrow(SO.SORT_BY_VIEW_COUNT, true, "most (?:viewed|watched|popular)|mest (?:sedda|visade|popul\u00E4ra)"),
        Narrow(SO.SORT_BY_VIEW_COUNT, false, "popular|popul\u00E4ra|popul\u00E4raste"),
        Narrow(SO.UPLOAD_DATE_TODAY, false, "(?:(?:from|fr\u00E5n) )?(?:today|idag|i dag)"),
        Narrow(SO.UPLOAD_DATE_THIS_WEEK, true, "(?:(?:from|fr\u00E5n) )?(?:this week|den h\u00E4r veckan|denna vecka|i veckan)"),
        Narrow(SO.UPLOAD_DATE_THIS_MONTH, true, "(?:(?:from|fr\u00E5n) )?(?:this month|den h\u00E4r m\u00E5naden|denna m\u00E5nad)"),
        Narrow(SO.FEATURE_LIVE, true, "live(?: right| just)? now|live(?: just)? nu|s\u00E4nder(?: just)? nu"),
        Narrow(SO.FEATURE_LIVE, false, "live|direkt"),
        Narrow(SO.FEATURE_4K, false, "(?:in |i )?4 ?k")
    )
    private val SOMETHING = rx("^(?:something|anything|n\u00E5got|n\u00E5t)\\s+")
    private val AND = rx("^(?:,\\s*|\\s+)(?:(?:ones|videos|clips|videor|videorna|klipp|klippen)\\s+)?(?:(?:and|och|but|men)\\s+)?(?:(?:from|the|de)\\s+)?")

    /**
     * The filters [said] puts on the answer that stands on the page, when that is all it says ("only
     * the long ones", "de nyaste", "all of them": none); null: it is something new to search for. One
     * said "longer" and lost the search to YouTube's idea of the word (critic, 26 Dec, round 3).
     */
    fun narrows(said: String): List<Int>? {
        // ("something shorter", as "shorter")
        val whole = said.trim().trim('.', '!', '?', ',').replace(Regex("\\s+"), " ").replace(SOMETHING, "")
        if (whole.isEmpty() || whole.split(' ').size > 9) return null
        var rest = whole.replace(ABOUT_THEM, "")
        while (true) { val cut = rest.replace(THEM, ""); if (cut == rest) break; rest = cut }
        val ofThem = rest != whole
        val out = ArrayList<Int>()
        while (true) {
            // (the longest that fits, so "long" never takes "longer than an hour"'s place)
            val (n, m) = NARROWS.mapNotNull { n -> n.words.find(rest)?.let { n to it } }.maxByOrNull { it.second.value.length } ?: return null
            if (!n.sure && !ofThem) return null
            out += n.filter
            rest = rest.substring(m.range.last + 1)
            if (rest.isBlank()) break
            rest = AND.find(rest)?.let { rest.substring(it.range.last + 1) } ?: return null
        }
        return out.distinct()
    }

    // ── What was watched here before, asked for in words ──

    /** Something watched on this TV that is asked for: the words it is known by ("": anything) and which part of the history it is in. */
    data class Before(val words: String, val past: OwnSearch.Past)

    private const val WHO = "(?:i|we|jag|vi)(?:['\u2019](?:ve|d))?"
    /** Begun and not ended, as one says it. */
    private const val LEFT = "(?:started(?: watching| on)?|didn['\u2019]?t finish|never finished|fell asleep (?:to|during|in)|b\u00F6rjade(?: titta| kolla)?(?: p\u00E5)?|somnade (?:till|ifr\u00E5n|fr\u00E5n)|(?:aldrig|inte) (?:s\u00E5g|tittade) (?:klart|f\u00E4rdigt)(?: p\u00E5)?)"
    private const val SAW = "(?:watched|saw|seen|were watching|was watching|had on|s\u00E5g(?: p\u00E5)?|sett(?: p\u00E5)?|(?:tittade|kollade|tittat|kollat) p\u00E5|hade p\u00E5)"
    private val BEGUN = rx("\\b(?<!war )(?:(?:that|which|som) )?$WHO (?:have |had |just |har |hade |nyss )?$LEFT(?![\\p{L}])")
    private val WATCHED = rx("\\b(?:(?:that|which|som) )?(?:$WHO (?:have |had |just |already |har |hade |nyss |redan )?$SAW|(?:did|have) $WHO (?:watch|see|seen|watched)|(?:s\u00E5g|tittade|kollade) $WHO(?: p\u00E5)?)(?![\\p{L}])")
    private val HISTORY = rx("\\b(?:(?:in|from) (?:(?:my|our) (?:watch )?|(?:the )?watch )history|(?:i|fr\u00E5n|ur) (?:(?:min|v\u00E5r) )?historik(?:en)?)$")

    /** When it was, as one says it, and the part of the history that is. */
    private val WHENS = listOf(
        rx("\\b(?:last week|f\u00F6rra veckan)\\b") to OwnSearch.Past.LastWeek,
        rx("\\b(?:yesterday(?: evening| night| morning| afternoon)?|last night|i ?g\u00E5r(?: kv\u00E4ll| morse| eftermiddag)?)\\b") to OwnSearch.Past.Yesterday,
        rx("\\b(?:earlier today|today|tonight|this (?:week|morning|evening|afternoon|weekend)|the other (?:day|night|evening)|(?:a few|a couple of|two|three|some) days ago|on (?:mon|tues|wednes|thurs|fri|satur|sun)day(?: night| evening)?|tidigare i ?dag|i ?dag|i morse|i veckan|den h\u00E4r veckan|h\u00E4rom(?:dagen|kv\u00E4llen)|i f\u00F6rrg\u00E5r|i helgen|i (?:m\u00E5n|tis|ons|tors|fre|l\u00F6r|s\u00F6n)dags|f\u00F6r (?:ett par|n\u00E5gra|tv\u00E5|tre) dagar se(?:da)?n)(?![\\p{L}])") to OwnSearch.Past.Week,
        rx("\\b(?:last (?:month|year|weekend|summer|winter)|a (?:while|month|year|long time) (?:ago|back)|(?:a few|a couple of|two|three|some) (?:weeks|months) ago|long ago|recently|lately|once|before|f\u00F6rra (?:m\u00E5naden|\u00E5ret|helgen|sommaren)|f\u00F6r (?:l\u00E4nge|ett tag|en m\u00E5nad|(?:ett par|n\u00E5gra|tv\u00E5|tre) (?:veckor|m\u00E5nader)) se(?:da)?n|nyligen|tidigare|f\u00F6rut|en g\u00E5ng)$") to OwnSearch.Past.All
    )

    /** It begins by pointing at one: "the one", "that video about", "what", "den om", "videon". A song called "The way we saw it" doesn't. */
    private val POINTS = rx("^(?:(?:please )?(?:can you |could you |kan du )?(?:find|show me|show|play|open|search for|look for|what was|what is|hitta|leta upp|leta efter|visa mig|visa|spela|\u00F6ppna|s\u00F6k efter|vad hette|vad var|vilken var) )?" +
        "(?:(?:the|that|those)(?: long| short| funny)? (?:ones?|things?|videos?|clips?|films?|movies?|documentar(?:y|ies)|shows?|episodes?|programmes?|series)|that(?= (?:about|with|from)\\b)|what|which|videos?|everything|" +
        "vad|vilken|vilka|den(?= (?:d\u00E4r|h\u00E4r|om|med|fr\u00E5n|som|vi|jag|l\u00E5nga|korta|roliga|videon|filmen)\\b)|det(?= (?:d\u00E4r|h\u00E4r|om|med|fr\u00E5n|som|vi|jag|klippet|programmet|avsnittet)\\b)|de(?= (?:d\u00E4r|om|som|vi|jag)\\b)|videon|videorna|videor|filmen|filmerna|klippet|klippen|dokument\u00E4ren|programmet|avsnittet|serien|allt)(?![\\p{L}])")

    /** Words that point, ask or join, and name nothing of what was seen. */
    private val POINTING = ("the a an that this those these one ones thing things video videos clip clips film films movie movies documentary documentaries show shows episode episodes programme programmes " +
        "what which who where was is were did it he she they about on of with from by and in to at for me please can could you find play open search look some something everything all just again funny " +
        "en ett den det de dom d\u00E4r h\u00E4r som \u00E4r var hette om med av fr\u00E5n p\u00E5 i och till f\u00F6r vad vilken vilka videon videorna videor filmen filmerna klippet klippen dokument\u00E4ren programmet avsnittet serien grejen " +
        "allt n\u00E5got n\u00E5t igen kan du hitta leta upp efter visa mig spela \u00F6ppna s\u00F6k roliga handlade handlar").split(' ').toHashSet()

    /**
     * What of this TV's history [said] asks for ("the one about the lighthouse we watched last week",
     * "vad s\u00E5g vi i g\u00E5r"), null: nothing of it. All of YouTube was searched for such words, and
     * never what they pointed at (critic of finding something to watch, 27 Dec).
     */
    fun past(said: String): Before? {
        val whole = said.trim().trim('.', '!', '?', ',').replace(Regex("\\s+"), " ")
        val inIt = HISTORY.find(whole)
        val begun = BEGUN.find(whole)
        val seen = begun ?: WATCHED.find(whole)
        if (inIt == null && seen == null) return null
        var rest = whole
        inIt?.let { rest = rest.removeRange(it.range) }
        var part: OwnSearch.Past? = null
        for ((words, p) in WHENS) { val m = words.find(rest) ?: continue; part = p; rest = rest.replaceRange(m.range, " "); break }
        // (("recently", "once" and their like say too little to tell it from a title)
        if (inIt == null && (part == null || part == OwnSearch.Past.All) && !POINTS.containsMatchIn(whole)) return null
        (BEGUN.find(rest) ?: WATCHED.find(rest))?.let { rest = rest.replaceRange(it.range, " ") }
        val left = rest.split(' ').map { it.trim(',', '.', '!', '?', '"', '\u201C', '\u201D') }.filter { it.isNotEmpty() && it.lowercase() !in POINTING }
        val long = left.filter { it.lowercase() in LONGS }
        val words = if (left.size == long.size || (part == null && long.isNotEmpty())) left - long.toSet() else left
        return Before(words.joinToString(" "), part?.takeIf { it != OwnSearch.Past.All } ?: if (begun != null) OwnSearch.Past.Half else if (long.isNotEmpty() && words.size < left.size) OwnSearch.Past.Long else OwnSearch.Past.All)
    }
    private val LONGS = setOf("long", "longer", "l\u00E5ng", "l\u00E5nga", "l\u00E5ngt")

    /** A YouTube link typed, pasted or sent into the search: what to open instead of searching for it. */
    sealed interface Link {
        /** [startS]: the second its link says it is to start at (0: none). */
        data class Video(val id: String, val music: Boolean, val startS: Int = 0) : Link
        data class Playlist(val id: String, val music: Boolean) : Link
        data class Channel(val id: String) : Link
        /** A channel by its "@name", or the name of an old link of its ("/c/", "/user/"), which only a search can find. */
        data class Handle(val name: String) : Link
    }

    private val LINK = rx("(?:https?://)?((?:www\\.|m\\.|music\\.)?youtube\\.com|youtu\\.be)(/\\S*)")

    /** The link [text] holds, with or without "https://"; null: it is words to search for. */
    fun link(text: String): Link? {
        val m = LINK.find(text.trim()) ?: return null
        val music = m.groupValues[1].startsWith("music.", ignoreCase = true)
        val rest = m.groupValues[2].trimEnd('.', ',', ')', '!', '"', '\u201D')
        val path = rest.substringBefore('?').substringBefore('#').trim('/').split('/')
        val query = rest.substringAfter('?', "").substringBefore('#').split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
        // (its place too, "?t=95" or "#t=1m35s": shared from the middle, a link opened from the start)
        val from = com.lumera.app.os.SentLink.seconds(query["t"] ?: query["start"] ?: rest.substringAfter('#', "").split('&').firstOrNull { it.startsWith("t=") }?.drop(2))
        fun video(s: String?) = s?.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }?.let { Link.Video(it, music, from) }
        val first = path.firstOrNull().orEmpty()
        // (a list whole, but a video opened in one is that video)
        val list = query["list"]?.takeIf { it.length in 13..64 && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } }
        return when {
            m.groupValues[1].equals("youtu.be", ignoreCase = true) -> video(first)
            first == "watch" -> video(query["v"])
            first == "playlist" -> list?.let { Link.Playlist(it, music) }
            first in setOf("shorts", "live", "embed", "v") -> video(path.getOrNull(1))
            first == "channel" -> path.getOrNull(1)?.takeIf { it.startsWith("UC") && it.length == 24 }?.let { Link.Channel(it) }
            first.startsWith("@") && first.length > 3 -> Link.Handle(first)
            first == "c" || first == "user" -> path.getOrNull(1)?.takeIf { it.length >= 2 }?.let { n -> Link.Handle(runCatching { java.net.URLDecoder.decode(n, "UTF-8") }.getOrDefault(n)) }
            else -> null
        }
    }
}
