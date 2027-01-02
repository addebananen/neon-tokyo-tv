package com.lumera.app.assist

import org.json.JSONObject
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What the TV and the PC's own program say to each other (native/neon-pc, link.rs: the same words
 * from the other side). Paired once by six digits on both screens (numeric comparison, with the
 * PC's key sealed before the TV's is sent, so nobody between them can make the digits agree); then
 * each call has fresh P-256 keys mixed with the kept one, and every message is AES-256-GCM with a
 * counter. Plain Java, so it is tested against the PC's side without a box.
 */
internal object PcTalk {
    const val PORT = 8131
    private const val LONGEST = 512 * 1024
    private val rnd = SecureRandom()

    fun random(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }
    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    fun unhex(s: String): ByteArray { if (s.length % 2 != 0) throw IOException("not hex"); return ByteArray(s.length / 2) { i -> (Character.digit(s[2 * i], 16).also { if (it < 0) throw IOException("not hex") } * 16 + Character.digit(s[2 * i + 1], 16).also { if (it < 0) throw IOException("not hex") }).toByte() } }
    private fun sha(vararg p: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").let { d -> p.forEach(d::update); d.digest() }
    private fun hmac(key: ByteArray, b: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").let { it.init(SecretKeySpec(key, "HmacSHA256")); it.doFinal(b) }
    private fun keys(secret: ByteArray, salt: ByteArray, what: String) = hmac(hmac(salt, secret), what.toByteArray() + 1)

    private val curve: ECParameterSpec by lazy { AlgorithmParameters.getInstance("EC").let { it.init(ECGenParameterSpec("secp256r1")); it.getParameterSpec(ECParameterSpec::class.java) } }
    private fun own(): KeyPair = KeyPairGenerator.getInstance("EC").let { it.initialize(ECGenParameterSpec("secp256r1"), rnd); it.generateKeyPair() }
    private fun whole(n: BigInteger) = n.toByteArray().let { b -> ByteArray(32).also { o -> val k = minOf(32, b.size); b.copyInto(o, 32 - k, b.size - k) } }
    private fun open(k: KeyPair) = (k.public as ECPublicKey).w.let { byteArrayOf(4) + whole(it.affineX) + whole(it.affineY) }
    private fun shared(k: KeyPair, other: ByteArray): ByteArray {
        if (other.size != 65 || other[0] != 4.toByte()) throw IOException("not a key")
        val x = BigInteger(1, other.copyOfRange(1, 33)); val y = BigInteger(1, other.copyOfRange(33, 65))
        // (a point that is not on the curve would give the key away)
        val p = (curve.curve.field as java.security.spec.ECFieldFp).p
        if (x >= p || y >= p || y.multiply(y).subtract(x.pow(3)).subtract(curve.curve.a.multiply(x)).subtract(curve.curve.b).mod(p).signum() != 0) throw IOException("not a key")
        val pub = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), curve))
        return KeyAgreement.getInstance("ECDH").let { it.init(k.private); it.doPhase(pub, true); it.generateSecret() }
    }

    private fun put(o: OutputStream, b: ByteArray) { o.write(java.nio.ByteBuffer.allocate(4 + b.size).putInt(b.size).put(b).array()); o.flush() }
    private fun take(i: InputStream): ByteArray { val d = DataInputStream(i); val n = d.readInt(); if (n !in 0..LONGEST) throw IOException("too long"); return ByteArray(n).also { d.readFully(it) } }
    private fun word(b: ByteArray) = try { JSONObject(String(b, Charsets.UTF_8)) } catch (e: org.json.JSONException) { throw IOException("not a word of ours") }

    private class Lane(key: ByteArray) {
        private val k = SecretKeySpec(key, "AES"); private var n = 0L
        private fun run(mode: Int, b: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").let { it.init(mode, k, GCMParameterSpec(128, java.nio.ByteBuffer.allocate(12).putInt(0).putLong(n++).array())); it.doFinal(b) }
        fun seal(b: ByteArray) = run(Cipher.ENCRYPT_MODE, b)
        fun open(b: ByteArray) = try { run(Cipher.DECRYPT_MODE, b) } catch (e: java.security.GeneralSecurityException) { throw IOException("not from our PC") }
    }

    /** A call under way: heard on one thread, spoken to from any. */
    class Line(private val i: InputStream, private val o: OutputStream, secret: ByteArray, salt: ByteArray) {
        private val ear = Lane(keys(secret, salt, "neon pc to tv")); private val mouth = Lane(keys(secret, salt, "neon tv to pc"))
        fun hear(): JSONObject = word(ear.open(take(i)))
        @Synchronized fun say(m: JSONObject) = put(o, mouth.seal(m.toString().toByteArray()))
    }

    /** Who is at the door, before anything is known of it. */
    class Guest(val first: JSONObject) { val pairs get() = first.optString("t") == "pair"; val id: String get() = first.optString("pc").take(64); val name: String get() = first.optString("name").filter { it.code >= 32 }.take(40).ifBlank { "PC" } }
    fun guest(i: InputStream) = Guest(word(take(i)))

    fun no(o: OutputStream) = put(o, JSONObject().put("t", "no").toString().toByteArray())

    /** Pairs with [g]: [same] shows the digits and returns what the person here said. The key to keep, or null. */
    fun pair(i: InputStream, o: OutputStream, g: Guest, me: String, same: (String) -> Boolean): ByteArray? {
        val seal = unhex(g.first.optString("seal")); val k = own(); val nb = random(16)
        put(o, JSONObject().put("t", "pair").put("tv", me).put("key", hex(open(k))).put("n", hex(nb)).toString().toByteArray())
        val r = word(take(i)); val ka = unhex(r.optString("key")); val na = unhex(r.optString("n"))
        if (!MessageDigest.isEqual(seal, sha("neon seal".toByteArray(), ka, na)) || na.size != 16) throw IOException("the seal was broken")
        val t = sha("neon pair".toByteArray(), ka, open(k), na, nb, g.id.toByteArray(), "|".toByteArray(), me.toByteArray())
        val s = shared(k, ka); val line = Line(i, o, s, t)
        val digits = "%06d".format(java.lang.Long.remainderUnsigned(java.nio.ByteBuffer.wrap(t).long, 1_000_000L))
        val yes = same(digits)
        line.say(JSONObject().put("t", if (yes) "yes" else "no"))
        return if (yes && line.hear().optString("t") == "yes") keys(s, t, "neon kept") else null
    }

    /** Lets in the PC whose kept key is [key]; it has shown that it has it when this returns. */
    fun meet(i: InputStream, o: OutputStream, g: Guest, me: String, key: ByteArray): Line {
        val ka = unhex(g.first.optString("key")); val na = unhex(g.first.optString("n")); val k = own(); val nb = random(16)
        val s = shared(k, ka)
        put(o, JSONObject().put("t", "meet").put("key", hex(open(k))).put("n", hex(nb)).toString().toByteArray())
        val line = Line(i, o, key + s, sha("neon meet".toByteArray(), ka, open(k), na, nb, g.id.toByteArray(), "|".toByteArray(), me.toByteArray()))
        if (line.hear().optString("t") != "here") throw IOException("not our PC")
        line.say(JSONObject().put("t", "here"))
        return line
    }
}
