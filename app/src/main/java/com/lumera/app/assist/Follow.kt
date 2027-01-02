package com.lumera.app.assist

import java.time.ZonedDateTime

/**
 * A talk is more than one sentence: "släck i köket", "och i hallen då?". What was meant last is
 * kept for a minute, and a sentence that means nothing by itself is read as that wish over again
 * with its room, its day, its minutes or its name changed. Anything whole by itself is taken for
 * what it says and never comes here.
 */
internal object Follow {
    /** [instead]: the last one was wrong and is taken back first ("nej, jag menade tolv"). */
    class Next(val m: Meaning, val instead: Boolean = false)

    private val lead = re("^(?:och|and|men|but|ok|okej|ja|yes|då|nej|nä|no|vänta|jag menade|jag menar|jag sa|jag sade|i said|i meant|i mean|what about|how about|hur är det med|hur blir det|hur ser det ut|vad sägs om|det skulle vara|det ska vara|ska vara|bara)\\b ?")
    private val tail = re(" ?\\b(?:då|också|med|too|as well|istället|i stället|instead|tack|please|förresten)$")
    private val wrong = re("^(?:nej|nä|no|vänta)\\b|\\b(?:jag menade|jag menar|jag sa|jag sade|i said|i meant|i mean|istället|i stället|instead|skulle vara|ska vara)\\b")
    private val again = re("^(?:(?:gör|ta|kör|do) (?:det|den|om det|samma sak|it|that) ?)?(?:igen|en gång till|once more|again|one more time|(?:lite|en|ett) till|another one|another)$")
    private val more = re("^(?:(?:lite|ännu|a bit|some|even|mycket) )?(?:mer|more|till)(?: till| ändå)?$")
    private val that = re("^(?:spela|sätt på|starta|öppna|visa|kör|play|open|start|watch|put on|se|jag vill se|i want to watch) (?:den|det|it|that|den där|that one|den filmen)(?: då)?$")

    fun of(last: Meaning, m: Meaning, now: ZonedDateTime, again: (String) -> Meaning): Next? {
        val words = SpokenTime.words(m.text).joinToString(" ")
        // ("spela den": the one just spoken of)
        if (that.matches(words)) return last.film?.takeIf { last.ask !is Ask.Play }?.let { Next(Meaning(Ask.Play(it.name, Ask.Kind.Film), m.swedish, m.text, film = it)) } ?: last.game?.takeIf { last.ask !is Ask.Play }?.let { Next(Meaning(Ask.Play(it.name, Ask.Kind.Game), m.swedish, m.text, game = it)) }
        val a = last.ask
        if (this.again.matches(words) && repeats(a)) return Next(last.copy(swedish = m.swedish, text = m.text, then = null))
        if (more.matches(words) && (a is Ask.Lights && a.step != null || a is Ask.Volume && a.step != null || a is Ask.Seek)) return Next(last.copy(swedish = m.swedish, text = m.text, then = null))
        // ("lite mörkare" after the kitchen: still the kitchen)
        val b = m.ask
        if (b is Ask.Lights && a is Ask.Lights && b.where == null && !b.all && a.where != null && words.split(' ').size <= 3 && m.then == null) return Next(m.copy(ask = b.copy(where = a.where)))
        if (b !is Ask.Unknown && !(b is Ask.Agenda && a is Ask.Weather) && !(b is Ask.Timer && a is Ask.Timer && wrong.containsMatchIn(words)) && !(b is Ask.Alarm && a is Ask.Alarm && wrong.containsMatchIn(words))) return null
        var core = words
        while (true) { val x = core.replace(lead, "").replace(tail, "").trim(); if (x == core || x.isEmpty()) break; core = x }
        val w = core.split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty() || w.size > 6) return null
        val isWrong = wrong.containsMatchIn(words)
        fun next(x: Ask, instead: Boolean = false) = Next(Meaning(x, m.swedish, m.text), instead)
        val span = SpokenTime.span(w, now.toLocalDate())
        return when (a) {
            is Ask.Lights -> {
                val room = Sentence.room(if (w.size == 1) "i $core" else core)
                val colour = Sentence.colour(core)
                val n = SpokenTime.number(w, 0)?.takeIf { it.second == w.size || w.drop(it.second).all { x -> x == "procent" || x == "percent" } }?.first
                when {
                    room != null && (room.contains('|') || w[0] in setOf("i", "på", "hos", "in", "on")) -> next(a.copy(where = room, all = false, but = null), isWrong)
                    colour != null && w.size <= 2 -> next(Ask.Lights(a.where, on = true, colour = colour))
                    n != null && n in 0..100 -> next(Ask.Lights(a.where, on = n > 0, level = n / 100f))
                    w.any { it in setOf("alla", "allt", "överallt", "everywhere", "all") } -> next(a.copy(where = null, but = null, all = true))
                    else -> null
                }
            }
            is Ask.Agenda, is Ask.AgendaWhen -> if (span != null) next(Ask.Agenda(span.first, span.second)) else if (after.matches(core) && a is Ask.Agenda) next(Ask.Agenda((a.day ?: now.toLocalDate()).plusDays(1))) else if (a is Ask.AgendaWhen && w.size <= 3) next(Ask.AgendaWhen(w.filterNot { it in setOf("min", "mitt", "my", "the") }.joinToString(" "))) else null
            is Ask.Weather -> if (span != null) next(a.copy(day = span.first, days = span.second.coerceAtMost(7))) else if (after.matches(core)) next(a.copy(day = (a.day ?: now.toLocalDate()).plusDays(1), days = 1)) else if (w[0] in setOf("i", "in", "på") && w.size in 2..4) next(a.copy(place = w.drop(1).joinToString(" "))) else null
            Ask.Clock, is Ask.ClockIn -> if (w[0] in setOf("i", "in", "på") && w.size in 2..4 || Places.zone(core) != null) next(Ask.ClockIn(core.removePrefix("i ").removePrefix("in ").removePrefix("på "))) else null
            is Ask.DayOf -> Feasts.of(core, now.toLocalDate())?.let { next(Ask.DayOf(it, core)) }
            is Ask.Timer -> minutes(w)?.let { next(Ask.Timer(it, a.label), instead = isWrong) }
            is Ask.TimerMore -> minutes(w)?.let { next(Ask.TimerMore(it, a.label), instead = isWrong) }
            is Ask.Alarm -> SpokenTime.moment(listOf("klockan") + w, now, wake = true, loose = true)?.takeIf { it.value.timed }?.let { next(a.copy(at = SpokenTime.nextOn(it.value.at.let { t -> if (SpokenTime.day(w, now.toLocalDate()) == null && a.days.isEmpty() && a.at.toLocalDate().isAfter(t.toLocalDate())) a.at.toLocalDate().atTime(t.toLocalTime()).atZone(now.zone) else t }, a.days, now)), instead = isWrong) }
            is Ask.Remind -> SpokenTime.moment(listOf("klockan") + w, now, loose = true)?.let { next(a.copy(at = it.value.at), instead = isWrong) }
            is Ask.Sleep -> minutes(w)?.let { next(Ask.Sleep((it / 60_000).toInt())) }
            is Ask.Volume -> SpokenTime.number(w, 0)?.takeIf { it.second == w.size }?.let { next(Ask.Volume(to = it.first.coerceIn(0, 100))) }
            // ("nej, dune": another one by its name)
            is Ask.Play, is Ask.Open, is Ask.Find -> if (isWrong || core != words) again((if (a is Ask.Play && a.kind == Ask.Kind.Music) "spela låten " else if (last.game != null) "starta " else "jag vill se ") + core).takeIf { it.film != null || it.game != null || it.app != null || (it.ask as? Ask.Play)?.kind == Ask.Kind.Music }?.let { Next(it.copy(swedish = m.swedish, text = m.text), instead = isWrong) } else null
            else -> null
        }
    }

    private val after = re("^(?:dagen (?:efter|därpå)|(?:the )?(?:day after|next day)|nästa dag)$")
    private fun minutes(w: List<String>): Long? = SpokenTime.length(w)?.takeIf { it.from == 0 && it.to == w.size }?.value ?: SpokenTime.number(w, 0)?.takeIf { it.second == w.size && it.first in 1..180 }?.let { it.first * 60_000L }

    /** Doing it once more does something. */
    private fun repeats(a: Ask) = a is Ask.Lights && a.step != null || a is Ask.Volume && a.step != null || a is Ask.Seek || a is Ask.Timer || a is Ask.TimerMore || a is Ask.Coin || a is Ask.Dice || a is Ask.WhoPicks || a is Ask.WhatSaid || a is Ask.Suggest || a is Ask.Chat || a is Ask.Media && a.press in setOf(Ask.Press.Next, Ask.Press.Previous)

    /** It asked for what to see, or offered one: a yes, another one, or something else said instead. */
    fun offered(first: Ask.Suggest, m: Meaning, again: (String) -> Meaning): Meaning {
        val s = SpokenTime.words(m.text).joinToString(" ")
        if (first.past.isNotEmpty()) {
            if (Sentence.yes.matches(s) || that.matches(s)) return m.copy(ask = Ask.Yes)
            if (enough.containsMatchIn(s)) return m.copy(ask = Ask.Never)
            if (other.matches(s)) return m.copy(ask = first)
        } else if (any.matches(s)) return m.copy(ask = Ask.Suggest("", setOf("-")))
        if (m.film != null || m.game != null || m.app != null || m.ask is Ask.Suggest && m.ask.wish.isNotEmpty()) return m
        val wish = Sentence.wished(m.text)
        if (wish.isNotEmpty() && (m.ask is Ask.Unknown || m.ask is Ask.Chat || m.ask is Ask.Suggest || m.ask is Ask.Play)) return m.copy(ask = Ask.Suggest(wish))
        // (a name and nothing else: of a film, since that is what was asked)
        if (m.ask is Ask.Unknown && !Asides.talk(s) && s.split(' ').size in 1..6) return again("jag vill se ${m.text}").let { if (it.ask is Ask.Play || it.ask is Ask.Suggest) it.copy(text = m.text, swedish = m.swedish) else m }
        return m
    }
    private val other = re("^(?:(?:nej|nä|no|nope|nah|inte den|nästa|en annan|någon annan|nån annan|något annat|nåt annat|annan|ett annat|another(?: one)?|something else|next(?: one)?|not that(?: one)?|redan sett(?: den)?|(?:den )?har (?:jag|vi) (?:redan )?sett(?: den)?|(?:jag|vi) har (?:redan )?sett den|seen it|i've seen it|ge mig|visa|give me|den|tack|då|fler|inte sugen på den)(?: |$))+$")
    private val enough = re("\\b(?:räcker|glöm det|strunta i det|skit i det|avbryt|sluta|stopp|never mind|forget it|cancel|stop|nej tack|no thanks|inget|det är bra)\\b")
    private val any = re("^(?:vet inte|jag vet inte|ingen aning|välj (?:du|något|nåt|en)|du (?:får )?väljer?|du bestämmer|vad som helst|spelar ingen roll|överraska mig|något bra|nåt bra|i don't know|don't know|you (?:pick|choose|decide)|anything|surprise me|something good|whatever)(?: .*)?$")
}
