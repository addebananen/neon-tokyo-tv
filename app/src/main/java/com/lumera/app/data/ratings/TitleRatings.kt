package com.lumera.app.data.ratings

import android.content.Context
import android.util.Log
import com.lumera.app.data.profile.ProfileConfigurationManager
import com.lumera.app.data.trakt.TraktSyncManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Neon Tokyo OS: what a profile thought of a film or a series: not for it, liked, loved. It
 * steers the profile's own rows (a loved title counts double in "Because you love …", one not
 * for it not at all), and goes to Trakt as a rating when the profile is linked there.
 */
@Singleton
class TitleRatings @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profiles: ProfileConfigurationManager,
    private val trakt: TraktSyncManager
) {
    /** The three answers, with what each is on Trakt's 1-10. */
    enum class Rating(val key: Int, val trakt: Int, val word: String) {
        NOT_FOR_ME(-1, 3, "Not for me"),
        LIKE(1, 8, "Like it"),
        LOVE(2, 10, "Love it");

        companion object {
            fun of(key: Int): Rating? = entries.firstOrNull { it.key == key }
        }
    }

    private fun profile(): Int = profiles.getLastActiveProfileId() ?: 1

    /** What the profile in use thought of the title [id], or null when it hasn't said. */
    fun of(id: String): Rating? = Rating.of(prefs(context).getInt(key(profile(), id), 0))

    /** The titles the profile in use said are not for it (left out of its recommendations). */
    fun notForMe(): Set<String> = all(context, profile()).filterValues { it == Rating.NOT_FOR_ME.key }.keys

    /** Sets (or with null, takes back) the profile's rating of [id], a "movie" or a "series". */
    fun set(id: String, type: String, rating: Rating?, scope: CoroutineScope) {
        // (a file played with no title behind it has nothing to keep the rating on)
        if (id.isBlank()) { Log.i("NeonRatings", "rated $type (no id): ${rating?.word ?: "nothing"}, not kept"); return }
        val k = key(profile(), id)
        prefs(context).edit().apply { if (rating == null) remove(k) else putInt(k, rating.key) }.apply()
        Log.i("NeonRatings", "rated $type $id: ${rating?.word ?: "nothing"}")
        scope.launch(Dispatchers.IO + NonCancellable) {
            runCatching { trakt.pushRating(id, series = type == "series", rating = rating?.trakt) }
        }
    }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("neon_ratings", Context.MODE_PRIVATE)
        private fun key(profile: Int, id: String) = "$profile|$id"

        /** A profile's ratings: title id to -1 (not for me), 1 (liked) or 2 (loved). */
        fun all(context: Context, profileId: Int): Map<String, Int> {
            val head = "$profileId|"
            return prefs(context).all.mapNotNull { (k, v) -> if (k.startsWith(head) && v is Int) k.removePrefix(head) to v else null }.toMap()
        }

        /** How much a title counts toward the profile's taste, by its rating (1 when unrated). */
        fun weight(rating: Int?): Float = when (rating) {
            2 -> 2f
            1 -> 1.4f
            -1 -> 0f
            else -> 1f
        }
    }
}
