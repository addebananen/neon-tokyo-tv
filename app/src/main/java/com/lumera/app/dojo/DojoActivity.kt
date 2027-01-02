package com.lumera.app.dojo

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import com.lumera.app.jam.Jam
import com.lumera.app.os.OsSounds

/** Where the Dojo is, and what the remote moves. */
internal object DojoNav {
    sealed class Screen {
        data object Home : Screen()
        data class Levels(val skill: Skill) : Screen()
        data class Play(val lesson: Lesson) : Screen()
        data class Tune(val tuner: Tuner) : Screen()
        data class Sync(val test: DojoSync) : Screen()
        /** The player's own bass, and what it can wear. */
        data object Bass : Screen()
        /** The other player: the player, the day before. */
        data class Other(val duet: Duet) : Screen()
        /** The songs they have played along to. */
        data object Songs : Screen()
    }

    var screen by mutableStateOf<Screen>(Screen.Home)
    /** The home's focus: a skill's index, or [CONTINUE] (the card over them, where the Dojo opens). */
    var homeFocus by mutableIntStateOf(-1)
    /** The skill in focus before Up went to Continue: Down comes back to it. */
    var homeLast = 1
    /** The door that was gone up to from there. */
    var homeDoor = CONTINUE
    const val CONTINUE = -1
    /** The player's own bass, at the head of the page. */
    const val BASS = -2
    /** The other player, beside it. */
    const val OTHER = -3
    /** The player's own songs, between the two. */
    const val SONGS = -4
    /** The doors at the head of the page, as they stand. */
    fun doors() = if (DojoProgress.continueAt() != null) listOf(CONTINUE, SONGS, OTHER) else listOf(SONGS, OTHER)
    val axe = com.lumera.app.jam.AxeEditor(strung = { DojoSound.strum() }, knocks = true) { OsSounds.play(it, claim = true) }
    var levelFocus by mutableIntStateOf(0)
    var resultFocus by mutableIntStateOf(0)

    /** OK held down on what has the focus. */
    val give = com.lumera.app.jam.JamPress()

    /** The remote's last press (uptime). */
    var keyAt = 0L
    /** The other player's place among what the strings choose on the Dojo's home. */
    val OTHER_STRING: Int get() = if (DojoProgress.continueAt() != null) 2 else 1
    val SONGS_STRING: Int get() = OTHER_STRING - 1
    /** The note the bass was left on another day, and how many days ago, while it is given back. */
    var left by mutableStateOf<Pair<Int, Int>?>(null)
    /** The bass sound just picked with a number key, and when: said briefly at the bottom. */
    var tone by mutableStateOf<Pair<String, Long>?>(null)

    /** The result's buttons: the next level when this one is cleared, again, the levels. */
    fun resultChoices(lesson: Lesson, r: DojoProgress.Result): List<Pair<String, () -> Unit>> {
        val out = ArrayList<Pair<String, () -> Unit>>()
        val again = { DojoActivity.current?.play(lesson.skill, lesson.index); Unit }
        val levels = "Levels" to { levelFocus = lesson.index; screen = Screen.Levels(lesson.skill) }
        // after practice: the level itself once it sat, else the same practice again
        lesson.drill?.let { d ->
            val level = "Play the level" to again
            val more = (lesson.nextDrill?.takeIf { lesson is GrooveLesson } ?: d).let { n -> (if (n === d) "Once more" else n.name) to { DojoActivity.current?.practise(lesson, n); Unit } }
            return (if (r.stars >= 2) listOf(level, more) else listOf(more, level)) + levels
        }
        val practise = lesson.nextDrill?.let { d -> d.name to { DojoActivity.current?.practise(lesson, d); Unit } }
        val nextOpen = lesson.index + 1 < lesson.skill.levels.size && DojoProgress.levelOpen(lesson.skill, lesson.index + 1)
        if (r.stars > 0 && nextOpen) out += "Next: ${lesson.skill.levels[lesson.index + 1].name}" to { DojoActivity.current?.play(lesson.skill, lesson.index + 1) }
        // (what went wrong, a press away: a line of words said it, and left the player to it)
        if (practise != null) out += practise
        out += "Again" to again
        out += levels
        return out
    }
}

/**
 * Bass Dojo, Neon Tokyo OS's bass practice app (its own app and task): Winter arc's bass branch
 * grown into lessons played on a real bass through the sound card, heard by the bass mode's
 * engine (note starts to the millisecond, pitch from its tuner), with stars, combos, XP and belts.
 * With no sound card, every lesson plays itself as a demo.
 */
class DojoActivity : ComponentActivity() {
    private var startedSim = false
    private var wasGuitar = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!com.lumera.app.os.NeonOs.box) { finish(); return }
        current = this
        com.lumera.app.jam.JamWidgets.ownFlash = true
        com.lumera.app.os.NeonOs.fullScreen(this)
        Jam.init(this)
        DojoProgress.init(this)
        if (Jam.cardIn && !Jam.live) Jam.start(this, "Bass Dojo")
        // (a fresh Dojo opens home with Continue in focus: one press and the next lesson plays)
        if (savedInstanceState == null) {
            (DojoNav.screen as? DojoNav.Screen.Play)?.lesson?.stop()
            (DojoNav.screen as? DojoNav.Screen.Sync)?.test?.stop()
            (DojoNav.screen as? DojoNav.Screen.Other)?.duet?.stop()
            DojoNav.screen = DojoNav.Screen.Home
            DojoNav.homeFocus = DojoNav.CONTINUE
        }
        Thread({ OtherPlayer.load(applicationContext) }, "NeonOther").start()
        if (savedInstanceState == null) DojoNav.left = com.lumera.app.jam.MyAxe.leftOn(false)?.also { main.postDelayed(givesBack, 900L) }
        handle(intent)
        setContent { DojoRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        Jam.watching++
        DojoProgress.init(this)
        // (1 to 9 and 0 pick the bass's sound here, not the box's shortcuts)
        com.lumera.app.overlay.OwnDigits.take(digits)
    }

    private val digits: () -> Boolean = { true }

    override fun onPause() {
        super.onPause()
        com.lumera.app.overlay.OwnDigits.let(digits)
        Jam.watching = (Jam.watching - 1).coerceAtLeast(0)
        // a lesson stops where it is (its click too) when the Dojo is left
        (DojoNav.screen as? DojoNav.Screen.Play)?.lesson?.let { if (!it.done) { it.stop(); DojoNav.screen = DojoNav.Screen.Levels(it.skill) } }
        (DojoNav.screen as? DojoNav.Screen.Sync)?.test?.let { if (it.doneAt == 0L) { it.stop(); DojoNav.screen = DojoNav.Screen.Home } }
        (DojoNav.screen as? DojoNav.Screen.Other)?.duet?.let { if (it.phase == Duet.Phase.Play) it.leave() }
    }

    override fun onStart() {
        super.onStart()
        // (the Dojo says a picked sound itself, at the bottom, from the moment it is on the
        // screen: also while it is only paused, an intent arriving, the demo starting under it)
        com.lumera.app.jam.JamWidgets.ownFlash = true
        DojoSound.init(this)
        // the Dojo is a bass school: the bass mode's bass sounds while it is open (the guitar
        // comes back when it is left)
        wasGuitar = Jam.guitar
        Jam.pickInstrument(false)
    }

    /** The day's first sight of the bass: the note it was left on rings once more, softly (once its sounds are decoded). */
    private val givesBack: Runnable = object : Runnable {
        private var tries = 0
        override fun run() {
            val l = DojoNav.left ?: return
            if (DojoNav.screen !is DojoNav.Screen.Home || current !== this@DojoActivity) { DojoNav.left = null; return }
            if (!DojoSound.loaded && tries++ < 25) { main.postDelayed(this, 200L); return }
            com.lumera.app.jam.JamEcho.ring(false, l.first)
            // (not into music that plays, nor over the bass itself)
            val music = (getSystemService(AUDIO_SERVICE) as? android.media.AudioManager)?.isMusicActive == true
            if (!music && com.lumera.app.jam.MyAxe.lastWithin(false, 2_000L) < 0) DojoSound.note("bass", Theory.written(l.first), 0.45f)
            Log.i(TAG, "left on ${l.first} ${l.second} days ago")
            main.postDelayed({ DojoNav.left = null }, 6_500L)
        }
    }

    /**
     * Out of sight (Home, another app): the mixer and the demo bass stop (the Control Center
     * would otherwise say "Live · demo" over Home); a tuner or a sync test left goes back home.
     */
    override fun onStop() {
        super.onStop()
        if (current !== this) return
        main.removeCallbacks(givesBack)
        DojoNav.left = null
        // (the last note played goes on dying away on the Dojo's tile)
        com.lumera.app.jam.JamEcho.ring(false, com.lumera.app.jam.MyAxe.lastWithin(false, 60_000L))
        com.lumera.app.jam.JamWidgets.ownFlash = false
        com.lumera.app.jam.JamKnock.leave()
        DojoSound.release()
        if (wasGuitar) { Jam.pickInstrument(true); wasGuitar = false }
        if (startedSim && Jam.simulated) Jam.stop("Bass Dojo left")
        startedSim = false
        when (DojoNav.screen) {
            is DojoNav.Screen.Tune, is DojoNav.Screen.Sync, is DojoNav.Screen.Other -> DojoNav.screen = DojoNav.Screen.Home
            else -> {}
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (current === this) current = null
        if (startedSim && Jam.simulated) Jam.stop("Bass Dojo closed")
        // (closed for good: its recorded notes, decoded in memory, go with it)
        if (isFinishing && current == null) DojoSound.forget()
    }

    /**
     * Where to open (the CI's pictures): `--es open home|levels|lesson|tuner --es skill <id>
     * --ei level <n> --ei focus <n>`. Only places: progress is set through the bass mode's
     * DUMP-protected debug broadcast (`--es dojo ...`), never by an intent any app could send.
     */
    private fun handle(i: Intent?) {
        i ?: return
        val skill = i.getStringExtra("skill")?.let { id -> DojoData.SKILLS.firstOrNull { it.id == id } }
        if (i.hasExtra("focus")) DojoNav.homeFocus = i.getIntExtra("focus", 1).coerceIn(DojoNav.SONGS, DojoData.SKILLS.size - 1)
        when (i.getStringExtra("open")) {
            "home" -> DojoNav.screen = DojoNav.Screen.Home
            // (the activity is exported: a level that isn't there is ignored, never a crash)
            "levels" -> if (skill != null && skill.levels.isNotEmpty()) {
                DojoNav.levelFocus = i.getIntExtra("level", 0).coerceIn(0, skill.levels.size - 1)
                DojoNav.screen = DojoNav.Screen.Levels(skill)
            }
            "lesson" -> if (skill != null && i.getIntExtra("level", 0) in skill.levels.indices) play(skill, i.getIntExtra("level", 0))
            "tuner" -> tune()
            "sync" -> sync()
            "other" -> other()
            "songs" -> { DojoSongs.at = i.getIntExtra("level", 0).coerceAtLeast(0); DojoNav.screen = DojoNav.Screen.Songs }
            "bass" -> { DojoNav.axe.begin(); DojoNav.screen = DojoNav.Screen.Bass }
        }
    }

    /** Starts a level: on the bass if a sound card plays, else as a demo on the engine's own clock. */
    internal fun play(skill: Skill, level: Int, drill: Lesson.Drill? = null) {
        (DojoNav.screen as? DojoNav.Screen.Play)?.lesson?.stop()
        // (the demo of a lesson left part way would play on into this one: judged as wrong notes)
        Jam.testClear()
        val demo = demoInput()
        val lesson: Lesson = when (skill.levels[level].game) {
            is Game.Groove, is Game.Roots -> GrooveLesson(skill, level, demo, drill)
            else -> NoteLesson(skill, level, demo, drill)
        }
        DojoNav.resultFocus = 0
        DojoNav.screen = DojoNav.Screen.Play(lesson)
        Log.i(TAG, "play ${skill.id} ${level + 1}${drill?.let { ": ${it.name}" } ?: ""}${if (demo) " (demo)" else ""}")
    }

    /** What a run said to practise, played. */
    internal fun practise(after: Lesson, drill: Lesson.Drill) = play(after.skill, after.index, drill)

    fun tune() {
        (DojoNav.screen as? DojoNav.Screen.Sync)?.test?.stop()
        Jam.testClear()
        DojoNav.screen = DojoNav.Screen.Tune(Tuner(demoInput()))
    }

    /** Play in sync: eight clicks to pluck on, the delay of the output measured. */
    fun sync() {
        (DojoNav.screen as? DojoNav.Screen.Sync)?.test?.stop()
        Jam.testClear()
        DojoNav.screen = DojoNav.Screen.Sync(DojoSync(demoInput()))
        Log.i(TAG, "sync")
    }

    /** The player's own songs, the latest in front. */
    fun songs() { DojoSongs.front = null; DojoSongs.low = false; DojoSongs.gone = null; DojoNav.screen = DojoNav.Screen.Songs }

    private fun bassDone() { com.lumera.app.jam.JamKnock.leave(); com.lumera.app.jam.MyAxe.keepSet(); DojoNav.homeFocus = DojoNav.BASS; DojoNav.screen = DojoNav.Screen.Home }

    /** The other player's page. */
    fun other() {
        (DojoNav.screen as? DojoNav.Screen.Other)?.duet?.stop()
        Jam.testClear()
        DojoNav.screen = DojoNav.Screen.Other(Duet(demoInput()))
        Log.i(TAG, "other player")
    }

    /** Whether the lessons play themselves: no sound card live. Starts the engine's own clock then. */
    private fun demoInput(): Boolean {
        // a sound card in (its engine may still be starting): the bass plays the lessons
        // (and is started for them where it had stopped: after its half hour's rest a groove
        // waited for a bass that nobody started, the speed critic, round 24)
        // (not without leave to hear it: the question would close the lesson it is asked for)
        if (Jam.cardIn && !Jam.live && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) Jam.start(this, "a lesson")
        if (Jam.cardIn || (Jam.live && !Jam.simulated)) return false
        // (the demo bass plays the notes the lesson asks: the test source on queued notes)
        Jam.startSim(this, 3)
        startedSim = true
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        com.lumera.app.os.OneBack.begins(this, event)
        com.lumera.app.os.OsAnswer.key(event)
        val ok = event.keyCode in oks
        if (ok && event.action == KeyEvent.ACTION_UP) {
            DojoNav.give.release()
            // (a press of OK is done with the bass; held, a new set of strings goes on it)
            if (DojoNav.screen is DojoNav.Screen.Bass && DojoNav.axe.okUp(false)) { bassDone(); snd(OsSounds.Kind.Select) }
            // (and a song is put on as it is let go: held, it is taken out)
            if (DojoNav.screen is DojoNav.Screen.Songs && DojoSongs.okUp()) { snd(OsSounds.Kind.Select); DojoSongs.ok(this) }
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            val from = DojoNav.screen
            DojoNav.keyAt = android.os.SystemClock.uptimeMillis()
            if (ok && event.repeatCount == 0) DojoNav.give.press()
            val used = onKey(event.keyCode, event.repeatCount)
            // (another page is the press's answer: nothing on it was pressed)
            if (DojoNav.screen !== from) DojoNav.give.drop()
            if (used) return true
        }
        if (event.action == KeyEvent.ACTION_UP && event.keyCode in taken) return true
        return super.dispatchKeyEvent(event)
    }

    private val oks = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

    private val taken = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
    )

    private fun snd(k: OsSounds.Kind) = OsSounds.play(k, claim = true)

    private fun onKey(code: Int, repeat: Int): Boolean {
        // number keys: the bass sound, anywhere in the Dojo
        val digit = when (code) {
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_1
            KeyEvent.KEYCODE_0 -> 9
            else -> -1
        }
        if (digit >= 0) {
            if (digit in Jam.modes.indices) {
                Jam.pickMode(digit)
                val key = if (digit == 9) "0" else "${digit + 1}"
                DojoNav.tone = "${Jam.current?.name ?: "Sound"} · $key of ${Jam.modes.size}" to android.os.SystemClock.uptimeMillis()
            }
            return true
        }
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        when (val s = DojoNav.screen) {
            is DojoNav.Screen.Home -> {
                val n = DojoData.SKILLS.size
                val f = DojoNav.homeFocus
                val go = DojoProgress.continueAt()
                // the player's own bass, at the head of the page
                if (f == DojoNav.BASS) {
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> { DojoNav.homeFocus = DojoNav.doors()[0]; snd(OsSounds.Kind.Move); return true }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { snd(OsSounds.Kind.Edge); return true }
                    }
                    if (ok && repeat == 0) { DojoNav.axe.begin(); DojoNav.screen = DojoNav.Screen.Bass; snd(OsSounds.Kind.Select); return true }
                    return false
                }
                // the doors over the skills: Continue, the songs, the other player (Down goes back to the
                // skill it came from)
                if (f < 0) {
                    val doors = DojoNav.doors()
                    val at = doors.indexOf(f)
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            val to = doors.getOrNull(at + if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)
                            if (to != null) DojoNav.homeFocus = to
                            snd(if (to != null) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                            return true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> { DojoNav.homeFocus = DojoNav.BASS; snd(OsSounds.Kind.Move); return true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            // (back to where Up came from; from another door, to what lies under it)
                            DojoNav.homeFocus = (if (f == DojoNav.homeDoor) DojoNav.homeLast else when (f) { DojoNav.SONGS -> 3; DojoNav.OTHER -> 5; else -> 1 }).coerceIn(0, n - 1); snd(OsSounds.Kind.Move); return true }
                    }
                    if (ok && repeat == 0) {
                        when {
                            f == DojoNav.SONGS -> { songs(); snd(OsSounds.Kind.Select) }
                            f == DojoNav.OTHER -> { other(); snd(OsSounds.Kind.Select) }
                            go != null -> { play(go.first, go.second); snd(OsSounds.Kind.Select) }
                            else -> { DojoNav.homeFocus = 0; snd(OsSounds.Kind.Edge) }
                        }
                        return true
                    }
                    return false
                }
                // (one row: the neck. Up goes to the door that was left, or to the one over it)
                val to = when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> if (f > 0) f - 1 else -1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> if (f + 1 < n) f + 1 else -1
                    KeyEvent.KEYCODE_DPAD_DOWN -> -1
                    KeyEvent.KEYCODE_DPAD_UP -> -3
                    else -> -2
                }
                if (to == -3) { DojoNav.homeLast = f; DojoNav.homeFocus = if (f < 3) DojoNav.doors()[0] else if (f < 5) DojoNav.SONGS else DojoNav.OTHER; DojoNav.homeDoor = DojoNav.homeFocus; snd(OsSounds.Kind.Move); return true }
                if (to >= 0) { DojoNav.homeFocus = to; snd(OsSounds.Kind.Move); return true }
                if (to == -1) { snd(OsSounds.Kind.Edge); return true }
                if (ok && repeat == 0) {
                    val skill = DojoData.SKILLS[f]
                    when {
                        skill.id == "tune" -> { tune(); snd(OsSounds.Kind.Select) }
                        skill.id == "sync" -> { sync(); snd(OsSounds.Kind.Select) }
                        DojoProgress.open(skill) -> {
                            DojoNav.levelFocus = DojoProgress.next(skill)
                            DojoNav.screen = DojoNav.Screen.Levels(skill)
                            snd(OsSounds.Kind.Select)
                        }
                        else -> snd(OsSounds.Kind.Edge)
                    }
                    return true
                }
                return false
            }
            is DojoNav.Screen.Bass -> {
                when (code) {
                    KeyEvent.KEYCODE_DPAD_UP -> DojoNav.axe.move(0, -1, false)
                    KeyEvent.KEYCODE_DPAD_DOWN -> DojoNav.axe.move(0, 1, false)
                    KeyEvent.KEYCODE_DPAD_LEFT -> DojoNav.axe.move(-1, 0, false)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> DojoNav.axe.move(1, 0, false)
                    // (what is tried on is worn already: OK and Back both leave with it)
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { bassDone(); snd(OsSounds.Kind.Back) }
                    else -> { if (!ok) return false; if (repeat == 0) DojoNav.axe.okDown() }
                }
                return true
            }
            is DojoNav.Screen.Songs -> {
                when (code) {
                    // (under the records: who plays their bass)
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> if (DojoSongs.low) {
                        snd(if (DojoSongs.lead(if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                    } else {
                        snd(if (DojoSongs.step(if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                    }
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { DojoNav.homeFocus = DojoNav.SONGS; DojoNav.screen = DojoNav.Screen.Home; snd(OsSounds.Kind.Back) }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        val to = code == KeyEvent.KEYCODE_DPAD_DOWN && com.lumera.app.jam.JamSongs.all.isNotEmpty()
                        snd(if (to != DojoSongs.low) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                        DojoSongs.low = to
                    }
                    else -> { if (!ok) return false; if (repeat == 0) DojoSongs.okDown() else if (DojoSongs.held()) snd(OsSounds.Kind.Back) }
                }
                return true
            }
            is DojoNav.Screen.Other -> {
                val d = s.duet
                fun home() { d.stop(); DojoNav.homeFocus = DojoNav.OTHER; DojoNav.screen = DojoNav.Screen.Home }
                val step = when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> -1 to 0
                    KeyEvent.KEYCODE_DPAD_RIGHT -> 1 to 0
                    KeyEvent.KEYCODE_DPAD_UP -> 0 to 1
                    KeyEvent.KEYCODE_DPAD_DOWN -> 0 to -1
                    else -> null
                }
                when {
                    step != null -> snd(if (d.phase != Duet.Phase.Play && d.move(step.first, step.second)) OsSounds.Kind.Move else OsSounds.Kind.Edge)
                    code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE -> { if (d.phase == Duet.Phase.Play) d.leave() else home(); snd(OsSounds.Kind.Back) }
                    ok -> if (repeat == 0) {
                        if (d.phase == Duet.Phase.Kept) { home(); snd(OsSounds.Kind.Select) }
                        // (no click of the menu's in the count, nor in what is recorded)
                        else d.choices().getOrNull(d.focus)?.let { DojoNav.give.press(); it.second() }
                    }
                    else -> return false
                }
                return true
            }
            is DojoNav.Screen.Levels -> {
                val n = s.skill.levels.size
                when (code) {
                    KeyEvent.KEYCODE_DPAD_UP -> { if (DojoNav.levelFocus > 0) { DojoNav.levelFocus--; snd(OsSounds.Kind.Move) } else snd(OsSounds.Kind.Edge); return true }
                    KeyEvent.KEYCODE_DPAD_DOWN -> { if (DojoNav.levelFocus < n - 1) { DojoNav.levelFocus++; snd(OsSounds.Kind.Move) } else snd(OsSounds.Kind.Edge); return true }
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { snd(OsSounds.Kind.Edge); return true }
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { DojoNav.screen = DojoNav.Screen.Home; snd(OsSounds.Kind.Back); return true }
                }
                if (ok && repeat == 0) {
                    if (DojoProgress.levelOpen(s.skill, DojoNav.levelFocus)) { play(s.skill, DojoNav.levelFocus); snd(OsSounds.Kind.Select) } else snd(OsSounds.Kind.Edge)
                    return true
                }
                return false
            }
            is DojoNav.Screen.Play -> {
                val lesson = s.lesson
                val r = lesson.result
                if (r != null) {
                    val choices = DojoNav.resultChoices(lesson, r)
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> { if (DojoNav.resultFocus > 0) { DojoNav.resultFocus--; snd(OsSounds.Kind.Move) } else snd(OsSounds.Kind.Edge); return true }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> { if (DojoNav.resultFocus < choices.size - 1) { DojoNav.resultFocus++; snd(OsSounds.Kind.Move) } else snd(OsSounds.Kind.Edge); return true }
                        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> { DojoNav.levelFocus = lesson.index; DojoNav.screen = DojoNav.Screen.Levels(lesson.skill); snd(OsSounds.Kind.Back); return true }
                    }
                    if (ok && repeat == 0) { choices.getOrNull(DojoNav.resultFocus)?.second?.invoke(); snd(OsSounds.Kind.Select); return true }
                    return code in taken
                }
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    lesson.stop()
                    DojoNav.levelFocus = lesson.index
                    DojoNav.screen = DojoNav.Screen.Levels(lesson.skill)
                    snd(OsSounds.Kind.Back)
                    return true
                }
                // (the OK that opened the lesson, still held, is not one of its own)
                if (repeat == 0 && lesson.key(code)) return true
                return code in taken
            }
            is DojoNav.Screen.Tune -> {
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) { DojoNav.screen = DojoNav.Screen.Home; snd(OsSounds.Kind.Back); return true }
                // all in tune: OK goes straight on to the lesson Continue offers
                val go = DojoProgress.continueAt()
                if (ok && repeat == 0 && s.tuner.allAt > 0L && go != null) { snd(OsSounds.Kind.Select); play(go.first, go.second); return true }
                return code in taken
            }
            is DojoNav.Screen.Sync -> {
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) { s.test.stop(); DojoNav.screen = DojoNav.Screen.Home; snd(OsSounds.Kind.Back); return true }
                // OK once it is done: a steady figure is kept and the Dojo's home comes back, an uneven
                // run is measured again; Left measures again either way
                if (ok && repeat == 0 && s.test.sure) { s.test.stop(); DojoNav.screen = DojoNav.Screen.Home; snd(OsSounds.Kind.Select); return true }
                if ((ok || code == KeyEvent.KEYCODE_DPAD_LEFT) && repeat == 0 && s.test.doneAt > 0L) { sync(); snd(OsSounds.Kind.Select); return true }
                return code in taken
            }
        }
        @Suppress("UNREACHABLE_CODE")
        return false
    }

    companion object {
        private const val TAG = "BassDojo"
        @Volatile var current: DojoActivity? = null
        internal val main = android.os.Handler(android.os.Looper.getMainLooper())
    }
}

@Composable
private fun DojoRoot() = Box(Modifier.fillMaxSize()) {
    val screen = DojoNav.screen
    AnimatedContent(
        targetState = screen,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            // (it starts with the press and stands within a fifth of a second)
            (fadeIn(tween(180)) + scaleIn(tween(220), initialScale = 0.97f)) togetherWith
                (fadeOut(tween(110)) + scaleOut(tween(180), targetScale = 1.02f))
        },
        contentKey = { it::class to ((it as? DojoNav.Screen.Play)?.lesson?.hashCode() ?: 0) },
        label = "DojoScreen"
    ) { s ->
        Box(Modifier.fillMaxSize()) {
            when (s) {
                is DojoNav.Screen.Home -> DojoHomeScreen()
                is DojoNav.Screen.Levels -> LevelsScreen(s.skill)
                is DojoNav.Screen.Play -> { LessonLoop(s.lesson); LessonScreen(s.lesson) }
                is DojoNav.Screen.Tune -> { TunerLoop(s.tuner); TunerScreen(s.tuner) }
                is DojoNav.Screen.Bass -> AxeScreen()
                is DojoNav.Screen.Songs -> SongsScreen()
                is DojoNav.Screen.Other -> { DuetLoop(s.duet); DuetScreen(s.duet) }
                is DojoNav.Screen.Sync -> { SyncLoop(s.test); SyncScreen(s.test) }
            }
        }
    }
    TonePill()
}

/** Every frame while a lesson is on: what the ear heard, to the lesson. */
@Composable
private fun LessonLoop(lesson: Lesson) {
    LaunchedEffect(lesson) {
        val ear = DojoEar()
        val onsets = ArrayList<Onset>()
        val notes = ArrayList<Heard>()
        lesson.start()
        ear.reset()
        try {
        while (!lesson.done && !lesson.stopped) {
            withFrameMillis { }
            // (left while this waited for the frame)
            if (lesson.stopped) break
            // a sound card came while the demo played, or came back in the middle of a groove:
            // the lesson starts again, for real
            if ((lesson.demo || (lesson as? GrooveLesson)?.lost == true) && Jam.live && !Jam.simulated) {
                lesson.stop()
                DojoActivity.current?.play(lesson.skill, lesson.index, lesson.drill)
                break
            }
            onsets.clear(); notes.clear()
            ear.poll(onsets, notes)
            lesson.tick(onsets, notes)
        }
        } finally { ear.close() }
    }
}

@Composable
private fun SyncLoop(t: DojoSync) {
    LaunchedEffect(t) {
        val ear = DojoEar()
        val onsets = ArrayList<Onset>()
        val notes = ArrayList<Heard>()
        t.start()
        ear.reset()
        try {
        while (t.doneAt == 0L && !t.stopped) {
            withFrameMillis { }
            if (t.stopped) break
            if (t.demo && Jam.live && !Jam.simulated) { t.stop(); DojoActivity.current?.sync(); break }
            onsets.clear(); notes.clear()
            ear.poll(onsets, notes)
            t.tick(onsets)
        }
        } finally { ear.close() }
    }
}

@Composable
private fun DuetLoop(d: Duet) {
    LaunchedEffect(d, d.phase == Duet.Phase.Play) {
        if (d.phase != Duet.Phase.Play) return@LaunchedEffect
        val ear = DojoEar()
        val onsets = ArrayList<Onset>()
        val notes = ArrayList<Heard>()
        ear.reset()
        try {
        while (d.phase == Duet.Phase.Play && !d.stopped) {
            withFrameMillis { }
            if (d.stopped) break
            onsets.clear(); notes.clear()
            ear.poll(onsets, notes)
            // (asked before what it heard is taken: a pluck still to be named keeps it open)
            d.tick(onsets, notes, ear.settled)
        }
        } finally { ear.close() }
    }
}

@Composable
private fun TunerLoop(t: Tuner) {
    LaunchedEffect(t) {
        while (true) {
            withFrameMillis { }
            if (t.demo && Jam.live && !Jam.simulated) { DojoActivity.current?.tune(); break }
            t.tick()
        }
    }
}
