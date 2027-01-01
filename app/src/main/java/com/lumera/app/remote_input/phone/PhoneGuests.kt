package com.lumera.app.remote_input.phone

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.lumera.app.launcher.PhoneSeats
import com.lumera.app.launcher.SeatColours
import com.lumera.app.overlay.Handed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Calendar

/**
 * Neon Tokyo OS: guests' phones. A phone of the house shows a code for tonight; the phone that scans
 * it has no key yet, it rings. Someone in the room lets it in, on Home or from a phone of the house,
 * and it has a key of its own until five in the morning, or until it hasn't been seen for three hours.
 */
internal object PhoneGuests {
    /** Someone who was let in. [key] is theirs alone: it goes out and the house's own stays. */
    class Guest(val id: String, val key: String, val who: String, val name: String, val seat: Int, val since: Long, @Volatile var seen: Long, /** As in [Ring.pic]; never written down. */ val pic: Bitmap? = null)

    /** Someone at the door. */
    class Ring(val id: String, val who: String, val name: String, val seat: Int, val at: Long,
        /** The picture they took of themselves at the door, if they did. It is in memory alone and goes as they do. */
        val pic: Bitmap? = null, val picSaid: String? = null) {
        @Volatile var answer = WAIT
        @Volatile var key: String? = null
        /** When their page last asked: one that is closed has left the door. */
        @Volatile var heard = at
    }

    /** Who stands at the door now; the next one rings once this one has an answer. */
    private val _ringing = MutableStateFlow<Ring?>(null)
    val ringing: StateFlow<Ring?> = _ringing.asStateFlow()

    /** A guest as Home's foot shows them: [awake] while their phone has the remote open. */
    data class Light(val id: String, val name: String, val seat: Int, val awake: Boolean, val pic: Bitmap? = null)

    private val _lights = MutableStateFlow<List<Light>>(emptyList())
    val lights: StateFlow<List<Light>> = _lights.asStateFlow()

    private val guests = ArrayList<Guest>()
    private val queue = ArrayList<Ring>()
    private val done = LinkedHashMap<String, Ring>()
    private val refused = HashMap<String, Long>()
    private val open = HashMap<String, Int>()
    private var code: Pair<String, Long>? = null
    private var ready = false
    private var ticking: Runnable? = null

    const val WAIT = "wait"
    const val IN = "in"
    const val NO = "no"
    const val LATE = "late"
    const val OLD = "old"

    /** Those who were in as the box was restarted are in still. Off the main thread: it reads what is kept. */
    fun start(context: Context) = begin(context)

    @Synchronized
    private fun begin(context: Context) {
        if (ready) return
        ready = true
        guests += read(prefs(context).getString(KEPT, null)).filter { alive(it, now()) }
        shown()
        if (guests.isNotEmpty()) tick(context)
    }

    /** What a guest's code holds: the page, with tonight's word after the # so it never leaves the phone. */
    @Synchronized
    fun url(context: Context): String? {
        begin(context)
        val at = PhoneRemote.address() ?: return null
        val word = code?.takeIf { now() < it.second }?.first ?: word(12).also { code = it to until(now()) }
        return "$at/#g=$word"
    }

    /** A phone that scanned the code rings. What it is told, and the word it asks again with. */
    @Synchronized
    fun knock(context: Context, said: String?, who: String?, name: String?, pic: String? = null): JsonObject {
        begin(context)
        val t = now()
        fun says(answer: String) = JsonObject().apply { addProperty("result", answer) }
        val word = code?.takeIf { t < it.second }?.first
        if (word == null || said == null || !MessageDigest.isEqual(word.toByteArray(), said.toByteArray())) return says(OLD)
        if (who == null || !PhoneSeats.WHO.matches(who)) return says(OLD)
        guests.firstOrNull { it.who == who && alive(it, t) }?.let { g -> return says(IN).apply { addProperty("k", g.key) } }
        refused[who]?.let { if (t - it < REFUSED_MS) return says(NO) }
        val face = face(pic)
        val ring = (queue.firstOrNull { it.who == who } ?: run {
            if (queue.size >= QUEUE) return says(LATE)
            val taken = guests.map { it.seat } + queue.map { it.seat }
            Ring(word(16), who, Handed.name(name), seat(PhoneSeats.kept(context), taken), t, face, pic.takeIf { face != null }).also { queue += it; Log.i(TAG, "a guest at the door: ${it.name.ifEmpty { "no name" }}, seat ${it.seat}") }
        }).also { it.heard = t }
        next(context)
        tick(context)
        return says(WAIT).apply { addProperty("id", ring.id); addProperty("color", PhoneSeats.css(ring.seat)) }
    }

    /** The guest's page asks how it goes. */
    @Synchronized
    fun asked(id: String?): JsonObject = JsonObject().apply {
        val ring = queue.firstOrNull { it.id == id } ?: done[id]
        ring?.heard = now()
        addProperty("result", ring?.answer ?: LATE)
        ring?.key?.let { addProperty("k", it) }
    }

    /** Let in, or not. False when nobody by that [id] stands there any more. */
    @Synchronized
    fun answer(context: Context, id: String, yes: Boolean): Boolean {
        val ring = queue.firstOrNull { it.id == id } ?: return false
        val t = now()
        if (yes) {
            val g = Guest(ring.id, "$MARK${word(24)}", ring.who, ring.name, ring.seat, t, t, ring.pic)
            guests.removeAll { it.who == ring.who || it.seat == ring.seat }
            guests += g
            ring.key = g.key
        } else refused[ring.who] = t
        end(ring, if (yes) IN else NO)
        Log.i(TAG, "the guest is ${if (yes) "let in" else "not let in"}")
        if (yes) { keep(context); shown() }
        next(context)
        return true
    }

    /** One of them says goodbye, or is shown out: the key is no good from now on. */
    @Synchronized
    fun leave(context: Context, id: String): Boolean {
        begin(context)
        val g = guests.firstOrNull { it.id == id } ?: return false
        guests.remove(g)
        keep(context); shown()
        PhoneRemote.guestLeft(g.key)
        Log.i(TAG, "a guest left")
        return true
    }

    /** Every phone has to scan again: guests too, and tonight's code is no good. */
    @Synchronized
    fun clear(context: Context) {
        begin(context)
        code = null
        guests.toList().forEach { leave(context, it.id) }
        queue.toList().forEach { end(it, LATE) }
        next(context)
    }

    /** The guest whose key [given] is, while it is good. */
    @Synchronized
    fun of(context: Context, given: String?): Guest? {
        if (given == null || !given.startsWith(MARK)) return null
        begin(context)
        return guests.firstOrNull { MessageDigest.isEqual(it.key.toByteArray(), given.toByteArray()) }?.takeIf { alive(it, now()) }
    }

    /** The seat of a guest's phone: the house's own six are not given away to them. */
    @Synchronized
    fun seatOf(context: Context, who: String): Int? { begin(context); return guests.firstOrNull { it.who == who }?.seat }

    /** A guest's phone opened the remote, or put it away. */
    @Synchronized
    fun opened(context: Context, key: String, more: Int) {
        val g = guests.firstOrNull { it.key == key } ?: return
        open[key] = ((open[key] ?: 0) + more).coerceAtLeast(0)
        g.seen = now()
        if (more < 0) keep(context)
        shown()
    }

    /** Whether [id] was let in just now (and not before Home was last drawn). */
    @Synchronized
    fun fresh(id: String): Boolean = guests.firstOrNull { it.id == id }?.let { now() - it.since < 15_000L } == true

    /** What the phones of the house are told: who rings, and who is in. */
    @Synchronized
    fun told(context: Context): JsonObject {
        begin(context)
        return JsonObject().apply {
            _ringing.value?.let { r ->
                add("ring", JsonObject().apply { addProperty("id", r.id); addProperty("name", r.name); addProperty("color", PhoneSeats.css(r.seat)); r.picSaid?.let { addProperty("pic", it) } })
            }
            add("guests", JsonArray().apply {
                _lights.value.forEach { l -> add(JsonObject().apply { addProperty("id", l.id); addProperty("name", l.name); addProperty("color", PhoneSeats.css(l.seat)); addProperty("awake", l.awake) }) }
            })
        }
    }

    // ── How long, and which colour: no context, so it can be tested ──

    /** Five in the morning after [t], an evening that goes past midnight being the same one. */
    fun until(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t - 5 * 3_600_000L
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, 1); add(Calendar.HOUR_OF_DAY, 5)
    }.timeInMillis

    fun alive(g: Guest, t: Long): Boolean = t < until(g.since) && t >= g.since - 60_000L && t - g.seen < AWAY_MS

    /** A colour no phone of the house has, else the one of the phone not here for longest; never another guest's. */
    fun seat(house: List<PhoneSeats.Kept?>, taken: List<Int>): Int {
        val free = SeatColours.indices.filter { it !in taken }.ifEmpty { return taken.groupingBy { it }.eachCount().minByOrNull { it.value }!!.key }
        return free.firstOrNull { house.getOrNull(it) == null } ?: free.minByOrNull { house[it]!!.seen }!!
    }

    fun write(all: List<Guest>): String = all.joinToString("\n") { "${it.id}|${it.key}|${it.who}|${it.seat}|${it.since}|${it.seen}|${it.name.replace('\n', ' ')}" }

    fun read(said: String?): List<Guest> = said.orEmpty().lines().mapNotNull { l ->
        val p = l.split('|', limit = 7)
        if (p.size < 7) null
        else Guest(p[0], p[1], p[2], p[6], p[3].toIntOrNull()?.takeIf { it in SeatColours.indices } ?: return@mapNotNull null, p[4].toLongOrNull() ?: return@mapNotNull null, p[5].toLongOrNull() ?: return@mapNotNull null)
    }

    // ── Inside ──

    private fun end(ring: Ring, answer: String) {
        ring.answer = answer
        queue.remove(ring)
        done[ring.id] = ring
        while (done.size > 12) done.remove(done.keys.first())
    }

    private fun next(context: Context) {
        val first = queue.firstOrNull()
        if (_ringing.value !== first) { _ringing.value = first; PhoneRemote.doorChanged() }
        if (first != null) tick(context)
    }

    private fun shown() {
        _lights.value = guests.map { Light(it.id, it.name, it.seat, (open[it.key] ?: 0) > 0, it.pic) }
        PhoneRemote.doorChanged()
    }

    /** Once a second while someone rings, once a minute while guests are in; else never. */
    private fun tick(context: Context) {
        val app = context.applicationContext
        ticking?.let { PhoneRemote.worker.removeCallbacks(it) }
        ticking = Runnable {
            synchronized(this) {
                val t = now()
                // (a page that was closed has left the door, and nobody waits there for ever)
                queue.toList().forEach { if (t - it.heard > GONE_MS || t - it.at > RING_MS) { Log.i(TAG, "nobody at the door any more"); end(it, LATE) } }
                guests.forEach { if ((open[it.key] ?: 0) > 0) it.seen = t }
                guests.filter { !alive(it, t) }.forEach { leave(app, it.id) }
                next(app)
                if (guests.isNotEmpty() || queue.isNotEmpty()) tick(app)
            }
        }.also { PhoneRemote.worker.postDelayed(it, if (queue.isNotEmpty()) 1_000L else 60_000L) }
    }

    /** A small square JPEG as the guest's page made it (at most [PIC] letters of it), or none. */
    private fun face(said: String?): Bitmap? {
        if (said == null || said.length > PIC || !PIC_WORD.matches(said)) return null
        return runCatching {
            val bytes = android.util.Base64.decode(said, android.util.Base64.DEFAULT)
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
            if (o.outMimeType != "image/jpeg" || o.outWidth !in 32..512 || o.outHeight !in 32..512) null
            else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    private fun keep(context: Context) = prefs(context).edit().putString(KEPT, write(guests)).apply()

    private fun word(n: Int): String { val r = SecureRandom(); return String(CharArray(n) { WORD[r.nextInt(WORD.length)] }) }

    private fun now() = System.currentTimeMillis()
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("neon_phone_guests", Context.MODE_PRIVATE)

    private const val TAG = "PhoneGuests"
    private const val KEPT = "guests"
    /** What every guest's key begins with. */
    private const val MARK = "g."
    private const val WORD = "abcdefghijkmnpqrstuvwxyz23456789"
    private const val QUEUE = 4
    private const val PIC = 14_000
    private val PIC_WORD = Regex("[A-Za-z0-9+/=]+")
    private const val RING_MS = 120_000L
    private const val GONE_MS = 15_000L
    private const val REFUSED_MS = 5 * 60_000L
    private const val AWAY_MS = 3 * 3_600_000L
}
