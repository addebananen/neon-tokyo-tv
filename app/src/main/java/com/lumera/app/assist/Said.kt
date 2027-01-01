package com.lumera.app.assist

import java.time.LocalDate
import java.time.ZonedDateTime

/** What a spoken sentence asks the box for. */
sealed class Ask {
    data class Timer(val ms: Long, val label: String?) : Ask()
    data class Alarm(val at: ZonedDateTime, val label: String?) : Ask()
    data class TimerMore(val ms: Long) : Ask()
    data class TimerStop(val label: String?, val all: Boolean) : Ask()
    data object TimerLeft : Ask()
    /** [at] null: no hour was said, and the box asks for one. */
    data class Remind(val what: String, val at: ZonedDateTime?) : Ask()
    /** The calendar of [day], or what comes next when none was said. */
    data class Agenda(val day: LocalDate?) : Ask()
    data class AgendaWhen(val what: String) : Ask()

    enum class Kind { Any, Film, Game, Music }
    data class Play(val name: String, val kind: Kind, val app: String? = null) : Ask()
    data class Open(val name: String) : Ask()
    data class Find(val query: String) : Ask()
    /** A wish, not a title: the search's own words for it ("funny films under 2 hours"). */
    data class Suggest(val wish: String) : Ask()
    data object Continue : Ask()
    /** [title] null: the one on now, or the last one seen. */
    data class Opinion(val title: String?, val verdict: Verdict, val words: String) : Ask()

    enum class Mood { Cozy, Film, Bright, Neon, Sunset, Night }
    /** [on], [level] 0..1 and [mood], each only when said; [step]: brighter or dimmer. */
    data class Lights(val where: String?, val on: Boolean? = null, val level: Float? = null, val step: Float? = null, val mood: Mood? = null) : Ask()
    enum class SceneKind { FilmNight, GoodNight, GoodMorning }
    data class Scene(val kind: SceneKind) : Ask()

    data class Volume(val to: Int? = null, val step: Int? = null, val mute: Boolean? = null) : Ask()
    enum class Press { Pause, Play, Next, Previous, Restart }
    data class Media(val press: Press) : Ask()
    data class Seek(val ms: Long) : Ask()
    data object FilmEnd : Ask()
    data object WhatSaid : Ask()
    /** 0 takes the timer away. */
    data class Sleep(val minutes: Int) : Ask()
    data object Standby : Ask()
    /** The PC with the games: woken, or put to sleep. */
    data class Computer(val on: Boolean) : Ask()

    data class Weather(val day: LocalDate?) : Ask()
    data object Clock : Ask()
    data object Today : Ask()
    data object WhoPicks : Ask()
    data object Coin : Ask()
    data object Dice : Ask()
    data class Profile(val name: String) : Ask()
    data object Help : Ask()
    data object Never : Ask()
    data object Undo : Ask()
    /** Nothing it knows: what it heard is said back, nothing is done. */
    data class Unknown(val text: String) : Ask()
}

/** What is said, and whether in Swedish: the answer comes in the same language. */
data class Said(val ask: Ask, val swedish: Boolean)

/**
 * Reads a sentence said to the box, in Swedish or English. Rules, not a model: it answers in a
 * millisecond, says the same thing to the same words every time, and what it does not know it
 * says it does not know, rather than do something nobody asked for.
 */
object Sentence {
    private val swedishWords = setOf(
        "jag", "vill", "och", "att", "är", "på", "för", "om", "min", "mig", "den", "det", "en", "ett", "vad", "när", "hur", "sätt", "ställ", "stäng", "tänd", "släck", "öppna", "spela",
        "titta", "se", "starta", "påminn", "väck", "ljuset", "lampan", "lamporna", "gör", "minuter", "timme", "timmar", "imorgon", "ikväll", "idag", "filmen", "var", "tyckte", "höj", "sänk",
        "sök", "visa", "kör", "byt", "glöm", "avbryt", "ångra", "nästa", "pausa", "fortsätt", "god", "natt", "morgon", "filmkväll", "klockan", "igen", "vem", "vädret", "blir", "till", "av", "inte", "stoppa", "belysning", "mysigt", "mer", "lägg", "ta", "bort"
    )
    private val englishWords = setOf(
        "i", "want", "the", "and", "to", "is", "my", "me", "a", "an", "what", "when", "how", "set", "turn", "open", "play", "watch", "start", "remind", "wake", "lights", "light", "make",
        "minutes", "hour", "hours", "tomorrow", "tonight", "today", "movie", "was", "thought", "find", "show", "switch", "forget", "cancel", "undo", "next", "pause", "good", "night", "morning", "who", "weather", "off", "it", "of", "for", "down", "up", "volume", "loved", "hated"
    )

    fun isSwedish(w: List<String>, before: Boolean = true): Boolean {
        val sv = w.count { it in swedishWords } + w.count { x -> x.any { it in "åäö" } }
        val en = w.count { it in englishWords }
        return if (sv == en) before else sv > en
    }

    // (what one says before what one wants, in the order they stand: taken off the front, again and again)
    private val manners = re(
        "^(hej|hallå|hey|jag är sugen på att|vi är sugna på att|jag har lust att|jag tänkte|kan ni|hi|ok|okej|okay|du|snälla|please|nej|ja|yes|no|nä|jo|öh|eh|um|kan du|kan vi|kan jag|skulle du kunna|could you|can you|can we|can i|would you|will you|" +
            "jag skulle vilja att du|jag vill att du|i want you to|i'd like you to|ska vi|let's|lets|nu|so|så|men)\\b[ ,]*"
    )
    // ("den där filmen var ju typ skitbra": said without meaning anything)
    private val fillers = setOf("ju", "typ", "liksom", "faktiskt", "nog", "väl", "asså", "alltså", "precis", "basically", "actually", "just", "like")
    private val tails = re("[ ,]*\\b(från där (?:vi|jag) (?:var|slutade)|där (?:vi|jag) (?:var|slutade)|from where (?:we|i) (?:left off|were|was|stopped)|en stund|ett tag|for a (?:bit|while|moment|second)|åt (?:mig|oss)|att (?:titta|kolla) på|to watch|ikväll|tillsammans|tack|tack så mycket|please|thanks|thank you|är du snäll|nu|now|då|va)$")

    private fun bare(s: String, name: String?): String {
        var t = s
        var again = true
        while (again) {
            val b = t
            if (name != null) t = t.removePrefix(name).trimStart()
            t = t.replace(manners, "").replace(tails, "").trim()
            again = t != b && t.isNotEmpty()
        }
        return t
    }

    private fun Regex.first(s: String): MatchResult? = find(s)
    private fun MatchResult.g(i: Int): String? = groupValues.getOrNull(i)?.trim()?.takeIf { it.isNotEmpty() }

    // ("teamen", "timmen": how the ears write "timern")
    private const val TIMER = "(?:\\S*timer[ns]?|timern|timers|teamen|timmen|\\S*larmet|\\S*larm|\\S*alarmet|\\S*alarm|alarms|nedräkning(?:en)?|countdown|[eä]\\S*klock(?:a|an|or)|klockan ring)"
    private val stopWords = "(?:stoppa|stopp|stop|avbryt|avbryter|ta bort|stäng av|slå av|cancel|turn off|delete|clear|remove|tysta|silence|dismiss|sluta)"

    private val timerStop = re("^$stopWords (?:på )?(alla |all |min |mitt |den |my |the |all the )*(?:(.+?)[- ]?)?$TIMER\\b(?: (?:för|for) (.+))?$")
    private val timerMore = re("^(?:lägg till|lägg på|ge (?:mig|den)|add|plus|give (?:me|it))\\b(.*)$")
    private val timerLeft = re("\\b(?:hur (?:lång tid|länge|mycket(?: tid)?) (?:är det |är |har jag )?kvar|när (?:ringer|är) (?:timern|äggen|den) ?(?:klara?|färdiga?)?$|how (?:long|much(?: time)?) (?:is )?(?:left|remaining))\\b")
    private val timerWord = re("\\b$TIMER\\b")
    private val timerLead = re("\\b(?:säg till|ring|räkna ned|räkna ner|tell me|count down|let me know|alarm|larma)\\b")
    private val wake = re("^(?:väck (?:mig|oss)|wake (?:me|us)(?: up)?)\\b(.*)$")
    private val remind = re("^(?:kom ihåg att påminna mig|påminn(?:a|er)? (?:mig|oss)|påmin (?:mig|oss)|kom ihåg|remind (?:me|us)|remember|don't let me forget|ge mig en påminnelse|lägg in(?: i kalendern)?|skriv upp|set a reminder|make a note)\\b(.*)$")

    private val agenda = re(
        "\\b(?:schema|schemat|kalendern|kalender|på gång|inbokat|bokat|planerat|calendar|schedule|agenda|planned|coming up|appointments?|möten|meetings?)\\b"
    )
    private val agendaNext = re("^(?:vad (?:har|gör) (?:jag|vi)(?: för (?:mig|oss))?|what(?:'s| is| do i have| have i got)|visa|show|when is|när är|har (?:jag|vi)|do i have|läs upp|read)\\b")
    private val whenIs = re("^(?:när (?:är|har jag|börjar|ska jag till)|hur länge (?:är det )?(?:till|tills|kvar till)|hur långt (?:är det )?(?:kvar )?(?:till|tills)|when (?:is|does|do i have)|how long (?:is it )?(?:until|till|to))\\b ?(.*)$")

    private val wish = re("^(?:vad (?:ska|kan|borde) (?:jag|vi) (?:se|titta på|kolla på)|what should (?:i|we) watch|föreslå|rekommendera|tipsa(?: mig| oss)?(?: om)?|suggest|recommend|hitta på något|(?:ge (?:mig|oss)|har du|jag behöver|vi vill ha|jag vill ha) (?:ett |några |lite )?(?:bra )?(?:film)?(?:tips|förslag)(?: på| om)?|vilken film (?:ska|kan|borde) (?:jag|vi|man) (?:se|titta på|kolla på))\\b(.*)$")
    private val something = re("\\b(?:något|nåt|nån|någon|några|something|anything|some)\\b")
    private val watch = re("^(?:jag |vi |i |we )?(?:vill |skulle vilja |want to |wanna |would like to |'d like to )?(?:se|titta på|kolla på|kolla|watch|see)\\b(?: på)? (.+)$")
    private val play = re("^(?:jag |vi |i |we )?(?:vill |skulle vilja |want to |wanna |would like to )?(?:spela(?: upp)?|play)\\b (.+)$")
    private val listen = re("^(?:jag |vi |i |we )?(?:vill |skulle vilja |want to |wanna |would like to )?(?:lyssna på|höra(?: på)?|hör(?: på)?|listen to|hear)\\b (.+)$")
    private val put = re("^(?:sätt på|put on|sätt igång|dra igång|slå på|turn on|switch on)\\b (.+)$")
    private val open = re("^(?:öppna|starta(?: upp)?|kör(?: igång)?|(?:jag |vi )?(?:vill )?(?:gå )?in på|ta fram|plocka fram|leta fram|ladda|gå till|ta mig till|visa|open|launch|start|go to|take me to|show(?: me)?|show)\\b (.+)$")
    private val find = re("^(?:sök(?: efter| på| upp)?|leta(?: efter| upp| reda på)?|hitta|search(?: for)?|look for|look up|find(?: me)?)\\b (.+)$")
    private val where = re("^(.+?)(?: (?:på|i|on|in|via|with|or|eller))? (youtube music|yt music|youtube|you tube|spotify|datorn|datan|pcn|pc|the pc|the computer|steam)$")

    private val tooMuch = re("^(?:(?:det|den|it|it's|its|ljudet|tvn|här) ?(?:är|is)? ?)(?:lite |alldeles |way |a bit )?(?:för|too) (\\S+)")
    private val lamp = "(?:\\S*lampan|\\S*lampa|\\S*lamporna|\\S*lampor|\\S*ljuset|\\S*ljus|\\S*belysningen|\\S*belysning|\\S*lights?|\\S*lamps?|lighting)"
    private val lampWord = re("\\b$lamp\\b")
    private val room = re("\\b(?:i|på|in|on|vid|by) (?:the |mitt |min |my )?([\\p{L} ]+?)(?: (?:till|to|på|at|lite)\\b.*)?$")
    private val rooms = listOf(
        "vardagsrum" to "living|vardagsrum", "sovrum" to "bedroom|sovrum", "kök" to "kitchen|kök", "hall" to "hall|hallway", "badrum" to "bath|badrum", "kontor" to "office|kontor|study",
        "living" to "living|vardagsrum", "bedroom" to "bedroom|sovrum", "kitchen" to "kitchen|kök", "bathroom" to "bath|badrum", "office" to "office|kontor", "balkong" to "balkong|balcony", "balcony" to "balkong|balcony"
    )

    private val goodNight = re("^(?:god ?natt|goodnight|good night|nu ska (?:jag|vi) sova|(?:jag|vi) ska sova|time for bed|(?:i'm|we're) going to bed|going to sleep)\\b")
    private val goodMorning = re("^(?:god ?morgon|good morning|gomorron)\\b")
    private val filmNight = re("^(?:(?:nu är det |it's |det är |sätt på |starta )?(?:film|bio)(?:kväll|läge|stund|dags|time)|(?:it's )?movie (?:night|time|mode)|(?:det är )?dags för film|gör det till bio|popcorn(?: time)?)\\b")

    private val volumeTo = re("\\b(?:volymen?|ljudet|volume|sound)\\b.*?\\b(?:till|på|to|at)\\b (.+)$")
    private val louder = re("^(?:höj(?: volymen| ljudet| lite)*|högre|turn (?:it |the volume |the sound )?up|volume up|louder|skruva upp|(?:lite |a bit )?(?:högre|louder))\\b")
    private val quieter = re("^(?:sänk(?: volymen| ljudet| lite)*|lägre|tystare|turn (?:it |the volume |the sound )?down|volume down|quieter|skruva ned?r?|(?:lite |a bit )?(?:lägre|tystare|quieter))\\b")
    private val mute = re("^(?:mute|tyst|stäng av ljudet|ljudet av|tysta (?:tvn|ljudet))\\b")
    private val unmute = re("^(?:unmute|ljudet på|sätt på ljudet|slå på ljudet|sound on)\\b")

    private val pause = re("^(?:pausa|paus|pause|stanna|vänta|hold on)\\b")
    private val goOn = re("^(?:spela|play|fortsätt|continue|resume|kör vidare|spela vidare)$")
    private val next = re("^(?:nästa|next|hoppa över|skip)(?: (?:låt|låten|avsnitt|avsnittet|video|song|track|episode|one|den här|this))*$")
    private val previous = re("^(?:föregående|förra|previous|last)(?: (?:låt|låten|avsnitt|avsnittet|video|song|track|episode|one))+$")
    private val restart = re("^(?:(?:spela |börja |ta den |kör )?(?:från början|om från början|om låten|om filmen)|börja om|start over|restart|from the (?:start|beginning))\\b")
    private val back = re("^(?:spola (?:tillbaka|bakåt)|backa|hoppa tillbaka|hoppa bakåt|rewind|go back|back|skip back)\\b(.*)$")
    private val forward = re("^(?:spola (?:fram(?:åt)?)|hoppa fram(?:åt)?|fast forward|forward|skip(?: ahead| forward)?|go forward)\\b(.*)$")
    private val whatSaid = re("^(?:vad sa(?:de)? (?:han|hon|de|hen|dom|den|du)|vad sades|va sa (?:han|hon|de|dom)|what did (?:he|she|they) (?:just )?say|what was that)\\b")
    private val filmEnd = re("\\b(?:när (?:är|slutar) (?:filmen|avsnittet|den|det här|programmet)(?: slut)?|hur (?:lång|mycket|länge).*\\bkvar (?:av|på|i) (?:filmen|avsnittet|den|matchen)|when (?:does|will|is) (?:it|this|the (?:film|movie|episode|show)) (?:end|over|finish|be over)|how (?:much|long) (?:is )?left (?:of|in) (?:the|this|it)\\b.*|hur långt är det kvar på filmen)\\b?")

    private val sleepWords = re("\\b(?:insomningstimer|sovtimer|sleep timer)\\b")
    private val off = re("^(?:stäng(?: ner)?(?: av)?|slå av|släck(?: ner)?|turn off|switch off|shut down|sleep|somna)(?: (?:tvn|teven|boxen|skärmen|allt|the tv|tv|the box|dig|everything))?\\b(.*)$")

    private val weather = re("\\b(?:väder|vädret|weather|regn|regna|regnar|snö|snöa|snöar|sol|rain|raining|snow|snowing|varmt|kallt|grader|umbrella|paraply|temperatur(?:en)?|temperature|forecast|prognosen?)\\b")
    private val clock = re("^(?:vad är klockan|hur mycket är klockan|what time is it|what's the time|what is the time|klockan)$")
    private val today = re("^(?:vilken dag är det|vad är det för dag|vilket datum är det|vad är det för datum|what day is it|what's the date|what is the date|vilken vecka är det|what week is it)\\b")
    private val goingOn = re("^(?:fortsätt (?:där|med|på|titta)|continue (?:where|watching|with)|var var (?:jag|vi)|where (?:was i|were we|did we stop)|spela vidare där)\\b")
    private val whoPicks = re("(?:\\b(?:välj|bestäm|slumpa)\\w* vem som\\b|\\bvem som (?:får |ska )?(?:välj|bestäm)|^(?:vem (?:väljer|får välja|bestämmer|ska välja)|who (?:picks|chooses|decides|gets to (?:pick|choose)))\\b)")
    private val coin = re("\\b(?:singla slant|krona eller klave|flip a coin|heads or tails|toss a coin)\\b")
    private val dice = re("\\b(?:kasta|slå|roll)(?: en| a| the)? (?:tärning|tärningen|dice|die)\\b")
    private val profile = re("^(?:byt(?: till)?(?: profil(?:en)?)?(?: till)?|switch to|change to|switch profile to|det är (?=\\p{L}+ (?:här|som tittar)$))\\b ?(.+)$")
    private val help = re("^(?:hjälp|help|vad kan (?:du|jag) (?:göra|säga|fråga)|what can (?:you|i) (?:do|say|ask)|hur funkar (?:du|det här))\\b")
    private val never = re("^(?:glöm det|strunta i det|skit i det|det var inget|inget|aldrig mind|never ?mind|forget it|cancel|avbryt|nej)$")
    private val undo = re("^(?:ångra(?: det)?|undo(?: that)?|gör det ogjort|ta tillbaka det)\\b")

    /** Ways to say what one thought, with or without the title first. */
    private val thought = re("^(?:jag |vi |i |we )(?:tyckte|tycker|thought|think|found)\\b ?(?:att |that )?(.+)$")
    private val liked = re("^(?:jag |vi |i |we )(?:verkligen |really |absolutely )?(älskade|älskar|gillade|gillar|tyckte om|hatade|hatar|avskydde|somnade (?:till|av|under)|loved|love|liked|like|enjoyed|hated|hate|(?:gillade|tyckte|liked|like) inte(?: om)?|didn't (?:really )?(?:like|enjoy)|did not like|fell asleep (?:to|during|in|watching))\\b ?(.*)$")
    private val was = re("^(.+?) (?:var|är|was|is|kändes|felt) (.+)$")
    private val grade = re("^(?:(?:jag |vi )?(?:ger|ge|i(?:'d)? give|give|betygsätt|sätt betyg på|rate)\\b )(.+)$")

    /**
     * Reads [text]. [name]: what the assistant is called, so "Mio, pausa" is "pausa". [titled]: a
     * film was just left, or is on, so "den var fantastisk" has something to be about.
     */
    fun read(text: String, now: ZonedDateTime, name: String? = null, swedishBefore: Boolean = true): Said {
        val all = SpokenTime.words(text)
        val s = bare(all.filterIndexed { i, x -> x !in fillers || x == "like" && (all.getOrNull(i - 1) in LIKED || i == all.lastIndex) || x == "just" && i == all.lastIndex }.joinToString(" ").replace(DEN, ""), name?.lowercase())
            .let { b -> DOING[b.substringBefore(' ')]?.let { it + b.removePrefix(b.substringBefore(' ')) } ?: b }
        val w = s.split(' ').filter { it.isNotEmpty() }
        val swedish = isSwedish(all, swedishBefore)
        return Said(if (w.isEmpty()) Ask.Unknown(text.trim()) else ask(s, w, text.trim(), now), swedish)
    }

    private val LIKED = setOf("i", "really", "didn't", "don't", "not", "we", "something", "movie", "anything", "would", "more", "i'd")
    private val DEN = re("^den (?:där|här) (?=(?!filmen|serien|är|var)\\S)")

    /** "kan du släcka": what is asked for so is the same as "släck". */
    private val DOING = mapOf("släcka" to "släck", "tända" to "tänd", "stänga" to "stäng", "sätta" to "sätt", "ställa" to "ställ", "höja" to "höj", "sänka" to "sänk", "köra" to "kör", "påminna" to "påminn",
        "väcka" to "väck", "lägga" to "lägg", "göra" to "gör", "byta" to "byt", "söka" to "sök", "säga" to "säg", "dra" to "dra", "slå" to "slå", "hoppa" to "hoppa", "skruva" to "skruva", "välja" to "välj", "ge" to "ge", "stoppa" to "stoppa")

    private fun ask(s: String, w: List<String>, text: String, now: ZonedDateTime): Ask {
        if (never.matches(s)) return Ask.Never
        if (undo.containsMatchIn(s)) return Ask.Undo
        if (help.containsMatchIn(s)) return Ask.Help
        if (goodNight.containsMatchIn(s)) return Ask.Scene(Ask.SceneKind.GoodNight)
        if (goodMorning.containsMatchIn(s)) return Ask.Scene(Ask.SceneKind.GoodMorning)
        if (filmNight.containsMatchIn(s)) return Ask.Scene(Ask.SceneKind.FilmNight)
        if (coin.containsMatchIn(s)) return Ask.Coin
        if (dice.containsMatchIn(s)) return Ask.Dice
        if (whoPicks.containsMatchIn(s)) return Ask.WhoPicks
        if (clock.matches(s)) return Ask.Clock
        if (today.containsMatchIn(s)) return Ask.Today
        if (whatSaid.containsMatchIn(s)) return Ask.WhatSaid
        if (filmEnd.containsMatchIn(s)) return Ask.FilmEnd
        timers(s, w, now)?.let { return it }
        lights(s, w)?.let { return it }
        sound(s, w)?.let { return it }
        film(s, w)?.let { return it }
        opinion(s, text)?.let { return it }
        planned(s, w, now)?.let { return it }
        if (weather.containsMatchIn(s) && w.size >= 2 && !watch.matches(s) && !find.matches(s)) return Ask.Weather(SpokenTime.day(w, now.toLocalDate())?.value)
        return wanted(s, text)
    }

    /** What a wait is for, without the words round it: "för äggen" -> "ägg". */
    private fun label(left: List<String>): String? {
        val skip = setOf("för", "for", "till", "to", "the", "min", "mitt", "my", "en", "ett", "a", "an", "på", "on", "i", "in", "of", "det", "den", "att", "är", "med", "when", "när", "om", "att", "so", "mig", "me", "nu", "lite", "kl", "klockan", "at")
        val drop = re("^(?:sätt|ställ|starta|stoppa|lägg|gör|dra|kör|set|start|make|put|create|a|up|igång|säg|ring|tell|let|know|räkna|ned|ner|count|down|larma|ny|new|ge|give|vill|ha|jag|i|want|need|behöver|$TIMER)$")
        val kept = left.filterNot { drop.matches(it) }
        // (a label ends where a small word leads on to nothing: only its own small words inside are kept)
        val a = kept.indexOfFirst { it !in skip }
        if (a < 0) return null
        val b = kept.indexOfLast { it !in skip }
        return kept.subList(a, b + 1).joinToString(" ").takeIf { it.length in 2..40 }
    }

    /** What one cooks without knowing how long: an egg, a pot of tea. Minutes from boiling water. */
    private fun known(s: String): Long? {
        val min = 60_000L
        return when {
            re("\\b(?:ägg|äggen|ägget|eggs?)\\b").containsMatchIn(s) -> when {
                re("\\b(?:löskokt\\S*|lösa|soft\\S*|runny)\\b").containsMatchIn(s) -> 5 * min
                re("\\b(?:hårdkokt\\S*|hårda|hard\\S*)\\b").containsMatchIn(s) -> 9 * min
                re("\\b(?:krämig\\S*|mellankokt\\S*|jammy|medium)\\b").containsMatchIn(s) -> 7 * min
                else -> null
            }
            re("\\b(?:te|teet|tea)\\b").containsMatchIn(s) -> 4 * min
            else -> null
        }
    }

    private fun timers(s: String, w: List<String>, now: ZonedDateTime): Ask? {
        wake.first(s)?.let { m ->
            val rest = m.g(1)?.split(' ').orEmpty()
            SpokenTime.moment(rest, now, wake = true, loose = true)?.let { return Ask.Alarm(it.value.at, null) }
            SpokenTime.moment(listOf("klockan") + rest, now, wake = true)?.let { return Ask.Alarm(it.value.at, null) }
        }
        // "timmar på sju minuter": how the ears write a timer said fast
        val sooner = re("^(?:timmar?|timme[nr]?|tima|time) (?:på|for) (?=.*\\b(?:minut|sekund|minute|second))")
        if (sooner.containsMatchIn(s)) return timers(s.replace(sooner, "timer på "), s.replace(sooner, "timer på ").split(' '), now)
        remind.first(s)?.let { m ->
            val r = reminder(m.g(1)?.split(' ').orEmpty(), now)
            // (said with nothing to be reminded of: a timer)
            if (r is Ask.Remind && r.what.isEmpty()) SpokenTime.length(w)?.let { return Ask.Timer(it.value, null) }
            return r
        }
        val length = SpokenTime.length(w)
        // (the ears write "nej, avbryt timern" as "när jag avbryter teamen")
        val end = timerStop.first(s.replace(re("^(?:när jag|när) (?=avbryt)"), ""))
        if (end != null && length == null && !sleepWords.containsMatchIn(s)) {
            val l = (end.g(3) ?: end.g(2))?.split(' ')?.let(::label)
            return Ask.TimerStop(l, s.contains("alla") || re("\\ball\\b").containsMatchIn(s))
        }
        if (timerLeft.containsMatchIn(s) && !re("\\b(?:till|until|av filmen|på filmen)\\b").containsMatchIn(s)) return Ask.TimerLeft
        if (length != null) timerMore.first(s)?.let { if (!remind.containsMatchIn(s) && (w.size <= 6 || timerWord.containsMatchIn(s))) return Ask.TimerMore(length.value) }
        if (sleepWords.containsMatchIn(s)) return Ask.Sleep(if (length != null) (length.value / 60_000).toInt() else if (end != null || re("\\b(?:av|off|bort)\\b").containsMatchIn(s)) 0 else 30)
        val timer = timerWord.containsMatchIn(s)
        if (timer || timerLead.containsMatchIn(s)) {
            val moment = SpokenTime.moment(w, now, loose = true)
            val from = w.indices.firstOrNull { w[it] == "om" || w[it] == "in" }
            if (length != null && (moment == null || from != null || !moment.value.timed)) return Ask.Timer(length.value, label(w.take(length.from) + w.drop(length.to)))
            if (moment != null && moment.value.timed) return Ask.Alarm(SpokenTime.moment(w, now, wake = re("\\b(?:imorgon|tomorrow)\\b").containsMatchIn(s), loose = true)!!.value.at, label(SpokenTime.withoutMoment(w, now, loose = true)))
            known(s)?.let { return Ask.Timer(it, label(w)) }
            if (timer && re("^(?:sätt|ställ|starta|stoppa|lägg|gör|set|start|make|a|en|ett|ny|new)\\b").containsMatchIn(s)) return Ask.Timer(0, label(w))
        }
        // "tio minuter för äggen", "fem minuter": a length and hardly anything else
        if (length != null && length.from <= 1 && !re("^(?:om|in|spola|hoppa|skip|rewind|backa|stäng|turn|sov|sleep)\\b").containsMatchIn(s)) {
            val rest = w.drop(length.to)
            if (rest.isEmpty() && length.from == 0 || rest.firstOrNull() in setOf("för", "for", "till", "på") && rest.size <= 5) return Ask.Timer(length.value, label(rest))
        }
        // "koka löskokta ägg"
        if (re("^(?:koka|kokar|boil|cook|brygg|brew|make|jag kokar|i'm boiling|stoppa på|sätt på)\\b").containsMatchIn(s)) known(s)?.let { return Ask.Timer(it, label(w.drop(1))) }
        return null
    }

    private fun reminder(rest: List<String>, now: ZonedDateTime): Ask {
        val at = SpokenTime.moment(rest, now)
        var left = SpokenTime.withoutMoment(rest, now)
        val lead = setOf("att", "om", "to", "about", "på", "det", "that", "of", "i", "kalendern")
        while (left.firstOrNull() in lead) left = left.drop(1)
        while (left.lastOrNull() in lead) left = left.dropLast(1)
        return Ask.Remind(left.joinToString(" "), at?.value?.at)
    }

    private fun lights(s: String, w: List<String>): Ask? {
        if (re("\\b(?:tvn|tv|teven|skärmen|boxen)\\b").containsMatchIn(s) && !lampWord.containsMatchIn(s)) return null
        // "det är för mörkt här inne": said as what is wrong, not as what to do
        tooMuch.first(s)?.g(1)?.let { x ->
            if (x.startsWith("mörk") || x == "dark") return Ask.Lights(where(s), step = 0.3f)
            if (x.startsWith("ljus") || x == "bright") return Ask.Lights(where(s), step = -0.3f)
        }
        val lit = lampWord.containsMatchIn(s)
        val dark = re("^(?:tänd|släck|dimma|dämpa)\\b").containsMatchIn(s)
        val cozy = re("\\b(?:mysigt?|mysiga|mysbelysning\\S*|cozy|cosy|hemtrevligt|stämning\\S*|nice|fin|fint|skön|skönt|varmt ljus|warm light)\\b").containsMatchIn(s)
        val makes = re("^(?:gör|fixa|ordna|skapa|sätt|ställ|ge|make|set|create|give)\\b").containsMatchIn(s)
        // ("sätt på ljudet", "ljus" in a title: only with a word for a lamp, or words only lamps take)
        // ("gör det ... här inne": whatever the ears made of "cozy", it was about the light)
        if (!lit && !dark && !cozy && re("^(?:gör|make) (?:det|it)\\b.*\\b(?:här inne|i rummet|in here)$").containsMatchIn(s)) {
            if (re("\\b(?:mörk\\S*|dark\\S*)\\b").containsMatchIn(s)) return Ask.Lights(null, step = -0.3f)
            if (re("\\b(?:ljus\\S*|bright\\S*)\\b").containsMatchIn(s)) return Ask.Lights(null, step = 0.3f)
            return Ask.Lights(null, on = true, mood = Ask.Mood.Cozy)
        }
        if (!lit && !dark && !(cozy && makes && w.size <= 5)) return null
        if (!lit && re("\\b(?:musik|music|film|spel|låt)\\b").containsMatchIn(s)) return null
        if (re("^(?:sök|search|spela|play|titta|watch|jag vill se|öppna|open|påminn|remind)\\b").containsMatchIn(s)) return null
        val at = where(s.replace(re("\\b\\S+(?: \\S+)? (?:procent|percent)\\b"), "").trim())
        val mood = when {
            re("\\b(?:film|filmen|bio|filmljus\\S*|movie|cinema)\\b").containsMatchIn(s) && !re("^släck").containsMatchIn(s) -> Ask.Mood.Film
            re("\\b(?:neon|tokyo|cyberpunk|synthwave|party|fest|disco|rosa|lila|pink|purple)\\b").containsMatchIn(s) -> Ask.Mood.Neon
            re("\\b(?:solnedgång\\S*|sunset|orange)\\b").containsMatchIn(s) -> Ask.Mood.Sunset
            re("\\b(?:natt|nattljus\\S*|nattlampa\\S*|night)\\b").containsMatchIn(s) -> Ask.Mood.Night
            re("\\b(?:jobb\\S*|plugg\\S*|dagsljus\\S*|skarpt|starkt|klart|bright|daylight|work|study|städ\\S*)\\b").containsMatchIn(s) -> Ask.Mood.Bright
            cozy -> Ask.Mood.Cozy
            else -> null
        }
        val percent = re("\\b(\\p{L}+|\\d+)(?: (\\p{L}+))? (?:procent|percent)\\b").first(s)?.let { m ->
            SpokenTime.number(listOfNotNull(m.g(1), m.g(2)), 0)?.first ?: SpokenTime.number(listOfNotNull(m.g(2)), 0)?.first
        } ?: if (re("\\b(?:hälften|halvt|half)\\b").containsMatchIn(s)) 50 else null
        if (percent != null) return Ask.Lights(at, on = percent > 0, level = percent.coerceIn(0, 100) / 100f)
        val on = re("^(?:tänd|slå på|sätt på|turn on|switch on|lights on)\\b|\\b(?:på|on)$|^turn (?:the )?.*\\bon\\b").containsMatchIn(s)
        val off = re("^(?:släck|stäng av|slå av|stäng|turn off|switch off|lights off|kill)\\b|\\b(?:av|off)$|^turn (?:the )?.*\\boff\\b").containsMatchIn(s)
        if (off) return Ask.Lights(at, on = false)
        if (mood != null) return Ask.Lights(at, on = true, mood = mood)
        if (re("\\b(?:dimma|dämpa|mörkare|svagare|sänk|dim|dimmer|darker|lower|mindre)\\b").containsMatchIn(s)) return Ask.Lights(at, step = -0.3f)
        if (re("\\b(?:ljusare|starkare|höj|brighter|raise|mer|more)\\b").containsMatchIn(s)) return Ask.Lights(at, step = 0.3f)
        if (on) return Ask.Lights(at, on = true)
        return null
    }

    /** The room named, as the words a lamp there may be called by ("living|vardagsrum"), or the lamp's own name. */
    internal fun room(text: String): String? = where(SpokenTime.words(text).joinToString(" "))
    internal fun wished(text: String): String = wishOf(SpokenTime.words(text).joinToString(" ")) ?: ""

    private fun where(s: String): String? {
        rooms.firstOrNull { (k, _) -> re("\\b$k\\S*").containsMatchIn(s) }?.let { return it.second }
        if (re("\\b(?:alla|allt|all|everything|every)\\b").containsMatchIn(s)) return null
        room.first(s)?.g(1)?.let { r -> if (r !in setOf("rummet", "room", "rum", "the room", "here", "här", "hela huset", "off", "on", "av", "kväll", "tv", "tvn") && !re("^(?:$lamp|\\d+.*)$").matches(r)) return r.trim() }
        // "golvlampan", "sänglampan": a lamp by its own name
        re("\\b(\\p{L}{3,})(?:lampan|lampa|lamporna|ljuset|lamp|light)\\b").first(s)?.g(1)?.let { n -> if (n !in setOf("tak", "natt", "film", "mys", "dags", "night", "day") || n == "tak") return n }
        return null
    }

    private fun sound(s: String, w: List<String>): Ask? {
        tooMuch.first(s)?.g(1)?.let { x -> if (x in setOf("högt", "hög", "loud")) return Ask.Volume(step = -3); if (x in setOf("lågt", "tyst", "quiet", "low")) return Ask.Volume(step = 3) }
        if (re("^(?:jag hör inte|jag hör inget|i can't hear|can't hear)\\b").containsMatchIn(s)) return Ask.Volume(step = 3)
        if (unmute.containsMatchIn(s)) return Ask.Volume(mute = false)
        if (mute.containsMatchIn(s)) return Ask.Volume(mute = true)
        volumeTo.first(s)?.g(1)?.let { n -> SpokenTime.number(n.split(' '), 0)?.let { return Ask.Volume(to = it.first.coerceIn(0, 100)) } }
        val much = re("\\b(?:mycket|ordentligt|rejält|a lot|way)\\b").containsMatchIn(s)
        if (w.size <= 6 && louder.containsMatchIn(s)) return Ask.Volume(step = if (much) 4 else 2)
        if (w.size <= 6 && quieter.containsMatchIn(s)) return Ask.Volume(step = if (much) -4 else -2)
        return null
    }

    private val computer = re("^((?:starta|sätt på|slå på|väck|sätt igång|stäng av|slå av|släck|sätt|söv|start|turn on|switch on|wake|turn off|switch off|put|sleep|shut down) (?:upp |up )?)(?:min |speldatorn? |my |the )?(?:dator|datorn|speldatorn|pc|pcn|pc:n|computer|gaming pc)(?: (?:i viloläge|i sömn|på vila|to sleep|up))?$")

    private fun film(s: String, w: List<String>): Ask? {
        if (goingOn.containsMatchIn(s)) return Ask.Continue
        if (pause.containsMatchIn(s) && w.size <= 3) return Ask.Media(Ask.Press.Pause)
        if (goOn.matches(s)) return Ask.Media(Ask.Press.Play)
        if (restart.containsMatchIn(s)) return Ask.Media(Ask.Press.Restart)
        if (next.matches(s)) return Ask.Media(Ask.Press.Next)
        if (previous.matches(s)) return Ask.Media(Ask.Press.Previous)
        // (so many seconds or minutes, or as far as the remote's own button goes)
        back.first(s)?.let { m -> val l = SpokenTime.length(m.g(1)?.split(' ').orEmpty()); if (l != null || w.size <= 3) return Ask.Seek(-(l?.value ?: 15_000L)) }
        forward.first(s)?.let { m -> val l = SpokenTime.length(m.g(1)?.split(' ').orEmpty()); if (l != null || w.size <= 3) return Ask.Seek(l?.value ?: 30_000L) }
        // (the PC by its own word, before the TV's "stäng av" is thought of)
        computer.first(s)?.let { m -> return Ask.Computer(re("^(?:starta|sätt på|slå på|väck|sätt igång|start|turn on|switch on|wake)").containsMatchIn(m.g(1)!!)) }
        off.first(s)?.let { m ->
            if (!re("^(?:stäng av|slå av|turn off|switch off|släck) (?!(?:tv|tvn|teven|boxen|allt|the tv|the box|dig|everything|om|in|efter|after)\\b)").containsMatchIn(s)) {
                val l = SpokenTime.length(m.g(1)?.split(' ').orEmpty())
                return if (l != null) Ask.Sleep((l.value / 60_000).toInt().coerceAtLeast(1)) else if (m.g(1) == null) Ask.Standby else null
            }
        }
        return null
    }

    private fun opinion(s: String, text: String): Ask? {
        val it = re("^(?:den här filmen|den här serien|det här avsnittet|det här|den här|den|det|filmen|serien|avsnittet|this (?:movie|film|show|one)|the (?:movie|film|show|series|episode)|this|that|it)$")
        fun about(t: String?): String? = t?.trim()?.replace(re("^(?:filmen|serien|the (?:movie|film|series|show)) (?=\\S)"), "")?.takeIf { x -> x.isNotEmpty() && !it.matches(x) }
        liked.first(s)?.let { m ->
            val how = m.g(1)!!
            val v = if (re("\\b(?:inte|didn't|not)\\b").containsMatchIn(how)) Verdict.NotForMe else if (how == "tyckte om") Verdict.Like else Verdicts.of(how) ?: return@let
            val rest = m.g(2)?.replace(re("\\s*\\b(?:(?:väldigt|så|riktigt|jätte|very|so) ?(?:mycket|much)|jättemycket|mycket|verkligen|a lot)$"), "")?.ifBlank { null }
            // ("jag gillar inte den", "i didn't like it": the "not" is part of how it was liked)
            val no = rest?.startsWith("inte ") == true
            val t = about(if (no) rest!!.removePrefix("inte ").removePrefix("om ") else rest?.removePrefix("om "))
            return Ask.Opinion(t, if (no) Verdict.NotForMe else v, text)
        }
        grade.first(s)?.g(1)?.let { rest ->
            val g = Verdicts.grade(rest.split(' ')) ?: return@let
            return Ask.Opinion(about(g.second), g.first, text)
        }
        val body = thought.first(s)?.g(1)
        was.first(body ?: s)?.let { m ->
            val v = Verdicts.of(m.g(2)!!) ?: Verdicts.grade(m.g(2)!!.split(' '))?.first ?: return@let
            val t = m.g(1)!!
            if (body == null && re("^(?:vad|när|hur|var|vem|what|when|how|who|where|is|är)\\b").containsMatchIn(t)) return@let
            return Ask.Opinion(about(t), v, text)
        }
        // "Interstellar, en fyra av fem"
        if (s.split(' ').size <= 10) Verdicts.grade(s.split(' '))?.let { g -> if (!timerWord.containsMatchIn(s)) return Ask.Opinion(about(g.second), g.first, text) }
        // "fantastisk film", "jag tyckte den sög", "what a great movie"
        if (body != null) Verdicts.of(body)?.let { v -> return Ask.Opinion(null, v, text) }
        if (re("^(?:vilken |what an? |riktigt |en |a )*(?:\\S+ ){1,3}(?:film|serie|movie|show)$").matches(s)) Verdicts.of(s)?.let { v -> return Ask.Opinion(null, v, text) }
        return null
    }

    private fun planned(s: String, w: List<String>, now: ZonedDateTime): Ask? {
        val day = SpokenTime.day(w, now.toLocalDate())?.value
        whenIs.first(s)?.g(1)?.let { rest ->
            val what = SpokenTime.withoutMoment(rest.split(' '), now).filterNot { it in setOf("det", "min", "mitt", "my", "the", "en", "ett", "nästa", "next", "att", "jag", "ska", "till") }.joinToString(" ")
            if (agenda.containsMatchIn(what) && what.split(' ').size == 1 && !re("möte|meeting").containsMatchIn(what)) return Ask.Agenda(day)
            if (what.isNotEmpty()) return Ask.AgendaWhen(what)
        }
        if (agenda.containsMatchIn(s) && !watch.matches(s) && !find.matches(s)) return Ask.Agenda(day)
        // "vad händer imorgon", "vad gör jag på fredag", "what am i doing tomorrow"
        if (re("^(?:vad (?:händer|gör jag|gör vi|har jag|har vi)|what(?:'s| is) (?:happening|on|up)|what am i doing|what do i have)\\b").containsMatchIn(s) && (day != null || w.size <= 5)) return Ask.Agenda(day)
        return null
    }

    private val wishWords = mapOf(
        "rolig" to "funny", "roligt" to "funny", "roliga" to "funny", "kul" to "funny", "komedi" to "comedy", "skrattig" to "funny", "läskig" to "scary", "läskigt" to "scary", "läskiga" to "scary", "skräck" to "horror", "skräckfilm" to "horror",
        "romantisk" to "romantic", "romantiskt" to "romantic", "action" to "action", "actionfilm" to "action", "spännande" to "thriller", "thriller" to "thriller", "äventyr" to "adventure", "tecknad" to "animated", "tecknat" to "animated", "animerad" to "animated", "animerat" to "animated",
        "anime" to "anime", "deckare" to "detective", "kriminal" to "crime", "dokumentär" to "documentary", "dokumentärer" to "documentary", "drama" to "drama", "sorglig" to "sad", "sorgligt" to "sad", "familjefilm" to "family", "familj" to "family", "barnen" to "kids",
        "fantasy" to "fantasy", "historisk" to "historical", "musikal" to "musical", "mysterium" to "mystery", "rymd" to "space", "rymden" to "space", "scifi" to "scifi", "sci-fi" to "scifi", "krig" to "war", "krigsfilm" to "war", "western" to "western",
        "kort" to "short", "kortare" to "short", "film" to "films", "filmer" to "films", "serie" to "series", "serier" to "series", "gammal" to "old", "ny" to "new", "nytt" to "new",
        "åttiotalet" to "80s", "nittiotalet" to "90s", "sjuttiotalet" to "70s", "åttiotals" to "80s", "nittiotals" to "90s"
    )

    /** A wish in the search's own words, or null when nothing in it says what kind. */
    internal fun wishOf(s: String): String? {
        val w = SpokenTime.words(s.replace(Regex("(\\d0)[- ]?tal(?:et|s)?"), "$1s"))
        val length = if (re("\\b(?:under|kortare än|max|less than|shorter than)\\b").containsMatchIn(s)) SpokenTime.length(w)?.value?.div(60_000) else null
        val english = setOf("funny", "scary", "romantic", "exciting", "comedy", "horror", "action", "thriller", "documentary", "drama", "sad", "animated", "anime", "fantasy", "scifi", "space", "crime", "war", "western", "mystery", "family", "short", "old", "new", "60s", "films", "movies", "movie", "film", "series", "show", "80s", "90s", "70s")
        val out = w.mapNotNull { x -> wishWords[x] ?: x.takeIf { it in english } }.distinct()
        // (a kind of film first: "film" alone is no wish)
        if (out.all { it in setOf("films", "film", "movie", "movies", "series", "show", "new", "old") } && length == null) return null
        return (out + listOfNotNull(length?.let { "under $it minutes" })).joinToString(" ")
    }

    private fun wanted(s: String, text: String): Ask {
        // (the words as they were said, capitals and all, for a search one will read)
        wish.first(s)?.let { return Ask.Suggest(wishOf(it.g(1).orEmpty()) ?: "") }
        profile.first(s)?.g(1)?.let { n -> if (n.split(' ').size <= 3) return Ask.Profile(n.removeSuffix(" profil").removeSuffix(" här").removeSuffix(" som tittar").removeSuffix("'s profile").removeSuffix("s profil")) }
        find.first(s)?.g(1)?.let { q ->
            where.first(q)?.let { m -> app(m.g(2)!!)?.let { a -> return if (a == "pc") Ask.Play(m.g(1)!!, Ask.Kind.Game) else Ask.Play(m.g(1)!!, Ask.Kind.Music, a) } }
            if (something.containsMatchIn(q)) return Ask.Suggest(wishOf(q) ?: "")
            return Ask.Find(q)
        }
        listen.first(s)?.g(1)?.let { return named(it, Ask.Kind.Music) }
        watch.first(s)?.g(1)?.let { q ->
            if (something.containsMatchIn(q)) return Ask.Suggest(wishOf(q) ?: "")
            return named(q, Ask.Kind.Film)
        }
        play.first(s)?.g(1)?.let { q -> return named(q, if (re("\\b(?:låten|musik|music|song|album|albumet|spellistan|playlist)\\b").containsMatchIn(q)) Ask.Kind.Music else Ask.Kind.Any) }
        put.first(s)?.g(1)?.let { q ->
            if (something.containsMatchIn(q) && q.split(' ').size <= 4) return Ask.Suggest(wishOf(q) ?: "")
            return named(q, Ask.Kind.Any)
        }
        open.first(s)?.g(1)?.let { q ->
            where.first(q)?.let { return named(q, Ask.Kind.Any) }
            if (q.startsWith("spelet ") || q.startsWith("game ")) return named(q, Ask.Kind.Game)
            if (q.startsWith("filmen ") || q.startsWith("serien ")) return named(q, Ask.Kind.Film)
            return Ask.Open(q.removePrefix("appen ").removePrefix("the ").removeSuffix(" appen").removeSuffix(" app"))
        }
        // "något roligt", "something funny under two hours": a wish with nothing before it
        if (something.containsMatchIn(s) && s.split(' ').size <= 9) wishOf(s)?.let { return Ask.Suggest(it) }
        return Ask.Unknown(text)
    }

    private fun app(w: String): String? = when (w) {
        "youtube", "you tube" -> "youtube"
        "spotify" -> "spotify"
        "youtube music", "yt music" -> "youtube music"
        "datorn", "datan", "pc", "pcn", "the pc", "the computer", "steam" -> "pc"
        else -> null
    }

    private fun named(q: String, kind: Ask.Kind): Ask {
        val at = where.first(q)
        val a = at?.g(2)?.let(::app)
        val name = (if (a != null) at.g(1)!! else q).replace(re("^(?:filmen|serien|spelet|låten|musiken|the (?:movie|film|series|show|game|song)) (?=\\S)"), "").removeSuffix(" ikväll").removeSuffix(" tonight").trim()
        val k = when {
            a == "pc" || re("^(?:spelet|the game) ").containsMatchIn(q) -> Ask.Kind.Game
            re("^(?:filmen|serien|the (?:movie|film|series|show)) ").containsMatchIn(q) -> Ask.Kind.Film
            re("^(?:låten|musiken|the song) ").containsMatchIn(q) -> Ask.Kind.Music
            a != null -> Ask.Kind.Music
            else -> kind
        }
        return Ask.Play(name, k, a?.takeIf { it != "pc" })
    }
}
