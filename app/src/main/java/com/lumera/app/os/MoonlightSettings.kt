package com.lumera.app.os

/**
 * What Neon Tokyo OS sets in Moonlight for this box, and Moonlight's settings file with it set
 * (plain Kotlin, no Android: [MoonlightTune] writes it). See [MoonlightTune] for why.
 */
object MoonlightSettings {
    /** One of Moonlight's settings: its key and its value (String, Boolean or Int, as Moonlight keeps it). */
    data class Entry(val key: String, val value: Any)

    /** What the box sets: [cable] true = 4K 60 at 80 Mbps, false or not known = 1080p 60 at 30 Mbps as on Wi-Fi; [surround] = the HDMI output's channels. */
    fun wanted(cable: Boolean?, surround: Int, fastWifi: Boolean = false, hdr: Boolean = true): List<Entry> {
        // (a network not known is taken as Wi-Fi: 4K 80 Mbps over a link that can't carry it
        // stutters, 1080p over a cable only looks softer; function critic 8)
        val wifi = cable != true
        // (Wi-Fi 5/6 on 5 GHz with a fast link carries 1440p 60 at 50 Mbps; slower Wi-Fi stays at
        // 1080p 30 Mbps; function critic 6)
        val fast = wifi && fastWifi
        return listOf(
            Entry("list_resolution", if (fast) "2560x1440" else if (wifi) "1920x1080" else "3840x2160"),
            Entry("list_fps", "60"),
            Entry("seekbar_bitrate_kbps", if (fast) 50_000 else if (wifi) 30_000 else 80_000),
            // (Moonlight picks AV1, then HEVC, by what the box decodes and the PC sends)
            Entry("video_format", "auto"),
            // (only where the TV shows HDR: function critic 6)
            Entry("checkbox_enable_hdr", hdr),
            // (on a cable frames come evenly: Moonlight's lowest latency, a frame less than "balanced";
            // on Wi-Fi "balanced" evens out what the air delays; function critic 5)
            Entry("frame_pacing", if (wifi) "balanced" else "latency"),
            Entry("checkbox_multi_controller", true),
            Entry("checkbox_usb_driver", true),
            Entry("checkbox_gamepad_motion_sensors", true),
            Entry("list_audio_config", when { surround >= 8 -> "71"; surround >= 6 -> "51"; else -> "2" })
        )
    }

    /** The settings in a few words, as the PC sheet shows them ("4K 60", "AV1 or HEVC", "80 Mbps", "HDR", "5.1"). */
    fun tags(entries: List<Entry>): List<String> {
        val m = entries.associate { it.key to it.value }
        val res = when (m["list_resolution"]) { "3840x2160" -> "4K"; "2560x1440" -> "1440p"; "1920x1080" -> "1080p"; else -> m["list_resolution"]?.toString() ?: "" }
        val mbps = (m["seekbar_bitrate_kbps"] as? Int)?.let { "${it / 1000} Mbps" }
        val sound = when (m["list_audio_config"]) { "71" -> "7.1"; "51" -> "5.1"; else -> null }
        return listOfNotNull("$res ${m["list_fps"]}", "AV1 or HEVC".takeIf { m["video_format"] == "auto" }, mbps, "HDR".takeIf { m["checkbox_enable_hdr"] == true }, sound)
    }

    fun words(entries: List<Entry>): String = tags(entries).joinToString(" · ")

    /** A stamp of [entries], kept to know when the box wants something new. */
    fun stamp(entries: List<Entry>): String = entries.joinToString(";") { "${it.key}=${it.value}" }

    /**
     * Moonlight's settings file [xml] (SharedPreferences' own XML, or null when there is none yet)
     * with [entries] set: each key's old line, of whatever type, taken out, the new one put in.
     */
    fun merged(xml: String?, entries: List<Entry>): String {
        var body = xml?.takeIf { it.contains("<map") } ?: "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n</map>\n"
        if (!body.contains("</map>")) body = body.replace(Regex("<map\\s*/>"), "<map>\n</map>")
        for (e in entries) {
            val k = Regex.escape(escape(e.key))
            body = body
                .replace(Regex("[ \\t]*<string name=\"$k\">[^<]*</string>\\s*\\n?"), "")
                .replace(Regex("[ \\t]*<(?:string|boolean|int|long|float) name=\"$k\"[^>]*/>\\s*\\n?"), "")
        }
        val lines = entries.joinToString("") { "    ${line(it)}\n" }
        val end = body.lastIndexOf("</map>")
        return body.substring(0, end) + lines + body.substring(end)
    }

    private fun line(e: Entry): String = when (val v = e.value) {
        is Boolean -> "<boolean name=\"${escape(e.key)}\" value=\"$v\" />"
        is Int -> "<int name=\"${escape(e.key)}\" value=\"$v\" />"
        else -> "<string name=\"${escape(e.key)}\">${escape(v.toString())}</string>"
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** The file Moonlight [pkg] keeps its settings in (Android's default SharedPreferences for its package). */
    fun file(pkg: String) = "/data/data/$pkg/shared_prefs/${pkg}_preferences.xml"

    /** The shell script that writes [xml] as [pkg]'s settings, owned and labelled as its own folder is, Moonlight stopped first. */
    fun writeScript(pkg: String, xml: String): String {
        val b64 = java.util.Base64.getEncoder().encodeToString(xml.toByteArray())
        val data = quote("/data/data/$pkg")
        val dir = quote("/data/data/$pkg/shared_prefs")
        val f = quote(file(pkg))
        return buildString {
            append("am force-stop ${quote(pkg)}; ")
            append("u=\$(stat -c %u $data); c=\$(ls -Zd $data | awk '{print \$1}'); ")
            append("[ -d $dir ] || { mkdir -p $dir; chown \$u:\$u $dir; chmod 771 $dir; chcon \"\$c\" $dir 2>/dev/null; }; ")
            append("echo '$b64' | base64 -d > $f.neon && mv $f.neon $f && chown \$u:\$u $f && chmod 660 $f && ")
            append("{ chcon \"\$c\" $f 2>/dev/null || restorecon $f 2>/dev/null; true; } && echo tuned || echo failed")
        }
    }

    /** [s] in single quotes for the shell. */
    private fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"
}
