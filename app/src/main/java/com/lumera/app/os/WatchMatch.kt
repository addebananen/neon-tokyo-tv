package com.lumera.app.os

/**
 * Neon Tokyo OS: "What should we watch?". Everyone in the room swipes the same pile of films on
 * their phone, yes or no; the first one every phone in the room said yes to is the match, and the
 * TV shows it. A phone that has gone quiet for a while (locked, left the room) stops counting, so
 * one forgotten phone never holds the others up. Pure Kotlin: the page's server and the TV's
 * sheet share one of these.
 */
class WatchMatch {
    data class Title(
        val id: String,
        val type: String,
        val name: String,
        val year: String = "",
        val genres: List<String> = emptyList(),
        val rating: String = "",
        val about: String = "",
        val poster: String = "",
        val background: String = "",
        /** On the watching profile's list already. */
        val mine: Boolean = false,
        /** Its mark on the card: the streaming service's row it came from ("On Netflix"), "Continue watching", or "". */
        val from: String = ""
    )

    /** A phone in the room, as the TV draws it. */
    data class Player(val id: String, val name: String, val seat: Int, val swiped: Int, val liked: Int, val away: Boolean)

    private class Seat(val id: String, val name: String, val seat: Int, var seen: Long) {
        val votes = LinkedHashMap<String, Boolean>()
    }

    private val seats = LinkedHashMap<String, Seat>()
    private var nextSeat = 0
    /** Matches the room chose to swipe on past: never the match again. */
    private val passed = HashSet<String>()

    var deck: List<Title> = emptyList()
        private set
    /** Grows each time the pile changes, so a phone knows to fetch it again. */
    var version = 0
        private set
    var match: Title? = null
        private set
    /**
     * One phone alone asked for a pick of its own ("Just me"): while no other phone is in the
     * room, its first yes is the match. A second phone in makes it a room again.
     */
    var solo = false
        private set

    /** A new pile (films, series or both): the votes start again, the phones stay. */
    @Synchronized
    fun setDeck(titles: List<Title>) {
        deck = titles.distinctBy { it.id }
        version++
        match = null
        passed.clear()
        seats.values.forEach { it.votes.clear() }
    }

    /**
     * The film app's Home rows woven into the pile once they come (they may be slower than
     * Cinemeta's): the first [keep] cards stay where they are, since phones may hold them, and the
     * rest takes the rows' titles every other card. Titles already in the pile take the row's mark.
     */
    @Synchronized
    fun weaveIn(home: List<Title>, keep: Int = 3): Int {
        if (home.isEmpty()) return 0
        val head = deck.take(keep)
        val headIds = head.mapTo(HashSet()) { it.id }
        val rows = home.filter { it.id !in headIds }.distinctBy { it.id }
        if (rows.isEmpty()) return 0
        val before = deck.size
        deck = head + fromHome(deck.drop(keep), rows)
        version++
        return deck.size - before
    }

    /** More of the same pile at its end, for phones that swiped through all of it. */
    @Synchronized
    fun addToDeck(more: List<Title>): Int {
        val have = deck.mapTo(HashSet()) { it.id }
        val fresh = more.filter { have.add(it.id) }
        if (fresh.isEmpty()) return 0
        deck = deck + fresh
        version++
        return fresh.size
    }

    /**
     * A phone joins, or comes back (a reloaded page keeps its id): its seat. A name left empty
     * becomes "Phone 2" and so on; a name already in the room gets a number after it.
     */
    @Synchronized
    fun join(id: String, name: String, now: Long): Player {
        seats[id]?.let { it.seen = now; return it.player(now) }
        val clean = name.trim().replace(Regex("\\s+"), " ").take(NAME_MOST)
        val base = clean.ifEmpty { "Phone ${seats.size + 1}" }
        var unique = base
        var n = 2
        while (seats.values.any { it.name.equals(unique, ignoreCase = true) }) unique = "$base ${n++}"
        val seat = Seat(id, unique, nextSeat++, now)
        seats[id] = seat
        check(now)
        return seat.player(now)
    }

    /** The phone is still there (each look at the room says so). False for a phone not in it. */
    @Synchronized
    fun seen(id: String, now: Long): Boolean {
        val seat = seats[id] ?: return false
        seat.seen = now
        // (each look at the room checks it: a phone gone quiet stops counting after two minutes,
        // and the others' yeses then make the match without anyone swiping again; it waited for
        // a swipe, a join or a leave before, function critic. Back from away, it counts again, so
        // a match the others made without it stands.)
        check(now)
        return true
    }

    @Synchronized
    fun leave(id: String, now: Long) {
        if (seats.remove(id) != null) check(now)
    }

    /** One swipe. The match, if this swipe made one. */
    @Synchronized
    fun vote(id: String, titleId: String, like: Boolean, now: Long): Title? {
        val seat = seats[id] ?: return null
        if (deck.none { it.id == titleId }) return null
        seat.seen = now
        seat.votes[titleId] = like
        val before = match
        check(now)
        return match.takeIf { it != null && it != before }
    }

    /**
     * This phone's last swipe taken back (a thumb that slipped): the title to put on top of its
     * pile again. Not once the room has its match: a match stays made.
     */
    @Synchronized
    fun undo(id: String, now: Long): Title? {
        val seat = seats[id] ?: return null
        if (match != null) return null
        val last = seat.votes.keys.lastOrNull() ?: return null
        seat.votes.remove(last)
        seat.seen = now
        check(now)
        return deck.firstOrNull { it.id == last }
    }

    /** What this phone has still to swipe, in the pile's order. */
    @Synchronized
    fun left(id: String): List<Title> {
        val seat = seats[id] ?: return deck
        return deck.filter { it.id !in seat.votes }
    }

    @Synchronized
    fun players(now: Long): List<Player> {
        check(now)
        return seats.values.map { it.player(now) }
    }

    /** The phones that count now: seen in the last two minutes (the TV's sheet asks every few seconds). */
    @Synchronized
    fun inRoom(now: Long): Int {
        check(now)
        return seats.values.count { now - it.seen <= AWAY_MS }
    }

    /**
     * The titles closest to a match: liked by the most phones in the room (two at least, so one
     * phone's yes is never told), the pile's order breaking ties. With the count of yeses.
     */
    @Synchronized
    fun closest(now: Long, most: Int = 3): List<Pair<Title, Int>> {
        val here = seats.values.filter { now - it.seen <= AWAY_MS }
        if (here.size < 2) return emptyList()
        return deck.asSequence()
            .filter { it.id !in passed && it != match }
            .map { t -> t to here.count { it.votes[t.id] == true } }
            .filter { it.second >= 2 }
            .sortedByDescending { it.second }
            .take(most)
            .toList()
    }

    /** "Just me": the phone alone in the room picks for itself (its first yes, even one made already). */
    @Synchronized
    fun goSolo(now: Long) {
        solo = true
        check(now)
    }

    /** The room swipes on past the match; the next one every phone likes is the new match. */
    @Synchronized
    fun keepGoing(now: Long) {
        match?.let { passed += it.id }
        match = null
        check(now)
    }

    private fun Seat.player(now: Long) = Player(id, name, seat, votes.size, votes.values.count { it }, now - seen > AWAY_MS)

    // The first title in the pile's order that every phone in the room said yes to
    private fun check(now: Long) {
        if (match != null) return
        val here = seats.values.filter { now - it.seen <= AWAY_MS }
        if (here.size < 2 && !(solo && here.size == 1)) return
        match = deck.firstOrNull { t -> t.id !in passed && here.all { it.votes[t.id] == true } }
    }

    companion object {
        const val AWAY_MS = 120_000L
        const val NAME_MOST = 18

        /**
         * The pile's order for a room: the most watched first, loosely, so the first swipes are
         * films people know, but shuffled within a window so no two evenings start alike. The
         * same [seed] gives the same order (every phone sees the same pile).
         */
        fun mix(titles: List<Title>, seed: Long, window: Int = 12): List<Title> {
            val random = java.util.Random(seed)
            // (each title's place drawn once, before the sort: drawn anew at every comparison, the
            // sort could find the order at odds with itself and give up, and the room had no films)
            return titles.mapIndexed { i, t -> (i + random.nextDouble() * window) to t }
                .sortedBy { it.first }
                .map { it.second }
        }

        /**
         * The profile's own say in the pile: what it has watched to the end left out, and what it
         * saved to its list woven in near the top (one in every [every]), since those are films
         * someone in the room already wanted to see.
         */
        fun personal(pile: List<Title>, wanted: List<Title>, seen: Set<String>, every: Int = 3): List<Title> {
            val wantedIds = wanted.mapTo(HashSet()) { it.id }
            val rest = ArrayDeque(pile.filter { it.id !in seen && it.id !in wantedIds })
            val mine = ArrayDeque(wanted.filter { it.id !in seen }.distinctBy { it.id }.map { it.copy(mine = true) })
            val out = ArrayList<Title>(rest.size + mine.size)
            var i = 0
            while (rest.isNotEmpty() || mine.isNotEmpty()) {
                if (mine.isNotEmpty() && (i % every == 1 || rest.isEmpty())) out += mine.removeFirst()
                else if (rest.isNotEmpty()) out += rest.removeFirst()
                else out += mine.removeFirst()
                i++
            }
            return out
        }

        /**
         * The moods the TV offers for the pile, as Cinemeta names its genres (null: any mood).
         * Ten, so the row of them runs on past the column and the focus brings the rest in.
         */
        val MOODS: List<String?> = listOf(null, "Comedy", "Action", "Thriller", "Horror", "Romance", "Sci-Fi", "Animation", "Drama", "Crime")

        /** A mood's name on its chip. */
        fun moodLabel(mood: String?): String = mood ?: "Any mood"

        /**
         * What the pile is, after "of the most watched": nothing for any mood, else "comedies",
         * "horror films", "sci-fi series", "animated films and series".
         */
        fun pileWords(kind: String, mood: String?): String {
            val things = when (kind) { "series" -> "series"; "both" -> "films and series"; else -> "films" }
            return when (mood) {
                null -> ""
                "Comedy" -> "comedies"
                "Thriller" -> "thrillers"
                "Drama" -> "dramas"
                "Romance" -> "romances"
                "Animation" -> "animated $things"
                else -> "${mood.lowercase()} $things"
            }
        }

        /** Whether [t] belongs in a pile of [mood] (any title for any mood). */
        fun fits(t: Title, mood: String?): Boolean = mood == null || t.genres.any { it.equals(mood, ignoreCase = true) }

        /**
         * The pile with the film app's Home rows woven in: every other card from [home] (a
         * streaming service's row, marked with it), the most watched in between. A title in both
         * comes once, with its mark.
         */
        fun fromHome(top: List<Title>, home: List<Title>): List<Title> {
            if (home.isEmpty()) return top
            val ids = home.mapTo(HashSet()) { it.id }
            return weave(top.filter { it.id !in ids }, home.distinctBy { it.id })
        }

        /**
         * What the profile started and didn't finish, in the pile near its top (the second card,
         * then one in every [every]): the room may want to finish it together.
         */
        fun withGoing(pile: List<Title>, going: List<Title>, every: Int = 4): List<Title> {
            if (going.isEmpty()) return pile
            val ids = going.mapTo(HashSet()) { it.id }
            val rest = ArrayDeque(pile.filter { it.id !in ids })
            val mine = ArrayDeque(going.distinctBy { it.id })
            val out = ArrayList<Title>(rest.size + mine.size)
            var i = 0
            while (rest.isNotEmpty() || mine.isNotEmpty()) {
                out += if (mine.isNotEmpty() && (i % every == 1 || rest.isEmpty())) mine.removeFirst() else rest.removeFirst()
                i++
            }
            return out
        }

        /** Films and series taken in turn, for "Both". */
        fun weave(a: List<Title>, b: List<Title>): List<Title> {
            val out = ArrayList<Title>(a.size + b.size)
            val n = maxOf(a.size, b.size)
            for (i in 0 until n) {
                if (i < a.size) out += a[i]
                if (i < b.size) out += b[i]
            }
            return out
        }
    }
}
