package com.lumera.app.os

import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * The 4K pass's hooks for the theme, profile and accessibility settings (Neon Tokyo OS), each
 * sent to Home as an extra with no other change, as the CI's other hooks are:
 *
 * - `--es bold on|off`: Bold text.
 * - `--es os_profile_name <name>`: the profile on Home renamed (the wake's greeting by name).
 * - `--es os_profiles two`: a second profile on the box ("Sara"), the first kept on Home.
 * - `--es os_ask_wake on|off`: Who's watching? as the box wakes.
 * - `--es os_daynight on|follow|off`: Day & night (with `--es tide night` for the evening).
 * - `--es os_my_look save:<name>|forget`: what is worn now kept as a look of its own, or every one forgotten.
 * - `--es os_find <word>`: Settings opens on what Find a setting finds for the word (the keys stood in for).
 * - `--es os_today all|default`: every Today card on for the profile on Home (the shots of the
 *   weather, hockey and sky cards), or back to what a new profile shows (none of those on the SK3).
 */
object OsCiHooks {
    private const val TAG = "OsCiHooks"

    /** True when [intent] was one of these (and has been done). */
    fun take(context: Context, intent: Intent): Boolean {
        if (!NeonOs.active) return false
        var took = false
        intent.getStringExtra("bold")?.let {
            OsAccess.setBold(context, it == "on")
            took = true
        }
        val profiles = com.lumera.app.launcher.HomeProfiles.get(context)
        intent.getStringExtra("os_profile_name")?.takeIf { it.isNotBlank() }?.let { name ->
            val id = profiles.active().id
            profiles.edit(id) { it.copy(name = name) }
            Log.i(TAG, "profile on Home named $name")
            took = true
        }
        if (intent.getStringExtra("os_profiles") == "two") {
            val first = profiles.active().id
            if (profiles.profiles.value.size < 2) profiles.add("Sara", profiles.styleForNew())
            profiles.select(first)
            Log.i(TAG, "profiles ${profiles.profiles.value.joinToString { it.name }}")
            took = true
        }
        intent.getStringExtra("os_ask_wake")?.let {
            OsProfilesWake.setAsk(context, it == "on")
            took = true
        }
        // Day & night: "on" (the look for now put on), "follow" (the look for now, where the sun
        // or the CI's held light has turned), "off"
        intent.getStringExtra("os_daynight")?.let {
            val dn = com.lumera.app.launcher.OsDayNight
            when (it) {
                "on" -> { dn.set(context, true, worn = false); dn.follow(context) }
                "off" -> dn.set(context, false)
                else -> dn.follow(context)
            }
            took = true
        }
        intent.getStringExtra("os_my_look")?.let {
            val mine = com.lumera.app.launcher.OsMyLooks
            mine.load(context)
            if (it.startsWith("save:")) {
                val profiles = com.lumera.app.launcher.HomeProfiles.get(context.applicationContext)
                val p = profiles.active()
                mine.save(context, it.removePrefix("save:"), p, com.lumera.app.launcher.wornThemeKey(p))
            } else mine.list.forEach { s -> mine.forget(context, s.key) }
            took = true
        }
        intent.getStringExtra("os_today")?.let {
            val id = profiles.active().id
            val today = com.lumera.app.launcher.HomeToday
            if (it == "all") today.set(context, id, com.lumera.app.launcher.TodayCard.entries.toSet()) else today.reset(context, id)
            // (the box's widgets start over from the cards just chosen)
            if (NeonOs.box) com.lumera.app.launcher.HomeBoard.reset(context, id)
            Log.i(TAG, "today cards ${today.cards(context, id).joinToString()}")
            took = true
        }
        // `os_board <what>`: a board of widgets for the shots (HomeBoard.staged), `default` for a new
        // one's as the evening has it, `morning` as the morning has it, `week`, `lived`, `mail` with a note for whoever is on Home
        // `os_sea film`: Home as it is just after a film (the sea keeps its colours a moment)
        if (intent.getStringExtra("os_sea") == "film") com.lumera.app.launcher.glass.DeepBlueTide.afterFilm(com.lumera.app.ui.player.os.OsFilmColours.made(5))
        intent.getStringExtra("os_board")?.let {
            val board = com.lumera.app.launcher.HomeBoard
            val id = profiles.active().id
            board.demo = it !in setOf("default", "morning")
            board.asMorning = it == "morning"
            com.lumera.app.launcher.HomeNote.demoMail = it == "mail"
            board.staged(it)?.let { s -> board.set(context, id, s) } ?: board.reset(context, id)
            // (`lived`: a box that has been used for a week, and the board that makes)
            if (it == "lived") {
                val week = com.lumera.app.launcher.HomeWeek
                week.stage(context, id, com.lumera.app.launcher.BoardSamples.week(com.lumera.app.launcher.WeekRules.day(System.currentTimeMillis())))
                board.settle(context, id)
                board.changed()
            }
            // (an evening whatever the clock says: to bed in a little over three hours)
            if (it == "evening") java.util.Calendar.getInstance().let { c -> board.setBed(context, id, ((c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE) + 200) / 15 * 15) % (24 * 60)) }
            Log.i(TAG, "board $it: ${board.get(context, id).items.joinToString { i -> "${i.id} ${i.size}" }}")
            took = true
        }
        // `os_sleep 42`: the sleep timer, as the Control Center sets it (0: off), `42/90` as it stands
        // when it was 90 minutes long from the start
        intent.getStringExtra("os_sleep")?.split('/')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.isNotEmpty() }?.let { (it + 0).let { m -> m[0] to m[1] } }?.let { (left, whole) ->
            Log.i(TAG, "sleep in $left: ${com.lumera.app.overlay.NeonOverlayService.sleepIn(left)}")
            if (left > 0 && whole > left) com.lumera.app.launcher.SleepTide.began(whole)
            took = true
        }
        intent.getStringExtra("os_find")?.takeIf { it.isNotBlank() }?.let {
            com.lumera.app.launcher.OsSetFind.ask = it
            took = true
        }
        return took
    }
}
