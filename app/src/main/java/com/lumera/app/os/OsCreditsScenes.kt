package com.lumera.app.os

/**
 * Neon Tokyo OS: whether a film keeps a scene in its credits or after them (TMDB's keywords
 * "duringcreditsstinger" 179430 and "aftercreditsstinger" 179431), and what its end says of it.
 */
data class OsCreditsScenes(val during: Boolean, val after: Boolean) {

    /** The line under the film's name as its credits roll; null when it keeps none. */
    val line: String?
        get() = when {
            during && after -> "Scenes during and after the credits"
            after -> "A scene after the credits"
            during -> "A scene during the credits"
            else -> null
        }

    companion object {
        private const val DURING = 179430
        private const val AFTER = 179431

        fun of(ids: List<Int>, names: List<String>): OsCreditsScenes {
            val words = names.map { it.lowercase().replace(" ", "").replace("-", "") }
            return OsCreditsScenes(
                during = DURING in ids || "duringcreditsstinger" in words,
                after = AFTER in ids || "aftercreditsstinger" in words
            )
        }
    }
}
