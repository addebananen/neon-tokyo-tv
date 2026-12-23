package com.lumera.app.os

/**
 * Neon Tokyo OS: the plain-text parts of asking a PC for its games itself ([PcFresh]), no
 * Android, so they are tested on their own.
 */
object PcFreshText {
    /** One way to reach a PC: its address and its GameStream HTTP port. */
    data class Address(val host: String, val port: Int)

    /**
     * The addresses Moonlight keeps for a PC (its `Addresses` column, JSON:
     * `{"local":{"address":"192.168.1.5","port":47989},"manual":…,"remote":…,"ipv6":…}`), in the
     * order worth trying at home: the one typed in, the home network's, IPv6, the outside one.
     * Each once; none that is blank.
     */
    fun addresses(json: String?): List<Address> {
        if (json.isNullOrBlank()) return emptyList()
        val found = HashMap<String, Address>()
        for (m in Regex("\"(local|remote|manual|ipv6)\"\\s*:\\s*\\{([^}]*)\\}").findAll(json)) {
            val body = m.groupValues[2]
            val host = Regex("\"address\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1)?.trim().orEmpty()
            val port = Regex("\"port\"\\s*:\\s*(\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: DEFAULT_HTTP_PORT
            if (host.isNotEmpty() && port in 1..65535) found[m.groupValues[1]] = Address(host, port)
        }
        return listOf("manual", "local", "ipv6", "remote").mapNotNull { found[it] }.distinct()
    }

    /** A PC's HTTPS port as its plain `serverinfo` says (`<HttpsPort>`), else GameStream's own. */
    fun httpsPort(serverInfo: String): Int =
        tag(serverInfo, "HttpsPort")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: DEFAULT_HTTPS_PORT

    /** Whether a `serverinfo` answer is from the PC Moonlight knows as [uuid] (not another one at that address now). */
    fun samePc(serverInfo: String, uuid: String): Boolean =
        tag(serverInfo, "uniqueid")?.equals(uuid, ignoreCase = true) == true

    /** Whether an answer is GameStream's yes (`<root status_code="200">`). */
    fun ok(xml: String): Boolean = Regex("<root[^>]*status_code=\"200\"").containsMatchIn(xml)

    /** A host as it goes in a URL (an IPv6 address in brackets). */
    fun urlHost(host: String): String = if (':' in host && !host.startsWith("[")) "[$host]" else host

    /** Moonlight's own id for itself (its `uniqueid` file, 16 hex digits), or null. */
    fun uniqueId(text: String?): String? = text?.trim()?.takeIf { Regex("[0-9a-fA-F]{16}").matches(it) }

    private fun tag(xml: String, t: String): String? = Regex("<$t>([^<]*)</$t>").find(xml)?.groupValues?.get(1)?.trim()

    const val DEFAULT_HTTP_PORT = 47989
    const val DEFAULT_HTTPS_PORT = 47984
}
