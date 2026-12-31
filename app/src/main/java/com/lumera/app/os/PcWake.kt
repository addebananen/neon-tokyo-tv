package com.lumera.app.os

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Neon Tokyo OS: a PC that sleeps woken by the box itself, before Moonlight is opened. Moonlight sends the
 * same packet but waits on a spinner of its own and gives up with an error; here the game's channel stands
 * lit while the PC comes up, and Moonlight opens onto a PC that answers. What the PC is called on the
 * network is Moonlight's own note of it (its card's number and its addresses, in the OS's copy of
 * `computers4.db`), so only a PC it has paired with is ever asked for. Never on the main thread.
 */
object PcWake {
    private const val TAG = "PcWake"
    private const val PREFS = "neon_pc_wake"
    /** How long a PC is said to take the first time. */
    private const val FIRST_MS = 30_000L
    /** How long it is waited for at most. */
    const val LONGEST_MS = 100_000L

    class Known(val uuid: String, val name: String, val addresses: List<PcFreshText.Address>, val mac: ByteArray?)

    /** What Moonlight knows of [game]'s PC, or null. */
    fun known(context: Context, game: PcLibrary.Game): Known? {
        val db = File(context.cacheDir, "pc-library/${game.pkg}/computers4.db").takeIf { it.isFile } ?: return null
        return runCatching {
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { sql ->
                sql.rawQuery("SELECT UUID, ComputerName, Addresses, MacAddress FROM Computers", null).use { c ->
                    var found: Known? = null
                    while (found == null && c.moveToNext()) if (c.getString(0).equals(game.pcUuid, ignoreCase = true))
                        found = Known(c.getString(0), c.getString(1) ?: game.pcName, PcFreshText.addresses(c.getString(2)), PcWakeText.mac(c.getString(3)))
                    found
                }
            }
        }.onFailure { Log.w(TAG, "what Moonlight knows of ${game.pcName}: ${it.message}") }.getOrNull()
    }

    /** Whether the PC answers now at any of its addresses, all asked at once, within [ms]. */
    fun answers(pc: Known, ms: Int = 900): Boolean {
        if (pc.addresses.isEmpty()) return false
        val pool = Executors.newFixedThreadPool(pc.addresses.size) { r -> Thread(r, "pc-awake").apply { isDaemon = true } }
        try {
            val asked = ExecutorCompletionService<Boolean>(pool)
            for (a in pc.addresses) asked.submit(Callable {
                runCatching {
                    val c = URL("http://${PcFreshText.urlHost(a.host)}:${a.port}/serverinfo?uniqueid=0123456789ABCDEF").openConnection() as HttpURLConnection
                    c.connectTimeout = ms
                    c.readTimeout = ms
                    try { PcFreshText.samePc(c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8), pc.uuid) } finally { c.disconnect() }
                }.getOrDefault(false)
            })
            val until = System.nanoTime() + ms * 2_000_000L
            repeat(pc.addresses.size) {
                val one = asked.poll((until - System.nanoTime()).coerceAtLeast(0L), TimeUnit.NANOSECONDS) ?: return false
                if (runCatching { one.get() }.getOrDefault(false)) return true
            }
            return false
        } finally { pool.shutdownNow() }
    }

    /** The packet that wakes it, to the whole home network and to each address it had. Whether any went out. */
    fun send(pc: Known): Boolean {
        val mac = pc.mac ?: return false
        val packet = PcWakeText.packet(mac)
        var sent = 0
        runCatching {
            DatagramSocket().use { s ->
                s.broadcast = true
                val all = LinkedHashSet<InetAddress>().apply {
                    add(InetAddress.getByName("255.255.255.255"))
                    // (and each network the box is on by its own: a router may drop the general one)
                    NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { it.isUp && !it.isLoopback }
                        .flatMap { it.interfaceAddresses }.forEach { a -> a.broadcast?.let(::add) }
                    for (a in pc.addresses) runCatching { InetAddress.getByName(a.host) }.getOrNull()?.let(::add)
                }
                val ports = (pc.addresses.map { it.port }.ifEmpty { listOf(PcFreshText.DEFAULT_HTTP_PORT) }).distinct().flatMap(PcWakeText::ports).distinct()
                for (to in all) for (port in ports) runCatching { s.send(DatagramPacket(packet, packet.size, to, port)); sent++ }
            }
        }.onFailure { Log.w(TAG, "${pc.name}: ${it.message}") }
        Log.i(TAG, "${pc.name}: woken ($sent packets)")
        return sent > 0
    }

    private val asked = java.util.concurrent.atomic.AtomicInteger()

    /**
     * [game]'s PC awake before [then], for a start with no channel to wait in (from the phone): woken and waited for
     * where it sleeps, [waits] told once that it is. A later ask takes this one's place. One that never comes, or
     * that can't be told, is left to Moonlight. Called from any thread; [then] on one of its own.
     */
    fun first(context: Context, game: PcLibrary.Game, waits: () -> Unit, then: () -> Unit) {
        val my = asked.incrementAndGet()
        kotlin.concurrent.thread(name = "pc-wake") {
            val pc = if (OsGames.demo) null else known(context, game)
            if (pc?.mac != null && !answers(pc)) {
                waits()
                val from = System.nanoTime()
                fun gone() = (System.nanoTime() - from) / 1_000_000
                var sent = -9_999L
                while (gone() < LONGEST_MS && asked.get() == my) {
                    if (gone() - sent > 3_000) { sent = gone(); send(pc) }
                    if (answers(pc)) { took(context, pc.uuid, gone()); Thread.sleep(1_000L); break }
                    Thread.sleep(300L)
                }
            }
            if (asked.get() == my) then()
        }
    }

    /** How long this PC took to wake the last times (ms). */
    fun takes(context: Context, uuid: String): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(uuid, FIRST_MS)

    /** It took [ms] this time: half way there from what was thought. */
    fun took(context: Context, uuid: String, ms: Long) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        p.edit().putLong(uuid, if (p.contains(uuid)) (p.getLong(uuid, ms) + ms) / 2 else ms).apply()
        Log.i(TAG, "awake after ${ms / 1000} s")
    }
}
