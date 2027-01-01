package com.lumera.app.assist

import android.content.Context
import androidx.compose.ui.graphics.asImageBitmap
import com.lumera.app.launcher.HomeProfiles
import java.time.ZonedDateTime

/** Made-up things for the pictures and the tests: no calendar, no name here is anyone's. */
internal object AssistDemo {
    /** [what]: "timer 540 600 ägg", "ring 2 pizza", "day", "listen Jag vill se", "off". */
    fun show(c: Context, what: String) {
        val w = what.split(' ')
        val now = System.currentTimeMillis()
        when (w[0]) {
            "timer" -> { val left = w[1].toLong() * 1000; val all = w[2].toLong() * 1000; AssistTimers.add(c, AssistTimers.Kind.Timer, w.getOrNull(3), now + left, true, now = now + left - all) }
            "ring" -> AssistTimers.add(c, AssistTimers.Kind.Timer, w.getOrNull(2), now + w[1].toLong() * 1000, true)
            "listen" -> Assist.pretendListening(w.drop(1).joinToString(" "))
            "fetch" -> Assist.pretendFetching(w[1].toFloat())
            "day" -> Calendars.pretend(day(ZonedDateTime.now(), w.getOrNull(1)?.toLongOrNull() ?: 12L), HomeProfiles.get(c).active().id)
            "do" -> Act.entries.firstOrNull { it.name.equals(w[1], true) }?.let { a -> SAYS[a].let { x -> Assist.show(Reply(com.lumera.app.launcher.Glyph.Sparkle, x?.first ?: "Hej", x?.second.orEmpty(), act = a, n = 5)) } }
            // (a journey, stopped so many seconds in: "trip film 0.42"; "trip over")
            "trip" -> if (w[1] == "over") Trips.pretendOver() else Trips.pretend(c, TripKind.entries.first { it.name.equals(w[1], true) }, w[2].toFloat()) {
                android.graphics.BitmapFactory.decodeResource(c.resources, com.lumera.app.R.drawable.home_style_dusk)?.let { b -> Trips.of(b.asImageBitmap()) } }
            "pc" -> PcLink.pretend(w.getOrNull(1))
            "voice" -> { AssistPrefs.setVoice(c, HomeProfiles.get(c).active().id, AssistVoice.of(w[1])); Island.voice = AssistVoice.of(w[1]) }
            "off" -> { AssistTimers.take(c, AssistTimers.all.map { it.id }); Assist.close() }
        }
    }

    private val SAYS = mapOf(
        Act.Party to ("Gott nytt år!" to ""), Act.Film to ("Filmkväll" to "Ljuset går ned"), Act.Done to ("Klart!" to ""), Act.Sorry to ("Det gick inte" to ""), Act.Rain to ("8°" to "Regn hela kvällen"), Act.Hello to ("Hej!" to "Vad hittar vi på?"), Act.Dance to ("Nu kör vi!" to ""),
        Act.LightsOut to ("Släckt i vardagsrummet" to ""), Act.LightsOn to ("Tänt i vardagsrummet" to ""), Act.Love to ("Kul att du älskade den" to "Interstellar"), Act.Snow to ("Snö, −3°" to "Kiruna i morgon"),
        Act.Dice to ("En femma" to ""), Act.Nod to ("Okej" to ""), Act.Coin to ("Krona" to ""), Act.Night to ("God natt" to ""), Act.Sun to ("Sol, 21°" to "I morgon")
    )

    /** A day somebody could have: [soon] minutes to the first thing. */
    fun day(now: ZonedDateTime, soon: Long): List<Event> {
        fun at(days: Long, h: Int, m: Int) = now.toLocalDate().plusDays(days).atTime(h, m).atZone(now.zone)
        fun e(t: String, from: ZonedDateTime, min: Long = 60, day: Boolean = false) = Event(t + from, t, from, from.plusMinutes(min), day)
        val first = now.plusMinutes(soon)
        return listOf(
            e("Planeringsmöte", first, 30), e("Tandläkare", at(1, 9, 30), 45), e("Lunch med Sam", at(1, 12, 0)), e("Träning", at(1, 18, 30), 75),
            e("Demo för kunden", at(2, 10, 0)), e("Semester", at(4, 0, 0), 3 * 1440, day = true), e("Bilbesiktning", at(5, 7, 45), 20), e("Middag hos Kim", at(6, 18, 0), 180)
        ).sortedBy { it.from.toEpochSecond() }
    }
}
