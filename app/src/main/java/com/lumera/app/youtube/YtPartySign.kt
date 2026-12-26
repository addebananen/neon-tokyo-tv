package com.lumera.app.youtube

import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * Neon Tokyo OS: a phone's own signature on what it asks at a party. Every guest holds the room's one
 * key and can read what the others send, their phones' ids too: anyone handy could have spoken as the
 * host's phone, or taken back someone else's songs. A phone makes a key pair of its own (ECDSA P-256,
 * in the browser), says hello with the public half, and signs everything after; the first key an id
 * comes with is the only one it is known by (code critic round 57).
 */
internal object PartySign {
    /** What is signed, in this order, a line each: the page has the same list. */
    private val FIELDS = listOf("m", "g", "n", "op", "id", "do", "play", "a")

    fun said(field: (String) -> String): String = FIELDS.joinToString("\n", transform = field)

    /** The public key in a hello (SPKI, base64), or null when it is none. */
    fun key(spki: String): PublicKey? = if (spki.length !in 80..200) null else runCatching {
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(java.util.Base64.getDecoder().decode(spki)))
    }.getOrNull()

    /** Whether [sig] (base64, the browser's 64 bytes) is [key]'s on [said]. */
    fun holds(key: PublicKey, said: String, sig: String): Boolean = runCatching {
        val raw = java.util.Base64.getDecoder().decode(sig)
        raw.size == 64 && Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(said.toByteArray(Charsets.UTF_8)); verify(der(raw)) }
    }.getOrDefault(false)

    /** The browser's two numbers side by side as the DER pair Java reads. */
    private fun der(raw: ByteArray): ByteArray {
        fun number(from: Int): ByteArray {
            var i = from
            while (i < from + 31 && raw[i] == 0.toByte()) i++
            val n = raw.copyOfRange(i, from + 32)
            val body = if (n[0] < 0) byteArrayOf(0) + n else n
            return byteArrayOf(2, body.size.toByte()) + body
        }
        val both = number(0) + number(32)
        return byteArrayOf(0x30, both.size.toByte()) + both
    }
}
