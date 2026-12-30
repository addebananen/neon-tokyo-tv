package com.lumera.app.ui.player.os

import android.content.Context
import com.lumera.app.ui.player.base.PlayerTrackOption
import java.util.Locale

/**
 * Neon Tokyo OS: the audio and subtitle languages picked by hand on an episode, kept for its
 * series, so every later episode starts the same way, as Netflix does: Japanese with English
 * subtitles picked once, not again on every episode (critic film round 27). The track popover
 * says so and can take it back ("Back to your languages").
 */
object OsSeriesTracks {
    private const val PREFS = "neon_series_tracks"

    /** Kept for subtitles picked off. */
    const val OFF = "off"

    /** Audio description first: the described track picked by itself in every film that has one. */
    fun describedFirst(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("described_first", false)

    fun setDescribedFirst(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("described_first", on).apply()
    }

    /** The series an episode's playback id is of ("tt0903747:1:2" is "tt0903747"); null for a film. */
    fun seriesOf(playbackId: String?): String? {
        val parts = playbackId?.trim()?.takeIf { it.isNotEmpty() }?.split(':') ?: return null
        if (parts.size < 3) return null
        if (parts[parts.size - 2].toIntOrNull() == null || parts[parts.size - 1].toIntOrNull() == null) return null
        return parts.dropLast(2).joinToString(":").takeIf { it.isNotEmpty() }
    }

    /** A language as two letters where it has them: "eng", "en-US" and "EN" are all "en". */
    fun langKey(language: String?): String? {
        val code = language?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_')?.takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } }
            ?: return null
        // (undetermined, many, none: no language to keep)
        if (code == "und" || code == "mul" || code == "zxx" || code == "mis") return null
        if (code.length == 2) return code
        // (the bibliographic codes the films' tracks carry that differ from Java's own)
        val b = mapOf("ger" to "de", "fre" to "fr", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el", "per" to "fa", "rum" to "ro", "slo" to "sk", "ice" to "is", "alb" to "sq", "arm" to "hy", "geo" to "ka", "mac" to "mk", "may" to "ms", "bur" to "my", "baq" to "eu", "wel" to "cy", "tib" to "bo")
        b[code]?.let { return it }
        return Locale.getISOLanguages().firstOrNull { l -> runCatching { Locale(l).isO3Language }.getOrNull() == code } ?: code
    }

    /** The language's name in English ("Japanese"), or the code itself. */
    fun nameOf(language: String): String =
        if (language == OFF) "Off" else Locale(language).getDisplayLanguage(Locale.ENGLISH).ifBlank { language }

    /** Of [tracks], the first in [language] (as [langKey] reads both). */
    fun match(tracks: List<PlayerTrackOption>, language: String): PlayerTrackOption? {
        val want = langKey(language) ?: return null
        return tracks.firstOrNull { langKey(it.language) == want }
    }

    fun audio(context: Context, series: String): String? = prefs(context).getString("a_$series", null)

    fun subtitles(context: Context, series: String): String? = prefs(context).getString("s_$series", null)

    /** Keeps [language] ([OFF] for subtitles off) as the series' audio or subtitles. */
    fun keep(context: Context, series: String, audio: Boolean, language: String) {
        val key = if (language == OFF) OFF else langKey(language) ?: return
        prefs(context).edit().putString((if (audio) "a_" else "s_") + series, key).apply()
        android.util.Log.i("NeonMoments", "series tracks: kept ${if (audio) "audio" else "subtitles"} $key for $series")
    }

    fun forget(context: Context, series: String, audio: Boolean) {
        prefs(context).edit().remove((if (audio) "a_" else "s_") + series).apply()
        android.util.Log.i("NeonMoments", "series tracks: forgot ${if (audio) "audio" else "subtitles"} for $series")
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
