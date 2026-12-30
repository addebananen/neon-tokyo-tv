package com.lumera.app.youtube

/**
 * Neon Tokyo OS: what a song or video that can't be played says about the next one. A song that is
 * gone, blocked in this country or for members only is at fault itself; a check for robots or no
 * answer at all is YouTube turning this box away, and the next song would meet the same.
 */
internal object YtRefusals {
    /** Songs turned away one after another before the queue stops, and those at fault themselves. */
    const val REFUSED = 3
    const val OWN = 12

    fun stops(refused: Int, own: Int): Boolean = refused >= REFUSED || own >= OWN

    /**
     * Whether it is the video's own fault, by YouTube's own [words] (in the box's language), else by
     * the [status]' name alone. UNPLAYABLE by itself is also what a box turned away for a while
     * gets, so with no words to tell them apart it is not.
     */
    fun own(status: String, words: String = ""): Boolean {
        val w = words.trim()
        if (ROBOT.containsMatchIn(w) || ROBOT.containsMatchIn(status)) return false
        return WORDS.containsMatchIn(w) || WORDS.containsMatchIn(status) || status.trim().uppercase() in STATUS
    }

    private val STATUS = setOf("ERROR", "AGE_CHECK_REQUIRED", "CONTENT_CHECK_REQUIRED")
    private val ROBOT = Regex("(?i)\\bbot\\b|\\brobot|unusual traffic|try again later|f\u00F6rs\u00F6k igen senare")
    private val WORDS = Regex("(?i)private|unavailable|not available|isn.t available|not made this video available|removed|terminated|members|blocked|copyright|your age|age.restricted|country|" +
        "privat|inte tillg\u00E4nglig|otillg\u00E4nglig|tagits bort|borttagen|medlemmar|blockera|upphovsr\u00E4tt|din \u00E5lder|ditt land")
}
