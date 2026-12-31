package com.lumera.app.album

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import com.lumera.app.dream.NeonDreamStyle
import com.lumera.app.os.NeonOs
import com.lumera.app.os.OneBack
import com.lumera.app.os.OsAnswer
import com.lumera.app.os.OsNote
import com.lumera.app.os.OsSounds

/** Where the album's page is and what the remote does there; the page only draws it. */
internal class AlbumUi(private val context: Context, val surface: AlbumSurface) {
    enum class Tab(val title: String) { View("View"), Photos("Pictures"), Details("Details") }
    enum class Row { Tabs, Cards, Actions }
    /** What can be done with the picture in focus. */
    enum class Act(val title: String) { Home("Put on Home"), Down("Take down from Home"), Remove("Take out of the album"), PutBack("Put it back") }

    var tab by mutableStateOf(Tab.View)
    var row by mutableStateOf(Row.Cards)
    var viewAt by mutableIntStateOf(AlbumStore.setup.value.view.ordinal)
    /** 0 is Add from phone, a picture's place is one more than in the album. */
    var photoAt by mutableIntStateOf(1)
    var detailAt by mutableIntStateOf(0)
    var actAt by mutableIntStateOf(0)
    /** The show alone, the shelf away. */
    var watching by mutableStateOf(false)
    var adding by mutableStateOf(false)
    /** The album is what the box's screensaver shows. */
    var saver by mutableStateOf(NeonDreamStyle.get(context) == NeonDreamStyle.ALBUM)
    /** The picture on Home, by its id. */
    var worn by mutableStateOf(AlbumWallpaper.worn(context))
    /** The picture just taken out, while it can be put back. */
    var removed by mutableStateOf<Photo?>(null)

    // ---- What a phone is sending ----
    val landed: SnapshotStateList<Photo> = mutableStateListOf()
    var arrived by mutableIntStateOf(0)
    /** Those that came this time: the same one sent again is one all the same. */
    val came = HashSet<String>()
    var left by mutableIntStateOf(0)
    var phone by mutableStateOf(false)

    val photos get() = AlbumStore.photos.value
    val photo: Photo? get() = photos.getOrNull(photoAt - 1)
    fun acts(): List<Act> = if (removed != null) listOf(Act.PutBack) else listOf(if (photo?.id == worn) Act.Down else Act.Home, Act.Remove)

    var close: () -> Unit = {}

    fun open(tab: Tab?, add: Boolean) {
        val empty = photos.isEmpty()
        row = Row.Cards
        watching = false
        if (tab != null) this.tab = tab
        if (this.tab == Tab.Photos) photoAt = (photos.indexOfFirst { it.id == worn } + 1).coerceAtLeast(if (empty) 0 else 1)
        if (add || empty) startAdding()
        Log.i(TAG, "page ${this.tab.name.lowercase()}, ${photos.size} pictures${if (adding) ", adding" else ""}")
    }

    private fun startAdding() {
        landed.clear(); came.clear(); arrived = 0; left = 0; phone = false
        adding = true
        surface.onPause()
        Log.i(TAG, "adding")
    }

    private fun stopAdding() {
        adding = false
        surface.again()
        surface.onResume()
        Log.i(TAG, "added $arrived")
        if (photos.isEmpty()) { close(); return }
        if (arrived > 0) { photoAt = 1; if (tab == Tab.Photos) row = Row.Cards }
    }

    /** The page left while the code stood there and nothing was on its way: it is not what the album opens on next. */
    fun leftAdding() {
        if (!adding || left > 0) return
        adding = false
        surface.again()
        if (arrived > 0) photoAt = 1
        Log.i(TAG, "adding let go, the page was left")
        if (photos.isEmpty()) close()
    }

    /** One press; the sound that answers it, or null where it isn't the page's. */
    fun key(code: Int, repeat: Int, held: Boolean): OsSounds.Kind? {
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        val back = code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
        if ((ok || back) && repeat > 0) return null
        if (adding) {
            if (ok || back) { stopAdding(); return if (ok) OsSounds.Kind.Select else OsSounds.Kind.Back }
            return OsSounds.Kind.Edge
        }
        if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) { watch(); return OsSounds.Kind.Select }
        return when {
            back -> { back(); OsSounds.Kind.Back }
            ok -> { ok(); OsSounds.Kind.Select }
            code == KeyEvent.KEYCODE_DPAD_UP -> up()
            code == KeyEvent.KEYCODE_DPAD_DOWN -> down()
            // (held, it goes through a large album in strides)
            code == KeyEvent.KEYCODE_DPAD_LEFT -> side(-1, repeat)
            code == KeyEvent.KEYCODE_DPAD_RIGHT -> side(1, repeat)
            else -> null
        }
    }

    private fun up(): OsSounds.Kind = when (row) {
        Row.Tabs -> OsSounds.Kind.Edge
        Row.Cards -> { row = Row.Tabs; OsSounds.Kind.Move }
        Row.Actions -> { toCards(); OsSounds.Kind.Move }
    }

    /** From what can be done with a picture back to the pictures; one taken out stays out. */
    private fun toCards() { row = Row.Cards; removed = null; if (photos.isEmpty()) startAdding() }

    private fun down(): OsSounds.Kind = if (row == Row.Actions && removed != null) { toCards(); OsSounds.Kind.Move } else if (row == Row.Tabs) { row = Row.Cards; OsSounds.Kind.Move } else OsSounds.Kind.Edge

    private fun side(by: Int, repeat: Int): OsSounds.Kind {
        fun step(at: Int, count: Int, set: (Int) -> Unit): OsSounds.Kind = if (at + by in 0 until count) { set(at + by); OsSounds.Kind.Move } else OsSounds.Kind.Edge
        return when (row) {
            Row.Tabs -> step(tab.ordinal, Tab.entries.size) { tab = Tab.entries[it] }
            Row.Actions -> step(actAt, acts().size) { actAt = it }
            Row.Cards -> when (tab) {
                Tab.View -> step(viewAt, AlbumView.entries.size) { viewAt = it }
                Tab.Photos -> {
                    val far = by * (if (repeat > 45) 9 else if (repeat > 24) 4 else if (repeat > 10) 2 else 1)
                    val to = (photoAt + far).coerceIn(0, photos.size)
                    if (to == photoAt) OsSounds.Kind.Edge else { photoAt = to; OsSounds.Kind.Move }
                }
                Tab.Details -> step(detailAt, Detail.entries.size) { detailAt = it }
            }
        }
    }

    private fun back() {
        when {
            watching -> unwatch()
            row == Row.Actions -> toCards()
            else -> close()
        }
    }

    /** The shelf again, on the view the arrows went to if they went to another. */
    fun unwatch() {
        watching = false
        surface.wentTo?.let { viewAt = it.ordinal; saver = NeonDreamStyle.get(context) == NeonDreamStyle.ALBUM }
        Log.i(TAG, "shelf")
    }

    fun watch() {
        watching = true
        surface.wentTo = null
        if (tab == Tab.View) surface.choose(AlbumView.entries[viewAt]) else surface.choose(AlbumStore.setup.value.view)
        Log.i(TAG, "watching")
    }

    /** The view in focus is the one the box's screensaver shows. */
    fun inUse(v: AlbumView) = saver && AlbumStore.setup.value.view == v

    private fun ok() {
        when (row) {
            Row.Tabs -> row = Row.Cards
            Row.Actions -> act(acts()[actAt.coerceIn(acts().indices)])
            Row.Cards -> when (tab) {
                Tab.View -> {
                    val v = AlbumView.entries[viewAt]
                    if (inUse(v)) { watch(); return }
                    AlbumStore.set(context) { it.copy(view = v) }
                    NeonDreamStyle.set(context, NeonDreamStyle.ALBUM)
                    saver = true
                    surface.choose(v)
                    Log.i(TAG, "screensaver ${v.key}")
                }
                Tab.Photos -> if (photoAt == 0) startAdding() else if (photo != null) {
                    actAt = 0
                    row = Row.Actions
                }
                Tab.Details -> {
                    Detail.entries[detailAt].next(context)
                    surface.look(AlbumStore.setup.value)
                    if (Detail.entries[detailAt] != Detail.Pace && Detail.entries[detailAt] != Detail.Daily) surface.again()
                    // (asked for with nothing of the album on Home yet: the first one now, not tomorrow)
                    if (Detail.entries[detailAt] == Detail.Daily && AlbumStore.setup.value.daily && worn == null) AlbumWallpaper.making {
                        val done = AlbumWallpaper.another(context)
                        main.post { if (done) worn = AlbumWallpaper.lastWorn(context) }
                    }
                }
            }
        }
    }

    private fun act(what: Act) {
        val p = (if (what == Act.PutBack) removed else photo) ?: return
        when (what) {
            Act.Home -> {
                // (on Home at once as far as the page goes: the picture is made in its full size behind it)
                val before = worn
                worn = p.id
                row = Row.Cards
                AlbumWallpaper.making {
                    val done = AlbumWallpaper.wear(context, p)
                    main.post { if (!done && worn == p.id) worn = before; OsNote.say(context, if (done) "On Home now" else "That picture couldn\u2019t be put on Home") }
                }
            }
            Act.Down -> { worn = null; row = Row.Cards; AlbumWallpaper.takeDown(context); OsNote.say(context, "Home has its own wallpaper again") }
            Act.Remove -> {
                removed = p
                actAt = 0
                AlbumStore.remove(context, p)
                photoAt = photoAt.coerceAtMost(photos.size)
                surface.again()
            }
            Act.PutBack -> {
                // (back on the shelf at the press; its file a moment after, and then the show)
                AlbumStore.putBack(context) { main.post { surface.again() } }
                toCards()
                photoAt = (photos.indexOfFirst { it.id == p.id } + 1).coerceAtLeast(1)
            }
        }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** The things about the show that can be set, each a card that steps through its choices. */
    enum class Detail(val title: String, val blurb: String) {
        Pace("Pace", "How long each picture stays, and how quickly the views drift."),
        Clock("Clock", "The time and the date, in the quietest corner of the picture."),
        Dates("When it was taken", "The month under the clock, and how many years ago when it was these very days."),
        Order("Order", "By moment keeps pictures taken together side by side and shuffles the moments. By date goes from the oldest to the newest."),
        Daily("New on Home each day", "A picture from the album behind Home, another one every morning. The same days in earlier years come first.");

        fun value(s: AlbumSetup): String = when (this) {
            Pace -> s.pace.title
            Clock -> if (s.clock) "On" else "Off"
            Dates -> if (s.dates) "On" else "Off"
            Order -> if (s.order == AlbumOrder.Moments) "By moment" else "By date"
            Daily -> if (s.daily) "On" else "Off"
        }

        fun next(context: Context) {
            AlbumStore.set(context) {
                when (this) {
                    Pace -> it.copy(pace = AlbumPace.entries[(it.pace.ordinal + 1) % AlbumPace.entries.size])
                    Clock -> it.copy(clock = !it.clock)
                    Dates -> it.copy(dates = !it.dates)
                    Order -> it.copy(order = if (it.order == AlbumOrder.Moments) AlbumOrder.Time else AlbumOrder.Moments)
                    Daily -> it.copy(daily = !it.daily)
                }
            }
        }
    }

    companion object { const val TAG = "AlbumPage" }
}

/**
 * Neon Tokyo OS: your own album. The album itself plays over the whole screen, and a shelf at its foot
 * chooses how it is shown, looks through the pictures (one can be put on Home) and takes in new ones.
 */
class AlbumActivity : ComponentActivity() {
    private lateinit var surface: AlbumSurface
    private lateinit var ui: AlbumUi

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!NeonOs.box) { finish(); return }
        NeonOs.fullScreen(this)
        AlbumStore.load(this)
        surface = AlbumSurface(this)
        surface.home = "Album"
        surface.quick = true
        ui = AlbumUi(applicationContext, surface)
        ui.close = { finish() }
        read(intent)
        setContent { AlbumPage(ui) }
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::ui.isInitialized) read(intent)
    }

    private fun read(intent: Intent) {
        // (the emulator's walk: the first picture there is without the pixels for the whole screen)
        if (intent.getStringExtra("photo") == "small") {
            ui.tab = AlbumUi.Tab.Photos
            ui.photoAt = ui.photos.indexOfFirst { !AlbumWallpaper.fills(it) && !it.upright }.coerceAtLeast(0) + 1
            ui.row = AlbumUi.Row.Cards
            return
        }
        ui.open(intent.getStringExtra(EXTRA_TAB)?.let { t -> AlbumUi.Tab.entries.firstOrNull { it.name.equals(t, true) } }, intent.getBooleanExtra(EXTRA_ADD, false))
    }

    override fun onResume() { super.onResume(); if (::ui.isInitialized && !ui.adding) surface.onResume() }
    override fun onPause() { super.onPause(); if (::ui.isInitialized) surface.onPause() }

    override fun onStop() { super.onStop(); if (::ui.isInitialized) ui.leftAdding() }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private val mine = HashSet<Int>()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::ui.isInitialized) return super.dispatchKeyEvent(event)
        OneBack.begins(this, event)
        OsAnswer.key(event)
        if (event.action == KeyEvent.ACTION_UP) return mine.remove(event.keyCode) || super.dispatchKeyEvent(event)
        if (ui.watching) {
            val used = surface.key(event)
            if (!used) {
                // (volume, the number keys and the like stay the box's own)
                if (event.keyCode !in ENDS) return super.dispatchKeyEvent(event)
                if (event.repeatCount == 0) { ui.unwatch(); OsSounds.play(OsSounds.Kind.Back, claim = true) }
            }
            mine += event.keyCode
            return true
        }
        val said = ui.key(event.keyCode, event.repeatCount, event.isLongPress)
        if (said == null && event.keyCode !in ENDS) return super.dispatchKeyEvent(event)
        mine += event.keyCode
        said?.let { OsSounds.play(it, claim = true) }
        return true
    }

    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (::ui.isInitialized) { ui.watching = false; ui.leftAdding() } }

    companion object {
        const val EXTRA_TAB = "tab"
        const val EXTRA_ADD = "add"
        private val ENDS = setOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

        /** Opens the album: at how it is shown, or at its pictures ([tab] "photos"). */
        fun open(context: Context, tab: String? = null, add: Boolean = false) {
            Log.i(AlbumUi.TAG, "asked for ${tab ?: "view"} at ${SystemClock.uptimeMillis()}")
            runCatching {
                context.startActivity(Intent(context, AlbumActivity::class.java).putExtra(EXTRA_TAB, tab ?: "view").putExtra(EXTRA_ADD, add).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Log.w(AlbumUi.TAG, "the album didn't open", it) }
        }
    }
}
