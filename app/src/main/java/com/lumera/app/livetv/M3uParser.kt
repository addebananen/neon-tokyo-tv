package com.lumera.app.livetv

import java.io.BufferedReader

/**
 * Reads an M3U playlist line by line, so even a provider's list of tens of thousands of entries
 * never sits in memory as one string. Films and series that an Xtream "m3u_plus" list mixes in
 * are left out: this is for live channels.
 */
object M3uParser {

    class Result(val channels: List<IptvChannel>, val epgUrl: String)

    private val attribute = Regex("""([\w-]+)="([^"]*)"""")

    /**
     * Reads the playlist from its bytes: in Rust where the library is there (native/neon-jni,
     * the line scanning and attribute matching of a provider's tens of thousands of lines), else
     * with the Kotlin reader. Both make the channels the same way ([Builder]), so every id, and so
     * every favourite, stays as it was.
     */
    fun parse(input: java.io.InputStream): Result {
        val fast = com.lumera.app.fast.NeonFast.m3u(input) ?: return parse(input.reader().buffered())
        val b = Builder()
        for (e in fast.entries) b.add(e.name, e.url, e.group, e.attrs)
        return Result(b.channels, fast.epgUrl)
    }

    /** Makes channels from the playlist's entries, in order (ids, numbers, catch-up). */
    private class Builder {
        val channels = ArrayList<IptvChannel>()
        private val seen = HashMap<String, Int>()

        fun add(pendingName: String, line: String, pendingGroup: String, attrs: Map<String, String>) {
            val name = pendingName.ifBlank { attrs["tvg-name"].orEmpty() }.ifBlank { "Channel ${channels.size + 1}" }
            val group = attrs["group-title"].orEmpty().ifBlank { pendingGroup }.ifBlank { "Other" }
            // The same name can be listed twice (an HD and an SD feed under one name)
            val baseId = attrs["tvg-id"].orEmpty().ifBlank { name } + "|" + group
            val copy = seen.merge(baseId, 1, Int::plus)!!
            // Catch-up, where the list says the provider keeps the channel's past
            val catchup = Catchup.fromM3u(attrs["catchup"] ?: attrs["catchup-type"], attrs["catchup-source"], line)
            val days = if (catchup == null) 0 else Catchup.daysOf(attrs["catchup-days"], attrs["timeshift"] ?: attrs["tvg-rec"], true)
            channels += IptvChannel(
                id = if (copy == 1) baseId else "$baseId|$copy",
                name = name,
                group = group,
                logo = attrs["tvg-logo"].orEmpty(),
                url = line,
                epgId = attrs["tvg-id"].orEmpty(),
                number = attrs["tvg-chno"]?.toIntOrNull() ?: (channels.size + 1),
                archiveDays = days,
                catchup = catchup?.takeIf { days > 0 }
            )
        }
    }

    fun parse(reader: BufferedReader): Result {
        val b = Builder()
        var epgUrl = ""
        var pending: Map<String, String>? = null
        var pendingName = ""
        var pendingGroup = ""
        while (true) {
            val raw = reader.readLine() ?: break
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val attrs = attributes(line)
                    epgUrl = attrs["url-tvg"] ?: attrs["x-tvg-url"] ?: epgUrl
                    // Some lists name several guides; the first is the one to use
                    epgUrl = epgUrl.split(',').first().trim()
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pending = attributes(line.substringBefore(',', line))
                    pendingName = line.substringAfterLast(',', "").trim()
                    pendingGroup = ""
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> pendingGroup = line.substringAfter(':').trim()
                line.startsWith("#") -> Unit
                else -> {
                    val attrs = pending ?: emptyMap()
                    pending = null
                    if (isVod(line)) continue
                    b.add(pendingName, line, pendingGroup, attrs)
                    pendingName = ""
                    pendingGroup = ""
                }
            }
        }
        return Result(b.channels, epgUrl)
    }

    private fun attributes(line: String): Map<String, String> =
        attribute.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }

    private fun isVod(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return "/movie/" in path || "/series/" in path ||
            path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".avi")
    }
}
