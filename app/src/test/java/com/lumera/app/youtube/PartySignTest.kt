package com.lumera.app.youtube

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Signatures made by a browser's WebCrypto (ECDSA P-256), as the party page makes them. */
class PartySignTest {
    private val spki = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE6jLYVdtQtdzH7IcaJtmSxhnRKvDbts5jioP45SweG4JQMDp8qHTqXvqyqEhCQjZj8mLcnNcN3aFtJuG/S+WFZA=="
    private val sig = "qpcAMoGlHSODHk5w6usPabCD40d7OjpfiO6Aeb1qH5R23a3WA8qMHghnULsK41F4SSlKn1Jpf47LcXtdlp0hpg=="
    /** One whose first or second number begins with a zero byte. */
    private val short = "I/xQlzB2ZGEQrTXWQCzMqXNGSXZoDo7tk/1glVFmUuoArFUSmdeBI+DzIbC2X5HBOMcQ5kiBN+FHEuXLHUkpQg=="
    private val said = mapOf("m" to "m1", "g" to "gmira01", "n" to "Mira \u00C5sa", "op" to "host", "do" to "last")
    private fun line(m: Map<String, String>) = PartySign.said { m[it].orEmpty() }

    @Test
    fun thePhonesOwnWordsHold() {
        val key = PartySign.key(spki)
        assertNotNull(key)
        assertTrue(PartySign.holds(key!!, line(said), sig))
        assertTrue(PartySign.holds(key, line(said), short))
    }

    @Test
    fun anotherAskOrAnotherPhoneDoesNot() {
        val key = PartySign.key(spki)!!
        assertFalse(PartySign.holds(key, line(said + ("do" to "end")), sig))
        assertFalse(PartySign.holds(key, line(said + ("g" to "gola02")), sig))
        assertFalse(PartySign.holds(key, line(said), ""))
        assertFalse(PartySign.holds(key, line(said), "not base64!"))
        assertFalse(PartySign.holds(key, line(said), java.util.Base64.getEncoder().encodeToString(ByteArray(64))))
    }

    @Test
    fun whatIsNoKeyIsNone() {
        assertNull(PartySign.key(""))
        assertNull(PartySign.key("x".repeat(120)))
    }
}
