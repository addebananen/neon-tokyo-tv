package com.lumera.app.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.lumera.app.assist.Assist
import com.lumera.app.assist.AssistPrefs
import com.lumera.app.assist.AssistTalk
import com.lumera.app.assist.AssistVoice
import com.lumera.app.assist.Calendars
import com.lumera.app.assist.Island
import com.lumera.app.assist.Learning
import com.lumera.app.assist.PcLink
import com.lumera.app.assist.VoiceLink
import com.lumera.app.os.OsNote
import kotlinx.coroutines.delay

/** Settings › Voice & calendar: whose voice, when it speaks, the button, and the calendars it knows. One profile's own. */
@Composable
internal fun voiceRows(context: Context, profile: HomeProfile, tick: Int, changed: () -> Unit, nameIt: () -> Unit): List<OsSetRow> {
    val id = profile.id
    val voice = remember(tick, id) { AssistPrefs.voice(context, id) }
    val here = remember(tick, Assist.fetched) { VoiceLink.here(context) }
    val may = remember(tick) { context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { changed() }
    val links = remember(tick, id, Calendars.readAt) { Calendars.links(context, id) }
    val ahead = remember(tick, id) { AssistPrefs.ahead(context, id) }
    val button = remember(tick) { AssistPrefs.button(context) }
    var learning by remember { mutableStateOf(false) }
    // (one look at a time; given up after a while, so no press is ever swallowed for long)
    LaunchedEffect(learning) { if (learning) { delay(15_000L); learning = false } }
    DisposableEffect(learning) {
        if (learning) Learning.take = { code -> AssistPrefs.setButton(context, code); learning = false; changed(); OsNote.say(context, "That is the button now. Hold it and talk") }
        onDispose { Learning.take = null }
    }
    var gone by remember { mutableStateOf<String?>(null) }
    // (the row tells how far it has come: no card over the page's own name meanwhile)
    DisposableEffect(Unit) { Island.told(true); Assist.aside(); onDispose { Island.told(false) } }
    val fetched = Assist.fetched
    return listOfNotNull(
        if (here) null else OsSetRow("voice:fetch", "Get the voice", fetched?.let { "${(it * 100).toInt()} %" } ?: "820 MB", kind = RowKind.Act, glyph = Glyph.Download,
            note = if (fetched != null) "On its way. Carry on meanwhile, it goes on by itself" else "Fetched once, then it hears and speaks on the box itself. Nothing you say leaves it") { Assist.fetchNow() },
        if (may) null else OsSetRow("voice:mic", "Let it hear you", null, kind = RowKind.Act, glyph = Glyph.Mic, note = "The microphone is only on while you hold the button or it has asked you something") { ask.launch(Manifest.permission.RECORD_AUDIO) },
        OsSetRow("voice:who", "Voice", voice.listed, glyph = Glyph.Speaker, note = "${voice.says}. ${profile.name}’s own: every profile has the voice it likes",
            choices = AssistVoice.entries.map { SetChoice(it.name, it.listed, it.says) }, chosen = voice.name,
            choose = { AssistPrefs.setVoice(context, id, AssistVoice.of(it)); changed(); Assist.meet(AssistVoice.of(it), AssistPrefs.swedishBefore(context)) }),
        OsSetRow("voice:name", "Call it", AssistPrefs.name(context, id), glyph = Glyph.Tag, note = "What you call it. You can say its name first, or leave it out") { nameIt() },
        OsSetRow("cal:add", "Add a calendar", null, kind = RowKind.Info, glyph = Glyph.Calendar,
            note = "Copy the calendar’s own link and paste it in the phone remote: it lands here. Outlook: Settings, Shared calendars, Publish, ICS. Google: Settings, Secret address. iCloud: Public Calendar") {},
        OsSetRow("cal:ahead", "Tell me before", if (ahead == 0) "Never" else "$ahead min", glyph = Glyph.Hourglass, note = "A small drop at the top of the picture, without a sound, that sinks until it is time",
            choices = listOf(0 to "Never", 5 to "5 minutes", 10 to "10 minutes", 15 to "15 minutes", 30 to "30 minutes", 60 to "An hour").map { SetChoice("${it.first}", it.second) }, chosen = "$ahead",
            choose = { AssistPrefs.setAhead(context, id, it.toIntOrNull() ?: 15); changed(); Calendars.onChange?.invoke() }),
        OsSetRow("voice:talk", "Answers aloud", remember(tick, id) { AssistPrefs.talk(context, id) }.title, glyph = Glyph.Note, note = "The answer always stands at the top of the picture as well",
            choices = AssistTalk.entries.map { SetChoice(it.name, it.title) }, chosen = AssistPrefs.talk(context, id).name,
            choose = { k -> AssistPrefs.setTalk(context, id, AssistTalk.valueOf(k)); changed() }),
        OsSetRow("voice:sounds", "Its own sounds", if (AssistPrefs.sounds(context)) "On" else "Off", kind = RowKind.Toggle, on = AssistPrefs.sounds(context), glyph = Glyph.Wave,
            note = "What it does is heard: a clock wound, popcorn, a door of water. Never while it listens, and softer while it speaks") { AssistPrefs.setSounds(context, !AssistPrefs.sounds(context)); changed() },
        OsSetRow("voice:button", "Talk button", if (learning) "Press it now" else if (button != 0) "Learned" else "The remote’s microphone", kind = RowKind.Act, glyph = Glyph.Mic,
            note = if (learning) "Press the button you want to talk with" else "Hold it and speak, or press it once. OK lets you choose another button") { learning = !learning },
        OsSetRow("voice:ready", "Always ready", if (AssistPrefs.ready(context)) "On" else "Off", kind = RowKind.Toggle, on = AssistPrefs.ready(context), glyph = Glyph.Pulse,
            note = "Kept in memory after the box starts, so the first word is heard at once. A game gets that memory back") { AssistPrefs.setReady(context, !AssistPrefs.ready(context)); changed() }
    ) + pcRows(profileTick = tick) + links.map { l ->
        OsSetRow("cal:${l.url.hashCode()}", l.name, if (gone == l.url) "OK again to take away" else if (Calendars.fine) "Linked" else "No answer just now", kind = RowKind.Act, glyph = Glyph.Calendar,
            note = if (gone == l.url) "It goes from this box only" else "${profile.name}’s alone. The link is kept locked on the box, and only read from") {
            if (gone != l.url) gone = l.url else { gone = null; Calendars.remove(context, id, l.url); changed() }
        }
    }
}

/** What the assistant is called by one profile. */
@Composable
internal fun AssistNameSheet(profile: String, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    OsNameSheet("Name your assistant", AssistPrefs.name(context, profile), null, maxLength = 14, mark = Glyph.Mic, onDone = { AssistPrefs.setName(context, profile, it); onClose() }, onClose = onClose)
}

/** The PC with the games: linked once by six digits that both screens show, in touch by itself after that. */
@Composable
private fun pcRows(profileTick: Int): List<OsSetRow> {
    var linking by remember { mutableStateOf(false) }
    val door = PcLink.door
    val known = PcLink.known
    val awake = PcLink.awake
    var gone by remember(profileTick) { mutableStateOf<String?>(null) }
    val n = remember { intArrayOf(known.size) }
    // (the door is open only while somebody stands here, five minutes at most; a PC that came closes it)
    LaunchedEffect(linking) { if (linking) { delay(5 * 60_000L); linking = false } }
    LaunchedEffect(known.size) { if (linking && known.size > n[0]) linking = false; n[0] = known.size }
    DisposableEffect(linking) { if (linking) PcLink.pairing(true); onDispose { if (linking) PcLink.pairing(false) } }
    val add = if (door != null) listOf(
        OsSetRow("pc:yes", "${door.digits.take(3)} ${door.digits.drop(3)}", "OK if they are the same", kind = RowKind.Act, glyph = Glyph.Check, note = "${door.name} wants to come in. Its window shows six digits: press OK only if they are these") { PcLink.answer(true) },
        OsSetRow("pc:no", "They are not the same", null, kind = RowKind.Act, glyph = Glyph.Cross, note = "Then it is somebody else, and it is kept out") { PcLink.answer(false) }
    ) else listOf(OsSetRow("pc:add", "Your PC", if (linking) "Waiting for it" else if (known.isEmpty()) "Link it" else "Link another", kind = RowKind.Act, glyph = Glyph.Pc,
        note = if (linking) "On the PC, open github.com/addebananen/neon-tokyo-tv/releases/tag/neon-pc, run NeonTokyoPC and leave its window open. It finds the TV by itself" else "Say a game and it starts on the PC and shows here. A small program there starts with Windows and lets in no TV but yours") { linking = !linking })
    return add + known.map { p ->
        val games = remember(p.id, awake) { PcLink.games.count { it.first.id == p.id } }
        OsSetRow("pc:${p.id}", p.name, if (gone == p.id) "OK again to take away" else if (p.id in awake) "In touch" else "Asleep", kind = RowKind.Act, glyph = Glyph.Pc, note = if (gone == p.id) "It has to be linked again after that" else "$games games. It calls the TV by itself as it starts") { if (gone != p.id) gone = p.id else { gone = null; PcLink.forget(p.id) } }
    }
}
