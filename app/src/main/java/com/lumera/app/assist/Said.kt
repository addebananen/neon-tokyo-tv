package com.lumera.app.assist

import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/** What a spoken sentence asks the box for. */
sealed class Ask {
    /** [instead]: of the one that runs. */
    data class Timer(val ms: Long, val label: String?, val instead: Boolean = false) : Ask()
    /** [days]: it comes again on these days of the week (1 Monday); [lit]: the lamps come on with it. */
    data class Alarm(val at: ZonedDateTime, val label: String?, val days: Set<Int> = emptySet(), val lit: Boolean = false, val instead: Boolean = false) : Ask()
    data class TimerMore(val ms: Long, val label: String? = null) : Ask()
    /** [kind] as it was named; null: whatever runs. */
    data class TimerStop(val label: String?, val all: Boolean, val kind: Runs? = null, /** Only the one of this day. */ val day: LocalDate? = null) : Ask()
    /** From its beginning, once more. */
    data class TimerAgain(val label: String?) : Ask()
    data object TimerHold : Ask()
    /** What waits of its kind: one's reminders, the alarms. */
    data class Waiting(val kind: Runs) : Ask()
    enum class Runs { Timer, Alarm, Remind }
    /** What just rang, once more in a while. */
    data class Snooze(val ms: Long) : Ask()
    data object TimerLeft : Ask()
    /** [at] null: no hour was said, and the box asks for one. */
    data class Remind(val what: String, val at: ZonedDateTime?, val days: Set<Int> = emptySet(), val atEnd: Boolean = false) : Ask()
    /** A wish for later, in its own words. [at] null: when what plays is over. */
    data class Later(val at: ZonedDateTime?, val words: String) : Ask()
    /** The calendar of [day], or what comes next when none was said. */
    data class Agenda(val day: LocalDate?, val days: Int = 1) : Ask()
    data class AgendaWhen(val what: String) : Ask()

    enum class Kind { Any, Film, Game, Music }
    data class Play(val name: String, val kind: Kind, val app: String? = null) : Ask()
    data class Open(val name: String) : Ask()
    /** Out of it, to Home. [name] null: whatever is on. */
    data class Close(val name: String?) : Ask()
    /** Kept for later, among what one wants to see. */
    data class Save(val name: String) : Ask()
    /** Off that list again, and the list itself. */
    data class Unsave(val name: String) : Ask()
    data object ShowList : Ask()
    data class Find(val query: String) : Ask()
    /** Something like this one. */
    data class Alike(val name: String) : Ask()
    /** What is on now: its name. */
    data object WhatsOn : Ask()
    /** A wish, not a title: the search's own words for it ("funny films under 2 hours"). */
    /** [past]: what was offered already in this talk, and not wanted. */
    data class Suggest(val wish: String, val past: Set<String> = emptySet()) : Ask()
    /** "ja", to what it offered. */
    data object Yes : Ask()
    data object Continue : Ask()
    /** [title] null: the one on now, or the last one seen. */
    data class Opinion(val title: String?, val verdict: Verdict, val words: String) : Ask()

    enum class Mood { Cozy, Film, Bright, Neon, Sunset, Night }
    /** [on], [level] 0..1 and [mood], each only when said; [step]: brighter or dimmer. */
    enum class Colour { Red, Orange, Yellow, Green, Cyan, Blue, Violet, Pink, White, Warm }
    /** [but]: the lamps left as they are. */
    data class Lights(val where: String?, val on: Boolean? = null, val level: Float? = null, val step: Float? = null, val mood: Mood? = null, val colour: Colour? = null, val but: String? = null, /** The whole home was said. */ val all: Boolean = false) : Ask()
    /** Are they on? */
    data class LampsNow(val where: String?) : Ask()
    enum class SceneKind { FilmNight, GoodNight, GoodMorning }
    data class Scene(val kind: SceneKind) : Ask()

    data class Volume(val to: Int? = null, val step: Int? = null, val mute: Boolean? = null) : Ask()
    enum class Press { Pause, Play, Next, Previous, Restart }
    data class Media(val press: Press) : Ask()
    data class Seek(val ms: Long) : Ask()
    data class SeekTo(val ms: Long) : Ask()
    /** [lang]: "sv", "en"; null when none was said. */
    data class Subtitles(val on: Boolean, val lang: String? = null) : Ask()
    data object FilmEnd : Ask()
    data object WhatSaid : Ask()
    /** 0 takes the timer away. */
    data class Sleep(val minutes: Int) : Ask()
    /** The TV goes dark as what plays is over. */
    data object SleepAtEnd : Ask()
    data object Standby : Ask()
    data object RestartBox : Ask()
    /** One step back, as the remote's button. */
    data object Back : Ask()
    /** The PC with the games: woken, or put to sleep. */
    data class Computer(val on: Boolean) : Ask()

    data class Weather(val day: LocalDate?, val days: Int = 1, val place: String? = null) : Ask()
    data class ClockIn(val place: String) : Ask()
    /** Which day it is then: [name] as it was said ("julafton"). */
    data class DayOf(val day: LocalDate, val name: String?) : Ask()
    data object Clock : Ask()
    data object Today : Ask()
    data object WhoPicks : Ask()
    data object Coin : Ask()
    data object Dice : Ask()
    /** Said to it rather than asked of it: thanks, hello, a kind word. */
    enum class Chats { Thanks, Hello, HowAreYou, Sweet, Love, Who, Dance, Joke, Bye, Party, Tired, Bad, Hear }
    data class Chat(val about: Chats) : Ask()
    data class Profile(val name: String) : Ask()
    data object Help : Ask()
    data object Never : Ask()
    data object Undo : Ask()
    /** Nothing it knows: what it heard is said back, nothing is done. */
    /** [sure]: it was not for the box at all, and nothing it is rather like is looked for. */
    data class Unknown(val text: String, val sure: Boolean = false) : Ask()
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
            "jag skulle vilja att du|jag vill att du|ursäkta(?: mig)?|excuse me|jag undrar om (?:du|ni|vi) (?:kan|skulle kunna)|jag undrar|jag skulle vilja veta|i was wondering if you could|i wonder|(?:vara|var)(?: så)? (?:snäll|vänlig|gullig) och|be so kind (?:as )?to|(?:berätta|säg|säga)(?: för)?(?: mig| oss)? (?=(?:vad|när|hur|vilken|vilket|om) )|tell me (?=(?:what|when|how|which) )|vet du|skulle du vilja|orkar du|" +
            "i want you to|i'd like you to|ska vi|let's|lets|nu|so|så|men)\\b[ ,]*"
    )
    // ("den där filmen var ju typ skitbra": said without meaning anything)
    private val fillers = setOf("ju", "typ", "liksom", "faktiskt", "nog", "väl", "asså", "alltså", "precis", "basically", "actually", "just", "like")
    private val tails = re("[ ,]*\\b(från där (?:vi|jag) (?:var|slutade)|där (?:vi|jag) (?:var|slutade)|from where (?:we|i) (?:left off|were|was|stopped)|en stund|ett tag|for a (?:bit|while|moment|second)|åt (?:mig|oss)|att (?:titta|kolla) på|to watch|ikväll|tillsammans|snälla|är du gullig|om du kan|tack|tack så mycket|please|thanks|thank you|är du snäll|nu|now|då|va)$")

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
    private const val TIMER = "(?:\\S*timer[ns]?|\\S*timrar(?:na)?|timern|timers|teamen|timmen|\\S*larmet|\\S*larmen|\\S*larm|\\S*alarmet|\\S*alarmen|\\S*alarm|alarms|nedräkning(?:en)?|countdown|[eä]\\S*klock(?:a|an|or)|väckar\\S+|väckning(?:en)?|klockan ring|alarm clock)"
    private val stopWords = "(?:stoppa|stopp|stop|avbryt|avbryter|ta bort|stäng av|slå av|släng|radera|glöm|kill|cancel|turn off|delete|clear|remove|tysta|silence|dismiss|sluta)"

    private val timerStop = re("^$stopWords (?:på )?(alla |all |min |mitt |den |my |the |all the )*(?:(.+?)[- ]?)?$TIMER\\b(?: (?:för|for) (.+))?$")
    private val change = re("^(?:ändra|byt|flytta|ställ om|gör om|change|move|reset) (?:min |mitt |my |the )?(?=$TIMER\\b)")
    private val reminderStop = re("^(?:$stopWords) (alla |all |min |mina |my |the |all the |all my )*(?:påminnelse(?:n|r|rna)?|reminders?)\\b(?: (?:om|för|att|about|to|for) (.+))?$")
    private val timerMore = re("^(?:lägg till|lägg på|ge(?: mig| den| timern)?|förläng|öka|dra ut(?: på)?|add|plus|plussa(?: på)?|extend|give (?:me|it))\\b(.*)$")
    private val timerLess = re("^(?:minska|korta(?: av| ned| ner)?|ta bort|dra av|dra bort|shorten|take off|remove)\\b(.*)$")
    private val wakeClock = re("^(?:ställ|sätt|set)(?: på)? (?:klockan|klocka|väckarklockan|the clock|my alarm)(?: (?:på|till|for|to|at))? (?=\\S)")
    private val notWake = re("^(?:väck (?:mig |oss )?inte|don't wake (?:me|us)|du behöver inte väcka (?:mig|oss)|jag ska inte upp|ingen väckning)\\b(.*)$")
    private val snooze = re("^(?:snooz\\S*|snus\\S* (?=\\d|lite|en|tio|fem)|snu[sz]a|slumra\\S*|ring igen|väck mig igen|(?:bara |låt mig sova )?(?:lite|en stund|en liten stund) till(?: bara)?|sova? (?:lite )?(?:till|mer)|let me sleep|a few more minutes|wake me again)\\b(.*)$")
    private val clockOnly = re("^(?:timer|timern|teamen|timmen)$")
    private val timerLeft = re("\\b(?:hur (?:lång tid|länge|mycket(?: tid)?) (?:är det |är |har jag )?kvar|när (?:ringer|är) (?:timern|äggen|den) ?(?:klara?|färdiga?)?$|how (?:long|much(?: time)?) (?:is )?(?:left|remaining))\\b")
    private val timerWord = re("\\b$TIMER\\b")
    private val timerLead = re("\\b(?:säg till|ring|räkna ned|räkna ner|tell me|count down|let me know|alarm|larma)\\b")
    private val wake = re("^(?:väck (?:mig|oss)|wake (?:me|us)(?: up)?)\\b(.*)$")
    private val remind = re("^(?:kom ihåg att påminna mig|påminn(?:a|er)? (?:mig|oss)|påmin (?:mig|oss)|kom ihåg|remind (?:me|us)|remember|don't let me forget|ge mig en påminnelse|lägg in(?: i kalendern)?|skriv upp|set a reminder|make a note)\\b(.*)$")

    private val agenda = re(
        "\\b(?:schema|schemat|kalendern|kalender|på gång|inbokat|bokat|planerat|calendar|schedule|agenda|planned|coming up|appointments?|möten|meetings?)\\b"
    )
    private val agendaNext = re("^(?:vad (?:har|gör) (?:jag|vi)(?: för (?:mig|oss))?|what(?:'s| is| do i have| have i got)|visa|show|when is|när är|har (?:jag|vi)|do i have|läs upp|read)\\b")
    private val whenIs = re("^(?:när (?:är|har (?:jag|vi)|börjar|ska (?:jag|vi)(?: (?:åka |gå )?till)?|åker (?:jag|vi)(?: till)?)|hur länge (?:är det )?(?:till|tills|kvar till)|hur långt (?:är det )?(?:kvar )?(?:till|tills)|when (?:is|does|do i have)|how long (?:is it )?(?:until|till|to))\\b ?(.*)$")

    private val wish = re("^(?:(?:ett |några )?(?:bra )?(?:tips|förslag)(?: på| om)?|vad (?:ska|kan|borde) (?:jag|vi) (?:se|titta på|kolla på)|what should (?:i|we) watch|föreslå|rekommendera|tipsa(?: mig| oss)?(?: om)?|suggest|recommend|hitta på något|(?:ge (?:mig|oss)|har du|jag behöver|vi vill ha|jag vill ha) (?:ett |några |lite )?(?:bra )?(?:film)?(?:tips|förslag)(?: på| om)?|vilken film (?:ska|kan|borde) (?:jag|vi|man) (?:se|titta på|kolla på))\\b(.*)$")
    private val something = re("\\b(?:något|nåt|nån|någon|några|something|anything|some)\\b")
    private val watch = re("^(?:jag |vi |i |we )?(?:vill |skulle vilja |want to |wanna |would like to |'d like to )?(?:se|titta på|kolla på|kolla|watch|see)\\b(?: på)? (.+)$")
    private val play = re("^(?:jag |vi |i |we )?(?:vill |skulle vilja |want to |wanna |would like to )?(?:spela(?: upp)?|lira|gejma|play)\\b (.+)$")
    private val listen = re("^(?:jag |vi |i |we )?(?:vill |skulle vilja |want to |wanna |would like to )?(?:lyssna på|höra(?: på)?|hör(?: på)?|listen to|hear)\\b (.+)$")
    private val put = re("^(?:sätt på|put on|sätt igång|dra igång|slå på|turn on|switch on)\\b (.+)$")
    private val open = re("^(?:öppna|starta(?: upp)?|kör(?: igång)?|(?:jag |vi )?(?:vill )?(?:gå )?in på|ta fram|plocka fram|leta fram|ladda|gå till|ta mig till|visa|open|launch|start|go to|take me to|show(?: me)?|show)\\b (.+)$")
    private val find = re("^(?:sök(?: efter| på| upp)?|leta(?: efter| upp| reda på)?|hitta|search(?: for)?|look for|look up|find(?: me)?)\\b (.+)$")
    private val where = re("^(.+?)(?: (?:på|i|on|in|via|with|or|eller))? (youtube music|yt music|youtube|you tube|spotify|datorn|datan|pcn|pc|the pc|the computer|steam)$")

    private val tooMuch = re("^(?:(?:det|den|it|it's|its|ljudet|tvn|här) ?(?:är|is)? ?)(?:lite |alldeles |way |a bit )?(?:för|too) (\\S+)")
    private val lamp = "(?:\\S*lampan|\\S*lampa|\\S*lamporna|\\S*lampor|\\S*ljuset|\\S*ljus|\\S*belysningen|\\S*belysning|\\S*lyset|\\S*lyse|lampjäv\\S*|\\S*lights?|\\S*lamps?|lighting)"
    private val lampWord = re("\\b$lamp\\b")
    private val COLOURS = listOf(
        "röd\\S*|rött|red" to Ask.Colour.Red, "orangea?" to Ask.Colour.Orange, "gul|gult|gula|yellow" to Ask.Colour.Yellow, "grön|grönt|gröna|green" to Ask.Colour.Green, "turkos\\S*|cyan|turquoise|teal" to Ask.Colour.Cyan,
        "blå|blått|blåa|blue" to Ask.Colour.Blue, "lila|violett?|violetta|purple|violet" to Ask.Colour.Violet, "rosa|pink|magenta|cerise" to Ask.Colour.Pink, "varmvit\\S*|varm vit\\S*|varmt vit\\S*|varmt|varmare|warmer|warm(?: white)?" to Ask.Colour.Warm, "vit|vitt|vita|kallvit\\S*|kallare|svalare|cooler|colder|white" to Ask.Colour.White
    ).map { re("\\b(?:${it.first})\\b") to it.second }
    private val room = re("\\b(?:i|på|in|on|vid|by) (?:the |mitt |min |my )?([\\p{L} ]+?)(?: (?:till|to|på|at|lite)\\b.*)?$")
    private val rooms = listOf(
        "vardagsrum" to "living|vardagsrum", "sovrum" to "bedroom|sovrum", "kök" to "kitchen|kök", "hall" to "hall|hallway", "badrum" to "bath|badrum", "kontor" to "office|kontor|study",
        "living" to "living|vardagsrum", "bedroom" to "bedroom|sovrum", "kitchen" to "kitchen|kök", "bathroom" to "bath|badrum", "office" to "office|kontor", "balkong" to "balkong|balcony", "balcony" to "balkong|balcony",
        "barn" to "barn|kids|child", "kids" to "barn|kids|child", "nursery" to "barn|kids|nursery", "övervån" to "övervån|uppe|upstairs", "uppe" to "övervån|uppe|upstairs", "upstairs" to "övervån|uppe|upstairs", "nedervån" to "nedervån|nere|downstairs|källar", "nere" to "nedervån|nere|downstairs|källar", "downstairs" to "nedervån|nere|downstairs|källar",
        "källar" to "källar|basement", "basement" to "källar|basement", "matsal" to "matsal|matrum|dining", "dining" to "matsal|matrum|dining", "tvättstug" to "tvättstug|laundry", "altan" to "altan|terrass|uteplats|patio", "garage" to "garage", "trapp" to "trapp|stairs"
    )

    private val goodNight = re("^(?:god ?natt|goodnight|good night|nu ska (?:jag|vi) sova|(?:jag|vi) ska sova|time for bed|(?:i'm|we're) going to bed|going to sleep)\\b")
    private val goodMorning = re("^(?:god ?morgon|good morning|gomorron)\\b")
    private val filmNight = re("^(?:(?:nu är det |it's |det är |sätt på |starta )?(?:film|bio)(?:kväll|läge|stund|dags|time)|(?:it's )?movie (?:night|time|mode)|(?:det är )?dags för film|gör det till bio|popcorn time)\\b")

    private val volumeTo = re("\\b(?:volymen?|ljudet|volume|sound)\\b.*?\\b(?:till|på|to|at)\\b (.+)$")
    private val louder = re("^(?:(?:höj|öka|(?:skruva|vrid|dra) upp)(?: volymen| ljudet| volym| lite)*|högre|turn (?:it |the volume |the sound )?up|volume up|louder|(?:lite |a bit )?(?:högre|louder))\\b")
    private val quieter = re("^(?:(?:sänk|minska|(?:skruva|vrid|dra) (?:ner|ned))(?: volymen| ljudet| volym| lite)*|lägre|tystare|turn (?:it |the volume |the sound )?down|volume down|quieter|(?:lite |a bit )?(?:lägre|tystare|quieter))\\b")
    private val mute = re("^(?:mute|tyst|stäng av ljudet|slå av ljudet|ljud(?:et)? av|tysta (?:tvn|ljudet))\\b")
    private val unmute = re("^(?:unmute|ljud(?:et)? på$|sätt på ljudet|slå på ljudet|sound on)\\b")

    private val pause = re("^(?:(?:pausa|paus|pause|stanna|hold on)\\b|vänta(?: lite| nu| en stund| ett tag)?$)")
    private val goOn = re("^(?:spela|play|fortsätt(?: (?:spela|titta|filmen))?|continue|resume|kör vidare|spela vidare)$")
    private val next = re("^(?:nästa|next|hoppa över|skip)(?: (?:låt|låten|avsnitt|avsnittet|video|song|track|episode|one|den här|det här|this))*$")
    private val previous = re("^(?:föregående|förra|previous|last)(?: (?:låt|låten|avsnitt|avsnittet|video|song|track|episode|one))+$")
    private val restart = re("^(?:(?:spela |börja |ta den |kör )?(?:från början|om från början|om låten|om filmen)|börja om|start over|restart|from the (?:start|beginning))\\b")
    private val back = re("^(?:spola (?:tillbaka|bakåt)|backa|hoppa tillbaka|hoppa bakåt|rewind|go back|back|skip back)\\b(.*)$")
    private val forward = re("^(?:spola$|spola (?:fram(?:åt)?)|hoppa fram(?:åt)?|fast forward|forward|skip(?: ahead| forward)?|go forward)\\b(.*)$")
    private val whatSaid = re("^(?:vad sa(?:de)?(?: (?:han|hon|de|hen|dom|den|du)|$)|vad sades|va sa (?:han|hon|de|dom)|what did (?:he|she|they) (?:just )?say|what was that)\\b")
    private val filmEnd = re("\\b(?:när (?:är|slutar) (?:filmen|avsnittet|den|det här|programmet)(?: slut)?|hur (?:lång|mycket|länge).*\\bkvar (?:av|på|i) (?:filmen|avsnittet|den|matchen)|hur lång är (?:filmen|avsnittet|den)|how long is (?:the (?:film|movie|episode)|it|this)|(?:when|what time) (?:does|will|is) (?:it|this|the (?:film|movie|episode|show)) (?:end|over|finish|be over)|how (?:much|long) (?:is )?left (?:of|in) (?:the|this|it)\\b.*|hur långt är det kvar på filmen)\\b?")

    private val sleepWords = re("\\b(?:insomningstimer|sovtimer|sleep timer)\\b")
    private val off = re("^(?:stäng(?: ner)?(?: av)?|slå av|släck(?: ner)?|turn off|switch off|shut down|sleep|somna)(?: (?:tvn|teven|boxen|skärmen|allt|the tv|tv|the box|dig|everything))?\\b(.*)$")

    private val weather = re("\\b(?:väder|vädret|weather|regn|regna|regnar|snö|snöa|snöar|sol|rain|raining|snow|snowing|varmt|kallt|grader|umbrella|paraply|temperatur(?:en)?|temperature|forecast|prognosen?)\\b")
    private val clock = re("^(?:vad är klockan|hur mycket är klockan|what time is it|what's the time|what is the time|klockan)$")
    private val today = re("^(?:vilken dag är det|vad är det för dag|vilket datum är det|vad är det för datum|what day is it|what's the date|what is the date|vilken vecka är det|what week is it)\\b")
    private val goingOn = re("^(?:fortsätt (?:där|med|på|titta)|continue (?:where|watching|with)|var (?:var )?(?:jag|vi)$|where (?:was i|were we|did we stop)|spela vidare där)\\b")
    private val whoPicks = re("(?:\\b(?:välj|bestäm|slumpa)\\w* vem som\\b|\\bvem som (?:får |ska )?(?:välj|bestäm)|^(?:vem (?:väljer|får välja|bestämmer|ska välja)|who (?:picks|chooses|decides|gets to (?:pick|choose)))\\b)")
    private val coin = re("\\b(?:singla slant|krona eller klave|flip a coin|heads or tails|toss a coin)\\b")
    private val dice = re("\\b(?:kasta|slå|roll)(?: en| a| the)? (?:tärning|tärningen|dice|die)\\b")
    private val profile = re("^(?:byt(?: till)?(?: profil(?:en)?)?(?: till)?|switch to|change to|switch profile to|det är (?=\\p{L}+ (?:här|som tittar)$))\\b ?(.+)$")
    /** What one says to somebody, not to a machine. All of it has to be just that: "hej, pausa" is a pause. */
    private val chats = listOf(
        Ask.Chats.Thanks to re("^(?:tack|tackar|tusen tack|thanks|thank you|thank you so much|cheers)(?: (?:så (?:hemskt |väldigt |jätte ?)?mycket|jätte ?mycket|snälla|ska du ha|för hjälpen|för det|for that|so much|a lot|du|kompis|buddy))*$"),
        Ask.Chats.Hello to re("^(?:hej|hejsan|hallå|tjena|tja|tjo|tjenare|hej hej|god kväll|god middag|hi|hello|hey|hi there|hello there|good evening|what's up)(?: (?:på dig|där|du|kompis|buddy|there|bluey|hana|ren|kai))*$"),
        Ask.Chats.HowAreYou to re("^(?:hur mår du|hur är det(?: med dig)?|hur är läget|läget|hur har du det|how are you(?: doing)?|how's it going|are you ok)(?: (?:idag|ikväll|today|tonight))?$"),
        Ask.Chats.Love to re("^(?:jag (?:älskar|gillar) dig(?: (?:så mycket|mest))?|puss|puss på dig|i love you(?: so much)?|i like you|love you)$"),
        Ask.Chats.Sweet to re("^(?:(?:vad|så|åh|fan vad|oj vad) )*(?:du är|du var|you are|you're|är du)? ?(?:så |väldigt |sjukt |jätte|super|verkligen |so |very |really |the |a )*(?:gullig|söt|bäst|bra|duktig|snäll|fin|grym|rolig|smart|klok|underbar|härlig|cute|sweet|best|great|good|funny|clever|good boy|awesome)(?: (?:du är|är du|you are))?$"),
        Ask.Chats.Who to re("^(?:vem är du|vad heter du|vad är du|who are you|what are you|what's your name|what is your name|presentera dig)$"),
        Ask.Chats.Dance to re("^(?:dansa|dansa lite|dansa för (?:mig|oss)|kan du dansa|visa en dans|dance|dance for (?:me|us)|can you dance|do a dance)$"),
        Ask.Chats.Joke to re("^(?:(?:berätta|dra|säg|kan du|kör) )*(?:ett skämt|en vits|ett roligt skämt|ett till skämt|en rolig vits|något roligt|nåt roligt)(?: till)?$|^(?:tell (?:me|us) )?(?:a joke|another joke|something funny)$|^få mig att skratta$|^make me laugh$"),
        Ask.Chats.Bye to re("^(?:hej då|hejdå|adjö|vi ses|vi hörs|ses|ha det|ha det bra|bye|bye bye|goodbye|see you|see you later)(?: (?:imorgon|sen|senare|då|tomorrow))?$"),
        Ask.Chats.Party to re("^(?:gott nytt(?: år)?|happy new year|happy birthday|grattis(?: på födelsedagen)?|jag fyller år(?: idag)?|it's my birthday(?: today)?|hurra|hipp hipp hurra|vi vann|we won|äntligen (?:fredag|helg)|det är fredag|god jul|merry christmas|party|fest)$"),
        Ask.Chats.Tired to re("^(?:jag är|vi är|i'm|i am|we're)(?: (?:så|jätte|lite|väldigt|so|very|really))* (?:jätte)?(?:trött|trötta|sömnig|sömniga|tired|sleepy)$"),
        Ask.Chats.Bad to re("^(?:du är|dumma?|you're|you are|vad du är) ?(?:så |jätte|so |helt )*(?:dum|dålig|kass|värdelös|dumma dig|stupid|bad|useless|robot|bluey)$"),
    )
    private fun chat(s: String): Ask? = s.takeIf { it.isNotEmpty() && it.length < 48 }?.let { x -> chats.firstOrNull { it.second.matches(x) } }?.let { Ask.Chat(it.first) }
    private val help = re("^(?:hjälp|help|vad kan (?:du|jag) (?:göra|säga|fråga)|what can (?:you|i) (?:do|say|ask)|hur funkar (?:du|det här))\\b")
    private val never = re("^(?:glöm det|strunta i det|skit i det|det var inget|inget|aldrig mind|never ?mind|forget it|cancel|avbryt|nej|låt bli|det är lugnt|inget tack)$")
    private val undo = re("^(?:ångra(?: det)?|undo(?: that)?|gör det ogjort|ta tillbaka det)\\b")

    /** Ways to say what one thought, with or without the title first. */
    private val thought = re("^(?:jag |vi |i |we )(?:tyckte|tycker|thought|think|found)\\b ?(?:att |that )?(.+)$")
    private val liked = re("^(?:jag |vi |i |we )(?:verkligen |really |absolutely )?(älskade|älskar|gillade|gillar|tyckte om|hatade|hatar|avskydde|somnade (?:till|av|under)|loved|love|liked|like|enjoyed|hated|hate|(?:gillade|tyckte|liked|like) inte(?: om)?|didn't (?:really )?(?:like|enjoy)|did not like|fell asleep (?:to|during|in|watching))\\b ?(.*)$")
    private val was = re("^(.+?) (?:var|va|är|blev|was|is|kändes|felt) (.+)$")
    private val grade = re("^(?:(?:jag |vi )?(?:ger|ge|i(?:'d)? give|give|betygsätt|sätt betyg på|rate)\\b )(.+)$")

    /**
     * Reads [text]. [name]: what the assistant is called, so "Mio, pausa" is "pausa". [titled]: a
     * film was just left, or is on, so "den var fantastisk" has something to be about.
     */
    fun read(text: String, now: ZonedDateTime, name: String? = null, swedishBefore: Boolean = true): Said {
        val all = Repairs.restarted(SpokenTime.words(text))
        val swedish = isSwedish(all, swedishBefore)
        // (a "nej" is an answer before it is a way to begin)
        val whole = all.joinToString(" ").let { x -> if (name != null) x.removePrefix(name.lowercase()).trim() else x }
        if (no.matches(whole) || Repairs.off(whole)) return Said(Ask.Never, swedish)
        chat(whole.removeSuffix(" " + name?.lowercase().orEmpty().ifEmpty { "-" }).trim())?.let { return Said(it, swedish) }
        val plain = bare(all.filterIndexed { i, x -> x !in fillers || x == "like" && (all.getOrNull(i - 1) in LIKED || i == all.lastIndex) || x == "just" && i == all.lastIndex }.joinToString(" ").replace(DEN, ""), name?.lowercase())
            .let(::doing).replace(told) { "${it.groupValues[1]} ${it.groupValues[3]} ${it.groupValues[2]}" }
        val s = Repairs.corrected(plain, { x -> doing(bare(x, null)).let { it.isNotEmpty() && ask(it, it.split(' '), it, now) !is Ask.Unknown } }) { x ->
            when (val a = ask(x, x.split(' '), x, now)) { is Ask.Play -> a.name; is Ask.Open -> a.name; is Ask.Find -> a.query; is Ask.Save -> a.name; else -> null }
        }
        val w = s.split(' ').filter { it.isNotEmpty() }
        // ("ja", "okej", "snälla": nothing is asked for, and nothing is the matter)
        if (w.isEmpty()) return Said(if (yes.matches(whole)) Ask.Never else Ask.Unknown(text.trim(), sure = true), swedish)
        return Said(later(s, w, now) ?: ask(s, w, text.trim(), now), swedish)
    }

    /** "(berätta) vad jag har imorgon": asked in another's sentence, the words stand the other way round. */
    private val told = re("^(vad|hur länge|hur dags|hur mycket|hur|när(?= \\p{L}+ (?:har|ska|börjar)\\b)) (jag|vi|det|den|klockan|vädret|filmen) (har|är|blir|gör|ska|slutar|börjar)(?= |$)")
    internal val yes = re("^(?:(?:ja|japp|jepp|jo|jajamän|jadå|okej|ok|okay|visst|gärna|absolut|kör(?: på| vi)?|den tar vi|vi tar den|den blir bra|perfekt|bra|låter bra|det blir bra|yes|yeah|yep|sure|sounds good|let's do it|perfect|tack|please|den|det|vi)(?: |$))+$")

    private val atItsEnd = re("\\b(?:när|efter(?: att)?|after|when|once|så fort) (?:(?:den här |det här |the )?(?:filmen|avsnittet|den|det|programmet|matchen|serien|movie|film|episode|show|it))(?: (?:är|har|is|has))?(?: (?:slut|slutar|slutat|klar|över|färdig|over|done|ends|ended|finished))?\\b")

    /** "släck lampan om tio minuter", "pausa klockan åtta", "tänd när filmen är slut": done then, not now. */
    private fun later(s: String, w: List<String>, now: ZonedDateTime): Ask? {
        fun can(a: Ask) = a is Ask.Lights || a is Ask.Media && a.press in setOf(Ask.Press.Pause, Ask.Press.Play) || a is Ask.Computer || a is Ask.Volume && a.step == null
        fun of(words: String): String? = words.trim().takeIf { it.isNotEmpty() && can(ask(it, it.split(' '), it, now)) }
        atItsEnd.find(s)?.let { m -> if (m.range.first >= 0) of(s.removeRange(m.range).replace("  ", " "))?.let { return Ask.Later(null, it) } }
        val at = SpokenTime.moment(w, now)?.takeIf { it.value.timed } ?: return null
        return of(SpokenTime.withoutMoment(w, now).joinToString(" "))?.let { Ask.Later(at.value.at, it) }
    }

    private val apart = re("^(turn|switch|shut) (the tv|tv|the box|everything|it all) (off|down)\\b")
    private fun doing(b0: String): String { val b = apart.replace(b0) { "${it.groupValues[1]} ${it.groupValues[3]} ${it.groupValues[2]}" }; return DOING[b.substringBefore(' ')]?.let { it + b.removePrefix(b.substringBefore(' ')) } ?: b }
    private val no = re("^(?:nej|nä|nää|no|nope)(?: (?:nej|nä|no|tack|thanks|det var inget|inget|glöm det|glöm|strunta i det|skit i det|avbryt|never mind|nevermind|forget it|cancel|stopp|sluta|låt bli|det behövs inte|det är bra))*$")

    private val LIKED = setOf("i", "really", "didn't", "don't", "not", "we", "something", "movie", "anything", "would", "more", "i'd")
    private val DEN = re("^den (?:där|här) (?=(?!filmen|serien|är|var)\\S)")

    /** "kan du släcka": what is asked for so is the same as "släck". */
    private val DOING = mapOf("släcka" to "släck", "tända" to "tänd", "stänga" to "stäng", "sätta" to "sätt", "ställa" to "ställ", "höja" to "höj", "sänka" to "sänk", "köra" to "kör", "påminna" to "påminn",
        "väcka" to "väck", "lägga" to "lägg", "göra" to "gör", "byta" to "byt", "söka" to "sök", "säga" to "säg", "stoppas" to "stoppa", "pausa" to "pausa", "spara" to "spara", "avsluta" to "avsluta", "ändra" to "ändra", "förlänga" to "förläng", "snooza" to "snooza", "dra" to "dra", "slå" to "slå", "hoppa" to "hoppa", "skruva" to "skruva", "välja" to "välj", "ge" to "ge", "stoppa" to "stoppa")

    private fun ask(s: String, w: List<String>, text: String, now: ZonedDateTime): Ask {
        if (never.matches(s)) return Ask.Never
        Asides.of(s, w, text, now)?.let { return it }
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
        film(s, w, now)?.let { return it }
        opinion(s, text)?.let { return it }
        planned(s, w, now)?.let { return it }
        if (weather.containsMatchIn(s) && w.size >= 2 && !watch.matches(s) && !find.matches(s)) return Ask.Weather(SpokenTime.span(w, now.toLocalDate())?.first
            // ("paraply morgon": the little word before it is the first that is lost)
            ?: if (w.last() in setOf("morgon", "morn", "morron", "moron")) now.toLocalDate().plusDays(1) else null, days = (SpokenTime.span(w, now.toLocalDate())?.second ?: 1).coerceAtMost(7), place = weatherIn.first(s)?.g(1)?.let { p -> SpokenTime.withoutMoment(p.split(' '), now).joinToString(" ").takeIf { it.isNotEmpty() && it !in HERE } })
        return wanted(s, text)
    }

    private val weatherIn = re("\\b(?:vädret|väder|weather|regnar det|snöar det|varmt|kallt|varmt är det|kallt är det|grader är det|grader|raining|snowing|regn|snö|sol) (?:det |blir det |är det |like |just nu )*(?:i|in|på) (?!helgen|veckan|dag|kväll|natt|morgon|the weekend)(\\p{L}[\\p{L} ]+)$")
    private val HERE = setOf("stan", "sverige", "helgen", "veckan", "natt", "eftermiddag", "förmiddag", "kvällen", "morgon", "nästa vecka", "vägen", "the morning", "the evening", "the afternoon", "min mobil", "rummet", "huset", "här")

    /** What a wait is for, without the words round it: "för äggen" -> "ägg". */
    private fun label(left: List<String>): String? {
        val skip = setOf("för", "for", "till", "to", "the", "min", "mitt", "my", "en", "ett", "a", "an", "på", "on", "i", "in", "of", "det", "den", "att", "är", "med", "when", "när", "om", "att", "so", "mig", "me", "nu", "lite", "kl", "klockan", "at")
        val drop = re("^(?:sätt|ställ|starta|stoppa|lägg|gör|dra|kör|set|start|make|put|create|a|up|igång|säg|ring|tell|let|know|räkna|ned|ner|count|down|larma|ny|new|ge|give|vill|ha|jag|noll|från|from|i|want|need|behöver|$TIMER)$")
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
        change.first(s)?.let { m ->
            val r = ("sätt " + s.removeRange(m.range)).replace(re(" (?:från|from) .+? (?=(?:till|to) )"), " ")
            return when (val a = timers(r, r.split(' '), now)) { is Ask.Timer -> a.copy(instead = true); is Ask.Alarm -> a.copy(instead = true); else -> null }
        }
        if (notWake.containsMatchIn(s)) return Ask.TimerStop(null, false, Ask.Runs.Alarm)
        if (w.size <= 7) snooze.first(s)?.let { m -> return Ask.Snooze(SpokenTime.length(m.g(1)?.split(' ').orEmpty())?.value ?: SpokenTime.number(m.g(1)?.split(' ').orEmpty().dropWhile { it in setOf("i", "på", "for", "om") }, 0)?.first?.times(60_000L) ?: (9 * 60_000L)) }
        (wake.first(s)?.g(1) ?: if (wakeClock.containsMatchIn(s)) s.replace(wakeClock, "") else if (wake.matches(s)) "" else null)?.let { r ->
            val again = SpokenTime.every(r.split(' '), now.toLocalDate())
            val rest = again?.second ?: r.split(' ')
            val days = again?.first.orEmpty()
            val lit = lampWord.containsMatchIn(r)
            (SpokenTime.moment(rest, now, wake = true, loose = true)?.takeIf { it.value.timed } ?: SpokenTime.moment(listOf("klockan") + rest, now, wake = true)?.takeIf { it.value.timed })
                ?.let { return Ask.Alarm(SpokenTime.nextOn(it.value.at, days, now), null, days, lit) }
            // (a day and no hour: asked for)
            if (wake.containsMatchIn(s)) return Ask.Alarm(SpokenTime.day(rest, now.toLocalDate())?.value?.atTime(7, 0)?.atZone(now.zone) ?: now, ASKED, days, lit)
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
        // "timer på fyra och en halv", "timer 1:30": minutes, and a clock with no clock in it
        if (timerWord.containsMatchIn(s) && !re("\\b(?:klockan|kl|alarm\\S*|larm\\S*|väck\\S*|at|oclock)\\b").containsMatchIn(s)) {
            val half = re("\\b(och en halv|and a half)(?= (?:för|for)\\b|$)")
            if (half.containsMatchIn(s) && SpokenTime.length(w) == null) s.replace(half, "$1 minut").let { return timers(it, it.split(' '), now) }
            w.indexOfFirst { re("^\\d{1,2}:\\d\\d$").matches(it) }.takeIf { it > 0 && w[it - 1] in setOf("på", "timer", "timern", "for", "of", "till", "to") }?.let { i -> val (a, b) = w[i].split(':').map { it.toInt() }; return Ask.Timer(a * 60_000L + b * 1_000L, label(w.take(i) + w.drop(i + 1)), instead = change.containsMatchIn(s)) }
        }
        val length = SpokenTime.length(w)
        // (the ears write "nej, avbryt timern" as "när jag avbryter teamen")
        val plain = s.replace(re("^(?:när jag|när) (?=avbryt)"), "")
        // ("ta bort alarmet imorgon bitti": whose it is, not when it is done)
        val end = timerStop.first(plain) ?: if (length == null) timerStop.first(SpokenTime.withoutMoment(plain.split(' '), now).joinToString(" ")) else null
        if (end != null && length == null && !sleepWords.containsMatchIn(s)) {
            val l = (end.g(3) ?: end.g(2))?.split(' ')?.let(::label) ?: re("\\b(\\p{L}{2,}?)s?(?:timer[ns]?|klockan)$").first(s)?.g(1)?.takeIf { it !in setOf("sov", "insomning", "väckar", "klocka", "en", "min", "my", "the") }
            val kind = if (re("\\b(?:väckar\\S*|väckning\\S*|alarm clock|wake up)\\b").containsMatchIn(s)) Ask.Runs.Alarm else if (re("\\b(?:\\S*timer[ns]?|teamen|timmen|nedräkning\\S*|countdown|ägg\\S*|egg\\S*)\\b").containsMatchIn(s)) Ask.Runs.Timer else null
            return Ask.TimerStop(l, s.contains("alla") || re("\\ball\\b").containsMatchIn(s), kind)
        }
        reminderStop.first(s)?.let { m -> return Ask.TimerStop(m.g(2)?.removePrefix("att ")?.removePrefix("om "), s.contains("alla") || re("\\ball\\b|\\bpåminnelserna\\b").containsMatchIn(s), Ask.Runs.Remind) }
        if (timerLeft.containsMatchIn(s) && !re("\\b(?:till|until|av filmen|på filmen)\\b").containsMatchIn(s)) return Ask.TimerLeft
        // (a film of so many minutes is a film)
        if (length != null && re("\\b(?:film|filmer|filmen|serie|serier|movies?|series|show|avsnitt|episode)\\b").containsMatchIn(s) && !timerWord.containsMatchIn(s) && re("\\b(?:under|max|kortare|längre|mindre|högst|less|shorter|longer|at most|på)\\b").containsMatchIn(s)) return null
        if (length != null && !remind.containsMatchIn(s) && !sleepWords.containsMatchIn(s)) {
            fun to(x: List<String>) = label(x.filterNot { clockOnly.matches(it) || it in setOf("till", "mer", "more", "extra", "ytterligare", "another") })
            if (w.size <= 6 || timerWord.containsMatchIn(s)) {
                timerMore.first(s)?.g(1)?.split(' ')?.let { r -> val l = SpokenTime.length(r); if (l != null) return Ask.TimerMore(l.value, to(r.take(l.from) + r.drop(l.to))) }
                timerLess.first(s)?.g(1)?.split(' ')?.let { r -> val l = SpokenTime.length(r); if (l != null) return Ask.TimerMore(-l.value, to(r.take(l.from) + r.drop(l.to))) }
            }
            // "fem minuter till", "ten more minutes"
            if (length.from <= 1 && w.size <= 7 && w.getOrNull(length.to) in setOf("till", "mer", "extra", "more") && (length.to == w.lastIndex || w.getOrNull(length.to + 1) in setOf("på", "för", "on", "for", "nu", "tack"))) return Ask.TimerMore(length.value, to(w.drop(length.to + 1)))
            re("^(?:(?:bara )?(\\S+) more minutes)$").first(s)?.g(1)?.let { n -> SpokenTime.number(listOf(n), 0)?.let { return Ask.TimerMore(it.first * 60_000L) } }
        }
        if (sleepWords.containsMatchIn(s)) return Ask.Sleep(if (length != null) (length.value / 60_000).toInt() else if (end != null || re("\\b(?:av|off|bort)\\b").containsMatchIn(s)) 0 else 30)
        val timer = timerWord.containsMatchIn(s)
        if (timer || timerLead.containsMatchIn(s)) {
            val again = SpokenTime.every(w, now.toLocalDate())
            if (again != null) SpokenTime.moment(again.second, now, loose = true, rings = true)?.takeIf { it.value.timed }?.let { return Ask.Alarm(SpokenTime.nextOn(it.value.at, again.first, now), label(SpokenTime.withoutMoment(again.second, now, loose = true)), again.first) }
            val moment = SpokenTime.moment(w, now, loose = true, rings = true)
            // ("på tre och en halv minut": the three belongs to the minutes)
            val clash = length != null && moment != null && SpokenTime.clockAt(w)?.any { it in length.from until length.to } == true
            // ("en timer på fem" is five minutes: an hour is an alarm's, or said with its "klockan")
            if (timer && length == null && moment?.value?.timed == true && w.any(clockOnly::matches) && SpokenTime.moment(w, now, rings = true)?.value?.timed != true)
                w.indices.firstNotNullOfOrNull { i -> if (i > 0 && w[i - 1] in setOf("på", "for", "till", "to")) SpokenTime.number(w, i)?.let { i to it } else null }?.let { (i, n) -> if (n.first in 1..180) return Ask.Timer(n.first * 60_000L, label(w.take(i) + w.drop(i + n.second))) }
            val from = w.indices.firstOrNull { w[it] == "om" || w[it] == "in" }
            if (length != null && (moment == null || clash || from != null || !moment.value.timed)) return Ask.Timer(length.value, label(w.take(length.from) + w.drop(length.to)))
            if (moment != null && moment.value.timed) return Ask.Alarm(SpokenTime.moment(w, now, wake = now.hour >= 17 || re("\\b(?:imorgon|tomorrow)\\b").containsMatchIn(s), loose = true, rings = true)!!.value.at, label(SpokenTime.withoutMoment(w, now, loose = true)))
            known(s)?.let { return Ask.Timer(it, label(w)) }
            // "timer 25"
            if (timer && length == null && w.size <= 4) SpokenTime.number(w, w.lastIndex)?.let { n -> if (n.first in 1..180 && w.last() !in setOf("en", "ett", "a")) return Ask.Timer(n.first * 60_000L, label(w.dropLast(1))) }
            if (timer && re("^(?:sätt|ställ|starta|stoppa|lägg|gör|set|start|make|a|en|ett|ny|new)\\b").containsMatchIn(s)) return Ask.Timer(0, label(w))
        }
        // "tio minuter för äggen", "fem minuter": a length and hardly anything else
        if (length != null && length.from <= 1 && !re("^(?:om|in|spola|hoppa|skip|rewind|backa|stäng|turn|sov|sleep)\\b").containsMatchIn(s)) {
            val rest = w.drop(length.to)
            if (rest.isEmpty() && length.from == 0 || rest.firstOrNull() in setOf("för", "for", "till", "på") && rest.size <= 5) return Ask.Timer(length.value, label(rest))
        }
        // "pasta nio minuter", "pizza i tolv minuter"
        if (length != null && length.to == w.size && length.from in 1..3 && KITCHEN.containsMatchIn(w[0])) return Ask.Timer(length.value, label(w.take(length.from)))
        // "koka löskokta ägg"
        if (re("^(?:koka|kokar|boil|cook|brygg|brew|make|jag kokar|i'm boiling|stoppa på|sätt på)\\b").containsMatchIn(s)) known(s)?.let { return Ask.Timer(it, label(w.drop(1))) }
        return null
    }

    internal val THIS = setOf("den", "det", "den här", "det här", "filmen", "serien", "den här filmen", "den här serien", "it", "this", "that", "den där", "this movie", "this one")
    /** The label of an alarm whose hour was not said. */
    const val ASKED = "?"
    private val KITCHEN = re("^(?:ägg\\S*|löskokta|hårdkokta|pasta\\S*|spaghetti|spagetti|makaroner\\S*|ris|riset|te|teet|kaffe|kaffet|pizza\\S*|potatis\\S*|kyckling\\S*|bröd\\S*|kaka|kakan|kakor\\S*|bullar\\S*|tvätt\\S*|tork\\S*|gröt\\S*|nudlar\\S*|lax\\S*|fisk\\S*|ugn\\S*|soppa\\S*|sås\\S*|korv\\S*|pommes|gratäng\\S*|lasagne\\S*|eggs?|rice|tea|coffee|potatoes|chicken|bread|cookies|laundry|noodles|salmon|fish|oven|soup)$")

    private fun reminder(rest: List<String>, now: ZonedDateTime): Ask {
        atItsEnd.find(rest.joinToString(" "))?.let { m -> if (re("slut|klar|över|färdig|over|done|ends|ended|finished|efter|after").containsMatchIn(m.value)) return Ask.Remind(rest.joinToString(" ").removeRange(m.range).trim().replace(re("^(?:att|om|to|about) "), "").trim(), null, atEnd = true) }
        val again = SpokenTime.every(rest, now.toLocalDate())
        val said = again?.second ?: rest
        // (the days alone say when well enough: in the morning)
        // (what comes back every day at eight does so in the morning, unless the evening was said)
        val at = (if (again != null) SpokenTime.moment(said, now, wake = true)?.takeIf { it.value.timed && it.value.at.hour in 6..11 } ?: SpokenTime.moment(said, now)?.takeIf { it.value.timed } ?: SpokenTime.moment(listOf("klockan", "09:00"), now) else null) ?: SpokenTime.moment(said, now)
        var left = SpokenTime.withoutMoment(said, now)
        val lead = setOf("att", "om", "to", "about", "på", "det", "that", "of", "i", "kalendern")
        while (left.firstOrNull() in lead) left = left.drop(1)
        while (left.lastOrNull() in lead) left = left.dropLast(1)
        return Ask.Remind(left.joinToString(" "), at?.value?.at?.let { SpokenTime.nextOn(it, again?.first.orEmpty(), now) }, again?.first.orEmpty())
    }

    private val wantsIt = re("^(?:(?:jag|vi) vill ha(?: det)?|kan (?:vi|jag) (?:ha|få)(?: det)?|kan det (?:bli|vara)|det (?:får|ska) (?:gärna )?(?:vara|bli)|ha det|få det|i want it|can it be) (?=(?:(?:lite|mycket|ännu|riktigt|a bit|a little|much) )?(?:mörk|ljus(?:are|t)|mys|varm|dark|bright|dim|cozy|cosy|warm))")

    private fun lights(said: String, w: List<String>): Ask? {
        val s = said.replace(wantsIt, "gör det ")
        if (re("\\b(?:tvn|tv|teven|skärmen|boxen)\\b").containsMatchIn(s) && !lampWord.containsMatchIn(s)) return null
        val all = re("\\b(?:alla|allt|överallt|hela|all|everything|everywhere|whole|huset)\\b").containsMatchIn(s)
        if (re("^(?:är|are|is) (?:.*)$lamp\\b.*(?:tänd\\S*|på|släckt?a?|av|on|off)$|^är det (?:tänt|släckt)\\b").containsMatchIn(s)) return Ask.LampsNow(where(s))
        if (re("^(?:lights|ljus|ljuset|lamporna|lampan)$").matches(s)) return Ask.Lights(null, on = true)
        if (re("^(?:all )?lights? out$").matches(s)) return Ask.Lights(null, on = false, all = all)
        re("^(?:lite |ännu |mycket |a bit |a little |much )?(mörkare|darker|dimmer|ljusare|brighter|lighter)(?: lite| till)?$").first(s)?.g(1)?.let { return Ask.Lights(null, step = if (it in setOf("mörkare", "darker", "dimmer")) -0.3f else 0.3f) }
        if (lampWord.containsMatchIn(s)) {
            if (re("^(?:halvera|halve)\\b").containsMatchIn(s)) return Ask.Lights(where(s), on = true, level = 0.5f, all = all)
            if (re("^(?:skruva|dra|vrid|ta|sänk|dimma) (?:ner|ned)\\b").containsMatchIn(s)) return Ask.Lights(where(s), step = -0.3f, all = all)
            if (re("^(?:skruva|dra|vrid|höj) upp\\b").containsMatchIn(s)) return Ask.Lights(where(s), step = 0.3f, all = all)
        }
        // "det är för mörkt här inne": said as what is wrong, not as what to do
        tooMuch.first(s)?.g(1)?.let { x ->
            if (x.startsWith("mörk") || x == "dark") return Ask.Lights(where(s), step = 0.3f)
            if (x.startsWith("ljus") || x == "bright") return Ask.Lights(where(s), step = -0.3f)
        }
        // "det är mörkt här", "jag ser inget"
        if (re("^(?:(?:det|här) (?:är|blev|blir)|it's|it is|it got)(?: (?:så|väldigt|ganska|rätt|lite|jätte|helt|so|very|pretty|really))* (?:mörkt|kolmörkt|becksvart|kolsvart|dark)(?: (?:här|i|in|nu|inne)\\b.*)?$|^jag ser (?:inget|ingenting|inte något)$|^det är så mörkt.*ser.*$|^i can't see(?: anything)?$").matches(s)) return Ask.Lights(where(s), step = 0.3f)
        val lit = lampWord.containsMatchIn(s)
        val dark = re("^(?:tänd|släck|dimma|dämpa)\\b").containsMatchIn(s)
        val cozy = re("\\b(?:mysigt?|mysiga|mysigare|mysbelysning\\S*|cozy|cozier|cosy|hemtrevligt|stämning\\S*|nice|fin|fint|skön|skönt|varmt ljus|warm light)\\b").containsMatchIn(s)
        val makes = re("^(?:gör|fixa|ordna|skapa|sätt|ställ|ge|make|set|create|give)\\b").containsMatchIn(s)
        // ("sätt på ljudet", "ljus" in a title: only with a word for a lamp, or words only lamps take)
        // ("gör det ... här inne": whatever the ears made of "cozy", it was about the light)
        if (!lit && !dark && !cozy && re("^(?:gör|make) (?:det|it)\\b.*\\b(?:här inne|i rummet|in here)$").containsMatchIn(s)) {
            if (re("\\b(?:mörk\\S*|dark\\S*)\\b").containsMatchIn(s)) return Ask.Lights(null, step = -0.3f)
            if (re("\\b(?:ljus\\S*|bright\\S*)\\b").containsMatchIn(s)) return Ask.Lights(null, step = 0.3f)
            return Ask.Lights(null, on = true, mood = Ask.Mood.Cozy)
        }
        // "gör det mörkt", "make it a bit brighter", "allt ljus" and the rest that only a lamp can be
        if (!lit && !dark && makes && w.size <= 7) re("^(?:gör|make|ha) (?:det|it)(?: (?:lite|helt|riktigt|ännu|mycket|ganska|a bit|a little|much|even|really|completely|totally|all))* (mörk\\S*|ljus\\S*|dark\\S*|dim\\S*|bright\\S*|light\\S*)(?: .*)?$").first(s)?.g(1)?.let { x ->
            val whole = re("\\b(?:helt|completely|totally)\\b").containsMatchIn(s)
            return when {
                x in setOf("mörkare", "darker", "dimmer") -> Ask.Lights(where(s), step = -0.3f)
                x in setOf("ljusare", "brighter", "lighter") -> Ask.Lights(where(s), step = 0.3f)
                x.startsWith("mörk") || x.startsWith("dark") || x.startsWith("dim") -> if (whole) Ask.Lights(where(s), on = false) else Ask.Lights(where(s), on = true, level = 0.1f)
                else -> Ask.Lights(where(s), on = true, mood = Ask.Mood.Bright)
            }
        }
        // "gör det rött"
        if (!lit && !dark && makes && w.size <= 4 && re("^(?:gör|make) (?:det|it|allt|everything)\\b").containsMatchIn(s)) COLOURS.firstOrNull { (k, _) -> k.containsMatchIn(s) }?.let { return Ask.Lights(null, on = true, colour = it.second) }
        if (!lit && !dark && !(cozy && makes && w.size <= 5)) return null
        if (!lit && re("\\b(?:musik|music|film|spel|låt)\\b").containsMatchIn(s)) return null
        if (re("^(?:sök|search|spela|play|titta|watch|jag vill se|öppna|open|påminn|remind)\\b").containsMatchIn(s)) return null
        // "överallt utom i hallen": those are left as they are
        val except = re(" (?:utom|förutom|men inte|except(?: for)?|but not|apart from)(?: (?:i|in|på|on|den|the))* (.+)$").first(s)
        if (except != null) (lights(s.take(except.range.first), s.take(except.range.first).split(' ')) as? Ask.Lights)?.let { return it.copy(where = null, all = true, but = where(except.g(1)!!) ?: except.g(1)) }
        val at = where(s.replace(re("\\b\\S+(?: \\S+)? (?:procent|percent)\\b"), "").trim())
        val colour = COLOURS.firstOrNull { (k, _) -> k.containsMatchIn(s) }?.second
        val mood = when {
            re("\\b(?:film|filmen|bio|filmljus\\S*|movie|cinema)\\b").containsMatchIn(s) && !re("^släck").containsMatchIn(s) -> Ask.Mood.Film
            re("\\b(?:neon|tokyo|cyberpunk|synthwave|party|fest|disco)\\b").containsMatchIn(s) -> Ask.Mood.Neon
            re("\\b(?:solnedgång\\S*|sunset)\\b").containsMatchIn(s) -> Ask.Mood.Sunset
            re("\\b(?:natt|nattljus\\S*|nattlampa\\S*|night)\\b").containsMatchIn(s) -> Ask.Mood.Night
            re("\\b(?:jobb\\S*|plugg\\S*|dagsljus\\S*|skarpt|starkt|klart|bright|daylight|work|study|städ\\S*)\\b").containsMatchIn(s) -> Ask.Mood.Bright
            cozy -> Ask.Mood.Cozy
            else -> null
        }
        val percent = re("\\b(\\p{L}+|\\d+)(?: (\\p{L}+))? (?:procent|percent)\\b").first(s)?.let { m ->
            SpokenTime.number(listOfNotNull(m.g(1), m.g(2)), 0)?.first ?: SpokenTime.number(listOfNotNull(m.g(2)), 0)?.first
        } ?: (if (lit) re("\\b(?:på|till|to|at) (\\S+(?: \\S+)?)$").first(s)?.g(1)?.split(' ')?.let { n -> SpokenTime.number(n, 0)?.takeIf { it.second == n.size && n[0] !in setOf("en", "ett", "a") }?.first } else null)
            ?: if (re("\\b(?:hälften|halvt|half)\\b").containsMatchIn(s)) 50 else if (re("\\b(?:max|full|fullt|maximum|högsta)\\b").containsMatchIn(s)) 100 else if (re("\\b(?:minimum|lägsta)\\b").containsMatchIn(s)) 5 else null
        if (percent != null) return Ask.Lights(at, on = percent > 0, level = percent.coerceIn(0, 100) / 100f, all = all)
        val on = re("^(?:tänd|slå på|sätt på|turn on|switch on|lights on)\\b|\\b(?:på|on)$|^turn (?:the )?.*\\bon\\b").containsMatchIn(s)
        val off = re("^(?:släck|stäng av|slå av|stäng|turn off|switch off|lights off|kill)\\b|\\b(?:av|off)$|^turn (?:the )?.*\\boff\\b").containsMatchIn(s)
        if (off) return Ask.Lights(at, on = false, all = all)
        if (colour != null) return Ask.Lights(at, on = true, colour = colour, all = all)
        if (mood != null) return Ask.Lights(at, on = true, mood = mood)
        if (re("\\b(?:dimma|dämpa|mörkare|svagare|sänk|dim|dimmer|darker|lower|mindre)\\b").containsMatchIn(s)) return Ask.Lights(at, step = -0.3f)
        if (re("\\b(?:ljusare|starkare|höj|brighter|raise|mer|more)\\b").containsMatchIn(s)) return Ask.Lights(at, step = 0.3f)
        if (on) return Ask.Lights(at, on = true, all = all)
        return null
    }

    /** The room named, as the words a lamp there may be called by ("living|vardagsrum"), or the lamp's own name. */
    internal fun colour(text: String): Ask.Colour? = COLOURS.firstOrNull { (k, _) -> k.containsMatchIn(text) }?.second
    internal fun room(text: String): String? = where(SpokenTime.words(text).joinToString(" "))
    internal fun wished(text: String): String = wishOf(SpokenTime.words(text).joinToString(" ")) ?: ""

    private fun where(s: String): String? {
        rooms.filter { (k, _) -> re("\\b$k\\S*").containsMatchIn(s) }.takeIf { it.isNotEmpty() }?.let { l -> return l.joinToString("|") { it.second } }
        if (re("\\b(?:alla|allt|all|everything|every)\\b").containsMatchIn(s)) return null
        room.first(s)?.g(1)?.let { r -> if (COLOURS.none { (k, _) -> k.matches(r) } && r !in setOf("rummet", "room", "rum", "the room", "here", "här", "hela huset", "max", "full", "fullt", "hälften", "halvt", "minimum", "off", "on", "av", "kväll", "tv", "tvn") && !re("^(?:$lamp|\\d+.*)$").matches(r)) return r.trim() }
        // "golvlampan", "sänglampan": a lamp by its own name
        re("\\b(\\p{L}{3,})(?:lampan|lampa|lamporna|ljuset|lyset|lyse|lamp|light)\\b").first(s)?.g(1)?.let { n -> if (n !in setOf("tak", "natt", "film", "mys", "dags", "night", "day") || n == "tak") return n }
        // ("släck hos barnen", "tänd fönstret": a place it has no word for is looked for by its own, and never the whole home instead)
        if (re("^(?:släck|tänd|dimma|dämpa|turn off|turn on|stäng av|slå på|slå av|sätt på)\\b").containsMatchIn(s) && COLOURS.none { (k, _) -> k.containsMatchIn(s) }) s.split(' ').drop(if (re("^(?:släck|tänd|dimma|dämpa)\\b").containsMatchIn(s)) 1 else 2).filterNot { it in NOWHERE || lampWord.matches(it) }.joinToString(" ").takeIf { it.isNotEmpty() && !re("^(?:\\d.*|film\\S*|bio|mys\\S*|natt\\S*|neon|tokyo|party|fest|skarpt|starkt|svagt|fint|halvt|bright|dim|cozy|cosy|sunset|solnedgång)$").matches(it) }?.let { return it }
        return null
    }

    private val NOWHERE = ("på i av ner ned upp den det de dem dom alla allt lite mer här inne nu överallt igen tack snälla rummet huset hemma också helt ett en the a all in here now please everywhere room house up down off on it them båda bara hos vid åt genast direkt för oss mig natten kväll kvällen sen då hela ni du är så man alltihop rest och and belysningen taket hos where sover ska vi jag vill fanskapet fanskapen skiten jävla jäveln jävlarna fan helvete satan tusan").split(' ').toSet()

    private fun sound(s: String, w: List<String>): Ask? {
        tooMuch.first(s)?.g(1)?.let { x -> if (x in setOf("högt", "hög", "loud")) return Ask.Volume(step = -3); if (x in setOf("lågt", "tyst", "quiet", "low")) return Ask.Volume(step = 3) }
        if (re("^(?:jag hör inte|jag hör inget|i can't hear|can't hear)\\b").containsMatchIn(s)) return Ask.Volume(step = 3)
        if (unmute.containsMatchIn(s)) return Ask.Volume(mute = false)
        if (mute.containsMatchIn(s)) return Ask.Volume(mute = true)
        volumeTo.first(s)?.g(1)?.let { n -> SpokenTime.number(n.split(' '), 0)?.let { return Ask.Volume(to = it.first.coerceIn(0, 100)) } }
        // "volym trettio", "höj till tjugo", "full volym"
        re("^(?:(?:sätt|ställ|ha|set|put|höj|sänk|dra|skruva|turn)(?: (?:it|upp|ner|ned|up|down|på))*(?: |$))?(?:(?:volym|volymen|ljud|ljudet|the volume|volume|the sound|sound)(?: |$))?(?:(?:upp|ner|ned|up|down) )?(till |på |to |at )?(?:nivå |level )?(\\S+(?: \\S+)?)(?: procent| percent)?$").first(s)?.let { m ->
            val about = re("\\b(?:volym\\S*|ljud\\S*|volume|sound)\\b").containsMatchIn(s)
            if (!about && (m.g(1) == null || !re("^(?:höj|sänk|turn|skruva)\\b").containsMatchIn(s))) return@let
            val n = m.g(2)!!.split(' ')
            SpokenTime.number(n, 0)?.takeIf { it.second == n.size && n[0] !in setOf("en", "ett", "a") }?.let { return Ask.Volume(to = it.first.coerceIn(0, 100)) }
            if (about && n.last() in setOf("max", "full", "maximum", "max!")) return Ask.Volume(to = 100)
        }
        // ("höj värmen", "sänk priset": something else is meant)
        if (re("^(?:höj|sänk|öka|minska|skruva|vrid|raise|lower)\\b").containsMatchIn(s) && w.drop(1).any { it !in OF_SOUND && SpokenTime.number(listOf(it), 0) == null }) return Ask.Unknown(s, sure = true)
        if (re("^(?:full|max|högsta) (?:volym|ljud|volume)$").matches(s)) return Ask.Volume(to = 100)
        if (re("^(?:halv|halva|half) (?:volym|volymen|volume|ljudet)$").matches(s)) return Ask.Volume(to = 50)
        val much = re("\\b(?:mycket|ordentligt|rejält|a lot|way)\\b").containsMatchIn(s)
        if (w.size <= 6 && louder.containsMatchIn(s)) return Ask.Volume(step = if (much) 4 else 2)
        if (w.size <= 6 && quieter.containsMatchIn(s)) return Ask.Volume(step = if (much) -4 else -2)
        return null
    }

    private val OF_SOUND = "volymen volym ljudet ljud lite mer till mycket det den ordentligt rejält a bit lot the volume sound it up upp ner ned down tv tvn teven musiken musik filmen nu igen ännu något way some på more tack snälla litegrann grann en aning hel del för fan helvete jävla skiten satan steg med procent snäll".split(' ').toSet()
    private val computer = re("^((?:starta|sätt på|slå på|väck|sätt igång|stäng av|slå av|släck|sätt|söv|start|turn on|switch on|wake|turn off|switch off|put|sleep|shut down) (?:upp |up )?)(?:min |speldatorn? |my |the )?(?:dator|datorn|speldatorn|pc|pcn|pc:n|computer|gaming pc)(?: (?:i viloläge|i sömn|på vila|to sleep|up))?$")

    private fun subtitles(s: String): Ask? {
        if (!re("\\b(?:undertext\\S*|subtitles?|captions?|textning\\S*|text(?=$| på| av))\\b").containsMatchIn(s) || find.matches(s)) return null
        if (!re("^(?:sätt|slå|stäng|ta|visa|byt|dölj|ha|jag vill ha|med|utan|turn|switch|show|hide|put|no|with|svensk\\S*|engelsk\\S*|swedish|english|undertext\\S*|text|textning\\S*|subtitles?|captions?|i want|add|remove|lägg|slipp|inga|kan vi ha)\\b").containsMatchIn(s)) return null
        val lang = if (re("\\b(?:svensk\\S*|swedish)\\b").containsMatchIn(s)) "sv" else if (re("\\b(?:engelsk\\S*|english)\\b").containsMatchIn(s)) "en" else null
        return Ask.Subtitles(!re("\\b(?:av|bort|off|utan|dölj|hide|remove|no|inga|stäng|slipp)\\b").containsMatchIn(s), lang)
    }

    private fun film(s: String, w: List<String>, now: ZonedDateTime): Ask? {
        if (goingOn.containsMatchIn(s)) return Ask.Continue
        if (re("^(?:stopp|stop|stoppa|sluta|stoppa (?:filmen|musiken|låten|videon|avsnittet|serien|klippet|uppspelningen|det|den)|stop (?:the )?(?:movie|film|music|song|video|episode|playing|it|that|show))$").matches(s)) return Ask.Media(Ask.Press.Pause)
        subtitles(s)?.let { return it }
        if (pause.containsMatchIn(s) && w.size <= 3) return Ask.Media(Ask.Press.Pause)
        if (goOn.matches(s)) return Ask.Media(Ask.Press.Play)
        if (restart.containsMatchIn(s)) return Ask.Media(Ask.Press.Restart)
        if (next.matches(s)) return Ask.Media(Ask.Press.Next)
        if (previous.matches(s)) return Ask.Media(Ask.Press.Previous)
        // "spola fram till en timme", "hoppa till minut fyrtio": a place, not a way
        re("^(?:spola|hoppa|gå|dra|skip|go|jump|seek|fast forward|forward|rewind)(?: (?:fram|framåt|tillbaka|bak|bakåt|ahead|forward|back))? (?:till|to) (?:minut |minute )?(.+)$").first(s)?.g(1)?.split(' ')?.let { r ->
            SpokenTime.length(r)?.takeIf { it.from == 0 && it.to == r.size }?.let { return Ask.SeekTo(it.value) }
            if (re("\\bminute?\\b").containsMatchIn(s)) SpokenTime.number(r, 0)?.takeIf { it.second == r.size }?.let { return Ask.SeekTo(it.first * 60_000L) }
            if (r.joinToString(" ") in setOf("början", "starten", "the start", "the beginning", "start")) return Ask.Media(Ask.Press.Restart)
        }
        if (re("^(?:hoppa över|skippa|skip)(?: the)? (?:introt|intro|vinjetten|förtexterna|recapen|recap|title sequence|opening)$").matches(s)) return Ask.Seek(60_000L)
        // (so many seconds or minutes, or as far as the remote's own button goes)
        back.first(s)?.let { m -> val l = SpokenTime.length(m.g(1)?.split(' ').orEmpty()); if (l != null || w.size <= 3) return Ask.Seek(-(l?.value ?: 15_000L)) }
        forward.first(s)?.let { m -> val l = SpokenTime.length(m.g(1)?.split(' ').orEmpty()); if (l != null || w.size <= 3) return Ask.Seek(l?.value ?: 30_000L) }
        // (the PC by its own word, before the TV's "stäng av" is thought of)
        computer.first(s)?.let { m -> return Ask.Computer(re("^(?:starta|sätt på|slå på|väck|sätt igång|start|turn on|switch on|wake)").containsMatchIn(m.g(1)!!)) }
        off.first(s)?.let { m ->
            if (!re("^(?:stäng av|slå av|turn off|switch off|släck) (?!(?:tv|tvn|teven|boxen|allt|the tv|the box|dig|everything|om|in|efter|after)\\b)").containsMatchIn(s)) {
                val rest = m.g(1)?.split(' ').orEmpty()
                val l = SpokenTime.length(rest)
                // "stäng av tvn klockan elva", "when the film is over"
                if (re("\\b(?:när|efter|då|when|after)\\b.*\\b(?:filmen|avsnittet|den|programmet|matchen|film|movie|episode|it|show|this)\\b").containsMatchIn(m.g(1).orEmpty())) return Ask.SleepAtEnd
                if (l == null && rest.isNotEmpty()) SpokenTime.moment(rest, now, loose = true)?.takeIf { it.value.timed }?.let { t ->
                    var at = t.value.at; if (Duration.between(now, at).toHours() >= 12 && SpokenTime.day(rest, now.toLocalDate()) == null) at = at.minusHours(12)
                    return Ask.Sleep(((Duration.between(now, at).seconds + 59) / 60).toInt().coerceIn(1, 24 * 60))
                }
                return if (l != null) Ask.Sleep((l.value / 60_000).toInt().coerceAtLeast(1)) else if (m.g(1) == null) Ask.Standby else null
            }
        }
        return null
    }

    private fun opinion(s: String, text: String): Ask? {
        val it = re("^(?:den här filmen|den här serien|det här avsnittet|det här|den här|den|det|filmen|serien|avsnittet|this (?:movie|film|show|one)|the (?:movie|film|show|series|episode)|this|that|it)$")
        fun about(t: String?): String? = t?.trim()?.replace(re("^(?:filmen|serien|the (?:movie|film|series|show)) (?=\\S)"), "")?.removeSuffix(" får")?.removeSuffix(" gets")?.takeIf { x -> x.isNotEmpty() && !it.matches(x) }
        liked.first(s)?.let { m ->
            val how = m.g(1)!!
            val v = if (re("\\b(?:inte|didn't|not)\\b").containsMatchIn(how)) Verdict.NotForMe else if (how == "tyckte om") Verdict.Like else Verdicts.of(how) ?: return@let
            val rest = m.g(2)?.replace(re("\\s*\\b(?:(?:väldigt|så|riktigt|jätte|very|so) ?(?:mycket|much)|jättemycket|mycket|verkligen|a lot)$"), "")?.replace(re("^(?:verkligen|faktiskt|också|really|så mycket) (?=\\S)"), "")?.ifBlank { null }
            // ("jag gillar inte den", "i didn't like it": the "not" is part of how it was liked)
            val no = rest?.startsWith("inte ") == true || rest?.endsWith(" inte") == true
            val t = about(if (no) rest!!.removePrefix("inte ").removeSuffix(" inte").removePrefix("om ") else rest?.removePrefix("om "))
            return Ask.Opinion(t, if (no) Verdict.NotForMe else v, text)
        }
        // "älskar den här serien": said without the one who does
        re("^(älskade|älskar|gillade|gillar|hatade|hatar|avskydde|loved|hated|enjoyed)(?: (inte))?\\b ?(.*)$").first(s)?.let { m -> Verdicts.of(m.g(1)!!)?.let { v -> return Ask.Opinion(about(m.g(3)), if (m.g(2) != null) Verdict.NotForMe else v, text) } }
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
        // "den sög", "interstellar suger", "inget vidare", "inte min grej"
        re("^(.+?) ((?:sög|suger|sucks|sucked|rockar|rockade|ägde|äger|rocks|rocked|floppade|blew)\\b.*)$").first(body ?: s)?.let { m ->
            if (!re("^(?:vad|när|hur|var|vem|what|when|how|who)\\b").containsMatchIn(s)) Verdicts.of(m.g(2)!!)?.let { v -> return Ask.Opinion(about(m.g(1)), v, text) }
        }
        Verdicts.phrase(body ?: s)?.let { (v, t) -> return Ask.Opinion(about(t), v, text) }
        // "seg i början men sen blev den bra", "riktigt bra": praise or blame and nothing else
        if (w(s).let { l -> l.size <= 14 && Verdicts.weighs(l) && (l.any { it == "men" || it == "but" } || l.size <= 3 && !kindOfFilm.containsMatchIn(s)) }) Verdicts.of(s)?.let { v -> return Ask.Opinion(null, v, text) }
        // "fantastisk film", "jag tyckte den sög", "what a great movie"
        if (body != null) Verdicts.of(body)?.let { v -> return Ask.Opinion(null, v, text) }
        if (re("^(?:vilken |what an? |riktigt |en |a )*(?:\\S+ ){1,3}(?:film|serie|movie|show)$").matches(s)) Verdicts.of(s)?.let { v -> return Ask.Opinion(null, v, text) }
        return null
    }

    private fun w(s: String) = s.split(' ')

    private fun planned(s: String, w: List<String>, now: ZonedDateTime): Ask? {
        val span = SpokenTime.span(w, now.toLocalDate())
        val day = span?.first; val days = span?.second ?: 1
        whenIs.first(s)?.g(1)?.let { rest ->
            val what = SpokenTime.withoutMoment(rest.split(' '), now).filterNot { it in setOf("det", "min", "mitt", "my", "the", "en", "ett", "nästa", "next", "att", "jag", "ska", "till") }.joinToString(" ")
            if (agenda.containsMatchIn(what) && what.split(' ').size == 1 && !re("möte|meeting").containsMatchIn(what)) return Ask.Agenda(day, days)
            if (what.isNotEmpty()) return Ask.AgendaWhen(what)
        }
        if (agenda.containsMatchIn(s) && !watch.matches(s) && !find.matches(s)) return Ask.Agenda(day, days)
        // "vad händer imorgon", "vad gör jag på fredag", "what am i doing tomorrow"
        if (re("^(?:vad (?:händer|gör jag|gör vi|har jag|har vi)|what(?:'s| is) (?:happening|on|up)|what am i doing|what do i have)\\b").containsMatchIn(s) && (day != null || w.size <= 5)) return Ask.Agenda(day, days)
        // "är jag ledig på fredag", "har vi något i helgen"
        if (day == null && w.size <= 5 && re("^(?:har (?:jag|vi) (?:något|nåt|nånting|någonting)|do (?:i|we) have anything)\\b").containsMatchIn(s) && wishOf(s) == null) return Ask.Agenda(null)
        if (day != null && re("^(?:är (?:jag|vi) (?:ledig\\S*|upptag\\S*|bokad\\S*|fria?)|(?:har (?:jag|vi)|är det|händer det) (?:något|nåt|nånting|någonting|tid|mycket|fullt)|hur ser .*\\but\\b|am i (?:free|busy|booked)|are we (?:free|busy)|do (?:i|we) have (?:anything|something|time)|anything on|how does .* look)\\b").containsMatchIn(s)) return Ask.Agenda(day, days)
        return null
    }

    private val wishWords = mapOf(
        "rolig" to "funny", "roligt" to "funny", "roliga" to "funny", "kul" to "funny", "komedi" to "comedy", "skrattig" to "funny", "läskig" to "scary", "läskigt" to "scary", "läskiga" to "scary", "läskigare" to "scary", "roligare" to "funny", "lugnare" to "light comedy", "gulligt" to "family", "nyare" to "new", "äldre" to "old", "gammalt" to "old", "feelgood" to "feel good", "rysare" to "horror", "skräckis" to "horror", "komedier" to "comedy", "svensk" to "swedish", "svenska" to "swedish", "svenskt" to "swedish", "julfilm" to "christmas", "barnfilm" to "kids", "barnfilmer" to "kids", "romcom" to "romantic comedy", "spännade" to "thriller", "mysig" to "feel good", "mysigt" to "feel good", "lättsam" to "light comedy", "lättsamt" to "light comedy", "lätt" to "light comedy", "skräck" to "horror", "skräckfilm" to "horror",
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
        close.first(s)?.g(1)?.let { n -> return Ask.Close(n.takeIf { it !in setOf("spelet", "appen", "filmen", "den", "det", "den här", "det här", "programmet", "the game", "the app", "game", "app", "it", "this", "that", "videon", "the movie", "the video") }?.removePrefix("appen ")?.removePrefix("spelet ")?.removePrefix("the ")) }
        save.firstNotNullOfOrNull { it.first(s)?.g(1) }?.let { n -> return Ask.Save(n.replace(re("^(?:filmen|serien|the (?:movie|film|series|show)) (?=\\S)"), "")) }
        // (the words as they were said, capitals and all, for a search one will read)
        wish.first(s)?.let { return Ask.Suggest(wishOf(it.g(1).orEmpty()) ?: "") }
        re("^(?:det är jag|jag är|jag heter|det är|i'm|it's|this is) (\\p{L}{2,})(?: här| here)?$").first(s)?.g(1)?.let { return Ask.Profile(it) }
        profile.first(s)?.g(1)?.let { n -> if (n.split(' ').size <= 3) return Ask.Profile(n.removeSuffix(" profil").removeSuffix(" här").removeSuffix(" som tittar").removeSuffix("'s profile").removeSuffix("s profil")) }
        find.first(s)?.g(1)?.let { q ->
            where.first(q)?.let { m -> app(m.g(2)!!)?.let { a -> return if (a == "pc") Ask.Play(m.g(1)!!, Ask.Kind.Game) else Ask.Play(m.g(1)!!, Ask.Kind.Music, a) } }
            if (something.containsMatchIn(q)) return Ask.Suggest(wishOf(q) ?: "")
            return Ask.Find(q)
        }
        listen.first(s)?.g(1)?.let { return named(it, Ask.Kind.Music) }
        watch.first(s)?.g(1)?.let { q ->
            return some(q) ?: named(q, Ask.Kind.Film)
        }
        // "sätt på lite musik": what was on goes on
        if (re("^(?:spela(?: upp)?|sätt på|sätt igång|dra igång|kör|play|put on|turn on)(?: (?:lite|någon|nån|some|the))* (?:musik|musiken|music|låtar|tunes)$").matches(s)) return Ask.Media(Ask.Press.Play)
        play.first(s)?.g(1)?.replace(re(" (?:med (?:mig|oss|barnen|pappa|mamma)|with (?:me|us))$"), "")?.let { q -> some(q)?.takeIf { (it as? Ask.Suggest)?.wish != "" }?.let { return it }; return named(q, if (re("\\b(?:låten|musik|music|song|album|albumet|spellistan|playlist)\\b").containsMatchIn(q)) Ask.Kind.Music else Ask.Kind.Any) }
        put.first(s)?.g(1)?.let { q ->
            return some(q)?.takeIf { q.split(' ').size <= 9 } ?: named(q, Ask.Kind.Any)
        }
        open.first(s)?.g(1)?.let { q ->
            where.first(q)?.let { return named(q, Ask.Kind.Any) }
            some(q)?.let { return it }
            if (q.startsWith("spelet ") || q.startsWith("game ")) return named(q, Ask.Kind.Game)
            if (q.startsWith("filmen ") || q.startsWith("serien ")) return named(q, Ask.Kind.Film)
            return Ask.Open(q.removePrefix("lite ").removePrefix("appen ").removePrefix("the ").removeSuffix(" appen").removeSuffix(" app"))
        }
        // "mr beast på youtube": said with nothing before it
        re("^(.+) (?:på|on|i) (youtube|spotify|youtube music)$").first(s)?.let { return named(s, Ask.Kind.Music) }
        // "något roligt", "something funny under two hours": a wish with nothing before it
        if (s.split(' ').size <= 9) some(s)?.takeIf { (it as? Ask.Suggest)?.wish != "" }?.let { return it }
        // "stäng", "gå hem"
        if (re("^(?:gå hem|hem|till hem|go home|home|exit|quit|stäng|avsluta|lämna)$").matches(s)) return Ask.Close(null)
        return Ask.Unknown(text)
    }

    private val close = re("^(?:stäng(?: ner| ned)?(?: av)?|avsluta|lämna|gå ur|gå ut ur|hoppa ur|close|quit|exit|leave|shut(?: down)?)\\b (.+)$")
    private val save = listOf(
        re("^(?:spara|save)\\b (.+?)(?: (?:till senare|for later|i (?:min )?listan?|i (?:min )?watchlist\\S*|to (?:my )?(?:watch ?list|list)))?$"),
        re("^(?:lägg till|lägg|lägg in|add|put)\\b (.+?) (?:i|på|till|to|on|in) (?:min |my |the )?(?:lista|listan|watchlist\\S*|watch list|list|se senare|att se|filmlista\\S*)$"),
        re("^(?:jag vill se|i want to (?:see|watch)) (.+?) (?:någon gång|nån gång|senare|sen|en annan dag|some ?time|later|another day)$")
    )
    private val kindOfFilm = re("\\b(?:\\S*film(?:er)?|\\S*serier?|\\S*komedi(?:er)?|\\S*deckare|\\S*dokumentär(?:er)?|\\S*thrillers?|\\S*movies?|series|shows?|comedy|comedies|documentary|documentaries|rysare|drama|anime|skräckis|feelgood)\\b")
    private val starring = re("\\b(?:med|av|with|by|starring|from|som regisserats av|directed by)\\b (?!(?:dig|mig|oss|barnen|familjen|me|us|you|the kids|kids)\\b)(.+)$")

    /** "en rolig film", "något med Tom Hanks": one of a kind, not one by its name. Null when it is a name. */
    private fun some(q: String): Ask? {
        if (q in setOf("film", "filmer", "serie", "serier", "en film", "nån film", "movie", "a movie", "movies", "a show", "a series")) return Ask.Suggest("")
        val open = something.containsMatchIn(q)
        val one = re("^(?:en|ett|nån|a|an|some|lite|fler|flera|bra|en till|another)\\b (?!(?:för|to|of)\\b)").containsMatchIn(q)
        if (!open && !one && !re("^(?:\\S*filmer|\\S*serier|\\S*komedier|dokumentärer|movies|films|series|comedies|documentaries)\\b").containsMatchIn(q) && !re("^(?:rolig|läskig|romantisk|spännande|funny|scary|romantic|kort|gammal)\\S* (?:film|serie|movie|show)\\S*$").matches(q)) return null
        if (!open && !kindOfFilm.containsMatchIn(q)) return null
        val w = wishOf(q)
        val who = starring.first(q)?.g(1)?.takeIf { x -> wishOf(x) == null && !re("\\b(?:högt|betyg|undertext\\S*|svensk\\S*|subtitles|under|minut\\S*)\\b").containsMatchIn(x) }
        if (who != null) return Ask.Find(listOfNotNull(who, w?.takeIf { it.split(' ').size <= 2 }).joinToString(" "))
        return Ask.Suggest(w ?: "")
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
