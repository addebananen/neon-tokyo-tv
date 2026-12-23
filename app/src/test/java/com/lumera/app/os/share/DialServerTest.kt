package com.lumera.app.os.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DialServerTest {
    @Test fun searchHeaderAnyCase() {
        val search = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nst: urn:dial-multiscreen-org:service:dial:1\r\n\r\n"
        assertEquals(DialServer.DIAL_ST, DialServer.header(search, "ST"))
        assertNull(DialServer.header(search, "USER-AGENT"))
    }

    @Test fun launchBodyGivesThePairingCode() {
        val body = "pairingCode=0b1c2d3e-aaaa-bbbb&theme=cl&dialLaunch=watch&v=dQw4w9WgXcQ%26t%3D30"
        val form = DialServer.form(body)
        assertEquals("0b1c2d3e-aaaa-bbbb", form["pairingCode"])
        assertEquals("watch", form["dialLaunch"])
        assertEquals("dQw4w9WgXcQ&t=30", form["v"])
        assertEquals(emptyMap<String, String>(), DialServer.form(""))
    }

    @Test fun appPathWithSlashOrQuery() {
        assertEquals("/apps/YouTube", DialServer.bare("/apps/YouTube/"))
        assertEquals("/apps/YouTube", DialServer.bare("/apps/YouTube?clientDialVer=2.2"))
        assertEquals("/apps/YouTube/run", DialServer.bare("/apps/YouTube/run"))
    }

    @Test fun nameIsEscaped() {
        assertEquals("Adrian &amp; Co &lt;TV&gt; &quot;Neon&quot;", DialServer.xml("Adrian & Co <TV> \"Neon\""))
        assertEquals("", DialServer.xml(null))
    }
}
