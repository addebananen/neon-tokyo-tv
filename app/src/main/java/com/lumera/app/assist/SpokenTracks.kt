package com.lumera.app.assist

/**
 * The subtitles of what is on, turned on and off by voice. Each player tells how while it plays:
 * it is given on or off and a language ("sv", "en", null for the one it would choose) and answers
 * with the track it took, "" when it has none such, null when it is not the one playing.
 */
object SpokenTracks {
    fun interface Words { fun take(on: Boolean, lang: String?): String? }
    private val all = ArrayList<Words>()

    fun add(w: Words) { all.remove(w); all.add(w) }
    fun drop(w: Words) { all.remove(w) }

    /** The one that came last is the one in front. On the main thread. */
    internal fun ask(on: Boolean, lang: String?): String? { for (w in all.asReversed().toList()) w.take(on, lang)?.let { return it }; return null }
}
