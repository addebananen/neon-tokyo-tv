package com.lumera.app.youtube

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Neon Tokyo OS: the picture and sound rules of YouTube on the box, kept free of Android so they
 * are tested on their own (YtAvTest): which streams are HDR, how loud a video plays, the video's
 * own frame rate measured from its frames, and YouTube's sound tracks put in words.
 */
object YtAv {

    // ---- HDR ----

    /**
     * True for an HDR stream, read from its codecs string as YouTube writes it: VP9
     * ("vp09.02.51.10.01.09.16.09.00") or AV1 ("av01.0.13M.10.0.110.09.16.09.0") with the PQ (16)
     * or HLG (18) transfer. YouTube's SDR streams say "vp9", "vp09.00..." or "av01...01.01.01".
     */
    fun isHdr(codecs: String?): Boolean {
        val parts = codecs?.trim()?.lowercase(Locale.US)?.split('.') ?: return false
        val transfer = when (parts.firstOrNull()) {
            "vp09" -> parts.getOrNull(6)
            "av01" -> parts.getOrNull(7)
            else -> null
        }?.toIntOrNull() ?: return false
        return transfer == 16 || transfer == 18
    }

    /** One video stream of the manifest: its place (set, stream) and codecs. */
    data class Stream(val set: Int, val index: Int, val codecs: String?, val mime: String?)

    /**
     * The video streams to keep so the picture never flips between HDR and SDR mid-video (YouTube
     * puts both in one set, and the player would mix them): HDR only, in each set that has it,
     * where [hdrFor] says the TV shows HDR from that codec; SDR only everywhere else. Null keeps
     * the manifest as it is (nothing to take away, or nothing would be left).
     */
    fun keepStreams(video: List<Stream>, hdrFor: (mime: String?) -> Boolean): Set<Stream>? {
        if (video.none { isHdr(it.codecs) }) return null
        val keep = video.groupBy { it.set }.flatMap { (_, streams) ->
            val hdr = streams.filter { isHdr(it.codecs) }
            val sdr = streams.filterNot { isHdr(it.codecs) }
            when {
                hdr.isEmpty() -> sdr
                hdrFor(hdr.first().mime) -> hdr
                else -> sdr
            }
        }.toSet()
        return keep.takeIf { it.isNotEmpty() && it.size < video.size }
    }

    // ---- loudness ----

    /**
     * The player's volume for a video, from the engine's level (MediaItemFormatInfo.getVolumeLevel:
     * (2 - 10^(loudnessDb / 20)) / 2, 0.5 when YouTube gives no loudness), by YouTube's own rule:
     * min(1, 10^(-loudnessDb / 20)). Loud videos (most music) are turned down to YouTube's level,
     * quiet ones play as they are. Never below 0.3.
     */
    fun volumeOf(level: Float): Float {
        if (level.isNaN() || level <= 0f || level >= 1f) return 1f
        val gain = 2f - 2f * level
        return (1f / gain).coerceIn(0.3f, 1f)
    }

    /**
     * How much a quiet video or song is lifted, in dB, from the same [level] (0: at YouTube's level
     * or over it, or not known). Never more than 6: what is quiet on purpose stays quieter, and its
     * hiss is not brought up with it.
     */
    fun raiseDbOf(level: Float): Float {
        if (level.isNaN() || level <= 0.5f || level >= 1f) return 0f
        val db = (-loudnessDbOf(level)).coerceAtMost(6f)
        return if (db < 1f) 0f else db
    }

    /** The loudness in dB that [volumeOf] answers (0 when none), for the stats. */
    fun loudnessDbOf(level: Float): Float {
        if (level.isNaN() || level <= 0f || level >= 1f) return 0f
        return (20.0 * kotlin.math.log10((2.0 - 2.0 * level))).toFloat()
    }

    // ---- frame rate ----

    /**
     * The video's own frame rate from its frames: [spanUs] between the first and the last of a
     * run of frames, of a stream YouTube names [streamFps] (24, 30, 60: YouTube rounds 23.976,
     * 29.97 and 59.94 up). The span over whole frame steps tells 23.976 from 24 once it is at least
     * [MEASURE_US] long, even with WebM's millisecond timestamps. Null while it can't tell.
     */
    fun measuredFps(spanUs: Long, streamFps: Float): Float? {
        if (spanUs < MEASURE_US || streamFps < 10f || streamFps > 121f) return null
        val steps = (spanUs * streamFps / 1_000_000.0).roundToLong()
        if (steps < 10) return null
        return (steps * 1_000_000.0 / spanUs).toFloat()
    }

    /** Frames shown over this long are enough for [measuredFps]. */
    const val MEASURE_US = 2_600_000L

    // ---- sound tracks ----

    /** One of a video's sound tracks: [tag] is the player's language for it ("en (original)"). */
    data class Track(val tag: String, val label: String, val note: String?, val original: Boolean)

    /**
     * YouTube's sound track tag ("en (original)", "sv (dubbed-auto)", "de‐DE (dubbed)": the
     * engine writes "‐" for "-") in words: "English", "original"; "Swedish", "dubbed by YouTube".
     */
    fun track(tag: String): Track {
        val code = tag.substringBefore(" (").trim().replace('\u2010', '-')
        val kind = tag.substringAfter(" (", "").substringBefore(")").trim().lowercase(Locale.US)
        val locale = Locale.forLanguageTag(code)
        val language = locale.getDisplayLanguage(Locale.ENGLISH).takeIf { it.isNotBlank() && it != code } ?: code
        val country = locale.getDisplayCountry(Locale.ENGLISH).takeIf { it.isNotBlank() }
        val label = if (country != null) "$language ($country)" else language
        val note = when (kind) {
            "original" -> "Original"
            "dubbed-auto" -> "Dubbed by YouTube"
            "dubbed" -> "Dubbed"
            "descriptive" -> "Audio description"
            "secondary" -> null
            else -> null
        }
        return Track(tag, label, note, kind == "original")
    }

    /** The video's original sound, from the tags of its tracks (null: none says so). */
    fun originalOf(tags: List<String>): String? = tags.firstOrNull { it.trim().lowercase(Locale.US).endsWith("(original)") }
}
