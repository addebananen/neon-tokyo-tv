package com.lumera.app.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The TV and the guests' phones must agree on the room's key and topic to the byte: the phones use
 * WebCrypto (web/party/party.js), the TV javax.crypto. The vector below was made with WebCrypto.
 */
class PartyCryptoTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test fun topicMatchesThePhones() {
        assertEquals("a16ea3c587800462c93f9a56", PartyCrypto("KX742M").topic)
    }

    @Test fun readsWhatAPhoneSent() {
        val fromPhone = hex("0102030405060708090a0b0c0bc00de3ad748c03cda72b58766f131f38dafcfab46422219e7734f3bb85c8b716cff9f026d9a5f0fa")
        assertEquals("{\"op\":\"hello\",\"n\":\"Sara\"}", PartyCrypto("KX742M").decrypt(fromPhone))
    }

    @Test fun roundTrip() {
        val c = PartyCrypto("AB23CD")
        assertEquals("{\"q\":[]}", c.decrypt(c.encrypt("{\"q\":[]}")))
    }

    @Test fun anotherRoomCannotRead() {
        val sealed = PartyCrypto("AB23CD").encrypt("hemligt")
        assertNull(runCatching { PartyCrypto("ZZ99ZZ").decrypt(sealed) }.getOrNull())
    }
}
