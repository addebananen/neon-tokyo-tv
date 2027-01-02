package com.lumera.app.assist

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.graphics.Color
import com.lumera.app.data.ratings.TitleRatings
import com.lumera.app.handoff.HandoffOpen
import com.lumera.app.launcher.Glyph
import com.lumera.app.launcher.HomeApps
import com.lumera.app.launcher.HomeLight
import com.lumera.app.launcher.HomeLights
import com.lumera.app.launcher.HomeProfiles
import com.lumera.app.launcher.HomeWatchingSource
import com.lumera.app.launcher.HomeWeather
import com.lumera.app.launcher.LightTone
import com.lumera.app.launcher.NeonHomeActivity
import com.lumera.app.launcher.NowPlaying
import com.lumera.app.launcher.WeatherKind
import com.lumera.app.os.PcLibrary
import com.lumera.app.overlay.NeonOverlayService
import com.lumera.app.remote_input.phone.PhoneFind
import com.lumera.app.remote_input.phone.RemoteActions
import com.lumera.app.siri.SearchIntents
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.math.roundToInt

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AssistEntryPoint { fun ratings(): TitleRatings; fun trakt(): com.lumera.app.data.trakt.TraktSyncManager }

/**
 * Does what was meant, and says what came of it. Called on the main thread; what takes time is
 * done off it. What can be taken back says how ([Reply.undo]). Nothing here installs, buys,
 * deletes or sends anything.
 */
internal object AssistDo {
    private const val TAG = "NeonAssist"
    private val own = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun t(sv: Boolean, s: String, e: String) = if (sv) s else e
    private fun up(s: String) = AssistWords.up(s)

    /** What was asked back ("när då?") put together with the answer. */
    fun filled(first: Ask, m: Meaning, now: ZonedDateTime): Meaning {
        val w = SpokenTime.words(m.text)
        // (something else altogether was said: that instead)
        fun other() = m.ask !is Ask.Unknown && m.ask !is Ask.Timer && m.ask !is Ask.Alarm
        return when (first) {
            // ("tio" is ten minutes)
            is Ask.Timer -> (SpokenTime.length(w)?.value ?: if (other()) null else w.indices.firstNotNullOfOrNull { SpokenTime.number(w, it) }?.let { it.first * 60_000L })?.let { m.copy(ask = Ask.Timer(it, first.label)) } ?: m
            is Ask.Alarm -> if (other()) m else SpokenTime.moment(listOf("klockan") + w, now, wake = true, loose = true)?.let { f ->
                val at = f.value.at.toLocalTime(); val day = SpokenTime.day(w, now.toLocalDate())?.value ?: first.at.toLocalDate().takeIf { it.isAfter(now.toLocalDate()) }
                m.copy(ask = first.copy(at = if (first.days.isNotEmpty()) SpokenTime.nextOn(f.value.at, first.days, now) else day?.atTime(at)?.atZone(now.zone) ?: f.value.at, label = null))
            } ?: m
            is Ask.Remind -> if (first.what.isEmpty()) (if (other()) m else m.copy(ask = first.copy(what = m.text.trim().trimEnd('.', '!'))))
                else (SpokenTime.length(w)?.let { now.plusNanos(it.value * 1_000_000) } ?: SpokenTime.moment(w, now, loose = true)?.value?.at ?: SpokenTime.moment(listOf("klockan") + w, now)?.value?.at)?.let { m.copy(ask = first.copy(at = it)) } ?: m
            else -> m
        }
    }

    suspend fun run(c: Context, m: Meaning, profile: String): Reply {
        val sv = m.swedish
        val now = ZonedDateTime.now()
        return when (val a = m.ask) {
            is Ask.Timer -> if (a.ms <= 0) Reply(Glyph.Timer, t(sv, "Hur länge?", "How long?"), say = t(sv, "Hur länge?", "How long?"), ask = a) else {
                val old = if (a.instead) AssistTimers.timers.take(1) else emptyList()
                AssistTimers.take(c, old.map { it.id })
                val one = AssistTimers.add(c, AssistTimers.Kind.Timer, a.label ?: old.firstOrNull()?.label, System.currentTimeMillis() + a.ms, sv)
                val l = AssistWords.length(a.ms, sv)
                Reply(Glyph.Timer, up(l), AssistWords.forWhat(a.label) ?: t(sv, "Timern går", "The timer is running"), say = t(sv, "$l.", "$l."), act = Act.Timer, key = "t${one.id}", undo = { AssistTimers.take(c, listOf(one.id)); AssistTimers.back(c, old) })
            }
            is Ask.TimerMore -> (a.label?.let { l -> SoundAlike.best(AssistTimers.timers.filter { it.label != null }, l) { it.label!! }?.item } ?: AssistTimers.timers.firstOrNull())?.let { one ->
                val n = AssistTimers.more(c, one.id, a.ms)
                val l = AssistWords.length(kotlin.math.abs(a.ms), sv)
                Reply(Glyph.Timer, up(if (a.ms < 0) t(sv, "$l kortare", "$l less") else t(sv, "$l till", "$l more")), n?.let { AssistWords.left(it.left(System.currentTimeMillis())) + t(sv, " kvar", " left") }.orEmpty(), act = Act.Nod, key = "t${one.id}", undo = { AssistTimers.more(c, one.id, -a.ms) })
            } ?: if (a.ms < 0) Reply(Glyph.Timer, t(sv, "Ingen timer går", "No timer is running"), act = Act.Lost)
                // (it just rang: the same one, for that much longer)
                else run(c, m.copy(ask = Ask.Timer(a.ms, a.label ?: Assist.justRang()?.takeIf { it.kind == AssistTimers.Kind.Timer }?.label)), profile)
            is Ask.Snooze -> Assist.justRang()?.let { r ->
                val at = now.plusNanos(a.ms * 1_000_000)
                val one = AssistTimers.add(c, r.kind, r.label, at.toInstant().toEpochMilli(), sv, lit = r.lit)
                Reply(Glyph.Moon, t(sv, "Om ${AssistWords.length(a.ms, true)}", "In ${AssistWords.length(a.ms, false)}"), t(sv, "Ringer igen ${AssistWords.clock(at)}", "Rings again at ${AssistWords.clock(at)}"), act = Act.Night, undo = { AssistTimers.take(c, listOf(one.id)) })
            } ?: Reply(Glyph.Bell, t(sv, "Inget har ringt", "Nothing has rung"), act = Act.Lost)
            is Ask.TimerStop -> stopTimers(c, a, sv)
            // ("hur mycket är det kvar": of the film, when no timer runs)
            Ask.TimerLeft -> if (AssistTimers.all.none { it.kind == AssistTimers.Kind.Timer } && playing(c)?.second?.let { it.playing && it.duration > 0 } == true) filmEnd(c, now, sv) else timersLeft(sv)
            is Ask.Alarm -> if (a.label == Sentence.ASKED) Reply(Glyph.Bell, t(sv, "Hur dags?", "What time?"), a.days.takeIf { it.isNotEmpty() }?.let { up(AssistWords.days(it, sv)) }.orEmpty(), say = t(sv, "Hur dags?", "What time?"), ask = a) else {
                val old = if (a.instead) AssistTimers.all.filter { it.kind == AssistTimers.Kind.Alarm }.take(1) else emptyList()
                AssistTimers.take(c, old.map { it.id })
                val one = AssistTimers.add(c, AssistTimers.Kind.Alarm, a.label, a.at.toInstant().toEpochMilli(), sv, days = a.days, lit = a.lit)
                val day = if (a.days.isNotEmpty()) AssistWords.days(a.days, sv) else AssistWords.day(a.at.toLocalDate(), now.toLocalDate(), sv)
                Reply(Glyph.Bell, t(sv, "Väcker ${AssistWords.clock(a.at)}", "Alarm at ${AssistWords.clock(a.at)}"), "${up(day)}, ${if (a.days.isNotEmpty()) t(sv, "först om", "first in") else t(sv, "om", "in")} ${AssistWords.short(java.time.Duration.between(now, a.at).toMillis())}" + if (a.lit) t(sv, "  ·  med ljus", "  ·  with light") else "",
                    say = t(sv, "Jag väcker dig ${AssistWords.clockSaid(a.at, true)} $day.", "I'll wake you at ${AssistWords.clockSaid(a.at, false)} $day."), act = Act.Alarm, undo = { AssistTimers.take(c, listOf(one.id)); AssistTimers.back(c, old) })
            }
            is Ask.Remind -> when {
                a.what.isBlank() -> Reply(Glyph.Bell, t(sv, "Vad ska jag påminna om?", "Remind you of what?"), say = t(sv, "Vad ska jag påminna om?", "Of what?"), ask = a)
                a.atEnd -> end(c)?.let { run(c, m.copy(ask = a.copy(at = it, atEnd = false)), profile) } ?: nothingPlays(sv)
                a.at == null -> Reply(Glyph.Bell, t(sv, "När då?", "When?"), up(a.what), say = t(sv, "När då?", "When?"), ask = a)
                else -> {
                    val one = AssistTimers.add(c, AssistTimers.Kind.Remind, a.what, a.at.toInstant().toEpochMilli(), sv, days = a.days)
                    val day = if (a.days.isNotEmpty()) AssistWords.days(a.days, sv) else AssistWords.day(a.at.toLocalDate(), now.toLocalDate(), sv)
                    Reply(Glyph.Bell, up(a.what), "${up(day)} ${AssistWords.clock(a.at)}", say = t(sv, "Jag påminner dig $day, ${AssistWords.clockSaid(a.at, true)}.", "I'll remind you $day at ${AssistWords.clockSaid(a.at, false)}."), act = Act.Remind, undo = { AssistTimers.take(c, listOf(one.id)) })
                }
            }
            is Ask.Later -> (a.at ?: end(c))?.let { at ->
                val one = AssistTimers.add(c, AssistTimers.Kind.Do, a.words, at.toInstant().toEpochMilli(), sv)
                val left = java.time.Duration.between(now, at).toMillis()
                Reply(Glyph.Hourglass, up(a.words), if (left < 90 * 60_000L) t(sv, "om ", "in ") + AssistWords.length((left + 30_000) / 60_000 * 60_000, sv) else "${AssistWords.day(at.toLocalDate(), now.toLocalDate(), sv)} ${AssistWords.clock(at)}", undo = { AssistTimers.take(c, listOf(one.id)) })
            } ?: nothingPlays(sv)
            is Ask.Agenda -> agenda(c, profile, a.day, a.days, now, sv).copy(act = Act.Calendar)
            is Ask.AgendaWhen -> agendaWhen(c, profile, a.what, now, sv).copy(act = Act.Calendar)

            is Ask.Play -> play(c, m, a, sv)
            is Ask.Open -> open(c, m, a, sv)
            is Ask.Close -> close(c, m, a, sv)
            is Ask.Save -> save(c, m, a, sv)
            is Ask.Subtitles -> subtitles(c, a, sv)
            is Ask.Find -> { withContext(Dispatchers.IO) { RemoteActions.search(c, a.query, "neon") }; Reply(Glyph.Search, up(a.query), t(sv, "Söker i Neon Tokyo", "Searching Neon Tokyo"), brief = true) }
            is Ask.Suggest -> suggest(c, a, sv)
            Ask.Continue -> goOn(c, sv)
            is Ask.Opinion -> opinion(c, m, a, sv).let { if (it.undo == null) it.copy(act = Act.Lost) else it.copy(act = when (a.verdict) { Verdict.Love -> { Island.loved(); Act.Love }; Verdict.Like -> Act.Like; Verdict.NotForMe -> Act.NoLove }) }

            is Ask.Lights -> lights(c, a, sv).let { if (it.undo == null) it.copy(act = Act.Lost) else it.copy(act = if (a.on == false || (a.step ?: 0f) < 0f) Act.LightsOut else Act.LightsOn) }
            is Ask.Scene -> scene(c, a.kind, profile, now, sv)

            is Ask.Volume -> volume(c, a, sv).copy(act = if (a.mute == true || (a.step ?: 0) < 0 || (a.to ?: 50) < 20) Act.Quieter else Act.Louder)
            is Ask.Media -> media(c, a.press, sv)
            is Ask.Seek -> playing(c)?.let { (p, _) -> p.seekBy(a.ms); Reply(if (a.ms < 0) Glyph.Rewind else Glyph.FastForward, up(AssistWords.length(kotlin.math.abs(a.ms), sv)), if (a.ms < 0) t(sv, "Bakåt", "Back") else t(sv, "Framåt", "Forward"), undo = { p.seekBy(-a.ms) }, brief = true) } ?: nothingPlays(sv)
            is Ask.SeekTo -> playing(c)?.let { (p, tr) ->
                val was = tr.positionNow(); val end = tr.duration
                if (end > 0 && a.ms >= end) Reply(Glyph.FastForward, t(sv, "Så lång är den inte", "It isn’t that long"), t(sv, "Den är ${AssistWords.length(end / 60_000 * 60_000, true)}", "It is ${AssistWords.length(end / 60_000 * 60_000, false)}"), act = Act.Lost)
                else { p.seekTo(a.ms); Reply(if (a.ms < was) Glyph.Rewind else Glyph.FastForward, AssistWords.left(a.ms), t(sv, "Dit spolar jag", "Going there"), undo = { p.seekTo(was) }, brief = true) }
            } ?: nothingPlays(sv)
            Ask.SleepAtEnd -> playing(c)?.second?.takeIf { it.duration > 0 && it.position >= 0 }?.let { tr -> val left = ((tr.duration - tr.positionNow()).coerceAtLeast(0) / 60_000).toInt() + 1
                run(c, m.copy(ask = Ask.Sleep(left)), profile).let { it.copy(title = t(sv, "TV:n släcks när den är slut", "The TV turns off when it ends"), detail = t(sv, "ungefär ${AssistWords.clock(now.plusMinutes(left.toLong()))}", "about ${AssistWords.clock(now.plusMinutes(left.toLong()))}")) } } ?: nothingPlays(sv)
            Ask.WhatSaid -> playing(c)?.let { (p, _) -> p.seekBy(-12_000L); p.play(true); Reply(Glyph.Replay, t(sv, "En gång till", "Once more"), brief = true) } ?: nothingPlays(sv)
            Ask.FilmEnd -> filmEnd(c, now, sv)
            is Ask.Sleep -> {
                val before = NeonOverlayService.sleepsIn()
                NeonOverlayService.sleepIn(a.minutes)
                if (a.minutes <= 0) Reply(Glyph.Moon, t(sv, "TV:n stannar på", "The TV stays on"))
                else Reply(Glyph.Moon, t(sv, "TV:n släcks om ${AssistWords.length(a.minutes * 60_000L, true)}", "The TV turns off in ${AssistWords.length(a.minutes * 60_000L, false)}"), AssistWords.clock(now.plusMinutes(a.minutes.toLong())), undo = { NeonOverlayService.sleepIn(((before ?: 0L) / 60_000).toInt()) }, act = Act.Night)
            }
            Ask.Standby -> { later(1_300) { NeonOverlayService.current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }; Reply(Glyph.Power, t(sv, "Hej då", "Goodbye"), brief = true, act = Act.Night) }

            is Ask.Computer -> computer(c, a.on, sv)

            is Ask.Weather -> weather(c, a.day, now, sv)
            Ask.Clock -> Reply(Glyph.Clock, AssistWords.clock(now), say = t(sv, "Klockan är ${AssistWords.clockSaid(now, true)}.", "It's ${AssistWords.clockSaid(now, false)}."), aloud = true, act = Act.Clock)
            Ask.Today -> {
                val l = if (sv) java.util.Locale("sv") else java.util.Locale.ENGLISH
                val d = now.format(java.time.format.DateTimeFormatter.ofPattern(if (sv) "EEEE d MMMM" else "EEEE, MMMM d", l))
                val week = now.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
                Reply(Glyph.Calendar, up(d), t(sv, "Vecka $week", "Week $week"), say = t(sv, "Det är $d, vecka ${AssistWords.number(week, true)}.", "It's $d, week ${AssistWords.number(week, false)}."), aloud = true, act = Act.Calendar)
            }
            Ask.WhoPicks -> {
                val all = HomeProfiles.get(c).profiles.value.map { it.name }
                // (fair: whoever picked last does not pick again)
                val who = all.filter { it != AssistPrefs.lastPick(c) || all.size == 1 }.random()
                AssistPrefs.setPick(c, who)
                Reply(Glyph.Popcorn, who, t(sv, "väljer ikväll", "picks tonight"), say = t(sv, "$who väljer.", "$who picks."), aloud = true, act = Act.Coin)
            }
            Ask.Coin -> if (Math.random() < .5) Reply(Glyph.Disc, t(sv, "Krona", "Heads"), say = t(sv, "Krona.", "Heads."), aloud = true, act = Act.Coin) else Reply(Glyph.Disc, t(sv, "Klave", "Tails"), say = t(sv, "Klave.", "Tails."), aloud = true, act = Act.Coin)
            Ask.Dice -> (1..6).random().let { n -> Reply(Glyph.Grid, up(AssistWords.number(n, sv)), say = AssistWords.number(n, sv) + ".", aloud = true, act = Act.Dice, n = n) }
            is Ask.Chat -> chat(c, a.about, profile, now, sv)
            is Ask.Profile -> {
                val p = HomeProfiles.get(c)
                val to = p.profiles.value.firstOrNull { it.name == a.name } ?: return Reply(Glyph.Person, t(sv, "Jag hittar ingen ${up(a.name)}", "I can’t find ${up(a.name)}"))
                val was = p.active().id
                p.select(to.id)
                AssistLibrary.forget()
                Assist.learn()
                Reply(Glyph.Person, t(sv, "Hej ${to.name}", "Hi ${to.name}"), act = Act.Me, undo = { p.select(was); AssistLibrary.forget() })
            }
            Ask.Help -> Reply(Glyph.Mic, t(sv, "Säg vad du vill", "Say what you want"), t(sv, "”Jag vill se Interstellar”, ”tio minuter för äggen”, ”släck i köket”, ”vad har jag imorgon?”", "“I want to watch Interstellar”, “ten minutes for the eggs”, “lights off in the kitchen”, “what’s on tomorrow?”"))
            Ask.Never -> Reply(Glyph.Cross, "")
            Ask.Undo -> Reply(Glyph.Undo, "")
            is Ask.Unknown -> Reply(Glyph.Mic, t(sv, "Det där förstod jag inte", "I didn’t catch that"), act = Act.Lost, detail = a.text.takeIf { it.isNotBlank() }?.let { "”${up(it)}”" }.orEmpty())
        }
    }

    /** What is said back to somebody who only wanted to talk: short, never the same twice in a row. */
    private var lastLine = ""
    private fun pick(l: List<Pair<String, String>>) = l.filter { it.first != lastLine || l.size == 1 }.random().also { lastLine = it.first }
    private fun chat(c: Context, k: Ask.Chats, profile: String, now: ZonedDateTime, sv: Boolean): Reply {
        val me = AssistPrefs.name(c, profile)
        fun of(g: Glyph, act: Act, vararg l: Pair<String, String>): Reply { val (title, detail) = pick(l.toList()); return Reply(g, title, detail, say = "$title${if (title.last() in "!?.") "" else "."}${if (detail.isEmpty()) "" else " $detail"}", aloud = true, act = act) }
        return when (k) {
            Ask.Chats.Thanks -> if (sv) of(Glyph.Star, Act.Thanks, "Varsågod!" to "", "Alltid!" to "", "Det var så lite!" to "") else of(Glyph.Star, Act.Thanks, "You’re welcome!" to "", "Any time!" to "", "My pleasure!" to "")
            Ask.Chats.Hello -> if (sv) of(Glyph.Person, Act.Hello, "Hej!" to "Vad hittar vi på?", "Hallå där!" to "Kul att du är här", "Hejsan!" to "Ska vi titta på något?") else of(Glyph.Person, Act.Hello, "Hi!" to "What shall we do?", "Hello there!" to "Good to see you", "Hey!" to "Shall we watch something?")
            Ask.Chats.HowAreYou -> if (sv) of(Glyph.Sparkle, Act.Like, "Toppen!" to "Lite blöt, bara", "Jättebra!" to "Jag är på bubbligt humör", "Bara bra!" to "Hoppas du har det fint") else of(Glyph.Sparkle, Act.Like, "Great!" to "A little wet, that’s all", "Very well!" to "I’m in a bubbly mood", "All good!" to "Hope you are too")
            Ask.Chats.Sweet -> if (sv) of(Glyph.Star, Act.Shy, "Åh, sluta" to "Jag blir alldeles varm", "Det är du med" to "", "Tack, det värmer" to "") else of(Glyph.Star, Act.Shy, "Oh, stop it" to "I’m getting all warm", "So are you" to "", "Thanks, that’s kind" to "")
            Ask.Chats.Love -> if (sv) of(Glyph.Star, Act.Love, "Jag tycker om dig med!" to "", "Du är bäst!" to "") else of(Glyph.Star, Act.Love, "I like you too!" to "", "You’re the best!" to "")
            Ask.Chats.Who -> if (sv) of(Glyph.Person, Act.Me, "Jag heter $me" to "Jag bor här i tv:n och hjälper dig") else of(Glyph.Person, Act.Me, "I’m $me" to "I live here in the TV, and I help")
            Ask.Chats.Dance -> Reply(Glyph.Disc, t(sv, "Nu kör vi!", "Here we go!"), act = Act.Dance, stays = 7_900L)
            Ask.Chats.Joke -> if (sv) of(Glyph.Sparkle, Act.Laugh, "Vad sa nollan till åttan?" to "Snyggt skärp!", "Vad är gult och kan inte simma?" to "En grävmaskin", "Vad kallas en björn utan tänder?" to "En gelébjörn", "Varför är moln så dåliga på hemligheter?" to "De läcker")
                else of(Glyph.Sparkle, Act.Laugh, "What did zero say to eight?" to "Nice belt!", "What’s yellow and can’t swim?" to "A digger", "What do you call a bear with no teeth?" to "A gummy bear", "Why can’t clouds keep a secret?" to "They leak")
            Ask.Chats.Bye -> if (sv) of(Glyph.Person, Act.Bye, "Hej då!" to "", "Vi ses!" to "", "Ha det så fint!" to "") else of(Glyph.Person, Act.Bye, "Bye!" to "", "See you!" to "", "Take care!" to "")
            Ask.Chats.Party -> { val year = now.monthValue == 1 && now.dayOfMonth <= 13 || now.monthValue == 12 && now.dayOfMonth == 31; if (sv) of(Glyph.Sparkle, Act.Party, (if (year) "Gott nytt år!" else "Hurra!") to "") else of(Glyph.Sparkle, Act.Party, (if (year) "Happy New Year!" else "Hooray!") to "") }
            Ask.Chats.Tired -> if (sv) of(Glyph.Moon, Act.Yawn, "Jag med, lite" to "Säg god natt, så släcker jag") else of(Glyph.Moon, Act.Yawn, "Me too, a little" to "Say good night and I’ll turn off the lights")
            Ask.Chats.Bad -> if (sv) of(Glyph.Cloud, Act.Sorry, "Förlåt" to "Jag övar varje dag") else of(Glyph.Cloud, Act.Sorry, "Sorry" to "I’m practising every day")
        }
    }

    /** What it does where the answer itself has not said: by what the answer is about. And what could not be done it is sorry for. */
    fun fits(r: Reply): Act = when {
        r.act == Act.Lost -> if (r.glyph == Glyph.Mic || r.title.endsWith("?")) Act.Lost else Act.Sorry
        r.act != Act.Nod -> r.act
        else -> when (r.glyph) {
            Glyph.Clock, Glyph.Hourglass -> Act.Clock; Glyph.Pc -> Act.Pc; Glyph.Gamepad, Glyph.Arcade -> Act.Game; Glyph.Clapper, Glyph.Popcorn -> Act.Film; Glyph.Search -> Act.Search
            Glyph.Pause -> Act.Pause; Glyph.Play -> Act.Play; Glyph.Next, Glyph.FastForward -> Act.Skip; Glyph.Previous, Glyph.Rewind, Glyph.Replay -> Act.Back
            Glyph.TextSize -> Act.Read; Glyph.Power -> Act.Bye; Glyph.Check -> Act.Done; Glyph.Undo -> Act.Undo; Glyph.Person -> Act.Hello; Glyph.Sunrise -> Act.Morning; else -> Act.Nod
        }
    }

    private fun later(ms: Long, block: () -> Unit) { android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching(block) }, ms) }

    // ── timers ──

    private fun stopTimers(c: Context, a: Ask.TimerStop, sv: Boolean): Reply {
        // (a wake-up goes only by its own name: "alarmet"; an egg timer is called that too, and then the next to ring is meant)
        val all = AssistTimers.all.filter { when (a.kind) { Ask.Runs.Timer -> it.kind == AssistTimers.Kind.Timer; Ask.Runs.Alarm -> it.kind == AssistTimers.Kind.Alarm; Ask.Runs.Remind -> it.kind == AssistTimers.Kind.Remind || it.kind == AssistTimers.Kind.Do; null -> it.kind == AssistTimers.Kind.Timer || it.kind == AssistTimers.Kind.Alarm } }
        if (all.isEmpty()) return when (a.kind) {
            Ask.Runs.Remind -> Reply(Glyph.Bell, t(sv, "Det finns inga påminnelser", "There are no reminders"))
            Ask.Runs.Alarm -> Reply(Glyph.Bell, t(sv, "Inget alarm är ställt", "No alarm is set"))
            else -> Reply(Glyph.Timer, t(sv, "Ingen timer går", "No timer is running"))
        }
        val named = a.label?.let { l -> SoundAlike.best(all.filter { it.label != null }, l) { it.label!! }?.item ?: all.firstOrNull { o -> o.label.orEmpty().split(' ').any { w -> w.length > 3 && SoundAlike.fit(SoundAlike.name(w), SoundAlike.name(l)) > 0.8f } } }
        val which = when {
            a.all -> all
            named != null -> listOf(named)
            // (one that is not there, and several that are: none is guessed at)
            a.label != null && all.size > 1 -> return Reply(Glyph.Timer, t(sv, "Vilken av dem?", "Which one?"), all.take(3).joinToString("  ·  ") { o -> o.label?.let { up(it) } ?: AssistWords.left(o.left(System.currentTimeMillis())) }, act = Act.Lost)
            else -> listOf(all.first())
        }
        AssistTimers.take(c, which.map { it.id })
        return Reply(Glyph.Timer, if (which.size > 1) t(sv, "Alla är stoppade", "All stopped") else t(sv, "Stoppad", "Stopped"), which.singleOrNull()?.let { o ->
            val at = java.time.Instant.ofEpochMilli(o.at).atZone(java.time.ZoneId.systemDefault())
            listOfNotNull(AssistWords.forWhat(o.label), if (o.kind != AssistTimers.Kind.Timer) "${if (o.days.isNotEmpty()) AssistWords.days(o.days, sv) else AssistWords.day(at.toLocalDate(), LocalDate.now(), sv)} ${AssistWords.clock(at)}" else null).joinToString("  ·  ").let(::up)
        }.orEmpty(), undo = { AssistTimers.back(c, which) })
    }

    /** Two wishes in one breath: the second stands on the island, the first beside it, and both are taken back together. */
    fun together(a: Reply, b: Reply): Reply {
        val back: (suspend () -> Unit)? = if (a.undo == null && b.undo == null) null else ({ b.undo?.invoke(); a.undo?.invoke() })
        // (one of them wants to know more: that is asked)
        if (a.ask != null || b.title.isEmpty()) return a.copy(undo = back)
        if (b.ask != null) return b.copy(undo = back)
        return b.copy(title = b.title, detail = listOf(a.title, b.detail).filter { it.isNotBlank() }.joinToString("  ·  "), say = listOfNotNull(a.say, b.say).joinToString(" ").ifBlank { null }, aloud = a.aloud || b.aloud, undo = back, brief = a.brief && b.brief || b.brief && b.act == Act.Nod && a.brief)
    }

    /** The lamps come up slowly with an alarm. */
    suspend fun dawn(c: Context) { runCatching { if (HomeLights.linked(c)) coroutineScope { lamps(c, null).forEach { x -> launch { HomeLights.set(c, x, on = true, brightness = 0.6f, tone = LightTone.Soft, fadeMs = 10_000) } } } } }

    private fun timersLeft(sv: Boolean): Reply {
        val now = System.currentTimeMillis()
        val one = AssistTimers.all.firstOrNull { it.kind == AssistTimers.Kind.Timer } ?: AssistTimers.all.firstOrNull { it.kind == AssistTimers.Kind.Alarm } ?: return Reply(Glyph.Timer, t(sv, "Ingen timer går", "No timer is running"), say = t(sv, "Ingen timer går.", "No timer is running."), aloud = true)
        val l = AssistWords.length(one.left(now), sv)
        return Reply(Glyph.Timer, AssistWords.left(one.left(now)), listOfNotNull(AssistWords.forWhat(one.label) ?: t(sv, "kvar", "left"), *AssistTimers.all.filter { it !== one && it.kind == one.kind }.take(1).map { o -> listOfNotNull(AssistWords.forWhat(o.label), AssistWords.left(o.left(now))).joinToString(" ") }.toTypedArray()).joinToString("  ·  "), say = t(sv, "$l kvar.", "$l left."), aloud = true, key = "t${one.id}")
    }

    // ── films, games, apps, music ──

    /** The film's page, drawn down over the screen by the one who was asked. */
    private suspend fun page(c: Context, f: Title): Boolean {
        val wide = f.background.ifEmpty { "https://images.metahub.space/background/medium/${f.id}/img" }
        Trips.go(c, TripKind.Film, Color(0xFF25406E)) { Trips.picture(c, wide)?.let { Trips.of(it) } }
        val inFilms = NeonOverlayService.screenInFront?.endsWith(".MainActivity") == true
        return HandoffOpen.showPage(c, f.id, f.type, f.name, f.poster.ifEmpty { "https://images.metahub.space/poster/medium/${f.id}/img" }, wide).also { if (!it) Trips.drop() else if (inFilms) Trips.same() }
    }

    private suspend fun through(c: Context, pkg: String) { Trips.go(c, TripKind.App, Color(0xFF25406E)) { com.lumera.app.launcher.appArt(c, pkg)?.let { Trips.of(it).let { x -> Cloth(null, x.picture ?: x.mark, x.tint) } } } }

    private suspend fun play(c: Context, m: Meaning, a: Ask.Play, sv: Boolean): Reply {
        m.game?.let { return game(c, it, sv) }
        m.app?.let { return open(c, m, Ask.Open(it.name), sv) }
        m.film?.let { f -> return if (page(c, f)) Reply(Glyph.Clapper, f.name, brief = true) else Reply(Glyph.Clapper, t(sv, "Det gick inte att öppna", "It couldn’t be opened"), f.name) }
        if (a.kind == Ask.Kind.Music || a.app != null) {
            val app = a.app ?: if (HomeApps.load(c).any { it.packageName.startsWith("com.spotify") } && !com.lumera.app.os.NeonOs.active) "spotify" else "youtube music"
            SearchIntents.playIn(c, app, a.name)
            return Reply(if (app == "spotify") Glyph.Spotify else if (app == "youtube") Glyph.YouTube else Glyph.YtMusic, up(a.name), brief = true)
        }
        if (a.kind != Ask.Kind.Game) {
            val f = withContext(Dispatchers.IO) { withTimeoutOrNull(6_000) { AssistLibrary.find(a.name) } }
            if (f != null && page(c, f)) return Reply(Glyph.Clapper, f.name, brief = true)
            withContext(Dispatchers.IO) { RemoteActions.search(c, a.name, "neon") }
            return Reply(Glyph.Search, up(a.name), t(sv, "Jag hittade den inte direkt, så jag söker", "Not found at once, so I’m searching"))
        }
        return Reply(Glyph.Gamepad, t(sv, "Jag hittar inte ${up(a.name)}", "I can’t find ${up(a.name)}"), t(sv, "varken på datorn eller boxen", "on the PC or on the box"))
    }

    /** A game the PC's own program told of: the PC woken if it sleeps, its screen on the TV, and the game started in it. */
    private suspend fun linked(c: Context, key: String, sv: Boolean): Reply {
        val (pc, g) = PcLink.find(key) ?: return Reply(Glyph.Gamepad, t(sv, "Det spelet finns inte kvar", "That game is gone"), act = Act.Lost)
        // (the PC's desktop as Moonlight knows it: the game comes up in it)
        val desk = withContext(Dispatchers.IO) { PcLibrary.load(c, freshMs = 30 * 60_000L) }.games.filter { it.title.contains("desktop", true) }.let { l -> l.firstOrNull { it.pcName.equals(pc.name, true) } ?: l.singleOrNull() }
        suspend fun start(): Boolean {
            if (desk == null) return PcLink.play(pc, g)
            val any = com.lumera.app.launcher.AnyGame(key, g.title, com.lumera.app.launcher.Shelf.Pc, pc.name, Color(0xFF3A2A6E), pc = desk.copy(title = g.title))
            val going = own.async { PcLink.play(pc, g) }
            Trips.go(c, TripKind.Game, Color(0xFF3A2A6E), any) { com.lumera.app.launcher.gamePicture(c, any)?.let { Trips.of(it) } }
            PcLibrary.play(c, desk)
            return going.await().also { if (!it) Trips.drop() }
        }
        fun said(ok: Boolean) = when {
            !ok -> Reply(Glyph.Pc, t(sv, "${pc.name} startade det inte", "${pc.name} didn’t start it"), g.title, act = Act.Lost)
            desk == null -> Reply(Glyph.Pc, g.title, t(sv, "startar på ${pc.name}. Koppla Moonlight en gång, så kommer bilden hit", "is starting on ${pc.name}. Link Moonlight once and it shows here"))
            else -> Reply(Glyph.Pc, g.title, brief = true)
        }
        // (asked first: a PC that was put to sleep by its own button still looks awake for a while)
        if (PcLink.awake(pc) && PcLink.answers(pc)) return said(start())
        if (pc.mac == null) return Reply(Glyph.Pc, t(sv, "${pc.name} är av", "${pc.name} is off"), t(sv, "Starta den, så hittar den hit själv", "Turn it on and it finds its way here"), act = Act.Lost)
        own.launch(Dispatchers.Main) { if (!PcLink.wake(pc)) Assist.show(Reply(Glyph.Pc, t(sv, "${pc.name} vaknar inte", "${pc.name} doesn’t wake"), act = Act.Lost)) else said(start()).let { if (!it.brief) Assist.show(it) } }
        return Reply(Glyph.Pc, t(sv, "Väcker ${pc.name}", "Waking ${pc.name}"), t(sv, "${g.title} startar så fort den är vaken", "${g.title} starts as soon as it is up"), act = Act.Nod)
    }

    private suspend fun computer(c: Context, on: Boolean, sv: Boolean): Reply {
        val all = PcLink.known
        val pc = (if (on) all.firstOrNull { !PcLink.awake(it) } else all.firstOrNull { PcLink.awake(it) }) ?: return if (all.isEmpty()) Reply(Glyph.Pc, t(sv, "Ingen dator är kopplad", "No PC is linked"), t(sv, "Settings › Voice & calendar › Your PC", "Settings › Voice & calendar › Your PC"), act = Act.Lost)
            else Reply(Glyph.Pc, if (on) t(sv, "Den är redan igång", "It is already on") else t(sv, "Den sover redan", "It is already asleep"))
        if (!on) return if (PcLink.sleep(pc)) Reply(Glyph.Moon, t(sv, "${pc.name} går och lägger sig", "${pc.name} goes to sleep"), act = Act.Night) else Reply(Glyph.Pc, t(sv, "${pc.name} svarade inte", "${pc.name} didn’t answer"), act = Act.Lost)
        if (pc.mac == null) return Reply(Glyph.Pc, t(sv, "Jag kan inte väcka ${pc.name} än", "I can’t wake ${pc.name} yet"), t(sv, "Starta den en gång, så lär jag mig", "Turn it on once and I’ll know how"), act = Act.Lost)
        own.launch { PcLink.wake(pc) }
        return Reply(Glyph.Pc, t(sv, "Väcker ${pc.name}", "Waking ${pc.name}"), act = Act.Pc)
    }

    private suspend fun game(c: Context, g: Thing, sv: Boolean): Reply {
        if (g.key.startsWith("link:")) return linked(c, g.key, sv)
        val game = withContext(Dispatchers.IO) { PhoneFind.allGames(c).firstOrNull { it.key == g.key } } ?: return Reply(Glyph.Gamepad, t(sv, "${g.name} finns inte kvar", "${g.name} is gone"))
        suspend fun start() { Trips.go(c, TripKind.Game, Color(0xFF3A2A6E), game) { com.lumera.app.launcher.gamePicture(c, game)?.let { Trips.of(it) } }; com.lumera.app.launcher.playGame(c, game) }
        val pc = game.pc
        if (pc == null) { start(); return Reply(Glyph.Arcade, game.title, brief = true) }
        // (an asleep PC is woken first, which takes its time: that is said; awake, the game is brought in at once)
        val awake = kotlinx.coroutines.CompletableDeferred<Boolean>()
        com.lumera.app.os.PcWake.first(c, pc, waits = { awake.complete(false) }) { if (!awake.complete(true)) later(0) { own.launch(Dispatchers.Main) { start() } } }
        if (!awake.await()) return Reply(Glyph.Pc, t(sv, "Väcker ${pc.pcName}", "Waking ${pc.pcName}"), t(sv, "${game.title} startar så fort den är vaken", "${game.title} starts as soon as it is up"), act = Act.Nod)
        start()
        return Reply(Glyph.Pc, game.title, t(sv, "på ${pc.pcName}", "on ${pc.pcName}"), brief = true)
    }

    private suspend fun open(c: Context, m: Meaning, a: Ask.Open, sv: Boolean): Reply {
        val app = m.app ?: run {
            // (an app that is not here; a film or a game by that name is)
            return play(c, m, Ask.Play(a.name, Ask.Kind.Any), sv)
        }
        if (app.key.startsWith("own:")) {
            fun home(panel: String?) = c.startActivity(Intent(c, NeonHomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (panel != null) putExtra(NeonHomeActivity.EXTRA_PANEL, panel) })
            when (app.key.removePrefix("own:")) {
                "settings" -> home("settings")
                "control" -> NeonOverlayService.openControlCenter()
                "home", "games" -> NeonOverlayService.current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                "live" -> HomeApps.load(c).firstOrNull { it.label.equals("Live TV", true) }?.let { HomeApps.open(c, it.packageName) } ?: NeonOverlayService.current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
            return Reply(Glyph.Tiles, up(app.name), brief = true)
        }
        through(c, app.key)
        HomeApps.open(c, app.key)
        return Reply(Glyph.Tiles, app.name, brief = true)
    }

    /** Out of what is on, to Home. What only plays behind is paused. */
    private suspend fun close(c: Context, m: Meaning, a: Ask.Close, sv: Boolean): Reply {
        val front = NeonOverlayService.inFront
        val app = m.app
        if (app != null && !app.key.startsWith("own:") && front != null && front != app.key) {
            val p = playing(c)
            if (p != null && p.second.playing && p.second.packageName == app.key) { p.first.play(false); return Reply(Glyph.Pause, t(sv, "Pausat", "Paused"), app.name, brief = true) }
            return Reply(Glyph.Tiles, t(sv, "${app.name} är inte igång", "${app.name} isn’t running"))
        }
        NeonOverlayService.current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        return Reply(Glyph.Tiles, t(sv, "Hem", "Home"), brief = true)
    }

    /** Kept among what one wants to see, on the list of the one who watches. */
    private suspend fun save(c: Context, m: Meaning, a: Ask.Save, sv: Boolean): Reply {
        val this0 = a.name in Sentence.THIS
        val id = withContext(Dispatchers.IO) { AssistLibrary.watcher(c) } ?: return Reply(Glyph.Clapper, t(sv, "Ingen profil i filmappen än", "No profile in the film app yet"))
        val f = m.film ?: withContext(Dispatchers.IO) { if (this0) last(c, id) else withTimeoutOrNull(6_000) { AssistLibrary.find(a.name) } } ?: return Reply(Glyph.Clapper, t(sv, "Vilken film menar du?", "Which film do you mean?"), t(sv, "Säg dess namn också", "Say its name too"), act = Act.Lost)
        val dao = AssistLibrary.dao(c)
        val (had, mine) = withContext(Dispatchers.IO) { dao.getWatchlistOf(id).any { it.id == f.id } to (dao.getActiveProfileId() == id) }
        if (had) return Reply(Glyph.Check, f.name, t(sv, "står redan på din lista", "is already on your list"))
        val trakt = EntryPointAccessors.fromApplication(c.applicationContext, AssistEntryPoint::class.java).trakt()
        val item = com.lumera.app.data.model.WatchlistEntity(f.id, if (f.type == "series") "series" else "movie", f.name, f.poster.ifEmpty { "https://images.metahub.space/poster/medium/${f.id}/img" }, System.currentTimeMillis(), id)
        withContext(Dispatchers.IO) { dao.insertWatchlistRows(listOf(item)) }
        // (Trakt's list is the one's who is signed in there: only for them)
        if (mine) own.launch { trakt.pushAdd(item) }
        AssistLibrary.forget()
        return Reply(Glyph.Check, f.name, t(sv, "sparad på din lista", "saved to your list"), act = Act.Save, undo = if (!mine) null else ({ withContext(Dispatchers.IO) { dao.removeFromWatchlist(f.id); trakt.pushRemove(f.id, item.type) }; AssistLibrary.forget() }))
    }

    /** What is on now or was seen last, if that was today. */
    private suspend fun last(c: Context, id: Int): Title? = AssistLibrary.dao(c).getHistoryOf(id).maxByOrNull { it.lastWatched }?.takeIf { System.currentTimeMillis() - it.lastWatched < 14 * 3_600_000L }?.let { h ->
        val k = h.id.substringBefore(':').takeIf { h.type == "series" && it.startsWith("tt") } ?: h.id
        AssistLibrary.load(c).films.firstOrNull { it.id == k } ?: Title(k, h.type, h.title)
    }

    private fun youtube(c: Context, a: Ask.Subtitles): String? {
        val yt = com.lumera.app.youtube.YtPlayback
        val now = yt.state.value
        if (now.video == null || now.songMode || NeonOverlayService.screenInFront?.endsWith("YouTubeActivity") != true) return null
        if (!a.on) { yt.selectCaption(c, -1); return "" }
        val at = if (a.lang != null) yt.captionIn(now.captions, a.lang) else listOf(com.lumera.app.youtube.YtSettings.get(c).captionLast, "sv", "en").firstNotNullOfOrNull { l -> yt.captionIn(now.captions, l).takeIf { it >= 0 } } ?: if (now.captions.isEmpty()) -1 else 0
        if (at < 0) return ""
        yt.selectCaption(c, at)
        return now.captions[at].label
    }

    private fun subtitles(c: Context, a: Ask.Subtitles, sv: Boolean): Reply {
        val did = SpokenTracks.ask(a.on, a.lang) ?: youtube(c, a) ?: return Reply(Glyph.TextSize, t(sv, "Inget med undertexter spelas", "Nothing with subtitles is playing"), act = Act.Lost)
        return when {
            !a.on -> Reply(Glyph.TextSize, t(sv, "Undertexter av", "Subtitles off"), brief = true)
            did.isEmpty() -> Reply(Glyph.TextSize, when (a.lang) { "sv" -> t(sv, "Inga svenska undertexter", "No Swedish subtitles"); "en" -> t(sv, "Inga engelska undertexter", "No English subtitles"); else -> t(sv, "Den har inga undertexter", "It has no subtitles") }, act = Act.Lost)
            else -> Reply(Glyph.TextSize, t(sv, "Undertexter på", "Subtitles on"), did, brief = true)
        }
    }

    private suspend fun suggest(c: Context, a: Ask.Suggest, sv: Boolean): Reply {
        if (a.wish.isNotBlank()) {
            withContext(Dispatchers.IO) { RemoteActions.search(c, a.wish, "neon") }
            return Reply(Glyph.Sparkle, t(sv, "Här är några", "Here are some"), brief = true)
        }
        // one, not a list: from what was saved first, then from what most people like; never one seen or turned down
        val f = withContext(Dispatchers.IO) {
            val id = AssistLibrary.watcher(c) ?: return@withContext null
            val dao = AssistLibrary.dao(c)
            val seen = dao.getHistoryOf(id).filter { it.watched || it.progress() > 0.1f }.map { it.id.substringBefore(':') }.toSet() + TitleRatings.all(c, id).filterValues { it < 0 }.keys
            val saved = dao.getWatchlistOf(id).filter { it.id !in seen }.map { Title(it.id, it.type, it.title, it.poster.orEmpty()) }
            (if (saved.size >= 2 && Math.random() < 0.7) saved else AssistLibrary.load(c).films.filter { it.id !in seen && it.type == "movie" }.take(160)).randomOrNull()
        } ?: return Reply(Glyph.Sparkle, t(sv, "Säg vad du är sugen på", "Say what you’re in the mood for"), t(sv, "”Något roligt under två timmar”", "“Something funny under two hours”"))
        page(c, f)
        return Reply(Glyph.Sparkle, f.name, t(sv, "Vad sägs om den?", "How about this one?"), say = t(sv, "Vad sägs om ${f.name}?", "How about ${f.name}?"), aloud = true)
    }

    private suspend fun goOn(c: Context, sv: Boolean): Reply {
        val w = withContext(Dispatchers.IO) { withTimeoutOrNull(3_000) { HomeWatchingSource.watching(AssistLibrary.dao(c), HomeProfiles.get(c).active().name).first() } }
        val e = w?.entries?.firstOrNull() ?: return Reply(Glyph.Play, t(sv, "Det finns inget att fortsätta på", "There’s nothing to go on with"))
        HomeWatchingSource.play(c, w.profileId, e)
        return Reply(Glyph.Play, e.name, com.lumera.app.launcher.episodeLabel(e).orEmpty(), brief = true)
    }

    // ── what one thought of it ──

    private suspend fun opinion(c: Context, m: Meaning, a: Ask.Opinion, sv: Boolean): Reply {
        val id = withContext(Dispatchers.IO) { AssistLibrary.watcher(c) } ?: return Reply(Glyph.Clapper, t(sv, "Ingen profil i filmappen än", "No profile in the film app yet"))
        // (no title said: what is on now or was seen last, if that was today)
        val f = m.film ?: withContext(Dispatchers.IO) {
            if (a.title != null) AssistLibrary.find(a.title)
            else last(c, id)
        } ?: return Reply(Glyph.Clapper, t(sv, "Vilken film menar du?", "Which film do you mean?"), t(sv, "Säg dess namn också", "Say its name too"))
        val ratings = EntryPointAccessors.fromApplication(c.applicationContext, AssistEntryPoint::class.java).ratings()
        val was = ratings.of(f.id)
        val r = when (a.verdict) { Verdict.NotForMe -> TitleRatings.Rating.NOT_FOR_ME; Verdict.Like -> TitleRatings.Rating.LIKE; Verdict.Love -> TitleRatings.Rating.LOVE }
        ratings.set(f.id, if (f.type == "series") "series" else "movie", r, own)
        val kinds = Verdicts.kinds(a.words)
        AssistTaste.add(c, id, kinds)
        val (title, words) = when (a.verdict) {
            Verdict.Love -> t(sv, "Mer sånt", "More like that") to t(sv, "${f.name} blev en favorit", "${f.name} is a favourite")
            Verdict.Like -> t(sv, "Det minns jag", "I’ll remember that") to t(sv, "Du gillade ${f.name}", "You liked ${f.name}")
            Verdict.NotForMe -> t(sv, "Mindre sånt", "Less of that") to t(sv, "${f.name} var inget för dig", "${f.name} wasn’t for you")
        }
        return Reply(if (a.verdict == Verdict.NotForMe) Glyph.Check else Glyph.Star, title, words, say = "$title.", undo = { ratings.set(f.id, if (f.type == "series") "series" else "movie", was, own); AssistTaste.add(c, id, kinds.mapValues { -it.value }) })
    }

    // ── the lamps ──

    private fun tone(m: Ask.Mood): Pair<LightTone, Float> = when (m) {
        Ask.Mood.Cozy -> LightTone.Warm to 0.35f
        Ask.Mood.Film -> LightTone.Warm to 0.08f
        Ask.Mood.Bright -> LightTone.Day to 1f
        Ask.Mood.Neon -> LightTone.Magenta to 0.55f
        Ask.Mood.Sunset -> LightTone.Sunset to 0.5f
        Ask.Mood.Night -> LightTone.Warm to 0.05f
    }

    private suspend fun lamps(c: Context, where: String?): List<HomeLight> {
        val all = withTimeoutOrNull(4_000) { HomeLights.all(c) }.orEmpty().filter { it.reachable }
        if (where == null) return all.filter { it.room }.ifEmpty { all }
        val r = Regex(where, RegexOption.IGNORE_CASE)
        val there = all.filter { r.containsMatchIn(it.name) }
        return there.filter { it.room }.ifEmpty { there }.ifEmpty { SoundAlike.best(all, where) { it.name }?.let { listOf(it.item) }.orEmpty() }
    }

    private fun argb(k: Ask.Colour): Int? = when (k) {
        Ask.Colour.Red -> 0xFFFF1E14; Ask.Colour.Orange -> 0xFFFF7A1E; Ask.Colour.Yellow -> 0xFFFFC83C; Ask.Colour.Green -> 0xFF28E65A; Ask.Colour.Cyan -> 0xFF2EE6FF; Ask.Colour.Blue -> 0xFF2A50FF
        Ask.Colour.Violet -> 0xFF8A4DFF; Ask.Colour.Pink -> 0xFFFF2E9A; Ask.Colour.White, Ask.Colour.Warm -> null
    }?.toInt()
    private fun named(k: Ask.Colour, sv: Boolean) = when (k) {
        Ask.Colour.Red -> t(sv, "Rött", "Red"); Ask.Colour.Orange -> "Orange"; Ask.Colour.Yellow -> t(sv, "Gult", "Yellow"); Ask.Colour.Green -> t(sv, "Grönt", "Green"); Ask.Colour.Cyan -> t(sv, "Turkost", "Turquoise"); Ask.Colour.Blue -> t(sv, "Blått", "Blue")
        Ask.Colour.Violet -> t(sv, "Lila", "Purple"); Ask.Colour.Pink -> t(sv, "Rosa", "Pink"); Ask.Colour.White -> t(sv, "Vitt", "White"); Ask.Colour.Warm -> t(sv, "Varmvitt", "Warm white")
    }

    private suspend fun lights(c: Context, a: Ask.Lights, sv: Boolean): Reply {
        if (!HomeLights.linked(c)) return Reply(Glyph.Bulb, t(sv, "Inga lampor är kopplade", "No lamps are linked"), t(sv, "Widgeten Lights på Hem kopplar Hue och Home Assistant", "The Lights widget on Home links Hue and Home Assistant"))
        val spared = a.but?.let { lamps(c, it).map { x -> x.id } }.orEmpty().toSet()
        val l = lamps(c, a.where).filter { it.id !in spared }.let { l -> if (a.colour != null && argb(a.colour) != null) l.filter { it.colorful }.ifEmpty { return Reply(Glyph.Bulb, t(sv, "De lamporna har inga färger", "Those lamps have no colours"), act = Act.Lost) } else l }
        if (l.isEmpty()) return Reply(Glyph.Bulb, t(sv, "Jag hittar inte de lamporna", "I can’t find those lamps"))
        val ok = coroutineScope {
            l.map { x -> async {
                val (tone, bright) = a.mood?.let { tone(it) } ?: (null to null)
                val to = a.level ?: bright ?: a.step?.let { s -> ((if (x.on) x.brightness else 0f) + s).coerceIn(0.03f, 1f) }
                HomeLights.set(c, x, on = a.on ?: if (to != null) true else null, brightness = to, tone = when (a.colour) { Ask.Colour.White -> LightTone.Day; Ask.Colour.Warm -> LightTone.Warm; else -> tone?.takeIf { x.colorful || it.kelvin != null } }, fadeMs = if (a.mood != null || a.colour != null) 1_400 else 500, argb = a.colour?.let(::argb))
            } }.awaitAll()
        }.any { it }
        if (!ok) return Reply(Glyph.Bulb, t(sv, "Lamporna svarar inte", "The lamps don’t answer"))
        val title = when {
            a.on == false -> t(sv, "Släckt", "Lights off")
            a.colour != null -> named(a.colour, sv)
            a.mood == Ask.Mood.Cozy -> t(sv, "Mysigt", "Cozy")
            a.mood == Ask.Mood.Film -> t(sv, "Filmljus", "Film light")
            a.mood == Ask.Mood.Neon -> "Neon"
            a.mood == Ask.Mood.Sunset -> t(sv, "Solnedgång", "Sunset")
            a.mood == Ask.Mood.Night -> t(sv, "Nattljus", "Night light")
            a.mood == Ask.Mood.Bright -> t(sv, "Fullt ljus", "Full light")
            a.level != null -> "${(a.level * 100).roundToInt()} %"
            (a.step ?: 0f) > 0 -> t(sv, "Ljusare", "Brighter")
            (a.step ?: 0f) < 0 -> t(sv, "Mörkare", "Dimmer")
            else -> t(sv, "Tänt", "Lights on")
        }
        return Reply(Glyph.Bulb, title, l.singleOrNull()?.name ?: (if (a.but != null) t(sv, "Överallt utom ${lamps(c, a.but).joinToString { it.name }}", "Everywhere but ${lamps(c, a.but).joinToString { it.name }}") else t(sv, "Överallt", "Everywhere").takeIf { a.where == null }).orEmpty(), undo = { back(c, l) })
    }

    /** Each lamp as it was. */
    private suspend fun back(c: Context, l: List<HomeLight>) { coroutineScope { l.map { x -> async { if (x.on) HomeLights.set(c, x, on = true, brightness = x.brightness) else HomeLights.set(c, x, on = false) } }.awaitAll() } }

    private suspend fun scene(c: Context, k: Ask.SceneKind, profile: String, now: ZonedDateTime, sv: Boolean): Reply {
        val linked = HomeLights.linked(c)
        val l = if (linked) lamps(c, null) else emptyList()
        suspend fun all(on: Boolean, bright: Float?, tone: LightTone?, fade: Int) = coroutineScope { l.map { x -> async { HomeLights.set(c, x, on = on, brightness = bright, tone = tone, fadeMs = fade) } }.awaitAll() }
        return when (k) {
            Ask.SceneKind.FilmNight -> { all(true, 0.08f, LightTone.Warm, 2_500); Reply(Glyph.Popcorn, t(sv, "Filmkväll", "Film night"), if (l.isEmpty()) t(sv, "Vad vill du se?", "What would you like to see?") else t(sv, "Ljuset går ned. Vad vill du se?", "Lights going down. What would you like to see?"), say = t(sv, "Vad vill du se?", "What would you like to see?"), ask = Ask.Suggest(""), undo = { back(c, l) }, act = Act.LightsOut) }
            Ask.SceneKind.GoodNight -> {
                all(false, null, null, 4_000)
                val first = Calendars.on(now.toLocalDate().plusDays(if (now.hour < 4) 0 else 1)).firstOrNull { !it.day && it.from.isAfter(now) }
                val alarm = AssistTimers.all.firstOrNull { it.kind == AssistTimers.Kind.Alarm }
                val detail = listOfNotNull(first?.let { "${AssistWords.clock(it.from)} ${it.title}" }, alarm?.let { t(sv, "Väcker ", "Alarm ") + AssistWords.clock(java.time.Instant.ofEpochMilli(it.at).atZone(now.zone)) }).joinToString("  ·  ")
                later(7_000) { NeonOverlayService.current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) }
                Reply(Glyph.Moon, t(sv, "God natt", "Good night"), detail, say = t(sv, "God natt." + (first?.let { " ${up(AssistWords.clockSaid(it.from, true))} har du ${it.title}." } ?: ""), "Good night." + (first?.let { " You have ${it.title} at ${AssistWords.clockSaid(it.from, false)}." } ?: "")), aloud = true, undo = { back(c, l) }, act = Act.Night)
            }
            Ask.SceneKind.GoodMorning -> {
                all(true, 0.8f, LightTone.Soft, 6_000)
                val w = withTimeoutOrNull(4_000) { withContext(Dispatchers.IO) { HomeWeather.forecast(c) } }
                val day = Calendars.on(now.toLocalDate()).filter { !it.day && it.from.isAfter(now) }
                val sky = w?.let { "${it.now.celsius}° ${sky(it.now.kind, sv)}" }
                val first = day.firstOrNull()
                Reply(Glyph.Sunrise, t(sv, "God morgon", "Good morning"), listOfNotNull(sky, first?.let { "${AssistWords.clock(it.from)} ${it.title}" }).joinToString("  ·  "),
                    say = t(sv, "God morgon.", "Good morning.") + (w?.let { t(sv, " Det är ${AssistWords.number(it.now.celsius, true)} grader och ${sky(it.now.kind, true)}.", " It's ${AssistWords.number(it.now.celsius, false)} degrees and ${sky(it.now.kind, false)}.") } ?: "") +
                        (first?.let { t(sv, " Först har du ${it.title}, ${AssistWords.clockSaid(it.from, true)}.", " First up is ${it.title}, at ${AssistWords.clockSaid(it.from, false)}.") } ?: ""), aloud = true, act = Act.Morning)
            }
        }
    }

    // ── what plays ──

    private fun volume(c: Context, a: Ask.Volume, sv: Boolean): Reply {
        val am = c.getSystemService(AudioManager::class.java)
        val s = AudioManager.STREAM_MUSIC
        val most = am.getStreamMaxVolume(s).coerceAtLeast(1)
        val was = am.getStreamVolume(s)
        when {
            a.mute != null -> am.adjustStreamVolume(s, if (a.mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
            a.to != null -> am.setStreamVolume(s, (a.to / 100f * most).roundToInt().coerceIn(0, most), 0)
            a.step != null -> repeat((kotlin.math.abs(a.step) * most / 20f).roundToInt().coerceAtLeast(1)) { am.adjustStreamVolume(s, if (a.step > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0) }
        }
        val pct = am.getStreamVolume(s) * 100 / most
        return Reply(Glyph.Speaker, if (a.mute == true) t(sv, "Tyst", "Muted") else if (am.isVolumeFixed) t(sv, "Ljudet styrs av TV:n", "The TV has the volume") else "$pct %", undo = { if (a.mute != null) am.adjustStreamVolume(s, if (a.mute) AudioManager.ADJUST_UNMUTE else AudioManager.ADJUST_MUTE, 0) else am.setStreamVolume(s, was, 0) }, brief = true)
    }

    private var hub: NowPlaying? = null
    private val main by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private val lets = Runnable { hub?.stop(); hub = null }
    private suspend fun playing(c: Context): Pair<NowPlaying, com.lumera.app.launcher.Track>? {
        val p = hub ?: NowPlaying(c).also { it.start(); hub = it }
        // (it follows what plays only while it is asked about it)
        main.removeCallbacks(lets)
        main.postDelayed(lets, 30_000L)
        val tr = p.track.value ?: withTimeoutOrNull(700) { p.track.first { it != null } }
        return tr?.let { p to it }
    }

    private fun nothingPlays(sv: Boolean) = Reply(Glyph.Play, t(sv, "Inget spelas just nu", "Nothing is playing"))

    private suspend fun media(c: Context, press: Ask.Press, sv: Boolean): Reply {
        val p = playing(c)
        if (p == null) {
            val am = c.getSystemService(AudioManager::class.java)
            val code = when (press) { Ask.Press.Pause -> KeyEvent.KEYCODE_MEDIA_PAUSE; Ask.Press.Play -> KeyEvent.KEYCODE_MEDIA_PLAY; Ask.Press.Next -> KeyEvent.KEYCODE_MEDIA_NEXT; else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS }
            if (press != Ask.Press.Play && !am.isMusicActive) return nothingPlays(sv)
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        } else when (press) {
            Ask.Press.Pause -> p.first.play(false)
            Ask.Press.Play -> p.first.play(true)
            Ask.Press.Next -> p.first.next()
            Ask.Press.Previous -> p.first.previous()
            Ask.Press.Restart -> p.first.seekTo(0)
        }
        return when (press) {
            Ask.Press.Pause -> Reply(Glyph.Pause, t(sv, "Pausat", "Paused"), brief = true)
            Ask.Press.Play -> Reply(Glyph.Play, t(sv, "Spelar", "Playing"), p?.second?.title.orEmpty(), brief = true)
            Ask.Press.Next -> Reply(Glyph.Next, t(sv, "Nästa", "Next"), brief = true)
            Ask.Press.Previous -> Reply(Glyph.Previous, t(sv, "Förra", "Previous"), brief = true)
            Ask.Press.Restart -> Reply(Glyph.Restart, t(sv, "Från början", "From the start"), brief = true)
        }
    }

    /** When what plays is over. */
    private suspend fun end(c: Context): ZonedDateTime? = playing(c)?.second?.takeIf { it.duration > 0 && it.position >= 0 }?.let { ZonedDateTime.now().plusNanos((it.duration - it.positionNow()).coerceAtLeast(0) * 1_000_000 + 5_000_000_000L) }

    private suspend fun filmEnd(c: Context, now: ZonedDateTime, sv: Boolean): Reply {
        val tr = playing(c)?.second?.takeIf { it.duration > 0 && it.position >= 0 } ?: return nothingPlays(sv)
        val left = (tr.duration - tr.positionNow()).coerceAtLeast(0)
        val end = now.plusNanos(left * 1_000_000)
        val l = AssistWords.length(left.let { if (it > 600_000) it / 60_000 * 60_000 else it }, sv)
        return Reply(Glyph.Hourglass, t(sv, "Slut ${AssistWords.clock(end)}", "Ends ${AssistWords.clock(end)}"), t(sv, "$l kvar", "$l left"), say = t(sv, "$l kvar. Den är slut ${AssistWords.clockSaid(end, true)}.", "$l left. It ends at ${AssistWords.clockSaid(end, false)}."), aloud = true)
    }

    // ── the sky and the day ──

    private fun sky(k: WeatherKind, sv: Boolean): String = when (k.name) {
        "Clear" -> t(sv, "klart", "clear"); "Partly", "PartlyCloudy", "Fair" -> t(sv, "halvklart", "partly cloudy"); "Cloudy", "Overcast", "Clouds" -> t(sv, "mulet", "cloudy"); "Fog" -> t(sv, "dimma", "foggy")
        "Rain", "Drizzle", "Showers" -> t(sv, "regn", "rain"); "Snow" -> t(sv, "snö", "snow"); "Storm", "Thunder" -> t(sv, "åska", "thunder")
        else -> HomeWeather.words(k).lowercase()
    }

    private suspend fun weather(c: Context, day: LocalDate?, now: ZonedDateTime, sv: Boolean): Reply {
        val f = withTimeoutOrNull(6_000) { withContext(Dispatchers.IO) { HomeWeather.forecast(c) } } ?: return Reply(Glyph.Cloud, t(sv, "Inget väder just nu", "No weather right now"), t(sv, "Välj ort i Inställningar", "Choose a place in Settings"))
        val today = now.toLocalDate()
        fun glyph(k: WeatherKind) = when (k.name) { "Clear" -> Glyph.Sun; "Rain", "Drizzle", "Showers" -> Glyph.Rain; "Snow" -> Glyph.Snow; "Storm", "Thunder" -> Glyph.Storm; "Fog" -> Glyph.Fog; else -> Glyph.Cloud }
        /** (what one feels first of it: thunder, then what falls, then the cold, the heat or the wind) */
        fun act(k: WeatherKind, deg: Int, wind: Int = 0) = when (glyph(k)) { Glyph.Storm -> Act.Storm; Glyph.Rain -> Act.Rain; Glyph.Snow -> Act.Snow; else -> if (wind >= 10) Act.Wind else if (deg <= -5) Act.Cold else if (deg >= 27) Act.Hot else if (glyph(k) == Glyph.Sun) Act.Sun else Act.Cloud }
        fun deg(n: Int) = AssistWords.number(n, sv)
        if (day == null || day == today) {
            val wet = f.hours.take(10).firstOrNull { it.wet >= 50 }?.let { java.time.Instant.ofEpochMilli(it.at).atZone(now.zone) }
            val rain = wet?.let { t(sv, "Nederbörd troligt från ${it.hour}", "Likely wet from ${it.hour}:00") } ?: t(sv, "Uppehåll de närmaste timmarna", "Dry for the next hours")
            return Reply(glyph(f.now.kind), "${f.now.celsius}°", "${up(sky(f.now.kind, sv))}  ·  $rain", say = t(sv, "Det är ${deg(f.now.celsius)} grader och ${sky(f.now.kind, true)}. $rain.", "It's ${deg(f.now.celsius)} degrees and ${sky(f.now.kind, false)}. $rain."), aloud = true, act = act(f.now.kind, f.now.celsius, f.wind))
        }
        val d = f.days.firstOrNull { java.time.Instant.ofEpochMilli(it.at).atZone(now.zone).toLocalDate() == day } ?: return Reply(Glyph.Cloud, t(sv, "Så långt fram ser jag inte", "I can’t see that far"))
        val w = AssistWords.day(day, today, sv)
        return Reply(glyph(d.kind), "${d.low}° ${t(sv, "till", "to")} ${d.high}°", "${up(w)}  ·  ${sky(d.kind, sv)}", say = t(sv, "${up(w)} blir det ${sky(d.kind, true)} och upp till ${deg(d.high)} grader.", "${up(w)}: ${sky(d.kind, false)}, up to ${deg(d.high)} degrees."), aloud = true, act = act(d.kind, if (d.high <= 0) d.low else d.high))
    }

    private fun none(c: Context, profile: String, sv: Boolean) = if (Calendars.links(c, profile).isNotEmpty()) null else Reply(Glyph.Calendar, t(sv, "Ingen kalender är kopplad", "No calendar is linked"), t(sv, "Settings › Voice & calendar", "Settings › Voice & calendar"))

    private suspend fun agenda(c: Context, profile: String, day: LocalDate?, days: Int, now: ZonedDateTime, sv: Boolean): Reply {
        unread(c, profile, sv)?.let { return it }
        val d = day ?: now.toLocalDate()
        if (!Calendars.sees(d.plusDays(days - 1L))) return Reply(Glyph.Calendar, t(sv, "Så långt fram ser jag inte", "I can’t see that far"), t(sv, "Jag läser två månader framåt", "I read two months ahead"), act = Act.Lost)
        val all = (0L until days).flatMap { Calendars.on(d.plusDays(it)) }.distinct().filter { it.day || it.to.isAfter(now) }
        if (days > 1) return several(d, days, all, now, sv)
        val w = AssistWords.day(d, now.toLocalDate(), sv)
        if (all.isEmpty()) {
            if (day == null) Calendars.next(now)?.let { e -> return Reply(Glyph.Calendar, t(sv, "Inget mer idag", "Nothing more today"), "${up(AssistWords.day(e.from.toLocalDate(), now.toLocalDate(), sv))} ${AssistWords.clock(e.from)}  ${e.title}", say = t(sv, "Inget mer idag.", "Nothing more today."), aloud = true) }
            return Reply(Glyph.Calendar, t(sv, "Inget ${w.removePrefix("på ")}", "Nothing $w"), t(sv, "Dagen är din", "The day is yours"), say = t(sv, "Du har inget $w.", "You have nothing $w."), aloud = true)
        }
        fun one(e: Event) = (if (e.day) "" else AssistWords.clock(e.from) + " ") + e.title
        fun said(e: Event) = e.title + if (e.day) "" else t(sv, ", ", " at ") + AssistWords.clockSaid(e.from, sv)
        val n = all.size
        return Reply(Glyph.Calendar, if (n == 1) one(all[0]) else up(w) + t(sv, ", $n saker", ", $n things"), if (n == 1) up(w) else all.take(3).joinToString("  ·  ") { one(it) } + if (n > 3) "  +${n - 3}" else "",
            say = t(sv, "${up(w)} har du ", "${up(w)} you have ") + (if (n == 1) said(all[0]) else all.take(3).dropLast(if (n <= 3) 1 else 0).joinToString(", ") { said(it) } + (if (n <= 3) t(sv, " och ", " and ") + said(all.last()) else t(sv, ", och ${AssistWords.number(n - 3, true)} till", ", and ${AssistWords.number(n - 3, false)} more"))) + ".", aloud = true)
    }

    /** Why nothing can be said of the day: no calendar, or none that has answered yet. Null: it knows. An empty day is only said of a calendar that was read. */
    private suspend fun unread(c: Context, profile: String, sv: Boolean): Reply? {
        if (Calendars.knows(profile)) return null
        withContext(Dispatchers.IO) { none(c, profile, sv) }?.let { return it }
        Calendars.refresh(c, profile)
        withTimeoutOrNull(6_000) { while (!Calendars.knows(profile)) delay(120) }
        return if (Calendars.knows(profile)) null else Reply(Glyph.Calendar, t(sv, "Kalendern svarar inte", "The calendar doesn’t answer"), t(sv, "Jag försöker igen strax", "I’ll try again in a moment"), say = t(sv, "Kalendern svarar inte just nu.", "The calendar isn't answering right now."), aloud = true, act = Act.Lost)
    }

    /** A weekend or a week: each thing with its day. */
    private fun several(d: LocalDate, days: Int, all: List<Event>, now: ZonedDateTime, sv: Boolean): Reply {
        val today = now.toLocalDate()
        val w = if (days == 2) t(sv, "i helgen", "this weekend").let { if (d.isAfter(today.plusDays(6))) t(sv, "helgen den ${d.dayOfMonth}", "the weekend of the ${d.dayOfMonth}") else it } else if (d == today) t(sv, "i veckan", "this week") else t(sv, "nästa vecka", "next week")
        if (all.isEmpty()) return Reply(Glyph.Calendar, t(sv, "Inget $w", "Nothing $w"), t(sv, "Dagarna är dina", "The days are yours"), say = t(sv, "Du har inget $w.", "You have nothing $w."), aloud = true)
        fun day(e: Event) = e.from.toLocalDate().let { if (it.isBefore(d)) d else it }
        fun short(e: Event) = day(e).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, if (sv) java.util.Locale("sv") else java.util.Locale.ENGLISH).trimEnd('.')
        fun said(e: Event) = "${AssistWords.day(day(e), today, sv)} ${e.title}" + if (e.day) "" else t(sv, ", ", " at ") + AssistWords.clockSaid(e.from, sv)
        val n = all.size
        return Reply(Glyph.Calendar, up(w) + if (n == 1) "" else t(sv, ", $n saker", ", $n things"), all.take(3).joinToString("  ·  ") { e -> "${short(e)} ${if (e.day) "" else AssistWords.clock(e.from) + " "}${e.title}" } + if (n > 3) "  +${n - 3}" else "",
            say = t(sv, "${up(w)} har du ", "${up(w)} you have ") + all.take(3).joinToString(". ") { said(it) } + (if (n > 3) t(sv, ", och ${AssistWords.number(n - 3, true)} till", ", and ${AssistWords.number(n - 3, false)} more") else "") + ".", aloud = true)
    }

    private suspend fun agendaWhen(c: Context, profile: String, what: String, now: ZonedDateTime, sv: Boolean): Reply {
        // (a reminder of one's own counts as much as a meeting)
        val mine = AssistTimers.all.filter { it.kind != AssistTimers.Kind.Timer && it.label != null }.map { Event("", it.label!!, java.time.Instant.ofEpochMilli(it.at).atZone(now.zone), java.time.Instant.ofEpochMilli(it.at).atZone(now.zone)) }
        if (mine.isEmpty()) unread(c, profile, sv)?.let { return it }
        val come = (Calendars.events + mine).filter { it.from.isAfter(now) }.sortedBy { it.from.toEpochSecond() }
        val meeting = re("^(?:möte|möten|meeting|appointment)$").containsMatchIn(what)
        // ("tandläkaren" is found in "Tandläkare Anna": by any of its words)
        val e = (if (meeting) come.firstOrNull { !it.day } else null) ?: come.firstOrNull { x -> SoundAlike.fit(SoundAlike.name(x.title), SoundAlike.name(what)) > 0.75f || x.title.split(' ').any { w -> w.length > 3 && SoundAlike.fit(SoundAlike.name(w), SoundAlike.name(what)) > 0.8f } }
            ?: return Reply(Glyph.Calendar, t(sv, "Det hittar jag inte", "I can’t find that"), t(sv, "”${up(what)}” står inte de närmaste två månaderna", "“${up(what)}” isn’t in the next two months"), say = t(sv, "Det står inte i kalendern.", "It's not in the calendar."), aloud = true)
        val w = AssistWords.day(e.from.toLocalDate(), now.toLocalDate(), sv)
        val left = java.time.Duration.between(now, e.from).toMillis()
        return Reply(Glyph.Calendar, e.title, "${up(w)}${if (e.day) "" else " " + AssistWords.clock(e.from)}  ·  ${t(sv, "om", "in")} ${AssistWords.short(left)}",
            say = t(sv, "${e.title} är $w${if (e.day) "" else ", " + AssistWords.clockSaid(e.from, true)}." + (if (left < 12 * 3_600_000L) " Om ${AssistWords.length(left, true)}." else ""), "${e.title} is $w${if (e.day) "" else " at " + AssistWords.clockSaid(e.from, false)}." + (if (left < 12 * 3_600_000L) " That's in ${AssistWords.length(left, false)}." else "")), aloud = true)
    }
}
