package com.lumera.app.assist

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.lumera.app.os.OsAccess

/** The colour the one with this voice throws on the room round it. */
internal fun lightOf(v: AssistVoice): Color = lerp(v.kin().light, v.kin().deep, 0.25f)

/** The one with this voice, in person and up close: it comes down as it is looked at, and greets. */
@Composable
internal fun VoiceInPerson(voice: AssistVoice, /** Waves each time this goes up: it was chosen. */ hello: Int = 0, /** Over a picture that is there already: its ground is only a veil then. */ over: Boolean = false) {
    val buddy = remember(voice) { Buddy(voice.kin()) }
    val frame = remember { mutableIntStateOf(0) }
    val still = OsAccess.still
    val since = remember(buddy) { floatArrayOf(0f) }
    LaunchedEffect(buddy, hello) {
        if (still) { if (since[0] > 0f) return@LaunchedEffect; since[0] = 1f; repeat(90) { buddy.step(1 / 60f) }; buddy.begin(Act.Rest); repeat(40) { buddy.step(1 / 60f) }; frame.intValue++; return@LaunchedEffect }
        if (hello > 0) buddy.begin(Act.Hello)
        var last = withFrameNanos { it }; val from = since[0]
        // (left standing it comes to rest and costs nothing, until it is chosen again)
        while (since[0] - from < RESTS_S || buddy.act != Act.Rest) withFrameNanos { now ->
            val dt = ((now - last) / 1e9f).coerceIn(0f, 0.05f); last = now; val was = since[0]; val all = was + dt; since[0] = all
            buddy.step(dt)
            // (it says hello once, and is then just there; now and then it shows that it is)
            if (was < 0.6f && all >= 0.6f) buddy.begin(Act.Me)
            buddy.act.lasts?.let { if (buddy.act != Act.Enter && buddy.s > it) buddy.begin(Act.Rest) }
            if ((was / 9f).toInt() != (all / 9f).toInt()) buddy.begin(Act.Nod)
            frame.intValue++
        }
    }
    val kin = buddy.kin
    Canvas(Modifier.fillMaxSize()) {
        frame.intValue
        drawRect(Brush.verticalGradient(listOf(lerp(kin.deep, Color(0xFF050A1E), 0.80f), lerp(kin.deep, Color(0xFF050A1E), 0.58f))), alpha = if (over) 0.62f else 1f)
        val c = Offset(size.width / 2, size.height * 0.54f)
        drawCircle(Brush.radialGradient(listOf(kin.deep.copy(alpha = 0.55f), Color.Transparent), c, size.height * 0.75f), size.height * 0.75f, c)
        buddy.draw(this, c, size.height * 0.235f, ceiling = 0f)
    }
}

/** How long it moves while nobody does anything. */
private const val RESTS_S = 40f

/** The same one at rest, for a card: a picture, nothing in it moves. */
@Composable
internal fun VoiceFace(voice: AssistVoice) {
    val buddy = remember(voice) { Buddy(voice.kin()).also { b -> repeat(90) { b.step(1 / 60f) }; b.begin(Act.Rest); repeat(40) { b.step(1 / 60f) } } }
    val kin = buddy.kin
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(lerp(kin.deep, Color(0xFF050A1E), 0.80f), lerp(kin.deep, Color(0xFF050A1E), 0.58f))))
        buddy.draw(this, Offset(size.width / 2, size.height * 0.56f), size.height * 0.25f, ceiling = 0f)
    }
}
