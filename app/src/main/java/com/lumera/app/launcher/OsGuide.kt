package com.lumera.app.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lumera.app.dream.NeonDreamStyle
import com.lumera.app.os.NeonOs

/**
 * What the guided start tells, kept in one place so it follows the OS (Adrian, 1 Jan: "this is to
 * be updated as changes happen"). Every kind of theme, every widget and every page of Settings has
 * a line here; GuideTest says which one is missing when a part of the OS gets something new.
 *
 * Something new that is worth showing: add a line to [more] with `since` one higher than [NEWEST]
 * is now. Everybody who went through the guide before then sees it marked New.
 */
internal object OsGuide {
    /** Where each tab of the theme picker is met in the guide, or why it isn't. */
    val themes: Map<String, String> = mapOf(
        "Looks" to "step:Look", "Wallpaper" to "step:Look", "Glass" to "with the look", "Icons" to "with the look",
        "Motion" to "step:Motion", "Clock" to "with the look", "Screensaver" to "step:Rest", "Wake" to "with the look",
        "Sound" to "with the look", "YouTube" to "with the look", "Films" to "with the look"
    )

    /** Every widget in words anybody knows, and whether the guide offers it; the rest wait under the plus on Home. */
    val widgets: List<GuideWidget> = listOf(
        GuideWidget(BoardKind.Weather, "The weather", "The sky outside right now, and the hours to come.", true),
        GuideWidget(BoardKind.Countdown, "Days to go", "Counts the days to a birthday, a holiday or a trip.", true),
        GuideWidget(BoardKind.Tonight, "When your film ends", "What you are in the middle of, and the time it ends.", true),
        GuideWidget(BoardKind.Photo, "My photos", "A picture of your own on Home, a new one every day.", true),
        GuideWidget(BoardKind.City, "Someone far away", "The time where they live, day or night.", true),
        GuideWidget(BoardKind.Music, "What\u2019s playing", "The song that is on. OK pauses it and starts it again.", true),
        GuideWidget(BoardKind.Household, "The others here", "What everyone else on this TV watched last."),
        GuideWidget(BoardKind.Week, "My week", "A small house with a window lit for every half hour you spent here."),
        GuideWidget(BoardKind.Agenda, "What comes", "The next thing in your calendar, and how long there is until then."),
        GuideWidget(BoardKind.Note, "A note", "A few words for whoever sits down next."),
        GuideWidget(BoardKind.Lights, "The lamps", "The lamps at home, all out in one press."),
        GuideWidget(BoardKind.Sky, "Sun and moon", "The sun\u2019s way over the day. OK lets you walk through it, and the sea follows."),
        GuideWidget(BoardKind.Hockey, "Hockey", "The next match of the team you follow. OK opens the whole season.")
    )
    /** Home's tabs, as they are called on it. */
    val tabs: Map<String, String> = mapOf("Home" to "Home", "Apps" to "All apps", "Games" to "Games", "Sources" to "Inputs")

    /** What is where on Home, each lit on the small TV as it is told. */
    fun tour(widgets: Boolean): List<GuidePlace> = listOf(
        GuidePlace(GuideSpot.Tabs, Glyph.Layers, "The tabs", "All your apps, your games, and what is plugged in."),
        GuidePlace(GuideSpot.Apps, Glyph.Grid, "Your apps", "The ones you use most. OK opens the one that is lit."),
        if (widgets) GuidePlace(GuideSpot.Widgets, Glyph.Tiles, "Your widgets", "Small cards to look at, under your apps. Press Down to go there.")
        else GuidePlace(GuideSpot.Widgets, Glyph.Tiles, "Room for widgets", "Empty for now. Press Down, then the plus, to add one."),
        GuidePlace(GuideSpot.Face, Glyph.Person, "Who is watching", "That is you. OK here changes to somebody else on this TV."),
        GuidePlace(GuideSpot.Search, Glyph.Search, "Search", "One search for films, series, YouTube, apps and channels."),
        GuidePlace(GuideSpot.Gear, Glyph.Gear, "Settings", "Everything you choose today can be changed here.")
    ).filter { NeonOs.box || it.spot != GuideSpot.Widgets }

    val offered: List<GuideWidget> get() = widgets.filter { it.offered }

    /** What can play when the box rests: its key, its name here, and a line on it. */
    val rests: List<Triple<String, String, String>> = listOf(
        Triple(NeonDreamStyle.HOME, "My wallpaper", "The picture behind your Home, alone. Everything else fades away."),
        Triple(NeonDreamStyle.SKYLINE, "Neon Skyline", "An eighties sun going down behind the towers, and a neon clock."),
        Triple(NeonDreamStyle.DRIVE, "Night Drive", "A slow drive into a city of lights. It never arrives."),
        Triple(NeonDreamStyle.ALBUM, "My photos", "Your own photos, shown one after another.")
    )

    /** The looks the guide offers, each in a line that is never cut (critic t17: two of them ended in three dots). */
    val looks: Map<String, String> = mapOf(
        "look:neontokyo" to "A girl in a deep blue sea. The light follows the day.",
        "look:aurora" to "The same sea under the northern lights, all night. Icons in ice.",
        "look:sakura" to "Cherry trees in bloom, in soft pink and white.",
        "photo" to "Send a photo. Home takes its colours.",
        "photo:made" to "Your photo behind Home, and its colours all through it."
    )

    /** The pages of Settings: the line in [more] that leads there, the guide's own step, or "plain" for what needs no showing. */
    val pages: Map<String, String> = mapOf(
        "General" to "plain", "Profiles" to "step:You", "Look" to "step:Look", "Video" to "plain", "Network" to "step:Network",
        "Phone" to "phone", "Voice" to "step:Voice", "Remotes" to "step:Network", "Games" to "games", "Access" to "access", "Notices" to "plain",
        "System" to "plain", "Rest" to "sleep", "DayNight" to "daynight", "Cat" to "step:Cat", "Motion" to "step:Motion",
        "Versions" to "versions", "Profile" to "step:You"
    )

    /** What else there is: shown after the guide and in Settings, each with its picture and how it is done. */
    val more: List<GuideMore> = listOf(
        GuideMore("control", Glyph.Sliders, "Control Center", "Sound, light, headphones, a sleep timer and power, over whatever is on.", keys = listOf("Hold Home"), press = GuidePress.HoldHome),
        GuideMore("switcher", Glyph.Layers, "Your open apps", "Everything you have open, side by side. Go back into one, or close it.", keys = listOf("Home", "Home"), press = GuidePress.HomeTwice),
        GuideMore("search", Glyph.Search, "One search for it all", "Films, series, YouTube, apps and channels, from one place.", where = "The magnifier at the top of Home", scene = RoomScene(RoomAct.Find)),
        GuideMore("phone", Glyph.Phone, "Your phone as the remote", "Swipe to move, and type with its keyboard instead of letter by letter.", where = "Settings \u203a Phone & sharing", scene = RoomScene(RoomAct.Typing)),
        GuideMore("share", Glyph.AirPlay, "A phone\u2019s screen on the TV", "Show photos, a video or the whole screen of a phone to everybody in the room.", where = "Screen Mirroring or Smart View on the phone", scene = RoomScene(RoomAct.Share)),
        GuideMore("album", Glyph.Picture, "Your own photos", "Behind Home, as the screensaver, and as whole looks made of their colours.", where = "Settings \u203a Look & feel", scene = RoomScene(RoomAct.Looks)),
        GuideMore("daynight", Glyph.Sun, "One look by day, one by night", "Home changes by itself as the sun goes down where you live.", where = "Settings \u203a Look & feel \u203a Day & night", scene = RoomScene(RoomAct.Turn)),
        GuideMore("beside", Glyph.Contrast, "Two looks side by side", "See what you have beside what you are thinking of, before you choose.", keys = listOf("Hold OK"), where = "on a look", scene = RoomScene(RoomAct.Glass), tv = GuideTv.Beside),
        GuideMore("widgets", Glyph.Tiles, "More widgets", "Six more wait there: a note, the lamps, the sun and moon, your week.", keys = listOf("\u25BC"), where = "past your apps, then the plus", press = GuidePress.Down),
        GuideMore("games", Glyph.Gamepad, "Games, old and new", "Classic games with their boxes on a shelf, your PC\u2019s games, and a bar that saves clips.", where = "The Games tab on Home", box = true, scene = RoomScene(RoomAct.Play)),
        GuideMore("bass", Glyph.Headphones, "Play bass and guitar", "Plug in, play along with any song, and learn at your own pace.", where = "Bass Dojo, among your apps", box = true, scene = RoomScene(RoomAct.Notes)),
        GuideMore("youtube", Glyph.YouTube, "YouTube, calmer", "Its own looks, no clutter, and the sound goes on when the picture rests.", where = "YouTube, among your apps", scene = RoomScene(RoomAct.Tube)),
        GuideMore("sleep", Glyph.Hourglass, "Fall asleep to it", "The TV turns itself off after a while, slowly and quietly.", keys = listOf("Hold Home"), where = "then the moon", scene = RoomScene(RoomAct.Sleep)),
        GuideMore("access", Glyph.Access, "Easier to see and hear", "Larger text, stronger contrast, captions, and a Home that stands still.", where = "Settings \u203a Accessibility", scene = RoomScene(RoomAct.Text)),
        GuideMore("versions", Glyph.Restart, "Go back in time", "Don\u2019t like an update? The one before it is a press away.", where = "Settings \u203a System \u203a Earlier versions", box = true, scene = RoomScene(RoomAct.Undo)),
        GuideMore("ask", Glyph.Mic, "Just ask for it", "A film, a game, the weather, a timer or the lamps, in your own words.", keys = listOf("Hold the microphone"), where = "and say it", box = true, scene = RoomScene(RoomAct.Find), tv = GuideTv.Voice, since = 2),
        GuideMore("calendar", Glyph.Calendar, "Your day, told in time", "A small drop at the top before something in your calendar. It makes no sound.", where = "Settings \u203a Voice & calendar", box = true, scene = RoomScene(RoomAct.Banner), since = 2)
    )

    /** What [more] shows on this box. */
    val shown: List<GuideMore> get() = more.filter { !it.box || NeonOs.box }

    /** The newest line's number. */
    val NEWEST: Int get() = more.maxOf { it.since }

    private const val PREFS = "neon_os_welcome"

    /** The lines that came after [profile] last looked. */
    fun fresh(context: Context, profile: String): List<GuideMore> {
        val seen = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("more:$profile", 1)
        return shown.filter { it.since > seen }
    }

    fun seen(context: Context, profile: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("more:$profile", NEWEST).apply()
    }

    /** The assistant's own step, between the widgets and the buttons: only where there is one who answers. */
    val voice: Boolean get() = com.lumera.app.assist.Assist.can
}

/** The places on Home the guide points at. */
internal enum class GuideSpot { Tabs, Apps, Widgets, Face, Search, Gear }

/** One of them: what it is called and what it is for. */
internal class GuidePlace(val spot: GuideSpot, val glyph: Glyph, val name: String, val says: String)

/** A widget as the guide says it. */
internal class GuideWidget(val kind: BoardKind, val name: String, val says: String, val offered: Boolean = false)

/** One thing the OS can do: what it is, the [keys] that open it or [where] it is, and what the room's TV shows of it. */
internal class GuideMore(
    val id: String, val glyph: Glyph, val name: String, val says: String,
    val keys: List<String> = emptyList(), val where: String? = null,
    val scene: RoomScene? = null, val press: GuidePress? = null,
    /** Only on the box, not in the TV app. */
    val box: Boolean = false,
    val since: Int = 1,
    /** Seen up at the TV rather than as the room acts it. */
    val tv: GuideTv? = null
)

/** What the guide has a picture of its own for, up at the TV: the assistant in person, two looks with a line between them. */
internal enum class GuideTv { Voice, Beside }

/**
 * How Home moves, as four whole choices instead of four settings: each says in plain words what the
 * app one lands on does, what the picture behind does, and what the app's icon does.
 */
internal enum class GuideMotion(
    val title: String, val says: String, val focus: GlassFocus, val lean: HomeMotion.Lean, val pop: HomeMotion.Pop, val icons: HomeMotion.Icons,
    val tile: String, val picture: String, val icon: String
) {
    Still("Still", "Nothing moves but the light. Kind to tired eyes.", GlassFocus.Glow, HomeMotion.Lean.Off, HomeMotion.Pop.Still, HomeMotion.Icons.Off,
        "Lights up, and stays put", "Stands still", "Rests"),
    Calm("Calm", "Soft and slow. The picture behind stays where it is.", GlassFocus.Breathe, HomeMotion.Lean.Off, HomeMotion.Pop.Soft, HomeMotion.Icons.Calm,
        "Rises a little, and breathes", "Stands still", "Stirs a little"),
    Floating("Floating", "Apps float, and the picture moves gently.", GlassFocus.Depth, HomeMotion.Lean.Subtle, HomeMotion.Pop.Bouncy, HomeMotion.Icons.Full,
        "Tips in from the side, then floats", "Moves a little", "Moves too"),
    Playful("Playful", "Everything joins in. Apps land like drops of water.", GlassFocus.Liquid, HomeMotion.Lean.Strong, HomeMotion.Pop.Bouncy, HomeMotion.Icons.Full,
        "Lands like a drop of water", "Moves a lot", "Moves too");

    fun put(context: Context, profiles: HomeProfiles, profile: HomeProfile) {
        HomeMotion.load(context)
        HomeMotion.set(context, lean = lean, pop = pop, icons = icons)
        profiles.edit(profile.id) { it.copy(focus = focus) }
        Log.i("OsGuide", "moves: $name")
    }

    companion object {
        /** The one that is just what Home does now; null: somebody's own mix of its parts. */
        val now: GuideMotion? get() = entries.firstOrNull { it.lean == HomeMotion.lean && it.pop == HomeMotion.pop && it.icons == HomeMotion.icons }

        /** The one that is nearest to what [profile] has now; what somebody mixed by hand counts by how far the picture leans. */
        fun worn(profile: HomeProfile): GuideMotion =
            entries.firstOrNull { it.lean == HomeMotion.lean && it.pop == HomeMotion.pop && it.icons == HomeMotion.icons && it.focus == profile.focusMotion }
                ?: entries.firstOrNull { it.lean == HomeMotion.lean && it.pop == HomeMotion.pop && it.icons == HomeMotion.icons }
                ?: when (HomeMotion.lean) { HomeMotion.Lean.Off -> if (HomeMotion.pop == HomeMotion.Pop.Still) Still else Calm; HomeMotion.Lean.Strong -> Playful; else -> Floating }
    }
}

/** The presses tried in the guide, each on the real remote. */
internal enum class GuidePress(val keys: List<String>, val title: String, val does: String, val done: String) {
    // (the easy one first: a beginner's first try was to hold a button, critic t17)
    Arrow(listOf("\u25B6"), "Move around", "Press Right. The light goes to the next app", "That is how you move. OK opens what is lit, Back goes back"),
    HoldOk(listOf("Hold OK"), "Move or swap an app", "Hold OK on an app, and a small menu opens beside it", "It works on most things: hold OK to see what can be changed"),
    Down(listOf("\u25BC"), "Look further down", "Press Down on Home. Past your apps are your widgets, and a plus that adds one", "Well done. Up takes you back to your apps"),
    HomeTwice(listOf("Home", "Home"), "See what is open", "Press Home twice, quickly. Your open apps, side by side", "One press alone always brings you Home"),
    HoldHome(listOf("Hold Home"), "The Control Center", "Hold Home. Sound, light, headphones and power, anywhere", "It opens over films and games too");

    val home: Boolean get() = this == HomeTwice || this == HoldHome
}

/**
 * While somebody practises, the remote's Home is theirs to try: heard here, before the box acts on
 * it, and nothing but the picture in the guide answers. [heard] is set only as long as the step is
 * on the screen.
 */
internal object OsPractice {
    private const val HOLD_MS = 600L
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** Who listens: a press, or null for a single Home. */
    @Volatile var heard: ((GuidePress?) -> Unit)? = null
    private var downAt = 0L
    private var lastUp = 0L
    private var spent = false
    private val held = Runnable { if (downAt > 0L && !spent) { spent = true; tell(GuidePress.HoldHome) } }

    /** The remote's keys as the overlay service gets them; true: taken. */
    fun key(event: KeyEvent): Boolean {
        if (heard == null || event.keyCode != KeyEvent.KEYCODE_HOME) return false
        main.post {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                downAt = event.eventTime
                spent = false
                if (lastUp > 0L && event.eventTime - lastUp < BtRules.DOUBLE_HOME_MS) { spent = true; lastUp = 0L; tell(GuidePress.HomeTwice) }
                else main.postDelayed(held, HOLD_MS)
            } else if (event.action == KeyEvent.ACTION_UP) {
                main.removeCallbacks(held)
                if (!spent) { lastUp = event.eventTime; tell(null) }
                downAt = 0L
            }
        }
        return true
    }

    /** Home came to the home screen itself (the overlay is off): [twice] or once. True: taken. */
    fun home(twice: Boolean): Boolean {
        if (heard == null) return false
        tell(if (twice) GuidePress.HomeTwice else null)
        return true
    }

    fun tell(press: GuidePress?) {
        Log.i("OsGuide", "pressed ${press?.name ?: "Home"} (${SystemClock.uptimeMillis() % 100_000})")
        heard?.invoke(press)
    }
}
