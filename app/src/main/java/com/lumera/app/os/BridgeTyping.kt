package com.lumera.app.os

/**
 * Neon Tokyo OS: the phone's keyboard typing into an app on the TV that has no Android text
 * field to fill (Netflix's, Disney+'s and Prime Video's own letter grids), as a keyboard plugged
 * into the box would: the Siri Remote's shell bridge presses the letters. Only letters, digits,
 * space, delete and Enter, only what the phone's keyboard sheet sends, and only from Neon's own
 * app (the bridge checks the caller's uid). The text itself is never logged: it may be a password.
 *
 * The phone sends the whole line each time; [step] turns the line typed so far into the line
 * now with the fewest presses (deletes back to where they part, then the new letters).
 */
object BridgeTyping {
    /** Longest line the bridge takes in one go (a search, a name, a code). */
    const val MAX = 64
    /** A new line after this long without a letter: the app has likely moved on. */
    private const val FRESH_MS = 90_000L

    private var typed = ""
    private var at = 0L

    /** Letters, digits and space only; anything else is left out, as the bridge refuses it. */
    fun allowed(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == ' '

    /**
     * The phone's line as the app's letter grid can take it: accents dropped (Amélie -> Amelie,
     * Mötley -> Motley, as Netflix's own grid has no é), the few letters that don't come apart
     * written out (ß, æ, ø), and what is left that no key has, left out.
     */
    fun fold(text: String): String {
        val plain = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace("ß", "ss").replace("æ", "ae").replace("Æ", "AE").replace("ø", "o").replace("Ø", "O")
            .replace("ł", "l").replace("Ł", "L").replace("đ", "d").replace("Đ", "D")
        return plain.filter(::allowed)
    }

    /** How to turn [was] into [now]: the deletes, then the letters to add. */
    fun step(was: String, now: String): Pair<Int, String> {
        val same = was.commonPrefixWith(now).length
        return (was.length - same) to now.substring(same)
    }

    /**
     * The bridge's line for one step: `type <deletes> <enter 0|1> <letters, + for space>`, or null
     * when there is nothing to press.
     */
    fun command(deletes: Int, add: String, enter: Boolean): String? {
        if (deletes == 0 && add.isEmpty() && !enter) return null
        return "type $deletes ${if (enter) 1 else 0} ${add.replace(' ', '+')}".trimEnd()
    }

    /**
     * Types [text] (the phone's whole line) into the app in front through the bridge; false when
     * there is no bridge or it refused, so the phone is told nothing took it.
     */
    @Synchronized
    fun type(text: String, submit: Boolean, fresh: Boolean = false, now: Long = android.os.SystemClock.elapsedRealtime()): Boolean {
        if (!NeonOs.active) return false
        val line = fold(text).take(MAX)
        // (the phone's keyboard opened again: a new line, nothing of the last one to delete)
        if (fresh || now - at > FRESH_MS) typed = ""
        val (deletes, add) = step(typed, line)
        val cmd = command(deletes.coerceAtMost(MAX), add, submit) ?: return true
        val ok = com.lumera.app.siri.StatusLink.ask(cmd, 4_000) == "ok"
        android.util.Log.i("PhoneRemote", "typed through the bridge: ${add.length} letters, $deletes deletes${if (submit) ", Enter" else ""}: ${if (ok) "ok" else "refused"}")
        if (ok) { typed = if (submit) "" else line; at = now }
        return ok
    }
}
