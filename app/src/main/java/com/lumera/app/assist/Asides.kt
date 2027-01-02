package com.lumera.app.assist

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * What is settled before the rules for lamps, sound and films are asked: what is NOT to be done
 * ("släck inte"), what is said to somebody else in the room ("slå dig ner", "hämta en öl"), and
 * the small wishes of a few words that would otherwise be taken for something they only sound like.
 */
internal object Asides {
    private val dont = re("^(?:please )?(?:don't|dont|do not|never) (?!wake|let me forget|remind|forget|like|think|know|have|want|hate|need|worry|mind)\\p{L}+\\b")
    private val inte = re("^(?:släck|tänd|pausa|höj|sänk|stäng|starta|öppna|spela|stoppa|kör|dimma|slå|byt|rör|gör|sätt|ställ|visa|sök|hoppa|spola|avbryt|ring|lyssna)(?: (?:på|av|ner|ned|upp|igång|den|det|ljuset|lampan|lamporna|filmen|musiken|ljudet|tvn|volymen))? inte\\b")
    private val leave = re("^(?:låt bli|du (?:ska|får|behöver) inte|låt (?:det|den|ljuset|lampan|lamporna|filmen|tvn) (?:va|vara|stå|brinna)|leave it)\\b")

    private val toThem = re(
        "^(?:se (?:upp|ut|hit|dig)|kom (?:hit|nu|ner|och|in|så)|gå (?:och|ut|bort|ner|upp|in(?! på))|slå (?:dig|er|igen|sönder|ihjäl)|sätt (?:dig|er)|sänk dig|släpp|heja|hämta|torka|diska|duka|ät|ta (?:dig|en|ett|lite)|ge hit|skynda|passa|håll(?! tyst)|var (?:är|finns|har|ligger|la|lade)|varför|vems|" +
            "get|fetch|bring(?! up)|pass|come|sit|look(?! for| up)|where is|where are|where's|why|shut up|sluta (?!filmen|spela|ring|pip|larm))\\b.*$"
    )
    // (a house has more in it than a box can open)
    private val ofTheHouse = re("^(?:öppna|stäng|starta|sätt på|slå på|stäng av|slå av|sätt igång|lås|open|close|turn on|turn off|start|put on)(?: (?:the|en|ett|lite|min))* (?:fönst\\S*|dörr\\S*|kyl\\S*|frys\\S*|tvättmaskin\\S*|diskmaskin\\S*|tork(?:en|tumlar\\S*)|kaff\\S*|te|teet|bil(?:en)?|ugn\\S*|spis\\S*|plattan|fläkt\\S*|dammsugar\\S*|grill\\S*|dusch\\S*|element\\S*|gardin\\S*|persienn\\S*|grind\\S*|garage\\S*|door|window|fridge|oven|washing machine|dishwasher|dryer|coffee(?: maker)?|kettle|heating|värmen|microwave|mikron)$")
    private val said = re("^(?!vad\\b|va\\b|what\\b).*\\b(?:sa (?:han|hon|de|dom|du|jag|mamma|pappa)|(?:he|she|they|i) said)$")
    private val told = re("^(?!har (?:jag|vi|du)\\b).*\\b(?:igår|såg|sett|när kom(?! jag| vi)|det (?:där|här) (?:var|är)|var med i|handlar om|spelade i|yesterday|we saw|i saw|i've seen|was in)\\b")
    private val ofOneself = re("^(?:jag|vi|han|hon|de|dom|maten|middagen|i'm|i am|he's|she's|we're|they're) (?:är|blir|grät|glömde|orkar|måste|kan|ska|tänker|tror|vet|såg|älskar|hatar|crying|hungry|done|bored|happy|sad)\\b(?! (?:sugen|sugna|på humör|nyfiken|se|titta|kolla|spela|lyssna))")

    /** It tells of something or of somebody: what it is rather like is then no reason to do anything. */
    fun talk(s: String) = said.containsMatchIn(s) || told.containsMatchIn(s) || ofOneself.containsMatchIn(s)

    private val fav = re("^(.+?) (?:är|var|is|was) (?:min|vår|my|our) (?:nya |absoluta |all time |new )?(?:favo\\S*|favou?rite)(?: (?:film|serie|movie|show))?$")
    private val kindly = re("^(?:(?:det (?:var|är)|den (?:var|är)|vilken|vad|what a|such a|so|en) )*(?:jävla |riktig |riktigt |så )*(skit|kass|usel|dålig|kanon|topp|pang|bra|grym|fantastisk|härlig|underbar|super|great|good|bad|terrible|awful|amazing|brilliant)(?:t|a)? ?(?:film|serie|rulle|movie|show)$")
    private val ever = re("\\b(bästa|sämsta|best|worst) (?:\\S+ )?(?:filmen|serien|film|movie|show|thing) (?:jag |vi |i've |i have |we've |i )?(?:har |ever |någonsin )*(?:sett|seen|saw)?$")
    private val fives = mapOf("etta" to Verdict.NotForMe, "ettan" to Verdict.NotForMe, "tvåa" to Verdict.NotForMe, "trea" to Verdict.Like, "fyra" to Verdict.Like, "femma" to Verdict.Love)

    private val stopsAll = "(?:stoppa|stopp|stop|avbryt|ta bort|stäng av|slå av|cancel|delete|clear|turn off|skippa)"
    private val notOn = re("^(?:väck (?:mig |oss )?inte|inget alarm|ingen väckning|don't wake (?:me|us)(?: up)?|no alarm)(?: (?:på|on))?\\b(.*)$")
    private val dropsIt = re("^(?:påminn (?:mig |oss )?inte(?: (?:om|att))?|don't remind me(?: (?:about|to|of))?)\\b ?(.*)$")
    private val rings = re("^(?:när (?:väcker du (?:mig|oss)|ringer (?:klockan|alarmet|larmet|väckarklockan|du)|går alarmet|är (?:alarmet|väckningen|väckarklockan)(?: (?:ställt|satt|på))?)|har jag (?:något|nåt|ett) (?:alarm|larm)|vilka alarm har jag|vilken tid (?:väcker du mig|ringer klockan)|when (?:does my alarm|is my alarm|do you wake me|will you wake me).*|(?:visa|show)(?: (?:mina|my|alla|the))* (?:alarm\\S*|larm\\S*)|what alarms.*)(?: (?:imorgon|imorgon bitti|på .+|tomorrow))?$")
    private val kept = re("^(?:vad har jag för|vilka|har jag (?:några|någon)?|visa|läs upp|lista|what(?: are)?(?: my)?|show|list|do i have any|what)(?: (?:mina|alla|my|the|all|några))* (?:påminnelser(?:na)?|påminnelse|reminders?)(?: (?:har jag|do i have|idag|imorgon|kvar))?$")
    private val running = re("^(?:vilka|visa|har jag|hur många|what|which|show|how many|list)(?: (?:några|mina|alla|my|the|all))* (?:timrar(?:na)?|timers)(?: (?:går|har jag|är igång|are running|do i have|kvar))*$")

    private val clockIn = re("^(?:vad|hur mycket|what(?: time|'s the time| is the time)?)(?: är| is)?(?: klockan| it| the time)*(?: just nu| nu| right now)? (?:i|in|på) (?:the )?(.+)$")
    private val dayOf = re("^(?:vilken (?:vecko)?dag|vad (?:är|blir) det för (?:dag|datum|veckodag)|när|vilket datum|what day|when|what date)(?: (?:är|blir|infaller|is|it|det))* (?:den )?(.+)$")
    private val isUntil = re("^(?:hur (?:långt|länge|många dagar)(?: är det)?(?: kvar)?(?: till| tills)|how (?:long|many days)(?: is it)?(?: until| till| to)) (.+)$")

    private val named = re("^(?:(?:jag vill|vi vill|jag skulle vilja|i want to|vill) )?(?:(?:se|titta på|kolla på|watch|see|find|hitta|sök efter|finns|har du) )?(?:(?:en|den|den där|a|the|that) )?(?:film|filmen|serie|serien|movie|show|series)(?: som)?(?: (?:heter|hette|called|named|kallas)) (.+)$")
    private val alike = re("^(?:(?:jag vill|vi vill|i want to|vill|ge mig|visa|hitta|finns det|har du|give me|show me|find) )?(?:(?:se|watch|see) )?(?:(?:något|nåt|någon|fler|mer|en|några|annat|something|anything|more|another|a) )*(?:(?:annat|film|filmer|serie|serier|movies?|shows?) )?(?:som )?(?:liknar|liknande|i stil med|påminner om|likt|lik|(?<=mer )som|similar to|(?<=(?:something|anything|more|movies|movie|shows|show) )like) (.+)$")
    private val onApp = re("^(?:sök|leta|search|look|find|hitta)(?: upp)?(?: (?:på|i|on|in)) (youtube|spotify|youtube music)(?: (?:efter|for))? (.+)$")
    private val appFirst = re("^(youtube|spotify) (?!music$)(.+)$")
    private val off = re("^ta bort (.+?) (?:från|ur|i) (?:min |mina |bevaknings|titta senare )?(?:listan|lista|sparade|watchlist)$|^(?:remove|take) (.+?) (?:from|off) (?:my |the )?(?:list|watchlist)$")
    private val list = re("^(?:(?:visa|öppna|ta fram|show|open|vad (?:har jag|finns|står|ligger) på|what's on|gå till)(?: (?:mig|me))? )?(?:min|mina|my)(?: (?:sparade|bevaknings|watch|film))? ?(?:lista|listan|filmlista|sparade(?: filmer)?|list|watchlist|watch list)$")
    private val whatsOn = re("^(?:vad (?:heter|är namnet på|är det (?:här|där)? ?för|är detta för|tittar (?:jag|vi) på|är det (?:jag|vi) (?:ser|tittar på)|spelas|lyssnar (?:jag|vi) på)|vilken (?:film|låt|serie) (?:är det(?: här)?|spelas|ser vi|hör vi)|what(?:'s| is) (?:this|the name of this|playing|that)|what (?:movie|film|song|show) is (?:this|it|that|playing)|who sings this|vem sjunger(?: den här)?)(?: (?:den|det|här|där|den här|filmen|film|låten|låt|serien|serie|avsnittet|movie|song|film|show|called|nu|just))*$")

    private val cause = re("^(?:jag|vi) somnade(?: (?:ju|nästan|direkt))?$|^i fell asleep$")

    /** [s]: the sentence as the rules read it, [text] as it was said. Null: the rules may have it. */
    fun of(s: String, w: List<String>, text: String, now: ZonedDateTime): Ask? {
        fun nothing() = Ask.Unknown(text, sure = true)
        val today = now.toLocalDate()
        dropsIt.find(s)?.let { return Ask.TimerStop(it.groupValues[1].trim().ifEmpty { null }, all = false, kind = Ask.Runs.Remind) }
        notOn.find(s)?.let { return Ask.TimerStop(null, all = false, kind = Ask.Runs.Alarm, day = SpokenTime.day(w, today)?.value) }
        if (dont.containsMatchIn(s) || inte.containsMatchIn(s) || leave.containsMatchIn(s)) return Ask.Never
        if (toThem.matches(s) && !re("^(?:sluta|håll)$").matches(s) || ofTheHouse.matches(s)) return nothing()
        if (said.containsMatchIn(s)) return nothing()
        if (re("^(?:ge mig .+ minut\\S* bara|för mycket|too much)$").matches(s)) return nothing()
        if (re("^(?:vad gör du|what are you doing)$").matches(s)) return Ask.Chat(Ask.Chats.HowAreYou)
        if (re("^(?:(?:lite|ett|en|en gång) (?:till|mer)|igen|(?:en|ett|någon|nån|något|nåt) anna[nt]|another(?: one)?|again|once more|something else|vänta på (?:mig|oss)|wait for (?:me|us)|vad|va|what|öppna|open|sätt på|starta)$").matches(s)) return nothing()
        if (re("^tänd ett ljus$").matches(s)) return nothing()
        if (re("^(?:hör du(?: mig)?|lyssna(?: på mig)?|är du (?:där|vaken|kvar)|can you hear me|are you (?:there|awake|listening)|listen(?: to me)?)$").matches(s)) return Ask.Chat(Ask.Chats.Hear)

        // ── timers and what one is told of ──
        if (re("^(?:pausa|pause|frys|vänta med|hold) (?:the |min |my )?(?:\\S*timer[ns]?|alarmet|nedräkningen)$").matches(s)) return Ask.TimerHold
        re("^(?:starta|börja|kör|sätt|start) (?:om|igen|again) (?:the )?(\\S*)timer[ns]?$|^(?:restart|redo) (?:the |my )?(\\S*)(?: ?timer)$|^(?:starta|kör) (\\S*)timern (?:igen|från början|om)$|^samma (?:timer|tid) igen$").find(s)?.let { m -> return Ask.TimerAgain(m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim()) }
        if (re("^(?:tyst|tysta|tystna|tysta ner) (?:på |med )?(?:\\S*timer[ns]?|alarmet|larmet|klockan)$").matches(s)) return Ask.TimerStop(null, all = false)
        if (kept.matches(s)) return Ask.Waiting(Ask.Runs.Remind)
        if (rings.matches(s)) return Ask.Waiting(Ask.Runs.Alarm)
        if (running.matches(s)) return Ask.Waiting(Ask.Runs.Timer)
        re("^(?:när är|är) (.+?) (?:klar|klart|klara|färdig\\S*|done|ready)$|^when (?:is|are) (?:the )?(.+?) (?:done|ready)$").find(s)?.let { m -> val x = m.groupValues.drop(1).first { it.isNotEmpty() }; if (x !in setOf("den", "timern", "it", "filmen", "maten") && !x.startsWith("film")) return Ask.AgendaWhen(x) }
        re("^när fyller (.+?) år$|^when is (.+?)'?s? birthday$").find(s)?.let { m -> return Ask.AgendaWhen(m.groupValues.drop(1).first { it.isNotEmpty() }) }
        if (re("^när (?:slutar|börjar) (?:jag|vi)(?: (?:jobbet|jobba|skolan))?\\b").containsMatchIn(s)) return Ask.Agenda(SpokenTime.day(w, today)?.value ?: today)

        // ── the hour, the day and the sky of somewhere else ──
        if (re("^(?:vad|hur|what)\\b.*\\b(?:klockan|time)\\b").containsMatchIn(s)) clockIn.find(s)?.groupValues?.get(1)?.trim()?.let { p -> if (p !in setOf("sverige", "sweden", "stan", "nuläget")) return Ask.ClockIn(p) }
        if (dayOf.containsMatchIn(s) || isUntil.containsMatchIn(s)) {
            val what = (dayOf.find(s) ?: isUntil.find(s)!!).groupValues[1].trim()
            Feasts.of(what, today)?.let { return Ask.DayOf(it, what) }
            if (dayOf.containsMatchIn(s) && !s.startsWith("när") && !s.startsWith("when")) SpokenTime.day(SpokenTime.words("den $what"), today)?.let { return Ask.DayOf(it.value, null) }
        }

        // ── what one thought of it ──
        fav.find(s)?.let { return Ask.Opinion(it.groupValues[1].takeIf { t -> t !in Sentence.THIS }, Verdict.Love, text) }
        if (re("^(?:en )?(?:tummen? upp|thumbs up)\\b.{0,12}$").matches(s)) return Ask.Opinion(null, Verdict.Like, text)
        if (re("^(?:en )?(?:tummen? (?:ner|ned)|thumbs down)\\b.{0,12}$").matches(s)) return Ask.Opinion(null, Verdict.NotForMe, text)
        if (cause.matches(s)) return Ask.Opinion(null, Verdict.NotForMe, text)
        if (re("^i didn't hate (?:it|that|this)$|^(?:jag hatade (?:den|det) inte)$").matches(s)) return Ask.Opinion(null, Verdict.Like, text)
        ever.find(s)?.let { m -> if (w.size in 2..9) return Ask.Opinion(null, if (m.groupValues[1] in setOf("sämsta", "worst")) Verdict.NotForMe else Verdict.Love, text) }
        kindly.find(s)?.let { m -> if (w.size <= 6 && !re("^(?:en|bra|good|great|dålig|bad) ?(?:bra |dålig |good |great |bad )?(?:film|serie|movie|show|rulle)$").matches(s)) return Ask.Opinion(null, when (m.groupValues[1]) { "skit", "kass", "usel", "dålig", "bad", "terrible", "awful" -> Verdict.NotForMe; "bra", "good" -> Verdict.Like; else -> Verdict.Love }, text) }
        re("^(?:jag |vi )?(?:ger|ge) (.+) (?:en|ett) (etta|tvåa|trea|fyra|femma)$").find(s)?.let { m -> if (m.groupValues[1] !in Sentence.THIS) return Ask.Opinion(m.groupValues[1], fives[m.groupValues[2]]!!, text) }
        re("^(?:ge|jag ger|den får|give|i give|sätt)(?: (?:den|det|filmen|it|på))* (?:en|ett|a) (etta|tvåa|trea|fyra|femma)$").find(s)?.let { return Ask.Opinion(null, fives[it.groupValues[1]]!!, text) }

        // ── films, songs and the box itself ──
        if (whatsOn.matches(s) && !re("^vad är det för (?:film|serie|låt)?$|dag|datum|väder").containsMatchIn(s)) return Ask.WhatsOn
        if (re("^(?:är|when is) (?:den|det|filmen|avsnittet|it|this|matchen) (?:snart |nästan )?(?:slut|över|over|done)(?: snart| nu)?$").matches(s)) return Ask.FilmEnd
        named.find(s)?.let { return Ask.Play(it.groupValues[1].trim(), Ask.Kind.Film) }
        alike.find(s)?.let { return Ask.Alike(it.groupValues[1].trim()) }
        onApp.find(s)?.let { return Ask.Play(it.groupValues[2].trim(), Ask.Kind.Music, it.groupValues[1]) }
        appFirst.find(s)?.let { m -> if (w.size <= 8) return Ask.Play(m.groupValues[2].trim(), Ask.Kind.Music, m.groupValues[1]) }
        off.find(s)?.let { m -> return Ask.Unsave(m.groupValues.drop(1).first { it.isNotBlank() }.trim()) }
        if (list.matches(s)) return Ask.ShowList
        if (re("^(?:spela|play|kör|sätt på) (?:nästa|next)(?: (?:avsnitt|avsnittet|låt|låten|episode|song|one|track))*$|^(?:byt|hoppa över|skippa) (?:låt|låten|den här låten|song)$|^nästa, tack$").matches(s)) return Ask.Media(Ask.Press.Next)
        if (re("^(?:spela|play|kör|starta|sätt på|sätt igång)(?: upp)? (?:den|det|that|filmen|videon|igen|again|den igen|it again|den här|this)$|^play it$|^put it on$").matches(s)) return Ask.Media(Ask.Press.Play)
        if (re("^(?:starta|börja|kör|spela) om(?: (?:filmen|avsnittet|låten|den|videon|serien|matchen))?$|^restart (?:the )?(?:movie|film|episode|song|it)$").matches(s)) return Ask.Media(Ask.Press.Restart)
        if (re("^(?:starta|boota) om (?:boxen|tvn|teven|dig|systemet|apparaten)$|^(?:restart|reboot) (?:the )?(?:box|tv|system|device)$").matches(s)) return Ask.RestartBox
        if (re("^(?:stoppa|stanna|stop|pausa) (?:där|här|there|here)$").matches(s)) return Ask.Media(Ask.Press.Pause)
        if (re("^(?:gå tillbaka|tillbaka|ett steg tillbaka|go back)$").matches(s)) return Ask.Back
        if (re("^(?:(?:jag|vi) vill |ska vi |i want to |we want to )?(?:spela|lira|gejma|play) (?:något|nåt|ett spel|något spel|spel|a game|something)$|^(?:jag|vi) vill (?:spela|lira|gejma)$").matches(s)) return Ask.Open("spel")
        if (re("^vill du spela$").matches(s)) return nothing()
        if (re("^(?:stäng|stäng ner|stäng (?:den|det)|close|close (?:it|this|that))$").matches(s)) return Ask.Close(null)
        if (re("^turn (?:it|this|that) off$|^turn off (?:it|this|that)$|^switch (?:it|this) off$").matches(s)) return Ask.Standby
        if (re("^byt (?:kanal|kanalen|till (?:ettan|tvåan|trean|fyran|femman|sexan))$|^(?:ettan|tvåan|trean|fyran|femman|sexan)$|^change (?:the )?channel$").matches(s)) return Ask.Open("live tv")
        if (re("^byt (?!till\\b|profil|ut\\b)\\S+$").matches(s)) return nothing()
        if (re("^(?:nu )?(?:går|ska|lägger) (?:jag|vi) (?:och |att |nu )?(?:lägga|lägger|lägg|sova|sover)?(?: (?:mig|oss))?(?: nu| sova)?$|^(?:dags att (?:sova|lägga (?:sig|oss|mig))|läggdags|sovdags|bedtime|bed time|nu sover vi)$").matches(s) && re("läg|sov").containsMatchIn(s)) return Ask.Scene(Ask.SceneKind.GoodNight)
        return null
    }
}

/** The days everybody knows by name. */
internal object Feasts {
    private fun easter(y: Int): LocalDate {
        val a = y % 19; val b = y / 100; val c = y % 100; val d = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
        val e = (32 + 2 * (b % 4) + 2 * (c / 4) - d - c % 4) % 7; val f = d + e - 7 * ((a + 11 * d + 22 * e) / 451) + 114
        return LocalDate.of(y, f / 31, f % 31 + 1)
    }
    private fun from(y: Int, m: Int, d: Int, day: Int): LocalDate { var x = LocalDate.of(y, m, d); while (x.dayOfWeek.value != day) x = x.plusDays(1); return x }

    private val all: List<Pair<Regex, (Int) -> LocalDate>> = listOf<Pair<String, (Int) -> LocalDate>>(
        "jul(?:afton(?:en)?|en)?|christmas(?: eve)?" to { LocalDate.of(it, 12, 24) }, "juldagen|christmas day" to { LocalDate.of(it, 12, 25) }, "annandag jul|annandagen|boxing day" to { LocalDate.of(it, 12, 26) },
        "nyårsafton(?:en)?|nyår|new year's eve" to { LocalDate.of(it, 12, 31) }, "nyårsdagen|new year(?:'s day)?" to { LocalDate.of(it, 1, 1) }, "trettondagen|trettonhelgen" to { LocalDate.of(it, 1, 6) },
        "lucia" to { LocalDate.of(it, 12, 13) }, "valborg(?:smässoafton)?" to { LocalDate.of(it, 4, 30) }, "första maj" to { LocalDate.of(it, 5, 1) }, "nationaldagen" to { LocalDate.of(it, 6, 6) },
        "alla hjärtans dag|valentine's day|valentines" to { LocalDate.of(it, 2, 14) }, "halloween" to { LocalDate.of(it, 10, 31) }, "midsommar(?:afton(?:en)?)?|midsummer(?: eve)?" to { from(it, 6, 19, 5) },
        "påskafton(?:en)?|påsk(?:en)?|easter" to { easter(it).minusDays(1) }, "påskdagen|easter sunday" to { easter(it) }, "långfredag(?:en)?|good friday" to { easter(it).minusDays(2) }, "annandag påsk" to { easter(it).plusDays(1) },
        "kristi himmelsfärd(?:sdag)?" to { easter(it).plusDays(39) }, "fettisdag(?:en)?" to { easter(it).minusDays(47) }, "mors dag" to { from(it, 5, 25, 7) }, "fars dag" to { from(it, 11, 8, 7) }, "black friday" to { from(it, 11, 23, 5) }
    ).map { (r, f) -> re("^(?:$r)(?: i år| this year)?$") to f }

    fun of(name: String, today: LocalDate): LocalDate? = all.firstOrNull { it.first.matches(name) }?.second?.let { f -> f(today.year).let { if (it.isBefore(today)) f(today.year + 1) else it } }
}

/** The hour of places far away: the box has all the world's zones in it already. */
internal object Places {
    private val own = mapOf(
        "köpenhamn" to "Europe/Copenhagen", "rom" to "Europe/Rome", "prag" to "Europe/Prague", "aten" to "Europe/Athens", "peking" to "Asia/Shanghai", "kina" to "Asia/Shanghai", "china" to "Asia/Shanghai", "moskva" to "Europe/Moscow", "wien" to "Europe/Vienna", "bryssel" to "Europe/Brussels",
        "warszawa" to "Europe/Warsaw", "lissabon" to "Europe/Lisbon", "helsingfors" to "Europe/Helsinki", "finland" to "Europe/Helsinki", "kalifornien" to "America/Los_Angeles", "california" to "America/Los_Angeles", "san francisco" to "America/Los_Angeles", "las vegas" to "America/Los_Angeles", "seattle" to "America/Los_Angeles",
        "thailand" to "Asia/Bangkok", "phuket" to "Asia/Bangkok", "japan" to "Asia/Tokyo", "osaka" to "Asia/Tokyo", "kyoto" to "Asia/Tokyo", "korea" to "Asia/Seoul", "sydkorea" to "Asia/Seoul", "indien" to "Asia/Kolkata", "india" to "Asia/Kolkata", "england" to "Europe/London", "storbritannien" to "Europe/London", "uk" to "Europe/London", "irland" to "Europe/Dublin",
        "spanien" to "Europe/Madrid", "barcelona" to "Europe/Madrid", "mallorca" to "Europe/Madrid", "kanarieöarna" to "Atlantic/Canary", "gran canaria" to "Atlantic/Canary", "teneriffa" to "Atlantic/Canary", "italien" to "Europe/Rome", "frankrike" to "Europe/Paris", "tyskland" to "Europe/Berlin", "grekland" to "Europe/Athens", "turkiet" to "Europe/Istanbul",
        "florida" to "America/New_York", "miami" to "America/New_York", "boston" to "America/New_York", "washington" to "America/New_York", "texas" to "America/Chicago", "hawaii" to "Pacific/Honolulu", "island" to "Atlantic/Reykjavik", "iceland" to "Atlantic/Reykjavik", "nya zeeland" to "Pacific/Auckland", "new zealand" to "Pacific/Auckland", "norge" to "Europe/Oslo", "danmark" to "Europe/Copenhagen", "dubai" to "Asia/Dubai", "bali" to "Asia/Makassar", "beijing" to "Asia/Shanghai"
    )
    private val zones by lazy { ZoneId.getAvailableZoneIds().filter { it.contains('/') && !it.startsWith("Etc") && !it.startsWith("System") }.associateBy { it.substringAfterLast('/').replace('_', ' ').lowercase() } }
    fun zone(place: String): ZoneId? = (own[place] ?: zones[place] ?: zones[place.removeSuffix("s")])?.let { runCatching { ZoneId.of(it) }.getOrNull() }
}
