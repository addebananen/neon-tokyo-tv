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
import com.lumera.app.assist.Learning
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
    val fetched = Assist.fetched
    return listOfNotNull(
        if (here) null else OsSetRow("voice:fetch", "Get the voice", fetched?.let { "${(it * 100).toInt()} %" } ?: "820 MB", kind = RowKind.Act, glyph = Glyph.Download,
            note = "Fetched once, then it hears and speaks on the box itself. Nothing you say leaves it") { Assist.fetchNow() },
        if (may) null else OsSetRow("voice:mic", "Let it hear you", null, kind = RowKind.Act, glyph = Glyph.Mic, note = "The microphone is only on while you hold the button or it has asked you something") { ask.launch(Manifest.permission.RECORD_AUDIO) },
        OsSetRow("voice:who", "Voice", voice.title, glyph = Glyph.Speaker, note = "${voice.says}. ${profile.name}’s own: every profile has the voice it likes",
            choices = AssistVoice.entries.map { SetChoice(it.name, it.title, it.says) }, chosen = voice.name,
            choose = { AssistPrefs.setVoice(context, id, AssistVoice.of(it)); changed(); Assist.meet(AssistVoice.of(it), AssistPrefs.swedishBefore(context)) }),
        OsSetRow("voice:name", "Name", AssistPrefs.name(context, id), glyph = Glyph.Tag, note = "What you call it. You can say its name first, or leave it out") { nameIt() },
        OsSetRow("voice:talk", "Answers aloud", remember(tick, id) { AssistPrefs.talk(context, id) }.title, glyph = Glyph.Note, note = "The answer always stands at the top of the picture as well",
            choices = AssistTalk.entries.map { SetChoice(it.name, it.title) }, chosen = AssistPrefs.talk(context, id).name,
            choose = { k -> AssistPrefs.setTalk(context, id, AssistTalk.valueOf(k)); changed() }),
        OsSetRow("voice:button", "Talk button", if (learning) "Press it now" else if (button != 0) "Learned" else "The remote’s microphone", kind = RowKind.Act, glyph = Glyph.Mic,
            note = if (learning) "Press the button you want to talk with" else "Hold it and speak, or press it once. OK lets you choose another button") { learning = !learning },
        OsSetRow("voice:ready", "Always ready", if (AssistPrefs.ready(context)) "On" else "Off", kind = RowKind.Toggle, on = AssistPrefs.ready(context), glyph = Glyph.Pulse,
            note = "Kept in memory after the box starts, so the first word is heard at once. A game gets that memory back") { AssistPrefs.setReady(context, !AssistPrefs.ready(context)); changed() },
        OsSetRow("cal:ahead", "Tell me before", if (ahead == 0) "Never" else "$ahead min", glyph = Glyph.Hourglass, note = "A small drop at the top of the picture, without a sound, that sinks until it is time",
            choices = listOf(0 to "Never", 5 to "5 minutes", 10 to "10 minutes", 15 to "15 minutes", 30 to "30 minutes", 60 to "An hour").map { SetChoice("${it.first}", it.second) }, chosen = "$ahead",
            choose = { AssistPrefs.setAhead(context, id, it.toIntOrNull() ?: 15); changed(); Calendars.onChange?.invoke() }),
        OsSetRow("cal:add", "Add a calendar", null, kind = RowKind.Info, glyph = Glyph.Calendar,
            note = "Copy the calendar’s own link and paste it in the phone remote: it lands here. Outlook: Settings, Shared calendars, Publish, ICS. Google: Settings, Secret address. iCloud: Public Calendar") {}
    ) + links.map { l ->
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
