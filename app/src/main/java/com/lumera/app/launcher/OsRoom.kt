package com.lumera.app.launcher

import android.graphics.Canvas as Pad
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import com.lumera.app.launcher.glass.DeepBlueTide
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import com.lumera.app.R
import com.lumera.app.os.OsAccess
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Neon Tokyo OS: the room. Settings' left half is one small living room, cut open: a TV, the box
 * under it, a phone and a controller on the table, a cat on its cushion, and the city outside the
 * window at the hour it really is. The row in focus is acted out in it: the evening look brings
 * the night in, a text size grows on the TV, Put to sleep turns the set off and the cat curls up,
 * a phone's screen flies up to the TV. The room itself never changes place; only what the row is
 * about moves, so running down the list is one picture living, not a pile of icons swapped.
 *
 * Drawn, not filmed: shapes in the walls' own planes. What stands still is kept as one picture;
 * only the TV and the few things that move are drawn each frame, for as long as an act plays
 * ([RoomAct.plays]), and then the room rests on its telling moment. Reduce motion: that moment at
 * once, nothing moves.
 */
internal enum class RoomAct(
    /** The TV's light on the room. */
    val glow: Int = 0xFF4FA8FF.toInt(),
    /** The act's telling moment, in seconds: what a still room shows, and where it ends. */
    val rest: Float = 2.2f,
    /** For how long it plays before it rests there. */
    val plays: Float = 9f,
    /** The hour outside: 0 day, 0.5 dusk, 1 night; null as it is now. */
    val hour: Float? = null,
    val dark: Float = 0f,
    val asleep: Boolean = false,
    val pad: Boolean = false,
    val phone: Boolean = false,
    val sound: Boolean = false,
    /** The box off its shelf, lit. */
    val lift: Boolean = false
) {
    Home, Text(rest = 2.9f), Bold(rest = 2.6f), Contrast(rest = 2.6f), Still(rest = 0f),
    Looks(0xFFFF7AC0.toInt(), rest = 0f, plays = 12.6f), Glass, Icons(rest = 0.6f), Tiles,
    /** How Home moves: the picture leaning as the focus goes, a tile landing, an app's icon at play; the value says how much. */
    Lean(rest = 1.5f), Pop(rest = 0.3f), Alive(rest = 0.55f), Undo(rest = 2.6f), Star,
    Quiet(rest = 3f), Saver(0xFFFF7D73.toInt(), rest = 2f, dark = 0.4f, asleep = true),
    Sleep(rest = 4.4f, dark = 0.9f, asleep = true, hour = 1f), Clocks(rest = 2.2f),
    Banner(rest = 1.2f), People(0xFF3F78F0.toInt(), rest = 0.2f), Greet(0xFF3EF0FF.toInt(), rest = 2.6f),
    Sharp(rest = 1.75f, hour = 0.1f), Frames(rest = 0.6f), Signal(rest = 1.6f), Bars(0xFF8F7CFF.toInt(), rest = 1.1f, sound = true),
    Notes(0xFF7FB8FF.toInt(), rest = 0.9f, sound = true),
    Share(0xFFC77BFF.toInt(), rest = 2.1f, phone = true), Code(0xFFBFD6FF.toInt(), rest = 1f, phone = true),
    Digits(0xFFFF5B6E.toInt(), rest = 2.4f, phone = true), Swipe(0xFFFF9AD0.toInt(), rest = 1.1f, phone = true),
    Typing(rest = 2.4f, phone = true), Forget(rest = 1.25f, phone = true),
    Pads(0xFF3EF0FF.toInt(), rest = 1.2f, pad = true), Play(0xFFD8478F.toInt(), rest = 1.3f, pad = true),
    Find(rest = 3.4f), Words(rest = 1.9f), Net(rest = 1.4f), Box(0xFF3EF0FF.toInt(), rest = 1.6f, lift = true),
    Update(0xFF3EF0FF.toInt(), rest = 2.4f, lift = true), Store(rest = 1.6f, lift = true),
    Weather(rest = 1f, hour = 0.15f), Sun(0xFFFFD9A0.toInt(), rest = 1f, hour = 0f), Night(0xFF6E8CFF.toInt(), rest = 1f, hour = 1f),
    Turn(rest = 3f),
    /** The day's look kept after dark: its light on the TV, the night it is outside. */
    Kept(0xFFFFD9A0.toInt(), rest = 1f, hour = 1f),
    /** The wake late at night, the box waking on the last Home, and the evening at one set time. */
    Late(0xFF3EF0FF.toInt(), rest = 2.6f, dark = 0.45f, hour = 1f), Wakes(rest = 1.4f), Rows(rest = 1.4f), Square(rest = 1.4f), Names(rest = 1.4f), Today(rest = 1.4f), Consoles(rest = 1.4f),
    Tube(0xFFFF4B55.toInt(), rest = 1.2f), Films(0xFF5B8CFF.toInt(), rest = 1.6f), Captions(rest = 1.6f), Filter(rest = 1.6f)
}

/** What the room acts: [on] a switch's side (its picture as it is once turned), [value] a list's value. */
internal data class RoomScene(
    val act: RoomAct, val on: Boolean = true, val value: String? = null, val label: String? = null,
    /** How dark the room is and whether the cat sleeps, where that isn't the act's own (the welcome lights it step by step). */
    val dim: Float? = null, val nap: Boolean? = null
)

/** The act of a row of Settings by its key; null: a row with a picture of its own. */
internal fun roomOf(key: String, on: Boolean, value: String? = null): RoomScene {
    fun s(a: RoomAct) = RoomScene(a, on, value)
    val at = key.substringAfter(':')
    return when (key.substringBefore(':')) {
        "page" -> s(when (OsSetPage.of(at)) {
            OsSetPage.DayNight -> RoomAct.Turn
            OsSetPage.General -> RoomAct.Home
            OsSetPage.Profiles, OsSetPage.Profile -> RoomAct.People
            OsSetPage.Look -> RoomAct.Looks
            OsSetPage.Cat -> RoomAct.Home
            OsSetPage.Motion -> RoomAct.Tiles
            OsSetPage.Video -> RoomAct.Sharp
            OsSetPage.Network -> RoomAct.Net
            OsSetPage.Phone -> RoomAct.Share
            OsSetPage.Remotes -> RoomAct.Pads
            OsSetPage.Games -> RoomAct.Play
            OsSetPage.Access -> RoomAct.Text
            OsSetPage.Notices, OsSetPage.Voice -> RoomAct.Banner
            OsSetPage.System, OsSetPage.Versions, null -> RoomAct.Box
            OsSetPage.Rest -> RoomAct.Saver
        })
        "find", "found", "none" -> s(RoomAct.Find)
        "undo", "wayback" -> s(RoomAct.Undo)
        "general" -> s(when (at) { "language" -> RoomAct.Words; "more" -> RoomAct.Find; "time" -> RoomAct.Turn; "weather" -> RoomAct.Weather; else -> RoomAct.Box })
        "rest" -> s(when (at) { "quiet" -> RoomAct.Quiet; "sleep" -> RoomAct.Sleep; "hour" -> RoomAct.Clocks; else -> RoomAct.Saver })
        "profiles" -> s(when (at) { "greet" -> RoomAct.Greet; "guide" -> RoomAct.Looks; "wake" -> if (value == "last") RoomAct.Wakes else RoomAct.People; else -> RoomAct.People })
        "profile" -> s(when (at) {
            "look", "wallpaper", "background", "video", "nobackground" -> RoomAct.Looks
            "rows" -> RoomAct.Rows; "consoles" -> RoomAct.Consoles; "names" -> RoomAct.Names; "tiles" -> RoomAct.Square
            "widgets", "today" -> RoomAct.Today; "dream", "nodream" -> RoomAct.Saver
            else -> RoomAct.People
        })
        "look" -> s(when (at) {
            "evening" -> if (on) RoomAct.Night else RoomAct.Sun
            "day" -> RoomAct.Sun
            "tonight" -> if (on) RoomAct.Kept else RoomAct.Night
            "see" -> RoomAct.Turn
            "night" -> RoomAct.Night; "turn", "daynight" -> RoomAct.Turn; "save" -> RoomAct.Star
            "glass" -> RoomAct.Glass; "icons" -> RoomAct.Icons; "focus", "motion" -> RoomAct.Tiles; "clock" -> RoomAct.Quiet
            "saver" -> RoomAct.Saver; "wake" -> RoomAct.Greet; "wakelate" -> RoomAct.Late; "sounds" -> RoomAct.Notes
            "youtube" -> RoomAct.Tube; "films" -> RoomAct.Films; "reset", "forget" -> RoomAct.Undo
            else -> RoomAct.Looks
        })
        "video" -> s(when (at) {
            "rate" -> RoomAct.Frames; "sound" -> RoomAct.Notes; "eq" -> RoomAct.Bars; "sounds" -> RoomAct.Notes
            "diagnostics" -> RoomAct.Signal; "modes", "tvpicture" -> RoomAct.Filter; else -> RoomAct.Sharp
        })
        "cat" -> s(RoomAct.Home)
        "network" -> s(RoomAct.Net)
        "phone" -> s(when (at) {
            "connect" -> RoomAct.Code; "tvcode" -> RoomAct.Digits; "youtube" -> RoomAct.Tube; "watch" -> RoomAct.Swipe
            "remote" -> RoomAct.Typing; "forget" -> RoomAct.Forget; else -> RoomAct.Share
        })
        "pad" -> s(RoomAct.Pads)
        "remotes" -> s(if (at == "bt") RoomAct.Notes else RoomAct.Pads)
        "games" -> s(if (at == "mode") RoomAct.Play else RoomAct.Pads)
        "access" -> s(when (at) {
            "still" -> if (on) RoomAct.Still else RoomAct.Tiles
            "contrast" -> RoomAct.Contrast; "bold" -> RoomAct.Bold; "colour" -> RoomAct.Filter; "captions" -> RoomAct.Captions
            "sounds" -> RoomAct.Notes; else -> RoomAct.Text
        })
        "motion" -> s(when (at) {
            "still" -> if (on) RoomAct.Still else RoomAct.Tiles
            "lean" -> RoomAct.Lean; "pop" -> RoomAct.Pop; "icons" -> RoomAct.Alive
            else -> if (on) RoomAct.Greet else RoomAct.Home
        })
        "notices" -> s(RoomAct.Banner)
        "system" -> s(when (at) {
            "updates" -> RoomAct.Update; "storage" -> RoomAct.Store; "backup" -> RoomAct.Share; "welcome" -> RoomAct.Words
            "versions" -> RoomAct.Undo; "restart" -> RoomAct.Update; "model", "os", "oslook" -> RoomAct.Box; else -> RoomAct.Box
        })
        else -> s(RoomAct.Home)
    }
}

/** The room's height among Settings' pictures; every other picture there stands in the same height. */
internal val ROOM_HEIGHT = 302.dp

@Composable
internal fun OsRoom(scene: RoomScene, profile: HomeProfile?, scale: Float = 1f) {
    val context = LocalContext.current
    remember { OsCat.load(context) }
    val still = OsAccess.still
    val key = profile?.let { roomWallpaper(it) } ?: "deepblue"
    // The TV shows the wallpaper Home wears; the looks' act a few of the others too
    val worn by produceState(RoomPictures.cached(key), key) { value = RoomPictures.cached(key) ?: RoomPictures.load(context, key) }
    val others by produceState<List<android.graphics.Bitmap>>(emptyList(), scene.act == RoomAct.Looks) {
        if (scene.act == RoomAct.Looks && value.isEmpty()) value = RoomPictures.others(key).mapNotNull { RoomPictures.load(context, it) }
    }
    // Whoever has a Home on this box, for the acts with people in them
    val faces by HomeProfiles.get(context).profiles.collectAsState()
    val people by produceState(roomPeople(faces, profile, emptyMap()), faces, profile?.id) {
        value = roomPeople(faces, profile, emptyMap())
        val photos = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            faces.take(4).mapNotNull { who -> who.photo?.let { path ->
                decodeSampled(java.io.File(path), 96)?.asAndroidBitmap()?.let { b -> who.id to (if (b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b) }
            } }.toMap()
        }
        if (photos.isNotEmpty()) value = roomPeople(faces, profile, photos)
    }
    // The weather outside is the weather outside: what the box last heard of it, at the window
    val sky = remember(scene) { runCatching { HomeWeather.last(context)?.takeIf { System.currentTimeMillis() - it.at < 6 * 3_600_000L }?.kind }.getOrNull() }
    val now = remember { mutableStateOf(RoomHour.now()) }
    LaunchedEffect(scene) { now.value = RoomHour.now() }
    val spec = tween<Float>(if (still) 160 else 620, easing = FastOutSlowInEasing)
    val act = scene.act
    val off = !scene.on
    // How far into the act the room is, read while drawing alone
    val time = remember { mutableFloatStateOf(if (still) act.rest else 0f) }
    // (what the act changes in the room itself comes in steps, so the room is painted again only then)
    val outside by remember(scene) { derivedStateOf { scene.outside(time.floatValue) } }
    val hour = animateFloatAsState(outside ?: now.value, spec, label = "roomHour")
    val dark = animateFloatAsState(scene.dim ?: act.dark, spec, label = "roomDark")
    // (it keeps the hours of the house: late at night it sleeps, unless something in the room is going on)
    val late = remember(scene) { act.hour == null && !act.pad && !act.phone && !act.sound && java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY).let { it >= 23 || it < 6 } }
    val asleep = animateFloatAsState(if (scene.nap ?: (act.asleep || late)) 1f else 0f, spec, label = "roomCat")
    val pad = animateFloatAsState(if (act.pad && !off) 1f else 0f, spec, label = "roomPad")
    val phone = animateFloatAsState(if (act.phone && !off) 1f else 0f, spec, label = "roomPhone")
    val lift = animateFloatAsState(if (act.lift) 1f else 0f, spec, label = "roomLift")
    val tints = remember(worn, others) { (listOfNotNull(worn) + others).map { tintOf(it) } }
    val light by remember(scene, tints) { derivedStateOf { scene.light(time.floatValue, tints) } }
    val glow = androidx.compose.animation.animateColorAsState(androidx.compose.ui.graphics.Color(light), tween(if (still) 160 else 620), label = "roomGlow")
    // The act before this one, melting out under it
    val from = remember { arrayOf(scene, scene) }
    val turned = remember { mutableFloatStateOf(1f) }
    val before = remember { floatArrayOf(0f) }
    // (as it is composed, so the very next frame drawn has the new act under way: a switch pressed showed its
    // old side until the frame after, seconds on a busy box; critic t13)
    if (from[1] != scene) {
        from[0] = from[1]; from[1] = scene
        before[0] = androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { time.floatValue }
        turned.floatValue = 0f
    }
    LaunchedEffect(scene, still) {
        if (still) {
            time.floatValue = act.rest
            turned.floatValue = 1f
            return@LaunchedEffect
        }
        val t0 = withFrameNanos { it }
        while (true) {
            val t = (withFrameNanos { it } - t0) / 1e9f
            turned.floatValue = (t / 0.18f).coerceAtMost(1f)
            // (played out: it melts into its telling moment and the room rests, nothing drawn any more)
            if (t >= act.plays) { from[0] = scene; before[0] = time.floatValue; turned.floatValue = 0f; time.floatValue = act.rest; break }
            time.floatValue = t
        }
        val t1 = withFrameNanos { it }
        while (turned.floatValue < 1f) turned.floatValue = ((withFrameNanos { it } - t1) / 0.5e9f).coerceAtMost(1f)
    }
    val pen = remember { RoomPen(context) }
    Box(Modifier.size(width = 324.dp * scale, height = ROOM_HEIGHT * scale)) {
        // What stands still: walls, floor, window, shelf, table, kept as one picture and made again
        // only while the hour, the dark or the TV's light is on its way
        // (larger than the room all round, so its shadow melts out before the layer ends)
        Canvas(Modifier.align(androidx.compose.ui.Alignment.Center).requiredSize(width = 420.dp * scale, height = (ROOM_HEIGHT + 52.dp) * scale).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val h = hour.value; val d = dark.value; val g = glow.value
            drawIntoCanvas { pen.on(it.nativeCanvas, size.width, density * scale, top = 26f).room(h, d, argb(g), sky) }
        }
        Canvas(Modifier.fillMaxSize()) {
            val t = time.floatValue
            val k = turned.floatValue
            val s = RoomState(hour.value, dark.value, asleep.value, pad.value, phone.value, lift.value, worn, others, argb(glow.value), people)
            drawIntoCanvas { pen.on(it.nativeCanvas, size.width, density * scale).live(from[0], from[1], before[0], t, k, s) }
        }
    }
}

/**
 * The same room from the cushion, straight at its TV: what Settings walks up to when a row is
 * something to look at (a value of a list, a person, a colour filter, an earlier version). The TV
 * holds [content] at 300 x 168.75 dp; its light, [glow], falls on the wall, the floor and the cat.
 * [key] is what is shown: the cat's ear turns as it changes, and for a few seconds the tail and
 * the leaves move; then nothing is drawn again.
 */
@Composable
internal fun RoomFront(glow: androidx.compose.ui.graphics.Color, key: Any?, dark: Float = 0f, /** The cat a step to the left: something stands at the right of the TV. */ aside: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { OsCat.load(context) }
    val still = OsAccess.still
    val spec = tween<Float>(if (still) 160 else 520, easing = FastOutSlowInEasing)
    val dim = animateFloatAsState(dark, spec, label = "frontDark")
    val light = androidx.compose.animation.animateColorAsState(glow, tween(if (still) 160 else 420), label = "frontGlow")
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(key, still) {
        if (still) { time.floatValue = 1f; return@LaunchedEffect }
        // (on from where it stood, but for the ear that turns to what is new)
        val from = ceil(time.floatValue / 3.1f) * 3.1f
        val t0 = withFrameNanos { it }
        while (true) {
            val t = (withFrameNanos { it } - t0) / 1e9f
            time.floatValue = from + t
            if (t > 6f) break
        }
    }
    val pen = remember { RoomPen(context) }
    Box(Modifier.size(width = 324.dp, height = ROOM_HEIGHT)) {
        Canvas(Modifier.align(androidx.compose.ui.Alignment.Center).requiredSize(width = 420.dp, height = ROOM_HEIGHT + 52.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            val d = dim.value; val g = light.value
            drawIntoCanvas { pen.on(it.nativeCanvas, size.width, density).front(d, argb(g)) }
        }
        Box(
            Modifier
                .offset(x = FrontTv.x.dp, y = FrontTv.y.dp)
                .size(width = 300.dp, height = 168.75.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp))
        ) { content() }
        Canvas(Modifier.fillMaxSize()) {
            val t = time.floatValue
            drawIntoCanvas { pen.on(it.nativeCanvas, size.width, density).frontLive(t, argb(light.value), dim.value, if (aside) 212f else 250f) }
        }
    }
}

/** The TV's screen in [RoomFront]'s frame, in dp. */
private object FrontTv { const val x = 12f; const val y = 30f }

/** The light the wallpaper [key] throws from the room's TV, for [RoomFront]. */
@Composable
internal fun rememberPictureGlow(key: String): androidx.compose.ui.graphics.Color {
    val context = LocalContext.current
    val picture by produceState(RoomPictures.cached(key), key) { value = RoomPictures.cached(key) ?: RoomPictures.load(context, key) }
    return remember(picture) { androidx.compose.ui.graphics.Color(picture?.let { tintOf(it) } ?: RoomAct.Home.glow) }
}

/** The light a wallpaper throws from the room's TV, and the picture itself (small), for [RoomFront]. */
@Composable
internal fun rememberRoomLight(profile: HomeProfile?): androidx.compose.ui.graphics.Color {
    val context = LocalContext.current
    val key = profile?.let { roomWallpaper(it) } ?: "deepblue"
    val worn by produceState(RoomPictures.cached(key), key) { value = RoomPictures.cached(key) ?: RoomPictures.load(context, key) }
    return remember(worn) { androidx.compose.ui.graphics.Color(worn?.let { tintOf(it) } ?: RoomAct.Home.glow) }
}

private fun argb(c: androidx.compose.ui.graphics.Color): Int =
    android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())

/** The hour outside [t] seconds into the act; null as it really is. The evening act lets the sun go down in the window too. */
private fun RoomScene.outside(t: Float): Float? = when {
    act != RoomAct.Turn -> act.hour
    // (a time to choose: the window as it is then)
    value != null -> when (value) { "sunset" -> 0.5f; "sunset+1" -> 0.78f; else -> 1f }
    else -> { val q = (t / 6f) % 1f; if (q < 0.3f) 0.12f else if (q < 0.62f) 0.5f else 0.95f }
}

/** Which look the TV is on, [t] seconds in: the one worn for three seconds first, then the others in turn, and back to it. */
private fun looksAt(t: Float): Float = if (t < 3f) 0.999f * (t / 3f) else 1f + (t - 3f) * 0.42f

/** The light the TV throws into the room: the wallpaper's own colour, unless the act has a light of its own. */
private fun RoomScene.light(t: Float, tints: List<Int>): Int = when {
    act == RoomAct.Saver && value == "Night Drive" -> 0xFFB04CE8.toInt()
    tints.isEmpty() -> act.glow
    act == RoomAct.Looks -> tints[looksAt(t).toInt() % tints.size]
    act.glow == RoomAct.Home.glow || (act == RoomAct.Saver && value != null && value != "Neon Skyline") || (act == RoomAct.Late && value != "same") -> tints[0]
    else -> act.glow
}

/**
 * The light of [profile]'s Home, 0xRRGGBB, for what is lit by it outside the TV (the phone's page):
 * its own picture's, or its wallpaper's. Null for Deep Blue by the clock, which everything of ours
 * is made in. Reads a picture: never on the main thread.
 */
internal fun homeLight(context: android.content.Context, profile: HomeProfile): Int? {
    profile.background?.let { path ->
        val own = if (isVideo(path)) com.lumera.app.dream.DreamVideo.frameOf(java.io.File(path), 320) else decodeSampled(java.io.File(path), 180)?.asAndroidBitmap()
        // (a frame that lives on the GPU can't be read: a copy that can)
        val read = own?.let { if (it.config == android.graphics.Bitmap.Config.HARDWARE) it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else it }
        if (read != null) return tintOf(read) and 0xFFFFFF
    }
    val key = roomWallpaper(profile)
    if (key == "deepblue") return null
    return roomPicture(context.applicationContext, key)?.asAndroidBitmap()
        ?.let { if (it.config == android.graphics.Bitmap.Config.HARDWARE) it.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else it }
        ?.let { tintOf(it) and 0xFFFFFF }
}

/** A picture's own light: its brightest, most coloured parts, lifted to a lamp's strength. */
private fun tintOf(b: android.graphics.Bitmap): Int = runCatching {
    var r = 0f; var g = 0f; var bl = 0f; var sum = 0f
    val hsv = FloatArray(3)
    for (yy in 0 until 12) for (xx in 0 until 20) {
        val c = b.getPixel(b.width * (2 * xx + 1) / 40, b.height * (2 * yy + 1) / 24)
        android.graphics.Color.colorToHSV(c, hsv)
        // (its middle counts most: that is where our pictures keep their light)
        val dx = (xx - 9.5f) / 10f; val dy = (yy - 5.5f) / 7f
        val w = (0.02f + hsv[1] * hsv[2] * hsv[2]) * kotlin.math.exp(-4f * (dx * dx + dy * dy))
        r += w * android.graphics.Color.red(c); g += w * android.graphics.Color.green(c); bl += w * android.graphics.Color.blue(c); sum += w
    }
    android.graphics.Color.colorToHSV(android.graphics.Color.rgb((r / sum).toInt(), (g / sum).toInt(), (bl / sum).toInt()), hsv)
    hsv[1] = (hsv[1] * 1.25f).coerceIn(0.35f, 0.72f); hsv[2] = 1f
    android.graphics.Color.HSVToColor(hsv)
}.getOrDefault(RoomAct.Home.glow)

/** The hour outside as the room draws it: 0 full day, 0.5 the sun on the horizon, 1 night. */
private object RoomHour {
    fun now(millis: Long = System.currentTimeMillis()): Float = runCatching {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
        val at = cal.get(java.util.Calendar.HOUR_OF_DAY) + cal.get(java.util.Calendar.MINUTE) / 60.0
        val (rise, set) = DeepBlueTide.sunTimes(cal.get(java.util.Calendar.DAY_OF_YEAR), cal.timeZone.getOffset(millis) / 3_600_000.0)
        // (an hour and a half each side of the horizon for the light to turn)
        val up = minOf(at - rise, set - at)
        (0.5 - up / 3.0).coerceIn(0.0, 1.0).toFloat()
    }.getOrDefault(0.7f)
}

/** The wallpapers the room's TV shows, small, from the theme picker's own cards. */
private object RoomPictures {
    fun cached(key: String): android.graphics.Bitmap? = roomPicture(null, key)?.asAndroidBitmap()
    suspend fun load(context: android.content.Context, key: String): android.graphics.Bitmap? = cached(key)
        ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { roomPicture(context.applicationContext, key)?.asAndroidBitmap() }

    fun others(worn: String): List<String> = listOf("deepblue:golden", "sakuratree", "synthwave", "falls", "deepblue:dusk").filter { it != worn }.take(3)
}

/** What moves in the room, as it stands this frame. */
private class RoomState(
    val hour: Float, val dark: Float, val asleep: Float, val pad: Float, val phone: Float, val lift: Float,
    val worn: android.graphics.Bitmap?, val others: List<android.graphics.Bitmap>, val glow: Int, val people: List<RoomPerson>
)

private fun roomPeople(faces: List<HomeProfile>, here: HomeProfile?, photos: Map<String, android.graphics.Bitmap>): List<RoomPerson> = faces.take(4).mapIndexed { i, p ->
    RoomPerson(p.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "\u2022", argb(faceColours(i).first), p.id == here?.id, photos[p.id])
}

/** Someone with a Home on the box, as the room's TV shows them. */
private class RoomPerson(val letter: String, val color: Int, val here: Boolean, val photo: android.graphics.Bitmap?)

// ---- colours and curves ----

private fun ease(t: Float): Float = if (t <= 0f) 0f else if (t >= 1f) 1f else t * t * (3f - 2f * t)
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun a(c: Int, alpha: Float): Int = (c and 0xFFFFFF) or ((alpha.coerceIn(0f, 1f) * 255f).toInt() shl 24)
private fun mixC(x: Int, y: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    fun ch(s: Int) = mix((x shr s and 255).toFloat(), (y shr s and 255).toFloat(), k).toInt() and 255
    return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}
private fun rgb(hex: Int): Int = hex or 0xFF000000.toInt()
private const val WHITE = -1
private const val NEON = 0xFFFF4FA3.toInt()
private const val CYAN = 0xFF3EF0FF.toInt()

private const val W = 4f
private const val D = 4f
private const val H = 2.75f
private const val COS = 0.8660254f

/** The TV's screen in its own units, inside the frame. */
private const val TV_W = 302f
private const val TV_H = 165.5f
/** The set against those units: as large as its wall takes (round 62 found it small from the sofa). */
private const val TV_K = 1.12f

/**
 * The room's pen: Android's own canvas, with the room's oblique space on it ([px]: a place in the
 * room, x to the right along the window's wall, y to the left along the TV's, z up; four units a wall).
 */
private class RoomPen(context: android.content.Context) {
    private lateinit var c: Pad
    private var s = 43f
    private var ox = 0f
    private var oy = 0f
    /** Pixels for one of the drawing's own points. */
    private var u = 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val box = RectF()
    private val m = Matrix()
    private val mv = FloatArray(9)
    private val medium = runCatching { ResourcesCompat.getFont(context, R.font.outfit_medium) }.getOrNull() ?: Typeface.DEFAULT
    private val heavy = runCatching { ResourcesCompat.getFont(context, R.font.outfit_bold) }.getOrNull() ?: Typeface.DEFAULT_BOLD
    private val sign = runCatching { ResourcesCompat.getFont(context, R.font.neon_jp) }.getOrNull() ?: Typeface.DEFAULT
    init { QuietShoal.ready(context) }
    private val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT)

    /** Onto [canvas], [width] wide, the room's own frame [top] points down in it. */
    fun on(canvas: Pad, width: Float, density: Float, top: Float = 0f): RoomPen {
        c = canvas
        s = 42.2f * density
        u = density
        ox = width / 2f
        oy = (123.5f + top) * density
        return this
    }

    // ---- the pen's strokes ----

    private fun x(x: Float, y: Float) = ox + (x - y) * COS * s
    private fun y(x: Float, y: Float, z: Float) = oy + (x + y) * 0.5f * s - z * s
    private fun plain(color: Int): Paint { p.shader = null; p.style = Paint.Style.FILL; p.color = color; return p }
    private fun line(color: Int, w: Float): Paint { p.shader = null; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = w; p.color = color; return p }
    private fun shade(sh: Shader): Paint { p.style = Paint.Style.FILL; p.color = WHITE; p.shader = sh; return p }
    private fun lin(x0: Float, y0: Float, x1: Float, y1: Float, vararg cs: Int): Paint = shade(LinearGradient(x0, y0, x1, y1, cs, null, Shader.TileMode.CLAMP))
    private fun lin3(x0: Float, y0: Float, x1: Float, y1: Float, a: Int, b: Int, d: Int, at: Float): Paint =
        shade(LinearGradient(x0, y0, x1, y1, intArrayOf(a, b, d), floatArrayOf(0f, at, 1f), Shader.TileMode.CLAMP))
    private fun rad(cx: Float, cy: Float, r: Float, inner: Int, outer: Int): Paint = shade(RadialGradient(cx, cy, r.coerceAtLeast(0.01f), inner, outer, Shader.TileMode.CLAMP))

    /** A shape by its corners in the room (x, y, z three by three). */
    private fun shape(vararg v: Float): Path {
        path.rewind()
        var i = 0
        while (i < v.size) {
            val px = x(v[i], v[i + 1]); val py = y(v[i], v[i + 1], v[i + 2])
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            i += 3
        }
        path.close()
        return path
    }

    private fun face(q: Paint, vararg v: Float) = c.drawPath(shape(*v), q)

    /** The two sides and the top of a box standing in the room. */
    private fun block(x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float, top: Int, left: Int, right: Int) {
        face(plain(left), x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0)
        face(plain(right), x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0)
        face(plain(top), x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1)
    }

    /** Drawing flat on the TV's wall: 100 units a room unit, from [y1] and [z1] rightwards and down. */
    private inline fun onLeft(at: Float, y1: Float, z1: Float, f: () -> Unit) = plane(x(at, y1), y(at, y1, z1), -0.5f, f)
    private inline fun onRight(at: Float, x0: Float, z1: Float, f: () -> Unit) = plane(x(x0, at), y(x0, at, z1), 0.5f, f)
    private inline fun plane(px: Float, py: Float, skew: Float, f: () -> Unit) {
        c.save()
        val k = s / 100f
        mv[0] = COS * k; mv[1] = 0f; mv[2] = px
        mv[3] = skew * k; mv[4] = k; mv[5] = py
        mv[6] = 0f; mv[7] = 0f; mv[8] = 1f
        m.setValues(mv)
        c.concat(m)
        f()
        c.restore()
    }

    /** Drawing upright at a place in the room, in points. */
    private inline fun at(px: Float, py: Float, pz: Float, f: () -> Unit) {
        c.save()
        c.translate(x(px, py), y(px, py, pz))
        c.scale(u, u)
        f()
        c.restore()
    }

    private fun rr(l: Float, t: Float, w: Float, h: Float, r: Float, q: Paint) { box.set(l, t, l + w, t + h); c.drawRoundRect(box, r, r, q) }
    private fun oval(cx: Float, cy: Float, rx: Float, ry: Float, q: Paint) { box.set(cx - rx, cy - ry, cx + rx, cy + ry); c.drawOval(box, q) }
    private fun arc(cx: Float, cy: Float, r: Float, from: Float, sweep: Float, q: Paint) { box.set(cx - r, cy - r, cx + r, cy + r); c.drawArc(box, from, sweep, false, q) }

    private fun words(t: String, wx: Float, wy: Float, size: Float, color: Int, bold: Boolean = false, centred: Boolean = false, face: Typeface? = null, glow: Int = 0, alpha: Float = 1f) {
        p.shader = null
        p.style = Paint.Style.FILL
        p.typeface = face ?: if (bold) heavy else medium
        p.textSize = size
        p.textAlign = if (centred) Paint.Align.CENTER else Paint.Align.LEFT
        p.color = a(color, (color ushr 24) / 255f * alpha)
        if (glow != 0) p.setShadowLayer(size * 0.36f, 0f, 0f, a(glow, 0.9f * alpha))
        // (heavier than the bold face alone: at the room's size the two weights were one to the eye)
        if (bold) { p.style = Paint.Style.FILL_AND_STROKE; p.strokeWidth = size * 0.045f }
        c.drawText(t, wx, wy, p)
        if (bold) p.style = Paint.Style.FILL
        if (glow != 0) p.clearShadowLayer()
    }

    // ---- what stands still ----

    fun room(hour: Float, dark: Float, glow: Int, sky: WeatherKind?) {
        // (no sun on the floor and less day in the room under rain, snow or fog)
        val shut = !open(sky)
        val day = (1f - ease(hour * 1.5f)) * (if (shut) 0.45f else 1f)
        val l = 1f - dark * 0.6f
        fun wall(deep: Int, lit: Int) = mixC(mixC(rgb(deep), rgb(lit), l), rgb(0x9FC4FF), day * 0.22f)
        // its shadow on the sea under it
        c.save()
        c.translate(x(2.2f, 2.2f), y(2.2f, 2.2f, -0.8f)); c.scale(1f, 0.42f)
        c.drawCircle(0f, 0f, s * 4.3f, rad(0f, 0f, s * 4.3f, 0x9E020618.toInt(), 0x00020618))
        c.restore()
        // the slab and the floor
        face(lin(x(0f, D), 0f, x(W, D), 0f, rgb(0x131F57), rgb(0x0C1540)), 0f, D, 0f, W, D, 0f, W, D, -0.22f, 0f, D, -0.22f)
        face(lin(x(W, D), 0f, x(W, 0f), 0f, rgb(0x0A1136), rgb(0x121D55)), W, 0f, 0f, W, D, 0f, W, D, -0.22f, W, 0f, -0.22f)
        face(lin(0f, y(0f, 0f, 0f), 0f, y(W, D, 0f), wall(0x050918, 0x1C2C73), wall(0x04081A, 0x101B52)), 0f, 0f, 0f, W, 0f, 0f, W, D, 0f, 0f, D, 0f)
        for (i in 1..7) c.drawLine(x(0f, i * 0.5f), y(0f, i * 0.5f, 0f), x(W, i * 0.5f), y(W, i * 0.5f, 0f), line(0x0BFFFFFF, u))
        // the walls, their thickness cut above
        face(lin(x(0f, D), y(0f, D, H), x(0f, 0f), y(0f, 0f, 0f), wall(0x070B22, 0x24317F), wall(0x050818, 0x141E5A)), 0f, 0f, 0f, 0f, D, 0f, 0f, D, H, 0f, 0f, H)
        face(lin(x(W, 0f), y(W, 0f, H), x(0f, 0f), y(0f, 0f, 0f), wall(0x080B26, 0x2B2F86), wall(0x060922, 0x1A2468)), 0f, 0f, 0f, W, 0f, 0f, W, 0f, H, 0f, 0f, H)
        val t = 0.13f
        face(plain(mixC(rgb(0x4453B4), rgb(0x232C66), dark)), 0f, D, H, 0f, 0f, H, -t, -t, H, -t, D, H)
        face(plain(mixC(rgb(0x5361C6), rgb(0x2A3472), dark)), 0f, 0f, H, W, 0f, H, W, -t, H, -t, -t, H)
        face(lin(0f, y(0f, D, H), 0f, y(0f, D, 0f), mixC(rgb(0x3443A0), rgb(0x1B2358), dark), rgb(0x141E5A)), -t, D, H, 0f, D, H, 0f, D, -0.22f, -t, D, -0.22f)
        face(lin(0f, y(W, 0f, H), 0f, y(W, 0f, 0f), mixC(rgb(0x3B49A8), rgb(0x1E265C), dark), rgb(0x17225F)), W, -t, H, W, 0f, H, W, 0f, -0.22f, W, -t, -0.22f)
        // the corner's shade and the wash of the neon under the ceiling, in the walls' own planes
        val wash = 0.26f * (1f - dark * 0.8f)
        onLeft(0f, D, H) {
            c.drawRect(D * 100 - 90, 0f, D * 100, H * 100, lin(D * 100 - 90, 0f, D * 100, 0f, 0x00030618, 0x61030618))
            c.drawRect(0f, 14f, D * 100, 125f, lin3(0f, 14f, 0f, 125f, a(NEON, wash), a(NEON, wash * 0.35f), a(NEON, 0f), 0.4f))
        }
        onRight(0f, 0f, H) {
            c.drawRect(0f, 0f, 90f, H * 100, lin(0f, 0f, 90f, 0f, 0x61030618, 0x00030618))
            c.drawRect(0f, 14f, W * 100, 125f, lin3(0f, 14f, 0f, 125f, a(NEON, wash), a(NEON, wash * 0.35f), a(NEON, 0f), 0.4f))
        }
        onRight(0f, 1.05f, 2.3f) { window(235f, 135f, hour, sky) }
        // the neon tube under the ceiling
        path.rewind()
        path.moveTo(x(0.02f, D - 0.12f), y(0.02f, D - 0.12f, H - 0.14f)); path.lineTo(x(0.02f, 0.02f), y(0.02f, 0.02f, H - 0.14f)); path.lineTo(x(W - 0.12f, 0.02f), y(W - 0.12f, 0.02f, H - 0.14f))
        val lit = 1f - dark * 0.86f
        for ((w, al) in listOf(13f to 0.07f, 8f to 0.13f, 4.6f to 0.28f, 2.1f to 0.95f)) c.drawPath(path, line(a(if (w < 3f) mixC(NEON, WHITE, 0.25f) else NEON, al * lit), w * u))
        // the city's light on the floor
        val m = ease((hour - 0.6f) / 0.4f)
        val sun = 0.42f * day + 0.07f * m
        if (sun > 0.01f) {
            val warm = if (day > m) rgb(0xFFE9BE) else rgb(0xA9C8FF)
            for ((u0, u1) in listOf(1.12f to 2.16f, 2.3f to 3.32f))
                face(lin(x(1.6f, 0.55f), y(1.6f, 0.55f, 0f), x(1.2f, 2.35f), y(1.2f, 2.35f, 0f), a(warm, sun * 0.8f), a(warm, 0f)), u0 - 0.1f, 0.55f, 0f, u1 - 0.1f, 0.55f, 0f, u1 - 0.75f, 2.35f, 0f, u0 - 0.75f, 2.35f, 0f)
        }
        // Tokyo, in neon beside the window
        onRight(0f, 0.28f, 2.32f) {
            val on = 1f - dark * 0.55f
            words("東", 30f, 46f, 44f, rgb(0xDFFCFF), centred = true, face = sign, glow = CYAN, alpha = 0.96f * on)
            words("京", 30f, 98f, 44f, rgb(0xDFFCFF), centred = true, face = sign, glow = CYAN, alpha = 0.96f * on)
            rr(0f, -4f, 60f, 116f, 12f, line(a(CYAN, 0.16f * on), 7f))
            rr(0f, -4f, 60f, 116f, 12f, line(a(CYAN, 0.6f * on), 2.4f))
        }
        // the TV's light on the wall and over the floor
        val shine = 1f - ease((dark - 0.5f) * 2f) * 0.94f
        c.save()
        c.clipPath(shape(0f, 0f, 0f, 0f, D, 0f, 0f, D, H, 0f, 0f, H))
        c.drawCircle(x(0f, 1.95f), y(0f, 1.95f, 1.45f), s * 2.7f, rad(x(0f, 1.95f), y(0f, 1.95f, 1.45f), s * 2.7f, a(glow, 0.34f * shine), a(glow, 0f)))
        c.restore()
        c.save()
        c.clipPath(shape(0f, 0f, 0f, W, 0f, 0f, W, D, 0f, 0f, D, 0f))
        c.translate(x(1.2f, 1.95f), y(1.2f, 1.95f, 0f)); c.scale(1f, 0.55f)
        c.drawCircle(0f, 0f, s * 3f, rad(0f, 0f, s * 3f, a(glow, 0.4f * shine), a(glow, 0f)))
        c.restore()
        // the shelf, the speakers, the TV's frame
        val f = dark * 0.45f
        fun wood(cc: Int) = mixC(rgb(cc), rgb(0x080C26), f)
        block(0f, 0.6f, 0.4f, 3.5f, 0.1f, 0.36f, wood(0x3444A4), wood(0x1D2A6E), wood(0x253488))
        face(plain(0x80020514.toInt()), 0.6f, 0.45f, 0.1f, 0.6f, 3.45f, 0.1f, 0.6f, 3.45f, 0f, 0.6f, 0.45f, 0f)
        face(plain(rgb(0x2A3166)), 0.1f, 3.56f, 2.45f, 0.1f, 0.44f, 2.45f, 0f, 0.44f, 2.45f, 0f, 3.56f, 2.45f)
        face(plain(rgb(0x05081A)), 0.1f, 3.56f, 2.45f, 0f, 3.56f, 2.45f, 0f, 3.56f, 0.745f, 0.1f, 3.56f, 0.745f)
        for (side in listOf(0.55f, 3.0f)) {
            block(0.16f, 0.48f, side, side + 0.3f, 0.36f, 0.78f, wood(0x252E6E), wood(0x131A48), wood(0x1A2258))
            at(0.48f, side + 0.15f, 0.58f) {
                c.rotate(18f)
                oval(0f, 0f, 4.2f, 5.2f, plain(rgb(0x070B26))); oval(0f, 0f, 4.2f, 5.2f, line(0x8078A0FF.toInt(), 1f))
            }
        }
        // the rug, the table
        c.save()
        c.translate(x(2.3f, 2.2f), y(2.3f, 2.2f, 0.01f)); c.scale(1f, 0.577f)
        c.drawCircle(0f, 0f, s * 1.62f, plain(a(rgb(0x6B3FA8), 0.42f * (1f - dark * 0.4f))))
        c.drawCircle(0f, 0f, s * 1.42f, line(a(rgb(0xFF8BD0), 0.42f * (1f - dark * 0.5f)), 2f * u))
        c.restore()
        shadow(2f, 1.95f, 1f, 0.35f)
        block(1.5f, 2.4f, 1.3f, 2.55f, 0.26f, 0.34f, wood(0x4A57B8), wood(0x27337F), wood(0x303E96))
        for ((q, r) in listOf(1.54f to 2.45f, 2.3f to 2.45f, 2.3f to 1.34f)) block(q, q + 0.06f, r, r + 0.06f, 0f, 0.26f, wood(0x27337F), wood(0x1B2563), wood(0x222D74))
        cushion(3.05f, 2.95f, f)
        // (the pot and its shade; the leaves sway above it)
        shadow(3.62f, 0.38f, 0.5f, 0.4f)
        at(3.62f, 0.38f, 0f) {
            path.rewind(); path.moveTo(-9f, -20f); path.lineTo(9f, -20f); path.lineTo(6.5f, -1f); path.quadTo(0f, 3f, -6.5f, -1f); path.close()
            c.drawPath(path, plain(wood(0xE0709A))); oval(0f, -20f, 9.4f, 3.6f, plain(wood(0xF391B4)))
        }
    }

    // ---- the same room, straight at the TV, in points of a 420 x 354 sheet (the room's own frame 48, 26 in it) ----

    fun front(dark: Float, glow: Int) {
        val l = 1f - dark * 0.6f
        fun wall(deep: Int, lit: Int) = mixC(rgb(deep), rgb(lit), l)
        val foot = 247f; val x0 = -48f; val x1 = 372f; val y0 = -26f; val y1 = 328f
        c.save()
        c.scale(u, u); c.translate(48f, 26f)
        c.drawRect(x0, y0, x1, foot, lin(0f, y0, 0f, foot, wall(0x080B26, 0x2A3390), wall(0x050818, 0x141E5A)))
        c.drawRect(x0, foot, x1, y1, lin(0f, foot, 0f, y1, wall(0x050918, 0x1A2869), wall(0x04081A, 0x0E1746)))
        // the floor's boards, run towards the wall
        for (i in -7..7) c.drawLine(162f + i * 32f, foot, 162f + i * 66f, y1, line(0x10FFFFFF, 1f))
        c.drawRect(x0, foot - 14f, x1, foot, lin(0f, foot - 14f, 0f, foot, 0x00030618, 0x5C030618))
        // the neon tube under the ceiling, and its wash down the wall
        val wash = 0.3f * (1f - dark * 0.8f); val lit = 1f - dark * 0.86f
        c.drawRect(x0, 6f, x1, 112f, lin3(0f, 6f, 0f, 112f, a(NEON, wash), a(NEON, wash * 0.35f), a(NEON, 0f), 0.4f))
        for ((w, al) in listOf(15f to 0.07f, 9f to 0.13f, 5f to 0.28f, 2.2f to 0.95f)) c.drawLine(x0, 6f, x1, 6f, line(a(if (w < 3f) mixC(NEON, WHITE, 0.25f) else NEON, al * lit), w))
        // the TV's light on the wall behind it and over the floor before it
        val shine = 1f - ease((dark - 0.5f) * 2f) * 0.94f
        c.save(); c.clipRect(x0, y0, x1, foot)
        c.drawCircle(162f, 116f, 236f, rad(162f, 116f, 236f, a(glow, 0.62f * shine), a(glow, 0f)))
        c.restore()
        c.save(); c.clipRect(x0, foot, x1, y1); c.translate(162f, foot + 8f); c.scale(1f, 0.32f)
        c.drawCircle(0f, 0f, 224f, rad(0f, 0f, 224f, a(glow, 0.6f * shine), a(glow, 0f)))
        c.restore()
        // the shelf, the box on it with its light
        fun wood(cc: Int) = mixC(rgb(cc), rgb(0x080C26), dark * 0.45f)
        oval(162f, 250f, 150f, 7f, plain(0x66020514))
        for (q in floatArrayOf(44f, 272f)) c.drawRect(q, 226f, q + 7f, 249f, plain(wood(0x1B2563)))
        rr(26f, 213f, 272f, 16f, 3f, lin(0f, 213f, 0f, 229f, wood(0x34449E), wood(0x1D2A6E)))
        c.drawRect(28f, 213f, 296f, 214.4f, plain(a(mixC(glow, WHITE, 0.4f), 0.5f * shine)))
        rr(132f, 203.5f, 60f, 9.5f, 2.4f, plain(rgb(0x0B1030))); c.drawRect(134f, 203.5f, 190f, 204.6f, plain(a(WHITE, 0.16f)))
        c.drawCircle(184f, 208.6f, 7f, rad(184f, 208.6f, 7f, a(CYAN, 0.8f), a(CYAN, 0f))); c.drawCircle(184f, 208.6f, 1.6f, plain(rgb(0x8FF7FF)))
        // its edges melt into the night: no frame round it, one is standing in it
        for (side in 0..3) {
            val sh = when (side) {
                0 -> LinearGradient(x0, 0f, 22f, 0f, 0, WHITE, Shader.TileMode.CLAMP)
                1 -> LinearGradient(296f, 0f, 350f, 0f, WHITE, 0, Shader.TileMode.CLAMP)
                2 -> LinearGradient(0f, y0, 0f, 4f, 0, WHITE, Shader.TileMode.CLAMP)
                else -> LinearGradient(0f, 268f, 0f, y1, WHITE, 0, Shader.TileMode.CLAMP)
            }
            mask.shader = sh
            c.drawRect(x0, y0, x1, y1, mask)
        }
        // the TV's frame, whole
        rr(8f, 26f, 308f, 176.75f, 8f, plain(rgb(0x04071A)))
        c.restore()
    }

    private val mask = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }

    /** What stands before the TV and moves a little: the plant at the left, the cat on its cushion at the right. */
    fun frontLive(t: Float, glow: Int, dark: Float, cat: Float = 250f) {
        c.save()
        c.scale(u, u)
        // a breath of the room in the glass, and its rim
        c.save(); c.clipRect(12f, 30f, 312f, 198.75f)
        path.rewind(); path.moveTo(62f, 30f); path.lineTo(120f, 30f); path.lineTo(48f, 199f); path.lineTo(-10f, 199f); path.close()
        c.drawPath(path, plain(0x08FFFFFF)); c.restore()
        rr(8.7f, 26.7f, 306.6f, 175.35f, 7.6f, line(0x38FFFFFF, 1.2f))
        val dim = dark * 0.45f
        c.save(); c.translate(34f, 296f)
        oval(2f, 1f, 26f, 6f, plain(0x59020414)); c.scale(1.36f, 1.36f)
        path.rewind(); path.moveTo(-9f, -20f); path.lineTo(9f, -20f); path.lineTo(6.5f, -1f); path.quadTo(0f, 3f, -6.5f, -1f); path.close()
        c.drawPath(path, plain(mixC(rgb(0xB9567F), rgb(0x080C26), dim))); oval(0f, -20f, 9.4f, 2.6f, plain(mixC(rgb(0xD9789F), rgb(0x080C26), dim)))
        foliage(t)
        c.restore()
        c.save(); c.translate(cat, 293f)
        oval(2f, 5f, 54f, 10f, plain(0x59020414))
        oval(0f, 1f, 46f, 11f, plain(mixC(rgb(0x8E3F86), rgb(0x0A0C26), dim))); oval(0f, -3f, 46f, 10f, plain(mixC(rgb(0xC25FA8), rgb(0x0A0C26), dim)))
        oval(0f, -3f, 38f, 7.4f, line(0x59FFBEE6, 1.2f))
        c.translate(0f, -8f); c.scale(1.5f, 1.5f)
        // (lit from before it: the TV's light all along its back's edge)
        val edge = mixC(mixC(glow, WHITE, 0.4f), rgb(0x0B0F2A), dark * 0.8f)
        for ((dx, dy) in listOf(-0.75f to -0.5f, 0.75f to -0.5f, 0f to -1.1f)) { c.save(); c.translate(dx, dy); catBody(0f, t, false, edge, 0); c.restore() }
        catBody(0f, t, false, rim = 0, dusk = 0.3f + 0.4f * dark)
        c.restore()
        c.restore()
    }

    private fun shadow(px: Float, py: Float, r: Float, al: Float) {
        c.save()
        c.translate(x(px, py), y(px, py, 0f)); c.scale(1f, 0.577f)
        c.drawCircle(0f, 0f, s * r, rad(0f, 0f, s * r, a(0x020414, al), 0x00020414))
        c.restore()
    }

    private fun cushion(px: Float, py: Float, dim: Float) {
        shadow(px, py, 0.95f, 0.45f)
        c.save()
        c.translate(x(px, py), y(px, py, 0.12f)); c.scale(1f, 0.6f)
        c.drawCircle(0f, 9f * u, s * 0.62f, plain(mixC(rgb(0x8E3F86), rgb(0x0A0C26), dim)))
        c.drawCircle(0f, 0f, s * 0.62f, plain(mixC(rgb(0xC25FA8), rgb(0x0A0C26), dim)))
        c.drawCircle(0f, 0f, s * 0.5f, line(0x59FFBEE6, 1.4f * u))
        c.restore()
    }

    private val sky = arrayOf(
        intArrayOf(rgb(0x3E8BE0), rgb(0x7DB9F2), rgb(0xCFE8FF)), intArrayOf(rgb(0x2B1B6B), rgb(0xB0418F), rgb(0xFF9A62)), intArrayOf(rgb(0x070C2E), rgb(0x1A1F63), rgb(0x5A2E8C))
    )

    private fun byHour(day: Int, dusk: Int, night: Int, h: Float) = if (h < 0.5f) mixC(day, dusk, h * 2f) else mixC(dusk, night, (h - 0.5f) * 2f)

    /** The city outside, at [h]; a tower, three rows of houses, their windows lit as the sun goes. */
    private fun window(w: Float, h: Float, hour: Float, now: WeatherKind?) {
        rr(-6f, -6f, w + 12f, h + 12f, 5f, plain(rgb(0x0A1030)))
        c.save()
        c.clipRect(0f, 0f, w, h)
        c.drawRect(0f, 0f, w, h, lin3(0f, 0f, 0f, h, byHour(sky[0][0], sky[1][0], sky[2][0], hour), byHour(sky[0][1], sky[1][1], sky[2][1], hour), byHour(sky[0][2], sky[1][2], sky[2][2], hour), 0.6f))
        val open = open(now)
        if (hour < 0.85f && open) {
            val sx = w * 0.66f; val sy = mix(h * 0.18f, h * 1.15f, ease(hour * 1.35f))
            c.drawCircle(sx, sy, 60f, rad(sx, sy, 60f, 0x8CFFF0C8.toInt(), 0x00FFC878)); c.drawCircle(sx, sy, 15f, plain(rgb(0xFFF1C9)))
        }
        val moon = ease((hour - 0.55f) / 0.45f)
        if (moon > 0f && open) {
            val mx = w * 0.24f; val my = mix(h * 0.8f, h * 0.24f, moon)
            c.drawCircle(mx, my, 40f, rad(mx, my, 40f, a(rgb(0xDCE6FF), 0.35f * moon), 0x00DCE6FF)); c.drawCircle(mx, my, 10f, plain(a(rgb(0xF2F5FF), moon)))
            for (i in 0 until 16) c.drawRect((i * 53 + 17) % w, (i * 29 + 5) % (h * 0.5f), (i * 53 + 17) % w + 1.4f, (i * 29 + 5) % (h * 0.5f) + 1.4f, plain(a(WHITE, (0.3f + 0.05f * (i * 37 % 10)) * moon)))
        }
        val lights = ease((hour - 0.35f) * 2f)
        val lamp = intArrayOf(rgb(0xFFD68C), rgb(0x78EBFF), rgb(0xFF78C8), rgb(0xFFF0D2))
        val tops = floatArrayOf(0.42f, 0.58f, 0.76f); val wide = floatArrayOf(24f, 19f, 26f)
        val walls = arrayOf(
            intArrayOf(rgb(0xA9CBEF), rgb(0x6B3F8E), rgb(0x1B1F55)), intArrayOf(rgb(0x7FA8DC), rgb(0x43286F), rgb(0x12153F)), intArrayOf(rgb(0x4E79B8), rgb(0x241748), rgb(0x090B28))
        )
        for (row in 0..2) {
            if (row == 2) tower(w, h, hour)
            val fill = byHour(walls[row][0], walls[row][1], walls[row][2], hour)
            var hx = -4f; var i = row * 7
            while (hx < w) {
                val hh = h * (1f - tops[row]) * (0.55f + 0.6f * ((i * 73 % 17) / 17f)) + (if (row == 0) h * 0.12f else 0f)
                val ww = wide[row] * (0.7f + 0.5f * ((i * 31 % 11) / 11f))
                c.drawRect(hx, h - hh, hx + ww - 1.5f, h, plain(fill))
                if (lights > 0f && row > 0) {
                    var wy = h - hh + 4f
                    while (wy < h - 3f) {
                        var wx = hx + 3f
                        while (wx < hx + ww - 5f) {
                            val r = (wx.toInt() * 13 + wy.toInt() * 7 + i * 5) % 11
                            if (r in 0..3) c.drawRect(wx, wy, wx + 2.2f, wy + 2.6f, plain(a(lamp[r], 0.75f * lights)))
                            wx += 5f
                        }
                        wy += 6f
                    }
                }
                if (row == 1 && i % 4 == 1 && lights > 0f) c.drawRect(hx + ww - 6f, h - hh + 3f, hx + ww - 3.4f, h - hh + 3f + hh * 0.4f, plain(a(intArrayOf(NEON, CYAN, rgb(0xB45CFF))[i % 3], 0.9f * lights)))
                hx += ww; i++
            }
        }
        weather(w, h, hour, now)
        path.rewind(); path.moveTo(w * 0.1f, 0f); path.lineTo(w * 0.24f, 0f); path.lineTo(w * 0.08f, h); path.lineTo(-w * 0.06f, h); path.close()
        c.drawPath(path, plain(0x12FFFFFF))
        c.restore()
        c.drawRect(w / 2 - 2.5f, 0f, w / 2 + 2.5f, h, plain(rgb(0x4452AC)))
        box.set(-2.5f, -2.5f, w + 2.5f, h + 2.5f); c.drawRect(box, line(rgb(0x5564C4), 5f))
        c.drawRect(-9f, h + 3f, w + 9f, h + 9f, plain(rgb(0x6675D6)))
    }

    /** Whether the sun and the moon get through. */
    private fun open(now: WeatherKind?) = now == null || now == WeatherKind.Clear || now == WeatherKind.Clouds

    /** What the weather does outside, over the city: a lid of cloud, rain down the glass, snow, fog. */
    private fun weather(w: Float, h: Float, hour: Float, now: WeatherKind?) {
        if (now == null || now == WeatherKind.Clear) return
        val lid = byHour(if (open(now)) 0xFF9FB4CC.toInt() else 0xFF7288A8.toInt(), 0xFF5A4478.toInt(), 0xFF1C2350.toInt(), hour)
        val deep = when (now) { WeatherKind.Clouds -> 0.62f; WeatherKind.Fog -> 0.5f; WeatherKind.Storm -> 0.92f; else -> 0.8f }
        c.drawRect(0f, 0f, w, h, lin3(0f, 0f, 0f, h, a(lid, deep), a(lid, deep * 0.55f), a(lid, if (now == WeatherKind.Fog) 0.75f else 0.08f), 0.45f))
        // (its clouds: soft ovals in two rows, a little lighter at their backs)
        for (i in 0..6) {
            val cx = (i * 47 + 12) % (w + 30f); val cy = h * (0.07f + 0.05f * (i * 5 % 4)); val r = 26f + (i * 13 % 15)
            c.save(); c.translate(cx, cy); c.scale(1f, 0.36f)
            c.drawCircle(0f, 0f, r, rad(0f, 0f, r, a(mixC(lid, WHITE, 0.22f), 0.6f), a(lid, 0f))); c.restore()
        }
        when (now) {
            WeatherKind.Drizzle, WeatherKind.Rain, WeatherKind.Storm -> {
                val many = if (now == WeatherKind.Drizzle) 34 else 74
                for (i in 0 until many) {
                    val rx = (i * 67 + 9) % (w + 20f); val ry = (i * 41 + 3) % h; val len = 7f + (i * 7 % 9)
                    c.drawLine(rx, ry, rx - len * 0.28f, ry + len, line(a(0xE8F2FF, 0.32f + 0.07f * (i % 4)), 1.1f))
                }
                if (now == WeatherKind.Storm) { path.rewind(); path.moveTo(w * 0.8f, 0f); path.lineTo(w * 0.765f, h * 0.17f); path.lineTo(w * 0.79f, h * 0.18f); path.lineTo(w * 0.745f, h * 0.4f); c.drawPath(path, line(0xE6F2F4FF.toInt(), 1.8f)) }
            }
            WeatherKind.Snow -> {
                for (i in 0 until 60) { val r = 0.8f + (i * 7 % 5) * 0.32f; c.drawCircle((i * 71 + 5) % w, (i * 37 + 11) % h, r, plain(a(WHITE, 0.5f + 0.1f * (i % 5)))) }
                // (and lying on the sill)
                path.rewind(); path.moveTo(0f, h); path.lineTo(0f, h - 5f)
                for (i in 0..8) path.quadTo(w * (i + 0.5f) / 9f, h - 5f - (i * 5 % 4) * 1.4f - 2f, w * (i + 1f) / 9f, h - 5f)
                path.lineTo(w, h); path.close(); c.drawPath(path, plain(a(rgb(0xF3F7FF), 0.92f)))
            }
            else -> {}
        }
    }

    private fun tower(w: Float, h: Float, hour: Float) {
        val tx = w * 0.47f; val top = h * 0.2f
        val red = if (hour > 0.45f) rgb(0xFF7A3D) else rgb(0xD9583A)
        c.drawLine(tx, top, tx, top + 12f, line(red, 2f))
        path.rewind()
        path.moveTo(tx - 1.5f, top + 10f); path.quadTo(tx - 3f, h * 0.62f, tx - 15f, h)
        path.moveTo(tx + 1.5f, top + 10f); path.quadTo(tx + 3f, h * 0.62f, tx + 15f, h)
        c.drawPath(path, line(red, 2f))
        for (yy in floatArrayOf(0.42f, 0.55f, 0.68f, 0.8f)) { val r = (yy - 0.25f) * 13.6f; c.drawLine(tx - r, h * yy, tx + r, h * yy, line(red, 1.2f)) }
    }

    // ---- what moves ----

    fun live(from: RoomScene, now: RoomScene, before: Float, t: Float, k: Float, st: RoomState) {
        // the TV: the act before melting into this one
        onLeft(0.1f, 3.74f, 2.53f) {
            c.scale(TV_K, TV_K)
            rr(0f, 0f, 312f, 175.5f, 7f, plain(rgb(0x04071A)))
            c.save()
            c.translate(5f, 5f)
            path.rewind(); box.set(0f, 0f, TV_W, TV_H); path.addRoundRect(box, 4f, 4f, Path.Direction.CW)
            c.clipPath(path)
            if (k < 1f) { screen(from, before, st); val n = c.saveLayerAlpha(0f, 0f, TV_W, TV_H, (ease(k) * 255).toInt()); screen(now, t, st); c.restoreToCount(n) }
            else screen(now, t, st)
            // a breath of the room in the glass
            path.rewind(); path.moveTo(TV_W * 0.16f, 0f); path.lineTo(TV_W * 0.36f, 0f); path.lineTo(TV_W * 0.12f, TV_H); path.lineTo(-10f, TV_H); path.close()
            c.drawPath(path, plain(0x0AFFFFFF))
            c.restore()
            rr(0.7f, 0.7f, 310.6f, 174.1f, 7f, line(0x33FFFFFF, 1.4f))
        }
        if (now.act == RoomAct.Weather) onRight(0f, 1.05f, 2.3f) { falling(235f, 135f, t) }
        leaves(t)
        theBox(st.lift, t, now)
        if (now.act.sound && now.on && now.value != "off") sound(t, k)
        padOn(st.pad, t)
        phoneOn(st.phone, now, t)
        cat(st.asleep, t, now)
    }

    private fun falling(w: Float, h: Float, t: Float) {
        c.save(); c.clipRect(0f, 0f, w, h)
        val snow = ease((t % 6f - 2.6f) * 2f) * (1f - ease((t % 6f - 5.4f) * 2f))
        val rain = 1f - snow
        if (rain > 0f) for (i in 0 until 34) { val rx = (i * 41) % w; val ry = (t * 150f + i * 57) % (h + 20f) - 10f; c.drawLine(rx, ry, rx - 2f, ry + 9f, line(a(rgb(0xE6F2FF), 0.75f * rain), 1.2f)) }
        if (snow > 0f) for (i in 0 until 36) { val rx = (i * 41 + sin(t + i) * 6f) % w; val ry = (t * 26f + i * 37) % (h + 10f) - 5f; c.drawCircle(rx, ry, 1.6f + (i % 3) * 0.5f, plain(a(WHITE, 0.95f * snow))) }
        c.restore()
    }

    private fun leaves(t: Float) = at(3.62f, 0.38f, 0f) { foliage(t) }

    private fun foliage(t: Float) {
        fun leaf(turn: Float, l: Float, color: Int) {
            c.save(); c.translate(0f, -20f); c.rotate((turn + sin(t * 0.9f + turn * 3f) * 0.03f) * 57.3f)
            path.rewind(); path.moveTo(0f, 0f); path.quadTo(l * 0.26f, -l * 0.5f, 0f, -l); path.quadTo(-l * 0.26f, -l * 0.5f, 0f, 0f)
            c.drawPath(path, plain(rgb(color))); c.restore()
        }
        leaf(-0.95f, 32f, 0x1E7E74); leaf(0.95f, 32f, 0x1B6F6A); leaf(-0.5f, 43f, 0x2AA58A); leaf(0.55f, 41f, 0x259A86); leaf(0.02f, 50f, 0x38C39B)
    }

    private fun theBox(lift: Float, t: Float, now: RoomScene) {
        val up = lift * (0.62f + 0.03f * sin(t * 2f))
        if (lift > 0f) c.drawCircle(x(0.38f, 1.95f), y(0.38f, 1.95f, 0.5f), s * 1.05f, rad(x(0.38f, 1.95f), y(0.38f, 1.95f, 0.5f), s * 1.05f, a(CYAN, 0.55f * lift), a(CYAN, 0f)))
        block(0.18f, 0.54f, 1.65f, 2.25f, 0.36f + up, 0.48f + up, rgb(0x1E2654), rgb(0x0B1030), rgb(0x141B46))
        val beat = if (now.act == RoomAct.Update) 0.55f + 0.45f * sin(t * 5f) else 1f
        val lx = x(0.54f, 1.95f); val ly = y(0.54f, 1.95f, 0.42f + up)
        c.drawCircle(lx, ly, 7f * u, rad(lx, ly, 7f * u, a(CYAN, 0.75f * beat), a(CYAN, 0f))); c.drawCircle(lx, ly, 1.7f * u, plain(rgb(0x8FF7FF)))
    }

    private fun sound(t: Float, k: Float) {
        for (side in floatArrayOf(0.7f, 3.15f)) for (i in 0..2) {
            val q = (t * 0.8f + i / 3f) % 1f
            c.save()
            c.translate(x(0.48f, side) + q * s * 0.55f, y(0.48f, side, 0.58f) + q * s * 0.3f); c.rotate(20f); c.scale(0.8f, 1f)
            arc(0f, 0f, q * s * 0.75f, -62f, 124f, line(a(rgb(0x7FE9FF), 0.75f * (1f - q) * k), 2f * u))
            c.restore()
        }
    }

    private fun padOn(lit: Float, t: Float) = at(1.92f, 2.22f, 0.35f) {
        if (lit > 0f) c.drawCircle(0f, 0f, 28f, rad(0f, 0f, 28f, a(CYAN, 0.55f * lit), a(CYAN, 0f)))
        c.scale(1f, 0.7f); c.rotate(-26f)
        // (a rumble as it answers)
        if (lit > 0.9f && t % 4f < 0.35f) c.translate(sin(t * 90f) * 0.9f, 0f)
        oval(1f, 4f, 17f, 9f, plain(0x59000000))
        path.rewind(); path.moveTo(-10f, -7f); path.lineTo(10f, -7f); path.cubicTo(17f, -7f, 19f, 6f, 16f, 10f); path.cubicTo(12f, 12f, 9f, 4f, 6f, 4f)
        path.lineTo(-6f, 4f); path.cubicTo(-9f, 4f, -12f, 12f, -16f, 10f); path.cubicTo(-19f, 6f, -17f, -7f, -10f, -7f); path.close()
        c.drawPath(path, plain(rgb(0xEEF2FF)))
        val ink = plain(rgb(0x2A3568)); c.drawRect(-11f, -3.2f, -5f, -1.3f, ink); c.drawRect(-9f, -5.2f, -7.1f, 0.8f, ink)
        for (i in 0..3) c.drawCircle(floatArrayOf(9f, 11.4f, 6.6f, 9f)[i], floatArrayOf(-4.4f, -2.4f, -2.4f, -0.4f)[i], 1.15f, ink)
        c.drawRect(-4f, -6.4f, 4f, -4.7f, plain(mixC(rgb(0x8FA0D8), CYAN, lit)))
    }

    private fun phoneOn(lit: Float, now: RoomScene, t: Float) {
        val px = 1.95f; val py = 1.6f; val z = 0.375f
        val tint = when (now.act) { RoomAct.Code -> rgb(0xBFD6FF); RoomAct.Typing -> CYAN; RoomAct.Digits, RoomAct.Tube -> rgb(0xFF5B6E); else -> rgb(0xFF7AC0) }
        if (lit > 0f) c.drawCircle(x(px, py), y(px, py, z), 32f * u, rad(x(px, py), y(px, py, z), 32f * u, a(tint, 0.5f * lit), a(tint, 0f)))
        fun slab(q: Paint, w: Float, h: Float) = face(q, px - w, py - h, z, px + w, py - h, z, px + w, py + h, z, px - w, py + h, z)
        slab(plain(rgb(0x0A0E26)), 0.17f, 0.3f); slab(line(rgb(0x8A97DA), 1.4f * u), 0.17f, 0.3f); slab(plain(mixC(rgb(0x1A2154), tint, lit * 0.85f)), 0.13f, 0.25f)
        // what it sends, on its way up to the TV
        if (lit > 0.5f && now.act != RoomAct.Forget) for (i in 0..2) {
            val q = (t * 0.6f + i / 3f) % 1f
            val fx = mix(x(px, py), x(0.1f, 1.95f), ease(q)); val fy = mix(y(px, py, z), y(0.1f, 1.95f, 1.5f), ease(q)) - sin(q * PI.toFloat()) * 22f * u
            c.drawCircle(fx, fy, (3.4f - 1.6f * q) * u, plain(a(mixC(tint, WHITE, 0.4f), sin(q * PI.toFloat()) * 0.95f)))
        }
    }

    private fun cat(asleep: Float, t: Float, now: RoomScene) = at(3.05f, 2.95f, 0.3f) { catBody(asleep, t, now.act.phone || now.act.sound, dusk = 0.26f + 0.26f * asleep) }

    private val catShape = Path()
    private val ringed = floatArrayOf(0.34f, 0.5f, 0.66f)

    /**
     * The cat, seen from behind, its feet at the pen's place, in the coat it was given;
     * [follows]: its head goes with what moves on the TV. [flat]: its outline alone in one colour
     * (the light behind it). [dusk]: how far the room's night lies over its fur.
     */
    private fun catBody(asleep: Float, t: Float, follows: Boolean, flat: Int? = null, rim: Int = 0xBF82BEFF.toInt(), dusk: Float = 0.4f, coat: CatCoat = CatCoat.now) {
        fun fur(k: Int) = mixC(rgb(k), rgb(0x0A1034), dusk * coat.takes)
        val base = flat ?: fur(coat.base); val mark = fur(coat.mark); val pale = fur(coat.pale)
        val marked = flat == null && coat != CatCoat.Midnight
        // (down onto the cushion and curled, or up again: a squash between the two)
        val squash = 1f - 0.42f * (1f - abs(asleep * 2f - 1f))
        c.scale(1f + (1f - squash) * 0.4f, squash, 0f, 4f)
        val breath = sin(t * 1.7f) * 0.5f
        fun stripe(w: Float, k: Int = mark) = line(k, w)
        /** The marks of its coat within the shape just drawn. */
        fun within(draw: () -> Unit) { if (!marked) return; c.save(); c.clipPath(catShape); draw(); c.restore() }
        if (asleep > 0.5f) {
            catShape.rewind(); box.set(-17f, -16f - breath, 17f, 4f + breath); catShape.addOval(box, Path.Direction.CW)
            c.drawPath(catShape, plain(base))
            within {
                when (coat) {
                    CatCoat.Calico -> { oval(7f, -14f, 9f, 6f, plain(mark)); oval(-3f, -1f, 8f, 5f, plain(fur(coat.second))) }
                    CatCoat.Snow -> oval(3f, 4f, 17f, 6f, plain(mark))
                    else -> for (k in 0..3) { val q = -5f + k * 5.4f; path.rewind(); path.moveTo(q, -17f - breath); path.quadTo(q + 4.4f, -11f, q + 1.6f, -5f); c.drawPath(path, stripe(1.9f)) }
                }
            }
            catShape.rewind(); catShape.addCircle(-11f, -8f, 7f, Path.Direction.CW)
            c.drawPath(catShape, plain(base))
            path.rewind(); path.moveTo(-17f, -10f); path.lineTo(-16.5f, -18f); path.lineTo(-11.5f, -14f); path.lineTo(-7.5f, -18f); path.lineTo(-5.5f, -10f); path.close(); c.drawPath(path, plain(base))
            within { if (coat == CatCoat.Calico) oval(-15f, -12f, 5.4f, 6f, plain(fur(coat.second))) else if (coat != CatCoat.Snow) for (k in 0..2) c.drawLine(-13.4f + k * 2.4f, -14.6f, -13f + k * 2f, -11f, stripe(1.1f)) }
            path.rewind(); path.moveTo(15f, -4f); path.quadTo(8f, 5f, -8f, 1f); c.drawPath(path, line(base, 5f))
            if (marked) { path.rewind(); path.moveTo(-1f, 2.4f); path.quadTo(-5f, 2f, -8f, 1f); c.drawPath(path, line(if (coat == CatCoat.Calico) fur(coat.second) else mark, 5f)) }
            // (the light on its back alone, within the back's own edge: it ran across the head, round t12)
            if (rim != 0) {
                catShape.rewind(); box.set(-17f, -16f - breath, 17f, 4f + breath); catShape.addOval(box, Path.Direction.CW)
                c.save(); c.clipPath(catShape); c.drawArc(box, 262f, 66f, false, line(rim, 2.4f)); c.restore()
            }
            if (asleep > 0.98f) for (i in 0..1) { val q = (t * 0.35f + i * 0.5f) % 1f; words("z", -4f + q * 14f, -20f - q * 20f, 7f + q * 5f, rgb(0xCFE4FF), bold = true, alpha = (1f - q) * 0.9f) }
        } else {
            val wag = sin(t * 1.3f) * 3f
            fun tail(k: Int, w: Float, from: Float = 0f, to: Float = 1f) {
                path.rewind(); path.moveTo(9f, 2f); path.cubicTo(20f, 4f, 22f, -4f + wag, 18f, -10f + wag)
                if (from <= 0f) { c.drawPath(path, line(k, w)); return }
                val m = android.graphics.PathMeasure(path, false); catShape.rewind(); m.getSegment(m.length * from, m.length * to, catShape, true)
                // (a ring round the tail is cut straight across, its end is round)
                c.drawPath(catShape, line(k, w).apply { if (to < 1f) strokeCap = Paint.Cap.BUTT })
            }
            tail(base, 4.4f)
            if (marked) when (coat) {
                CatCoat.Calico -> tail(fur(coat.second), 4.4f, 0.55f)
                CatCoat.Snow -> tail(mark, 4.4f, 0.72f)
                else -> { tail(mark, 4.4f, 0.8f); for (q in ringed) tail(mark, 4.4f, q, q + 0.07f) }
            }
            catShape.rewind(); catShape.moveTo(-11f, 3f); catShape.cubicTo(-14f, -10f, -8f, -19f, -3f, -20f); catShape.lineTo(3f, -20f); catShape.cubicTo(9f, -18f, 14f, -8f, 12f, 3f); catShape.quadTo(0f, 8f, -11f, 3f); catShape.close()
            c.drawPath(catShape, plain(base))
            within {
                when (coat) {
                    // (patches large and few, as a calico's are, never spots)
                    CatCoat.Calico -> { oval(8f, -8f, 8f, 10f, plain(mark)); oval(-9f, -1f, 7f, 7f, plain(fur(coat.second))) }
                    CatCoat.Snow -> oval(12f, -6f, 7f, 16f, plain(mark))
                    else -> {
                        c.drawLine(0.4f, -21f, 0.6f, 2f, stripe(2f))
                        for (k in 0..2) {
                            val y = -14f + k * 6f
                            path.rewind(); path.moveTo(2.6f, y); path.quadTo(8f, y + 0.4f, 13f, y + 4f); path.moveTo(-2f, y); path.quadTo(-7.6f, y + 0.4f, -13f, y + 4f)
                            c.drawPath(path, stripe(1.8f))
                        }
                    }
                }
                // (rounder where it turns from the light)
                oval(0f, 7f, 15f, 5f, plain(a(rgb(0x070B22), 0.32f)))
            }
            if (rim != 0) { c.save(); c.clipRect(-16f, -19f, -5f, 2f); c.clipPath(catShape); c.drawPath(catShape, line(rim, 2.4f)); c.restore() }
            // (its head follows what moves: a phone's sparks, the notes)
            val hx = -2f + (if (follows) sin(t * 1.6f) * 1.6f else 0f)
            val flick = if (t % 3.1f < 0.18f) 2f else 0f
            path.rewind(); path.moveTo(hx - 8f, -27f); path.lineTo(hx - 7.5f, -37f); path.lineTo(hx - 1.5f, -31.5f); path.lineTo(hx + 2.5f, -31.5f); path.lineTo(hx + 7.5f + flick, -36.5f + flick); path.lineTo(hx + 8f, -26f); path.close()
            c.drawPath(path, plain(base))
            if (marked) {
                // the ears' backs, a shade apart
                val ear = if (coat == CatCoat.Calico) fur(coat.second) else mark
                path.rewind(); path.moveTo(hx - 7.2f, -30f); path.lineTo(hx - 7.3f, -36.4f); path.lineTo(hx - 3f, -32.4f); path.close(); c.drawPath(path, plain(ear))
                path.rewind(); path.moveTo(hx + 7.2f, -29.6f); path.lineTo(hx + 7.2f + flick, -35.8f + flick); path.lineTo(hx + 3.6f, -32.2f); path.close(); c.drawPath(path, plain(mark))
            }
            catShape.rewind(); box.set(hx - 8.4f, -33.4f, hx + 8.4f, -18.6f); catShape.addOval(box, Path.Direction.CW)
            c.drawPath(catShape, plain(base))
            within {
                when (coat) {
                    CatCoat.Calico -> { oval(hx + 6f, -31f, 7f, 5f, plain(mark)); oval(hx - 8f, -30f, 5.4f, 5.4f, plain(fur(coat.second))) }
                    CatCoat.Snow -> oval(hx + 9f, -24f, 5f, 9f, plain(mark))
                    else -> for (k in -1..1) c.drawLine(hx + k * 2.6f, -34f, hx + k * 2f, -27.6f, stripe(1.4f))
                }
                oval(hx, -17.4f, 8f, 2.6f, plain(a(rgb(0x070B22), 0.3f)))
            }
            // (the light along its left side: the head's and the ear's own edges, only what lies
            // within them; round t12 found a loose stick of it beside a ginger cat's ear)
            if (rim != 0) {
                catShape.rewind(); box.set(hx - 8.4f, -33.4f, hx + 8.4f, -18.6f); catShape.addOval(box, Path.Direction.CW)
                path.rewind(); path.moveTo(hx - 8f, -27f); path.lineTo(hx - 7.5f, -37f); path.lineTo(hx - 1.5f, -31.5f); path.lineTo(hx, -26f); path.close()
                catShape.op(path, Path.Op.UNION)
                c.save(); c.clipRect(hx - 12f, -40f, hx - 5.2f, -21f); c.clipPath(catShape); c.drawPath(catShape, line(rim, 2.4f)); c.restore()
            }
        }
    }

    // ---- what is on the TV ----

    private fun tick(t: Float, round: Float) = (t % round) / round

    private fun picture(b: android.graphics.Bitmap?, lean: Float = 0f) {
        if (lean != 0f) {
            // (a little larger than the screen, so its edge never shows as it leans)
            c.save(); c.clipRect(0f, 0f, TV_W, TV_H); c.translate(TV_W / 2 + lean, TV_H / 2); c.scale(1.14f, 1.14f); c.translate(-TV_W / 2, -TV_H / 2)
            picture(b); c.restore()
            return
        }
        if (b == null || b.isRecycled) {
            c.drawRect(0f, 0f, TV_W, TV_H, lin(0f, 0f, 0f, TV_H, rgb(0x123B9A), rgb(0x061238)))
            c.drawCircle(TV_W * 0.56f, TV_H * 0.3f, TV_H * 0.8f, rad(TV_W * 0.56f, TV_H * 0.3f, TV_H * 0.8f, 0xB45ABEFF.toInt(), 0x00286EDC))
            return
        }
        p.shader = null; p.color = WHITE; p.style = Paint.Style.FILL
        box.set(0f, 0f, TV_W, TV_H)
        val high = (b.width * TV_H / TV_W).toInt().coerceAtMost(b.height)
        src.set(0, (b.height - high) / 2, b.width, (b.height + high) / 2)
        c.drawBitmap(b, src, box, p)
    }

    private val src = android.graphics.Rect()

    private fun tile(l: Float, t: Float, w: Float, h: Float, lit: Boolean, fill: Int = 0, strong: Boolean = false, grow: Float = 2f) {
        val g = if (lit) grow else 0f
        val body = if (fill != 0) fill else if (lit) 0xA6FFFFFF.toInt() else if (strong) 0xD9101C4C.toInt() else 0x33FFFFFF
        rr(l - g, t - g, w + 2 * g, h + 2 * g, 5f, plain(body)); rr(l - g, t - g, w + 2 * g, h + 2 * g, 5f, line(if (lit) 0xF2FFFFFF.toInt() else if (strong) 0xD9FFFFFF.toInt() else 0x66FFFFFF, if (lit) 2.4f else if (strong) 1.6f else 1f))
    }

    private fun veil(top: Int, foot: Int) = c.drawRect(0f, 0f, TV_W, TV_H, lin(0f, 0f, 0f, TV_H, top, foot))

    /** Home, small: its clock, a row of apps and a row of cards. */
    private fun home(
        st: RoomState, focus: Int = 0, size: Float = 1f, bold: Boolean = false, rows: Float = 1f, clockIn: Float = 1f, strong: Boolean = false, tiles: Int = 4, down: Boolean = false,
        names: Boolean = false, cards: Float = 1f, consoles: Boolean = false, grow: Float = 2f, behind: android.graphics.Bitmap? = st.worn, hues: IntArray? = null,
        /** Only the name of the tile in focus. */
        only: Boolean = false,
        /** How far the picture behind leans (never quite 0 while it may), and the icon in focus at play: how much, and when. */
        lean: Float = 0f, play: Float = 0f, at: Float = 0f
    ) {
        picture(behind, lean)
        veil(0x2E040A24, 0x73040A24)
        if (clockIn > 0f) words(clock.format(java.util.Date()), 16f, 34f + 8f * (size - 1f), 24f * size, WHITE, bold = bold, alpha = clockIn)
        if (rows <= 0f) return
        val n = if (rows < 1f) c.saveLayerAlpha(0f, 0f, TV_W, TV_H, (rows * 255).toInt()) else -1
        val gap = 8f; val tw = (TV_W - 32f - gap * (tiles - 1)) / tiles; val th = if (tiles > 4) tw else 34f
        val y0 = if (down) TV_H - 48f else TV_H - 96f - (if (names) 6f else 0f); val y1 = if (down) TV_H - 92f else TV_H - 44f
        if (cards > 0f) for (i in 0..2) tile(16f + i * ((TV_W - 48f) / 3f + 8f), y1 + (1f - cards) * 26f, (TV_W - 48f) / 3f, 32f, false, strong = strong, fill = if (cards < 1f) a(WHITE, 0.2f * cards) else 0)
        for (i in 0 until tiles) {
            val l = 16f + i * (tw + gap)
            tile(l, y0, tw, th, i == focus, strong = strong, grow = grow)
            if (hues != null && i == focus && play > 0f) alive(l + tw / 2, y0 + th / 2, hues[i % hues.size], play, at)
            else if (hues != null) rr(l + tw / 2 - 9f, y0 + th / 2 - 9f, 18f, 18f, 5f, plain(hues[i % hues.size]))
            else if (consoles && i >= tiles - 2) { c.drawCircle(l + tw / 2 - 7f, y0 + th / 2, 4f, line(WHITE, 2f)); c.drawCircle(l + tw / 2 + 7f, y0 + th / 2, 2f, plain(WHITE)) }
            if (names && (!only || i == focus)) rr(l + tw * (0.5f - 0.22f * size), y0 + th + 5f, tw * 0.44f * size, (if (bold) 6f else 3.4f) * size, (if (bold) 3f else 1.7f) * size, plain(if (i == focus) WHITE else 0xB3FFFFFF.toInt()))
        }
        if (n >= 0) c.restoreToCount(n)
    }

    /** An app's icon at play: it hops and turns, a ring and a few sparks going out from it, by [k] of the whole. */
    private fun alive(cx: Float, cy: Float, color: Int, k: Float, t: Float) {
        val q = (t / 1.5f) % 1f
        val out = ease(q * 1.6f)
        c.drawCircle(cx, cy, 9f + 15f * k * out, line(a(color, 0.85f * (1f - out)), 2f))
        for (i in 0..4) {
            val w = i * 1.2566f - 1.57f
            val far = (9f + 17f * k * out)
            c.drawCircle(cx + cos(w) * far, cy + sin(w) * far * 0.8f, 1.7f * k * (1f - out), plain(a(WHITE, 1f - out)))
        }
        c.save()
        c.translate(cx, cy - 5f * k * sin((q * 2f).coerceAtMost(1f) * PI.toFloat()))
        c.rotate(16f * k * sin(q * 2f * PI.toFloat()) * (1f - q))
        rr(-9f, -9f, 18f, 18f, 5f, plain(color))
        c.restore()
    }

    private fun night() = c.drawRect(0f, 0f, TV_W, TV_H, lin(0f, 0f, 0f, TV_H, rgb(0x04071C), rgb(0x101A4E)))

    private val hueSets = arrayOf(
        intArrayOf(rgb(0xFF4B55), rgb(0x37D67A), rgb(0xFF7AC0), rgb(0x3E9BFF)), intArrayOf(WHITE, WHITE, WHITE, WHITE),
        intArrayOf(rgb(0xFF4FA3), rgb(0xB45CFF), rgb(0x3EF0FF), rgb(0xFF9A62)), intArrayOf(rgb(0x9FE4FF), rgb(0x6EC6FF), rgb(0xCFF3FF), rgb(0x4AA8F0))
    )

    private fun screen(sc: RoomScene, t: Float, st: RoomState) {
        val w = TV_W
        acted(sc, t, st)
        // (a time to wait, chosen from its list: the time itself, on a dark plate at the top right, across from the clock)
        if (sc.label != null && sc.act != RoomAct.Turn) {
            p.typeface = medium; p.textSize = 17f
            val tw = p.measureText(sc.label)
            rr(w - tw - 26f - 12f, 12f, tw + 26f, 29f, 14.5f, plain(0xB3040A24.toInt()))
            words(sc.label, w - 12f - 13f - tw / 2, 32.5f, 17f, WHITE, centred = true)
        }
    }

    private fun acted(sc: RoomScene, t: Float, st: RoomState) {
        val w = TV_W; val h = TV_H
        when (sc.act) {
            RoomAct.Home -> home(st, focus = (t * 0.9f).toInt() % 4)
            RoomAct.Still -> home(st, focus = 1, grow = 0f)
            RoomAct.Tiles -> { val i = (t * 1.1f).toInt() % 4; val q = (t * 1.1f) % 1f; home(st, focus = i, grow = if (sc.on || sc.act == RoomAct.Tiles) 2f + 4.5f * sin((q * 2.4f).coerceAtMost(1f) * PI.toFloat() * 0.62f) * (1f - 0.35f * ease(q * 2f - 0.6f)) else 0f) }
            RoomAct.Lean -> {
                // (the focus goes along the row and back, the picture after it; larger than life, or the small TV couldn't show it)
                val far = when (sc.value) { "off" -> 0f; "subtle" -> 5f; "strong" -> 17f; else -> 10.5f }
                val q = (t * 0.55f) % 2f; val along = if (q < 1f) ease(q * 1.25f) else 1f - ease((q - 1f) * 1.25f)
                home(st, focus = (along * 3f + 0.5f).toInt(), lean = far * (1f - 2f * along) + 0.01f)
            }
            RoomAct.Pop -> {
                val i = (t * 0.8f).toInt() % 4; val q = ((t * 0.8f) % 1f) * 2.6f
                home(st, focus = i, grow = when (sc.value) {
                    "still" -> 1f
                    "soft" -> 4.2f * ease(q)
                    else -> 5f * (1f - kotlin.math.exp(-4.2f * q) * cos(q * 7.5f))
                })
            }
            RoomAct.Alive -> home(st, focus = (t / 3f).toInt() % 4, hues = hueSets[0], play = when (sc.value) { "off" -> 0f; "calm" -> 0.5f; else -> 1f }, at = t)
            RoomAct.Text -> home(st, size = mix(1f, 1.75f, ease(tick(t, 3.4f) * 2.4f)), focus = 0, names = true)
            RoomAct.Bold -> home(st, size = 1.25f, bold = sc.on, focus = 0, names = true)
            RoomAct.Contrast -> home(st, focus = 0, strong = sc.on, bold = sc.on)
            RoomAct.Glass -> { home(st, focus = 1); val gx = -40f + tick(t, 2.4f) * (w + 80f); path.rewind(); path.moveTo(gx, h - 96f); path.lineTo(gx + 26f, h - 96f); path.lineTo(gx + 6f, h - 12f); path.lineTo(gx - 20f, h - 12f); path.close(); c.drawPath(path, plain(0x52FFFFFF)) }
            RoomAct.Icons -> home(st, focus = 0, hues = hueSets[(t * 0.9f).toInt() % 4])
            RoomAct.Rows -> home(st, focus = 0, down = when (sc.value) { "top" -> true; "bottom" -> false; else -> (t % 3f) > 1.2f || t == 0f })
            RoomAct.Square -> home(st, focus = 0, tiles = when (sc.value) { "wide" -> 4; "square" -> 6; else -> if ((t % 3f) > 1.1f) 6 else 4 })
            RoomAct.Names -> home(st, focus = (t * 0.8f).toInt() % 4, names = true, only = sc.value == "focus")
            RoomAct.Today -> home(st, focus = -1, cards = ease(tick(t, 4f) * 5f))
            RoomAct.Consoles -> home(st, focus = 3, consoles = sc.on, tiles = 5)
            RoomAct.Looks -> {
                val all = listOfNotNull(st.worn) + st.others
                if (all.size < 2) home(st, focus = 0) else {
                    val at = looksAt(t); val i = at.toInt(); val q = if (i == 0) 1f else ease((at % 1f) * 3.2f)
                    home(st, focus = 0, behind = all[(i + all.size - 1) % all.size])
                    c.save(); path.rewind(); path.addCircle(w * 0.5f, h * 0.5f, q * w * 0.66f, Path.Direction.CW); c.clipPath(path)
                    home(st, focus = 0, behind = all[i % all.size]); c.restore()
                    if (q < 1f) c.drawCircle(w * 0.5f, h * 0.5f, q * w * 0.66f, line(a(WHITE, 0.7f * (1f - q)), 2.4f))
                }
            }
            RoomAct.Undo -> { val q = ease(tick(t, 3.4f) * 2.2f); home(st, focus = 3 - (q * 3.99f).toInt().coerceAtMost(3)); veil(0x66040A24, 0x66040A24); c.save(); c.rotate(-360f * q, w / 2, h / 2); arc(w / 2, h / 2, 28f, -60f, 285f, line(WHITE, 6f)); path.rewind(); path.moveTo(w / 2 + 2f, h / 2 - 38f); path.lineTo(w / 2 + 20f, h / 2 - 22f); path.lineTo(w / 2 - 2f, h / 2 - 14f); path.close(); c.drawPath(path, plain(WHITE)); c.restore() }
            RoomAct.Star -> { home(st, focus = 0); veil(0x52040A24, 0x52040A24); star(w / 2, h / 2, 34f * (0.9f + 0.1f * sin(t * 2.4f)), rgb(0xFFD66B)) }
            RoomAct.Quiet -> { val q = ease(tick(t, 4f) * 2.2f - 0.3f); home(st, rows = 1f - q, clockIn = 1f - ease(q * 2f)); if (q > 0f) { words(clock.format(java.util.Date()), 18f, h - 32f, 48f, WHITE, alpha = q); rr(20f, h - 21f, 96f, 4f, 2f, plain(a(WHITE, 0.75f * q))) } }
            RoomAct.Clocks -> { home(st, rows = 0f, clockIn = 0f); shoal(t) }
            RoomAct.Saver -> when (sc.value) {
                null, "Neon Skyline" -> skyline(t)
                "Night Drive" -> drive(t)
                // Home's own wallpaper, or a video of one's own: the picture alone, slowly nearer, and the time
                else -> { val k = 1.04f + 0.04f * sin(t * 0.35f); c.save(); c.scale(k, k, w / 2, h / 2); picture(st.worn); c.restore(); veil(0x00040A24, 0x59040A24); words(clock.format(java.util.Date()), 16f, h - 18f, 22f, WHITE, alpha = 0.92f) }
            }
            // The Home that was showing, its owner's circle lit at the top
            RoomAct.Wakes -> {
                val q = ease(tick(t, 4f) * 3.4f); home(st, focus = 0, rows = q, clockIn = q)
                val r = 15f * (0.7f + 0.3f * q) + 1.4f * sin(t * 2.6f); val fx = w - 32f; val fy = 30f
                c.drawCircle(fx, fy, r + 12f, rad(fx, fy, r + 12f, a(rgb(0x5BB4FF), 0.6f * q), 0x005BB4FF)); c.drawCircle(fx, fy, r, plain(rgb(0x3FA0F0))); c.drawCircle(fx, fy, r + 2.4f, line(WHITE, 2.2f))
                c.drawCircle(fx, fy - 4f, 4.4f, plain(WHITE)); box.set(fx - 8f, fy + 1f, fx + 8f, fy + 16f); c.drawArc(box, 180f, 180f, true, plain(WHITE))
            }
            // Late at night: the sign as by day, the tide's ring opening on Home, or Home at once
            RoomAct.Late -> when (sc.value) {
                "off" -> home(st, focus = 0)
                "tide" -> {
                    night(); val q = ease(tick(t, 5f) * 1.5f); val r = 10f + q * w * 0.62f
                    c.save(); path.rewind(); path.addCircle(w * 0.525f, h * 0.46f, r, Path.Direction.CW); c.clipPath(path); home(st, focus = 0, rows = ease(q * 2f - 1f), clockIn = ease(q * 2f - 1f)); c.restore()
                    if (q < 1f) c.drawCircle(w * 0.525f, h * 0.46f, r, line(a(CYAN, 0.8f * (1f - q)), 3f))
                }
                else -> { night(); val q = ease(tick(t, 4f) * 3.4f); words("NEON TOKYO", w / 2, h * 0.48f, 33f, rgb(0xE9FEFF), centred = true, glow = CYAN, alpha = q); words("Up late", w / 2, h * 0.48f + 31f, 16f, rgb(0xFFD9EC), centred = true, glow = NEON, alpha = q); c.drawRect(w / 2 - w / 2 * q, h * 0.78f, w / 2 + w / 2 * q, h * 0.78f + 2f, plain(a(CYAN, 0.9f))) }
            }
            RoomAct.Sleep -> off(t, st)
            RoomAct.Banner -> { home(st, focus = 1); val q = tick(t, 4f); val y = -34f + 44f * ease(q * 6f) * (1f - ease(q * 6f - 4.6f)); if (sc.on) { rr(w - 156f, y, 144f, 32f, 10f, plain(0xE6101A48.toInt())); rr(w - 156f, y, 144f, 32f, 10f, line(0x8CFFFFFF.toInt(), 1f)); c.drawCircle(w - 139f, y + 16f, 7f, plain(NEON)); rr(w - 124f, y + 9f, 74f, 5f, 2.5f, plain(WHITE)); rr(w - 124f, y + 19f, 96f, 4f, 2f, plain(0x99FFFFFF.toInt())) } }
            RoomAct.People -> {
                c.drawRect(0f, 0f, w, h, lin(0f, 0f, 0f, h, rgb(0x1B3C96), rgb(0x0A1648))); words("Who\u2019s watching?", w / 2, 40f, 19f, WHITE, centred = true)
                // (the box's own people, by their letter or their photo, the one whose Home it is first
                // in focus: critic t11 read three strangers here)
                val all = st.people
                val n = all.size.coerceAtLeast(1); val gap = if (n > 3) 66f else 84f
                val start = all.indexOfFirst { it.here }.coerceAtLeast(0)
                val f = (start + (t * 0.5f).toInt()) % n
                all.forEachIndexed { i, who ->
                    val fx = w / 2 + (i - (n - 1) / 2f) * gap; val r = if (i == f) 31f else 26f
                    c.drawCircle(fx, 100f, r, plain(who.color))
                    if (who.photo != null) {
                        val b = who.photo; val side = minOf(b.width, b.height)
                        c.save(); path.rewind(); path.addCircle(fx, 100f, r, Path.Direction.CW); c.clipPath(path)
                        box.set(fx - r, 100f - r, fx + r, 100f + r)
                        c.drawBitmap(b, android.graphics.Rect((b.width - side) / 2, (b.height - side) / 2, (b.width + side) / 2, (b.height + side) / 2), box, p.apply { shader = null; style = Paint.Style.FILL; color = WHITE }); c.restore()
                    } else words(who.letter, fx, 100f + r * 0.36f, r, WHITE, centred = true)
                    if (i == f) c.drawCircle(fx, 100f, r + 4f, line(WHITE, 3f))
                }
            }
            // (the box comes on: the neon sign lights over its line of light)
            RoomAct.Greet -> { night(); val q = ease(tick(t, 4f) * 3.4f); if (sc.on) { words("NEON TOKYO", w / 2, h * 0.48f, 33f, rgb(0xE9FEFF), centred = true, glow = CYAN, alpha = q); words(com.lumera.app.os.OsGreeting.now(), w / 2, h * 0.48f + 31f, 16f, rgb(0xFFD9EC), centred = true, glow = NEON, alpha = q) } else words("NEON TOKYO", w / 2, h * 0.54f, 33f, rgb(0xE9FEFF), centred = true, glow = CYAN, alpha = q); c.drawRect(w / 2 - w / 2 * q, h * 0.78f, w / 2 + w / 2 * q, h * 0.78f + 2f, plain(a(CYAN, 0.9f))) }
            RoomAct.Sharp -> sharp(t, st)
            RoomAct.Frames -> frames(t, sc.on, st)
            RoomAct.Signal -> { home(st, rows = 0f, clockIn = 0f); veil(0x99040A24.toInt(), 0x99040A24.toInt()); path.rewind(); for (i in 0..60) { val q = i / 60f; val e = (q * 3f - t * 0.9f) % 1f; val b = if (abs((e + 1f) % 1f - 0.5f) < 0.07f) -30f * (1f - abs((e + 1f) % 1f - 0.5f) / 0.07f) else 0f; if (i == 0) path.moveTo(16f, h * 0.6f + b) else path.lineTo(16f + q * (w - 32f), h * 0.6f + b) }; c.drawPath(path, line(CYAN, 2.6f)); words("4K", 18f, 40f, 22f, WHITE, bold = true); words("24", 62f, 40f, 22f, 0xB3FFFFFF.toInt(), bold = true) }
            RoomAct.Bars -> { night(); for (i in 0..8) { val v = 0.35f + 0.55f * abs(sin(t * 2.1f + i * 0.8f) * kotlin.math.cos(t * 0.7f + i * 0.4f)); val bh = v * (h - 46f); val l = 26f + i * 29f; rr(l, h - 20f - bh, 18f, bh, 6f, lin(0f, h - 20f - bh, 0f, h - 20f, CYAN, rgb(0xB45CFF))) } }
            RoomAct.Notes -> { home(st, rows = 0f, clockIn = 0f); veil(0x73040A24, 0x73040A24); val loud = sc.value != "off"; path.rewind(); for (i in 0..72) { val q = i / 72f; val env = sin(q * PI.toFloat()); val yy = h / 2 + (if (loud) env * 34f * sin(q * 15f - t * 5f) else 0f); if (i == 0) path.moveTo(22f, yy) else path.lineTo(22f + q * (w - 44f), yy) }; c.drawPath(path, line(0x4D7FE9FF, 9f)); c.drawPath(path, line(rgb(0xDDFBFF), 3.4f)) }
            RoomAct.Share -> { home(st, rows = 0.35f); if (sc.on) { val q = ease(tick(t, 4f) * 2.6f); val cw = mix(20f, 82f, q); val ch = mix(36f, 144f, q); val l = w * 0.5f - cw / 2; val y = mix(h + 10f, (h - 144f) / 2, q); rr(l - 4f, y - 4f, cw + 8f, ch + 8f, 11f, plain(rgb(0x0A0E26))); rr(l, y, cw, ch, 8f, lin(0f, y, 0f, y + ch, rgb(0xFF9AD0), rgb(0x7A4BE8))); c.drawCircle(w * 0.5f, y + ch * 0.36f, cw * 0.2f, plain(0xEBFFFFFF.toInt())); rr(l + cw * 0.2f, y + ch * 0.62f, cw * 0.6f, 5f, 2.5f, plain(0xCCFFFFFF.toInt())); rr(l + cw * 0.3f, y + ch * 0.7f, cw * 0.4f, 4f, 2f, plain(0x99FFFFFF.toInt())) } }
            RoomAct.Code -> { home(st, rows = 0f, clockIn = 0f); veil(0x73040A24, 0x73040A24); code(w / 2, h / 2, 108f) }
            RoomAct.Digits -> { night(); val n = (tick(t, 4f) * 9f).toInt().coerceAtMost(4); words("Link with TV code", w / 2, 46f, 17f, 0xD9FFFFFF.toInt(), centred = true); for (i in 0..3) { val l = w / 2 - 98f + i * 50f; rr(l, 66f, 44f, 56f, 9f, plain(if (i < n) 0x40FFFFFF else 0x1FFFFFFF)); if (i < n) words("4271"[i].toString(), l + 22f, 106f, 34f, WHITE, bold = true, centred = true) } }
            RoomAct.Swipe -> { night(); val q = ease(tick(t, 2.2f) * 1.7f - 0.35f); val poster = intArrayOf(rgb(0xE0567C), rgb(0x3F8BE8), rgb(0xE8A23C)); val i = (t / 2.2f).toInt(); card(w / 2, h / 2, poster[(i + 1) % 3], 0f, 0.92f + 0.08f * q); card(w / 2 + q * 190f, h / 2 + q * 12f, poster[i % 3], q * 22f, 1f); if (q > 0.12f && q < 0.95f) heart(w / 2 + q * 190f, h / 2 - 6f, 15f, WHITE) }
            RoomAct.Typing -> { home(st, rows = 0f, clockIn = 0f); veil(0x8C040A24.toInt(), 0x8C040A24.toInt()); if (sc.on) typed("neon tokyo", t, 58f) else words("Off", w / 2, h / 2 + 10f, 30f, 0x99FFFFFF.toInt(), centred = true) }
            RoomAct.Forget -> { home(st, rows = 0f, clockIn = 0f); veil(0x8C040A24.toInt(), 0x8C040A24.toInt()); for (i in 0..2) { val q = ease(tick(t, 4f) * 5f - 0.8f - i * 0.6f); val l = w / 2 - 78f + i * 56f; rr(l, h / 2 - 34f - q * 16f, 40f, 68f, 8f, line(a(WHITE, 0.9f * (1f - q) + 0.14f), 3f)); if (q < 1f) c.drawCircle(l + 20f, h / 2 - q * 16f, 6f, plain(a(NEON, 1f - q))) } }
            RoomAct.Pads -> { night(); c.save(); c.translate(w / 2, h / 2 + 4f); c.scale(4.4f, 4.4f); bigPad(t); c.restore() }
            RoomAct.Play -> race(t, sc.on)
            RoomAct.Find -> { home(st, rows = 0f, clockIn = 0f); veil(0xB3060C2A.toInt(), 0xB3060C2A.toInt()); typed("sleep", t, 18f); for (i in 0..2) { val q = ease(tick(t, 4f) * 8f - 2.8f - i * 0.6f); if (q <= 0f) continue; val y = 64f + i * 32f + (1f - q) * 8f; rr(20f, y, w - 40f, 26f, 8f, plain(a(WHITE, (if (i == 0) 0.95f else 0.14f) * q))); rr(34f, y + 10f, floatArrayOf(92f, 120f, 74f)[i], 6f, 3f, plain(a(if (i == 0) rgb(0x0A1222) else WHITE, 0.85f * q))) } }
            RoomAct.Words -> { home(st, rows = 0f, clockIn = 0f); veil(0x66040A24, 0x66040A24); val all = arrayOf("Hello", "\u3053\u3093\u306b\u3061\u306f", "Hej", "Bonjour", "Hola"); val i = (t * 0.8f).toInt() % 5; val q = ease(((t * 0.8f) % 1f) * 5f); words(all[i], w / 2, h / 2 + 16f + (1f - q) * 12f, 44f, WHITE, centred = true, alpha = q) }
            RoomAct.Net -> { home(st, rows = 0f, clockIn = 0f); veil(0x73040A24, 0x73040A24); val n = if (sc.value == "none") 0 else ((t * 2.2f) % 5f).toInt(); for (i in 0..2) arc(w / 2, h * 0.76f, 30f + i * 26f, 225f, 90f, line(if (n > i) WHITE else 0x4DFFFFFF, 10f)); c.drawCircle(w / 2, h * 0.76f, 9f, plain(WHITE)) }
            RoomAct.Box -> { night(); words("NEON", w / 2, h * 0.47f, 40f, rgb(0xE9FEFF), centred = true, glow = CYAN, bold = true); words("TOKYO", w / 2, h * 0.47f + 42f, 40f, rgb(0xFFE3F1), centred = true, glow = NEON, bold = true) }
            RoomAct.Update -> { night(); val q = ease(tick(t, 4f) * 1.5f); arc(w / 2, h / 2, 42f, -90f, 360f, line(0x33FFFFFF, 7f)); arc(w / 2, h / 2, 42f, -90f, 360f * q, line(CYAN, 7f)); val y = sin(t * 3f) * 3f; c.drawLine(w / 2, h / 2 - 17f + y, w / 2, h / 2 + 13f + y, line(WHITE, 5f)); c.drawLine(w / 2 - 11f, h / 2 + 3f + y, w / 2, h / 2 + 14f + y, line(WHITE, 5f)); c.drawLine(w / 2 + 11f, h / 2 + 3f + y, w / 2, h / 2 + 14f + y, line(WHITE, 5f)) }
            RoomAct.Store -> { night(); val q = ease(tick(t, 4f) * 2.6f); val cs = intArrayOf(CYAN, rgb(0xB45CFF), NEON); var l = 28f; val ws = floatArrayOf(86f, 44f, 26f); rr(28f, h / 2 - 15f, w - 56f, 30f, 10f, plain(0x26FFFFFF)); for (i in 0..2) { rr(l, h / 2 - 15f, ws[i] * q, 30f, if (i == 0) 10f else 3f, plain(cs[i])); l += ws[i] * q + 3f } }
            RoomAct.Weather, RoomAct.Sun, RoomAct.Night, RoomAct.Kept -> { home(st, focus = 0, clockIn = 1f); if (sc.act == RoomAct.Sun || sc.act == RoomAct.Kept) veil(0x38FFE3B0, 0x00FFE3B0) else if (sc.act == RoomAct.Night) veil(0x61040B3A, 0x73040B3A) }
            // (the sun goes down on the screen and in the window, the evening comes, the moon rises)
            RoomAct.Turn -> {
                // (a time to choose from the list: the sky as it stands then, and the time itself)
                val at = when (sc.value) { null -> tick(t, 6f); "sunset" -> 0.5f; "sunset+1" -> 0.74f; "20" -> 0.82f; "21" -> 0.92f; else -> 1.02f }
                val q = at; home(st, focus = 0, clockIn = if (sc.value == null) 1f else 0f)
                val dusk = ease((q - 0.12f) / 0.34f); val night = ease((q - 0.5f) / 0.24f)
                c.drawRect(0f, 0f, w, h, plain(mixC(mixC(0x00FFD9A0, 0x70FF8A3C, dusk), 0x99040B3A.toInt(), night)))
                val by = h * 0.86f
                arc(w / 2, by, 92f, 180f, 180f, line(0x66FFFFFF, 2f)); c.drawLine(w / 2 - 112f, by, w / 2 + 112f, by, line(0x66FFFFFF, 2f))
                c.save(); c.clipRect(0f, 0f, w, by)
                fun lamp(turn: Float, core: Int, halo: Int) {
                    val an = PI.toFloat() * (1f - turn); val sx = w / 2 + 92f * kotlin.math.cos(an); val sy = by - 92f * sin(an)
                    c.drawCircle(sx, sy, 30f, rad(sx, sy, 30f, halo, halo and 0xFFFFFF)); c.drawCircle(sx, sy, 11f, plain(core))
                }
                lamp(0.42f + q * 1.06f, rgb(0xFFF1C9), 0xB3FFC266.toInt())
                if (q > 0.56f) lamp((q - 0.6f) * 1.1f, rgb(0xE4ECFF), 0x808FB4FF.toInt())
                c.restore()
                if (sc.label != null) words(sc.label, 16f, 40f, 30f, WHITE, bold = true)
            }
            RoomAct.Tube -> { c.drawRect(0f, 0f, w, h, lin(0f, 0f, 0f, h, rgb(0x3A0A14), rgb(0x0C0408))); rr(16f, 16f, 34f, 24f, 7f, plain(rgb(0xFF2A38))); path.rewind(); path.moveTo(29f, 21f); path.lineTo(40f, 28f); path.lineTo(29f, 35f); path.close(); c.drawPath(path, plain(WHITE)); val f = (t * 0.9f).toInt() % 3; for (i in 0..5) { val l = 16f + (i % 3) * 94f; val y = 52f + (i / 3) * 58f; rr(l, y, 84f, 46f, 6f, plain(intArrayOf(0xFF7A3045.toInt(), 0xFF3B3F7A.toInt(), 0xFF7A5A2C.toInt(), 0xFF2F6A62.toInt(), 0xFF5A2F72.toInt(), 0xFF6E2A2A.toInt())[i])); if (i == f) rr(l - 2f, y - 2f, 88f, 50f, 7f, line(WHITE, 2.6f)) } }
            RoomAct.Films -> { c.drawRect(0f, 0f, w, h, lin(0f, 0f, w, h, rgb(0x1A2F86), rgb(0x070C2A))); val f = (t * 0.9f).toInt() % 5; for (i in 0..4) { val l = 16f + i * 56f; val g = if (i == f) 5f else 0f; rr(l - g, 34f - g, 48f + 2 * g, 72f + 2 * g, 6f, lin(0f, 34f, 0f, 106f, intArrayOf(rgb(0xFF8A5C), rgb(0x4FC3FF), rgb(0xFF6FA8), rgb(0x7BE0A8), rgb(0xC59BFF))[i], rgb(0x101A4A))); if (i == f) rr(l - g, 34f - g, 58f, 82f, 6f, line(WHITE, 2.4f)) }; rr(16f, 126f, 120f, 7f, 3.5f, plain(0xE6FFFFFF.toInt())); rr(16f, 140f, 180f, 5f, 2.5f, plain(0x80FFFFFF.toInt())) }
            RoomAct.Captions -> { home(st, rows = 0f, clockIn = 0f); val q = ease(tick(t, 3f) * 5f); rr(w / 2 - 104f, h - 50f, 208f, 30f, 8f, plain(a(rgb(0x04071A), 0.8f * q))); words("Are you still awake?", w / 2, h - 29f, 17f, WHITE, centred = true, alpha = q) }
            RoomAct.Filter -> { home(st, focus = 0); val i = (t * 0.8f).toInt() % 3; c.drawRect(0f, 0f, w, h, plain(intArrayOf(0x33FF9A3C, 0x3336C8FF, 0x26FFFFFF)[i])) }
        }
    }

    private fun star(cx: Float, cy: Float, r: Float, color: Int) {
        path.rewind()
        for (i in 0..9) { val an = -PI.toFloat() / 2 + i * PI.toFloat() / 5; val q = if (i % 2 == 0) r else r * 0.44f; val sx = cx + q * kotlin.math.cos(an); val sy = cy + q * sin(an); if (i == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy) }
        path.close(); c.drawPath(path, plain(color)); c.drawPath(path, line(color, r * 0.14f))
    }

    private fun heart(cx: Float, cy: Float, r: Float, color: Int) {
        path.rewind(); path.moveTo(cx, cy + r); path.cubicTo(cx - r * 1.9f, cy - r * 0.2f, cx - r * 0.9f, cy - r * 1.3f, cx, cy - r * 0.4f); path.cubicTo(cx + r * 0.9f, cy - r * 1.3f, cx + r * 1.9f, cy - r * 0.2f, cx, cy + r); path.close()
        c.drawPath(path, plain(color))
    }

    private fun card(cx: Float, cy: Float, color: Int, turn: Float, size: Float) {
        c.save(); c.translate(cx, cy); c.rotate(turn); c.scale(size, size)
        rr(-39f, -58f, 78f, 116f, 9f, lin(0f, -58f, 0f, 58f, color, mixC(color, rgb(0x0A1030), 0.7f))); rr(-39f, -58f, 78f, 116f, 9f, line(0x99FFFFFF.toInt(), 1.4f)); rr(-28f, 34f, 56f, 6f, 3f, plain(0xE6FFFFFF.toInt()))
        c.restore()
    }

    private fun typed(word: String, t: Float, top: Float) {
        val n = (tick(t, 4f) * 14f).toInt().coerceAtMost(word.length)
        rr(20f, top, TV_W - 40f, 34f, 11f, plain(0x33FFFFFF)); c.drawCircle(41f, top + 16f, 6.5f, line(WHITE, 2.4f)); c.drawLine(46f, top + 21f, 51f, top + 26f, line(WHITE, 2.4f))
        words(word.take(n) + (if (t % 1f < 0.5f) "|" else ""), 62f, top + 24f, 20f, WHITE)
    }

    private fun code(cx: Float, cy: Float, side: Float) {
        rr(cx - side / 2, cy - side / 2, side, side, 10f, plain(WHITE))
        val n = 15; val k = (side - 14f) / n; val l = cx - side / 2 + 7f; val t = cy - side / 2 + 7f; val ink = plain(rgb(0x0A1240))
        for (i in 0 until n) for (j in 0 until n) {
            val ea = if (i < 5) 0 else if (i >= n - 5) n - 5 else -1; val eb = if (j < 5) 0 else if (j >= n - 5) n - 5 else -1
            val eye = ea >= 0 && eb >= 0 && !(ea > 0 && eb > 0)
            val on = if (eye) { val q = i - ea; val r = j - eb; q == 0 || q == 4 || r == 0 || r == 4 || (q == 2 && r == 2) } else (i * 7 + j * 11 + i * j) % 3 == 0
            if (on) c.drawRect(l + i * k, t + j * k, l + (i + 1) * k + 0.3f, t + (j + 1) * k + 0.3f, ink)
        }
    }

    private fun bigPad(t: Float) {
        val lit = (t * 1.6f).toInt() % 4
        path.rewind(); path.moveTo(-10f, -8f); path.lineTo(10f, -8f); path.cubicTo(18f, -8f, 20f, 7f, 17f, 12f); path.cubicTo(13f, 14f, 10f, 5f, 6.5f, 5f); path.lineTo(-6.5f, 5f); path.cubicTo(-10f, 5f, -13f, 14f, -17f, 12f); path.cubicTo(-20f, 7f, -18f, -8f, -10f, -8f); path.close()
        c.drawPath(path, lin(0f, -8f, 0f, 13f, rgb(0xF4F7FF), rgb(0xB9C6F2)))
        val ink = plain(rgb(0x2A3568)); c.drawRect(-12.6f, -3.7f, -6f, -1.7f, ink); c.drawRect(-10.3f, -6f, -8.3f, 0.6f, ink)
        for (i in 0..3) { val bx = floatArrayOf(9.4f, 12.1f, 9.4f, 6.7f)[i]; val by = floatArrayOf(-5.3f, -2.7f, -0.1f, -2.7f)[i]; if (i == lit) c.drawCircle(bx, by, 3.2f, plain(a(CYAN, 0.5f))); c.drawCircle(bx, by, 1.35f, plain(if (i == lit) rgb(0x0FB6D8) else rgb(0x2A3568))) }
        for (sx in floatArrayOf(-4.8f, 4.8f)) { c.drawCircle(sx, 1.4f, 2.7f, plain(rgb(0x3A4784))); c.drawCircle(sx + sin(t * 2f + sx) * 0.7f, 1.4f + kotlin.math.cos(t * 2f) * 0.6f, 1.8f, plain(rgb(0x202A5C))) }
        rr(-4.4f, -7.4f, 8.8f, 2.2f, 1.1f, plain(CYAN))
    }

    /** The night drive: the road coming, the city on the horizon. */
    private fun drive(t: Float) {
        val w = TV_W; val h = TV_H; val sky = h * 0.52f; val mid = w / 2
        c.drawRect(0f, 0f, w, sky, lin(0f, 0f, 0f, sky, rgb(0x080618), rgb(0x54206E)))
        for (i in 0..15) { val hh = 12f + (i * 37) % 34; val l = i * w / 15f - 8f; c.drawRect(l, sky - hh, l + w / 17f, sky, plain(rgb(0x120A2C))); if (i % 2 == 0) c.drawRect(l + 5f, sky - hh + 5f, l + 8f, sky - hh + 8f, plain(0xCCFF78BE.toInt())); if (i % 3 == 0) c.drawRect(l + 10f, sky - hh * 0.5f, l + 13f, sky - hh * 0.5f + 3f, plain(0xCC3EF0FF.toInt())) }
        c.drawRect(0f, sky, w, h, lin(0f, sky, 0f, h, rgb(0x1A0C38), rgb(0x0A0618)))
        path.rewind(); path.moveTo(mid - 5f, sky); path.lineTo(mid + 5f, sky); path.lineTo(mid + w * 0.52f, h); path.lineTo(mid - w * 0.52f, h); path.close(); c.drawPath(path, plain(rgb(0x0C0A1E)))
        c.drawLine(mid - 5f, sky, mid - w * 0.52f, h, line(rgb(0xFF4FA3), 2.6f)); c.drawLine(mid + 5f, sky, mid + w * 0.52f, h, line(rgb(0x3EF0FF), 2.6f))
        for (i in 0..5) {
            val z = ((i + t * 1.5f) % 6f) / 6f; val y = sky + (h - sky) * z * z; val y1 = sky + (h - sky) * (z + 0.07f) * (z + 0.07f)
            val k = 0.8f + 4.6f * z * z
            path.rewind(); path.moveTo(mid - k, y); path.lineTo(mid + k, y); path.lineTo(mid + k * 1.25f, y1); path.lineTo(mid - k * 1.25f, y1); path.close(); c.drawPath(path, plain(0xE6FFFFFF.toInt()))
        }
    }

    private fun skyline(t: Float) {
        val w = TV_W; val h = TV_H
        c.drawRect(0f, 0f, w, h, lin3(0f, 0f, 0f, h, rgb(0x150A3C), rgb(0x7A2A84), rgb(0xFF7D73), 0.6f)); c.drawCircle(w * 0.68f, h * 0.5f, 28f, plain(rgb(0xFFD27A)))
        for (i in 0..5) c.drawRect(w * 0.68f - 30f, h * 0.5f + 4f + i * 5f, w * 0.68f + 30f, h * 0.5f + 5.4f + i * 5f, plain(rgb(0x8A3387)))
        var l = -(t * 8f) % 26f; var i = floor(t * 8f / 26f).toInt()
        while (l < w) {
            val hh = 30f + ((i * 47) % 60); c.drawRect(l, h - hh, l + 24f, h, plain(rgb(0x12092E)))
            var y = h - hh + 5f; var r = 0
            while (y < h - 4f) { if ((i * 7 + r * 5) % 3 != 0) c.drawRect(l + 5f + (r % 2) * 8f, y, l + 9f + (r % 2) * 8f, y + 4f, plain(if (i % 2 == 0) 0xCCFF78BE.toInt() else 0xCC3EF0FF.toInt())); y += 8f; r++ }
            l += 26f; i++
        }
        c.save(); c.skew(-0.18f, 0f); words(clock.format(java.util.Date()), 32f, 52f, 36f, rgb(0xFBE8FF), bold = true, glow = rgb(0xFF4FA3)); c.restore()
    }

    private fun off(t: Float, st: RoomState) {
        val q = tick(t, 6f); val w = TV_W; val h = TV_H
        c.drawRect(0f, 0f, w, h, plain(rgb(0x02030C)))
        if (q < 0.18f) { home(st, focus = 0); c.drawRect(0f, 0f, w, h, plain(a(rgb(0x02030C), ease(q / 0.16f) * 0.9f))) }
        else if (q < 0.3f) { val k = (q - 0.18f) / 0.12f; val r = w / 2 * (1f - ease(k)); c.drawRect(w / 2 - r, h / 2 - 1.8f, w / 2 + r, h / 2 + 1.8f, plain(a(rgb(0xD5EEFF), 1f - k * 0.7f))) }
    }

    /** Low resolution on the right of a line that passes, sharp on its left. */
    private fun sharp(t: Float, st: RoomState) {
        val w = TV_W; val h = TV_H; val at = w * ease(tick(t, 3.6f) * 2f - 0.4f)
        home(st, focus = 0)
        c.save(); c.clipRect(at, 0f, w, h)
        val b = st.worn; val n = 22f; val cols = ceil(w / n).toInt(); val rows = ceil(h / n).toInt()
        for (i in 0 until cols) for (j in 0 until rows) {
            val color = if (b != null && !b.isRecycled && b.config != android.graphics.Bitmap.Config.HARDWARE) b.getPixel(((i + 0.5f) / cols * (b.width - 1)).toInt(), ((j + 0.5f) / rows * (b.height - 1)).toInt())
            else rgb(0x2A60B8) + ((i * 7 + j * 13) % 5) * 0x060810
            c.drawRect(i * n, j * n, i * n + n + 0.5f, j * n + n + 0.5f, plain(color or 0xFF000000.toInt()))
        }
        c.restore()
        c.drawRect(at - 1.3f, 0f, at + 1.3f, h, plain(WHITE)); words("4K", 14f, h - 14f, 19f, WHITE, bold = true, alpha = ease(at / 60f)); if (at < w - 66f) words("720p", w - 58f, h - 14f, 19f, 0xE6FFFFFF.toInt(), bold = true)
    }

    /** A film's frames passing at its own pace, or with the switch off, each a little out of step. */
    private fun frames(t: Float, even: Boolean, st: RoomState) {
        val w = TV_W; val h = TV_H; c.drawRect(0f, 0f, w, h, plain(rgb(0x060A20)))
        val fw = 116f; val step = floor(t * 5f); val slip = if (even) 0f else floatArrayOf(0f, 9f, -5f, 12f, -9f)[(step.toInt()) % 5]
        val x0 = -((step / 5f * fw + slip) % fw) - (if (even) 0f else 4f)
        for (i in 0..3) {
            val l = x0 + i * fw
            c.save(); path.rewind(); box.set(l + 4f, 40f, l + fw - 4f, h - 40f); path.addRoundRect(box, 4f, 4f, Path.Direction.CW); c.clipPath(path); c.translate(l + 4f, 40f); c.scale((fw - 8f) / w, (h - 80f) / h); picture(st.worn); c.restore()
            for (k in 0..3) { rr(l + 10f + k * 28f, 18f, 15f, 10f, 3f, plain(0x8CFFFFFF.toInt())); rr(l + 10f + k * 28f, h - 28f, 15f, 10f, 3f, plain(0x8CFFFFFF.toInt())) }
        }
        rr(w - 58f, h / 2 - 20f, 46f, 40f, 11f, plain(0xD9060A20.toInt())); words("24", w - 35f, h / 2 + 9f, 26f, WHITE, bold = true, centred = true)
    }

    private fun race(t: Float, fast: Boolean) {
        val w = TV_W; val h = TV_H; val v = if (fast) 1.7f else 0.6f; val sky = h * 0.6f
        c.drawRect(0f, 0f, w, h, lin(0f, 0f, 0f, sky, rgb(0x1B0B47), rgb(0xE2508F))); c.drawCircle(w / 2, h * 0.5f, 34f, plain(rgb(0xFFD27A))); c.drawRect(0f, sky, w, h, plain(rgb(0x120830)))
        val grid = line(0xCC3EF0FF.toInt(), 1.4f)
        for (i in 0..6) { val q = ((i + (t * v) % 1f) / 7f).pow(2.2f); c.drawLine(0f, sky + q * (h - sky), w, sky + q * (h - sky), grid) }
        for (i in -7..7) c.drawLine(w / 2 + i * 9f, sky, w / 2 + i * 62f, h, grid)
        val cx = w / 2 + sin(t * 1.5f) * 52f
        path.rewind(); path.moveTo(cx - 25f, h - 14f); path.lineTo(cx - 19f, h - 28f); path.lineTo(cx - 11f, h - 38f); path.lineTo(cx + 11f, h - 38f); path.lineTo(cx + 19f, h - 28f); path.lineTo(cx + 25f, h - 14f); path.close()
        c.drawPath(path, plain(NEON)); c.drawRect(cx - 21f, h - 24f, cx - 10f, h - 20f, plain(rgb(0xFFE1F0))); c.drawRect(cx + 10f, h - 24f, cx + 21f, h - 20f, plain(rgb(0xFFE1F0)))
    }

    /** The school of fish as the hour's figure (see [QuietShoal]), small on the TV. */
    private fun shoal(t: Float) {
        val q = tick(t, 4f)
        QuietShoal.small.draw(c, TV_W, TV_H, q)
    }
}
