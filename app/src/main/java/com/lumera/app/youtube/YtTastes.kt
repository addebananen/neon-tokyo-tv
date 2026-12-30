package com.lumera.app.youtube

import android.util.Log
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Neon Tokyo OS: the first evening's question on the music tab, "Who do you like?": the faces of those
 * most listened to now, and three of them are enough for a mix of one's own. A box with nothing heard
 * on it and no one signed in had only a stranger's shelves to offer (critic of an evening with music,
 * round 5). Asked once, and never again once anything has been heard.
 */
internal object YtTastes {
    /** So many of them make a mix. */
    const val ENOUGH = 3
    private const val FACES = 12
    private const val FEWEST = 6

    /** Those asked about, who of them were [chosen] (their ids, in the order chosen), and whether the mix is on its way ([making]) or there ([made]). */
    data class Asked(val faces: List<YtVideo>, val chosen: List<String> = emptyList(), val making: Boolean = false, val made: Boolean = false)

    /** What is asked now (null: nothing). */
    val now = MutableStateFlow<Asked?>(null)
    @Volatile private var asking = false
    /** Asked by the CI, though much has been heard here. */
    @Volatile var testing = false
        private set

    /** Asked, if there is anything to ask: nothing is known of what is liked here. [test]: whatever is known. */
    suspend fun ask(test: Boolean = false) {
        if (asking || now.value != null || (!test && !MusicListens.nothingYet())) return
        asking = true
        testing = test
        try {
            val faces = YtMusicApi.chartArtists().filter { !it.thumb.isNullOrBlank() && it.title.isNotBlank() }.distinctBy { MusicListens.artistKeyOf(it.title) }.take(FACES)
            Log.i("NeonYouTube", "tastes: ${faces.size} artists to ask about")
            // (something played meanwhile: that says it)
            if (faces.size >= FEWEST && (test || (MusicListens.nothingYet() && !YtGuest.has()))) now.value = Asked(faces)
        } finally { asking = false }
    }

    /** [face] liked, or no longer; the third of them begins the mix. */
    fun toggle(face: YtVideo): Asked? {
        val was = now.value ?: return null
        if (was.making) return was
        return choosing(was, face.id).also { now.value = it; Log.i("NeonYouTube", "tastes: ${it.chosen.size} of $ENOUGH chosen") }
    }

    internal fun choosing(was: Asked, id: String): Asked {
        val chosen = if (id in was.chosen) was.chosen - id else was.chosen + id
        return was.copy(chosen = chosen, making = chosen.size >= ENOUGH)
    }

    /** What each of those chosen is best known for: the songs the mix is made from. */
    suspend fun songs(of: Asked): List<YtVideo> = coroutineScope {
        of.faces.filter { it.id in of.chosen }.map { a ->
            async {
                val page = withTimeoutOrNull(12_000) { YtPagesKept.read(a.id) }
                page?.songs?.firstOrNull { it.playable && it.id.length == 11 }?.let { s -> s.copy(channel = a.title, channelId = a.id) }
            }
        }.awaitAll().filterNotNull()
    }

    /** No mix came of it: the last one chosen can be pressed again. */
    fun again() { now.value = now.value?.let { it.copy(chosen = it.chosen.dropLast(1), making = false) } }

    /** The mix is among the tab's rows. */
    fun made() { now.value = now.value?.copy(made = true) }

    /** Asked and answered, or it is another's tab now. */
    fun over() { now.value = null }
}
