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

    // Neon Tokyo OS: the lobby a typed code knocks in (PBKDF2, the same as WebCrypto on the phones;
    // the vectors were made with Node's crypto.pbkdf2Sync, which is the same algorithm)
    @Test fun lobbyTopicMatchesThePhones() {
        assertEquals("01cd080ce06c86cca80871ba", PartyCrypto.lobby("KX742M").topic)
    }

    @Test fun lobbyReadsAKnock() {
        val knock = hex("0102030405060708090a0b0cde6623cfbc3995219db2f26fd601df539812b670aa5746867c2714f134c37a78866492df8ad98110b1")
        assertEquals("{\"op\":\"knock\",\"n\":\"Sara\"}", PartyCrypto.lobby("KX742M").decrypt(knock))
    }

    @Test fun theQrRoomIsNotTheCodeRoom() {
        assertEquals("947803f75f76ea6164db68cf", PartyCrypto("KX742M.Ab3dEf6hIj9kLm2n").topic)
        val sealed = PartyCrypto("KX742M.Ab3dEf6hIj9kLm2n").encrypt("hemligt")
        assertNull(runCatching { PartyCrypto("KX742M").decrypt(sealed) }.getOrNull())
        assertNull(runCatching { PartyCrypto.lobby("KX742M").decrypt(sealed) }.getOrNull())
    }

    @Test fun anotherRoomCannotRead() {
        val sealed = PartyCrypto("AB23CD").encrypt("hemligt")
        assertNull(runCatching { PartyCrypto("ZZ99ZZ").decrypt(sealed) }.getOrNull())
    }
}
