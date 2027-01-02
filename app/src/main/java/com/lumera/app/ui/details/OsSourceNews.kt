package com.lumera.app.ui.details

import android.content.Context

/**
 * Neon Tokyo OS: a title's best source got better since the viewer last opened its page (a 4K
 * source where there was 1080p, Dolby Vision where there was plain HDR, Atmos where there was
 * none): the line under Play says "New best source" and draws the new chips in the accent.
 *
 * What the page showed is kept per title (or episode) with the day it was seen; the first visit
 * only remembers. The grading is pure (see [grade], [better], [newChips]) so the JVM tests can
 * check it; [check] reads and writes the box's own store.
 */
object OsSourceNews {

    private const val PREFS = "neon_source_seen"
    private const val KEEP = 400

    /** What a source's picture and sound come to: its resolution, then HDR, then Atmos. */
    data class Grade(val tier: Int, val hdr: Int, val atmos: Int)

    fun grade(labels: List<String>): Grade {
        val tier = when {
            "4K" in labels -> 4
            "1080p" in labels -> 3
            "720p" in labels -> 2
            "SD" in labels -> 1
            "CAM" in labels -> 0
            else -> -1
        }
        val hdr = when {
            "Dolby Vision" in labels -> 3
            "HDR10+" in labels -> 2
            "HDR" in labels -> 1
            else -> 0
        }
        val atmos = if (labels.any { it.startsWith("Atmos") || it.startsWith("DTS:X") }) 1 else 0
        return Grade(tier, hdr, atmos)
    }

    /** Whether [now] is a better picture or sound than [before] (an unknown resolution never is). */
    fun better(before: Grade, now: Grade): Boolean = when {
        now.tier < 0 || before.tier < 0 -> false
        now.tier != before.tier -> now.tier > before.tier
        now.hdr != before.hdr -> now.hdr > before.hdr
        else -> now.atmos > before.atmos
    }

    /** The chips of [now] that say what is new against [before] ("4K", "Dolby Vision", "Atmos 7.1"). */
    fun newChips(before: List<String>, now: List<String>): Set<String> {
        val b = grade(before)
        val n = grade(now)
        return now.filter { l ->
            when {
                l == "4K" || l == "1080p" || l == "720p" -> n.tier > b.tier
                l == "Dolby Vision" || l == "HDR10+" || l == "HDR" -> n.hdr > b.hdr
                l.startsWith("Atmos") || l.startsWith("DTS:X") -> n.atmos > b.atmos
                else -> false
            }
        }.toSet()
    }

    /** What the page keeps of a visit: the chips, '|'-free, and when. */
    internal fun pack(labels: List<String>, at: Long): String = "$at|" + labels.joinToString("|") { it.replace("|", " ") }

    internal fun unpack(saved: String?): Pair<Long, List<String>>? {
        val parts = saved?.split('|') ?: return null
        val at = parts.firstOrNull()?.toLongOrNull() ?: return null
        return at to parts.drop(1).filter { it.isNotEmpty() }
    }

    /** Where the last best source of [key]'s kind (film, series) is kept. */
    private fun usual(key: String) = "usual:" + key.substringBefore(':')

    /**
     * What [key]'s best source most likely is, before the add-ons have answered: what it was at the
     * last visit, else what the last title of its kind had (a household's add-ons and TV give the
     * same picture and sound from title to title). Empty when nothing is known yet.
     */
    fun likely(context: Context, key: String): List<String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return (unpack(prefs.getString(key, null)) ?: unpack(prefs.getString(usual(key), null)))?.second.orEmpty()
    }

    private const val NONE = "neon_source_none"

    /** No add-on had [key] the last time it was looked for. */
    fun noneLast(context: Context, key: String): Boolean {
        val all = context.getSharedPreferences(NONE, Context.MODE_PRIVATE).all.keys.toSet()
        nobody = all
        return key in all
    }

    /** The same from what has been read already, for the page's very first picture: its button opened as "Play"
     *  and "Look again" was drawn over it, critic film round 74. */
    fun noneKnown(key: String): Boolean = key in nobody
    @Volatile private var nobody: Set<String> = emptySet()

    fun none(context: Context, key: String, none: Boolean) {
        val p = context.getSharedPreferences(NONE, Context.MODE_PRIVATE)
        nobody = if (none) nobody + key else nobody - key
        if (p.contains(key) == none) return
        // (a few hundred at most; past that it begins again)
        p.edit().apply { if (!none) remove(key) else { if (p.all.size >= KEEP) clear(); putBoolean(key, true) } }.apply()
    }

    /**
     * Remembers [labels] as [key]'s best source and returns the chips that are new since the last
     * visit, or null when nothing got better (or it is the first visit).
     */
    fun check(context: Context, key: String, labels: List<String>, now: Long): Set<String>? {
        if (labels.isEmpty()) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = unpack(prefs.getString(key, null))
        val edit = prefs.edit().putString(key, pack(labels, now)).putString(usual(key), pack(labels, now))
        // (a box keeps a few hundred titles: the oldest let go past that)
        if (before == null && prefs.all.size >= KEEP) {
            prefs.all.entries
                .mapNotNull { (k, v) -> unpack(v as? String)?.let { k to it.first } }
                .sortedBy { it.second }
                .take(prefs.all.size - KEEP + 1)
                .forEach { edit.remove(it.first) }
        }
        edit.apply()
        if (before == null) return null
        if (!better(grade(before.second), grade(labels))) return null
        return newChips(before.second, labels).takeIf { it.isNotEmpty() }
    }
}
