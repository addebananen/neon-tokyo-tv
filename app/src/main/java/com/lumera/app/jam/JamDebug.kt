package com.lumera.app.jam

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * From a PC or the CI (DUMP-protected, so only ADB's shell can send it):
 * `adb shell am broadcast -a com.neontokyo.os.JAM --es jam sim|guitar-sim|notes|stop|panel|close`
 * `--es mode bass:3|guitar:7` picks an instrument's mode, `--es page main|amp|output` with
 * `--ei focus N` puts a page and a line in focus, `--es problem feedback|clipping|nocard|off`
 * shows a warning, `--es banner card|unplugged` a banner.
 */
internal object JamDebug {
    const val ACTION = "com.neontokyo.os.JAM"
    private val main = Handler(Looper.getMainLooper())

    fun register(c: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                main.post { handle(c, intent) }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(c, receiver, IntentFilter(ACTION), "android.permission.DUMP", main, ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { Log.w("JamDebug", "receiver", it) }
    }

    private fun handle(c: Context, intent: Intent) {
        Log.i("JamDebug", "asked: ${intent.extras?.keySet()?.joinToString { "$it=${intent.extras?.get(it)}" }}")
        if (intent.hasExtra("bannerhold")) JamWidgets.ciHoldMs = intent.getIntExtra("bannerhold", 0).toLong().coerceIn(0L, 30_000L)
        intent.getStringExtra("mode")?.let { m ->
            val parts = m.split(':')
            Jam.pickInstrument(parts[0] == "guitar")
            parts.getOrNull(1)?.toIntOrNull()?.let { Jam.pickMode(it - 1) }
        }
        // the player's own bass or guitar: `--es axe bass:sunburst,0,rosewood,5` (finish, body, board, strings)
        intent.getStringExtra("axe")?.let { a ->
            val v = a.substringAfter(':').split(',')
            val g = a.startsWith("guitar")
            val was = MyAxe.of(g)
            MyAxe.set(g, Axe(
                AxeFinish.values().firstOrNull { it.id == v.getOrNull(0) } ?: was.finish,
                v.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 2) ?: was.shape,
                AxeBoard.values().firstOrNull { it.id == v.getOrNull(2) } ?: was.board,
                v.getOrNull(3)?.toIntOrNull()?.takeIf { it in MyAxe.counts(g) } ?: was.strings,
                AxeTune.values().firstOrNull { it.id == v.getOrNull(4) } ?: was.tune,
            ))
        }
        intent.getIntExtra("played", -1).takeIf { it >= 0 }?.let { MyAxe.debugPlayed(false, it.toLong(), System.currentTimeMillis() - 23L * 86_400_000L); if (it > 0) MyAxe.debugWorn(false) }
        // the strings on the bass: `--ei strung 30` played that many hours (0: a new set)
        intent.getIntExtra("strung", -1).takeIf { it >= 0 }?.let { MyAxe.debugSet(false, it) }
        // the note the bass was left on: `--es left 38:1` (MIDI note, days ago; 0 days: just now)
        intent.getStringExtra("left")?.split(':')?.let { v -> MyAxe.debugLeft(false, v[0].toIntOrNull() ?: 38, v.getOrNull(1)?.toIntOrNull() ?: 1) }
        // that note dying away on Home now: `--es echo 38`; `38:on` swings on until `38:off`
        intent.getStringExtra("echo")?.let { v -> JamEcho.posed = if (v.endsWith(":on")) 0.7f else 0f; v.substringBefore(':').toIntOrNull()?.let { JamEcho.ring(false, it) } }
        // an open string chooses: `--es ring on` (also from the demo bass), `--es ring 0:0.6` held on its way
        intent.getStringExtra("ring")?.let { v ->
            val r = com.lumera.app.dojo.LetRing
            if (v == "on") { r.pose(-1, 0f); r.shown = true } else if (v == "off") { r.pose(-1, 0f); r.shown = false }
            else if (v.startsWith("note:")) Jam.testNote(v.removePrefix("note:").toFloatOrNull() ?: 28f, Jam.frame() + 9_600L)
            else r.pose(v.substringBefore(':').toIntOrNull() ?: 0, v.substringAfter(':').toFloatOrNull() ?: 0.6f)
        }
        // Bass Dojo's progress for the CI's pictures: `--es dojo "fresh;xp:240;stars:notes:0:3,...;saves"`
        intent.getStringExtra("dojo")?.let { com.lumera.app.dojo.DojoProgress.debug(c, it) }
        when (intent.getStringExtra("jam")) {
            "sim" -> Jam.startSim(c, 1)
            "guitar-sim" -> { Jam.pickInstrument(true); Jam.startSim(c, 2) }
            "notes" -> Jam.startSim(c, 3)
            "stop" -> Jam.stop("asked over ADB")
            "waking" -> Jam.wakeForPictures()
            "allow" -> JamAllowActivity.look(c)
            "start" -> Jam.start(c, "asked over ADB")
            "panel" -> JamPanel.open(c)
            "close" -> JamPanel.close()
        }
        // whether the engine's click is on, for the test that a groove left is silent
        if (intent.getStringExtra("ask") == "click") Log.i("JamDebug", "click ${if (Jam.on(JamP.METRO_ON)) "on" else "off"}")
        // the panel's own keys, as the remote sends them (adb's never pass the overlay's filter):
        // `--es key DPAD_CENTER` a press, `--es keydown` held, `--es keyheld` held on (its repeat), `--es keyup` let go
        for ((name, down, up) in listOf(Triple("key", true, true), Triple("keydown", true, false), Triple("keyheld", true, false), Triple("keyup", false, true))) {
            val code = KeyEvent.keyCodeFromString("KEYCODE_" + (intent.getStringExtra(name) ?: continue))
            if (code == KeyEvent.KEYCODE_UNKNOWN) continue
            val t = SystemClock.uptimeMillis()
            if (down) JamPanel.onKey(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, if (name == "keyheld") 1 else 0))
            if (up) JamPanel.onKey(KeyEvent(t, t + 60, KeyEvent.ACTION_UP, code, 0))
        }
        // Bass Dojo's card in Home's Today row, as its player adds it
        intent.getStringExtra("dojocard")?.let { on ->
            val id = com.lumera.app.launcher.HomeProfiles.get(c).active().id
            val had = com.lumera.app.launcher.HomeToday.added(c, id)
            com.lumera.app.launcher.HomeToday.setAdded(c, id, if (on == "on") had + "dojo" else had - "dojo")
        }
        intent.getStringExtra("page")?.let { p ->
            val page = when (p) { "board" -> JamPage.Board; "amp" -> JamPage.Amp; "output" -> JamPage.Output; "axe" -> JamPage.Axe; else -> JamPage.Main }
            JamPanel.show(page, intent.getIntExtra("focus", if (page == JamPage.Main) JamRow.Modes.ordinal else 0))
        }
        // the song's chords: `--es song demo` plays the demo song (C Am F G) into their ear, `off` stops it
        when (intent.getStringExtra("song")) {
            "demo" -> JamSong.demoSong(true)
            "off" -> { JamSong.demoSong(false); JamSongHud.overPages = false }
            // (the emulator plays no video: the corner card is shot over YouTube's pages)
            "pages" -> JamSongHud.overPages = true
        }
        // the drummer: `--es drummer on|off`, `waits` asked for and held before his first note
        intent.getStringExtra("drummer")?.let { v ->
            Drummer.posed = if (v == "waits") DrumLook(DrumMood.Waiting) else null
            Drummer.ask(v != "off")
        }
        // the roots under the resting record: `--es roots play`, the demo bass (`--es jam notes`) plays each one
        intent.getStringExtra("roots")?.let { JamRoots.selfPlay = it == "play" }
        // how much of the neck's help has gone, held for a picture: `--ei help 2`, -1 as it is
        intent.getStringExtra("lead")?.let { l -> Lead.entries.firstOrNull { it.name.equals(l, true) }?.let { TheirBass.pick(it) } }
        if (intent.hasExtra("help")) JamRoots.posed = intent.getIntExtra("help", -1).coerceIn(-1, 3)
        // the songs played along to: `--es songs "id~title~artist~minutes~clean rounds~0:0,9:1,5:0,7:0~0,7|…"`
        // (the chords, then the roots that sit), or `none`
        intent.getStringExtra("songs")?.let { v ->
            JamSongs.debug(v.split('|').mapIndexedNotNull { i, line ->
                val b = line.split('~').takeIf { it.size >= 7 } ?: return@mapIndexedNotNull null
                JamTune(b[0], b[1], b[2], "https://i.ytimg.com/vi/${b[0]}/hq720.jpg", (b[3].toLongOrNull() ?: 0L) * 60_000L, System.currentTimeMillis() - i * 86_400_000L, 12, b[4].toIntOrNull() ?: 0,
                    b[5].split(',').mapNotNull { c -> c.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { it[0] to it[1] } },
                    b[6].split(',').mapNotNull { it.toIntOrNull() }.associateWith { 18 to 20 })
            })
        }
        // the player's knock: `--es knock "dojo:28:0,31:300,33:620"` (what it does, its notes and their ms),
        // `again:28:0,…` its first take, asked for once more, `learn` asks for one, `learn:28:0,31:300` with what was played of it, `play` plays it on the demo bass
        intent.getStringExtra("knock")?.let { v ->
            val line = v.substringAfter(':', "")
            when {
                v == "play" -> JamKnock.knock?.notes?.forEach { Jam.testNote((it.midi - MyAxe.down(Jam.guitar)).toFloat(), Jam.frame() + 96_000L + (it.at * Jam.sampleRate()).toLong()) }
                v.startsWith("again") -> JamKnock.debug(KnockFor.Dojo, null, emptyList(), line)
                v.startsWith("learn") -> JamKnock.debug(KnockFor.Dojo, null, line.split(',').mapNotNull { p -> p.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 }?.let { Knock.Note(it[0], it[1] / 1000f) } })
                else -> JamKnock.debug(KnockFor.values().firstOrNull { it.id == v.substringBefore(':') } ?: KnockFor.Off, line)
            }
        }
        when (intent.getStringExtra("chords")) {
            "on" -> JamSong.setChords(true)
            "off" -> JamSong.setChords(false)
        }
        intent.getStringExtra("problem")?.let { p ->
            Jam.problem = when (p) {
                "feedback" -> JamProblem.Feedback
                "clipping" -> JamProblem.Clipping
                "nocard" -> JamProblem.NoCard
                "unplugged" -> JamProblem.Unplugged
                else -> null
            }
            JamWidgets.publish()
        }
        when (intent.getStringExtra("banner")) {
            "card" -> JamWidgets.banner("Sound card connected", "Bass is live · Warm")
            "unplugged" -> JamWidgets.banner(JamProblem.Unplugged.title, "Bass stopped · YouTube plays as before")
        }
        if (intent.hasExtra("level")) Jam.setLevel(intent.getFloatExtra("level", 0f))
    }
}
