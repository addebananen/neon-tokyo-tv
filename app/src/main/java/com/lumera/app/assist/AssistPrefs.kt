package com.lumera.app.assist

import android.content.Context
import com.lumera.app.os.prefsOf

/** One of the voices: who it is when nobody has named it, and its number in the mouth's own list. */
internal enum class AssistVoice(val title: String, val says: String, val speaker: Int) {
    Mio("Mio", "Her, bright and quick", 1),
    Hana("Hana", "Her, soft and calm", 4),
    Ren("Ren", "Him, deep and steady", 6),
    Kai("Kai", "Him, warm and light", 8);

    companion object { fun of(key: String?) = entries.firstOrNull { it.name == key } ?: Mio }
}

/** When it answers aloud; the island always says it too. */
internal enum class AssistTalk(val title: String) { Always("Always"), Asked("When asked something"), Never("Never, only in writing") }

/** How one profile has its assistant. */
internal object AssistPrefs {
    private fun p(c: Context) = c.prefsOf("neon_assist")
    fun voice(c: Context, profile: String) = AssistVoice.of(p(c).getString("voice|$profile", null))
    fun setVoice(c: Context, profile: String, v: AssistVoice) = p(c).edit().putString("voice|$profile", v.name).apply()
    /** What it is called: its voice's own name until it is given another. */
    fun name(c: Context, profile: String) = p(c).getString("name|$profile", null)?.takeIf { it.isNotBlank() } ?: voice(c, profile).name
    fun setName(c: Context, profile: String, n: String) = p(c).edit().putString("name|$profile", n.trim().take(20)).apply()
    fun talk(c: Context, profile: String) = AssistTalk.entries.firstOrNull { it.name == p(c).getString("talk|$profile", null) } ?: AssistTalk.Asked
    fun setTalk(c: Context, profile: String, t: AssistTalk) = p(c).edit().putString("talk|$profile", t.name).apply()
    /** The remote's own button for it, learned by pressing it once; 0: only the ones Android calls Assist. */
    fun button(c: Context) = p(c).getInt("button", 0)
    fun setButton(c: Context, code: Int) = p(c).edit().putInt("button", code).apply()
    /** Minutes before something in the calendar that it is told of; 0: never. */
    fun ahead(c: Context, profile: String) = p(c).getInt("ahead|$profile", 15)
    fun setAhead(c: Context, profile: String, m: Int) = p(c).edit().putInt("ahead|$profile", m).apply()
    /** Kept in memory between words, so that it answers at once. */
    fun ready(c: Context) = p(c).getBoolean("ready", true)
    fun setReady(c: Context, on: Boolean) = p(c).edit().putBoolean("ready", on).apply()
    fun swedishBefore(c: Context) = p(c).getBoolean("sv", true)
    fun setSwedish(c: Context, sv: Boolean) { if (sv != swedishBefore(c)) p(c).edit().putBoolean("sv", sv).apply() }
    fun lastPick(c: Context) = p(c).getString("pick", null)
    fun setPick(c: Context, n: String) = p(c).edit().putString("pick", n).apply()
}

/** What a profile said of films in words: "för läskig", "så rolig". Nudges its rows, never more than that. */
internal object AssistTaste {
    private fun p(c: Context) = c.prefsOf("neon_assist_taste")
    fun of(c: Context, profile: Int): Map<String, Float> = p(c).all.mapNotNull { (k, v) -> if (k.startsWith("$profile|") && v is Float) k.substringAfter('|') to v else null }.toMap()
    fun add(c: Context, profile: Int, kinds: Map<String, Int>) {
        if (kinds.isEmpty()) return
        val old = of(c, profile)
        p(c).edit().apply { kinds.forEach { (k, n) -> putFloat("$profile|$k", ((old[k] ?: 0f) * 0.85f + 0.3f * n).coerceIn(-0.9f, 0.9f)) } }.apply()
    }
    /** The same for a title of these [kinds]: between a half and one and a half. */
    fun lean(taste: Map<String, Float>, kinds: Collection<String>): Float = if (taste.isEmpty() || kinds.isEmpty()) 1f else kinds.mapNotNull { k -> taste[k] }.ifEmpty { return 1f }.average().toFloat().coerceIn(-0.5f, 0.5f) + 1f
    /** How much a kind's row counts, 1 untouched. */
    fun weight(taste: Map<String, Float>, kind: String): Float = 1f + (taste[kind] ?: 0f)
}
