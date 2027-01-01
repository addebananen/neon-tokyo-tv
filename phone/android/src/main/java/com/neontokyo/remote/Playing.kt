package com.neontokyo.remote

import android.os.SystemClock
import org.json.JSONObject

/** What the TV plays, as its thin line says it ([at]: when it was said, on the phone's own clock). */
data class Playing(
    val title: String,
    val artist: String,
    /** "film", "youtube" or "app". */
    val kind: String,
    val app: String,
    val art: String?,
    val on: Boolean,
    val position: Long,
    val duration: Long,
    val speed: Float,
    val seek: Boolean,
    val next: Boolean,
    val at: Long = SystemClock.elapsedRealtime()
) {
    fun now(clock: Long = SystemClock.elapsedRealtime()): Long {
        val p = position + if (on) ((clock - at) * speed).toLong() else 0L
        return if (duration > 0) p.coerceIn(0L, duration) else p.coerceAtLeast(0L)
    }

    /** As it will be once the TV has done what was pressed: shown at once, before the TV says so. */
    fun after(press: String): Playing {
        val t = SystemClock.elapsedRealtime()
        return when (press) {
            "play" -> copy(on = true, position = now(t), speed = if (speed > 0) speed else 1f, at = t)
            "pause" -> copy(on = false, position = now(t), at = t)
            "back10" -> copy(position = (now(t) - 10_000).coerceAtLeast(0L), at = t)
            "fwd10" -> copy(position = (now(t) + 10_000).let { if (duration > 0) it.coerceAtMost(duration) else it }, at = t)
            else -> this
        }
    }

    companion object {
        fun of(card: JSONObject): Playing? {
            val p = card.optJSONObject("playing") ?: return null
            val title = p.optString("title").trim()
            if (title.isEmpty()) return null
            return Playing(
                title = title, artist = p.optString("artist").trim(), kind = p.optString("kind", "app"), app = p.optString("app"),
                art = p.optString("art").takeIf { Regex("[0-9a-f]{1,16}").matches(it) },
                on = p.optBoolean("on"), position = p.optLong("position").coerceAtLeast(0L), duration = p.optLong("duration").coerceAtLeast(0L),
                speed = p.optDouble("speed", 1.0).toFloat(), seek = p.optBoolean("seek"), next = p.optBoolean("next")
            )
        }
    }
}
