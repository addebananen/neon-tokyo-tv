package com.lumera.app.handoff

import android.content.Context
import android.util.Log
import com.google.gson.JsonObject
import com.lumera.app.data.auth.StremioAuthManager
import com.lumera.app.data.local.AddonDao
import com.lumera.app.data.model.WatchHistoryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Continue watching kept the same as the Stremio account's, for the one TV profile it belongs
 * to (the TV shares one Stremio account between profiles for addons; history is per profile).
 * Stremio's app, the web app, the iPhone app and the PC app read and write the same items, so
 * a film paused on the phone shows here at that spot, and the other way round.
 * The rule is the shared core's: per title, the newest change wins.
 */
@Singleton
class StremioWatchSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: StremioAuthManager,
    private val datastore: StremioDatastore,
    private val dao: AddonDao
) {
    private val mutex = Mutex()
    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    /** Whether the profile watching now is the one the account's Continue watching belongs to. */
    suspend fun appliesNow(): Boolean {
        val active = dao.getActiveProfileId() ?: return false
        return auth.getStoredAuthKey() != null && auth.watchSyncProfileId(dao) == active
    }

    /** Pull what changed in the account, then push what changed here. Quietly does nothing when off. */
    suspend fun sync(pullAll: Boolean = false) = mutex.withLock {
        val key = auth.getStoredAuthKey() ?: return@withLock
        val profileId = dao.getActiveProfileId() ?: return@withLock
        if (auth.watchSyncProfileId(dao) != profileId) return@withLock
        val stamp = "${profileId}_${key.takeLast(8)}"
        val startedAt = System.currentTimeMillis()
        try {
            val items = datastore.get(key, emptyList())
            val since = if (pullAll) 0L else prefs.getLong("pull_$stamp", 0L)
            val seen = if (pullAll) null else prefs.getStringSet("seen_$stamp", null)
            val pulled = absorb(profileId, items, since, seen)
            val pushedItems = push(profileId, key, items, prefs.getLong("push_$stamp", 0L))
            val pushed = pushedItems.size
            prefs.edit()
                .putLong("pull_$stamp", startedAt).putLong("push_$stamp", startedAt)
                .putStringSet("seen_$stamp", seenIn(items.associateBy { it.str("_id") } + pushedItems, startedAt))
                .apply()
            if (pulled + pushed > 0) Log.i(TAG, "Stremio Continue watching: $pulled in, $pushed out")
        } catch (e: StremioDatastore.AuthException) {
            Log.w(TAG, "Stremio sign-in no longer works: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "Stremio sync failed: ${e.message}")
        }
    }

    /**
     * Only what changed here, to the account: while a film plays its place is saved every ten
     * seconds, and each push read the account's whole library first (hundreds of kilobytes, read
     * and thrown away twice a minute for as long as the film was).
     */
    suspend fun pushChanges() = mutex.withLock {
        val key = auth.getStoredAuthKey() ?: return@withLock
        val profileId = dao.getActiveProfileId() ?: return@withLock
        if (auth.watchSyncProfileId(dao) != profileId) return@withLock
        val stamp = "${profileId}_${key.takeLast(8)}"
        // (nothing told of yet: the first sync takes the account's side in too)
        val since = prefs.getLong("push_$stamp", 0L).takeIf { it > 0L } ?: return@withLock
        val startedAt = System.currentTimeMillis()
        try {
            val ids = dao.getHistorySinceOf(profileId, since)
                .filter { !it.isShare && it.duration > 0L && (it.type == "movie" || it.type == "series") }
                .mapTo(LinkedHashSet()) { if (it.type == "series") seriesId(it.id) else it.id }
            if (ids.isEmpty()) return@withLock
            val pushed = push(profileId, key, datastore.get(key, ids.toList()), since)
            // (none seen yet, after an update from before it was kept: left for a whole sync to begin)
            val seen = prefs.getStringSet("seen_$stamp", null)
            prefs.edit().putLong("push_$stamp", startedAt)
                .apply { if (seen != null) putStringSet("seen_$stamp", seen + seenIn(pushed, startedAt)) }
                .apply()
            if (pushed.isNotEmpty()) Log.i(TAG, "Stremio Continue watching: ${pushed.size} out")
        } catch (e: StremioDatastore.AuthException) {
            Log.w(TAG, "Stremio sign-in no longer works: ${e.message}")
        } catch (e: Exception) {
            Log.w(TAG, "Stremio push failed: ${e.message}")
        }
    }

    /** What each of the account's recent items said, as [isNews] asks at the next sync. */
    private fun seenIn(items: Map<String, JsonObject>, at: Long): Set<String> =
        items.mapNotNull { (id, item) -> lastWatchedOf(item).takeIf { it > at - LATE_MS }?.let { seenMark(id, it) } }.toSet()

    private fun lastWatchedOf(item: JsonObject): Long =
        HandoffProtocol.parseIso(item.get("state")?.takeIf { it.isJsonObject }?.asJsonObject?.str("lastWatched")).takeIf { it > 0L }
            ?: HandoffProtocol.parseIso(item.str("_mtime"))

    /**
     * Stremio items with progress, changed since [since], into [profileId]'s history: that
     * profile's by name, as another may have been chosen while the account answered.
     */
    private suspend fun absorb(profileId: Int, items: List<JsonObject>, since: Long, seen: Set<String>?): Int {
        var n = 0
        val oldest = System.currentTimeMillis() - MAX_PULL_AGE_MS
        for (item in items) {
            val type = item.str("type")
            if (type != "movie" && type != "series") continue
            val itemId = item.str("_id").takeIf { it.isNotBlank() } ?: continue
            val state = item.get("state")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val lastWatched = lastWatchedOf(item)
            if (lastWatched < oldest || !isNews(itemId, lastWatched, since, seen)) continue
            val video = state.str("video_id").ifBlank { if (type == "movie") itemId else "" }
            if (video.isBlank() || (type == "series" && !isEpisodeId(video))) continue
            val offset = state.num("timeOffset").coerceAtLeast(0L)
            val duration = state.num("duration").coerceAtLeast(0L)
            val flagged = state.num("flaggedWatched") > 0L
            if (offset <= 0L && !flagged) continue
            val local = dao.getHistoryItemOf(profileId, video)
            if (local != null && local.lastWatched >= lastWatched - SAME_CHANGE_MS) continue
            val name = item.str("name")
            val title = if (type == "series") {
                val p = video.split(':')
                "S${p[p.size - 2]}:E${p[p.size - 1]} - $name"
            } else name
            val length = when {
                duration > 0L -> duration
                local != null && local.duration > 0L && !local.isShare -> local.duration
                else -> offset + 1L
            }
            dao.insertHistoryRows(listOf(
                WatchHistoryEntity(
                    id = video,
                    title = local?.title ?: title,
                    poster = item.str("poster").ifBlank { local?.poster.orEmpty() }.ifBlank { null },
                    background = local?.background,
                    logo = local?.logo,
                    position = if (flagged && offset == 0L) length else offset.coerceAtMost(length),
                    duration = length,
                    lastWatched = lastWatched,
                    type = type,
                    watched = flagged && offset == 0L,
                    scrobbled = local?.scrobbled ?: false,
                    profileId = profileId
                )
            ))
            n++
        }
        return n
    }

    /** [profileId]'s history changed since [since] as Stremio items, merged into the account's own; what was sent. */
    private suspend fun push(profileId: Int, key: String, items: List<JsonObject>, since: Long): Map<String, JsonObject> {
        val remote = items.associateBy { it.str("_id") }
        val out = LinkedHashMap<String, JsonObject>()
        val changed = dao.getHistorySinceOf(profileId, since)
            .filter { !it.isShare && it.duration > 0L && (it.type == "movie" || it.type == "series") }
            .sortedBy { it.lastWatched }
        for (e in changed) {
            val video = e.id
            if (e.type == "series" && !isEpisodeId(video)) continue
            val itemId = if (e.type == "series") seriesId(video) else video
            val old = out[itemId] ?: remote[itemId]
            val oldState = old?.get("state")?.takeIf { it.isJsonObject }?.asJsonObject
            val remoteAt = HandoffProtocol.parseIso(oldState?.str("lastWatched"))
            if (out[itemId] == null && remoteAt >= e.lastWatched - SAME_CHANGE_MS) continue // the account is as new
            val it = old?.deepCopy() ?: HandoffProtocol.hiddenItem(itemId, seriesName(e), e.lastWatched).apply {
                addProperty("type", e.type)
                addProperty("poster", e.poster.orEmpty())
            }
            val st = it.getAsJsonObject("state")
            st.addProperty("lastWatched", HandoffProtocol.isoTime(e.lastWatched))
            st.addProperty("video_id", video)
            st.addProperty("duration", e.duration)
            st.addProperty("timeOffset", if (e.watched) 0L else e.position)
            st.addProperty("flaggedWatched", if (e.watched) 1 else 0)
            if (e.watched) st.addProperty("timesWatched", (oldState?.num("timesWatched") ?: 0L) + 1L)
            if (e.type == "series") {
                val p = video.split(':')
                st.addProperty("season", p[p.size - 2].toIntOrNull() ?: 0)
                st.addProperty("episode", p[p.size - 1].toIntOrNull() ?: 0)
            }
            it.addProperty("_mtime", HandoffProtocol.isoTime(e.lastWatched))
            out[itemId] = it
        }
        if (out.isNotEmpty()) datastore.put(key, out.values.toList())
        return out
    }

    private fun seriesName(e: WatchHistoryEntity): String =
        if (e.type == "series") e.title.substringAfter(" - ", e.title) else e.title

    private fun JsonObject.str(k: String): String = get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    private fun JsonObject.num(k: String): Long =
        runCatching { get(k)?.takeIf { it.isJsonPrimitive }?.asDouble?.toLong() }.getOrNull() ?: 0L

    companion object {
        private const val TAG = "StremioWatchSync"
        private const val PREFS = "stremio_watch_sync"
        /** Two saves of the same change, here and there, are this close. */
        private const val SAME_CHANGE_MS = 5_000L
        /** On a first sync, only what was watched in the last two months comes in. */
        private const val MAX_PULL_AGE_MS = 60L * 24 * 3_600_000L

        /** How late a change made elsewhere may reach the account and still come in (a phone that was offline). */
        private const val LATE_MS = 7L * 24 * 3_600_000L

        internal fun seenMark(id: String, lastWatched: Long) = "$id|$lastWatched"

        /**
         * Whether an item of the account's is news here. Its time is when it was watched, not when
         * it reached the account: a film stopped on the phone seconds before a sync, or watched on
         * a plane, arrives with a time before [since], so within [LATE_MS] what counts is whether
         * the last sync saw it as it is ([seen]; null before the first, or when all is asked for).
         * What was seen and taken away here since stays away.
         */
        internal fun isNews(id: String, lastWatched: Long, since: Long, seen: Set<String>?): Boolean =
            if (seen == null) lastWatched > since
            else lastWatched > since - LATE_MS && seenMark(id, lastWatched) !in seen

        fun isEpisodeId(id: String): Boolean {
            val p = id.split(':')
            return p.size >= 3 && p[p.size - 1].all(Char::isDigit) && p[p.size - 2].all(Char::isDigit) &&
                p[p.size - 1].isNotEmpty() && p[p.size - 2].isNotEmpty()
        }

        fun seriesId(id: String): String = if (isEpisodeId(id)) id.split(':').dropLast(2).joinToString(":") else id
    }
}
