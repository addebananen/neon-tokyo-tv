package com.lumera.app.launcher

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import com.lumera.app.os.prefsOf
import kotlin.math.abs

/** How much of Home's board a widget takes: one place, two side by side, or two by two. */
enum class BoardSize(val cols: Int, val rows: Int, val title: String) {
    Small(1, 1, "Small"),
    Wide(2, 1, "Wide"),
    Large(2, 2, "Large");

    val cells get() = cols * rows
}

/** What can stand on Home's board, with the one line that says what it is for. */
enum class BoardKind(val title: String, val says: String, val first: BoardSize, val many: Boolean = false, val sizes: List<BoardSize> = BoardSize.entries) {
    Tonight("Tonight", "What you are in the middle of, and how late it gets if you start now", BoardSize.Wide),
    Countdown("Countdown", "The days left to something you look forward to", BoardSize.Small, many = true),
    Photo("Photo", "A picture of your own from the album, another one every day", BoardSize.Large, many = true),
    Household("Everyone", "What each person here watched last", BoardSize.Wide),
    Week("This week", "A window lit for every half hour you spent here, in the light of what was on", BoardSize.Wide),
    Note("Note", "A few words for whoever sits down next", BoardSize.Wide),
    City("City", "The time and the light in another city right now", BoardSize.Small, many = true),
    Music("Now playing", "What plays. OK pauses it and starts it again", BoardSize.Wide),
    Lights("Lights", "The lamps at home, all out in one press", BoardSize.Wide),
    Sky("Sky", "The sun's way over the day, and tonight's moon", BoardSize.Wide),
    Weather("Weather", "Now, the hours to come and the days after", BoardSize.Small),
    Hockey("Hockey", "The next match of the team you follow", BoardSize.Wide),
    Agenda("What comes", "Your calendars and reminders in one place, and how long is left", BoardSize.Wide),
    /** A card another part of the OS lends the board ([TodayExtra]): the Bass Dojo's day. */
    Extra("", "", BoardSize.Wide, sizes = listOf(BoardSize.Wide))
}

/** One widget on the board: its own [id], what it is, how large, and what it was told ([opts]). */
data class BoardItem(val id: String, val kind: BoardKind, val size: BoardSize = kind.first, val opts: Map<String, String> = emptyMap()) {
    fun with(key: String, value: String?): BoardItem = copy(opts = if (value == null) opts - key else opts + (key to value))
}

/** A profile's board: its widgets in order, and whether the first row stands on Home at rest. */
data class BoardSetup(val items: List<BoardItem>, val inSight: Boolean = false)

/** Where a widget stands: its first column and row, and its size. */
data class BoardPlace(val id: String, val col: Int, val row: Int, val size: BoardSize) {
    val right get() = col + size.cols
    val foot get() = row + size.rows
    fun covers(c: Int, r: Int) = c in col until right && r in row until foot
}

/**
 * How the board lays itself out: four columns, three rows, no holes left on purpose. The widgets
 * are only an order; each takes the first place it fits in, so one that grows, moves or goes makes
 * the others step aside by the same rule every time, and nothing ever lies over anything.
 */
internal object BoardRules {
    const val COLS = 4
    const val ROWS = 3

    /** Where [items] stand, or null when they don't all fit. */
    fun lay(items: List<BoardItem>): List<BoardPlace>? {
        val taken = Array(ROWS) { BooleanArray(COLS) }
        return items.map { item ->
            place(taken, item.id, item.size) ?: return null
        }
    }

    private fun place(taken: Array<BooleanArray>, id: String, size: BoardSize): BoardPlace? {
        for (row in 0..ROWS - size.rows) for (col in 0..COLS - size.cols) {
            val free = (row until row + size.rows).all { r -> (col until col + size.cols).all { c -> !taken[r][c] } }
            if (!free) continue
            for (r in row until row + size.rows) for (c in col until col + size.cols) taken[r][c] = true
            return BoardPlace(id, col, row, size)
        }
        return null
    }

    fun fits(items: List<BoardItem>): Boolean = lay(items) != null

    /** The first free single place, where the plus stands, or null on a full board. */
    fun free(items: List<BoardItem>): BoardPlace? = lay(items + BoardItem(PLUS, BoardKind.City, BoardSize.Small))?.last()

    /** [items] with [id] moved one step ([dx], [dy]): the order that puts it nearest there; the same list when there is no such place. */
    fun moved(items: List<BoardItem>, id: String, dx: Int, dy: Int): List<BoardItem> {
        val me = items.firstOrNull { it.id == id } ?: return items
        val before = lay(items) ?: return items
        val at = before.first { it.id == id }
        val rest = items - me
        return (0..rest.size).mapNotNull { i ->
            val order = rest.toMutableList().apply { add(i, me) }
            val places = lay(order) ?: return@mapNotNull null
            val to = places.first { it.id == id }
            val along = if (dx != 0) (to.col - at.col) * dx else (to.row - at.row) * dy
            val aside = if (dx != 0) abs(to.row - at.row) else abs(to.col - at.col)
            // (a step along a row stays in the row; a step up or down may slide a column)
            if (along <= 0 || (dx != 0 && aside > 0)) return@mapNotNull null
            val stir = places.count { p -> p.id != id && before.first { it.id == p.id }.let { it.col != p.col || it.row != p.row } }
            Triple(along * 100 + aside * 10 + stir, i, order)
        }.minWithOrNull(compareBy({ it.first }, { it.second }))?.third ?: items
    }

    /** [items] with [id] in the next size it comes in ([step] 1 larger, -1 smaller) that still fits, or the same list. */
    fun resized(items: List<BoardItem>, id: String, step: Int): List<BoardItem> {
        val me = items.firstOrNull { it.id == id } ?: return items
        var at = me.kind.sizes.indexOf(me.size)
        while (true) {
            at += step
            val size = me.kind.sizes.getOrNull(at) ?: return items
            val next = items.map { if (it.id == id) it.copy(size = size) else it }
            if (fits(next)) return next
        }
    }

    /** Which of [places] an arrow ([dx], [dy]) goes to from [from]; null past the board's edge. */
    fun next(places: List<BoardPlace>, from: String, dx: Int, dy: Int, wasCol: Int = -1): String? {
        val me = places.firstOrNull { it.id == from } ?: return null
        // (coming down a column of a wide widget goes on down that column)
        val col = if (wasCol in me.col until me.right) wasCol else me.col
        return places.filter { it.id != from }.mapNotNull { p ->
            val along = when {
                dx > 0 -> p.col - me.right
                dx < 0 -> me.col - p.right
                dy > 0 -> p.row - me.foot
                else -> me.row - p.foot
            }
            if (along < 0) return@mapNotNull null
            val aside = if (dx != 0) gap(me.row, me.foot, p.row, p.foot) else gap(col, col + 1, p.col, p.right)
            // (sideways only along the rows it stands on; up and down to the nearest)
            if (dx != 0 && aside > 0) return@mapNotNull null
            val far = if (dx != 0) abs(p.row - me.row) else abs(p.col - col)
            p.id to along * 100 + aside * 10 + far
        }.minByOrNull { it.second }?.first
    }

    private fun gap(a0: Int, a1: Int, b0: Int, b1: Int): Int = maxOf(b0 - a1 + 1, a0 - b1 + 1, 0)

    const val PLUS = "plus"
}

/**
 * Each profile's board on Home (Neon Tokyo OS on the box): which widgets, in what order, how large,
 * and what each was told. Nobody has to choose any: a new profile starts with its evening, the
 * hour in Tokyo and the days to the next feast (and in the morning the day's light), kept out of sight under the apps until Down
 * is pressed.
 */
internal object HomeBoard {
    private const val PREFS = "neon_home_board"
    private val _version = MutableStateFlow(0)
    /** Goes up on every change, for Home to read the board again. */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun get(context: Context, profileId: String): BoardSetup {
        val text = context.prefsOf(PREFS).getString(profileId, null) ?: return started(context, profileId)
        return runCatching { read(text) }.getOrNull() ?: started(context, profileId)
    }

    fun set(context: Context, profileId: String, setup: BoardSetup) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(profileId, write(setup)).apply()
        _version.update { it + 1 }
    }

    fun reset(context: Context, profileId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(profileId).remove("lived:$profileId").apply()
        _version.update { it + 1 }
    }

    fun changed() = _version.update { it + 1 }

    /** When [profileId] wants to be in bed, minutes into the day; null until they have said. */
    fun bed(context: Context, profileId: String): Int? = context.prefsOf(PREFS).getInt("bed:$profileId", -1).takeIf { it >= 0 }

    fun setBed(context: Context, profileId: String, minutes: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("bed:$profileId", minutes).apply()
        _version.update { it + 1 }
    }

    /** A new widget of [kind]: an id nobody on [items] has. */
    fun fresh(items: List<BoardItem>, kind: BoardKind, opts: Map<String, String> = emptyMap()): BoardItem {
        val used = items.map { it.id }.toSet()
        val name = kind.name.lowercase()
        val id = generateSequence(1) { it + 1 }.map { "$name$it" }.first { it !in used }
        return BoardItem(id, kind, kind.first, opts)
    }

    /**
     * The board of a profile that has not touched it: its evening and Tokyo's hour, and first of all
     * what it had chosen as Today cards before there was a board, which then stay in sight.
     */
    private fun started(context: Context, profileId: String): BoardSetup =
        lived(context, profileId) ?: starting(HomeToday.chosen(context, profileId), HomeToday.added(context, profileId), morning = asMorning ?: morning(System.currentTimeMillis()))

    /** The board a person's own first weeks made ([settle]), or null before that. */
    private fun lived(context: Context, profileId: String): BoardSetup? =
        context.prefsOf(PREFS).getString("lived:$profileId", null)?.let { runCatching { read(it) }.getOrNull() }

    /**
     * Once [profileId]'s weeks say enough, a board nobody has touched is put together from them
     * ([WeekRules.board]): one time, kept as it is until somebody changes it, and seen the next time
     * Home comes up, never as one looks at it.
     */
    fun settle(context: Context, profileId: String) {
        if (!untouched(context, profileId) || context.prefsOf(PREFS).contains("lived:$profileId") || HomeToday.chosen(context, profileId) != null) return
        val bits = HomeWeek.get(context, profileId)
        if (!WeekRules.known(bits)) return
        val made = BoardSetup(ofWeek(context, bits), inSight = true)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lived:$profileId", write(made)).apply()
        android.util.Log.i("HomeBoard", "lived in: ${made.items.joinToString { it.id }}")
    }

    /** [profileId]'s board is the one their own weeks made, as it came: Home says so until they have changed it. */
    fun fromWeek(context: Context, profileId: String): Boolean = untouched(context, profileId) && context.prefsOf(PREFS).contains("lived:$profileId")

    /** What [bits] make of a board, with what is on the box now: its pictures, its people, its lamps. */
    fun ofWeek(context: Context, bits: List<WeekBit>, day: Map<String, String> = emptyMap(), city: BoardCity? = null): List<BoardItem> = WeekRules.board(
        bits, photos = com.lumera.app.album.AlbumStore.photos.value.isNotEmpty(), people = HomeProfiles.get(context).profiles.value.size,
        lights = TodayCache.allLights.isNotEmpty(), day = day, city = city
    )

    /** The hour of a new board for the emulator's shots, whatever its clock says. */
    @Volatile var asMorning: Boolean? = null

    /** The box's own clock says it is before noon, and no longer night. */
    internal fun morning(now: Long): Boolean = java.util.Calendar.getInstance().run { timeInMillis = now; get(java.util.Calendar.HOUR_OF_DAY) in 5..10 }

    /** Nobody has touched [profileId]'s board: it is still the OS's to put in the hour's order. */
    fun untouched(context: Context, profileId: String): Boolean = context.prefsOf(PREFS).getString(profileId, null) == null

    internal fun starting(cards: Set<TodayCard>?, added: Set<String>, morning: Boolean = false): BoardSetup {
        val had = buildList {
            if (cards != null) {
                if (TodayCard.Hockey in cards) add(BoardItem("hockey1", BoardKind.Hockey))
                if (TodayCard.Weather in cards) { add(BoardItem("sky1", BoardKind.Sky, BoardSize.Small)); add(BoardItem("weather1", BoardKind.Weather)) }
            }
            added.forEach { add(BoardItem("extra-$it", BoardKind.Extra, opts = mapOf("key" to it))) }
        }
        // (what the hour asks for stands first: the day's light in the morning, how late it gets for
        // the rest of it. Only until the board is one's own: then nothing on it moves by itself)
        val own = listOfNotNull(
            BoardItem("sky1", BoardKind.Sky).takeIf { morning && had.none { it.kind == BoardKind.Sky } },
            // (and the next day everyone waits for: the first row is full, h16)
            BoardItem("tonight1", BoardKind.Tonight), BoardItem("city1", BoardKind.City, opts = mapOf("city" to "tokyo")), BoardItem("countdown1", BoardKind.Countdown)
        )
        val items = (had + own).let { all -> all.filterIndexed { i, _ -> BoardRules.fits(all.take(i + 1)) } }
        // (its first row stands under the apps from the start: what makes Home one's own waited unseen
        // under it, and few would have pressed Down to find it, critic h15)
        return BoardSetup(items, inSight = true)
    }

    internal fun write(setup: BoardSetup): String = JSONObject()
        .put("sight", setup.inSight)
        .put("items", JSONArray().also { a ->
            setup.items.forEach { i ->
                a.put(JSONObject().put("id", i.id).put("kind", i.kind.name).put("size", i.size.name).put("opts", JSONObject(i.opts as Map<*, *>)))
            }
        }).toString()

    /** What [write] wrote; a widget this version doesn't know is left out, never the whole board. */
    internal fun read(text: String): BoardSetup {
        val o = JSONObject(text)
        val a = o.optJSONArray("items") ?: JSONArray()
        val items = (0 until a.length()).mapNotNull { n ->
            val i = a.optJSONObject(n) ?: return@mapNotNull null
            val kind = BoardKind.entries.firstOrNull { it.name == i.optString("kind") } ?: return@mapNotNull null
            val size = BoardSize.entries.firstOrNull { it.name == i.optString("size") && it in kind.sizes } ?: kind.first
            val opts = i.optJSONObject("opts")?.let { p -> p.keys().asSequence().associateWith { p.getString(it) } }.orEmpty()
            BoardItem(i.optString("id").ifBlank { return@mapNotNull null }, kind, size, opts)
        }.distinctBy { it.id }
        // (a board another version could hold more on: what doesn't fit is left out from the end)
        return BoardSetup(items.fold(emptyList()) { kept, i -> if (BoardRules.fits(kept + i)) kept + i else kept }, o.optBoolean("sight"))
    }

    /** Boards for the emulator's shots, by name. */
    internal fun staged(name: String): BoardSetup? {
        fun i(kind: BoardKind, size: BoardSize, vararg opts: Pair<String, String>) = BoardItem("${kind.name.lowercase()}1", kind, size, mapOf(*opts))
        val day = "${dayOf(System.currentTimeMillis()) + 45}"
        return when (name) {
            "family" -> BoardSetup(listOf(
                i(BoardKind.Photo, BoardSize.Large), i(BoardKind.Tonight, BoardSize.Wide), i(BoardKind.City, BoardSize.Small, "city" to "sydney", "who" to "Mum"),
                i(BoardKind.Countdown, BoardSize.Small, "day" to day, "name" to "S\u00e4len"), i(BoardKind.Note, BoardSize.Wide), i(BoardKind.Household, BoardSize.Wide)
            ), inSight = true)
            "evening" -> BoardSetup(listOf(
                i(BoardKind.Tonight, BoardSize.Large), i(BoardKind.City, BoardSize.Large, "city" to "newyork"), i(BoardKind.Lights, BoardSize.Wide), i(BoardKind.Music, BoardSize.Wide)
            ))
            "week" -> BoardSetup(listOf(
                i(BoardKind.Week, BoardSize.Large), i(BoardKind.Music, BoardSize.Wide), i(BoardKind.City, BoardSize.Small, "city" to "sydney", "who" to "Mum"),
                i(BoardKind.Countdown, BoardSize.Small, "day" to day, "name" to "S\u00e4len"), i(BoardKind.Tonight, BoardSize.Wide), i(BoardKind.Household, BoardSize.Wide)
            ))
            "days" -> BoardSetup(listOf(
                i(BoardKind.Weather, BoardSize.Large), i(BoardKind.Hockey, BoardSize.Large), i(BoardKind.Sky, BoardSize.Wide), i(BoardKind.Countdown, BoardSize.Wide, "day" to day, "name" to "S\u00e4len")
            ))
            "agenda" -> BoardSetup(listOf(
                i(BoardKind.Agenda, BoardSize.Large), i(BoardKind.Weather, BoardSize.Wide), i(BoardKind.Lights, BoardSize.Wide), i(BoardKind.Tonight, BoardSize.Wide), i(BoardKind.Music, BoardSize.Wide)
            ), inSight = true)
            else -> null
        }
    }

    /** Made-up evenings, people and lamps, for the emulator's shots. */
    var demo by mutableStateOf(false)
}
