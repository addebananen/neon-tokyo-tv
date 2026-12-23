package com.lumera.app.os

/**
 * [text] cut on a whole word for a few lines that ran out at [end] (the end of the last line the
 * layout could show), with "…" after it: the line's last word goes, so the dots have room, and
 * a stray comma or dash before them goes too. The OS's short stories end "…to navigate…", never
 * "naviga…" (critic film round 18). Text that fits ([end] at or past its end) comes back whole.
 */
fun osWordCut(text: String, end: Int): String {
    if (end >= text.length) return text
    val head = text.substring(0, end.coerceAtLeast(0)).trimEnd()
    val space = head.lastIndexOf(' ')
    val cut = if (space > 0) head.substring(0, space) else head
    return cut.trimEnd(' ', ',', ';', ':', '-', '\u2013', '\u2014') + "\u2026"
}
