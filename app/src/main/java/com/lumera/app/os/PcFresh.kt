package com.lumera.app.os

import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import android.util.Log
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.security.KeyFactory
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.UUID
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

/**
 * Neon Tokyo OS: each PC asked for its games itself, so a game added on the PC shows in Games
 * without Moonlight's PC list being opened first (function critic 8: the list was only ever
 * Moonlight's cache, as fresh as the last time Moonlight was open).
 *
 * The PC answers only a client it has paired with, so the OS asks as Moonlight: Moonlight's own
 * pairing identity (`files/client.crt`, `client.key`, `uniqueid`) read by root into memory only,
 * never written anywhere, and the PC's own certificate as Moonlight keeps it (`ServerCert` in
 * `computers4.db`) the only one trusted: a machine at that address that isn't the PC Moonlight
 * paired with is told nothing and believed in nothing. The answer is GameStream's own list (the
 * XML Moonlight keeps), kept in the OS's own files beside the copy (and read before it), with
 * the box art of games Moonlight had none for. Short waits: a PC that is off or away costs a second or two, then the copy stands.
 */
object PcFresh {
    private const val TAG = "PcFresh"
    private const val CONNECT_MS = 1_500
    private const val READ_MS = 6_000
    /** At most this many covers fetched in one look (a library of hundreds fills in over a few). */
    private const val ART_AT_ONCE = 40

    private class Identity(val uniqueId: String, val cert: X509Certificate, val key: PrivateKey)

    private class Pc(val uuid: String, val name: String, val addresses: List<PcFreshText.Address>, val cert: X509Certificate)

    /**
     * Asks each PC [pkg] (a Moonlight) has paired with for its games, its PCs read from [own] (the
     * OS's copy of that Moonlight's cache), writing each fresh list and the covers Moonlight had
     * none for into [into] (the OS's own, kept between looks: the copy is made anew each time).
     * Never on the main thread; needs root (it is only called once the copy, a root call, has
     * worked). How many PCs' lists changed.
     */
    fun refresh(pkg: String, own: File, into: File): Int {
        val id = identity(pkg) ?: return 0.also { Log.i(TAG, "$pkg: no pairing identity to ask with") }
        var changed = 0
        var art = 0
        for (pc in pcs(File(own, "computers4.db"))) {
            val (base, xml) = ask(pc, id) ?: continue
            val apps = runCatching { PcLibrary.parseApps(xml) }.getOrDefault(emptyList())
            val list = File(into, "applist/${pc.uuid}")
            val before = runCatching { if (list.isFile) list.readText() else null }.getOrNull()
            if (before != xml) {
                runCatching { com.lumera.app.data.WholeFile.text(list, xml) }.onSuccess { changed++ }
            }
            // (the covers of games Moonlight had none for: one the PC was asked for since)
            val folder = File(into, "boxart/${pc.uuid}")
            for (a in apps) {
                if (art >= ART_AT_ONCE) break
                val f = File(folder, "${a.id}.png")
                if (f.isFile && f.length() > 0) continue
                if (File(own, "boxart/${pc.uuid}/${a.id}.png").let { it.isFile && it.length() > 0 }) continue
                val bytes = get(base, "appasset", "appid=${a.id}&AssetType=2&AssetIdx=0", pc, id) ?: continue
                if (bytes.size < 64) continue
                runCatching { com.lumera.app.data.WholeFile.write(f) { it.write(bytes) } }
                art++
            }
            Log.i(TAG, "${pc.name}: ${apps.size} games asked of the PC" + if (before != xml) " (changed)" else "")
        }
        return changed
    }

    /** Moonlight's pairing identity, read by root straight into memory (base64 through the shell). */
    private fun identity(pkg: String): Identity? {
        val dir = RootShell.quote("/data/data/$pkg/files")
        val out = RootShell.run(
            "f=$dir; for n in client.crt client.key uniqueid; do printf '%s:' \"\$n\"; if [ -r \"\$f/\$n\" ]; then base64 -w 0 \"\$f/\$n\"; fi; echo; done",
            5_000
        ) ?: return null
        val parts = out.lineSequence().mapNotNull { l ->
            val c = l.indexOf(':').takeIf { it > 0 } ?: return@mapNotNull null
            l.substring(0, c).trim() to l.substring(c + 1).trim()
        }.toMap()
        fun bytes(n: String): ByteArray? = parts[n]?.takeIf { it.isNotEmpty() }?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
        val uid = PcFreshText.uniqueId(bytes("uniqueid")?.toString(Charsets.US_ASCII)) ?: return null
        return runCatching {
            val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(bytes("client.crt") ?: return null)) as X509Certificate
            val key = KeyFactory.getInstance(cert.publicKey.algorithm).generatePrivate(PKCS8EncodedKeySpec(bytes("client.key") ?: return null))
            Identity(uid, cert, key)
        }.onFailure { Log.w(TAG, "$pkg: pairing identity unreadable: ${it.message}") }.getOrNull()
    }

    /** The PCs in Moonlight's database (read from the OS's copy) that it has paired with. */
    private fun pcs(db: File): List<Pc> {
        if (!db.isFile) return emptyList()
        return runCatching {
            SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY).use { sql ->
                sql.rawQuery("SELECT UUID, ComputerName, Addresses, ServerCert FROM Computers", null).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            val der = runCatching { c.getBlob(3) }.getOrNull() ?: continue // not paired
                            val cert = runCatching {
                                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
                            }.getOrNull() ?: continue
                            add(Pc(c.getString(0), c.getString(1) ?: "PC", PcFreshText.addresses(c.getString(2)), cert))
                        }
                    }
                }
            }
        }.onFailure { Log.w(TAG, "PC list: ${it.message}") }.getOrDefault(emptyList())
    }

    /**
     * The PC's games, asked at the first of its addresses that answers as that PC: the HTTPS
     * address it answered at and the list, or null (off, away, or no longer paired).
     */
    private fun ask(pc: Pc, id: Identity): Pair<String, String>? {
        for (a in pc.addresses) {
            val host = PcFreshText.urlHost(a.host)
            // (its plain serverinfo first: which PC answers there, and its HTTPS port)
            val info = runCatching {
                val c = URL("http://$host:${a.port}/serverinfo?uniqueid=${id.uniqueId}&uuid=${UUID.randomUUID()}").openConnection() as HttpURLConnection
                c.connectTimeout = CONNECT_MS
                c.readTimeout = READ_MS
                try { c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8) } finally { c.disconnect() }
            }.getOrNull() ?: continue
            if (!PcFreshText.samePc(info, pc.uuid)) continue
            val base = "https://$host:${PcFreshText.httpsPort(info)}"
            val xml = get(base, "applist", null, pc, id)?.toString(Charsets.UTF_8) ?: continue
            if (!PcFreshText.ok(xml)) {
                Log.i(TAG, "${pc.name}: the PC said no to the list (not paired any more?)")
                return null
            }
            return base to xml
        }
        return null
    }

    /** [path] asked of the PC over HTTPS as Moonlight, trusting only the PC's own certificate. */
    private fun get(base: String, path: String, query: String?, pc: Pc, id: Identity): ByteArray? = runCatching {
        val q = (if (query != null) "$query&" else "") + "uniqueid=${id.uniqueId}&uuid=${UUID.randomUUID()}"
        val c = URL("$base/$path?$q").openConnection() as HttpsURLConnection
        c.sslSocketFactory = tls(pc, id).socketFactory
        // (the name in the PC's certificate is GameStream's own, never its address: the PC is
        // known by the certificate itself, checked whole above and here)
        c.hostnameVerifier = HostnameVerifier { _, session ->
            runCatching { (session.peerCertificates[0] as X509Certificate).encoded.contentEquals(pc.cert.encoded) }.getOrDefault(false)
        }
        c.connectTimeout = CONNECT_MS
        c.readTimeout = READ_MS
        try {
            if (c.responseCode != 200) null else c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }.onFailure { Log.i(TAG, "${pc.name} $path: ${it.javaClass.simpleName} ${it.message}") }.getOrNull()

    private fun tls(pc: Pc, id: Identity): SSLContext {
        val me = object : X509KeyManager {
            override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String = "me"
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
            override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(id.cert)
            override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf("me")
            override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
            override fun getPrivateKey(alias: String?): PrivateKey = id.key
        }
        val onlyThePc = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = throw CertificateException("a client")
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val first = chain?.firstOrNull() ?: throw CertificateException("no certificate")
                if (!first.encoded.contentEquals(pc.cert.encoded)) throw CertificateException("not the PC Moonlight paired with")
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply { init(arrayOf(me), arrayOf(onlyThePc), SecureRandom()) }
    }
}
