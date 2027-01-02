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
import androidx.compose.ui.graphics.ImageBitmap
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
import com.lumera.app.launcher.OsPhotoLooks
import com.lumera.app.os.OsNote
import com.lumera.app.os.OsSounds

private val ARROWS = setOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
private val BOX = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE)

/** Where the album's page is and what the remote does there; the page only draws it. */
internal class AlbumUi(private val context: Context, val surface: AlbumSurface) {
    enum class Tab(val title: String) { View("View"), Photos("Pictures"), Details("Details") }
    enum class Row { Tabs, Cards, Actions }
    /** What can be done with the picture in focus. */
    enum class Act(val title: String) { Home("Put on Home"), Pair("Side by side"), Move("Move it"), Daily("New each morning"), Down("Take down"), Look("Make a look of it"), Words("Write on it"), Remove("Remove"), PutBack("Put it back") }

    private var dressing = false
    /** The picture somebody is writing on. */
    var writing by mutableStateOf<Photo?>(null)
    var tab by mutableStateOf(Tab.View)
    var row by mutableStateOf(Row.Cards)
    var viewAt by mutableIntStateOf(AlbumStore.setup.value.view.ordinal)
    /** 0 is Add from phone, a picture's place is one more than on the shelf ([AlbumShelf.order]). */
    var photoAt by mutableIntStateOf(1)
    private var shelfRow = 0
    var detailAt by mutableIntStateOf(0)
    var actAt by mutableIntStateOf(0)
    /** The show alone, the shelf away. */
    var watching by mutableStateOf(false)
    /** The picture in focus alone, the shelf away; the arrows go to the ones beside it. */
    var looking by mutableStateOf(false)
    /** The picture being put on Home, under Home's own outline, and where it stands there. */
    var placing by mutableStateOf<Photo?>(null)
    var place by mutableStateOf<AlbumWallpaper.Place?>(null)
    /** The upright ones that can share Home with it, the nearest in time first. */
    var mates by mutableStateOf<List<Photo>>(emptyList())
    /** OK is down on a card: what it does comes as it is let go of, or once it has been held. */
    var pressed by mutableStateOf(false)
    var adding by mutableStateOf(false)
    /** The album is what the box's screensaver shows. */
    var saver by mutableStateOf(NeonDreamStyle.get(context) == NeonDreamStyle.ALBUM)
    /** The picture on Home, by its id. */
    var worn by mutableStateOf(AlbumWallpaper.worn(context))
    /** The picture just taken out, while it can be put back. */
    var removed by mutableStateOf<Photo?>(null)

    // ---- What a phone is sending ----
    val landed: SnapshotStateList<Landing> = mutableStateListOf()

    /** One print on the table: [small], the phone's own little copy, until the [photo] itself is in. */
    class Landing(val key: String, val small: ImageBitmap?, photo: Photo?) { var photo by mutableStateOf(photo) }
    var arrived by mutableIntStateOf(0)
    /** Those that came this time: the same one sent again is one all the same. */
    val came = HashSet<String>()
    var left by mutableIntStateOf(0)
    var phone by mutableStateOf(false)
    /** Nothing has come from it for a while, though it had more to send. */
    var quiet by mutableStateOf(false)

    /** Nobody has pressed anything for a while: the show has taken the whole screen, and the first press gives the page back. */
    var resting by mutableStateOf(false)
    var touched by mutableIntStateOf(0)
    /** So long without a press before that, in seconds (the emulator's walk is slower than anyone's thumb). */
    var restAfter by mutableIntStateOf(40)

    val photos get() = AlbumStore.photos.value
    private var shelved: List<Photo>? = null
    /** The pictures as they stand on the shelf; laid out once for an album ([settle]). */
    var shelf by mutableStateOf(AlbumShelf(emptyList()))
        private set
    val photo: Photo? get() = shelf.order.getOrNull(photoAt - 1)
    // (asked at every press and every drawing of the row: worked out once for a picture)
    private var twoFor by mutableStateOf<Triple<Photo, List<Photo>, Boolean>?>(null)
    private var twoAsked: Pair<Photo, List<Photo>>? = null
    private fun two(): List<Act> {
        val p = photo ?: return emptyList()
        val all = photos
        twoFor?.takeIf { it.first === p && it.second === all }?.let { return if (it.third) listOf(Act.Pair) else emptyList() }
        if (!com.lumera.app.os.NeonOs.box) return if (AlbumWallpaper.mates(p, all).isNotEmpty().also { twoFor = Triple(p, all, it) }) listOf(Act.Pair) else emptyList()
        // (every picture of the album is asked whether it goes beside this one: off the main thread, for
        // the picture one stays on; the button comes in its place and the focus keeps its own. It held
        // the arrow along the shelf of a large album; speed critic, round 31)
        if (twoAsked?.let { it.first === p && it.second === all } != true) {
            twoAsked = p to all
            finder.execute {
                if (twoAsked?.first !== p) return@execute
                // (and who is in it, before one is asked where to put it)
                AlbumStore.know(p)
                val can = runCatching { AlbumWallpaper.mates(p, all).isNotEmpty() }.getOrDefault(false)
                main.post {
                    if (twoAsked?.first !== p) return@post
                    if (can && row == Row.Actions && actAt >= 1 && photo === p && removed == null) actAt++
                    twoFor = Triple(p, all, can)
                }
            }
        }
        return emptyList()
    }
    private val finder by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "album-pairs").apply { isDaemon = true } }.also { (it as? java.util.concurrent.ThreadPoolExecutor)?.apply { setKeepAliveTime(10, java.util.concurrent.TimeUnit.SECONDS); allowCoreThreadTimeOut(true) } } }
    fun acts(): List<Act> = if (removed != null) listOf(Act.PutBack) else if (photo?.id == worn) listOf(Act.Move) + two() + (if (AlbumStore.setup.value.daily) emptyList() else listOf(Act.Daily)) + listOf(Act.Down, Act.Look, Act.Words, Act.Remove) else listOf(Act.Home) + two() + listOf(Act.Look, Act.Words, Act.Remove)

    /** The shelf laid out for the album as it is now, the focus still on the same picture though others have come before it. */
    fun settle() {
        val now = photos
        if (now === shelved) return
        val id = photo?.id
        shelf = AlbumShelf(now)
        shelved = now
        val at = shelf.placeOf(id)
        photoAt = if (at > 0) at else photoAt.coerceAtMost(now.size)
    }

    /** Nothing of the page over the show. */
    val away get() = watching || looking || resting || placing != null

    var close: () -> Unit = {}

    fun open(tab: Tab?, add: Boolean) {
        settle()
        val empty = photos.isEmpty()
        row = Row.Cards
        plain()
        if (tab != null) this.tab = tab
        if (this.tab == Tab.Photos) photoAt = shelf.placeOf(worn).coerceAtLeast(if (empty) 0 else 1)
        if (add || empty) startAdding()
        Log.i(TAG, "page ${this.tab.name.lowercase()}, ${photos.size} pictures${if (adding) ", adding" else ""}")
    }

    /** The page itself again, with nothing under way on it. */
    fun plain() {
        letGo()
        watching = false
        looking = false
        resting = false
        writing = null
        if (placing != null) { placing = null; place = null; surface.place(null, null) }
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
        if (arrived > 0) { toLanded(); if (tab == Tab.Photos) row = Row.Cards }
        if (byItself) say()
    }

    /** The album became the screensaver by itself, and nobody has been told yet. */
    private var byItself = false
    private fun say() { byItself = false; OsNote.say(context, "Your album is the screensaver now") }

    /** One more has landed. An album somebody has filled is what the box rests on, unless they have picked something else for that. */
    fun filled() {
        if (photos.size < FEW || NeonDreamStyle.chosen(context)) return
        NeonDreamStyle.set(context, NeonDreamStyle.ALBUM)
        saver = true
        byItself = true
        Log.i(TAG, "screensaver by itself")
        // (said once the code is out of the way)
        if (!adding) say()
    }

    /** The one that landed last, wherever its day put it on the shelf. */
    private fun toLanded() { settle(); photoAt = shelf.placeOf(landed.lastOrNull { it.photo != null }?.photo?.id).coerceAtLeast(1) }

    /** The page left while the code stood there and nothing was on its way: it is not what the album opens on next. */
    fun leftAdding() {
        if (!adding || left > 0) return
        adding = false
        surface.again()
        if (arrived > 0) toLanded()
        Log.i(TAG, "adding let go, the page was left")
        if (photos.isEmpty()) close()
    }

    // ---- OK, let go of or held ----

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val hold = Runnable { held() }

    /** Holding OK does something of its own here. */
    private fun holds() = if (placing != null || looking) true else !away && row == Row.Cards && (tab == Tab.View || (tab == Tab.Photos && photo != null))

    /** OK goes down while the show has the screen: let go of, the page comes back; held, it comes back at the picture in front. */
    fun press() { pressed = true; main.removeCallbacks(hold); main.postDelayed(hold, HOLD_MS) }

    /** The picture in front, and what can be done with it. */
    private fun thisOne() {
        settle()
        val at = shelf.placeOf(surface.leading?.id)
        if (at < 1) { OsSounds.play(OsSounds.Kind.Edge, claim = true); return }
        unwatch()
        tab = Tab.Photos
        removed = null
        stand(at)
        actAt = 0
        row = Row.Actions
        OsSounds.play(OsSounds.Kind.Open, claim = true)
        Log.i(TAG, "this one")
    }

    fun held() {
        if (!pressed) return
        val front = watching || rested
        letGo()
        if (front) { thisOne(); return }
        // (the one looked at: what can be done with it)
        if (looking) { looking = false; actAt = 0; row = Row.Actions; OsSounds.play(OsSounds.Kind.Open, claim = true); Log.i(TAG, "this one"); return }
        val p = placing
        if (p != null && mates.isEmpty() && AlbumWallpaper.sizes(p).size < 2) { OsSounds.play(OsSounds.Kind.Edge, claim = true); return }
        when {
            p != null -> size(p)
            tab == Tab.View -> watch()
            else -> look()
        }
        OsSounds.play(OsSounds.Kind.Open, claim = true)
    }

    /** OK is up again: a short press does what a press does. */
    fun released() { if (pressed) { val back = rested; letGo(); if (!back) ok() } }

    /** The press that is down gave the page back from its rest: let go of, that was all it did. */
    private var rested = false

    private fun letGo() { pressed = false; rested = false; main.removeCallbacks(hold) }

    /** One press; the sound that answers it, or null where it isn't the page's. */
    fun key(code: Int, repeat: Int, long: Boolean): OsSounds.Kind? {
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        val back = code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
        touched++
        // (louder, softer, silent: the box's own, whatever is on)
        if (code in BOX) return null
        if (resting) {
            resting = false
            // (Play asks for just what is there: it stays)
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) { watch(); return OsSounds.Kind.Select }
            Log.i(TAG, "shelf")
            // (held, it asks for the picture that was in front, as it does when one is watching)
            if (ok) { press(); rested = true }
            return OsSounds.Kind.Back
        }
        if (ok && long) { held(); return null }
        if ((ok || back) && repeat > 0) return null
        if (!ok) letGo()
        if (adding) {
            if (ok || back) { stopAdding(); return if (ok) OsSounds.Kind.Select else OsSounds.Kind.Back }
            return if (code in ARROWS) OsSounds.Kind.Edge else null
        }
        if (ok && holds()) { pressed = true; main.postDelayed(hold, HOLD_MS); return OsSounds.Kind.Select }
        val play = code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
        placing?.let { p ->
            when {
                back -> { plain(); Log.i(TAG, "left where it was"); return OsSounds.Kind.Back }
                play -> { size(p); return OsSounds.Kind.Select }
                else -> return move(p, code, repeat)
            }
        }
        if (looking) return when {
            // (from this one on, the show)
            play -> { looking = false; watch(); OsSounds.Kind.Select }
            back -> { looking = false; Log.i(TAG, "shelf"); OsSounds.Kind.Back }
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_UP -> beside(-1, repeat)
            code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN -> beside(1, repeat)
            else -> null
        }
        if (play) { watch(); return OsSounds.Kind.Select }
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

    // ---- One picture by itself ----

    private fun look() {
        val p = photo ?: return
        looking = true
        see(p, 1)
        Log.i(TAG, "looking at one")
    }

    private fun see(p: Photo, by: Int) {
        surface.pin(p, shelf.order.getOrNull(photoAt - 1 + by))
        surface.tell(p.words ?: p.from ?: if (p.taken > 0L) DAY.format(java.util.Date(p.taken)) else "$photoAt of ${photos.size}")
    }

    private fun beside(by: Int, repeat: Int): OsSounds.Kind? {
        if (repeat % 4 != 0) return null
        if (photoAt + by !in 1..shelf.order.size) return OsSounds.Kind.Edge
        photoAt += by
        photo?.let { see(it, by) }
        return OsSounds.Kind.Move
    }

    // ---- Where it stands behind Home ----

    private fun place(p: Photo) {
        val at = AlbumWallpaper.placeOf(context, p)
        mates = AlbumWallpaper.mates(p, photos)
        placing = p
        place = at
        moved = false
        surface.place(p, at)
        Log.i(TAG, "placing")
        // (one that just landed, who is in it not known yet: it goes where they are seen as soon as it is, unless it has been moved)
        if (p.finder < AlbumFaces.FINDER) finder.execute {
            AlbumStore.know(p)
            val better = AlbumWallpaper.placeOf(context, p)
            val beside = AlbumWallpaper.mates(p, photos)
            main.post { if (placing === p && !moved) { mates = beside; if (better != place) { place = better; surface.place(p, better) } } }
        }
    }
    /** Somebody has had a hand in where it stands: only then is that remembered as its own place. */
    private var moved = false

    /** An arrow moves the picture that way; held, it glides. */
    private fun move(p: Photo, code: Int, repeat: Int): OsSounds.Kind? {
        val by = if (repeat == 0) 160f else 96f
        val at = place ?: return null
        // (side by side, across changes the one beside it, and up and down still move it)
        val beside = at.beside
        if (beside != null && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            val next = mates.getOrNull(mates.indexOf(beside) + if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
            if (next == null || repeat % 3 != 0) return if (repeat == 0) OsSounds.Kind.Edge else null
            stand(p, at.copy(beside = next))
            return OsSounds.Kind.Move
        }
        val to = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> AlbumWallpaper.moved(p, at, -by, 0f)
            KeyEvent.KEYCODE_DPAD_RIGHT -> AlbumWallpaper.moved(p, at, by, 0f)
            KeyEvent.KEYCODE_DPAD_UP -> AlbumWallpaper.moved(p, at, 0f, -by)
            KeyEvent.KEYCODE_DPAD_DOWN -> AlbumWallpaper.moved(p, at, 0f, by)
            else -> return null
        }
        if (to == at) return if (repeat == 0) OsSounds.Kind.Edge else null
        stand(p, to)
        return if (repeat == 0) OsSounds.Kind.Move else null
    }

    private fun size(p: Photo) { place?.let { at -> stand(p, AlbumWallpaper.sized(p, at)) } }

    private fun stand(p: Photo, to: AlbumWallpaper.Place) { moved = true; place = to; surface.place(p, to) }

    /** Put on Home as it stands: there at once as far as the page goes, the picture is made in its full size behind it. */
    private fun wear(p: Photo, at: AlbumWallpaper.Place?) {
        val before = worn
        val byHand = moved
        plain()
        worn = p.id
        row = Row.Cards
        AlbumWallpaper.making {
            val done = AlbumWallpaper.wear(context, p, at, keep = byHand)
            main.post { if (!done && worn == p.id) worn = before; OsNote.say(context, if (done) "On Home now" else "That picture couldn\u2019t be put on Home") }
        }
    }

    private fun up(): OsSounds.Kind = when (row) {
        Row.Tabs -> OsSounds.Kind.Edge
        Row.Cards -> { val over = if (tab == Tab.Photos) shelf.other(photoAt, -1) else null; if (over != null) stand(over) else row = Row.Tabs; OsSounds.Kind.Move }
        Row.Actions -> { toCards(); OsSounds.Kind.Move }
    }

    /** From what can be done with a picture back to the pictures; one taken out stays out. */
    private fun toCards() { row = Row.Cards; removed = null; if (photos.isEmpty()) startAdding() }

    private fun down(): OsSounds.Kind = if (row == Row.Actions && removed != null) { toCards(); OsSounds.Kind.Move } else if (row == Row.Tabs) { row = Row.Cards; OsSounds.Kind.Move } else {
        val under = if (row == Row.Cards && tab == Tab.Photos) shelf.other(photoAt, 1) else null
        if (under != null) { stand(under); OsSounds.Kind.Move } else OsSounds.Kind.Edge
    }

    private fun stand(at: Int) { photoAt = at; shelf.spots.getOrNull(at - 1)?.let { if (!it.tall) shelfRow = it.row } }

    private fun side(by: Int, repeat: Int): OsSounds.Kind {
        fun step(at: Int, count: Int, set: (Int) -> Unit): OsSounds.Kind = if (at + by in 0 until count) { set(at + by); OsSounds.Kind.Move } else OsSounds.Kind.Edge
        return when (row) {
            Row.Tabs -> step(tab.ordinal, Tab.entries.size) { tab = Tab.entries[it] }
            Row.Actions -> step(actAt, acts().size) { actAt = it }
            Row.Cards -> when (tab) {
                Tab.View -> step(viewAt, AlbumView.entries.size) { viewAt = it }
                Tab.Photos -> {
                    val far = by * (if (repeat > 45) 9 else if (repeat > 24) 4 else if (repeat > 10) 2 else 1)
                    val to = shelf.side(photoAt, far, shelfRow)
                    if (to == photoAt) OsSounds.Kind.Edge else { stand(to); OsSounds.Kind.Move }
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

    /** Left alone on a view, the page goes and the view has the screen, as if it had been asked for. */
    fun rest() {
        if (away || adding || row != Row.Cards || tab == Tab.Photos) return
        letGo()
        resting = true
        Log.i(TAG, "resting")
    }

    /** The view in focus is the one the box's screensaver shows. */
    fun inUse(v: AlbumView) = saver && AlbumStore.setup.value.view == v

    private fun ok() {
        if (watching) { unwatch(); return }
        if (looking) { looking = false; Log.i(TAG, "shelf"); return }
        placing?.let { wear(it, place); return }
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
                    if (Detail.entries[detailAt] == Detail.Mix) surface.mixed()
                    else if (Detail.entries[detailAt] !in listOf(Detail.Pace, Detail.Daily, Detail.Frames)) surface.again()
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
            Act.Home, Act.Move -> place(p)
            Act.Words -> writing = p
            Act.Pair -> { place(p); mates.firstOrNull()?.takeIf { place?.beside == null }?.let { stand(p, AlbumWallpaper.paired(p, it)); Log.i(TAG, "side by side") } }
            // (back among the pictures: where the button was there is another one now)
            Act.Daily -> { AlbumStore.set(context) { it.copy(daily = true) }; row = Row.Cards; OsNote.say(context, "Home has another picture every morning now") }
            Act.Down -> { worn = null; row = Row.Cards; AlbumWallpaper.takeDown(context); OsNote.say(context, "Home has its own wallpaper again") }
            Act.Look -> {
                // (said at the press: reading its light and dressing the box in it takes a second or two)
                if (dressing) return
                dressing = true
                row = Row.Cards
                OsNote.say(context, "Dressing the box in its colours")
                OsPhotoLooks.wear(context, p) { name ->
                    dressing = false
                    if (name != null) worn = p.id
                    Log.i(TAG, "look made: $name")
                    OsNote.say(context, if (name != null) "Your box wears $name now" else "That picture couldn\u2019t be read")
                }
            }
            Act.Remove -> {
                removed = p
                actAt = 0
                AlbumStore.remove(context, p)
                settle()
                // (the picture stays up beside the words until it is left out for good)
                surface.more()
            }
            Act.PutBack -> {
                // (back on the shelf at the press; its file a moment after, and then the show)
                AlbumStore.putBack(context) { main.post { surface.more() } }
                toCards()
                settle()
                photoAt = shelf.placeOf(p.id).coerceAtLeast(1)
            }
        }
    }

    /** The things about the show that can be set, each a card that steps through its choices. */
    enum class Detail(val title: String, val blurb: String) {
        Daily("New on Home each day", "Another picture from the album behind Home every morning, these very days in earlier years first."),
        Mix("In the mix", "Which views A Little of Each goes through."),
        Many("How many at once", "How many pictures stand together in Mosaic, Prints, Rivers and the others."),
        Frames("Frames", "What the pictures on the Gallery Wall are framed in."),
        Pace("Pace", "How long each picture stays, and how quickly the views drift."),
        Clock("Clock", "The time and the date, in the quietest corner of the picture."),
        Dates("When it was taken", "When a picture was taken, under the clock or on its frame, or how many years ago when it was these very days."),
        Order("Order", "By moment keeps pictures taken together side by side. By date goes from the oldest to the newest.");

        /** The view what is set here is seen in: the one worn when it is of those, else one that is. */
        fun seenIn(view: AlbumView, count: Int): AlbumView = when (this) {
            Many -> if (view in AlbumCards.COLLAGES) view else AlbumView.Mosaic
            Frames -> AlbumView.Gallery
            Mix -> AlbumView.Mix
            else -> view
        }.of(count)

        /** All it can be, and which of them it is. */
        fun choices(s: AlbumSetup): Pair<List<String>, Int> = when (this) {
            Pace -> AlbumPace.entries.map { it.title } to s.pace.ordinal
            Order -> listOf("By moment", "By date") to (if (s.order == AlbumOrder.Moments) 0 else 1)
            Many -> AlbumMany.entries.map { it.title } to s.many.ordinal
            Mix -> AlbumMix.entries.map { it.title } to s.mix.ordinal
            Frames -> AlbumFrames.entries.map { it.title } to s.frames.ordinal
            else -> listOf("On", "Off") to (if (value(s) == "On") 0 else 1)
        }

        fun value(s: AlbumSetup): String = when (this) {
            Pace -> s.pace.title
            Clock -> if (s.clock) "On" else "Off"
            Dates -> if (s.dates) "On" else "Off"
            Order -> if (s.order == AlbumOrder.Moments) "By moment" else "By date"
            Many -> s.many.title
            Mix -> s.mix.title
            Frames -> s.frames.title
            Daily -> if (s.daily) "On" else "Off"
        }

        fun next(context: Context) {
            AlbumStore.set(context) {
                when (this) {
                    Pace -> it.copy(pace = AlbumPace.entries[(it.pace.ordinal + 1) % AlbumPace.entries.size])
                    Clock -> it.copy(clock = !it.clock)
                    Dates -> it.copy(dates = !it.dates)
                    Order -> it.copy(order = if (it.order == AlbumOrder.Moments) AlbumOrder.Time else AlbumOrder.Moments)
                    Mix -> it.copy(mix = AlbumMix.entries[(it.mix.ordinal + 1) % AlbumMix.entries.size])
                    Many -> it.copy(many = AlbumMany.entries[(it.many.ordinal + 1) % AlbumMany.entries.size])
                    Frames -> it.copy(frames = AlbumFrames.entries[(it.frames.ordinal + 1) % AlbumFrames.entries.size])
                    Daily -> it.copy(daily = !it.daily)
                }
            }
        }
    }

    companion object {
        const val TAG = "AlbumPage"
        const val HOLD_MS = 450L
        /** An album of fewer than this says little about anybody. */
        const val FEW = 8
        val DAY = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.ENGLISH)
    }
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
        AlbumStore.settled(this)
        surface = AlbumSurface(this)
        surface.home = "Album"
        surface.keeps = false
        surface.quick = true
        surface.page(true)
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
        if (intent.hasExtra("rest")) ui.restAfter = intent.getIntExtra("rest", 40).coerceIn(5, 3_600)
        // (the emulator's walk: the first picture there is without the pixels for the whole screen, or the last that has them)
        val asked = intent.getStringExtra("photo")
        if (asked == "small" || asked == "whole" || asked == "pair") {
            ui.plain()
            ui.settle()
            ui.tab = AlbumUi.Tab.Photos
            val order = ui.shelf.order
            ui.photoAt = (if (asked == "pair") order.indexOfFirst { AlbumDeck.yearsAgo(it.taken, System.currentTimeMillis()) != null && AlbumWallpaper.mates(it, order).isNotEmpty() }.let { i -> if (i >= 0) i else order.indexOfFirst { AlbumWallpaper.mates(it, order).isNotEmpty() } } else if (asked == "small") order.indexOfFirst { !AlbumWallpaper.fills(it) && !it.upright } else order.indexOfLast { AlbumWallpaper.fills(it) && !it.upright && it.id != ui.worn }).coerceAtLeast(0) + 1
            ui.row = AlbumUi.Row.Cards
            return
        }
        ui.open(intent.getStringExtra(EXTRA_TAB)?.let { t -> AlbumUi.Tab.entries.firstOrNull { it.name.equals(t, true) } }, intent.getBooleanExtra(EXTRA_ADD, false))
    }

    override fun onResume() { super.onResume(); if (::ui.isInitialized && !ui.adding) surface.onResume() }
    override fun onPause() { super.onPause(); if (::ui.isInitialized) { ui.pressed = false; surface.onPause() } }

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
        if (event.action == KeyEvent.ACTION_UP) {
            if (!mine.remove(event.keyCode)) return super.dispatchKeyEvent(event)
            val watched = ui.watching
            if (event.keyCode in ENDS) ui.released()
            if (watched && !ui.watching) OsSounds.play(OsSounds.Kind.Back, claim = true)
            return true
        }
        if (ui.watching) {
            val used = surface.key(event)
            if (!used) {
                // (volume, the number keys and the like stay the box's own)
                val play = event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY || event.keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE
                if (!play && event.keyCode !in ENDS) return super.dispatchKeyEvent(event)
                if (event.repeatCount == 0) {
                    if (play) { surface.halt(when (event.keyCode) { KeyEvent.KEYCODE_MEDIA_PAUSE -> true; KeyEvent.KEYCODE_MEDIA_PLAY -> false; else -> null }); OsSounds.play(OsSounds.Kind.Select, claim = true) }
                    else if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_ESCAPE) { ui.unwatch(); OsSounds.play(OsSounds.Kind.Back, claim = true) }
                    else ui.press()
                } else if (event.isLongPress) ui.held()
            }
            mine += event.keyCode
            return true
        }
        val said = ui.key(event.keyCode, event.repeatCount, event.isLongPress)
        if (said == null && event.keyCode !in ENDS && !(ui.away && event.keyCode in ARROWS)) return super.dispatchKeyEvent(event)
        mine += event.keyCode
        said?.let { OsSounds.play(it, claim = true) }
        return true
    }

    override fun onUserLeaveHint() { super.onUserLeaveHint(); if (::ui.isInitialized) { ui.plain(); ui.leftAdding() } }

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
